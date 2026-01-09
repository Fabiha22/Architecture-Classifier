package com.example.architectureclassifier

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class WelcomeActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_welcome_simple) // Use simple layout

        val tvTitle = findViewById<TextView>(R.id.tv_welcome_title)
        val tvSubtitle = findViewById<TextView>(R.id.tv_welcome_subtitle)
        val btnGetStarted = findViewById<Button>(R.id.btn_get_started)
        val tvAppName = findViewById<TextView>(R.id.tv_app_name)

        // Make sure all views are visible
        tvTitle.alpha = 1f
        tvSubtitle.alpha = 1f
        btnGetStarted.alpha = 1f
        tvAppName.alpha = 1f

        btnGetStarted.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java)
            startActivity(intent)
        }
    }
}