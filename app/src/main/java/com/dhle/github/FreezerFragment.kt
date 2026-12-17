package com.dhle.github

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.dhle.github.databinding.FragmentFreezerBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Página del Freezer: apps elegidas y estado congelado.
 *
 * Congelar usa el backend/operación de Settings solo sobre lo que todavía no
 * está congelado. Descongelar revierte cada app con el backend con el que se
 * congeló (guardado en su [FrozenRecord]), nunca marcando como éxito algo que
 * el sistema no pudo revertir.
 */
class FreezerFragment : Fragment(R.layout.fragment_freezer) {
    private var _binding: FragmentFreezerBinding? = null
    private val binding get() = _binding!!

    private val adapter = FreezerAdapter()

    private val freezerViewModel: FreezerViewModel
        get() = ViewModelProvider(requireActivity())[FreezerViewModel::class.java]

    private val settingsViewModel: SettingsViewModel
        get() = ViewModelProvider(requireActivity())[SettingsViewModel::class.java]

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentFreezerBinding.bind(view)

        binding.freezerList.layoutManager = LinearLayoutManager(requireContext())
        binding.freezerList.adapter = adapter
        adapter.onToggleFrozen = { row -> toggleSingle(row) }

        binding.selectAppsButton.setOnClickListener {
            (requireActivity() as MainActivity).openAppsTabForSelection()
        }
        binding.freezerBadge.setOnClickListener { toggleAllFrozen() }
        binding.cancelOperationButton.setOnClickListener {
            freezerViewModel.cancelRequested = true
            renderProgress()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
        reconcileFrozenState()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun refresh() {
        if (_binding == null || !isAdded) return
        val vm = freezerViewModel
        val rows = vm.selected.values.map { app ->
            FreezerRow(app, frozen = vm.isFrozen(app.packageName))
        }
        adapter.submitList(rows)
        binding.emptyText.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE

        val allFrozen = rows.isNotEmpty() && rows.all { it.frozen }
        val badgeText = getString(if (allFrozen) R.string.unfreeze_all else R.string.freeze_all)
        binding.freezerBadge.text = badgeText
        binding.freezerBadge.contentDescription = badgeText

        val busy = vm.operationInProgress
        binding.freezerBadge.isEnabled = rows.isNotEmpty() && !busy
        binding.freezerBadge.alpha = when {
            rows.isEmpty() -> 0.4f
            busy -> 0.6f
            else -> 1f
        }
        adapter.setActionsEnabled(!busy)

        renderBackendStatus()
        renderProgress()
    }

    private fun renderBackendStatus() {
        if (_binding == null || !isAdded) return
        val settings = settingsViewModel
        val ready = when (settings.workMode) {
            SettingsViewModel.WorkMode.SHIZUKU -> ShizukuManager.hasPermission()
            SettingsViewModel.WorkMode.DHIZUKU ->
                DhizukuDetector.check(requireContext()) == DhizukuStatus.READY
        }
        binding.backendStatusChip.text = getString(
            R.string.backend_status,
            backendLabel(settings.workMode),
            operationLabel(settings.operation),
            getString(
                if (ready) R.string.backend_ready else R.string.backend_not_ready
            )
        )
    }

    private fun renderProgress() {
        if (_binding == null) return
        val vm = freezerViewModel
        binding.operationProgressLayout.visibility =
            if (vm.operationInProgress) View.VISIBLE else View.GONE
        if (!vm.operationInProgress) return

        val total = maxOf(vm.progressTotal, 1)
        val done = vm.progressDone.coerceIn(0, total)
        binding.operationProgress.setProgressCompat(done * 100 / total, true)
        binding.operationProgressText.text =
            getString(R.string.operation_progress, done, total)
        binding.cancelOperationButton.isEnabled = !vm.cancelRequested
        binding.cancelOperationButton.text = getString(
            if (vm.cancelRequested) R.string.operation_cancelling else R.string.cancel_operation
        )
    }

    // --- Congelar / descongelar -------------------------------------------------

    private fun toggleSingle(row: FreezerRow) {
        val vm = freezerViewModel
        if (vm.operationInProgress) return
        val pkg = row.app.packageName
        if (!PackageNames.isTargetable(pkg)) return

        if (row.frozen) {
            applyUnfreeze(listOf(pkg))
        } else if (row.app.isSystem) {
            confirmFreeze(listOf(row.app)) { startFreeze(listOf(pkg)) }
        } else {
            startFreeze(listOf(pkg))
        }
    }

    private fun toggleAllFrozen() {
        val vm = freezerViewModel
        val apps = vm.selected.values.filter { PackageNames.isTargetable(it.packageName) }
        if (apps.isEmpty() || vm.operationInProgress) return

        val toFreeze = apps.filter { !vm.isFrozen(it.packageName) }
        if (toFreeze.isNotEmpty()) {
            if (toFreeze.any { it.isSystem }) {
                confirmFreeze(toFreeze) {
                    startFreeze(toFreeze.map { it.packageName })
                }
            } else {
                startFreeze(toFreeze.map { it.packageName })
            }
        } else {
            confirmUnfreeze(apps.size) {
                applyUnfreeze(apps.map { it.packageName })
            }
        }
    }

    private fun confirmFreeze(apps: List<AppEntry>, onConfirm: () -> Unit) {
        val settings = settingsViewModel
        var message = getString(
            R.string.freeze_confirm_message,
            apps.size,
            backendLabel(settings.workMode),
            operationLabel(settings.operation)
        )
        if (apps.any { it.isSystem }) {
            message += "\n\n" + getString(R.string.freeze_system_warning)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.freeze_confirm_title)
            .setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.freeze_all) { _, _ -> onConfirm() }
            .show()
    }

    private fun confirmUnfreeze(count: Int, onConfirm: () -> Unit) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.unfreeze_confirm_title)
            .setMessage(getString(R.string.unfreeze_confirm_message, count))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.unfreeze_all) { _, _ -> onConfirm() }
            .show()
    }

    /** Congela paquetes todavía no congelados con el backend/operación actuales de Settings. */
    private fun startFreeze(packages: List<String>) {
        val settings = settingsViewModel
        when (settings.workMode) {
            SettingsViewModel.WorkMode.SHIZUKU -> {
                if (!ShizukuManager.hasPermission()) {
                    toast(getString(R.string.shizuku_permission_needed))
                    ShizukuManager.requestPermission()
                    return
                }
                if (settings.operation == SettingsViewModel.Operation.HIDE) {
                    toast(getString(R.string.operation_unsupported))
                    return
                }
                applyWithShizuku(packages, settings.operation)
            }

            SettingsViewModel.WorkMode.DHIZUKU -> {
                if (DhizukuDetector.check(requireContext()) != DhizukuStatus.READY) {
                    toast(getString(R.string.dhizuku_permission_needed))
                    return
                }
                if (settings.operation == SettingsViewModel.Operation.DISABLE) {
                    toast(getString(R.string.operation_unsupported))
                    return
                }
                applyWithDhizuku(packages, settings.operation)
            }
        }
    }

    private fun applyWithShizuku(packages: List<String>, operation: SettingsViewModel.Operation) {
        val targets = packages.filter { PackageNames.isTargetable(it) }
        if (targets.isEmpty()) return

        val action = when (operation) {
            SettingsViewModel.Operation.DISABLE -> StructuredUserService.ACTION_DISABLE
            else -> StructuredUserService.ACTION_SUSPEND
        }
        val appContext = requireContext().applicationContext
        val vm = freezerViewModel
        val batchSize = settingsViewModel.effectiveBatchSize()
        startBusy(targets.size)
        Thread({
            val shell = ShizukuShell(appContext)
            val outcome = try {
                BatchRunner.run(
                    targets = targets,
                    batchSize = batchSize,
                    runFor = { pkg -> shell.runCommand(action, pkg) },
                    delayMs = BATCH_DELAY_MS,
                    isCancelled = { vm.cancelRequested },
                    onProgress = { done, total -> updateProgress(vm, done, total) }
                )
            } finally {
                shell.close()
            }
            finishOperation(
                vm,
                succeeded = outcome.succeeded,
                failures = outcome.failures,
                cancelled = outcome.cancelled,
                recordForSuccess = FrozenRecord(SettingsViewModel.WorkMode.SHIZUKU, operation)
            )
        }, "dhle-freeze-shizuku").start()
    }

    private fun applyWithDhizuku(packages: List<String>, operation: SettingsViewModel.Operation) {
        val targets = packages.filter { PackageNames.isTargetable(it) }
        if (targets.isEmpty()) return

        val action = when (operation) {
            SettingsViewModel.Operation.SUSPEND -> StructuredUserService.ACTION_SUSPEND
            else -> StructuredUserService.ACTION_HIDE
        }
        val appContext = requireContext().applicationContext
        val vm = freezerViewModel
        val batchSize = settingsViewModel.effectiveBatchSize()
        startBusy(targets.size)
        Thread({
            val shell = DhizukuShell(appContext)
            val outcome = try {
                BatchRunner.run(
                    targets = targets,
                    batchSize = batchSize,
                    runFor = { pkg -> shell.runCommand(action, pkg) },
                    delayMs = BATCH_DELAY_MS,
                    isCancelled = { vm.cancelRequested },
                    onProgress = { done, total -> updateProgress(vm, done, total) }
                )
            } finally {
                shell.close()
            }
            finishOperation(
                vm,
                succeeded = outcome.succeeded,
                failures = outcome.failures,
                cancelled = outcome.cancelled,
                recordForSuccess = FrozenRecord(SettingsViewModel.WorkMode.DHIZUKU, operation)
            )
        }, "dhle-freeze-dhizuku").start()
    }

    /**
     * Descongela cada paquete con el backend con el que fue congelado. Si ese
     * backend no está listo, esos paquetes quedan como fallidos (y siguen
     * marcados congelados) en vez de fingir una reversión.
     */
    private fun applyUnfreeze(packages: List<String>) {
        val vm = freezerViewModel
        if (vm.operationInProgress) return
        val targets = packages.filter { PackageNames.isTargetable(it) }
        if (targets.isEmpty()) return

        val currentMode = settingsViewModel.workMode
        val groups = targets.groupBy { pkg ->
            vm.frozenRecords[pkg]?.workMode ?: currentMode
        }

        val readyGroups = linkedMapOf<SettingsViewModel.WorkMode, List<String>>()
        val failures = mutableListOf<PackageFailure>()
        for ((mode, pkgs) in groups) {
            val ready = when (mode) {
                SettingsViewModel.WorkMode.SHIZUKU -> ShizukuManager.hasPermission()
                SettingsViewModel.WorkMode.DHIZUKU ->
                    DhizukuDetector.check(requireContext()) == DhizukuStatus.READY
            }
            if (ready) {
                readyGroups[mode] = pkgs
            } else {
                val reason = getString(
                    when (mode) {
                        SettingsViewModel.WorkMode.SHIZUKU -> R.string.shizuku_permission_needed
                        SettingsViewModel.WorkMode.DHIZUKU -> R.string.dhizuku_permission_needed
                    }
                )
                pkgs.forEach { failures += PackageFailure(it, reason) }
            }
        }

        if (readyGroups.isEmpty()) {
            if (failures.isNotEmpty()) showFailures(failures)
            return
        }

        val appContext = requireContext().applicationContext
        val batchSize = settingsViewModel.effectiveBatchSize()
        val total = readyGroups.values.sumOf { it.size }
        startBusy(total)
        Thread({
            val succeeded = mutableListOf<String>()
            val allFailures = failures.toMutableList()
            var cancelled = false
            var completedBefore = 0

            for ((mode, pkgs) in readyGroups) {
                if (vm.cancelRequested) {
                    cancelled = true
                    break
                }
                val shell: ShellClient = when (mode) {
                    SettingsViewModel.WorkMode.SHIZUKU -> ShizukuShell(appContext)
                    SettingsViewModel.WorkMode.DHIZUKU -> DhizukuShell(appContext)
                }
                val outcome = try {
                    BatchRunner.run(
                        targets = pkgs,
                        batchSize = batchSize,
                        runFor = { pkg ->
                            shell.runCommand(StructuredUserService.ACTION_RESTORE, pkg)
                        },
                        delayMs = BATCH_DELAY_MS,
                        isCancelled = { vm.cancelRequested },
                        onProgress = { done, _ -> updateProgress(vm, completedBefore + done, total) }
                    )
                } finally {
                    shell.close()
                }
                succeeded += outcome.succeeded
                allFailures += outcome.failures
                completedBefore += outcome.processed
                if (outcome.cancelled) {
                    cancelled = true
                    break
                }
            }

            finishOperation(
                vm,
                succeeded = succeeded,
                failures = allFailures,
                cancelled = cancelled,
                recordForSuccess = null
            )
        }, "dhle-unfreeze").start()
    }

    // --- Estado / progreso ------------------------------------------------------

    private fun startBusy(total: Int) {
        val vm = freezerViewModel
        vm.operationInProgress = true
        vm.cancelRequested = false
        vm.progressTotal = total
        vm.progressDone = 0
        refresh()
    }

    private fun updateProgress(vm: FreezerViewModel, done: Int, total: Int) {
        vm.progressDone = done
        vm.progressTotal = total
        activity?.runOnUiThread {
            if (_binding != null) renderProgress()
        }
    }

    /** Vuelve al hilo principal: actualiza el estado y avisa de los fallos con detalle. */
    private fun finishOperation(
        vm: FreezerViewModel,
        succeeded: List<String>,
        failures: List<PackageFailure>,
        cancelled: Boolean,
        recordForSuccess: FrozenRecord?
    ) {
        activity?.runOnUiThread {
            vm.operationInProgress = false
            vm.cancelRequested = false
            vm.progressDone = 0
            vm.progressTotal = 0

            if (recordForSuccess != null) {
                succeeded.forEach { vm.markFrozen(it, recordForSuccess) }
            } else {
                vm.markUnfrozen(succeeded)
            }
            vm.persist()

            if (_binding == null) return@runOnUiThread
            refresh()

            when {
                failures.isNotEmpty() -> showFailures(failures)
                cancelled -> toast(
                    getString(
                        if (succeeded.isNotEmpty()) {
                            R.string.operation_cancelled_partial
                        } else {
                            R.string.operation_cancelled
                        },
                        succeeded.size
                    )
                )

                succeeded.isNotEmpty() -> toast(
                    getString(R.string.operation_applied, succeeded.size)
                )
            }
        }
    }

    private fun showFailures(failures: List<PackageFailure>) {
        if (!isAdded) return
        val first = failures.first()
        val detail = first.output.ifBlank { getString(R.string.service_unavailable) }
        val message = getString(R.string.freeze_failed, failures.size) + "\n" +
            getString(R.string.operation_failure_detail, first.packageName, detail)
        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
    }

    /**
     * Contrasta lo guardado con el sistema: si una app figura congelada pero el
     * backend dice que ya no lo está (o al revés), se corrige el registro.
     * Si el backend no está listo, no se toca nada.
     */
    private fun reconcileFrozenState() {
        val vm = freezerViewModel
        if (vm.reconciling || vm.operationInProgress) return
        val snapshot = vm.frozenRecords.toMap()
        // Sin registros también hay trabajo: descubrir congelados hechos fuera de DhLe.
        if (vm.selected.isEmpty()) return

        vm.reconciling = true
        val currentMode = settingsViewModel.workMode
        val selectedSnapshot = vm.selected.keys.toList()
        val appContext = requireContext().applicationContext

        Thread({
            val corrections = mutableMapOf<String, FrozenRecord?>()
            try {
                val groups = selectedSnapshot.groupBy { pkg ->
                    snapshot[pkg]?.workMode ?: currentMode
                }
                for ((mode, pkgs) in groups) {
                    val ready = when (mode) {
                        SettingsViewModel.WorkMode.SHIZUKU -> ShizukuManager.hasPermission()
                        SettingsViewModel.WorkMode.DHIZUKU ->
                            DhizukuDetector.check(appContext) == DhizukuStatus.READY
                    }
                    if (!ready) continue

                    val shell: ShellClient = when (mode) {
                        SettingsViewModel.WorkMode.SHIZUKU -> ShizukuShell(appContext)
                        SettingsViewModel.WorkMode.DHIZUKU -> DhizukuShell(appContext)
                    }
                    try {
                        for (pkg in pkgs) {
                            val result = shell.runCommand(
                                StructuredUserService.ACTION_STATUS, pkg
                            )
                            if (!result.success) continue
                            val frozenNow = when (mode) {
                                SettingsViewModel.WorkMode.DHIZUKU ->
                                    result.output.contains("hidden=true") ||
                                        result.output.contains("suspended=true")

                                SettingsViewModel.WorkMode.SHIZUKU ->
                                    result.output.contains("disabled=true") ||
                                        result.output.contains("suspended=true")
                            }
                            val wasFrozen = pkg in snapshot
                            if (wasFrozen && !frozenNow) {
                                corrections[pkg] = null
                            } else if (!wasFrozen && frozenNow) {
                                corrections[pkg] = FrozenRecord(
                                    workMode = mode,
                                    operation = when (mode) {
                                        SettingsViewModel.WorkMode.DHIZUKU ->
                                            if (result.output.contains("hidden=true")) {
                                                SettingsViewModel.Operation.HIDE
                                            } else {
                                                SettingsViewModel.Operation.SUSPEND
                                            }

                                        SettingsViewModel.WorkMode.SHIZUKU ->
                                            if (result.output.contains("disabled=true")) {
                                                SettingsViewModel.Operation.DISABLE
                                            } else {
                                                SettingsViewModel.Operation.SUSPEND
                                            }
                                    }
                                )
                            }
                        }
                    } finally {
                        shell.close()
                    }
                }
            } finally {
                vm.reconciling = false
            }

            if (corrections.isNotEmpty()) {
                activity?.runOnUiThread {
                    var changed = false
                    for ((pkg, newRecord) in corrections) {
                        if (pkg !in vm.selected) continue
                        if (vm.frozenRecords[pkg] != snapshot[pkg]) continue
                        if (newRecord == null) {
                            vm.frozenRecords.remove(pkg)
                        } else {
                            vm.frozenRecords[pkg] = newRecord
                        }
                        changed = true
                    }
                    if (changed) {
                        vm.persist()
                        if (_binding != null) refresh()
                    }
                }
            }
        }, "dhle-reconcile").start()
    }

    // --- Textos -----------------------------------------------------------------

    private fun backendLabel(mode: SettingsViewModel.WorkMode): String = getString(
        when (mode) {
            SettingsViewModel.WorkMode.SHIZUKU -> R.string.work_mode_shizuku
            SettingsViewModel.WorkMode.DHIZUKU -> R.string.work_mode_dhizuku
        }
    )

    private fun operationLabel(operation: SettingsViewModel.Operation): String = getString(
        when (operation) {
            SettingsViewModel.Operation.HIDE -> R.string.operation_hide
            SettingsViewModel.Operation.SUSPEND -> R.string.operation_suspend
            SettingsViewModel.Operation.DISABLE -> R.string.operation_disable
        }
    )

    private fun toast(message: String) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        /** Pausa entre tandas del ocultamiento progresivo. */
        const val BATCH_DELAY_MS = 2500L
    }
}
