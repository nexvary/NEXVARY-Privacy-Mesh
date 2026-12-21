package com.nexvary.privacymesh

/** Closed vocabulary for privacy reports. No arbitrary string values, exception text or device IDs. */
internal enum class Finding { VERIFIED, WARNING, FAILED, UNAVAILABLE, UNKNOWN, NOT_TESTED }

internal enum class TorState {
    STOPPED, STARTING, CIRCUIT, FAILED;

    fun finding(online: Boolean?) = when {
        this == FAILED -> Finding.FAILED
        online == null -> Finding.UNKNOWN
        !online || this == STOPPED -> Finding.UNAVAILABLE
        this == STARTING -> Finding.WARNING
        else -> Finding.VERIFIED
    }
}

internal data class LocalObservation(
    val online: Boolean?,
    val tor: TorState,
    val permission: Finding,
    val storage: Finding,
    val backup: Finding,
    val listeners: Map<Int, Probe> = emptyMap()
) {
    fun gateway(port: Int): Finding = when (listeners[port]) {
        null -> Finding.NOT_TESTED
        Probe.ABSENT -> Finding.UNAVAILABLE
        Probe.UNKNOWN -> Finding.UNKNOWN
        Probe.HTTP -> Finding.WARNING // HTTP syntax cannot establish protocol readiness
        Probe.TIMEOUT -> Finding.FAILED
    }

    val connectivity get() = when (online) {
        null -> Finding.UNKNOWN
        false -> Finding.UNAVAILABLE
        true -> Finding.VERIFIED // presence of a default network only
    }

    /** Generated after the picker and a fresh unlock. Never include event times or identifiers. */
    fun report(api: Int, events: List<Record>): String = buildString {
        appendLine("NEXVARY Privacy Diagnostics")
        appendLine("App=${BuildConfig.VERSION_NAME} API=$api")
        appendLine("Policy: HTTPS text only, no WebView")
        appendLine("Local observations at export")
        appendLine("DEFAULT_NETWORK=$connectivity")
        appendLine("TOR_CIRCUIT=${tor.finding(online)}")
        appendLine("PERMISSIONS=$permission")
        appendLine("STORAGE=$storage")
        appendLine("VAULT_OPEN=VERIFIED")
        appendLine("LAST_EXPORT_READBACK=$backup")
        appendLine("I2P_HTTP=${gateway(4444)}")
        appendLine("HYPHANET_HTTP=${gateway(8888)}")
        appendLine("ZERONET_HTTP=${gateway(43110)}")
        appendLine("Gateway HTTP does not establish protocol, browsing or transfer support.")
        appendLine("DNS / IPv4 / IPv6 / WebRTC / route leakage: NOT TESTED")
        for (type in Event.entries) appendLine("${type.name}=${events.count { it.event == type }}")
    }
}

/** Monotonic time only. Network or service changes immediately invalidate probe observations. */
internal class ProbeHistory {
    private var generation = 0L
    private var expires = 0L
    private var readings: Map<Int, Probe> = emptyMap()

    fun invalidate(): Long {
        readings = emptyMap()
        return ++generation
    }

    fun record(ticket: Long, now: Long, values: Map<Int, Probe>): Boolean {
        if (ticket != generation) return false
        expires = now + 30_000
        readings = values.toMap()
        return true
    }

    fun current(now: Long): Map<Int, Probe> = if (now < expires) readings else emptyMap()
}
