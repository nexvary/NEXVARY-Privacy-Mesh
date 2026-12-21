package com.nexvary.privacymesh

import org.junit.Assert.*
import org.junit.Test

class OpeningTest {
    @Test fun asciiOnlyAndBounds() {
        for (n in 0..15) assertEquals(n in 6..12,validPin("1".repeat(n)))
        for (s in listOf("١٢٣٤٥٦","123456\n","12345x")) assertFalse(validPin(s))
    }
    @Test fun singleOwnerAndWipeOnException() {
        val value = CharArray(6) { '1' }
        val pending = PendingPin(value)
        assertTrue(runCatching { pending.consume { throw java.io.IOException() } }.isFailure)
        assertTrue(value.all { it.code == 0 })
        assertTrue(runCatching { pending.consume { true } }.isFailure)
    }
    @Test fun pauseBeforeSchedulingDiscardsRequest() {
        val value = CharArray(6) { '2' }
        val pending = PendingPin(value)
        pending.cancel()
        assertTrue(value.all { it.code == 0 })
        assertThrows(IllegalStateException::class.java) { pending.consume { fail() } }
    }
    @Test fun lockedCannotInvokeVerifierOrWriter() {
        val denied = decide(State(gate=Gate(5,101)),100,{ error("unexpected check") },{ error("unexpected save") })
        assertTrue((denied as Access.Denied).locked)
    }
    @Test fun rejectAndSuccessPersistExactlyOnce() {
        var writes = 0
        var saved = State(gate=Gate(4))
        fun commit(next: State): State { writes++; saved=next; return next }
        assertTrue((decide(saved,100,{false},::commit) as Access.Denied).locked)
        assertEquals(5,saved.gate.failures)
        assertEquals(1,writes)
        val opened = decide(saved,30100,{true},::commit) as Access.Open
        assertEquals(2,writes)
        assertEquals(Gate(),opened.record.gate)
        assertEquals(Event.OPENED,opened.record.events.last().event)
    }
    @Test fun writeFailureNeverGrantsAccess() {
        assertThrows(java.io.IOException::class.java) {
            decide(State(),100,{true},{ throw java.io.IOException() })
        }
    }
    @Test fun existingVerifierAndMutableCredentials() {
        val input = CharArray(6) { ('1'.code+it).toChar() }
        val state = State()
        val spec = javax.crypto.spec.PBEKeySpec(input,state.salt.toByteArray(),600000,256)
        val legacy = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        assertTrue(state.copy(verifier=java.util.Base64.getEncoder().encodeToString(legacy)).check(input))
        assertTrue(input.all { it.code==0 })
        legacy.fill(0)
    }
    @Test fun twentyRoundTripsAndUnsupportedSizes() {
        for (n in listOf(10,100,250,1000,10000)) {
            val sample = Snapshot(Backup.identity(),List(n) {
                Contact("رفيق 🌿 Mesh $it".padEnd(40,'x'),Backup.identity(),it.toLong(),it%2==0)
            })
            if (n>250) assertThrows(IllegalArgumentException::class.java) { Backup.validate(sample) }
            else repeat(if(n==250) 8 else 6) {
                val blob = Backup.seal(sample,"example-only".toCharArray())
                assertEquals(sample,Backup.open(blob,"example-only".toCharArray()))
            }
        }
    }
}
