"""The executor must run only catalog actions and never leak failure details."""
import asyncio
import threading

from desk_server.config import load_catalog
from desk_server.executor import ActionExecutor
from fakes import FakeBackend

CATALOG = """
actions:
  - {id: lock_pc, label: Lock, icon: lock, category: s, type: builtin, name: lock_pc}
  - {id: mute, label: Mute, icon: mic, category: s, type: builtin, name: mic_mute_toggle}
  - {id: pp, label: PP, icon: p, category: m, type: media, key: play_pause}
  - {id: dn, label: DN, icon: d, category: s, type: hotkey, keys: [win, ctrl, right]}
  - {id: docs, label: Docs, icon: f, category: f, type: open, path: 'C:\\Docs'}
  - {id: np, label: NP, icon: a, category: a, type: launch, path: 'C:\\np.exe', args: [x]}
  - {id: sc, label: SC, icon: s, category: t, type: script, file: go.bat}
"""


def make(tmp_path):
    scripts = tmp_path / "scripts"
    scripts.mkdir()
    (scripts / "go.bat").write_text("@echo off\n")
    cfg = tmp_path / "a.yaml"
    cfg.write_text(CATALOG, encoding="utf-8")
    backend = FakeBackend()
    return ActionExecutor(load_catalog(cfg, scripts), backend, scripts), backend, scripts


def test_dispatches_each_type_to_backend(tmp_path):
    executor, backend, scripts = make(tmp_path)

    async def go():
        return [await executor.run(i) for i in ("lock_pc", "mute", "pp", "dn", "docs", "np", "sc")]

    results = asyncio.run(go())

    assert all(r.ok and r.error is None for r in results)
    assert backend.calls == [
        ("lock_pc",),
        ("toggle_mic_mute",),
        ("media", "play_pause"),
        ("hotkey", ["win", "ctrl", "right"]),
        ("open_path", "C:\\Docs"),
        ("launch", "C:\\np.exe", ["x"]),
        ("run_script", (scripts / "go.bat").resolve()),
    ]


def test_unknown_action_returns_error_and_no_backend_call(tmp_path):
    executor, backend, _ = make(tmp_path)
    result = asyncio.run(executor.run("format_c"))
    assert (result.ok, result.error) == (False, "unknown_action")
    assert backend.calls == []


def test_backend_exception_returns_execution_failed_without_details(tmp_path):
    executor, backend, _ = make(tmp_path)
    backend.raise_error = RuntimeError("secret C:\\path leaked")
    result = asyncio.run(executor.run("lock_pc"))
    assert (result.ok, result.error) == (False, "execution_failed")


def test_one_in_flight_per_action(tmp_path):
    executor, backend, _ = make(tmp_path)
    backend.block = threading.Event()

    async def go():
        first = asyncio.create_task(executor.run("lock_pc"))
        await asyncio.to_thread(backend.started.wait, 2)
        second = await executor.run("lock_pc")
        other = asyncio.create_task(executor.run("pp"))  # a different action is not blocked
        backend.block.set()
        return second, await first, await other

    second, first, other = asyncio.run(go())
    assert (second.ok, second.error) == (False, "busy")
    assert first.ok and other.ok
    assert backend.calls.count(("lock_pc",)) == 1
