package com.example.funkerzzzgarbagroup

import android.view.View

/**
 * Global debounce interval in milliseconds.
 * Only the FIRST tap within this window is processed; subsequent taps are silently ignored.
 */
private const val DEBOUNCE_INTERVAL_MS = 800L

/**
 * Tag key used to store per-view last-click timestamps.
 */
private val View.lastClickTime: Long
    get() = (getTag(R.id.safe_click_tag) as? Long) ?: 0L

private fun View.setLastClickTime(time: Long) {
    setTag(R.id.safe_click_tag, time)
}

/**
 * Drop-in replacement for [View.setOnClickListener] that silently discards any
 * additional taps arriving within [DEBOUNCE_INTERVAL_MS] milliseconds of the
 * last accepted tap.
 *
 * Single overload — avoids Kotlin overload resolution ambiguity between
 * `(View) -> Unit` and `() -> Unit`. Call sites that don't need the View
 * parameter simply ignore it: `{ doSomething() }`.
 *
 * Usage:
 * ```
 * button.setOnSafeClickListener { doSomething() }
 * button.setOnSafeClickListener { view -> doSomethingWith(view) }
 * ```
 */
fun View.setOnSafeClickListener(action: (View) -> Unit) {
    setOnClickListener { view ->
        val now = System.currentTimeMillis()
        if (now - view.lastClickTime >= DEBOUNCE_INTERVAL_MS) {
            view.setLastClickTime(now)
            action(view)
        }
    }
}
