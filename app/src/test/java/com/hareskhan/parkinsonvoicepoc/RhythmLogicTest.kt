package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class RhythmLogicTest {
    private val now = 1800000000000L
    private fun entry(score: Int, at: Long = now) = JSONObject().put("id", "sample").put("score", score).put("at_ms", at)
    @Test fun upgradePreservesRecordsDraftsAndProfiles() {
        val existing = JSONObject("""{"entries":[{"id":"dose"}],"medications":[{"id":"crexont"}],"draft":{"id":"draft"},"life_logs":[{"id":"lunch"}],"name":"Hares"}""")
        val saved = RhythmLogic.save(existing, entry(-20), now)
        for (key in listOf("entries", "medications", "draft", "life_logs", "name")) assertEquals(existing.get(key).toString(), saved.get(key).toString())
        assertFalse(existing.has("rhythm_entries"))
        assertEquals(-20, RhythmLogic.rows(saved).single().getInt("score"))
    }
    @Test fun correctionAndUndoKeepStableIdentity() {
        val initial = RhythmLogic.save(JSONObject(), entry(20), now)
        val corrected = RhythmLogic.save(initial, entry(60), now)
        assertEquals(1, RhythmLogic.rows(corrected).size)
        assertEquals(60, RhythmLogic.rows(corrected).single().getInt("score"))
        val undone = RhythmLogic.save(corrected, RhythmLogic.rows(initial).single(), now)
        assertEquals(20, RhythmLogic.rows(undone).single().getInt("score"))
        assertTrue(RhythmLogic.rows(RhythmLogic.remove(undone, "sample")).isEmpty())
    }
    @Test fun endpointsAndNeutralAreValid() {
        for (s in listOf(-100, -20, 0, 20, 60, 100)) assertEquals(s, RhythmLogic.validate(entry(s), now).getInt("score"))
    }
    @Test fun invalidScoresAndFutureTimesAreRejected() {
        for (e in listOf(entry(101), entry(-101), entry(0, now + 1), entry(0, 0), entry(0).put("score", 1.5))) {
            try { RhythmLogic.validate(e, now); fail("Should reject $e") } catch (_: IllegalArgumentException) {}
        }
    }
    @Test fun verticalMappingIncludesNeutralAndClamps() {
        assertEquals(0, RhythmLogic.scoreAt(250f, 250f, 114f))
        assertEquals(100, RhythmLogic.scoreAt(136f, 250f, 114f))
        assertEquals(-100, RhythmLogic.scoreAt(364f, 250f, 114f))
        assertEquals(60, RhythmLogic.scoreAt(181.6f, 250f, 114f))
        assertEquals(-100, RhythmLogic.scoreAt(1000f, 250f, 114f))
    }
    @Test fun chicagoDstLapsKeepEveryActualHour() {
        val zone = ZoneId.of("America/Chicago")
        for (day in listOf(LocalDate.of(2026, 3, 8), LocalDate.of(2026, 11, 1))) {
            val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            assertEquals(0.0, RhythmLogic.fraction(start, day, zone), 0.00001)
            assertEquals(0.5, RhythmLogic.fraction((start + end) / 2, day, zone), 0.00001)
            assertTrue(RhythmLogic.onDay(end - 1, day, zone))
            assertFalse(RhythmLogic.onDay(end, day, zone))
        }
        val day = LocalDate.of(2026, 11, 1)
        val first = ZonedDateTime.of(day, LocalTime.of(1, 30), zone).withEarlierOffsetAtOverlap().toInstant().toEpochMilli()
        val second = ZonedDateTime.of(day, LocalTime.of(1, 30), zone).withLaterOffsetAtOverlap().toInstant().toEpochMilli()
        assertTrue(RhythmLogic.fraction(second, day, zone) > RhythmLogic.fraction(first, day, zone))
    }
    @Test fun rowsAreIndependentCopiesInChronologicalOrder() {
        val data = RhythmLogic.save(RhythmLogic.save(JSONObject(), entry(20), now), entry(-10, now - 60000).put("id", "earlier"), now)
        val rows = RhythmLogic.rows(data)
        assertEquals("earlier", rows.first().getString("id"))
        rows.first().put("score", 99)
        assertEquals(-10, RhythmLogic.rows(data).first().getInt("score"))
    }
}
