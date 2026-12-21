package com.nexvary.privacymesh

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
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
    val days: Int = 7
) {
    fun event(type: Event): State {
        val now = System.currentTimeMillis()
        return copy(events = retained(events + Record(now,type), now,days))
    }
    fun check(pin: String): Boolean = MessageDigest.isEqual(hash(pin).toByteArray(),verifier.toByteArray())
    fun hash(pin: String): String {
        val spec = PBEKeySpec(pin.toCharArray(),salt.toByteArray(),600000,256)
        return try {
            android.util.Base64.encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded, android.util.Base64.NO_WRAP)
        } finally { spec.clearPassword() }
    }
}

// Access only from the single storage executor. An unreadable entry must never trigger creation.
class Vault(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir,"vault2"))
    private val alias = "mesh-v2"
    private val store get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    fun exists(): Boolean = file.baseFile.exists() || File(file.baseFile.path + ".bak").exists() ||
        store.containsAlias(alias)
    private fun key() = store.getKey(alias,null) as SecretKey
    fun create(pin: String): State {
        check(!exists() && pin.matches(Regex("[0-9]{6,12}")))
        val initial = State().event(Event.CREATED)
        val state = initial.copy(verifier = initial.hash(pin))
        val generator = KeyGenerator.getInstance("AES","AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes("GCM").setEncryptionPaddings("NoPadding").setKeySize(256).build())
        generator.generateKey()
        return save(state)
    }
    fun save(state: State): State {
        val clean = state.copy(events = retained(state.events,System.currentTimeMillis(),state.days))
        val json = JSONObject().put("days",clean.days).put("id",clean.id).put("salt",clean.salt).put("hash",clean.verifier)
            .put("people",JSONArray().apply {
                clean.contacts.forEach { put(JSONArray().put(it.name).put(it.id).put(it.created).put(it.verified)) }
            }).put("failures",clean.gate.failures)
            .put("until",clean.gate.until).put("events",JSONArray().apply {
                clean.events.forEach { put(JSONArray().put(it.time).put(it.event.name)) }
            })
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key())
        check(cipher.iv.size == 12)
        val bytes = cipher.iv + cipher.doFinal(json.toString().toByteArray())
        require(bytes.size <= 1048576)
        check(file.baseFile.parentFile!!.usableSpace > bytes.size + 65536)
        val out = file.startWrite()
        try { out.write(bytes); out.fd.sync(); file.finishWrite(out) }
        catch (e: Exception) { file.failWrite(out); throw e }
        check(file.readFully().contentEquals(bytes))
        return clean
    }
    fun read(): State {
        val bytes = file.readFully()
        require(bytes.size in 29..1048576)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes,0,12))
        val json = JSONObject(String(cipher.doFinal(bytes,12,bytes.size-12), Charsets.UTF_8))
        val contacts = if (json.has("people")) {
            val people = json.getJSONArray("people")
            List(people.length()) { people.getJSONArray(it).run {
                Contact(getString(0),getString(1),getLong(2),getBoolean(3))
            } }
        } else {
            val old = json.getJSONObject("contacts")
            old.keys().asSequence().map { Contact(it,old.getString(it),0,false) }.toList()
        }
        val events = json.getJSONArray("events")
        return State(json.getString("id"),contacts,
            List(events.length()) { events.getJSONArray(it).let { pair ->
                Record(pair.getLong(0),Event.valueOf(pair.getString(1)))
            } }, json.getString("salt"),json.getString("hash"),Gate(json.getInt("failures"),json.getLong("until")),
            json.optInt("days",7).also { require(it in setOf(7,30,90,365)) })
    }
}
