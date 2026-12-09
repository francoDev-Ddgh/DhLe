package com.dhle.github

import androidx.lifecycle.ViewModel

/**
 * Opciones de Settings. Por ahora solo UI: todavía no cambian el
 * comportamiento real de la app.
 */
class SettingsViewModel : ViewModel() {
    enum class WorkMode { SHIZUKU, DHIZUKU }
    enum class Operation { HIDE, SUSPEND, DISABLE }

    /** Privilegio con el que se van a aplicar los cambios. */
    var workMode: WorkMode = WorkMode.DHIZUKU
        set(value) {
            field = value
            // Si la operación actual no sirve para el nuevo modo, se elige la primera válida.
            val valid = operationsFor(value)
            if (operation !in valid) operation = valid.first()
        }

    /** Qué se le hace a las apps del Freezer. */
    var operation: Operation = Operation.HIDE

    /** Opciones de "Función de operación" que admite cada modo de trabajo. */
    fun operationsFor(mode: WorkMode): List<Operation> = when (mode) {
        WorkMode.SHIZUKU -> listOf(Operation.SUSPEND, Operation.DISABLE)
        WorkMode.DHIZUKU -> listOf(Operation.HIDE, Operation.SUSPEND)
    }
}
