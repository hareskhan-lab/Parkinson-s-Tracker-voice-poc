package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class RollingReminderTest {
    private val zone = ZoneId.of("America/Chicago")
    private fun t(h: Int, m: Int = 0) = ZonedDateTime.of(2026, 11, 5, h, m, 0, 0, zone)
    private val crexont = JSONObject().put("id", "cx").put("medication_name", "Crexont").put("dose_reminders", true)
    private fun dose(id: String, at: ZonedDateTime) = JSONObject().put("id", id).put("kind", "medication").put("profile_id", "cx").put("taken_at_ms", at.toInstant().toEpochMilli())

    @Test fun nextReminderIsFiveHoursAfterActualDosePlusLateFollowUp() {
        val ev = ReminderPlan.events(listOf(crexont), listOf(dose("d1", t(7, 40))), t(9))
        val rolling = ev.single { it.key == "rolling:cx:d1" }
        assertEquals(t(12, 40).toInstant().toEpochMilli(), rolling.at); assertEquals("dose", rolling.type)
        assertEquals(t(13, 10).toInstant().toEpochMilli(), ev.single { it.key == "late:cx:d1" }.at)
    }
    @Test fun loggingNewDoseReanchors() {
        val ev = ReminderPlan.events(listOf(crexont), listOf(dose("d1", t(7)), dose("d2", t(12, 30))), t(13))
        assertTrue(ev.none { it.key.startsWith("rolling:cx:d1") })
        assertEquals(t(17, 30).toInstant().toEpochMilli(), ev.single { it.key == "rolling:cx:d2" }.at)
    }
    @Test fun postDoseCheckInsAtThreeAndFourHoursUnlessAlreadyCheckedIn() {
        val ev = ReminderPlan.events(listOf(crexont), listOf(dose("d1", t(7))), t(8))
        assertEquals(setOf("motor:d1:180", "motor:d1:240"), ev.filter { it.type == "motor" }.map { it.key }.toSet())
        val checked = listOf(JSONObject().put("state", "on").put("at_ms", t(9, 45).toInstant().toEpochMilli()))
        val ev2 = ReminderPlan.events(listOf(crexont), listOf(dose("d1", t(7))), t(8), checked)
        assertEquals(setOf("motor:d1:240"), ev2.filter { it.type == "motor" }.map { it.key }.toSet())
    }
    @Test fun remindersOffMeansNoRollingAlarm() {
        val ev = ReminderPlan.events(listOf(JSONObject(crexont.toString()).put("dose_reminders", false)), listOf(dose("d1", t(7))), t(8))
        assertTrue(ev.none { it.type == "dose" })
    }
}
