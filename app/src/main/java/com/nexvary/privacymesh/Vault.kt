package com.nexvary.privacymesh

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

data class State(
    val id: String = Backup.identity(),
    val contacts: List<Contact> = emptyList(),
    val events: List<Record> = emptyList(),
    val salt: String = UUID.randomUUID().toString(),
    val verifier: String = "",
    val gate: Gate = Gate(),
    val days: Int = 7,
    internal val revision: String? = null
) {
    override fun toString() = "State(redacted)"

    fun event(type: Event): State {
        val now = System.currentTimeMillis()
        return copy(events = retained(events + Record(now,type), now,days))
    }

    /** No disk writes occur during parsing or preview. The caller commits after confirmation. */
    fun restored(snapshot: Snapshot): State {
        val incoming = Backup.validate(snapshot.copy(people = snapshot.people.toList()))
        return copy(id = incoming.id, contacts = incoming.people)
    }

    fun check(pin: String): Boolean {
        val candidate = derive(pin)
        return try {
            MessageDigest.isEqual(candidate, Base64.getDecoder().decode(verifier))
        } finally { candidate.fill(0) }
    }

    fun hash(pin: String): String {
        val bytes = derive(pin)
        return try { Base64.getEncoder().encodeToString(bytes) } finally { bytes.fill(0) }
    }

    private fun derive(pin: String): ByteArray {
        require(pin.matches(Regex("[0-9]{6,12}")))
        val chars = pin.toCharArray()
        val spec = try { PBEKeySpec(chars,salt.toByteArray(),600000,256) } finally { chars.fill('\u0000') }
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally { spec.clearPassword() }
    }
}

// Storage executor only. The lock also covers separate Activities inside this single-process app.
class Vault(context: Context) {
    private companion object {
        val lock = Any()
        const val ALIAS = "mesh-v2"
    }

    private val file by lazy { VaultFile(File(context.noBackupFilesDir,"vault2")) }
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun exists(): Boolean = synchronized(lock) { file.exists() || store().containsAlias(ALIAS) }
    private fun key() = store().getKey(ALIAS,null) as SecretKey

    fun create(pin: String): State = synchronized(lock) {
        check(!exists())
        file.checkSpace(4096)
        val initial = State().event(Event.CREATED)
        val state = initial.copy(verifier = initial.hash(pin))
        val generator = KeyGenerator.getInstance("AES","AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes("GCM").setEncryptionPaddings("NoPadding").setKeySize(256).build())
        persist(state, generator.generateKey())
    }

    fun save(state: State): State = synchronized(lock) {
        check(state.revision != null)
        persist(state, key())
    }

    private fun persist(state: State, key: SecretKey): State {
        val clean = state.copy(contacts = state.contacts.toList(),
            events = retained(state.events,System.currentTimeMillis(),state.days))
        validate(clean)
        val json = JSONObject().put("days",clean.days).put("id",clean.id).put("salt",clean.salt).put("hash",clean.verifier)
            .put("people",JSONArray().apply {
                clean.contacts.forEach { put(JSONArray().put(it.name).put(it.id).put(it.created).put(it.verified)) }
            }).put("failures",clean.gate.failures)
            .put("until",clean.gate.until).put("events",JSONArray().apply {
                clean.events.forEach { put(JSONArray().put(it.time).put(it.event.name)) }
            })
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key)
        check(cipher.iv.size == 12)
        val plain = json.toString().toByteArray()
        val encrypted = try { cipher.iv + cipher.doFinal(plain) } finally { plain.fill(0) }
        return clean.copy(revision = file.commit(encrypted, clean.revision))
    }

    fun read(): State = synchronized(lock) {
        file.load { bytes, revision ->
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes,0,12))
            val plain = cipher.doFinal(bytes,12,bytes.size-12)
            try {
                val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(plain)).toString()
                parse(JSONObject(text), revision).also { validate(it) }
            } finally { plain.fill(0) }
        }
    }

    private fun validate(state: State) {
        Backup.validate(Snapshot(state.id,state.contacts))
        require(state.days in setOf(7,30,90,365))
        require(state.salt.isNotEmpty() && Base64.getDecoder().decode(state.verifier).size == 32)
        require(state.gate.failures in 0..10 && state.gate.until >= 0)
        require(state.events.size <= 100)
    }

    private fun parse(json: JSONObject, revision: String): State {
        val contacts = if (json.has("people")) {
            val people = json.getJSONArray("people")
            require(people.length() <= 250)
            List(people.length()) { people.getJSONArray(it).run {
                require(length() == 4)
                Contact(getString(0),getString(1),getLong(2),getBoolean(3))
            } }
        } else {
            val old = json.getJSONObject("contacts")
            require(old.length() <= 250)
            old.keys().asSequence().map { Contact(it,old.getString(it),0,false) }.toList()
        }
        val events = json.getJSONArray("events")
        require(events.length() <= 100)
        val records = List(events.length()) { events.getJSONArray(it).let { pair ->
            Record(pair.getLong(0),Event.valueOf(pair.getString(1)))
        } }
        val days = if (json.has("days")) json.getInt("days") else 7
        return State(json.getString("id"),contacts,retained(records,System.currentTimeMillis(),days),
            json.getString("salt"),json.getString("hash"),
            Gate(json.getInt("failures"),json.getLong("until")),days,revision)
    }
}
