package com.nexvary.privacymesh

/** Local installation certificates only. No automatic acceptance, no inclusion in NXB1. */
data class PeerTrust(val trusted: Set<String> = emptySet(), val blocked: Set<String> = emptySet()) {
    private val pattern = Regex("[0-9A-F]{64}")
    init {
        require(trusted.size <= 32 && blocked.size <= 32)
        require(trusted.intersect(blocked).isEmpty() && (trusted + blocked).all(pattern::matches))
    }
    fun accepts(pin: String) = pattern.matches(pin) && pin !in blocked
    fun remember(pin: String): PeerTrust {
        require(accepts(pin))
        return copy(trusted = trusted + pin)
    }
    fun block(pin: String) = PeerTrust(trusted - pin,blocked + pin)
    fun forget(pin: String) = PeerTrust(trusted - pin,blocked - pin)
    override fun toString() = "PeerTrust(redacted)"
}
