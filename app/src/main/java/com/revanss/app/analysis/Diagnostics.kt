package com.revanss.app.analysis

enum class LogLevel { DEBUG, INFO, WARN, ERROR }

/** Receives every diagnostic event. The app installs a file-backed sink at startup. */
fun interface DiagnosticsSink {
    fun record(level: LogLevel, category: String, message: String, details: String?)
}

/**
 * Entry point for analysis code, which must stay free of Android types.
 * Without a sink every call is a no-op, so pure JVM tests need no setup.
 */
object Diagnostics {
    @Volatile
    var sink: DiagnosticsSink? = null

    fun debug(category: String, message: String, details: String? = null) =
        sink?.record(LogLevel.DEBUG, category, message, details)

    fun info(category: String, message: String, details: String? = null) =
        sink?.record(LogLevel.INFO, category, message, details)

    fun warn(category: String, message: String, details: String? = null) =
        sink?.record(LogLevel.WARN, category, message, details)

    fun error(category: String, message: String, details: String? = null) =
        sink?.record(LogLevel.ERROR, category, message, details)
}
