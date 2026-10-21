package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import java.util.UUID

/** Pure draft validation: corrections merge without requiring repeated context. */
object EntryDraft {
    fun merge(args: JSONObject, previous: JSONObject?): JSONObject {
        val suppliedKind = if (args.isNull("kind")) "" else args.optString("kind").trim()
        val kind = suppliedKind.ifBlank { previous?.optString("kind").orEmpty() }
        require(kind == "medication" || kind == "symptom") { "Entry type missing: send kind medication or symptom." }
        require(previous == null || previous.optString("kind") == kind) {
            "A different draft is open. Save or discard it before starting another entry."
        }
        val next = previous?.let { JSONObject(it.toString()) } ?: JSONObject()
            .put("id", UUID.randomUUID().toString()).put("kind", kind).put("created_at", System.currentTimeMillis())
        for (field in EntryStore.fields.keys) {
            if (!args.has(field) || args.isNull(field)) continue
            val value = args.get(field)
            require(value is String) { "Invalid $field: send text, not ${value.javaClass.simpleName}." }
            next.put(field, value.trim().take(2000))
        }
        return next.put("updated_at", System.currentTimeMillis())
    }
}
