package com.hareskhan.parkinsonvoicepoc

import org.json.JSONArray
import org.json.JSONObject
import java.time.*
import java.util.UUID

/**
 * Pure logic for motor-state check-ins (Hauser-style ON / OFF diary), rolling dose timing,
 * smart snooze and wearing-off statistics. No Android dependencies, fully unit-testable.
 */
object MotorLogic {
    const val ON = "on"; const val OFF = "off"; const val DYSK = "on_dyskinesia"; const val ASLEEP = "asleep"
    val states = linkedMapOf(ON to "ON", OFF to "OFF", DYSK to "ON with dyskinesia", ASLEEP to "Asleep")
    val symptoms = linkedMapOf("tremor" to "Tremor", "speech" to "Speech", "stiffness" to "Stiffness", "slowness" to "Slowness", "freezing" to "Freezing")
    val severityLabels = listOf("None", "Mild", "Moderate", "Severe", "Very severe")
    const val KEY = "motor_checkins"
    const val DEFAULT_ROLLING_MINUTES = 300
    const val DOSE_UNDO_WINDOW_MS = 10 * 60_000L
    /** An observed state is assumed to persist at most this long without a newer check-in. */
    const val MAX_SPAN_MS = 3 * 3600_000L
    val POST_DOSE_MINUTES = listOf(180, 240)

    fun validate(entry: JSONObject, now: Long = System.currentTimeMillis()): JSONObject {
        val state = entry.optString("state")
        require(state in states) { "Choose ON, OFF, ON with dyskinesia or Asleep." }
        val at = entry.optLong("at_ms", now)
        require(at in (now - 7L * 86_400_000L)..(now + 60_000L)) { "Check-in time must be within the last week." }
        val out = JSONObject().put("id", entry.optString("id").ifBlank { UUID.randomUUID().toString() })
            .put("state", state).put("at_ms", at).put("source", entry.optString("source", "tap").ifBlank { "tap" })
        val sev = JSONObject(); val given = entry.optJSONObject("severity") ?: JSONObject()
        for (k in symptoms.keys) if (given.has(k) && !given.isNull(k)) {
            val v = given.getInt(k); require(v in 0..4) { "Severity must be 0–4." }; sev.put(k, v)
        }
        out.put("severity", sev)
        entry.optString("note").trim().take(500).takeIf { it.isNotBlank() }?.let { out.put("note", it) }
        return out
    }
    fun rows(data: JSONObject): List<JSONObject> {
        val a = data.optJSONArray(KEY) ?: JSONArray()
        return (0 until a.length()).map { JSONObject(a.getJSONObject(it).toString()) }.sortedBy { it.optLong("at_ms") }
    }
    fun save(data: JSONObject, entry: JSONObject, now: Long = System.currentTimeMillis()): JSONObject {
        val e = validate(entry, now)
        val next = JSONObject(data.toString())
        next.put(KEY, JSONArray(rows(data).filter { it.optString("id") != e.getString("id") } + e))
        return next
    }
    fun remove(data: JSONObject, id: String): JSONObject = JSONObject(data.toString()).put(KEY, JSONArray(rows(data).filter { it.optString("id") != id }))

    fun summary(e: JSONObject): String {
        val sev = e.optJSONObject("severity") ?: JSONObject()
        val parts = symptoms.filterKeys { sev.has(it) && sev.getInt(it) > 0 }.map { (k, label) -> "$label ${severityLabels[sev.getInt(k)].lowercase()}" }
        return (states[e.optString("state")] ?: "?") + if (parts.isEmpty()) "" else " · " + parts.joinToString(", ")
    }

    // ---------- Wearing-off statistics ----------
    /** Minutes spent OFF on [day]; each state lasts until the next check-in, capped at [MAX_SPAN_MS] and [now]. */
    fun offMinutes(checkIns: List<JSONObject>, day: LocalDate, zone: ZoneId = ZoneId.systemDefault(), now: Long = System.currentTimeMillis()): Long {
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli(); val end = minOf(day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), now)
        val sorted = checkIns.sortedBy { it.optLong("at_ms") }
        var total = 0L
        for ((i, e) in sorted.withIndex()) {
            if (e.optString("state") != OFF) continue
            val s = e.optLong("at_ms"); val nextAt = sorted.getOrNull(i + 1)?.optLong("at_ms") ?: Long.MAX_VALUE
            val stop = minOf(nextAt, s + MAX_SPAN_MS, end); val from = maxOf(s, start)
            if (stop > from) total += stop - from
        }
        return total / 60_000L
    }
    /** For each dose, minutes until the first OFF check-in before the next dose (only if an ON check-in came first or OFF ≥ 60 min post-dose). */
    fun wearingOffMinutes(doseTimes: List<Long>, checkIns: List<JSONObject>): List<Long> {
        val doses = doseTimes.sorted(); val sorted = checkIns.sortedBy { it.optLong("at_ms") }
        return doses.mapIndexedNotNull { i, d ->
            val limit = doses.getOrNull(i + 1) ?: (d + 8 * 3600_000L)
            sorted.firstOrNull { it.optString("state") == OFF && it.optLong("at_ms") >= d + 60 * 60_000L && it.optLong("at_ms") < limit }
                ?.let { (it.optLong("at_ms") - d) / 60_000L }
        }
    }
    fun averageWearingOff(doseTimes: List<Long>, checkIns: List<JSONObject>): Long? =
        wearingOffMinutes(doseTimes, checkIns).takeIf { it.isNotEmpty() }?.average()?.toLong()

    // ---------- Rolling reminders and countdown ----------
    fun isAmantadine(name: String) = Regex("amantadine|gocovri|osmolex|symmetrel", RegexOption.IGNORE_CASE).containsMatchIn(name)
    fun isCrexont(name: String) = name.contains("crexont", true)
    fun defaultRolling(name: String) = if (isCrexont(name)) DEFAULT_ROLLING_MINUTES else 0
    /** Rolling interval for a profile; Crexont defaults to ~5 h until the user changes it. */
    fun rolling(p: JSONObject) = if (p.has("rolling_minutes")) p.optInt("rolling_minutes") else defaultRolling(p.optString("medication_name"))
    /** Amantadine late in the day can cause insomnia; warn at or after 4 PM (not medical advice). */
    fun amantadineWarning(name: String, at: LocalTime): String? =
        if (isAmantadine(name) && !at.isBefore(LocalTime.of(16, 0))) "Taking amantadine late in the day can make it hard to sleep. Check with your neurologist about late doses." else null
    /** Next rolling dose: anchored to the last actual dose; null if no dose yet or it would fall after the last waking hour. */
    fun nextRolling(lastActual: Long?, intervalMinutes: Int, lastHour: Int = 22, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (lastActual == null || intervalMinutes <= 0) return null
        val due = lastActual + intervalMinutes * 60_000L
        val local = Instant.ofEpochMilli(due).atZone(zone)
        val sameWakingDay = local.toLocalDate() == Instant.ofEpochMilli(lastActual).atZone(zone).toLocalDate() && local.hour < lastHour
        return if (sameWakingDay) due else null
    }
    /** "in 2:14" before due, "0:23 late" after. */
    fun countdown(now: Long, due: Long): String {
        val m = Math.abs(due - now) / 60_000L; val t = "%d:%02d".format(m / 60, m % 60)
        return if (now <= due) "in $t" else "$t late"
    }
    fun isLate(now: Long, due: Long, graceMinutes: Int = 15) = now > due + graceMinutes * 60_000L
    /** Most recent medication dose logged within the last 10 minutes, eligible for one-tap Undo on Home. */
    fun recentUndoableDose(entries: List<JSONObject>, now: Long = System.currentTimeMillis()): JSONObject? =
        entries.asSequence()
            .filter { it.optString("kind") == "medication" }
            .mapNotNull { e -> DailyLogic.actualTime(e)?.takeIf { it in (now - DOSE_UNDO_WINDOW_MS)..(now + 60_000L) }?.let { it to e } }
            .maxByOrNull { it.first }?.second
    /** Snooze choices that never push past (next dose − 60 min); always offers at least 5 minutes. */
    fun smartSnooze(now: Long, nextDoseAt: Long?): List<Int> {
        val base = listOf(10, 20, 30, 60)
        if (nextDoseAt == null) return base
        val room = ((nextDoseAt - 60 * 60_000L - now) / 60_000L).toInt()
        val fit = base.filter { it <= room }
        return if (fit.isEmpty()) listOf(5) else fit
    }
}
