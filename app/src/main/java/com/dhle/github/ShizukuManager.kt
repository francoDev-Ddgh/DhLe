package com.dhle.github

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/** Estado y operaciones del modo de trabajo Shizuku. */
object ShizukuManager {
    const val REQUEST_CODE = 421
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    data class ShellResult(val success: Boolean, val output: String)

    fun isInstalled(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
    }.isSuccess

    /** Shizuku está corriendo (el binder está disponible). */
    fun isRunning(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasPermission(): Boolean = isRunning() && runCatching {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun requestPermission() {
        if (isRunning() && !hasPermission()) {
            runCatching { Shizuku.requestPermission(REQUEST_CODE) }
        }
    }

    fun openShizuku(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /**
     * Ejecuta un comando de shell con los privilegios de Shizuku.
     * Es bloqueante: hay que llamarlo desde un hilo de fondo.
     */
    fun runCommand(command: String): ShellResult = runCatching {
        val process = Shizuku.newProcess(arrayOf("sh", "-c", command), null, null)
        val stdout = process.inputStream.bufferedReader().readText()
        val stderr = process.errorStream.bufferedReader().readText()
        val exitCode = process.waitFor()
        ShellResult(exitCode == 0, if (exitCode == 0) stdout else stderr.ifBlank { stdout })
    }.getOrElse { error ->
        ShellResult(false, error.message.orEmpty())
    }
}
