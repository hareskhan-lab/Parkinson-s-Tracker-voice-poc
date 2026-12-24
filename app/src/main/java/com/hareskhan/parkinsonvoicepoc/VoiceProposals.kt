package com.hareskhan.parkinsonvoicepoc

import android.app.Activity
import org.json.JSONObject

/** Holds one voice-proposed ON/OFF check-in until the user confirms it on screen or by a clear "yes". */
object VoiceProposals {
    @Volatile var pending: JSONObject? = null
    /** Normalises tool arguments into a card; unknown or unsure state becomes low confidence → tap choices. */
    fun build(args: JSONObject): JSONObject {
        val state = args.optString("state")
        val known = state in MotorLogic.states
        val sev = JSONObject()
        for (k in MotorLogic.symptoms.keys) if (args.has(k) && !args.isNull(k)) args.optInt(k, -1).takeIf { it in 0..4 }?.let { sev.put(k, it) }
        return JSONObject().put("state", if (known) state else "unsure").put("severity", sev)
            .put("confidence", if (known && args.optString("confidence") != "low") "high" else "low")
            .put("note", args.optString("note").trim().take(500)).put("source", "voice")
    }
    fun propose(args: JSONObject): JSONObject = build(args).also { pending = it }
    fun confirm(a: Activity, after: () -> Unit) {
        val p = pending ?: return
        if (p.optString("state") !in MotorLogic.states) return
        if (TapGate.loggingBlocked()) return
        pending = null
        MotorSave.save(a, JSONObject(p.toString()).apply { remove("confidence") }, after)
    }
}
