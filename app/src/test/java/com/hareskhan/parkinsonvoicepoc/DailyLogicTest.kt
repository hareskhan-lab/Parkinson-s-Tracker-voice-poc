package com.hareskhan.parkinsonvoicepoc
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import java.time.*

class DailyLogicTest {
    private val now=ZonedDateTime.of(2026,10,24,0,15,0,0,ZoneId.of("America/Chicago"))
    private fun p()=JSONObject().put("id","p1").put("medication_name","Test med").put("schedule","01:00, 08:00").put("dose_amount","1 capsule").put("frequency","Once a day")
    @Test fun disabledByDefaultAndBeforeMealsCrossMidnight(){
        assertTrue(ReminderPlan.events(listOf(p()),emptyList(),now).isEmpty())
        val events=ReminderPlan.events(listOf(p().put("meal_reminders","before")),emptyList(),now)
        val e=events.first{it.scheduled=="2026-10-24T01:00"}
        assertEquals(now.toLocalDate().minusDays(1).atTime(22,0).atZone(now.zone).toInstant().toEpochMilli(),e.at)
        assertEquals("meal",e.type)
    }
    @Test fun actualTakenTimeDrivesMealAndCancelsOnlyLinkedDose(){
        val p=p().put("meal_reminders","both").put("dose_reminders",true)
        val taken=JSONObject().put("kind","medication").put("id","e1").put("profile_id","p1").put("scheduled_for","2026-10-24T01:00").put("taken_at_ms",now.toInstant().toEpochMilli())
        val events=ReminderPlan.events(listOf(p),listOf(taken),now)
        assertFalse(events.any{it.scheduled=="2026-10-24T01:00"})
        assertEquals(now.toInstant().toEpochMilli()+3600000,events.first{it.key=="after:e1"}.at)
        assertTrue(events.any{it.key=="dose:p1:2026-10-24T08:00"})
        taken.put("taken_at_ms",now.minusMinutes(10).toInstant().toEpochMilli())
        assertEquals(now.minusMinutes(10).toInstant().toEpochMilli()+3600000,ReminderPlan.events(listOf(p),listOf(taken),now).first{it.key=="after:e1"}.at)
    }
    @Test fun unknownActualTimeDoesNotInventAnAfterMealReminder(){
        val e=JSONObject().put("kind","medication").put("id","e").put("profile_id","p1").put("time","this morning")
        assertTrue(ReminderPlan.events(listOf(p().put("meal_reminders","after")),listOf(e),now).isEmpty())
    }
    @Test fun closeDosesProduceWarningRatherThanSafeMealClaim(){
        val events=ReminderPlan.events(listOf(p().put("meal_reminders","before").put("meal_before_minutes",60)),emptyList(),now)
        assertTrue(events.all{it.text.contains("not a confirmed eating window")})
    }
    @Test fun activityAndSleepValidateAcrossMidnightAndRejectInvalidTimes(){
        val end=now.toInstant().toEpochMilli();val start=now.minusHours(7).toInstant().toEpochMilli()
        val e=JSONObject().put("kind","sleep").put("label","Night sleep").put("start_ms",start).put("end_ms",end)
        assertEquals(end,DailyLogic.validate(e,end).getLong("end_ms"))
        assertTrue(DailyLogic.summary(e).contains("420 min"))
        for(invalid in listOf(JSONObject(e.toString()).put("end_ms",start-1),JSONObject(e.toString()).put("end_ms",end+1))){try{DailyLogic.validate(invalid,end);fail("Invalid interval accepted")}catch(_:IllegalArgumentException){}}
    }
    @Test fun weeklyAndAsNeededProfilesNeverBecomeDailyAlarms(){
        for(f in listOf("Once a week","As needed","Every 4 hours"))assertTrue(ReminderPlan.events(listOf(p().put("frequency",f).put("dose_reminders",true)),emptyList(),now).isEmpty())
    }
    @Test fun correctingATimeByVoiceClearsStaleExactTimestamp(){
        val old=JSONObject().put("kind","medication").put("time","2026-10-24 09:00 CDT").put("taken_at_ms",123456L)
        val changed=EntryDraft.merge(JSONObject().put("time","10:00 this morning"),old)
        assertFalse(changed.has("taken_at_ms"));assertEquals(null,DailyLogic.actualTime(changed))
        assertEquals(123456L,EntryDraft.merge(JSONObject().put("notes","felt fine"),old).getLong("taken_at_ms"))
    }
    @Test fun switchingMedicineByVoiceRequiresFreshReminderOptIn(){
        val old=MedicationLogic.profile(JSONObject().put("catalog_id","crexont")).put("dose_reminders",true).put("meal_reminders","both")
        val changed=MedicationLogic.profile(JSONObject().put("catalog_id","amantadine"),old)
        assertFalse(changed.optBoolean("dose_reminders"));assertEquals("off",changed.optString("meal_reminders","off"))
        assertTrue(old.getBoolean("dose_reminders"))
    }
    @Test fun editingActualTimeOrMealOffsetInvalidatesAnOldSnooze(){
        assertEquals(1600L,ReminderPlan.deliveryTime(1000L,1600L,1000L))
        assertEquals(3000L,ReminderPlan.deliveryTime(3000L,1600L,1000L))
        assertEquals(500L,ReminderPlan.deliveryTime(500L,1600L,1000L))
        assertEquals(1000L,ReminderPlan.deliveryTime(1000L,1600L,Long.MIN_VALUE))
    }
    @Test fun proteinUnknownIsDistinctFromZeroAndFutureMealIsRejected(){
        val e=JSONObject().put("kind","meal").put("label","Lunch").put("start_ms",1000)
        assertFalse(DailyLogic.validate(e,2000).has("protein_g"))
        e.put("protein_g",0);assertEquals(0,DailyLogic.validate(e,2000).getInt("protein_g"))
        try{DailyLogic.validate(e.put("start_ms",3000),2000);fail("Future meal accepted")}catch(_:IllegalArgumentException){}
    }
}
