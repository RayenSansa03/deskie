package com.deskcompanion.testing

import com.deskcompanion.pairing.PairedServer
import com.deskcompanion.pairing.PairingPayload
import com.deskcompanion.pairing.PairingRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakePairingRepository(initial: PairedServer? = null) : PairingRepository {
    private val state = MutableStateFlow(initial)
    override val paired: Flow<PairedServer?> = state

    val pairCalls = mutableListOf<Pair<PairingPayload, String>>()
    var pairResult: Result<PairedServer>? = null // null = succeed with a default server

    override suspend fun pair(payload: PairingPayload, deviceName: String): Result<PairedServer> {
        pairCalls += payload to deviceName
        val result = pairResult ?: Result.success(PairedServer(payload.host, payload.port, "dev-token", "RAYEN-PC"))
        result.getOrNull()?.let { state.value = it }
        return result
    }

    override suspend fun forget() { state.value = null }
}
