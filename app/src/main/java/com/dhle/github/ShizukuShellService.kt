package com.dhle.github

import android.os.Binder
import android.os.Parcel

/**
 * UserService de Shizuku: se ejecuta dentro del proceso de Shizuku, con su
 * mismo UID (shell o root). Solo corre comandos de shell y devuelve el resultado.
 *
 * Shizuku la instancia por reflexión, por eso tiene constructor sin argumentos
 * y se conserva con reglas de R8.
 */
class ShizukuShellService : Binder() {
    override fun getInterfaceDescriptor(): String = DESCRIPTOR

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        // Transacción reservada que usa el servidor de Shizuku para destruir el UserService.
        if (code == TRANSACTION_DESTROY) {
            reply?.writeNoException()
            return true
        }
        if (code != TRANSACTION_RUN) return super.onTransact(code, data, reply, flags)

        data.enforceInterface(DESCRIPTOR)
        val command = data.readString().orEmpty()
        val result = runCommand(command)
        reply?.apply {
            writeNoException()
            writeString(result)
        }
        return true
    }

    private fun runCommand(command: String): String = try {
        val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
        val stdout = process.inputStream.bufferedReader().readText()
        val stderr = process.errorStream.bufferedReader().readText()
        val exitCode = process.waitFor()
        if (exitCode == 0) "$OK\u0000$stdout" else "$ERROR\u0000${stderr.ifBlank { stdout }}"
    } catch (e: Exception) {
        "$ERROR\u0000${e.message.orEmpty()}"
    }

    companion object {
        const val DESCRIPTOR = "com.dhle.github.IShizukuShell"
        const val TRANSACTION_RUN = android.os.IBinder.FIRST_CALL_TRANSACTION

        /** Código de "destroy" definido por el servidor de Shizuku. */
        const val TRANSACTION_DESTROY = 16777114
        const val OK = "OK"
        const val ERROR = "ERR"
    }
}
