package com.deskcompanion.core.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parses the same fixtures the PC server tests use (docs/protocol/fixtures). */
class ProtocolCodecTest {
    private fun fixture(name: String): String =
        checkNotNull(javaClass.classLoader?.getResource("$name.json")) { "missing fixture $name" }.readText()

    private fun JsonObject.withoutTs() = JsonObject(filterKeys { it != "ts" })

    @Test
    fun decodes_every_server_fixture_to_expected_type() {
        assertEquals(ServerMessage.HelloOk("RAYEN-PC", 7), ProtocolCodec.decode(fixture("hello.ok")))
        assertEquals(ServerMessage.HelloError("bad_token"), ProtocolCodec.decode(fixture("hello.error")))
        assertEquals(ServerMessage.ActionResult("a1", true, null), ProtocolCodec.decode(fixture("action.result")))
        val list = ProtocolCodec.decode(fixture("actions.list")) as ServerMessage.ActionsList
        assertEquals(listOf("mute_mic", "lock_pc"), list.actions.map { it.id })
        assertEquals(ActionInfo("lock_pc", "Lock PC", "lock", "system", confirm = true), list.actions[1])
    }

    @Test
    fun decodes_stats_with_and_without_gpu() {
        assertEquals(
            ServerMessage.Stats(PcStats(34, null, 18.2, 32.0, GpuStats(97, 9.1, 12.0, 72))),
            ProtocolCodec.decode(fixture("stats")),
        )
        assertEquals(
            ServerMessage.Stats(PcStats(12, null, 9.5, 16.0, null)),
            ProtocolCodec.decode(fixture("stats.no_gpu")),
        )
    }

    @Test
    fun decodes_process_finished() {
        assertEquals(
            ServerMessage.ProcessFinished("train.py", 4312, 14400L),
            ProtocolCodec.decode(fixture("event.process_finished")),
        )
        assertEquals(
            ServerMessage.ProcessFinished("GPU job", null, 90L),
            ProtocolCodec.decode("""{"v":1,"type":"event.process_finished","payload":{"name":"GPU job","pid":null,"runtimeSec":90}}"""),
        )
    }

    @Test
    fun incomplete_stats_decode_to_Unknown() {
        listOf(
            """{"v":1,"type":"stats","payload":{"cpu":{"usage":1,"tempC":null}}}""",
            """{"v":1,"type":"stats","payload":{"cpu":{"usage":"x","tempC":null},"ram":{"usedGb":1,"totalGb":2},"gpu":null}}""",
            """{"v":1,"type":"event.process_finished","payload":{"pid":1}}""",
        ).forEach { assertTrue("should be Unknown: $it", ProtocolCodec.decode(it) is ServerMessage.Unknown) }
    }

    @Test
    fun stats_subscribe_encoding_matches_fixture() {
        val expected = Json.parseToJsonElement(fixture("stats.subscribe")).jsonObject
        val actual = Json.parseToJsonElement(ProtocolCodec.statsSubscribe(1000)).jsonObject
        assertEquals(expected.withoutTs(), actual.withoutTs())
    }

    @Test
    fun notify_show_encoding_matches_fixture() {
        val expected = Json.parseToJsonElement(fixture("notify.show")).jsonObject
        val actual = Json.parseToJsonElement(
            ProtocolCodec.notifyShow("Posture", "Sit back: your posture has slipped."),
        ).jsonObject
        assertEquals(expected.withoutTs(), actual.withoutTs())
    }

    @Test
    fun notify_show_carries_the_level() {
        val payload = Json.parseToJsonElement(ProtocolCodec.notifyShow("t", "b", "warn")).jsonObject["payload"]!!.jsonObject
        assertEquals("warn", payload["level"]!!.jsonPrimitive.content)
    }

    @Test
    fun decodes_pong() {
        assertEquals(ServerMessage.Pong, ProtocolCodec.decode("""{"v":1,"type":"pong","payload":{}}"""))
    }

    @Test
    fun unknown_type_decodes_to_Unknown_not_exception() {
        assertEquals(ServerMessage.Unknown("stats.future"), ProtocolCodec.decode("""{"v":1,"type":"stats.future","payload":{"x":1}}"""))
    }

    @Test
    fun malformed_json_decodes_to_Unknown() {
        assertTrue(ProtocolCodec.decode("not json") is ServerMessage.Unknown)
        assertTrue(ProtocolCodec.decode("[1,2]") is ServerMessage.Unknown)
        assertTrue(ProtocolCodec.decode("""{"v":1,"type":"hello.ok","payload":{"serverName":5}}""") is ServerMessage.Unknown)
    }

    @Test
    fun missing_required_fields_decode_to_Unknown_not_exception() {
        listOf(
            """{"v":1,"type":"hello.ok","payload":{}}""",
            """{"v":1,"type":"hello.ok","payload":{"serverName":"x"}}""",
            """{"v":1,"type":"hello.error","payload":{}}""",
            """{"v":1,"type":"actions.list","payload":{}}""",
            """{"v":1,"type":"action.result","payload":{}}""",
            """{"v":1,"type":"hello.ok"}""",
        ).forEach { assertTrue("should be Unknown: $it", ProtocolCodec.decode(it) is ServerMessage.Unknown) }
    }

    @Test
    fun hello_encoding_matches_hello_fixture_fields() {
        val expected = Json.parseToJsonElement(fixture("hello")).jsonObject
        val token = expected.getValue("payload").jsonObject.getValue("deviceToken").jsonPrimitive.content
        val actual = Json.parseToJsonElement(ProtocolCodec.hello(token, "1.0")).jsonObject
        assertEquals(expected.withoutTs(), actual.withoutTs())
    }

    @Test
    fun actionRun_encoding_matches_fixture() {
        val expected = Json.parseToJsonElement(fixture("action.run")).jsonObject
        val actual = Json.parseToJsonElement(ProtocolCodec.actionRun("a1", "mute_mic")).jsonObject
        assertEquals(expected.withoutTs(), actual.withoutTs())
    }

    @Test
    fun ping_encoding_has_type_ping() {
        val actual = Json.parseToJsonElement(ProtocolCodec.ping()).jsonObject
        assertEquals("ping", actual.getValue("type").jsonPrimitive.content)
        assertEquals(buildJsonObject { }, actual.getValue("payload"))
    }
}
