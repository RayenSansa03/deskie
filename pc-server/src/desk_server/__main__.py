"""Command line entry point: python -m desk_server [--host IP] [--port N] [--config FILE]."""
from __future__ import annotations

import argparse
import logging
import os
import socket
import sys
import threading
import time
from pathlib import Path

import uvicorn

from desk_server.app import create_app
from desk_server.auth import DeviceStore, PairingManager
from desk_server.backend_windows import WindowsBackend
from desk_server.config import ConfigError, load_catalog, load_profiles, load_project, load_watchlist
from desk_server.desktop import foreground_process
from desk_server.media import WindowsMedia
from desk_server.executor import ActionExecutor
from desk_server.gitrepo import GitProject
from desk_server.netinfo import lan_addresses
from desk_server.qr import pairing_payload, render_terminal
from desk_server.notifier import WindowsToastNotifier
from desk_server.stats import NvmlGpuReader, StatsSampler
from desk_server.watcher import GpuIdleDetector, ProcessWatcher, psutil_lister


def build_parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(prog="desk_server", description="Desk Companion PC server")
    p.add_argument("--host", help="LAN IP to advertise in the QR (default: first detected private address)")
    p.add_argument("--port", type=int, default=8765)
    p.add_argument("--config", type=Path, default=Path("actions.yaml"), help="action catalog (default: actions.yaml)")
    return p


def show_pairing(pairing: PairingManager, host: str, port: int) -> None:
    token = pairing.new_token()
    print("\nScan this QR code in the Desk Companion app (valid for 5 minutes):\n")
    print(render_terminal(pairing_payload(host, port, token)))
    print(f"\nManual entry: host={host}  port={port}  token={token}")
    print("Press Enter for a fresh QR code. Ctrl+C to stop.\n")


def main(argv: list[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    os.system("")  # enables ANSI colours in the legacy Windows console
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(errors="replace")

    config: Path = args.config
    scripts_dir = config.resolve().parent / "scripts"
    try:
        catalog = load_catalog(config, scripts_dir)
        rules = load_watchlist(config)
        profiles = load_profiles(config)
        project = load_project(config)
    except ConfigError as exc:
        print(f"Cannot start: {exc}", file=sys.stderr)
        return 2

    candidates = lan_addresses()
    host = args.host or (candidates[0] if candidates else None)
    if host is None:
        print("Cannot start: no LAN address found. Pass --host <your PC's IP>.", file=sys.stderr)
        return 2

    store = DeviceStore(config.resolve().parent / "devices.json")
    pairing = PairingManager()
    server_name = socket.gethostname()
    executor = ActionExecutor(catalog, WindowsBackend(), scripts_dir)
    app = create_app(
        catalog=catalog, executor=executor, store=store, pairing=pairing, server_name=server_name,
        stats=StatsSampler(NvmlGpuReader()),
        watcher=ProcessWatcher(rules, psutil_lister, time.time),
        idle_detector=GpuIdleDetector(clock=time.time),  # fallback for jobs not on the watch list
        notifier=WindowsToastNotifier(),  # phone-requested toasts (posture coach)
        profiles=profiles,
        foreground=foreground_process,
        media=WindowsMedia(),
        project=project,
        git=GitProject(project.path) if project else None,
    )

    print(f"Desk Companion server '{server_name}' - {len(catalog.public_view())} actions loaded, {len(rules)} watch rule(s)")
    print(f"Detected LAN addresses: {', '.join(candidates) or 'none'}  (using {host}; override with --host)")
    print(f"If the phone cannot connect, allow inbound TCP {args.port} on private networks in Windows Firewall.")
    show_pairing(pairing, host, args.port)

    def refresh_on_enter() -> None:
        for _ in sys.stdin:
            show_pairing(pairing, host, args.port)

    threading.Thread(target=refresh_on_enter, daemon=True).start()
    uvicorn.run(app, host="0.0.0.0", port=args.port, log_level="info")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
