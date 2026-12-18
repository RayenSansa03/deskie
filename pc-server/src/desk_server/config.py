"""Action catalog: the only things the phone is ever allowed to trigger.

The catalog is loaded from a YAML file at startup. Every entry has a fixed,
typed shape; there is deliberately no "run this command string" action.
"""
from __future__ import annotations

import hashlib
from dataclasses import dataclass
from pathlib import Path, PurePosixPath, PureWindowsPath
from typing import Annotated, Literal, Union

import yaml
from pydantic import BaseModel, ConfigDict, Field, TypeAdapter, ValidationError


class ConfigError(Exception):
    """Raised when actions.yaml is missing, malformed or unsafe."""


class _ActionBase(BaseModel):
    model_config = ConfigDict(extra="forbid")

    id: str = Field(min_length=1)
    label: str
    icon: str
    category: str
    confirm: bool = False


class LaunchAction(_ActionBase):
    type: Literal["launch"]
    path: str
    args: list[str] = []


class OpenAction(_ActionBase):
    type: Literal["open"]
    path: str


class ScriptAction(_ActionBase):
    type: Literal["script"]
    file: str  # relative to the allowed scripts directory


class HotkeyAction(_ActionBase):
    type: Literal["hotkey"]
    keys: list[str] = Field(min_length=1)


class MediaAction(_ActionBase):
    type: Literal["media"]
    key: Literal["play_pause", "next", "prev", "volume_up", "volume_down", "mute"]


class BuiltinAction(_ActionBase):
    type: Literal["builtin"]
    name: Literal["lock_pc", "mic_mute_toggle"]


class GroupAction(_ActionBase):
    """Several other actions with one tap, such as opening every tool at once."""

    type: Literal["group"]
    actions: list[str] = Field(min_length=1, max_length=8)


ActionDef = Annotated[
    Union[LaunchAction, OpenAction, ScriptAction, HotkeyAction, MediaAction, BuiltinAction, GroupAction],
    Field(discriminator="type"),
]
_action_adapter: TypeAdapter = TypeAdapter(ActionDef)


@dataclass(frozen=True)
class Profile:
    """Keys shown while one of [processes] is the program in front on the PC."""

    name: str
    processes: tuple[str, ...]  # lower case
    actions: tuple[ActionDef, ...]

    def public_actions(self) -> list[dict]:
        return [_public(a) for a in self.actions]


def _public(a: ActionDef) -> dict:
    """What clients may see: never paths, keys or script names."""
    return {"id": a.id, "label": a.label, "icon": a.icon, "category": a.category, "confirm": a.confirm}


class ActionCatalog:
    """Immutable lookup of validated actions. [hidden] ones can run but are not on the main deck."""

    def __init__(self, actions: list[ActionDef], version: int, hidden: list[ActionDef] | None = None) -> None:
        self._actions = list(actions)
        self._by_id = {a.id: a for a in [*actions, *(hidden or [])]}
        self.version = version

    def get(self, action_id: str) -> ActionDef | None:
        return self._by_id.get(action_id)

    def public_view(self) -> list[dict]:
        return [_public(a) for a in self._actions]


def _validate_script(action: ScriptAction, scripts_dir: Path) -> None:
    """Reject anything that is not a plain file name inside scripts_dir."""
    for flavour in (PureWindowsPath, PurePosixPath):
        p = flavour(action.file)
        if p.is_absolute() or getattr(p, "drive", "") or getattr(p, "root", "") or ".." in p.parts:
            raise ConfigError(f"action '{action.id}': script path must stay inside scripts/: {action.file!r}")
    resolved = (scripts_dir / action.file).resolve()
    if not resolved.is_relative_to(scripts_dir.resolve()):
        raise ConfigError(f"action '{action.id}': script path escapes scripts/: {action.file!r}")
    if not resolved.is_file():
        raise ConfigError(f"action '{action.id}': script not found: {action.file!r}")


def load_catalog(path: Path, scripts_dir: Path) -> ActionCatalog:
    try:
        raw = Path(path).read_bytes()
    except OSError as exc:
        raise ConfigError(f"cannot read {path}: {exc}") from exc
    try:
        data = yaml.safe_load(raw)
    except yaml.YAMLError as exc:
        raise ConfigError(f"{path} is not valid YAML: {exc}") from exc
    if not isinstance(data, dict) or not isinstance(data.get("actions"), list):
        raise ConfigError(f"{path} must contain a top-level 'actions' list")

    actions: list[ActionDef] = []
    seen: set[str] = set()
    for index, entry in enumerate(data["actions"]):
        try:
            action = _action_adapter.validate_python(entry)
        except ValidationError as exc:
            raise ConfigError(f"actions[{index}] is invalid: {exc}") from exc
        if action.id in seen:
            raise ConfigError(f"duplicate action id: {action.id!r}")
        seen.add(action.id)
        if isinstance(action, ScriptAction):
            _validate_script(action, scripts_dir)
        actions.append(action)

    hidden: list[ActionDef] = []
    for profile in _parse_profiles(data, path):
        for action in profile.actions:
            if action.id in seen:
                raise ConfigError(f"duplicate action id: {action.id!r}")
            seen.add(action.id)
            if isinstance(action, ScriptAction):
                _validate_script(action, scripts_dir)
            hidden.append(action)

    project = _parse_project(data, path)
    for action in project.actions if project else ():
        if action.id in seen:
            raise ConfigError(f"duplicate action id: {action.id!r}")
        seen.add(action.id)
        if isinstance(action, ScriptAction):
            _validate_script(action, scripts_dir)
        hidden.append(action)

    by_id = {a.id: a for a in [*actions, *hidden]}
    for action in by_id.values():
        if not isinstance(action, GroupAction):
            continue
        for member in action.actions:
            # A group of groups could loop; a confirmed action must not run without its dialog.
            target = by_id.get(member)
            if target is None or isinstance(target, GroupAction) or target.confirm:
                raise ConfigError(f"group '{action.id}' cannot include {member!r}")

    # 31 bits: the phone decodes this as a signed 32-bit Int.
    version = int.from_bytes(hashlib.sha256(raw).digest()[:4], "big") & 0x7FFFFFFF
    return ActionCatalog(actions, version, hidden)


@dataclass(frozen=True)
class WatchRule:
    """A long-running process to alert about: `match` is a case-insensitive substring of its name or command line."""

    name: str
    match: str


class _WatchEntry(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: str = Field(min_length=1, max_length=64)
    match: str = Field(min_length=1)


def load_watchlist(path: Path) -> list[WatchRule]:
    """Read the optional top-level `watch:` list; absent means nothing is watched."""
    try:
        data = yaml.safe_load(Path(path).read_bytes())
    except (OSError, yaml.YAMLError) as exc:
        raise ConfigError(f"cannot read {path}: {exc}") from exc
    entries = data.get("watch") if isinstance(data, dict) else None
    if entries is None:
        return []
    if not isinstance(entries, list):
        raise ConfigError("'watch' must be a list")
    rules: list[WatchRule] = []
    for index, entry in enumerate(entries):
        try:
            parsed = _WatchEntry.model_validate(entry)
        except ValidationError as exc:
            raise ConfigError(f"watch[{index}] is invalid: {exc}") from exc
        rules.append(WatchRule(parsed.name, parsed.match))
    return rules


class _ProfileEntry(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: str = Field(min_length=1, max_length=40)
    processes: list[str] = Field(min_length=1)
    actions: list[ActionDef] = Field(min_length=1)


def _parse_profiles(data: dict, path: Path) -> list[Profile]:
    entries = data.get("profiles")
    if entries is None:
        return []
    if not isinstance(entries, list):
        raise ConfigError(f"{path}: 'profiles' must be a list")
    profiles: list[Profile] = []
    for index, entry in enumerate(entries):
        try:
            parsed = _ProfileEntry.model_validate(entry)
        except ValidationError as exc:
            raise ConfigError(f"profiles[{index}] is invalid: {exc}") from exc
        processes = tuple(x.lower() for x in parsed.processes)
        profiles.append(Profile(parsed.name, processes, tuple(parsed.actions)))
    return profiles


def load_profiles(path: Path) -> list[Profile]:
    """Read the optional top-level `profiles:` list."""
    try:
        data = yaml.safe_load(Path(path).read_bytes())
    except (OSError, yaml.YAMLError) as exc:
        raise ConfigError(f"cannot read {path}: {exc}") from exc
    return _parse_profiles(data, path) if isinstance(data, dict) else []


@dataclass(frozen=True)
class Project:
    """The repository the Project tab watches, and its launch keys."""

    name: str
    path: Path
    actions: tuple[ActionDef, ...]

    def public_actions(self) -> list[dict]:
        return [_public(a) for a in self.actions]


class _ProjectEntry(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: str = Field(min_length=1, max_length=40)
    path: str = Field(min_length=1)
    actions: list[ActionDef] = []


def _parse_project(data: dict, path: Path) -> Project | None:
    entry = data.get("project")
    if entry is None:
        return None
    try:
        parsed = _ProjectEntry.model_validate(entry)
    except ValidationError as exc:
        raise ConfigError(f"{path}: 'project' is invalid: {exc}") from exc
    return Project(parsed.name, Path(parsed.path), tuple(parsed.actions))


def load_project(path: Path) -> Project | None:
    """Read the optional top-level `project:` entry."""
    try:
        data = yaml.safe_load(Path(path).read_bytes())
    except (OSError, yaml.YAMLError) as exc:
        raise ConfigError(f"cannot read {path}: {exc}") from exc
    return _parse_project(data, path) if isinstance(data, dict) else None
