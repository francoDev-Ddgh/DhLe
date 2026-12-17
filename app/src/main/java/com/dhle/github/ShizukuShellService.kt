package com.dhle.github

import android.os.Binder
import android.os.Process
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * UserService de Shizuku: se ejecuta dentro de su proceso, con su mismo UID
 * (shell o root). Solo acepta acciones estructuradas sobre un paquete ya
 * validado por la clase base, y las traduce a invocaciones concretas de `pm`
 * (array de argumentos, sin `sh -c`): nada de texto de shell libre.
 *
 * Acciones: `suspend`, `unsuspend`, `disable`, `enable`, `restore`
 * (unsuspend + enable) y `status` (`disabled=...;suspended=...`).
 *
 * Shizuku la instancia por reflexión, por eso el constructor sin argumentos
 * y las reglas de R8.
 */
class ShizukuShellService : StructuredUserService() {

    override val descriptor: String = DESCRIPTOR
    override val reservedTransactions: Set<Int> = setOf(TRANSACTION_DESTROY)

    /**
     * El proceso de Shizuku no nos da un Context de DhLe para resolver el
     * paquete llamante, así que la barrera acá es: nunca el propio proceso de
     * Shizuku y solo llamantes que sean apps (UID >= FIRST_APPLICATION_UID),
     * sumado a la allowlist de acciones + validación de paquete de la clase
     * base. (Resolver el paquete exacto exigiría APIs ocultas: no vale la pena.)
     */
    override fun isCallerAllowed(): Boolean {
        val callingUid = Binder.getCallingUid()
        return callingUid != Process.myUid() &&
            callingUid >= Process.FIRST_APPLICATION_UID
    }

    override fun execute(action: String, pkg: String): String = when (action) {
        ACTION_SUSPEND -> runPm(listOf("pm", "suspend", pkg))
        ACTION_UNSUSPEND -> runPm(listOf("pm", "unsuspend", pkg))
        ACTION_DISABLE -> runPm(listOf("pm", "disable-user", pkg))
        ACTION_ENABLE -> runPm(listOf("pm", "enable", pkg))
        ACTION_RESTORE -> restore(pkg)
        ACTION_STATUS -> status(pkg)
        else -> error("UNKNOWN_ACTION:$action")
    }

    private fun restore(pkg: String): String {
        val failures = mutableListOf<String>()
        val unsuspended = runProcess(listOf("pm", "unsuspend", pkg))
        if (!unsuspended.success) {
            failures += unsuspended.output.ifBlank { "UNSUSPEND_FAILED" }
        }
        val enabled = runProcess(listOf("pm", "enable", pkg))
        if (!enabled.success) {
            failures += enabled.output.ifBlank { "ENABLE_FAILED" }
        }
        return if (failures.isEmpty()) ok() else error(failures.joinToString("\n").truncate())
    }

    private fun status(pkg: String): String {
        val disabledList = runProcess(listOf("pm", "list", "packages", "-d"))
        if (!disabledList.success) {
            return error(disabledList.output.ifBlank { "PM_FAILED" }.truncate())
        }
        val disabled = disabledList.output.lineSequence().any { line ->
            line.trim().removePrefix("package:") == pkg
        }
        val suspended = if (disabled) {
            false
        } else {
            val dump = runProcess(listOf("dumpsys", "package", pkg))
            dump.success && dump.output.contains("suspended=true")
        }
        return ok("disabled=$disabled;suspended=$suspended")
    }

    private fun runPm(args: List<String>): String {
        val result = runProcess(args)
        return if (result.success) {
            ok(result.output.trim().truncate())
        } else {
            error(result.output.trim().ifBlank { "PM_FAILED" }.truncate())
        }
    }

    private data class ProcessResult(val success: Boolean, val output: String)

    /**
     * Ejecuta un proceso con timeout. stdout+stderr van juntos a un hilo
     * lector separado (leer un stream hasta el final antes que el otro puede
     * deadlockear cuando se llena el pipe), y la salida se acota antes de
     * devolverla por Binder.
     */
    private fun runProcess(args: List<String>): ProcessResult {
        val process = try {
            ProcessBuilder(args).redirectErrorStream(true).start()
        } catch (e: Exception) {
            return ProcessResult(false, e.message.orEmpty())
        }

        val captured = AtomicReference("")
        val reader = Thread({
            captured.set(
                runCatching { process.inputStream.bufferedReader().use { it.readText() } }
                    .getOrDefault("")
            )
        }, "dhle-shizuku-pm")
        reader.start()

        val finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            reader.join(1_000)
            return ProcessResult(false, "TIMEOUT")
        }
        reader.join(1_000)
        return ProcessResult(process.exitValue() == 0, captured.get().truncate())
    }

    private fun String.truncate(): String =
        if (length <= MAX_OUTPUT_CHARS) this else substring(0, MAX_OUTPUT_CHARS)

    companion object {
        const val DESCRIPTOR = "com.dhle.github.IShizukuShell"
        const val TRANSACTION_DESTROY = 16777114
        private const val TIMEOUT_SECONDS = 15L
        private const val MAX_OUTPUT_CHARS = 8_192
    }
}
