"""FastAPI application: POST /pair and the authenticated WebSocket /ws."""
from __future__ import annotations

import asyncio
import contextlib
import logging
import time
from typing import Callable

from fastapi import FastAPI, HTTPException, WebSocket, WebSocketDisconnect
from pydantic import BaseModel, Field

from desk_server.auth import DeviceStore, PairingManager
from desk_server.config import ActionCatalog, Profile, Project
from desk_server.executor import ActionExecutor
from desk_server.media import COMMANDS as MEDIA_COMMANDS
from desk_server.notifier import LEVELS, MAX_BODY, MAX_TITLE, Notifier, RateLimiter, sanitize
from desk_server.stats import StatsSampler
from desk_server.watcher import GpuIdleDetector, ProcessWatcher
from desk_server.protocol import PROTOCOL_VERSION, ProtocolError, make, parse_message

log = logging.getLogger(__name__)

CLOSE_UNAUTHORIZED = 4401
CLOSE_PROTOCOL = 4400


MIN_INTERVAL_MS = 500
MAX_INTERVAL_MS = 10000


def clamp_interval(raw: object, lo: int = MIN_INTERVAL_MS, hi: int = MAX_INTERVAL_MS) -> int | None:
    """Validate a client-supplied stats interval: ints are clamped to [lo, hi], anything else is rejected."""
    if isinstance(raw, bool) or not isinstance(raw, int):
        return None
    return max(lo, min(hi, raw))


class PairRequest(BaseModel):
    pairingToken: str
    deviceName: str = Field(min_length=1, max_length=64)


def create_app(
    *,
    catalog: ActionCatalog,
    executor: ActionExecutor,
    store: DeviceStore,
    pairing: PairingManager,
    server_name: str,
    hello_timeout_s: float = 5.0,
    stats: StatsSampler | None = None,
    watcher: ProcessWatcher | None = None,
    idle_detector: GpuIdleDetector | None = None,
    poll_interval_s: float = 2.0,
    min_interval_ms: int = MIN_INTERVAL_MS,
    notifier: Notifier | None = None,
    notify_min_interval_s: float = 10.0,
    notify_clock: Callable[[], float] = time.monotonic,
    profiles: list[Profile] | None = None,
    foreground: Callable[[], str | None] | None = None,
    media=None,
    context_interval_s: float = 1.0,
    project: Project | None = None,
    git=None,
) -> FastAPI:
    notify_limiter = RateLimiter(notify_min_interval_s, notify_clock)
    clients: set[WebSocket] = set()  # authenticated sockets, for broadcasts

    async def broadcast(text: str) -> None:
        for ws in list(clients):
            try:
                await ws.send_text(text)
            except Exception:  # a dead socket must never stop the broadcast loop
                clients.discard(ws)

    async def poll_events() -> None:
        while True:
            await asyncio.sleep(poll_interval_s)
            try:
                events = await asyncio.to_thread(watcher.poll) if watcher else []
                if idle_detector and stats:
                    usage = await asyncio.to_thread(stats.gpu_usage)
                    idle_event = idle_detector.update(usage)
                    if idle_event:
                        events.append(idle_event)
                for event in events:
                    await broadcast(make("event.process_finished", event.to_payload()))
            except asyncio.CancelledError:
                raise
            except Exception:
                log.exception("process polling failed; continuing")

    @contextlib.asynccontextmanager
    async def lifespan(_: FastAPI):
        task = asyncio.create_task(poll_events()) if (watcher or idle_detector) else None
        try:
            yield
        finally:
            if task:
                task.cancel()
                with contextlib.suppress(asyncio.CancelledError):
                    await task

    app = FastAPI(title="Desk Companion server", docs_url=None, redoc_url=None, openapi_url=None, lifespan=lifespan)

    async def stream_stats(ws: WebSocket, interval_ms: int) -> None:
        try:
            while True:
                payload = await asyncio.to_thread(stats.sample)
                await ws.send_text(make("stats", payload))
                await asyncio.sleep(interval_ms / 1000)
        except asyncio.CancelledError:
            raise
        except Exception:  # socket closed under us
            return

    async def stream_context(ws: WebSocket) -> None:
        """Send the front program's keys and the current song, each only when it changes."""
        last_context: dict | None = None
        last_media: dict | None = None
        try:
            while True:
                try:
                    process = await asyncio.to_thread(foreground) if foreground else None
                    profile = next((p for p in profiles or [] if process in p.processes), None)
                    context = {
                        "app": profile.name if profile else None,
                        "actions": profile.public_actions() if profile else [],
                    }
                    song = await media.read() if media else None
                    song = song or {"title": None, "artist": None, "playing": False, "art": None}
                except Exception:  # a flaky media session must not end the stream
                    log.warning("context unavailable", exc_info=True)
                else:
                    if context != last_context:
                        await ws.send_text(make("context.update", context))
                        last_context = context
                    if song != last_media:
                        await ws.send_text(make("media.update", song))
                        last_media = song
                await asyncio.sleep(context_interval_s)
        except asyncio.CancelledError:
            raise
        except Exception:  # socket closed under us
            return

    async def stream_project(ws: WebSocket) -> None:
        """Send the project's git state whenever it changes."""
        last: dict | None = None
        try:
            while True:
                status = await asyncio.to_thread(git.status) if git else None
                update = {"name": project.name if project else None, "actions": project.public_actions() if project else []}
                update.update(status or {"branch": None})
                if update != last:
                    await ws.send_text(make("project.update", update))
                    last = update
                await asyncio.sleep(context_interval_s * 3)
        except asyncio.CancelledError:
            raise
        except Exception:  # socket closed under us
            return

    async def handle_notify(payload: dict) -> None:
        """Validate a phone-originated toast request; anything dubious is dropped, never an error."""
        if notifier is None:
            return
        title = sanitize(payload.get("title"), MAX_TITLE)
        body = sanitize(payload.get("body"), MAX_BODY)
        level = payload.get("level", "info")
        if title is None or body is None or not isinstance(level, str) or level not in LEVELS:
            log.warning("ignoring invalid notify.show")
            return
        if not notify_limiter.allow():
            log.warning("ignoring notify.show: rate limited")
            return
        await asyncio.to_thread(notifier.show, title, body, level)

    @app.post("/pair")
    async def pair(body: PairRequest) -> dict:
        if not pairing.consume(body.pairingToken):
            raise HTTPException(status_code=401, detail="invalid or expired pairing token")
        _, device_token = store.add(body.deviceName)
        log.info("paired device %r", body.deviceName)
        return {"deviceToken": device_token, "serverName": server_name}

    async def authenticate(ws: WebSocket) -> bool:
        """First frame must be a valid `hello` within the timeout."""
        try:
            raw = await asyncio.wait_for(ws.receive_text(), timeout=hello_timeout_s)
            hello = parse_message(raw)
        except (asyncio.TimeoutError, ProtocolError, WebSocketDisconnect, KeyError, RuntimeError):
            await _close(ws, CLOSE_UNAUTHORIZED)
            return False
        if hello.type != "hello":
            await _close(ws, CLOSE_UNAUTHORIZED)
            return False
        if hello.v != PROTOCOL_VERSION or hello.payload.get("protocol") != PROTOCOL_VERSION:
            await ws.send_text(make("hello.error", {"code": "protocol"}))
            await _close(ws, CLOSE_PROTOCOL)
            return False
        token = hello.payload.get("deviceToken")
        if not isinstance(token, str) or store.verify(token) is None:
            await ws.send_text(make("hello.error", {"code": "bad_token"}))
            await _close(ws, CLOSE_UNAUTHORIZED)
            return False
        return True

    @app.websocket("/ws")
    async def ws_endpoint(ws: WebSocket) -> None:
        await ws.accept()
        if not await authenticate(ws):
            return
        await ws.send_text(make("hello.ok", {"serverName": server_name, "catalogVersion": catalog.version}))
        await ws.send_text(make("actions.list", {"actions": catalog.public_view()}))
        clients.add(ws)
        stream: asyncio.Task | None = None
        watching: asyncio.Task | None = None
        project_stream: asyncio.Task | None = None
        try:
            while True:
                raw = await ws.receive_text()
                try:
                    msg = parse_message(raw)
                except ProtocolError:
                    log.warning("ignoring malformed frame")
                    continue
                if msg.type == "action.run":
                    action_id = msg.payload.get("actionId")
                    result = await executor.run(action_id if isinstance(action_id, str) else "")
                    await ws.send_text(make("action.result", {"ok": result.ok, "error": result.error}, id=msg.id))
                elif msg.type == "stats.subscribe" and stats is not None:
                    interval = clamp_interval(msg.payload.get("intervalMs"), lo=min_interval_ms)
                    if interval is None:
                        log.warning("ignoring stats.subscribe with invalid intervalMs")
                        continue
                    if stream:
                        stream.cancel()
                    stream = asyncio.create_task(stream_stats(ws, interval))
                elif msg.type == "context.subscribe":
                    if watching:
                        watching.cancel()
                    watching = asyncio.create_task(stream_context(ws))
                elif msg.type == "context.unsubscribe":
                    if watching:
                        watching.cancel()
                        watching = None
                elif msg.type == "media.control" and media is not None:
                    command = msg.payload.get("command")
                    if command in MEDIA_COMMANDS:
                        try:
                            await media.control(command)
                        except Exception:
                            log.warning("media control failed", exc_info=True)
                elif msg.type == "project.subscribe":
                    if project_stream:
                        project_stream.cancel()
                    project_stream = asyncio.create_task(stream_project(ws))
                elif msg.type == "project.unsubscribe":
                    if project_stream:
                        project_stream.cancel()
                        project_stream = None
                elif msg.type == "project.pull" and git is not None:
                    result = await asyncio.to_thread(git.pull)
                    await ws.send_text(make("project.pull.result", {"result": result}, id=msg.id))
                elif msg.type == "notify.show":
                    await handle_notify(msg.payload)
                elif msg.type == "ping":
                    await ws.send_text(make("pong"))
                else:
                    log.warning("ignoring unknown message type %r", msg.type)
        except WebSocketDisconnect:
            pass
        finally:
            clients.discard(ws)
            if stream:
                stream.cancel()
            if watching:
                watching.cancel()
            if project_stream:
                project_stream.cancel()

    return app


async def _close(ws: WebSocket, code: int) -> None:
    try:
        await ws.close(code=code)
    except RuntimeError:  # already closed by the peer
        pass
