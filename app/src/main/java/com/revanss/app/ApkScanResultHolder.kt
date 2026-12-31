package com.revanss.app

import com.revanss.app.analysis.ApkArchiveInspector
import java.util.UUID

/**
 * Process-local hand-off between [ApkScanWorker] and the main screen. Reports are
 * keyed by WorkManager ID so a replaced scan cannot publish into another scan's UI.
 * A process death clears the holder; MainActivity can request a bounded recovery scan.
 */
object ApkScanResultHolder {
    private val reports = LinkedHashMap<UUID, ApkArchiveInspector.Report>()

    @Synchronized
    fun publish(workId: UUID, report: ApkArchiveInspector.Report) {
        reports[workId] = report
        while (reports.size > MAX_REPORTS) {
            val iterator = reports.entries.iterator()
            iterator.next()
            iterator.remove()
        }
    }

    @Synchronized
    fun reportFor(workId: UUID): ApkArchiveInspector.Report? = reports[workId]

    @Synchronized
    fun clear() {
        reports.clear()
    }

    private const val MAX_REPORTS = 4
}
