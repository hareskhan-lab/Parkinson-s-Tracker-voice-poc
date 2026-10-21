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
class EntryStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "tracker-records.enc"))
    private val alias = "parkinson_tracker_records"
    private var data: JSONObject = read()
    companion object {
        val fields = linkedMapOf("medication_name" to "Medication name", "dose" to "Dose as reported",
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
    @Synchronized fun name(): String = data.optString("name")
    @Synchronized fun conversation(): List<String> {
        val rows = data.optJSONArray("conversation") ?: JSONArray()
        return (0 until rows.length()).map { rows.getString(it) }
    }
    @Synchronized fun appendConversation(line: String) {
        val rows = JSONArray()
        for (item in (conversation() + line.take(6000)).takeLast(200)) rows.put(item)
        write(copy().put("conversation", rows))
    }
    @Synchronized fun voiceContext(): JSONObject = JSONObject()
        .put("draft", draft() ?: JSONObject.NULL)
        .put("recent_saved_entries", JSONArray(entries().take(10)))
        .put("recent_conversation", JSONArray(conversation().takeLast(12)))
    @Synchronized fun setName(name: String) { write(copy().put("name", name.trim().take(80))) }
    @Synchronized fun draft(): JSONObject? = data.optJSONObject("draft")?.let { JSONObject(it.toString()) }
    @Synchronized fun entries(): List<JSONObject> {
        val array = data.optJSONArray("entries") ?: JSONArray()
        return (0 until array.length()).map { JSONObject(array.getJSONObject(it).toString()) }.reversed()
    }
    @Synchronized fun prepare(args: JSONObject): JSONObject {
        val kind = args.optString("kind")
        require(kind == "medication" || kind == "symptom") { "Choose medication or symptom." }
        val previous = draft()
        require(previous == null || previous.optString("kind") == kind) { "Save or discard the current draft before starting another entry." }
        val draft = previous ?: JSONObject().put("id", UUID.randomUUID().toString()).put("kind", kind)
            .put("created_at", System.currentTimeMillis())
        for (field in fields.keys) if (args.has(field) && !args.isNull(field)) {
            require(args.get(field) is String) { "Invalid text field." }
            draft.put(field, args.getString(field).trim().take(2000))
        }
        draft.put("updated_at", System.currentTimeMillis())
        write(copy().put("draft", draft))
        return draft
    }
    @Synchronized fun updateDraft(draft: JSONObject) { write(copy().put("draft", draft)) }
    @Synchronized fun discardDraft() { val next = copy(); next.remove("draft"); write(next) }
    @Synchronized fun save(entry: JSONObject) {
        require(entry.optString("time").isNotBlank()) { "Please add the date and time." }
        val essential = if (entry.optString("kind") == "medication") "medication_name" else "symptoms"
        require(entry.optString(essential).isNotBlank()) { "Please add ${fields[essential]?.lowercase()}." }
        val next = copy()
        val original = next.optJSONArray("entries") ?: JSONArray()
        val rows = JSONArray()
        var replaced = false
        val confirmed = JSONObject(entry.toString()).put("confirmed_at", System.currentTimeMillis())
        for (i in 0 until original.length()) {
            val row = original.getJSONObject(i)
            if (row.optString("id") == confirmed.optString("id")) { rows.put(confirmed); replaced = true }
            else rows.put(row)
        }
        if (!replaced) rows.put(confirmed)
        next.put("entries", rows)
        if (next.optJSONObject("draft")?.optString("id") == confirmed.optString("id")) next.remove("draft")
        write(next)
    }
}
