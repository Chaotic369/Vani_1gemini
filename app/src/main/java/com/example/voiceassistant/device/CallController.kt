package com.example.voiceassistant.device

import android.content.Context
import android.content.Intent
import android.net.Uri

class CallController(private val context: Context) {
    fun call(phoneOrUri: String): Boolean = placeCall(phoneOrUri, directCall = true)

    fun placeCall(phoneOrUri: String, directCall: Boolean = true): Boolean {
        val cleaned = phoneOrUri.trim()
        if (cleaned.isEmpty()) return false
        val uri = if (cleaned.startsWith("tel:")) Uri.parse(cleaned) else Uri.parse("tel:$cleaned")
        val action = if (directCall) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: SecurityException) {
            val dialIntent = Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(dialIntent)
                true
            } catch (_: Exception) {
                false
            }
        } catch (_: Exception) {
            false
        }
    }
}
