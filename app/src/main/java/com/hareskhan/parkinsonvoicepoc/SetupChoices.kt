package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalTime

/** Selection-only setup values. No preset selects a patient's strength, amount or times for them. */
object SetupChoices {
    fun medication(previous: JSONObject, item: JSONObject): JSONObject {
        val next = JSONObject(previous.toString())
        if (previous.optString("catalog_id") != item.getString("catalog_id")) {
            for (key in listOf("strength", "strength_components", "dose_amount", "dose", "frequency", "schedule",
                "setup_daily_count", "setup_amount_unit", "setup_time_count", "setup_selected_times", "setup_strength_values", "setup_strength_unit", "setup_custom_strength")) next.remove(key)
        }
        return next.put("catalog_id", item.getString("catalog_id"))
            .put("medication_name", item.getString("medication_name"))
            .put("generic_name", item.getString("generic_name"))
    }
    fun amount(value: String, unit: String): String {
        val number = try { BigDecimal(value) } catch (_: Exception) { throw IllegalArgumentException("Choose an amount greater than zero.") }
        require(number > BigDecimal.ZERO) { "Choose an amount greater than zero." }
        require(unit in listOf("capsule", "tablet", "patch", "mL", "drop", "puff", "mg", "mL/hour", "dose"))
        val plural = if (number.compareTo(BigDecimal.ONE) == 0 || unit in listOf("mL", "mg", "mL/hour")) unit else unit + "s"
        return number.stripTrailingZeros().toPlainString() + " " + plural
    }
    fun suggestedUnit(profile: JSONObject): String {
        val form = profile.optString("generic_name").lowercase()
        return when { form.contains("capsule") -> "capsule"; form.contains("tablet") -> "tablet"
            form.contains("patch") -> "patch"; form.contains("infusion") -> "mL/hour"; else -> "dose" }
    }
    fun firstMissingStep(profile: JSONObject): Int = when {
        profile.optString("medication_name").isBlank() -> 0
        profile.optString("strength").isBlank() -> 1
        profile.optString("dose_amount").isBlank() -> 2
        profile.optString("frequency").isBlank() -> 3
        else -> 5
    }
    fun schedule(times: List<LocalTime>): String {
        require(times.distinct().size == times.size) { "Two planned times are the same. Choose different times or keep no fixed times." }
        return times.sorted().joinToString(", ") { "%02d:%02d".format(it.hour,it.minute) }
    }
}
