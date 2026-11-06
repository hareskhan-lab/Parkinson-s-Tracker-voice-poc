package com.hareskhan.parkinsonvoicepoc

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

object MedicationLogic {
    val profileFields = linkedMapOf("medication_name" to "Medication name", "strength" to "Strength per capsule / tablet",
        "dose_amount" to "Amount per dose", "frequency" to "How often", "schedule" to "Planned times (24-hour, comma separated)", "notes" to "Notes")
    fun profile(args: JSONObject, previous: JSONObject? = null): JSONObject {
        val next = previous?.let { JSONObject(it.toString()) } ?: JSONObject().put("id", UUID.randomUUID().toString())
            .put("kind", "medication_setup").put("created_at", System.currentTimeMillis())
        val identityChanged=previous!=null && ((args.optString("catalog_id").isNotBlank() && args.optString("catalog_id")!=previous.optString("catalog_id")) ||
            (args.has("medication_name") && !args.optString("medication_name").equals(previous.optString("medication_name"),true)))
        if(identityChanged)for(key in listOf("dose_reminders","meal_reminders","meal_before_minutes","meal_after_minutes","shift_late_doses","rolling_minutes"))next.remove(key)
        val catalogId = args.optString("catalog_id")
        if (catalogId.isNotBlank()) {
            val item = MedicationCatalog.get(catalogId) ?: throw IllegalArgumentException("Choose a medication from the catalog or use a custom name.")
            val changed = next.optString("catalog_id") != catalogId
            next.put("catalog_id", catalogId).put("generic_name", item.getString("generic_name"))
            if (changed || next.optString("medication_name").isBlank()) next.put("medication_name", item.getString("medication_name"))
        }
        for (field in profileFields.keys) if (args.has(field) && !args.isNull(field)) {
            require(args.get(field) is String) { "$field must be text." }
            next.put(field, args.getString(field).trim().take(2000))
        }
        val schedule = next.optString("schedule")
        if (schedule.isNotBlank()) plannedTimes(schedule) // Reject malformed times instead of guessing.
        val strength = next.optString("strength")
        val combo = Regex("""^\s*(\d+(?:\.\d+)?)\s*(?:mg)?\s*[-/]\s*(\d+(?:\.\d+)?)\s*mg\s*$""", RegexOption.IGNORE_CASE).matchEntire(strength)
        if (combo != null) {
            val ingredients = if (next.optString("catalog_id") == "crexont" || next.optString("medication_name").equals("Crexont", true))
                listOf("carbidopa", "levodopa") else listOf("ingredient 1", "ingredient 2")
            next.put("strength_components", JSONArray(ingredients.mapIndexed { i, name -> JSONObject()
                .put("ingredient", name).put("value", combo.groupValues[i + 1]).put("unit", "mg") }))
        } else next.remove("strength_components")
        return next.put("updated_at", System.currentTimeMillis())
    }
    fun missing(profile: JSONObject) = listOf("medication_name", "strength", "dose_amount", "frequency")
        .filter { profile.isNull(it) || profile.optString(it).isBlank() }
    fun plannedTimes(schedule: String): List<LocalTime> {
        if (schedule.isBlank()) return emptyList()
        return schedule.split(",").map {
            val s = it.trim()
            require(Regex("""\d{1,2}:\d{2}""").matches(s)) { "Use planned times such as 08:00, 14:00, 20:00. Leave blank if not set." }
            try { LocalTime.parse(s.padStart(5, '0')) } catch (_: Exception) { throw IllegalArgumentException("Invalid planned time: $s") }
        }.distinct().sorted()
    }
    fun dose(args: JSONObject, previous: JSONObject?, profiles: List<JSONObject>): JSONObject {
        val id = args.optString("profile_id").ifBlank { previous?.optString("profile_id").orEmpty() }
        val named = args.optString("medication_name")
        val profile = if (id.isNotBlank()) profiles.find { it.optString("id") == id }
            ?: throw IllegalArgumentException("Medication profile not found. Choose one from saved_medications.")
        else if (named.isNotBlank()) profiles.singleOrNull { it.optString("medication_name").equals(named, true) }
        else profiles.singleOrNull()
        if (profile == null) return EntryDraft.merge(args, previous)
        require(previous == null || previous.optString("profile_id").isBlank() || previous.optString("profile_id") == profile.getString("id")) {
            "This dose draft is for another medication. Save it or start a separate draft."
        }
        val clean = JSONObject(args.toString()).put("kind", "medication")
            .put("medication_name", profile.getString("medication_name"))
        val next = EntryDraft.merge(clean, previous)
        next.put("profile_id", profile.getString("id")).put("profile_version", profile.optLong("updated_at"))
        // Snapshot confirmed setup into each dose. A reported exception changes this dose only.
        next.put("strength", profile.getString("strength"))
        next.put("dose_amount", args.optString("dose_amount").ifBlank { previous?.optString("dose_amount").orEmpty().ifBlank { profile.getString("dose_amount") } })
        next.put("dose", next.getString("dose_amount") + " • " + next.getString("strength"))
        if (args.has("scheduled_for")) next.put("scheduled_for", args.getString("scheduled_for"))
        return next
    }
    fun occurrences(profiles: List<JSONObject>, entries: List<JSONObject>, day: LocalDate): List<JSONObject> = profiles.flatMap { p ->
        EffectiveSchedule.slots(p,entries,day,day).map { slot ->
            val actual=slot.actual
            JSONObject().put("profile_id",p.getString("id")).put("medication_name",p.getString("medication_name"))
                .put("scheduled_for",slot.scheduled).put("effective_at",slot.at)
                .put("planned_time",java.time.Instant.ofEpochMilli(slot.at).atZone(java.time.ZoneId.systemDefault()).toLocalTime().toString())
                .put("original_planned_time",java.time.LocalDateTime.parse(slot.scheduled).toLocalTime().toString())
                .put("actual_time",actual?.let{e->e.optString("time").ifBlank{DailyLogic.actualTime(e)?.let{DailyLogic.time(it)}?:"Taken time not specified"}} ?: JSONObject.NULL)
                .put("status",if(actual==null)"unconfirmed"else"taken")
        }
    }.sortedBy { it.getLong("effective_at") }

}

/** Immutable ledger transforms keep legacy records and parked drafts intact during upgrades. */
object RecordLedger {
    fun confirmedDraft(data: JSONObject, id: String, version: Long, confirmed: Boolean): JSONObject {
        require(confirmed) { "Ask the user to confirm saving first." }
        val entry = data.optJSONObject("draft") ?: throw IllegalArgumentException("There is no active draft to save.")
        require(entry.optString("id") == id && entry.optLong("updated_at") == version) { "The draft changed. Read the current draft and ask for confirmation again." }
        return JSONObject(entry.toString())
    }
    fun switchDraft(data: JSONObject, kind: String): JSONObject {
        require(kind in listOf("medication", "symptom", "medication_setup"))
        val next = JSONObject(data.toString())
        val active = next.optJSONObject("draft")
        if (active?.optString("kind") == kind) return next
        val parked = next.optJSONObject("parked_drafts") ?: JSONObject()
        if (active != null) parked.put(active.getString("kind"), active)
        val restored = parked.optJSONObject(kind)
        next.remove("draft")
        if (restored != null) { next.put("draft", restored); parked.remove(kind) }
        return next.put("parked_drafts", parked)
    }
    fun save(data: JSONObject, entry: JSONObject): JSONObject {
        val setup = entry.optString("kind") == "medication_setup"
        val missing = if (setup) MedicationLogic.missing(entry) else EntryDraft.missingFields(entry)
        require(missing.isEmpty()) { "Still needed: " + missing.joinToString(", ") }
        val next = JSONObject(data.toString())
        val key = if (setup) "medications" else "entries"
        val rows = next.optJSONArray(key) ?: JSONArray()
        val output = JSONArray()
        val confirmed = JSONObject(entry.toString()).put("confirmed_at", System.currentTimeMillis())
        var replaced = false
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            if (row.optString("id") == entry.optString("id")) { output.put(confirmed); replaced = true } else output.put(row)
        }
        if (!replaced) output.put(confirmed)
        next.put(key, output)
        if (next.optJSONObject("draft")?.optString("id") == entry.optString("id")) next.remove("draft")
        return next
    }
}

