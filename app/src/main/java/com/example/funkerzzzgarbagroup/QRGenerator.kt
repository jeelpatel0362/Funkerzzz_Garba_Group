package com.example.funkerzzzgarbagroup

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import com.journeyapps.barcodescanner.BarcodeEncoder

object QRGenerator {
    /**
     * Generates an offline QR Code bitmap containing the specified content (SR Number).
     */
    fun generateQR(content: String, sizePx: Int): Bitmap? {
        return try {
            val multiFormatWriter = MultiFormatWriter()
            val bitMatrix: BitMatrix = multiFormatWriter.encode(
                content,
                BarcodeFormat.QR_CODE,
                sizePx,
                sizePx
            )
            val barcodeEncoder = BarcodeEncoder()
            barcodeEncoder.createBitmap(bitMatrix)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
