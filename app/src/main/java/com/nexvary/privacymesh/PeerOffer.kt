package com.nexvary.privacymesh

internal class Offer(val ip: String, val port: Int, val issued: Long)

/** Order advertisements from the same host only. TLS still verifies the selected endpoint. */
internal fun preferredOffer(offers: Collection<Offer>): Offer? {
    val first = offers.firstOrNull() ?: return null
    return offers.filter { it.ip == first.ip }.maxBy { it.issued }
}
