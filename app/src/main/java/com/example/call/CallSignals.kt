package com.example.call

/** Pure helpers for the hidden call-signal messages ("callId|action|video|…"). */
object CallSignals {
    /** Accept a call invite up to ±5 min off the server clock (many phone clocks drift). */
    fun isFreshCallInvite(ageMs: Long): Boolean = ageMs in -300_000L..300_000L

    private val FINISHING = setOf("end", "missed", "decline", "accept")

    /** Calls that already ended / were declined / cancelled / answered (payloads without the prefix). */
    fun finishedCallIds(payloads: List<String>): Set<String> =
        payloads.mapNotNull { payload ->
            val parts = payload.split("|")
            val id = parts.getOrNull(0)?.trim().orEmpty()
            val action = parts.getOrNull(1)?.trim().orEmpty()
            id.takeIf { it.isNotEmpty() && action in FINISHING }
        }.toSet()

    const val GATHER_MAX_MS = 3_000L

    /**
     * Whether to keep waiting for ICE candidates before sending the SDP. Waiting for
     * "complete" can take many seconds when a server is slow or dead, so stop as soon
     * as the useful candidates are in.
     */
    fun shouldKeepGathering(waitedMs: Long, haveSrflx: Boolean, haveRelay: Boolean, turnConfigured: Boolean): Boolean = when {
        waitedMs >= GATHER_MAX_MS -> false
        haveRelay && waitedMs >= 250 -> false
        !turnConfigured && haveSrflx && waitedMs >= 500 -> false
        turnConfigured && haveSrflx && waitedMs >= 2_000 -> false
        else -> true
    }
}
