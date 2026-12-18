"""Process watcher and GPU-idle fallback, driven by scripted process lists and a fake clock."""
from desk_server.config import WatchRule
from desk_server.watcher import GpuIdleDetector, ProcessWatcher, ProcInfo

HOUR = 3600.0


class Clock:
    def __init__(self, t=0.0):
        self.t = t

    def __call__(self):
        return self.t


def make(rules=None, procs=None, min_runtime=60.0):
    clock = Clock(10_000.0)
    state = {"procs": procs or []}
    watcher = ProcessWatcher(
        rules or [WatchRule("Training", "train.py")], lambda: list(state["procs"]), clock, min_runtime_s=min_runtime
    )
    return watcher, state, clock


def proc(pid=1, name="python.exe", cmd="python train.py --epochs 9", started=10_000.0):
    return ProcInfo(pid=pid, name=name, cmdline=cmd, started=started)


def test_event_when_matching_process_exits_after_long_run():
    w, state, clock = make(procs=[proc(started=10_000.0 - 4 * HOUR)])
    assert w.poll() == []
    state["procs"] = []
    events = w.poll()
    assert len(events) == 1
    assert events[0].name == "Training"
    assert events[0].pid == 1
    assert events[0].runtime_sec == 4 * HOUR
    assert events[0].to_payload() == {"name": "Training", "pid": 1, "runtimeSec": 14400}


def test_matches_name_and_cmdline_case_insensitively():
    w, state, clock = make(rules=[WatchRule("Render", "BLENDER")], procs=[proc(7, "blender.exe", "", 0.0)])
    w.poll()
    state["procs"] = []
    assert [e.name for e in w.poll()] == ["Render"]
    w2, s2, _ = make(rules=[WatchRule("T", "TRAIN.PY")], procs=[proc(started=0.0)])
    w2.poll()
    s2["procs"] = []
    assert len(w2.poll()) == 1


def test_same_pid_never_fires_twice():
    w, state, _ = make(procs=[proc(started=0.0)])
    w.poll()
    state["procs"] = []
    assert len(w.poll()) == 1
    assert w.poll() == []


def test_short_lived_process_is_ignored():
    w, state, clock = make(procs=[proc(started=10_000.0 - 10)])
    w.poll()
    state["procs"] = []
    assert w.poll() == []


def test_non_matching_processes_ignored():
    w, state, _ = make(procs=[proc(2, "chrome.exe", "chrome.exe --type=gpu", 0.0)])
    w.poll()
    state["procs"] = []
    assert w.poll() == []


def test_pid_reuse_by_other_process_is_a_new_track():
    w, state, clock = make(procs=[proc(5, started=0.0)])
    w.poll()
    state["procs"] = [proc(5, "notepad.exe", "notepad.exe", 9_990.0)]
    events = w.poll()
    assert len(events) == 1  # the original train.py ended; notepad is not watched
    state["procs"] = []
    assert w.poll() == []


def test_process_exiting_with_nobody_listening_does_not_crash():
    w, state, _ = make(procs=[proc(started=0.0)])
    w.poll()
    state["procs"] = []
    w.poll()
    state["procs"] = [proc(started=0.0)]
    assert w.poll() == []


def test_idle_detector_fires_after_sustained_load_then_idle():
    clock = Clock(0.0)
    d = GpuIdleDetector(high=80, low=5, sustain=3, clock=clock)
    fired = []
    for usage in [90, 95, 99, 98, 2]:
        clock.t += 10
        fired.append(d.update(usage))
    assert fired[:4] == [None] * 4
    assert fired[4].name == "GPU job"
    assert fired[4].pid is None
    assert fired[4].runtime_sec == 40


def test_idle_detector_ignores_brief_spike_and_none():
    d = GpuIdleDetector(high=80, low=5, sustain=3, clock=Clock())
    assert [d.update(u) for u in [95, 2, 90, 92, None, 1]] == [None] * 6


def test_idle_detector_fires_once():
    d = GpuIdleDetector(high=80, low=5, sustain=2, clock=Clock())
    results = [d.update(u) for u in [90, 90, 1, 1, 1]]
    assert sum(r is not None for r in results) == 1
