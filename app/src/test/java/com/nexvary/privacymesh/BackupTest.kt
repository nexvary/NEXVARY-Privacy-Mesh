package com.nexvary.privacymesh

import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    private val sample get() = requireNotNull(javaClass.getResource("/synthetic.nxb1")).readText().trim()
    private val pass get() = "example-only".toCharArray()
    private val data = Snapshot("nx-AAAAAAAAAAAAAAAAAAAAAAAA",listOf(
        Contact("مختبر","nx-BBBBBBBBBBBBBBBBBBBBBBBB",123456789,true)))
    @Test fun actual102Export() { assertEquals(data, Backup.open(sample,pass)) }
    @Test fun roundTrip() {
        val encoded = Backup.seal(data,pass)
        assertNotEquals(sample,encoded)
        assertEquals(data, Backup.open(encoded,pass))
    }
    @Test fun wrongPassword() {
        assertThrows(javax.crypto.AEADBadTagException::class.java) {
            Backup.open(sample,"wrong-example".toCharArray())
        }
    }
    @Test fun damaged() {
        for (bad in listOf("",sample.take(50),sample.dropLast(12),sample+"=",sample.replace("NXB1","NXB2"),
            sample.substring(0,54)+"!"+sample.substring(55)))
            assertTrue(runCatching { Backup.open(bad,pass) }.isFailure)
    }
    @Test fun ambiguousData() {
        assertThrows(IllegalArgumentException::class.java) { Backup.seal(data.copy(people=data.people+data.people),pass) }
        assertThrows(IllegalArgumentException::class.java) { Backup.normalize("nx-bad id") }
    }
    @Test fun identity() {
        val id = Backup.identity()
        assertEquals(27,id.length)
        assertEquals(id,Backup.normalize("nexvary:identity:$id"))
        assertEquals(17,Backup.fingerprint(id).length)
    }
}
