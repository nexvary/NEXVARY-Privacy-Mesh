package com.nexvary.privacymesh

import java.security.SecureRandom
import org.junit.Assert.*
import org.junit.Test

class QualificationTest {
    @Test fun thirtyIndependentNxb1RestoresPerSupportedSize() {
        val random = SecureRandom()
        val original = State(days=90)
        repeat(120) { trial ->
            val count = listOf(0,10,100,250)[trial % 4]
            val rows = List(count) {
                Contact("مثال + 🌿 Mesh".padEnd(40,'x'),Backup.identity(),it.toLong(),it%2==0)
            }
            val secret = CharArray(30) { 'a' + random.nextInt(26) }
            try {
                val expected = Snapshot(Backup.identity(),rows)
                val copy = Backup.open(Backup.seal(expected,secret),secret)
                val restored = original.restored(copy)
                assertEquals(expected.id,restored.id)
                assertEquals(rows,restored.contacts)
                assertEquals(90,restored.days)
                assertTrue(original.contacts.isEmpty())
            } finally { secret.fill(0.toChar()) }
        }
    }

    @Test fun rejectedExtraRecordLeavesOriginalUnchanged() {
        val contacts = List(250) { Contact("Lab",Backup.identity(),it.toLong(),false) }
        val current = State(contacts=contacts)
        val incoming = Snapshot(current.id,contacts + Contact("Extra",Backup.identity(),250,true))
        assertThrows(IllegalArgumentException::class.java) { current.restored(incoming) }
        assertEquals(250,current.contacts.size)
    }

    @Test fun concurrentCancellationNeverMutatesOwnedInput() {
        val input = CharArray(8) { '7' }
        val pending = PendingPin(input)
        pending.consume { value ->
            Thread { pending.cancel() }.apply { start(); join() }
            assertTrue(value.all { it == '7' })
        }
        assertTrue(input.all { it.code == 0 })
    }
}
