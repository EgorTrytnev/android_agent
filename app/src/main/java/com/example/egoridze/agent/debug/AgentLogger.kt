package com.example.egoridze.agent.debug

import android.util.Log
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class AgentLogger(
    private val consoleStore: DebugConsoleStore,
) {
    fun d(tag: String, message: String) {
        runCatching { Log.d(tag, message) }
        append(DebugLogLevel.Debug, tag, message)
    }

    fun i(tag: String, message: String) {
        runCatching { Log.i(tag, message) }
        append(DebugLogLevel.Info, tag, message)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        runCatching {
            if (throwable == null) {
                Log.w(tag, message)
            } else {
                Log.w(tag, message, throwable)
            }
        }
        append(
            level = DebugLogLevel.Warn,
            tag = tag,
            message = throwable?.let { "$message | ${it::class.java.simpleName}: ${it.message}" } ?: message,
        )
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        runCatching {
            if (throwable == null) {
                Log.e(tag, message)
            } else {
                Log.e(tag, message, throwable)
            }
        }
        append(
            level = DebugLogLevel.Error,
            tag = tag,
            message = throwable?.let { "$message | ${it::class.java.simpleName}: ${it.message}" } ?: message,
        )
    }

    fun clear() {
        consoleStore.clear()
    }

    private fun append(level: DebugLogLevel, tag: String, message: String) {
        consoleStore.append(
            DebugLogEntry(
                timestamp = LocalTime.now().format(timeFormatter),
                level = level,
                tag = tag,
                message = message,
            ),
        )
    }

    companion object {
        private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    }
}
