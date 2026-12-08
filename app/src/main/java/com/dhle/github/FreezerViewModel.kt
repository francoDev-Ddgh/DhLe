package com.dhle.github

import androidx.lifecycle.ViewModel

/**
 * Estado compartido entre Freezer y Apps mientras la app vive.
 * Por ahora es solo UI: no habla con Dhizuku.
 */
class FreezerViewModel : ViewModel() {
    /** Apps del Freezer, indexadas por package. */
    val selected = LinkedHashMap<String, AppEntry>()

    /** Packages "congelados" (en memoria, sin efecto real todavía). */
    val frozen = mutableSetOf<String>()

    /** True mientras la pestaña Apps está en modo selección. */
    var selecting = false
}
