package com.example.funkerzzzgarbagroup

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.funkerzzzgarbagroup.data.entity.Student
import androidx.activity.OnBackPressedCallback
import com.example.funkerzzzgarbagroup.databinding.ActivityStudentListBinding
import com.example.funkerzzzgarbagroup.databinding.ItemStudentRowBinding
import kotlinx.coroutines.launch
import java.util.Locale

class StudentListActivity : BaseActivity() {

    private lateinit var binding: ActivityStudentListBinding
    private var fullStudentsList = listOf<Student>()
    private lateinit var studentAdapter: StudentAdapter
    private var filterBatchId: Long = -1L

    // Selection Mode Fields
    private val selectedStudentIds = mutableSetOf<Long>()
    private var isSelectionMode = false
    private lateinit var backCallback: OnBackPressedCallback

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStudentListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Smart Sync on launch
        lifecycleScope.launch {
            val repository = (application as GarbaApplication).repository
            val hasCache = repository.hasCache()
            if (!hasCache) {
                showLoading("Fetching initial data...")
                repository.triggerSmartSync()
                hideLoading()
            } else {
                launch {
                    repository.triggerSmartSync()
                }
            }
        }

        val filterBatchName = intent.getStringExtra("BATCH_NAME")
        filterBatchId = intent.getLongExtra("BATCH_ID", -1L)

        // 1. Configure toolbar — back arrow + Add Student right button
        configureToolbar(
            showDrawer         = false,
            onMenuClick        = { onBackPressedDispatcher.onBackPressed() },
            showRightAction    = true,
            rightActionText    = "Add Student",
            rightActionIcon    = R.drawable.ic_person_add,
            onRightActionClick = { openAddStudent() }
        )
        
        if (filterBatchId != -1L) {
            binding.toolbarLayout.txtTitle.text = filterBatchName ?: "Batch Students"
            binding.toolbarLayout.txtSubtitle.visibility = View.VISIBLE
            binding.toolbarLayout.txtSubtitle.text = "Students List"
        } else {
            binding.toolbarLayout.txtTitle.text = "Students List"
            binding.toolbarLayout.txtSubtitle.visibility = View.GONE
        }

        // Initialize back callback for selection mode
        backCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                if (isSelectionMode) {
                    clearSelection()
                }
            }
        }
        onBackPressedDispatcher.addCallback(this, backCallback)

        // Setup Select All checkbox listener
        setupSelectAllListener()

        // 2. Setup RecyclerView
        binding.rvStudents.layoutManager = LinearLayoutManager(this)
        studentAdapter = StudentAdapter(
            hideBatchTime = (filterBatchId != -1L),
            selectedIds = selectedStudentIds,
            isSelectionMode = false,
            onItemClick = { student ->
                if (isSelectionMode) {
                    toggleStudentSelection(student)
                } else {
                    val intent = Intent(this, StudentDetailActivity::class.java).apply {
                        putExtra("STUDENT_ID", student.id)
                    }
                    startActivity(intent)
                }
            },
            onItemLongClick = { student ->
                toggleStudentSelection(student)
            },
            onMenuClick = { anchorView, student ->
                if (!isSelectionMode) {
                    showOverflowMenu(anchorView, showIdCard = true) { action ->
                        when (action) {
                            "DETAILS" -> {
                                val intent = Intent(this, StudentDetailActivity::class.java).apply {
                                    putExtra("STUDENT_ID", student.id)
                                }
                                startActivity(intent)
                            }
                            "ID_CARD" -> {
                                val intent = Intent(this, StudentIdCardActivity::class.java).apply {
                                    putExtra("STUDENT_ID", student.id)
                                }
                                startActivity(intent)
                            }
                            "EDIT" -> {
                                val intent = Intent(this, AddStudentActivity::class.java).apply {
                                    putExtra("STUDENT_ID", student.id)
                                }
                                startActivity(intent)
                            }
                            "DELETE" -> {
                                showDeleteConfirmationDialog(
                                    title = "Delete Student",
                                    message = "Are you sure you want to delete ${student.studentName}? This action cannot be undone."
                                ) {
                                    showLoading("Deleting...")
                                    lifecycleScope.launch {
                                        try {
                                            (application as GarbaApplication).repository.deleteStudent(student)
                                            hideLoading()
                                            showToast("Student deleted successfully", ToastType.SUCCESS)
                                        } catch (e: Exception) {
                                            hideLoading()
                                            showToast("Error deleting student: ${e.localizedMessage}", ToastType.ERROR)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        )
        binding.rvStudents.adapter = studentAdapter

        // 3. Observe Room DB real-time data
        val repository = (application as GarbaApplication).repository
        lifecycleScope.launch {
            repository.allStudents.collect { students ->
                fullStudentsList = students
                filterStudents(binding.edtSearch.text?.toString() ?: "")
            }
        }

        // 4. Setup FAB button
        binding.btnFloatingAdd.setOnSafeClickListener {
            if (!isSelectionMode) {
                openAddStudent()
            }
        }

        // 5. Search filtering
        binding.edtSearch.doAfterTextChanged { text ->
            filterStudents(text?.toString() ?: "")
        }

        // Bottom navigation — BaseActivity handles all tab wiring & active highlight
        setupBottomNav(TabIndex.STUDENTS)

        // Setup SwipeRefreshLayout
        binding.swipeRefreshLayout.setOnRefreshListener {
            lifecycleScope.launch {
                val result = (application as GarbaApplication).repository.triggerSmartSync()
                binding.swipeRefreshLayout.isRefreshing = false
                result.fold(
                    onSuccess = { syncResult ->
                        if (syncResult == com.example.funkerzzzgarbagroup.data.sync.SmartSyncResult.ALREADY_UP_TO_DATE) {
                            showToast("Already up to date.", ToastType.SUCCESS)
                        } else {
                            showToast("Data refreshed successfully!", ToastType.SUCCESS)
                        }
                    },
                    onFailure = { error ->
                        showToast("Unable to refresh. Please check your internet connection.", ToastType.ERROR)
                    }
                )
            }
        }

        // Stagger list entry animations (only if not navigating between tabs which runs its own transition)
        if (!intent.hasExtra("EXTRA_SOURCE_TAB_INDEX")) {
            animateEntrance()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        filterBatchId = intent.getLongExtra("BATCH_ID", -1L)
        val filterBatchName = intent.getStringExtra("BATCH_NAME")

        if (filterBatchId != -1L) {
            binding.toolbarLayout.txtTitle.text = filterBatchName ?: "Batch Students"
            binding.toolbarLayout.txtSubtitle.visibility = View.VISIBLE
            binding.toolbarLayout.txtSubtitle.text = "Students List"
        } else {
            binding.toolbarLayout.txtTitle.text = "Students List"
            binding.toolbarLayout.txtSubtitle.visibility = View.GONE
        }

        // Refresh adapter's hideBatchTime flag based on the new batch filter
        studentAdapter.hideBatchTime = (filterBatchId != -1L)

        // Refresh filtering and clear selection
        filterStudents(binding.edtSearch.text?.toString() ?: "")
        clearSelection()
    }

    private fun openAddStudent() {
        startActivity(Intent(this, AddStudentActivity::class.java))
    }

    private fun filterStudents(query: String) {
        val sourceList = if (filterBatchId != -1L) {
            fullStudentsList.filter { it.batchId == filterBatchId }
        } else {
            fullStudentsList
        }

        val filteredList = if (query.isEmpty()) {
            sourceList
        } else {
            val lowerQuery = query.lowercase(Locale.getDefault())
            sourceList.filter {
                it.studentName.lowercase(Locale.getDefault()).contains(lowerQuery) ||
                it.mobileNumber.contains(lowerQuery)
            }
        }
        
        studentAdapter.submitList(filteredList) {
            updateSelectionUI()
            updateStudentCount(filteredList.size)

            // Handle empty state visibility
            if (filteredList.isEmpty()) {
                binding.rvStudents.visibility = View.GONE
                binding.tvNoStudents.visibility = View.VISIBLE
            } else {
                binding.rvStudents.visibility = View.VISIBLE
                binding.tvNoStudents.visibility = View.GONE
            }
        }
    }

    private fun updateStudentCount(size: Int) {
        binding.txtRegisteredCount.text = "$size Registered Students"
    }

    private fun toggleStudentSelection(student: Student) {
        val id = student.id
        if (selectedStudentIds.contains(id)) {
            selectedStudentIds.remove(id)
        } else {
            selectedStudentIds.add(id)
        }
        updateSelectionUI()
    }

    private fun updateSelectionUI() {
        val totalCount = studentAdapter.currentList.size
        val visibleIds = studentAdapter.currentList.map { it.id }.toSet()
        val selectedCount = selectedStudentIds.filter { visibleIds.contains(it) }.size

        binding.selectionInfoBar.visibility = if (totalCount == 0) View.GONE else View.VISIBLE
        binding.txtSelectionCount.text = "($selectedCount/$totalCount) Selected"

        // Prevent event loops when setting checked state programmatically
        binding.cbSelectAll.setOnCheckedChangeListener(null)
        binding.cbSelectAll.isChecked = (selectedCount == totalCount && totalCount > 0)
        setupSelectAllListener()

        if (selectedCount > 0) {
            isSelectionMode = true
            binding.swipeRefreshLayout.isEnabled = false
            studentAdapter.isSelectionMode = true
            backCallback.isEnabled = true
            setToolbarDeleteVisible(true)

            binding.btnFloatingAdd.visibility = View.GONE
            binding.btnDeleteSelected.visibility = View.VISIBLE
            binding.btnDeleteSelected.setOnSafeClickListener {
                val selectedCountForAction = selectedStudentIds.size
                showDeleteConfirmationDialog(
                    title = "Delete Students",
                    message = "Are you sure you want to delete the $selectedCountForAction selected students? This action cannot be undone."
                ) {
                    showLoading("Deleting...")
                    lifecycleScope.launch {
                        try {
                            val repository = (application as GarbaApplication).repository
                            val studentsToDelete = fullStudentsList.filter { selectedStudentIds.contains(it.id) }
                            studentsToDelete.forEach {
                                repository.deleteStudent(it)
                            }
                            hideLoading()
                            runOnUiThread {
                                showToast("$selectedCountForAction students deleted successfully", ToastType.SUCCESS)
                                clearSelection()
                            }
                        } catch (e: Exception) {
                            hideLoading()
                            runOnUiThread {
                                showToast("Error deleting students: ${e.localizedMessage}", ToastType.ERROR)
                            }
                        }
                    }
                }
            }
        } else {
            isSelectionMode = false
            binding.swipeRefreshLayout.isEnabled = true
            studentAdapter.isSelectionMode = false
            backCallback.isEnabled = false
            setToolbarDeleteVisible(false)
            binding.btnFloatingAdd.visibility = View.VISIBLE
            binding.btnDeleteSelected.visibility = View.GONE
            binding.btnDeleteSelected.setOnClickListener(null)
        }
        studentAdapter.notifyDataSetChanged()
    }

    private fun clearSelection() {
        selectedStudentIds.clear()
        isSelectionMode = false
        studentAdapter.isSelectionMode = false
        backCallback.isEnabled = false

        setToolbarDeleteVisible(false)
        binding.btnFloatingAdd.visibility = View.VISIBLE
        binding.btnDeleteSelected.visibility = View.GONE
        binding.btnDeleteSelected.setOnClickListener(null)
        
        // Update selection UI fields immediately
        val totalCount = studentAdapter.currentList.size
        binding.selectionInfoBar.visibility = if (totalCount == 0) View.GONE else View.VISIBLE
        binding.txtSelectionCount.text = "(0/$totalCount) Selected"
        binding.cbSelectAll.setOnCheckedChangeListener(null)
        binding.cbSelectAll.isChecked = false
        setupSelectAllListener()

        studentAdapter.notifyDataSetChanged()
    }

    private fun setupSelectAllListener() {
        binding.cbSelectAll.setOnCheckedChangeListener { _, isChecked ->
            val visibleIds = studentAdapter.currentList.map { it.id }
            if (isChecked) {
                selectedStudentIds.addAll(visibleIds)
            } else {
                selectedStudentIds.removeAll(visibleIds.toSet())
            }
            updateSelectionUI()
        }
    }



    private fun animateEntrance() {
        val interpolator = DecelerateInterpolator(2f)
        val duration = 280L
        val stagger = 40L
        val yOffset = 18f

        val views = listOfNotNull(
            binding.txtRegisteredCount,
            binding.searchRow,
            binding.rvStudents,
            binding.tvNoStudents
        )

        views.forEachIndexed { index, view ->
            view.alpha = 0f
            view.translationY = yOffset
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(duration)
                .setStartDelay(index * stagger)
                .setInterpolator(interpolator)
                .start()
        }
    }
}

class StudentDiffCallback : androidx.recyclerview.widget.DiffUtil.ItemCallback<Student>() {
    override fun areItemsTheSame(oldItem: Student, newItem: Student): Boolean {
        return oldItem.id == newItem.id
    }

    override fun areContentsTheSame(oldItem: Student, newItem: Student): Boolean {
        return oldItem == newItem
    }
}

class StudentAdapter(
    var hideBatchTime: Boolean = false,
    val selectedIds: Set<Long>,
    var isSelectionMode: Boolean = false,
    private val onItemClick: (Student) -> Unit,
    private val onItemLongClick: (Student) -> Unit,
    private val onMenuClick: (View, Student) -> Unit
) : androidx.recyclerview.widget.ListAdapter<Student, StudentAdapter.StudentViewHolder>(StudentDiffCallback()) {
 
    class StudentViewHolder(val binding: ItemStudentRowBinding) : RecyclerView.ViewHolder(binding.root)
 
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StudentViewHolder {
        val binding = ItemStudentRowBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return StudentViewHolder(binding)
    }
 
    override fun onBindViewHolder(holder: StudentViewHolder, position: Int) {
        val item = getItem(position)
        holder.binding.txtStudentName.text = item.studentName
        holder.binding.txtStudentPhone.text = item.mobileNumber
 
        // Staggered colors
        val colors = listOf("#00B0FF", "#FF6D00", "#4CAF50", "#9C27B0", "#FF2A6D", "#3F51B5")
        val themeColor = Color.parseColor(colors[position % colors.size])
 
        // Highlight card when selected
        val isSelected = selectedIds.contains(item.id)
        val itemBackground = holder.itemView.background as? GradientDrawable
        itemBackground?.let {
            val drawable = it.mutate() as GradientDrawable
            if (isSelected) {
                drawable.setColor(Color.parseColor("#22FF2A6D")) // Tinted background
                val strokeWidth = (1.5f * holder.itemView.context.resources.displayMetrics.density).toInt()
                drawable.setStroke(strokeWidth, Color.parseColor("#FF2A6D")) // Accent border
            } else {
                drawable.setColor(Color.parseColor("#15FFFFFF"))
                val strokeWidth = (1f * holder.itemView.context.resources.displayMetrics.density).toInt()
                drawable.setStroke(strokeWidth, Color.parseColor("#25FFFFFF"))
            }
        }
 
        // Set row round checkbox checked/unchecked
        holder.binding.rowCheckbox.isChecked = isSelected
 
        // Menu is always visible
        holder.binding.btnMenu.visibility = View.VISIBLE
 
        // Avatar — reset immediately on every bind so recycled ViewHolders never
        // show a previous student's image, even for a single frame.
        holder.binding.imgAvatar.setImageResource(R.drawable.ic_profile)
        val density = holder.itemView.context.resources.displayMetrics.density
        val iconSize = (18f * density).toInt()
        holder.binding.imgAvatar.layoutParams.width = iconSize
        holder.binding.imgAvatar.layoutParams.height = iconSize
        holder.binding.imgAvatar.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        holder.binding.imgAvatar.imageTintList = ColorStateList.valueOf(Color.WHITE)
        holder.binding.avatarContainer.clipToOutline = false

        // Tag the ImageView with the expected path. If a previous async load fires
        // late for a different item, setCircularImage will write into the view but
        // the tag will no longer match — onViewRecycled ensures cleanup on scroll.
        val profilePath = item.profileImage
        holder.binding.imgAvatar.tag = profilePath

        // Avatar is always showing standard profile image or student photo
        holder.binding.avatarContainer.backgroundTintList = ColorStateList.valueOf(themeColor)
        if (!item.profileImage.isNullOrEmpty() &&
            (item.profileImage.startsWith("http") || java.io.File(item.profileImage).exists())
        ) {
            val baseActivity = holder.itemView.context as? BaseActivity
            if (baseActivity != null) {
                baseActivity.setCircularImage(item.profileImage, holder.binding.imgAvatar)
            } else {
                holder.binding.imgAvatar.setImageURI(android.net.Uri.parse(item.profileImage))
            }
            holder.binding.imgAvatar.layoutParams.width = ViewGroup.LayoutParams.MATCH_PARENT
            holder.binding.imgAvatar.layoutParams.height = ViewGroup.LayoutParams.MATCH_PARENT
            holder.binding.imgAvatar.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            holder.binding.imgAvatar.imageTintList = null
            holder.binding.avatarContainer.clipToOutline = true
        }
 
        // Handle Batch Time Badge Visibility
        if (hideBatchTime) {
            holder.binding.badgeTimeContainer.visibility = View.GONE
        } else {
            holder.binding.badgeTimeContainer.visibility = View.VISIBLE
            holder.binding.txtBatchTimeBadge.text = item.batchTime
            
            // Tint clock badge icon and text
            holder.binding.imgClockBadge.imageTintList = ColorStateList.valueOf(themeColor)
            holder.binding.txtBatchTimeBadge.setTextColor(themeColor)
 
            // Tint badge outline border dynamically
            val badgeBg = holder.binding.badgeTimeContainer.background as? GradientDrawable
            badgeBg?.let {
                val drawable = it.mutate() as GradientDrawable
                val strokeWidth = (1.5f * holder.itemView.context.resources.displayMetrics.density).toInt()
                drawable.setStroke(strokeWidth, themeColor)
            }
        }
 
        holder.itemView.setOnSafeClickListener {
            onItemClick(item)
        }
 
        // Tapping the checkbox itself directly toggles selection
        holder.binding.rowCheckbox.setOnSafeClickListener {
            onItemLongClick(item)
        }
 
        holder.itemView.setOnLongClickListener {
            onItemLongClick(item)
            true
        }
 
        holder.binding.btnMenu.setOnSafeClickListener {
            onMenuClick(it, item)
        }
    }

    /**
     * Called when a ViewHolder is recycled back into the pool.
     * Reset imgAvatar to the default placeholder so that if an async image-load
     * coroutine for a *previous* student fires late and calls setImageBitmap on
     * this view, the next bind will still immediately start from a clean slate.
     */
    override fun onViewRecycled(holder: StudentViewHolder) {
        super.onViewRecycled(holder)
        holder.binding.imgAvatar.tag = null
        holder.binding.imgAvatar.setImageResource(R.drawable.ic_profile)
        val density = holder.itemView.context.resources.displayMetrics.density
        val iconSize = (18f * density).toInt()
        holder.binding.imgAvatar.layoutParams.width = iconSize
        holder.binding.imgAvatar.layoutParams.height = iconSize
        holder.binding.imgAvatar.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        holder.binding.imgAvatar.imageTintList =
            ColorStateList.valueOf(Color.WHITE)
        holder.binding.avatarContainer.clipToOutline = false
    }
}
