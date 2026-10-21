package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class EntryDraftTest {
    private fun initial() = EntryDraft.merge(JSONObject()
        .put("kind", "medication").put("medication_name", "Pramipexole").put("dose", "100 mg"), null)

    @Test fun spelledCorrectionAndTimeMergeWithoutRepeatingKind() {
        val old = initial()
        val corrected = EntryDraft.merge(JSONObject().put("medication_name", "Crexont"), old)
        val timed = EntryDraft.merge(JSONObject().put("time", "10:30 AM this morning"), corrected)
        assertEquals("Crexont", timed.getString("medication_name"))
        assertEquals("100 mg", timed.getString("dose"))
        assertEquals("10:30 AM this morning", timed.getString("time"))
        assertEquals(old.getString("id"), timed.getString("id"))
        assertEquals("Pramipexole", old.getString("medication_name"))
    }

    @Test fun nullKindAndOptionalFieldsPreserveExistingValues() {
        val next = EntryDraft.merge(JSONObject().put("kind", JSONObject.NULL)
            .put("dose", JSONObject.NULL).put("medication_name", "Crexont"), initial())
        assertEquals("100 mg", next.getString("dose"))
        assertEquals("medication", next.getString("kind"))
    }

    @Test fun badFieldCannotPartiallyMutateExistingDraft() {
        val old = initial()
        try {
            EntryDraft.merge(JSONObject().put("medication_name", "Crexont").put("dose", JSONObject()), old)
            fail("Expected field validation failure")
        } catch (e: IllegalArgumentException) { assertTrue(e.message!!.contains("dose")) }
        assertEquals("Pramipexole", old.getString("medication_name"))
        assertEquals("100 mg", old.getString("dose"))
    }

    @Test fun newEntryRequiresKindAndDifferentKindCannotOverwriteDraft() {
        for ((args, old) in listOf(JSONObject().put("time", "now") to null,
            JSONObject().put("kind", "symptom").put("symptoms", "stiffness") to initial())) {
            try { EntryDraft.merge(args, old); fail("Expected type validation failure") }
            catch (_: IllegalArgumentException) {}
        }
    }
}
