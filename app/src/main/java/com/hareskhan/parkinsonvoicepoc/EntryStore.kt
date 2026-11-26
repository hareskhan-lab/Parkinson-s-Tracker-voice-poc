package com.hareskhan.parkinsonvoicepoc

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypted, atomic, device-local records. Missing files are new stores; corrupt files are errors. */
class EntryStore(private val context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "tracker-records.enc"))
    private val alias = "parkinson_tracker_records"
    private var data: JSONObject = read()
    companion object {
        @Volatile private var sharedStore:EntryStore?=null
        @Synchronized fun shared(context:Context):EntryStore = sharedStore ?: EntryStore(context.applicationContext).also{sharedStore=it}

        val fields = linkedMapOf("medication_name" to "Medication name", "dose" to "Dose as reported", "strength" to "Strength", "dose_amount" to "Amount taken",
            "time" to "Date and time", "frequency" to "Frequency as reported",
            "symptoms" to "Symptoms", "severity" to "Severity as reported", "notes" to "Notes")
    }
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun read(): JSONObject {
        val text = try { file.openRead().bufferedReader().use { it.readText() } }
            catch (_: java.io.FileNotFoundException) { return JSONObject().put("entries", JSONArray()) }
        val envelope = JSONObject(text)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)))
        return JSONObject(String(cipher.doFinal(Base64.decode(envelope.getString("data"), Base64.NO_WRAP)), Charsets.UTF_8))
    }
    private fun write(next: JSONObject) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(next.toString().toByteArray(Charsets.UTF_8))
        val envelope = JSONObject().put("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .put("data", Base64.encodeToString(encrypted, Base64.NO_WRAP))
        val output = file.startWrite()
        try {
            output.write(envelope.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
            data = next
        } catch (e: Exception) { file.failWrite(output); throw e }
    }
    private fun copy() = JSONObject(data.toString())
    @Synchronized fun transferSnapshot(): JSONObject = PreviewMerge.snapshot(data)
    @Synchronized fun mergePreview(incoming: JSONObject): PreviewMerge.Result {
        val result = PreviewMerge.merge(data, incoming)
        write(result.data)
        ReminderEngine.rebuild(context)
        return result
    }
    @Synchronized fun healthRecords():List<JSONObject> = HealthLedger.rows(data)
    @Synchronized fun replaceHealth(kind:String,start:Long,end:Long,rows:List<JSONObject>){write(HealthLedger.replace(data,kind,start,end,rows))}
    @Synchronized fun clearHealth(){write(copy().put("health_imports",JSONArray()))}
    @Synchronized fun medicationInbox():List<JSONObject>{val rows=data.optJSONArray("medication_inbox")?:JSONArray();return (0 until rows.length()).map{JSONObject(rows.getJSONObject(it).toString())}}
    @Synchronized fun importMedications(rows:List<JSONObject>){val current=medicationInbox();val ids=rows.map{it.getString("import_id")}.toSet();write(copy().put("medication_inbox",JSONArray(current.filter{it.getString("import_id") !in ids}+rows)))}
    @Synchronized fun saveImportedMedication(profile:JSONObject,importId:String){
        require(medicationInbox().any{it.getString("import_id")==importId}){"This import item is no longer available."}
        val next=RecordLedger.save(data,profile)
        next.put("medication_inbox",JSONArray(medicationInbox().filter{it.getString("import_id")!=importId}))
        write(next);ReminderEngine.rebuild(context)
    }
    @Synchronized fun removeImportedMedication(id:String){write(copy().put("medication_inbox",JSONArray(medicationInbox().filter{it.getString("import_id")!=id})))}
    @Synchronized fun rhythmEntries(): List<JSONObject> = RhythmLogic.rows(data)
    @Synchronized fun saveRhythm(entry: JSONObject) { write(RhythmLogic.save(data, entry)); HourlyCheckIns.recorded(context) }
    @Synchronized fun removeRhythm(id: String) { write(RhythmLogic.remove(data, id)) }
    @Synchronized fun motorCheckIns(): List<JSONObject> = MotorLogic.rows(data)
    @Synchronized fun saveMotor(entry: JSONObject): JSONObject { val e = MotorLogic.validate(entry); write(MotorLogic.save(data, e)); ReminderEngine.rebuild(context); return e }
    @Synchronized fun removeMotor(id: String) { write(MotorLogic.remove(data, id)); ReminderEngine.rebuild(context) }
    /** Explicit "Taken" tap: records the dose at [at] without touching any open draft. */
    @Synchronized fun recordTaken(profileId: String, scheduled: String, at: Long = System.currentTimeMillis()): JSONObject {
        val time = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z"))
        val args = JSONObject().put("kind", "medication").put("profile_id", profileId).put("time", time)
        if (scheduled.isNotBlank() && scheduled != "unscheduled") args.put("scheduled_for", scheduled)
        val entry = MedicationLogic.dose(args, null, medications()).put("taken_at_ms", at).put("source", "tap")
        write(RecordLedger.save(data, entry)); ReminderEngine.rebuild(context)
        return entry
    }
    @Synchronized fun removeEntry(id: String) {
        val next = copy(); val rows = next.optJSONArray("entries") ?: JSONArray()
        next.put("entries", JSONArray((0 until rows.length()).map { rows.getJSONObject(it) }.filter { it.optString("id") != id }))
        write(next); ReminderEngine.rebuild(context)
    }
    @Synchronized fun setRolling(id: String, minutes: Int) {
        require(minutes in 0..720) { "Interval must be 0–12 hours." }
        val rows = medications(); val p = rows.find { it.getString("id") == id } ?: throw IllegalArgumentException("Medication not found.")
        p.put("rolling_minutes", minutes); write(copy().put("medications", JSONArray(rows))); ReminderEngine.rebuild(context)
    }
    /** Debug Preview only (screenshots/demo): adds records tagged source=sample. Refuses to run in the real Tracker. */
    @Synchronized fun importSampleForPreview(sample: JSONObject) {
        check(BuildConfig.DEBUG && context.packageName.endsWith(".preview")) { "Sample data is only for the Preview build." }
        val next = copy()
        for (key in listOf("medications", "entries", "life_logs", "rhythm_entries", MotorLogic.KEY)) {
            val incoming = sample.optJSONArray(key) ?: continue
            val rows = next.optJSONArray(key) ?: JSONArray(); val ids = (0 until rows.length()).map { rows.getJSONObject(it).optString("id") }.toMutableSet()
            for (i in 0 until incoming.length()) incoming.getJSONObject(i).let { if (ids.add(it.getString("id"))) rows.put(it) }
            next.put(key, rows)
        }
        if (sample.has("name")) next.put("name", sample.getString("name"))
        write(next)
    }
    @Synchronized fun name(): String = data.optString("name")
    @Synchronized fun conversation(): List<String> {
        val rows = data.optJSONArray("conversation") ?: JSONArray()
        return (0 until rows.length()).map { EntryDraft.displayLine(rows.getString(it)) }
    }
    @Synchronized fun appendConversation(line: String) {
        val rows = JSONArray()
        for (item in (conversation() + line.take(6000)).takeLast(200)) rows.put(item)
        write(copy().put("conversation", rows))
    }
    @Synchronized fun voiceContext(): JSONObject = JSONObject()
        .put("draft", draft() ?: JSONObject.NULL)
        .put("recent_saved_entries", JSONArray(entries().take(10)))
        .put("saved_medications", JSONArray(medications()))
        .put("recent_daily_logs",JSONArray(dailyLogs().take(15)))
        .put("recent_motor_checkins", JSONArray(motorCheckIns().takeLast(10)))
        .put("parked_draft_types", data.optJSONObject("parked_drafts") ?: JSONObject())
        .put("recent_conversation", JSONArray(conversation().takeLast(12)))
    @Synchronized fun setName(name: String) { write(copy().put("name", name.trim().take(80))) }
    @Synchronized fun draft(): JSONObject? = data.optJSONObject("draft")?.let { JSONObject(it.toString()) }
    @Synchronized fun entries(): List<JSONObject> {
        val array = data.optJSONArray("entries") ?: JSONArray()
        return (0 until array.length()).map { JSONObject(array.getJSONObject(it).toString()) }.reversed()
    }
    @Synchronized fun medications(): List<JSONObject> {
        val rows = data.optJSONArray("medications") ?: JSONArray()
        return (0 until rows.length()).map { JSONObject(rows.getJSONObject(it).toString()) }
    }
    @Synchronized fun dailyLogs(): List<JSONObject> {
        val rows=data.optJSONArray("life_logs") ?: JSONArray()
        return (0 until rows.length()).map{JSONObject(rows.getJSONObject(it).toString())}.sortedByDescending{it.optLong("start_ms")}
    }
    @Synchronized fun saveDaily(entry:JSONObject) {
        val checked=DailyLogic.validate(entry)
        if(checked.optString("id").isBlank())checked.put("id",UUID.randomUUID().toString())
        checked.put("updated_at",System.currentTimeMillis())
        val rows=JSONArray(dailyLogs().filter{it.optString("id")!=checked.getString("id")}+checked)
        write(copy().put("life_logs",rows))
    }
    /** One-tap protein marker: an ordinary meal record (kind=meal, protein="Contains protein"), so it appears in Meals, History and exports. */
    @Synchronized fun quickProtein(at: Long = System.currentTimeMillis()): JSONObject {
        val e = JSONObject().put("id", UUID.randomUUID().toString()).put("kind", "meal").put("label", ProteinLogic.QUICK_LABEL)
            .put("start_ms", at).put("protein", ProteinLogic.CONTAINS).put("source", "quick")
        saveDaily(e)
        return dailyLogs().first { it.optString("id") == e.getString("id") }
    }
    /** Removes one daily-log record by id (used only by Undo of a just-tapped protein marker). */
    @Synchronized fun removeDaily(id: String) { write(copy().put("life_logs", JSONArray(dailyLogs().filter { it.optString("id") != id }))) }
    @Synchronized fun reminderOptions(id:String,dose:Boolean,meal:String,before:Int=180,after:Int=60,shiftLate:Boolean=false) {
        require(meal in listOf("off","before","after","both"))
        val rows=medications();val p=rows.find{it.getString("id")==id} ?: throw IllegalArgumentException("Medication not found.")
        p.put("dose_reminders",dose).put("meal_reminders",meal).put("meal_before_minutes",before).put("meal_after_minutes",after).put("shift_late_doses",shiftLate)
        write(copy().put("medications",JSONArray(rows)))
        ReminderEngine.rebuild(context)
    }
    @Synchronized fun switchDraft(kind: String) { write(RecordLedger.switchDraft(data, kind)) }
    @Synchronized fun prepareMedication(args: JSONObject): JSONObject {
        val base = RecordLedger.switchDraft(data, "medication_setup")
        val id = args.optString("profile_id")
        val previous = if (id.isBlank()) base.optJSONObject("draft") else { medications().find { it.optString("id") == id }
            ?: throw IllegalArgumentException("Saved medication not found.") }
        val prepared = MedicationLogic.profile(args, previous)
        write(base.put("draft", prepared))
        return prepared
    }
    @Synchronized fun prepare(args: JSONObject): JSONObject {
        val kind = args.optString("kind").ifBlank { draft()?.optString("kind").orEmpty() }
        require(kind == "medication" || kind == "symptom") { "Choose medication or symptom." }
        val base = RecordLedger.switchDraft(data, kind)
        val prepared = if (kind == "medication") MedicationLogic.dose(args, base.optJSONObject("draft"), medications())
            else EntryDraft.merge(args, base.optJSONObject("draft"))
        write(base.put("draft", prepared))
        return prepared
    }
    @Synchronized fun updateDraft(draft: JSONObject) { draft.put("updated_at", maxOf(System.currentTimeMillis(), draft.optLong("updated_at") + 1)); write(copy().put("draft", draft)) }
    @Synchronized fun discardDraft() { val next = copy(); next.remove("draft"); write(next) }
    @Synchronized fun save(entry: JSONObject) {
        val checked = if (entry.optString("kind") == "medication_setup") MedicationLogic.profile(entry, entry) else entry
        write(RecordLedger.save(data, checked))
        ReminderEngine.rebuild(context)
    }
    @Synchronized fun saveByVoice(id: String, version: Long, confirmed: Boolean): JSONObject {
        val entry = RecordLedger.confirmedDraft(data, id, version, confirmed)
        save(entry)
        return entry
    }
    @Synchronized fun discardByVoice(id: String, confirmed: Boolean) {
        require(confirmed && draft()?.optString("id") == id) { "Confirm which current draft the user wants discarded." }
        discardDraft()
    }
}



