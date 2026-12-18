package com.deskcompanion.core.protocol

import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.long
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

const val PROTOCOL_VERSION = 1

/** Encodes phone→PC frames and decodes PC→phone frames (see docs/protocol.md). */
object ProtocolCodec {
    private val json = Json { ignoreUnknownKeys = true }

    private fun envelope(type: String, id: String? = null, payload: JsonObject = JsonObject(emptyMap())): String =
        buildJsonObject {
            put("v", PROTOCOL_VERSION)
            put("type", type)
            if (id != null) put("id", id)
            put("ts", System.currentTimeMillis() / 1000)
            put("payload", payload)
        }.toString()

    fun hello(deviceToken: String, appVersion: String): String = envelope(
        "hello",
        payload = buildJsonObject {
            put("deviceToken", deviceToken)
            put("appVersion", appVersion)
            put("protocol", PROTOCOL_VERSION)
        },
    )

    fun actionRun(requestId: String, actionId: String): String =
        envelope("action.run", id = requestId, payload = buildJsonObject { put("actionId", actionId) })

    fun statsSubscribe(intervalMs: Int, id: String? = null): String =
        envelope("stats.subscribe", id = id, payload = buildJsonObject { put("intervalMs", intervalMs) })

    /** Asks the PC to show a toast. Plain text only; the server sanitises, caps and rate-limits it. */
    fun notifyShow(title: String, body: String, level: String = "info"): String = envelope(
        "notify.show",
        payload = buildJsonObject {
            put("title", title)
            put("body", body)
            put("level", level)
        },
    )

    fun ping(): String = envelope("ping")

    fun projectSubscribe(): String = envelope("project.subscribe")

    fun projectUnsubscribe(): String = envelope("project.unsubscribe")

    fun projectPull(requestId: String): String = envelope("project.pull", id = requestId)

    fun contextSubscribe(): String = envelope("context.subscribe")

    fun contextUnsubscribe(): String = envelope("context.unsubscribe")

    /** [command] is one of play_pause, next, prev; anything else is ignored by the PC. */
    fun mediaControl(command: String): String =
        envelope("media.control", payload = buildJsonObject { put("command", command) })

    fun decode(text: String): ServerMessage {
        val root = try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (_: SerializationException) {
            null
        } ?: return ServerMessage.Unknown("")
        val type = root["type"]?.jsonPrimitive?.contentOrNull ?: return ServerMessage.Unknown("")
        val payload = root["payload"] as? JsonObject ?: JsonObject(emptyMap())
        return try {
            decodeTyped(type, root, payload)
        } catch (_: SerializationException) {
            ServerMessage.Unknown(type)
        } catch (_: IllegalArgumentException) { // wrong JSON shape / number format
            ServerMessage.Unknown(type)
        } catch (_: NoSuchElementException) { // required field absent
            ServerMessage.Unknown(type)
        }
    }

    private fun decodeTyped(type: String, root: JsonObject, payload: JsonObject): ServerMessage = when (type) {
        "hello.ok" -> ServerMessage.HelloOk(
            serverName = payload.string("serverName"),
            catalogVersion = payload.getValue("catalogVersion").jsonPrimitive.int,
        )
        "hello.error" -> ServerMessage.HelloError(payload.string("code"))
        "actions.list" -> ServerMessage.ActionsList(
            json.decodeFromJsonElement(ListSerializer(ActionInfo.serializer()), payload.getValue("actions")),
        )
        "action.result" -> ServerMessage.ActionResult(
            id = root["id"]?.jsonPrimitive?.contentOrNull,
            ok = payload.getValue("ok").jsonPrimitive.booleanOrNull ?: throw SerializationException("ok"),
            error = payload["error"]?.jsonPrimitive?.contentOrNull,
        )
        "stats" -> ServerMessage.Stats(decodeStats(payload))
        "event.process_finished" -> ServerMessage.ProcessFinished(
            name = payload.string("name"),
            pid = payload["pid"]?.jsonPrimitive?.intOrNull,
            runtimeSec = payload.getValue("runtimeSec").jsonPrimitive.long,
        )
        "context.update" -> ServerMessage.ContextUpdate(
            app = payload["app"]?.jsonPrimitive?.contentOrNull,
            actions = json.decodeFromJsonElement(ListSerializer(ActionInfo.serializer()), payload.getValue("actions")),
        )
        "media.update" -> ServerMessage.MediaUpdate(
            title = payload["title"]?.jsonPrimitive?.contentOrNull,
            artist = payload["artist"]?.jsonPrimitive?.contentOrNull,
            playing = payload["playing"]?.jsonPrimitive?.booleanOrNull ?: false,
            art = payload["art"]?.jsonPrimitive?.contentOrNull,
        )
        "project.update" -> ServerMessage.ProjectUpdate(
            project = payload["name"]?.jsonPrimitive?.contentOrNull?.let { name ->
                ProjectInfo(
                    name = name,
                    branch = payload["branch"]?.jsonPrimitive?.contentOrNull,
                    changed = payload["changed"]?.jsonPrimitive?.intOrNull ?: 0,
                    ahead = payload["ahead"]?.jsonPrimitive?.intOrNull,
                    behind = payload["behind"]?.jsonPrimitive?.intOrNull,
                    lastCommitAt = payload["lastCommitAt"]?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
                    lastSubject = payload["lastSubject"]?.jsonPrimitive?.contentOrNull,
                )
            },
            actions = json.decodeFromJsonElement(ListSerializer(ActionInfo.serializer()), payload.getValue("actions")),
        )
        "project.pull.result" -> ServerMessage.PullResult(payload.string("result"))
        "pong" -> ServerMessage.Pong
        else -> ServerMessage.Unknown(type)
    }

    private fun decodeStats(payload: JsonObject): PcStats {
        val cpu = payload.getValue("cpu").jsonObject
        val ram = payload.getValue("ram").jsonObject
        val gpu = (payload["gpu"] as? JsonObject)?.let {
            GpuStats(
                usage = it.getValue("usage").jsonPrimitive.int,
                memUsedGb = it.getValue("memUsedGb").jsonPrimitive.double,
                memTotalGb = it.getValue("memTotalGb").jsonPrimitive.double,
                tempC = it["tempC"]?.jsonPrimitive?.intOrNull,
            )
        }
        return PcStats(
            cpuUsage = cpu.getValue("usage").jsonPrimitive.int,
            cpuTempC = cpu["tempC"]?.jsonPrimitive?.intOrNull,
            ramUsedGb = ram.getValue("usedGb").jsonPrimitive.double,
            ramTotalGb = ram.getValue("totalGb").jsonPrimitive.double,
            gpu = gpu,
        )
    }

    /** String field that must really be a JSON string (a number like 5 is rejected, not coerced). */
    private fun JsonObject.string(key: String): String {
        val p: JsonElement = getValue(key)
        require(p is JsonPrimitive && p.isString) { "$key must be a string" }
        return p.content
    }
}
