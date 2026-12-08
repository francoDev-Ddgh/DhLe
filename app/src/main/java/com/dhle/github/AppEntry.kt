package com.dhle.github

import android.graphics.drawable.Drawable

/** Una aplicación instalada, tal como se muestra en la lista. */
data class AppEntry(
    val label: String,
    val packageName: String,
    val uid: Int,
    val isSystem: Boolean,
    val icon: Drawable?
)
