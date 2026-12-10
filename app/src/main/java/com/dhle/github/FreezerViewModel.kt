package com.dhle.github

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel

/**
 * Estado compartido entre Freezer y Apps.
 * Se persiste en SharedPreferences para que la selección sobreviva al cierre de la app.
 */
class FreezerViewModel(application: Application) : AndroidViewModel(application) {
    /** Apps del Freezer, indexadas por package. */
    val selected = LinkedHashMap<String, AppEntry>()

    /** Packages "congelados" (con el efecto ya aplicado o simulado). */
    val frozen = mutableSetOf<String>()

    /** True mientras la pestaña Apps está en modo selección. */
    var selecting = false

    private val prefs =
        application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        restore()
    }

    /** Guarda la selección y el estado congelado. Llamar tras cada cambio. */
    fun persist() {
        prefs.edit()
            .putStringSet(KEY_SELECTED, selected.keys.toSet())
            .putStringSet(KEY_FROZEN, frozen.toSet())
            .apply()
    }

    private fun restore() {
        prefs.getStringSet(KEY_SELECTED, emptySet()).orEmpty().forEach { packageName ->
            resolve(packageName)?.let { selected[packageName] = it }
        }
        frozen.addAll(prefs.getStringSet(KEY_FROZEN, emptySet()).orEmpty())
        frozen.retainAll(selected.keys)
    }

    /** Reconstruye la entrada de una app, incluidas las ocultas. */
    private fun resolve(packageName: String): AppEntry? = runCatching {
        val pm = getApplication<Application>().packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getApplicationInfo(
                packageName,
                PackageManager.ApplicationInfoFlags.of(
                    PackageManager.MATCH_UNINSTALLED_PACKAGES.toLong()
                )
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(packageName, PackageManager.MATCH_UNINSTALLED_PACKAGES)
        }
        AppEntry(
            label = pm.getApplicationLabel(info).toString(),
            packageName = packageName,
            uid = info.uid,
            isSystem = (info.flags and
                (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0,
            icon = pm.getApplicationIcon(info)
        )
    }.getOrNull()

    private companion object {
        const val PREFS_NAME = "freezer"
        const val KEY_SELECTED = "selected"
        const val KEY_FROZEN = "frozen"
    }
}
