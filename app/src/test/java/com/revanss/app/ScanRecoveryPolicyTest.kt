package com.revanss.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class ScanRecoveryPolicyTest {
    private val workId = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val otherWorkId = UUID.fromString("00000000-0000-0000-0000-000000000002")

    @Test
    fun restoredScanCanRecoverOnce() {
        assertTrue(ScanRecoveryPolicy.shouldRecover(true, null, workId))
        assertTrue(ScanRecoveryPolicy.shouldRecover(true, otherWorkId.toString(), workId))
    }

    @Test
    fun nonRestoredScanDoesNotRecover() {
        assertFalse(ScanRecoveryPolicy.shouldRecover(false, null, workId))
    }

    @Test
    fun sameRecoveryWorkDoesNotLoop() {
        assertFalse(ScanRecoveryPolicy.shouldRecover(true, workId.toString(), workId))
    }
}
