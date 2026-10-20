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

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var status: TextView
    private lateinit var token: EditText
    private val endpoint = "https://parkinson-voice-api.hareskhan.workers.dev/session"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(18,18,18,18) }
        root.addView(TextView(this).apply { text = "Parkinson Voice POC • AI Care Assistant"; textSize = 22f })
        token = EditText(this).apply {
            hint = "POC access token (not stored)"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        root.addView(token)
        status = TextView(this).apply { text = "Use fictional information for testing." }
        root.addView(status)
        root.addView(Button(this).apply { text = "Start AI voice conversation"; setOnClickListener { prepareAndConnect() } })
        root.addView(Button(this).apply { text = "Test native microphone"; setOnClickListener { testNativeMicrophone() } })
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.addJavascriptInterface(object {
            @JavascriptInterface fun onMicrophoneResult(result: String) {
                runOnUiThread {
                    if (result == "ready") connect()
                    else status.text = "Microphone error: $result"
                }
            }
        }, "AndroidVoice")
        web.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread {
                    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
                        request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE) &&
                        request.origin.toString().startsWith("https://appassets.androidplatform.net")) {
                        request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                    } else request.deny()
                }
            }
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? =
                request?.url?.takeIf { it.host == "appassets.androidplatform.net" && it.path == "/assets/voice.html" }?.let {
                    WebResourceResponse("text/html", "UTF-8", assets.open("voice.html"))
                }
        }
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        web.loadUrl("https://appassets.androidplatform.net/assets/voice.html")
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    private fun testNativeMicrophone() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status.text = "Native microphone: Android permission not granted"
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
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
                runOnUiThread { status.text = "Native microphone OK: captured $samples samples. WebView capture is the likely problem." }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Native microphone failed: ${e.javaClass.simpleName}: ${e.message}" }
            } finally {
                try { recorder?.stop() } catch (_: Exception) {}
                recorder?.release()
            }
        }.start()
    }

    private fun prepareAndConnect() {
        status.text = "Checking microphone…"
        web.evaluateJavascript("prepareMicrophone().then(() => AndroidVoice.onMicrophoneResult('ready')).catch(e => AndroidVoice.onMicrophoneResult(e.name + ': ' + e.message))", null)
    }

    private fun connect() {
        val secret = token.text.toString().trim()
        if (secret.isBlank()) { status.text = "Enter the Cloudflare POC access token."; return }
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
                if (code !in 200..299) throw Exception("Session request failed (HTTP $code): $body")
                val response = JSONObject(body)
                val ephemeral = response.optString("value").ifBlank {
                    response.optJSONObject("client_secret")?.optString("value") ?: ""
                }
                if (ephemeral.isBlank()) throw Exception("Session response did not contain a client secret")
                runOnUiThread {
                    status.text = "Connecting microphone and AI…"
                    web.evaluateJavascript("startVoice(${JSONObject.quote(ephemeral)})", null)
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = e.message ?: "Connection failed" }
            }
        }.start()
    }

    override fun onDestroy() { web.destroy(); super.onDestroy() }
}
