package com.example.funkerzzzgarbagroup

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.example.funkerzzzgarbagroup.data.entity.Batch
import com.example.funkerzzzgarbagroup.databinding.ActivityAddBatchBinding
import kotlinx.coroutines.launch

class AddBatchActivity : BaseActivity() {

    private lateinit var binding: ActivityAddBatchBinding

    private val batchTimeSlots = arrayOf(
        "05:00 PM - 06:00 PM",
        "06:00 PM - 07:00 PM",
        "07:00 PM - 08:00 PM",
        "08:00 PM - 09:00 PM",
        "09:00 PM - 10:00 PM",
        "10:00 PM - 11:00 PM"
    )

    private var selectedBatchTime: String? = null
    private var isTimeSlotError = false

    private var batchId = -1L
    private var editingBatch: Batch? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAddBatchBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val repository = (application as GarbaApplication).repository
        batchId = intent.getLongExtra("BATCH_ID", -1L)

        // Toolbar — back arrow, no right button
        val screenTitle = if (batchId != -1L) "Edit Batch" else "Add Batch"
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

        if (batchId != -1L) {
            lifecycleScope.launch {
                val batch = (application as GarbaApplication).repository.getBatchById(batchId)
                if (batch != null) {
                    editingBatch = batch
                    binding.edtBatchName.setText(batch.batchName)
                    selectedBatchTime = batch.batchTime
                    updateTimeSlotUI(batch.batchTime)
                }
            }
        }

        setupListeners()
    }


    // ── Listeners ──────────────────────────────────────────────────────────────

    private fun setupListeners() {

        // Clear batch name error on typing
        binding.edtBatchName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!s.isNullOrEmpty()) clearBatchNameError()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        // Time slot dropdown
        binding.dropdownBatchTime.setOnSafeClickListener {
            hideKeyboard()
            showTimeSlotDialog()
        }

        // Save
        binding.btnSaveBatch.setOnSafeClickListener {
            if (validateForm()) saveBatch()
        }

        // Cancel
        binding.btnCancel.setOnSafeClickListener {
            handleBackPress()
        }
    }

    // ── Time Slot Dialog ───────────────────────────────────────────────────────

    private fun showTimeSlotDialog() {
        val itemsList = batchTimeSlots.toList() + "Add new batch time"
        val checkedIndex = if (selectedBatchTime == null) {
            -1
        } else {
            val idx = batchTimeSlots.indexOf(selectedBatchTime)
            if (idx != -1) idx else batchTimeSlots.size
        }

        showCustomSelectDialog(
            title = "Select Batch Time",
            items = itemsList,
            checkedIndex = checkedIndex,
            isSingleChoice = true,
            widthPercent = 0.82
        ) { index ->
            if (index >= 0) {
                if (index < batchTimeSlots.size) {
                    val selectedTime = batchTimeSlots[index]
                    selectedBatchTime = selectedTime
                    updateTimeSlotUI(selectedTime)
                } else {
                    showCustomTimePicker()
                }
            }
        }
    }

    private fun showCustomTimePicker() {
        val calendar = java.util.Calendar.getInstance()
        var startHour = calendar.get(java.util.Calendar.HOUR_OF_DAY)
        var startMinute = calendar.get(java.util.Calendar.MINUTE)
        var endHour = (startHour + 1) % 24
        var endMinute = startMinute

        // Try parsing existing time range if format is correct: "05:00 PM - 06:00 PM"
        selectedBatchTime?.let { range ->
            val parts = range.split(" - ")
            if (parts.size == 2) {
                parseTime(parts[0])?.let { (h, m) ->
                    startHour = h
                    startMinute = m
                }
                parseTime(parts[1])?.let { (h, m) ->
                    endHour = h
                    endMinute = m
                }
            }
        }

        MaterialPickerHelper.showTimePicker(
            supportFragmentManager,
            "Select Start Time",
            startHour,
            startMinute
        ) { selStartHour, selStartMinute ->
            val startFormatted = formatTime12Hour(selStartHour, selStartMinute)
            
            // Default end hour to start hour + 1 if not previously parsed/matched
            val defaultEndHour = (selStartHour + 1) % 24
            val initialEndHour = if (selectedBatchTime != null) endHour else defaultEndHour
            val initialEndMinute = if (selectedBatchTime != null) endMinute else selStartMinute

            MaterialPickerHelper.showTimePicker(
                supportFragmentManager,
                "Select End Time",
                initialEndHour,
                initialEndMinute
            ) { selEndHour, selEndMinute ->
                val endFormatted = formatTime12Hour(selEndHour, selEndMinute)
                val fullTimeRange = "$startFormatted - $endFormatted"
                selectedBatchTime = fullTimeRange
                updateTimeSlotUI(fullTimeRange)
            }
        }
    }

    private fun parseTime(timeStr: String): Pair<Int, Int>? {
        try {
            val trimmed = timeStr.trim()
            val amPm = if (trimmed.endsWith("PM", ignoreCase = true)) "PM" else "AM"
            val timeWithoutAmPm = trimmed.substring(0, trimmed.length - 2).trim()
            val parts = timeWithoutAmPm.split(":")
            if (parts.size == 2) {
                var hour = parts[0].toInt()
                val minute = parts[1].toInt()
                if (amPm == "PM" && hour < 12) hour += 12
                if (amPm == "AM" && hour == 12) hour = 0
                return Pair(hour, minute)
            }
        } catch (e: Exception) {
            // Ignore parse errors
        }
        return null
    }

    private fun formatTime12Hour(hourOfDay: Int, minute: Int): String {
        val amPm = if (hourOfDay >= 12) "PM" else "AM"
        val hour = when {
            hourOfDay == 0 -> 12
            hourOfDay > 12 -> hourOfDay - 12
            else -> hourOfDay
        }
        return String.format(java.util.Locale.US, "%02d:%02d %s", hour, minute, amPm)
    }

    /** Update dropdown row to show selected state */
    private fun updateTimeSlotUI(time: String) {
        binding.txtBatchTimeSelected.text = time
        binding.txtBatchTimeSelected.setTextColor(Color.WHITE)

        // Clear error state if it was set
        if (isTimeSlotError) {
            binding.dropdownBatchTime.backgroundTintList = null
            binding.txtErrorBatchTime.visibility = View.GONE
            isTimeSlotError = false
        }
    }

    // ── Validation ─────────────────────────────────────────────────────────────

    private fun validateForm(): Boolean {
        var isValid = true

        // Batch Name
        val name = binding.edtBatchName.text.toString().trim()
        when {
            name.isEmpty() -> {
                showBatchNameError("Batch name is required")
                isValid = false
            }
            name.length < 3 -> {
                showBatchNameError("Batch name must be at least 3 characters")
                isValid = false
            }
            name.length > 50 -> {
                showBatchNameError("Batch name cannot exceed 50 characters")
                isValid = false
            }
        }

        // Batch Time
        if (selectedBatchTime.isNullOrEmpty()) {
            showTimeSlotError("Please select a batch time slot")
            isValid = false
        }

        return isValid
    }

    private fun showBatchNameError(message: String) {
        binding.txtErrorBatchName.text = message
        binding.txtErrorBatchName.visibility = View.VISIBLE
        binding.inputContainerBatchName.backgroundTintList =
            ColorStateList.valueOf(Color.parseColor("#40FF5757"))
        binding.edtBatchName.requestFocus()
    }

    private fun clearBatchNameError() {
        binding.txtErrorBatchName.visibility = View.GONE
        binding.inputContainerBatchName.backgroundTintList = null
    }

    private fun showTimeSlotError(message: String) {
        isTimeSlotError = true
        binding.txtErrorBatchTime.text = message
        binding.txtErrorBatchTime.visibility = View.VISIBLE
        binding.dropdownBatchTime.backgroundTintList =
            ColorStateList.valueOf(Color.parseColor("#40FF5757"))
    }

    // ── Save Logic ─────────────────────────────────────────────────────────────

    private fun saveBatch() {
        val batchName = binding.edtBatchName.text.toString().trim()
        val batchTime = selectedBatchTime ?: ""

        // Disable button to prevent double tap
        binding.btnSaveBatch.isClickable = false
        showLoading("Saving...")

        // Save/Update in Room DB via Repository
        val repository = (application as GarbaApplication).repository
        lifecycleScope.launch {
            try {
                if (editingBatch != null) {
                    val updatedBatch = editingBatch!!.copy(
                        batchName = batchName,
                        batchTime = batchTime,
                        updatedAt = System.currentTimeMillis()
                    )
                    repository.updateBatch(updatedBatch)
                    hideLoading()
                    showToast("Batch updated successfully!", ToastType.SUCCESS)
                } else {
                    repository.insertBatch(
                        Batch(
                            batchName = batchName,
                            batchTime = batchTime,
                            createdAt = System.currentTimeMillis(),
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                    hideLoading()
                    showToast("Batch \"$batchName\" created successfully!", ToastType.SUCCESS)
                }
                finish()
            } catch (e: Exception) {
                hideLoading()
                showToast("Error saving batch: ${e.localizedMessage}", ToastType.ERROR)
                binding.btnSaveBatch.isClickable = true
            }
        }
    }


    // ── Back Press ─────────────────────────────────────────────────────────────

    private fun handleBackPress() {
        val hasData = binding.edtBatchName.text.toString().isNotEmpty()
                || selectedBatchTime != null

        if (hasData) {
            showSimpleConfirmDialog(
                title = "Discard Changes?",
                message = "You have unsaved changes. Are you sure you want to go back?",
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
