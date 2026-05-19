package com.example.egoridze.agent.discovery

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.example.egoridze.agent.model.LaunchableApp
import com.example.egoridze.agent.storage.AgentPreferences
import java.util.Locale

class InstalledAppDiscovery(
    private val context: Context,
) {
    private val packageManager = context.packageManager

    fun getMusicApps(): List<LaunchableApp> {
        return queryApps(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC),
            isMusicApp = true,
        )
    }

    fun getLaunchableApps(): List<LaunchableApp> {
        val musicPackages = getMusicApps().map { it.packageName }.toSet()
        return queryApps(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            isMusicApp = false,
        ).map { app ->
            app.copy(isMusicApp = app.isMusicApp || app.packageName in musicPackages)
        }
    }

    fun resolveLaunchableApp(appId: String, aliasMap: Map<String, String>): LaunchableApp? {
        val normalized = normalize(appId)
        val packageFromAlias = aliasMap[AgentPreferences.normalizeAlias(appId)]
        if (packageFromAlias != null) {
            return getLaunchableApps().firstOrNull { it.packageName == packageFromAlias }
        }

        val apps = getLaunchableApps()
        return apps.firstOrNull { normalize(it.label) == normalized }
            ?: apps.firstOrNull { normalize(it.label).contains(normalized) }
            ?: apps.firstOrNull { it.packageName.lowercase(Locale.getDefault()).contains(normalized) }
    }

    fun labelForPackage(packageName: String?): String? {
        if (packageName.isNullOrBlank()) return null
        return try {
            val applicationInfo = packageManager.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            packageManager.getApplicationLabel(applicationInfo).toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun queryApps(intent: Intent, isMusicApp: Boolean): List<LaunchableApp> {
        val flags = PackageManager.ResolveInfoFlags.of(0)
        return packageManager.queryIntentActivities(intent, flags)
            .distinctBy { it.activityInfo.packageName }
            .map {
                LaunchableApp(
                    packageName = it.activityInfo.packageName,
                    label = it.loadLabel(packageManager)?.toString().orEmpty().ifBlank {
                        it.activityInfo.packageName
                    },
                    isMusicApp = isMusicApp,
                )
            }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
    }

    private fun normalize(value: String): String {
        return value.trim().lowercase(Locale.getDefault())
    }
}
