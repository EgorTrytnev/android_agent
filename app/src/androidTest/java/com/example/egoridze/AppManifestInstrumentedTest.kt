package com.example.egoridze

import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.egoridze.agent.media.ActiveMediaSessionNotificationListener
import com.example.egoridze.agent.service.VoiceAgentService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppManifestInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val packageManager = context.packageManager

    @Test
    fun requiredPermissionsAreDeclared() {
        val packageInfo = packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(
                (PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES).toLong(),
            ),
        )
        val permissions = packageInfo.requestedPermissions?.toSet().orEmpty()

        assertTrue(permissions.contains(android.Manifest.permission.RECORD_AUDIO))
        assertTrue(permissions.contains(android.Manifest.permission.FOREGROUND_SERVICE))
        assertTrue(permissions.contains(android.Manifest.permission.FOREGROUND_SERVICE_MICROPHONE))
        assertTrue(permissions.contains(android.Manifest.permission.POST_NOTIFICATIONS))
    }

    @Test
    fun voiceAgentServiceIsRegistered() {
        val serviceInfo = packageManager.getServiceInfo(
            ComponentName(context, VoiceAgentService::class.java),
            PackageManager.ComponentInfoFlags.of(0),
        )

        assertNotNull(serviceInfo)
        assertEquals(context.packageName, serviceInfo.packageName)
    }

    @Test
    fun notificationListenerServiceIsRegisteredWithProperPermission() {
        val serviceInfo = packageManager.getServiceInfo(
            ComponentName(context, ActiveMediaSessionNotificationListener::class.java),
            PackageManager.ComponentInfoFlags.of(0),
        )

        assertNotNull(serviceInfo)
        assertEquals(
            "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
            serviceInfo.permission,
        )
    }
}
