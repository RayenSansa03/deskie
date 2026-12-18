package com.deskcompanion.pairing

import kotlinx.coroutines.flow.Flow

/** A PC this phone is paired with. [deviceToken] is the long-lived credential for the WebSocket `hello`. */
data class PairedServer(val host: String, val port: Int, val deviceToken: String, val serverName: String)

/** Why pairing failed; the repository maps every platform exception to one of these. */
sealed class PairingFailure(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class InvalidOrExpiredToken : PairingFailure("The pairing code was rejected. Show a fresh QR code on the PC.")
    class Unreachable(cause: Throwable) : PairingFailure("Cannot reach the PC. Check Wi-Fi and the firewall.", cause)
    class ServerError(val code: Int) : PairingFailure("The PC answered with HTTP $code.")
    class BadResponse : PairingFailure("The PC sent an unexpected answer.")
    class InvalidAddress : PairingFailure("That PC address is not valid. Use the IP address only, for example 192.168.1.20.")
}

interface PairingRepository {
    /** The paired PC, or null when this phone is not paired. */
    val paired: Flow<PairedServer?>
    suspend fun pair(payload: PairingPayload, deviceName: String): Result<PairedServer>
    suspend fun forget()
}
