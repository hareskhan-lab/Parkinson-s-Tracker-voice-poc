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
        assertEquals(day.atTime(6,0).atZone(zone),next(5,59))
        assertEquals(day.atTime(23,0).atZone(zone),next(22,50))
        assertEquals(day.plusDays(1).atTime(6,0).atZone(zone),next(23,0))
    }
    @Test fun customWindowUsesMinutePrecisionAndIncludesLastScheduledTime(){
        val day=LocalDate.of(2026,10,25)
        fun next(h:Int,m:Int)=Instant.ofEpochMilli(HourlyCheckInPlan.next(day.atTime(h,m).atZone(zone),7*60+30,21*60+30)).atZone(zone)
        assertEquals(day.atTime(7,30).atZone(zone),next(7,29))
        assertEquals(day.atTime(8,30).atZone(zone),next(7,30))
        assertEquals(day.atTime(21,30).atZone(zone),next(21,0))
        assertEquals(day.plusDays(1).atTime(7,30).atZone(zone),next(21,30))
        assertFalse(HourlyCheckInPlan.awake(21*60+31,7*60+30,21*60+30))
    }
    @Test fun defaultWindowContainsExactlyEighteenDailyPrompts(){
        val day=LocalDate.of(2026,10,25);var t=day.atStartOfDay(zone)
        val prompts=mutableListOf<ZonedDateTime>()
        repeat(19){t=Instant.ofEpochMilli(HourlyCheckInPlan.next(t)).atZone(zone);prompts.add(t)}
        assertEquals((6..23).toList(),prompts.take(18).map{it.hour})
        assertEquals(day.plusDays(1).atTime(6,0).atZone(zone),prompts.last())
    }
    @Test fun customWindowSurvivesDaylightSavingGap(){
        val now=LocalDate.of(2026,3,8).atTime(1,59).atZone(zone)
        val next=Instant.ofEpochMilli(HourlyCheckInPlan.next(now,2*60+30,4*60+30)).atZone(zone)
        assertEquals(LocalTime.of(3,30),next.toLocalTime())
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

