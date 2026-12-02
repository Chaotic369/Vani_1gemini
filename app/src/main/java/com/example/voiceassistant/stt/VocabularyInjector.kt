package com.example.voiceassistant.stt

import android.content.Context
import com.example.voiceassistant.App
import com.example.voiceassistant.device.AppLauncher
import com.example.voiceassistant.device.ContactsResolver

class VocabularyInjector(private val context: Context) {
    fun build(): List<String> {
        val vocab = LinkedHashSet<String>()
        val app = context.applicationContext as? App
        if (app != null) {
            vocab.addAll(app.aliasManager.allAliases().keys)
            vocab.addAll(app.aliasManager.allAliases().values)
            app.configManager.allApps().forEach { cfg ->
                vocab.addAll(cfg.voice.vocabulary)
                vocab.addAll(cfg.match.aliases)
            }
            runCatching {
                ContactsResolver(context, app.aliasManager).allContactNames().forEach { vocab.add(it) }
            }
        }
        runCatching {
            AppLauncher(context).listInstalledApps().forEach { vocab.add(it.label.lowercase()) }
        }
        return vocab.map { it.trim() }.filter { it.isNotBlank() }.distinct()
    }
}
