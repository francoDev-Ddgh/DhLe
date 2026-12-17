package com.dhle.github

/**
 * Validación y bloqueo de nombres de paquete.
 *
 * Solo se bloquean tres paquetes: Shizuku, Dhizuku y la propia DhLe.
 * Congelar cualquiera de ellos dejaría al usuario sin la herramienta para
 * recuperarse. Las apps de sistema **no** se bloquean: DhLe es un debloater,
 * pero el usuario confirma explícitamente antes de aplicar sobre ellas.
 */
object PackageNames {
    val BLOCKED_PACKAGES: Set<String> = setOf(
        "moe.shizuku.privileged.api",
        "com.rosan.dhizuku",
        "com.dhle.github"
    )

    private val VALID_PACKAGE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

    fun isValid(packageName: String): Boolean = VALID_PACKAGE.matches(packageName)

    fun isBlocked(packageName: String): Boolean = packageName in BLOCKED_PACKAGES

    /** Un paquete es operable si el nombre es válido y no está bloqueado. */
    fun isTargetable(packageName: String): Boolean = isValid(packageName) && !isBlocked(packageName)
}
