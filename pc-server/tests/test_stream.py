"""stats.subscribe streaming and process-finished broadcast over /ws."""
import json
import threading
import time

import pytest
from fastapi.testclient import TestClient

from desk_server.app import clamp_interval, create_app
from desk_server.auth import DeviceStore, PairingManager
from desk_server.config import load_catalog
from desk_server.executor import ActionExecutor
from desk_server.protocol import make
from desk_server.watcher import FinishedEvent
from fakes import FakeBackend
from test_app import CATALOG, expect_close, hello

PAYLOAD = {"cpu": {"usage": 5, "tempC": None}, "ram": {"usedGb": 1.0, "totalGb": 2.0}, "gpu": None}


class FakeSampler:
    def __init__(self):
        self.calls = 0

    def sample(self):
        self.calls += 1
        return PAYLOAD

    def gpu_usage(self):
        return None


class FakeWatcher:
    def __init__(self):
        self.queue: list[FinishedEvent] = []

    def poll(self):
        out, self.queue = self.queue, []
        return out


def build(tmp_path, **kw):
    scripts = tmp_path / "scripts"
    scripts.mkdir(exist_ok=True)
    cfg = tmp_path / "actions.yaml"
    cfg.write_text(CATALOG, encoding="utf-8")
    catalog = load_catalog(cfg, scripts)
    store, pairing = DeviceStore(tmp_path / "devices.json"), PairingManager()
    app = create_app(
        catalog=catalog, executor=ActionExecutor(catalog, FakeBackend(), scripts),
        store=store, pairing=pairing, server_name="T", hello_timeout_s=0.3, **kw,
    )
    client = TestClient(app)

    def new_token():
        t = pairing.new_token()
        return client.post("/pair", json={"pairingToken": t, "deviceName": "p"}).json()["deviceToken"]

    return client, new_token


def login(client, token):
    ws = client.websocket_connect("/ws")
    sock = ws.__enter__()
    sock.send_text(hello(token))
    assert json.loads(sock.receive_text())["type"] == "hello.ok"
    assert json.loads(sock.receive_text())["type"] == "actions.list"
    return ws, sock


def subscribe(sock, interval):
    sock.send_text(json.dumps({"v": 1, "type": "stats.subscribe", "payload": {"intervalMs": interval}}))


@pytest.mark.parametrize(
    "raw,expected",
    [(0, 500), (-5, 500), (1, 500), (499, 500), (1000, 1000), (10**9, 10000), (10000, 10000)],
)
def test_clamp_interval_bounds(raw, expected):
    assert clamp_interval(raw) == expected


@pytest.mark.parametrize("raw", ["fast", None, 1.5, True, [], {}])
def test_clamp_interval_rejects_non_ints(raw):
    assert clamp_interval(raw) is None


def test_first_stats_frame_is_immediate_and_matches_fixture_shape(tmp_path):
    client, tok = build(tmp_path, stats=FakeSampler())
    ws, sock = login(client, tok())
    subscribe(sock, 1000)
    msg = json.loads(sock.receive_text())
    assert msg["type"] == "stats" and msg["payload"] == PAYLOAD
    ws.__exit__(None, None, None)


def test_garbage_intervals_leave_server_alive(tmp_path):
    client, tok = build(tmp_path, stats=FakeSampler())
    ws, sock = login(client, tok())
    for bad in (0, -5, 1, "fast", None, 10**9):
        subscribe(sock, bad)
    sock.send_text(make("ping"))
    types = set()
    deadline = time.time() + 3
    while "pong" not in types and time.time() < deadline:
        types.add(json.loads(sock.receive_text())["type"])
    assert "pong" in types
    ws.__exit__(None, None, None)


def test_double_subscribe_keeps_a_single_stream(tmp_path):
    sampler = FakeSampler()
    client, tok = build(tmp_path, stats=sampler, min_interval_ms=50)
    ws, sock = login(client, tok())
    subscribe(sock, 50)
    subscribe(sock, 50)
    subscribe(sock, 50)
    time.sleep(1.0)
    calls_after = sampler.calls
    # one stream at 50 ms is ~20 samples/s; three streams would be ~60
    assert calls_after < 35, calls_after
    ws.__exit__(None, None, None)


def test_stream_stops_after_disconnect(tmp_path):
    sampler = FakeSampler()
    client, tok = build(tmp_path, stats=sampler, min_interval_ms=50)
    ws, sock = login(client, tok())
    subscribe(sock, 50)
    sock.receive_text()
    ws.__exit__(None, None, None)
    time.sleep(0.3)
    settled = sampler.calls
    time.sleep(0.5)
    assert sampler.calls == settled


def test_unauthenticated_subscribe_gets_no_stats(tmp_path):
    client, _ = build(tmp_path, stats=FakeSampler())
    with client.websocket_connect("/ws") as sock:
        subscribe(sock, 1000)
        expect_close(sock, 4401)


def test_process_event_reaches_all_clients_and_survives_a_dead_one(tmp_path):
    watcher = FakeWatcher()
    with_app = build(tmp_path, watcher=watcher, poll_interval_s=0.05)
    client, tok = with_app
    with client:  # runs the lifespan (background poller)
        t1, t2, t3 = tok(), tok(), tok()
        ws1, s1 = login(client, t1)
        ws2, s2 = login(client, t2)
        ws3, s3 = login(client, t3)
        ws3.__exit__(None, None, None)  # one client vanishes
        watcher.queue.append(FinishedEvent("Training", 4312, 14400))
        for s in (s1, s2):
            msg = json.loads(s.receive_text())
            assert msg["type"] == "event.process_finished"
            assert msg["payload"] == {"name": "Training", "pid": 4312, "runtimeSec": 14400}
        watcher.queue.append(FinishedEvent("Training", 9, 100))  # still delivered after the dead client
        assert json.loads(s1.receive_text())["payload"]["pid"] == 9
        ws1.__exit__(None, None, None)
        ws2.__exit__(None, None, None)


def test_phase1_behaviour_without_stats_or_watcher(tmp_path):
    client, tok = build(tmp_path)
    ws, sock = login(client, tok())
    subscribe(sock, 1000)  # nothing configured: ignored, connection stays usable
    sock.send_text(make("ping"))
    assert json.loads(sock.receive_text())["type"] == "pong"
    ws.__exit__(None, None, None)
