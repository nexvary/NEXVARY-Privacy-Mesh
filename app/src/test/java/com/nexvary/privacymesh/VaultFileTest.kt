package com.nexvary.privacymesh

import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Actual filesystem operations with injected capacity and pre-commit faults, no Android device. */
class VaultFileTest {
    @get:Rule val folder = TemporaryFolder()
    private val base get() = File(folder.root,"vault")
    private val current = ByteArray(72) { it.toByte() }
    private val replacement = ByteArray(84) { (it + 1).toByte() }

    @Test fun reopenAfterCommitAndRejectStaleState() {
        val file = VaultFile(base)
        val old = file.commit(current, null)
        val next = file.commit(replacement, old)
        assertNotEquals(old,next)
        assertThrows(IllegalStateException::class.java) { file.commit(current,old) }
        VaultFile(base).load { bytes,revision ->
            assertArrayEquals(replacement,bytes)
            assertEquals(next,revision)
        }
    }

    @Test fun scarceStorageRecheckedAfterReservation() {
        var free = 0L
        var attempts = 0
        val file = VaultFile(base, available = { free }, reserve = { free = it; attempts++ })
        file.commit(current,null)
        assertEquals(1,attempts)
        assertEquals(current.size + 65536L,free)
        file.checkSpace(current.size)
        assertEquals(1,attempts)
        assertArrayEquals(current,base.readBytes())
    }

    @Test fun refusalBeforeWriteWhenSpaceIsInsufficient() {
        val revision = VaultFile(base).commit(current,null)
        val full = VaultFile(base, available = { 0L }, stage = { _,_ -> fail("Staging must not begin") })
        assertThrows(IOException::class.java) { full.commit(replacement,revision) }
        assertArrayEquals(current,base.readBytes())
    }

    @Test fun interruptedStagingLeavesCommittedDataReadable() {
        val revision = VaultFile(base).commit(current,null)
        for (length in listOf(0,1,replacement.size / 2,replacement.size)) {
            val interrupted = VaultFile(base, stage = { file,bytes ->
                file.writeBytes(bytes.copyOf(length))
                throw InterruptedIOException("Simulated stop before rename")
            })
            assertThrows(InterruptedIOException::class.java) { interrupted.commit(replacement,revision) }
            assertArrayEquals(current,VaultFile(base).load { bytes,_ -> bytes })
        }
        VaultFile(base).commit(replacement,revision)
        assertArrayEquals(replacement,base.readBytes())
    }

    @Test fun rejectCorruptionBeforeRename() {
        val revision = VaultFile(base).commit(current,null)
        val damaged = VaultFile(base, stage = { file,bytes ->
            file.writeBytes(bytes.copyOf().apply { this[10]++ })
        })
        assertThrows(IllegalStateException::class.java) { damaged.commit(replacement,revision) }
        assertArrayEquals(current,base.readBytes())
    }

    @Test fun existingCorruptFileIsNeverTreatedAsFresh() {
        val file = VaultFile(base)
        val old = file.commit(current,null)
        base.writeBytes(current.copyOf(10))
        assertTrue(file.exists())
        assertThrows(IllegalArgumentException::class.java) { file.load { _,_ -> fail("Too short") } }
        assertThrows(IllegalArgumentException::class.java) { file.commit(replacement,old) }
        assertThrows(IllegalStateException::class.java) { file.commit(replacement,null) }
        assertArrayEquals(current.copyOf(10),base.readBytes())
    }

    @Test fun externalChangeDuringStagingCannotBeReplaced() {
        val old = VaultFile(base).commit(current,null)
        val changed = current.copyOf().apply { this[3]++ }
        val file = VaultFile(base, stage = { file,bytes ->
            file.writeBytes(bytes)
            base.writeBytes(changed)
        })
        assertThrows(IllegalStateException::class.java) { file.commit(replacement,old) }
        assertArrayEquals(changed,base.readBytes())
    }

    @Test fun interruptedFirstWriteOrLegacyBackupRequiresAuthentication() {
        for (suffix in listOf(".pending",".bak",".new")) {
            val destination = File(folder.root,"initial$suffix")
            val orphan = File(destination.path + suffix)
            orphan.writeBytes(current)
            val file = VaultFile(destination)
            assertTrue(file.exists())
            assertThrows(IllegalStateException::class.java) {
                file.load { _,_ -> error("Simulated authentication failure") }
            }
            assertFalse(destination.exists())
            assertArrayEquals(current,orphan.readBytes())
            file.load { bytes,_ -> check(bytes.contentEquals(current)) }
            assertArrayEquals(current,destination.readBytes())
        }
    }

    @Test fun ambiguousLegacyFilesBlockReplacement() {
        val revision = VaultFile(base).commit(current,null)
        val fallback = File(base.path + ".bak").apply { writeBytes(replacement) }
        assertThrows(IllegalStateException::class.java) {
            VaultFile(base).load { _,_ ->
                throw AssertionError("Ambiguous files must be rejected before authentication")
            }
        }
        assertThrows(IllegalStateException::class.java) { VaultFile(base).commit(current,revision) }
        assertArrayEquals(current,base.readBytes())
        assertArrayEquals(replacement,fallback.readBytes())
    }
}
