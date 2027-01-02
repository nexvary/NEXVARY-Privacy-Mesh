package com.nexvary.privacymesh

/** One vanilla IPv4 bridge. Never interpolate unchecked torrc directives. */
internal fun bridgeLine(input: String): String? {
    val line = input.trim(' ').removePrefix("Bridge ").trim(' ')
    val method = line.substringBefore(' ')
    if (method in setOf("obfs4","webtunnel","snowflake")) {
        if (input.length > 2048 || input.any { it.code !in 32..126 || it in "#\\\"" }) return null
        val words = line.split(Regex(" +"))
        if (words.size < 4 || !Regex("[a-fA-F0-9]{40}").matches(words[2])) return null
        val target = words[1]
        if (target.startsWith("[")) {
            if (!Regex("\\[[0-9a-fA-F:]+]:[0-9]{1,5}").matches(target) ||
                target.substringAfterLast(':').toInt() !in 1..65535) return null
            val ip = target.substringAfter('[').substringBefore(']')
            if (':' !in ip || runCatching { java.net.InetAddress.getByName(ip) }.getOrNull() !is java.net.Inet6Address) return null
        } else if (target.firstOrNull()?.isDigit() != true || bridgeLine(target) == null) return null
        val options = mutableMapOf<String,String>()
        for (item in words.drop(3)) {
            val key = item.substringBefore('=')
            val value = item.substringAfter('=',"")
            if (key.isEmpty() || value.isEmpty() || options.put(key,value) != null) return null
        }
        val allowed = when (method) {
            "obfs4" -> setOf("cert","iat-mode")
            "webtunnel" -> setOf("url","ver")
            else -> setOf("fingerprint","url","fronts","front","ice","utls-imitate","ampcache","sqsqueue","sqscreds","cdn")
        }
        if (!allowed.containsAll(options.keys)) return null
        if (method == "obfs4") {
            if (options["iat-mode"] !in setOf("0","1","2") ||
                !Regex("[A-Za-z0-9+/]{70}").matches(options["cert"].orEmpty())) return null
        } else {
            val uri = runCatching { java.net.URI(options["url"] ?: return null) }.getOrNull() ?: return null
            if (uri.scheme != "https" || uri.host == null || uri.userInfo != null) return null
        }
        return words.joinToString(" ")
    }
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
