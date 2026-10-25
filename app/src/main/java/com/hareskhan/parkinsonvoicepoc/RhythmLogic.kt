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
            "Choose a whole-number feeling from −100 to +100."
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
    fun signed(score: Int) = if (score > 0) "+$score" else score.toString()
}
