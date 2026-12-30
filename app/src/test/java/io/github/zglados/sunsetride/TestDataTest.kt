package io.github.zglados.sunsetride

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.time.Instant

class TestDataTest {
    @Test
    fun csv() {
        assertEquals("1,,\"a, \"\"b\"\"\",true\n", csvLine(1, null, "a, \"b\"", true))
        assertEquals("\"two\nlines\"\n", csvLine("two\nlines"))
    }

    @Test
    fun tables() {
        val start = Instant.parse("2026-01-05T08:00:00Z")
        val app = AppData(
            true, emptySet(), listOf(HealthRide(start, 49, "Loop, long", false, 15.2, null, 512.0)), emptyList(),
            listOf(WeighIn(start, 80.0, "scale")), null,
            listOf(Recording(7, start.toEpochMilli(), start.plusSeconds(3000).toEpochMilli(), 2_550_000, 15_000.0, 10.0)), null,
        )
        val tables = rideTables(app)
        assertEquals("merged into one", 2, tables.getValue("rides.csv").lines().filter { it.isNotEmpty() }.size)
        assertTrue(tables.getValue("rides.csv").contains("\"Loop, long\",false,15.0,10.0,512.0,false,7"))
        assertTrue(tables.getValue("source-health-connect.csv").contains(",49,\"Loop, long\",false,15.2,,512.0"))
        assertTrue(tables.getValue("source-recordings.csv").contains("7,2026-01-05T08:00:00Z,2026-01-05T08:50:00Z,2550000"))
        for (text in tables.values) for (line in text.trim().lines()) assertFalse("no positions", "lat" in line.split(","))
    }

    @Test
    fun steps() {
        val folder = Files.createTempDirectory("steps").toFile()
        val log = StepLog(folder, maxBytes = 1000)
        log.add(7, emptyList())
        assertTrue(log.files.isEmpty())
        log.add(7, listOf(1_798_610_667_000, 1_798_610_667_600))
        assertEquals("recording,time_ms\n7,1798610667000\n7,1798610667600\n", log.files.single().readText())
        repeat(100) { log.add(8, List(20) { 1_798_610_667_000 }) }
        assertEquals(listOf("steps-old.csv", "steps.csv"), log.files.map { it.name })
        assertTrue(log.files.all { it.readText().startsWith("recording,time_ms\n") && it.length() < 1500 })
        folder.deleteRecursively()
    }

    @Test
    fun logStaysSmall() {
        val folder = Files.createTempDirectory("log").toFile()
        AppLog.open(folder)
        AppLog.add("first")
        AppLog.add("broken", IllegalStateException("reason"))
        val text = AppLog.files.single().readText()
        assertTrue(text.contains("first") && text.contains("IllegalStateException: reason"))
        repeat(1500) { AppLog.add("x".repeat(1000)) }
        assertEquals(listOf("log-old.txt", "log.txt"), AppLog.files.map { it.name })
        assertTrue(AppLog.files.sumOf { it.length() } < 1_100_000)
        folder.deleteRecursively()
    }
}
