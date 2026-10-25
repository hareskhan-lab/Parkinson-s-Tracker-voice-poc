package com.hareskhan.parkinsonvoicepoc

import java.time.*
import org.junit.Test
import org.junit.Assert.*

class CheckInAndAxisTest {
    private val zone=ZoneId.of("America/Chicago")
    @Test fun checkInsUseNextHourAndRespectQuietHours(){
        val day=LocalDate.of(2026,10,25)
        fun next(hour:Int,minute:Int)=Instant.ofEpochMilli(HourlyCheckInPlan.next(day.atTime(hour,minute).atZone(zone))).atZone(zone)
        assertEquals(day.atTime(11,0).atZone(zone),next(10,10))
        assertEquals(day.atTime(8,0).atZone(zone),next(7,59))
        assertEquals(day.plusDays(1).atTime(8,0).atZone(zone),next(21,50))
        assertEquals(day.plusDays(1).atTime(8,0).atZone(zone),next(23,0))
    }
    @Test fun hourlyTicksRespectFocusedWindowsAndDaylightSavingDays(){
        fun hours(day:LocalDate)=RhythmAxis.hours(RhythmWindow.day(day,zone),zone)
        assertEquals(24,hours(LocalDate.of(2026,10,25)).size)
        assertEquals(23,hours(LocalDate.of(2026,3,8)).size)
        assertEquals(25,hours(LocalDate.of(2026,11,1)).size)
        val day=LocalDate.of(2026,10,25);val start=day.atTime(11,30).atZone(zone).toInstant().toEpochMilli();val end=day.atTime(14,0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(listOf("12:00","13:00"),RhythmAxis.hours(RhythmWindow(start,end),zone).map{RhythmAxis.label(it,zone)})
        assertEquals("Example · 11:17",RhythmAxis.doseLabel("Example",day.atTime(11,17).atZone(zone).toInstant().toEpochMilli(),zone))
    }
}
