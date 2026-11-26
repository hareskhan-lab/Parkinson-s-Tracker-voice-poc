package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter

/** Pure summary for the doctor-visit report. Read-only; derived only from logged records. */
object ReportLogic {
    const val LATE_GRACE_MIN = 30
    data class Adherence(val name: String, val method: String, val onTime: Int, val late: Int, val missed: Int, val extra: Int) {
        val total get() = onTime + late + missed
    }
    data class Note(val at: Long, val text: String, val source: String)
    data class Report(
        val name: String, val from: LocalDate, val to: LocalDate, val generatedAt: Long, val sample: Boolean,
        val medications: List<JSONObject>, val adherence: List<Adherence>,
        val stateMinutes: Map<String, Long>, val offEpisodes: Int, val checkIns: Int, val checkInDays: Int,
        val wearingOff: List<Long>, val doseIntervals: Int, val offBeforeNext: Int,
        val symptomAverages: Map<String, Double?>, val weekly: List<Pair<LocalDate, Map<TrendsLogic.Metric, Double?>>>,
        val notes: List<Note>, val questions: List<String>, val suggestions: List<String>,
        val proteinMeals: Int = 0, val proteinNearDose: Int = 0, val levodopaDoses: Int = 0)

    fun rangeFor(days: Int, today: LocalDate = LocalDate.now()) = today.minusDays(days - 1L) to today

    /** Scheduled meds: each past slot is on time (≤30 min after), late, or missed. Rolling meds (Crexont ~5 h): each gap vs the interval. */
    fun adherence(p: JSONObject, entries: List<JSONObject>, from: LocalDate, to: LocalDate, zone: ZoneId, now: Long): Adherence {
        val name = p.optString("medication_name"); val rolling = MotorLogic.rolling(p)
        val doses = entries.filter { it.optString("kind") == "medication" && it.optString("profile_id") == p.optString("id") }
            .mapNotNull { DailyLogic.actualTime(it, zone)?.takeIf { t -> t <= now && TrendsLogic.dayOf(t, zone).let { d -> !d.isBefore(from) && !d.isAfter(to) } } }.sorted()
        if (rolling > 0) {
            var onTime = 0; var late = 0; var missed = 0
            for ((a, b) in doses.zipWithNext()) {
                if (TrendsLogic.dayOf(a, zone) != TrendsLogic.dayOf(b, zone)) continue
                val gap = (b - a) / 60_000L
                when { gap > rolling * 1.75 -> missed++; gap > rolling + LATE_GRACE_MIN -> late++; else -> onTime++ }
            }
            return Adherence(name, "Every ~${TrendsLogic.fmt(rolling / 60.0)} h after the last dose · ${doses.size} doses logged", onTime, late, missed, 0)
        }
        val slots = try { EffectiveSchedule.slots(p, entries, from, to, zone, now).filter { it.original <= now } } catch (_: Exception) { emptyList() }
        if (slots.isEmpty()) return Adherence(name, "No planned times · ${doses.size} doses logged", 0, 0, 0, doses.size)
        var onTime = 0; var late = 0; var missed = 0
        for (s in slots) {
            val t = s.actual?.let { DailyLogic.actualTime(it, zone) }
            when { t == null -> if (now - s.at > LATE_GRACE_MIN * 60_000L) missed++; t - s.at > LATE_GRACE_MIN * 60_000L -> late++; else -> onTime++ }
        }
        val linked = slots.count { it.actual != null }
        return Adherence(name, "Planned ${p.optString("schedule")}", onTime, late, missed, (doses.size - linked).coerceAtLeast(0))
    }

    private val question = Regex("""\?|\bask (the |my )?(doctor|neuro)|\bquestion\b|\bshould i\b|\bwhy (do|does|am|is)\b|\bdiscuss\b""", RegexOption.IGNORE_CASE)

    fun build(name: String, medications: List<JSONObject>, entries: List<JSONObject>, checkIns: List<JSONObject>, from: LocalDate, to: LocalDate,
              zone: ZoneId = ZoneId.systemDefault(), now: Long = System.currentTimeMillis(), dailyLogs: List<JSONObject> = emptyList()): Report {
        val start = from.atStartOfDay(zone).toInstant().toEpochMilli(); val end = minOf(to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), now)
        val checks = checkIns.filter { it.optLong("at_ms") in start until end }
        val inRangeEntries = entries.filter { e -> (DailyLogic.actualTime(e, zone) ?: e.optLong("confirmed_at")).let { it in start until end } }
        val levodopa = TrendsLogic.doseTimes(entries, now, true, medications).filter { it in start until end }
        val wearing = MotorLogic.wearingOffMinutes(levodopa, checkIns)
        val intervals = levodopa.zipWithNext().filter { (a, b) -> TrendsLogic.dayOf(a, zone) == TrendsLogic.dayOf(b, zone) }
        val offBefore = intervals.count { (a, b) -> checkIns.any { it.optString("state") == MotorLogic.OFF && it.optLong("at_ms") in (a + 60 * 60_000L) until b } }
        val protein = ProteinLogic.times(dailyLogs).filter { it in start until end }
        val points = TrendsLogic.points(checks, inRangeEntries)
        val averages = linkedMapOf<String, Double?>()
        for (k in listOf("tremor", "stiffness", "slowness", "dyskinesia", "freezing", "speech")) averages[k] = points.filter { it.key == k }.map { it.value }.takeIf { it.isNotEmpty() }?.average()
        val weeks = generateSequence(TrendsLogic.weekStart(from)) { it.plusWeeks(1) }.takeWhile { !it.isAfter(to) }.map { w ->
            val a = maxOf(w, from); val b = minOf(w.plusDays(6), to)
            w to TrendsLogic.Metric.values().associateWith { m -> TrendsLogic.mean(TrendsLogic.daily(m, a, b, checks, inRangeEntries, zone)) }
        }.toList()
        val notes = mutableListOf<Note>()
        for (c in checks) c.optString("note").takeIf { it.isNotBlank() }?.let { notes.add(Note(c.optLong("at_ms"), MotorLogic.summary(c) + " — “" + it + "”", c.optString("source", "tap"))) }
        for (e in inRangeEntries) {
            val at = DailyLogic.actualTime(e, zone) ?: e.optLong("confirmed_at")
            val text = listOf(if (e.optString("kind") == "symptom") e.optString("symptoms") else "", e.optString("notes")).filter { it.isNotBlank() }.joinToString(" — ")
            if (text.isNotBlank() && (e.optString("kind") == "symptom" || e.optString("notes").isNotBlank())) notes.add(Note(at, (if (e.optString("kind") == "medication") e.optString("medication_name") + ": " else "") + text, e.optString("source", "entry")))
        }
        notes.sortByDescending { it.at }
        val questions = notes.filter { question.containsMatchIn(it.text) }.map { it.text.substringAfter("“").substringBeforeLast("”") }.distinct().take(8)
        val suggestions = mutableListOf<String>()
        if (notes.isNotEmpty()) {
            val avgWear = wearing.takeIf { it.isNotEmpty() }?.average()
            val crexont = medications.firstOrNull { MotorLogic.rolling(it) > 0 }
            if (avgWear != null && crexont != null && avgWear < MotorLogic.rolling(crexont) - 30) suggestions.add("OFF was reported on average ${TrendsLogic.hm(avgWear.toLong())} after a dose, before the ${TrendsLogic.fmt(MotorLogic.rolling(crexont) / 60.0)} h interval. Is the dose timing right?")
            if (intervals.isNotEmpty() && offBefore * 2 >= intervals.size) suggestions.add("OFF came before the next dose in $offBefore of ${intervals.size} dose intervals.")
            val dysk = TrendsLogic.episodeStarts(checks, MotorLogic.DYSK).size
            if (dysk >= 3) suggestions.add("Dyskinesia was logged $dysk times in this period.")
            val missed = medications.map { adherence(it, entries, from, to, zone, now) }.sumOf { it.missed }
            if (missed > 0) suggestions.add("$missed doses look missed or had long gaps. How should a missed dose be handled?")
        }
        return Report(name.ifBlank { "Not set" }, from, to, now, isSample(medications, entries, checkIns, dailyLogs), medications,
            medications.map { adherence(it, entries, from, to, zone, now) }, stateMinutes(checks, start, end), TrendsLogic.episodeStarts(checks, MotorLogic.OFF).size,
            checks.size, checks.map { TrendsLogic.dayOf(it.optLong("at_ms"), zone) }.toSet().size, wearing, intervals.size, offBefore,
            averages, weeks, notes.take(15), questions, suggestions.take(4),
            protein.size, ProteinLogic.nearDose(protein, levodopa), levodopa.size)
    }
    private fun stateMinutes(checks: List<JSONObject>, start: Long, end: Long) = TrendsLogic.stateMinutes(checks, start, end)
    /** Demo records are tagged source=sample; reports built from them are watermarked SAMPLE. */
    fun isSample(vararg rows: List<JSONObject>) = rows.any { list -> list.any { it.optString("source") == "sample" } }

    fun medLine(p: JSONObject): String {
        val rolling = MotorLogic.rolling(p)
        val timing = listOfNotNull(p.optString("frequency").takeIf { it.isNotBlank() }, p.optString("schedule").takeIf { it.isNotBlank() }?.let { "planned $it" },
            if (rolling > 0) "rolling reminder every ~${TrendsLogic.fmt(rolling / 60.0)} h after the actual dose" else null)
        return listOf(p.optString("strength"), p.optString("dose_amount")).filter { it.isNotBlank() }.joinToString(" · ") + if (timing.isEmpty()) "" else " — " + timing.joinToString("; ")
    }

    // ---------- CSV ----------
    val csvHeader = listOf("record_type", "local_time", "epoch_ms", "medication", "strength", "amount", "planned_for", "state",
        "tremor", "stiffness", "slowness", "freezing", "speech", "symptoms_text", "severity_text", "feeling_score", "note", "source", "record_id")
    fun csvCell(v: String): String {
        val safe = if (v.isNotEmpty() && v[0] in "=+-@\t\r" && v.toDoubleOrNull() == null) "'$v" else v // Keep spreadsheet apps from treating text as formulas.
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
    fun csv(entries: List<JSONObject>, checkIns: List<JSONObject>, dailyLogs: List<JSONObject>, feelings: List<JSONObject>, from: LocalDate, to: LocalDate,
            zone: ZoneId = ZoneId.systemDefault(), now: Long = System.currentTimeMillis()): String {
        val start = from.atStartOfDay(zone).toInstant().toEpochMilli(); val end = minOf(to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), now + 60_000L)
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(fmt)
        val rows = mutableListOf<Pair<Long, List<String>>>()
        fun add(type: String, at: Long, values: Map<String, String>) { rows.add(at to csvHeader.map { h -> when (h) { "record_type" -> type; "local_time" -> local(at); "epoch_ms" -> at.toString(); else -> values[h].orEmpty() } }) }
        for (e in entries) {
            val at = DailyLogic.actualTime(e, zone) ?: e.optLong("confirmed_at").takeIf { it > 0 } ?: continue
            if (at !in start until end) continue
            if (e.optString("kind") == "medication") add("dose", at, mapOf("medication" to e.optString("medication_name"), "strength" to e.optString("strength"), "amount" to e.optString("dose_amount").ifBlank { e.optString("dose") },
                "planned_for" to e.optString("scheduled_for"), "note" to e.optString("notes"), "source" to e.optString("source"), "record_id" to e.optString("id")))
            else add("symptom_entry", at, mapOf("symptoms_text" to e.optString("symptoms"), "severity_text" to e.optString("severity"), "note" to e.optString("notes"), "source" to e.optString("source", "entry"), "record_id" to e.optString("id")))
        }
        for (c in checkIns) {
            val at = c.optLong("at_ms"); if (at !in start until end) continue
            val sev = c.optJSONObject("severity") ?: JSONObject()
            add("check_in", at, mapOf("state" to (MotorLogic.states[c.optString("state")] ?: c.optString("state")), "note" to c.optString("note"), "source" to c.optString("source"), "record_id" to c.optString("id")) +
                listOf("tremor", "stiffness", "slowness", "freezing", "speech").filter { sev.has(it) }.associateWith { sev.getInt(it).toString() })
        }
        for (f in feelings) { val at = f.optLong("at_ms"); if (at in start until end) add("feeling", at, mapOf("feeling_score" to RhythmLogic.displayScore(f.optInt("score")), "note" to f.optString("note"), "record_id" to f.optString("id"))) }
        for (d in dailyLogs) {
            val at = d.optLong("start_ms"); if (at !in start until end) continue
            val extra = listOfNotNull(d.optString("label").takeIf { it.isNotBlank() }, if (d.has("end_ms")) "until " + local(d.getLong("end_ms")) else null, if (d.has("protein_g")) "${d.getInt("protein_g")} g protein" else d.optString("protein").takeIf { it.isNotBlank() })
            val kind = if (ProteinLogic.isProtein(d)) "protein_meal" else d.optString("kind")
            add(kind, at, mapOf("note" to (extra + d.optString("notes")).filter { it.isNotBlank() }.joinToString(" · "), "source" to d.optString("source"), "record_id" to d.optString("id")))
        }
        val sb = StringBuilder("\uFEFF").append(csvHeader.joinToString(",")).append("\r\n")
        for ((_, r) in rows.sortedBy { it.first }) sb.append(r.joinToString(",") { csvCell(it) }).append("\r\n")
        return sb.toString()
    }
}
