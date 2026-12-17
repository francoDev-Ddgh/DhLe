package com.dhle.github

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Parcel
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Cliente de un UserService privilegiado: ejecuta una acción estructurada sobre un paquete. */
interface ShellClient {
    /** Bloqueante: llamar siempre desde un hilo de fondo. */
    fun runCommand(action: String, packageName: String): ShellResult

    fun close()
}

/**
 * Base común de los clientes de UserService (Shizuku y Dhizuku difieren solo
 * en cómo se enlazan). Protocolo Binder propio, sin AIDL:
 * transacción [StructuredUserService.TRANSACTION_RUN] con la acción y el
 * paquete como strings separados — nada de texto de shell libre viajando
 * hacia el proceso privilegiado.
 *
 * Maneja la reconexión: si el servicio se desconecta o una transacción
 * falla, el próximo comando vuelve a enlazarse en vez de devolver `null`
 * para siempre.
 */
abstract class UserServiceClient(context: Context) : ShellClient {
    protected val appContext: Context = context.applicationContext

    @Volatile private var remote: IBinder? = null
    @Volatile private var bindRequested = false
    @Volatile private var connected = CountDownLatch(1)

    protected abstract val descriptor: String
    protected open val unavailableMessage: String = "Servicio privilegiado no disponible"

    /** Enlaza el UserService. Devuelve `false` si el backend rechazó el enlace. */
    protected abstract fun bindService(connection: ServiceConnection): Boolean

    protected abstract fun unbindService(connection: ServiceConnection)

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            remote = service
            connected.countDown()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            invalidate()
        }
    }

    override fun runCommand(action: String, packageName: String): ShellResult {
        val binder = runCatching { ensureService() }.getOrNull()
            ?: return ShellResult(false, unavailableMessage)

        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(descriptor)
            data.writeString(action)
            data.writeString(packageName)
            val handled = binder.transact(StructuredUserService.TRANSACTION_RUN, data, reply, 0)
            if (!handled) {
                invalidate()
                return ShellResult(false, "Transacción Binder no manejada")
            }
            reply.readException()

            val raw = reply.readString().orEmpty()
            val separator = raw.indexOf('\u0000')
            val flag = if (separator >= 0) raw.substring(0, separator) else raw
            val output = if (separator >= 0) raw.substring(separator + 1) else ""
            ShellResult(flag == StructuredUserService.OK, output)
        } catch (e: Exception) {
            invalidate()
            ShellResult(false, e.message.orEmpty())
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun ensureService(): IBinder? {
        remote?.let { return it }
        synchronized(this) {
            remote?.let { return it }
            if (!bindRequested) {
                connected = CountDownLatch(1)
                if (!runCatching { bindService(connection) }.getOrDefault(false)) return null
                bindRequested = true
            }
        }
        val finished = connected.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        if (!finished && remote == null) {
            // Tiempo agotado: permitir un reintento limpio en el próximo comando
            // en vez de esperar sobre un latch muerto en cada paquete.
            synchronized(this) {
                if (remote == null) {
                    bindRequested = false
                    connected = CountDownLatch(1)
                }
            }
        }
        return remote
    }

    private fun invalidate() {
        synchronized(this) {
            if (bindRequested) {
                runCatching { unbindService(connection) }
            }
            bindRequested = false
            remote = null
            connected = CountDownLatch(1)
        }
    }

    override fun close() {
        synchronized(this) {
            if (!bindRequested) return
            runCatching { unbindService(connection) }
            bindRequested = false
            remote = null
            connected = CountDownLatch(1)
        }
    }

    private companion object {
        const val TIMEOUT_SECONDS = 15L
    }
}
