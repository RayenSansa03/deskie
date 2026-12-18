package com.deskcompanion.pairing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class DataStorePairingRepository(
    private val dataStore: DataStore<Preferences>,
    private val client: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher,
) : PairingRepository {

    override val paired: Flow<PairedServer?> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            val host = p[HOST]
            val port = p[PORT]
            val token = p[DEVICE_TOKEN]
            val name = p[SERVER_NAME]
            if (host != null && port != null && token != null && name != null) PairedServer(host, port, token, name) else null
        }

    override suspend fun pair(payload: PairingPayload, deviceName: String): Result<PairedServer> {
        val server = try {
            requestDeviceToken(payload, deviceName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: PairingFailure) {
            return Result.failure(e)
        } catch (e: IOException) {
            return Result.failure(PairingFailure.Unreachable(e))
        }
        dataStore.edit {
            it[HOST] = server.host
            it[PORT] = server.port
            it[DEVICE_TOKEN] = server.deviceToken
            it[SERVER_NAME] = server.serverName
        }
        return Result.success(server)
    }

    override suspend fun forget() {
        dataStore.edit { it.clear() }
    }

    private suspend fun requestDeviceToken(payload: PairingPayload, deviceName: String): PairedServer =
        withContext(ioDispatcher) {
            val url = try {
                HttpUrl.Builder().scheme("http").host(payload.host).port(payload.port).addPathSegment("pair").build()
            } catch (_: IllegalArgumentException) { // typed or scanned host such as "http://1.2.3.4" or "my pc"
                throw PairingFailure.InvalidAddress()
            }
            val body = buildJsonObject {
                put("pairingToken", payload.token)
                put("deviceName", deviceName)
            }.toString().toRequestBody(JSON)
            client.newCall(Request.Builder().url(url).post(body).build()).execute().use { response ->
                when {
                    response.code == 401 -> throw PairingFailure.InvalidOrExpiredToken()
                    !response.isSuccessful -> throw PairingFailure.ServerError(response.code)
                }
                try {
                    val json = Json.parseToJsonElement(response.body.string()).jsonObject
                    PairedServer(
                        host = payload.host,
                        port = payload.port,
                        deviceToken = json.getValue("deviceToken").jsonPrimitive.content,
                        serverName = json.getValue("serverName").jsonPrimitive.content,
                    )
                } catch (_: SerializationException) {
                    throw PairingFailure.BadResponse()
                } catch (_: IllegalArgumentException) {
                    throw PairingFailure.BadResponse()
                } catch (_: NoSuchElementException) {
                    throw PairingFailure.BadResponse()
                }
            }
        }

    private companion object {
        val JSON = "application/json".toMediaType()
        val HOST = stringPreferencesKey("host")
        val PORT = intPreferencesKey("port")
        val DEVICE_TOKEN = stringPreferencesKey("device_token")
        val SERVER_NAME = stringPreferencesKey("server_name")
    }
}
