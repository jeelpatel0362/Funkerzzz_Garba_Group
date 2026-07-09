package com.example.funkerzzzgarbagroup

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.funkerzzzgarbagroup.data.entity.Student
import com.example.funkerzzzgarbagroup.data.AppDatabase
import com.example.funkerzzzgarbagroup.databinding.ActivityQrScannerBinding
import com.journeyapps.barcodescanner.CaptureManager
import kotlinx.coroutines.launch
import com.example.funkerzzzgarbagroup.R

class QRScannerActivity : BaseActivity() {

    private lateinit var binding: ActivityQrScannerBinding
    private lateinit var capture: CaptureManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityQrScannerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Adjust for Edge-to-Edge and System Window Insets
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            
            // Set padding on root view to protect from status bar/cutout on top, and left/right system bars
            binding.root.setPadding(bars.left, bars.top, bars.right, 0)
            
            // Push bottom action buttons above the navigation bar
            val sdp12Id = resources.getIdentifier("_12sdp", "dimen", packageName)
            val originalBottomPadding = if (sdp12Id != 0) resources.getDimensionPixelSize(sdp12Id) else 0
            binding.layoutActionButtons.setPadding(
                binding.layoutActionButtons.paddingLeft,
                binding.layoutActionButtons.paddingTop,
                binding.layoutActionButtons.paddingRight,
                originalBottomPadding + bars.bottom
            )
            
            // Push the status/instruction text in barcodeScannerView above the navigation bar
            val statusViewId = resources.getIdentifier("zxing_status_view", "id", packageName)
            val statusView = if (statusViewId != 0) binding.barcodeScannerView.findViewById<android.view.View>(statusViewId) else null
            if (statusView != null) {
                val lp = statusView.layoutParams
                if (lp is android.view.ViewGroup.MarginLayoutParams) {
                    val baseMargin = (24 * resources.displayMetrics.density).toInt()
                    lp.bottomMargin = baseMargin + bars.bottom
                    statusView.layoutParams = lp
                }
            }
            
            insets
        }
        androidx.core.view.ViewCompat.requestApplyInsets(binding.root)

        // Setup custom back navigation in toolbar
        showScreenTitle("Scan Student QR")
        configureToolbar(
            showDrawer = false,
            onMenuClick = { onBackPressedDispatcher.onBackPressed() }
        )

        // Initialize capture manager
        capture = CaptureManager(this, binding.barcodeScannerView)
        capture.initializeFromIntent(intent, savedInstanceState)
        capture.setShowMissingCameraPermissionDialog(false)

        // Setup button listeners
        binding.btnContinueScan.setOnSafeClickListener {
            binding.detailsOverlayContainer.visibility = View.GONE
            clearDetails()
            startScanning()
        }

        binding.btnDoneScan.setOnSafeClickListener {
            finish()
        }

        // Request camera permission dynamically
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CAMERA),
                CAMERA_PERMISSION_REQUEST_CODE
            )
        } else {
            startScanning()
        }
    }

    private fun startScanning() {
        capture.decode()
        binding.barcodeScannerView.decodeSingle { result ->
            val scannedSrNo = result.text?.trim()
            if (scannedSrNo.isNullOrEmpty()) {
                showToast("Invalid QR Code", ToastType.ERROR)
                startScanning()
            } else {
                searchStudentAndDisplay(scannedSrNo)
            }
        }
    }

    private fun searchStudentAndDisplay(srNo: String) {
        val repository = (application as GarbaApplication).repository
        showLoading("Fetching data...")
        lifecycleScope.launch {
            try {
                val student = repository.getStudentBySrNo(srNo)
                hideLoading()
                if (student != null) {
                    displayStudentDetails(student)
                } else {
                    showToast("Student Not Found", ToastType.ERROR)
                    startScanning()
                }
            } catch (e: Exception) {
                hideLoading()
                showToast("Database error: ${e.localizedMessage}", ToastType.ERROR)
                startScanning()
            }
        }
    }

    private fun displayStudentDetails(student: Student) {
        val repository = (application as GarbaApplication).repository
        lifecycleScope.launch {
            try {
                val batch = student.batchId?.let { repository.getBatchById(it) }

                // Bind views
                binding.txtFullName.text = student.studentName
                binding.txtSrNumber.text = student.qrCodeData ?: "N/A"
                binding.txtMobileNumber.text = student.mobileNumber
                binding.txtBatchName.text = batch?.batchName ?: "No Batch Assigned"
                binding.txtBatchTime.text = student.batchTime.ifEmpty { batch?.batchTime ?: "N/A" }
                binding.txtGender.text = student.gender.ifEmpty { "N/A" }
                binding.txtDob.text = student.dob.ifEmpty { "N/A" }
                binding.txtJoiningDate.text = student.joinDate.ifEmpty { "N/A" }

                // Show custom profile photo or default placeholder
                if (!student.profileImage.isNullOrEmpty() && (student.profileImage.startsWith("http") || java.io.File(student.profileImage).exists())) {
                    setCircularImage(student.profileImage, binding.imgStudentPhoto)
                    binding.imgStudentPhoto.imageTintList = null
                } else {
                    binding.imgStudentPhoto.setImageResource(R.drawable.ic_profile)
                    binding.imgStudentPhoto.imageTintList = ColorStateList.valueOf(Color.parseColor("#80FFFFFF"))
                }

                // Show details overlay, reset scroll position
                binding.detailsOverlayContainer.visibility = View.VISIBLE
                binding.detailsScrollView.scrollTo(0, 0)
            } catch (e: Exception) {
                showToast("Error rendering details: ${e.localizedMessage}", ToastType.ERROR)
                startScanning()
            }
        }
    }

    private fun clearDetails() {
        binding.txtFullName.text = ""
        binding.txtSrNumber.text = ""
        binding.txtMobileNumber.text = ""
        binding.txtBatchName.text = ""
        binding.txtBatchTime.text = ""
        binding.txtGender.text = ""
        binding.txtDob.text = ""
        binding.txtJoiningDate.text = ""
        binding.imgStudentPhoto.setImageResource(R.drawable.ic_profile)
        binding.imgStudentPhoto.imageTintList = ColorStateList.valueOf(Color.parseColor("#80FFFFFF"))
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        if (requestCode == CAMERA_PERMISSION_REQUEST_CODE) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startScanning()
            } else {
                showToast("Camera permission is required to scan QR code", ToastType.WARNING)
                finish()
            }
        } else {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        }
    }

    override fun onResume() {
        super.onResume()
        capture.onResume()
    }

    override fun onPause() {
        super.onPause()
        capture.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        capture.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        capture.onSaveInstanceState(outState)
    }

    companion object {
        private const val CAMERA_PERMISSION_REQUEST_CODE = 1001
    }
}
