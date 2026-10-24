package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter

object DailyLogic {
    fun validate(e:JSONObject, now:Long=System.currentTimeMillis()):JSONObject {
        require(e.optString("kind") in listOf("activity","sleep","meal")) { "Choose an entry type." }
        val start=e.getLong("start_ms")
        require(start>0 && start<=now) { "The start time cannot be in the future." }
        if(e.has("end_ms"))require(e.getLong("end_ms") in start..now) { "End time must be after start and not in the future." }
        if(e.optString("kind")=="meal" && e.has("protein_g"))require(e.getInt("protein_g") in 0..300) { "Review protein grams." }
        require(e.optString("label").isNotBlank()) { "Choose a label." }
        return JSONObject(e.toString())
    }
    fun time(ms:Long)=Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, h:mm a"))
    fun summary(e:JSONObject):String {
        val start=e.getLong("start_ms")
        if(e.optString("kind")=="meal")return time(start)+" · "+(if(e.has("protein_g"))"${e.getInt("protein_g")} g protein"else e.optString("protein","Protein not recorded"))
        return time(start)+(if(e.has("end_ms"))" → "+time(e.getLong("end_ms"))+" · "+Duration.ofMillis(e.getLong("end_ms")-start).toMinutes()+" min"else" · In progress")
    }
    fun actualTime(e:JSONObject,zone:ZoneId=ZoneId.systemDefault()):Long? {
        if(e.has("taken_at_ms"))return e.optLong("taken_at_ms").takeIf{it>0}
        val t=e.optString("time")
        return try{ZonedDateTime.parse(t,DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z")).toInstant().toEpochMilli()}catch(_:Exception){
            try{ZonedDateTime.parse(t).toInstant().toEpochMilli()}catch(_:Exception){null}}
    }
}

data class ReminderEvent(val key:String,val at:Long,val type:String,val profileId:String,val scheduled:String,val title:String,val text:String)
object ReminderPlan {
    fun deliveryTime(eventAt:Long,snoozedUntil:Long,snoozedFrom:Long):Long =
        if(snoozedFrom==eventAt && snoozedUntil>eventAt)snoozedUntil else eventAt

    fun daily(p:JSONObject)=p.optString("frequency")=="Once a day" || Regex("(?:[2-9]|[1-9][0-9]+) times a day").matches(p.optString("frequency"))

    fun events(profiles:List<JSONObject>,entries:List<JSONObject>,now:ZonedDateTime):List<ReminderEvent> {
        val result=mutableListOf<ReminderEvent>();val zone=now.zone
        for(p in profiles){
            val id=p.getString("id");val name=p.getString("medication_name");val mode=p.optString("meal_reminders","off")
            val before=p.optInt("meal_before_minutes",180).coerceIn(30,360);val after=p.optInt("meal_after_minutes",60).coerceIn(30,360)
            for(day in -1L..2L)for(time in if(daily(p))MedicationLogic.plannedTimes(p.optString("schedule"))else emptyList()){
                val local=now.toLocalDate().plusDays(day).atTime(time);val scheduled=local.toString();val at=local.atZone(zone).toInstant().toEpochMilli()
                val taken=entries.any{it.optString("kind")=="medication"&&it.optString("profile_id")==id&&it.optString("scheduled_for")==scheduled}
                if(!taken && p.optBoolean("dose_reminders"))result.add(ReminderEvent("dose:$id:$scheduled",at,"dose",id,scheduled,"Dose reminder",name+" · Scheduled for "+time.format(DateTimeFormatter.ofPattern("h:mm a"))+". Open Log dose to review your medication setup."))
                if(!taken && mode in listOf("before","both"))result.add(ReminderEvent("before:$id:$scheduled",at-before*60000L,"meal",id,scheduled,"Meal reminder","Your meal reminder for $name, $before minutes before the planned dose."))
            }
            if(mode in listOf("after","both"))for(e in entries.filter{it.optString("kind")=="medication"&&it.optString("profile_id")==id}){
                val actual=DailyLogic.actualTime(e,zone)?:continue
                if(actual>now.toInstant().toEpochMilli())continue
                val at=actual+after*60000L
                if(at>=now.minusDays(1).toInstant().toEpochMilli())result.add(ReminderEvent("after:${e.getString("id")}",at,"meal",id,"","Meal reminder","Your meal reminder for $name, $after minutes after the recorded dose."))
            }
        }
        // Never describe a reminder as a safe eating window. Flag nearby doses of any saved medicine.
        val doses=profiles.flatMap{p->(-1L..3L).flatMap{d->MedicationLogic.plannedTimes(p.optString("schedule")).map{t->now.toLocalDate().plusDays(d).atTime(t).atZone(zone).toInstant().toEpochMilli()}}}
        return result.map{e->if(e.type=="meal"&&doses.any{kotlin.math.abs(it-e.at)<2*3600000L})e.copy(text=e.text+" Another planned dose is nearby. Check your food instructions; this is not a confirmed eating window.")else e}.sortedBy{it.at}
    }
}
