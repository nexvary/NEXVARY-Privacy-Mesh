package com.nexvary.privacymesh

import java.net.InetAddress
import java.security.MessageDigest

internal class Relay(val ip: String, val port: Int, val user: String, val password: String) {
    val address: InetAddress
    init {
        val octets = ip.split('.')
        require(octets.size == 4 && octets.all { it.toIntOrNull() in 0..255 && it.toInt().toString() == it })
        address = InetAddress.getByAddress(octets.map { it.toInt().toByte() }.toByteArray())
        require(!address.isAnyLocalAddress && !address.isLoopbackAddress && !address.isMulticastAddress)
        require(port in 1024..65535)
        require((user.isEmpty() && password.isEmpty()) || (user.isNotBlank() && password.isNotBlank()))
    }
    fun room(a: String, b: String): ByteArray {
        require(a != b && listOf(a,b).all { it.matches(Regex("[A-F0-9]{64}")) })
        return MessageDigest.getInstance("SHA-256").digest(("mesh48:"+listOf(a,b).sorted().joinToString(":")).toByteArray())
    }
}
