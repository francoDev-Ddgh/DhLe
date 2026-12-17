package com.dhle.github

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel

/**
 * Opciones de Settings. Se persisten en SharedPreferences (`settings`) igual
 * que la selección del Freezer: al reabrir la app el modo de trabajo activo
 * es el que el usuario dejó elegido, no un default distinto.
 *
 * Los invariantes por modo viven acá, en el setter de [workMode]: la
 * operación se cambia a la primera válida si la actual no sirve, y
 * "Todas a la vez" deja de existir fuera de Shizuku. La UI solo refleja.
 */
class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    enum class WorkMode { SHIZUKU, DHIZUKU }
    enum class Operation { HIDE, SUSPEND, DISABLE }
    enum class BatchSize { ONE, TWO, THREE, CUSTOM, ALL }

    private val prefs =
        application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Privilegio con el que se van a aplicar los cambios. */
    var workMode: WorkMode = loadWorkMode()
        set(value) {
            field = value
            val valid = operationsFor(value)
            if (operation !in valid) operation = valid.first()
            if (value == WorkMode.DHIZUKU && batch == BatchSize.ALL) batch = BatchSize.THREE
            prefs.edit { putString(KEY_WORK_MODE, value.name) }
        }

    /** Qué se le hace a las apps del Freezer. */
    var operation: Operation = loadOperation()
        set(value) {
            field = value
            prefs.edit { putString(KEY_OPERATION, value.name) }
        }

    /** Cuántas apps se procesan por tanda. */
    var batch: BatchSize = loadBatch()
        set(value) {
            field = value
            prefs.edit { putString(KEY_BATCH, value.name) }
        }

    /** Cantidad usada cuando [batch] es [BatchSize.CUSTOM]. */
    var customBatch: Int = prefs.getInt(KEY_CUSTOM_BATCH, DEFAULT_CUSTOM_BATCH)
        set(value) {
            field = value.coerceIn(1, MAX_CUSTOM_BATCH)
            prefs.edit { putInt(KEY_CUSTOM_BATCH, field) }
        }

    init {
        // Normaliza lo cargado (p. ej. operación guardada de otro modo) sin
        // depender de que la UI vuelva a renderizar.
        if (operation !in operationsFor(workMode)) operation = operationsFor(workMode).first()
        if (batch !in batchOptionsFor(workMode)) batch = batchOptionsFor(workMode).first()
        customBatch = customBatch
    }

    private fun loadWorkMode(): WorkMode =
        runCatching { WorkMode.valueOf(prefs.getString(KEY_WORK_MODE, null).orEmpty()) }
            .getOrDefault(WorkMode.DHIZUKU)

    private fun loadOperation(): Operation =
        runCatching { Operation.valueOf(prefs.getString(KEY_OPERATION, null).orEmpty()) }
            .getOrDefault(Operation.HIDE)

    private fun loadBatch(): BatchSize =
        runCatching { BatchSize.valueOf(prefs.getString(KEY_BATCH, null).orEmpty()) }
            .getOrDefault(BatchSize.THREE)

    /** Modos de trabajo ofrecidos en la UI, en el orden en que se muestran. */
    fun workModeOptions(): List<WorkMode> = listOf(WorkMode.SHIZUKU, WorkMode.DHIZUKU)

    /** Opciones de "Función de operación" que admite cada modo de trabajo. */
    fun operationsFor(mode: WorkMode): List<Operation> = when (mode) {
        WorkMode.SHIZUKU -> listOf(Operation.SUSPEND, Operation.DISABLE)
        WorkMode.DHIZUKU -> listOf(Operation.HIDE, Operation.SUSPEND)
    }

    /** Tandas posibles según el modo: con Shizuku se suma "Todas a la vez". */
    fun batchOptionsFor(mode: WorkMode): List<BatchSize> = when (mode) {
        WorkMode.DHIZUKU -> listOf(BatchSize.ONE, BatchSize.TWO, BatchSize.THREE, BatchSize.CUSTOM)
        WorkMode.SHIZUKU -> listOf(
            BatchSize.ONE,
            BatchSize.TWO,
            BatchSize.THREE,
            BatchSize.CUSTOM,
            BatchSize.ALL
        )
    }

    /** Cantidad de apps por tanda, ya resuelta. */
    fun effectiveBatchSize(): Int = when (batch) {
        BatchSize.ONE -> 1
        BatchSize.TWO -> 2
        BatchSize.THREE -> 3
        BatchSize.CUSTOM -> customBatch.coerceIn(1, MAX_CUSTOM_BATCH)
        BatchSize.ALL -> Int.MAX_VALUE
    }

    private companion object {
        const val PREFS_NAME = "settings"
        const val KEY_WORK_MODE = "work_mode"
        const val KEY_OPERATION = "operation"
        const val KEY_BATCH = "batch"
        const val KEY_CUSTOM_BATCH = "custom_batch"
        const val DEFAULT_CUSTOM_BATCH = 5
        const val MAX_CUSTOM_BATCH = 999
    }
}
