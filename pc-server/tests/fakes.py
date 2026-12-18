"""Test doubles shared across server tests."""
import threading
from pathlib import Path


class FakeBackend:
    """Records every call; can block or raise to simulate slow/failing actions."""

    def __init__(self) -> None:
        self.calls: list[tuple] = []
        self.block: threading.Event | None = None
        self.started = threading.Event()
        self.raise_error: Exception | None = None

    def _record(self, *call) -> None:
        self.calls.append(call)
        self.started.set()
        if self.block is not None:
            self.block.wait(timeout=5)
        if self.raise_error is not None:
            raise self.raise_error

    def launch(self, path: str, args: list[str]) -> None:
        self._record("launch", path, args)

    def open_path(self, path: str) -> None:
        self._record("open_path", path)

    def run_script(self, script: Path) -> None:
        self._record("run_script", script)

    def hotkey(self, keys: list[str]) -> None:
        self._record("hotkey", keys)

    def media(self, key: str) -> None:
        self._record("media", key)

    def lock_pc(self) -> None:
        self._record("lock_pc")

    def toggle_mic_mute(self) -> None:
        self._record("toggle_mic_mute")
