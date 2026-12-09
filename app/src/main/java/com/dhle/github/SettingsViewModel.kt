package com.dhle.github

import androidx.lifecycle.ViewModel

/**
 * Opciones de Settings. Por ahora solo cambian la UI y cómo se aplican
 * las operaciones del Freezer.
 */
class SettingsViewModel : ViewModel() {
    enum class WorkMode { SHIZUKU, DHIZUKU }
    enum class Operation { HIDE, SUSPEND, DISABLE }
    enum class BatchSize { ONE, TWO, THREE, CUSTOM, ALL }

    /** Privilegio con el que se van a aplicar los cambios. */
    var workMode: WorkMode = WorkMode.DHIZUKU
        set(value) {
            field = value
            // Si la operación actual no sirve para el nuevo modo, se elige la primera válida.
            val valid = operationsFor(value)
            if (operation !in valid) operation = valid.first()
            // "Todas a la vez" solo existe con Shizuku.
            if (value == WorkMode.DHIZUKU && batch == BatchSize.ALL) batch = BatchSize.THREE
        }

    /** Qué se le hace a las apps del Freezer. */
    var operation: Operation = Operation.HIDE

    /** Cuántas apps se procesan por tanda. */
    var batch: BatchSize = BatchSize.THREE

    /** Cantidad usada cuando [batch] es [BatchSize.CUSTOM]. */
    var customBatch: Int = 5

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
        BatchSize.CUSTOM -> customBatch.coerceAtLeast(1)
        BatchSize.ALL -> Int.MAX_VALUE
    }
}
