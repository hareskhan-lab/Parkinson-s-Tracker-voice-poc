package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.json.JSONObject
import java.time.LocalDate

/** Shared dark "glass" design tokens. Every interactive control is at least 64dp tall. */
object Look {
    val bg = Color.rgb(13, 14, 16); val panel = Color.rgb(30, 32, 36); val white = Color.rgb(245, 246, 247)
    val muted = Color.rgb(150, 156, 164); val accent = Color.rgb(62, 140, 255); val on = Color.rgb(52, 199, 120)
    val off = Color.rgb(255, 92, 92); val dysk = Color.rgb(255, 176, 64); val sleep = Color.rgb(130, 120, 255)
    const val TAP = 64; const val HUGE = 96
    fun dp(c: Context, n: Int) = (n * c.resources.displayMetrics.density).toInt()
    fun shape(c: Context, color: Int, radius: Int = 18) = GradientDrawable().apply { setColor(color); cornerRadius = dp(c, radius).toFloat() }
    fun stateColor(s: String) = when (s) { MotorLogic.ON -> on; MotorLogic.OFF -> off; MotorLogic.DYSK -> dysk; else -> sleep }
    fun label(c: Context, t: String, size: Float = 16f, color: Int = white, bold: Boolean = false) = TextView(c).apply {
        text = t; textSize = size; setTextColor(color); typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
    }
    fun button(c: Context, t: String, color: Int = panel, height: Int = TAP, size: Float = 19f, fn: (View) -> Unit) = Button(c).apply {
        text = t; isAllCaps = false; textSize = size; setTextColor(white); background = shape(c, color); minimumHeight = dp(c, height); minHeight = dp(c, height)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); contentDescription = t
        setOnClickListener { v -> v.performHapticFeedback(HapticFeedbackConstants.CONFIRM); fn(v) }
        layoutParams = LinearLayout.LayoutParams(-1, dp(c, height)).apply { topMargin = dp(c, 12) }
    }
}

/** A 5-second undo bar pinned to the bottom of any Activity. */
object UndoBar {
    const val MS = 5000L
    fun show(a: Activity, message: String, onUndo: () -> Unit) {
        val root = a.window.decorView as? FrameLayout ?: return
        root.findViewWithTag<View>("undo-bar")?.let { root.removeView(it) }
        val bar = LinearLayout(a).apply {
            tag = "undo-bar"; gravity = Gravity.CENTER_VERTICAL; background = Look.shape(a, Color.rgb(44, 47, 52), 22)
            setPadding(Look.dp(a, 20), 0, Look.dp(a, 8), 0); elevation = Look.dp(a, 8).toFloat()
            addView(Look.label(a, message, 17f), LinearLayout.LayoutParams(0, -2, 1f))
        }
        val handler = Handler(Looper.getMainLooper()); val dismiss = Runnable { root.removeView(bar) }
        bar.addView(Button(a).apply {
            text = "Undo"; isAllCaps = false; textSize = 19f; setTextColor(Look.accent); setBackgroundColor(Color.TRANSPARENT)
            minimumWidth = Look.dp(a, 96); minHeight = Look.dp(a, Look.TAP); contentDescription = "Undo: $message"
            setOnClickListener { handler.removeCallbacks(dismiss); root.removeView(bar); onUndo() }
        }, LinearLayout.LayoutParams(-2, Look.dp(a, Look.TAP)))
        root.addView(bar, FrameLayout.LayoutParams(-1, Look.dp(a, 76), Gravity.BOTTOM).apply { setMargins(Look.dp(a, 16), 0, Look.dp(a, 16), Look.dp(a, 56)) })
        bar.announceForAccessibility("$message. Undo available for 5 seconds.")
        handler.postDelayed(dismiss, MS)
    }
}

/** Save a motor check-in and offer undo. */
object MotorSave {
    fun save(a: Activity, entry: JSONObject, after: () -> Unit = {}) {
        try {
            val saved = EntryStore.shared(a).saveMotor(entry)
            after()
            UndoBar.show(a, "Saved · " + MotorLogic.summary(saved)) { try { EntryStore.shared(a).removeMotor(saved.getString("id")); after() } catch (_: Exception) {} }
        } catch (e: Exception) { AlertDialog.Builder(a).setMessage(e.message ?: "Could not save.").setPositiveButton("OK", null).show() }
    }
}

/** 3-tap check-in: state → symptom severities → optional voice note. */
class MotorCheckInActivity : Activity() {
    private var state = ""; private val severity = JSONObject(); private var note = ""; private var step = 0
    private var prefill: JSONObject? = null
    companion object {
        const val SPEECH = 7301
        fun open(c: Context, prefill: JSONObject? = null) = c.startActivity(Intent(c, MotorCheckInActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).apply { prefill?.let { putExtra("prefill", it.toString()) } })
    }
    override fun onCreate(s: Bundle?) {
        super.onCreate(s); window.statusBarColor = Look.bg; window.navigationBarColor = Look.bg
        intent.getStringExtra("prefill")?.let { p -> prefill = JSONObject(p); state = prefill!!.optString("state"); prefill!!.optJSONObject("severity")?.let { for (k in it.keys()) severity.put(k, it.getInt(k)) }; note = prefill!!.optString("note") }
        s?.let { state = it.getString("state", state); step = it.getInt("step", 0); note = it.getString("note", note); it.getString("sev")?.let { j -> val o = JSONObject(j); for (k in o.keys()) severity.put(k, o.getInt(k)) } }
        render()
    }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("state", state); o.putInt("step", step); o.putString("note", note); o.putString("sev", severity.toString()) }
    private fun page(title: String, sub: String): LinearLayout {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Look.dp(this@MotorCheckInActivity, 24), Look.dp(this@MotorCheckInActivity, 40), Look.dp(this@MotorCheckInActivity, 24), Look.dp(this@MotorCheckInActivity, 140)) }
        body.addView(Look.label(this, "STEP ${step + 1} OF 3", 13f, Look.muted, true).apply { letterSpacing = .14f })
        body.addView(Look.label(this, title, 30f, bold = true)); body.addView(Look.label(this, sub, 17f, Look.muted))
        setContentView(ScrollView(this).apply { setBackgroundColor(Look.bg); isFillViewport = true; addView(body) })
        return body
    }
    private fun render() = when (step) { 0 -> stateStep(); 1 -> severityStep(); else -> noteStep() }
    private fun stateStep() {
        val b = page("How are you moving?", "One tap. You can add details next.")
        for ((k, label) in MotorLogic.states) b.addView(Look.button(this, label, Look.stateColor(k), 88, 24f) { state = k; step = if (k == MotorLogic.ASLEEP) 2 else 1; render() }
            .apply { if (state == k) alpha = 1f else if (state.isNotBlank()) alpha = .55f })
        b.addView(Look.button(this, "Cancel", Look.panel) { finish() })
    }
    private fun severityStep() {
        val b = page(MotorLogic.states[state] ?: "", "Tap a level for any symptom, then Next. Skipped = not recorded.")
        for ((k, label) in MotorLogic.symptoms) {
            b.addView(Look.label(this, label, 20f, bold = true).apply { setPadding(0, Look.dp(this@MotorCheckInActivity, 20), 0, Look.dp(this@MotorCheckInActivity, 6)) })
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (v in 0..4) row.addView(Button(this).apply {
                text = v.toString(); textSize = 22f; setTextColor(Look.white); contentDescription = "$label ${MotorLogic.severityLabels[v]}"
                background = Look.shape(this@MotorCheckInActivity, if (severity.optInt(k, -1) == v) Look.accent else Look.panel, 14)
                minHeight = Look.dp(this@MotorCheckInActivity, Look.TAP)
                setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.CONFIRM); severity.put(k, v); render() }
            }, LinearLayout.LayoutParams(0, Look.dp(this, Look.TAP), 1f).apply { marginEnd = Look.dp(this@MotorCheckInActivity, 8) })
            b.addView(row); b.addView(Look.label(this, "0 none · 1 mild · 2 moderate · 3 severe · 4 very severe", 13f, Look.muted))
        }
        b.addView(Look.button(this, "Next", Look.accent, 80, 22f) { step = 2; render() })
        b.addView(Look.button(this, "Back") { step = 0; render() })
    }
    private fun noteStep() {
        val b = page("Anything to add?", "Optional. Speak a short note, or save now.")
        if (note.isNotBlank()) b.addView(Look.label(this, "“$note”", 19f).apply { setPadding(0, Look.dp(this@MotorCheckInActivity, 16), 0, 0) })
        b.addView(Look.button(this, if (note.isBlank()) "🎙  Speak a note" else "🎙  Replace note", Look.panel, 80) {
            try { startActivityForResult(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PROMPT, "Say your note"), SPEECH) }
            catch (_: Exception) { Toast.makeText(this, "Voice input is not available on this device.", Toast.LENGTH_LONG).show() }
        })
        b.addView(Look.button(this, "Save check-in", Look.on, Look.HUGE, 24f) { save() })
        b.addView(Look.button(this, "Back") { step = if (state == MotorLogic.ASLEEP) 0 else 1; render() })
    }
    @Deprecated("Activity result") override fun onActivityResult(r: Int, code: Int, data: Intent?) {
        super.onActivityResult(r, code, data)
        if (r == SPEECH && code == RESULT_OK) { note = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty(); render() }
    }
    private fun save() {
        val entry = JSONObject().put("state", state).put("severity", severity).put("note", note).put("source", prefill?.optString("source")?.ifBlank { null } ?: "tap")
        try {
            val saved = EntryStore.shared(this).saveMotor(entry)
            val main = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("motor_saved", saved.getString("id"))
            startActivity(main); finish()
        } catch (e: Exception) { AlertDialog.Builder(this).setMessage(e.message ?: "Could not save.").setPositiveButton("OK", null).show() }
    }
}

/** Home-screen cards: next-dose countdown, "I'm OFF now", push-to-talk and wearing-off stats. */
class MotorHome(private val a: Activity, private val store: EntryStore, private val refresh: () -> Unit, private val talk: () -> Unit, private val talking: () -> Boolean) {
    var countdown: TextView? = null
    private var undoEntryId: String? = null
    private var proteinUndoId: String? = null
    data class Due(val profile: JSONObject, val at: Long)
    fun nextDue(now: Long = System.currentTimeMillis()): Due? = store.medications().filter { MotorLogic.rolling(it) > 0 }.mapNotNull { p ->
        val last = store.entries().filter { it.optString("kind") == "medication" && it.optString("profile_id") == p.optString("id") }
            .mapNotNull { DailyLogic.actualTime(it)?.takeIf { t -> t <= now } }.maxOrNull()
        MotorLogic.nextRolling(last, MotorLogic.rolling(p))?.let { Due(p, it) }
    }.minByOrNull { it.at }
    fun tick() {
        if (undoEntryId != null && MotorLogic.recentUndoableDose(store.entries()) == null) { refresh(); return }
        val proteinShown = proteinUndoId
        if (proteinShown != null && ProteinLogic.recentQuick(store.dailyLogs())?.optString("id") != proteinShown) { refresh(); return }
        val d = nextDue() ?: return; countdown?.text = text(d)
    }
    private fun text(d: Due) = d.profile.optString("medication_name") + " " + MotorLogic.countdown(System.currentTimeMillis(), d.at)
    fun render(body: LinearLayout) {
        val due = nextDue()
        if (due != null) {
            val late = MotorLogic.isLate(System.currentTimeMillis(), due.at)
            val card = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; background = Look.shape(a, if (late) Color.rgb(70, 28, 30) else Look.panel, 22); setPadding(Look.dp(a, 22), Look.dp(a, 18), Look.dp(a, 22), Look.dp(a, 18)) }
            card.addView(Look.label(a, if (late) "RUNNING LATE" else "NEXT DOSE", 12f, if (late) Look.off else Look.muted, true).apply { letterSpacing = .14f })
            countdown = Look.label(a, text(due), 30f, bold = true); card.addView(countdown)
            card.addView(Look.button(a, "Taken now", Look.on, 80, 22f) { taken(due.profile) })
            body.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = Look.dp(a, 12) })
        }
        val recentDose = MotorLogic.recentUndoableDose(store.entries())
        undoEntryId = recentDose?.optString("id")
        if (recentDose != null) {
            val at = DailyLogic.actualTime(recentDose) ?: System.currentTimeMillis()
            val minsLeft = (((at + MotorLogic.DOSE_UNDO_WINDOW_MS) - System.currentTimeMillis()) / 60_000L).coerceIn(1, 10)
            val undoCard = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; background = Look.shape(a, Color.rgb(36, 42, 48), 22); setPadding(Look.dp(a, 20), Look.dp(a, 14), Look.dp(a, 20), Look.dp(a, 16)) }
            undoCard.addView(Look.label(a, "LOGGED RECENTLY · UNDO FOR $minsLeft MIN", 12f, Look.on, true).apply { letterSpacing = .14f })
            undoCard.addView(Look.label(a, "${recentDose.optString("medication_name")} · ${DailyLogic.time(at).substringAfter(", ")}", 18f, bold = true).apply { setPadding(0, Look.dp(a, 4), 0, 0) })
            undoCard.addView(Look.button(a, "Undo last dose", Color.rgb(66, 44, 48), 68, 19f) {
                val id = recentDose.optString("id")
                store.removeEntry(id)
                ReminderEngine.cancelUndoNotification(a, id)
                refresh()
                Toast.makeText(a, "Removed ${recentDose.optString("medication_name")} dose", Toast.LENGTH_SHORT).show()
            }.apply { contentDescription = "Undo last dose: ${recentDose.optString("medication_name")}" })
            body.addView(undoCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = Look.dp(a, 12) })
        }
        proteinToggle(body)
        val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Look.button(a, "I’m OFF now", Look.off, Look.HUGE, 22f) {
            MotorSave.save(a, JSONObject().put("state", MotorLogic.OFF).put("source", "quick")) { refresh() }
        }.apply { layoutParams = LinearLayout.LayoutParams(0, Look.dp(a, Look.HUGE), 1f).apply { marginEnd = Look.dp(a, 12) } })
        row.addView(Look.button(a, if (talking()) "■  Stop" else "🎙  Talk", if (talking()) Look.off else Look.accent, Look.HUGE, 22f) { talk() }
            .apply { contentDescription = "Push to talk. Log doses, symptoms or ON/OFF by voice."; layoutParams = LinearLayout.LayoutParams(0, Look.dp(a, Look.HUGE), 1f) })
        body.addView(row)
        body.addView(Look.button(a, "Check in · ON / OFF", Look.panel, 72) { MotorCheckInActivity.open(a) })
        stats(body)
    }
    /** One-tap "Ate protein" toggle. Logs an ordinary meal record; for 10 minutes the same button becomes "tap to undo". */
    private fun proteinToggle(body: LinearLayout) {
        val recent = ProteinLogic.recentQuick(store.dailyLogs())
        proteinUndoId = recent?.optString("id")
        fun lp() = LinearLayout.LayoutParams(-1, Look.dp(a, 72)).apply { bottomMargin = Look.dp(a, 12) }
        if (recent == null) {
            body.addView(Look.button(a, "Ate protein", Color.rgb(30, 74, 56), 72, 20f) {
                try {
                    val e = store.quickProtein(); refresh()
                    UndoBar.show(a, "Protein meal logged " + DailyLogic.time(e.getLong("start_ms")).substringAfter(", ")) { store.removeDaily(e.getString("id")); refresh() }
                } catch (ex: Exception) { Toast.makeText(a, ex.message ?: "Could not log.", Toast.LENGTH_LONG).show() }
            }.apply { contentDescription = "Ate protein. Logs a protein meal now."; layoutParams = lp() })
        } else {
            val at = recent.getLong("start_ms")
            body.addView(Look.button(a, "✓ Protein logged " + DailyLogic.time(at).substringAfter(", ") + " · tap to undo", Look.on, 72, 18f) {
                try { store.removeDaily(recent.getString("id")); refresh() } catch (ex: Exception) { Toast.makeText(a, ex.message ?: "Could not undo.", Toast.LENGTH_LONG).show() }
            }.apply { setTextColor(Color.BLACK); contentDescription = "Protein meal logged. Tap to undo."; layoutParams = lp() })
        }
    }
    fun taken(p: JSONObject) {
        try {
            val e = store.recordTaken(p.getString("id"), ""); refresh()
            val warn = MotorLogic.amantadineWarning(p.optString("medication_name"), java.time.LocalTime.now())
            UndoBar.show(a, "${p.optString("medication_name")} logged ${DailyLogic.time(System.currentTimeMillis()).substringAfter(", ")}") { store.removeEntry(e.getString("id")); ReminderEngine.cancelUndoNotification(a, e.getString("id")); refresh() }
            if (warn != null) AlertDialog.Builder(a).setTitle("Late amantadine").setMessage(warn).setPositiveButton("OK", null).show()
        } catch (ex: Exception) { AlertDialog.Builder(a).setMessage(ex.message ?: "Could not log.").setPositiveButton("OK", null).show() }
    }
    private fun stats(body: LinearLayout) {
        val checks = store.motorCheckIns(); if (checks.isEmpty()) return
        val today = LocalDate.now()
        val since = System.currentTimeMillis() - 14 * 86_400_000L
        val doses = store.entries().filter { e -> e.optString("kind") == "medication" && store.medications().any { it.optString("id") == e.optString("profile_id") && MotorLogic.rolling(it) > 0 } }
            .mapNotNull { DailyLogic.actualTime(it) }.filter { it >= since }
        val avg = MotorLogic.averageWearingOff(doses, checks.filter { it.optLong("at_ms") >= since })
        val offToday = MotorLogic.offMinutes(checks, today)
        val card = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; background = Look.shape(a, Look.panel, 22); setPadding(Look.dp(a, 22), Look.dp(a, 18), Look.dp(a, 22), Look.dp(a, 18)) }
        fun stat(v: String, l: String) = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(Look.label(a, v, 28f, bold = true)); addView(Look.label(a, l, 14f, Look.muted)) }
        card.addView(stat("%d:%02d".format(offToday / 60, offToday % 60), "OFF today"), LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(stat(avg?.let { "%d:%02d".format(it / 60, it % 60) } ?: "—", "Dose → wearing off\n14-day average"), LinearLayout.LayoutParams(0, -2, 1f))
        body.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Look.dp(a, 12) })
        checks.lastOrNull()?.let { body.addView(Look.label(a, "Last check-in · " + MotorLogic.summary(it) + " · " + DailyLogic.time(it.getLong("at_ms")).substringAfter(", "), 15f, Look.muted).apply { setPadding(0, Look.dp(a, 10), 0, 0) }) }
    }
    /** Lets the user set rolling interval per medication with tap choices. */
    fun timingSettings() {
        val meds = store.medications(); if (meds.isEmpty()) return
        AlertDialog.Builder(a).setTitle("Dose timing").setItems(meds.map { it.optString("medication_name") + " · " + (MotorLogic.rolling(it).takeIf { m -> m > 0 }?.let { m -> "every ${m / 60.0} h after last dose" } ?: "fixed times") }.toTypedArray()) { _, i ->
            val p = meds[i]; val opts = listOf(0, 180, 210, 240, 270, 300, 330, 360)
            AlertDialog.Builder(a).setTitle(p.optString("medication_name"))
                .setItems(opts.map { if (it == 0) "Fixed times only" else "Every ${it / 60}h${if (it % 60 > 0) " ${it % 60}m" else ""} after actual dose" }.toTypedArray()) { _, j ->
                    try { store.setRolling(p.getString("id"), opts[j]); refresh() } catch (e: Exception) { AlertDialog.Builder(a).setMessage(e.message).setPositiveButton("OK", null).show() }
                }.show()
        }.show()
    }
}
