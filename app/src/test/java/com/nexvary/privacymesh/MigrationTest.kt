package com.nexvary.privacymesh

import java.io.File
import java.util.Base64
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MigrationTest {
    @get:Rule val folder = TemporaryFolder()
    private val sample get() = requireNotNull(javaClass.getResource("/synthetic.nxb1")).readText().trim()
    private val pass get() = "example-only".toCharArray()
    private val local = State(events = listOf(Record(1,Event.CREATED)), gate = Gate(3), days = 30,
        verifier = "synthetic verifier", revision = "synthetic revision")

    @Test fun referenceExportThenRestoreAndReexport() {
        val legacy = Backup.open(sample,pass)
        val restored = local.restored(legacy)
        assertEquals(local.copy(id = legacy.id,contacts = legacy.people),restored)
        assertEquals(restored,restored.restored(legacy))
        val exported = Backup.seal(Snapshot(restored.id,restored.contacts),pass)
        assertNotEquals(sample,exported)
        assertEquals(legacy,Backup.open(exported,pass))
        assertEquals(1,restored.contacts.size)
        assertTrue(restored.contacts.single().verified)
    }

    @Test fun cancelPreviewAndFailedDecodeDoNotWrite() {
        // A test-only NXB1 file stands in for the encrypted envelope on this JVM.
        val base = File(folder.root,"vault")
        val file = VaultFile(base)
        val bytes = Backup.seal(Snapshot(local.id,local.contacts),pass).toByteArray()
        val revision = file.commit(bytes,null)
        val preview = local.restored(Backup.open(sample,pass))
        assertNotEquals(local.id,preview.id)
        // Dismiss preview by returning without committing it.
        assertThrows(Exception::class.java) { Backup.open(sample.dropLast(2),pass) }
        val recovered = VaultFile(base).load { raw,stamp ->
            assertEquals(revision,stamp)
            assertArrayEquals(bytes,raw)
            Backup.open(String(raw,Charsets.US_ASCII),pass)
        }
        assertEquals(Snapshot(local.id,local.contacts),recovered)
    }

    @Test fun authenticatedCorruptionAndOversizeInputAreRejected() {
        val prefix = sample.substringBeforeLast('.') + "."
        val bytes = Base64.getUrlDecoder().decode(sample.substringAfterLast('.'))
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        val corrupted = prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        assertThrows(javax.crypto.AEADBadTagException::class.java) { Backup.open(corrupted,pass) }
        assertThrows(IllegalArgumentException::class.java) { Backup.open("x".repeat(1048577),pass) }
    }

    @Test fun qrPayloadAndAliasValidation() {
        val id = Backup.identity()
        assertEquals(id,Backup.qrIdentity("nexvary:identity:$id"))
        for (bad in listOf(id,"https://example.invalid","nexvary:identity:","nexvary:identity:bad",
            "nexvary:identity:$id\n","nexvary:identity:nexvary:identity:$id"))
            assertThrows(IllegalArgumentException::class.java) { Backup.qrIdentity(bad) }
        assertTrue(Backup.validAlias("مُختبر"))
        for (bad in listOf("","  ","\u202eTest","\ud800","x".repeat(41),"test\n"))
            assertFalse(Backup.validAlias(bad))
    }

    @Test fun partialOrDuplicateContactListsAreRejectedAsAWhole() {
        val first = Contact("lab",Backup.identity(),1,false)
        for (second in listOf(first.copy(name = "Duplicate"),first.copy(id = "bad id"),
            first.copy(id = Backup.identity(),created = -1),first.copy(id = Backup.identity(),name = ""))) {
            assertThrows(IllegalArgumentException::class.java) {
                local.restored(Snapshot(Backup.identity(),listOf(first,second)))
            }
        }
        assertTrue(local.contacts.isEmpty())
    }

    @Test fun stateAndContactDebugStringsAreRedacted() {
        val person = Contact("synthetic name",Backup.identity(),1,true)
        val snapshot = Snapshot(Backup.identity(),listOf(person))
        val state = local.restored(snapshot)
        val dump = "$state $person $snapshot"
        for (value in listOf(person.name,person.id,snapshot.id,state.salt,state.verifier))
            assertFalse(dump.contains(value))
    }
}
