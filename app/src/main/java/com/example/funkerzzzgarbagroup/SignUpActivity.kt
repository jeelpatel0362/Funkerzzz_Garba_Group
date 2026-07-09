package com.example.funkerzzzgarbagroup

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.funkerzzzgarbagroup.databinding.ActivitySignUpBinding
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

class SignUpActivity : BaseActivity() {

    private lateinit var binding: ActivitySignUpBinding
    private var isProcessing = false
    private var selectedPhotoPath: String? = null

    private val viewModel: SignUpViewModel by viewModels {
        SignUpViewModelFactory((application as GarbaApplication).repository)
    }

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val localPath = saveImageToInternalStorage(uri)
            if (localPath != null) {
                selectedPhotoPath = localPath
                showSelectedPhoto(localPath)
            } else {
                showToast("Failed to save profile image", ToastType.ERROR)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySignUpBinding.inflate(layoutInflater)
        setContentView(binding.root)

        showScreenTitle("Sign Up", showActionButton = false)
        configureToolbar(
            showDrawer = false,
            onMenuClick = { handleBack() },
            showLogo = false
        )

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { handleBack() }
        })

        binding.btnUploadPhoto.setOnSafeClickListener {
            if (isProcessing) return@setOnSafeClickListener
            pickImageLauncher.launch("image/*")
        }

        binding.txtLoginLink.setOnSafeClickListener {
            if (isProcessing) return@setOnSafeClickListener
            handleBack()
        }

        binding.btnSignUp.setOnSafeClickListener {
            if (isProcessing) return@setOnSafeClickListener
            hideKeyboard()
            if (validateInputs()) {
                isProcessing = true
                setLoadingState(true)
                performSignUp()
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state ->
                        handleUiState(state)
                    }
                }
                launch {
                    viewModel.events.collect { event ->
                        handleEvent(event)
                    }
                }
            }
        }
    }

    private fun showSelectedPhoto(path: String) {
        setCircularImage(path, binding.imgProfilePhoto)
        binding.imgProfilePhoto.visibility = View.VISIBLE
        binding.imgPlaceholder.visibility  = View.GONE
    }

    private fun saveImageToInternalStorage(uri: Uri): String? {
        return try {
            val inputStream = contentResolver.openInputStream(uri) ?: return null
            val folder = File(filesDir, "profile_photos")
            if (!folder.exists()) folder.mkdirs()
            val file = File(folder, "img_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { inputStream.copyTo(it) }
            inputStream.close()
            file.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun validateInputs(): Boolean {
        var isValid = true

        val fullName        = binding.edtFullName.text.toString().trim()
        val email           = binding.edtEmail.text.toString().trim()
        val mobile          = binding.edtMobileNumber.text.toString().trim()
        val password        = binding.edtPassword.text.toString()
        val confirmPassword = binding.edtConfirmPassword.text.toString()

        if (fullName.isEmpty()) {
            binding.tilFullName.error = "Full Name is required"; isValid = false
        } else { binding.tilFullName.error = null }

        if (email.isEmpty()) {
            binding.tilEmail.error = "Email address is required"; isValid = false
        } else if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.tilEmail.error = "Enter a valid email address"; isValid = false
        } else { binding.tilEmail.error = null }

        if (mobile.isEmpty()) {
            binding.tilMobileNumber.error = "Mobile Number is required"; isValid = false
        } else if (mobile.length < 10 || !mobile.all { it.isDigit() }) {
            binding.tilMobileNumber.error = "Enter a valid 10-digit mobile number"; isValid = false
        } else { binding.tilMobileNumber.error = null }

        if (password.isEmpty()) {
            binding.tilPassword.error = "Password is required"; isValid = false
        } else if (password.length < 6) {
            binding.tilPassword.error = "Password must be at least 6 characters"; isValid = false
        } else { binding.tilPassword.error = null }

        if (confirmPassword.isEmpty()) {
            binding.tilConfirmPassword.error = "Confirm Password is required"; isValid = false
        } else if (password != confirmPassword) {
            binding.tilConfirmPassword.error = "Passwords do not match"; isValid = false
        } else { binding.tilConfirmPassword.error = null }

        return isValid
    }

    private fun performSignUp() {
        val fullName = binding.edtFullName.text.toString().trim()
        val email    = binding.edtEmail.text.toString().trim()
        val mobile   = binding.edtMobileNumber.text.toString().trim()
        val password = binding.edtPassword.text.toString()

        viewModel.signUp(email, password, fullName, mobile)
    }

    private fun handleUiState(state: SignUpUiState) {
        when (state) {
            is SignUpUiState.Idle -> {
                setLoadingState(false)
                isProcessing = false
            }
            is SignUpUiState.Loading -> {
                setLoadingState(true)
                isProcessing = true
            }
            is SignUpUiState.Success -> {
                // Keep loading state until navigation occurs
            }
            is SignUpUiState.Error -> {
                setLoadingState(false)
                isProcessing = false
            }
        }
    }

    private fun handleEvent(event: SignUpEvent) {
        when (event) {
            is SignUpEvent.ShowSuccessToastAndNavigate -> {
                showToast(event.message, ToastType.SUCCESS)
                val intent = Intent(this, LoginActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
                startActivity(intent)
                finish()
            }
            is SignUpEvent.ShowErrorToast -> {
                showToast(event.message, ToastType.ERROR)
            }
        }
    }

    private fun setLoadingState(isLoading: Boolean) {
        if (isLoading) {
            showLoading("Creating account...")
            binding.txtSignUpBtnText.visibility = View.GONE
            binding.signUpProgress.visibility   = View.VISIBLE
            binding.btnSignUp.isEnabled         = false
            binding.txtLoginLink.isEnabled      = false
            binding.btnUploadPhoto.isEnabled    = false
        } else {
            hideLoading()
            binding.txtSignUpBtnText.visibility = View.VISIBLE
            binding.signUpProgress.visibility   = View.GONE
            binding.btnSignUp.isEnabled         = true
            binding.txtLoginLink.isEnabled      = true
            binding.btnUploadPhoto.isEnabled    = true
        }
    }

    private fun handleBack() {
        finish()
        overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
    }
}
