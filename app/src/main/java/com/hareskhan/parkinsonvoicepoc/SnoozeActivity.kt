package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class SnoozeActivity : Activity() {
    private lateinit var field: EditText
    private lateinit var message: TextView
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; isFocusableInTouchMode = true; setPadding(32,24,32,24) }
        form.addView(TextView(this).apply { text = "Snooze reminder"; textSize = 24f })
        form.addView(TextView(this).apply { text = "Choose minutes or a time. This postpones this alert only. Your medication schedule stays the same." })
        field = EditText(this).apply { hint = "60 minutes or until 4 PM"; setSingleLine(); setText(state?.getString("input").orEmpty()) }
        form.addView(field)
        for (minutes in listOf(10,30,60,90)) form.addView(Button(this).apply { text = "$minutes minutes"; setOnClickListener { field.setText("$minutes"); review() } })
        form.addView(Button(this).apply { text = "Speak snooze time"; setOnClickListener {
            try { startActivityForResult(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PROMPT,"Say 60 minutes or snooze until 4 PM").putExtra(RecognizerIntent.EXTRA_LANGUAGE,"en-US"),42) }
            catch (_: android.content.ActivityNotFoundException) { message.text = "Voice recognition is unavailable. Type your snooze time above." }
        } })
        form.addView(Button(this).apply { text = "Review snooze"; setOnClickListener { review() } })
        form.addView(Button(this).apply { text = "Cancel"; setOnClickListener { finish() } })
        message = TextView(this); form.addView(message)
        setContentView(ScrollView(this).apply { addView(form) })
    }
    private fun review() {
        try {
            val at = SnoozeTime.resolve(field.text.toString())
            val label = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE, MMM d 'at' h:mm a"))
            AlertDialog.Builder(this).setTitle("Remind $label?").setMessage("Only this reminder will be postponed.")
                .setPositiveButton("Snooze") { _, _ ->
                    try { ReminderEngine.snoozeUntil(this,intent.getStringExtra("key").orEmpty(),intent.getLongExtra("base",Long.MIN_VALUE),at); Toast.makeText(this,"Reminder snoozed until $label",Toast.LENGTH_LONG).show(); finish() }
                    catch (e: Exception) { message.text = e.message ?: "Could not snooze. Review reminder permissions." }
                }.setNegativeButton("Change",null).show()
        } catch (e: Exception) { message.text = e.message }
    }
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode == 42 && resultCode == RESULT_OK) data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { field.setText(it); review() }
    }
    override fun onSaveInstanceState(outState: Bundle) { outState.putString("input",field.text.toString()); super.onSaveInstanceState(outState) }
}
