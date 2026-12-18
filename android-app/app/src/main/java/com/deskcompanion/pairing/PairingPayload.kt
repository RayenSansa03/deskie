package com.deskcompanion.pairing

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** What the PC's pairing QR encodes: where the server is plus a one-time token. */
data class PairingPayload(val host: String, val port: Int, val token: String, val fp: String?) {
    companion object {
        /** Null for anything that is not a well-formed payload; scanned text is untrusted. */
        fun parse(text: String): PairingPayload? {
            val obj = try {
                Json.parseToJsonElement(text) as? JsonObject
            } catch (_: SerializationException) {
                null
            } ?: return null
            val host = obj.nonBlankString("h") ?: return null
            val token = obj.nonBlankString("t") ?: return null
            val portElement = obj["p"] as? JsonPrimitive ?: return null
            if (portElement.isString) return null
            val port = portElement.intOrNull?.takeIf { it in 1..65535 } ?: return null
            return PairingPayload(host, port, token, obj.nonBlankString("fp"))
        }

        private fun JsonObject.nonBlankString(key: String): String? =
            (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
    }
}
