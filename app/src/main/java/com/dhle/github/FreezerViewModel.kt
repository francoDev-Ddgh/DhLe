package com.dhle.github

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel

/**
 * Estado compartido entre Freezer y Apps.
 * Se persiste en SharedPreferences para que la selección sobreviva al cierre
 * de la app. Cada paquete congelado guarda [FrozenRecord] (backend + operación
 * con el que se congeló) para poder revertirlo con el mismo método.
 */
class FreezerViewModel(application: Application) : AndroidViewModel(application) {
    /** Apps del Freezer, indexadas por package. */
    val selected = LinkedHashMap<String, AppEntry>()

    /** Packages congelados, con el método usado para congelarlos. */
    val frozenRecords = mutableMapOf<String, FrozenRecord>()

    /** True mientras la pestaña Apps está en modo selección. */
    var selecting = false

    /**
     * Estado de la operación en curso. Vive en el ViewModel (scope de
     * Activity) para sobrevivir rotaciones: el Fragment nuevo sigue viendo
     * la operación ocupada y su progreso en vez de permitir una segunda.
     */
    var operationInProgress = false

    /** La operación en curso debería frenar en el próximo paquete/tanda. */
    @Volatile var cancelRequested = false

    var progressDone = 0
    var progressTotal = 0

    /** Evita reconciliaciones solapadas del estado congelado. */
    @Volatile var reconciling = false

    private val prefs =
        application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        restore()
    }

    fun isFrozen(packageName: String): Boolean = frozenRecords.containsKey(packageName)

    fun markFrozen(packageName: String, record: FrozenRecord) {
        frozenRecords[packageName] = record
    }

    fun markUnfrozen(packageNames: Collection<String>) {
        packageNames.forEach { frozenRecords.remove(it) }
    }

    /** Guarda la selección y los registros de congelado. Llamar tras cada cambio. */
    fun persist() {
        prefs.edit {
            putStringSet(KEY_SELECTED, LinkedHashSet(selected.keys))
            putStringSet(
                KEY_FROZEN_V2,
                frozenRecords.map { (pkg, record) -> FrozenRecords.encode(pkg, record) }.toSet()
            )
            remove(KEY_FROZEN_LEGACY)
        }
    }

    private fun restore() {
        prefs.getStringSet(KEY_SELECTED, emptySet()).orEmpty().forEach { packageName ->
            if (PackageNames.isBlocked(packageName)) return@forEach
            resolve(packageName)?.let { selected[packageName] = it }
        }

        val v2 = prefs.getStringSet(KEY_FROZEN_V2, null)
        v2.orEmpty().forEach { entry ->
            val (packageName, record) = FrozenRecords.decode(entry) ?: return@forEach
            if (packageName in selected) frozenRecords[packageName] = record
        }
        // Migración del formato anterior (solo paquetes, sin método).
        prefs.getStringSet(KEY_FROZEN_LEGACY, emptySet()).orEmpty().forEach { packageName ->
            if (packageName in selected && packageName !in frozenRecords) {
                frozenRecords[packageName] = FrozenRecord(workMode = null, operation = null)
            }
        }
    }

    /** Reconstruye la entrada de una app, incluidas las ocultas. */
    private fun resolve(packageName: String): AppEntry? {
        if (PackageNames.isBlocked(packageName)) return null
        return runCatching {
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
    }

    private companion object {
        const val PREFS_NAME = "freezer"
        const val KEY_SELECTED = "selected"
        const val KEY_FROZEN_V2 = "frozen_v2"
        const val KEY_FROZEN_LEGACY = "frozen"
    }
}
