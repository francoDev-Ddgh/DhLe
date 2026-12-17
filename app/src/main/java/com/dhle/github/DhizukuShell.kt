package com.dhle.github

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import com.rosan.dhizuku.api.Dhizuku
import com.rosan.dhizuku.api.DhizukuUserServiceArgs

/**
 * Cliente del UserService que corre en el proceso de Dhizuku.
 * Aplica Hide/Suspend sobre las apps usando [DhizukuPolicyService].
 * Los códigos de error del servicio se traducen acá a strings de la UI.
 */
class DhizukuShell(context: Context) : UserServiceClient(context) {

    override val descriptor: String = DhizukuPolicyService.DESCRIPTOR
    override val unavailableMessage: String = "Dhizuku no disponible"

    private val args = DhizukuUserServiceArgs(
        ComponentName(appContext, DhizukuPolicyService::class.java)
    )

    override fun bindService(connection: ServiceConnection): Boolean =
        Dhizuku.bindUserService(args, connection)

    override fun unbindService(connection: ServiceConnection) {
        Dhizuku.unbindUserService(connection)
    }

    override fun runCommand(action: String, packageName: String): ShellResult {
        val result = super.runCommand(action, packageName)
        if (result.success) return result
        return ShellResult(false, localizeError(result.output, packageName))
    }

    private fun localizeError(output: String, packageName: String): String {
        if (output.isBlank()) return appContext.getString(R.string.service_unavailable)
        return output.split(",").joinToString("\n") { token ->
            val code = token.substringBefore(":")
            when (code) {
                "CALLER_NOT_ALLOWED" -> appContext.getString(R.string.service_caller_not_allowed)
                "INVALID_PACKAGE" -> appContext.getString(R.string.service_invalid_package, packageName)
                "NOT_DEVICE_OWNER" -> appContext.getString(R.string.dhizuku_not_device_owner_error)
                "HIDE_FAILED" -> appContext.getString(R.string.dhizuku_hide_failed, packageName)
                "UNHIDE_FAILED" -> appContext.getString(R.string.dhizuku_unhide_failed, packageName)
                "SUSPEND_FAILED" -> appContext.getString(R.string.dhizuku_suspend_failed, packageName)
                "UNSUSPEND_FAILED" -> appContext.getString(R.string.dhizuku_unsuspend_failed, packageName)
                "SUSPEND_UNSUPPORTED_API" -> appContext.getString(R.string.suspend_unsupported_api)
                "TIMEOUT" -> appContext.getString(R.string.service_timeout)
                else -> token
            }
        }
    }
}
