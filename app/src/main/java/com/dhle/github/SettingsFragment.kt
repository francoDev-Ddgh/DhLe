package com.dhle.github

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.dhle.github.databinding.FragmentSettingsBinding

/** Settings: modo de trabajo y función de operación. */
class SettingsFragment : Fragment(R.layout.fragment_settings) {
    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: SettingsViewModel
        get() = ViewModelProvider(requireActivity())[SettingsViewModel::class.java]

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentSettingsBinding.bind(view)
        binding.workModeInput.setOnItemClickListener { _, _, position, _ ->
            viewModel.workMode = SettingsViewModel.WorkMode.values()[position]
            // MainActivity revalida el privilegio del nuevo modo.
            (requireActivity() as MainActivity).onWorkModeChanged()
            renderOperationOptions()
        }
    }

    override fun onResume() {
        super.onResume()
        if (_binding == null) return
        // Se re-renderiza por si el modo cambió desde la pantalla de error.
        renderWorkMode()
        renderOperationOptions()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun renderWorkMode() {
        val vm = viewModel
        val options = resources.getStringArray(R.array.work_mode_options)
        binding.workModeInput.setText(options[vm.workMode.ordinal], false)
        binding.workModeLayout.helperText = workModeHelper(vm.workMode)
    }

    /**
     * Arma el desplegable de operación según el modo de trabajo:
     * Shizuku -> Suspend/Disable; Dhizuku -> Hide/Suspend.
     */
    private fun renderOperationOptions() {
        val vm = viewModel
        val operations = vm.operationsFor(vm.workMode)
        binding.operationInput.setSimpleItems(operations.map(::operationLabel).toTypedArray())
        binding.operationInput.setText(operationLabel(vm.operation), false)
        binding.operationLayout.helperText = operationHelper(vm.operation)
        binding.operationInput.setOnItemClickListener { _, _, position, _ ->
            vm.operation = operations[position]
            binding.operationLayout.helperText = operationHelper(vm.operation)
        }
    }

    private fun operationLabel(operation: SettingsViewModel.Operation): String =
        getString(
            when (operation) {
                SettingsViewModel.Operation.HIDE -> R.string.operation_hide
                SettingsViewModel.Operation.SUSPEND -> R.string.operation_suspend
                SettingsViewModel.Operation.DISABLE -> R.string.operation_disable
            }
        )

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
                SettingsViewModel.Operation.DISABLE -> R.string.operation_disable_helper
            }
        )
}
