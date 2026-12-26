package com.nexvary.privacymesh

import java.security.MessageDigest
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/** Transient index for one unlocked screen. Never use search equivalence to authenticate IDs. */
internal class ContactDirectory(people: List<Contact>, locale: Locale) {
    private val keys = people.associate { it.id to searchKey(it.name) }
    private val byDate = people.sortedByDescending { it.created }
    private val alphabetic = people.sortedWith(compareBy(Collator.getInstance(locale)) { it.name })

    fun find(query: String, verified: Boolean?, newest: Boolean): List<Contact> {
        val raw = query.trim()
        val key = searchKey(raw)
        return (if (newest) byDate else alphabetic).filter {
            (verified == null || verified == it.verified) &&
                (raw.isEmpty() || raw in it.id || (key.isNotEmpty() && key in keys.getValue(it.id)))
        }
    }

    companion object {
        private fun searchKey(value: String) =
            Normalizer.normalize(value.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
                .filterNot { it.category == CharCategory.NON_SPACING_MARK || it == 'ـ' }

        fun nameConflict(people: List<Contact>, proposed: Contact, replacing: Contact?) =
            people.any {
                it.id != replacing?.id && it.id != proposed.id &&
                    searchKey(it.name) == searchKey(proposed.name)
            }

        /** Editing an identifier always discards the previous comparison. */
        fun proposed(owner: String, people: List<Contact>, name: String, raw: String, old: Contact?,
                     now: Long = System.currentTimeMillis()): Contact {
            val alias = name.trim()
            val id = Backup.normalize(raw)
            require(Backup.validAlias(alias) && searchKey(alias).isNotBlank())
            require(id != owner && people.none { it.id == id && it.id != old?.id })
            require(if (old == null) people.size < 250 else old in people)
            return Contact(alias, id, old?.created ?: now, old?.id == id && old.verified)
        }

        fun remove(people: List<Contact>, ids: Set<String>): List<Contact> {
            require(ids.isNotEmpty())
            val result = people.filterNot { it.id in ids }
            require(result.size == people.size - ids.size)
            return result
        }

        fun fullPrint(id: String): String {
            val bytes = MessageDigest.getInstance("SHA-256").digest(Backup.normalize(id).toByteArray())
            return bytes.joinToString("") { "%02X".format(Locale.ROOT,it) }.chunked(8).joinToString(" ")
        }
    }
}
