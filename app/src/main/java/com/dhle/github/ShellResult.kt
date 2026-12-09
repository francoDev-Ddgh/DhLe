package com.dhle.github

/** Resultado de ejecutar un comando en un proceso privilegiado. */
data class ShellResult(val success: Boolean, val output: String)
