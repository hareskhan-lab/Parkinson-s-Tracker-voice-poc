package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject

/** Protein-meal markers, built on the existing meal record (daily log kind=meal). Pure and read-only. */
object ProteinLogic {
    const val QUICK_LABEL = "Protein meal"
    const val CONTAINS = "Contains protein"
    const val UNDO_WINDOW_MS = 10 * 60_000L
    const val NEAR_DOSE_MS = 60 * 60_000L

    /** A meal counts as protein when the user marked it (Contains protein, or grams > 0). Never inferred from the meal name. */
    fun isProtein(meal: JSONObject) = meal.optString("kind") == "meal" &&
        (meal.optString("protein") == CONTAINS || (meal.has("protein_g") && meal.optInt("protein_g") > 0))
    fun times(dailyLogs: List<JSONObject>): List<Long> = dailyLogs.filter(::isProtein).map { it.optLong("start_ms") }.filter { it > 0 }.sorted()
    fun timesIn(dailyLogs: List<JSONObject>, from: java.time.LocalDate, to: java.time.LocalDate, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()) =
        times(dailyLogs).filter { TrendsLogic.dayOf(it, zone).let { d -> !d.isBefore(from) && !d.isAfter(to) } }

    /** Protein meals within [windowMs] before or after any dose in [doses]. */
    fun nearDose(proteinTimes: List<Long>, doses: List<Long>, windowMs: Long = NEAR_DOSE_MS): Int =
        proteinTimes.count { p -> doses.any { kotlin.math.abs(it - p) <= windowMs } }

    /** A quick-tap protein marker from the last 10 minutes, shown on Home as the undo state of the toggle. */
    fun recentQuick(dailyLogs: List<JSONObject>, now: Long = System.currentTimeMillis()): JSONObject? =
        dailyLogs.filter { isProtein(it) && it.optString("source") == "quick" && it.optLong("start_ms") in (now - UNDO_WINDOW_MS)..(now + 60_000L) }
            .maxByOrNull { it.optLong("start_ms") }

    /** Protein meals by hour of day (0..23) for the days in range, for the Trends time-of-day chart. */
    fun hours(proteinTimes: List<Long>, from: java.time.LocalDate, to: java.time.LocalDate, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): IntArray {
        val out = IntArray(24)
        for (t in proteinTimes) { val d = TrendsLogic.dayOf(t, zone); if (!d.isBefore(from) && !d.isAfter(to)) out[TrendsLogic.hourOf(t, zone)]++ }
        return out
    }
}
