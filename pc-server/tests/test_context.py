"""The "Auto" section: keys for the program in front, and the music that is playing."""
import json

import pytest

from desk_server.config import ConfigError, load_catalog, load_profiles
from desk_server.protocol import make
from test_app import hello
from test_stream import build

PROFILES = """
profiles:
  - name: VS Code
    processes: [Code.exe]
    actions:
      - {id: code_save, label: Save, icon: script, category: auto, type: hotkey, keys: [ctrl, s]}
"""


class FakeMedia:
    def __init__(self):
        self.commands: list[str] = []
        self.now = {"title": "Song", "artist": "Band", "playing": True, "art": "aGk="}

    async def read(self):
        return self.now

    async def control(self, command):
        self.commands.append(command)


def profiles_from(tmp_path, text=PROFILES):
    cfg = tmp_path / "profiles.yaml"
    cfg.write_text("actions: []\n" + text, encoding="utf-8")
    return load_profiles(cfg)


def connect(tmp_path, ws_client, token):
    ws = ws_client.websocket_connect("/ws")
    return ws


def read_type(ws, wanted):
    for _ in range(6):
        msg = json.loads(ws.receive_text())
        if msg["type"] == wanted:
            return msg["payload"]
    raise AssertionError(f"no {wanted}")


def test_profile_keys_can_run_but_are_not_on_the_main_deck(tmp_path):
    cfg = tmp_path / "actions.yaml"
    cfg.write_text("actions: []\n" + PROFILES, encoding="utf-8")
    catalog = load_catalog(cfg, tmp_path)
    assert catalog.get("code_save") is not None
    assert catalog.public_view() == []


def test_profile_ids_may_not_repeat_a_deck_id(tmp_path):
    cfg = tmp_path / "actions.yaml"
    cfg.write_text(
        "actions:\n  - {id: code_save, label: X, icon: app, category: a, type: media, key: next}\n" + PROFILES,
        encoding="utf-8",
    )
    with pytest.raises(ConfigError):
        load_catalog(cfg, tmp_path)


def test_subscriber_gets_the_front_program_and_the_song(tmp_path):
    client, new_token = build(
        tmp_path, profiles=profiles_from(tmp_path), media=FakeMedia(),
        foreground=lambda: "code.exe", context_interval_s=0.02,
    )
    with client.websocket_connect("/ws") as ws:
        ws.send_text(hello(new_token()))
        ws.send_text(make("context.subscribe"))
        context = read_type(ws, "context.update")
        assert context["app"] == "VS Code"
        assert context["actions"] == [
            {"id": "code_save", "label": "Save", "icon": "script", "category": "auto", "confirm": False}
        ]
        assert read_type(ws, "media.update")["title"] == "Song"


def test_unknown_program_has_no_keys(tmp_path):
    client, new_token = build(
        tmp_path, profiles=profiles_from(tmp_path), foreground=lambda: "secret.exe", context_interval_s=0.02,
    )
    with client.websocket_connect("/ws") as ws:
        ws.send_text(hello(new_token()))
        ws.send_text(make("context.subscribe"))
        assert read_type(ws, "context.update") == {"app": None, "actions": []}


def test_only_known_media_commands_are_passed_on(tmp_path):
    media = FakeMedia()
    client, new_token = build(tmp_path, media=media)
    with client.websocket_connect("/ws") as ws:
        ws.send_text(hello(new_token()))
        ws.send_text(make("media.control", {"command": "format_disk"}))
        ws.send_text(make("media.control", {"command": "next"}))
        ws.send_text(make("ping"))
        read_type(ws, "pong")
    assert media.commands == ["next"]
