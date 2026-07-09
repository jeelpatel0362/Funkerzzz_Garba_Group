package com.example.funkerzzzgarbagroup

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.Toast
import androidx.core.view.GravityCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.funkerzzzgarbagroup.NavAnimHelper.navigateToTab
import com.example.funkerzzzgarbagroup.data.entity.Batch
import com.example.funkerzzzgarbagroup.databinding.ActivityDashboardBinding
import com.example.funkerzzzgarbagroup.databinding.ItemBatchRowBinding
import kotlinx.coroutines.launch

class DashboardActivity : BaseActivity() {

    private lateinit var binding: ActivityDashboardBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDashboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Smart Sync on launch
        lifecycleScope.launch {
            val repository = (application as GarbaApplication).repository
            val hasCache = repository.hasCache()
            if (!hasCache) {
                // Case 3: No cache exists. Perform initial fetch with loading indicator.
                showLoading("Fetching initial data...")
                repository.triggerSmartSync()
                hideLoading()
            } else {
                // Case 1 & 2: Cache exists. UI opens instantly.
                // Do the smart sync check in the background. If timestamps differ (Case 2),
                // it will pull updates in the background, which will auto-refresh the UI.
                // No loading indicator is shown!
                launch {
                    repository.triggerSmartSync()
                }
            }
        }

        // Bottom nav + Drawer — BaseActivity auto-wires clicks; just declare active tab
        setupBottomNav(TabIndex.HOME)
        setupDrawer(TabIndex.HOME)

        // Toolbar: drawer hamburger + Add Student right button
        configureToolbar(
            showDrawer         = true,
            onMenuClick        = {
                val drawer = binding.drawerLayout
                if (drawer.isDrawerOpen(GravityCompat.START))
                    drawer.closeDrawer(GravityCompat.START)
                else
                    drawer.openDrawer(GravityCompat.START)
            },
            showRightAction    = true,
            rightActionText    = "Add Student",
            rightActionIcon    = R.drawable.ic_person_add,
            onRightActionClick = { startActivity(Intent(this, AddStudentActivity::class.java)) }
        )

        // Metric card shortcuts
        binding.cardTotalStudents.setOnSafeClickListener {
            navigateToTab(StudentListActivity::class.java)
        }
        binding.cardActiveBatches.setOnSafeClickListener {
            navigateToTab(BatchesActivity::class.java)
        }

        // FAB → Add Student
        binding.btnFloatingAdd.setOnSafeClickListener {
            startActivity(Intent(this, AddStudentActivity::class.java))
        }


        // View All → Batches
        binding.btnViewAll.setOnSafeClickListener {
            navigateToTab(BatchesActivity::class.java)
        }

        // Batch times list
        binding.rvBatchTimes.layoutManager = LinearLayoutManager(this)

        // Observe Room DB real-time data
        val repository = (application as GarbaApplication).repository

        lifecycleScope.launch {
            repository.studentsCountFlow.collect { count ->
                binding.valTotalStudents.text = count.toString()
                if (count == 0) {
                    binding.subTotalStudents.text = "No Students"
                } else {
                    binding.subTotalStudents.text = "Registered"
                }
            }
        }

        lifecycleScope.launch {
            repository.batchesCountFlow.collect { count ->
                binding.valBatches.text = count.toString()
                if (count == 0) {
                    binding.subActiveStudents.text = "No Batches"
                } else {
                    binding.subActiveStudents.text = "Active Batches"
                }
            }
        }

        val batchAdapter = BatchAdapter { batch ->
            val intent = Intent(this@DashboardActivity, StudentListActivity::class.java).apply {
                putExtra("BATCH_ID", batch.batchId)
                putExtra("BATCH_NAME", batch.batchName)
            }
            startActivity(intent)
        }
        binding.rvBatchTimes.adapter = batchAdapter

        lifecycleScope.launch {
            repository.allBatches.collect { batches ->
                if (batches.isEmpty()) {
                    binding.rvBatchTimes.visibility = View.GONE
                    binding.tvNoBatches.visibility = View.VISIBLE
                } else {
                    binding.rvBatchTimes.visibility = View.VISIBLE
                    binding.tvNoBatches.visibility = View.GONE
                    batchAdapter.submitList(batches)
                }
            }
        }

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

        // Prevent SwipeRefreshLayout from triggering when not at the top or during scrolling
        var appBarOffset = 0
        binding.appBarLayout.addOnOffsetChangedListener { _, verticalOffset ->
            appBarOffset = verticalOffset
            val isAppBarExpanded = verticalOffset == 0
            val isRvAtTop = !binding.rvBatchTimes.canScrollVertically(-1)
            binding.swipeRefreshLayout.isEnabled = isAppBarExpanded && isRvAtTop && binding.rvBatchTimes.scrollState == RecyclerView.SCROLL_STATE_IDLE
        }

        binding.rvBatchTimes.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                super.onScrollStateChanged(recyclerView, newState)
                val isAppBarExpanded = appBarOffset == 0
                val isRvAtTop = !recyclerView.canScrollVertically(-1)
                binding.swipeRefreshLayout.isEnabled = (newState == RecyclerView.SCROLL_STATE_IDLE) && isAppBarExpanded && isRvAtTop
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                if (recyclerView.scrollState != RecyclerView.SCROLL_STATE_IDLE) {
                    binding.swipeRefreshLayout.isEnabled = false
                } else {
                    val isAppBarExpanded = appBarOffset == 0
                    val isRvAtTop = !recyclerView.canScrollVertically(-1)
                    binding.swipeRefreshLayout.isEnabled = isAppBarExpanded && isRvAtTop
                }
            }
        })

        animateEntrance()
    }

    private fun animateEntrance() {
        val interpolator = DecelerateInterpolator(2f)
        val views = listOfNotNull(
            binding.welcomeCard,
            binding.cardTotalStudents,
            binding.cardActiveBatches,
            binding.rvBatchTimes,
            binding.tvNoBatches
        )
        views.forEachIndexed { index, view ->
            view.alpha = 0f
            view.translationY = 18f
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(280L)
                .setStartDelay(index * 40L)
                .setInterpolator(interpolator)
                .start()
        }
    }
}

class BatchDiffCallback : androidx.recyclerview.widget.DiffUtil.ItemCallback<Batch>() {
    override fun areItemsTheSame(oldItem: Batch, newItem: Batch): Boolean {
        return oldItem.batchId == newItem.batchId
    }

    override fun areContentsTheSame(oldItem: Batch, newItem: Batch): Boolean {
        return oldItem == newItem
    }
}

// ── Batch RecyclerView Adapter ─────────────────────────────────────────────────
class BatchAdapter(
    private val onItemClick: (Batch) -> Unit
) : androidx.recyclerview.widget.ListAdapter<Batch, BatchAdapter.BatchViewHolder>(BatchDiffCallback()) {

    class BatchViewHolder(val binding: ItemBatchRowBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BatchViewHolder {
        val binding = ItemBatchRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return BatchViewHolder(binding)
    }

    override fun onBindViewHolder(holder: BatchViewHolder, position: Int) {
        val item = getItem(position)
        holder.binding.txtBatchName.text = item.batchName
        holder.binding.txtBatchTime.text = item.batchTime
        holder.binding.txtStudentCount.text = item.totalStudents.toString()

        val colors = listOf("#FF2A6D", "#FF6D00", "#4CAF50", "#00B0FF", "#9C27B0", "#3F51B5")
        val colorHex = colors[position % colors.size]
        val parsedColor = Color.parseColor(colorHex)
        val alphaColor  = Color.argb(21,
            Color.red(parsedColor), Color.green(parsedColor), Color.blue(parsedColor))

        holder.binding.clockBadge.backgroundTintList       = ColorStateList.valueOf(parsedColor)
        holder.binding.studentIconBadge.backgroundTintList = ColorStateList.valueOf(alphaColor)
        holder.binding.imgStudentIcon.imageTintList        = ColorStateList.valueOf(parsedColor)
        holder.binding.txtStudentCount.setTextColor(parsedColor)

        holder.itemView.setOnSafeClickListener { onItemClick(item) }
    }
}