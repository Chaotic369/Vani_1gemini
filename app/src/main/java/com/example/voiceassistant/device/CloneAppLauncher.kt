package com.example.voiceassistant.device

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import android.os.UserManager

class CloneAppLauncher(private val context: Context) {
    fun launchCloneByLabelOrPackage(query: String): Boolean {
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
            ?: return false
        val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
            ?: return false
        val q = query.trim().lowercase()
        val myHandle = Process.myUserHandle()
        val profiles = userManager.userProfiles.filter { it != myHandle }
        for (profile in profiles) {
            val apps = try {
                launcherApps.getActivityList(null, profile)
            } catch (_: Exception) {
                emptyList()
            }
            val match = apps.firstOrNull { info ->
                val pkgMatch = info.componentName.packageName.lowercase().contains(q)
                val lblMatch = info.label?.toString()?.lowercase()?.contains(q) == true
                pkgMatch || lblMatch
            }
            if (match != null) {
                return try {
                    launcherApps.startMainActivity(match.componentName, profile, null, null)
                    true
                } catch (_: Exception) {
                    false
                }
            }
        }
        return false
    }
}
