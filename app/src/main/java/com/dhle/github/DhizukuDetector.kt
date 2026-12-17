package com.dhle.github

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.rosan.dhizuku.api.Dhizuku
import com.rosan.dhizuku.api.DhizukuRequestPermissionListener
import java.util.concurrent.atomic.AtomicBoolean

/** Estado de la conexión con Dhizuku. */
enum class DhizukuStatus {
    READY,
    NOT_INSTALLED,
    NOT_ACTIVE,
    PERMISSION_DENIED
}

/**
 * Detección y conexión con el servidor Dhizuku (Device Owner).
 *
 * - Busca si Dhizuku está instalado.
 * - Lo inicializa ("despierta") cuando es posible.
 * - Comprueba si la app tiene permiso.
 */
object DhizukuDetector {
    const val DHIZUKU_PACKAGE = "com.rosan.dhizuku"

    fun isInstalled(context: Context): Boolean =
        runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(DHIZUKU_PACKAGE, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(DHIZUKU_PACKAGE, 0)
            }
        }.isSuccess

    /** Busca Dhizuku, lo inicializa y comprueba si tenemos permiso. */
    fun check(context: Context): DhizukuStatus {
        if (!isInstalled(context)) return DhizukuStatus.NOT_INSTALLED

        val initialized = runCatching { Dhizuku.init(context) }.getOrDefault(false)
        if (!initialized || !runCatching { Dhizuku.isAvailable() }.getOrDefault(false)) {
            return DhizukuStatus.NOT_ACTIVE
        }

        val granted = runCatching { Dhizuku.isPermissionGranted() }.getOrDefault(false)
        return if (granted) DhizukuStatus.READY else DhizukuStatus.PERMISSION_DENIED
    }

    /** Abre Dhizuku para activarlo o gestionarlo. */
    fun openDhizuku(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(DHIZUKU_PACKAGE)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /**
     * Pide permiso a Dhizuku. Esto "despierta" su pantalla de confirmación.
     * El resultado se entrega una sola vez: si el usuario ignora el diálogo,
     * vence a los [TIMEOUT_MS] en vez de dejar a la Activity esperando siempre.
     */
    fun requestPermission(onResult: (granted: Boolean) -> Unit) {
        val answered = AtomicBoolean(false)
        val handler = Handler(Looper.getMainLooper())

        fun deliver(granted: Boolean) {
            if (answered.compareAndSet(false, true)) onResult(granted)
        }

        val timeout = Runnable { deliver(false) }
        handler.postDelayed(timeout, TIMEOUT_MS)

        val listener = object : DhizukuRequestPermissionListener() {
            override fun onRequestPermission(grantResult: Int) {
                handler.removeCallbacks(timeout)
                deliver(grantResult == PackageManager.PERMISSION_GRANTED)
            }
        }
        runCatching { Dhizuku.requestPermission(listener) }
            .onFailure {
                handler.removeCallbacks(timeout)
                deliver(false)
            }
    }

    private const val TIMEOUT_MS = 30_000L
}
