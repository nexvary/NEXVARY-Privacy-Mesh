package com.nexvary.privacymesh

/** One vanilla IPv4 bridge. Never interpolate unchecked torrc directives. */
internal fun bridgeLine(input: String): String? {
    if (input.length !in 1..160 || input.any { it.code !in 32..126 }) return null
    val fields = input.trim().removePrefix("Bridge ").trim().split(Regex(" +"))
    if (fields.size !in 1..2) return null
    val address = fields.first().split(':')
    if (address.size != 2) return null
    val octets = address[0].split('.')
    if (octets.size != 4 || octets.any { it.toIntOrNull()?.let { n -> n in 0..255 && n.toString() == it } != true }) return null
    if (octets.first().toInt() !in 1..223 || octets.first() == "127") return null
    val port = address.last().toIntOrNull() ?: return null
    if (port !in 1..65535 || port.toString() != address.last()) return null
    if (fields.size == 2 && !Regex("[A-Fa-f0-9]{40}").matches(fields.last())) return null
    return fields.joinToString(" ")
}
