package com.hareskhan.parkinsonvoicepoc

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TremorGuardTest {
    @Before fun reset() { TapGate.resetForTests() }
    @After fun clear() { TapGate.resetForTests() }

    @Test fun firstTapIsAcceptedAndBounceInsideWindowIsRejected() {
        assertTrue(TremorGuard.accept(0L, 1_000L))
        assertFalse(TremorGuard.accept(1_000L, 1_000L + TremorGuard.TAP_MS - 1))
        assertTrue(TremorGuard.accept(1_000L, 1_000L + TremorGuard.TAP_MS))
    }

    @Test fun tapGateDebouncesTheSameKeyOnly() {
        assertTrue(TapGate.allow("taken", now = 5_000L))
        assertFalse(TapGate.allow("taken", now = 5_200L))
        assertTrue(TapGate.allow("protein", now = 5_200L))
        assertTrue(TapGate.allow("taken", now = 5_000L + TremorGuard.TAP_MS))
    }

    @Test fun loggingLockBlocksASecondLogAndUndoBounce() {
        assertTrue(TapGate.allowLog("protein", now = 10_000L))
        TapGate.lockLogging(now = 10_000L)
        assertTrue(TapGate.loggingBlocked(10_400L))
        assertFalse(TapGate.allowLog("protein", now = 10_400L))
        assertFalse(TapGate.allowLog("off", now = 10_400L))
        assertFalse(TapGate.loggingBlocked(10_000L + TremorGuard.LOG_MS))
        assertTrue(TapGate.allowLog("protein-undo", now = 10_000L + TremorGuard.LOG_MS))
    }

    @Test fun lookContrastPicksDarkInkOnBrightFills() {
        assertEquals(android.graphics.Color.BLACK, Look.ink(Look.on))
        assertEquals(android.graphics.Color.BLACK, Look.ink(Look.off))
        assertEquals(Look.white, Look.ink(Look.panel))
        assertTrue(Look.contrast(Look.ink(Look.on), Look.on) >= 4.5)
        assertTrue(Look.contrast(Look.ink(Look.off), Look.off) >= 4.5)
        assertTrue(Look.contrast(Look.white, Look.panel) >= 4.5)
    }
}
