package com.example.funkerzzzgarbagroup

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.LayoutInflater
import android.view.View
import androidx.core.content.FileProvider
import com.example.funkerzzzgarbagroup.data.entity.Batch
import com.example.funkerzzzgarbagroup.data.entity.Student
import com.example.funkerzzzgarbagroup.databinding.ActivityStudentIdCardBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object StudentIdCardShareHelper {

    /**
     * Inflates the ID card layout off-screen, populates it with [student] and [batch],
     * renders it to a Bitmap, wraps it in a PDF, and fires the system share sheet.
     *
     * Must be called from a coroutine (uses IO dispatcher internally).
     */
    /**
     * @param showPhoto  When true (default) the student profile photo is rendered
     *                   in the card bitmap — as seen on the View ID screen.
     *                   Pass false to omit the photo (used from the Add Student
     *                   success dialog so the shared PDF stays photo-free).
     */
    suspend fun shareIdCard(context: Context, student: Student, batch: Batch?, showPhoto: Boolean = true) {
        val cardBitmap = withContext(Dispatchers.Main) {
            buildCardBitmap(context, student, batch, showPhoto)
        }

        val pdfFile = withContext(Dispatchers.IO) {
            buildPdf(context, cardBitmap, student)
        }

        // Fire share sheet on Main
        withContext(Dispatchers.Main) {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                pdfFile
            )
            val shareIntent = Intent().apply {
                action = Intent.ACTION_SEND
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                setDataAndType(contentUri, "application/pdf")
                putExtra(Intent.EXTRA_STREAM, contentUri)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share Student ID Card PDF"))
        }
    }

    // ── Private helpers ──────────────────────────────────────────────────────────

    private fun buildCardBitmap(context: Context, student: Student, batch: Batch?, showPhoto: Boolean): Bitmap {
        // Inflate the same card layout used in StudentIdCardActivity
        val inflater = LayoutInflater.from(context)
        val binding = ActivityStudentIdCardBinding.inflate(inflater)
        val cardView = binding.cardIdCard

        // ── Populate fields ──────────────────────────────────────────────────────
        binding.txtStudentName.text = student.studentName

        val srNumber = student.qrCodeData ?: run {
            val dateFormat = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.getDefault())
            val dateStr = dateFormat.format(java.util.Date(student.createdAt))
            "SR-$dateStr-${(1000..9999).random()}"
        }
        binding.txtSrNo.text = srNumber
        binding.txtDob.text = student.dob.ifEmpty { "N/A" }
        binding.txtMobile.text = student.mobileNumber
        binding.txtBatchName.text = batch?.batchName ?: "No Batch Assigned"
        binding.txtBatchTime.text = student.batchTime.ifEmpty { batch?.batchTime ?: "N/A" }

        // Profile photo — only load and display when explicitly requested.
        // When showPhoto = false (Add Student success dialog → Share ID), the photo
        // container is hidden so the card layout collapses cleanly with no blank gap.
        if (showPhoto) {
            val profileBitmap: Bitmap? = loadBitmapFromPath(context, student.profileImage)
            if (profileBitmap != null) {
                val circularBitmap = getCircularBitmap(profileBitmap)
                binding.imgStudentPhoto.setImageBitmap(circularBitmap)
                profileBitmap.recycle()
            } else {
                binding.imgStudentPhoto.setImageResource(R.drawable.ic_profile)
            }
        } else {
            binding.cardStudentPhoto.visibility = View.GONE
        }

        // QR code
        val qrBitmap = QRGenerator.generateQR(srNumber, 300)
        if (qrBitmap != null) {
            binding.imgQrCode.setImageBitmap(qrBitmap)
        }

        // ── Measure + layout off-screen at a fixed width (1080px) ────────────────
        val widthPx = 1080
        val widthSpec  = View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)

        cardView.measure(widthSpec, heightSpec)
        val measuredHeight = cardView.measuredHeight.coerceAtLeast(1)
        cardView.layout(0, 0, widthPx, measuredHeight)

        // ── Draw to Bitmap ───────────────────────────────────────────────────────
        val bitmap = Bitmap.createBitmap(widthPx, measuredHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        cardView.draw(canvas)
        return bitmap
    }

    private fun buildPdf(context: Context, cardBitmap: Bitmap, student: Student): File {
        val cardWidth  = cardBitmap.width.toFloat()
        val cardHeight = cardBitmap.height.toFloat()

        val paddingX = 80f
        val paddingY = 120f
        val pageWidth  = (cardWidth + paddingX).toInt()
        val pageHeight = (cardHeight + paddingY).toInt()

        val pdfDocument = android.graphics.pdf.PdfDocument()
        val pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val pdfCanvas = page.canvas

        // Dark background
        val bgPaint = Paint().apply {
            color = Color.parseColor("#090615")
            style = Paint.Style.FILL
        }
        pdfCanvas.drawRect(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat(), bgPaint)

        // Draw card bitmap centered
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
        pdfCanvas.drawBitmap(cardBitmap, null, destRect, paint)
        pdfDocument.finishPage(page)

        // Save to cache
        val cachePath = File(context.cacheDir, "images")
        cachePath.mkdirs()

        val srNo = student.qrCodeData ?: "ID"
        val last4 = if (srNo.length >= 4) srNo.takeLast(4) else srNo
        val cleanName = student.studentName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val fileName = "$cleanName - $last4.pdf"
        val pdfFile = File(cachePath, fileName)

        val stream = FileOutputStream(pdfFile)
        pdfDocument.writeTo(stream)
        stream.close()
        pdfDocument.close()
        cardBitmap.recycle()

        return pdfFile
    }

    /**
     * Attempts to load a bitmap from a local file path or a remote HTTP URL.
     * Returns null if the path is null/empty or loading fails.
     */
    private fun loadBitmapFromPath(context: Context, path: String?): Bitmap? {
        if (path.isNullOrEmpty()) return null
        return try {
            if (path.startsWith("http://") || path.startsWith("https://")) {
                // Try local cache first
                val cacheFile = File(context.cacheDir, "img_cache_${path.hashCode()}.png")
                if (cacheFile.exists()) {
                    BitmapFactory.decodeFile(cacheFile.absolutePath)
                } else {
                    val connection = URL(path).openConnection() as HttpURLConnection
                    connection.doInput = true
                    connection.connect()
                    val bitmap = BitmapFactory.decodeStream(connection.inputStream)
                    if (bitmap != null) {
                        FileOutputStream(cacheFile).use { out ->
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                        }
                    }
                    bitmap
                }
            } else {
                if (File(path).exists()) BitmapFactory.decodeFile(path) else null
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun getCircularBitmap(bitmap: Bitmap): Bitmap {
        val size = minOf(bitmap.width, bitmap.height)
        val xOffset = (bitmap.width - size) / 2
        val yOffset = (bitmap.height - size) / 2
        val squareBitmap = Bitmap.createBitmap(bitmap, xOffset, yOffset, size, size)

        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        val paint = Paint().apply { isAntiAlias = true }
        val rect = android.graphics.Rect(0, 0, size, size)
        val rectF = RectF(rect)

        canvas.drawARGB(0, 0, 0, 0)
        canvas.drawOval(rectF, paint)

        paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(squareBitmap, rect, rect, paint)

        if (squareBitmap != bitmap) {
            squareBitmap.recycle()
        }
        return output
    }
}
