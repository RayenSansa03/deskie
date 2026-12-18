# Architecture

```
┌────────────────────────────┐   Wi-Fi (LAN)    ┌─────────────────────────────┐
│ Android app (Compose)      │                  │ PC server (FastAPI)         │
│                            │  POST /pair      │                             │
│ PairingScreen ──QR/manual──┼─────────────────►│ PairingManager (1-use token)│
│ AppViewModel               │◄── deviceToken ──┤ DeviceStore (SHA-256 only)  │
│ ServerConnection (OkHttp)  │                  │                             │
│   hello{deviceToken} ──────┼──── /ws ────────►│ authenticate (≤5 s, else 4401)
│   action.run{actionId} ────┼─────────────────►│ ActionExecutor ── catalog ──┐
│ DeckViewModel / DeckScreen │◄── action.result─┤   └ WindowsBackend          │
└────────────────────────────┘◄── actions.list ─┤ actions.yaml (typed only) ◄─┘
```

## Security model
- The phone can only send an **`actionId`**. The server maps it to a typed entry from `actions.yaml` (`launch`, `open`, `script`, `hotkey`, `media`, `builtin`) and calls one fixed backend method. No command string ever comes from the network; scripts must live in `scripts/` and path traversal is rejected at load time.
- Pairing: the QR carries a **single-use, 5-minute** token. Redeeming it creates a long-lived **device token**, stored on the server only as a SHA-256 hash, revocable by deleting the entry.
- Every WebSocket must send `hello` with the device token as its **first frame within 5 s**, otherwise it is closed with code 4401. The token is never in a URL.
- Traffic is plain `ws://` on the local network. The QR payload already reserves a field (`fp`) for a pinned self-signed `wss://` certificate.
- Errors never leak details to the phone (`execution_failed`, `unknown_action`, `busy`).

## Android layers
`core/protocol` (codec, tested on the shared fixtures) → `core/network` (reconnecting WebSocket, owns its scope explicitly) → ViewModels (`AppViewModel`, `PairingViewModel`, `DeckViewModel`: one immutable `UiState` per screen, `StateFlow`) → Compose screens. Hilt wires it; DataStore stores the pairing.

Protocol reference: [protocol.md](protocol.md).

## PC stats and process alerts

```
PC server                                            Android app
StatsSampler (psutil, NVML) ──stats every 1 s──────► StatsRepository ─► PcViewModel ─► PcScreen gauges
ProcessWatcher + GpuIdleDetector ─event.process_finished─► AlertCenter ─► AlertOverlay (any screen)
```

- `stats.subscribe{intervalMs}` is validated and clamped to 500–10000 ms; one stream per connection, cancelled on disconnect. The phone re-subscribes after every reconnect and clears its numbers while offline.
- The watch list is server-side config only; the phone never sends a process name or command. The event carries just the rule's display name, a pid and the runtime.
- NVML failures never reach the client as errors: `gpu` is simply `null`.

## Posture & fatigue coach

```
CameraX ImageAnalysis (front, newest frame wins) + optional on-screen Preview (display only)
   -> DutyCyclePolicy (thermal, face seen, drowsy hint) drops frames early
   -> MediaPipe FaceLandmarker + PoseLandmarker (LIVE_STREAM, CPU)
   -> MetricExtractor -> FrameMetrics (numbers only)      [pure Kotlin from here on]
   -> CoachEngine: Thresholds(CoachBaseline) -> AlertGate (dwell, hysteresis, cooldown, snooze)
                   + PerclosWindow + BreakTracker + DriftDetector
   -> CoachController -> AlertCenter overlay (+ notify.show -> Windows toast)
```

- **Privacy boundary**: a frame exists only as a transient Bitmap between the CameraX callback and two `detectAsync` calls; `FrameMetrics` is the first type the rest of the app sees. The only stored data is the calibration baseline (numbers) and two switches, in `coach.preferences_pb`. The only thing the coach can send to the PC is the alert text.
- **Testability**: everything below `FrameMetrics` is pure Kotlin tested with synthetic sequences; the camera and MediaPipe layer is thin and needs a device.
- **Package map**: `coach/metrics` (geometry), `coach/baseline` (calibration, thresholds, constants), `coach/engine` (state machines), `coach/pipeline` (CameraX, MediaPipe, thermal), `coach/ui`, plus `CoachController`, `CoachStore`, `PcNotifier`.
- **Server**: `notifier.py` sanitises, length-caps and rate-limits `notify.show`; only plain text reaches the toast.

## The Deck's Auto section

While the section is on screen the phone sends `context.subscribe` (`context.unsubscribe` when it leaves it).
Once a second the PC sends, only when something changed:

- `context.update` `{app, actions}`: the profile whose process is in front, taken from `profiles:` in
  `actions.yaml`, with the same public fields as `actions.list`. `app` is null when no profile matches.
- `media.update` `{title, artist, playing, art}`: the Windows media session; `art` is a base64 picture or null.

`media.control` `{command}` accepts `play_pause`, `next` and `prev` only. Profile keys run through `action.run`
like any other button. Window titles and unmatched program names never leave the PC.

## The Project tab

While shown, the phone sends `project.subscribe`; the PC answers `project.update`
`{name, branch, changed, ahead, behind, lastCommitAt, lastSubject, actions}` when something changes.
`project.pull` runs `git pull --ff-only` on the configured folder only and returns `project.pull.result`.
The phone never sends a path or a git command, and the folder path is never sent to the phone.
Action type `group` runs several plain actions with one tap; confirmed actions cannot be grouped.

## The robot layer

`robot/brain/RobotBrain` (pure Kotlin) turns events into a `RobotState`; `robot/eyes` draws it on a Canvas;
`robot/RobotViewModel` feeds it from `AlertCenter`, `CoachController` and the PC messages. It detects nothing
itself and changes no coach rule. `deck/PcContextSubscription` shares the front-program and music feed
between the Auto section and the robot.
