package com.hareskhan.parkinsonvoicepoc

import android.Manifest
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.AudioFormat
import android.os.Process
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.webkit.*
import android.webkit.JavascriptInterface
import android.widget.*
import android.view.ViewGroup
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import android.view.View
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.text.Editable
import android.text.TextWatcher
import org.json.JSONArray

class MainActivity : Activity() {
    private lateinit var ui: TrackerUi
    private lateinit var records: EntryStore
    private lateinit var nativeVoice: NativeVoiceSession
    private lateinit var status: TextView
    private var voicePurpose = ""
    private var connectionAttempt = 0
    private var connecting = false
    private var autoGreetingPending = true
    private val checkInHandler=android.os.Handler(android.os.Looper.getMainLooper())
    private val checkInTick=object:Runnable{override fun run(){if(!isFinishing){HourlyCheckIns.deliver(this@MainActivity);if(::ui.isInitialized)ui.motor.tick();checkInHandler.postDelayed(this,30000)}}}
    fun canPromptCheckIn()= !connecting && hasWindowFocus()
    private var savedToken: String? = null
    private val tokenFile by lazy { AtomicFile(File(noBackupFilesDir, "voice-access-token.enc")) }
    private val keyAlias = "parkinson_voice_access_token"
    private val endpoint = "https://parkinson-voice-api.hareskhan.workers.dev/session"
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        try { records = EntryStore.shared(this) } catch (_: Exception) {
            android.app.AlertDialog.Builder(this).setTitle("Could not open your records").setMessage("Your saved file has been left untouched. Close the app and retry; do not uninstall.").setPositiveButton("Close") { _, _ -> finish() }.setCancelable(false).show(); return
        }
        try { savedToken = readAccessToken() } catch (_: Exception) {}
        autoGreetingPending = state?.getBoolean("autoGreetingPending", true) ?: true
        ui = TrackerUi(this, records, { purpose -> beginVoice(purpose) }, { stopConversation(); ui.render() }, { connecting }, { settings() }, { entry -> saveReviewed(entry) }, { beginVoice("",true) })
        if(state!=null)ui.restoreState(state)
        status = ui.status
        nativeVoice = NativeVoiceSession(applicationContext,
            onStatus = { message -> runOnUiThread { if (!isDestroyed) status.text = message } },
            onLine = { message -> runOnUiThread { if (!isDestroyed) { try { records.appendConversation(message) } catch (_: Exception) {}; ui.updateConversation() } } },
            onTool = { name, args -> val result = handleTool(name,args); runOnUiThread { if (!isDestroyed && name !in listOf("lookup_medications","get_tracker_context")) { if(name=="prepare_medication") ui.screen="Medications" else if(name=="prepare_entry") ui.screen="Assistant"; ui.render() } }; result },
            userName = { records.name() }, entryContext = { records.voiceContext() })
        if(intent.hasExtra("reminder_type")){autoGreetingPending=false;ui.openReminder(intent.getStringExtra("reminder_profile").orEmpty(),intent.getStringExtra("reminder_scheduled").orEmpty(),intent.getStringExtra("reminder_type").orEmpty())}
        ReminderEngine.rebuild(this)
        showSavedUndo(intent)
        if (autoGreetingPending && !savedToken.isNullOrBlank() && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) prepareAndConnect()
    }
    @Deprecated("Legacy back navigation for this Activity")
    override fun onBackPressed(){if(::ui.isInitialized && ui.screen!="Home")ui.goHome()else super.onBackPressed()}
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:android.content.Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==PreviewTransfer.REQUEST && resultCode==RESULT_OK && ::records.isInitialized){
            try {
                val incoming=PreviewMerge.parse(data?.getStringExtra(PreviewTransfer.PAYLOAD) ?: throw IllegalArgumentException("No records returned."))
                android.app.AlertDialog.Builder(this).setTitle("Add Preview records?").setMessage("Existing Tracker records will be kept. Copied medication reminders will be off until reviewed.")
                    .setPositiveButton("Add records") { _,_->
                        try {
                            val result=records.mergePreview(incoming);ui.render()
                            android.app.AlertDialog.Builder(this).setTitle("Copy complete").setMessage("Added ${result.added} saved records; kept ${result.existing} existing records. Check your history and medications. Review unfinished drafts in Preview before uninstalling it. Until then, turn off Preview’s reminders to avoid duplicate alerts.").setPositiveButton("OK",null).show()
                        } catch(_:Exception){ui.error("Could not save the transfer. Keep Preview installed; its records are unchanged.")}
                    }.setNegativeButton("Cancel",null).show()
            } catch(_:Exception){ui.error("Could not read the Preview transfer. Nothing was removed; keep both apps installed.")}
        }
        if(requestCode==MedicalImportUi.PICK_FILE && resultCode==RESULT_OK && data?.data!=null && ::records.isInitialized){MedicalImportUi(this,records,{ui.render()}).readFile(data.data!!)}
    }
    override fun onResume(){super.onResume();if(::ui.isInitialized){ReminderEngine.rebuild(this);ui.render();HourlyCheckIns.foreground=java.lang.ref.WeakReference(this);HourlyCheckIns.rebuild(this);checkInHandler.removeCallbacks(checkInTick);checkInHandler.post(checkInTick)}}
    override fun onPause(){checkInHandler.removeCallbacks(checkInTick);if(HourlyCheckIns.foreground.get()===this)HourlyCheckIns.foreground.clear();super.onPause()}
    override fun onNewIntent(incoming:android.content.Intent){
        super.onNewIntent(incoming);setIntent(incoming)
        if(::ui.isInitialized)showSavedUndo(incoming)
        if(::ui.isInitialized&&incoming.hasExtra("reminder_type")){stopConversation();ui.openReminder(incoming.getStringExtra("reminder_profile").orEmpty(),incoming.getStringExtra("reminder_scheduled").orEmpty(),incoming.getStringExtra("reminder_type").orEmpty())}
    }
    private fun showSavedUndo(i:android.content.Intent){
        i.getStringExtra("motor_saved")?.let{id->
            i.removeExtra("motor_saved");ui.render()
            records.motorCheckIns().find{it.optString("id")==id}?.let{e->
                UndoBar.show(this,"Saved · "+MotorLogic.summary(e)){records.removeMotor(id);ui.render()}
            }
        }
        i.getStringExtra("dose_saved_id")?.let{id->
            i.removeExtra("dose_saved_id");ui.render()
            records.entries().find{it.optString("id")==id}?.let{e->
                UndoBar.show(this,"Logged · "+e.optString("medication_name")){records.removeEntry(id);ReminderEngine.cancelUndoNotification(this,id);ui.render()}
            }
        }
    }
    private fun handleTool(name: String, args: JSONObject): JSONObject = when (name) {
        "remember_name" -> { val n=args.optString("name").trim(); require(n.isNotBlank()); records.setName(n); JSONObject().put("status","name_saved") }
        "lookup_medications" -> JSONObject().put("matches",JSONArray(MedicationCatalog.search(args.optString("query")))).put("confirmation_required",true)
        "get_tracker_context" -> records.voiceContext()
        "prepare_medication" -> draftResult(records.prepareMedication(args))
        "prepare_entry" -> draftResult(records.prepare(args))
        "select_draft" -> { records.switchDraft(args.getString("kind")); records.voiceContext().put("status","draft_selected").put("display_message","Other unfinished drafts kept.") }
        "save_draft" -> { val entry=records.saveByVoice(args.getString("draft_id"),args.getLong("updated_at"),args.optBoolean("confirmed")); records.voiceContext().put("status","saved").put("entry",entry).put("display_message",if(entry.optString("kind")=="medication_setup") "Medication setup saved: "+entry.optString("medication_name") else "Saved to history: "+EntryDraft.summary(entry)) }
        "discard_draft" -> { records.discardByVoice(args.getString("draft_id"),args.optBoolean("confirmed")); records.voiceContext().put("status","discarded").put("display_message","Current draft discarded. Other drafts and history kept.") }
        "propose_motor_checkin" -> { val p=VoiceProposals.propose(args); runOnUiThread{ if(!isDestroyed){ui.screen="Home";ui.render()} }
            JSONObject().put("status","awaiting_confirmation").put("card",p).put("display_message","Check the card on screen: tap Save, or say yes.") }
        "confirm_motor_checkin" -> { require(args.optBoolean("confirmed") && VoiceProposals.pending!=null){"No check-in card is waiting, or the user did not confirm."}
            require(VoiceProposals.pending!!.optString("state") in MotorLogic.states){"State is unsure; ask the user to tap a choice on screen."}
            runOnUiThread{ if(!isDestroyed) VoiceProposals.confirm(this){ui.render()} }; JSONObject().put("status","saved_with_5s_undo") }
        else -> JSONObject().put("status","unsupported_tool")
    }
    private fun draftResult(d: JSONObject): JSONObject {
        if(d.optString("kind")!="medication_setup") return EntryDraft.result(d).put("display_message",if(EntryDraft.missingFields(d).isEmpty()) "Entry ready for review." else "Draft updated. Still needed: "+EntryDraft.missingFields(d).joinToString(", "))
        val missing=MedicationLogic.missing(d)
        val question=when(missing.firstOrNull()) { "medication_name"->"Which medication would you like to set up?"; "strength"->"What strength is printed on your medication label?"; "dose_amount"->"How many capsules or tablets do you take each time?"; "frequency"->"How often do you take it?"; else->"" }
        return JSONObject().put("status",if(missing.isEmpty()) "draft_ready_awaiting_user_review" else "draft_needs_details").put("entry",d).put("ready_to_save",missing.isEmpty()).put("missing_fields",JSONArray(missing)).put("next_question",question).put("display_message",if(missing.isEmpty()) "Medication setup ready for review." else "Setup updated. Still needed: "+missing.joinToString(", "))
    }
    private fun saveReviewed(d: JSONObject) { try {
        val checked=if(d.optString("kind")=="medication_setup") MedicationLogic.profile(d,d) else d
        records.save(checked); nativeVoice.entrySaved(checked); status.text="Saved on this phone"; ui.render()
    } catch(e: Exception) { ui.error(e.message) } }
    private fun settings() {
        val form=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(32,16,32,16) }
        form.addView(TextView(this).apply { text=if(savedToken.isNullOrBlank()) "Save your voice access token once." else "Voice access token is saved securely on this phone." })
        val field=EditText(this).apply { hint="Replacement access token"; inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; setSingleLine() }
        form.addView(field)
        form.addView(Button(this).apply { text="Save access token"; setOnClickListener { try { val value=field.text.toString().trim(); require(value.isNotBlank()); saveAccessToken(value); savedToken=value; field.text.clear(); Toast.makeText(this@MainActivity,"Access token saved",Toast.LENGTH_SHORT).show() } catch(_:Exception) { ui.error("Could not save the access token.") } } })
        form.addView(Button(this).apply { text="Remove saved token"; setOnClickListener { android.app.AlertDialog.Builder(this@MainActivity).setTitle("Remove voice token?").setPositiveButton("Remove") { _,_-> tokenFile.delete(); savedToken=null; stopConversation() }.setNegativeButton("Keep",null).show() } })
        form.addView(Button(this).apply{text="Reminders";setOnClickListener{DailyUi(this@MainActivity,records,{ui.render()}).reminders()}})
        if(packageName==PreviewTransfer.TRACKER && PreviewTransfer.trusted(this,PreviewTransfer.PREVIEW))form.addView(Button(this).apply{text="Copy saved records from Preview";setOnClickListener{PreviewTransfer.start(this@MainActivity)}})
        form.addView(TextView(this).apply { text="Version ${BuildConfig.VERSION_NAME} · Android. Records remain encrypted on this phone. Voice uses the AI service. Optional alerts are configured under Home → Reminders. Alarm volume and Android permissions affect alerts." })
        android.app.AlertDialog.Builder(this).setTitle("Settings").setView(ScrollView(this).apply{addView(form)}).setPositiveButton("Done",null).show()
    }
    private fun beginVoice(purpose: String,stayHome:Boolean=false) { if(!stayHome)ui.screen="Assistant"; if(connecting && purpose.isNotBlank()) stopConversation(); voicePurpose=purpose; ui.render(); prepareAndConnect() }
    private fun prepareAndConnect() {
        autoGreetingPending=false
        if(savedToken.isNullOrBlank()) { status.text="Open Settings to connect voice"; settings(); return }
        if(connecting) return
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),1); return }
        connecting=true; ui.updateAssistantControls(); connect()
    }
    override fun onRequestPermissionsResult(requestCode:Int, permissions:Array<out String>, grantResults:IntArray) { super.onRequestPermissionsResult(requestCode,permissions,grantResults); if(requestCode==1 && grantResults.firstOrNull()==PackageManager.PERMISSION_GRANTED) prepareAndConnect();if(requestCode==22&&::ui.isInitialized){ReminderEngine.rebuild(this);ui.render()} }
    override fun onSaveInstanceState(outState: Bundle) { outState.putBoolean("autoGreetingPending",autoGreetingPending); if(::ui.isInitialized)ui.saveState(outState); super.onSaveInstanceState(outState) }
    private fun stopConversation() { autoGreetingPending=false; ++connectionAttempt; connecting=false; if(::nativeVoice.isInitialized) nativeVoice.stop(); status.text="Conversation stopped"; if(::ui.isInitialized)ui.updateAssistantControls() }
    override fun onStop() { if(::nativeVoice.isInitialized) stopConversation(); super.onStop() }
    override fun onDestroy() { ++connectionAttempt; if(::nativeVoice.isInitialized) nativeVoice.dispose(); super.onDestroy() }
    private fun connect() {
        val secret = savedToken.orEmpty()
        if (secret.isBlank()) { status.text = "Enter the Cloudflare POC access token."; return }
        val attempt = ++connectionAttempt
        status.text = "Creating temporary voice session…"
        Thread {
            try {
                val conn = URL(endpoint).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 15000
                conn.readTimeout = 15000
                conn.setRequestProperty("Authorization", "Bearer $secret")
                conn.setRequestProperty("Content-Type", "application/json")
                conn.doOutput = true
                conn.outputStream.use { it.write("{}".toByteArray()) }
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    .bufferedReader().use { it.readText() }
                conn.disconnect()
                if (code !in 200..299) throw Exception("Session request failed (HTTP $code). Check the saved token or retry.")
                val response = JSONObject(body)
                val ephemeral = response.optString("value").ifBlank {
                    response.optJSONObject("client_secret")?.optString("value") ?: ""
                }
                if (ephemeral.isBlank()) throw Exception("Session response did not contain a client secret")
                runOnUiThread {
                    if (attempt == connectionAttempt && !isDestroyed) {
                        status.text = "Starting native Android audio…"
                        nativeVoice.start(ephemeral, voicePurpose)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (attempt == connectionAttempt && !isDestroyed) {
                        connecting = false
                        status.text = e.message ?: "Connection failed"
                        ui.updateAssistantControls()
                    }
                }
            }
        }.start()
    }

    private fun tokenKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
        }.generateKey()
    }

    private fun saveAccessToken(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, tokenKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val payload = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + "\n" +
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
        val output = tokenFile.startWrite()
        try {
            output.write(payload.toByteArray(Charsets.UTF_8))
            tokenFile.finishWrite(output)
        } catch (e: Exception) {
            tokenFile.failWrite(output)
            throw e
        }
    }

    private fun readAccessToken(): String? {
        val payload = try {
            tokenFile.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: java.io.FileNotFoundException) { return null }
        val parts = payload.split('\n')
        require(parts.size == 2) { "Invalid saved token" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, tokenKey(),
            GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
        return String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
            .takeIf { it.isNotBlank() }
    }

}




