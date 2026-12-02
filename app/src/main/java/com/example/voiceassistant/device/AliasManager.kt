package com.example.voiceassistant.device

import android.content.Context
import org.json.JSONObject
import java.io.File

class AliasManager(context: Context) {
    private val file = File(context.applicationContext.filesDir, "aliases.json")
    private val aliases: MutableMap<String, String> = linkedMapOf()

    init {
        load()
    }

    @Synchronized
    fun add(spokenAlias: String, resolvedTarget: String) {
        val key = spokenAlias.trim().lowercase()
        if (key.isEmpty()) return
        aliases[key] = resolvedTarget.trim()
        persist()
    }

    fun setAlias(spokenAlias: String, resolvedTarget: String) = add(spokenAlias, resolvedTarget)

    @Synchronized
    fun remove(spokenAlias: String): Boolean {
        val removed = aliases.remove(spokenAlias.trim().lowercase()) != null
        if (removed) persist()
        return removed
    }

    fun removeAlias(spokenAlias: String): Boolean = remove(spokenAlias)

    @Synchronized
    fun resolve(spokenAlias: String): String? = aliases[spokenAlias.trim().lowercase()]

    @Synchronized
    fun isAlias(spokenAlias: String): Boolean = aliases.containsKey(spokenAlias.trim().lowercase())

    @Synchronized
    fun allAliases(): Map<String, String> = aliases.toMap()

    fun listAliases(): Map<String, String> = allAliases()

    private fun load() {
        if (!file.exists()) return
        try {
            val obj = JSONObject(file.readText())
            for (k in obj.keys()) {
                aliases[k.lowercase()] = obj.optString(k, "")
            }
        } catch (_: Exception) {
        }
    }

    private fun persist() {
        try {
            val obj = JSONObject()
            for ((k, v) in aliases) obj.put(k, v)
            file.writeText(obj.toString(2))
        } catch (_: Exception) {
        }
    }
}
