package com.example.voiceassistant.device

import android.content.Context
import android.provider.ContactsContract

data class Contact(
    val name: String,
    val number: String
)

sealed class ContactResult {
    object None : ContactResult()
    data class Digits(val number: String) : ContactResult()
    data class Single(val contact: Contact) : ContactResult()
    data class Multiple(val contacts: List<Contact>) : ContactResult()
}

class ContactsResolver(
    private val context: Context,
    private val aliasManager: AliasManager
) {
    fun resolve(spoken: String): ContactResult {
        val trimmed = spoken.trim()
        if (trimmed.isEmpty()) return ContactResult.None
        val resolvedQuery = aliasManager.resolve(trimmed) ?: trimmed
        val digitsOnly = resolvedQuery.replace(Regex("[\\s\\-()+]"), "")
        if (digitsOnly.length >= 3 && digitsOnly.all { it.isDigit() }) {
            return ContactResult.Digits(resolvedQuery.trim())
        }
        val hits = findMatches(resolvedQuery)
        return when {
            hits.isEmpty() -> ContactResult.None
            hits.size == 1 -> ContactResult.Single(hits[0])
            else -> {
                val exact = hits.filter { it.name.equals(resolvedQuery, ignoreCase = true) }
                if (exact.size == 1) ContactResult.Single(exact[0])
                else ContactResult.Multiple(hits.take(5))
            }
        }
    }

    fun findMatches(query: String): List<Contact> {
        val qLower = query.trim().lowercase()
        val matches = ArrayList<Contact>()
        val cursor = try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
            )
        } catch (_: SecurityException) {
            null
        } ?: return emptyList()

        cursor.use { c ->
            val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (c.moveToNext()) {
                val name = if (nameIdx >= 0) c.getString(nameIdx)?.trim().orEmpty() else ""
                val num = if (numIdx >= 0) c.getString(numIdx)?.trim().orEmpty() else ""
                if (name.isNotEmpty() && num.isNotEmpty() && (qLower.isEmpty() || name.lowercase().contains(qLower))) {
                    matches.add(Contact(name = name, number = num))
                }
            }
        }
        return matches.distinctBy { "${it.name}:${it.number}" }
    }

    fun allContactNames(): List<String> = findMatches("").map { it.name }.distinct()
}
