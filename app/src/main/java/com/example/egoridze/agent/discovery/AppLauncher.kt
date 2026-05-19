package com.example.egoridze.agent.discovery

import android.content.Context
import android.content.Intent

interface AppLauncher {
    fun launchPackage(packageName: String): Boolean
}

class AndroidAppLauncher(
    private val context: Context,
) : AppLauncher {
    override fun launchPackage(packageName: String): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        return true
    }
}
