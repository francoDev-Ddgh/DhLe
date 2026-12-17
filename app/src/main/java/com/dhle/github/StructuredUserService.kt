package com.dhle.github

import android.os.Binder
import android.os.IBinder
import android.os.Parcel

/**
 * Base de los UserServices que corren dentro de Shizuku/Dhizuku.
 *
 * El protocolo es estructurado: llega una **acción** y un **paquete**, nunca
 * texto de shell libre. Antes de ejecutar, la clase base:
 * 1. Verifica que el llamante sea la propia DhLe (`isCallerAllowed`, a
 *    implementar por subclase según el proceso donde corre).
 * 2. Valida que el paquete sea un nombre válido y no esté bloqueado
 *    (Shizuku/Dhizuku/DhLe) con [PackageNames.isTargetable].
 *
 * Las transacciones reservadas de cada servidor (init/quit de Dhizuku,
 * destroy de Shizuku) se declaran en `reservedTransactions`; las que no
 * esperan respuesta se listan además en `reservedNoReplyTransactions`.
 */
abstract class StructuredUserService : Binder() {

    protected abstract val descriptor: String
    protected abstract val reservedTransactions: Set<Int>
    protected open val reservedNoReplyTransactions: Set<Int> = emptySet()

    /** ¿El UID llamante corresponde a DhLe? `enforceInterface` solo valida un string público. */
    protected abstract fun isCallerAllowed(): Boolean

    /** Ejecuta la acción ya validada. Debe responder con [ok] o [error]. */
    protected abstract fun execute(action: String, pkg: String): String

    override fun getInterfaceDescriptor(): String = descriptor

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code in reservedNoReplyTransactions) return true
        if (code in reservedTransactions) {
            reply?.writeNoException()
            return true
        }
        if (code != TRANSACTION_RUN) return super.onTransact(code, data, reply, flags)

        data.enforceInterface(descriptor)
        val action = data.readString().orEmpty()
        val pkg = data.readString().orEmpty()
        val result = when {
            !isCallerAllowed() -> error("CALLER_NOT_ALLOWED")
            !PackageNames.isTargetable(pkg) -> error("INVALID_PACKAGE:$pkg")
            else -> execute(action, pkg)
        }
        reply?.apply {
            writeNoException()
            writeString(result)
        }
        return true
    }

    protected fun ok(output: String = ""): String =
        if (output.isEmpty()) "$OK\u0000" else "$OK\u0000$output"

    protected fun error(message: String): String = "$ERROR\u0000$message"

    companion object {
        const val TRANSACTION_RUN = IBinder.FIRST_CALL_TRANSACTION
        const val OK = "OK"
        const val ERROR = "ERR"

        const val ACTION_HIDE = "hide"
        const val ACTION_UNHIDE = "unhide"
        const val ACTION_SUSPEND = "suspend"
        const val ACTION_UNSUSPEND = "unsuspend"
        const val ACTION_DISABLE = "disable"
        const val ACTION_ENABLE = "enable"
        const val ACTION_RESTORE = "restore"
        const val ACTION_STATUS = "status"
    }
}
