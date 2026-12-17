package com.dhle.github

import android.os.Bundle
import android.view.View
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.dhle.github.databinding.FragmentSettingsBinding

/** Settings: modo de trabajo y función de operación. */
class SettingsFragment : Fragment(R.layout.fragment_settings) {
    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private var suppressWorkModeListener = false

    private val viewModel: SettingsViewModel
        get() = ViewModelProvider(requireActivity())[SettingsViewModel::class.java]

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentSettingsBinding.bind(view)

        binding.workModeToggle.addOnButtonCheckedChangedListener { _, checkedId, isChecked ->
            if (!isChecked || suppressWorkModeListener) return@addOnButtonCheckedChangedListener
            val mode = when (checkedId) {
                R.id.workModeShizukuButton -> SettingsViewModel.WorkMode.SHIZUKU
                R.id.workModeDhizukuButton -> SettingsViewModel.WorkMode.DHIZUKU
                else -> return@addOnButtonCheckedChangedListener
            }
            if (viewModel.workMode != mode) {
                viewModel.workMode = mode
                // MainActivity revalida el privilegio del nuevo modo.
                (requireActivity() as MainActivity).onWorkModeChanged()
                renderOperationOptions()
                renderBatchOptions()
                binding.workModeHelperText.text = workModeHelper(mode)
            }
        }

        binding.customBatchInput.setText(viewModel.customBatch.toString())
        binding.customBatchInput.doAfterTextChanged { editable ->
            val value = editable?.toString()?.toIntOrNull()
            if (value != null && value in 1..999) {
                viewModel.customBatch = value
                binding.customBatchLayout.error = null
                binding.batchLayout.helperText = batchHelper()
            } else {
                binding.customBatchLayout.error = getString(R.string.batch_custom_invalid)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (_binding == null) return
        // Se re-renderiza por si el modo cambió desde la pantalla de error.
        renderWorkMode()
        renderOperationOptions()
        renderBatchOptions()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun renderWorkMode() {
        val vm = viewModel
        suppressWorkModeListener = true
        try {
            binding.workModeToggle.check(
                when (vm.workMode) {
                    SettingsViewModel.WorkMode.SHIZUKU -> R.id.workModeShizukuButton
                    SettingsViewModel.WorkMode.DHIZUKU -> R.id.workModeDhizukuButton
                }
            )
        } finally {
            suppressWorkModeListener = false
        }
        binding.workModeHelperText.text = workModeHelper(vm.workMode)
    }

    /**
     * Arma el desplegable de operación según el modo de trabajo:
     * Shizuku -> Suspend/Disable; Dhizuku -> Hide/Suspend.
     * La lista sale del ViewModel, que ya garantiza que la operación activa es válida.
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

    /** Tandas disponibles: 1/2/3/Personalizado y, con Shizuku, "Todas a la vez". */
    private fun renderBatchOptions() {
        val vm = viewModel
        val options = vm.batchOptionsFor(vm.workMode)

        binding.batchInput.setSimpleItems(options.map(::batchLabel).toTypedArray())
        binding.batchInput.setText(batchLabel(vm.batch), false)
        binding.customBatchLayout.visibility =
            if (vm.batch == SettingsViewModel.BatchSize.CUSTOM) View.VISIBLE else View.GONE
        binding.batchLayout.helperText = batchHelper()

        binding.batchInput.setOnItemClickListener { _, _, position, _ ->
            vm.batch = options[position]
            binding.customBatchLayout.visibility =
                if (vm.batch == SettingsViewModel.BatchSize.CUSTOM) View.VISIBLE else View.GONE
            binding.batchLayout.helperText = batchHelper()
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

    private fun batchLabel(batch: SettingsViewModel.BatchSize): String =
        getString(
            when (batch) {
                SettingsViewModel.BatchSize.ONE -> R.string.batch_one
                SettingsViewModel.BatchSize.TWO -> R.string.batch_two
                SettingsViewModel.BatchSize.THREE -> R.string.batch_three
                SettingsViewModel.BatchSize.CUSTOM -> R.string.batch_custom
                SettingsViewModel.BatchSize.ALL -> R.string.batch_all
            }
        )

    private fun batchHelper(): String {
        val vm = viewModel
        return if (vm.batch == SettingsViewModel.BatchSize.ALL) {
            getString(R.string.batch_all_helper)
        } else {
            getString(R.string.batch_helper, vm.effectiveBatchSize())
        }
    }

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
