package com.shieldstream.tv.media.diagnostics

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DiagnosticHistoryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `recent UTF8 events survive recreation and duplicate records are suppressed`() {
        var clock = 700_000_000L
        val file = folder.newFolder().resolve("events.txt")
        val history = DiagnosticHistory(file) { clock }
        val record = "$clock\tsession\tERROR\tcódigo=4003\telapsedMs=1"
        history.append(record)
        history.append(record)
        assertEquals(listOf(record), DiagnosticHistory(file) { clock }.read())
        clock += 5_001
        history.append("$clock\tsession\tERROR\tcódigo=4003\telapsedMs=2")
        assertEquals(2, history.read().size)
        history.clear()
        assertTrue(DiagnosticHistory(file) { clock }.read().isEmpty())
    }

    @Test
    fun `rotation enforces age count byte and record limits together`() {
        var clock = 800_000_000L
        val file = folder.newFolder().resolve("events.txt")
        val history = DiagnosticHistory(file) { clock }
        repeat(210) { i -> history.append("$clock\tsession\tREADY\t$i\t" + "x".repeat(12)) }
        assertEquals(200, history.read().size)
        repeat(110) { i -> history.append("$clock\tsession\tREADY\tlarge$i\t" + "é".repeat(3_900)) }
        assertTrue(file.length() <= DiagnosticHistory.MAX_BYTES)
        assertTrue(history.read().size <= DiagnosticHistory.MAX_EVENTS)
        val count = history.read().size
        history.append("$clock\tsession\tERROR\ttoo-large\t" + "x".repeat(DiagnosticHistory.MAX_RECORD_BYTES))
        assertEquals(count, history.read().size)
        clock += DiagnosticHistory.MAX_AGE_MS + 1
        assertTrue(history.prune().isEmpty())
        assertEquals(0, file.length())
    }

    @Test
    fun `failed storage write does not create an alternate history`() {
        val blocked = folder.newFile()
        val history = DiagnosticHistory(blocked.resolve("events.txt")) { 800_000_000L }
        assertTrue(runCatching { history.append("800000000\ts\tREADY\tstate\telapsedMs=1") }.isFailure)
        assertTrue(history.read().isEmpty())
    }
}
