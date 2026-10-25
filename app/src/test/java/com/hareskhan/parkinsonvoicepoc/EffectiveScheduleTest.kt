package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class EffectiveScheduleTest {
    private val zone=ZoneId.of("America/Chicago")
    private val day=LocalDate.of(2026,10,25)
    private fun at(hour:Int,minute:Int=0)=day.atTime(hour,minute).atZone(zone).toInstant().toEpochMilli()
    private fun profile()=JSONObject().put("id","p").put("medication_name","Example").put("frequency","3 times a day").put("schedule","10:00, 15:00, 20:00").put("dose_reminders",true).put("meal_reminders","both").put("meal_before_minutes",120).put("meal_after_minutes",60).put("shift_late_doses",true)
    private fun dose(slot:Int,actual:Int)=JSONObject().put("id","dose$slot").put("kind","medication").put("profile_id","p").put("scheduled_for","${day}T${slot.toString().padStart(2,'0')}:00").put("taken_at_ms",at(actual))
    @Test fun lateFirstDoseMovesBothLaterDosesAndTheirMealOffsets(){
        val now=day.atTime(11,30).atZone(zone);val events=ReminderPlan.events(listOf(profile()),listOf(dose(10,11)),now)
        assertFalse(events.any{it.type=="dose"&&it.scheduled=="${day}T10:00"})
        assertEquals(at(16),events.single{it.key=="dose:p:${day}T15:00"}.at)
        assertEquals(at(21),events.single{it.key=="dose:p:${day}T20:00"}.at)
        assertEquals(at(14),events.single{it.key=="before:p:${day}T15:00"}.at)
        assertEquals(at(19),events.single{it.key=="before:p:${day}T20:00"}.at)
        assertEquals(at(12),events.single{it.key=="after:dose10"}.at)
    }
    @Test fun subsequentLateDoseAndCorrectionsReanchorWithoutChangingSlotIDs(){
        val p=profile();val first=dose(10,11);val second=dose(15,17);val now=day.atTime(18,0).atZone(zone)
        fun last()=ReminderPlan.events(listOf(p),listOf(first,second),now).single{it.key=="dose:p:${day}T20:00"}.at
        assertEquals(at(22),last());second.put("taken_at_ms",at(16));assertEquals(at(21),last())
        second.put("taken_at_ms",at(14));assertEquals(at(20),last())
        assertEquals("10:00, 15:00, 20:00",p.getString("schedule"))
    }
    @Test fun fixedSchedulesAndOtherMedicationsDoNotShift(){
        val p=profile().put("shift_late_doses",false);val other=profile().put("id","other")
        val rows=ReminderPlan.events(listOf(p,other),listOf(dose(10,11)),day.atTime(12,0).atZone(zone))
        assertEquals(at(15),rows.single{it.key=="dose:p:${day}T15:00"}.at)
        assertEquals(at(15),rows.single{it.key=="dose:other:${day}T15:00"}.at)
    }
    @Test fun unknownActualTimeStillCancelsTakenDoseWithoutGuessingAnAnchor(){
        val e=dose(10,11).apply{remove("taken_at_ms");put("time","this morning")}
        val events=ReminderPlan.events(listOf(profile()),listOf(e),day.atTime(12,0).atZone(zone))
        assertFalse(events.any{it.key=="dose:p:${day}T10:00"})
        assertEquals(at(15),events.single{it.key=="dose:p:${day}T15:00"}.at)
    }
    @Test fun lateLastDoseCarriesDelayAcrossMidnight(){
        val p=profile();val e=dose(20,23)
        val rows=EffectiveSchedule.slots(p,listOf(e),day.plusDays(1),day.plusDays(1),zone,day.plusDays(1).atTime(1,0).atZone(zone).toInstant().toEpochMilli())
        assertEquals(day.plusDays(1).atTime(13,0).atZone(zone).toInstant().toEpochMilli(),rows.first().at)
    }
}
