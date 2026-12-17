package com.dhle.github

/** Fallo al aplicar un cambio sobre un paquete, con el detalle que devolvió el backend. */
data class PackageFailure(
    val packageName: String,
    val output: String
)

/** Resultado de aplicar una operación por tandas. */
data class BatchOutcome(
    val succeeded: List<String>,
    val failures: List<PackageFailure>,
    val cancelled: Boolean
) {
    /** Paquetes efectivamente procesados (éxito o fallo); los no tocados por cancelación no cuentan. */
    val processed: Int get() = succeeded.size + failures.size
}

/**
 * Lógica pura de tandas: procesa de a [batchSize] paquetes con una pausa entre
 * tandas, sin pasarle al servicio privilegiado más de lo que la lista tiene
 * (nada de `chunked(Int.MAX_VALUE)`), y respetando la cancelación.
 */
object BatchRunner {
    fun run(
        targets: List<String>,
        batchSize: Int,
        runFor: (String) -> ShellResult,
        delayMs: Long = 0L,
        sleep: (Long) -> Unit = { Thread.sleep(it) },
        isCancelled: () -> Boolean = { false },
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): BatchOutcome {
        val succeeded = mutableListOf<String>()
        val failures = mutableListOf<PackageFailure>()
        if (targets.isEmpty()) return BatchOutcome(succeeded, failures, cancelled = false)

        val effectiveBatch = batchSize.coerceIn(1, targets.size)
        var cancelled = false

        batches@ for ((index, batch) in targets.chunked(effectiveBatch).withIndex()) {
            if (index > 0 && delayMs > 0) {
                // Pausa interrumpible: se revisa la cancelación cada 100 ms.
                var remaining = delayMs
                while (remaining > 0) {
                    if (isCancelled()) {
                        cancelled = true
                        break@batches
                    }
                    val slice = minOf(remaining, 100L)
                    sleep(slice)
                    remaining -= slice
                }
            }
            for (pkg in batch) {
                if (isCancelled()) {
                    cancelled = true
                    break@batches
                }
                val result = runFor(pkg)
                if (result.success) {
                    succeeded += pkg
                } else {
                    failures += PackageFailure(pkg, result.output)
                }
                onProgress(succeeded.size + failures.size, targets.size)
            }
        }
        return BatchOutcome(succeeded, failures, cancelled)
    }
}
