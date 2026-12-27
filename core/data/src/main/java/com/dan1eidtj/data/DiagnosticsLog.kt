/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.data

data class DiagnosticsEntry(val time: Long, val source: String, val message: String)

object DiagnosticsLog {
    private const val LIMIT = 50
    private val entries = ArrayDeque<DiagnosticsEntry>()

    @Synchronized
    fun record(source: String, error: Throwable) {
        entries.addFirst(
            DiagnosticsEntry(System.currentTimeMillis(), source, error.message?.take(200) ?: error.javaClass.simpleName)
        )
        while (entries.size > LIMIT) entries.removeLast()
    }

    @Synchronized
    fun snapshot(): List<DiagnosticsEntry> = entries.toList()

    @Synchronized
    fun clear() = entries.clear()
}
