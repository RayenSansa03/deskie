"""End-to-end tests of /pair and /ws through the FastAPI test client."""
import json

import pytest
from fastapi.testclient import TestClient
from starlette.websockets import WebSocketDisconnect

from desk_server.app import create_app
from desk_server.auth import DeviceStore, PairingManager
from desk_server.config import load_catalog
from desk_server.executor import ActionExecutor
from desk_server.protocol import make
from fakes import FakeBackend

CATALOG = """
actions:
  - {id: mute_mic, label: Mute mic, icon: mic_off, category: audio, type: builtin, name: mic_mute_toggle}
  - {id: lock_pc, label: Lock PC, icon: lock, category: system, confirm: true, type: builtin, name: lock_pc}
"""


@pytest.fixture
def env(tmp_path):
    scripts = tmp_path / "scripts"
    scripts.mkdir()
    cfg = tmp_path / "actions.yaml"
    cfg.write_text(CATALOG, encoding="utf-8")
    catalog = load_catalog(cfg, scripts)
    backend = FakeBackend()
    store = DeviceStore(tmp_path / "devices.json")
    pairing = PairingManager()
    app = create_app(
        catalog=catalog, executor=ActionExecutor(catalog, backend, scripts),
        store=store, pairing=pairing, server_name="TEST-PC", hello_timeout_s=0.3,
    )
    return type("Env", (), dict(client=TestClient(app), backend=backend, store=store, pairing=pairing, catalog=catalog))


def pair(env, name="phone"):
    token = env.pairing.new_token()
    r = env.client.post("/pair", json={"pairingToken": token, "deviceName": name})
    assert r.status_code == 200
    return r.json()["deviceToken"]


def hello(token, v=1):
    return json.dumps({"v": v, "type": "hello", "payload": {"deviceToken": token, "appVersion": "1.0", "protocol": v}})


def expect_close(ws, code):
    with pytest.raises(WebSocketDisconnect) as exc:
        ws.receive_text()
    assert exc.value.code == code


def test_pair_success_returns_working_token(env):
    token = env.pairing.new_token()
    r = env.client.post("/pair", json={"pairingToken": token, "deviceName": "S21 FE"})
    body = r.json()
    assert r.status_code == 200 and body["serverName"] == "TEST-PC"
    assert env.store.verify(body["deviceToken"]).name == "S21 FE"


def test_pair_reused_token_401(env):
    token = env.pairing.new_token()
    assert env.client.post("/pair", json={"pairingToken": token, "deviceName": "a"}).status_code == 200
    assert env.client.post("/pair", json={"pairingToken": token, "deviceName": "b"}).status_code == 401
    assert len(env.store.list()) == 1


def test_pair_expired_token_401(tmp_path, env):
    clock = [0.0]
    env.pairing._clock = lambda: clock[0]  # noqa: SLF001 - drive time in the test
    token = env.pairing.new_token()
    clock[0] = 301
    assert env.client.post("/pair", json={"pairingToken": token, "deviceName": "a"}).status_code == 401
    assert env.store.list() == []


def test_pair_rejects_bad_body(env):
    assert env.client.post("/pair", json={"nope": 1}).status_code == 422


def test_ws_valid_hello_gets_hello_ok_then_actions_list(env):
    token = pair(env)
    with env.client.websocket_connect("/ws") as ws:
        ws.send_text(hello(token))
        ok = json.loads(ws.receive_text())
        assert ok["type"] == "hello.ok"
        assert ok["payload"] == {"serverName": "TEST-PC", "catalogVersion": env.catalog.version}
        actions = json.loads(ws.receive_text())
        assert actions["type"] == "actions.list"
        assert [a["id"] for a in actions["payload"]["actions"]] == ["mute_mic", "lock_pc"]


def test_ws_bad_token_gets_hello_error_then_closes_4401(env):
    with env.client.websocket_connect("/ws") as ws:
        ws.send_text(hello("wrong"))
        err = json.loads(ws.receive_text())
        assert (err["type"], err["payload"]["code"]) == ("hello.error", "bad_token")
        expect_close(ws, 4401)


def test_ws_non_hello_first_frame_closes_4401(env):
    with env.client.websocket_connect("/ws") as ws:
        ws.send_text(make("action.run", {"actionId": "lock_pc"}))
        expect_close(ws, 4401)
    assert env.backend.calls == []


def test_ws_no_hello_within_timeout_closes_4401(env):
    with env.client.websocket_connect("/ws") as ws:
        expect_close(ws, 4401)


def test_ws_garbage_frame_closes_4401_and_server_still_serves_next_client(env):
    token = pair(env)
    with env.client.websocket_connect("/ws") as ws:
        ws.send_text("}{ not json")
        expect_close(ws, 4401)
    with env.client.websocket_connect("/ws") as ws:
        ws.send_text("x" * 20000)  # oversized
        expect_close(ws, 4401)
    with env.client.websocket_connect("/ws") as ws:  # a good client still works afterwards
        ws.send_text(hello(token))
        assert json.loads(ws.receive_text())["type"] == "hello.ok"


def test_ws_protocol_mismatch_gets_hello_error_protocol(env):
    token = pair(env)
    with env.client.websocket_connect("/ws") as ws:
        ws.send_text(hello(token, v=99))
        err = json.loads(ws.receive_text())
        assert (err["type"], err["payload"]["code"]) == ("hello.error", "protocol")
        expect_close(ws, 4400)


def authed(env):
    token = pair(env)
    ws = env.client.websocket_connect("/ws")
    sock = ws.__enter__()
    sock.send_text(hello(token))
    sock.receive_text()  # hello.ok
    sock.receive_text()  # actions.list
    return ws, sock


def test_action_run_executes_and_returns_result(env):
    ws, sock = authed(env)
    try:
        sock.send_text(make("action.run", {"actionId": "mute_mic"}, id="a1"))
        res = json.loads(sock.receive_text())
        assert (res["type"], res["id"], res["payload"]) == ("action.result", "a1", {"ok": True, "error": None})
        assert env.backend.calls == [("toggle_mic_mute",)]
    finally:
        ws.__exit__(None, None, None)


def test_action_run_unknown_id_returns_unknown_action(env):
    ws, sock = authed(env)
    try:
        sock.send_text(make("action.run", {"actionId": "format_c"}, id="a2"))
        res = json.loads(sock.receive_text())
        assert res["payload"] == {"ok": False, "error": "unknown_action"}
        sock.send_text(make("action.run", {}, id="a3"))  # missing actionId
        assert json.loads(sock.receive_text())["payload"]["error"] == "unknown_action"
        assert env.backend.calls == []
    finally:
        ws.__exit__(None, None, None)


def test_ping_pong_and_unknown_types_and_garbage_ignored_after_auth(env):
    ws, sock = authed(env)
    try:
        sock.send_text(make("who.knows", {}))
        sock.send_text("garbage")
        sock.send_text(make("ping"))
        assert json.loads(sock.receive_text())["type"] == "pong"
    finally:
        ws.__exit__(None, None, None)


def test_revoked_device_cannot_connect(env):
    token = pair(env)
    env.store.revoke(env.store.list()[0].id)
    with env.client.websocket_connect("/ws") as ws:
        ws.send_text(hello(token))
        assert json.loads(ws.receive_text())["payload"]["code"] == "bad_token"
        expect_close(ws, 4401)
