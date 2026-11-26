package com.hareskhan.parkinsonvoicepoc

import android.graphics.*
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Renders the doctor-visit report with Android's built-in PdfDocument (US Letter, no extra libraries). */
object DoctorReportPdf {
    private const val W = 612; private const val H = 792; private const val M = 42f
    private val ink = Color.rgb(20, 22, 26); private val muted = Color.rgb(96, 102, 110); private val rule = Color.rgb(222, 225, 230)
    private val brand = Color.rgb(36, 92, 196)

    /** Where pages are drawn. Production uses PdfDocument; tests render the very same drawing code to bitmaps. */
    interface PageSink { fun start(number: Int): Canvas; fun finish() }
    private class PdfSink(val doc: PdfDocument) : PageSink {
        var page: PdfDocument.Page? = null
        override fun start(number: Int): Canvas { page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, number).create()); return page!!.canvas }
        override fun finish() { page?.let { doc.finishPage(it) }; page = null }
    }

    private class Writer(val sink: PageSink, val report: ReportLogic.Report, val version: String) {
        var canvas: Canvas? = null; var y = 0f; var number = 0
        val c: Canvas get() = canvas!!
        fun paint(size: Float, color: Int = ink, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL) }
        fun newPage() {
            finishPage(); number++
            canvas = sink.start(number); y = M
            if (report.sample) watermark()
            val f = paint(7.5f, muted)
            c.drawText("Parkinson’s Tracker $version · self-reported patient log · not a medical record", M, H - 22f, f)
            c.drawText("Page $number", W - M - f.measureText("Page $number"), H - 22f, f)
        }
        fun finishPage() { if (canvas != null) sink.finish(); canvas = null }
        fun watermark() {
            val p = paint(64f, Color.argb(30, 220, 40, 40), true)
            c.save(); c.rotate(-30f, W / 2f, H / 2f); val t = "SAMPLE · DEMO DATA"; c.drawText(t, W / 2f - p.measureText(t) / 2, H / 2f, p); c.restore()
            val band = paint(8.5f, Color.WHITE, true).apply { letterSpacing = .04f }; c.drawRect(0f, 0f, W.toFloat(), 16f, Paint().apply { color = Color.rgb(200, 40, 40) })
            c.drawText("SAMPLE REPORT WITH DEMO DATA — NOT A REAL PATIENT", M, 11.5f, band)
        }
        fun need(h: Float) { if (canvas == null || y + h > H - 40f) newPage() }
        fun wrap(text: String, p: Paint, width: Float): List<String> {
            val out = mutableListOf<String>()
            for (para in text.split("\n")) {
                var line = ""
                for (word in para.split(" ")) {
                    val t = if (line.isEmpty()) word else "$line $word"
                    if (p.measureText(t) <= width) line = t else { if (line.isNotEmpty()) out.add(line); line = word }
                }
                out.add(line)
            }
            return out
        }
        fun text(t: String, size: Float = 9.5f, color: Int = ink, bold: Boolean = false, indent: Float = 0f, after: Float = 3f) {
            val p = paint(size, color, bold)
            for (l in wrap(t, p, W - 2 * M - indent)) { need(size * 1.35f); y += size; c.drawText(l, M + indent, y, p); y += size * .35f }
            y += after
        }
        fun heading(t: String) {
            need(44f); y += 12f
            c.drawText(t.uppercase(), M, y + 10f, paint(10f, brand, true).apply { letterSpacing = .08f }); y += 15f
            c.drawLine(M, y, W - M, y, Paint().apply { color = rule; strokeWidth = .8f }); y += 7f
        }
        fun table(cols: List<Float>, header: List<String>, rows: List<List<String>>) {
            val hp = paint(8f, muted, true); val bp = paint(9f)
            var x = M
            if (header.any { it.isNotBlank() }) { need(16f); for ((i, h) in header.withIndex()) { c.drawText(h, x, y + 9f, hp); x += cols[i] }; y += 14f }
            for (r in rows) {
                val cells = r.mapIndexed { i, v -> wrap(v, bp, cols[i] - 6f) }; val lines = cells.maxOf { it.size }
                need(lines * 12f + 4f); x = M
                for ((i, cell) in cells.withIndex()) { for ((j, l) in cell.withIndex()) c.drawText(l, x, y + 9f + j * 12f, if (i == 0) paint(9f, ink, true) else bp); x += cols[i] }
                y += lines * 12f + 3f; c.drawLine(M, y, W - M, y, Paint().apply { color = rule; strokeWidth = .5f }); y += 3f
            }
        }
    }

    fun write(report: ReportLogic.Report, out: OutputStream, version: String, zone: ZoneId = ZoneId.systemDefault()) {
        val doc = PdfDocument()
        try { draw(report, PdfSink(doc), version, zone); doc.writeTo(out) } finally { doc.close() }
    }

    /** Draws every page of the report into [sink]. */
    fun draw(report: ReportLogic.Report, sink: PageSink, version: String, zone: ZoneId = ZoneId.systemDefault()) {
        run {
            val w = Writer(sink, report, version); w.newPage()
            val df = DateTimeFormatter.ofPattern("MMM d, yyyy"); val tf = DateTimeFormatter.ofPattern("MMM d, h:mm a")
            fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone)
            // Header
            w.y += if (report.sample) 10f else 0f
            w.c.drawText("Doctor visit summary", M, w.y + 20f, w.paint(20f, ink, true)); w.y += 28f
            w.text("Patient: ${report.name}", 11f, bold = true, after = 1f)
            w.text("Period: ${report.from.format(df)} – ${report.to.format(df)} (${java.time.temporal.ChronoUnit.DAYS.between(report.from, report.to) + 1} days) · Generated ${at(report.generatedAt).format(tf)}", 9f, muted, after = 1f)
            w.text("From the patient’s own taps and voice check-ins in Parkinson’s Tracker. Times are local. Please confirm details with the patient.", 8.5f, muted)

            // At a glance
            w.heading("At a glance")
            val on = report.stateMinutes[MotorLogic.ON] ?: 0; val off = report.stateMinutes[MotorLogic.OFF] ?: 0; val dysk = report.stateMinutes[MotorLogic.DYSK] ?: 0
            val awake = (on + off + dysk).coerceAtLeast(1)
            val days = report.checkInDays.coerceAtLeast(1)
            val glance = listOf(
                "OFF time" to if (on + off + dysk == 0L) "—" else "${off * 100 / awake}% of observed awake time · ~${TrendsLogic.hm(off / days)} per logged day",
                "ON with dyskinesia" to if (on + off + dysk == 0L) "—" else "${dysk * 100 / awake}% of observed awake time",
                "OFF episodes" to "${report.offEpisodes} (${report.checkIns} check-ins on ${report.checkInDays} days)",
                "Dose → wearing off" to (report.wearingOff.takeIf { it.isNotEmpty() }?.let { "average ${TrendsLogic.hm(it.average().toLong())}, range ${TrendsLogic.hm(it.min())}–${TrendsLogic.hm(it.max())} (${it.size} doses)" } ?: "Not enough data"),
                "OFF before next dose" to if (report.doseIntervals == 0) "Not enough data" else "${report.offBeforeNext} of ${report.doseIntervals} same-day dose intervals",
                "Protein meals" to if (report.proteinMeals == 0) "None marked in this period (tap “Ate protein” on Home to track)" else "${report.proteinMeals} marked by the patient",
                "Protein near Crexont" to if (report.proteinMeals == 0) "—" else "Protein meals within 1 h of a Crexont dose: ${report.proteinNearDose} of ${report.proteinMeals}")
            w.table(listOf(140f, W - 2 * M - 140f), listOf("", ""), glance.map { listOf(it.first, it.second) })

            // Medications
            w.heading("Medications and schedule")
            if (report.medications.isEmpty()) w.text("No medications saved.", color = muted)
            else w.table(listOf(130f, W - 2 * M - 130f), listOf("MEDICATION", "STRENGTH · AMOUNT — SCHEDULE"), report.medications.map { listOf(it.optString("medication_name"), ReportLogic.medLine(it)) })

            // Adherence
            w.heading("Dose adherence")
            w.text("On time = within ${ReportLogic.LATE_GRACE_MIN} min of the planned time or rolling interval. For rolling doses, a gap over 1.75× the interval counts as a possible missed dose.", 8.5f, muted)
            w.table(listOf(110f, 52f, 40f, 48f, W - 2 * M - 250f), listOf("MEDICATION", "ON TIME", "LATE", "MISSED", "HOW MEASURED"),
                report.adherence.map { listOf(it.name, it.onTime.toString(), it.late.toString(), it.missed.toString(), it.method + if (it.extra > 0) " · ${it.extra} extra/unplanned" else "") })

            // Symptoms
            w.heading("Symptoms (0 none – 4 very severe)")
            val labels = mapOf("tremor" to "Tremor", "stiffness" to "Stiffness", "slowness" to "Slowness", "dyskinesia" to "Dyskinesia", "freezing" to "Freezing", "speech" to "Speech")
            val sym = report.symptomAverages.filterValues { it != null }
            if (sym.isEmpty()) w.text("No symptom severities recorded in this period.", color = muted)
            else {
                w.need(sym.size * 18f + 20f) // keep the table on one page so the bars line up
                w.table(listOf(130f, 60f, W - 2 * M - 190f), listOf("SYMPTOM", "AVERAGE", ""), sym.map { (k, v) -> listOf(labels[k] ?: k, TrendsLogic.fmt(v!!), "") })
                // Draw a proportional bar beside each average (rows are 18pt tall: 12pt text + 6pt rule spacing).
                val barColor = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = brand }; val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rule }
                for ((i, v) in sym.values.withIndex()) {
                    val top = w.y - (sym.size - i) * 18f + 3f; val left = M + 190f; val full = 220f
                    w.c.drawRoundRect(RectF(left, top, left + full, top + 8f), 3f, 3f, track)
                    w.c.drawRoundRect(RectF(left, top, left + full * (v!! / 4.0).toFloat().coerceIn(0.02f, 1f), top + 8f), 3f, 3f, barColor)
                }
            }

            // Weekly trend charts
            if (report.weekly.isNotEmpty()) {
                w.need(240f); w.heading("Weekly trends")
                val wl = report.weekly.map { it.first.format(DateTimeFormatter.ofPattern("M/d")) }
                val symptomMetrics = listOf(TrendsLogic.Metric.TREMOR, TrendsLogic.Metric.STIFFNESS, TrendsLogic.Metric.SLOWNESS)
                w.need(190f)
                w.c.drawText("Average severity by week (week starting)", M, w.y + 9f, w.paint(9f, ink, true))
                TrendCharts.lines(w.c, RectF(M, w.y + 16f, M + 330f, w.y + 160f), wl, symptomMetrics.associateWith { m -> report.weekly.map { it.second[m] } }, 4.0, TrendCharts.light())
                var ly = w.y + 30f
                for (m in symptomMetrics) { w.c.drawRect(M + 350f, ly - 7f, M + 358f, ly + 1f, Paint().apply { color = TrendCharts.color(m) }); w.c.drawText(m.label, M + 364f, ly, w.paint(9f)); ly += 14f }
                w.y += 172f
                val episodes = listOf(TrendsLogic.Metric.OFF, TrendsLogic.Metric.DYSKINESIA)
                w.need(160f)
                for ((i, m) in episodes.withIndex()) {
                    val left = M + i * ((W - 2 * M) / 2 + 6f); val right = left + (W - 2 * M) / 2 - 6f
                    w.c.drawText("${m.label} per logged day", left, w.y + 9f, w.paint(9f, ink, true))
                    val vals = report.weekly.map { it.second[m] }
                    TrendCharts.bars(w.c, RectF(left, w.y + 14f, right, w.y + 140f), wl, vals, null, TrendCharts.scaleMax(m, vals), TrendCharts.color(m), TrendCharts.light())
                }
                w.y += 150f
            }

            // Notes
            if (report.notes.isNotEmpty()) {
                w.heading("Notable notes and voice logs")
                for (n in report.notes) w.text("${at(n.at).format(tf)}${if (n.source == "voice") " · voice" else ""} — ${n.text}", 9f, after = 2f)
            }
            if (report.notes.isNotEmpty() && (report.questions.isNotEmpty() || report.suggestions.isNotEmpty())) {
                w.heading("Questions for the doctor")
                for (q in report.questions) w.text("•  $q", 9.5f, after = 2f)
                if (report.suggestions.isNotEmpty()) {
                    w.text("Suggested from the logs (for discussion, not advice):", 8.5f, muted, bold = true, after = 1f)
                    for (s in report.suggestions) w.text("•  $s", 9f, after = 2f)
                }
                w.need(40f); w.y += 6f
                w.text("Notes from the visit:", 9f, muted, bold = true)
                for (i in 0..2) { w.need(18f); w.y += 16f; w.c.drawLine(M, w.y, W - M, w.y, Paint().apply { color = rule; strokeWidth = .8f }) }
            }
            w.finishPage()
        }
    }
}
