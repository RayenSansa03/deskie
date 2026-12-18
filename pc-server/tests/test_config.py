"""Tests for the action catalog loader (security-critical: validates what the phone may trigger)."""
from pathlib import Path

import pytest

from desk_server.config import WatchRule, load_watchlist, ConfigError, load_catalog

VALID = """
actions:
  - {id: lock_pc, label: Lock PC, icon: lock, category: system, confirm: true, type: builtin, name: lock_pc}
  - {id: mute_mic, label: Mute mic, icon: mic_off, category: audio, type: builtin, name: mic_mute_toggle}
  - {id: play_pause, label: Play/Pause, icon: play, category: media, type: media, key: play_pause}
  - {id: next_desktop, label: Next desktop, icon: desktop, category: system, type: hotkey, keys: [win, ctrl, right]}
  - {id: docs, label: Documents, icon: folder, category: files, type: open, path: 'C:\\Users\\me\\Documents'}
  - {id: notepad, label: Notepad, icon: app, category: apps, type: launch, path: 'C:\\Windows\\notepad.exe', args: ['a.txt']}
  - {id: backup, label: Backup, icon: script, category: tools, type: script, file: backup.bat}
"""


@pytest.fixture
def scripts_dir(tmp_path: Path) -> Path:
    d = tmp_path / "scripts"
    d.mkdir()
    (d / "backup.bat").write_text("@echo off\n")
    return d


def write(tmp_path: Path, text: str) -> Path:
    p = tmp_path / "actions.yaml"
    p.write_text(text, encoding="utf-8")
    return p


def test_loads_valid_catalog(tmp_path, scripts_dir):
    catalog = load_catalog(write(tmp_path, VALID), scripts_dir)

    assert catalog.get("lock_pc").type == "builtin"
    assert catalog.get("nope") is None
    view = catalog.public_view()
    assert [a["id"] for a in view][:2] == ["lock_pc", "mute_mic"]
    assert view[0] == {"id": "lock_pc", "label": "Lock PC", "icon": "lock", "category": "system", "confirm": True}
    for entry in view:
        assert set(entry) == {"id", "label", "icon", "category", "confirm"}


def test_duplicate_id_rejected(tmp_path, scripts_dir):
    text = """
actions:
  - {id: a, label: A, icon: x, category: c, type: media, key: mute}
  - {id: a, label: B, icon: x, category: c, type: media, key: next}
"""
    with pytest.raises(ConfigError, match="duplicate"):
        load_catalog(write(tmp_path, text), scripts_dir)


def test_unknown_type_rejected(tmp_path, scripts_dir):
    text = "actions:\n  - {id: a, label: A, icon: x, category: c, type: shell, command: 'del *'}\n"
    with pytest.raises(ConfigError):
        load_catalog(write(tmp_path, text), scripts_dir)


@pytest.mark.parametrize("bad", ["..\\\\..\\\\evil.bat", "C:\\\\evil.bat", "sub/../../x.bat", "/etc/passwd"])
def test_script_path_traversal_rejected(tmp_path, scripts_dir, bad):
    text = f"actions:\n  - {{id: a, label: A, icon: x, category: c, type: script, file: '{bad}'}}\n"
    with pytest.raises(ConfigError):
        load_catalog(write(tmp_path, text), scripts_dir)


def test_script_must_exist_in_scripts_dir(tmp_path, scripts_dir):
    text = "actions:\n  - {id: a, label: A, icon: x, category: c, type: script, file: missing.bat}\n"
    with pytest.raises(ConfigError, match="not found"):
        load_catalog(write(tmp_path, text), scripts_dir)


def test_malformed_yaml_gives_config_error(tmp_path, scripts_dir):
    with pytest.raises(ConfigError):
        load_catalog(write(tmp_path, "actions: [unclosed"), scripts_dir)


def test_missing_file_gives_config_error(tmp_path, scripts_dir):
    with pytest.raises(ConfigError):
        load_catalog(tmp_path / "nope.yaml", scripts_dir)


def test_version_changes_with_content(tmp_path, scripts_dir):
    p = write(tmp_path, VALID)
    v1 = load_catalog(p, scripts_dir).version
    assert load_catalog(p, scripts_dir).version == v1  # stable
    p.write_text(VALID.replace("Lock PC", "Lock it"), encoding="utf-8")
    assert load_catalog(p, scripts_dir).version != v1


def test_shipped_example_config_loads():
    root = Path(__file__).resolve().parent.parent
    catalog = load_catalog(root / "actions.example.yaml", root / "scripts")
    types = {a.type for a in (catalog.get(i["id"]) for i in catalog.public_view())}
    assert types == {"launch", "open", "script", "hotkey", "media", "builtin"}


def test_version_fits_signed_32_bit(tmp_path, scripts_dir):
    # The Android client reads catalogVersion as a signed Int; unsigned hashes >= 2**31 would break it.
    for i in range(40):
        p = write(tmp_path, VALID.replace("Lock PC", f"Lock {i}"))
        assert 0 <= load_catalog(p, scripts_dir).version < 2**31


def _write(tmp_path, text):
    f = tmp_path / "actions.yaml"
    f.write_text(text, encoding="utf-8")
    return f


def test_catalog_ignores_watch_section_and_watchlist_loads(tmp_path):
    f = _write(tmp_path, """
actions:
  - {id: lock_pc, label: Lock, icon: lock, category: system, type: builtin, name: lock_pc}
watch:
  - {name: Training, match: train.py}
""")
    assert load_catalog(f, tmp_path).get("lock_pc") is not None
    assert load_watchlist(f) == [WatchRule("Training", "train.py")]


def test_watchlist_absent_is_empty(tmp_path):
    f = _write(tmp_path, "actions: []\n")
    assert load_watchlist(f) == []


@pytest.mark.parametrize("entry", ["{name: X, match: ''}", "{name: '', match: x}", "{name: X, match: x, extra: 1}", "{name: X}", "just-a-string"])
def test_watchlist_rejects_invalid_entries(tmp_path, entry):
    f = _write(tmp_path, f"actions: []\nwatch:\n  - {entry}\n")
    with pytest.raises(ConfigError):
        load_watchlist(f)
