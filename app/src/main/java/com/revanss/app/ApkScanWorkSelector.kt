package com.revanss.app

import java.util.UUID

enum class ApkScanWorkState {
    ENQUEUED,
    RUNNING,
    SUCCEEDED,
    FAILED,
    BLOCKED,
    CANCELLED
}

data class ApkScanWorkItem(val id: UUID, val state: ApkScanWorkState)

object ApkScanWorkSelector {
    fun select(items: List<ApkScanWorkItem>, currentId: UUID?): UUID? {
        if (currentId != null) {
            return items.firstOrNull { it.id == currentId }?.id
        }
        return items.firstOrNull {
            it.state == ApkScanWorkState.ENQUEUED ||
                it.state == ApkScanWorkState.RUNNING ||
                it.state == ApkScanWorkState.BLOCKED
        }?.id
            ?: items.firstOrNull {
                it.state == ApkScanWorkState.SUCCEEDED || it.state == ApkScanWorkState.FAILED
            }?.id
    }
}
