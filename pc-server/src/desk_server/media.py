"""The song Windows says is playing, with its cover, and the three transport buttons."""
from __future__ import annotations

import base64
import logging

log = logging.getLogger(__name__)

MAX_ART_BYTES = 600_000
COMMANDS = ("play_pause", "next", "prev")
_PLAYING = 4


class WindowsMedia:
    """Reads the system media session (Spotify, browsers, players). Imported lazily: Windows only."""

    async def _session(self):
        from winrt.windows.media.control import GlobalSystemMediaTransportControlsSessionManager as Manager

        return (await Manager.request_async()).get_current_session()

    async def read(self) -> dict | None:
        session = await self._session()
        if session is None:
            return None
        props = await session.try_get_media_properties_async()
        if not props.title:
            return None
        return {
            "title": props.title[:200],
            "artist": props.artist[:200],
            "playing": int(session.get_playback_info().playback_status) == _PLAYING,
            "art": await self._art(props.thumbnail),
        }

    async def _art(self, reference) -> str | None:
        if reference is None:
            return None
        from winrt.windows.storage.streams import Buffer, InputStreamOptions

        try:
            stream = await reference.open_read_async()
            if not 0 < stream.size <= MAX_ART_BYTES:
                return None
            buffer = Buffer(stream.size)
            await stream.read_async(buffer, buffer.capacity, InputStreamOptions.READ_AHEAD)
            return base64.b64encode(bytes(memoryview(buffer))[: buffer.length]).decode("ascii")
        except OSError:  # the player withdrew the picture while we were reading it
            log.debug("cover art unreadable", exc_info=True)
            return None

    async def control(self, command: str) -> None:
        session = await self._session()
        if session is None:
            return
        if command == "play_pause":
            await session.try_toggle_play_pause_async()
        elif command == "next":
            await session.try_skip_next_async()
        elif command == "prev":
            await session.try_skip_previous_async()
