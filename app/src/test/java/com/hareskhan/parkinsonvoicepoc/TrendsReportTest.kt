package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class TrendsReportTest {
    private val zone = ZoneId.of("America/Chicago")
    private val monday = LocalDate.of(2026, 11, 16)
    private fun ms(day: LocalDate, h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun check(at: Long, state: String, tremor: Int? = null, note: String = "") = JSONObject().put("id", "c$at").put("state", state).put("at_ms", at)
        .put("severity", JSONObject().apply { tremor?.let { put("tremor", it) } }).apply { if (note.isNotBlank()) put("note", note) }
    private fun dose(id: String, profile: String, at: Long, name: String = "Crexont", planned: String = "") = JSONObject().put("id", id).put("kind", "medication")
        .put("profile_id", profile).put("medication_name", name).put("taken_at_ms", at).apply { if (planned.isNotBlank()) put("scheduled_for", planned) }
    private val crexont = JSONObject().put("id", "cx").put("medication_name", "Crexont").put("rolling_minutes", 300)
    private val amantadine = JSONObject().put("id", "am").put("medication_name", "Amantadine").put("schedule", "08:00, 14:00").put("frequency", "2 times a day")

    @Test fun dailyAveragesAndEmptyDays() {
        val checks = listOf(check(ms(monday, 9), "on", 1), check(ms(monday, 12), "off", 3), check(ms(monday.plusDays(2), 10), "on", 0))
        val v = TrendsLogic.daily(TrendsLogic.Metric.TREMOR, monday, monday.plusDays(6), checks, emptyList(), zone)
        assertEquals(2.0, v[0]!!, 1e-9); assertNull(v[1]); assertEquals(0.0, v[2]!!, 1e-9); assertNull(v[6])
    }
    @Test fun offEpisodesMergeWithin90Minutes() {
        val checks = listOf(check(ms(monday, 10), "off"), check(ms(monday, 11), "off"), check(ms(monday, 12), "on"), check(ms(monday, 15), "off"))
        assertEquals(2, TrendsLogic.episodeStarts(checks, MotorLogic.OFF).size)
        val v = TrendsLogic.daily(TrendsLogic.Metric.OFF, monday, monday.plusDays(1), checks, emptyList(), zone)
        assertEquals(2.0, v[0]!!, 1e-9); assertNull(v[1])
    }
    @Test fun hourlyAndDoseHours() {
        val checks = listOf(check(ms(monday, 11, 30), "off", 4), check(ms(monday.plusDays(1), 11, 10), "off", 2))
        val h = TrendsLogic.hourly(TrendsLogic.Metric.TREMOR, monday, monday.plusDays(6), checks, emptyList(), zone)
        assertEquals(3.0, h[11]!!, 1e-9); assertNull(h[10])
        val hours = TrendsLogic.doseHours(listOf(ms(monday, 7), ms(monday.plusDays(1), 7, 40), ms(monday, 12)), monday, monday.plusDays(6), zone)
        assertEquals(2, hours[7]); assertEquals(1, hours[12])
    }
    @Test fun weekOverWeekLowerIsBetter() {
        val checks = listOf(check(ms(monday.minusDays(7), 9), "on", 3), check(ms(monday, 9), "on", 1))
        val c = TrendsLogic.compare(TrendsLogic.Metric.TREMOR, monday, checks, emptyList(), zone)
        assertEquals(-2.0, c.delta!!, 1e-9); assertTrue(c.describe(TrendsLogic.Metric.TREMOR).startsWith("Better"))
    }
    @Test fun freeTextSymptomEntriesCount() {
        assertEquals(2.0, TrendsLogic.severityScore("moderate")!!, 1e-9); assertEquals(2.4, TrendsLogic.severityScore("6/10")!!, 1e-9)
        val e = JSONObject().put("kind", "symptom").put("symptoms", "Shaky right hand and stiff neck").put("severity", "severe").put("taken_at_ms", ms(monday, 9))
        val keys = TrendsLogic.points(emptyList(), listOf(e)).map { it.key }.toSet()
        assertEquals(setOf("tremor", "stiffness"), keys)
    }
    @Test fun rollingAndScheduledAdherence() {
        val now = ms(monday, 23)
        val entries = listOf(dose("1", "cx", ms(monday, 7)), dose("2", "cx", ms(monday, 12)), dose("3", "cx", ms(monday, 18)), dose("4", "cx", ms(monday.plusDays(0), 21, 30)),
            dose("a1", "am", ms(monday, 8, 10), "Amantadine", monday.atTime(8, 0).toString()))
        val r = ReportLogic.adherence(crexont, entries, monday, monday, zone, now)
        assertEquals(2, r.onTime); assertEquals(1, r.late); assertEquals(0, r.missed)
        val s = ReportLogic.adherence(amantadine, entries, monday, monday, zone, now)
        assertEquals(1, s.onTime); assertEquals(1, s.missed)
    }
    @Test fun reportWearingOffNotesAndQuestions() {
        val now = ms(monday, 23)
        val entries = listOf(dose("1", "cx", ms(monday, 7)), dose("2", "cx", ms(monday, 12)))
        val checks = listOf(check(ms(monday, 8), "on", 0), check(ms(monday, 10, 45), "off", 3, "Should I take it earlier?"), check(ms(monday, 13), "on", 0), check(ms(monday, 16), "off", 2))
        val r = ReportLogic.build("Test", listOf(crexont), entries, checks, monday, monday, zone, now)
        assertEquals(listOf(225L, 240L), r.wearingOff)
        assertEquals(1, r.offBeforeNext); assertEquals(1, r.doseIntervals)
        assertEquals(listOf("Should I take it earlier?"), r.questions)
        assertFalse(r.sample)
        assertEquals(1.25, r.symptomAverages["tremor"]!!, 1e-9)
    }
    @Test fun csvEscapesAndBlocksFormulas() {
        assertEquals("\"a, b\"", ReportLogic.csvCell("a, b")); assertEquals("'=SUM(A1)", ReportLogic.csvCell("=SUM(A1)")); assertEquals("-3", ReportLogic.csvCell("-3"))
        val csv = ReportLogic.csv(listOf(dose("1", "cx", ms(monday, 7))), listOf(check(ms(monday, 8), "on", 1, "fine, \"good\"")), emptyList(), emptyList(), monday, monday, zone, ms(monday, 23))
        val lines = csv.trimEnd().split("\r\n")
        assertEquals(3, lines.size); assertTrue(lines[1].startsWith("dose,2026-11-16 07:00")); assertTrue(lines[2].contains("\"fine, \"\"good\"\"\""))
    }
    @Test fun sampleRecordsAreFlagged() { assertTrue(ReportLogic.isSample(listOf(JSONObject().put("source", "sample")))) }
}
