package com.example.funkerzzzgarbagroup

import android.content.Intent
import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.example.funkerzzzgarbagroup.databinding.ActivityLoginBinding
import kotlinx.coroutines.launch

class LoginActivity : BaseActivity() {

    private lateinit var binding: ActivityLoginBinding
    private var isProcessing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Configure toolbar — hide back arrow since this is the entry point
        showScreenTitle("Login", showActionButton = false)
        configureToolbar(
            showDrawer = false,
            showLogo = false
        )
        binding.toolbarLayout.btnMenu.visibility = View.GONE

        // Remember Me container toggle click
        binding.layoutRememberMe.setOnSafeClickListener {
            if (isProcessing) return@setOnSafeClickListener
            binding.chkRememberMe.isChecked = !binding.chkRememberMe.isChecked
        }

        // Forgot password navigation
        binding.txtForgotPassword.setOnSafeClickListener {
            if (isProcessing) return@setOnSafeClickListener
            hideKeyboard()
            val intent = Intent(this, ForgotPasswordActivity::class.java)
            startActivity(intent)
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }

        // Sign Up navigation
        binding.txtSignUpLink.setOnSafeClickListener {
            if (isProcessing) return@setOnSafeClickListener
            hideKeyboard()
            val intent = Intent(this, SignUpActivity::class.java)
            startActivity(intent)
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }

        // Login Button
        binding.btnLogin.setOnSafeClickListener {
            if (isProcessing) return@setOnSafeClickListener
            hideKeyboard()
            if (validateInputs()) {
                performLogin()
            }
        }
    }

    private fun validateInputs(): Boolean {
        var isValid = true
        val email = binding.edtEmailOrPhone.text.toString().trim()
        val password = binding.edtPassword.text.toString()

        if (email.isEmpty()) {
            binding.tilEmailOrPhone.error = "Email address is required"
            isValid = false
        } else if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.tilEmailOrPhone.error = "Enter a valid email address"
            isValid = false
        } else {
            binding.tilEmailOrPhone.error = null
        }

        if (password.isEmpty()) {
            binding.tilPassword.error = "Password is required"
            isValid = false
        } else if (password.length < 6) {
            binding.tilPassword.error = "Password must be at least 6 characters"
            isValid = false
        } else {
            binding.tilPassword.error = null
        }

        return isValid
    }

    private fun performLogin() {
        val repository = (application as GarbaApplication).repository
        if (!repository.isNetworkAvailable()) {
            showToast("Please check your connection and try again.", ToastType.NO_INTERNET)
            return
        }

        isProcessing = true
        setLoadingState(true)

        val email    = binding.edtEmailOrPhone.text.toString().trim()
        val password = binding.edtPassword.text.toString()

        lifecycleScope.launch {
            repository.login(email, password)
                .onSuccess {
                    showLoading("Fetching data...")
                    try {
                        (application as GarbaApplication).syncManager.clearLocalCache()
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    repository.triggerManualSync()
                    setLoadingState(false)
                    isProcessing = false
                    showToast("Login Successful!", ToastType.SUCCESS)
                    val intent = Intent(this@LoginActivity, DashboardActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(intent)
                    finish()
                }
                .onFailure { error ->
                    setLoadingState(false)
                    isProcessing = false
                    val isNetworkError = error is java.net.UnknownHostException || 
                                         error is java.net.ConnectException || 
                                         error is java.net.SocketTimeoutException ||
                                         error.message?.contains("Unable to resolve host", ignoreCase = true) == true
                    if (isNetworkError) {
                        showToast("Please check your network connection and try again.", ToastType.NO_INTERNET)
                    } else {
                        val msg = error.localizedMessage ?: "Unknown login error"
                        showToast("Login Failed: $msg", ToastType.ERROR)
                    }
                }
        }
    }

    private fun setLoadingState(isLoading: Boolean) {
        if (isLoading) {
            showLoading("Signing in...")
            binding.txtLoginBtnText.visibility  = View.GONE
            binding.loginProgress.visibility    = View.VISIBLE
            binding.btnLogin.isEnabled          = false
            binding.txtForgotPassword.isEnabled = false
            binding.txtSignUpLink.isEnabled     = false
        } else {
            hideLoading()
            binding.txtLoginBtnText.visibility  = View.VISIBLE
            binding.loginProgress.visibility    = View.GONE
            binding.btnLogin.isEnabled          = true
            binding.txtForgotPassword.isEnabled = true
            binding.txtSignUpLink.isEnabled     = true
        }
    }
}
