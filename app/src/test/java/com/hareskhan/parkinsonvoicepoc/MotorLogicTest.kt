package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class MotorLogicTest {
    private val zone = ZoneId.of("America/Chicago")
    private val day = LocalDate.of(2026, 11, 5)
    private fun at(h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun c(state: String, ms: Long) = JSONObject().put("state", state).put("at_ms", ms)

    @Test fun validateRejectsUnknownStateAndBadSeverity() {
        assertThrows(IllegalArgumentException::class.java) { MotorLogic.validate(JSONObject().put("state", "meh")) }
        assertThrows(IllegalArgumentException::class.java) { MotorLogic.validate(JSONObject().put("state", "off").put("severity", JSONObject().put("tremor", 7))) }
        val ok = MotorLogic.validate(JSONObject().put("state", "off").put("severity", JSONObject().put("tremor", 3)).put("note", "  shaky  "))
        assertEquals(3, ok.getJSONObject("severity").getInt("tremor")); assertEquals("shaky", ok.getString("note")); assertTrue(ok.getString("id").isNotBlank())
    }
    @Test fun saveAndRemoveSupportUndo() {
        val saved = MotorLogic.save(JSONObject(), JSONObject().put("id", "a").put("state", "on"))
        assertEquals(1, MotorLogic.rows(saved).size)
        assertEquals(0, MotorLogic.rows(MotorLogic.remove(saved, "a")).size)
    }
    @Test fun offMinutesSpanUntilNextCheckInCappedAtThreeHours() {
        val rows = listOf(c("off", at(9)), c("on", at(9, 45)), c("off", at(14)))
        assertEquals(45 + 180, MotorLogic.offMinutes(rows, day, zone, at(23)).toInt())
        assertEquals(45 + 30, MotorLogic.offMinutes(rows, day, zone, at(14, 30)).toInt())
    }
    @Test fun wearingOffMeasuredFromEachDoseToFirstOffBeforeNextDose() {
        val doses = listOf(at(7), at(12))
        val rows = listOf(c("off", at(7, 30)), c("on", at(8)), c("off", at(11, 20)), c("off", at(16, 15)))
        assertEquals(listOf(260L, 255L), MotorLogic.wearingOffMinutes(doses, rows))
        assertEquals(257L, MotorLogic.averageWearingOff(doses, rows))
        assertNull(MotorLogic.averageWearingOff(doses, emptyList()))
    }
    @Test fun rollingAnchorsToActualDoseAndStopsAtNight() {
        assertEquals(at(12, 10), MotorLogic.nextRolling(at(7, 10), 300, 22, zone))
        assertNull(MotorLogic.nextRolling(at(18), 300, 22, zone))
        assertNull(MotorLogic.nextRolling(null, 300, 22, zone))
        assertEquals(300, MotorLogic.rolling(JSONObject().put("medication_name", "Crexont")))
        assertEquals(0, MotorLogic.rolling(JSONObject().put("medication_name", "Crexont").put("rolling_minutes", 0)))
        assertEquals(0, MotorLogic.rolling(JSONObject().put("medication_name", "Amantadine")))
    }
    @Test fun countdownAndLateness() {
        assertEquals("in 2:14", MotorLogic.countdown(at(10), at(12, 14)))
        assertEquals("0:23 late", MotorLogic.countdown(at(12, 37), at(12, 14)))
        assertFalse(MotorLogic.isLate(at(12, 20), at(12, 14))); assertTrue(MotorLogic.isLate(at(12, 30), at(12, 14)))
    }
    @Test fun smartSnoozeNeverCrowdsNextDose() {
        assertEquals(listOf(10, 20, 30, 60), MotorLogic.smartSnooze(at(9), null))
        assertEquals(listOf(10, 20), MotorLogic.smartSnooze(at(10), at(11, 25)))
        assertEquals(listOf(5), MotorLogic.smartSnooze(at(10), at(10, 30)))
    }
    @Test fun amantadineWarnsOnlyLateInDay() {
        assertNotNull(MotorLogic.amantadineWarning("Amantadine HCl", LocalTime.of(16, 30)))
        assertNotNull(MotorLogic.amantadineWarning("Gocovri", LocalTime.of(20, 0)))
        assertNull(MotorLogic.amantadineWarning("Amantadine", LocalTime.of(13, 0)))
        assertNull(MotorLogic.amantadineWarning("Crexont", LocalTime.of(20, 0)))
    }
    @Test fun recentUndoableDoseWindowIsTenMinutes() {
        val now = at(12, 0)
        val old = JSONObject().put("id", "d1").put("kind", "medication").put("taken_at_ms", at(11, 49))
        val sym = JSONObject().put("id", "s1").put("kind", "symptom").put("taken_at_ms", at(11, 58))
        val ok1 = JSONObject().put("id", "d2").put("kind", "medication").put("taken_at_ms", at(11, 52))
        val ok2 = JSONObject().put("id", "d3").put("kind", "medication").put("taken_at_ms", at(11, 58))
        assertNull(MotorLogic.recentUndoableDose(listOf(old, sym), now))
        assertEquals("d3", MotorLogic.recentUndoableDose(listOf(old, sym, ok1, ok2), now)?.getString("id"))
        assertNull(MotorLogic.recentUndoableDose(listOf(ok1), at(12, 3)))
    }
}
