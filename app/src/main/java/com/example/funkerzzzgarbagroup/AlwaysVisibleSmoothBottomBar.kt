package com.example.funkerzzzgarbagroup

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import me.ibrahimsn.lib.SmoothBottomBar
import me.ibrahimsn.lib.BottomBarItem
import java.lang.reflect.Field

/**
 * AlwaysVisibleSmoothBottomBar
 *
 * A FrameLayout that hosts a SmoothBottomBar internally and forces all item
 * text labels to remain fully visible at all times.
 *
 * It overrides measurement and drawing to resolve alignment and padding issues
 * when rendering under window insets (e.g. system navigation bar), ensuring
 * the dark background extends through the inset area while keeping icons centered.
 */
class AlwaysVisibleSmoothBottomBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    internal val innerBar: SmoothBottomBar

    // Cache the resolved items list directly to avoid using reflection on every frame draw
    private var cachedItems: List<BottomBarItem>? = null

    // Background drawing properties
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var barBackgroundColor: Int = Color.parseColor("#E0060B21")
    private var barCornerRadius: Float = 0f

    // ── Reflection: Cache private items field lookup ─────────────────────────
    private val itemsField: Field? by lazy {
        runCatching {
            SmoothBottomBar::class.java
                .getDeclaredField("items")
                .apply { isAccessible = true }
        }.getOrNull()
    }

    // ── Public API ─────────────────────────────────────────────────────────────

    var onItemSelected: (Int) -> Unit = {}
        set(value) { field = value; innerBar.onItemSelected = value }

    var onItemReselected: (Int) -> Unit = {}
        set(value) { field = value; innerBar.onItemReselected = value }

    /**
     * Programmatically select a tab.
     * If animate is false (e.g. on activity start/resume), the animation duration
     * is set to 0 so that the indicator snaps to the tab instantly with no slide transition.
     */
    fun setSelectedItem(pos: Int, animate: Boolean = true) {
        if (!animate) {
            innerBar.itemAnimDuration = 0L
            innerBar.itemActiveIndex = pos
            // Restore animation duration for subsequent interactive taps
            post {
                innerBar.itemAnimDuration = 200L
            }
        } else {
            innerBar.itemActiveIndex = pos
        }
    }

    // ── Initialization ────────────────────────────────────────────────────────

    init {
        // Enable custom drawing on this FrameLayout wrapper
        setWillNotDraw(false)

        // Read background styling from attributes to match inner bar style
        val typedArray = context.obtainStyledAttributes(
            attrs,
            me.ibrahimsn.lib.R.styleable.SmoothBottomBar,
            defStyleAttr,
            0
        )
        barBackgroundColor = typedArray.getColor(
            me.ibrahimsn.lib.R.styleable.SmoothBottomBar_backgroundColor,
            Color.parseColor("#E0060B21")
        )
        barCornerRadius = typedArray.getDimension(
            me.ibrahimsn.lib.R.styleable.SmoothBottomBar_cornerRadius,
            0f
        )
        typedArray.recycle()

        // Configure background paint
        bgPaint.color = barBackgroundColor

        // Instantiate the inner bar
        innerBar = SmoothBottomBar(
            context,
            attrs,
            me.ibrahimsn.lib.R.attr.SmoothBottomBarStyle
        )

        // Clear inner ID to avoid duplicate view IDs in layout hierarchy
        innerBar.id = View.NO_ID

        // Make the inner bar background transparent so our wrapper draws the background instead
        innerBar.barBackgroundColor = Color.TRANSPARENT

        // Temporarily set anim duration to 0 on init
        innerBar.itemAnimDuration = 0L

        innerBar.layoutParams = LayoutParams(
            LayoutParams.MATCH_PARENT,
            LayoutParams.MATCH_PARENT
        )
        addView(innerBar)

        // Patch item alphas to 255 before every frame draw with zero reflection overhead
        innerBar.viewTreeObserver.addOnPreDrawListener {
            forceLabelsVisible()
            true
        }
    }

    // ── Measurement and Drawing ───────────────────────────────────────────────

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val heightMode = MeasureSpec.getMode(heightMeasureSpec)
        val heightSize = MeasureSpec.getSize(heightMeasureSpec)

        val density = resources.displayMetrics.density
        val defaultContentHeight = (64 * density).toInt() // default 64dp content height
        val contentHeight = if (minimumHeight > 0) minimumHeight else defaultContentHeight

        val resolvedHeightMeasureSpec = when (heightMode) {
            MeasureSpec.AT_MOST -> {
                val totalHeight = contentHeight + paddingTop + paddingBottom
                MeasureSpec.makeMeasureSpec(totalHeight.coerceAtMost(heightSize), MeasureSpec.EXACTLY)
            }
            MeasureSpec.UNSPECIFIED -> {
                val totalHeight = contentHeight + paddingTop + paddingBottom
                MeasureSpec.makeMeasureSpec(totalHeight, MeasureSpec.EXACTLY)
            }
            else -> {
                heightMeasureSpec
            }
        }

        super.onMeasure(widthMeasureSpec, resolvedHeightMeasureSpec)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()

        if (barCornerRadius > 0f) {
            // Draw a fully rounded background for the entire view height (including padding)
            canvas.drawRoundRect(0f, 0f, w, h, barCornerRadius, barCornerRadius, bgPaint)
            
            // Flatten the bottom corners: draw a normal rect covering the bottom padding/radius area
            val flattenTop = h - paddingBottom - barCornerRadius
            if (flattenTop < h) {
                canvas.drawRect(0f, flattenTop.coerceAtLeast(0f), w, h, bgPaint)
            }
        } else {
            canvas.drawRect(0f, 0f, w, h, bgPaint)
        }

        super.onDraw(canvas)
    }

    /**
     * Fast path: retrieves the items list from the SmoothBottomBar using reflection
     * only once, caches the filtered list, and thereafter performs direct list
     * iteration and native field assignments with zero reflection overhead.
     */
    private fun forceLabelsVisible() {
        var items = cachedItems
        if (items == null) {
            runCatching {
                val list = itemsField?.get(innerBar) as? List<*> ?: return
                val filtered = list.filterIsInstance<BottomBarItem>()
                if (filtered.isNotEmpty()) {
                    cachedItems = filtered
                    items = filtered
                }
            }
        }

        items?.forEach { item ->
            item.alpha = 255
        }
    }
}
