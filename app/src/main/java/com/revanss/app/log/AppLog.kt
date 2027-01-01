package com.revanss.app.log

import android.content.Context
import com.revanss.app.analysis.Diagnostics
import com.revanss.app.analysis.DiagnosticsSink
import com.revanss.app.analysis.LogLevel
import com.revanss.app.analysis.LogRecord
import com.revanss.app.analysis.LogRedactor
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * App-wide, persistent, redacted event log.
 *
 * Every record is kept in a bounded in-memory window for the log screen and appended to a
 * JSON-lines file in app-private storage. The file rotates once it grows past [MAX_FILE_BYTES].
 * Uncaught exceptions are written synchronously before the process dies.
 */
object AppLog : DiagnosticsSink {
    const val MAX_MEMORY_RECORDS = 800
    private const val MAX_FILE_BYTES = 1_500_000L
    private const val MAX_DETAILS_CHARS = 4_000
    private const val FILE_NAME = "revanss-log.jsonl"
    private const val ROTATED_NAME = "revanss-log.1.jsonl"

    private val lock = Any()
    private val memory = ArrayDeque<LogRecord>()
    private val listeners = CopyOnWriteArrayList<(LogRecord) -> Unit>()
    private val writer: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "revanss-log").apply { isDaemon = true }
    }
    @Volatile
    private var dir: File? = null

    fun init(context: Context) {
        if (dir != null) return
        val logDir = File(context.filesDir, "logs").apply { mkdirs() }
        dir = logDir
        loadHistory(logDir)
        Diagnostics.sink = this
        installCrashHandler()
    }

    override fun record(level: LogLevel, category: String, message: String, details: String?) {
        val record = LogRecord(
            epochMillis = System.currentTimeMillis(),
            level = level,
            category = category,
            message = LogRedactor.redact(message),
            details = details?.let { LogRedactor.redact(it).take(MAX_DETAILS_CHARS) }
        )
        synchronized(lock) {
            memory.addLast(record)
            while (memory.size > MAX_MEMORY_RECORDS) memory.removeFirst()
        }
        writer.execute { appendToFile(record) }
        listeners.forEach { listener -> runCatching { listener(record) } }
    }

    fun snapshot(): List<LogRecord> = synchronized(lock) { memory.toList() }

    fun addListener(listener: (LogRecord) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (LogRecord) -> Unit) {
        listeners.remove(listener)
    }

    fun clear() {
        synchronized(lock) { memory.clear() }
        writer.execute {
            dir?.let { logDir ->
                File(logDir, FILE_NAME).delete()
                File(logDir, ROTATED_NAME).delete()
            }
        }
    }

    /** Human-readable text of the newest [maxRecords] entries, oldest first. Safe for clipboard and share. */
    fun exportText(maxRecords: Int = 300, maxDetailsChars: Int = 2_000): String {
        val formatter = SimpleDateFormat("dd.MM.yyyy HH:mm:ss.SSS", Locale.getDefault())
        return snapshot().takeLast(maxRecords).joinToString("\n") { record ->
            buildString {
                append(formatter.format(Date(record.epochMillis)))
                append(' ').append(record.level.name.padEnd(5))
                append(' ').append(record.category).append(" | ").append(record.message)
                record.details?.let { details ->
                    details.take(maxDetailsChars).lines().forEach { line -> append("\n    ").append(line) }
                }
            }
        }
    }

    /** Waits briefly until queued writes reach the file. Used before the process is killed. */
    fun flushBlocking() {
        runCatching { writer.submit(Runnable { }).get(2, TimeUnit.SECONDS) }
    }

    private fun appendToFile(record: LogRecord) {
        val logDir = dir ?: return
        val file = File(logDir, FILE_NAME)
        if (file.exists() && file.length() > MAX_FILE_BYTES) {
            File(logDir, ROTATED_NAME).delete()
            file.renameTo(File(logDir, ROTATED_NAME))
        }
        runCatching { file.appendText(record.toJsonLine() + "\n", Charsets.UTF_8) }
    }

    /** Restores the newest records from disk so history survives restarts. */
    private fun loadHistory(logDir: File) {
        val lines = listOf(ROTATED_NAME, FILE_NAME).flatMap { name ->
            File(logDir, name).takeIf { it.exists() }?.readLines(Charsets.UTF_8).orEmpty()
        }
        val records = lines.mapNotNull { LogRecord.fromJsonLine(it) }.takeLast(MAX_MEMORY_RECORDS)
        synchronized(lock) {
            memory.clear()
            memory.addAll(records)
        }
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                val record = LogRecord(
                    epochMillis = System.currentTimeMillis(),
                    level = LogLevel.ERROR,
                    category = "crash",
                    message = "Beklenmeyen hata (${thread.name}): ${error.javaClass.simpleName}",
                    details = LogRedactor.redact(trace).take(MAX_DETAILS_CHARS)
                )
                synchronized(lock) { memory.addLast(record) }
                appendToFile(record)
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
