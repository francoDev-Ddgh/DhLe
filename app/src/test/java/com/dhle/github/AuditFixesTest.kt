package com.dhle.github

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageNamesTest {
    @Test
    fun nombresValidos() {
        assertTrue(PackageNames.isValid("com.example.app"))
        assertTrue(PackageNames.isValid("a.b"))
        assertTrue(PackageNames.isValid("com.example.app_2"))
    }

    @Test
    fun nombresInvalidos() {
        assertFalse(PackageNames.isValid(""))
        assertFalse(PackageNames.isValid("com"))
        assertFalse(PackageNames.isValid("1com.example"))
        assertFalse(PackageNames.isValid("com..example"))
        assertFalse(PackageNames.isValid("com.example."))
        assertFalse(PackageNames.isValid(".com.example"))
    }

    @Test
    fun metacaracteresDeShellRechazados() {
        assertFalse(PackageNames.isValid("com.evil;rm"))
        assertFalse(PackageNames.isValid("com.evil`id`"))
        assertFalse(PackageNames.isValid("com.evil\$(id)"))
        assertFalse(PackageNames.isValid("com.evil app"))
        assertFalse(PackageNames.isValid("com.evil|cat"))
    }

    @Test
    fun bloqueadosSonSoloLasTresHerramientas() {
        assertTrue(PackageNames.isBlocked("moe.shizuku.privileged.api"))
        assertTrue(PackageNames.isBlocked("com.rosan.dhizuku"))
        assertTrue(PackageNames.isBlocked("com.dhle.github"))
        // Las apps de sistema no se bloquean: DhLe es un debloater.
        assertFalse(PackageNames.isBlocked("com.android.systemui"))
        assertFalse(PackageNames.isBlocked("com.google.android.gms"))
    }

    @Test
    fun targetableExigeValidoYNoBloqueado() {
        assertTrue(PackageNames.isTargetable("com.android.systemui"))
        assertFalse(PackageNames.isTargetable("com.dhle.github"))
        assertFalse(PackageNames.isTargetable("com.evil;rm"))
    }
}

class FrozenRecordsTest {
    @Test
    fun roundTripConMetodo() {
        val record = FrozenRecord(
            SettingsViewModel.WorkMode.DHIZUKU,
            SettingsViewModel.Operation.HIDE
        )
        val decoded = FrozenRecords.decode(FrozenRecords.encode("com.example.app", record))
        assertEquals("com.example.app" to record, decoded)
    }

    @Test
    fun roundTripLegacySinMetodo() {
        val record = FrozenRecord(workMode = null, operation = null)
        val decoded = FrozenRecords.decode(FrozenRecords.encode("com.example.app", record))
        assertEquals("com.example.app" to record, decoded)
    }

    @Test
    fun entradasInvalidas() {
        assertNull(FrozenRecords.decode("sin-separador"))
        assertNull(FrozenRecords.decode("=DHIZUKU:HIDE"))
        val (pkg, record) = FrozenRecords.decode("com.example.app=FOO:BAR")!!
        assertEquals("com.example.app", pkg)
        assertNull(record.workMode)
        assertNull(record.operation)
    }
}

class BatchRunnerTest {
    @Test
    fun tandasConPausaYProgreso() {
        val sleeps = mutableListOf<Long>()
        val progress = mutableListOf<Pair<Int, Int>>()
        val outcome = BatchRunner.run(
            targets = listOf("a", "b", "c", "d", "e"),
            batchSize = 2,
            runFor = { ShellResult(true, "ok") },
            delayMs = 2_500L,
            sleep = { sleeps += it },
            onProgress = { done, total -> progress += done to total }
        )
        assertEquals(listOf("a", "b", "c", "d", "e"), outcome.succeeded)
        assertTrue(outcome.failures.isEmpty())
        assertFalse(outcome.cancelled)
        assertEquals(5, outcome.processed)
        // 2 tandas con pausa de 2500 (cortes de 100 ms).
        assertEquals(50, sleeps.size)
        assertEquals(listOf(1 to 5, 2 to 5, 3 to 5, 4 to 5, 5 to 5), progress)
    }

    @Test
    fun fallosConservanElDetalle() {
        val outcome = BatchRunner.run(
            targets = listOf("a", "b", "c"),
            batchSize = 10,
            runFor = { pkg ->
                if (pkg == "b") ShellResult(false, "No se pudo suspender b") else ShellResult(true, "")
            }
        )
        assertEquals(listOf("a", "c"), outcome.succeeded)
        assertEquals(1, outcome.failures.size)
        assertEquals("b", outcome.failures[0].packageName)
        assertEquals("No se pudo suspender b", outcome.failures[0].output)
    }

    @Test
    fun tamanoTodasNoRompeNiPausa() {
        val outcome = BatchRunner.run(
            targets = listOf("a", "b", "c"),
            batchSize = Int.MAX_VALUE,
            runFor = { ShellResult(true, "") },
            delayMs = 2_500L,
            sleep = { throw AssertionError("no debería pausar en una sola tanda") }
        )
        assertEquals(3, outcome.processed)
        assertFalse(outcome.cancelled)
    }

    @Test
    fun cancelacionCortaAmitadDeTanda() {
        var cancelled = false
        val outcome = BatchRunner.run(
            targets = listOf("a", "b", "c", "d"),
            batchSize = 4,
            runFor = { pkg ->
                cancelled = true // el usuario cancela tras el primer paquete
                ShellResult(true, "ok-$pkg")
            },
            isCancelled = { cancelled }
        )
        assertEquals(listOf("a"), outcome.succeeded)
        assertTrue(outcome.cancelled)
        assertEquals(1, outcome.processed)
    }
}
