"""Runs catalog actions through a platform backend.

The executor is the single choke point between the network and the OS: it
accepts an action id, looks it up in the catalog and calls one fixed backend
method. Nothing from the client is ever passed to the OS.
"""
from __future__ import annotations

import asyncio
import logging
from dataclasses import dataclass
from pathlib import Path
from typing import Protocol

from desk_server.config import (
    ActionCatalog,
    BuiltinAction,
    GroupAction,
    HotkeyAction,
    LaunchAction,
    MediaAction,
    OpenAction,
    ScriptAction,
)

log = logging.getLogger(__name__)


class PlatformBackend(Protocol):
    def launch(self, path: str, args: list[str]) -> None: ...
    def open_path(self, path: str) -> None: ...
    def run_script(self, script: Path) -> None: ...
    def hotkey(self, keys: list[str]) -> None: ...
    def media(self, key: str) -> None: ...
    def lock_pc(self) -> None: ...
    def toggle_mic_mute(self) -> None: ...


@dataclass(frozen=True)
class ActionResult:
    ok: bool
    error: str | None = None


class ActionExecutor:
    def __init__(self, catalog: ActionCatalog, backend: PlatformBackend, scripts_dir: Path) -> None:
        self._catalog = catalog
        self._backend = backend
        self._scripts_dir = Path(scripts_dir).resolve()
        self._in_flight: set[str] = set()

    @property
    def catalog(self) -> ActionCatalog:
        return self._catalog

    def _dispatch(self, action) -> None:
        b = self._backend
        if isinstance(action, GroupAction):
            for member in action.actions:
                self._dispatch(self._catalog.get(member))
        elif isinstance(action, BuiltinAction):
            b.lock_pc() if action.name == "lock_pc" else b.toggle_mic_mute()
        elif isinstance(action, MediaAction):
            b.media(action.key)
        elif isinstance(action, HotkeyAction):
            b.hotkey(action.keys)
        elif isinstance(action, OpenAction):
            b.open_path(action.path)
        elif isinstance(action, LaunchAction):
            b.launch(action.path, action.args)
        elif isinstance(action, ScriptAction):
            b.run_script((self._scripts_dir / action.file).resolve())
        else:  # pragma: no cover - the catalog only produces the types above
            raise TypeError(type(action))

    async def run(self, action_id: str) -> ActionResult:
        action = self._catalog.get(action_id)
        if action is None:
            return ActionResult(False, "unknown_action")
        if action_id in self._in_flight:
            return ActionResult(False, "busy")
        self._in_flight.add(action_id)
        try:
            await asyncio.to_thread(self._dispatch, action)
            return ActionResult(True, None)
        except Exception:  # never leak details (paths, stack traces) to the phone
            log.exception("action %s failed", action_id)
            return ActionResult(False, "execution_failed")
        finally:
            self._in_flight.discard(action_id)
