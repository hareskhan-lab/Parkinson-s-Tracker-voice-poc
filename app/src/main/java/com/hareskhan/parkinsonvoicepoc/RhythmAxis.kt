package com.hareskhan.parkinsonvoicepoc

import java.time.*
import java.time.format.DateTimeFormatter

object RhythmAxis {
    fun hours(window:RhythmWindow,zone:ZoneId=ZoneId.systemDefault()):List<Long>{
        var t=Instant.ofEpochMilli(window.start).atZone(zone).withMinute(0).withSecond(0).withNano(0)
        if(t.toInstant().toEpochMilli()<window.start)t=t.plusHours(1)
        val out=mutableListOf<Long>()
        while(t.toInstant().toEpochMilli()<window.end){out.add(t.toInstant().toEpochMilli());t=t.plusHours(1)}
        return out
    }
    fun label(ms:Long,zone:ZoneId=ZoneId.systemDefault())=Instant.ofEpochMilli(ms).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))
    fun doseLabel(name:String,ms:Long,zone:ZoneId=ZoneId.systemDefault())="$name · ${label(ms,zone)}"
}
