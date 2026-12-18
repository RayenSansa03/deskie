"""Pure-logic tests for the Windows backend (no real OS calls)."""
import sys

import pytest

from desk_server.backend_windows import MEDIA_VK, build_script_command, vk_for


def test_vk_mapping_covers_win_ctrl_arrows_and_media_keys():
    assert vk_for("win") == 0x5B
    assert vk_for("CTRL") == 0x11  # case-insensitive
    assert vk_for("left") == 0x25 and vk_for("right") == 0x27
    assert vk_for("d") == ord("D")
    assert vk_for("f5") == 0x74
    assert MEDIA_VK == {
        "play_pause": 0xB3, "next": 0xB0, "prev": 0xB1,
        "volume_up": 0xAF, "volume_down": 0xAE, "mute": 0xAD,
    }


def test_unknown_key_raises():
    with pytest.raises(KeyError):
        vk_for("banana")


def test_script_command_by_suffix(tmp_path):
    bat, ps1, py = tmp_path / "a.bat", tmp_path / "b.ps1", tmp_path / "c.py"
    assert build_script_command(bat) == ["cmd.exe", "/c", str(bat)]
    assert build_script_command(ps1)[:4] == ["powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass"]
    assert build_script_command(ps1)[-1] == str(ps1)
    assert build_script_command(py) == [sys.executable, str(py)]


def test_script_command_rejects_unknown_suffix(tmp_path):
    with pytest.raises(ValueError):
        build_script_command(tmp_path / "x.exe")
