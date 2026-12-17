package com.dhle.github

import android.graphics.drawable.Drawable

/** Una aplicación instalada, tal como se muestra en la lista. */
data class AppEntry(
    val label: String,
    val packageName: String,
    val uid: Int,
    val isSystem: Boolean,
    val icon: Drawable?
) {
    /**
     * Comparación de contenido para DiffUtil que ignora el [icon]: cada carga
     * del PackageManager crea un Drawable nuevo (equals por referencia),
     * así que incluirlo marcaba todo como cambiado en cada refresh.
     */
    fun hasSameContent(other: AppEntry): Boolean =
        label == other.label &&
            packageName == other.packageName &&
            uid == other.uid &&
            isSystem == other.isSystem
}
