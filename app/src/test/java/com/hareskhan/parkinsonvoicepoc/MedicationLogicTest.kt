package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class MedicationLogicTest {
    private fun profile() = MedicationLogic.profile(JSONObject().put("catalog_id","crexont").put("strength","70-280 mg")
        .put("dose_amount","2 capsules").put("frequency","3 times a day").put("schedule","08:00, 14:00, 20:00"))
    @Test fun combinationStrengthIsNotARangeOrCapsuleCount() {
        val p=profile(); val components=p.getJSONArray("strength_components")
        assertEquals("70-280 mg",p.getString("strength"));assertEquals("2 capsules",p.getString("dose_amount"))
        assertEquals("carbidopa",components.getJSONObject(0).getString("ingredient"))
        assertEquals("70",components.getJSONObject(0).getString("value"));assertEquals("280",components.getJSONObject(1).getString("value"))
        assertTrue(MedicationLogic.missing(p).isEmpty())
    }
    @Test fun oneTimeProfileLetsLaterDosesNeedOnlyReportedTime() {
        val p=profile()
        val first=MedicationLogic.dose(JSONObject().put("profile_id",p.getString("id")).put("time","10:30 a.m. today"),null,listOf(p))
        val second=MedicationLogic.dose(JSONObject().put("profile_id",p.getString("id")).put("time","4 p.m. today"),null,listOf(p))
        assertTrue(EntryDraft.missingFields(second).isEmpty());assertEquals("2 capsules",second.getString("dose_amount"))
        assertEquals("70-280 mg",second.getString("strength"));assertNotEquals(first.getString("id"),second.getString("id"))
    }
    @Test fun exceptionToOneDoseDoesNotChangeProfileOrOtherDoses() {
        val p=profile();val d=MedicationLogic.dose(JSONObject().put("profile_id",p.getString("id")).put("dose_amount","1 capsule").put("time","now"),null,listOf(p))
        assertEquals("1 capsule",d.getString("dose_amount"));assertEquals("2 capsules",p.getString("dose_amount"))
        assertEquals("2 capsules",MedicationLogic.dose(JSONObject().put("profile_id",p.getString("id")).put("time","later"),null,listOf(p)).getString("dose_amount"))
    }
    @Test fun oldHistoryIsPreservedAndNeverSilentlyTurnedIntoProfile() {
        val old=JSONObject().put("id","legacy").put("kind","medication").put("medication_name","Crexont").put("dose","100 mg").put("time","yesterday")
        val state=JSONObject().put("entries",JSONArray().put(old))
        val saved=RecordLedger.save(state,profile())
        assertEquals("100 mg",saved.getJSONArray("entries").getJSONObject(0).getString("dose"))
        assertEquals(1,saved.getJSONArray("medications").length());assertFalse(state.has("medications"))
    }
    @Test fun switchingTopicsPreservesAndRestoresDrafts() {
        val d=EntryDraft.merge(JSONObject().put("kind","symptom").put("symptoms","off now").put("time","now"),null)
        val state=JSONObject().put("draft",d).put("entries",JSONArray())
        val switched=RecordLedger.switchDraft(state,"medication")
        assertFalse(switched.has("draft"));assertEquals(d.getString("id"),switched.getJSONObject("parked_drafts").getJSONObject("symptom").getString("id"))
        val dose=MedicationLogic.dose(JSONObject().put("time","now"),null,listOf(profile()))
        switched.put("draft",dose)
        val restored=RecordLedger.switchDraft(switched,"symptom")
        assertEquals(d.getString("id"),restored.getJSONObject("draft").getString("id"))
        assertEquals(dose.getString("id"),restored.getJSONObject("parked_drafts").getJSONObject("medication").getString("id"))
    }
    @Test fun plannedAndActualTimesStaySeparateAndUnconfirmedUntilSaved() {
        val p=profile();val day=LocalDate.of(2026,10,23)
        val planned=MedicationLogic.occurrences(listOf(p),emptyList(),day)
        assertEquals("unconfirmed",planned[0].getString("status"));assertTrue(planned[0].isNull("actual_time"))
        val dose=MedicationLogic.dose(JSONObject().put("profile_id",p.getString("id")).put("scheduled_for","2026-10-23T08:00").put("time","8:30 a.m."),null,listOf(p))
        val actual=MedicationLogic.occurrences(listOf(p),listOf(dose),day)
        assertEquals("08:00",actual[0].getString("planned_time"));assertEquals("8:30 a.m.",actual[0].getString("actual_time"))
        assertEquals("unconfirmed",actual[1].getString("status"))
    }
    @Test fun invalidSchedulesAreRejectedAndFrequencyNeedsNoInventedTimes() {
        assertTrue(MedicationLogic.plannedTimes("").isEmpty())
        for(value in listOf("25:00","three times a day","8pm")){try{MedicationLogic.plannedTimes(value);fail("Invalid time accepted")}catch(_:IllegalArgumentException){}}
        assertEquals(3,MedicationLogic.plannedTimes("20:00, 8:00, 14:00").size)
    }
    @Test fun ambiguousMedicationIsNeverSilentlySelected() {
        val p=profile();val other=MedicationLogic.profile(JSONObject().put("medication_name","Other").put("strength","as reported").put("dose_amount","as reported").put("frequency","as reported"))
        val d=MedicationLogic.dose(JSONObject().put("kind","medication").put("time","now"),null,listOf(p,other))
        assertFalse(d.has("profile_id"));assertTrue(EntryDraft.missingFields(d).contains("medication_name"))
        try{MedicationLogic.dose(JSONObject().put("profile_id","nonexistent"),null,listOf(p));fail("Invalid ID accepted")}catch(_:IllegalArgumentException){}
    }
    @Test fun voiceSaveRequiresExplicitConfirmationOfCurrentDraftVersion() {
        val p=profile();val state=JSONObject().put("draft",p)
        for((id,version,consent) in listOf(Triple(p.getString("id"),p.getLong("updated_at"),false),Triple("wrong",p.getLong("updated_at"),true),Triple(p.getString("id"),0L,true))) {
            try{RecordLedger.confirmedDraft(state,id,version,consent);fail("Unconfirmed/stale save accepted")}catch(_:IllegalArgumentException){}
        }
        val confirmed=RecordLedger.confirmedDraft(state,p.getString("id"),p.getLong("updated_at"),true)
        val saved=RecordLedger.save(state,confirmed)
        assertFalse(saved.has("draft"));assertEquals(1,saved.getJSONArray("medications").length())
        try{RecordLedger.confirmedDraft(saved,p.getString("id"),p.getLong("updated_at"),true);fail("Duplicate save accepted")}catch(_:IllegalArgumentException){}
    }
}
