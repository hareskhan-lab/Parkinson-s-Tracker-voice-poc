package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.graphics.*
import android.view.View
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.*

/**
 * Renders DEMO-data screenshots of the 0.33 screens to the folder in env SHOT_DIR. Skipped when SHOT_DIR is unset (e.g. CI).
 * Every record is tagged source=sample and every image carries a DEMO banner.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h2400dp-xxhdpi", packageName = "com.hareskhan.parkinsonvoicepoc.preview")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProteinScreenshotTest {
    private val dir get() = System.getenv("SHOT_DIR")?.let { File(it).apply { mkdirs() } }
    private val zone = ZoneId.systemDefault()

    private fun demo(now: Long): JSONObject {
        val cx = JSONObject().put("id", "sample-crexont").put("kind", "medication_setup").put("medication_name", "Crexont").put("strength", "52.5 mg / 210 mg").put("dose_amount", "2 capsules")
            .put("frequency", "Every 5 hours").put("schedule", "").put("rolling_minutes", 300).put("dose_reminders", true).put("source", "sample").put("updated_at", now)
        val entries = JSONArray(); val checks = JSONArray(); val meals = JSONArray(); var n = 0
        val today = LocalDate.now(zone)
        fun at(day: LocalDate, h: Double) = day.atStartOfDay(zone).toInstant().toEpochMilli() + (h * 3600_000).toLong()
        for (back in 6 downTo 0) {
            val day = today.minusDays(back.toLong())
            val doseHours = listOf(6.8, 11.9, 17.0, 22.0)
            for ((i, h) in doseHours.withIndex()) {
                val t = at(day, h + (back % 3) * .1); if (t > now - 20 * 60_000L) continue
                entries.put(JSONObject().put("id", "sample-dose-${n++}").put("kind", "medication").put("profile_id", "sample-crexont").put("medication_name", "Crexont")
                    .put("strength", "52.5 mg / 210 mg").put("dose_amount", "2 capsules").put("taken_at_ms", t).put("time", "").put("source", "sample").put("confirmed_at", t))
                checks.put(JSONObject().put("id", "sample-check-${n++}").put("state", "on").put("at_ms", t + 70 * 60_000L).put("source", "sample").put("sample", true)
                    .put("severity", JSONObject().put("tremor", 1).put("stiffness", 1).put("slowness", 1)))
                if (i < 3 && (back + i) % 2 == 0) checks.put(JSONObject().put("id", "sample-check-${n++}").put("state", "off").put("at_ms", t + (225 + back * 4) * 60_000L).put("source", "sample").put("sample", true)
                    .put("severity", JSONObject().put("tremor", 2 + i % 2).put("stiffness", 3).put("slowness", 2)))
            }
            // Protein meals: some within an hour of a Crexont dose (breakfast, dinner), lunch a bit away.
            for (h in listOf(7.3, 12.9, 18.2)) { val t = at(day, h); if (t < now - 60_000L) meals.put(JSONObject().put("id", "sample-meal-${n++}").put("kind", "meal").put("label", "Protein meal")
                .put("start_ms", t).put("protein", ProteinLogic.CONTAINS).put("source", "sample")) }
        }
        val recent = now - 130 * 60_000L // a Crexont dose ~2 h ago so the Next dose card shows
        entries.put(JSONObject().put("id", "sample-dose-recent").put("kind", "medication").put("profile_id", "sample-crexont").put("medication_name", "Crexont")
            .put("strength", "52.5 mg / 210 mg").put("dose_amount", "2 capsules").put("taken_at_ms", recent).put("time", "").put("source", "sample").put("confirmed_at", recent))
        return JSONObject().put("name", "SAMPLE Demo Patient (not real data)").put("medications", JSONArray(listOf(cx))).put("entries", entries).put(MotorLogic.KEY, checks).put("life_logs", meals)
    }

    private fun draw(activity: Activity, w: Int, h: Int, name: String) {
        val root = activity.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); root.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(bmp); root.draw(c); banner(c, w)
        save(bmp, name)
    }
    private fun banner(c: Canvas, w: Int) {
        c.drawRect(0f, 0f, w.toFloat(), 44f, Paint().apply { color = Color.rgb(200, 40, 40) })
        c.drawText("DEMO DATA (source=sample) — NOT HARES'S RECORDS", 16f, 30f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 26f; typeface = Typeface.DEFAULT_BOLD })
    }
    private fun save(b: Bitmap, name: String) { File(dir!!, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    private fun setup(): Pair<Activity, EntryStore> {
        FakeAndroidKeyStore.install()
        val a = Robolectric.buildActivity(Activity::class.java).setup().get()
        val store = EntryStore.shared(a); store.importSampleForPreview(demo(System.currentTimeMillis()))
        return a to store
    }
    private fun tracker(a: Activity, store: EntryStore, screen: String): TrackerUi {
        val ui = TrackerUi(a, store, {}, {}, { false }, {}, {}); ui.restoreState(android.os.Bundle().apply { putString("tracker_screen", screen) }); return ui
    }

    @Test fun homeWithBothControls() {
        assumeTrue(dir != null && BuildConfig.DEBUG)
        val (a, store) = setup(); val ui = tracker(a, store, "Home")
        draw(a, 1080, 5400, "0.33-home-both-controls-DEMO.png")
        draw(a, 1768, 2208, "0.33-home-unfolded-DEMO.png")
        // After one tap on "Ate protein": same button becomes "Protein logged · tap to undo".
        store.quickProtein(); ui.render()
        draw(a, 1080, 5400, "0.33-home-protein-logged-undo-DEMO.png")
    }
    @Test fun trendsShowsProteinMarkers() {
        assumeTrue(dir != null && BuildConfig.DEBUG)
        val (a, store) = setup(); tracker(a, store, "Trends")
        draw(a, 1080, 6200, "0.33-trends-protein-markers-DEMO.png")
        tracker(a, store, "Doctor report")
        draw(a, 1080, 3200, "0.33-doctor-report-DEMO.png")
    }
    @Test fun pdfProteinSection() {
        assumeTrue(dir != null && BuildConfig.DEBUG)
        val (a, store) = setup(); val (from, to) = ReportLogic.rangeFor(7)
        val report = ReportLogic.build(store.name(), store.medications(), store.entries(), store.motorCheckIns(), from, to, dailyLogs = store.dailyLogs())
        val pages = mutableListOf<Bitmap>()
        DoctorReportPdf.draw(report, object : DoctorReportPdf.PageSink {
            var cur: Bitmap? = null
            override fun start(number: Int): Canvas { val b = Bitmap.createBitmap(1224, 1584, Bitmap.Config.ARGB_8888); cur = b; pages.add(b); return Canvas(b).apply { drawColor(Color.WHITE); scale(2f, 2f) } }
            override fun finish() {}
        }, "0.33", zone)
        pages.forEachIndexed { i, b -> save(b, "0.33-doctor-report-page${i + 1}-DEMO.png") }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w768dp-h900dp-xxhdpi", packageName = "com.hareskhan.parkinsonvoicepoc.preview")
    fun homeUnfoldedColumn() {
        assumeTrue(dir != null && BuildConfig.DEBUG)
        val (a, store) = setup(); tracker(a, store, "Home")
        draw(a, 1768, 2208, "0.33-home-unfolded-column-DEMO.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h2400dp-xxhdpi", packageName = "com.hareskhan.parkinsonvoicepoc.preview", fontScale = 1.3f)
    fun homeLargeFont() {
        assumeTrue(dir != null && BuildConfig.DEBUG)
        val (a, store) = setup(); tracker(a, store, "Home")
        draw(a, 1080, 6200, "0.33-home-large-font-DEMO.png")
        tracker(a, store, "Trends")
        draw(a, 1080, 7000, "0.33-trends-large-font-DEMO.png")
    }
}
