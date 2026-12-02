package com.example.voiceassistant.bridge

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader

/** Rootless privileged bridge via Shizuku for touch/text injection and app force-stop. */
object ShizukuBridge {
    fun isAvailable(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
    }

    fun hasPermission(): Boolean {
        if (!isAvailable()) return false
        return try {
            if (Shizuku.isPreV11()) true
            else Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
    }

    fun requestPermission(requestCode: Int = 1001) {
        if (!isAvailable()) return
        try {
            if (!Shizuku.isPreV11()) Shizuku.requestPermission(requestCode)
        } catch (_: Throwable) {
        }
    }

    fun tap(x: Int, y: Int): Boolean = execShell("input tap $x $y").first

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long = 250L): Boolean =
        execShell("input swipe $x1 $y1 $x2 $y2 $durationMs").first

    fun typeText(text: String): Boolean {
        val escaped = text
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace(" ", "%s")
        return execShell("input text \"$escaped\"").first
    }

    fun sendKeyEvent(keyCode: Int): Boolean = execShell("input keyevent $keyCode").first

    fun forceStop(pkg: String): Boolean {
        if (pkg.isBlank() || pkg.any { it.isWhitespace() || it == ';' || it == '&' }) return false
        return execShell("am force-stop $pkg").first
    }

    fun execShell(command: String): Pair<Boolean, String> {
        if (!hasPermission()) return false to "Shizuku permission not granted"
        return try {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            method.isAccessible = true
            val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            val exitCode = process.waitFor()
            (exitCode == 0) to output.trim()
        } catch (t: Throwable) {
            false to (t.message ?: "Shizuku shell failed")
        }
    }
}
