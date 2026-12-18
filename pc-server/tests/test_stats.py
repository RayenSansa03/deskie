"""Stats sampler: payload shape, rounding, and survival when there is no NVIDIA GPU."""
import json
import sys
from pathlib import Path

from desk_server.stats import GpuSample, NvmlGpuReader, StatsSampler

FIXTURES = Path(__file__).resolve().parents[2] / "docs" / "protocol" / "fixtures"


class FakeGpu:
    def __init__(self, sample):
        self.sample = sample

    def read(self):
        return self.sample


def sampler(gpu=None, cpu=34.4, mem=(int(18.2 * 1024**3), 32 * 1024**3)):
    return StatsSampler(gpu=gpu, cpu_percent=lambda: cpu, memory=lambda: mem)


def test_payload_has_same_shape_as_fixture():
    fixture = json.loads((FIXTURES / "stats.json").read_text())["payload"]
    payload = sampler(FakeGpu(GpuSample(97, 9.1, 12.0, 72))).sample()
    assert payload.keys() == fixture.keys()
    assert payload["cpu"].keys() == fixture["cpu"].keys()
    assert payload["ram"].keys() == fixture["ram"].keys()
    assert payload["gpu"].keys() == fixture["gpu"].keys()
    assert payload["cpu"] == {"usage": 34, "tempC": None}
    assert payload["ram"] == {"usedGb": 18.2, "totalGb": 32.0}


def test_gpu_none_when_reader_has_nothing():
    assert sampler(FakeGpu(None)).sample()["gpu"] is None
    assert sampler(None).sample()["gpu"] is None


def test_usage_is_clamped_to_0_100():
    assert sampler(cpu=250.0).sample()["cpu"]["usage"] == 100
    assert sampler(cpu=-3.0).sample()["cpu"]["usage"] == 0
    assert sampler(FakeGpu(GpuSample(180, 1, 2, 50))).sample()["gpu"]["usage"] == 100


def test_nvml_reader_returns_none_when_pynvml_missing(monkeypatch):
    monkeypatch.setitem(sys.modules, "pynvml", None)  # import raises ImportError
    assert NvmlGpuReader().read() is None


def test_nvml_reader_returns_none_when_init_fails(monkeypatch):
    class Boom(Exception):
        pass

    class FakeNvml:
        NVMLError = Boom
        NVML_TEMPERATURE_GPU = 0

        @staticmethod
        def nvmlInit():
            raise Boom("no driver")

    monkeypatch.setitem(sys.modules, "pynvml", FakeNvml)
    reader = NvmlGpuReader(clock=lambda: 0.0)
    assert reader.read() is None


def test_nvml_error_mid_run_is_survived(monkeypatch):
    class Boom(Exception):
        pass

    calls = {"n": 0}

    class Util:
        gpu = 55

    class Mem:
        used = 2 * 1024**3
        total = 8 * 1024**3

    class FakeNvml:
        NVMLError = Boom
        NVML_TEMPERATURE_GPU = 0
        nvmlInit = staticmethod(lambda: None)
        nvmlDeviceGetHandleByIndex = staticmethod(lambda i: object())
        nvmlDeviceGetMemoryInfo = staticmethod(lambda h: Mem)
        nvmlDeviceGetTemperature = staticmethod(lambda h, k: 61)

        @staticmethod
        def nvmlDeviceGetUtilizationRates(h):
            calls["n"] += 1
            if calls["n"] == 2:
                raise Boom("gpu fell off the bus")
            return Util

    monkeypatch.setitem(sys.modules, "pynvml", FakeNvml)
    reader = NvmlGpuReader(clock=lambda: 0.0)
    assert reader.read() == GpuSample(55, 2.0, 8.0, 61)
    assert reader.read() is None
    assert reader.read() == GpuSample(55, 2.0, 8.0, 61)


def test_gb_rounding():
    payload = sampler(mem=(19556147200, 34359738368)).sample()
    assert payload["ram"] == {"usedGb": 18.2, "totalGb": 32.0}


def test_gpu_usage_reads_only_the_gpu():
    assert sampler(FakeGpu(GpuSample(42, 1, 2, 50))).gpu_usage() == 42
    assert sampler(FakeGpu(None)).gpu_usage() is None
    assert sampler(None).gpu_usage() is None
