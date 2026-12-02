package com.example.voiceassistant.config

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ConfigVersioning(private val historyDir: File) {
    init {
        if (!historyDir.exists()) historyDir.mkdirs()
    }

    fun snapshot(relativePath: String, content: String): File? {
        return try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
            val clean = relativePath.replace("/", "__")
            val snapFile = File(historyDir, "${clean}__${stamp}.json")
            snapFile.writeText(content)
            snapFile
        } catch (_: Exception) {
            null
        }
    }

    fun listSnapshots(relativePath: String): List<File> {
        val clean = relativePath.replace("/", "__") + "__"
        return historyDir.listFiles { f -> f.isFile && f.name.startsWith(clean) }
            ?.sortedByDescending { it.name }
            ?: emptyList()
    }

    fun latestSnapshotContent(relativePath: String): String? =
        listSnapshots(relativePath).firstOrNull()?.readText()
}
