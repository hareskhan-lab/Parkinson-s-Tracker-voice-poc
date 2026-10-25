package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import java.time.*

/** Keeps prescribed slots/IDs intact; optionally shifts reminder delivery later, never earlier. */
object EffectiveSchedule {
    data class Slot(val scheduled:String,val original:Long,val at:Long,val actual:JSONObject?)
    fun slots(p:JSONObject,entries:List<JSONObject>,from:LocalDate,to:LocalDate,zone:ZoneId=ZoneId.systemDefault(),now:Long=System.currentTimeMillis()):List<Slot>{
        val times=MedicationLogic.plannedTimes(p.optString("schedule"));if(times.isEmpty())return emptyList()
        val linked=entries.filter{it.optString("kind")=="medication" && it.optString("profile_id")==p.optString("id")}.mapNotNull{e->
            try{val local=LocalDateTime.parse(e.getString("scheduled_for"));val actual=DailyLogic.actualTime(e,zone)
                if(local.toLocalTime() !in times)null else Triple(local,e,actual?.takeIf{it<=now})
            }catch(_:Exception){null}
        }.groupBy{it.first.toString()}.mapValues{(_,v)->v.maxBy{it.second.optLong("updated_at",it.second.optLong("confirmed_at"))}}
        val shifting=p.optBoolean("shift_late_doses",false)
        val anchor=linked.values.filter{it.first.toLocalDate()<from && it.third!=null}.maxByOrNull{it.first}
        var priorOriginal=anchor?.first?.atZone(zone)?.toInstant()?.toEpochMilli()
        var priorAt=anchor?.third
        val rows=mutableListOf<Slot>();var day=from
        while(day<=to){for(t in times){
            val local=day.atTime(t);val original=local.atZone(zone).toInstant().toEpochMilli()
            val match=linked[local.toString()]
            val adjusted=if(shifting && priorOriginal!=null && priorAt!=null)maxOf(original,priorAt!!+(original-priorOriginal!!))else original
            rows.add(Slot(local.toString(),original,adjusted,match?.second))
            priorOriginal=original;priorAt=match?.third?:adjusted
        };day=day.plusDays(1)}
        return rows
    }
}
