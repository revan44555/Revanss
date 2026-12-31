package com.revanss.app

import com.revanss.app.analysis.ApkArchiveInspector

/**
 * Process-local hand-off between [ApkScanWorker] and the main screen. The full
 * inspection report is intentionally not serialized into WorkManager data (its
 * size would exceed payload limits); the worker publishes it here and the UI
 * reads it when the work succeeds. A process death clears the holder, in which
 * case the user simply scans the APK again.
 */
object ApkScanResultHolder {
    @Volatile
    var report: ApkArchiveInspector.Report? = null
}
