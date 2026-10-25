package com.hareskhan.parkinsonvoicepoc

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PreviewMergeTest {
    private fun data() = JSONObject().put("entries",JSONArray().put(JSONObject().put("id","old").put("notes","original")))
    @Test fun preservesExistingDataAndAddsEverySavedCollectionWithoutCredentialsOrDrafts() {
        val preview=JSONObject().put("name","Hares").put("draft",JSONObject().put("id","draft"))
            .put("conversation",JSONArray().put("private conversation")).put("token","secret")
        for ((key,id) in PreviewMerge.collections) preview.put(key,JSONArray().put(JSONObject().put(id,"new-$key").put("dose_reminders",true).put("meal_reminders","both")))
        val source=PreviewMerge.snapshot(preview)
        assertFalse(source.has("token"));assertFalse(source.has("draft"));assertFalse(source.has("conversation"))
        val current=data().put("draft",JSONObject().put("id","current-draft"))
        val result=PreviewMerge.merge(current,source)
        assertEquals(6,result.added);assertEquals("Hares",result.data.getString("name"))
        assertEquals("original",result.data.getJSONArray("entries").getJSONObject(0).getString("notes"))
        assertEquals("current-draft",result.data.getJSONObject("draft").getString("id"))
        assertFalse(result.data.getJSONArray("medications").getJSONObject(0).getBoolean("dose_reminders"))
        assertEquals("off",result.data.getJSONArray("medications").getJSONObject(0).getString("meal_reminders"))
        assertEquals(1,current.getJSONArray("entries").length())
        assertTrue(preview.getJSONArray("medications").getJSONObject(0).getBoolean("dose_reminders"))
    }
    @Test fun repeatedCopyIsIdempotentAndNeverOverwritesTrackerRecordsOrReminders() {
        val med=JSONObject().put("id","med").put("dose_reminders",true).put("meal_reminders","both")
        val current=data().put("name","Original").put("medications",JSONArray().put(med))
        val incoming=PreviewMerge.snapshot(JSONObject().put("name","Other").put("medications",JSONArray().put(JSONObject().put("id","med").put("dose_reminders",false)))
            .put("entries",JSONArray().put(JSONObject().put("id","old").put("notes","changed")).put(JSONObject().put("id","new"))))
        val first=PreviewMerge.merge(current,incoming)
        assertEquals(1,first.added);assertEquals(2,first.existing)
        val second=PreviewMerge.merge(first.data,incoming)
        assertEquals(0,second.added);assertEquals(3,second.existing)
        assertEquals("Original",second.data.getString("name"))
        assertTrue(second.data.getJSONArray("medications").getJSONObject(0).getBoolean("dose_reminders"))
        assertEquals("original",second.data.getJSONArray("entries").getJSONObject(0).getString("notes"))
    }
    @Test fun malformedOrOversizedTransfersAreRejectedBeforeAnyMutation() {
        val original=data();val before=original.toString()
        for(payload in listOf(JSONObject().toString(),PreviewMerge.snapshot(JSONObject().put("name","x".repeat(PreviewMerge.MAX_BYTES))).toString(),
            PreviewMerge.snapshot(JSONObject()).put("entries",JSONArray().put(JSONObject().put("id","same")).put(JSONObject().put("id","same"))).toString())) {
            try { PreviewMerge.merge(original,JSONObject(payload));fail("Invalid transfer accepted") } catch(_:Exception) {}
        }
        assertEquals(before,original.toString())
    }
}
