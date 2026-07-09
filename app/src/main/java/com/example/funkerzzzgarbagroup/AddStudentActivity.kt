package com.example.funkerzzzgarbagroup

import android.app.DatePickerDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.example.funkerzzzgarbagroup.data.entity.Batch
import com.example.funkerzzzgarbagroup.data.entity.Student
import com.example.funkerzzzgarbagroup.databinding.ActivityAddStudentBinding
import com.example.funkerzzzgarbagroup.data.remote.SupabaseManager
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class AddStudentActivity : BaseActivity() {

    private lateinit var binding: ActivityAddStudentBinding
    private val calendar = Calendar.getInstance()
    private val dateFormatter = SimpleDateFormat("dd MMMM yyyy", Locale.getDefault())

    private var batchesList: List<Batch> = emptyList()
    private var selectedBatch: Batch? = null

    private var studentId = -1L
    private var editingStudent: Student? = null
    private var selectedPhotoPath: String? = null

    // ── Step 1: Pick image from gallery ──────────────────────────────────────
    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            // Save a temp copy first (needed to pass a file path to CropImageActivity)
            val tempPath = saveImageToInternalStorage(uri, prefix = "temp_")
            if (tempPath != null) {
                // ── Step 2: Launch the circular crop screen ────────────────────
                val cropIntent = CropImageActivity.newIntent(this, tempPath)
                cropImageLauncher.launch(cropIntent)
            } else {
                showToast("Failed to read photo", ToastType.ERROR)
            }
        }
    }

    // ── Step 3: Receive the cropped result ────────────────────────────────────
    private val cropImageLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == CropImageActivity.RESULT_CODE_CROPPED) {
            val croppedPath = result.data?.getStringExtra(CropImageActivity.EXTRA_CROPPED_PATH)
            if (croppedPath != null) {
                selectedPhotoPath = croppedPath
                showSelectedPhoto(croppedPath)
            } else {
                showToast("Crop failed. Please try again.", ToastType.ERROR)
            }
        }
        // If RESULT_CANCELED: user tapped Cancel in CropImageActivity → no change
    }

    private fun showSelectedPhoto(path: String) {
        setCircularImage(path, binding.imgStudentPhoto)
        binding.imgStudentPhoto.visibility = android.view.View.VISIBLE
        binding.imgPlaceholder.visibility = android.view.View.GONE
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAddStudentBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val repository = (application as GarbaApplication).repository
        studentId = intent.getLongExtra("STUDENT_ID", -1L)

        // 1. Configure toolbar — back arrow, no right button
        val screenTitle = if (studentId != -1L) "Edit Student" else "Add Student"
        showScreenTitle(screenTitle, showActionButton = false)
        configureToolbar(
            showDrawer  = false,
            onMenuClick = { handleBackPress() }
        )

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBackPress()
            }
        })

        // 2. Auto generate Sr. Number in real-time (only if creating a new student)
        val dateFormat = SimpleDateFormat("yyyyMMdd", Locale.getDefault())
        val currentDateStr = dateFormat.format(Date())

        if (studentId == -1L) {
            val randomSuffix = (1000..9999).random()
            binding.txtSrNumber.text = "SR-$currentDateStr-$randomSuffix"
        } else {
            // Edit mode: fetch student info
            lifecycleScope.launch {
                val student = (application as GarbaApplication).repository.getStudentById(studentId)

                if (student != null) {
                    editingStudent = student
                    binding.txtSrNumber.text = student.qrCodeData ?: "SR-${dateFormat.format(Date(student.createdAt))}-${(1000..9999).random()}"
                    binding.edtFullName.setText(student.studentName)
                    binding.edtMobileNumber.setText(student.mobileNumber)
                    binding.edtGender.setText(student.gender)
                    binding.edtDob.setText(student.dob)
                    binding.edtJoiningDate.setText(student.joinDate)
                    updateSelectedBatchUI()

                    // Load custom profile photo if exists
                    if (!student.profileImage.isNullOrEmpty()) {
                        if (student.profileImage.startsWith("http") || File(student.profileImage).exists()) {
                            selectedPhotoPath = student.profileImage
                            showSelectedPhoto(student.profileImage)
                        }
                    }
                }
            }
        }

        // Fetch batches to assign
        lifecycleScope.launch {
            repository.allBatches.collect { list ->
                batchesList = list
                updateSelectedBatchUI()
            }
        }

        // Prepopulate Joining Date with current date if adding
        if (studentId == -1L) {
            binding.edtJoiningDate.setText(dateFormatter.format(Date()))
        }

        // 3. Setup pickers and dialogs
        binding.edtDob.setOnSafeClickListener {
            hideKeyboard()
            showDatePickerDialog("Select Date of Birth", isDob = true) { selectedDate ->
                binding.edtDob.setText(dateFormatter.format(selectedDate.time))
            }
        }

        // Make input fields not editable directly so only calendar/dialog controls are used
        binding.edtDob.isFocusable = false
        binding.edtJoiningDate.isFocusable = false
        binding.edtGender.isFocusable = false
        binding.edtBatchTime.isFocusable = false

        binding.edtJoiningDate.setOnSafeClickListener {
            hideKeyboard()
            showDatePickerDialog("Select Joining Date", isDob = false) { selectedDate ->
                binding.edtJoiningDate.setText(dateFormatter.format(selectedDate.time))
            }
        }

        binding.edtGender.setOnSafeClickListener {
            hideKeyboard()
            showGenderSelectionDialog()
        }

        binding.edtBatchTime.setOnSafeClickListener {
            hideKeyboard()
            showBatchSelectionDialog()
        }

        // Photo Uploader Click — launches gallery → auto-opens circular crop screen
        binding.btnUploadPhoto.setOnSafeClickListener {
            pickImageLauncher.launch("image/*")
        }

        // 4. Button Actions
        binding.btnSaveStudent.setOnSafeClickListener {
            if (validateForm()) {
                saveStudent()
            }
        }

        binding.btnCancel.setOnSafeClickListener {
            finish()
        }
    }

    private fun updateSelectedBatchUI() {
        val student = editingStudent ?: return
        if (batchesList.isNotEmpty() && student.batchId != null) {
            selectedBatch = batchesList.find { it.batchId == student.batchId }
            if (selectedBatch != null) {
                binding.edtBatchTime.setText("${selectedBatch?.batchName} (${selectedBatch?.batchTime})")
            } else {
                binding.edtBatchTime.setText(student.batchTime)
            }
        }
    }

    private fun showDatePickerDialog(title: String, isDob: Boolean, onDateSelected: (Calendar) -> Unit) {
        val currentText = if (isDob) binding.edtDob.text.toString() else binding.edtJoiningDate.text.toString()
        val initialCal = if (currentText.isNotEmpty()) {
            try {
                Calendar.getInstance().apply {
                    time = dateFormatter.parse(currentText) ?: java.util.Date()
                }
            } catch (e: Exception) {
                null
            }
        } else {
            null
        }

        MaterialPickerHelper.showDatePicker(
            context = this,
            title = title,
            initialDate = initialCal,
            maxDateToday = isDob,
            onDateSelected = onDateSelected
        )
    }

    private fun showGenderSelectionDialog() {
        val genders = listOf("Male", "Female", "Other")
        showCustomSelectDialog(
            title = "Select Gender",
            items = genders
        ) { index ->
            binding.edtGender.setText(genders[index])
        }
    }

    private fun showBatchSelectionDialog() {
        if (batchesList.isEmpty()) {
            showToast("No batches available. Please create a batch first.", ToastType.WARNING)
            return
        }

        val batchNames = batchesList.map { "${it.batchName} (${it.batchTime})" }
        val checkedIndex = batchesList.indexOfFirst { it.batchId == selectedBatch?.batchId }

        showCustomSelectDialog(
            title = "Select Batch Time",
            items = batchNames,
            checkedIndex = checkedIndex,
            isSingleChoice = true,
            widthPercent = 0.82
        ) { index ->
            selectedBatch = batchesList[index]
            binding.edtBatchTime.setText("${selectedBatch?.batchName} (${selectedBatch?.batchTime})")
        }
    }

    private fun validateForm(): Boolean {
        var isValid = true

        val name = binding.edtFullName.text.toString().trim()
        val mobile = binding.edtMobileNumber.text.toString().trim()
        val batch = binding.edtBatchTime.text.toString().trim()

        if (selectedPhotoPath.isNullOrEmpty()) {
            showToast("Profile photo is required", ToastType.WARNING)
            isValid = false
        }

        if (name.isEmpty()) {
            binding.tilFullName.error = "Full Name is required"
            isValid = false
        } else {
            binding.tilFullName.error = null
        }

        if (mobile.isEmpty()) {
            binding.tilMobileNumber.error = "Mobile Number is required"
            isValid = false
        } else if (mobile.length < 10) {
            binding.tilMobileNumber.error = "Enter a valid 10-digit mobile number"
            isValid = false
        } else {
            binding.tilMobileNumber.error = null
        }

        if (batch.isEmpty()) {
            binding.tilBatchTime.error = "Batch assignment is required"
            isValid = false
        } else {
            binding.tilBatchTime.error = null
        }

        return isValid
    }

    private fun compressImage(filePath: String): ByteArray? {
        return try {
            val file = File(filePath)
            val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return null
            val outputStream = java.io.ByteArrayOutputStream()
            val maxDimension = 1024
            val scaledBitmap = if (bitmap.width > maxDimension || bitmap.height > maxDimension) {
                val ratio = bitmap.width.toFloat() / bitmap.height.toFloat()
                val width = if (ratio > 1) maxDimension else (maxDimension * ratio).toInt()
                val height = if (ratio > 1) (maxDimension / ratio).toInt() else maxDimension
                Bitmap.createScaledBitmap(bitmap, width, height, true)
            } else {
                bitmap
            }
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 80, outputStream)
            val bytes = outputStream.toByteArray()
            if (scaledBitmap != bitmap) {
                scaledBitmap.recycle()
            }
            bitmap.recycle()
            bytes
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private suspend fun uploadImageToSupabase(filePath: String, userId: String): String? {
        val bytes = compressImage(filePath) ?: return null
        val bucket = SupabaseManager.storage.from("student-images")
        val uniqueId = java.util.UUID.randomUUID().toString()
        val remotePath = "$userId/$uniqueId.jpg"
        try {
            bucket.upload(
                path = remotePath,
                data = bytes,
                options = {
                    upsert = true
                }
            )
        } catch (e: io.github.jan.supabase.exceptions.NotFoundRestException) {
            try {
                SupabaseManager.storage.createBucket(id = "student-images") {
                    public = true
                }
                bucket.upload(
                    path = remotePath,
                    data = bytes,
                    options = {
                        upsert = true
                    }
                )
            } catch (createErr: Exception) {
                throw Exception(
                    "Storage bucket 'student-images' was not found.\n\n" +
                    "To fix this, please:\n" +
                    "1. Open your Supabase Dashboard -> Storage.\n" +
                    "2. Click 'New Bucket' and name it 'student-images' (make it Public).\n" +
                    "3. Add RLS Policies to allow public/authenticated insert, select, and delete operations.",
                    e
                )
            }
        }
        return bucket.publicUrl(remotePath)
    }

    private suspend fun deleteImageFromSupabase(profileImageUrl: String, userId: String) {
        if (!profileImageUrl.contains("supabase")) return
        try {
            val marker = "student-images/"
            val index = profileImageUrl.indexOf(marker)
            if (index != -1) {
                val path = profileImageUrl.substring(index + marker.length)
                val bucket = SupabaseManager.storage.from("student-images")
                bucket.delete(path)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun saveStudent() {
        val name = binding.edtFullName.text.toString().trim()
        val mobile = binding.edtMobileNumber.text.toString().trim()
        val gender = binding.edtGender.text.toString().trim()
        val dob = binding.edtDob.text.toString().trim()
        val joinDate = binding.edtJoiningDate.text.toString().trim()

        val repository = (application as GarbaApplication).repository
        binding.btnSaveStudent.isEnabled = false
        showLoading("Saving student...")

        lifecycleScope.launch {
            try {
                var finalPhotoPath = selectedPhotoPath
                val userId = repository.getUserId()

                // If selectedPhotoPath is local (not starting with http) and we have internet, upload it immediately
                if (!selectedPhotoPath.isNullOrEmpty() && !selectedPhotoPath!!.startsWith("http")) {
                    if (repository.isNetworkAvailable()) {
                        showLoading("Uploading photo...")
                        try {
                            val localPath = selectedPhotoPath!!
                            val uploadedUrl = uploadImageToSupabase(localPath, userId)
                            if (uploadedUrl != null) {
                                // If we were editing, delete the old photo from Supabase Storage to prevent orphaned files
                                editingStudent?.profileImage?.let { oldPhoto ->
                                    if (oldPhoto != uploadedUrl) {
                                        deleteImageFromSupabase(oldPhoto, userId)
                                    }
                                }
                                // Pre-cache the uploaded image locally so that sharing it doesn't require a network call
                                try {
                                    val cacheFile = File(cacheDir, "img_cache_${uploadedUrl.hashCode()}.png")
                                    val srcFile = File(localPath)
                                    if (srcFile.exists()) {
                                        srcFile.copyTo(cacheFile, overwrite = true)
                                    }
                                } catch (e: Exception) {
                                    android.util.Log.e("ADD_STUDENT_DEBUG", "Failed to pre-cache uploaded photo: ${e.message}")
                                }
                                finalPhotoPath = uploadedUrl
                                selectedPhotoPath = uploadedUrl // Update selectedPhotoPath to Supabase URL
                            }
                        } catch (e: Exception) {
                            android.util.Log.e("ADD_STUDENT_DEBUG", "=== PHOTO UPLOAD FAILED ===")
                            android.util.Log.e("ADD_STUDENT_DEBUG", "Exception type : ${e::class.qualifiedName}")
                            android.util.Log.e("ADD_STUDENT_DEBUG", "Message        : ${e.message}")
                            android.util.Log.e("ADD_STUDENT_DEBUG", "Full Stacktrace:", e)
                            hideLoading()
                            binding.btnSaveStudent.isEnabled = true
                            showToast("Failed to upload student image: ${e.localizedMessage ?: e.message}", ToastType.ERROR)
                            return@launch
                        }
                    }
                }

                showLoading("Saving student...")
                val savedId: Long
                if (editingStudent != null) {
                    savedId = editingStudent!!.id
                    val updatedStudent = editingStudent!!.copy(
                        studentName = name,
                        mobileNumber = mobile,
                        batchId = selectedBatch?.batchId,
                        batchTime = selectedBatch?.batchTime ?: "",
                        gender = gender,
                        dob = dob,
                        joinDate = joinDate,
                        profileImage = finalPhotoPath,
                        updatedAt = System.currentTimeMillis()
                    )
                    repository.updateStudent(editingStudent, updatedStudent)
                } else {
                    val student = Student(
                        studentName = name,
                        mobileNumber = mobile,
                        batchId = selectedBatch?.batchId,
                        batchTime = selectedBatch?.batchTime ?: "",
                        gender = gender,
                        dob = dob,
                        joinDate = joinDate,
                        profileImage = finalPhotoPath,
                        qrCodeData = binding.txtSrNumber.text.toString(),
                        createdAt = System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis()
                    )
                    savedId = repository.insertStudent(student)
                    studentId = savedId
                    editingStudent = student.copy(id = savedId)
                }

                val isSynced = repository.isStudentSynced(savedId)
                hideLoading()
                if (isSynced) {
                    showSuccessDialog(savedId)
                } else {
                    showErrorDialog(savedId)
                }
            } catch (e: Exception) {
                hideLoading()
                binding.btnSaveStudent.isEnabled = true
                showToast("Error saving student: ${e.localizedMessage}", ToastType.ERROR)
            }
        }
    }

    private fun showSuccessDialog(savedId: Long) {
        val dialog = android.app.Dialog(this)
        val dialogBinding = com.example.funkerzzzgarbagroup.databinding.DialogStudentSuccessBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)
        dialog.setCancelable(false)
        dialog.setCanceledOnTouchOutside(false)

        lifecycleScope.launch {
            val student = (application as GarbaApplication).repository.getStudentById(savedId)
            if (student != null) {
                dialogBinding.txtSuccessName.text = student.studentName
                dialogBinding.txtSuccessId.text = student.qrCodeData ?: ""

                val qrContent = student.qrCodeData ?: ""
                if (qrContent.isNotEmpty()) {
                    val qrBitmap = QRGenerator.generateQR(qrContent, 300)
                    if (qrBitmap != null) {
                        dialogBinding.imgSuccessQrCode.setImageBitmap(qrBitmap)
                        dialogBinding.imgSuccessQrCode.visibility = android.view.View.VISIBLE
                    } else {
                        dialogBinding.imgSuccessQrCode.visibility = android.view.View.GONE
                    }
                } else {
                    dialogBinding.imgSuccessQrCode.visibility = android.view.View.GONE
                }

                dialogBinding.btnShare.setOnSafeClickListener {
                    lifecycleScope.launch {
                        val batch = selectedBatch
                            ?: student.batchId?.let {
                                (application as GarbaApplication).repository.getBatchById(it)
                            }
                        try {
                            StudentIdCardShareHelper.shareIdCard(
                                context   = this@AddStudentActivity,
                                student   = student,
                                batch     = batch,
                                showPhoto = true
                            )
                        } catch (e: Exception) {
                            showToast("Failed to share ID card: ${e.localizedMessage}", ToastType.ERROR)
                        }
                    }
                }

                dialogBinding.btnDone.setOnSafeClickListener {
                    dialog.dismiss()
                    finish()
                }
            } else {
                dialog.dismiss()
                finish()
            }
        }

        ResponsiveDialogHelper.configureDialog(dialog)
        dialog.show()
    }

    private fun showErrorDialog(savedId: Long) {
        val dialog = android.app.Dialog(this)
        val dialogBinding = com.example.funkerzzzgarbagroup.databinding.DialogDeleteConfirmBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)

        dialogBinding.dialogTitle.text = "Save Failed"
        dialogBinding.dialogMessage.text = "Could not save student details to the server. Please check your internet connection."
        dialogBinding.btnDelete.text = "Retry"
        dialogBinding.btnDelete.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FF2A6D")) // Pink active color
        
        dialogBinding.dialogIcon.setImageResource(R.drawable.ic_warning)
        dialogBinding.dialogIcon.imageTintList = ColorStateList.valueOf(Color.parseColor("#FFC107"))
        dialogBinding.dialogIconContainer.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#20FFC107"))

        dialogBinding.btnCancel.setOnSafeClickListener {
            dialog.dismiss()
            binding.btnSaveStudent.isEnabled = true
        }

        dialogBinding.btnDelete.setOnSafeClickListener {
            dialogBinding.btnDelete.isEnabled = false
            dialogBinding.btnCancel.isEnabled = false
            dialog.setCancelable(false)
            dialog.setCanceledOnTouchOutside(false)

            dialogBinding.dialogProgressBar.visibility = android.view.View.VISIBLE
            dialogBinding.buttonsContainer.visibility = android.view.View.INVISIBLE

            lifecycleScope.launch {
                try {
                    val repository = (application as GarbaApplication).repository
                    repository.triggerManualSync()
                    
                    val isSynced = repository.isStudentSynced(savedId)
                    if (isSynced) {
                        dialog.dismiss()
                        showSuccessDialog(savedId)
                    } else {
                        dialogBinding.btnDelete.isEnabled = true
                        dialogBinding.btnCancel.isEnabled = true
                        dialog.setCancelable(true)
                        dialog.setCanceledOnTouchOutside(true)
                        dialogBinding.dialogProgressBar.visibility = android.view.View.GONE
                        dialogBinding.buttonsContainer.visibility = android.view.View.VISIBLE
                        showToast("Sync failed. Please try again.", ToastType.ERROR)
                    }
                } catch (e: Exception) {
                    dialogBinding.btnDelete.isEnabled = true
                    dialogBinding.btnCancel.isEnabled = true
                    dialog.setCancelable(true)
                    dialog.setCanceledOnTouchOutside(true)
                    dialogBinding.dialogProgressBar.visibility = android.view.View.GONE
                    dialogBinding.buttonsContainer.visibility = android.view.View.VISIBLE
                    showToast("Error retrying: ${e.localizedMessage}", ToastType.ERROR)
                }
            }
        }

        ResponsiveDialogHelper.configureDialog(dialog)
        dialog.show()
    }



    /**
     * Copies [uri] content to a file in internal storage.
     * @param prefix file name prefix — use "temp_" for pre-crop copies.
     */
    private fun saveImageToInternalStorage(uri: Uri, prefix: String = "img_"): String? {
        return try {
            val inputStream = contentResolver.openInputStream(uri) ?: return null
            val folder = File(filesDir, "profile_photos")
            if (!folder.exists()) {
                folder.mkdirs()
            }
            val file = File(folder, "${prefix}${System.currentTimeMillis()}.jpg")
            val outputStream = FileOutputStream(file)
            inputStream.copyTo(outputStream)
            inputStream.close()
            outputStream.close()
            file.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun handleBackPress() {
        val hasData = binding.edtFullName.text.toString().isNotEmpty()
                || binding.edtMobileNumber.text.toString().isNotEmpty()
                || selectedPhotoPath != null
                || selectedBatch != null

        if (hasData && editingStudent == null) {
            showSimpleConfirmDialog(
                title = "Discard Changes?",
                message = "You have unsaved details. Are you sure you want to go back?",
                confirmButtonText = "Discard",
                confirmButtonColor = Color.parseColor("#FF2A6D"),
                iconResId = R.drawable.ic_warning,
                iconTint = Color.parseColor("#FFC107"),
                iconBgTint = Color.parseColor("#20FFC107")
            ) {
                finish()
            }
        } else {
            finish()
        }
    }
}
