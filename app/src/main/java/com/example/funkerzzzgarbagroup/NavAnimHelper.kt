package com.example.funkerzzzgarbagroup

import android.app.Activity
import android.content.Intent

/**
 * Tab index constants shared by all Activities and BaseActivity.
 *   Home=0, Students=1, Batches=2, Scan=3
 *
 * These indices must match the item ORDER in res/menu/bottom_nav_menu.xml.
 */
object TabIndex {
    const val HOME     = 0
    const val STUDENTS = 1
    const val BATCHES  = 2
    const val SCAN     = 3
}

object NavAnimHelper {

    /**
     * Navigate to a tab Activity with a smooth, GPU-accelerated horizontal slide transition.
     *
     * Uses FLAG_ACTIVITY_REORDER_TO_FRONT to bring an existing instance to the
     * front rather than creating a duplicate — preventing back-stack pollution.
     *
     * Guard: does nothing if [targetClass] is already the calling Activity's class.
     */
    fun Activity.navigateToTab(targetClass: Class<*>) {
        // Guard: already on this screen — ignore the tap
        if (this::class.java == targetClass) return

        val sourceIndex = (this as? BaseActivity)?.currentTabIndex ?: -1
        val targetIndex = when (targetClass) {
            DashboardActivity::class.java   -> TabIndex.HOME
            StudentListActivity::class.java -> TabIndex.STUDENTS
            BatchesActivity::class.java     -> TabIndex.BATCHES
            else                            -> -1
        }

        val intent = Intent(this, targetClass).apply {
            flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            putExtra("EXTRA_SOURCE_TAB_INDEX", sourceIndex)
        }
        startActivity(intent)

        if (sourceIndex != -1 && targetIndex != -1) {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.tab_fade_in, R.anim.tab_fade_out)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}
