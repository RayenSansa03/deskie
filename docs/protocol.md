# Protocol v1

Transport: WebSocket on the local network (`ws://<host>:<port>/ws`), JSON text frames, plus one HTTP endpoint for pairing.
Reference messages live in [`protocol/fixtures/`](protocol/fixtures); the server and Android test suites both parse every fixture, so these files are the contract.

## Envelope

```json
{ "v": 1, "type": "…", "id": "uuid?", "ts": 1734200000, "payload": { } }
```

- `v` protocol version (integer). A mismatch yields `hello.error` with `code: "protocol"`.
- `id` optional request id; a reply (`action.result`) echoes it.
- `ts` sender epoch seconds. Frames larger than 16 KiB are rejected.
- Unknown `type` values are ignored (logged) once authenticated.

## Pairing (HTTP)

1. The PC server prints a QR containing `{"h": host, "p": port, "t": pairingToken, "fp": null}` (`fp` reserved for a future TLS fingerprint).
2. `POST /pair` body `{"pairingToken": "...", "deviceName": "..."}`
   - 200 → `{"deviceToken": "...", "serverName": "..."}`
   - 401 → token unknown, already used, or expired (5 min).
3. The pairing token is single use. The device token is long-lived, stored hashed on the server, and revocable.

## WebSocket session

The first frame must be `hello` within 5 seconds; otherwise (or on a bad token, bad JSON, an oversized frame, or any other first frame) the server closes with **code 4401** (a bad token is preceded by `hello.error`). A protocol-version mismatch sends `hello.error{code:"protocol"}` and closes with **code 4400**.

| Direction | type | payload |
|---|---|---|
| phone → PC | `hello` | `deviceToken`, `appVersion`, `protocol` |
| PC → phone | `hello.ok` | `serverName`, `catalogVersion` |
| PC → phone | `hello.error` | `code`: `bad_token` \| `protocol` |
| PC → phone | `actions.list` | `actions[]`: `id`, `label`, `icon`, `category`, `confirm` |
| phone → PC | `action.run` | `actionId` |
| PC → phone | `action.result` | `ok`, `error` (`null` or `unknown_action` \| `busy` \| `execution_failed`) |
| phone → PC | `stats.subscribe` | `intervalMs` (int, clamped to 500–10000; a second subscribe replaces the first) |
| PC → phone | `stats` | `cpu{usage,tempC}`, `ram{usedGb,totalGb}`, `gpu{usage,memUsedGb,memTotalGb,tempC}` or `null` when no NVIDIA GPU/NVML is available. `cpu.tempC` is `null` on Windows. First frame is sent immediately after subscribing |
| PC → phone | `event.process_finished` | `name` (the watch rule's name), `pid` (int or `null` for the GPU-idle heuristic), `runtimeSec`. Broadcast to every authenticated client; not replayed to clients that were offline |
| phone → PC | `notify.show` | `title` (≤ 64 chars), `body` (≤ 200 chars), `level` (`info` \| `warn`, default `info`). Shows a Windows toast. Text is sanitised (control characters stripped, over-long text truncated); invalid messages are ignored; at most one toast per 10 s. No reply. Authenticated sockets only |
| phone → PC | `ping` | — |
| PC → phone | `pong` | — |

`actions.list` is sent right after `hello.ok`. Clients only ever send an `actionId`; the server runs it only if it is in its catalog (`actions.yaml`).

`notify.show` mirrors a coach alert to a Windows notification.
