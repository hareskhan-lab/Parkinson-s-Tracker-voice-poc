package com.hareskhan.parkinsonvoicepoc

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RhythmConnectionsTest {
    private val start=1_000_000L
    private fun entry(minutes:Long,score:Int=20)=JSONObject().put("id","at-$minutes").put("at_ms",start+minutes*60000).put("score",score)
    private val full=RhythmWindow(start,start+24*3600000)
    @Test fun missingMorningPeriodIsDottedWhileCloseReportsStaySolidAndInputsStayUntouched(){
        val entries=listOf(entry(450,70),entry(0,10),entry(30,40),entry(420,-30))
        val before=entries.map{it.toString()}
        val segments=RhythmConnections.segments(entries,full)
        assertEquals(listOf(false,true,false),segments.map{it.isGap})
        assertEquals(390*60000L,segments[1].duration)
        assertEquals(start+225*60000L,segments[1].time(.5))
        assertEquals(5.0,segments[1].score(.5),0.001)
        assertEquals(before,entries.map{it.toString()})
    }
    @Test fun ninetyMinutesIsSolidButOneMillisecondBeyondItIsAMissingInterval(){
        val first=entry(0)
        val boundary=entry(90)
        assertFalse(RhythmConnections.segments(listOf(first,boundary),full).single().isGap)
        val later=JSONObject(boundary.toString()).put("at_ms",boundary.getLong("at_ms")+1)
        assertTrue(RhythmConnections.segments(listOf(first,later),full).single().isGap)
    }
    @Test fun focusedWindowsDoNotInventEndpointsOrCloseTheDayLoop(){
        val entries=listOf(entry(0),entry(30),entry(420),entry(450))
        assertEquals(3,RhythmConnections.segments(entries,full).size)
        val focus=RhythmWindow(start+60*60000,start+440*60000)
        assertTrue(RhythmConnections.segments(entries,focus).isEmpty())
        assertTrue(RhythmConnections.segments(emptyList(),full).isEmpty())
        assertTrue(RhythmConnections.segments(listOf(entry(30),entry(30)),full).isEmpty())
    }
}
