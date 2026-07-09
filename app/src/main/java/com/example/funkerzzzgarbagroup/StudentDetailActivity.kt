package com.example.funkerzzzgarbagroup

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.example.funkerzzzgarbagroup.data.AppDatabase
import com.example.funkerzzzgarbagroup.databinding.ActivityStudentDetailBinding
import kotlinx.coroutines.launch

import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

class StudentDetailActivity : BaseActivity() {

    private lateinit var binding: ActivityStudentDetailBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStudentDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Adjust for Edge-to-Edge and System Window Insets
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            
            // Protect root container from status bar/cutout on top and side bars
            binding.root.setPadding(bars.left, bars.top, bars.right, 0)
            
            // Pad scrollview bottom by system navigation bar height to prevent overlap
            binding.studentDetailScrollView.setPadding(
                binding.studentDetailScrollView.paddingLeft,
                binding.studentDetailScrollView.paddingTop,
                binding.studentDetailScrollView.paddingRight,
                bars.bottom
            )
            
            insets
        }
        androidx.core.view.ViewCompat.requestApplyInsets(binding.root)

        // Configure Toolbar
        showScreenTitle("Student Details")
        configureToolbar(
            showDrawer = false,
            onMenuClick = { onBackPressedDispatcher.onBackPressed() }
        )

        val studentId = intent.getLongExtra("STUDENT_ID", -1L)
        val srNo = intent.getStringExtra("sr_number")
        if (studentId == -1L && srNo.isNullOrEmpty()) {
            showToast("Invalid Student Data", ToastType.ERROR)
            finish()
            return
        }

        loadStudentDetails(studentId, srNo)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun loadStudentDetails(studentId: Long, srNo: String?) {
        showLoading("Fetching data...")
        binding.cardStudentDetails.visibility = View.GONE

        val repository = (application as GarbaApplication).repository

        val studentFlow = if (studentId != -1L) {
            repository.getStudentByIdFlow(studentId)
        } else if (!srNo.isNullOrEmpty()) {
            repository.getStudentBySrNoFlow(srNo)
        } else {
            flowOf(null)
        }

        lifecycleScope.launch {
            try {
                studentFlow.distinctUntilChanged().flatMapLatest { student ->
                    if (student != null) {
                        if (student.batchId != null) {
                            repository.getBatchByIdFlow(student.batchId).map { batch ->
                                Pair(student, batch)
                            }
                        } else {
                            flowOf(Pair(student, null))
                        }
                    } else {
                        flowOf(null)
                    }
                }.collect { pair ->
                    hideLoading()
                    if (pair != null) {
                        val (student, batch) = pair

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
                            binding.imgStudentPhoto.imageTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#80FFFFFF"))
                        }

                        // Show details, hide progress
                        binding.cardStudentDetails.visibility = View.VISIBLE
                    } else {
                        showToast("Student Not Found", ToastType.ERROR)
                        finish()
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                hideLoading()
                showToast("Database error: ${e.localizedMessage}", ToastType.ERROR)
                finish()
            }
        }
    }
}
