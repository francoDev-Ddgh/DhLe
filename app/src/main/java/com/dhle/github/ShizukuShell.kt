package com.dhle.github

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import rikka.shizuku.Shizuku

/**
 * Cliente del UserService que corre en el proceso de Shizuku.
 * Pide acciones estructuradas (suspend/unsuspend/disable/enable/restore/status);
 * el servicio las traduce a comandos `pm` concretos. Nunca viaja texto de shell libre.
 */
class ShizukuShell(context: Context) : UserServiceClient(context) {

    override val descriptor: String = ShizukuShellService.DESCRIPTOR
    override val unavailableMessage: String = "Shizuku no disponible"

    private val args = Shizuku.UserServiceArgs(
        ComponentName(appContext, ShizukuShellService::class.java)
    )
        .daemon(false)
        .processNameSuffix("shell")
        .debuggable(false)
        .version(1)

    override fun bindService(connection: ServiceConnection): Boolean {
        Shizuku.bindUserService(args, connection)
        return true
    }

    override fun unbindService(connection: ServiceConnection) {
        Shizuku.unbindUserService(args, connection, true)
    }
}
