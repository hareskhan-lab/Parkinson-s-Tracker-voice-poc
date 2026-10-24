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
                "dose_reminders", "meal_reminders", "meal_before_minutes", "meal_after_minutes", "dosage_form", "strength_source_url", "setup_daily_count", "setup_amount_unit", "setup_time_count", "setup_selected_times", "setup_strength_values", "setup_strength_unit", "setup_custom_strength")) next.remove(key)
        }
        return next.put("catalog_id", item.getString("catalog_id"))
            .put("medication_name", item.getString("medication_name"))
            .put("generic_name", item.getString("generic_name"))
    }
    fun strength(previous: JSONObject, option: JSONObject): JSONObject {
        val allowed=MedicationStrengths.choices(previous.optString("catalog_id")).any {
            it.getString("strength")==option.optString("strength") && it.getString("dosage_form")==option.optString("dosage_form")
        }
        require(allowed) { "Choose the strength listed for this medication and form." }
        val next=JSONObject(previous.toString())
        if(next.optString("dosage_form")!=option.getString("dosage_form"))next.remove("dose_amount")
        for(key in listOf("setup_strength_values","setup_strength_unit","setup_custom_strength","strength_components"))next.remove(key)
        return next.put("strength",option.getString("strength")).put("dosage_form",option.getString("dosage_form"))
            .put("setup_amount_unit",option.getString("amount_unit")).put("strength_source_url",option.getString("source_url"))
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
