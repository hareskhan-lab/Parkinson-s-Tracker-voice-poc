package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], packageName = "com.hareskhan.parkinsonvoicepoc.preview")
class LoggingGuardUiTest {
    @Before fun setup() { FakeAndroidKeyStore.install(); TapGate.resetForTests() }
    @After fun clear() { TapGate.resetForTests(); VoiceProposals.pending = null }

    private fun views(v: View): List<View> = listOf(v) + (if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList())
    private fun buttons(a: Activity) = views(a.window.decorView).filterIsInstance<Button>()

    @Test fun lookButtonIgnoresATremorBounceOnTheSameControl() {
        val a = Robolectric.buildActivity(Activity::class.java).setup().get()
        var taps = 0
        val b = Look.button(a, "Taken now", Look.on) { taps++ }
        b.performClick(); b.performClick()
        assertEquals(1, taps)
    }

    @Test fun doubleTapTakenNowLogsOnlyOneDose() {
        val a = Robolectric.buildActivity(Activity::class.java).setup().get()
        val store = EntryStore.shared(a)
        val profile = MedicationLogic.profile(org.json.JSONObject().put("medication_name", "Crexont")
            .put("strength", "52.5 mg / 210 mg").put("dose_amount", "2 capsules").put("frequency", "Every 5 hours"))
        store.save(profile)
        store.setRolling(profile.getString("id"), 300)
        val zone = java.time.ZoneId.systemDefault()
        val morning = java.time.LocalDate.now(zone).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
        val last = minOf(morning, System.currentTimeMillis() - 60_000L)
        store.recordTaken(profile.getString("id"), "", last)
        val ui = TrackerUi(a, store, {}, {}, { false }, {}, {})
        val taken = buttons(a).first { it.text.toString() == "Taken now" }
        val before = store.entries().count { it.optString("kind") == "medication" }
        taken.performClick(); taken.performClick()
        ui.render()
        val after = store.entries().count { it.optString("kind") == "medication" }
        assertEquals(before + 1, after)
    }

    @Test fun proteinBounceDoesNotImmediatelyUndoTheMeal() {
        val a = Robolectric.buildActivity(Activity::class.java).setup().get()
        val store = EntryStore.shared(a)
        TrackerUi(a, store, {}, {}, { false }, {}, {})
        val before = store.dailyLogs().count { ProteinLogic.isProtein(it) && it.optString("source") == "quick" }
        buttons(a).first { it.text.toString() == "Ate protein" }.performClick()
        val logged = store.dailyLogs().count { ProteinLogic.isProtein(it) && it.optString("source") == "quick" }
        assertEquals(before + 1, logged)
        buttons(a).first { it.contentDescription?.toString()?.contains("undo") == true }.performClick()
        assertEquals(before + 1, store.dailyLogs().count { ProteinLogic.isProtein(it) && it.optString("source") == "quick" })
    }

    @Test fun offNowDoubleTapSavesOnlyOneCheckIn() {
        val a = Robolectric.buildActivity(Activity::class.java).setup().get()
        val store = EntryStore.shared(a)
        TrackerUi(a, store, {}, {}, { false }, {}, {})
        val off = buttons(a).first { it.text.toString() == "I’m OFF now" }
        off.performClick(); off.performClick()
        assertEquals(1, store.motorCheckIns().count { it.optString("state") == MotorLogic.OFF })
    }

    @Test fun primaryHomeControlsExposeTalkBackLabels() {
        val a = Robolectric.buildActivity(Activity::class.java).setup().get()
        val store = EntryStore.shared(a)
        TrackerUi(a, store, {}, {}, { false }, {}, {})
        val labels = views(a.window.decorView).mapNotNull { it.contentDescription?.toString() }
        assertTrue(labels.any { it.contains("Ate protein") || it.contains("Protein meal logged") })
        assertTrue(labels.any { it.contains("OFF now") })
        assertTrue(labels.any { it.contains("Push to talk") || it.contains("Start assistant") })
        assertTrue(labels.any { it.contains("Check in") })
        assertTrue(buttons(a).all { it.minHeight >= Look.dp(a, 56) || it.minimumHeight >= Look.dp(a, 56) })
    }
}
