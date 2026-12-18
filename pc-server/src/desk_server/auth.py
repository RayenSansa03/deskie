"""Pairing and device authentication.

* A pairing token is single use and short-lived: it is shown once as a QR code.
* Redeeming it creates a long-lived device token. Only a SHA-256 hash of the
  device token is stored on disk, so a leaked devices.json cannot be replayed.
"""
from __future__ import annotations

import hashlib
import hmac
import json
import os
import secrets
import threading
import time
import uuid
from dataclasses import dataclass
from pathlib import Path
from typing import Callable


def _hash(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


@dataclass(frozen=True)
class DeviceRecord:
    id: str
    name: str
    created_at: float


class PairingManager:
    """Issues single-use pairing tokens that expire after ttl_s seconds."""

    def __init__(self, ttl_s: float = 300, clock: Callable[[], float] = time.monotonic) -> None:
        self._ttl = ttl_s
        self._clock = clock
        self._pending: dict[str, float] = {}  # sha256(token) -> expiry
        self._lock = threading.Lock()

    def new_token(self) -> str:
        token = secrets.token_urlsafe(24)
        with self._lock:
            self._pending[_hash(token)] = self._clock() + self._ttl
        return token

    def consume(self, token: str) -> bool:
        """True exactly once for a valid, unexpired token."""
        with self._lock:
            expiry = self._pending.pop(_hash(token), None)
        return expiry is not None and self._clock() <= expiry


class DeviceStore:
    """JSON file of paired devices; stores token hashes only."""

    def __init__(self, path: Path) -> None:
        self._path = Path(path)
        self._lock = threading.Lock()
        self._devices: list[dict] = self._load()

    def _load(self) -> list[dict]:
        if not self._path.exists():
            return []
        return json.loads(self._path.read_text(encoding="utf-8")).get("devices", [])

    def _save(self) -> None:
        tmp = self._path.with_suffix(".tmp")
        tmp.write_text(json.dumps({"devices": self._devices}, indent=2), encoding="utf-8")
        os.replace(tmp, self._path)  # atomic: never leaves a half-written file

    @staticmethod
    def _record(d: dict) -> DeviceRecord:
        return DeviceRecord(id=d["id"], name=d["name"], created_at=d["created_at"])

    def add(self, name: str) -> tuple[DeviceRecord, str]:
        """Register a device; the raw token is returned once and never stored."""
        token = secrets.token_urlsafe(32)
        entry = {"id": uuid.uuid4().hex[:12], "name": name, "created_at": time.time(), "token_sha256": _hash(token)}
        with self._lock:
            self._devices.append(entry)
            self._save()
        return self._record(entry), token

    def verify(self, token: str) -> DeviceRecord | None:
        if not token:
            return None
        digest = _hash(token)
        with self._lock:
            for d in self._devices:
                if hmac.compare_digest(d["token_sha256"], digest):
                    return self._record(d)
        return None

    def revoke(self, device_id: str) -> bool:
        with self._lock:
            kept = [d for d in self._devices if d["id"] != device_id]
            if len(kept) == len(self._devices):
                return False
            self._devices = kept
            self._save()
        return True

    def list(self) -> list[DeviceRecord]:
        with self._lock:
            return [self._record(d) for d in self._devices]
