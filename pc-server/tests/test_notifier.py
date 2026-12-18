"""Pure helpers behind notify.show: text sanitising and rate limiting."""
from desk_server.notifier import RateLimiter, sanitize


def test_sanitize_accepts_plain_text():
    assert sanitize("Sit back", 64) == "Sit back"


def test_sanitize_trims_and_strips_control_characters():
    assert sanitize("  hi\x00 there\x1b  ", 64) == "hi there"
    assert sanitize("a\nb\tc", 64) == "abc"


def test_sanitize_rejects_non_strings_and_empty_text():
    for bad in (None, 5, ["x"], {"a": 1}, True, "", "   ", "\x00\x01"):
        assert sanitize(bad, 64) is None


def test_sanitize_truncates_with_an_ellipsis():
    out = sanitize("x" * 500, 200)
    assert len(out) == 200 and out.endswith("…")


def test_rate_limiter_allows_then_blocks_then_allows():
    now = [100.0]
    rl = RateLimiter(10.0, lambda: now[0])
    assert rl.allow()
    now[0] = 105.0
    assert not rl.allow()
    now[0] = 110.1
    assert rl.allow()


def test_a_blocked_attempt_does_not_extend_the_window():
    now = [0.0]
    rl = RateLimiter(10.0, lambda: now[0])
    assert rl.allow()
    now[0] = 9.0
    assert not rl.allow()
    now[0] = 10.5
    assert rl.allow()
