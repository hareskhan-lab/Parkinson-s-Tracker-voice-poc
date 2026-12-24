package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.view.Gravity
import android.widget.LinearLayout
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Trends screen: week by day, hour of day vs dose times, and week-over-week. Large tap targets only. */
class TrendsUi(private val a: Activity, private val store: EntryStore, private val refresh: () -> Unit, private val openReport: () -> Unit) {
    companion object { var metric = TrendsLogic.Metric.OFF; var weekOffset = 0L }
    private fun dp(n: Int) = Look.dp(a, n)
    private fun card() = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; background = Look.shape(a, Look.panel, 22); setPadding(dp(18), dp(16), dp(18), dp(16)) }
    private fun lp(top: Int = 12) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

    fun render(body: LinearLayout, today: LocalDate = LocalDate.now()) {
        val checks = store.motorCheckIns(); val entries = store.entries()
        val doses = TrendsLogic.doseTimes(entries)
        val start = TrendsLogic.weekStart(today).minusWeeks(weekOffset); val end = start.plusDays(6)
        val m = metric
        body.addView(Look.label(a, "Your week at a glance", 24f, bold = true))
        body.addView(Look.label(a, "Lower bars are better. Pick what to look at:", 16f, Look.muted).apply { setPadding(0, dp(4), 0, 0) })
        // Metric picker: 2 per row on phones, stacked when type is large. 64dp minimum, high contrast.
        val stackMetrics = a.resources.configuration.fontScale >= 1.3f
        val metrics = TrendsLogic.Metric.values().toList()
        val groups = if (stackMetrics) metrics.map { listOf(it) } else metrics.chunked(2)
        for (row in groups) {
            val line = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
            for ((i, item) in row.withIndex()) line.addView(Look.button(a, item.label, if (item == m) TrendCharts.color(item) else Look.panel, Look.TAP, 18f) { metric = item; refresh() }.apply {
                contentDescription = item.label + if (item == m) ", selected" else ""
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = dp(10); if (i == 0 && row.size > 1) marginEnd = dp(10) })
            body.addView(line)
        }
        // Week navigation.
        val nav = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        nav.addView(Look.button(a, "‹", Look.panel, Look.TAP, 28f) { weekOffset++; refresh() }.apply { contentDescription = "Previous week" }, LinearLayout.LayoutParams(dp(76), -2).apply { topMargin = dp(12) })
        val f = DateTimeFormatter.ofPattern("MMM d")
        val weekLabel = (if (weekOffset == 0L) "This week\n" else if (weekOffset == 1L) "Last week\n" else "") + start.format(f) + " – " + end.format(f)
        nav.addView(Look.label(a, weekLabel, 18f, bold = true).apply { gravity = Gravity.CENTER; contentDescription = weekLabel.replace('\n', ' ') }, LinearLayout.LayoutParams(0, -2, 1f))
        nav.addView(Look.button(a, "›", Look.panel, Look.TAP, 28f) { if (weekOffset > 0) { weekOffset--; refresh() } }.apply { contentDescription = if (weekOffset > 0) "Next week" else "Next week, unavailable"; isEnabled = weekOffset > 0; alpha = if (weekOffset > 0) 1f else .35f }, LinearLayout.LayoutParams(dp(76), -2).apply { topMargin = dp(12) })
        body.addView(nav, lp(16))

        val days = TrendsLogic.daily(m, start, end, checks, entries)
        val prev = TrendsLogic.daily(m, start.minusDays(7), start.minusDays(1), checks, entries)
        val observed = checks.count { TrendsLogic.dayOf(it.optLong("at_ms"), java.time.ZoneId.systemDefault()).let { d -> !d.isBefore(start) && !d.isAfter(end) } }
        if (days.all { it == null }) { empty(body, observed, m); return }
        val unit = if (m.episodes) "episodes per day" else "average severity, 0 none – 4 very severe"
        val maxY = TrendCharts.scaleMax(m, days + prev)
        val byDay = card()
        byDay.addView(Look.label(a, "BY DAY", 12f, Look.muted, true).apply { letterSpacing = .14f })
        byDay.addView(Look.label(a, m.label + " · " + unit, 15f, Look.muted))
        val labels = (0..6).map { start.plusDays(it.toLong()).dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) }
        val pal = TrendCharts.dark(a.resources.displayMetrics.density)
        byDay.addView(ChartView(a, "${m.label} by day. " + labels.zip(days).joinToString("; ") { (l, v) -> "$l ${v?.let { TrendsLogic.fmt(it) } ?: "no data"}" }) { c, r ->
            TrendCharts.bars(c, r, labels, days, prev, maxY, TrendCharts.color(m), pal)
        }, LinearLayout.LayoutParams(-1, dp(if (a.resources.configuration.fontScale >= 1.3f) 270 else 230)).apply { topMargin = dp(8) })
        byDay.addView(legend(TrendCharts.color(m) to "This week", pal.ghost to "Week before"))
        body.addView(byDay, lp(16))

        // Week-over-week summary.
        val cmp = TrendsLogic.compare(m, start, checks, entries)
        val wow = card()
        wow.addView(Look.label(a, "WEEK OVER WEEK", 12f, Look.muted, true).apply { letterSpacing = .14f })
        val stackStats = a.resources.configuration.fontScale >= 1.3f
        val stats = LinearLayout(a).apply { orientation = if (stackStats) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, dp(4)) }
        fun stat(v: Double?, l: String) = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(Look.label(a, v?.let { TrendsLogic.fmt(it) } ?: "—", 32f, bold = true)); addView(Look.label(a, l, 14f, Look.muted)) }
        stats.addView(stat(cmp.thisWeek, "This week"), if (stackStats) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -2, 1f))
        stats.addView(stat(cmp.lastWeek, "Week before"), if (stackStats) LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) } else LinearLayout.LayoutParams(0, -2, 1f))
        wow.addView(stats)
        val d = cmp.delta
        val wowText = cmp.describe(m)
        wow.addView(Look.label(a, wowText, 18f, if (d == null || kotlin.math.abs(d) < .15) Look.white else if (d < 0) Look.on else Look.off, true).apply { contentDescription = wowText })
        wow.contentDescription = "Week over week. This week ${cmp.thisWeek?.let { TrendsLogic.fmt(it) } ?: "no data"}. Week before ${cmp.lastWeek?.let { TrendsLogic.fmt(it) } ?: "no data"}. $wowText"
        wow.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES
        body.addView(wow, lp())

        // Hour of day vs dose times.
        val hourly = TrendsLogic.hourly(m, start, end, checks, entries); val doseHours = TrendsLogic.doseHours(doses, start, end)
        val proteinTimes = ProteinLogic.timesIn(store.dailyLogs(), start, end); val proteinHours = ProteinLogic.hours(proteinTimes, start, end)
        val hours = card()
        hours.addView(Look.label(a, "TIME OF DAY VS DOSES", 12f, Look.muted, true).apply { letterSpacing = .14f })
        hours.addView(Look.label(a, if (m.episodes) "When ${m.label.lowercase()} started this week" else "Average ${m.label.lowercase()} by hour this week", 15f, Look.muted))
        hours.addView(ChartView(a, "${m.label} by hour of day, with dose and protein meal times. Protein meals at " + proteinHours.withIndex().filter { it.value > 0 }.joinToString { "${it.index}:00" } + ". Doses at " + doseHours.withIndex().filter { it.value > 0 }.joinToString { "${it.index}:00" }) { c, r ->
            TrendCharts.hours(c, r, hourly, doseHours, TrendCharts.scaleMax(m, hourly), TrendCharts.color(m), pal, proteinHours = proteinHours)
        }, LinearLayout.LayoutParams(-1, dp(if (a.resources.configuration.fontScale >= 1.3f) 260 else 220)).apply { topMargin = dp(8) })
        hours.addView(legend(TrendCharts.color(m) to m.label, pal.dose to "Dose", TrendCharts.PROTEIN to "Protein"))
        val nearWeek = ProteinLogic.nearDose(proteinTimes, doses); val weekProtein = proteinHours.sum()
        hours.addView(Look.label(a, if (weekProtein == 0) "No protein meals marked this week. Tap “Ate protein” on Home." else "Protein meals this week: $weekProtein · within 1 h of a dose: $nearWeek", 15f, if (weekProtein == 0) Look.muted else Look.white).apply { setPadding(0, dp(8), 0, 0) })
        body.addView(hours, lp())

        // Wearing-off for the week.
        val weekStartMs = start.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(); val weekEndMs = end.plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val wear = MotorLogic.averageWearingOff(TrendsLogic.doseTimes(entries, levodopaOnly = true, profiles = store.medications()).filter { it in weekStartMs until weekEndMs }, checks)
        val mins = TrendsLogic.stateMinutes(checks, weekStartMs, minOf(weekEndMs, System.currentTimeMillis()))
        val w = card()
        w.addView(Look.label(a, "THIS WEEK", 12f, Look.muted, true).apply { letterSpacing = .14f })
        val stackWeek = a.resources.configuration.fontScale >= 1.3f || a.resources.configuration.screenWidthDp < 360
        val ws = LinearLayout(a).apply { orientation = if (stackWeek) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        fun s(v: String, l: String) = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(Look.label(a, v, 26f, bold = true)); addView(Look.label(a, l, 14f, Look.muted)) }
        val offTime = TrendsLogic.hm(mins[MotorLogic.OFF] ?: 0)
        val offEpisodes = TrendsLogic.episodeStarts(checks.filter { it.optLong("at_ms") in weekStartMs until weekEndMs }, MotorLogic.OFF).size.toString()
        val wearText = wear?.let { TrendsLogic.hm(it) } ?: "—"
        val weekLp = { LinearLayout.LayoutParams(if (stackWeek) -1 else 0, -2, if (stackWeek) 0f else 1f).apply { if (stackWeek) topMargin = dp(8) } }
        ws.addView(s(offTime, "Time OFF"), weekLp())
        ws.addView(s(offEpisodes, "OFF episodes"), weekLp())
        ws.addView(s(wearText, "Dose → wearing off"), weekLp())
        w.addView(ws)
        w.contentDescription = "This week. Time OFF $offTime. OFF episodes $offEpisodes. Dose to wearing off $wearText."
        w.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES
        body.addView(w, lp())
        if (observed < 5) body.addView(Look.label(a, "Only $observed check-ins this week. More check-ins make these trends more reliable.", 15f, Look.dysk).apply { setPadding(0, dp(12), 0, 0) })
        body.addView(Look.button(a, "Doctor visit report (PDF / CSV)", Look.accent, 80, 20f) { openReport() }
            .apply { contentDescription = "Doctor visit report. PDF and CSV." })
        body.addView(Look.label(a, "Trends come from your own check-ins and voice logs on this phone. They are not a diagnosis.", 13f, Look.muted).apply { setPadding(0, dp(12), 0, 0) })
    }

    private fun legend(vararg items: Pair<Int, String>) = LinearLayout(a).apply {
        val stacked = a.resources.configuration.fontScale >= 1.3f
        orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, 0)
        contentDescription = "Legend: " + items.joinToString(", ") { it.second }
        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES
        for ((c, l) in items) {
            val chip = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            chip.addView(android.view.View(a).apply { background = Look.shape(a, c, 4); importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(6) })
            chip.addView(Look.label(a, l, 13f, Look.muted))
            addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(12); if (stacked) topMargin = dp(4) })
        }
    }

    private fun empty(body: LinearLayout, observed: Int, m: TrendsLogic.Metric) {
        val c = card()
        c.addView(Look.label(a, "Not enough to chart yet", 24f, bold = true))
        c.addView(Look.label(a, if (observed == 0) "No check-ins this week. Each check-in takes three taps and builds your trends."
            else "You have $observed check-ins this week, but none record ${m.label.lowercase()}. Add a severity on step 2 of a check-in.", 17f, Look.muted).apply { setPadding(0, dp(8), 0, 0) })
        c.addView(Look.button(a, "Check in now", Look.accent, 80, 22f) { MotorCheckInActivity.open(a) }
            .apply { contentDescription = "Check in now. Three taps for ON, OFF and symptoms." })
        c.contentDescription = "Not enough to chart yet"
        body.addView(c, lp(16))
        if (weekOffset == 0L) body.addView(Look.button(a, "See last week") { weekOffset = 1; refresh() }.apply { contentDescription = "See last week" })
        body.addView(Look.button(a, "Doctor visit report (PDF / CSV)") { openReport() }.apply { contentDescription = "Doctor visit report. PDF and CSV." })
    }
}
