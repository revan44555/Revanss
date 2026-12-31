package com.revanss.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

class ApkScanWorkSelectorTest {
    private val currentId = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val oldId = UUID.fromString("00000000-0000-0000-0000-000000000002")

    @Test
    fun knownCurrentIdIsSelected() {
        val items = listOf(
            ApkScanWorkItem(oldId, ApkScanWorkState.SUCCEEDED),
            ApkScanWorkItem(currentId, ApkScanWorkState.RUNNING)
        )

        assertEquals(currentId, ApkScanWorkSelector.select(items, currentId))
    }

    @Test
    fun missingKnownIdDoesNotFallbackToStaleWork() {
        val items = listOf(ApkScanWorkItem(oldId, ApkScanWorkState.SUCCEEDED))

        assertNull(ApkScanWorkSelector.select(items, currentId))
    }

    @Test
    fun activeWorkIsPreferredOverStaleTerminalWorkAfterProcessDeath() {
        val items = listOf(
            ApkScanWorkItem(oldId, ApkScanWorkState.SUCCEEDED),
            ApkScanWorkItem(currentId, ApkScanWorkState.RUNNING)
        )

        assertEquals(currentId, ApkScanWorkSelector.select(items, null))
    }

    @Test
    fun terminalWorkCanBeSelectedWhenNoActiveWorkExists() {
        val items = listOf(ApkScanWorkItem(oldId, ApkScanWorkState.SUCCEEDED))

        assertEquals(oldId, ApkScanWorkSelector.select(items, null))
    }
}
