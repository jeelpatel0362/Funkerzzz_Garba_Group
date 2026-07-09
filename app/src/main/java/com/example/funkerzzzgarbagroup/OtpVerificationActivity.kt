package com.example.funkerzzzgarbagroup

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.Toast
import com.example.funkerzzzgarbagroup.databinding.ActivityOtpVerificationBinding

class OtpVerificationActivity : BaseActivity() {

    private lateinit var binding: ActivityOtpVerificationBinding
    private var isProcessing = false
    private var countDownTimer: CountDownTimer? = null
    private var targetContact: String = "your email"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOtpVerificationBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Retrieve target from Intent
        intent.getStringExtra("VERIFICATION_TARGET")?.let {
            targetContact = it
            binding.txtOtpSubtitle.text = "Enter the 4-digit code sent to\n$targetContact"
        }

        // Configure Toolbar
        showScreenTitle("OTP Verification", showActionButton = false)
        configureToolbar(
            showDrawer = false,
            onMenuClick = { handleBack() },
            showLogo = false
        )

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBack()
            }
        })

        setupOtpInputFocusShifting()
        startResendTimer()

        // Resend OTP trigger
        binding.btnResendOtp.setOnSafeClickListener {
            if (isProcessing) return@setOnSafeClickListener
            showToast("A new OTP has been sent to $targetContact!", ToastType.SUCCESS)
            startResendTimer()
        }

        // Back to Login link
        binding.txtBackToLoginLink.setOnSafeClickListener {
            if (isProcessing) return@setOnSafeClickListener
            handleBack()
        }

        // Verify button
        binding.btnVerifyOtp.setOnSafeClickListener {
            if (isProcessing) return@setOnSafeClickListener
            hideKeyboard()
            val otpCode = getOtpCode()
            if (otpCode.length < 4) {
                showToast("Please enter the complete 4-digit OTP code", ToastType.WARNING)
            } else {
                performOtpVerification()
            }
        }
    }

    private fun setupOtpInputFocusShifting() {
        val edits = arrayOf(binding.edtDigit1, binding.edtDigit2, binding.edtDigit3, binding.edtDigit4)

        for (i in edits.indices) {
            val currentEdit = edits[i]

            currentEdit.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    if (s?.length == 1 && i < edits.size - 1) {
                        edits[i + 1].requestFocus()
                    }
                }

                override fun afterTextChanged(s: Editable?) {}
            })

            currentEdit.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DEL) {
                    if (currentEdit.text.isNullOrEmpty() && i > 0) {
                        edits[i - 1].setText("")
                        edits[i - 1].requestFocus()
                        return@setOnKeyListener true
                    }
                }
                false
            }
        }
    }

    private fun startResendTimer() {
        binding.btnResendOtp.isEnabled = false
        binding.btnResendOtp.isClickable = false
        binding.btnResendOtp.setTextColor(Color.parseColor("#80FFFFFF"))

        countDownTimer?.cancel()
        countDownTimer = object : CountDownTimer(30000, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val secondsLeft = millisUntilFinished / 1000
                binding.btnResendOtp.text = "Resend in ${secondsLeft}s"
            }

            override fun onFinish() {
                binding.btnResendOtp.text = "Resend Code"
                binding.btnResendOtp.setTextColor(Color.parseColor("#FF2A6D")) // Brand Accent color
                binding.btnResendOtp.isEnabled = true
                binding.btnResendOtp.isClickable = true
            }
        }.start()
    }

    private fun getOtpCode(): String {
        return binding.edtDigit1.text.toString().trim() +
                binding.edtDigit2.text.toString().trim() +
                binding.edtDigit3.text.toString().trim() +
                binding.edtDigit4.text.toString().trim()
    }

    private fun performOtpVerification() {
        isProcessing = true
        setLoadingState(true)

        Handler(Looper.getMainLooper()).postDelayed({
            setLoadingState(false)
            isProcessing = false
            showToast("OTP Verified successfully!", ToastType.SUCCESS)

            // Navigate to Dashboard & clear stack
            val intent = Intent(this, DashboardActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        }, 1500)
    }

    private fun setLoadingState(isLoading: Boolean) {
        if (isLoading) {
            showLoading("Verifying OTP...")
            binding.txtVerifyBtnText.visibility = View.GONE
            binding.verifyProgress.visibility = View.VISIBLE
            binding.btnVerifyOtp.isEnabled = false
            binding.txtBackToLoginLink.isEnabled = false
            binding.edtDigit1.isEnabled = false
            binding.edtDigit2.isEnabled = false
            binding.edtDigit3.isEnabled = false
            binding.edtDigit4.isEnabled = false
        } else {
            hideLoading()
            binding.txtVerifyBtnText.visibility = View.VISIBLE
            binding.verifyProgress.visibility = View.GONE
            binding.btnVerifyOtp.isEnabled = true
            binding.txtBackToLoginLink.isEnabled = true
            binding.edtDigit1.isEnabled = true
            binding.edtDigit2.isEnabled = true
            binding.edtDigit3.isEnabled = true
            binding.edtDigit4.isEnabled = true
        }
    }

    private fun handleBack() {
        finish()
        overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
    }

    override fun onDestroy() {
        countDownTimer?.cancel()
        super.onDestroy()
    }
}
