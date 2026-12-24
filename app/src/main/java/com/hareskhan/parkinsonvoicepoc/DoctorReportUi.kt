package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.widget.LinearLayout
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Minimal read-only FileProvider equivalent for exported reports (no AndroidX dependency).
 * Serves only files directly inside cache/exports; nothing is uploaded by the app.
 */
class ExportProvider : ContentProvider() {
    companion object {
        fun authority(c: Context) = c.packageName + ".exports"
        fun dir(c: Context) = File(c.cacheDir, "exports").apply { mkdirs() }
        fun uri(c: Context, f: File): Uri = Uri.Builder().scheme("content").authority(authority(c)).appendPath(f.name).build()
    }
    private fun file(uri: Uri): File {
        val name = uri.lastPathSegment ?: throw java.io.FileNotFoundException()
        require(uri.pathSegments.size == 1 && Regex("[A-Za-z0-9._-]+").matches(name)) { "Bad export name" }
        return File(dir(context!!), name).takeIf { it.isFile } ?: throw java.io.FileNotFoundException(name)
    }
    override fun onCreate() = true
    override fun getType(uri: Uri) = if (uri.lastPathSegment.orEmpty().endsWith(".pdf")) "application/pdf" else "text/csv"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        require(mode == "r") { "Read only" }
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val f = file(uri); val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(cols, 1).apply { addRow(cols.map { when (it) { OpenableColumns.DISPLAY_NAME -> f.name; OpenableColumns.SIZE -> f.length(); else -> null } }) }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}

/** Doctor-visit export screen: choose 7 / 30 / 90 days, then share a PDF, a CSV, or both. */
class DoctorReportUi(private val a: Activity, private val store: EntryStore, private val refresh: () -> Unit) {
    companion object { var days = 30 }
    private fun dp(n: Int) = Look.dp(a, n)

    fun render(body: LinearLayout) {
        body.addView(Look.label(a, "Doctor visit report", 24f, bold = true))
        body.addView(Look.label(a, "A one-page-style summary for your neurologist, plus your raw logs as a spreadsheet file.", 16f, Look.muted).apply { setPadding(0, dp(4), 0, dp(4)) })
        body.addView(Look.label(a, "PERIOD", 12f, Look.muted, true).apply { letterSpacing = .14f; setPadding(0, dp(18), 0, 0) })
        val stacked = a.resources.configuration.fontScale >= 1.3f
        val row = LinearLayout(a).apply { orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL }
        for ((i, d) in listOf(7, 30, 90).withIndex()) row.addView(Look.button(a, "$d days", if (d == days) Look.accent else Look.panel, Look.TAP, 19f) { days = d; refresh() }.apply { contentDescription = "Last $d days" + if (d == days) ", selected" else "" },
            if (stacked) LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            else LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = dp(10); if (i < 2) marginEnd = dp(10) })
        body.addView(row)
        val (from, to) = ReportLogic.rangeFor(days)
        val report = ReportLogic.build(store.name(), store.medications(), store.entries(), store.motorCheckIns(), from, to, dailyLogs = store.dailyLogs())
        val f = DateTimeFormatter.ofPattern("MMM d")
        val card = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; background = Look.shape(a, Look.panel, 22); setPadding(dp(18), dp(16), dp(18), dp(16)) }
        val range = from.format(f) + " – " + to.format(f)
        val summary = "${report.checkIns} check-ins · ${report.offEpisodes} OFF episodes · ${report.notes.size} notes" +
            (report.wearingOff.takeIf { it.isNotEmpty() }?.let { "\nDose → wearing off: average " + TrendsLogic.hm(it.average().toLong()) } ?: "")
        card.addView(Look.label(a, range, 20f, bold = true))
        card.addView(Look.label(a, summary, 16f, Look.muted).apply { setPadding(0, dp(6), 0, 0) })
        card.contentDescription = "Report for $range. $summary"
        card.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES
        body.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        body.addView(Look.button(a, "Share PDF report", Look.accent, 88, 22f) { share(from, to, pdf = true, csv = false) }
            .apply { contentDescription = "Share PDF report for the last $days days" })
        body.addView(Look.button(a, "Share CSV of all logs", Look.panel, 80, 20f) { share(from, to, pdf = false, csv = true) }
            .apply { contentDescription = "Share CSV of all logs for the last $days days" })
        body.addView(Look.button(a, "Share both", Look.panel, 80, 20f) { share(from, to, pdf = true, csv = true) }
            .apply { contentDescription = "Share both PDF and CSV for the last $days days" })
        body.addView(Look.label(a, "Everything is made on this phone. Nothing is uploaded unless you pick where to send it, such as email or MyChart messages. Exported files are cleared next time you export.", 14f, Look.muted).apply { setPadding(0, dp(16), 0, 0) })
    }

    private fun share(from: LocalDate, to: LocalDate, pdf: Boolean, csv: Boolean) = shareReport(a, store, from, to, pdf, csv)
}

/** Builds the report files on this phone and opens the Android share sheet. Used by the report screen and the Home one-tap button. */
fun shareReport(a: Activity, store: EntryStore, from: LocalDate, to: LocalDate, pdf: Boolean, csv: Boolean) {
    run {
        try {
            val files = export(a, store, from, to, pdf, csv)
            val uris = ArrayList(files.map { ExportProvider.uri(a, it) })
            val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).setType(if (pdf) "application/pdf" else "text/csv").putExtra(Intent.EXTRA_STREAM, uris[0])
                else Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            intent.putExtra(Intent.EXTRA_SUBJECT, "Parkinson’s Tracker report " + from + " to " + to).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            intent.clipData = ClipData.newUri(a.contentResolver, files[0].name, uris[0]).apply { for (u in uris.drop(1)) addItem(ClipData.Item(u)) }
            a.startActivity(Intent.createChooser(intent, "Share report").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: Exception) {
            AlertDialog.Builder(a).setTitle("Could not make the report").setMessage((e.message ?: "Please try again.") + "\nYour records are unchanged.").setPositiveButton("OK", null).show()
        }
    }
}

/** Writes export files into cache/exports, replacing any earlier exports. Read-only on the record store. */
fun export(c: Context, store: EntryStore, from: LocalDate, to: LocalDate, pdf: Boolean, csv: Boolean): List<File> {
    val dir = ExportProvider.dir(c); dir.listFiles()?.forEach { it.delete() }
    val tag = "${from}_to_$to"; val out = mutableListOf<File>()
    if (pdf) {
        val report = ReportLogic.build(store.name(), store.medications(), store.entries(), store.motorCheckIns(), from, to, dailyLogs = store.dailyLogs())
        val f = File(dir, "Parkinsons_Doctor_Report_$tag.pdf")
        f.outputStream().use { DoctorReportPdf.write(report, it, BuildConfig.VERSION_NAME) }; out.add(f)
    }
    if (csv) {
        val f = File(dir, "Parkinsons_Logs_$tag.csv")
        f.writeText(ReportLogic.csv(store.entries(), store.motorCheckIns(), store.dailyLogs(), store.rhythmEntries(), from, to), Charsets.UTF_8); out.add(f)
    }
    return out
}
