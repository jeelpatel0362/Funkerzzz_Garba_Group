package com.example.funkerzzzgarbagroup

import android.content.Context
import android.widget.Toast

enum class ToastType {
    SUCCESS,
    ERROR,
    WARNING,
    INFO,
    NO_INTERNET
}

fun Context.showToast(message: String, type: ToastType = ToastType.INFO) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}

fun Context.showToast(title: String?, message: String, type: ToastType = ToastType.INFO) {
    val display = if (title.isNullOrEmpty()) message else "$title: $message"
    Toast.makeText(this, display, Toast.LENGTH_SHORT).show()
}

