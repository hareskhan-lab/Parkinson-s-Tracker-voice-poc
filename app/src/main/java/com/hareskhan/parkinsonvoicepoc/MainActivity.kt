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
    private lateinit var web: WebView
    private lateinit var status: TextView
    private lateinit var token: EditText
    private lateinit var nativeVoice: NativeVoiceSession
    private lateinit var records: EntryStore
    private lateinit var draftPanel: LinearLayout
    private lateinit var historyButton: Button
    private lateinit var conversationText: TextView
    private lateinit var conversationScroll: ScrollView
    private var voicePurpose = ""
    private var connectionAttempt = 0
    private var connecting = false
    private var diagnosticRunning = false
    private var pageReady = false
    private var autoGreetingPending = true
    private var savedToken: String? = null
    private val tokenFile by lazy { AtomicFile(File(noBackupFilesDir, "voice-access-token.enc")) }
    private val keyAlias = "parkinson_voice_access_token"
    private val endpoint = "https://parkinson-voice-api.hareskhan.workers.dev/session"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try { records = EntryStore(this) } catch (_: Exception) {
            android.app.AlertDialog.Builder(this).setTitle("Could not open your records")
                .setMessage("Your saved file has been left untouched. Close the app and retry; do not uninstall.")
                .setPositiveButton("Close") { _, _ -> finish() }.setCancelable(false).show()
            return
        }
        autoGreetingPending = savedInstanceState?.getBoolean("autoGreetingPending", true) ?: true
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(18,18,18,18) }
        root.setOnApplyWindowInsetsListener { view, insets ->
            view.setPadding(18 + insets.systemWindowInsetLeft, 18 + insets.systemWindowInsetTop,
                18 + insets.systemWindowInsetRight, 18 + insets.systemWindowInsetBottom)
            insets
        }
        root.addView(TextView(this).apply { text = "Parkinson’s Tracker"; textSize = 26f })
        root.addView(TextView(this).apply { text = "Tell your assistant. Review and correct. Save."; textSize = 17f })
        token = EditText(this).apply {
            hint = "Enter access token once"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        val credentialPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        credentialPanel.addView(token)
        val credentialSummary = TextView(this)
        val manageToken = Button(this).apply { text = "Change or remove saved token" }
        fun refreshCredentialUi() {
            val hasSavedToken = !savedToken.isNullOrBlank()
            credentialPanel.visibility = if (hasSavedToken) View.GONE else View.VISIBLE
            credentialSummary.text = if (hasSavedToken) "Access token saved securely on this phone." else "Save your access token once to use it automatically."
            manageToken.visibility = if (hasSavedToken) View.VISIBLE else View.GONE
        }
        credentialPanel.addView(Button(this).apply {
            text = "Save access token"
            setOnClickListener {
                val value = token.text.toString().trim()
                if (value.isBlank()) {
                    status.text = "Enter an access token first."
                } else {
                    try {
                        saveAccessToken(value)
                        savedToken = value
                        token.text.clear()
                        refreshCredentialUi()
                        status.text = "Access token saved. You can start a voice conversation."
                        greetOnLaunchIfReady()
                    } catch (_: Exception) {
                        status.text = "Could not save the token securely. Please try again."
                    }
                }
            }
        })
        manageToken.setOnClickListener {
            android.app.AlertDialog.Builder(this)
                .setTitle("Saved access token")
                .setItems(arrayOf("Replace token", "Remove token")) { _, which ->
                    if (which == 0) {
                        token.text.clear()
                        credentialPanel.visibility = View.VISIBLE
                        token.requestFocus()
                        status.text = "Enter a replacement and tap Save access token."
                    } else {
                        try {
                            tokenFile.delete()
                            savedToken = null
                            token.text.clear()
                            refreshCredentialUi()
                            stopConversation()
                            status.text = "Saved access token removed from this phone."
                        } catch (_: Exception) {
                            status.text = "Could not remove the saved token. Please try again."
                        }
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
        root.addView(credentialSummary)
        root.addView(credentialPanel)
        root.addView(manageToken)
        status = TextView(this).apply { text = "Records stay on this phone. Voice is processed by the AI service. Reminders are not available."; textSize = 16f }
        root.addView(status)
        try {
            savedToken = readAccessToken()
        } catch (_: Exception) {
            status.text = "Saved token could not be opened. Enter and save it again."
        }
        refreshCredentialUi()
        root.addView(Button(this).apply { text = "Talk to Assistant"; textSize = 20f; minHeight = 64
            setOnClickListener { voicePurpose = ""; prepareAndConnect() } })
        root.addView(Button(this).apply { text = "Log Medication by Voice"; textSize = 20f; minHeight = 64
            setOnClickListener { beginLogging("log a medication you took") } })
        root.addView(Button(this).apply { text = "Log Symptoms by Voice"; textSize = 20f; minHeight = 64
            setOnClickListener { beginLogging("log your symptoms") } })
        root.addView(Button(this).apply { text = "Stop Conversation"; textSize = 20f; minHeight = 64
            setOnClickListener { stopConversation() } })
        historyButton = Button(this).apply { textSize = 20f; minHeight = 64; setOnClickListener { showHistory() } }
        root.addView(historyButton)
        root.addView(TextView(this).apply { text = "Conversation"; textSize = 21f })
        conversationText = TextView(this).apply {
            textSize = 20f
            setTextIsSelectable(true)
            setPadding(16, 16, 16, 16)
            text = records.conversation().joinToString("\n\n").ifBlank { "Your conversation will appear here." }
        }
        conversationScroll = ScrollView(this).apply { addView(conversationText) }
        root.addView(conversationScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            (260 * resources.displayMetrics.density).toInt()))
        draftPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(draftPanel)
        refreshDraft()
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        nativeVoice = NativeVoiceSession(applicationContext,
            onStatus = { message -> runOnUiThread { if (!isDestroyed) status.text = message } },
            onLine = { message -> runOnUiThread {
                if (!isDestroyed) {
                    try {
                        records.appendConversation(message)
                        conversationText.text = records.conversation().joinToString("\n\n")
                    } catch (_: Exception) {
                        conversationText.append("\n\n" + message)
                        status.text = "Conversation shown, but could not be kept on this phone."
                    }
                    conversationScroll.post { conversationScroll.fullScroll(View.FOCUS_DOWN) }
                }
            } },
            onTool = { name, arguments ->
                when (name) {
                    "remember_name" -> {
                        val value = arguments.optString("name").trim()
                        require(value.isNotBlank())
                        records.setName(value)
                        JSONObject().put("status", "name_saved")
                    }
                    "prepare_entry" -> {
                        val prepared = try { records.prepare(arguments) } catch (e: Exception) {
                            runOnUiThread { if (!isDestroyed) status.text = "Draft not updated: " + (e.message ?: "Please retry.") }
                            throw e
                        }
                        runOnUiThread { if (!isDestroyed) refreshDraft() }
                        EntryDraft.result(prepared)
                    }
                    else -> JSONObject().put("status", "unsupported_tool")
                }
            }, userName = { records.name() }, entryContext = { records.voiceContext() })
        web.addJavascriptInterface(object {
            @JavascriptInterface fun stopConversation() {
                runOnUiThread { this@MainActivity.stopConversation() }
            }
        }, "AndroidVoice")
        web.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) { request.deny() }
        }
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                pageReady = true
                greetOnLaunchIfReady()
            }
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? =
                request?.url?.takeIf { it.host == "appassets.androidplatform.net" && it.path == "/assets/voice.html" }?.let {
                    WebResourceResponse("text/html", "UTF-8", assets.open("voice.html"))
                }
        }
        // The WebView is retained only for launch readiness; conversation text is native and readable.
        setContentView(ScrollView(this).apply { addView(root) })
        web.loadUrl("https://appassets.androidplatform.net/assets/voice.html")
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    private fun beginLogging(purpose: String) {
        if (connecting) stopConversation()
        voicePurpose = purpose
        prepareAndConnect()
    }

    private fun entryFields(parent: LinearLayout, entry: JSONObject, changed: () -> Unit) {
        val visible = if (entry.optString("kind") == "medication")
            listOf("medication_name", "dose", "time", "frequency", "notes")
            else listOf("symptoms", "severity", "time", "notes")
        for (key in visible) {
            parent.addView(TextView(this).apply { text = EntryStore.fields[key]; textSize = 17f })
            parent.addView(EditText(this).apply {
                textSize = 20f
                setText(entry.optString(key))
                hint = if (key == "time") "Date and time as reported" else "Not provided"
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) { entry.put(key, s.toString().take(2000)); changed() }
                })
            })
        }
    }

    private fun refreshDraft() {
        historyButton.text = "View History (${records.entries().size})"
        draftPanel.removeAllViews()
        val draft = records.draft()
        if (draft == null) {
            draftPanel.addView(TextView(this).apply { text = "Your assistant will fill in an editable draft here."; textSize = 18f })
            return
        }
        draftPanel.addView(TextView(this).apply { text = "Review ${draft.optString("kind")} draft"; textSize = 23f })
        draftPanel.addView(TextView(this).apply { text = "Correct anything below, or tell the assistant what to change. Tap Save when ready."; textSize = 17f })
        val readiness = TextView(this).apply { textSize = 18f }
        draftPanel.addView(readiness)
        val saveButton = Button(this).apply { text = "Save Entry"; textSize = 21f; minHeight = 64 }
        fun updateReadiness() {
            val missing = EntryDraft.missingFields(draft)
            readiness.text = if (missing.isEmpty()) "Ready to review and save."
                else "Still needed: " + missing.joinToString(", ") { EntryStore.fields[it].orEmpty() } + ". Tell the assistant or fill in the fields below."
            saveButton.isEnabled = missing.isEmpty()
        }
        updateReadiness()
        entryFields(draftPanel, draft) {
            try { records.updateDraft(draft) } catch (_: Exception) { status.text = "Could not keep draft changes. Please retry Save." }
            updateReadiness()
        }
        draftPanel.addView(saveButton.apply {
            text = "Save Entry"; textSize = 21f; minHeight = 64
            setOnClickListener {
                try {
                    records.save(draft)
                    nativeVoice.entrySaved(draft)
                    status.text = "Saved to history on this phone."
                    refreshDraft()
                } catch (e: IllegalArgumentException) {
                    status.text = e.message
                    android.app.AlertDialog.Builder(this@MainActivity).setTitle("Entry not saved")
                        .setMessage(e.message).setPositiveButton("Review draft", null).show()
                }
                catch (_: Exception) {
                    status.text = "Could not save. Your draft remains available; please retry."
                    android.app.AlertDialog.Builder(this@MainActivity).setTitle("Entry not saved")
                        .setMessage("Device storage could not be updated. Your draft remains available.")
                        .setPositiveButton("Review draft", null).show()
                }
            }
        })
        draftPanel.addView(Button(this).apply {
            text = "Discard Draft"
            setOnClickListener {
                android.app.AlertDialog.Builder(this@MainActivity).setTitle("Discard this draft?")
                    .setPositiveButton("Discard") { _, _ ->
                        try { records.discardDraft(); refreshDraft() } catch (_: Exception) { status.text = "Could not discard draft." }
                    }.setNegativeButton("Keep", null).show()
            }
        })
    }

    private fun showHistory() {
        val entries = records.entries()
        if (entries.isEmpty()) {
            android.app.AlertDialog.Builder(this).setTitle("History").setMessage("No saved entries yet. Ask your assistant to fill an entry, then review and tap Save.")
                .setPositiveButton("Close", null).show()
            return
        }
        val labels = entries.map {
            val title = if (it.optString("kind") == "medication") it.optString("medication_name") else it.optString("symptoms")
            "${it.optString("time")}\n${it.optString("kind").replaceFirstChar { c -> c.uppercase() }}: ${title.take(100)}"
        }.toTypedArray()
        android.app.AlertDialog.Builder(this).setTitle("Saved History • tap to review or edit")
            .setItems(labels) { _, which -> editSavedEntry(entries[which]) }.setNegativeButton("Close", null).show()
    }

    private fun editSavedEntry(entry: JSONObject) {
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 12, 24, 12) }
        entryFields(form, entry) {}
        val dialog = android.app.AlertDialog.Builder(this).setTitle("Review saved ${entry.optString("kind")}")
            .setView(ScrollView(this).apply { addView(form) }).setPositiveButton("Save Changes", null)
            .setNegativeButton("Cancel", null).create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                try {
                    records.save(entry)
                    nativeVoice.entrySaved(entry)
                    status.text = "Changes saved to history."
                    dialog.dismiss()
                    refreshDraft()
                } catch (e: IllegalArgumentException) { Toast.makeText(this, e.message, Toast.LENGTH_LONG).show() }
                catch (_: Exception) { Toast.makeText(this, "Could not save changes. Please retry.", Toast.LENGTH_LONG).show() }
            }
        }
        dialog.show()
    }

    private fun testNativeMicrophone() {
        if (connecting || diagnosticRunning) {
            status.text = "Stop the conversation before running the microphone test."
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status.text = "Native microphone: Android permission not granted"
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        diagnosticRunning = true
        status.text = "Testing native Android microphone…"
        Thread {
            var recorder: AudioRecord? = null
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
                val sampleRate = 16000
                val minBuffer = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                if (minBuffer <= 0) throw IllegalStateException("Invalid audio buffer size: $minBuffer")
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, minBuffer * 2
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("AudioRecord failed to initialize")
                recorder.startRecording()
                if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IllegalStateException("AudioRecord could not start")
                val data = ShortArray(minBuffer / 2)
                val samples = recorder.read(data, 0, data.size)
                if (samples <= 0) throw IllegalStateException("AudioRecord read failed: $samples")
                runOnUiThread { status.text = "Native microphone OK: captured $samples samples." }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Native microphone failed: ${e.javaClass.simpleName}: ${e.message}" }
            } finally {
                try { recorder?.stop() } catch (_: Exception) {}
                recorder?.release()
                runOnUiThread { diagnosticRunning = false }
            }
        }.start()
    }

    private fun prepareAndConnect() {
        autoGreetingPending = false
        if (savedToken.isNullOrBlank()) { status.text = "Enter your access token and tap Save access token first."; return }
        if (diagnosticRunning) { status.text = "Wait for the microphone test to finish."; return }
        if (connecting) { status.text = "A voice session is already starting or active. Tap Stop before restarting."; return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            status.text = "Allow microphone access, then tap Start again."
            return
        }
        connecting = true
        // Keep the conversation visible across Stop / Start and process restarts.
        connect()
    }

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
                    }
                }
            }
        }.start()
    }

    private fun greetOnLaunchIfReady() {
        if (!autoGreetingPending || !pageReady || savedToken.isNullOrBlank() || isDestroyed) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        prepareAndConnect()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            greetOnLaunchIfReady()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("autoGreetingPending", autoGreetingPending)
        super.onSaveInstanceState(outState)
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

    private fun stopConversation() {
        autoGreetingPending = false
        ++connectionAttempt
        connecting = false
        nativeVoice.stop()
        status.text = "Stopped"
    }

    override fun onStop() {
        if (::nativeVoice.isInitialized) stopConversation()
        super.onStop()
    }

    override fun onDestroy() {
        ++connectionAttempt
        if (::nativeVoice.isInitialized) nativeVoice.dispose()
        if (::web.isInitialized) web.destroy()
        super.onDestroy()
    }
}


