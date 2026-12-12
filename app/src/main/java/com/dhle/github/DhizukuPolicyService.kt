package com.dhle.github

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Binder
import android.os.IBinder
import android.os.Parcel

/**
 * UserService de Dhizuku: se ejecuta dentro de su proceso, que es el Device
 * Owner, así que acá sí se puede usar [DevicePolicyManager] de verdad.
 *
 * Comandos soportados (texto): "hide <pkg>", "unhide <pkg>", "suspend <pkg>",
 * "unsuspend <pkg>" y "restore <pkg>" (revierte hide y suspend).
 *
 * Dhizuku la instancia por reflexión, por eso el constructor con Context y las
 * reglas de R8.
 */
class DhizukuPolicyService(context: Context) : Binder() {
    private val devicePolicyManager =
        context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    /** El admin de Dhizuku es el Device Owner activo. */
    private val admin: ComponentName? = devicePolicyManager.activeAdmins?.firstOrNull {
        devicePolicyManager.isDeviceOwnerApp(it.packageName)
    }

    override fun getInterfaceDescriptor(): String = DESCRIPTOR

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        when (code) {
            // Transacciones reservadas del servidor de Dhizuku.
            TRANSACTION_INIT, TRANSACTION_QUIT -> return true

            TRANSACTION_RUN -> {
                data.enforceInterface(DESCRIPTOR)
                val command = data.readString().orEmpty()
                val result = execute(command)
                reply?.apply {
                    writeNoException()
                    writeString(result)
                }
                return true
            }
        }
        return super.onTransact(code, data, reply, flags)
    }

    private fun execute(command: String): String {
        val separator = command.indexOf(' ')
        val action = if (separator >= 0) command.substring(0, separator) else command
        val pkg = if (separator >= 0) command.substring(separator + 1) else ""
        if (pkg.isEmpty()) return error("Comando inválido")

        val admin = admin ?: return error("Dhizuku no es Device Owner")
        return try {
            when (action) {
                "hide" -> if (!devicePolicyManager.setApplicationHidden(admin, pkg, true)) {
                    return error("No se pudo ocultar $pkg")
                }

                "unhide" -> if (!devicePolicyManager.setApplicationHidden(admin, pkg, false)) {
                    return error("No se pudo mostrar $pkg")
                }
                "suspend" -> setSuspended(admin, pkg, true)
                "unsuspend" -> setSuspended(admin, pkg, false)
                "restore" -> {
                    // Revierte ambos efectos. Si alguno falla, se informa en vez de devolver OK.
                    val suspendError = runCatching { setSuspended(admin, pkg, false) }.exceptionOrNull()
                    val unhidden = devicePolicyManager.setApplicationHidden(admin, pkg, false)
                    if (suspendError != null || !unhidden) {
                        return error(suspendError?.message ?: "No se pudo restaurar $pkg")
                    }
                }

                else -> return error("Acción desconocida: $action")
            }
            ok()
        } catch (e: Exception) {
            error(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun setSuspended(admin: ComponentName, pkg: String, suspended: Boolean) {
        val failed = devicePolicyManager.setPackagesSuspended(admin, arrayOf(pkg), suspended)
        if (failed != null && failed.contains(pkg)) {
            throw IllegalStateException(
                if (suspended) "No se pudo suspender $pkg" else "No se pudo reactivar $pkg"
            )
        }
    }

    private fun ok() = "$OK\u0000"

    private fun error(message: String) = "$ERROR\u0000$message"

    companion object {
        const val DESCRIPTOR = "com.dhle.github.IDhizukuPolicy"
        const val TRANSACTION_RUN = IBinder.FIRST_CALL_TRANSACTION
        const val TRANSACTION_INIT = IBinder.FIRST_CALL_TRANSACTION + 1
        const val TRANSACTION_QUIT = IBinder.FIRST_CALL_TRANSACTION + 2
        const val OK = "OK"
        const val ERROR = "ERR"
    }
}
