"""Windows toast notifications requested by the phone (`notify.show`).

Only plain text ever reaches the toast: it is sanitised, length-capped and rate limited, and nothing here
builds a command from it.
"""
from __future__ import annotations

import logging
import time
import unicodedata
from typing import Callable, Protocol

log = logging.getLogger(__name__)

MAX_TITLE = 64
MAX_BODY = 200
LEVELS = frozenset({"info", "warn"})


class Notifier(Protocol):
    def show(self, title: str, body: str, level: str) -> None: ...


def sanitize(text: object, max_len: int) -> str | None:
    """Plain, trimmed, control-character-free text of at most `max_len` chars, or None if unusable."""
    if not isinstance(text, str):
        return None
    cleaned = "".join(ch for ch in text if not unicodedata.category(ch).startswith("C")).strip()
    if not cleaned:
        return None
    if len(cleaned) > max_len:
        cleaned = cleaned[: max_len - 1].rstrip() + "…"
    return cleaned


class RateLimiter:
    """Allows one event per `min_interval_s`; a refused attempt does not extend the window."""

    def __init__(self, min_interval_s: float, clock: Callable[[], float] = time.monotonic) -> None:
        self._min = min_interval_s
        self._clock = clock
        self._last: float | None = None

    def allow(self) -> bool:
        now = self._clock()
        if self._last is not None and now - self._last < self._min:
            return False
        self._last = now
        return True


class WindowsToastNotifier:
    """Shows a toast through the `windows-toasts` package. Never raises: a failed toast is only logged."""

    def __init__(self) -> None:
        self._toaster = None
        try:
            from windows_toasts import WindowsToaster

            self._toaster = WindowsToaster("Desk Companion")
        except Exception:  # missing package / non-Windows: the coach still works, just without PC toasts
            log.warning("windows-toasts unavailable; PC notifications disabled", exc_info=True)

    def show(self, title: str, body: str, level: str) -> None:
        if self._toaster is None:
            return
        try:
            from windows_toasts import Toast

            toast = Toast()
            toast.text_fields = [title, body]
            self._toaster.show_toast(toast)
        except Exception:
            log.exception("could not show toast")
