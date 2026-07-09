package com.example.funkerzzzgarbagroup

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.funkerzzzgarbagroup.data.AppDatabase
import com.example.funkerzzzgarbagroup.databinding.ActivityStudentIdCardBinding
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

class StudentIdCardActivity : BaseActivity() {

    private lateinit var binding: ActivityStudentIdCardBinding
    private var studentName: String = "Student"
    private var studentSrNo: String = "ID"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStudentIdCardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Configure Toolbar
        showScreenTitle("Student ID Card")
        configureToolbar(
            showDrawer         = false,
            onMenuClick        = { onBackPressedDispatcher.onBackPressed() },
            showRightAction    = true,
            rightActionText    = "Share",
            rightActionIcon    = R.drawable.ic_share,
            onRightActionClick = { shareIdCard() }
        )

        val studentId = intent.getLongExtra("STUDENT_ID", -1L)
        if (studentId == -1L) {
            showToast("Error: Student ID not found", ToastType.ERROR)
            finish()
            return
        }

        loadStudentIdCard(studentId)

        // Share button below the card
        binding.btnShareIdCard.setOnSafeClickListener { shareIdCard() }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun loadStudentIdCard(studentId: Long) {
        val repository = (application as GarbaApplication).repository

        lifecycleScope.launch {
            try {
                repository.getStudentByIdFlow(studentId).distinctUntilChanged().flatMapLatest { student ->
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
                    if (pair != null) {
                        val (student, batch) = pair

                        // Bind views
                        binding.txtStudentName.text = student.studentName
                        studentName = student.studentName
                        val srNumber = student.qrCodeData ?: run {
                            val dateFormat = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.getDefault())
                            val dateStr = dateFormat.format(java.util.Date(student.createdAt))
                            "SR-$dateStr-${(1000..9999).random()}"
                        }
                        studentSrNo = srNumber
                        binding.txtSrNo.text = srNumber
                        binding.txtDob.text = student.dob.ifEmpty { "N/A" }
                        binding.txtMobile.text = student.mobileNumber
                        binding.txtBatchName.text = batch?.batchName ?: "No Batch Assigned"
                        binding.txtBatchTime.text = student.batchTime.ifEmpty { batch?.batchTime ?: "N/A" }

                        // Set custom profile photo or fall back to default
                        if (!student.profileImage.isNullOrEmpty() && (student.profileImage.startsWith("http") || java.io.File(student.profileImage).exists())) {
                            setCircularImage(student.profileImage, binding.imgStudentPhoto)
                        } else {
                            binding.imgStudentPhoto.setImageResource(R.drawable.ic_profile)
                        }

                        // Generate and bind the QR Code (offline)
                        val qrBitmap = QRGenerator.generateQR(srNumber, 300)
                        if (qrBitmap != null) {
                            binding.imgQrCode.setImageBitmap(qrBitmap)
                        } else {
                            showToast("Failed to generate QR Code", ToastType.ERROR)
                        }
                    } else {
                        showToast("Student Not Found", ToastType.ERROR)
                        finish()
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast("Error loading ID Card: ${e.localizedMessage}", ToastType.ERROR)
                finish()
            }
        }
    }

    private fun shareIdCard() {
        val cardView = binding.cardIdCard
        if (cardView.width == 0 || cardView.height == 0) {
            showToast("ID Card is loading, please try again", ToastType.WARNING)
            return
        }

        try {
            val cardWidth = cardView.width.toFloat()
            val cardHeight = cardView.height.toFloat()

            // Horizontal padding = 80px (40px left/right), Vertical padding = 120px (60px top/bottom)
            val paddingX = 80f
            val paddingY = 120f

            val pageWidth = (cardWidth + paddingX).toInt()
            val pageHeight = (cardHeight + paddingY).toInt()

            val pdfDocument = android.graphics.pdf.PdfDocument()
            val pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
            val page = pdfDocument.startPage(pageInfo)
            val pdfCanvas = page.canvas

            // Fill page background color (Premium dark theme matching the app: #090615)
            val bgPaint = Paint().apply {
                color = Color.parseColor("#090615")
                style = Paint.Style.FILL
            }
            pdfCanvas.drawRect(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat(), bgPaint)

            // Capture the ID Card layout at high resolution (2.5x scale)
            val scale = 2.5f
            val bitmapW = (cardWidth * scale).toInt()
            val bitmapH = (cardHeight * scale).toInt()
            val highResBitmap = Bitmap.createBitmap(bitmapW, bitmapH, Bitmap.Config.ARGB_8888)
            val captureCanvas = Canvas(highResBitmap)
            captureCanvas.scale(scale, scale)
            cardView.draw(captureCanvas)

            // Draw the high-res card bitmap centered on the PDF page
            val destRect = RectF(
                paddingX / 2f,
                paddingY / 2f,
                paddingX / 2f + cardWidth,
                paddingY / 2f + cardHeight
            )
            val paint = Paint().apply {
                isFilterBitmap = true
                isAntiAlias = true
            }
            pdfCanvas.drawBitmap(highResBitmap, null, destRect, paint)

            pdfDocument.finishPage(page)

            // Save PDF to cache directory (reusing configured "images" directory for FileProvider)
            val cachePath = File(cacheDir, "images")
            cachePath.mkdirs()
            val last4 = if (studentSrNo.length >= 4) studentSrNo.takeLast(4) else studentSrNo
            val cleanName = studentName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            val fileName = "$cleanName - $last4.pdf"
            val pdfFile = File(cachePath, fileName)
            val stream = FileOutputStream(pdfFile)
            pdfDocument.writeTo(stream)
            stream.close()
            pdfDocument.close()

            // Share PDF
            val contentUri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", pdfFile)
            if (contentUri != null) {
                val shareIntent = Intent().apply {
                    action = Intent.ACTION_SEND
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    setDataAndType(contentUri, "application/pdf")
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                }
                startActivity(Intent.createChooser(shareIntent, "Share Student ID Card PDF"))
            }
        } catch (e: Exception) {
            showToast("Failed to generate PDF: ${e.localizedMessage}", ToastType.ERROR)
        }
    }
}
