"""Detects when long-running processes on the PC finish (e.g. a training run)."""
from __future__ import annotations

import logging
from dataclasses import dataclass
from typing import Callable

import psutil

from desk_server.config import WatchRule

log = logging.getLogger(__name__)


@dataclass(frozen=True)
class ProcInfo:
    pid: int
    name: str
    cmdline: str
    started: float  # epoch seconds


@dataclass(frozen=True)
class FinishedEvent:
    name: str
    pid: int | None
    runtime_sec: int

    def to_payload(self) -> dict:
        return {"name": self.name, "pid": self.pid, "runtimeSec": self.runtime_sec}


def psutil_lister() -> list[ProcInfo]:
    procs: list[ProcInfo] = []
    for p in psutil.process_iter(["pid", "name", "cmdline", "create_time"]):
        try:
            info = p.info
            procs.append(
                ProcInfo(info["pid"], info["name"] or "", " ".join(info["cmdline"] or []), info["create_time"] or 0.0)
            )
        except (psutil.NoSuchProcess, psutil.AccessDenied):
            continue
    return procs


class ProcessWatcher:
    def __init__(
        self,
        rules: list[WatchRule],
        lister: Callable[[], list[ProcInfo]],
        clock: Callable[[], float],
        min_runtime_s: float = 60.0,
    ) -> None:
        self._rules = rules
        self._lister = lister
        self._clock = clock
        self._min_runtime_s = min_runtime_s
        # (pid, started) identifies a process, so a reused pid is a different track
        self._tracked: dict[tuple[int, float], str] = {}

    def _rule_for(self, proc: ProcInfo) -> WatchRule | None:
        haystack = f"{proc.name} {proc.cmdline}".lower()
        return next((r for r in self._rules if r.match.lower() in haystack), None)

    def poll(self) -> list[FinishedEvent]:
        if not self._rules:
            return []
        alive: dict[tuple[int, float], str] = {}
        for proc in self._lister():
            rule = self._rule_for(proc)
            if rule:
                alive[(proc.pid, proc.started)] = rule.name
        events = []
        for (pid, started), name in self._tracked.items():
            if (pid, started) not in alive:
                runtime = self._clock() - started
                if runtime >= self._min_runtime_s:
                    events.append(FinishedEvent(name, pid, int(runtime)))
        self._tracked = alive
        return events


class GpuIdleDetector:
    """Fallback for jobs not on the watch list: sustained GPU load followed by idle means a job finished."""

    def __init__(self, high: int = 80, low: int = 5, sustain: int = 30, clock: Callable[[], float] = None) -> None:
        self._high, self._low, self._sustain, self._clock = high, low, sustain, clock
        self._busy_count = 0
        self._busy_since = 0.0

    def update(self, usage: int | None) -> FinishedEvent | None:
        if usage is None:
            return None
        if usage > self._high:
            if self._busy_count == 0:
                self._busy_since = self._clock()
            self._busy_count += 1
            return None
        if usage < self._low:
            event = None
            if self._busy_count >= self._sustain:
                event = FinishedEvent("GPU job", None, int(self._clock() - self._busy_since))
            self._busy_count = 0
            return event
        return None  # between thresholds: hold state
