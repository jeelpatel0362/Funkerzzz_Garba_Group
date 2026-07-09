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
import com.example.funkerzzzgarbagroup.data.entity.Batch
import androidx.activity.OnBackPressedCallback
import com.example.funkerzzzgarbagroup.databinding.ActivityBatchesBinding
import com.example.funkerzzzgarbagroup.databinding.ItemBatchRowDetailedBinding
import kotlinx.coroutines.launch
import java.util.Locale

class BatchesActivity : BaseActivity() {

    private lateinit var binding: ActivityBatchesBinding
    private var fullBatchesList = listOf<Batch>()
    private lateinit var batchAdapter: DetailedBatchAdapter

    // Selection Mode Fields
    private val selectedBatchIds = mutableSetOf<Long>()
    private var isSelectionMode = false
    private lateinit var backCallback: OnBackPressedCallback

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBatchesBinding.inflate(layoutInflater)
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

        // 1. Configure toolbar — back arrow + Add Batch right button
        configureToolbar(
            showDrawer         = false,
            onMenuClick        = { onBackPressedDispatcher.onBackPressed() },
            showRightAction    = true,
            rightActionText    = "Add Batch",
            rightActionIcon    = R.drawable.ic_add,
            onRightActionClick = { openAddBatch() }
        )
        binding.toolbarLayout.txtTitle.text = "Batches"
        binding.toolbarLayout.txtSubtitle.visibility = View.GONE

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
        binding.rvBatches.layoutManager = LinearLayoutManager(this)
        batchAdapter = DetailedBatchAdapter(
            selectedIds = selectedBatchIds,
            isSelectionMode = false,
            onItemClick = { batch ->
                if (isSelectionMode) {
                    toggleBatchSelection(batch)
                } else {
                    val intent = Intent(this, StudentListActivity::class.java).apply {
                        putExtra("BATCH_ID", batch.batchId)
                        putExtra("BATCH_NAME", batch.batchName)
                    }
                    startActivity(intent)
                }
            },
            onItemLongClick = { batch ->
                toggleBatchSelection(batch)
            },
            onMenuClick = { anchorView, batch ->
                if (!isSelectionMode) {
                    showOverflowMenu(
                        anchor = anchorView,
                        showIdCard = false,
                        firstOptionText = "View Student List",
                        firstOptionIconRes = R.drawable.ic_students
                    ) { action ->
                        when (action) {
                            "DETAILS" -> {
                                val intent = Intent(this, StudentListActivity::class.java).apply {
                                    putExtra("BATCH_ID", batch.batchId)
                                    putExtra("BATCH_NAME", batch.batchName)
                                }
                                startActivity(intent)
                            }
                            "EDIT" -> {
                                val intent = Intent(this, AddBatchActivity::class.java).apply {
                                    putExtra("BATCH_ID", batch.batchId)
                                }
                                startActivity(intent)
                            }
                             "DELETE" -> {

                                 showLoading("Checking batch status...")

                                 lifecycleScope.launch {

                                     try {

                                         val repo = (application as GarbaApplication).repository

                                         val studentCount = repo.getStudentCountForBatch(batch.batchId)

                                         hideLoading()

                                         if (studentCount > 0) {

                                             showAlertDialog(

                                                 title = "Cannot Delete Batch",

                                                 message = "This batch cannot be deleted because it currently contains $studentCount student(s).\n\nPlease move or delete all students in this batch before deleting it.",

                                                 buttonText = "OK"

                                             )

                                         } else {

                                             showDeleteConfirmationDialog(

                                                 title = "Delete Batch",

                                                 message = "Are you sure you want to delete ${batch.batchName}? This action cannot be undone."

                                             ) {

                                                 showLoading("Deleting...")

                                                 lifecycleScope.launch {

                                                     try {

                                                         repo.deleteBatch(batch)

                                                         hideLoading()

                                                         showToast("Batch deleted successfully", ToastType.SUCCESS)

                                                     } catch (e: Exception) {

                                                         hideLoading()

                                                         showToast("Error deleting batch: ${e.localizedMessage}", ToastType.ERROR)

                                                     }

                                                 }

                                             }

                                         }

                                     } catch (e: Exception) {

                                         hideLoading()

                                         showToast("Error checking batch: ${e.localizedMessage}", ToastType.ERROR)

                                     }

                                 }

                             }
                        }
                    }
                }
            }
        )
        binding.rvBatches.adapter = batchAdapter

        // 3. Observe Room DB real-time data
        val repository = (application as GarbaApplication).repository
        lifecycleScope.launch {
            repository.allBatches.collect { batches ->
                fullBatchesList = batches
                filterBatches(binding.edtSearch.text?.toString() ?: "")
            }
        }

        // 4. Setup FAB button
        binding.btnFloatingAdd.setOnSafeClickListener {
            if (!isSelectionMode) {
                openAddBatch()
            }
        }

        // 5. Search filtering
        binding.edtSearch.doAfterTextChanged { text ->
            filterBatches(text?.toString() ?: "")
        }

        // Bottom navigation — BaseActivity handles all tab wiring & active highlight
        setupBottomNav(TabIndex.BATCHES)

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
        filterBatches(binding.edtSearch.text?.toString() ?: "")
        clearSelection()
    }

    private fun openAddBatch() {
        startActivity(Intent(this, AddBatchActivity::class.java))
    }

    private fun filterBatches(query: String) {
        val filteredList = if (query.isEmpty()) {
            fullBatchesList
        } else {
            val lowerQuery = query.lowercase(Locale.getDefault())
            fullBatchesList.filter {
                it.batchName.lowercase(Locale.getDefault()).contains(lowerQuery)
            }
        }
        
        batchAdapter.submitList(filteredList) {
            updateSelectionUI()
            updateActiveCount(filteredList.size)

            // Handle empty state visibility
            if (filteredList.isEmpty()) {
                binding.rvBatches.visibility = View.GONE
                binding.tvNoBatches.visibility = View.VISIBLE
            } else {
                binding.rvBatches.visibility = View.VISIBLE
                binding.tvNoBatches.visibility = View.GONE
            }
        }
    }

    private fun updateActiveCount(size: Int) {
        binding.txtActiveCount.text = "$size Active Batches"
    }

    private fun toggleBatchSelection(batch: Batch) {
        val id = batch.batchId
        if (selectedBatchIds.contains(id)) {
            selectedBatchIds.remove(id)
        } else {
            selectedBatchIds.add(id)
        }
        updateSelectionUI()
    }

    private fun updateSelectionUI() {
        val totalCount = batchAdapter.currentList.size
        val visibleIds = batchAdapter.currentList.map { it.batchId }.toSet()
        val selectedCount = selectedBatchIds.filter { visibleIds.contains(it) }.size

        binding.selectionInfoBar.visibility = if (totalCount == 0) View.GONE else View.VISIBLE
        binding.txtSelectionCount.text = "($selectedCount/$totalCount) Selected"

        // Prevent event loops when setting checked state programmatically
        binding.cbSelectAll.setOnCheckedChangeListener(null)
        binding.cbSelectAll.isChecked = (selectedCount == totalCount && totalCount > 0)
        setupSelectAllListener()

        if (selectedCount > 0) {
            isSelectionMode = true
            binding.swipeRefreshLayout.isEnabled = false
            batchAdapter.isSelectionMode = true
            backCallback.isEnabled = true
            setToolbarDeleteVisible(true)

            binding.btnFloatingAdd.visibility = View.GONE
            binding.btnDeleteSelected.visibility = View.VISIBLE
            binding.btnDeleteSelected.setOnSafeClickListener {

                val selectedCountForAction = selectedBatchIds.size

                showLoading("Checking batches status...")

                lifecycleScope.launch {

                    try {

                        val repository = (application as GarbaApplication).repository

                        val batchIdsList = selectedBatchIds.toList()

                        val assignedBatchIds = repository.getAssignedBatchIds(batchIdsList)

                        hideLoading()

                        val protectedBatches = fullBatchesList.filter { assignedBatchIds.contains(it.batchId) }

                        val deletableBatches = fullBatchesList.filter { selectedBatchIds.contains(it.batchId) && !assignedBatchIds.contains(it.batchId) }

                        if (deletableBatches.isEmpty()) {

                            showAlertDialog(

                                title = "No Batches Deleted",

                                message = "The selected batches contain students.\n\nPlease move or remove the students before deleting these batches.",

                                buttonText = "OK"

                            )

                        } else if (protectedBatches.isEmpty()) {

                            showDeleteConfirmationDialog(

                                title = "Delete Batches",

                                message = "Are you sure you want to delete the $selectedCountForAction selected batches? This action cannot be undone."

                            ) {

                                showLoading("Deleting...")

                                lifecycleScope.launch {

                                    try {

                                        deletableBatches.forEach {

                                            repository.deleteBatch(it)

                                        }

                                        hideLoading()

                                        runOnUiThread {

                                            showToast("$selectedCountForAction batches deleted successfully", ToastType.SUCCESS)

                                            clearSelection()

                                        }

                                    } catch (e: Exception) {

                                        hideLoading()

                                        runOnUiThread {

                                            showToast("Error deleting batches: ${e.localizedMessage}", ToastType.ERROR)

                                        }

                                    }

                                }

                            }

                        } else {

                            val deletableCount = deletableBatches.size

                            val protectedCount = protectedBatches.size

                            showDeleteConfirmationDialog(

                                title = "Delete Batches",

                                message = "Are you sure you want to delete the $deletableCount empty batch(es)? $protectedCount batch(es) contain students and will be skipped. This action cannot be undone."

                            ) {

                                showLoading("Deleting...")

                                lifecycleScope.launch {

                                    try {

                                        deletableBatches.forEach {

                                            repository.deleteBatch(it)

                                        }

                                        hideLoading()

                                        runOnUiThread {

                                            showAlertDialog(

                                                title = "Batch Deletion Completed",

                                                message = "Deleted:\n$deletableCount batch(es)\n\nSkipped:\n$protectedCount batch(es)\n\nThe skipped batches still contain students and could not be deleted.",

                                                buttonText = "OK"

                                            )

                                            clearSelection()

                                        }

                                    } catch (e: Exception) {

                                        hideLoading()

                                        runOnUiThread {

                                            showToast("Error deleting batches: ${e.localizedMessage}", ToastType.ERROR)

                                        }

                                    }

                                }

                            }

                        }

                    } catch (e: Exception) {

                        hideLoading()

                        showToast("Error checking batches: ${e.localizedMessage}", ToastType.ERROR)

                    }

                }

            }
        } else {
            isSelectionMode = false
            binding.swipeRefreshLayout.isEnabled = true
            batchAdapter.isSelectionMode = false
            backCallback.isEnabled = false
            setToolbarDeleteVisible(false)
            binding.btnFloatingAdd.visibility = View.VISIBLE
            binding.btnDeleteSelected.visibility = View.GONE
            binding.btnDeleteSelected.setOnClickListener(null)
        }
        batchAdapter.notifyDataSetChanged()
    }

    private fun clearSelection() {
        selectedBatchIds.clear()
        isSelectionMode = false
        batchAdapter.isSelectionMode = false
        backCallback.isEnabled = false

        setToolbarDeleteVisible(false)
        binding.btnFloatingAdd.visibility = View.VISIBLE
        binding.btnDeleteSelected.visibility = View.GONE
        binding.btnDeleteSelected.setOnClickListener(null)

        // Update selection UI fields immediately
        val totalCount = batchAdapter.currentList.size
        binding.selectionInfoBar.visibility = if (totalCount == 0) View.GONE else View.VISIBLE
        binding.txtSelectionCount.text = "(0/$totalCount) Selected"
        binding.cbSelectAll.setOnCheckedChangeListener(null)
        binding.cbSelectAll.isChecked = false
        setupSelectAllListener()

        batchAdapter.notifyDataSetChanged()
    }

    private fun setupSelectAllListener() {
        binding.cbSelectAll.setOnCheckedChangeListener { _, isChecked ->
            val visibleIds = batchAdapter.currentList.map { it.batchId }
            if (isChecked) {
                selectedBatchIds.addAll(visibleIds)
            } else {
                selectedBatchIds.removeAll(visibleIds.toSet())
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
            binding.txtActiveCount,
            binding.searchRow,
            binding.rvBatches,
            binding.tvNoBatches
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

class BatchDiffCallbackDetailed : androidx.recyclerview.widget.DiffUtil.ItemCallback<Batch>() {
    override fun areItemsTheSame(oldItem: Batch, newItem: Batch): Boolean {
        return oldItem.batchId == newItem.batchId
    }

    override fun areContentsTheSame(oldItem: Batch, newItem: Batch): Boolean {
        return oldItem == newItem
    }
}

class DetailedBatchAdapter(
    val selectedIds: Set<Long>,
    var isSelectionMode: Boolean = false,
    private val onItemClick: (Batch) -> Unit,
    private val onItemLongClick: (Batch) -> Unit,
    private val onMenuClick: (View, Batch) -> Unit
) : androidx.recyclerview.widget.ListAdapter<Batch, DetailedBatchAdapter.DetailedBatchViewHolder>(BatchDiffCallbackDetailed()) {
 
    class DetailedBatchViewHolder(val binding: ItemBatchRowDetailedBinding) : RecyclerView.ViewHolder(binding.root)
 
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DetailedBatchViewHolder {
        val binding = ItemBatchRowDetailedBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return DetailedBatchViewHolder(binding)
    }
 
    override fun onBindViewHolder(holder: DetailedBatchViewHolder, position: Int) {
        val item = getItem(position)
        holder.binding.txtBatchName.text = item.batchName
        holder.binding.txtBatchTime.text = item.batchTime
        holder.binding.txtStudentCount.text = "${item.totalStudents} Students"
 
        // Staggered colors
        val colors = listOf("#FF2A6D", "#FF6D00", "#4CAF50", "#00B0FF", "#9C27B0", "#3F51B5")
        val themeColor = Color.parseColor(colors[position % colors.size])
 
        // Highlight card when selected
        val isSelected = selectedIds.contains(item.batchId)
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
 
        // Menu and active status badge are always visible
        holder.binding.txtActiveBadge.visibility = View.VISIBLE
        holder.binding.btnMenu.visibility = View.VISIBLE
 
        // Icon container is always showing standard batch icon
        holder.binding.imgBatchIcon.setImageResource(R.drawable.ic_students)
        val density = holder.itemView.context.resources.displayMetrics.density
        val size = (13f * density).toInt()
        holder.binding.imgBatchIcon.layoutParams.width = size
        holder.binding.imgBatchIcon.layoutParams.height = size
        holder.binding.imgBatchIcon.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        holder.binding.imgBatchIcon.imageTintList = ColorStateList.valueOf(Color.WHITE)
        holder.binding.iconContainer.backgroundTintList = ColorStateList.valueOf(themeColor)
 
        // Tint active badge text and outline
        holder.binding.txtActiveBadge.setTextColor(themeColor)
        holder.binding.txtActiveBadge.text = "Active"
 
        val badgeBg = holder.binding.txtActiveBadge.background as? GradientDrawable
        badgeBg?.let {
            val drawable = it.mutate() as GradientDrawable
            val strokeWidth = (1.5f * holder.itemView.context.resources.displayMetrics.density).toInt()
            drawable.setStroke(strokeWidth, themeColor)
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
}
