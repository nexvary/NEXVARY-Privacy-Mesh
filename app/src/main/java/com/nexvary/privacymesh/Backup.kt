package com.nexvary.privacymesh

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class Contact(val name: String, val id: String, val created: Long, val verified: Boolean) {
    override fun toString() = "Contact(redacted)"
}
data class Snapshot(val id: String, val people: List<Contact>) {
    override fun toString() = "Snapshot(redacted)"
}

object Backup {
    const val FORMAT = "NXB1"
    private val random = SecureRandom()
    private fun randomBytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }
    private fun encode(value: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(value)
    private fun decode(value: String) = Base64.getUrlDecoder().decode(value).also { require(encode(it) == value) }
    private fun text(value: ByteArray) = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(value)).toString()
    fun identity() = "nx-" + encode(randomBytes(18))
    private const val QR_PREFIX = "nexvary:identity:"
    private val generatedId = Regex("nx-[A-Za-z0-9_-]{24}")
    private fun displaySafe(value: String): Boolean =
        value.none { it.isISOControl() || it.category == CharCategory.FORMAT } &&
            Charsets.UTF_8.newEncoder().canEncode(value)

    fun validAlias(alias: String) = alias.length in 1..40 && alias == alias.trim() && displaySafe(alias)

    fun qrIdentity(raw: String): String {
        require(raw.startsWith(QR_PREFIX,true))
        return raw.substring(QR_PREFIX.length).also { require(generatedId.matches(it)) }
    }

    fun normalize(raw: String): String {
        val trimmed = raw.trim()
        val id = if (trimmed.startsWith(QR_PREFIX,true)) trimmed.drop(QR_PREFIX.length).trim() else trimmed
        require(id.length in 3..512 && !id.startsWith(QR_PREFIX,true) && id.none { it.isWhitespace() } && displaySafe(id))
        return id
    }
    fun fingerprint(id: String) = MessageDigest.getInstance("SHA-256").digest(normalize(id).toByteArray())
        .take(6).joinToString(":") { "%02X".format(it) }

    internal fun validate(data: Snapshot): Snapshot {
        require(normalize(data.id) == data.id && data.people.size <= 250)
        val seen = HashSet<String>()
        for (contact in data.people) {
            require(validAlias(contact.name))
            require(normalize(contact.id) == contact.id && seen.add(contact.id) && contact.created >= 0)
        }
        return data
    }

    // The legacy password derivation cost is fixed by the NXB1 file format.
    private fun crypt(mode: Int, pass: CharArray, salt: ByteArray, nonce: ByteArray, data: ByteArray): ByteArray {
        require(pass.size in 8..128 && '\u0000' !in pass && salt.size == 16 && nonce.size == 12)
        val spec = PBEKeySpec(pass,salt,120000,256)
        val key = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
            finally { spec.clearPassword() }
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(mode,SecretKeySpec(key,"AES"),GCMParameterSpec(128,nonce))
            cipher.updateAAD(FORMAT.toByteArray())
            cipher.doFinal(data)
        } finally { key.fill(0) }
    }

    fun seal(snapshot: Snapshot, pass: CharArray): String {
        val data = validate(snapshot.copy(people = snapshot.people.toList()))
        val lines = data.people.joinToString("\n") {
            listOf(encode(it.name.toByteArray()),encode(it.id.toByteArray()),it.created,if (it.verified) 1 else 0).joinToString("|")
        }
        val plain = (data.id + "\n" + lines).toByteArray()
        val salt = randomBytes(16)
        val nonce = randomBytes(12)
        return try {
            val content = crypt(Cipher.ENCRYPT_MODE,pass,salt,nonce,plain)
            listOf(FORMAT,encode(salt),encode(nonce),encode(content)).joinToString(".")
        } finally { plain.fill(0) }
    }

    fun open(raw: String, pass: CharArray): Snapshot {
        require(raw.length in 1..1048576)
        require(raw.all { it.code in 32..126 || it == '\n' || it == '\r' || it == '\t' })
        val parts = raw.trim().split('.',limit=5)
        require(parts.size == 4 && parts.first() == FORMAT)
        require(parts[1].length == 22 && parts[2].length == 16 && parts[3].length >= 22)
        val plain = crypt(Cipher.DECRYPT_MODE,pass,decode(parts[1]),decode(parts[2]),decode(parts[3]))
        try {
            val payload = text(plain)
            val id = payload.substringBefore('\n')
            val rows = payload.substringAfter('\n',"")
            val contacts = if (rows.isEmpty()) emptyList() else rows.split('\n',limit=251).map { row ->
                val fields = row.split('|',limit=5)
                require(fields.size in 3..4)
                val verified = when (fields.getOrNull(3)) {
                    null, "0" -> false
                    "1" -> true
                    else -> error("Invalid flag")
                }
                Contact(text(decode(fields[0])),text(decode(fields[1])),fields[2].toLong(),verified)
            }
            return validate(Snapshot(id,contacts))
        } finally { plain.fill(0) }
    }
}

/** Distinguish a readable but damaged export from an unavailable document provider. */
internal fun checkBackupCopy(expected: ByteArray, open: () -> java.io.InputStream?,
                            authenticate: (String) -> Boolean): Finding {
    return try {
        val stream = open() ?: return Finding.UNKNOWN
        stream.use { input ->
            val actual = ByteArray(expected.size)
            try {
                java.io.DataInputStream(input).readFully(actual)
            } catch (_: java.io.EOFException) {
                return Finding.FAILED
            }
            if (input.read() != -1 || !actual.contentEquals(expected)) return Finding.FAILED
            if (authenticate(String(actual, Charsets.US_ASCII))) Finding.VERIFIED else Finding.FAILED
        }
    } catch (_: Exception) {
        Finding.UNKNOWN
    }
}
