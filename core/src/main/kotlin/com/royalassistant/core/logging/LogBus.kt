package com.royalassistant.core.logging

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogLevel { INFO, WARN, ERROR }

data class LogEntry(
    val timestampMs: Long,
    val formattedTime: String,
    val level: LogLevel,
    val tag: String,
    val message: String
)

/**
 * Bounded in-memory log stream shared by the Compose UI and the floating log overlay.
 */
class LogBus(private val maxEntries: Int = 200) {
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    private val lock = Any()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    fun info(tag: String, message: String) = append(LogLevel.INFO, tag, message)
    fun warn(tag: String, message: String) = append(LogLevel.WARN, tag, message)
    fun error(tag: String, message: String) = append(LogLevel.ERROR, tag, message)

    fun clear() {
        synchronized(lock) {
            _entries.value = emptyList()
        }
    }

    private fun append(level: LogLevel, tag: String, message: String) {
        val now = System.currentTimeMillis()
        val entry = LogEntry(
            timestampMs = now,
            formattedTime = timeFormat.format(Date(now)),
            level = level,
            tag = tag,
            message = message
        )
        synchronized(lock) {
            val next = (_entries.value + entry).let { list ->
                if (list.size > maxEntries) list.drop(list.size - maxEntries) else list
            }
            _entries.value = next
        }
    }
}
