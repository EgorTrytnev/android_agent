package com.example.egoridze.agent.media

import com.example.egoridze.agent.discovery.AppLauncher
import com.example.egoridze.agent.debug.AgentLogger
import com.example.egoridze.agent.debug.DebugConsoleStore
import com.example.egoridze.agent.model.MediaPlaybackSnapshot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemMediaControlGatewayTest {
    @Test
    fun `play uses active session first`() = runBlocking {
        val client = FakeMediaSessionClient(
            sessions = mutableListOf(
                MediaPlaybackSnapshot(packageName = "music.app", appLabel = "Music", isPlaying = false),
            ),
        )
        val gateway = SystemMediaControlGateway(
            mediaSessionClient = client,
            appLauncher = FakeAppLauncher(),
            logger = testLogger(),
            launchRetryDelayMs = 0,
        )

        val result = gateway.play(preferredPackageName = "ignored")

        assertTrue(result.success)
        assertEquals(listOf("music.app"), client.playCalls)
    }

    @Test
    fun `play launches preferred app and retries when no session exists`() = runBlocking {
        val client = FakeMediaSessionClient(sessions = mutableListOf())
        val launcher = FakeAppLauncher(onLaunch = { packageName ->
            client.clientSessions += MediaPlaybackSnapshot(
                packageName = packageName,
                appLabel = "Preferred",
                isPlaying = false,
            )
        })
        val gateway = SystemMediaControlGateway(
            mediaSessionClient = client,
            appLauncher = launcher,
            logger = testLogger(),
            launchRetryDelayMs = 0,
        )

        val result = gateway.play(preferredPackageName = "preferred.app")

        assertTrue(result.success)
        assertEquals(listOf("preferred.app"), launcher.launchedPackages)
        assertEquals(listOf("preferred.app"), client.playCalls)
    }

    @Test
    fun `pause returns false when no active session`() = runBlocking {
        val gateway = SystemMediaControlGateway(
            mediaSessionClient = FakeMediaSessionClient(mutableListOf()),
            appLauncher = FakeAppLauncher(),
            logger = testLogger(),
            launchRetryDelayMs = 0,
        )

        assertFalse(gateway.pauseActiveSession())
    }

    @Test
    fun `resume prefers requested package`() = runBlocking {
        val client = FakeMediaSessionClient(
            sessions = mutableListOf(
                MediaPlaybackSnapshot(packageName = "first.app", appLabel = "First", isPlaying = false),
                MediaPlaybackSnapshot(packageName = "second.app", appLabel = "Second", isPlaying = false),
            ),
        )
        val gateway = SystemMediaControlGateway(
            mediaSessionClient = client,
            appLauncher = FakeAppLauncher(),
            logger = testLogger(),
            launchRetryDelayMs = 0,
        )

        val success = gateway.resume("second.app")

        assertTrue(success)
        assertEquals(listOf("second.app"), client.playCalls)
    }
}

private fun testLogger(): AgentLogger {
    return AgentLogger(DebugConsoleStore(maxEntries = 50))
}

private class FakeMediaSessionClient(
    sessions: MutableList<MediaPlaybackSnapshot>,
) : MediaSessionClient {
    val clientSessions: MutableList<MediaPlaybackSnapshot> = sessions
    val playCalls = mutableListOf<String>()
    val pauseCalls = mutableListOf<String>()
    val nextCalls = mutableListOf<String>()
    val previousCalls = mutableListOf<String>()

    override fun notificationAccessGranted(): Boolean = true

    override fun activeSessions(): List<MediaPlaybackSnapshot> {
        return clientSessions.toList()
    }

    override fun play(packageName: String): Boolean {
        playCalls += packageName
        return clientSessions.any { it.packageName == packageName }
    }

    override fun pause(packageName: String): Boolean {
        pauseCalls += packageName
        return clientSessions.any { it.packageName == packageName }
    }

    override fun skipNext(packageName: String): Boolean {
        nextCalls += packageName
        return clientSessions.any { it.packageName == packageName }
    }

    override fun skipPrevious(packageName: String): Boolean {
        previousCalls += packageName
        return clientSessions.any { it.packageName == packageName }
    }
}

private class FakeAppLauncher(
    private val onLaunch: ((String) -> Unit)? = null,
) : AppLauncher {
    val launchedPackages = mutableListOf<String>()

    override fun launchPackage(packageName: String): Boolean {
        launchedPackages += packageName
        onLaunch?.invoke(packageName)
        return true
    }
}
