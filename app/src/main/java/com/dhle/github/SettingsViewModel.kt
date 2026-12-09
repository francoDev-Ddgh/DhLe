package com.dhle.github

import androidx.lifecycle.ViewModel

/**
 * Opciones de Settings. Por ahora solo UI: todavía no cambian el
 * comportamiento real de la app.
 */
class SettingsViewModel : ViewModel() {
    enum class WorkMode { SHIZUKU, DHIZUKU }
    enum class Operation { HIDE, SUSPEND }

    /** Privilegio con el que se van a aplicar los cambios. */
    var workMode: WorkMode = WorkMode.DHIZUKU

    /** Qué se le hace a las apps del Freezer. */
    var operation: Operation = Operation.HIDE
}
