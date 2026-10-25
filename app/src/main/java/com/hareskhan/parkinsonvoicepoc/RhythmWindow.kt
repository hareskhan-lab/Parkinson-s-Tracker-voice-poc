package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import java.time.*
import kotlin.math.*

data class RhythmWindow(val start: Long, val end: Long) {
    init { require(start < end) }
    val duration: Long get() = end - start
    fun contains(at: Long) = at >= start && at < end
    fun fraction(at: Long) = ((at - start).toDouble() / duration).coerceIn(0.0, 1.0)
    fun zoom(factor: Double, bounds: RhythmWindow): RhythmWindow {
        require(factor.isFinite() && factor > 0)
        val span = (duration / factor).toLong().coerceIn(min(15 * 60000L, bounds.duration), bounds.duration)
        val center = start + duration / 2
        val left = (center - span / 2).coerceIn(bounds.start, bounds.end - span)
        return RhythmWindow(left, left + span)
    }
    companion object {
        fun day(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()) = RhythmWindow(
            day.atStartOfDay(zone).toInstant().toEpochMilli(), day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
    }
}
data class DoseWindow(val label: String, val window: RhythmWindow)
object RhythmWindows {
    fun betweenDoses(doses: List<Pair<Long, JSONObject>>): List<DoseWindow> = doses
        .groupBy { it.second.optString("profile_id").ifBlank { it.second.optString("medication_name") } }
        .values.flatMap { group ->
            val sorted = group.distinctBy { it.first }.sortedBy { it.first }
            sorted.zipWithNext().mapIndexed { i, (first, next) ->
                DoseWindow("${first.second.optString("medication_name")} · Dose ${i + 1} → ${i + 2}", RhythmWindow(first.first, next.first))
            }
        }
}
