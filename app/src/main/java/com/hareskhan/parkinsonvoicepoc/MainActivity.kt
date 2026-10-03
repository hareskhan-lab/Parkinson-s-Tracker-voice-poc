package com.hareskhan.parkinsonvoicepoc

import android.Manifest
import android.app.Activity
import android.os.Bundle
import android.content.pm.PackageManager
import android.graphics.Color
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48,48,48,48)
            setBackgroundColor(Color.rgb(245,248,250))
        }
        root.addView(TextView(this).apply {
            text = "AI Care Assistant"
            textSize = 28f
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "●"
            textSize = 110f
            gravity = Gravity.CENTER
        })
        val status = TextView(this).apply {
            text = "Ready for voice POC"
            textSize = 18f
            gravity = Gravity.CENTER
        }
        root.addView(status)
        root.addView(Button(this).apply {
            text = "Start conversation"
            setOnClickListener { status.text = "Microphone ready — realtime AI wiring is next." }
        })
        setContentView(root)
    }
}
