package com.example.voiceassistant.bridge

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class OcrTextMatch(val text: String, val bounds: Rect)

/** On-device ML Kit OCR supporting both Latin and Devanagari scripts. */
class OcrBridge {
    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val devanagariRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    suspend fun recognizeAll(bitmap: Bitmap, useDevanagari: Boolean = false): List<OcrTextMatch> =
        suspendCancellableCoroutine { cont ->
            val client = if (useDevanagari) devanagariRecognizer else latinRecognizer
            val image = InputImage.fromBitmap(bitmap, 0)
            client.process(image)
                .addOnSuccessListener { visionText ->
                    val matches = ArrayList<OcrTextMatch>()
                    for (block in visionText.textBlocks) {
                        for (line in block.lines) {
                            line.boundingBox?.let { box ->
                                matches.add(OcrTextMatch(text = line.text, bounds = box))
                            }
                        }
                    }
                    if (cont.isActive) cont.resume(matches)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(emptyList())
                }
        }

    suspend fun findText(bitmap: Bitmap, query: String): OcrTextMatch? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null
        val hasDevanagari = q.any { it in '\u0900'..'\u097F' }
        val all = recognizeAll(bitmap, useDevanagari = hasDevanagari)
        return all.firstOrNull { it.text.trim().lowercase() == q }
            ?: all.firstOrNull { it.text.lowercase().contains(q) }
    }
}
