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
    private var undo: (() -> Unit)? = null
    private val ink = Color.rgb(28, 47, 56)
    private val ivory = Color.rgb(252, 248, 240)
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
        panel.addView(action(day.format(DateTimeFormatter.ofPattern("EEEE, MMM d · yyyy"))) {
            val picker = android.app.DatePickerDialog(a, { _, y, m, d ->
                day = LocalDate.of(y, m + 1, d); undo = null; refresh()
            }, day.year, day.monthValue - 1, day.dayOfMonth)
            picker.datePicker.maxDate = System.currentTimeMillis(); picker.show()
        })
        panel.addView(label("Drag up or down to record how you feel now. Drag sideways to rotate the lap. Release to save."))
        val status = label(if (day == LocalDate.now()) "Ready · tap the graph to record" else "Past day · viewing only")
        val entries = store.rhythmEntries().filter { RhythmLogic.onDay(it.getLong("at_ms"), day) }
        val doses = store.entries().filter { it.optString("kind") == "medication" }
            .mapNotNull { e -> DailyLogic.actualTime(e)?.takeIf { it <= System.currentTimeMillis() && RhythmLogic.onDay(it, day) }?.let { it to e } }
        val graph = RhythmView(a, day, entries, doses,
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
        panel.addView(graph, LinearLayout.LayoutParams(-1, dp(430)))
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

private class RhythmView(
    context: Context, private val day: LocalDate, private val entries: List<JSONObject>,
    private val doses: List<Pair<Long, JSONObject>>, private val preview: (Int) -> Unit,
    private val cancelled: () -> Unit, private val save: (Int, Long) -> Unit,
    private val dose: (JSONObject, Long) -> Unit
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Color.rgb(28, 47, 56)
    private val teal = Color.rgb(0, 125, 121)
    private val amber = Color.rgb(191, 113, 30)
    private val plum = Color.rgb(126, 68, 131)
    private var lapRotation = Math.PI / 2 - angle(System.currentTimeMillis())
    private var downX = 0f; private var downY = 0f; private var startRotation = 0.0
    private var mode = 0 // 0 pending tap, 1 rotate, 2 record
    private var pending: Int? = null
    private var gestureAt = 0L
    private var cancelledGesture = false
    private val hits = mutableListOf<Triple<PointF, Long, JSONObject>>()
    private val ticker = object : Runnable { override fun run() { invalidate(); postDelayed(this, 30000) } }
    init {
        isFocusable = true; isClickable = true
        contentDescription = "Daily rhythm graph. Swipe vertically to record a feeling now; swipe horizontally to rotate. Double tap with a screen reader to enter a feeling."
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); post(ticker) }
    override fun onDetachedFromWindow() { removeCallbacks(ticker); super.onDetachedFromWindow() }
    private fun angle(at: Long) = RhythmLogic.fraction(at, day) * Math.PI * 2 - Math.PI / 2
    private fun point(at: Long, score: Int = 0): PointF {
        val t = angle(at) + lapRotation
        return PointF(320f + 225f * cos(t).toFloat(), 250f + 72f * sin(t).toFloat() - score * 1.14f)
    }
    private fun ellipse(c: Canvas, score: Int, color: Int, dashed: Boolean = false) {
        paint.color = color; paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.6f
        paint.pathEffect = if (dashed) DashPathEffect(floatArrayOf(6f, 6f), 0f) else null
        c.drawOval(95f, 178f - score * 1.14f, 545f, 322f - score * 1.14f, paint)
        paint.pathEffect = null; paint.style = Paint.Style.FILL
    }
    private fun text(c: Canvas, value: String, x: Float, y: Float, color: Int = ink, size: Float = 17f) {
        paint.color = color; paint.textSize = size; paint.style = Paint.Style.FILL; paint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        c.drawText(value, x, y, paint)
    }
    override fun onDraw(c: Canvas) {
        super.onDraw(c); c.save(); c.scale(width / 600f, height / 500f)
        c.drawColor(Color.rgb(252, 248, 240))
        text(c, "HOW I FEEL", 20f, 30f, size = 17f)
        ellipse(c, 100, Color.rgb(218, 232, 223)); ellipse(c, -100, Color.rgb(238, 222, 204))
        paint.color = Color.argb(24, 0, 125, 121)
        c.drawOval(95f, 178f, 545f, 322f, paint)
        ellipse(c, 0, Color.rgb(150, 163, 161)); ellipse(c, -20, plum, true)
        paint.color = Color.rgb(157, 164, 163); paint.strokeWidth = 1f
        c.drawLine(70f, 105f, 70f, 365f, paint)
        for (s in listOf(100, 50, 0, -50, -100)) text(c, RhythmLogic.signed(s), 12f, 250f - s * 1.14f + 6f, size = 17f)
        // Time ticks derive from the viewed day and retain local labels on DST transitions.
        val zone = ZoneId.systemDefault()
        for (h in 0..23 step 3) {
            val at = day.atTime(h, 0).atZone(zone).toInstant().toEpochMilli(); val p = point(at)
            paint.color = Color.rgb(117, 132, 135); c.drawCircle(p.x, p.y, 3f, paint)
            text(c, "%02d:00".format(h), p.x - 22, p.y + 23, size = 15f)
        }
        var previous: JSONObject? = null
        for (entry in entries) {
            val at = entry.getLong("at_ms"); val s = entry.getInt("score"); val p = point(at, s); val base = point(at)
            paint.color = Color.rgb(193, 201, 192); paint.strokeWidth = 1f
            c.drawLine(p.x, p.y, base.x, base.y, paint)
            val last = previous
            if (last != null && at - last.getLong("at_ms") in 1L..5400000L) {
                val before = point(last.getLong("at_ms"), last.getInt("score"))
                val lastBase = point(last.getLong("at_ms"))
                val curtain = Path().apply {
                    moveTo(before.x, before.y); lineTo(p.x, p.y)
                    lineTo(base.x, base.y); lineTo(lastBase.x, lastBase.y); close()
                }
                paint.color = if (s >= 0) Color.argb(36, 0, 125, 121) else Color.argb(36, 191, 113, 30)
                c.drawPath(curtain, paint)
                paint.color = if (s >= 0) teal else amber; paint.strokeWidth = 3f
                paint.pathEffect = DashPathEffect(floatArrayOf(4f, 5f), 0f)
                c.drawLine(before.x, before.y, p.x, p.y, paint); paint.pathEffect = null
            }
            paint.color = if (s >= 0) teal else amber; c.drawCircle(p.x, p.y, 5.5f, paint); previous = entry
        }
        hits.clear()
        for ((at, entry) in doses) {
            val p = point(at); hits.add(Triple(p, at, entry))
            paint.color = plum; c.drawCircle(p.x, p.y, 11f, paint)
            paint.color = Color.WHITE; paint.strokeWidth = 4f
            c.drawLine(p.x - 4, p.y + 4, p.x + 4, p.y - 4, paint)
        }
        if (day == LocalDate.now()) {
            val at = if (pending != null) gestureAt else System.currentTimeMillis()
            val base = point(at); val s = pending ?: 0; val p = point(at, s)
            paint.color = teal; paint.strokeWidth = 2f
            c.drawLine(base.x, base.y - 114, base.x, base.y + 114, paint)
            paint.color = Color.argb(40, 0, 125, 121); c.drawCircle(p.x, p.y, 24f, paint)
            paint.color = teal; c.drawCircle(p.x, p.y, 12f, paint)
            val x = (p.x - 48).coerceIn(85f, 440f)
            text(c, if (pending == null) "NOW · tap / drag" else "NOW · ${RhythmLogic.signed(s)}", x, (p.y - 32).coerceAtLeast(58f), teal, 18f)
        }
        text(c, "−20 personal reference", 90f, 423f, plum, 17f)
        text(c, "↔ Rotate the lap      ↕ Record at Now", 90f, 462f, size = 18f)
        c.restore()
    }
    private fun score(y: Float): Int = RhythmLogic.scoreAt(y * 500f / height, point(gestureAt).y, 114f)
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                downX = e.x; downY = e.y; startRotation = lapRotation; mode = 0; pending = null
                gestureAt = System.currentTimeMillis(); cancelledGesture = false; return true
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                cancelledGesture = true; pending = null; parent?.requestDisallowInterceptTouchEvent(false)
                cancelled(); invalidate(); return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (cancelledGesture) return true
                val dx = e.x - downX; val dy = e.y - downY
                if (mode == 0 && hypot(dx.toDouble(), dy.toDouble()) > ViewConfiguration.get(context).scaledTouchSlop) {
                    mode = if (abs(dx) > abs(dy)) 1 else 2
                }
                if (mode == 1) lapRotation = startRotation + dx / width * Math.PI * 2
                if (mode == 2 && day == LocalDate.now()) { pending = score(e.y); preview(pending!!) }
                invalidate(); return true
            }
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (cancelledGesture) return true
                if (mode == 0) {
                    val x = e.x * 600 / width; val y = e.y * 500 / height
                    val hit = hits.minByOrNull { hypot((it.first.x - x).toDouble(), (it.first.y - y).toDouble()) }
                    if (hit != null && hypot((hit.first.x - x).toDouble(), (hit.first.y - y).toDouble()) < 24) {
                        dose(hit.third, hit.second); return true
                    }
                    if (day == LocalDate.now()) pending = score(e.y)
                }
                if (day == LocalDate.now()) pending?.let { save(it, gestureAt) }
                pending = null; invalidate(); return true
            }
        }
        return true
    }
    override fun performClick(): Boolean {
        super.performClick()
        if (day != LocalDate.now()) return true
        val picker = NumberPicker(context).apply {
            minValue = 0; maxValue = 200; value = 100; wrapSelectorWheel = false
            displayedValues = (-100..100).map { RhythmLogic.signed(it) }.toTypedArray()
            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        AlertDialog.Builder(context).setTitle("How I feel now").setView(picker)
            .setPositiveButton("Record") { _, _ -> save(picker.value - 100, System.currentTimeMillis()) }
            .setNegativeButton("Cancel", null).show()
        return true
    }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
    }
}
