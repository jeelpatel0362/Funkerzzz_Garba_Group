package com.example.funkerzzzgarbagroup

import android.content.Intent
import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.example.funkerzzzgarbagroup.databinding.ActivityForgotPasswordBinding
import kotlinx.coroutines.launch

class ForgotPasswordActivity : BaseActivity() {

    private lateinit var binding: ActivityForgotPasswordBinding
    private var isProcessing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityForgotPasswordBinding.inflate(layoutInflater)
        setContentView(binding.root)

        showScreenTitle("Reset Password", showActionButton = false)
        configureToolbar(
            showDrawer = false,
            onMenuClick = { handleBack() },
            showLogo = false
        )

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { handleBack() }
        })

        binding.txtBackToLoginLink.setOnSafeClickListener {
            if (isProcessing) return@setOnSafeClickListener
            handleBack()
        }

        binding.btnResetPassword.setOnSafeClickListener {
            if (isProcessing) return@setOnSafeClickListener
            hideKeyboard()
            if (validateInputs()) {
                performReset()
            }
        }
    }

    private fun validateInputs(): Boolean {
        var isValid = true
        val email = binding.edtResetEmailOrPhone.text.toString().trim()

        if (email.isEmpty()) {
            binding.tilResetEmailOrPhone.error = "Email address is required"
            isValid = false
        } else if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.tilResetEmailOrPhone.error = "Enter a valid email address"
            isValid = false
        } else {
            binding.tilResetEmailOrPhone.error = null
        }

        return isValid
    }

    private fun performReset() {
        isProcessing = true
        setLoadingState(true)

        val email = binding.edtResetEmailOrPhone.text.toString().trim()

        val repository = (application as GarbaApplication).repository
        lifecycleScope.launch {
            repository.resetPassword(email)
                .onSuccess {
                    setLoadingState(false)
                    isProcessing = false
                    showToast("Password reset link sent to $email. Check your inbox.", ToastType.SUCCESS)
                    // Return to Login — user clicks the reset link from their email client
                    val intent = Intent(this@ForgotPasswordActivity, LoginActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(intent)
                    finish()
                }
                .onFailure { error ->
                    setLoadingState(false)
                    isProcessing = false
                    val msg = error.localizedMessage ?: "Error sending reset link"
                    showToast("Error: $msg", ToastType.ERROR)
                }
        }
    }

    private fun setLoadingState(isLoading: Boolean) {
        if (isLoading) {
            showLoading("Sending email...")
            binding.txtResetBtnText.visibility     = View.GONE
            binding.resetProgress.visibility       = View.VISIBLE
            binding.btnResetPassword.isEnabled     = false
            binding.txtBackToLoginLink.isEnabled   = false
        } else {
            hideLoading()
            binding.txtResetBtnText.visibility     = View.VISIBLE
            binding.resetProgress.visibility       = View.GONE
            binding.btnResetPassword.isEnabled     = true
            binding.txtBackToLoginLink.isEnabled   = true
        }
    }

    private fun handleBack() {
        finish()
        overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
    }
}
