"""Protocol envelope tests, anchored on the shared fixtures in docs/protocol/fixtures."""
import json
from pathlib import Path

import pytest

from desk_server.protocol import PROTOCOL_VERSION, ProtocolError, make, parse_message

FIXTURES = Path(__file__).resolve().parents[2] / "docs" / "protocol" / "fixtures"


def test_all_fixtures_parse():
    files = sorted(FIXTURES.glob("*.json"))
    assert files, "no fixtures found"
    for f in files:
        env = parse_message(f.read_text(encoding="utf-8"))
        # variants of one type are named <type>.<variant>.json (e.g. stats.no_gpu.json)
        assert env.type == f.stem or f.stem.startswith(env.type + ".")
        assert env.v == PROTOCOL_VERSION


@pytest.mark.parametrize("raw", ["not json", "[1,2]", "42", '{"v":1}', '{"v":1,"type":5}', ""])
def test_rejects_malformed(raw):
    with pytest.raises(ProtocolError):
        parse_message(raw)


def test_rejects_oversized():
    big = json.dumps({"v": 1, "type": "x", "payload": {"pad": "a" * 20000}})
    with pytest.raises(ProtocolError):
        parse_message(big)


def test_missing_payload_defaults_to_empty():
    assert parse_message('{"v":1,"type":"ping"}').payload == {}


def test_make_roundtrip():
    raw = make("action.result", {"ok": True, "error": None}, id="a1")
    env = parse_message(raw)
    assert (env.v, env.type, env.id, env.payload) == (1, "action.result", "a1", {"ok": True, "error": None})
    assert env.ts is not None
