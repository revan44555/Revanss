package com.revanss.app

import androidx.lifecycle.ViewModel
import com.revanss.app.analysis.ApkArchiveInspector

class MainViewModel : ViewModel() {
    val pendingExports = ArrayDeque<Pair<String, String>>()
    var existingValuesXml: String? = null
    var lastScanReport: ApkArchiveInspector.Report? = null
    var confirmedSourceLocale: String? = null
    var patchReportSha: String? = null
    var patchSummary: String? = null
}
