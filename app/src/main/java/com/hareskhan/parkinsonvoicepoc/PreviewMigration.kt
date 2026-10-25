package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** Saved records only. Credentials, conversation and unfinished drafts never cross apps. */
object PreviewMerge {
    const val MAX_BYTES = 256 * 1024
    val collections = linkedMapOf("medications" to "id", "entries" to "id",
        "life_logs" to "id", "rhythm_entries" to "id", "health_imports" to "id",
        "medication_inbox" to "import_id")
    fun snapshot(data: JSONObject): JSONObject = JSONObject().put("format", "tracker-preview-transfer")
        .put("version", 1).put("name", data.optString("name")).apply {
            for (key in collections.keys) put(key, JSONArray((data.optJSONArray(key) ?: JSONArray()).toString()))
        }
    fun parse(text: String): JSONObject {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Preview has too many records for this transfer. Both apps' records remain unchanged." }
        return JSONObject(text).also {
            require(it.getString("format") == "tracker-preview-transfer" && it.getInt("version") == 1) { "Unsupported Preview transfer." }
            for ((key, id) in collections) {
                val rows = it.getJSONArray(key)
                val ids = mutableSetOf<String>()
                for (n in 0 until rows.length()) require(rows.getJSONObject(n).getString(id).isNotBlank() && ids.add(rows.getJSONObject(n).getString(id))) { "Preview contains duplicate or missing record IDs." }
            }
        }
    }
    data class Result(val data: JSONObject, val added: Int, val existing: Int)
    fun merge(current: JSONObject, incoming: JSONObject): Result {
        val checked = parse(incoming.toString())
        val next = JSONObject(current.toString())
        var added = 0; var existing = 0
        for ((key, id) in collections) {
            val rows = JSONArray((current.optJSONArray(key) ?: JSONArray()).toString())
            val known = (0 until rows.length()).map { rows.getJSONObject(it).getString(id) }.toMutableSet()
            val source = checked.getJSONArray(key)
            for (n in 0 until source.length()) {
                val row = JSONObject(source.getJSONObject(n).toString())
                if (!known.add(row.getString(id))) { existing++; continue }
                if (key == "medications") row.put("dose_reminders", false).put("meal_reminders", "off")
                rows.put(row); added++
            }
            next.put(key, rows)
        }
        if (next.optString("name").isBlank()) next.put("name", checked.optString("name").take(80))
        return Result(next, added, existing)
    }
}

object PreviewTransfer {
    const val TRACKER = "com.hareskhan.parkinsonvoicepoc"
    const val PREVIEW = "$TRACKER.preview"
    const val REQUEST = 7023
    const val PAYLOAD = "saved_records"
    private const val TRACKER_CERT = "1f045896bba2117b044b1f2709c60a93decc7bb46ca02b07a5fe8c372b073eed"
    private const val PREVIEW_CERT = "9d58bec52ced509b9c183699a9818ab51ba0a37c3b3c3b68661cfc248154839f"
    @Suppress("DEPRECATION")
    fun trusted(context: Context, pkg: String): Boolean = try {
        val expected = when (pkg) { TRACKER -> TRACKER_CERT; PREVIEW -> PREVIEW_CERT; else -> "" }
        val signatures = context.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures.orEmpty()
        signatures.size == 1 && signatures.all { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) } == expected
        }
    } catch (_: Exception) { false }
    fun start(a: Activity) {
        if (!trusted(a, PREVIEW)) {
            AlertDialog.Builder(a).setTitle("Preview transfer").setMessage("Install the Preview transfer update first if you have records in Preview. Your existing Tracker records are already kept by this update.").setPositiveButton("OK", null).show(); return
        }
        try { a.startActivityForResult(Intent().setComponent(ComponentName(PREVIEW, "$TRACKER.PreviewExportActivity")), REQUEST) }
        catch (_: Exception) { AlertDialog.Builder(a).setTitle("Update Preview first").setMessage("Install the Preview transfer update, then return here. Keep both apps installed until your records have been checked.").setPositiveButton("OK", null).show() }
    }
}

/** Only the original-key-signed Tracker may request a copy, and the user must confirm. */
class PreviewExportActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (packageName != PreviewTransfer.PREVIEW || callingPackage != PreviewTransfer.TRACKER || !PreviewTransfer.trusted(this, PreviewTransfer.TRACKER)) { finish(); return }
        AlertDialog.Builder(this).setTitle("Copy saved records to Tracker?")
            .setMessage("Copy saved history, feeling entries, activity, meals, sleep, medication profiles and imported health records to Parkinson’s Tracker. Existing Tracker records take priority. Copied medication reminders stay off until reviewed.\n\nPreview keeps its records. Unfinished drafts, conversation and the voice access token stay here. Review those before uninstalling Preview.")
            .setPositiveButton("Copy saved records") { _, _ ->
                try {
                    val payload = EntryStore.shared(this).transferSnapshot().toString()
                    PreviewMerge.parse(payload)
                    setResult(RESULT_OK, Intent().putExtra(PreviewTransfer.PAYLOAD, payload)); finish()
                } catch (_: Exception) {
                    AlertDialog.Builder(this).setTitle("Could not copy records").setMessage("Nothing has been removed. The records could not be read or are too large for this transfer. Keep Preview installed.").setPositiveButton("Close") { _, _ -> finish() }.setCancelable(false).show()
                }
            }.setNegativeButton("Cancel") { _, _ -> finish() }.setOnCancelListener { finish() }.show()
    }
}
