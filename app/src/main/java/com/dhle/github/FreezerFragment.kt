package com.dhle.github

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.dhle.github.databinding.FragmentFreezerBinding

/** Página del Freezer: apps elegidas y estado congelado (por ahora solo UI). */
class FreezerFragment : Fragment(R.layout.fragment_freezer) {
    private var _binding: FragmentFreezerBinding? = null
    private val binding get() = _binding!!

    private val adapter = FreezerAdapter()

    private val freezerViewModel: FreezerViewModel
        get() = ViewModelProvider(requireActivity())[FreezerViewModel::class.java]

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
        binding.freezerBadge.isEnabled = rows.isNotEmpty()
        binding.freezerBadge.alpha = if (rows.isEmpty()) 0.4f else 1f
    }

    private fun toggleAllFrozen() {
        val vm = freezerViewModel
        val packages = vm.selected.keys.toList()
        if (packages.isEmpty()) return

        if (packages.all { vm.frozen.contains(it) }) {
            vm.frozen.removeAll(packages.toSet())
        } else {
            vm.frozen.addAll(packages)
        }
        refresh()
    }
}
