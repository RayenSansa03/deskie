package com.deskcompanion.core.protocol

import kotlinx.serialization.Serializable

/** One button the PC offers. Mirrors an entry of `actions.list` (paths and commands never reach the phone). */
@Serializable
data class ActionInfo(
    val id: String,
    val label: String,
    val icon: String,
    val category: String,
    val confirm: Boolean = false,
)

data class GpuStats(val usage: Int, val memUsedGb: Double, val memTotalGb: Double, val tempC: Int?)

/** One `stats` sample; [gpu] is null when the PC has no NVIDIA GPU, [cpuTempC] is null on Windows. */
data class PcStats(
    val cpuUsage: Int,
    val cpuTempC: Int?,
    val ramUsedGb: Double,
    val ramTotalGb: Double,
    val gpu: GpuStats?,
)

/** [branch] is null when the folder is not a git repository; [ahead]/[behind] are null without a remote. */
data class ProjectInfo(
    val name: String,
    val branch: String?,
    val changed: Int,
    val ahead: Int?,
    val behind: Int?,
    val lastCommitAt: Long?,
    val lastSubject: String?,
)

/** Everything the PC server can send, decoded. Unrecognised input maps to [Unknown], never an exception. */
sealed interface ServerMessage {
    data class HelloOk(val serverName: String, val catalogVersion: Int) : ServerMessage
    data class HelloError(val code: String) : ServerMessage
    data class ActionsList(val actions: List<ActionInfo>) : ServerMessage
    data class ActionResult(val id: String?, val ok: Boolean, val error: String?) : ServerMessage
    data class Stats(val stats: PcStats) : ServerMessage
    /** [pid] is null for the GPU-idle heuristic, which cannot know which process ended. */
    data class ProcessFinished(val name: String, val pid: Int?, val runtimeSec: Long) : ServerMessage
    /** The program in front on the PC and its keys; [app] is null when we have none for it. */
    data class ContextUpdate(val app: String?, val actions: List<ActionInfo>) : ServerMessage
    /** The song playing on the PC; [title] is null when nothing is. [art] is a base64 picture. */
    data class MediaUpdate(val title: String?, val artist: String?, val playing: Boolean, val art: String?) : ServerMessage
    /** The watched repository (null when the PC has none configured) and its launch keys. */
    data class ProjectUpdate(val project: ProjectInfo?, val actions: List<ActionInfo>) : ServerMessage
    /** Outcome of a pull: `updated`, `up_to_date`, `no_remote` or `failed`. */
    data class PullResult(val result: String) : ServerMessage
    data object Pong : ServerMessage
    data class Unknown(val type: String) : ServerMessage
}
