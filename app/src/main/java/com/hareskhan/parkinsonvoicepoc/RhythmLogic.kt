package com.hareskhan.parkinsonvoicepoc

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** Self-reported wellbeing, never an estimate of drug concentration or dose advice. */
object RhythmLogic {
    fun validate(entry: JSONObject, now: Long = System.currentTimeMillis()): JSONObject {
        val score = entry.getDouble("score")
        require(score.isFinite() && score in -100.0..100.0 && score == score.toInt().toDouble()) {
            "Choose a valid feeling score."
        }
        val time = entry.getLong("at_ms")
        require(time > 0 && time <= now) { "Choose a recorded time that is not in the future." }
        return JSONObject(entry.toString()).put("score", score.toInt()).apply {
            if (optString("id").isBlank()) put("id", UUID.randomUUID().toString())
            put("updated_at", now)
        }
    }
    fun rows(data: JSONObject): List<JSONObject> {
        val array = data.optJSONArray("rhythm_entries") ?: JSONArray()
        return (0 until array.length()).map { JSONObject(array.getJSONObject(it).toString()) }
            .sortedBy { it.getLong("at_ms") }
    }
    fun save(data: JSONObject, entry: JSONObject, now: Long = System.currentTimeMillis()): JSONObject {
        val checked = validate(entry, now)
        return JSONObject(data.toString()).put("rhythm_entries",
            JSONArray(rows(data).filter { it.getString("id") != checked.getString("id") } + checked))
    }
    fun remove(data: JSONObject, id: String): JSONObject = JSONObject(data.toString())
        .put("rhythm_entries", JSONArray(rows(data).filter { it.getString("id") != id }))

    fun onDay(ms: Long, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()) =
        Instant.ofEpochMilli(ms).atZone(zone).toLocalDate() == day

    // A lap follows elapsed time between local midnights, including 23/25-hour DST days.
    fun fraction(ms: Long, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Double {
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return ((ms - start).toDouble() / (end - start)).coerceIn(0.0, 1.0)
    }
    fun scoreAt(y: Float, neutralY: Float, height: Float): Int =
        kotlin.math.round((neutralY - y) * 100 / height).toInt().coerceIn(-100, 100)
    // Retain the original stored scale so upgrades preserve every existing report.
    fun displayScore(score: Int): String {
        val value = score / 10.0
        val number = if (score % 10 == 0) (score / 10).toString() else String.format(java.util.Locale.US, "%.1f", value)
        return if (score > 0) "+$number" else number
    }
    fun quantize(score: Int) = (kotlin.math.round(score / 10.0).toInt() * 10).coerceIn(-100, 100)
    fun signed(score: Int) = if (score > 0) "+$score" else score.toString()
}

/** Display connections only; these never create observations or close the daily loop. */
object RhythmConnections {
    const val MAX_REPORTED_INTERVAL_MS = 90 * 60 * 1000L
    const val LEGEND = "Solid colored links join reports up to 90 minutes apart. Gray dotted links: no check-ins between reports; the path is not a recorded feeling. Pill checkpoints show actual logged doses."
    data class Segment(val start: Long, val end: Long, val startScore: Int, val endScore: Int) {
        val duration get() = end - start
        val isGap get() = duration > MAX_REPORTED_INTERVAL_MS
        fun time(fraction: Double) = start + (duration * fraction).toLong()
        fun score(fraction: Double) = startScore * (1 - fraction) + endScore * fraction
    }
    fun segments(entries: List<JSONObject>, window: RhythmWindow): List<Segment> = entries
        .filter { window.contains(it.getLong("at_ms")) }.sortedBy { it.getLong("at_ms") }
        .zipWithNext().mapNotNull { (a, b) ->
            val start = a.getLong("at_ms"); val end = b.getLong("at_ms")
            if (end <= start) null else Segment(start, end, a.getInt("score"), b.getInt("score"))
        }
}

