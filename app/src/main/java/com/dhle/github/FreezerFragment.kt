package com.dhle.github

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.dhle.github.databinding.FragmentFreezerBinding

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

        // Dhizuku todavía no está implementado: en ese modo el estado es simulado.
        if (settingsViewModel.workMode != SettingsViewModel.WorkMode.SHIZUKU) {
            if (unfreeze) vm.frozen.removeAll(packages.toSet()) else vm.frozen.addAll(packages)
            refresh()
            return
        }

        if (!ShizukuManager.hasPermission()) {
            toast(getString(R.string.shizuku_permission_needed))
            ShizukuManager.requestPermission()
            return
        }

        val operation = settingsViewModel.operation
        if (!unfreeze && operation == SettingsViewModel.Operation.HIDE) {
            toast(getString(R.string.shizuku_hide_unsupported))
            return
        }
        applyWithShizuku(packages, unfreeze, operation)
    }

    /**
     * Congela o descongela las apps con los privilegios de Shizuku.
     * Descongelar revierte tanto Suspend como Disable.
     */
    private fun applyWithShizuku(
        packages: List<String>,
        unfreeze: Boolean,
        operation: SettingsViewModel.Operation
    ) {
        val targets = packages.filter { PACKAGE_PATTERN.matches(it) }
        if (targets.isEmpty()) return

        busy = true
        refresh()

        val appContext = requireContext().applicationContext
        Thread {
            val succeeded = mutableListOf<String>()
            val failed = mutableListOf<String>()
            val shell = ShizukuShell(appContext)
            try {
                targets.forEach { pkg ->
                    val command = when {
                        unfreeze -> "pm unsuspend $pkg; pm enable $pkg"
                        operation == SettingsViewModel.Operation.SUSPEND -> "pm suspend $pkg"
                        else -> "pm disable-user $pkg"
                    }
                    if (shell.runCommand(command).success) {
                        succeeded += pkg
                    } else {
                        failed += pkg
                    }
                }
            } finally {
                shell.close()
            }

            activity?.runOnUiThread {
                busy = false
                val vm = freezerViewModel
                if (unfreeze) {
                    vm.frozen.removeAll(succeeded.toSet())
                } else {
                    vm.frozen.addAll(succeeded)
                }

                if (_binding == null) return@runOnUiThread
                refresh()
                if (failed.isNotEmpty()) {
                    toast(getString(R.string.freeze_failed, failed.size))
                }
            }
        }.start()
    }

    private fun toast(message: String) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        /** Los nombres de paquete solo usan letras, números, punto y guión bajo. */
        val PACKAGE_PATTERN = Regex("[A-Za-z0-9._]+")
    }
}
