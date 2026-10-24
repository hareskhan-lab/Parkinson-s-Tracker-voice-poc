package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import java.util.UUID

/** Pure draft validation: corrections merge without requiring repeated context. */
object EntryDraft {
    fun merge(args: JSONObject, previous: JSONObject?, reference: JSONObject? = null): JSONObject {
        val suppliedKind = if (args.isNull("kind")) "" else args.optString("kind").trim()
        val kind = suppliedKind.ifBlank { previous?.optString("kind").orEmpty() }
        require(kind == "medication" || kind == "symptom") { "Entry type missing: send kind medication or symptom." }
        require(previous == null || previous.optString("kind") == kind) {
            "A different draft is open. Save or discard it before starting another entry."
        }
        val next = previous?.let { JSONObject(it.toString()) } ?: JSONObject()
            .put("id", UUID.randomUUID().toString()).put("kind", kind).put("created_at", System.currentTimeMillis())
        if (reference != null) {
            require(kind == "medication" && reference.optString("kind") == "medication") { "Only medication entries can reference an earlier dose." }
            require(previous == null || previous.optString("reference_entry_id").isBlank() ||
                previous.optString("reference_entry_id") == reference.optString("id")) { "This draft already refers to another medication entry." }
            next.put("reference_entry_id", reference.getString("id"))
            if (next.optString("medication_name").isBlank()) next.put("medication_name", reference.optString("medication_name"))
            // A previous dose amount is reused only when the user explicitly confirms the same dose.
            if (args.optBoolean("use_same_dose", false) && next.optString("dose").isBlank())
                next.put("dose", reference.optString("dose"))
        }
        for (field in EntryStore.fields.keys) {
            if (!args.has(field) || args.isNull(field)) continue
            val value = args.get(field)
            require(value is String) { "Invalid $field: send text, not ${value.javaClass.simpleName}." }
            if(field=="time" && value.trim()!=next.optString("time"))next.remove("taken_at_ms")
            next.put(field, value.trim().take(2000))
        }
        // Preserve an explicitly reported day even if the tool omitted the separate time field.
        if (kind == "symptom" && next.optString("time").isBlank() &&
            Regex("""\btoday\b""", RegexOption.IGNORE_CASE).containsMatchIn(next.optString("symptoms")))
            next.put("time", "today (exact time not specified)")
        return next.put("updated_at", System.currentTimeMillis())
    }

    fun missingFields(entry: JSONObject): List<String> {
        val required = if (entry.optString("kind") == "medication") {
            if (entry.optString("profile_id").isNotBlank()) listOf("medication_name", "dose_amount", "time")
            else listOf("medication_name", "dose", "time")
        } else listOf("symptoms", "time")
        return required.filter { entry.isNull(it) || entry.optString(it).trim().isBlank() }
    }

    fun result(entry: JSONObject): JSONObject {
        val missing = missingFields(entry)
        val question = when (missing.firstOrNull()) {
            "medication_name" -> "Which medication was this?"
            "dose" -> "What dose did you take?"
            "dose_amount" -> "What amount did you take?"
            "symptoms" -> "How were you feeling?"
            "time" -> if (entry.optString("kind") == "medication") "When did you take it?" else "When were you feeling that way?"
            else -> ""
        }
        return JSONObject().put("status", if (missing.isEmpty()) "draft_ready_awaiting_user_review" else "draft_needs_details")
            .put("entry", entry).put("missing_fields", org.json.JSONArray(missing))
            .put("ready_to_save", missing.isEmpty()).put("next_question", question)
            .put("message", if (missing.isEmpty()) "Ready for review and Save; not yet saved to history."
                else "Partial draft updated. Ask next_question only. Do not invite Save until ready_to_save is true.")
    }

    fun summary(entry: JSONObject): String {
        val details = if (entry.optString("kind") == "medication")
            listOf(entry.optString("medication_name"), entry.optString("dose"), entry.optString("time"))
            else listOf(entry.optString("symptoms"), entry.optString("time"))
        return details.filter { it.isNotBlank() }.joinToString(" • ")
    }

    fun displayLine(line: String): String {
        val prefix = "App: Saved to history: "
        if (!line.startsWith(prefix)) return line
        return try { prefix + summary(JSONObject(line.removePrefix(prefix))) }
            catch (_: Exception) { if (line.removePrefix(prefix).startsWith("{")) "App: Entry saved to history." else line }
    }
}
