package com.nexvary.privacymesh

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Base64

/**
 * The owner serializes access across vault instances. Only encrypted envelopes reach disk.
 * The generation is an optimistic concurrency check, never an authentication mechanism.
 */
internal class VaultFile(
    private val base: File,
    private val available: () -> Long = { Files.getFileStore(requireNotNull(base.parentFile).toPath()).usableSpace },
    private val reserve: (Long) -> Unit = {},
    private val stage: (File, ByteArray) -> Unit = { file, bytes ->
        FileOutputStream(file).use { out ->
            out.write(bytes)
            out.fd.sync()
        }
    }
) {
    private val pending = File(base.path + ".pending")
    private val oldBackup = File(base.path + ".bak")
    private val oldNew = File(base.path + ".new")

    fun exists() = base.exists() || pending.exists() || oldBackup.exists() || oldNew.exists()

    fun checkSpace(size: Int) {
        require(size in 29..1048576)
        val required = size + 65536L
        if (available() < required) {
            reserve(required)
            if (available() < required) throw IOException("Insufficient vault space")
        }
    }

    private fun boundedRead(file: File): ByteArray {
        require(file.isFile && file.length() in 29L..1048576L)
        val bytes = ByteArray(file.length().toInt())
        file.inputStream().use { input ->
            java.io.DataInputStream(input).readFully(bytes)
            check(input.read() == -1)
        }
        return bytes
    }

    private fun generation(bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun promote(file: File) {
        // Never fall back to delete + copy on a filesystem without atomic rename support.
        Files.move(file.toPath(), base.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    /** Validate the entire envelope and its schema before recovering a sole interrupted write. */
    fun <T> load(authenticate: (ByteArray, String) -> T): T {
        val source = when {
            oldBackup.exists() && base.exists() -> error("Ambiguous legacy vault")
            base.exists() -> base
            else -> listOf(oldBackup, oldNew, pending).single { it.exists() }
        }
        val bytes = boundedRead(source)
        val result = authenticate(bytes, generation(bytes))
        if (source != base) promote(source)
        return result
    }

    private fun checkCurrent(expected: String?) {
        if (expected == null) check(!exists())
        else check(!oldBackup.exists() && generation(boundedRead(base)) == expected)
    }

    /** A stale screen, missing file or externally corrupted ciphertext cannot replace the vault. */
    fun commit(envelope: ByteArray, expected: String?): String {
        checkCurrent(expected)
        checkSpace(envelope.size)
        val revision = generation(envelope)
        stage(pending, envelope)
        check(boundedRead(pending).contentEquals(envelope))
        if (expected != null) checkCurrent(expected)
        else check(!base.exists() && !oldBackup.exists() && !oldNew.exists())
        promote(pending)
        return revision
    }
}
