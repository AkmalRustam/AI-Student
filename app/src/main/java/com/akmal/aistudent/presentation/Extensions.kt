package com.akmal.aistudent.presentation

import android.content.Context
import android.widget.Toast

fun Context.toastMessage(message: String) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}

fun String.formatWithoutSymbols(): String {
    return this
        .replace("*", "")
        .replace("#", "")
        .trim()
}

fun String.trimToWords(wordCount: Int): String {
    val words = this.split(Regex("\\s+"))
    if (words.size <= wordCount) {
        return this
    }
    return words.take(wordCount).joinToString(" ")
}