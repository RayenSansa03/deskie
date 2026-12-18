"""Tests for pairing tokens and the hashed device store."""
from desk_server.auth import DeviceStore, PairingManager


class FakeClock:
    def __init__(self) -> None:
        self.now = 1000.0

    def __call__(self) -> float:
        return self.now


def test_token_single_use():
    pairing = PairingManager()
    token = pairing.new_token()
    assert pairing.consume(token) is True
    assert pairing.consume(token) is False


def test_token_expires_after_ttl():
    clock = FakeClock()
    pairing = PairingManager(ttl_s=300, clock=clock)
    token = pairing.new_token()
    clock.now += 301
    assert pairing.consume(token) is False


def test_token_valid_just_before_ttl():
    clock = FakeClock()
    pairing = PairingManager(ttl_s=300, clock=clock)
    token = pairing.new_token()
    clock.now += 299
    assert pairing.consume(token) is True


def test_unknown_token_rejected():
    assert PairingManager().consume("not-a-token") is False


def test_device_token_verifies_after_reload(tmp_path):
    path = tmp_path / "devices.json"
    record, token = DeviceStore(path).add("Galaxy S21 FE")
    reloaded = DeviceStore(path)
    found = reloaded.verify(token)
    assert found is not None and found.id == record.id and found.name == "Galaxy S21 FE"


def test_raw_token_not_in_file(tmp_path):
    path = tmp_path / "devices.json"
    _, token = DeviceStore(path).add("phone")
    assert token not in path.read_text()


def test_unknown_device_token_rejected(tmp_path):
    store = DeviceStore(tmp_path / "devices.json")
    store.add("phone")
    assert store.verify("wrong") is None
    assert store.verify("") is None


def test_revoked_device_fails_verify(tmp_path):
    store = DeviceStore(tmp_path / "devices.json")
    record, token = store.add("phone")
    assert store.revoke(record.id) is True
    assert store.verify(token) is None
    assert store.revoke(record.id) is False
    assert store.list() == []
