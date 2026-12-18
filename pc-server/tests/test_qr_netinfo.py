"""QR payload format and LAN address selection."""
import json

from desk_server.netinfo import lan_addresses
from desk_server.qr import pairing_payload


def test_payload_roundtrips_and_omits_null_fp():
    data = json.loads(pairing_payload("192.168.1.20", 8765, "tok"))
    assert data == {"h": "192.168.1.20", "p": 8765, "t": "tok"}


def test_payload_includes_fp_when_given():
    assert json.loads(pairing_payload("h", 1, "t", fp="AB:CD"))["fp"] == "AB:CD"


def test_lan_addresses_filters_loopback_linklocal_and_public():
    ifaces = [
        ("Loopback", "127.0.0.1"),
        ("Wi-Fi", "192.168.1.20"),
        ("Ethernet 2", "169.254.10.5"),
        ("Ethernet", "8.8.8.8"),
        ("LAN", "10.0.0.7"),
        ("Zero", "0.0.0.0"),
        ("Weird", "not-an-ip"),
    ]
    assert lan_addresses(ifaces) == ["192.168.1.20", "10.0.0.7"]


def test_virtual_adapters_sorted_last():
    ifaces = [
        ("vEthernet (WSL)", "172.28.0.1"),
        ("VMware Network Adapter VMnet8", "192.168.23.1"),
        ("Wi-Fi", "192.168.1.20"),
        ("Tailscale", "100.64.0.3"),
    ]
    result = lan_addresses(ifaces)
    assert result[0] == "192.168.1.20"
    assert set(result[1:]) == {"172.28.0.1", "192.168.23.1"}


def test_no_candidates_returns_empty_list():
    assert lan_addresses([("Loopback", "127.0.0.1")]) == []
