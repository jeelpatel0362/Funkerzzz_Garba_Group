package com.example.funkerzzzgarbagroup

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.example.funkerzzzgarbagroup.R

object ResponsiveDialogHelper {

    /**
     * Configures a dialog to be fully responsive and adaptive across all Android screen sizes.
     * Centering, width percentage based on screen size, height safety limit, typography,
     * margins, padding, and button touch targets are all dynamically applied.
     */
    fun configureDialog(dialog: Dialog, widthPercent: Double = 0.90) {
        val window = dialog.window ?: return
        
        // Remove system default margins and set transparent background for CardView corner radius
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setWindowAnimations(R.style.DialogAnimationFadeScale)
        window.decorView.setPadding(0, 0, 0, 0)
        
        val context = dialog.context
        val displayMetrics = context.resources.displayMetrics
        val screenWidth = displayMetrics.widthPixels
        val screenHeight = displayMetrics.heightPixels
        val density = displayMetrics.density
        val screenWidthDp = screenWidth / density
        
        // 1. Adaptive Width based on device screen width - set to custom percent for all screen sizes (except loading dialog)
        val isLoadingDialog = window.findViewById<View>(R.id.dialogProgressBar) != null &&
                window.findViewById<View>(R.id.buttonsContainer) == null &&
                window.findViewById<View>(R.id.dialogContentScrollView) == null

        val targetWidth = if (isLoadingDialog) {
            getSdpDimension(context, 110)
        } else {
            (screenWidth * widthPercent).toInt()
        }
        
        val targetHeight = if (isLoadingDialog) {
            getSdpDimension(context, 110)
        } else {
            ViewGroup.LayoutParams.WRAP_CONTENT
        }
        
        // Set target width initially, wrap height by default
        window.setLayout(targetWidth, targetHeight)
        window.setGravity(Gravity.CENTER)
        
        // Use OnShowListener to perform layout constraints and styling when elements are inflated
        dialog.setOnShowListener {
            val rootLayout = window.findViewById<View>(android.R.id.content)
            rootLayout?.post {
                if (!isLoadingDialog) {
                    val currentHeight = rootLayout.height
                    val maxAllowedHeight = (screenHeight * 0.82).toInt() // Leave 18% for system UI/safe areas
                    if (currentHeight > maxAllowedHeight) {
                        window.setLayout(targetWidth, maxAllowedHeight)
                        
                        // Force the immediate child (e.g. CardView) to MATCH_PARENT so it fills the window height
                        val cardView = (rootLayout as? ViewGroup)?.getChildAt(0)
                        cardView?.layoutParams?.height = ViewGroup.LayoutParams.MATCH_PARENT
                        cardView?.requestLayout()
                        
                        // Also force the layout inside the card view (e.g. ConstraintLayout) to MATCH_PARENT
                        if (cardView is ViewGroup && cardView.childCount > 0) {
                            val innerLayout = cardView.getChildAt(0)
                            innerLayout?.layoutParams?.height = ViewGroup.LayoutParams.MATCH_PARENT
                            innerLayout?.requestLayout()
                            
                            // Set NestedScrollView to 0px (MATCH_CONSTRAINT) so it fits exactly in the remaining space
                            val scrollView = innerLayout.findViewById<View>(R.id.dialogContentScrollView)
                            if (scrollView != null) {
                                val svLp = scrollView.layoutParams
                                svLp.height = 0
                                scrollView.layoutParams = svLp
                                scrollView.requestLayout()
                            }
                        }
                    }
                }
            }
            
            // Adjust buttons adaptation and scale views dynamically
            setupAutoButtonResponsiveness(dialog, screenWidthDp)
            scaleDialogComponents(dialog, screenWidthDp, density)
        }
    }
    
    private fun setupAutoButtonResponsiveness(dialog: Dialog, screenWidthDp: Float) {
        val window = dialog.window ?: return
        
        // Try to find the buttons container (buttonsContainer or actionButtonsContainer)
        val btnContainer = window.findViewById<LinearLayout>(R.id.buttonsContainer) 
            ?: window.findViewById<LinearLayout>(R.id.actionButtonsContainer)
            
        if (btnContainer != null) {
            val buttons = mutableListOf<MaterialButton>()
            findButtons(btnContainer, buttons)
            if (buttons.isNotEmpty()) {
                val primaryBtn = buttons.firstOrNull { 
                    it.id == R.id.btnDelete || 
                    it.id == R.id.btnSelectConfirm || 
                    it.id == R.id.btnShare 
                } ?: buttons.first()
                val secondaryBtn = buttons.firstOrNull { it != primaryBtn }
                setupResponsiveButtons(btnContainer, primaryBtn, secondaryBtn, screenWidthDp)
            }
        }
    }

    private fun findButtons(view: View, buttons: MutableList<MaterialButton>) {
        if (view is MaterialButton) {
            buttons.add(view)
        } else if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findButtons(view.getChildAt(i), buttons)
            }
        }
    }
    
    private fun getSdpDimension(context: Context, dpValue: Int): Int {
        val resName = "_${dpValue}sdp"
        val resId = context.resources.getIdentifier(resName, "dimen", context.packageName)
        return if (resId != 0) {
            context.resources.getDimensionPixelSize(resId)
        } else {
            // Fallback to standard dp calculation if sdp library resource is not resolved
            (dpValue * context.resources.displayMetrics.density).toInt()
        }
    }

    private fun setupResponsiveButtons(
        container: LinearLayout,
        primaryButton: MaterialButton,
        secondaryButton: MaterialButton?,
        screenWidthDp: Float
    ) {
        if (secondaryButton == null) {
            val originalPrimaryHeight = primaryButton.layoutParams?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT
            primaryButton.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                if (originalPrimaryHeight > 0) originalPrimaryHeight else ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, 0)
            }
            return
        }
        
        val primaryText = primaryButton.text.toString()
        val secondaryText = secondaryButton.text.toString()
        val totalTextLength = primaryText.length + secondaryText.length
        
        val originalPrimaryHeight = primaryButton.layoutParams?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT
        val originalSecondaryHeight = secondaryButton.layoutParams?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT
        
        // Determine whether to stack buttons or keep them side-by-side
        // Stack on small phones (<360dp), or if total text is long (>18 chars), or if either button text is long (>12 chars)
        val shouldStack = screenWidthDp < 360 || totalTextLength > 18 || primaryText.length > 12 || secondaryText.length > 12
        
        if (shouldStack) {
            container.orientation = LinearLayout.VERTICAL
            container.removeAllViews()
            
            // Primary action on top, secondary action below
            val primaryLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                if (originalPrimaryHeight > 0) originalPrimaryHeight else ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = getSdpDimension(container.context, 8)
            }
            primaryButton.layoutParams = primaryLp
            
            val secondaryLp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                if (originalSecondaryHeight > 0) originalSecondaryHeight else ViewGroup.LayoutParams.WRAP_CONTENT
            )
            secondaryButton.layoutParams = secondaryLp
            
            container.addView(primaryButton)
            container.addView(secondaryButton)
        } else {
            container.orientation = LinearLayout.HORIZONTAL
            container.removeAllViews()
            
            // Horizontal layout: secondary on left, primary on right
            val secondaryLp = LinearLayout.LayoutParams(
                0,
                if (originalSecondaryHeight > 0) originalSecondaryHeight else ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                marginEnd = getSdpDimension(container.context, 8)
            }
            secondaryButton.layoutParams = secondaryLp
            
            val primaryLp = LinearLayout.LayoutParams(
                0,
                if (originalPrimaryHeight > 0) originalPrimaryHeight else ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                marginStart = getSdpDimension(container.context, 8)
            }
            primaryButton.layoutParams = primaryLp
            
            container.addView(secondaryButton)
            container.addView(primaryButton)
        }
    }
    
    private fun scaleDialogComponents(dialog: Dialog, screenWidthDp: Float, density: Float) {
        val window = dialog.window ?: return
        val root = window.findViewById<ViewGroup>(android.R.id.content) ?: return
        
        // Use 1.0f scaling to rely purely on the sdp and ssp layout definitions
        val fontScale = 1.0f
        val paddingScale = 1.0f
        val imageScale = 1.0f
        
        // Scale elements recursively
        adjustViewScaling(root, fontScale, paddingScale, imageScale, density)
    }
    
    private fun adjustViewScaling(view: View, fontScale: Float, paddingScale: Float, imageScale: Float, density: Float) {
        val context = view.context
        val lp = view.layoutParams
        
        // 1. Scale Typography
        if (view is TextView) {
            // Adjust pixel size, preserving system accessibility font settings
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, view.textSize * fontScale)
        }
        
        // 2. Scale touch targets of buttons
        if (view is MaterialButton) {
            if (lp != null && lp.height > 0) {
                lp.height = (lp.height * paddingScale).toInt()
                val minHeightPx = (48 * density).toInt()
                if (lp.height < minHeightPx) {
                    lp.height = minHeightPx
                }
                view.layoutParams = lp
            }
        }
        
        // 3. Scale Padding
        val padLeft = (view.paddingLeft * paddingScale).toInt()
        val padTop = (view.paddingTop * paddingScale).toInt()
        val padRight = (view.paddingRight * paddingScale).toInt()
        val padBottom = (view.paddingBottom * paddingScale).toInt()
        view.setPadding(padLeft, padTop, padRight, padBottom)
        
        // 4. Scale Margins
        if (lp is ViewGroup.MarginLayoutParams) {
            lp.leftMargin = (lp.leftMargin * paddingScale).toInt()
            lp.topMargin = (lp.topMargin * paddingScale).toInt()
            lp.rightMargin = (lp.rightMargin * paddingScale).toInt()
            lp.bottomMargin = (lp.bottomMargin * paddingScale).toInt()
            view.layoutParams = lp
        }
        
        // 5. Scale specific image / icon views proportionally
        if (view.id == R.id.dialogIconContainer || view.id == R.id.dialogIcon || view.id == R.id.imgSuccessQrCode) {
            if (lp != null && lp.width > 0 && lp.height > 0) {
                lp.width = (lp.width * imageScale).toInt()
                lp.height = (lp.height * imageScale).toInt()
                view.layoutParams = lp
            }
        }
        
        // 6. Recurse children
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                adjustViewScaling(view.getChildAt(i), fontScale, paddingScale, imageScale, density)
            }
        }
    }
}
