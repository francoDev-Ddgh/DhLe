package com.dhle.github

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.activity.OnBackPressedCallback
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.dhle.github.databinding.FragmentAppsBinding

class AppsFragment : Fragment(R.layout.fragment_apps) {
    private enum class Filter { ALL, USER, SYSTEM }

    private var _binding: FragmentAppsBinding? = null
    private val binding get() = _binding!!

    private val adapter = AppsAdapter()
    private var allApps: List<AppEntry> = emptyList()
    private var filter = Filter.ALL
    private var query = ""
    private var searchExpanded = false

    // Con la búsqueda abierta, "Atrás" la cierra en vez de cambiar de pestaña.
    private val searchBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = collapseSearch()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentAppsBinding.bind(view)

        binding.appsList.layoutManager = LinearLayoutManager(requireContext())
        binding.appsList.adapter = adapter

        binding.toolbar.inflateMenu(R.menu.apps_toolbar_menu)
        renderFilterMenu()
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_search -> {
                    toggleSearch()
                    true
                }
                R.id.filter_all -> {
                    setFilter(Filter.ALL)
                    true
                }
                R.id.filter_user -> {
                    setFilter(Filter.USER)
                    true
                }
                R.id.filter_system -> {
                    setFilter(Filter.SYSTEM)
                    true
                }
                else -> false
            }
        }

        binding.searchInput.doAfterTextChanged { editable ->
            query = editable?.toString().orEmpty()
            applyFilters()
        }

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, searchBackCallback)

        loadApps()
    }

    override fun onResume() {
        super.onResume()
        // Solo interceptar "Atrás" cuando esta página está visible.
        searchBackCallback.isEnabled = searchExpanded
    }

    override fun onPause() {
        super.onPause()
        searchBackCallback.isEnabled = false
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun toggleSearch() {
        if (searchExpanded) collapseSearch() else expandSearch()
    }

    private fun expandSearch() {
        searchExpanded = true
        binding.searchLayout.visibility = View.VISIBLE
        binding.searchInput.requestFocus()
        keyboard(true)
        searchBackCallback.isEnabled = true
    }

    private fun collapseSearch() {
        searchExpanded = false
        binding.searchInput.setText("")
        binding.searchInput.clearFocus()
        keyboard(false)
        binding.searchLayout.visibility = View.GONE
        searchBackCallback.isEnabled = false
    }

    private fun keyboard(show: Boolean) {
        val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        if (show) {
            imm.showSoftInput(binding.searchInput, InputMethodManager.SHOW_IMPLICIT)
        } else {
            imm.hideSoftInputFromWindow(binding.searchInput.windowToken, 0)
        }
    }

    private fun setFilter(newFilter: Filter) {
        filter = newFilter
        renderFilterMenu()
        applyFilters()
    }

    /**
     * El menú de overflow no maneja estado por sí solo (los radios automáticos
     * quedaban desincronizados). Se marca con ✓ la opción activa en cada apertura.
     */
    private fun renderFilterMenu() {
        val menu = binding.toolbar.menu
        menu.findItem(R.id.filter_all).title = filterTitle(Filter.ALL, R.string.filter_all)
        menu.findItem(R.id.filter_user).title = filterTitle(Filter.USER, R.string.filter_user)
        menu.findItem(R.id.filter_system).title = filterTitle(Filter.SYSTEM, R.string.filter_system)
    }

    private fun filterTitle(target: Filter, titleRes: Int): String =
        (if (filter == target) "✓ " else "") + getString(titleRes)

    private fun applyFilters() {
        val q = query.trim()
        val filtered = allApps.filter { app ->
            val matchesQuery = q.isEmpty() ||
                app.label.contains(q, ignoreCase = true) ||
                app.packageName.contains(q, ignoreCase = true)
            val matchesFilter = when (filter) {
                Filter.ALL -> true
                Filter.USER -> !app.isSystem
                Filter.SYSTEM -> app.isSystem
            }
            matchesQuery && matchesFilter
        }
        adapter.submitList(filtered)
    }

    private fun loadApps() {
        val host = requireActivity()
        val appContext = host.applicationContext
        Thread {
            val pm = appContext.packageManager
            val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
            val apps = packages.mapNotNull { packageInfo ->
                val appInfo = packageInfo.applicationInfo ?: return@mapNotNull null
                val isSystem = (appInfo.flags and
                    (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                AppEntry(
                    label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                        .getOrDefault(packageInfo.packageName),
                    packageName = packageInfo.packageName,
                    uid = appInfo.uid,
                    isSystem = isSystem,
                    icon = runCatching { pm.getApplicationIcon(appInfo) }.getOrNull()
                )
            }.sortedBy { it.label.lowercase() }

            host.runOnUiThread {
                if (!isAdded || _binding == null) return@runOnUiThread
                allApps = apps
                applyFilters()
            }
        }.start()
    }
}
