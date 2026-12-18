"""Pairing QR: payload format and terminal rendering."""
from __future__ import annotations

import json

import qrcode


def pairing_payload(host: str, port: int, token: str, fp: str | None = None) -> str:
    """Compact JSON read by the phone: host, port, one-time token, optional TLS fingerprint."""
    data: dict = {"h": host, "p": port, "t": token}
    if fp is not None:
        data["fp"] = fp
    return json.dumps(data, separators=(",", ":"))


def render_terminal(payload: str) -> str:
    """QR as ANSI colour blocks (white/black backgrounds so it scans on dark terminals)."""
    qr = qrcode.QRCode(border=2, error_correction=qrcode.constants.ERROR_CORRECT_M)
    qr.add_data(payload)
    qr.make(fit=True)
    dark, light = "\x1b[40m  \x1b[0m", "\x1b[47m  \x1b[0m"
    return "\n".join("".join(dark if cell else light for cell in row) for row in qr.get_matrix())
