package com.example.egoridze.agent.media

import com.example.egoridze.agent.debug.AgentLogger
import com.example.egoridze.agent.discovery.AppLauncher
import com.example.egoridze.agent.model.MediaCommandResult
import com.example.egoridze.agent.model.MediaPlaybackSnapshot
import kotlinx.coroutines.delay

class SystemMediaControlGateway(
    private val mediaSessionClient: MediaSessionClient,
    private val appLauncher: AppLauncher,
    private val logger: AgentLogger,
    private val launchRetryDelayMs: Long = 800L,
) : MediaControlGateway {
    companion object {
        private const val LOG_TAG = "MediaControlGateway"
    }

    override fun notificationAccessGranted(): Boolean {
        return mediaSessionClient.notificationAccessGranted()
    }

    override suspend fun snapshot(): MediaPlaybackSnapshot {
        val snapshot = mediaSessionClient.activeSessions().firstOrNull() ?: MediaPlaybackSnapshot()
        logger.d(
            LOG_TAG,
            "Snapshot: package=${snapshot.packageName ?: "none"}, label=${snapshot.appLabel ?: "none"}, playing=${snapshot.isPlaying}",
        )
        return snapshot
    }

    override suspend fun pauseActiveSession(): Boolean {
        val active = mediaSessionClient.activeSessions().firstOrNull() ?: return false
        val success = mediaSessionClient.pause(active.packageName.orEmpty())
        logger.i(LOG_TAG, "Pause active session: package=${active.packageName}, success=$success")
        return success
    }

    override suspend fun play(preferredPackageName: String?): MediaCommandResult {
        val active = mediaSessionClient.activeSessions().firstOrNull()
        if (active?.packageName != null) {
            val success = mediaSessionClient.play(active.packageName)
            logger.i(LOG_TAG, "Play active session: package=${active.packageName}, success=$success")
            return MediaCommandResult(
                success = success,
                packageName = active.packageName,
            )
        }

        if (preferredPackageName.isNullOrBlank()) {
            logger.w(LOG_TAG, "Play requested with no active session and no preferred music app.")
            return MediaCommandResult(success = false)
        }

        val launched = appLauncher.launchPackage(preferredPackageName)
        logger.i(LOG_TAG, "Launching preferred music app: package=$preferredPackageName, launched=$launched")
        if (!launched) {
            return MediaCommandResult(success = false, packageName = preferredPackageName)
        }

        delay(launchRetryDelayMs)
        val resumed = mediaSessionClient.activeSessions().firstOrNull {
            it.packageName == preferredPackageName
        } ?: mediaSessionClient.activeSessions().firstOrNull()
        val success = resumed?.packageName?.let(mediaSessionClient::play) == true
        logger.i(
            LOG_TAG,
            "Retry play after launch: requested=$preferredPackageName, resolved=${resumed?.packageName}, success=$success",
        )
        return MediaCommandResult(
            success = success,
            packageName = resumed?.packageName ?: preferredPackageName,
            launchedApp = true,
        )
    }

    override suspend fun skipNext(): Boolean {
        val active = mediaSessionClient.activeSessions().firstOrNull() ?: return false
        val success = mediaSessionClient.skipNext(active.packageName.orEmpty())
        logger.i(LOG_TAG, "Skip next: package=${active.packageName}, success=$success")
        return success
    }

    override suspend fun skipPrevious(): Boolean {
        val active = mediaSessionClient.activeSessions().firstOrNull() ?: return false
        val success = mediaSessionClient.skipPrevious(active.packageName.orEmpty())
        logger.i(LOG_TAG, "Skip previous: package=${active.packageName}, success=$success")
        return success
    }

    override suspend fun resume(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        val active = mediaSessionClient.activeSessions().firstOrNull { it.packageName == packageName }
        val success = if (active != null) {
            mediaSessionClient.play(packageName)
        } else {
            play(packageName).success
        }
        logger.i(LOG_TAG, "Resume playback: package=$packageName, success=$success")
        return success
    }
}
