"""notify.show over /ws: authenticated, validated, rate limited, plain text only."""
import json

from desk_server.protocol import make
from fakes import FakeBackend  # noqa: F401  (keeps the shared test path import-checked)
from test_app import expect_close, hello
from test_stream import build, login


class FakeNotifier:
    def __init__(self):
        self.shown: list[tuple[str, str, str]] = []

    def show(self, title, body, level):
        self.shown.append((title, body, level))


def notify(sock, payload):
    sock.send_text(json.dumps({"v": 1, "type": "notify.show", "payload": payload}))


def ping(sock):
    sock.send_text(make("ping"))
    assert json.loads(sock.receive_text())["type"] == "pong"


def setup(tmp_path, **kw):
    n = FakeNotifier()
    clock = [1000.0]
    client, new_token = build(tmp_path, notifier=n, notify_clock=lambda: clock[0], **kw)
    ws, sock = login(client, new_token())
    return n, clock, ws, sock


def test_valid_message_shows_one_toast_with_the_exact_strings(tmp_path):
    n, _, ws, sock = setup(tmp_path)
    notify(sock, {"title": "Posture", "body": "Sit back: your posture has slipped.", "level": "warn"})
    ping(sock)
    assert n.shown == [("Posture", "Sit back: your posture has slipped.", "warn")]
    ws.__exit__(None, None, None)


def test_level_defaults_to_info(tmp_path):
    n, _, ws, sock = setup(tmp_path)
    notify(sock, {"title": "T", "body": "B"})
    ping(sock)
    assert n.shown == [("T", "B", "info")]
    ws.__exit__(None, None, None)


def test_oversized_text_is_truncated_to_the_limits(tmp_path):
    n, _, ws, sock = setup(tmp_path)
    notify(sock, {"title": "t" * 300, "body": "b" * 900, "level": "info"})
    ping(sock)
    (title, body, _), = n.shown
    assert len(title) == 64 and len(body) == 200
    ws.__exit__(None, None, None)


def test_bad_payloads_are_ignored_and_the_connection_survives(tmp_path):
    n, clock, ws, sock = setup(tmp_path)
    for payload in (
        {}, {"title": "x"}, {"body": "x"}, {"title": 5, "body": "x"}, {"title": "x", "body": ["y"]},
        {"title": "x", "body": "y", "level": "critical"}, {"title": "x", "body": "y", "level": 3}, {"title": "x", "body": "y", "level": ["warn"]},
        {"title": "\x00\x1b", "body": "y"},
    ):
        clock[0] += 60  # keep the rate limiter out of this test
        notify(sock, payload)
        ping(sock)
    assert n.shown == []
    ws.__exit__(None, None, None)


def test_control_characters_are_stripped_from_text(tmp_path):
    n, _, ws, sock = setup(tmp_path)
    notify(sock, {"title": "\x00\x1b[31mAlert", "body": "line1\nline2"})
    ping(sock)
    assert n.shown == [("[31mAlert", "line1line2", "info")]
    ws.__exit__(None, None, None)


def test_shell_looking_text_is_only_ever_passed_as_text(tmp_path):
    n, _, ws, sock = setup(tmp_path)
    notify(sock, {"title": "& calc.exe", "body": "$(whoami) | del *"})
    ping(sock)
    assert n.shown == [("& calc.exe", "$(whoami) | del *", "info")]
    ws.__exit__(None, None, None)


def test_flood_is_rate_limited_to_one_per_ten_seconds(tmp_path):
    n, clock, ws, sock = setup(tmp_path)
    notify(sock, {"title": "1", "body": "a"})
    ping(sock)  # a ping after each message makes the server read the clock before we move it
    clock[0] += 3
    notify(sock, {"title": "2", "body": "b"})
    ping(sock)
    clock[0] += 3
    notify(sock, {"title": "3", "body": "c"})
    ping(sock)
    assert [t for t, _, _ in n.shown] == ["1"]
    clock[0] += 5  # 11 s after the first
    notify(sock, {"title": "4", "body": "d"})
    ping(sock)
    assert [t for t, _, _ in n.shown] == ["1", "4"]
    ws.__exit__(None, None, None)


def test_unauthenticated_notify_closes_the_socket_without_a_toast(tmp_path):
    n = FakeNotifier()
    client, _ = build(tmp_path, notifier=n)
    with client.websocket_connect("/ws") as sock:
        notify(sock, {"title": "x", "body": "y"})
        expect_close(sock, 4401)
    assert n.shown == []


def test_without_a_notifier_the_message_is_ignored(tmp_path):
    client, new_token = build(tmp_path)
    ws, sock = login(client, new_token())
    notify(sock, {"title": "x", "body": "y"})
    ping(sock)
    ws.__exit__(None, None, None)
