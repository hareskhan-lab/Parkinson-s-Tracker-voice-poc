package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import java.time.*

/**
 * Pure, read-only analysis for the Trends screen and the doctor-visit report.
 * Never writes records; every number is derived from what the user logged.
 */
object TrendsLogic {
    /** Metrics shown on the Trends screen. Symptom metrics use the 0–4 check-in scale; OFF and dyskinesia count episodes. */
    enum class Metric(val label: String, val key: String, val episodes: Boolean) {
        TREMOR("Tremor", "tremor", false), STIFFNESS("Stiffness", "stiffness", false), SLOWNESS("Slowness", "slowness", false),
        DYSKINESIA("Dyskinesia", "dyskinesia", true), OFF("OFF episodes", "off", true)
    }
    /** A single symptom observation on the 0–4 scale. */
    data class Point(val at: Long, val key: String, val value: Double, val source: String)

    private val words = linkedMapOf(
        "tremor" to Regex("tremor|shak|trembl", RegexOption.IGNORE_CASE),
        "stiffness" to Regex("stiff|rigid", RegexOption.IGNORE_CASE),
        "slowness" to Regex("slow|bradykines", RegexOption.IGNORE_CASE),
        "dyskinesia" to Regex("dyskines|wriggl|writh|involuntary|fidget", RegexOption.IGNORE_CASE),
        "freezing" to Regex("freez", RegexOption.IGNORE_CASE))

    /** Maps a free-text severity ("moderate", "6/10", "3") to the 0–4 scale; null when it cannot be read. */
    fun severityScore(text: String): Double? {
        val t = text.trim().lowercase(); if (t.isBlank()) return null
        Regex("""(\d+(?:\.\d+)?)\s*(?:/|out of)\s*10""").find(t)?.let { return (it.groupValues[1].toDouble() / 10 * 4).coerceIn(0.0, 4.0) }
        return when {
            "very severe" in t || "extreme" in t || "worst" in t -> 4.0
            "severe" in t || "bad" in t -> 3.0
            "moderate" in t || "medium" in t -> 2.0
            "mild" in t || "slight" in t || "light" in t -> 1.0
            "none" in t || "no " in "$t " -> 0.0
            else -> Regex("""^(\d)$""").find(t)?.groupValues?.get(1)?.toDouble()?.coerceIn(0.0, 4.0)
        }
    }

    /** All symptom observations: tap/voice check-ins (exact 0–4) plus free-text symptom entries (best-effort). */
    fun points(checkIns: List<JSONObject>, entries: List<JSONObject>): List<Point> {
        val out = mutableListOf<Point>()
        for (c in checkIns) {
            val at = c.optLong("at_ms"); val sev = c.optJSONObject("severity") ?: JSONObject(); val src = c.optString("source", "tap")
            for (k in sev.keys()) out.add(Point(at, k, sev.getInt(k).toDouble(), src))
        }
        for (e in entries.filter { it.optString("kind") == "symptom" }) {
            val at = DailyLogic.actualTime(e) ?: e.optLong("confirmed_at").takeIf { it > 0 } ?: continue
            val score = severityScore(e.optString("severity")) ?: continue
            for ((k, r) in words) if (r.containsMatchIn(e.optString("symptoms"))) out.add(Point(at, k, score, "entry"))
        }
        return out.sortedBy { it.at }
    }

    fun doseTimes(entries: List<JSONObject>, now: Long = System.currentTimeMillis(), levodopaOnly: Boolean = false, profiles: List<JSONObject> = emptyList()): List<Long> {
        val levodopaIds = profiles.filter { MotorLogic.isCrexont(it.optString("medication_name")) || MotorLogic.rolling(it) > 0 || it.optString("generic_name").contains("levodopa", true) }.map { it.optString("id") }.toSet()
        return entries.filter { it.optString("kind") == "medication" }
            .filter { !levodopaOnly || it.optString("profile_id") in levodopaIds || MotorLogic.isCrexont(it.optString("medication_name")) || it.optString("medication_name").contains("levodopa", true) }
            .mapNotNull { DailyLogic.actualTime(it)?.takeIf { t -> t <= now } }.sorted()
    }

    /** OFF episodes: an OFF check-in not preceded by another OFF within the last 90 minutes. */
    fun episodeStarts(checkIns: List<JSONObject>, state: String): List<Long> {
        val sorted = checkIns.sortedBy { it.optLong("at_ms") }; val out = mutableListOf<Long>(); var prev: JSONObject? = null
        for (c in sorted) {
            val continuing = prev != null && prev.optString("state") == state && c.optLong("at_ms") - prev.optLong("at_ms") <= 90 * 60_000L
            if (c.optString("state") == state && !continuing) out.add(c.optLong("at_ms"))
            prev = c
        }
        return out
    }

    fun dayOf(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    fun hourOf(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone).hour

    /** Per-day values for a metric over [from]..[to] inclusive. Null = no observation that day. */
    fun daily(metric: Metric, from: LocalDate, to: LocalDate, checkIns: List<JSONObject>, entries: List<JSONObject>, zone: ZoneId = ZoneId.systemDefault()): List<Double?> {
        val days = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.toList()
        if (metric.episodes) {
            val starts = episodeStarts(checkIns, if (metric == Metric.OFF) MotorLogic.OFF else MotorLogic.DYSK).groupingBy { dayOf(it, zone) }.eachCount()
            val checked = checkIns.map { dayOf(it.optLong("at_ms"), zone) }.toSet()
            return days.map { d -> starts[d]?.toDouble() ?: if (d in checked) 0.0 else null }
        }
        val byDay = points(checkIns, entries).filter { it.key == metric.key }.groupBy { dayOf(it.at, zone) }
        return days.map { d -> byDay[d]?.map { it.value }?.average() }
    }

    /** 24 hourly values for [from]..[to]: average severity, or episode count, by hour of day. */
    fun hourly(metric: Metric, from: LocalDate, to: LocalDate, checkIns: List<JSONObject>, entries: List<JSONObject>, zone: ZoneId = ZoneId.systemDefault()): List<Double?> {
        fun inRange(ms: Long) = dayOf(ms, zone).let { !it.isBefore(from) && !it.isAfter(to) }
        if (metric.episodes) {
            val c = episodeStarts(checkIns, if (metric == Metric.OFF) MotorLogic.OFF else MotorLogic.DYSK).filter(::inRange).groupingBy { hourOf(it, zone) }.eachCount()
            val any = checkIns.any { inRange(it.optLong("at_ms")) }
            return (0..23).map { h -> c[h]?.toDouble() ?: if (any) 0.0 else null }
        }
        val by = points(checkIns, entries).filter { it.key == metric.key && inRange(it.at) }.groupBy { hourOf(it.at, zone) }
        return (0..23).map { h -> by[h]?.map { it.value }?.average() }
    }

    /** Number of doses taken in each hour of day over the range (for dose markers under the hour chart). */
    fun doseHours(doses: List<Long>, from: LocalDate, to: LocalDate, zone: ZoneId = ZoneId.systemDefault()): IntArray {
        val out = IntArray(24)
        for (d in doses) { val day = dayOf(d, zone); if (!day.isBefore(from) && !day.isAfter(to)) out[hourOf(d, zone)]++ }
        return out
    }

    /** Average of non-null values; for episode metrics, average per day that had check-ins. */
    fun mean(values: List<Double?>): Double? = values.filterNotNull().takeIf { it.isNotEmpty() }?.average()

    data class WeekCompare(val thisWeek: Double?, val lastWeek: Double?) {
        val delta get() = if (thisWeek != null && lastWeek != null) thisWeek - lastWeek else null
        /** Lower is better for every tracked metric. */
        fun describe(metric: Metric): String {
            val d = delta ?: return if (thisWeek == null) "No data this week yet" else "No data from the week before to compare"
            val unit = if (metric.episodes) " per day" else ""
            return when {
                kotlin.math.abs(d) < 0.15 -> "About the same as last week"
                d < 0 -> "Better than last week · ${fmt(-d)}$unit lower"
                else -> "Worse than last week · ${fmt(d)}$unit higher"
            }
        }
    }
    fun compare(metric: Metric, weekStart: LocalDate, checkIns: List<JSONObject>, entries: List<JSONObject>, zone: ZoneId = ZoneId.systemDefault()) = WeekCompare(
        mean(daily(metric, weekStart, weekStart.plusDays(6), checkIns, entries, zone)),
        mean(daily(metric, weekStart.minusDays(7), weekStart.minusDays(1), checkIns, entries, zone)))

    /** Minutes spent in each state over [start, end); each check-in lasts until the next, capped at MotorLogic.MAX_SPAN_MS. */
    fun stateMinutes(checkIns: List<JSONObject>, start: Long, end: Long): Map<String, Long> {
        val sorted = checkIns.sortedBy { it.optLong("at_ms") }; val out = linkedMapOf<String, Long>()
        for ((i, e) in sorted.withIndex()) {
            val s = e.optLong("at_ms"); val next = sorted.getOrNull(i + 1)?.optLong("at_ms") ?: Long.MAX_VALUE
            val stop = minOf(next, s + MotorLogic.MAX_SPAN_MS, end); val from = maxOf(s, start)
            if (stop > from) out[e.optString("state")] = (out[e.optString("state")] ?: 0L) + (stop - from) / 60_000L
        }
        return out
    }

    fun fmt(v: Double) = if (kotlin.math.abs(v - Math.round(v)) < 0.05) Math.round(v).toString() else String.format(java.util.Locale.US, "%.1f", v)
    /** "3 h 50 m" style durations (never clock-like "3:50"). */
    fun hm(minutes: Long) = if (minutes < 60) "$minutes m" else "%d h %02d m".format(minutes / 60, minutes % 60)
    /** Monday-start week containing [day]. */
    fun weekStart(day: LocalDate): LocalDate = day.minusDays(((day.dayOfWeek.value + 6) % 7).toLong())
}
