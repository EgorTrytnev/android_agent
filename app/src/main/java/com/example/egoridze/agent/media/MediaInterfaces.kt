package com.example.egoridze.agent.media

import com.example.egoridze.agent.model.MediaCommandResult
import com.example.egoridze.agent.model.MediaPlaybackSnapshot

interface MediaSessionClient {
    fun notificationAccessGranted(): Boolean
    fun activeSessions(): List<MediaPlaybackSnapshot>
    fun play(packageName: String): Boolean
    fun pause(packageName: String): Boolean
    fun skipNext(packageName: String): Boolean
    fun skipPrevious(packageName: String): Boolean
}

interface MediaControlGateway {
    fun notificationAccessGranted(): Boolean
    suspend fun snapshot(): MediaPlaybackSnapshot
    suspend fun pauseActiveSession(): Boolean
    suspend fun play(preferredPackageName: String?): MediaCommandResult
    suspend fun skipNext(): Boolean
    suspend fun skipPrevious(): Boolean
    suspend fun resume(packageName: String?): Boolean
}
