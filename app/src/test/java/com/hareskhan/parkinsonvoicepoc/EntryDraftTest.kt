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

    @Test fun symptomWithoutTimeCannotBeOfferedForSave() {
        val entry = EntryDraft.merge(JSONObject().put("kind", "symptom")
            .put("symptoms", "Pretty normal, no on and off issues."), null)
        val result = EntryDraft.result(entry)
        assertFalse(result.getBoolean("ready_to_save"))
        assertEquals("draft_needs_details", result.getString("status"))
        assertEquals("time", result.getJSONArray("missing_fields").getString(0))
        assertTrue(result.getString("next_question").contains("When"))
        val dated = EntryDraft.merge(JSONObject().put("time", "today (exact time not specified)"), entry)
        assertTrue(EntryDraft.result(dated).getBoolean("ready_to_save"))
        assertFalse(dated.has("severity"))
    }

    @Test fun symptomTodayPreservesReportedDayWithoutInventingClockTime() {
        val entry = EntryDraft.merge(JSONObject().put("kind", "symptom")
            .put("symptoms", "Pretty normal today, no on and off issues."), null)
        assertEquals("today (exact time not specified)", entry.getString("time"))
        assertTrue(EntryDraft.result(entry).getBoolean("ready_to_save"))
        val explicit = EntryDraft.merge(JSONObject().put("time", "8 a.m. today"), entry)
        assertEquals("8 a.m. today", explicit.getString("time"))
    }

    @Test fun medicationNeedsAmountAndNameEvenIfTimePresent() {
        val entry = EntryDraft.merge(JSONObject().put("kind", "medication").put("time", "4 p.m. today"), null)
        assertEquals(listOf("medication_name", "dose"), EntryDraft.missingFields(entry))
        val named = EntryDraft.merge(JSONObject().put("medication_name", "Crexont"), entry)
        assertEquals(listOf("dose"), EntryDraft.missingFields(named))
        assertEquals("What dose did you take?", EntryDraft.result(named).getString("next_question"))
        val complete = EntryDraft.merge(JSONObject().put("dose", "100 mg"), named)
        assertTrue(EntryDraft.result(complete).getBoolean("ready_to_save"))
    }

    @Test fun secondDoseLinksNameWithoutCopyingAmountOrOldTime() {
        val old = EntryDraft.merge(JSONObject().put("time", "10:30 a.m. today"), initial())
        val args = JSONObject().put("kind", "medication").put("time", "4 p.m. today").put("notes", "Second dose")
        val next = EntryDraft.merge(args, null, old)
        assertEquals(old.getString("medication_name"), next.getString("medication_name"))
        assertEquals("4 p.m. today", next.getString("time"))
        assertEquals(listOf("dose"), EntryDraft.missingFields(next))
        assertNotEquals(old.getString("id"), next.getString("id"))
        assertEquals(old.getString("id"), next.getString("reference_entry_id"))
        assertEquals("10:30 a.m. today", old.getString("time"))
        val sameAmount = EntryDraft.merge(JSONObject().put("use_same_dose", true), next, old)
        assertEquals("100 mg", sameAmount.getString("dose"))
        assertTrue(EntryDraft.result(sameAmount).getBoolean("ready_to_save"))
    }

    @Test fun explicitNewAmountWinsOverReferenceAndSavedSourceIsUnchanged() {
        val old = initial()
        val next = EntryDraft.merge(JSONObject().put("kind", "medication").put("dose", "different amount as reported")
            .put("use_same_dose", true), null, old)
        assertEquals("different amount as reported", next.getString("dose"))
        assertEquals("100 mg", old.getString("dose"))
        assertFalse(next.has("time"))
    }

    @Test fun savedReceiptAndLegacyConversationHideRawRecordData() {
        val entry = EntryDraft.merge(JSONObject().put("time", "10:30 a.m. today"), initial())
        val raw = "App: Saved to history: " + entry.toString()
        val display = EntryDraft.displayLine(raw)
        assertTrue(display.contains("Pramipexole"))
        assertTrue(display.contains("100 mg"))
        assertFalse(display.contains(entry.getString("id")))
        assertFalse(display.contains("created_at"))
        assertFalse(display.contains("{"))
        assertEquals(display, EntryDraft.displayLine(display))
        assertEquals("You: hello", EntryDraft.displayLine("You: hello"))
    }
}
