package com.example.voiceassistant.device

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.example.voiceassistant.App
import com.example.voiceassistant.bridge.ShizukuBridge

data class InstalledAppInfo(
    val packageName: String,
    val label: String
)

data class ResolvedApp(
    val pkg: String,
    val label: String
)

data class LaunchResult(
    val ok: Boolean,
    val pkg: String = "",
    val label: String = ""
)

class AppLauncher(private val context: Context) {

    private val app: App? get() = context.applicationContext as? App

    fun listInstalledApps(): List<InstalledAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return activities.mapNotNull { ri ->
            val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
            val lbl = ri.loadLabel(pm)?.toString()?.trim().orEmpty()
            InstalledAppInfo(pkg, lbl.ifEmpty { pkg })
        }.distinctBy { it.packageName }
    }

    fun resolve(spoken: String): ResolvedApp? {
        val q = spoken.trim().lowercase()
        if (q.isEmpty()) return null
        val aliased = app?.aliasManager?.resolve(q)?.lowercase() ?: q

        app?.configManager?.allApps()?.forEach { cfg ->
            val matchAlias = cfg.match.aliases.any { it.equals(aliased, ignoreCase = true) }
            if (matchAlias) {
                val pkgs = (listOf(cfg.packageName) + cfg.match.packages).filter { it.isNotBlank() }
                for (p in pkgs) {
                    if (context.packageManager.getLaunchIntentForPackage(p) != null) {
                        val lbl = runCatching {
                            val ai = context.packageManager.getApplicationInfo(p, 0)
                            context.packageManager.getApplicationLabel(ai).toString()
                        }.getOrDefault(cfg.match.aliases.firstOrNull() ?: p)
                        return ResolvedApp(p, lbl)
                    }
                }
            }
        }

        val installed = listInstalledApps()
        val hit = installed.firstOrNull {
            it.label.equals(aliased, ignoreCase = true) || it.packageName.equals(aliased, ignoreCase = true)
        } ?: installed.firstOrNull {
            it.label.lowercase().contains(aliased) || it.packageName.lowercase().contains(aliased)
        } ?: return null
        return ResolvedApp(hit.packageName, hit.label)
    }

    fun open(spoken: String): LaunchResult {
        val q = spoken.trim()
        if (q.isEmpty()) return LaunchResult(false)
        if (q.lowercase().contains("clone") || q.lowercase().contains("dual")) {
            val cleaned = q.replace(Regex("\\b(clone|dual)\\b", RegexOption.IGNORE_CASE), "").trim()
            if (cleaned.isNotEmpty() && CloneAppLauncher(context).launchCloneByLabelOrPackage(cleaned)) {
                return LaunchResult(true, cleaned, "$cleaned (clone)")
            }
        }
        val resolved = resolve(q) ?: return LaunchResult(false)
        val ok = launchPackage(resolved.pkg)
        return LaunchResult(ok, resolved.pkg, resolved.label)
    }

    fun launchPackage(packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return false
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun close(pkg: String): Boolean = ShizukuBridge.forceStop(pkg)
}
