package com.dhle.github

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.dhle.github.databinding.FragmentFreezerBinding
import com.rosan.dhizuku.api.Dhizuku

/** Página del Freezer: apps elegidas y estado congelado. */
class FreezerFragment : Fragment(R.layout.fragment_freezer) {
    private var _binding: FragmentFreezerBinding? = null
    private val binding get() = _binding!!

    private val adapter = FreezerAdapter()
    private var busy = false

    private val freezerViewModel: FreezerViewModel
        get() = ViewModelProvider(requireActivity())[FreezerViewModel::class.java]

    private val settingsViewModel: SettingsViewModel
        get() = ViewModelProvider(requireActivity())[SettingsViewModel::class.java]

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentFreezerBinding.bind(view)

        binding.freezerList.layoutManager = LinearLayoutManager(requireContext())
        binding.freezerList.adapter = adapter

        binding.selectAppsButton.setOnClickListener {
            (requireActivity() as MainActivity).openAppsTabForSelection()
        }
        binding.freezerBadge.setOnClickListener { toggleAllFrozen() }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun refresh() {
        val vm = freezerViewModel
        val rows = vm.selected.values.map { app ->
            FreezerRow(app, frozen = vm.frozen.contains(app.packageName))
        }
        adapter.submitList(rows)
        binding.emptyText.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE

        // El mismo botón congela o descongela todo; el texto accesible lo indica.
        val allFrozen = rows.isNotEmpty() && rows.all { it.frozen }
        binding.freezerBadge.contentDescription =
            getString(if (allFrozen) R.string.unfreeze_all else R.string.freeze_all)
        binding.freezerBadge.isEnabled = rows.isNotEmpty() && !busy
        binding.freezerBadge.alpha = when {
            rows.isEmpty() -> 0.4f
            busy -> 0.6f
            else -> 1f
        }
    }

    private fun toggleAllFrozen() {
        val vm = freezerViewModel
        val packages = vm.selected.keys.toList()
        if (packages.isEmpty() || busy) return

        val unfreeze = packages.all { vm.frozen.contains(it) }
        val settings = settingsViewModel

        when (settings.workMode) {
            SettingsViewModel.WorkMode.SHIZUKU -> {
                if (!ShizukuManager.hasPermission()) {
                    toast(getString(R.string.shizuku_permission_needed))
                    ShizukuManager.requestPermission()
                    return
                }
                val operation = settings.operation
                if (!unfreeze && operation == SettingsViewModel.Operation.HIDE) {
                    toast(getString(R.string.shizuku_hide_unsupported))
                    return
                }
                applyWithShizuku(packages, unfreeze, operation)
            }

            SettingsViewModel.WorkMode.DHIZUKU -> {
                if (!runCatching { Dhizuku.isPermissionGranted() }.getOrDefault(false)) {
                    toast(getString(R.string.dhizuku_permission_needed))
                    return
                }
                applyWithDhizuku(packages, unfreeze, settings.operation)
            }
        }
    }

    /** Congela o descongela con los privilegios de Shizuku (Suspend o Disable). */
    private fun applyWithShizuku(
        packages: List<String>,
        unfreeze: Boolean,
        operation: SettingsViewModel.Operation
    ) {
        val targets = packages.filter { PACKAGE_PATTERN.matches(it) }
        if (targets.isEmpty()) return

        val batchSize = settingsViewModel.effectiveBatchSize()
        val appContext = requireContext().applicationContext
        startBusy()
        Thread {
            val shell = ShizukuShell(appContext)
            val result = try {
                runBatches(
                    targets = targets,
                    batchSize = batchSize,
                    commandFor = { pkg ->
                        when {
                            unfreeze -> "pm unsuspend $pkg; pm enable $pkg"
                            operation == SettingsViewModel.Operation.SUSPEND -> "pm suspend $pkg"
                            else -> "pm disable-user $pkg"
                        }
                    },
                    runCommand = { command -> shell.runCommand(command) }
                )
            } finally {
                shell.close()
            }
            finishApply(unfreeze, result.first, result.second)
        }.start()
    }

    /** Congela o descongela con los privilegios de Dhizuku (Hide o Suspend). */
    private fun applyWithDhizuku(
        packages: List<String>,
        unfreeze: Boolean,
        operation: SettingsViewModel.Operation
    ) {
        val targets = packages.filter { PACKAGE_PATTERN.matches(it) }
        if (targets.isEmpty()) return

        val batchSize = settingsViewModel.effectiveBatchSize()
        val appContext = requireContext().applicationContext
        startBusy()
        Thread {
            val shell = DhizukuShell(appContext)
            val result = try {
                runBatches(
                    targets = targets,
                    batchSize = batchSize,
                    commandFor = { pkg ->
                        when {
                            unfreeze -> "restore $pkg"
                            operation == SettingsViewModel.Operation.HIDE -> "hide $pkg"
                            else -> "suspend $pkg"
                        }
                    },
                    runCommand = { command -> shell.runCommand(command) }
                )
            } finally {
                shell.close()
            }
            finishApply(unfreeze, result.first, result.second)
        }.start()
    }

    /**
     * Aplica los comandos en tandas de [batchSize] con una pausa entre tandas,
     * para no saturar al Device Owner en dispositivos de gama baja.
     */
    private fun runBatches(
        targets: List<String>,
        batchSize: Int,
        commandFor: (String) -> String,
        runCommand: (String) -> ShellResult
    ): Pair<List<String>, List<String>> {
        val succeeded = mutableListOf<String>()
        val failed = mutableListOf<String>()
        targets.chunked(batchSize.coerceAtLeast(1)).forEachIndexed { index, batch ->
            if (index > 0) Thread.sleep(BATCH_DELAY_MS)
            batch.forEach { pkg ->
                if (runCommand(commandFor(pkg)).success) succeeded += pkg else failed += pkg
            }
        }
        return succeeded to failed
    }

    private fun startBusy() {
        busy = true
        refresh()
    }

    /** Vuelve al hilo principal: actualiza el estado y avisa de los fallos. */
    private fun finishApply(
        unfreeze: Boolean,
        succeeded: List<String>,
        failed: List<String>
    ) {
        activity?.runOnUiThread {
            busy = false
            val vm = freezerViewModel
            if (unfreeze) vm.frozen.removeAll(succeeded.toSet()) else vm.frozen.addAll(succeeded)
            vm.persist()

            if (_binding == null) return@runOnUiThread
            refresh()
            if (failed.isNotEmpty()) toast(getString(R.string.freeze_failed, failed.size))
        }
    }

    private fun toast(message: String) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        /** Los nombres de paquete solo usan letras, números, punto y guión bajo. */
        val PACKAGE_PATTERN = Regex("[A-Za-z0-9._]+")

        /** Pausa entre tandas del ocultamiento progresivo. */
        const val BATCH_DELAY_MS = 2500L
    }
}
