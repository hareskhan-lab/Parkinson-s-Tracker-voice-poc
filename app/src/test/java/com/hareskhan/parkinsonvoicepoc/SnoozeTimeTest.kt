package com.hareskhan.parkinsonvoicepoc

import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class SnoozeTimeTest {
    private val now = ZonedDateTime.parse("2026-10-24T15:00:00-05:00[America/Chicago]")
    @Test fun customMinutes() {
        for (m in listOf(1,10,30,60,90,1440)) assertEquals(now.plusMinutes(m.toLong()).toInstant().toEpochMilli(),SnoozeTime.resolve("snooze for $m minutes",now))
    }
    @Test fun spokenWords() {
        assertEquals(now.plusMinutes(90).toInstant().toEpochMilli(),SnoozeTime.resolve("snooze for ninety minutes",now))
        assertEquals(now.plusHours(1).toInstant().toEpochMilli(),SnoozeTime.resolve("snooze until four pm",now))
    }
    @Test fun explicitClock() {
        assertEquals(now.plusHours(1).toInstant().toEpochMilli(),SnoozeTime.resolve("snooze until 4 p.m.",now))
        assertEquals(now.plusMinutes(90).toInstant().toEpochMilli(),SnoozeTime.resolve("until 4:30 pm",now))
        assertEquals(now.plusDays(1).withHour(4).toInstant().toEpochMilli(),SnoozeTime.resolve("until 4 am",now))
    }
    @Test fun invalidOrAmbiguousInput() {
        for (s in listOf("0","-1","1.5","1,5","1441","until 4","until 13 pm","4:99 pm","9999999999999999999999","take dose")) {
            try { SnoozeTime.resolve(s,now); fail("Accepted $s") } catch (_: IllegalArgumentException) {} catch (_: IllegalStateException) {}
        }
    }
}
