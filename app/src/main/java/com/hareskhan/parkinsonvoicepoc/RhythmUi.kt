package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.*
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.math.*

/** Native offline canvas: horizontal gestures rotate, vertical gestures record at the current time. */
class RhythmUi(private val a: Activity, private val store: EntryStore) {
    private var day = LocalDate.now()
    private var window = RhythmWindow.day(day)
    private var yaw = 0.0
    private var undo: (() -> Unit)? = null
    private val ink = Color.rgb(231, 236, 239)
    private val ivory = Color.rgb(21, 23, 25)
    private fun dp(n: Int) = (n * a.resources.displayMetrics.density).toInt()
    private fun label(value: String, size: Float = 17f) = TextView(a).apply {
        text = value; textSize = size; setTextColor(ink); setPadding(dp(12), dp(8), dp(12), dp(8))
    }
    private fun action(value: String, fn: () -> Unit) = Button(a).apply {
        text = value; isAllCaps = false; textSize = 17f; minHeight = dp(56); setOnClickListener { fn() }
    }
    fun render(parent: LinearLayout) {
        val panel = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(ivory) }
        parent.addView(panel)
        fun refresh() { panel.removeAllViews(); fill(panel, ::refresh) }
        refresh()
    }
    private fun fill(panel: LinearLayout, refresh: () -> Unit) {
        panel.addView(label("Your 24-hour lap", 27f))
        val days=LinearLayout(a).apply{orientation=LinearLayout.HORIZONTAL}
        fun moveDay(delta:Long){day=day.plusDays(delta);window=RhythmWindow.day(day);yaw=0.0;undo=null;refresh()}
        days.addView(action("‹"){moveDay(-1)}.apply{contentDescription="Previous day"},LinearLayout.LayoutParams(dp(48),dp(56)))
        days.addView(action(day.format(DateTimeFormatter.ofPattern("EEE, MMM d · yyyy"))) {
            val picker=android.app.DatePickerDialog(a,{_,y,m,d->day=LocalDate.of(y,m+1,d);window=RhythmWindow.day(day);yaw=0.0;undo=null;refresh()},day.year,day.monthValue-1,day.dayOfMonth)
            picker.datePicker.maxDate=System.currentTimeMillis();picker.show()
        },LinearLayout.LayoutParams(0,-2,1f))
        days.addView(action("›"){moveDay(1)}.apply{contentDescription="Next day";isEnabled=day<LocalDate.now()},LinearLayout.LayoutParams(dp(48),dp(56)))
        panel.addView(days)
        panel.addView(label(if(day==LocalDate.now())"Drag vertically to record · sideways to rotate · pinch to zoom" else "Rotate and pinch to explore this past day. Viewing does not record feelings.", 15f))
        val status = label(if (day == LocalDate.now()) "Ready · tap the graph to record" else "Past day · viewing only")
        val entries = store.rhythmEntries().filter { RhythmLogic.onDay(it.getLong("at_ms"), day) }
        val doses = store.entries().filter { it.optString("kind") == "medication" }
            .mapNotNull { e -> DailyLogic.actualTime(e)?.takeIf { it <= System.currentTimeMillis() && RhythmLogic.onDay(it, day) }?.let { it to e } }
        val interval = action(windowLabel()) { chooseWindow(doses, refresh) }
        panel.addView(interval)
        if(window != RhythmWindow.day(day))panel.addView(action("Show full day"){window=RhythmWindow.day(day);refresh()})
        val graph = RhythmGraph(a, day, entries, doses, window, yaw,
            windowChanged = { w, angle -> window=w;yaw=angle;interval.text=windowLabel() },
            preview = { status.text = "How I feel: ${RhythmLogic.signed(it)} · release to save" },
            cancelled = { status.text = "Gesture cancelled · nothing recorded" },
            save = { score, at ->
                val entry = JSONObject().put("id", UUID.randomUUID().toString()).put("score", score).put("at_ms", at)
                try {
                    store.saveRhythm(entry)
                    undo = { store.removeRhythm(entry.getString("id")) }; refresh()
                    Toast.makeText(a, "Saved ${RhythmLogic.signed(score)} · ${clock(at)}", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) { failure(e) }
            }, dose = { e, at ->
                AlertDialog.Builder(a).setTitle(e.optString("medication_name"))
                    .setMessage("Taken ${DailyLogic.time(at)}\n${e.optString("dose")}\nRecorded actual time")
                    .setPositiveButton("Done", null).show()
            })
        val chartHeight=((a.resources.displayMetrics.widthPixels-dp(48))*0.8f).toInt().coerceIn(dp(290),dp(540))
        panel.addView(graph, LinearLayout.LayoutParams(-1, chartHeight))
        panel.addView(status)
        panel.addView(label("+100 Feeling my best\n0 Neutral · neither ON nor OFF\n−100 My worst OFF"))
        panel.addView(label("Dashed plum line: −20 personal reference. Points are your reports; dotted links only join reports within 90 minutes. Gaps mean unknown. Pill checkpoints show actual logged doses, not planned times.", 14f))
        if (undo != null) panel.addView(action("Undo last change") {
            try { undo?.invoke(); undo = null; refresh() } catch (e: Exception) { failure(e) }
        })
        if (entries.isEmpty()) panel.addView(label("No feelings recorded for this day. Your first touch starts your history."))
        else panel.addView(label("Recorded feelings · tap to correct", 21f))
        for (entry in entries.reversed()) panel.addView(action("${clock(entry.getLong("at_ms"))}   ${RhythmLogic.signed(entry.getInt("score"))}") { edit(entry, refresh) })
        panel.addView(label("Your personal feeling scale, not measured medication effectiveness or advice to change dose timing.", 14f))
    }
    fun saveState(state:android.os.Bundle){state.putString("rhythm_day",day.toString());state.putLong("rhythm_start",window.start);state.putLong("rhythm_end",window.end);state.putDouble("rhythm_yaw",yaw)}
    fun restoreState(state:android.os.Bundle){
        try{val restored=LocalDate.parse(state.getString("rhythm_day"));require(restored<=LocalDate.now());val bounds=RhythmWindow.day(restored)
            val w=RhythmWindow(state.getLong("rhythm_start"),state.getLong("rhythm_end"));require(w.start>=bounds.start && w.end<=bounds.end)
            day=restored;window=w;yaw=state.getDouble("rhythm_yaw").takeIf{it.isFinite()}?:0.0
        }catch(_:Exception){day=LocalDate.now();window=RhythmWindow.day(day);yaw=0.0}
    }
    private fun windowLabel()=if(window==RhythmWindow.day(day))"Full day · choose a dose interval"else "${clock(window.start)} → ${clock(window.end)} · choose interval"
    private fun chooseWindow(doses:List<Pair<Long,JSONObject>>,refresh:()->Unit){
        val options=RhythmWindows.betweenDoses(doses)
        val labels=listOf("Full day")+options.map{"${it.label} · ${clock(it.window.start)}–${clock(it.window.end)}"}+"Choose time window"
        AlertDialog.Builder(a).setTitle("Focus on a time window").setItems(labels.toTypedArray()){_,i->
            when{
                i==0->{window=RhythmWindow.day(day);refresh()}
                i<=options.size->{window=options[i-1].window;refresh()}
                else->chooseTimes(refresh)
            }
        }.show()
    }
    private fun chooseTimes(refresh:()->Unit){
        fun pick(title:String,chosen:(Int,Int)->Unit){val t=TimePicker(a).apply{setIs24HourView(false);hour=8;minute=0}
            AlertDialog.Builder(a).setTitle(title).setView(t).setPositiveButton("Use time"){_,_->chosen(t.hour,t.minute)}.setNegativeButton("Cancel",null).show()}
        pick("Window start"){h,m->val start=day.atTime(h,m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            pick("Window end"){eh,em->try{val end=day.atTime(eh,em).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();require(end>start){"Choose an end after the start on this day."};window=RhythmWindow(start,end);refresh()}catch(e:Exception){failure(e)}}}
    }
    private fun edit(original: JSONObject, refresh: () -> Unit) {
        val entry = JSONObject(original.toString())
        val body = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(8)) }
        val picker = NumberPicker(a).apply {
            minValue = 0; maxValue = 200; displayedValues = (-100..100).map { RhythmLogic.signed(it) }.toTypedArray()
            value = entry.getInt("score") + 100; wrapSelectorWheel = false
            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        body.addView(label("Correct your recorded feeling")); body.addView(picker)
        val time = action(DailyLogic.time(entry.getLong("at_ms"))) {}
        time.setOnClickListener { DailyUi(a, store, {}).pickTime(entry.getLong("at_ms")) {
            entry.put("at_ms", it); time.text = DailyLogic.time(it)
        } }; body.addView(time)
        val dialog = AlertDialog.Builder(a).setTitle("Correct entry").setView(body)
            .setPositiveButton("Save", null).setNegativeButton("Cancel", null).setNeutralButton("Delete", null).create()
        dialog.setOnShowListener {
            dialog.getButton(-1).setOnClickListener {
                try {
                    entry.put("score", picker.value - 100); store.saveRhythm(entry)
                    undo = { store.saveRhythm(original) }; dialog.dismiss(); refresh()
                } catch (e: Exception) { failure(e) }
            }
            dialog.getButton(-3).setOnClickListener {
                AlertDialog.Builder(a).setTitle("Delete this feeling entry?").setPositiveButton("Delete") { _, _ ->
                    try { store.removeRhythm(entry.getString("id")); undo = { store.saveRhythm(original) }; dialog.dismiss(); refresh() }
                    catch (e: Exception) { failure(e) }
                }.setNegativeButton("Keep", null).show()
            }
        }; dialog.show()
    }
    private fun failure(e: Exception) { AlertDialog.Builder(a).setTitle("Could not save change").setMessage(e.message ?: "Please retry.").setPositiveButton("OK", null).show() }
    private fun clock(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("h:mm a"))
}
