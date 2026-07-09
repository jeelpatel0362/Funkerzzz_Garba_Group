package com.example.funkerzzzgarbagroup

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.funkerzzzgarbagroup.data.entity.Batch
import com.example.funkerzzzgarbagroup.data.entity.Student
import com.example.funkerzzzgarbagroup.databinding.ActivityStudentIdCardBinding
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.poi.ss.usermodel.*
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.apache.poi.xssf.usermodel.XSSFCellStyle
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ExportManager {

    private fun formatExportDate(dateStr: String?): String {
        if (dateStr.isNullOrEmpty()) return ""
        return try {
            val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateStr)
            if (parsed != null) {
                SimpleDateFormat("dd-MM-yyyy", Locale.US).format(parsed)
            } else {
                dateStr
            }
        } catch (e: Exception) {
            try {
                val parsed = SimpleDateFormat("dd-MM-yyyy", Locale.US).parse(dateStr)
                if (parsed != null) {
                    SimpleDateFormat("dd-MM-yyyy", Locale.US).format(parsed)
                } else {
                    dateStr
                }
            } catch (e2: Exception) {
                dateStr
            }
        }
    }

    private fun getLogoBytes(context: Context): ByteArray? {
        return try {
            val drawable = context.resources.getDrawable(R.drawable.app_logo, null)
            val bitmap = if (drawable is android.graphics.drawable.BitmapDrawable) {
                drawable.bitmap
            } else {
                val b = Bitmap.createBitmap(
                    drawable.intrinsicWidth.coerceAtLeast(1),
                    drawable.intrinsicHeight.coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888
                )
                val canvas = Canvas(b)
                drawable.setBounds(0, 0, canvas.width, canvas.height)
                drawable.draw(canvas)
                b
            }
            val outStream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, outStream)
            outStream.toByteArray()
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun loadImageBytes(context: Context, path: String?): ByteArray? = withContext(Dispatchers.IO) {
        if (path.isNullOrEmpty()) return@withContext null
        try {
            if (path.startsWith("http://") || path.startsWith("https://")) {
                val cacheFileName = "img_cache_" + path.hashCode().toString() + ".png"
                val cacheFile = java.io.File(context.cacheDir, cacheFileName)
                if (cacheFile.exists()) {
                    return@withContext cacheFile.readBytes()
                }
                val url = java.net.URL(path)
                val connection = url.openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.doInput = true
                connection.connect()
                val bytes = connection.inputStream.use { it.readBytes() }
                if (bytes.isNotEmpty()) {
                    try {
                        cacheFile.writeBytes(bytes)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                bytes
            } else {
                val file = java.io.File(path)
                if (file.exists()) {
                    file.readBytes()
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun getCircularBitmap(srcBitmap: Bitmap): Bitmap {
        val squareBitmap = if (srcBitmap.width >= srcBitmap.height) {
            Bitmap.createBitmap(srcBitmap, srcBitmap.width / 2 - srcBitmap.height / 2, 0, srcBitmap.height, srcBitmap.height)
        } else {
            Bitmap.createBitmap(srcBitmap, 0, srcBitmap.height / 2 - srcBitmap.width / 2, srcBitmap.width, srcBitmap.width)
        }
        val output = Bitmap.createBitmap(squareBitmap.width, squareBitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint().apply {
            isAntiAlias = true
        }
        val rect = Rect(0, 0, squareBitmap.width, squareBitmap.height)
        val rectF = RectF(rect)
        canvas.drawARGB(0, 0, 0, 0)
        canvas.drawRoundRect(rectF, squareBitmap.width / 2f, squareBitmap.height / 2f, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(squareBitmap, rect, rect, paint)
        squareBitmap.recycle()
        return output
    }

    private fun drawPlaceholderAvatar(name: String): Bitmap {
        val bitmap = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        
        // Background color
        val paint = Paint().apply {
            color = Color.parseColor("#FF2A6D") // Pink
            isAntiAlias = true
        }
        canvas.drawCircle(60f, 60f, 60f, paint)
        
        // Text (Initial)
        val initial = if (name.isNotEmpty()) name.take(1).uppercase() else "?"
        val textPaint = Paint().apply {
            color = Color.WHITE
            textSize = 60f
            typeface = android.graphics.Typeface.create("sans-serif-bold", android.graphics.Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        val yPos = 60f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(initial, 60f, yPos, textPaint)
        
        return bitmap
    }

    private suspend fun getStudentAvatarBytes(context: Context, student: Student): ByteArray {
        val rawBytes = loadImageBytes(context, student.profileImage)
        val bitmap = if (rawBytes != null) {
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
            if (decoded != null) {
                val circular = getCircularBitmap(decoded)
                decoded.recycle()
                circular
            } else {
                drawPlaceholderAvatar(student.studentName)
            }
        } else {
            drawPlaceholderAvatar(student.studentName)
        }
        
        val whiteBg = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(whiteBg)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(bitmap, 0f, 0f, null)
        bitmap.recycle()
        
        val out = ByteArrayOutputStream()
        whiteBg.compress(Bitmap.CompressFormat.JPEG, 80, out)
        whiteBg.recycle()
        return out.toByteArray()
    }

    private fun sanitizePdfText(text: String?): String {
        if (text == null) return ""
        return text.map { char ->
            if (char.code in 32..126) char else ' '
        }.joinToString("")
    }

    private fun getTextWidth(text: String, font: com.tom_roush.pdfbox.pdmodel.font.PDFont, fontSize: Float): Float {
        return try {
            font.getStringWidth(sanitizePdfText(text)) / 1000f * fontSize
        } catch (e: Exception) {
            text.length * fontSize * 0.5f
        }
    }

    private fun drawText(
        contentStream: PDPageContentStream,
        text: String,
        x: Float,
        y: Float,
        font: com.tom_roush.pdfbox.pdmodel.font.PDFont,
        fontSize: Float,
        r: Float, g: Float, b: Float
    ) {
        contentStream.beginText()
        contentStream.setFont(font, fontSize)
        contentStream.setNonStrokingColor(r, g, b)
        contentStream.newLineAtOffset(x, y)
        contentStream.showText(sanitizePdfText(text))
        contentStream.endText()
    }

    private fun drawCellText(
        contentStream: PDPageContentStream,
        text: String,
        colX: Float,
        colWidth: Float,
        rowY: Float,
        rowHeight: Float,
        font: com.tom_roush.pdfbox.pdmodel.font.PDFont,
        fontSize: Float,
        alignCenter: Boolean = false,
        textColor: Float = 0.1f
    ) {
        val textWidth = getTextWidth(text, font, fontSize)
        val x = when {
            alignCenter -> colX + (colWidth - textWidth) / 2f
            else -> colX + 5f
        }
        var drawText = text
        if (textWidth > colWidth - 10f) {
            while (drawText.isNotEmpty() && getTextWidth(drawText + "...", font, fontSize) > colWidth - 10f) {
                drawText = drawText.dropLast(1)
            }
            drawText += "..."
        }
        contentStream.beginText()
        contentStream.setFont(font, fontSize)
        contentStream.setNonStrokingColor(textColor, textColor, textColor)
        contentStream.newLineAtOffset(x, rowY + (rowHeight - fontSize) / 2f + 1f)
        contentStream.showText(sanitizePdfText(drawText))
        contentStream.endText()
    }

    suspend fun generateExcel(context: Context, students: List<Student>, batches: List<Batch>): ByteArray = withContext(Dispatchers.IO) {
        val workbook = XSSFWorkbook()
        val sheet = workbook.createSheet("Students")
        
        sheet.createFreezePane(0, 1)
        
        val headerStyle = (workbook.createCellStyle() as XSSFCellStyle).apply {
            val headerFont = workbook.createFont().apply {
                bold = true
                color = IndexedColors.WHITE.getIndex()
                fontHeightInPoints = 11.toShort()
            }
            setFont(headerFont)
            val myColor = org.apache.poi.xssf.usermodel.XSSFColor(byteArrayOf(45, 42, 69), null)
            setFillForegroundColor(myColor)
            fillPattern = FillPatternType.SOLID_FOREGROUND
            alignment = HorizontalAlignment.CENTER
            verticalAlignment = VerticalAlignment.CENTER
        }
        
        val borderStyle = workbook.createCellStyle().apply {
            borderBottom = BorderStyle.THIN
            borderTop = BorderStyle.THIN
            borderLeft = BorderStyle.THIN
            borderRight = BorderStyle.THIN
            verticalAlignment = VerticalAlignment.CENTER
        }
        
        val centerStyle = workbook.createCellStyle().apply {
            cloneStyleFrom(borderStyle)
            alignment = HorizontalAlignment.CENTER
        }
        
        val leftStyle = workbook.createCellStyle().apply {
            cloneStyleFrom(borderStyle)
            alignment = HorizontalAlignment.LEFT
        }
        
        val headers = listOf("SR No", "Name", "Birthdate", "Gender", "Mobile No", "Batch Name", "Batch Time", "Joining Date")
        val headerRow = sheet.createRow(0)
        headerRow.heightInPoints = 25f
        
        headers.forEachIndexed { i, h ->
            val cell = headerRow.createCell(i)
            cell.setCellValue(h)
            cell.cellStyle = headerStyle
        }
        
        val sortedStudents = students.sortedWith(compareBy<Student> {
            when (it.gender.lowercase()) {
                "female" -> 0
                "male" -> 1
                else -> 2
            }
        }.thenBy { it.studentName })
        
        sortedStudents.forEachIndexed { index, student ->
            val rowNum = index + 1
            val row = sheet.createRow(rowNum)
            row.heightInPoints = 20f
            
            val batch = batches.find { it.batchId == student.batchId }
            
            row.createCell(0).apply {
                setCellValue(student.qrCodeData ?: "")
                cellStyle = centerStyle
            }
            
            row.createCell(1).apply {
                setCellValue(student.studentName)
                cellStyle = leftStyle
            }
            
            row.createCell(2).apply {
                setCellValue(formatExportDate(student.dob))
                cellStyle = centerStyle
            }
            
            row.createCell(3).apply {
                setCellValue(student.gender)
                cellStyle = centerStyle
            }
            
            row.createCell(4).apply {
                setCellValue(student.mobileNumber)
                cellStyle = leftStyle
            }
            
            row.createCell(5).apply {
                setCellValue(batch?.batchName ?: "No Batch")
                cellStyle = leftStyle
            }
            
            row.createCell(6).apply {
                setCellValue(student.batchTime.ifEmpty { batch?.batchTime ?: "" })
                cellStyle = centerStyle
            }
            
            row.createCell(7).apply {
                setCellValue(formatExportDate(student.joinDate))
                cellStyle = centerStyle
            }
        }
        
        val maxColumnLengths = IntArray(headers.size)
        headers.forEachIndexed { i, h ->
            maxColumnLengths[i] = h.length
        }
        for (rowNum in 1..sortedStudents.size) {
            val row = sheet.getRow(rowNum) ?: continue
            for (colIndex in headers.indices) {
                val cell = row.getCell(colIndex) ?: continue
                val value = when (cell.cellType) {
                    CellType.STRING -> cell.stringCellValue ?: ""
                    CellType.NUMERIC -> cell.numericCellValue.toString()
                    CellType.BOOLEAN -> cell.booleanCellValue.toString()
                    else -> ""
                }
                if (value.length > maxColumnLengths[colIndex]) {
                    maxColumnLengths[colIndex] = value.length
                }
            }
        }
        maxColumnLengths.forEachIndexed { i, maxLen ->
            val width = (maxLen + 4) * 256
            sheet.setColumnWidth(i, width.coerceAtMost(30 * 256).coerceAtLeast(10 * 256))
        }
        
        val out = ByteArrayOutputStream()
        workbook.write(out)
        workbook.close()
        out.toByteArray()
    }

    suspend fun generatePdfReport(context: Context, students: List<Student>, batches: List<Batch>): ByteArray = withContext(Dispatchers.IO) {
        val document = PDDocument()
        val sortedStudents = students.sortedWith(compareBy<Student> {
            when (it.gender.lowercase()) {
                "female" -> 0
                "male" -> 1
                else -> 2
            }
        }.thenBy { it.studentName })

        val font = PDType1Font.HELVETICA
        val fontBold = PDType1Font.HELVETICA_BOLD
        
        val pageRect = PDRectangle(PDRectangle.A4.height, PDRectangle.A4.width)
        val pageWidth = pageRect.width
        val pageHeight = pageRect.height
        
        var page = PDPage(pageRect)
        document.addPage(page)
        var contentStream = PDPageContentStream(document, page)
        
        val rowHeight = 25f
        var y = pageHeight - 50f
        
        val logoBytes = getLogoBytes(context)
        val pdLogo = try {
            if (logoBytes != null) PDImageXObject.createFromByteArray(document, logoBytes, "app_logo") else null
        } catch (e: Exception) {
            null
        }
        
        val headers = listOf("SR No", "Name", "Birthdate", "Gender", "Mobile No", "Batch Name", "Batch Time", "Joining Date")
        val colWidths = floatArrayOf(60f, 140f, 80f, 60f, 90f, 120f, 90f, 80f)
        val colAligns = booleanArrayOf(true, false, true, true, false, false, true, true)
        val startX = 61f
        val tableWidth = 720f
        
        fun drawTableHeader(stream: PDPageContentStream, currentY: Float) {
            stream.setNonStrokingColor(0.176f, 0.165f, 0.27f)
            stream.addRect(startX, currentY - rowHeight, tableWidth, rowHeight)
            stream.fill()
            
            var cellX = startX
            headers.forEachIndexed { i, h ->
                drawCellText(stream, h, cellX, colWidths[i], currentY - rowHeight, rowHeight, fontBold, 9f, alignCenter = colAligns[i], textColor = 1f)
                cellX += colWidths[i]
            }
        }
        
        val totalCount = sortedStudents.size
        val femaleCount = sortedStudents.count { it.gender.lowercase() == "female" }
        val maleCount = sortedStudents.count { it.gender.lowercase() == "male" }
        
        if (pdLogo != null) {
            contentStream.drawImage(pdLogo, startX, y - 50f, 50f, 50f)
        }
        
        val titleX = startX + 60f
        drawText(contentStream, "Funkerzzz Garba Group", titleX, y - 15f, fontBold, 18f, 0.176f, 0.165f, 0.27f)
        drawText(contentStream, "Student Batch - 2026", titleX, y - 30f, fontBold, 11f, 0.4f, 0.4f, 0.4f)
        
        val dateFormat = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US)
        val dateStr = dateFormat.format(Date())
        drawText(contentStream, "Export Date: $dateStr", titleX, y - 45f, font, 9f, 0.4f, 0.4f, 0.4f)
        
        val statsX = startX + tableWidth - 160f
        drawText(contentStream, "Total Students: $totalCount", statsX, y - 15f, fontBold, 10f, 0.176f, 0.165f, 0.27f)
        drawText(contentStream, "Total Female: $femaleCount", statsX, y - 30f, font, 10f, 0.3f, 0.3f, 0.3f)
        drawText(contentStream, "Total Male: $maleCount", statsX, y - 45f, font, 10f, 0.3f, 0.3f, 0.3f)
        
        y -= 60f
        
        contentStream.setStrokingColor(0.176f, 0.165f, 0.27f)
        contentStream.setLineWidth(1.5f)
        contentStream.moveTo(startX, y)
        contentStream.lineTo(startX + tableWidth, y)
        contentStream.stroke()
        
        y -= 15f
        
        drawTableHeader(contentStream, y)
        y -= rowHeight
        
        for (i in sortedStudents.indices) {
            val student = sortedStudents[i]
            
            if (y - rowHeight < 55f) {
                contentStream.close()
                page = PDPage(pageRect)
                document.addPage(page)
                contentStream = PDPageContentStream(document, page)
                
                y = pageHeight - 40f
                drawText(contentStream, "Funkerzzz Garba Group - Student Batch 2026", startX, y - 12f, fontBold, 11f, 0.176f, 0.165f, 0.27f)
                
                contentStream.setStrokingColor(0.176f, 0.165f, 0.27f)
                contentStream.setLineWidth(0.75f)
                contentStream.moveTo(startX, y - 18f)
                contentStream.lineTo(startX + tableWidth, y - 18f)
                contentStream.stroke()
                
                y -= 25f
                drawTableHeader(contentStream, y)
                y -= rowHeight
            }
            
            val batch = batches.find { it.batchId == student.batchId }
            val isAlternating = i % 2 == 1
            val rowY = y - rowHeight
            
            if (isAlternating) {
                contentStream.setNonStrokingColor(0.96f, 0.96f, 0.98f)
                contentStream.addRect(startX, rowY, tableWidth, rowHeight)
                contentStream.fill()
            }
            
            contentStream.setStrokingColor(0.85f, 0.85f, 0.85f)
            contentStream.setLineWidth(0.5f)
            contentStream.moveTo(startX, rowY)
            contentStream.lineTo(startX + tableWidth, rowY)
            contentStream.stroke()
            
            var cellX = startX
            val cellValues = listOf(
                student.qrCodeData ?: "",
                student.studentName,
                formatExportDate(student.dob),
                student.gender,
                student.mobileNumber,
                batch?.batchName ?: "No Batch",
                student.batchTime.ifEmpty { batch?.batchTime ?: "" },
                formatExportDate(student.joinDate)
            )
            
            cellValues.forEachIndexed { colIdx, value ->
                drawCellText(
                    contentStream,
                    value,
                    cellX,
                    colWidths[colIdx],
                    rowY,
                    rowHeight,
                    font,
                    8.5f,
                    alignCenter = colAligns[colIdx]
                )
                cellX += colWidths[colIdx]
            }
            
            y -= rowHeight
        }
        
        contentStream.setStrokingColor(0.8f, 0.8f, 0.8f)
        contentStream.setLineWidth(0.5f)
        contentStream.moveTo(startX, y)
        contentStream.lineTo(startX + tableWidth, y)
        contentStream.stroke()
        
        contentStream.close()
        
        val totalPages = document.numberOfPages
        for (idx in 0 until totalPages) {
            val p = document.getPage(idx)
            val cs = PDPageContentStream(document, p, PDPageContentStream.AppendMode.APPEND, true, true)
            
            cs.beginText()
            cs.setFont(font, 8f)
            cs.setNonStrokingColor(0.5f, 0.5f, 0.5f)
            cs.newLineAtOffset(startX, 25f)
            cs.showText("Generated by Funkerzzz Garba Group")
            cs.endText()
            
            cs.beginText()
            cs.setFont(font, 8f)
            cs.setNonStrokingColor(0.5f, 0.5f, 0.5f)
            val footerText = "Page ${idx + 1} of $totalPages"
            val textWidth = getTextWidth(footerText, font, 8f)
            cs.newLineAtOffset(startX + tableWidth - textWidth, 25f)
            cs.showText(footerText)
            cs.endText()
            
            cs.close()
        }
        
        val out = ByteArrayOutputStream()
        document.save(out)
        document.close()
        out.toByteArray()
    }

    suspend fun generateStudentIdCardPdf(context: Context, student: Student, batch: Batch?): ByteArray = withContext(Dispatchers.Main) {
        val binding = ActivityStudentIdCardBinding.inflate(LayoutInflater.from(context))
        
        binding.txtStudentName.text = student.studentName
        val srNumber = student.qrCodeData ?: "N/A"
        binding.txtSrNo.text = srNumber
        binding.txtDob.text = student.dob.ifEmpty { "N/A" }
        binding.txtMobile.text = student.mobileNumber
        binding.txtBatchName.text = batch?.batchName ?: "No Batch Assigned"
        binding.txtBatchTime.text = student.batchTime.ifEmpty { batch?.batchTime ?: "N/A" }
        
        val rawBytes = loadImageBytes(context, student.profileImage)
        if (rawBytes != null) {
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
            if (decoded != null) {
                val circular = getCircularBitmap(decoded)
                binding.imgStudentPhoto.setImageBitmap(circular)
                decoded.recycle()
            } else {
                binding.imgStudentPhoto.setImageResource(R.drawable.ic_profile)
            }
        } else {
            binding.imgStudentPhoto.setImageResource(R.drawable.ic_profile)
        }
        
        val qrBitmap = QRGenerator.generateQR(srNumber, 300)
        if (qrBitmap != null) {
            binding.imgQrCode.setImageBitmap(qrBitmap)
        }
        
        val density = context.resources.displayMetrics.density
        val widthPx = (340 * density).toInt()
        val heightPx = (500 * density).toInt()
        
        binding.root.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
        )
        binding.root.layout(0, 0, widthPx, heightPx)
        
        val scale = 2.0f
        val bitmapW = (widthPx * scale).toInt()
        val bitmapH = (heightPx * scale).toInt()
        val highResBitmap = Bitmap.createBitmap(bitmapW, bitmapH, Bitmap.Config.ARGB_8888)
        val captureCanvas = Canvas(highResBitmap)
        captureCanvas.scale(scale, scale)
        binding.root.draw(captureCanvas)
        
        val pdfDocument = android.graphics.pdf.PdfDocument()
        val pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(widthPx + 80, heightPx + 120, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val pdfCanvas = page.canvas
        
        val bgPaint = Paint().apply {
            color = Color.parseColor("#090615")
            style = Paint.Style.FILL
        }
        pdfCanvas.drawRect(0f, 0f, (widthPx + 80).toFloat(), (heightPx + 120).toFloat(), bgPaint)
        
        val destRect = RectF(40f, 60f, 40f + widthPx, 60f + heightPx)
        val paint = Paint().apply {
            isFilterBitmap = true
            isAntiAlias = true
        }
        pdfCanvas.drawBitmap(highResBitmap, null, destRect, paint)
        
        pdfDocument.finishPage(page)
        
        val out = ByteArrayOutputStream()
        pdfDocument.writeTo(out)
        pdfDocument.close()
        highResBitmap.recycle()
        
        out.toByteArray()
    }

    suspend fun generateZipPackage(context: Context, students: List<Student>, batches: List<Batch>): ByteArray = withContext(Dispatchers.IO) {
        val out = ByteArrayOutputStream()
        val zipOut = ZipOutputStream(out)
        
        val excelBytes = generateExcel(context, students, batches)
        zipOut.putNextEntry(ZipEntry("FunkerzzzGarbaGroup-2026-Batches.xlsx"))
        zipOut.write(excelBytes)
        zipOut.closeEntry()
        
        val pdfReportBytes = generatePdfReport(context, students, batches)
        zipOut.putNextEntry(ZipEntry("FunkerzzzGarbaGroup-2026-Batches.pdf"))
        zipOut.write(pdfReportBytes)
        zipOut.closeEntry()
        
        zipOut.close()
        out.toByteArray()
    }

    fun saveFileToDownloads(context: Context, bytes: ByteArray, fileName: String, mimeType: String): Uri? {
        val resolver = context.contentResolver
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/FunkerzzzGarbaGroup")
            }
            
            val collectionUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val uri = resolver.insert(collectionUri, contentValues) ?: return null
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                }
                return uri
            } catch (e: Exception) {
                e.printStackTrace()
                resolver.delete(uri, null, null)
                return null
            }
        } else {
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val targetDir = File(downloadsDir, "FunkerzzzGarbaGroup")
            if (!targetDir.exists()) {
                targetDir.mkdirs()
            }
            val targetFile = File(targetDir, fileName)
            try {
                targetFile.writeBytes(bytes)
                MediaScannerConnection.scanFile(context, arrayOf(targetFile.absolutePath), null, null)
                return Uri.fromFile(targetFile)
            } catch (e: Exception) {
                e.printStackTrace()
                return null
            }
        }
    }

    fun shareExportedFile(context: Context, fileUri: Uri, mimeType: String) {
        val uriToShare = if (fileUri.scheme == "file") {
            val file = File(fileUri.path ?: "")
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } else {
            fileUri
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uriToShare)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Exported File"))
    }

    fun openDownloadsFolder(context: Context) {
        try {
            val intent = Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: Exception) {
            try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    val path = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "FunkerzzzGarbaGroup").absolutePath
                    val uri = Uri.parse(path)
                    setDataAndType(uri, "*/*")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (e2: Exception) {
                Toast.makeText(context, "Downloads folder: Downloads/FunkerzzzGarbaGroup", Toast.LENGTH_LONG).show()
            }
        }
    }
}
