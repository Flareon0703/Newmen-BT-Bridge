package com.newmen.btbridge.data

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Small in-memory diagnostic log. It never records key identities or typed text,
 * only connection, registration, and error events.
 */
object DiagnosticsLog {
    private const val MAX_LINES = 160
    private val formatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault())
    private val lock = Any()
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines

    @Volatile
    var verbose: Boolean = false

    fun i(tag: String, message: String) {
        Log.i(tag, message)
        if (verbose) add(tag, message)
    }

    fun w(tag: String, message: String) {
        Log.w(tag, message)
        add(tag, message)
    }

    fun e(tag: String, message: String, error: Throwable? = null) {
        Log.e(tag, message, error)
        val suffix = error?.let { ": ${it.javaClass.simpleName}: ${it.message}" } ?: ""
        add(tag, message + suffix)
    }

    private fun add(tag: String, message: String) {
        val line = "${formatter.format(Instant.now())} [$tag] $message"
        synchronized(lock) {
            _lines.value = (_lines.value + line).takeLast(MAX_LINES)
        }
    }

    fun clear() {
        synchronized(lock) { _lines.value = emptyList() }
    }
}
