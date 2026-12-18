"""Windows implementation of PlatformBackend.

Everything here takes arguments that were already validated by the catalog;
nothing is ever executed through a shell string.
"""
from __future__ import annotations

import ctypes
import os
import subprocess
import sys
from ctypes import wintypes
from pathlib import Path

# ---- virtual key tables ---------------------------------------------------
_NAMED_VK = {
    "win": 0x5B, "ctrl": 0x11, "shift": 0x10, "alt": 0x12,
    "left": 0x25, "up": 0x26, "right": 0x27, "down": 0x28,
    "tab": 0x09, "enter": 0x0D, "esc": 0x1B, "space": 0x20,
}
MEDIA_VK = {
    "play_pause": 0xB3, "next": 0xB0, "prev": 0xB1,
    "volume_up": 0xAF, "volume_down": 0xAE, "mute": 0xAD,
}
_EXTENDED = {0x25, 0x26, 0x27, 0x28, 0x5B, 0xB3, 0xB0, 0xB1, 0xAF, 0xAE, 0xAD}


def vk_for(name: str) -> int:
    """Virtual-key code for a key name (case-insensitive); KeyError if unknown."""
    key = name.strip().lower()
    if key in _NAMED_VK:
        return _NAMED_VK[key]
    if len(key) == 1 and key.isalnum():
        return ord(key.upper())
    if key.startswith("f") and key[1:].isdigit() and 1 <= int(key[1:]) <= 12:
        return 0x70 + int(key[1:]) - 1
    raise KeyError(f"unknown key: {name!r}")


def build_script_command(script: Path) -> list[str]:
    """Interpreter command line for an allowed script (no shell string)."""
    suffix = script.suffix.lower()
    if suffix == ".bat" or suffix == ".cmd":
        return ["cmd.exe", "/c", str(script)]
    if suffix == ".ps1":
        return ["powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", str(script)]
    if suffix == ".py":
        return [sys.executable, str(script)]
    raise ValueError(f"unsupported script type: {suffix!r}")


# ---- SendInput ------------------------------------------------------------
_INPUT_KEYBOARD = 1
_KEYEVENTF_EXTENDEDKEY = 0x0001
_KEYEVENTF_KEYUP = 0x0002


class _KEYBDINPUT(ctypes.Structure):
    _fields_ = [
        ("wVk", wintypes.WORD), ("wScan", wintypes.WORD), ("dwFlags", wintypes.DWORD),
        ("time", wintypes.DWORD), ("dwExtraInfo", ctypes.c_void_p),
    ]


class _MOUSEINPUT(ctypes.Structure):  # only present to give the union its real size
    _fields_ = [
        ("dx", wintypes.LONG), ("dy", wintypes.LONG), ("mouseData", wintypes.DWORD),
        ("dwFlags", wintypes.DWORD), ("time", wintypes.DWORD), ("dwExtraInfo", ctypes.c_void_p),
    ]


class _INPUTUNION(ctypes.Union):
    _fields_ = [("ki", _KEYBDINPUT), ("mi", _MOUSEINPUT)]


class _INPUT(ctypes.Structure):
    _fields_ = [("type", wintypes.DWORD), ("u", _INPUTUNION)]


def _send_keys(vks: list[int]) -> None:
    """Press keys in order, then release in reverse (a chord)."""
    events = []
    for vk in vks:
        flags = _KEYEVENTF_EXTENDEDKEY if vk in _EXTENDED else 0
        events.append((vk, flags))
    for vk in reversed(vks):
        flags = (_KEYEVENTF_EXTENDEDKEY if vk in _EXTENDED else 0) | _KEYEVENTF_KEYUP
        events.append((vk, flags))
    inputs = (_INPUT * len(events))()
    for i, (vk, flags) in enumerate(events):
        inputs[i].type = _INPUT_KEYBOARD
        inputs[i].u.ki = _KEYBDINPUT(vk, 0, flags, 0, None)
    sent = ctypes.windll.user32.SendInput(len(events), inputs, ctypes.sizeof(_INPUT))
    if sent != len(events):
        raise OSError(f"SendInput injected {sent}/{len(events)} events")


class WindowsBackend:
    def launch(self, path: str, args: list[str]) -> None:
        subprocess.Popen([path, *args], close_fds=True)

    def open_path(self, path: str) -> None:
        os.startfile(path)  # type: ignore[attr-defined]  # Windows only

    def run_script(self, script: Path) -> None:
        subprocess.Popen(build_script_command(script), cwd=script.parent, close_fds=True)

    def hotkey(self, keys: list[str]) -> None:
        _send_keys([vk_for(k) for k in keys])

    def media(self, key: str) -> None:
        _send_keys([MEDIA_VK[key]])

    def lock_pc(self) -> None:
        if not ctypes.windll.user32.LockWorkStation():
            raise OSError("LockWorkStation failed")

    def toggle_mic_mute(self) -> None:
        # Imported lazily: pycaw/comtypes are Windows-only and slow to import.
        import comtypes
        from pycaw.utils import AudioUtilities

        comtypes.CoInitialize()  # executor runs backend calls on worker threads
        try:
            volume = AudioUtilities.CreateDevice(AudioUtilities.GetMicrophone()).EndpointVolume
            volume.SetMute(0 if volume.GetMute() else 1, None)
        finally:
            comtypes.CoUninitialize()
