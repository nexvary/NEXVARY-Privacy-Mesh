package com.nexvary.privacymesh

import java.net.URI
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

enum class Route { TOR, I2P }
data class Target(val uri: URI, val route: Route)

object Policy {
    private val label = Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")
    // V3 version byte 0x03 occupies the last 8 bits. Tor validates the full checksum.
    private val onion = Regex("[a-z2-7]{54}[aiqy]d")
    private val b32 = Regex("[a-z2-7]{51}[aq]")
    fun classify(raw: String): Target? {
        if (raw.length !in 1..2048 || raw.any { it.code !in 33..126 }) return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val host = uri.host ?: return null
        if (uri.scheme != "https" || uri.rawAuthority != host || uri.fragment != null ||
            host.length > 253 || '%' in raw || uri.normalize() != uri || uri.rawPath.split("/").any { it == "." || it == ".." }) return null
        // The URL shown for confirmation and the outgoing request must agree.
        val wire = raw.toHttpUrlOrNull() ?: return null
        if (wire.host != host || wire.encodedPath != uri.rawPath.ifEmpty { "/" } ||
            wire.encodedQuery != uri.rawQuery || wire.username.isNotEmpty() || wire.password.isNotEmpty()) return null
        val parts = host.split('.')
        if (parts.size < 2 || parts.any { !label.matches(it) || it.startsWith("xn--") }) return null
        val route = when (parts.last()) {
            "onion" -> if (parts.size == 2 && onion.matches(parts.first())) Route.TOR else return null
            "i2p" -> if (parts.size == 3 && parts[1] == "b32" && b32.matches(parts.first())) Route.I2P else return null
            else -> return null
        }
        return Target(uri, route)
    }
}
data class Gate(val failures: Int = 0, val until: Long = 0) {
    fun locked(now: Long) = now < until
    fun reject(now: Long) = when {
        locked(now) -> this
        failures >= 9 -> Gate(10, now + 300_000)
        failures >= 7 -> Gate(failures + 1, now + 120_000)
        failures >= 4 -> Gate(failures + 1, now + 30_000)
        else -> Gate(failures + 1)
    }
}
enum class Event { CREATED, OPENED, CONTACT, ROTATED, REQUEST, FAILED }
data class Record(val time: Long, val event: Event)
fun retained(events: List<Record>, now: Long, days: Int = 7) =
    events.filter { it.time in (now - days * 86400000L)..now }.takeLast(100)
