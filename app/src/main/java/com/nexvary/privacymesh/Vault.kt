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
    internal val revision: String? = null,
    val idleMinutes: Int = 5,
    val exportTime: Long = 0,
    val exportBytes: Int = 0,
    val peers: PeerTrust = PeerTrust(),
    val appLock: Boolean = true
) {
    override fun toString() = "State(redacted)"

    fun event(type: Event): State {
        val now = System.currentTimeMillis()
        return copy(events = retained(events + Record(now,type), now,days))
    }

    /** No disk writes occur during parsing or preview. The caller commits after confirmation. */
    fun restored(snapshot: Snapshot): State {
        val incoming = Backup.validate(snapshot.copy(people = snapshot.people.toList()))
        return copy(id = incoming.id, contacts = incoming.people,
            exportTime = 0, exportBytes = 0, peers = PeerTrust(blocked = peers.blocked))
    }

    fun check(pin: CharArray): Boolean {
        val candidate = derive(pin)
        return try {
            measured(Phase.VERIFY) {
                val expected = Base64.getDecoder().decode(verifier)
                try { MessageDigest.isEqual(candidate, expected) } finally { expected.fill(0) }
            }
        } finally { candidate.fill(0) }
    }

    fun hash(pin: CharArray): String {
        val bytes = derive(pin)
        return try { Base64.getEncoder().encodeToString(bytes) } finally { bytes.fill(0) }
    }

    private fun derive(pin: CharArray): ByteArray {
        require(validPin(java.nio.CharBuffer.wrap(pin)))
        val chars = pin
        val spec = try { PBEKeySpec(chars,salt.toByteArray(),600000,256) } finally { chars.fill('\u0000') }
        return try {
            measured(Phase.KDF) { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        } finally { spec.clearPassword() }
    }
}

// Storage executor only. The lock also covers separate Activities inside this single-process app.
class Vault internal constructor(context: Context, slot: Int) {
    constructor(context: Context) : this(context,0)
    init {
        require(slot == 0 || (BuildConfig.DEBUG && BuildConfig.APPLICATION_ID.endsWith(".capture") && slot in 1..10))
    }
    private val suffix = if (slot == 0) "" else "-$slot"
    private val alias = "mesh-v2$suffix"
    private companion object {
        val lock = Any()
    }

    private val file by lazy {
        val directory = context.noBackupFilesDir
        // Check immediately writable blocks. Ask Android to reclaim cache only if needed.
        val storage = context.getSystemService(android.os.storage.StorageManager::class.java)
        VaultFile(File(directory,"vault2$suffix"), available = {
            android.os.StatFs(directory.path).availableBytes
        }, reserve = { bytes ->
            val volume = storage.getUuidForPath(directory)
            if (storage.getAllocatableBytes(volume) >= bytes) storage.allocateBytes(volume, bytes)
        })
    }
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun exists(): Boolean = synchronized(lock) { file.exists() || store().containsAlias(alias) }
    private fun key() = measured(Phase.STORE) { store().getKey(alias,null) as SecretKey }

    // One transaction and one transient Keystore handle. Never cache a key between attempts.
    internal fun unlock(pin: CharArray): Access = synchronized(lock) {
        try {
            val handle = key()
            val old = readWith(handle)
            decide(old, System.currentTimeMillis(), { old.check(pin) }) { persist(it,handle) }
        } finally { pin.fill(0.toChar()) }
    }

    internal fun changePin(expected: String?, current: CharArray, replacement: CharArray,
                           active: () -> Boolean): Access = synchronized(lock) {
        try {
            check(expected != null && active())
            val handle = key()
            val old = readWith(handle)
            check(old.revision == expected)
            decide(old, System.currentTimeMillis(), { old.check(current) }) { next ->
                if (next.gate.failures > 0) persist(next,handle)
                else {
                    val rotated = next.copy(salt = UUID.randomUUID().toString())
                    val hash = rotated.hash(replacement)
                    check(active())
                    persist(rotated.copy(verifier = hash),handle)
                }
            }
        } finally {
            current.fill(0.toChar())
            replacement.fill(0.toChar())
        }
    }

    fun create(pin: CharArray, appLock: Boolean = true): State = try {
        synchronized(lock) { createLocked(pin, appLock) }
    } finally { pin.fill(0.toChar()) }

    fun createWithoutPin(): State = synchronized(lock) { createLocked(null, false) }

    fun enroll(expected: String?, pin: CharArray): State = try {
        synchronized(lock) {
            val old = readWith(key())
            check(expected != null && old.revision == expected && !old.appLock && old.verifier.isEmpty())
            val next = old.copy(salt = UUID.randomUUID().toString(), appLock = true)
            persist(next.copy(verifier = next.hash(pin)), key())
        }
    } finally { pin.fill(0.toChar()) }

    private fun createLocked(pin: CharArray?, appLock: Boolean): State {
        check(!exists())
        file.checkSpace(4096)
        val initial = State().event(Event.CREATED)
        val state = initial.copy(verifier = if (pin == null) "" else initial.hash(pin), appLock = appLock)
        val generator = KeyGenerator.getInstance("AES","AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes("GCM").setEncryptionPaddings("NoPadding").setKeySize(256).build())
        return persist(state, measured(Phase.STORE) { generator.generateKey() })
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
            .put("trusted",JSONArray(clean.peers.trusted.toList())).put("blocked",JSONArray(clean.peers.blocked.toList()))
            .put("appLock",clean.appLock).put("idleMinutes",clean.idleMinutes).put("exportTime",clean.exportTime).put("exportBytes",clean.exportBytes)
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
        return clean.copy(revision = measured(Phase.WRITE) { file.commit(encrypted, clean.revision) })
    }

    fun read(): State = synchronized(lock) { readWith(key()) }

    private fun readWith(handle: SecretKey): State = measured(Phase.READ) {
        file.load { bytes, revision ->
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,handle,GCMParameterSpec(128,bytes,0,12))
            val plain = measured(Phase.DECRYPT_AND_VERIFY) { cipher.doFinal(bytes,12,bytes.size-12) }
            try {
                val chars = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(plain))
                val text = try { chars.toString() } finally {
                    if (chars.hasArray()) chars.array().fill(0.toChar())
                }
                measured(Phase.PARSE) { parse(JSONObject(text), revision).also { validate(it) } }
            } finally { plain.fill(0) }
        }
    }

    private fun validate(state: State) {
        Backup.validate(Snapshot(state.id,state.contacts))
        require(state.days in setOf(7,30,90,365))
        require(state.salt.isNotEmpty())
        require(state.idleMinutes in setOf(1,2,5,15,30,60))
        require(state.exportTime >= 0 && state.exportBytes in 0..1048576)
        val checkBytes = Base64.getDecoder().decode(state.verifier)
        try { require(checkBytes.size == 32 || (state.verifier.isEmpty() && !state.appLock && state.gate == Gate())) } finally { checkBytes.fill(0) }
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
        fun pins(name: String): Set<String> {
            if (!json.has(name)) return emptySet()
            val values = json.getJSONArray(name)
            require(values.length() <= 32)
            return List(values.length()) { values.getString(it) }.toSet()
        }
        return State(json.getString("id"),contacts,retained(records,System.currentTimeMillis(),days),
            json.getString("salt"),json.getString("hash"),
            Gate(json.getInt("failures"),json.getLong("until")),days,revision,
            json.optInt("idleMinutes",5),json.optLong("exportTime",0L),json.optInt("exportBytes",0),
            PeerTrust(pins("trusted"),pins("blocked")), json.opt("appLock") as? Boolean ?: true)
    }
}
