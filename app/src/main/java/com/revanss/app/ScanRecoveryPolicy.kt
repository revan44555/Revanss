package com.revanss.app

import java.util.UUID

object ScanRecoveryPolicy {
    fun shouldRecover(
        restoredFromState: Boolean,
        recoveryWorkId: String?,
        currentWorkId: UUID
    ): Boolean = restoredFromState && recoveryWorkId != currentWorkId.toString()
}
