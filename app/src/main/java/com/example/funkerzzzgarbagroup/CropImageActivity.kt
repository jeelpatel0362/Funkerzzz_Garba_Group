package com.example.funkerzzzgarbagroup

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Bundle
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.exifinterface.media.ExifInterface
import com.example.funkerzzzgarbagroup.databinding.ActivityCropImageBinding
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * CropImageActivity — zero-dependency circular crop screen.
 *
 * Fully responsive via XML layout (sdp/ssp dims) + proportional crop geometry
 * derived from onSizeChanged(), so it adapts correctly to every screen size
 * from small phones to 10"+ tablets.
 *
 * Usage:
 *   val intent = CropImageActivity.newIntent(context, sourceImagePath)
 *   cropLauncher.launch(intent)
 *
 *   In result: data?.getStringExtra(EXTRA_CROPPED_PATH)
 */
class CropImageActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SOURCE_PATH  = "extra_source_path"
        const val EXTRA_CROPPED_PATH = "extra_cropped_path"
        const val RESULT_CODE_CROPPED = RESULT_OK

        fun newIntent(context: Context, sourcePath: String): Intent =
            Intent(context, CropImageActivity::class.java)
                .putExtra(EXTRA_SOURCE_PATH, sourcePath)
    }

    private lateinit var binding: ActivityCropImageBinding
    private lateinit var cropView: CircularCropView

    override fun onCreate(savedInstanceState: Bundle?) {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        super.onCreate(savedInstanceState)

        val sourcePath = intent.getStringExtra(EXTRA_SOURCE_PATH)
        if (sourcePath == null) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }

        binding = ActivityCropImageBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // ── Wire top bar buttons ───────────────────────────────────────────────
        binding.btnCropCancel.setOnClickListener {
            setResult(RESULT_CANCELED)
            finish()
        }
        binding.btnCropDoneTop.setOnClickListener   { performCrop() }
        binding.btnCropDoneLarge.setOnClickListener { performCrop() }

        // ── Add the interactive crop view into its host container ─────────────
        cropView = CircularCropView(this)
        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        binding.cropViewContainer.addView(cropView, params)

        // ── Load bitmap (with EXIF orientation fix) ────────────────────────────
        val bitmap = loadAndCorrectBitmap(sourcePath)
        if (bitmap == null) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }

        // Defer until the view has been laid out so width/height are available
        cropView.post { cropView.setBitmap(bitmap) }
    }

    // ── EXIF-aware bitmap loader ───────────────────────────────────────────────

    private fun loadAndCorrectBitmap(path: String): Bitmap? {
        return try {
            var bitmap = BitmapFactory.decodeFile(path) ?: return null
            val exif = ExifInterface(path)
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90   -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180  -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270  -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL   -> matrix.preScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f); matrix.preScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f); matrix.preScale(-1f, 1f)
                }
                else -> { /* no-op */ }
            }
            if (!matrix.isIdentity) {
                val rotated = Bitmap.createBitmap(
                    bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true
                )
                bitmap.recycle()
                bitmap = rotated
            }
            bitmap
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    // ── Crop + save ────────────────────────────────────────────────────────────

    private fun performCrop() {
        val cropped = cropView.getCroppedBitmap() ?: run {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        try {
            val folder = File(filesDir, "profile_photos")
            if (!folder.exists()) folder.mkdirs()
            val outFile = File(folder, "cropped_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { fos ->
                cropped.compress(Bitmap.CompressFormat.JPEG, 90, fos)
            }
            cropped.recycle()

            val result = Intent().putExtra(EXTRA_CROPPED_PATH, outFile.absolutePath)
            setResult(RESULT_CODE_CROPPED, result)
        } catch (e: Exception) {
            e.printStackTrace()
            setResult(RESULT_CANCELED)
        }
        finish()
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  CircularCropView
    //  A custom View that handles the interactive bitmap + circular overlay.
    //  All geometry is derived proportionally from onSizeChanged(), so it
    //  responds correctly to every screen size and density automatically.
    // ═══════════════════════════════════════════════════════════════════════════

    inner class CircularCropView(context: Context) : View(context) {

        private var bitmap: Bitmap? = null
        private val matrix = Matrix()
        private val matrixValues = FloatArray(9)

        // ── Paints ────────────────────────────────────────────────────────────
        private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B3000000")
        }
        private val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.TRANSPARENT
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.WHITE
            strokeWidth = 2f
        }
        private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#FF2A6D")
            strokeCap = Paint.Cap.ROUND
            // strokeWidth set proportionally in onSizeChanged
        }
        private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#33FFFFFF")
            strokeWidth = 0.8f
        }

        // ── Crop geometry (set proportionally in onSizeChanged) ───────────────
        private var cropCenterX = 0f
        private var cropCenterY = 0f
        private var cropRadius  = 0f
        private var minScale    = 1f

        // ── Touch state ───────────────────────────────────────────────────────
        private val scaleDetector = ScaleGestureDetector(context, ScaleListener())
        private var activePointerId = MotionEvent.INVALID_POINTER_ID
        private var lastTouchX = 0f
        private var lastTouchY = 0f
        private var lastPointerCount = 0

        // ─────────────────────────────────────────────────────────────────────

        fun setBitmap(bmp: Bitmap) {
            bitmap = bmp
            if (width > 0 && height > 0) initTransform() else post { initTransform() }
            invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
            super.onSizeChanged(w, h, oldW, oldH)

            // Crop circle: 84% of the shorter side — proportional on every device
            cropRadius  = min(w, h) * 0.42f
            cropCenterX = w / 2f
            cropCenterY = h / 2f

            // Corner accent stroke scales with circle size
            cornerPaint.strokeWidth = cropRadius * 0.025f

            if (bitmap != null) initTransform()
        }

        /**
         * Scale the bitmap so it exactly covers the circular crop area, centered.
         */
        private fun initTransform() {
            val bmp = bitmap ?: return
            if (cropRadius == 0f) return

            val bw = bmp.width.toFloat()
            val bh = bmp.height.toFloat()
            val diameter = cropRadius * 2f

            // Cover-fit: choose the scale that fills the circle completely
            val scale = max(diameter / bw, diameter / bh)
            minScale = scale * 0.85f    // allow slight pull-back before clamping

            val dx = cropCenterX - (bw * scale) / 2f
            val dy = cropCenterY - (bh * scale) / 2f

            matrix.reset()
            matrix.postScale(scale, scale)
            matrix.postTranslate(dx, dy)
            invalidate()
        }

        // ── Drawing ───────────────────────────────────────────────────────────

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val bmp = bitmap ?: return

            // 1. Bitmap
            canvas.drawBitmap(bmp, matrix, bitmapPaint)

            // 2. Dark overlay + circle punch-out (requires a layer for CLEAR to work)
            val layer = canvas.saveLayer(
                0f, 0f, width.toFloat(), height.toFloat(), null
            )
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), overlayPaint)
            canvas.drawCircle(cropCenterX, cropCenterY, cropRadius, clearPaint)
            canvas.restoreToCount(layer)

            // 3. Circle border
            canvas.drawCircle(cropCenterX, cropCenterY, cropRadius, borderPaint)

            // 4. Rule-of-thirds grid (clipped to circle)
            drawGridLines(canvas)

            // 5. Pink corner accents
            drawCornerAccents(canvas)
        }

        private fun drawGridLines(canvas: Canvas) {
            val left   = cropCenterX - cropRadius
            val right  = cropCenterX + cropRadius
            val top    = cropCenterY - cropRadius
            val bottom = cropCenterY + cropRadius

            canvas.save()
            val clipPath = Path().apply {
                addCircle(cropCenterX, cropCenterY, cropRadius - 1f, Path.Direction.CW)
            }
            canvas.clipPath(clipPath)

            val tx1 = left + (right - left) / 3f
            val tx2 = left + 2f * (right - left) / 3f
            val ty1 = top  + (bottom - top) / 3f
            val ty2 = top  + 2f * (bottom - top) / 3f

            canvas.drawLine(tx1, top, tx1, bottom, gridPaint)
            canvas.drawLine(tx2, top, tx2, bottom, gridPaint)
            canvas.drawLine(left, ty1, right, ty1, gridPaint)
            canvas.drawLine(left, ty2, right, ty2, gridPaint)

            canvas.restore()
        }

        /**
         * Draws four pink accent marks on the circle perimeter at 45°, 135°, 225°, 315°.
         * Length is proportional to the crop radius so they scale on all devices.
         */
        private fun drawCornerAccents(canvas: Canvas) {
            val cornerLen = cropRadius * 0.16f
            val diag = cropRadius * 0.707f  // sin/cos(45°)

            // [anchorX_offset, anchorY_offset, angleArm1_deg, angleArm2_deg]
            val corners = arrayOf(
                floatArrayOf(-diag, -diag, 225f, 315f),   // top-left
                floatArrayOf(+diag, -diag, 315f, 225f),   // top-right
                floatArrayOf(-diag, +diag, 135f, 45f),    // bottom-left
                floatArrayOf(+diag, +diag,  45f, 135f)    // bottom-right
            )

            for (c in corners) {
                val ax = cropCenterX + c[0]
                val ay = cropCenterY + c[1]
                val a1 = Math.toRadians(c[2].toDouble())
                val a2 = Math.toRadians(c[3].toDouble())
                canvas.drawLine(ax, ay, (ax + cornerLen * Math.cos(a1)).toFloat(),
                    (ay + cornerLen * Math.sin(a1)).toFloat(), cornerPaint)
                canvas.drawLine(ax, ay, (ax + cornerLen * Math.cos(a2)).toFloat(),
                    (ay + cornerLen * Math.sin(a2)).toFloat(), cornerPaint)
            }
        }

        // ── Touch handling ────────────────────────────────────────────────────

        @android.annotation.SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            scaleDetector.onTouchEvent(event)

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    activePointerId = event.getPointerId(0)
                    lastTouchX = event.x
                    lastTouchY = event.y
                    lastPointerCount = 1
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    lastPointerCount = event.pointerCount
                    if (event.pointerCount >= 2) {
                        lastTouchX = (event.getX(0) + event.getX(1)) / 2f
                        lastTouchY = (event.getY(0) + event.getY(1)) / 2f
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (event.pointerCount == 1 && !scaleDetector.isInProgress) {
                        val idx = event.findPointerIndex(activePointerId)
                        if (idx >= 0) {
                            val dx = event.getX(idx) - lastTouchX
                            val dy = event.getY(idx) - lastTouchY
                            matrix.postTranslate(dx, dy)
                            clampMatrix()
                            lastTouchX = event.getX(idx)
                            lastTouchY = event.getY(idx)
                            invalidate()
                        }
                    } else if (event.pointerCount >= 2 && !scaleDetector.isInProgress
                        && lastPointerCount >= 2
                    ) {
                        val cx = (event.getX(0) + event.getX(1)) / 2f
                        val cy = (event.getY(0) + event.getY(1)) / 2f
                        matrix.postTranslate(cx - lastTouchX, cy - lastTouchY)
                        clampMatrix()
                        lastTouchX = cx
                        lastTouchY = cy
                        invalidate()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    activePointerId = MotionEvent.INVALID_POINTER_ID
                    lastPointerCount = 0
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val idx = event.actionIndex
                    val pid = event.getPointerId(idx)
                    if (pid == activePointerId) {
                        val newIdx = if (idx == 0) 1 else 0
                        lastTouchX = event.getX(newIdx)
                        lastTouchY = event.getY(newIdx)
                        activePointerId = event.getPointerId(newIdx)
                    }
                    lastPointerCount = event.pointerCount - 1
                }
            }
            return true
        }

        private inner class ScaleListener : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val currentScale = getCurrentScale()
                val maxScale = minScale * 5f
                val newScale = (currentScale * detector.scaleFactor)
                    .coerceIn(minScale * 0.7f, maxScale)
                val factor = newScale / currentScale

                matrix.postScale(factor, factor, detector.focusX, detector.focusY)
                clampMatrix()
                invalidate()
                return true
            }
        }

        /**
         * Prevents the bitmap from being dragged/zoomed so that any part of the
         * circular crop area is left empty/transparent.
         */
        private fun clampMatrix() {
            val bmp = bitmap ?: return
            matrix.getValues(matrixValues)
            val scaleX  = matrixValues[Matrix.MSCALE_X]
            val scaleY  = matrixValues[Matrix.MSCALE_Y]
            var transX  = matrixValues[Matrix.MTRANS_X]
            var transY  = matrixValues[Matrix.MTRANS_Y]

            val scaledW = bmp.width  * scaleX
            val scaledH = bmp.height * scaleY

            val cLeft   = cropCenterX - cropRadius
            val cTop    = cropCenterY - cropRadius
            val cRight  = cropCenterX + cropRadius
            val cBottom = cropCenterY + cropRadius

            if (transX + scaledW < cRight)  transX = cRight  - scaledW
            if (transX            > cLeft)  transX = cLeft
            if (transY + scaledH  < cBottom) transY = cBottom - scaledH
            if (transY            > cTop)   transY = cTop

            matrixValues[Matrix.MTRANS_X] = transX
            matrixValues[Matrix.MTRANS_Y] = transY
            matrix.setValues(matrixValues)
        }

        private fun getCurrentScale(): Float {
            matrix.getValues(matrixValues)
            return sqrt(
                (matrixValues[Matrix.MSCALE_X] * matrixValues[Matrix.MSCALE_X] +
                 matrixValues[Matrix.MSKEW_Y]  * matrixValues[Matrix.MSKEW_Y]).toDouble()
            ).toFloat()
        }

        /**
         * Returns a square Bitmap (800×800) containing only the circular crop area.
         * This is what gets saved and used everywhere in the app.
         */
        fun getCroppedBitmap(): Bitmap? {
            val bmp = bitmap ?: return null

            matrix.getValues(matrixValues)
            val scaleX = matrixValues[Matrix.MSCALE_X]
            val scaleY = matrixValues[Matrix.MSCALE_Y]
            val transX = matrixValues[Matrix.MTRANS_X]
            val transY = matrixValues[Matrix.MTRANS_Y]

            // Map circle bounding box back into source bitmap coordinates
            val bmpLeft   = ((cropCenterX - cropRadius - transX) / scaleX).toInt().coerceIn(0, bmp.width)
            val bmpTop    = ((cropCenterY - cropRadius - transY) / scaleY).toInt().coerceIn(0, bmp.height)
            val bmpRight  = ((cropCenterX + cropRadius - transX) / scaleX).toInt().coerceIn(0, bmp.width)
            val bmpBottom = ((cropCenterY + cropRadius - transY) / scaleY).toInt().coerceIn(0, bmp.height)

            val cropW = (bmpRight  - bmpLeft).coerceAtLeast(1)
            val cropH = (bmpBottom - bmpTop).coerceAtLeast(1)

            val cropped = Bitmap.createBitmap(bmp, bmpLeft, bmpTop, cropW, cropH)

            // Scale to fixed 800×800 — good quality, reasonable file size
            val outputSize = 800
            val scaled = Bitmap.createScaledBitmap(cropped, outputSize, outputSize, true)
            if (cropped != scaled) cropped.recycle()

            return scaled
        }
    }
}
