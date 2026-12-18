package com.deskcompanion.pairing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PairingPayloadTest {
    @Test
    fun parse_valid_payload() {
        assertEquals(
            PairingPayload("192.168.1.20", 8765, "tok", null),
            PairingPayload.parse("""{"h":"192.168.1.20","p":8765,"t":"tok"}"""),
        )
        assertEquals("AB:CD", PairingPayload.parse("""{"h":"h","p":1,"t":"t","fp":"AB:CD"}""")?.fp)
    }

    @Test
    fun parse_rejects_garbage_missing_fields_bad_port() {
        listOf(
            "", "not json", "[]", "{}",
            """{"h":"h","p":8765}""",
            """{"h":"h","t":"t"}""",
            """{"p":8765,"t":"t"}""",
            """{"h":"h","p":0,"t":"t"}""",
            """{"h":"h","p":70000,"t":"t"}""",
            """{"h":"h","p":"8765","t":"t"}""",
            """{"h":"","p":8765,"t":"t"}""",
            """{"h":"h","p":8765,"t":" "}""",
            """{"h":5,"p":8765,"t":"t"}""",
        ).forEach { assertNull("should reject: $it", PairingPayload.parse(it)) }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PairingRepositoryTest {
    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { runCatching { server.close() } }

    private fun kotlinx.coroutines.test.TestScope.repo(): PairingRepository {
        return DataStorePairingRepository(InMemoryPreferencesDataStore(), OkHttpClient(), UnconfinedTestDispatcher(testScheduler))
    }

    private fun payload() = PairingPayload(server.hostName, server.port, "pairing-tok", null)

    @Test
    fun pair_success_stores_server() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("""{"deviceToken":"dev-tok","serverName":"RAYEN-PC"}""").build())
        val repo = repo()

        val result = repo.pair(payload(), "Galaxy S21 FE")

        val expected = PairedServer(server.hostName, server.port, "dev-tok", "RAYEN-PC")
        assertEquals(expected, result.getOrNull())
        assertEquals(expected, repo.paired.first())
        val req = server.takeRequest()
        assertEquals("/pair", req.url.encodedPath)
        val body = req.body!!.utf8()
        assertTrue(body.contains("pairing-tok") && body.contains("Galaxy S21 FE"))
    }

    @Test
    fun pair_401_returns_failure_and_stores_nothing() = runTest {
        server.enqueue(MockResponse.Builder().code(401).body("""{"detail":"invalid"}""").build())
        val repo = repo()

        val result = repo.pair(payload(), "phone")

        assertTrue(result.exceptionOrNull() is PairingFailure.InvalidOrExpiredToken)
        assertNull(repo.paired.first())
    }

    @Test
    fun pair_network_error_returns_failure() = runTest {
        val repo = repo()
        val p = payload()
        server.close()

        val result = repo.pair(p, "phone")

        assertTrue(result.exceptionOrNull() is PairingFailure.Unreachable)
        assertNull(repo.paired.first())
    }

    @Test
    fun pair_malformed_success_body_is_BadResponse() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("<html>captive portal</html>").build())
        val repo = repo()
        assertTrue(repo.pair(payload(), "phone").exceptionOrNull() is PairingFailure.BadResponse)
        assertNull(repo.paired.first())
    }

    @Test
    fun pair_with_an_unusable_host_returns_failure_instead_of_crashing() = runTest {
        val repo = repo()
        listOf("http://192.168.1.20", "my pc", "192.168.1.20/pair", "").forEach { host ->
            val result = repo.pair(PairingPayload(host, 8765, "tok", null), "phone")
            assertTrue("host '$host' should fail cleanly", result.exceptionOrNull() is PairingFailure.InvalidAddress)
        }
        assertNull(repo.paired.first())
    }

    @Test
    fun forget_clears_store() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("""{"deviceToken":"d","serverName":"S"}""").build())
        val repo = repo()
        repo.pair(payload(), "phone")
        assertNotNull(repo.paired.first())

        repo.forget()

        assertNull(repo.paired.first())
    }
}

/**
 * In-memory stand-in for the file-backed store. The real DataStore commits by renaming a temp file over the
 * existing one, which Windows refuses; that only matters on a Windows unit-test host, so the file-backed
 * behaviour is verified on the device (Task 15).
 */
class InMemoryPreferencesDataStore : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    override val data = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        val updated = transform(state.value)
        state.value = updated
        return updated
    }
}
