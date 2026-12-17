package com.dhle.github

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Binder
import android.os.Build

/**
 * UserService de Dhizuku: se ejecuta dentro de su proceso, que es el Device
 * Owner, así que acá sí se puede usar [DevicePolicyManager] de verdad.
 *
 * Acciones: `hide`, `unhide`, `suspend`, `unsuspend`, `restore`
 * (revierte suspend + hide) y `status` (devuelve `hidden=...;suspended=...`
 * para reconciliar el estado guardado con el real).
 *
 * Dhizuku la instancia por reflexión, por eso el constructor con Context y las
 * reglas de R8. El admin usado es siempre el de Dhizuku, buscado en cada
 * llamada (no cacheado al construir el servicio).
 */
class DhizukuPolicyService(context: Context) : StructuredUserService() {
    private val serviceContext: Context = context.applicationContext ?: context
    private val devicePolicyManager =
        serviceContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    override val descriptor: String = DESCRIPTOR
    override val reservedTransactions: Set<Int> = setOf(TRANSACTION_INIT, TRANSACTION_QUIT)
    override val reservedNoReplyTransactions: Set<Int> = setOf(TRANSACTION_INIT, TRANSACTION_QUIT)

    override fun isCallerAllowed(): Boolean {
        val packages = runCatching {
            serviceContext.packageManager.getPackagesForUid(Binder.getCallingUid())?.toList()
        }.getOrNull()
        // Ojo: el Context acá es el del proceso servidor (Dhizuku), por eso
        // el paquete esperado es el literal de DhLe, no context.packageName.
        return packages != null && "com.dhle.github" in packages
    }

    override fun execute(action: String, pkg: String): String {
        val admin = currentAdmin() ?: return error("NOT_DEVICE_OWNER")
        return try {
            when (action) {
                ACTION_HIDE -> if (devicePolicyManager.setApplicationHidden(admin, pkg, true)) {
                    ok()
                } else {
                    error("HIDE_FAILED")
                }

                ACTION_UNHIDE -> if (devicePolicyManager.setApplicationHidden(admin, pkg, false)) {
                    ok()
                } else {
                    error("UNHIDE_FAILED")
                }

                ACTION_SUSPEND -> {
                    setSuspended(pkg, true)
                    ok()
                }

                ACTION_UNSUSPEND -> {
                    setSuspended(pkg, false)
                    ok()
                }

                ACTION_RESTORE -> restore(pkg)

                ACTION_STATUS -> {
                    val hidden = runCatching {
                        devicePolicyManager.isApplicationHidden(admin, pkg)
                    }.getOrDefault(false)
                    val suspended = isSuspended(pkg)
                    ok("hidden=$hidden;suspended=$suspended")
                }

                else -> error("UNKNOWN_ACTION:$action")
            }
        } catch (e: IllegalStateException) {
            error(e.message ?: "ERROR")
        } catch (e: Exception) {
            error(e.message ?: e.javaClass.simpleName)
        }
    }

    /** Revierte suspend + hide intentando ambas; si alguna falla, se informa esa falla. */
    private fun restore(pkg: String): String {
        val failures = mutableListOf<String>()
        try {
            setSuspended(pkg, false)
        } catch (e: Exception) {
            failures += (e.message ?: "UNSUSPEND_FAILED")
        }
        try {
            if (!devicePolicyManager.setApplicationHidden(currentAdmin() ?: return error("NOT_DEVICE_OWNER"), pkg, false)) {
                failures += "UNHIDE_FAILED"
            }
        } catch (e: Exception) {
            failures += (e.message ?: "UNHIDE_FAILED")
        }
        return if (failures.isEmpty()) ok() else error(failures.joinToString(","))
    }

    private fun setSuspended(pkg: String, suspended: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            throw IllegalStateException("SUSPEND_UNSUPPORTED_API")
        }
        val admin = currentAdmin() ?: throw IllegalStateException("NOT_DEVICE_OWNER")
        val failed = devicePolicyManager.setPackagesSuspended(admin, arrayOf(pkg), suspended)
        if (failed != null && failed.contains(pkg)) {
            throw IllegalStateException(
                if (suspended) "SUSPEND_FAILED" else "UNSUSPEND_FAILED"
            )
        }
    }

    private fun isSuspended(pkg: String): Boolean {
        // PackageManager.isPackageSuspended es API 29 (setPackagesSuspended es 28).
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return runCatching {
            serviceContext.packageManager.isPackageSuspended(pkg)
        }.getOrDefault(false)
    }

    /** El admin de Dhizuku es el Device Owner activo de ese paquete concreto. */
    private fun currentAdmin() = devicePolicyManager.activeAdmins?.firstOrNull {
        it.packageName == DHIZUKU_PACKAGE && devicePolicyManager.isDeviceOwnerApp(it.packageName)
    }

    companion object {
        const val DESCRIPTOR = "com.dhle.github.IDhizukuPolicy"
        const val DHIZUKU_PACKAGE = "com.rosan.dhizuku"
        const val TRANSACTION_INIT = android.os.IBinder.FIRST_CALL_TRANSACTION + 1
        const val TRANSACTION_QUIT = android.os.IBinder.FIRST_CALL_TRANSACTION + 2
    }
}
