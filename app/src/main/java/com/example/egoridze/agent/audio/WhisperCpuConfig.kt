package com.example.egoridze.agent.audio

import android.util.Log
import java.io.BufferedReader
import java.io.FileReader

private const val LOG_TAG = "WhisperCpuConfig"

object WhisperCpuConfig {
    val preferredThreadCount: Int
        get() = CpuInfo.getHighPerfCpuCount().coerceAtLeast(2)
}

private class CpuInfo(private val lines: List<String>) {
    private fun getHighPerfCpuCount(): Int = try {
        getHighPerfCpuCountByFrequencies()
    } catch (error: Exception) {
        Log.d(LOG_TAG, "Couldn't read CPU frequencies", error)
        getHighPerfCpuCountByVariant()
    }

    private fun getHighPerfCpuCountByFrequencies(): Int =
        getCpuValues(property = "processor") { getMaxCpuFrequency(it.toInt()) }
            .countDroppingMin()

    private fun getHighPerfCpuCountByVariant(): Int =
        getCpuValues(property = "CPU variant") { it.substringAfter("0x").toInt(radix = 16) }
            .countKeepingMin()

    private fun getCpuValues(property: String, mapper: (String) -> Int): List<Int> {
        return lines.asSequence()
            .filter { it.startsWith(property) }
            .map { mapper(it.substringAfter(':').trim()) }
            .sorted()
            .toList()
    }

    private fun List<Int>.countDroppingMin(): Int {
        val min = min()
        return count { it > min }
    }

    private fun List<Int>.countKeepingMin(): Int {
        val min = min()
        return count { it == min }
    }

    companion object {
        fun getHighPerfCpuCount(): Int = try {
            readCpuInfo().getHighPerfCpuCount()
        } catch (error: Exception) {
            Log.d(LOG_TAG, "Couldn't read CPU info", error)
            (Runtime.getRuntime().availableProcessors() - 4).coerceAtLeast(2)
        }

        private fun readCpuInfo() = CpuInfo(
            BufferedReader(FileReader("/proc/cpuinfo")).useLines { it.toList() },
        )

        private fun getMaxCpuFrequency(cpuIndex: Int): Int {
            val path = "/sys/devices/system/cpu/cpu$cpuIndex/cpufreq/cpuinfo_max_freq"
            val maxFreq = BufferedReader(FileReader(path)).use { it.readLine() }
            return maxFreq.toInt()
        }
    }
}
