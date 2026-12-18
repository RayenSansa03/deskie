# Desk Companion PC server

FastAPI + WebSocket gateway that lets the Desk Companion phone app run **predefined** actions on this Windows PC.

```powershell
python -m venv .venv
.venv\Scripts\pip install -e ".[dev]"
copy actions.example.yaml actions.yaml     # edit to add your own buttons
.venv\Scripts\python -m desk_server --config actions.yaml
```

The server prints a QR code (single use, valid 5 minutes); scan it in the app. Press Enter for a fresh one.
Options: `--host <IP>` to force the advertised address (useful with VPN/WSL adapters), `--port 8765`.

Allow inbound TCP 8765 for **private networks** in Windows Firewall the first time Windows asks.

Run tests: `.venv\Scripts\python -m pytest`

Process alerts: add an optional `watch:` list to `actions.yaml` (see `actions.example.yaml`) to get phone alerts when a long-running process exits. GPU stats need an NVIDIA driver; without it the server still runs and reports `gpu: null`.

Posture coach: the phone can ask the server for a Windows toast (`notify.show`, see `docs/protocol.md`). The text is sanitised and length-capped, at most one toast per 10 s is shown, and authenticated phones only. It needs the `windows-toasts` package (installed with the server); without it the server logs a warning and ignores these requests.
