# Deskie

Turn a spare Android phone into a dedicated desk device for a multi-monitor Windows PC: a **Stream Deck**, a live **PC monitor**, a **posture and fatigue coach** that runs on the phone, and a small animated **robot** that keeps you company.

Kotlin and Jetpack Compose on the phone, Python and FastAPI on the PC, MediaPipe for on-device vision. Everything runs on your local network. No camera image ever leaves the phone.

## Features

- **Stream Deck.** Launch apps, open folders, run scripts, send hotkeys (virtual desktops, media keys, lock PC, mute mic). Buttons are defined in a YAML file, so adding one needs no app rebuild. An **Auto** section shows the song playing on the PC and keys for the program in front.
- **PC tab.** Live CPU, RAM, NVIDIA GPU, VRAM and temperature, plus an alert when a long-running process (a training job, a build) finishes.
- **Project tab.** Git state of a repository, a pull button that only fast-forwards, and launch keys including a "code mode" that opens several tools in one tap.
- **Posture and fatigue coach.** The front camera is analysed on the phone with MediaPipe. After a 10 s calibration it warns about slouching, sitting too close, drowsy or closed eyes, yawns, phone use, and reminds you to rest your eyes every 20 minutes.
- **Robot companion.** Animated eyes that follow your face, dance to the PC's music, react to shakes, darkness and battery level, and read coach alerts as speech bubbles. A calm mode switches the playfulness off.
- **Themes.** Six theme colours and an independent eye colour, on a true-black OLED background.

## Security

- The phone sends only an action ID. The server runs only the actions declared in its own catalog.
- Pairing uses a single-use QR token. Each phone gets its own revocable credential, stored hashed on the PC.
- Unauthenticated WebSocket clients are rejected.
- Camera frames are analysed in memory and dropped. They are never stored or sent.

## Quick start

Requirements: Windows 11 with Python 3.11+, and an Android 14+ phone on the same network. Full steps are in [docs/setup.md](docs/setup.md).

```powershell
cd pc-server
python -m venv .venv
.venv\Scripts\pip install -e ".[dev]"
copy actions.example.yaml actions.yaml
.venv\Scripts\python -m desk_server --config actions.yaml
```

Then build and install the app from `android-app` and scan the QR code shown by the server.

## Repository layout

```
android-app/   Kotlin, Compose, Hilt, OkHttp, DataStore, MediaPipe
pc-server/     FastAPI, WebSockets, Windows backend, tests
docs/          setup, architecture, protocol
```

Documentation: [setup](docs/setup.md) / [architecture](docs/architecture.md) / [protocol](docs/protocol.md)

## Tests

- `pc-server`: `python -m pytest`. Includes end-to-end runs over real sockets.
- `android-app`: `gradlew testDebugUnitTest`, and `connectedDebugAndroidTest` on a device.
