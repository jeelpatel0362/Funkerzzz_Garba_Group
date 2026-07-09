package com.example.funkerzzzgarbagroup

import android.animation.ObjectAnimator
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.widget.ProgressBar
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch


class SplashScreen : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private var dotCount = 1
    private var elapsedSeconds = 0
    private val dotTexts = arrayOf("Loading.", "Loading..", "Loading...", "Loading")

    private lateinit var progressBar: ProgressBar
    private lateinit var loadingTV: AppCompatTextView
    private lateinit var continueBtn: AppCompatButton
    private var spinAnimator: ObjectAnimator? = null

    private val dotAnimator = object : Runnable {
        override fun run() {
            loadingTV.text = dotTexts[dotCount % dotTexts.size]
            dotCount++
            handler.postDelayed(this, 500)
        }
    }

    private val countdownRunnable = object : Runnable {
        override fun run() {
            elapsedSeconds++
            if (elapsedSeconds >= 2) {
                // Stop animation and check session
                handler.removeCallbacks(dotAnimator)
                val repository = (application as GarbaApplication).repository
                lifecycleScope.launch {
                    val isLoggedIn = repository.checkSession()
                    if (isLoggedIn) {
                        startActivity(Intent(this@SplashScreen, DashboardActivity::class.java))
                    } else {
                        startActivity(Intent(this@SplashScreen, LoginActivity::class.java))
                    }
                    finish()
                }
            } else {
                handler.postDelayed(this, 1000)
            }
        }
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_splash_screen)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        progressBar = findViewById(R.id.progressBar)
        loadingTV   = findViewById(R.id.loadingTV)
        continueBtn = findViewById(R.id.continueBtn)

        progressBar.visibility = View.GONE
        loadingTV.visibility   = View.GONE
        continueBtn.visibility = View.VISIBLE

        continueBtn.setOnClickListener {
            continueBtn.visibility = View.GONE
            progressBar.visibility = View.VISIBLE
            loadingTV.visibility   = View.VISIBLE

            spinAnimator = ObjectAnimator.ofFloat(progressBar, "rotation", 0f, 360f).apply {
                duration = 400
                repeatCount = ObjectAnimator.INFINITE
                interpolator = LinearInterpolator()
                start()
            }

            dotCount = 0
            elapsedSeconds = 0
            handler.post(dotAnimator)
            handler.postDelayed(countdownRunnable, 1000)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(dotAnimator)
        handler.removeCallbacks(countdownRunnable)
        spinAnimator?.cancel()
    }
}