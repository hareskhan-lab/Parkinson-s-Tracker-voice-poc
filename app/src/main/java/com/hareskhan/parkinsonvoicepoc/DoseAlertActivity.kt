package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.Toast
import java.time.LocalTime

/** Full-screen lock-screen dose alert with one huge Taken button, smart snooze and Dismiss. */
class DoseAlertActivity : Activity() {
    companion object {
        fun intent(c: Context, e: ReminderEvent) = Intent(c, DoseAlertActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
            .putExtra("key", e.key).putExtra("at", e.at).putExtra("profile", e.profileId).putExtra("scheduled", e.scheduled)
            .putExtra("title", e.title).putExtra("text", e.text)
    }
    private var busy = false
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); window.statusBarColor = Look.bg; window.navigationBarColor = Look.bg
        val key = intent.getStringExtra("key").orEmpty(); val profile = intent.getStringExtra("profile").orEmpty()
        val store = EntryStore.shared(this); val p = store.medications().find { it.optString("id") == profile }
        val name = p?.optString("medication_name") ?: "Medication"
        val pad = Look.pagePad(this)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(Look.bg); setPadding(pad, Look.dp(this@DoseAlertActivity, 48), pad, Look.dp(this@DoseAlertActivity, 32)) }
        body.addView(Look.label(this, if (key.startsWith("late:")) "RUNNING LATE" else "TIME FOR", 14f, if (key.startsWith("late:")) Look.off else Look.muted, true).apply { letterSpacing = .16f })
        body.addView(Look.label(this, name, 40f, bold = true))
        body.addView(Look.label(this, p?.optString("strength").orEmpty() + "  ·  " + MotorLogic.countdown(System.currentTimeMillis(), intent.getLongExtra("at", System.currentTimeMillis())), 18f, Look.muted))
        MotorLogic.amantadineWarning(name, LocalTime.now())?.let { body.addView(Look.label(this, it, 16f, Look.dysk).apply { setPadding(0, Look.dp(this@DoseAlertActivity, 12), 0, 0) }) }
        body.addView(Look.button(this, "Taken", Look.on, 160, 34f) {
            if (busy || p == null || !TapGate.allowLog("alert-taken")) return@button; busy = true
            try {
                val saved = store.recordTaken(profile, intent.getStringExtra("scheduled").orEmpty())
                TapGate.lockLogging()
                getSystemService(NotificationManager::class.java).cancel(key, 1)
                ReminderEngine.notifyTakenUndo(this, saved)
                Toast.makeText(this, "$name logged. Undo available for 10 min.", Toast.LENGTH_LONG).show()
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("dose_saved_id", saved.getString("id")))
                finish()
            } catch (e: Exception) { busy = false; Toast.makeText(this, e.message ?: "Could not log.", Toast.LENGTH_LONG).show() }
        }.apply { contentDescription = "Taken. Log $name as taken now." })
        val now = System.currentTimeMillis()
        val nextFixed = store.medications().flatMap { EffectiveSchedule.slots(it, store.entries(), java.time.LocalDate.now(), java.time.LocalDate.now().plusDays(1)) }.map { it.at }.filter { it > now + 60_000 }.minOrNull()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (m in MotorLogic.smartSnooze(now, nextFixed).take(3)) row.addView(Look.button(this, "+$m min", Look.panel, 80, 20f) {
            try { ReminderEngine.snoozeUntil(this, key, intent.getLongExtra("at", 0), System.currentTimeMillis() + m * 60_000L); finish() }
            catch (e: Exception) { Toast.makeText(this, e.message, Toast.LENGTH_LONG).show() }
        }.apply { contentDescription = "Snooze $m minutes"; layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = Look.dp(this@DoseAlertActivity, 8); topMargin = Look.dp(this@DoseAlertActivity, 16) } })
        body.addView(row)
        body.addView(Look.button(this, "Dismiss", Look.panel) { getSystemService(NotificationManager::class.java).cancel(key, 1); finish() }.apply { contentDescription = "Dismiss dose alert" })
        setContentView(body)
    }
}
