package com.example.egoridze.agent.media

import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.util.Log
import com.example.egoridze.agent.model.MediaPlaybackSnapshot
import java.util.Locale

private const val LOG_TAG = "AndroidMediaSession"

class AndroidMediaSessionClient(
    context: Context,
) : MediaSessionClient {
    private val appContext = context.applicationContext
    private val mediaSessionManager = appContext.getSystemService(MediaSessionManager::class.java)
    private val packageManager = appContext.packageManager

    override fun notificationAccessGranted(): Boolean {
        return ActiveMediaSessionNotificationListener.isEnabled(appContext)
    }

    override fun activeSessions(): List<MediaPlaybackSnapshot> {
        if (!notificationAccessGranted()) return emptyList()
        return try {
            mediaSessionManager.getActiveSessions(
                ActiveMediaSessionNotificationListener.componentName(appContext),
            ).map { controller -> controller.toSnapshot() }
        } catch (error: SecurityException) {
            Log.w(LOG_TAG, "Notification listener access is missing", error)
            emptyList()
        }
    }

    override fun play(packageName: String): Boolean {
        return controllerForPackage(packageName)?.run {
            transportControls.play()
            true
        } ?: false
    }

    override fun pause(packageName: String): Boolean {
        return controllerForPackage(packageName)?.run {
            transportControls.pause()
            true
        } ?: false
    }

    override fun skipNext(packageName: String): Boolean {
        return controllerForPackage(packageName)?.run {
            transportControls.skipToNext()
            true
        } ?: false
    }

    override fun skipPrevious(packageName: String): Boolean {
        return controllerForPackage(packageName)?.run {
            transportControls.skipToPrevious()
            true
        } ?: false
    }

    private fun controllerForPackage(packageName: String): MediaController? {
        return activeControllers().firstOrNull { it.packageName.equals(packageName, ignoreCase = true) }
            ?: activeControllers().firstOrNull()
    }

    private fun activeControllers(): List<MediaController> {
        if (!notificationAccessGranted()) return emptyList()
        return try {
            mediaSessionManager.getActiveSessions(
                ActiveMediaSessionNotificationListener.componentName(appContext),
            )
        } catch (error: SecurityException) {
            Log.w(LOG_TAG, "Unable to read active media sessions", error)
            emptyList()
        }
    }

    private fun MediaController.toSnapshot(): MediaPlaybackSnapshot {
        return MediaPlaybackSnapshot(
            packageName = packageName,
            appLabel = packageName?.let(::resolveLabel),
            isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING,
        )
    }

    private fun resolveLabel(packageName: String): String {
        return try {
            val applicationInfo = packageManager.getApplicationInfo(
                packageName,
                android.content.pm.PackageManager.ApplicationInfoFlags.of(0),
            )
            packageManager.getApplicationLabel(applicationInfo).toString()
        } catch (_: Exception) {
            packageName.replace(".", " ").replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
            }
        }
    }
}
