package com.example.egoridze.agent.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugConsoleStoreTest {
    @Test
    fun `store trims old entries when capacity is exceeded`() {
        val store = DebugConsoleStore(maxEntries = 2)

        store.append(DebugLogEntry("10:00:00.000", DebugLogLevel.Info, "Tag", "one"))
        store.append(DebugLogEntry("10:00:01.000", DebugLogLevel.Info, "Tag", "two"))
        store.append(DebugLogEntry("10:00:02.000", DebugLogLevel.Info, "Tag", "three"))

        val messages = store.entries.value.map { it.message }
        assertEquals(listOf("two", "three"), messages)
    }

    @Test
    fun `clear removes all entries`() {
        val store = DebugConsoleStore()
        store.append(DebugLogEntry("10:00:00.000", DebugLogLevel.Info, "Tag", "one"))

        store.clear()

        assertTrue(store.entries.value.isEmpty())
    }
}
