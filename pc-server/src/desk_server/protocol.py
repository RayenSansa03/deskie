"""Wire format shared with the Android app (see docs/protocol.md)."""
from __future__ import annotations

import json
import time

from pydantic import BaseModel, ValidationError

PROTOCOL_VERSION = 1
MAX_FRAME_BYTES = 16384


class ProtocolError(Exception):
    """A frame that is not a valid envelope."""


class Envelope(BaseModel):
    v: int
    type: str
    id: str | None = None
    ts: float | None = None
    payload: dict = {}


def parse_message(raw: str) -> Envelope:
    if len(raw.encode("utf-8")) > MAX_FRAME_BYTES:
        raise ProtocolError("frame too large")
    try:
        data = json.loads(raw)
    except (json.JSONDecodeError, TypeError) as exc:
        raise ProtocolError("not JSON") from exc
    if not isinstance(data, dict):
        raise ProtocolError("frame must be a JSON object")
    try:
        return Envelope.model_validate(data)
    except ValidationError as exc:
        raise ProtocolError("invalid envelope") from exc


def make(type: str, payload: dict | None = None, id: str | None = None) -> str:
    msg: dict = {"v": PROTOCOL_VERSION, "type": type, "ts": int(time.time()), "payload": payload or {}}
    if id is not None:
        msg["id"] = id
    return json.dumps(msg)
