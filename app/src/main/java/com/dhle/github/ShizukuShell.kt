package com.dhle.github

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Parcel
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import rikka.shizuku.Shizuku

/**
 * Cliente del UserService que corre en el proceso de Shizuku.
 * Ejecuta comandos de shell con los privilegios de Shizuku (shell o root).
 */
class ShizukuShell(context: Context) {
    private val appContext = context.applicationContext
    @Volatile private var remote: IBinder? = null
    @Volatile private var bindRequested = false
    @Volatile private var connected = CountDownLatch(1)

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            remote = service
            connected.countDown()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            // Al perder el servicio, el próximo comando debe volver a enlazarlo.
            remote = null
            bindRequested = false
            connected = CountDownLatch(1)
        }
    }

    private val args = Shizuku.UserServiceArgs(
        ComponentName(appContext, ShizukuShellService::class.java)
    )
        .daemon(false)
        .processNameSuffix("shell")
        .debuggable(false)
        .version(1)

    /** Ejecuta [command] y espera el resultado. Bloqueante: usar desde un hilo de fondo. */
    fun runCommand(command: String): ShellResult {
        val binder = runCatching { ensureService() }.getOrNull()
            ?: return ShellResult(false, "Shizuku no disponible")

        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(ShizukuShellService.DESCRIPTOR)
            data.writeString(command)
            binder.transact(ShizukuShellService.TRANSACTION_RUN, data, reply, 0)
            reply.readException()

            val raw = reply.readString().orEmpty()
            val separator = raw.indexOf('\u0000')
            val flag = if (separator >= 0) raw.substring(0, separator) else raw
            val output = if (separator >= 0) raw.substring(separator + 1) else ""
            ShellResult(flag == ShizukuShellService.OK, output)
        } catch (e: Exception) {
            ShellResult(false, e.message.orEmpty())
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun ensureService(): IBinder? {
        remote?.let { return it }
        if (!bindRequested) {
            connected = CountDownLatch(1)
            Shizuku.bindUserService(args, connection)
            bindRequested = true
        }
        connected.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        return remote
    }

    /** Desconecta el UserService; Shizuku lo apaga al no quedar clientes. */
    fun close() {
        if (!bindRequested) return
        runCatching { Shizuku.unbindUserService(args, connection, true) }
        bindRequested = false
        remote = null
    }

    private companion object {
        const val TIMEOUT_SECONDS = 15L
    }
}
