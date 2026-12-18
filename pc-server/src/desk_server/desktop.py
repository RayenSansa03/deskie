"""Which program is in front on the PC: its executable name only, never window titles."""
from __future__ import annotations

import ctypes
from ctypes import wintypes

import psutil


def foreground_process() -> str | None:
    """Lower-case executable name of the focused window's program, or None."""
    user32 = ctypes.windll.user32
    hwnd = user32.GetForegroundWindow()
    if not hwnd:
        return None
    pid = wintypes.DWORD()
    user32.GetWindowThreadProcessId(wintypes.HWND(hwnd), ctypes.byref(pid))
    try:
        return psutil.Process(pid.value).name().lower()
    except (psutil.Error, ValueError):
        return None
