package com.example.voiceassistant.stt

import android.content.Context
import java.io.File

interface SttListener {
    fun onPartial(text: String)
    fun onFinal(text: String, confidence: Float)
    fun onError(t: Throwable)
}

interface SttEngine {
    val id: String
    fun load(): Boolean
    fun setVocabulary(words: List<String>) {}
    fun start(listener: SttListener)
    fun acceptAudio(frame: ShortArray)
    fun finalizeUtterance()
    fun close()
}

fun ShortArray.toFloats(): FloatArray = FloatArray(size) { i -> this[i] / 32768.0f }

object ModelLocator {
    fun resolveFile(context: Context, relativePath: String): File? {
        val clean = relativePath.trimStart('/')
        val local = File(context.filesDir, clean)
        if (local.exists() && local.isFile && local.length() > 0L) return local
        val external = context.getExternalFilesDir(null)?.let { File(it, clean) }
        if (external != null && external.exists() && external.isFile && external.length() > 0L) return external
        return runCatching {
            context.assets.open(clean).use { input ->
                local.parentFile?.mkdirs()
                local.outputStream().use { out -> input.copyTo(out) }
            }
            local.takeIf { it.exists() && it.length() > 0L }
        }.getOrNull()
    }

    fun resolveDir(context: Context, relativePath: String): File? {
        val clean = relativePath.trimStart('/')
        val local = File(context.filesDir, clean)
        if (local.exists() && local.isDirectory && !local.list().isNullOrEmpty()) return local
        val external = context.getExternalFilesDir(null)?.let { File(it, clean) }
        if (external != null && external.exists() && external.isDirectory && !external.list().isNullOrEmpty()) {
            return external
        }
        return null
    }
}
