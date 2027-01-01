package com.revanss.app.analysis

/** One diagnostic event. Serialised as one JSON object per line. */
data class LogRecord(
    val epochMillis: Long,
    val level: LogLevel,
    val category: String,
    val message: String,
    val details: String?
) {
    fun toJsonLine(): String = buildString {
        append("{\"t\":").append(epochMillis)
        append(",\"l\":").append(MinimalJson.quote(level.name))
        append(",\"c\":").append(MinimalJson.quote(category))
        append(",\"m\":").append(MinimalJson.quote(message))
        if (details != null) append(",\"d\":").append(MinimalJson.quote(details))
        append('}')
    }

    companion object {
        /** Returns null for lines that are not a complete record, so one bad line never hides the rest. */
        fun fromJsonLine(line: String): LogRecord? {
            val map = MinimalJson.parseOrNull(line) as? Map<*, *> ?: return null
            val time = (map["t"] as? Number)?.toLong() ?: return null
            val level = (map["l"] as? String)?.let { name ->
                runCatching { LogLevel.valueOf(name) }.getOrNull()
            } ?: return null
            return LogRecord(
                epochMillis = time,
                level = level,
                category = map["c"] as? String ?: "",
                message = map["m"] as? String ?: "",
                details = map["d"] as? String
            )
        }
    }
}

/** Removes credentials before anything reaches the log. */
object LogRedactor {
    private val bearer = Regex("(?i)(bearer\\s+)[A-Za-z0-9._~+/=-]+")
    private val knownKeys = Regex("(sk-or-[A-Za-z0-9_-]{6,}|sk-[A-Za-z0-9_-]{12,}|nvapi-[A-Za-z0-9_-]{6,})")
    private val jsonSecret = Regex("(?i)(\"(?:api[_-]?key|authorization|token|secret|user_id)\"\\s*:\\s*\")[^\"]*")

    fun redact(text: String): String = text
        .replace(bearer) { it.groupValues[1] + "***" }
        .replace(knownKeys, "***")
        .replace(jsonSecret) { it.groupValues[1] + "***" }
}
