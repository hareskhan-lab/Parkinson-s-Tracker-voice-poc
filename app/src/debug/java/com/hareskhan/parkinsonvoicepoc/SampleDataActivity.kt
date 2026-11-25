package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

/**
 * Debug Preview only, not exported: fills the Preview app with clearly labeled DEMO data
 * for screenshots. Every record is tagged source=sample so reports are watermarked SAMPLE.
 */
class SampleDataActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        try { EntryStore.shared(this).importSampleForPreview(sample()); Toast.makeText(this, "Sample demo data added", Toast.LENGTH_LONG).show() }
        catch (e: Exception) { Toast.makeText(this, e.message, Toast.LENGTH_LONG).show() }
        finish()
    }
    private fun sample(days: Int = 35, zone: ZoneId = ZoneId.systemDefault()): JSONObject {
        val rnd = java.util.Random(30); val now = System.currentTimeMillis()
        val crexont = JSONObject().put("id", "sample-crexont").put("kind", "medication_setup").put("medication_name", "Crexont").put("generic_name", "carbidopa and levodopa")
            .put("strength", "52.5 mg / 210 mg").put("dose_amount", "2 capsules").put("frequency", "Every 5 hours").put("schedule", "").put("rolling_minutes", 300)
            .put("dose_reminders", true).put("source", "sample").put("updated_at", now)
        val amantadine = JSONObject().put("id", "sample-amantadine").put("kind", "medication_setup").put("medication_name", "Amantadine").put("strength", "100 mg")
            .put("dose_amount", "1 tablet").put("frequency", "2 times a day").put("schedule", "08:00, 14:00").put("dose_reminders", true).put("source", "sample").put("updated_at", now)
        val entries = JSONArray(); val checks = JSONArray(); var n = 0
        fun dose(p: JSONObject, at: Long, planned: String = "") { if (at <= now) entries.put(JSONObject().put("id", "sample-dose-${n++}").put("kind", "medication").put("profile_id", p.getString("id"))
            .put("medication_name", p.getString("medication_name")).put("strength", p.getString("strength")).put("dose_amount", p.getString("dose_amount"))
            .put("dose", p.getString("dose_amount") + " • " + p.getString("strength")).put("taken_at_ms", at).put("time", java.time.Instant.ofEpochMilli(at).atZone(zone).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z")))
            .put("source", "sample").put("confirmed_at", at).apply { if (planned.isNotBlank()) put("scheduled_for", planned) }) }
        fun check(at: Long, state: String, tremor: Int, stiff: Int, slow: Int, note: String = "", voice: Boolean = false) { if (at <= now) checks.put(JSONObject().put("id", "sample-check-${n++}").put("state", state).put("at_ms", at)
            .put("source", if (voice) "voice" else "sample").put("sample", true).put("severity", JSONObject().put("tremor", tremor).put("stiffness", stiff).put("slowness", slow)).apply { if (note.isNotBlank()) put("note", note) }) }
        val notes = mapOf(3 to ("Feet froze at the kitchen doorway during OFF" to false), 9 to ("Should I take Crexont earlier when OFF comes at about four hours?" to true),
            16 to ("Ask the doctor if the afternoon wiggly movements are dyskinesia from amantadine timing?" to true), 24 to ("Good day, walked 20 minutes after lunch" to false),
            30 to ("Tremor worse when stressed, right hand" to true))
        val today = LocalDate.now(zone)
        for (back in days - 1 downTo 0) {
            val day = today.minusDays(back.toLong()); val base = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val improve = (days - back) / days.toDouble() // later weeks slightly better
            fun t(h: Double) = base + (h * 3600_000).toLong()
            var d = 6.8 + rnd.nextDouble() * .5
            var i = 0
            while (d < 21.5) {
                dose(crexont, t(d))
                check(t(d + .9 + rnd.nextDouble() * .3), MotorLogic.ON, rnd.nextInt(2), rnd.nextInt(2), rnd.nextInt(2))
                if (i == 1 && rnd.nextDouble() < .45 - improve * .2) check(t(d + 1.6), MotorLogic.DYSK, 0, 0, 1, if (back == 16) notes[16]!!.first else "", back == 16)
                val wear = 3.7 + improve * .7 + rnd.nextDouble() * .5
                if (rnd.nextDouble() < .8) check(t(d + wear), MotorLogic.OFF, 2 + rnd.nextInt(2), 2 + rnd.nextInt(2) - (if (improve > .7) 1 else 0), 2 + rnd.nextInt(2),
                    if (i == 0) notes[back]?.takeIf { back != 16 }?.first ?: "" else "", i == 0 && notes[back]?.second == true)
                d += 5.0 + (if (rnd.nextDouble() < .18) 0.8 + rnd.nextDouble() else rnd.nextDouble() * .4); i++
            }
            if (rnd.nextDouble() > .06) dose(amantadine, t(8.0 + rnd.nextDouble() * .3), day.atTime(8, 0).toString())
            if (rnd.nextDouble() > .1) dose(amantadine, t(14.0 + (if (rnd.nextDouble() < .2) .9 else rnd.nextDouble() * .4)), day.atTime(14, 0).toString())
        }
        entries.put(JSONObject().put("id", "sample-symptom-1").put("kind", "symptom").put("symptoms", "Stiffness in shoulders and slow walking").put("severity", "moderate")
            .put("taken_at_ms", now - 5 * 86_400_000L).put("time", "").put("notes", "Hard to button shirt this morning").put("source", "sample").put("confirmed_at", now - 5 * 86_400_000L))
        return JSONObject().put("name", "SAMPLE Demo Patient (not real data)").put("medications", JSONArray(listOf(crexont, amantadine))).put("entries", entries).put(MotorLogic.KEY, checks)
    }
}
