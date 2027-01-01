package com.revanss.app

import android.app.Application
import android.os.Build
import com.revanss.app.log.AppLog
import com.revanss.app.analysis.Diagnostics
import java.util.Locale

class RevanssApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        Diagnostics.info("app", "Uygulama başladı", startupSummary())
    }

    private fun startupSummary(): String {
        val version = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "?"
        return buildString {
            append("Sürüm ").append(version)
            append(" · Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(')')
            append('\n').append("Cihaz: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
            append('\n').append("Dil: ").append(Locale.getDefault().toLanguageTag())
        }
    }
}
