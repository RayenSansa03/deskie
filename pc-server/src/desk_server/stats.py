"""PC stats for the phone's Focus screen: CPU and RAM via psutil, NVIDIA GPU via NVML.

Everything that can fail on a machine without an NVIDIA GPU is contained here:
the sampler always produces a payload, with ``gpu`` set to ``None`` when NVML
is unavailable.
"""
from __future__ import annotations

import logging
import time
from dataclasses import dataclass
from typing import Callable, Protocol

import psutil

log = logging.getLogger(__name__)

_GB = 1024**3
_INIT_RETRY_S = 30.0


@dataclass(frozen=True)
class GpuSample:
    usage: int
    mem_used_gb: float
    mem_total_gb: float
    temp_c: int | None


class GpuReader(Protocol):
    def read(self) -> GpuSample | None: ...


class NvmlGpuReader:
    """Reads GPU 0 through NVML; returns None instead of raising when that is impossible."""

    def __init__(self, clock: Callable[[], float] = time.monotonic) -> None:
        self._clock = clock
        self._nvml = None
        self._handle = None
        self._next_init_at = 0.0

    def _ensure_init(self) -> bool:
        if self._handle is not None:
            return True
        if self._clock() < self._next_init_at:
            return False
        try:
            import pynvml  # nvidia-ml-py; needs the NVIDIA driver at runtime

            pynvml.nvmlInit()
            self._handle = pynvml.nvmlDeviceGetHandleByIndex(0)
            self._nvml = pynvml
            return True
        except Exception as exc:  # ImportError, NVMLError, OSError from a missing driver DLL
            log.info("GPU stats unavailable: %s", exc)
            self._next_init_at = self._clock() + _INIT_RETRY_S
            return False

    def read(self) -> GpuSample | None:
        if not self._ensure_init():
            return None
        nvml = self._nvml
        try:
            util = nvml.nvmlDeviceGetUtilizationRates(self._handle)
            mem = nvml.nvmlDeviceGetMemoryInfo(self._handle)
            try:
                temp: int | None = int(nvml.nvmlDeviceGetTemperature(self._handle, nvml.NVML_TEMPERATURE_GPU))
            except nvml.NVMLError:
                temp = None
            return GpuSample(int(util.gpu), round(mem.used / _GB, 1), round(mem.total / _GB, 1), temp)
        except nvml.NVMLError as exc:
            log.warning("NVML read failed: %s", exc)
            return None


def _clamp_pct(value: float) -> int:
    return max(0, min(100, int(round(value))))


def _psutil_memory() -> tuple[int, int]:
    vm = psutil.virtual_memory()
    return vm.total - vm.available, vm.total


class StatsSampler:
    def __init__(
        self,
        gpu: GpuReader | None = None,
        cpu_percent: Callable[[], float] = lambda: psutil.cpu_percent(interval=None),
        memory: Callable[[], tuple[int, int]] = _psutil_memory,
    ) -> None:
        self._gpu = gpu
        self._cpu_percent = cpu_percent
        self._memory = memory
        self._cpu_percent()  # the first non-blocking psutil call is a meaningless 0.0

    def gpu_usage(self) -> int | None:
        """GPU load only, for the idle detector (does not touch the CPU counters)."""
        gpu = self._gpu.read() if self._gpu else None
        return None if gpu is None else _clamp_pct(gpu.usage)

    def sample(self) -> dict:
        used, total = self._memory()
        gpu = self._gpu.read() if self._gpu else None
        return {
            "cpu": {"usage": _clamp_pct(self._cpu_percent()), "tempC": None},  # psutil has no CPU temp on Windows
            "ram": {"usedGb": round(used / _GB, 1), "totalGb": round(total / _GB, 1)},
            "gpu": None
            if gpu is None
            else {
                "usage": _clamp_pct(gpu.usage),
                "memUsedGb": gpu.mem_used_gb,
                "memTotalGb": gpu.mem_total_gb,
                "tempC": gpu.temp_c,
            },
        }
