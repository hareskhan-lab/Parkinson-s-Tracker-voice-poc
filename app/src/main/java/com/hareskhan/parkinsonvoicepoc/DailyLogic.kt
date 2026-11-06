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

    fun events(profiles:List<JSONObject>,entries:List<JSONObject>,now:ZonedDateTime,motor:List<JSONObject> = emptyList()):List<ReminderEvent> {
        val result=mutableListOf<ReminderEvent>();val zone=now.zone
        for(p in profiles){
            val id=p.getString("id");val name=p.getString("medication_name");val mode=p.optString("meal_reminders","off")
            val before=p.optInt("meal_before_minutes",180).coerceIn(30,360);val after=p.optInt("meal_after_minutes",60).coerceIn(30,360)
            val slots=if(daily(p))EffectiveSchedule.slots(p,entries,now.toLocalDate().minusDays(1),now.toLocalDate().plusDays(2),zone,now.toInstant().toEpochMilli())else emptyList()
            val rolling=MotorLogic.rolling(p)
            val nowMs=now.toInstant().toEpochMilli()
            val actuals=entries.filter{it.optString("kind")=="medication"&&it.optString("profile_id")==id}.mapNotNull{e->DailyLogic.actualTime(e,zone)?.takeIf{it<=nowMs}?.let{it to e}}.sortedBy{it.first}
            val firstToday=actuals.firstOrNull{Instant.ofEpochMilli(it.first).atZone(zone).toLocalDate()==now.toLocalDate()}?.first
            if(rolling>0){
                val last=actuals.lastOrNull()
                val due=MotorLogic.nextRolling(last?.first,rolling,zone=zone)
                if(last!=null&&due!=null&&p.optBoolean("dose_reminders")){
                    val t=Instant.ofEpochMilli(due).atZone(zone).format(DateTimeFormatter.ofPattern("h:mm a"))
                    val lid=last.second.optString("id")
                    result.add(ReminderEvent("rolling:$id:$lid",due,"dose",id,"","$name · $t","Next $name, ${rolling/60.0} h after your last dose. Tap Taken when you take it."))
                    result.add(ReminderEvent("late:$id:$lid",due+30*60000L,"dose",id,"","$name is 30 min late","You have not logged $name since ${DailyLogic.time(last.first)}. Tap Taken when you take it."))
                }
                for((at0,e) in actuals)for(m in MotorLogic.POST_DOSE_MINUTES){
                    val at=at0+m*60000L
                    if(at<nowMs-86400000L)continue
                    val nextDose=actuals.firstOrNull{it.first>at0}?.first
                    if(nextDose!=null&&nextDose<at)continue
                    if(motor.any{it.optLong("at_ms") in (at-30*60000L)..at})continue
                    result.add(ReminderEvent("motor:${e.optString("id")}:$m",at,"motor",id,"","How are you moving?","${m/60} hours since $name. Tap ON, OFF, dyskinesia or asleep."))
                }
            }
            for(slot in slots){
                if(rolling>0&&firstToday!=null&&slot.actual==null&&slot.at>firstToday)continue
                val scheduled=slot.scheduled;val at=slot.at;val taken=slot.actual!=null
                val time=Instant.ofEpochMilli(at).atZone(zone).format(DateTimeFormatter.ofPattern("MMM d, h:mm a"))
                if(!taken && p.optBoolean("dose_reminders"))result.add(ReminderEvent("dose:$id:$scheduled",at,"dose",id,scheduled,"$name · $time","Dose reminder for $name at $time. Log the actual taken time. Original planned slot: $scheduled."))
                if(!taken && mode in listOf("before","both"))result.add(ReminderEvent("before:$id:$scheduled",at-before*60000L,"meal",id,scheduled,"Meal reminder","Your meal reminder for $name, $before minutes before the dose reminder at $time."))
            }
            if(mode in listOf("after","both"))for(e in entries.filter{it.optString("kind")=="medication"&&it.optString("profile_id")==id}){
                val actual=DailyLogic.actualTime(e,zone)?:continue
                if(actual>now.toInstant().toEpochMilli())continue
                val at=actual+after*60000L
                if(at>=now.minusDays(1).toInstant().toEpochMilli())result.add(ReminderEvent("after:${e.getString("id")}",at,"meal",id,"","Meal reminder","Your meal reminder for $name, $after minutes after the recorded dose."))
            }
        }
        // Never describe a reminder as a safe eating window. Flag nearby doses of any saved medicine.
        val doses=profiles.flatMap{p->EffectiveSchedule.slots(p,entries,now.toLocalDate().minusDays(1),now.toLocalDate().plusDays(3),zone,now.toInstant().toEpochMilli()).map{it.actual?.let{e->DailyLogic.actualTime(e,zone)}?:it.at}}
        return result.map{e->if(e.type=="meal"&&doses.any{kotlin.math.abs(it-e.at)<2*3600000L})e.copy(text=e.text+" Another planned dose is nearby. Check your food instructions; this is not a confirmed eating window.")else e}.sortedBy{it.at}
    }
}

