package com.telegramplus.engine

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
data class TechLogEntry(
    val timestamp: String,
    val tag: String,
    val message: String
)

// Diagnostics ring buffer hidden in Advanced Settings; strips any Bearer tokens automatically.
class TechLogStore(private val maxEntries: Int = 180) {

    private val lock = Any()
    private val formatter = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val buffer = ArrayDeque<TechLogEntry>()
    private val _logs = MutableStateFlow<List<TechLogEntry>>(emptyList())
    val logs: StateFlow<List<TechLogEntry>> = _logs.asStateFlow()

    fun add(tag: String, rawMessage: String) {
        val sanitized = rawMessage
            .replace(Regex("Bearer\\s+[A-Za-z0-9\\-._~+/]+=*", RegexOption.IGNORE_CASE), "Bearer [REDACTED]")
            .replace(Regex("ya29\\.[A-Za-z0-9\\-_]+"), "[TOKEN_REDACTED]")
            .replace(Regex("([?&]key=)[^&\\s]+", RegexOption.IGNORE_CASE), "$1[API_KEY_REDACTED]")
        val entry = TechLogEntry(
            timestamp = formatter.format(Date()),
            tag = tag,
            message = sanitized
        )
        synchronized(lock) {
            buffer.addFirst(entry)
            while (buffer.size > maxEntries) {
                buffer.removeLast()
            }
            _logs.value = buffer.toList()
        }
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
            _logs.value = emptyList()
        }
    }
}
