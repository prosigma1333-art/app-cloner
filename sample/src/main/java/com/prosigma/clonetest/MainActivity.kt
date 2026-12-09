package com.prosigma.clonetest

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        var taps = 0
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }
        layout.addView(TextView(this).apply { text = "Clone Test Target" })
        layout.addView(TextView(this).apply { text = "A minimal sample APK for testing App Cloner." })
        layout.addView(TextView(this).apply { text = "Package: com.prosigma.clonetest" })
        layout.addView(TextView(this).apply { text = "Version: 1.2.0 (3)" })
        val counter = TextView(this).apply { text = "Button presses: 0" }
        layout.addView(counter)
        layout.addView(Button(this).apply {
            text = "Test interaction"
            setOnClickListener {
                taps++
                counter.text = "Button presses: $taps"
            }
        })
        setContentView(layout)
    }
}
