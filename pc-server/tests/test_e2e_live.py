"""Whole server over real sockets: pair, authenticate, run a real script, reject a replayed pairing."""
import json
import sys
import threading
import time

import httpx
import pytest
import uvicorn
from websockets.sync.client import connect

from desk_server.app import create_app
from desk_server.auth import DeviceStore, PairingManager
from desk_server.backend_windows import WindowsBackend
from desk_server.config import load_catalog
from desk_server.executor import ActionExecutor

pytestmark = pytest.mark.skipif(sys.platform != "win32", reason="uses the real Windows backend")


def test_pair_connect_and_run_a_real_script(tmp_path):
    scripts = tmp_path / "scripts"
    scripts.mkdir()
    marker = scripts / "marker.txt"
    (scripts / "touch.bat").write_text('@echo off\r\necho ok> "%~dp0marker.txt"\r\n')
    cfg = tmp_path / "actions.yaml"
    cfg.write_text(
        "actions:\n  - {id: touch, label: Touch, icon: script, category: tools, type: script, file: touch.bat}\n",
        encoding="utf-8",
    )
    catalog = load_catalog(cfg, scripts)
    pairing = PairingManager()
    app = create_app(
        catalog=catalog, executor=ActionExecutor(catalog, WindowsBackend(), scripts),
        store=DeviceStore(tmp_path / "devices.json"), pairing=pairing, server_name="E2E-PC",
    )
    server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=0, log_level="warning"))
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()
    deadline = time.time() + 10
    while not server.started and time.time() < deadline:
        time.sleep(0.05)
    assert server.started, "server did not start"
    port = server.servers[0].sockets[0].getsockname()[1]
    try:
        token = pairing.new_token()
        r = httpx.post(f"http://127.0.0.1:{port}/pair", json={"pairingToken": token, "deviceName": "e2e"})
        assert r.status_code == 200
        device_token = r.json()["deviceToken"]
        # a replayed QR must not pair a second phone
        assert httpx.post(f"http://127.0.0.1:{port}/pair", json={"pairingToken": token, "deviceName": "x"}).status_code == 401

        with connect(f"ws://127.0.0.1:{port}/ws") as ws:
            ws.send(json.dumps({"v": 1, "type": "hello", "payload": {"deviceToken": device_token, "appVersion": "t", "protocol": 1}}))
            assert json.loads(ws.recv())["type"] == "hello.ok"
            actions = json.loads(ws.recv())
            assert [a["id"] for a in actions["payload"]["actions"]] == ["touch"]
            ws.send(json.dumps({"v": 1, "type": "action.run", "id": "r1", "payload": {"actionId": "touch"}}))
            result = json.loads(ws.recv())
            assert (result["id"], result["payload"]["ok"]) == ("r1", True)
            ws.send(json.dumps({"v": 1, "type": "action.run", "id": "r2", "payload": {"actionId": "del_everything"}}))
            assert json.loads(ws.recv())["payload"]["error"] == "unknown_action"

        deadline = time.time() + 5
        while not marker.exists() and time.time() < deadline:
            time.sleep(0.1)
        assert marker.exists(), "the script did not run"
    finally:
        server.should_exit = True
        thread.join(timeout=10)


def test_stats_stream_and_process_event_over_real_sockets(tmp_path):
    from desk_server.watcher import FinishedEvent

    class Sampler:
        def sample(self):
            return {"cpu": {"usage": 7, "tempC": None}, "ram": {"usedGb": 1.0, "totalGb": 2.0}, "gpu": None}

        def gpu_usage(self):
            return None

    class Watcher:
        def __init__(self):
            self.queue = []

        def poll(self):
            out, self.queue = self.queue, []
            return out

    cfg = tmp_path / "actions.yaml"
    cfg.write_text("actions: []\n", encoding="utf-8")
    catalog = load_catalog(cfg, tmp_path)
    pairing, watcher = PairingManager(), Watcher()
    app = create_app(
        catalog=catalog, executor=ActionExecutor(catalog, WindowsBackend(), tmp_path),
        store=DeviceStore(tmp_path / "devices.json"), pairing=pairing, server_name="E2E",
        stats=Sampler(), watcher=watcher, poll_interval_s=0.05,
    )
    server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=0, log_level="warning"))
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()
    deadline = time.time() + 10
    while not server.started and time.time() < deadline:
        time.sleep(0.05)
    assert server.started
    port = server.servers[0].sockets[0].getsockname()[1]
    try:
        r = httpx.post(f"http://127.0.0.1:{port}/pair", json={"pairingToken": pairing.new_token(), "deviceName": "e2e"})
        token = r.json()["deviceToken"]
        with connect(f"ws://127.0.0.1:{port}/ws") as ws:
            ws.send(json.dumps({"v": 1, "type": "hello", "payload": {"deviceToken": token, "appVersion": "t", "protocol": 1}}))
            assert json.loads(ws.recv())["type"] == "hello.ok"
            assert json.loads(ws.recv())["type"] == "actions.list"
            ws.send(json.dumps({"v": 1, "type": "stats.subscribe", "payload": {"intervalMs": 1000}}))
            stats = json.loads(ws.recv(timeout=5))
            assert stats["type"] == "stats" and stats["payload"]["cpu"]["usage"] == 7
            watcher.queue.append(FinishedEvent("Training", 4312, 14400))
            seen = {}
            deadline = time.time() + 5
            while "event.process_finished" not in seen and time.time() < deadline:
                msg = json.loads(ws.recv(timeout=5))
                seen[msg["type"]] = msg
            assert seen["event.process_finished"]["payload"] == {"name": "Training", "pid": 4312, "runtimeSec": 14400}
    finally:
        server.should_exit = True
        thread.join(timeout=10)
