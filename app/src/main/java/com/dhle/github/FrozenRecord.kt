package com.dhle.github

/**
 * Cómo se congeló una app: con qué backend y con qué operación.
 * Sin esto, descongelar con el backend equivocado (p. ej. `pm enable` contra
 * un Hide de Dhizuku) no revierte nada y la UI afirmaba que todo estaba bien.
 *
 * `null` en ambos campos = registro heredado de la versión anterior, donde el
 * método no se guardaba; en ese caso se intenta con el backend actual.
 */
data class FrozenRecord(
    val workMode: SettingsViewModel.WorkMode?,
    val operation: SettingsViewModel.Operation?
)

/** Serialización de [FrozenRecord] para SharedPreferences: `pkg=MODO:OPERACION`. */
object FrozenRecords {
    fun encode(packageName: String, record: FrozenRecord): String =
        "$packageName=${record.workMode?.name ?: "LEGACY"}:${record.operation?.name ?: "LEGACY"}"

    fun decode(entry: String): Pair<String, FrozenRecord>? {
        val separator = entry.indexOf('=')
        if (separator <= 0) return null
        val packageName = entry.substring(0, separator)
        val parts = entry.substring(separator + 1).split(":", limit = 2)
        val workMode = parts.getOrNull(0)?.let {
            runCatching { SettingsViewModel.WorkMode.valueOf(it) }.getOrNull()
        }
        val operation = parts.getOrNull(1)?.let {
            runCatching { SettingsViewModel.Operation.valueOf(it) }.getOrNull()
        }
        return packageName to FrozenRecord(workMode, operation)
    }
}
