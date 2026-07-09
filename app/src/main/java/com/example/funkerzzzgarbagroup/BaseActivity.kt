package com.example.funkerzzzgarbagroup

import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatImageView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.drawerlayout.widget.DrawerLayout
import com.example.funkerzzzgarbagroup.databinding.CommonToolbarBinding
import com.example.funkerzzzgarbagroup.databinding.NavDrawerBinding
import com.example.funkerzzzgarbagroup.databinding.DialogAdminVerificationBinding
import com.example.funkerzzzgarbagroup.NavAnimHelper.navigateToTab
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * BaseActivity — single source of truth for:
 *  1. Toolbar   — via [CommonToolbarBinding]
 *  2. Bottom Nav — via [NavBottomBarBinding]
 *  3. Nav Drawer — via [NavDrawerBinding] (auto-detected)
 *
 * Uses ViewBinding throughout — no bare findViewByID calls.
 */
open class BaseActivity : AppCompatActivity() {

    // ── ViewBinding references ─────────────────────────────────────────────────
    private var toolbarBinding: CommonToolbarBinding? = null
    private var drawerBinding:  NavDrawerBinding?     = null

    // SmoothBottomBar — bound directly (no generated ViewBinding for custom view)
    private var smoothBottomBar: AlwaysVisibleSmoothBottomBar? = null

    // Expose DrawerLayout so Activities can pass it to configureToolbar()
    protected var drawerLayout: DrawerLayout? = null

    // Active / inactive tint colors (kept for drawer item highlighting)
    private val activeColor   = Color.parseColor("#FF2A6D")
    private val inactiveColor = Color.parseColor("#80FFFFFF")

    // Default right action states for restoring after selection mode
    private var defaultRightActionText: String? = null
    private var defaultRightActionIcon: Int? = null
    private var defaultRightActionClick: (() -> Unit) = {}
    private var defaultShowRightAction: Boolean = false

    private var loadingDialog: android.app.Dialog? = null

    fun showLoading(message: String) {
        if (isFinishing || isDestroyed) return
        
        val dialog = loadingDialog
        if (dialog != null && dialog.isShowing) {
            val txtMessage = dialog.findViewById<androidx.appcompat.widget.AppCompatTextView>(R.id.dialogMessage)
            txtMessage?.text = message
            return
        }

        val newDialog = android.app.Dialog(this)
        val dialogBinding = com.example.funkerzzzgarbagroup.databinding.DialogLoadingBinding.inflate(layoutInflater)
        newDialog.setContentView(dialogBinding.root)
        newDialog.setCancelable(false)
        newDialog.setCanceledOnTouchOutside(false)

        dialogBinding.dialogMessage.text = message

        ResponsiveDialogHelper.configureDialog(newDialog)
        newDialog.show()
        loadingDialog = newDialog
    }

    fun hideLoading() {
        loadingDialog?.let {
            if (it.isShowing) {
                try {
                    it.dismiss()
                } catch (e: Exception) {
                    // Ignore, activity might be finishing
                }
            }
        }
        loadingDialog = null
    }

    override fun onDestroy() {
        hideLoading()
        super.onDestroy()
    }

    // ── Lifecycle ──────────────────────────────────────────────────────────────

    var currentTabIndex: Int = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.statusBarColor = Color.parseColor("#80000000")
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Ensure the bottom navigation bar instantly snaps to the correct tab when returning to front
        if (currentTabIndex != -1) {
            smoothBottomBar?.setSelectedItem(currentTabIndex, animate = false)
        }
        
        // Handle premium content slide transition on tab switch
        val sourceTab = intent.getIntExtra("EXTRA_SOURCE_TAB_INDEX", -1)
        if (sourceTab != -1 && sourceTab != currentTabIndex) {
            val forward = currentTabIndex > sourceTab
            runContentTransitionAnimation(forward)
            intent.removeExtra("EXTRA_SOURCE_TAB_INDEX")
        }
        
        // Run a lightweight sync check on activity resume
        val repository = (application as? GarbaApplication)?.repository
        if (repository != null) {
            lifecycleScope.launch {
                val isLoggedIn = repository.getUserId().isNotEmpty()
                if (isLoggedIn) {
                    repository.triggerSmartSync()
                }
            }
        }
    }

    override fun setContentView(layoutResID: Int) {
        super.setContentView(layoutResID)
        setupCommonViews()
    }

    override fun setContentView(view: View?) {
        super.setContentView(view)
        setupCommonViews()
    }

    private fun setupCommonViews() {
        val rootView = findViewById<View>(R.id.main)
        val bottomNav = findViewById<View>(R.id.bottomNavigation)

        rootView?.let { root ->
            val scrollView = findScrollView(root)
            ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                v.setPadding(bars.left, bars.top, bars.right, 0)

                if (bottomNav != null) {
                    bottomNav.setPadding(0, 0, 0, bars.bottom)
                } else if (scrollView != null) {
                    val imeInset = insets.getInsets(WindowInsetsCompat.Type.ime())
                    val bottomPad = maxOf(bars.bottom, imeInset.bottom)
                    scrollView.setPadding(
                        scrollView.paddingLeft,
                        scrollView.paddingTop,
                        scrollView.paddingRight,
                        bottomPad
                    )
                } else {
                    val imeInset = insets.getInsets(WindowInsetsCompat.Type.ime())
                    val bottomPad = maxOf(bars.bottom, imeInset.bottom)
                    v.setPadding(bars.left, bars.top, bars.right, bottomPad)
                }
                insets
            }
        }

        bindToolbar()
        bindNavBar()
        bindDrawer()
    }

    private fun findScrollView(view: View): View? {
        if (view is androidx.core.widget.NestedScrollView ||
            view is androidx.recyclerview.widget.RecyclerView ||
            view is android.widget.ScrollView) {
            return view
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findScrollView(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    // ── Toolbar (ViewBinding) ──────────────────────────────────────────────────

    private fun bindToolbar() {
        val toolbarRoot = findViewById<View>(R.id.toolbarLayout) ?: return
        toolbarBinding = CommonToolbarBinding.bind(toolbarRoot)
        val tb = toolbarBinding ?: return

        setSupportActionBar(tb.commonToolbar)
        supportActionBar?.setDisplayShowTitleEnabled(false)

        // Default listeners — overridden by configureToolbar()
        tb.btnMenu.setOnSafeClickListener       { onMenuClicked() }
        tb.imgLogo.setOnSafeClickListener       { onLogoClicked() }
        tb.btnRightAction.setOnSafeClickListener { onRightActionClicked() }
    }

    /**
     * Configure the toolbar from each Activity's onCreate().
     *
     * @param showDrawer       true → hamburger icon | false → back-arrow icon
     * @param onMenuClick      action when the left button is tapped
     * @param showRightAction  whether the right pill button is visible
     * @param rightActionText  label on the pill button
     * @param rightActionIcon  drawable res for the pill button icon
     * @param onRightActionClick action when the pill button is tapped
     *
     * Example — Dashboard:
     *   configureToolbar(
     *       showDrawer         = true,
     *       onMenuClick        = { drawerLayout?.openDrawer(GravityCompat.START) },
     *       showRightAction    = true,
     *       rightActionText    = "Add Student",
     *       rightActionIcon    = R.drawable.ic_person_add,
     *       onRightActionClick = { startActivity(Intent(this, AddStudentActivity::class.java)) }
     *   )
     *
     * Example — Batches (back arrow, no right button):
     *   configureToolbar(
     *       showDrawer  = false,
     *       onMenuClick = { onBackPressedDispatcher.onBackPressed() }
     *   )
     */
    fun configureToolbar(
        showDrawer: Boolean            = true,
        onMenuClick: () -> Unit        = {},
        showLogo: Boolean              = showDrawer,  // logo visible only on drawer screens by default
        showRightAction: Boolean       = false,
        rightActionText: String?       = null,
        rightActionIcon: Int?          = null,
        onRightActionClick: () -> Unit = {}
    ) {
        val tb = toolbarBinding ?: return

        tb.btnMenu.setImageResource(
            if (showDrawer) R.drawable.menu_drawer_icon else R.drawable.ic_arrow_back
        )
        tb.btnMenu.setOnSafeClickListener { onMenuClick() }

        tb.imgLogo.visibility = if (showLogo) View.VISIBLE else View.GONE

        tb.btnRightAction.visibility = if (showRightAction) View.VISIBLE else View.GONE
        rightActionText?.let { tb.txtActionText.text = it }
        rightActionIcon?.let { tb.imgActionIcon.setImageResource(it) }
        tb.btnRightAction.setOnSafeClickListener { onRightActionClick() }

        // Save original defaults for restoring later
        defaultRightActionText = rightActionText
        defaultRightActionIcon = rightActionIcon
        defaultRightActionClick = onRightActionClick
        defaultShowRightAction = showRightAction
    }

    /** Show a centered screen title; hide logo + brand group. */
    fun showScreenTitle(title: String, showActionButton: Boolean = false) {
        val tb = toolbarBinding ?: return
        tb.screenTitle.text       = title
        tb.screenTitle.visibility = View.VISIBLE
        tb.imgLogo.visibility     = View.GONE
        tb.llTitleContainer.visibility = View.GONE
        tb.btnRightAction.visibility   = if (showActionButton) View.VISIBLE else View.GONE
    }

    /** Show logo + brand group; hide centered screen title. */
    fun hideScreenTitle(showActionButton: Boolean = true) {
        val tb = toolbarBinding ?: return
        tb.screenTitle.visibility      = View.GONE
        tb.imgLogo.visibility          = View.VISIBLE
        tb.llTitleContainer.visibility = View.VISIBLE
        tb.btnRightAction.visibility   = if (showActionButton) View.VISIBLE else View.GONE
    }

    // Kept for backward-compat but prefer configureToolbar()
    fun setRightActionText(text: String) { toolbarBinding?.txtActionText?.text = text }
    fun setRightActionIcon(resId: Int)   { toolbarBinding?.imgActionIcon?.setImageResource(resId) }

    /** Show/hide delete icon in toolbar and manage visibility of the right action button */
    fun setToolbarDeleteVisible(visible: Boolean) {
        val tb = toolbarBinding ?: return
        if (visible) {
            tb.btnToolbarDelete.visibility = View.GONE
            tb.btnRightAction.visibility = View.GONE
        } else {
            tb.btnToolbarDelete.visibility = View.GONE
            tb.btnRightAction.visibility = if (defaultShowRightAction) View.VISIBLE else View.GONE
            defaultRightActionText?.let { tb.txtActionText.text = it }
            defaultRightActionIcon?.let { tb.imgActionIcon.setImageResource(it) }
            tb.btnRightAction.setOnSafeClickListener { defaultRightActionClick() }
        }
    }

    // Default open hooks (override or use configureToolbar() lambdas)
    open fun onMenuClicked()       { showToast("Menu clicked", ToastType.INFO) }
    open fun onLogoClicked()       { }
    open fun onRightActionClicked(){ showToast("Action clicked", ToastType.INFO) }

    /** Clears focus and dismisses the soft keyboard. Call before showing any dialog. */
    fun hideKeyboard() {
        currentFocus?.let { focused ->
            focused.clearFocus()
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                    as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(focused.windowToken, 0)
        }
    }

    // ── Navigation Drawer (ViewBinding) ────────────────────────────────────────

    private fun bindDrawer() {
        drawerLayout = findViewById(R.id.drawerLayout) ?: return
        val panel    = findViewById<View>(R.id.navDrawerPanel) ?: return
        drawerBinding = NavDrawerBinding.bind(panel)
        val db = drawerBinding ?: return

        // Populate profile header from repository
        val repository = (application as? GarbaApplication)?.repository
        if (repository != null) {
            // ── Immediate fallback: read name/email straight from the Supabase
            //    auth session JWT — always available right after login, zero latency.
            val sessionName  = repository.getUserFullName()
            val sessionEmail = repository.getUserEmail()
            db.drawerUserName.text  = sessionName.takeIf  { it.isNotBlank() } ?: "Admin"
            db.drawerUserEmail.text = sessionEmail.takeIf { it.isNotBlank() } ?: ""

            // ── Live upgrade: once SyncManager caches the users row in Room,
            //    the Flow emits and we upgrade to the persisted value.
            lifecycleScope.launch {
                repository.userProfileFlow.collect { profile ->
                    if (profile != null) {
                        db.drawerUserName.text  = profile.fullName.takeIf { it.isNotBlank() } ?: sessionName.takeIf { it.isNotBlank() } ?: "Admin"
                        db.drawerUserEmail.text = profile.email.takeIf  { it.isNotBlank() } ?: sessionEmail
                    }
                }
            }
        }

        db.drawerItemDashboard.setOnSafeClickListener { closeDrawerThen { navigateToTab(DashboardActivity::class.java) } }
        db.drawerItemStudents.setOnSafeClickListener  { closeDrawerThen { navigateToTab(StudentListActivity::class.java) } }
        db.drawerItemBatches.setOnSafeClickListener   { closeDrawerThen { navigateToTab(BatchesActivity::class.java) } }
        db.drawerItemExport.setOnSafeClickListener    { closeDrawerThen { showExportCenterDialog() } }
        db.drawerItemFormat.setOnSafeClickListener {
            closeDrawerThen {
                showAdminVerificationDialog {
                    performFormatAllData()
                }
            }
        }
        db.drawerItemLogout.setOnSafeClickListener {
            closeDrawerThen {
                performLogout()
            }
        }
    }

    private var isLoggingOut = false

    private fun performLogout() {
        if (isLoggingOut) return
        showSimpleConfirmDialog(
            title = "Logout",
            message = "Are you sure you want to logout?",
            confirmButtonText = "Logout",
            confirmButtonColor = Color.parseColor("#FF2A6D"),
            iconResId = R.drawable.ic_warning,
            iconTint = Color.parseColor("#FFC107"),
            iconBgTint = Color.parseColor("#20FFC107")
        ) {
            executeLogoutProcess()
        }
    }

    private fun executeLogoutProcess() {
        if (isLoggingOut) return
        isLoggingOut = true
        showLoading("Logging out...")
        val repository = (application as GarbaApplication).repository
        lifecycleScope.launch {
            val result = repository.logout()
            hideLoading()
            result.fold(
                onSuccess = {
                    isLoggingOut = false
                    showToast("Logged out successfully!", ToastType.SUCCESS)
                    val intent = Intent(this@BaseActivity, LoginActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(intent)
                    finish()
                },
                onFailure = { error ->
                    isLoggingOut = false
                    showLogoutErrorDialog(error.message ?: "Unknown error occurred")
                }
            )
        }
    }

    private fun showLogoutErrorDialog(errorMessage: String) {
        showSimpleConfirmDialog(
            title = "Logout Failed",
            message = "Unable to sign out securely: $errorMessage. Would you like to try again?",
            confirmButtonText = "Retry",
            confirmButtonColor = Color.parseColor("#FF2A6D"),
            iconResId = R.drawable.ic_warning,
            iconTint = Color.parseColor("#E53935"),
            iconBgTint = Color.parseColor("#20E53935")
        ) {
            executeLogoutProcess()
        }
    }

    private var isFormatting = false

    private fun performFormatAllData() {
        if (isFormatting) return
        showSimpleConfirmDialog(
            title = "Format All Data",
            message = "This action will permanently delete ALL students and ALL batches from both Supabase and this device.\n\nThis operation cannot be undone.\n\nAre you sure you want to continue?",
            confirmButtonText = "Delete All",
            confirmButtonColor = Color.parseColor("#FF3B30"),
            iconResId = R.drawable.ic_warning,
            iconTint = Color.parseColor("#FF3B30"),
            iconBgTint = Color.parseColor("#20FF3B30")
        ) {
            executeFormatAllData()
        }
    }

    private fun executeFormatAllData() {
        if (isFormatting) return
        isFormatting = true
        showLoading("Formatting all data...")
        val repository = (application as GarbaApplication).repository
        lifecycleScope.launch {
            val result = repository.formatAllData()
            hideLoading()
            result.fold(
                onSuccess = {
                    isFormatting = false
                    showAlertDialog(
                        title = "Format Completed",
                        message = "All students and batches have been successfully removed from Supabase and the local device.",
                        buttonText = "OK",
                        buttonColor = Color.parseColor("#4CAF50"),
                        iconResId = R.drawable.ic_check,
                        iconTint = Color.parseColor("#4CAF50"),
                        iconBgTint = Color.parseColor("#204CAF50")
                    )
                },
                onFailure = { error ->
                    isFormatting = false
                    showFormatErrorDialog(error.message ?: "Unknown error occurred")
                }
            )
        }
    }

    private fun showFormatErrorDialog(errorMessage: String) {
        showSimpleConfirmDialog(
            title = "Format Failed",
            message = "Unable to delete data: $errorMessage. Would you like to retry?",
            confirmButtonText = "Retry",
            confirmButtonColor = Color.parseColor("#FF3B30"),
            iconResId = R.drawable.ic_warning,
            iconTint = Color.parseColor("#E53935"),
            iconBgTint = Color.parseColor("#20E53935")
        ) {
            executeFormatAllData()
        }
    }


    fun showAdminVerificationDialog(onSuccess: () -> Unit) {
        val dialog = android.app.Dialog(this)
        val dialogBinding = DialogAdminVerificationBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)

        dialog.setCancelable(false)
        dialog.setCanceledOnTouchOutside(false)

        val edtPassword = dialogBinding.edtAdminPassword
        val tilPassword = dialogBinding.tilAdminPassword

        edtPassword.requestFocus()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)

        edtPassword.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                tilPassword.error = null
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        val performVerification = {
            val enteredPassword = edtPassword.text?.toString()?.trim() ?: ""
            
            // Automatically hide keyboard when verification is triggered
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(edtPassword.windowToken, 0)

            if (enteredPassword.isEmpty()) {
                tilPassword.error = "Password is required"
                edtPassword.post {
                    edtPassword.requestFocus()
                    val immShow = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                    immShow.showSoftInput(edtPassword, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                }
            } else if (enteredPassword != SecurityConfig.ADMIN_PASSWORD) {
                // Shake the password field
                val animator = android.animation.ObjectAnimator.ofFloat(
                    tilPassword,
                    "translationX",
                    0f, 25f, -25f, 25f, -25f, 15f, -15f, 6f, -6f, 0f
                )
                animator.duration = 500
                animator.start()

                // Clear the password field
                edtPassword.setText("")

                // Show: Incorrect administrator password
                tilPassword.error = "Incorrect administrator password"
                
                edtPassword.post {
                    edtPassword.requestFocus()
                    val immShow = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                    immShow.showSoftInput(edtPassword, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                }
            } else {
                dialog.dismiss()
                onSuccess()
            }
        }

        dialogBinding.btnVerify.setOnSafeClickListener {
            performVerification()
        }

        dialogBinding.btnCancel.setOnSafeClickListener {
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(edtPassword.windowToken, 0)
            dialog.dismiss()
        }

        edtPassword.setOnEditorActionListener { _, actionId, event ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE ||
                (event != null && event.keyCode == android.view.KeyEvent.KEYCODE_ENTER && event.action == android.view.KeyEvent.ACTION_DOWN)) {
                performVerification()
                true
            } else {
                false
            }
        }

        ResponsiveDialogHelper.configureDialog(dialog)
        dialog.show()
    }

    fun showExportCenterDialog() {
        val dialog = android.app.Dialog(this)
        val dialogBinding = com.example.funkerzzzgarbagroup.databinding.DialogExportCenterBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)
        
        dialogBinding.cardExportExcel.setOnSafeClickListener {
            dialog.dismiss()
            startExportProcess("excel")
        }
        
        dialogBinding.cardExportPdf.setOnSafeClickListener {
            dialog.dismiss()
            startExportProcess("pdf")
        }
        
        dialogBinding.cardExportZip.setOnSafeClickListener {
            dialog.dismiss()
            startExportProcess("zip")
        }
        
        dialogBinding.btnCancel.setOnSafeClickListener {
            dialog.dismiss()
        }
        
        ResponsiveDialogHelper.configureDialog(dialog)
        dialog.show()
    }

    private fun startExportProcess(type: String) {
        showLoading("Verifying cache status...")
        val repository = (application as GarbaApplication).repository
        
        lifecycleScope.launch {
            try {
                // 1. Trigger smart sync
                val syncResult = repository.triggerSmartSync()
                if (syncResult.isFailure) {
                    hideLoading()
                    showExportSyncFailedDialog(type)
                    return@launch
                }
                
                // 2. Fetch sorted students and batches
                showLoading("Fetching students and batches...")
                val students = repository.getAllStudentsList()
                val batches = repository.getAllBatchesList()
                
                if (students.isEmpty()) {
                    hideLoading()
                    showToast("No students found to export.", ToastType.WARNING)
                    return@launch
                }
                
                // 3. Generate export file
                showLoading("Generating export file...")
                val bytes: ByteArray
                val fileName: String
                val mimeType: String
                
                when (type) {
                    "excel" -> {
                        bytes = ExportManager.generateExcel(this@BaseActivity, students, batches)
                        fileName = "FunkerzzzGarbaGroup-2026-Batches.xlsx"
                        mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                    }
                    "pdf" -> {
                        bytes = ExportManager.generatePdfReport(this@BaseActivity, students, batches)
                        fileName = "FunkerzzzGarbaGroup-2026-Batches.pdf"
                        mimeType = "application/pdf"
                    }
                    else -> {
                        showLoading("Generating ZIP Package (this may take a few moments)...")
                        bytes = ExportManager.generateZipPackage(this@BaseActivity, students, batches)
                        fileName = "FunkerzzzGarbaGroup-2026-Export.zip"
                        mimeType = "application/zip"
                    }
                }
                
                // 4. Save to Downloads
                showLoading("Saving to Downloads...")
                val savedUri = ExportManager.saveFileToDownloads(this@BaseActivity, bytes, fileName, mimeType)
                hideLoading()
                
                if (savedUri != null) {
                    showExportSuccessDialog(savedUri, fileName, mimeType)
                } else {
                    showToast("Failed to save export to downloads.", ToastType.ERROR)
                }
            } catch (e: Exception) {
                hideLoading()
                showToast("Export failed: ${e.localizedMessage}", ToastType.ERROR)
            }
        }
    }

    private fun showExportSyncFailedDialog(type: String) {
        val dialog = android.app.Dialog(this)
        val dialogBinding = com.example.funkerzzzgarbagroup.databinding.DialogDeleteConfirmBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)
        
        dialogBinding.dialogTitle.text = "Sync Failed"
        dialogBinding.dialogMessage.text = "Could not synchronize student data with the server. Please check your internet connection before exporting."
        dialogBinding.btnDelete.text = "Retry"
        dialogBinding.btnDelete.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FF2A6D"))
        
        dialogBinding.dialogIcon.setImageResource(R.drawable.ic_warning)
        dialogBinding.dialogIcon.imageTintList = ColorStateList.valueOf(Color.parseColor("#FFC107"))
        dialogBinding.dialogIconContainer.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#20FFC107"))
        
        dialogBinding.btnCancel.setOnSafeClickListener {
            dialog.dismiss()
        }
        
        dialogBinding.btnDelete.setOnSafeClickListener {
            dialog.dismiss()
            startExportProcess(type)
        }
        
        ResponsiveDialogHelper.configureDialog(dialog)
        dialog.show()
    }

    private fun showExportSuccessDialog(fileUri: Uri, fileName: String, mimeType: String) {
        val dialog = android.app.Dialog(this)
        val dialogBinding = com.example.funkerzzzgarbagroup.databinding.DialogExportSuccessBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)
        dialog.setCancelable(false)
        dialog.setCanceledOnTouchOutside(false)
        
        dialogBinding.dialogMessage.text = "$fileName has been exported to Downloads/FunkerzzzGarbaGroup folder."
        
        dialogBinding.btnOpenFolder.setOnSafeClickListener {
            dialog.dismiss()
            ExportManager.openDownloadsFolder(this)
        }
        
        dialogBinding.btnShare.setOnSafeClickListener {
            ExportManager.shareExportedFile(this, fileUri, mimeType)
        }
        
        dialogBinding.btnDone.setOnSafeClickListener {
            dialog.dismiss()
        }
        
        ResponsiveDialogHelper.configureDialog(dialog)
        dialog.show()
    }

    private fun closeDrawerThen(action: () -> Unit) {
        val drawer = drawerLayout ?: return
        if (drawer.isDrawerOpen(GravityCompat.START)) {
            drawer.closeDrawer(GravityCompat.START)
            drawer.postDelayed(action, 260)
        } else {
            action()
        }
    }

    /**
     * Highlight the active drawer item. Pass the same [TabIndex] used in [setupBottomNav].
     */
    protected fun setupDrawer(activeTab: Int) {
        val db = drawerBinding ?: return

        data class Entry(val item: View, val icon: AppCompatImageView, val label: AppCompatTextView, val dot: View, val tab: Int)

        val entries = listOf(
            Entry(db.drawerItemDashboard, db.iconDrawerDashboard, db.labelDrawerDashboard, db.dotDrawerDashboard, TabIndex.HOME),
            Entry(db.drawerItemStudents,  db.iconDrawerStudents,  db.labelDrawerStudents,  db.dotDrawerStudents,  TabIndex.STUDENTS),
            Entry(db.drawerItemBatches,   db.iconDrawerBatches,   db.labelDrawerBatches,   db.dotDrawerBatches,   TabIndex.BATCHES),
        )

        entries.forEach { e ->
            if (e.tab == activeTab) {
                e.item.setBackgroundResource(R.drawable.bg_drawer_item_active)
                e.icon.imageTintList = ColorStateList.valueOf(activeColor)
                e.label.setTextColor(activeColor)
                e.label.typeface = android.graphics.Typeface.create(e.label.typeface, android.graphics.Typeface.BOLD)
                e.dot.visibility = View.VISIBLE
                e.dot.backgroundTintList = ColorStateList.valueOf(activeColor)
            } else {
                e.item.setBackgroundResource(0)
                e.icon.imageTintList = ColorStateList.valueOf(inactiveColor)
                e.label.setTextColor(inactiveColor)
                e.label.setTypeface(e.label.typeface, android.graphics.Typeface.NORMAL)
                e.dot.visibility = View.GONE
            }
        }

        // If already on Dashboard, just close on tap
        if (activeTab == TabIndex.HOME) {
            db.drawerItemDashboard.setOnSafeClickListener {
                drawerLayout?.closeDrawer(GravityCompat.START)
            }
        }
    }

    // ── Bottom Navigation (SmoothBottomBar) ────────────────────────────────────

    private fun bindNavBar() {
        // SmoothBottomBar is the root view itself — bind directly without NavBottomBarBinding.
        smoothBottomBar = findViewById(R.id.bottomNavigation)
    }

    protected fun setupBottomNav(activeTab: Int) {
        currentTabIndex = activeTab
        val bar = smoothBottomBar ?: return

        // Move the indicator to the correct tab immediately (no animation on first render)
        bar.setSelectedItem(activeTab, animate = false)

        // Tab click callbacks — use position index matching TabIndex constants
        bar.onItemSelected = { position ->
            when (position) {
                TabIndex.HOME     -> if (currentTabIndex != TabIndex.HOME)     navigateToTab(DashboardActivity::class.java)
                TabIndex.STUDENTS -> if (currentTabIndex != TabIndex.STUDENTS) navigateToTab(StudentListActivity::class.java)
                TabIndex.BATCHES  -> if (currentTabIndex != TabIndex.BATCHES)  navigateToTab(BatchesActivity::class.java)
                TabIndex.SCAN     -> {
                    val intent = Intent(this, QRScannerActivity::class.java)
                    startActivity(intent)
                    // Re-sync the bar back to the real active tab since Scan is not a persistent tab
                    bar.post { bar.setSelectedItem(currentTabIndex) }
                }
            }
        }

        // Suppress re-selection handling (tap on already-active tab does nothing)
        bar.onItemReselected = { /* no-op */ }

        // Handle professional back-press behavior for bottom navigation tabs:
        // - On Home: exit the app cleanly.
        // - On other tabs: navigate back to Home (DashboardActivity) instead of returning to a previous tab.
        if (activeTab == TabIndex.HOME) {
            onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    finishAffinity()
                }
            })
        } else {
            onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    navigateToTab(DashboardActivity::class.java)
                }
            })
        }
    }

    protected fun runContentTransitionAnimation(forward: Boolean) {
        val root = findViewById<android.view.ViewGroup>(R.id.main) ?: return
        
        // Disable touch interaction/clickability on all child views during transition to prevent accidental clicks
        val clickableViews = mutableListOf<android.view.View>()
        fun disableClicks(view: android.view.View) {
            if (view.isClickable) {
                view.isClickable = false
                clickableViews.add(view)
            }
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) {
                    disableClicks(view.getChildAt(i))
                }
            }
        }
        disableClicks(root)
        
        val screenWidth = resources.displayMetrics.widthPixels.toFloat()
        // Slide in from right (forward) or left (backward)
        val startTranslationX = if (forward) screenWidth * 0.15f else -screenWidth * 0.15f
        
        val animators = mutableListOf<android.animation.Animator>()
        
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child.id == R.id.toolbarLayout || child.id == R.id.bottomNavigation) {
                continue
            }
            
            // Skip views that are not currently visible
            if (child.visibility != android.view.View.VISIBLE) {
                child.alpha = 1.0f // reset to default just in case
                continue
            }
            
            // Set initial state
            child.translationX = startTranslationX
            child.alpha = 0f
            
            val slideAnim = android.animation.ObjectAnimator.ofFloat(child, "translationX", startTranslationX, 0f).apply {
                duration = 230
                interpolator = android.view.animation.DecelerateInterpolator(1.8f)
            }
            
            val fadeAnim = android.animation.ObjectAnimator.ofFloat(child, "alpha", 0f, 1f).apply {
                duration = 200
                interpolator = android.view.animation.DecelerateInterpolator(1.5f)
            }
            
            animators.add(slideAnim)
            animators.add(fadeAnim)
        }
        
        if (animators.isNotEmpty()) {
            android.animation.AnimatorSet().apply {
                playTogether(animators)
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        // Restore clickability
                        clickableViews.forEach { it.isClickable = true }
                    }
                })
                start()
            }
        }
    }

    fun getCircularBitmap(bitmap: Bitmap): Bitmap {
        val size = minOf(bitmap.width, bitmap.height)

        // Center-crop the source to a square before clipping to circle
        val xOffset = (bitmap.width - size) / 2
        val yOffset = (bitmap.height - size) / 2
        val squareBitmap = Bitmap.createBitmap(bitmap, xOffset, yOffset, size, size)

        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        val paint = Paint().apply { isAntiAlias = true }
        val rect  = Rect(0, 0, size, size)
        val rectF = RectF(rect)

        canvas.drawARGB(0, 0, 0, 0)
        canvas.drawOval(rectF, paint)

        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(squareBitmap, rect, rect, paint)

        squareBitmap.recycle()
        return output
    }

    fun setCircularImage(path: String, imageView: android.widget.ImageView) {
        if (path.startsWith("http://") || path.startsWith("https://")) {
            lifecycleScope.launch(Dispatchers.Main) {
                try {
                    val cacheFileName = "img_cache_" + path.hashCode().toString() + ".png"
                    val cacheFile = java.io.File(cacheDir, cacheFileName)
                    
                    val bitmap = withContext(Dispatchers.IO) {
                        if (cacheFile.exists()) {
                            BitmapFactory.decodeFile(cacheFile.absolutePath)
                        } else {
                            try {
                                val url = java.net.URL(path)
                                val connection = url.openConnection() as java.net.HttpURLConnection
                                connection.doInput = true
                                connection.connect()
                                val input = connection.inputStream
                                val downloadedBitmap = BitmapFactory.decodeStream(input)
                                if (downloadedBitmap != null) {
                                    java.io.FileOutputStream(cacheFile).use { out ->
                                        downloadedBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                                    }
                                }
                                downloadedBitmap
                            } catch (e: Exception) {
                                e.printStackTrace()
                                null
                            }
                        }
                    }
                    if (bitmap != null) {
                        imageView.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                        val circularBitmap = getCircularBitmap(bitmap)
                        imageView.setImageBitmap(circularBitmap)
                    }
                } catch (e: java.lang.Exception) {
                    e.printStackTrace()
                }
            }
        } else {
            try {
                val bitmap = BitmapFactory.decodeFile(path)
                if (bitmap != null) {
                    imageView.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                    val circularBitmap = getCircularBitmap(bitmap)
                    imageView.setImageBitmap(circularBitmap)
                    bitmap.recycle()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    /**
     * Shows a beautiful unified custom overflow menu anchored to the clicked view.
     */
    fun showOverflowMenu(
        anchor: View,
        showIdCard: Boolean,
        firstOptionText: String = "View Details",
        firstOptionIconRes: Int = R.drawable.ic_profile,
        onAction: (action: String) -> Unit
    ) {
        val layoutInflater = android.view.LayoutInflater.from(this)
        val popupBinding = com.example.funkerzzzgarbagroup.databinding.PopupListMenuBinding.inflate(layoutInflater)
        
        val popupWindow = android.widget.PopupWindow(
            popupBinding.root,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            true // Focusable so it closes when clicked outside
        )

        // Customise first option
        popupBinding.txtViewDetailsLabel.text = firstOptionText
        popupBinding.imgViewDetailsIcon.setImageResource(firstOptionIconRes)
        
        // Setup options visibility
        if (!showIdCard) {
            popupBinding.menuViewIdCard.visibility = View.GONE
        }
        
        // Listeners
        popupBinding.menuViewDetails.setOnSafeClickListener {
            onAction("DETAILS")
            popupWindow.dismiss()
        }
        popupBinding.menuViewIdCard.setOnSafeClickListener {
            onAction("ID_CARD")
            popupWindow.dismiss()
        }
        popupBinding.menuEdit.setOnSafeClickListener {
            onAction("EDIT")
            popupWindow.dismiss()
        }
        popupBinding.menuDelete.setOnSafeClickListener {
            onAction("DELETE")
            popupWindow.dismiss()
        }
        
        // Set elegant elevation and background
        popupWindow.elevation = 16f
        popupWindow.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        
        // Align popup right-edge with the right-edge of the anchor
        popupWindow.showAsDropDown(anchor, 0, 0, android.view.Gravity.END)
    }

    /**
     * Shows a beautiful professional custom Delete Confirmation Dialog.
     */
    fun showDeleteConfirmationDialog(
        title: String = "Delete Confirmation",
        message: String = "Are you sure you want to delete this item? This action cannot be undone.",
        confirmButtonText: String = "Delete",
        confirmButtonColor: Int = Color.parseColor("#FF3B30"),
        iconResId: Int = R.drawable.ic_delete,
        iconTint: Int = Color.parseColor("#FF3B30"),
        iconBgTint: Int = Color.parseColor("#20FF3B30"),
        onConfirm: suspend () -> Unit
    ) {
        val dialog = android.app.Dialog(this)
        val dialogBinding = com.example.funkerzzzgarbagroup.databinding.DialogDeleteConfirmBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)

        dialogBinding.dialogTitle.text = title
        dialogBinding.dialogMessage.text = message
        dialogBinding.btnDelete.text = confirmButtonText
        dialogBinding.btnDelete.backgroundTintList = ColorStateList.valueOf(confirmButtonColor)
        
        dialogBinding.dialogIcon.setImageResource(iconResId)
        dialogBinding.dialogIcon.imageTintList = ColorStateList.valueOf(iconTint)
        dialogBinding.dialogIconContainer.backgroundTintList = ColorStateList.valueOf(iconBgTint)

        dialogBinding.btnCancel.setOnSafeClickListener {
            dialog.dismiss()
        }

        dialogBinding.btnDelete.setOnSafeClickListener {
            // Disable buttons to prevent double-clicks
            dialogBinding.btnDelete.isEnabled = false
            dialogBinding.btnCancel.isEnabled = false
            dialog.setCancelable(false)
            dialog.setCanceledOnTouchOutside(false)

            // Show loading spinner
            dialogBinding.dialogProgressBar.visibility = View.VISIBLE
            dialogBinding.buttonsContainer.visibility = View.INVISIBLE

            // Perform deletion in coroutine scope
            lifecycleScope.launch {
                try {
                    onConfirm()
                } catch (e: Exception) {
                    showToast("Error: ${e.localizedMessage}", ToastType.ERROR)
                } finally {
                    dialog.dismiss()
                }
            }
        }

        ResponsiveDialogHelper.configureDialog(dialog)
        dialog.show()
    }

    /**
     * Shows a simple custom confirmation dialog (e.g. discard changes confirmation).
     */
    fun showSimpleConfirmDialog(
        title: String,
        message: String,
        confirmButtonText: String = "Confirm",
        confirmButtonColor: Int = Color.parseColor("#FF3B30"),
        iconResId: Int = R.drawable.ic_warning,
        iconTint: Int = Color.parseColor("#FFC107"),
        iconBgTint: Int = Color.parseColor("#20FFC107"),
        onConfirm: () -> Unit
    ) {
        val dialog = android.app.Dialog(this)
        val dialogBinding = com.example.funkerzzzgarbagroup.databinding.DialogDeleteConfirmBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)

        dialogBinding.dialogTitle.text = title
        dialogBinding.dialogMessage.text = message
        dialogBinding.btnDelete.text = confirmButtonText
        dialogBinding.btnDelete.backgroundTintList = ColorStateList.valueOf(confirmButtonColor)
        
        dialogBinding.dialogIcon.setImageResource(iconResId)
        dialogBinding.dialogIcon.imageTintList = ColorStateList.valueOf(iconTint)
        dialogBinding.dialogIconContainer.backgroundTintList = ColorStateList.valueOf(iconBgTint)

        dialogBinding.btnCancel.setOnSafeClickListener {
            dialog.dismiss()
        }

        dialogBinding.btnDelete.setOnSafeClickListener {
            onConfirm()
            dialog.dismiss()
        }

        ResponsiveDialogHelper.configureDialog(dialog)
        dialog.show()
    }

    /**
     * Shows a beautiful professional custom Info/Alert Dialog with a single OK button.
     */
    fun showAlertDialog(
        title: String,
        message: String,
        buttonText: String = "OK",
        buttonColor: Int = Color.parseColor("#FF2A6D"),
        iconResId: Int = R.drawable.ic_warning,
        iconTint: Int = Color.parseColor("#FFC107"),
        iconBgTint: Int = Color.parseColor("#20FFC107"),
        onDismiss: (() -> Unit)? = null
    ) {
        val dialog = android.app.Dialog(this)
        val dialogBinding = com.example.funkerzzzgarbagroup.databinding.DialogDeleteConfirmBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)

        dialogBinding.dialogTitle.text = title
        dialogBinding.dialogMessage.text = message
        dialogBinding.btnDelete.text = buttonText
        dialogBinding.btnDelete.backgroundTintList = ColorStateList.valueOf(buttonColor)
        
        dialogBinding.dialogIcon.setImageResource(iconResId)
        dialogBinding.dialogIcon.imageTintList = ColorStateList.valueOf(iconTint)
        dialogBinding.dialogIconContainer.backgroundTintList = ColorStateList.valueOf(iconBgTint)

        dialogBinding.btnCancel.visibility = android.view.View.GONE

        dialogBinding.btnDelete.setOnSafeClickListener {
            dialog.dismiss()
            onDismiss?.invoke()
        }

        ResponsiveDialogHelper.configureDialog(dialog)
        dialog.show()
    }

    /**
     * Shows a clean list selection dialog with optional single-choice confirmation.
     */
    fun showCustomSelectDialog(
        title: String,
        items: List<String>,
        checkedIndex: Int = -1,
        isSingleChoice: Boolean = false,
        widthPercent: Double = 0.90,
        onSelected: (Int) -> Unit
    ) {
        val dialog = android.app.Dialog(this)
        val dialogBinding = com.example.funkerzzzgarbagroup.databinding.DialogCustomSelectBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)

        dialogBinding.dialogSelectTitle.text = title

        var selectedIndex = checkedIndex

        // If single choice, we show the confirm/cancel actions, otherwise selection is immediate
        if (isSingleChoice) {
            dialogBinding.dividerLine.visibility = View.VISIBLE
            dialogBinding.actionButtonsContainer.visibility = View.VISIBLE
        }

        val container = dialogBinding.listContainer
        container.removeAllViews()

        val rowViews = mutableListOf<com.example.funkerzzzgarbagroup.databinding.ItemDialogSelectRowBinding>()

        items.forEachIndexed { index, itemText ->
            val rowBinding = com.example.funkerzzzgarbagroup.databinding.ItemDialogSelectRowBinding.inflate(layoutInflater, container, false)
            rowBinding.txtItemName.text = itemText
            
            if (isSingleChoice) {
                rowBinding.checkBox.visibility = View.VISIBLE
                rowBinding.checkBox.isChecked = (index == selectedIndex)
            }

            rowBinding.root.setOnSafeClickListener {
                if (isSingleChoice) {
                    selectedIndex = index
                    rowViews.forEachIndexed { i, rb ->
                        rb.checkBox.isChecked = (i == selectedIndex)
                    }
                } else {
                    onSelected(index)
                    dialog.dismiss()
                }
            }

            rowViews.add(rowBinding)
            container.addView(rowBinding.root)
        }

        dialogBinding.btnSelectCancel.setOnSafeClickListener {
            dialog.dismiss()
        }

        dialogBinding.btnSelectConfirm.setOnSafeClickListener {
            if (selectedIndex >= 0 && selectedIndex < items.size) {
                onSelected(selectedIndex)
            }
            dialog.dismiss()
        }

        ResponsiveDialogHelper.configureDialog(dialog, widthPercent)
        dialog.show()
    }

}
