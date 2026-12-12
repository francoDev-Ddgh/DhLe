package com.dhle.github

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Parcel
import com.rosan.dhizuku.api.Dhizuku
import com.rosan.dhizuku.api.DhizukuUserServiceArgs
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Cliente del UserService que corre en el proceso de Dhizuku.
 * Aplica Hide/Suspend sobre las apps usando [DhizukuPolicyService].
 */
class DhizukuShell(context: Context) {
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

    private val args = DhizukuUserServiceArgs(
        ComponentName(appContext, DhizukuPolicyService::class.java)
    )

    /** Ejecuta [command] y espera el resultado. Bloqueante: usar desde un hilo de fondo. */
    fun runCommand(command: String): ShellResult {
        val binder = runCatching { ensureService() }.getOrNull()
            ?: return ShellResult(false, "Dhizuku no disponible")

        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DhizukuPolicyService.DESCRIPTOR)
            data.writeString(command)
            binder.transact(DhizukuPolicyService.TRANSACTION_RUN, data, reply, 0)
            reply.readException()

            val raw = reply.readString().orEmpty()
            val separator = raw.indexOf('\u0000')
            val flag = if (separator >= 0) raw.substring(0, separator) else raw
            val output = if (separator >= 0) raw.substring(separator + 1) else ""
            ShellResult(flag == DhizukuPolicyService.OK, output)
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
            if (!Dhizuku.bindUserService(args, connection)) return null
            bindRequested = true
        }
        connected.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        return remote
    }

    fun close() {
        if (!bindRequested) return
        runCatching { Dhizuku.unbindUserService(connection) }
        bindRequested = false
        remote = null
    }

    private companion object {
        const val TIMEOUT_SECONDS = 15L
    }
}
