package com.shieldstream.tv.media.diagnostics

import java.io.File

/**
 * The file contains only structured, already sanitized events. It is read on demand and replaced atomically.
 * The size, count, record size and age limits all apply, including on startup and export.
 */
internal class DiagnosticHistory(
    private val file: File,
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun read(): List<String> {
        if (!file.isFile || file.length() > MAX_BYTES) return emptyList()
        val cutoff = now() - MAX_AGE_MS
        return file.useLines { lines ->
            lines.filter { line ->
                line.split('\t', limit = 5).size == 5 &&
                    line.substringBefore('\t').toLongOrNull()?.let { it in cutoff..now() } == true &&
                    line.toByteArray(Charsets.UTF_8).size <= MAX_RECORD_BYTES
            }.takeLastBounded(MAX_EVENTS)
        }
    }

    fun append(line: String) {
        val records = read().toMutableList()
        if (line.toByteArray(Charsets.UTF_8).size > MAX_RECORD_BYTES) return
        val parts = line.split('\t', limit = 5)
        val duplicate = records.lastOrNull { previous ->
            val old = previous.split('\t', limit = 5)
            old.size == 5 && parts.size == 5 && old.subList(1, 4) == parts.subList(1, 4)
        }
        // Identical stage/details for the same session within five seconds are redundant.
        if (duplicate != null && now() - (duplicate.substringBefore('\t').toLongOrNull() ?: 0) < 5_000) return
        records += line
        replace(records)
    }

    fun prune(): List<String> = read().also { if (file.isFile) replace(it) }

    fun clear() { replace(emptyList()) }

    private fun replace(records: List<String>) {
        val bounded = ArrayDeque<String>()
        var bytes = 0
        for (line in records.asReversed()) {
            val size = line.toByteArray(Charsets.UTF_8).size + 1
            if (bounded.size == MAX_EVENTS || bytes + size > MAX_BYTES) break
            bounded.addFirst(line)
            bytes += size
        }
        check(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs())
        val pending = File(file.parentFile, "${file.name}.tmp")
        try {
            pending.bufferedWriter(Charsets.UTF_8).use { writer ->
                for (line in bounded) { writer.write(line); writer.newLine() }
            }
            check(pending.renameTo(file))
        } finally {
            pending.delete()
        }
    }

    private fun Sequence<String>.takeLastBounded(limit: Int): List<String> {
        val result = ArrayDeque<String>()
        for (line in this) {
            if (result.size == limit) result.removeFirst()
            result.addLast(line)
        }
        return result.toList()
    }

    companion object {
        const val MAX_BYTES = 512 * 1024
        const val MAX_EVENTS = 200
        const val MAX_RECORD_BYTES = 8 * 1024
        const val MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L
    }
}
