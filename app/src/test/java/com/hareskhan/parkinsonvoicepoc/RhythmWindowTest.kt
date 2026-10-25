package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class RhythmWindowTest{
    @Test fun sixDosesProduceFiveExactIntervals(){
        val doses=(0..5).map{(100000L+it*7200000L) to JSONObject().put("profile_id","levodopa").put("medication_name","Carbidopa / levodopa")}
        val windows=RhythmWindows.betweenDoses(doses.reversed())
        assertEquals(5,windows.size)
        assertTrue(windows.last().label.endsWith("Dose 5 → 6"))
        assertEquals(doses[4].first,windows.last().window.start)
        assertEquals(doses[5].first,windows.last().window.end)
    }
    @Test fun intervalsNeverMixDifferentMedicines(){
        val doses=listOf(1000L to "a",2000L to "b",3000L to "a",4000L to "b").map{(t,id)->t to JSONObject().put("profile_id",id).put("medication_name",id)}
        val windows=RhythmWindows.betweenDoses(doses)
        assertEquals(listOf(2000L,2000L),windows.map{it.window.duration})
    }
    @Test fun zoomStaysInsideDayAndCannotShrinkBelowFifteenMinutes(){
        val day=RhythmWindow(1000L,86401000L)
        var w=day
        repeat(100){w=w.zoom(2.0,day)}
        assertEquals(900000L,w.duration)
        assertTrue(w.start>=day.start && w.end<=day.end)
        repeat(100){w=w.zoom(.5,day)}
        assertEquals(day,w)
    }
    @Test fun fallBackDayStillHasBothRepeatedHours(){
        val w=RhythmWindow.day(LocalDate.of(2026,11,1),ZoneId.of("America/Chicago"))
        assertEquals(25*3600000L,w.duration)
        assertFalse(w.contains(w.end))
    }
    @Test fun fullDayZoomDoesNotMoveDoseTimestamps(){
        val w=RhythmWindow(1000L,86401000L);val focus=w.zoom(4.0,w)
        val at=focus.start+focus.duration/2
        assertEquals(.5,focus.fraction(at),.0001)
        assertEquals(at,focus.start+(focus.duration*focus.fraction(at)).toLong())
    }
}
