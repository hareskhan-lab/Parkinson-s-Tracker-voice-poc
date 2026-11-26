package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class ProteinLogicTest {
    private val zone = ZoneId.of("America/Chicago")
    private val monday = LocalDate.of(2026, 11, 16)
    private fun ms(day: LocalDate, h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun meal(at: Long, protein: String = ProteinLogic.CONTAINS, source: String = "quick", extra: JSONObject.() -> Unit = {}) =
        JSONObject().put("id", "m$at").put("kind", "meal").put("label", "Protein meal").put("start_ms", at).put("protein", protein).put("source", source).apply(extra)
    private fun dose(id: String, at: Long, name: String = "Crexont", profile: String = "cx") = JSONObject().put("id", id).put("kind", "medication")
        .put("profile_id", profile).put("medication_name", name).put("taken_at_ms", at)
    private val crexont = JSONObject().put("id", "cx").put("medication_name", "Crexont").put("rolling_minutes", 300)
    private val amantadine = JSONObject().put("id", "am").put("medication_name", "Amantadine")

    @Test fun onlyMarkedProteinCounts() {
        val logs = listOf(meal(ms(monday, 8)), meal(ms(monday, 12), "No protein reported"), meal(ms(monday, 13), "Protein not recorded"),
            meal(ms(monday, 18), "No protein reported") { put("protein_g", 25) }, JSONObject().put("kind", "activity").put("start_ms", ms(monday, 9)).put("protein", ProteinLogic.CONTAINS))
        assertEquals(listOf(ms(monday, 8), ms(monday, 18)), ProteinLogic.times(logs))
    }
    @Test fun nearDoseWithinOneHourEitherSide() {
        val doses = listOf(ms(monday, 8), ms(monday, 13))
        val p = listOf(ms(monday, 7, 5), ms(monday, 8, 59), ms(monday, 14, 1), ms(monday, 19))
        assertEquals(2, ProteinLogic.nearDose(p, doses))
        assertEquals(0, ProteinLogic.nearDose(p, emptyList()))
        assertEquals(1, ProteinLogic.nearDose(listOf(ms(monday, 9)), doses)) // exactly 60 min counts
    }
    @Test fun hoursChartCountsByHourInRange() {
        val h = ProteinLogic.hours(listOf(ms(monday, 7), ms(monday.plusDays(1), 7, 30), ms(monday, 19), ms(monday.plusDays(9), 7)), monday, monday.plusDays(6), zone)
        assertEquals(2, h[7]); assertEquals(1, h[19]); assertEquals(3, h.sum())
    }
    @Test fun undoWindowOnlyForRecentQuickMarkers() {
        val now = ms(monday, 12)
        assertNull(ProteinLogic.recentQuick(listOf(meal(now - 11 * 60_000)), now))
        assertNull(ProteinLogic.recentQuick(listOf(meal(now - 60_000, source = "manual")), now))
        assertEquals("m${now - 60_000}", ProteinLogic.recentQuick(listOf(meal(now - 5 * 60_000), meal(now - 60_000)), now)!!.getString("id"))
    }
    @Test fun quickRecordPassesExistingMealValidation() {
        val v = DailyLogic.validate(meal(ms(monday, 12)), ms(monday, 12, 1)); assertEquals("meal", v.getString("kind")); assertEquals(ProteinLogic.CONTAINS, v.getString("protein"))
    }
    @Test fun reportCountsProteinNearCrexontOnly() {
        val now = ms(monday.plusDays(1), 8)
        val entries = listOf(dose("d1", ms(monday, 8)), dose("d2", ms(monday, 13)), dose("a1", ms(monday, 19), "Amantadine", "am"))
        val logs = listOf(meal(ms(monday, 8, 30)), meal(ms(monday, 19, 10)), meal(ms(monday, 22)))
        val r = ReportLogic.build("Test", listOf(crexont, amantadine), entries, emptyList(), monday, monday, zone, now, dailyLogs = logs)
        assertEquals(3, r.proteinMeals); assertEquals(1, r.proteinNearDose); assertEquals(2, r.levodopaDoses)
        val none = ReportLogic.build("Test", listOf(crexont, amantadine), entries, emptyList(), monday, monday, zone, now)
        assertEquals(0, none.proteinMeals)
    }
    @Test fun csvMarksProteinMealsAndKeepsOtherMeals() {
        val logs = listOf(meal(ms(monday, 8)), meal(ms(monday, 12), "No protein reported", "manual"))
        val csv = ReportLogic.csv(emptyList(), emptyList(), logs, emptyList(), monday, monday, zone, ms(monday.plusDays(1), 8))
        assertTrue(csv.lines().any { it.contains("protein_meal") && it.contains("quick") })
        assertTrue(csv.lines().any { it.startsWith("meal,") })
    }
}
