"""Pick the LAN address(es) the phone should connect to."""
from __future__ import annotations

import ipaddress

# Adapters that usually hold addresses the phone cannot reach.
_VIRTUAL_HINTS = ("vethernet", "wsl", "vmware", "virtualbox", "vbox", "hyper-v", "docker", "tailscale",
                  "zerotier", "vpn", "bluetooth", "loopback")


def system_interfaces() -> list[tuple[str, str]]:
    """(adapter name, IPv4 address) pairs from the OS."""
    import socket

    import psutil

    return [
        (name, a.address)
        for name, addrs in psutil.net_if_addrs().items()
        for a in addrs
        if a.family == socket.AF_INET
    ]


def lan_addresses(interfaces: list[tuple[str, str]] | None = None) -> list[str]:
    """Private IPv4 addresses, real adapters first, virtual ones (WSL, VPN, VMs) last."""
    real: list[str] = []
    virtual: list[str] = []
    for name, addr in interfaces if interfaces is not None else system_interfaces():
        try:
            ip = ipaddress.ip_address(addr)
        except ValueError:
            continue
        if ip.version != 4 or not ip.is_private or ip.is_loopback or ip.is_link_local or ip.is_unspecified:
            continue
        bucket = virtual if any(h in name.lower() for h in _VIRTUAL_HINTS) else real
        if addr not in real and addr not in virtual:
            bucket.append(addr)
    return real + virtual
