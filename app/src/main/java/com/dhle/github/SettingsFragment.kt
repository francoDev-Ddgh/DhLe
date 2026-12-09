package com.dhle.github

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.dhle.github.databinding.FragmentSettingsBinding

/** Settings: modo de trabajo y función de operación (por ahora solo UI). */
class SettingsFragment : Fragment(R.layout.fragment_settings) {
    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: SettingsViewModel
        get() = ViewModelProvider(requireActivity())[SettingsViewModel::class.java]

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentSettingsBinding.bind(view)
        setupWorkMode()
        setupOperation()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun setupWorkMode() {
        val vm = viewModel
        val options = listOf(
            getString(R.string.work_mode_shizuku),
            getString(R.string.work_mode_dhizuku)
        )
        binding.workModeInput.setAdapter(dropdownAdapter(options))
        binding.workModeInput.setText(options[vm.workMode.ordinal], false)
        binding.workModeLayout.helperText = workModeHelper(vm.workMode)
        binding.workModeInput.setOnItemClickListener { _, _, position, _ ->
            vm.workMode = SettingsViewModel.WorkMode.values()[position]
            binding.workModeLayout.helperText = workModeHelper(vm.workMode)
        }
    }

    private fun setupOperation() {
        val vm = viewModel
        val options = listOf(
            getString(R.string.operation_hide),
            getString(R.string.operation_suspend)
        )
        binding.operationInput.setAdapter(dropdownAdapter(options))
        binding.operationInput.setText(options[vm.operation.ordinal], false)
        binding.operationLayout.helperText = operationHelper(vm.operation)
        binding.operationInput.setOnItemClickListener { _, _, position, _ ->
            vm.operation = SettingsViewModel.Operation.values()[position]
            binding.operationLayout.helperText = operationHelper(vm.operation)
        }
    }

    private fun dropdownAdapter(options: List<String>) =
        ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, options)

    private fun workModeHelper(mode: SettingsViewModel.WorkMode): String =
        getString(
            when (mode) {
                SettingsViewModel.WorkMode.SHIZUKU -> R.string.work_mode_shizuku_helper
                SettingsViewModel.WorkMode.DHIZUKU -> R.string.work_mode_dhizuku_helper
            }
        )

    private fun operationHelper(operation: SettingsViewModel.Operation): String =
        getString(
            when (operation) {
                SettingsViewModel.Operation.HIDE -> R.string.operation_hide_helper
                SettingsViewModel.Operation.SUSPEND -> R.string.operation_suspend_helper
            }
        )
}
