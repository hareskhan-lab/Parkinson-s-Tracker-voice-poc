package com.hareskhan.parkinsonvoicepoc

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.graphics.Color
import android.view.Gravity
import android.widget.*
import org.json.JSONObject
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private val questions = listOf(
        "What medication did you take?",
        "What dose did you take?",
        "At what time did you take it?",
        "What symptoms are you experiencing?",
        "Are you currently ON, OFF, or unsure?"
    )
    private val keys = listOf("medication", "dose", "taken_time", "symptoms", "on_off")
    private val answers = mutableListOf<String>()
    private var index = 0
    private var tts: TextToSpeech? = null
    private lateinit var status: TextView
    private lateinit var detail: TextView
    private lateinit var button: Button
    private val requestSpeech = 41

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(36, 36, 36, 36)
            setBackgroundColor(Color.rgb(245,248,250))
        }
        root.addView(TextView(this).apply { text = "AI Care Assistant (Voice POC)"; textSize = 25f; gravity = Gravity.CENTER })
        root.addView(TextView(this).apply { text = "●"; textSize = 90f; gravity = Gravity.CENTER })
        status = TextView(this).apply { textSize = 20f; gravity = Gravity.CENTER; text = "Ready to start" }
        root.addView(status)
        detail = TextView(this).apply { textSize = 16f; setPadding(0,20,0,20) }
        root.addView(detail)
        button = Button(this).apply { text = "Start conversation"; setOnClickListener { nextStep() } }
        root.addView(button)
        root.addView(Button(this).apply {
            text = "Start over"
            setOnClickListener { answers.clear(); index = 0; detail.text = ""; status.text = "Ready to start"; button.text = "Start conversation" }
        })
        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onInit(code: Int) {
        if (code == TextToSpeech.SUCCESS) tts?.language = Locale.US
    }

    private fun say(message: String) { tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "question") }

    private fun nextStep() {
        if (index < questions.size) {
            val question = questions[index]
            status.text = question
            button.text = "Tap to answer"
            say(question)
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 42)
                return
            }
            try {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
                    putExtra(RecognizerIntent.EXTRA_PROMPT, question)
                }
                startActivityForResult(intent, requestSpeech)
            } catch (e: Exception) {
                status.text = "Speech recognition unavailable on this device."
            }
        } else {
            status.text = "Review your answers"
            detail.text = keys.zip(answers).joinToString("\n") { (key, value) -> "$key: $value" }
            button.text = "Confirm and save"
            button.setOnClickListener { save() }
            say("Please review your answers. Tap confirm and save when they are correct.")
        }
    }

    @Deprecated("Uses the Android speech activity for this initial prototype")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != requestSpeech) return
        val heard = if (resultCode == RESULT_OK) data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() else null
        if (heard.isNullOrBlank()) {
            status.text = "No answer captured. Tap to retry."
            return
        }
        answers.add(heard)
        detail.text = keys.take(answers.size).zip(answers).joinToString("\n") { (key, value) -> "$key: $value" }
        index++
        button.text = if (index < questions.size) "Next question" else "Review answers"
        status.text = "Recorded: $heard"
    }

    private fun save() {
        val record = JSONObject()
        keys.zip(answers).forEach { (key, value) -> record.put(key, value) }
        record.put("saved_at", System.currentTimeMillis())
        val file = "voice_record_${System.currentTimeMillis()}.json"
        openFileOutput(file, MODE_PRIVATE).use { it.write(record.toString(2).toByteArray()) }
        status.text = "Saved locally: $file"
        button.isEnabled = false
        say("Your entry has been saved.")
    }

    override fun onDestroy() { tts?.stop(); tts?.shutdown(); super.onDestroy() }
}
