package com.hareskhan.parkinsonvoicepoc

import android.content.Context
import android.graphics.*
import android.view.View

/** Canvas chart drawing shared by the in-app Trends screen (dark) and the PDF report (light). */
object TrendCharts {
    data class Palette(val text: Int, val muted: Int, val grid: Int, val ghost: Int, val dose: Int, val textSize: Float, val density: Float)
    fun dark(density: Float) = Palette(Look.white, Look.muted, Color.rgb(52, 56, 62), Color.rgb(78, 83, 92), Color.rgb(232, 190, 103), 13f * density, density)
    fun light() = Palette(Color.rgb(20, 22, 26), Color.rgb(96, 102, 110), Color.rgb(222, 225, 230), Color.rgb(196, 201, 208), Color.rgb(176, 120, 20), 8f, 0.62f)
    fun color(m: TrendsLogic.Metric) = when (m) {
        TrendsLogic.Metric.TREMOR -> Look.accent; TrendsLogic.Metric.STIFFNESS -> Look.sleep
        TrendsLogic.Metric.SLOWNESS -> Color.rgb(30, 200, 190); TrendsLogic.Metric.DYSKINESIA -> Look.dysk; TrendsLogic.Metric.OFF -> Look.off
    }
    val PROTEIN = Color.rgb(64, 214, 138)
    fun scaleMax(metric: TrendsLogic.Metric, values: List<Double?>) = if (metric.episodes) maxOf(3.0, kotlin.math.ceil(values.filterNotNull().maxOrNull() ?: 0.0)) else 4.0
    private fun paint(color: Int, size: Float = 0f, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; textSize = size; typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    /** Bars per label; [previous] draws thin ghost bars for week-over-week. Null = no data (dash shown). */
    fun bars(c: Canvas, r: RectF, labels: List<String>, current: List<Double?>, previous: List<Double?>?, maxY: Double, color: Int, p: Palette, showValues: Boolean = true) {
        val d = p.density; val axis = p.textSize * 1.6f; val top = r.top + p.textSize * 1.4f
        val plot = RectF(r.left + p.textSize * 1.6f, top, r.right, r.bottom - axis)
        val grid = paint(p.grid).apply { strokeWidth = maxOf(1f, d) }; val small = paint(p.muted, p.textSize * .85f)
        val steps = if (maxY <= 4.0) maxY.toInt() else 3
        for (i in 0..steps) {
            val y = plot.bottom - plot.height() * i / steps
            c.drawLine(plot.left, y, plot.right, y, grid)
            c.drawText(TrendsLogic.fmt(maxY * i / steps), r.left, y + small.textSize * .35f, small)
        }
        val n = labels.size; val slot = plot.width() / n; val bar = slot * .56f; val radius = 4f * d
        val fill = paint(color); val ghost = paint(p.ghost); val value = paint(p.text, p.textSize * .9f, true).apply { textAlign = Paint.Align.CENTER }
        val label = paint(p.muted, p.textSize).apply { textAlign = Paint.Align.CENTER }
        for (i in 0 until n) {
            val cx = plot.left + slot * (i + .5f)
            // Grouped bars: week before (ghost, left) and this period (color, right).
            val gap = slot * .03f; val curLeft = if (previous != null) cx + gap else cx - bar / 2
            previous?.getOrNull(i)?.let { v -> val h = maxOf((v / maxY).toFloat().coerceIn(0f, 1f) * plot.height(), 2f * d); c.drawRoundRect(RectF(cx - bar / 2 - slot * .06f, plot.bottom - h, cx - gap, plot.bottom), radius, radius, ghost) }
            val v = current.getOrNull(i)
            val curRight = if (previous != null) cx + bar / 2 + slot * .06f else cx + bar / 2
            if (v == null) c.drawText("–", (curLeft + curRight) / 2, plot.bottom - 4 * d, label)
            else {
                val h = maxOf((v / maxY).toFloat().coerceIn(0f, 1f) * plot.height(), 2f * d)
                c.drawRoundRect(RectF(curLeft, plot.bottom - h, curRight, plot.bottom), radius, radius, fill)
                if (showValues) c.drawText(TrendsLogic.fmt(v), (curLeft + curRight) / 2, plot.bottom - h - 4 * d, value)
            }
            if (n <= 8 || i % 2 == (n - 1) % 2) c.drawText(labels[i], cx, r.bottom - axis * .25f, label)
        }
    }

    /** 24 hourly bars with dose markers (pill dots) under the hours when doses were taken. */
    fun hours(c: Canvas, r: RectF, values: List<Double?>, doseHours: IntArray, maxY: Double, color: Int, p: Palette, firstHour: Int = 5, proteinHours: IntArray? = null) {
        val d = p.density; val hoursShown = (firstHour..23).toList()
        val doseBand = p.textSize * 1.5f; val axis = p.textSize * 1.6f
        val proteinBand = if (proteinHours != null) p.textSize * 1.5f else 0f
        val plot = RectF(r.left + p.textSize * 1.6f, r.top + p.textSize * .6f, r.right, r.bottom - axis - doseBand - proteinBand)
        val grid = paint(p.grid).apply { strokeWidth = maxOf(1f, d) }; val small = paint(p.muted, p.textSize * .85f)
        val steps = if (maxY <= 4.0) maxY.toInt().coerceAtLeast(1) else 2
        for (i in 0..steps) { val y = plot.bottom - plot.height() * i / steps; c.drawLine(plot.left, y, plot.right, y, grid); c.drawText(TrendsLogic.fmt(maxY * i / steps), r.left, y + small.textSize * .35f, small) }
        val slot = plot.width() / hoursShown.size; val fill = paint(color); val dose = paint(p.dose)
        val label = paint(p.muted, p.textSize * .9f).apply { textAlign = Paint.Align.CENTER }
        for ((i, h) in hoursShown.withIndex()) {
            val cx = plot.left + slot * (i + .5f)
            values.getOrNull(h)?.takeIf { it > 0.0 }?.let { v -> val bh = maxOf((v / maxY).toFloat().coerceIn(0f, 1f) * plot.height(), 1.5f * d); c.drawRoundRect(RectF(cx - slot * .34f, plot.bottom - bh, cx + slot * .34f, plot.bottom), 2f * d, 2f * d, fill) }
            if (doseHours[h] > 0) {
                val cy = plot.bottom + doseBand / 2; val rr = minOf(slot * .32f, doseBand * .32f)
                c.drawRoundRect(RectF(cx - rr, cy - rr * .62f, cx + rr, cy + rr * .62f), rr, rr, dose)
                if (doseHours[h] > 1) c.drawText(doseHours[h].toString(), cx, cy - rr * .9f, paint(p.dose, p.textSize * .7f, true).apply { textAlign = Paint.Align.CENTER })
            }
            if (proteinHours != null && proteinHours[h] > 0) {
                // Protein meal marker: green diamond in its own band under the dose band; a number shows several meals.
                val cy = plot.bottom + doseBand + proteinBand / 2; val s = minOf(slot * .34f, proteinBand * .36f)
                val diamond = Path().apply { moveTo(cx, cy - s); lineTo(cx + s, cy); lineTo(cx, cy + s); lineTo(cx - s, cy); close() }
                c.drawPath(diamond, paint(PROTEIN))
                if (proteinHours[h] > 1) c.drawText(proteinHours[h].toString(), cx, cy - s * 1.15f, paint(PROTEIN, p.textSize * .7f, true).apply { textAlign = Paint.Align.CENTER })
            }
            if (h % 3 == 0) c.drawText(when { h == 0 -> "12a"; h < 12 -> "${h}a"; h == 12 -> "12p"; else -> "${h - 12}p" }, cx, r.bottom - axis * .2f, label)
        }
    }

    /** Lines across weeks for several symptom metrics (PDF weekly trend chart). */
    fun lines(c: Canvas, r: RectF, labels: List<String>, series: Map<TrendsLogic.Metric, List<Double?>>, maxY: Double, p: Palette) {
        val d = p.density; val axis = p.textSize * 1.6f
        val plot = RectF(r.left + p.textSize * 1.6f, r.top + p.textSize * .6f, r.right - p.textSize, r.bottom - axis)
        val grid = paint(p.grid).apply { strokeWidth = maxOf(1f, d) }; val small = paint(p.muted, p.textSize * .85f)
        val steps = maxY.toInt().coerceIn(1, 4)
        for (i in 0..steps) { val y = plot.bottom - plot.height() * i / steps; c.drawLine(plot.left, y, plot.right, y, grid); c.drawText(TrendsLogic.fmt(maxY * i / steps), r.left, y + small.textSize * .35f, small) }
        val n = labels.size; val x = { i: Int -> if (n == 1) plot.centerX() else plot.left + plot.width() * i / (n - 1) }
        val label = paint(p.muted, p.textSize * .9f).apply { textAlign = Paint.Align.CENTER }
        for (i in 0 until n) if (n <= 8 || i % 2 == (n - 1) % 2) c.drawText(labels[i], x(i), r.bottom - axis * .2f, label)
        for ((m, values) in series) {
            val line = paint(color(m)).apply { style = Paint.Style.STROKE; strokeWidth = 2.2f * d * 1.6f; strokeCap = Paint.Cap.ROUND }
            val dot = paint(color(m)); var prev: PointF? = null
            for (i in 0 until n) {
                val v = values.getOrNull(i) ?: run { prev = null; null } ?: continue
                val pt = PointF(x(i), plot.bottom - (v / maxY).toFloat().coerceIn(0f, 1f) * plot.height())
                prev?.let { c.drawLine(it.x, it.y, pt.x, pt.y, line) }; c.drawCircle(pt.x, pt.y, 3.2f * d * 1.6f, dot); prev = pt
            }
        }
    }
}

/** A View that delegates drawing to a lambda; used for the hand-built Trends charts. */
class ChartView(c: Context, private val describe: String, private val draw: (Canvas, RectF) -> Unit) : View(c) {
    init {
        contentDescription = describe
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        isFocusable = true
        isClickable = false
    }
    override fun onDraw(canvas: Canvas) { draw(canvas, RectF(paddingLeft.toFloat(), paddingTop.toFloat(), (width - paddingRight).toFloat(), (height - paddingBottom).toFloat())) }
}
