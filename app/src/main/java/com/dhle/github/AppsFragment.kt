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
import androidx.lifecycle.ViewModelProvider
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

    // Modo selección (se entra desde el botón del Freezer).
    private var selectionMode = false
    private var filterBeforeSelection = Filter.ALL
    private val checkedPackages = mutableSetOf<String>()

    private val freezerViewModel: FreezerViewModel
        get() = ViewModelProvider(requireActivity())[FreezerViewModel::class.java]

    // Con la búsqueda abierta, "Atrás" la cierra en vez de cambiar de pestaña.
    private val searchBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = collapseSearch()
    }

    // En modo selección, "Atrás" descarta la selección y vuelve al Freezer.
    private val selectionBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            freezerViewModel.selecting = false
            exitSelectionMode()
            (requireActivity() as MainActivity).backToFreezer()
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentAppsBinding.bind(view)

        binding.appsList.layoutManager = LinearLayoutManager(requireContext())
        binding.appsList.adapter = adapter
        adapter.onToggleSelection = { app -> toggleChecked(app) }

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

        binding.deselectAllButton.setOnClickListener {
            checkedPackages.clear()
            adapter.updateChecked(emptySet())
        }
        binding.acceptSelectionButton.setOnClickListener { acceptSelection() }

        // El callback de búsqueda se agrega después: si ambos están activos, gana búsqueda.
        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            selectionBackCallback
        )
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, searchBackCallback)

        loadApps()
    }

    override fun onResume() {
        super.onResume()
        searchBackCallback.isEnabled = searchExpanded
        if (freezerViewModel.selecting && !selectionMode) enterSelectionMode()
        selectionBackCallback.isEnabled = selectionMode
    }

    override fun onPause() {
        super.onPause()
        // Si se sale de la pestaña sin aceptar, la selección se descarta.
        if (selectionMode) {
            freezerViewModel.selecting = false
            exitSelectionMode()
        }
        searchBackCallback.isEnabled = false
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun enterSelectionMode() {
        selectionMode = true
        filterBeforeSelection = filter
        checkedPackages.clear()
        checkedPackages.addAll(freezerViewModel.selected.keys)
        adapter.setSelectionMode(true, checkedPackages.toSet())
        binding.selectionBar.visibility = View.VISIBLE
        selectionBackCallback.isEnabled = true
        if (searchExpanded) collapseSearch()
        // Por defecto se muestran solo las apps de usuario.
        setFilter(Filter.USER)
    }

    private fun exitSelectionMode() {
        selectionMode = false
        checkedPackages.clear()
        adapter.setSelectionMode(false, emptySet())
        binding.selectionBar.visibility = View.GONE
        selectionBackCallback.isEnabled = false
        // Restaura el filtro que había antes de entrar a seleccionar.
        if (filter != filterBeforeSelection) setFilter(filterBeforeSelection)
    }

    private fun toggleChecked(app: AppEntry) {
        if (!checkedPackages.add(app.packageName)) checkedPackages.remove(app.packageName)
        adapter.updateChecked(checkedPackages.toSet())
    }

    private fun acceptSelection() {
        val vm = freezerViewModel
        val byPackage = allApps.associateBy { it.packageName }
        val previous = vm.selected.toMap()
        vm.selected.clear()
        checkedPackages.forEach { pkg ->
            (byPackage[pkg] ?: previous[pkg])?.let { vm.selected[pkg] = it }
        }
        // Un app que se quitó de la selección ya no puede quedar "congelada".
        vm.frozen.retainAll(vm.selected.keys)
        vm.persist()
        vm.selecting = false
        exitSelectionMode()
        (requireActivity() as MainActivity).backToFreezer()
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
            // MATCH_UNINSTALLED_PACKAGES también devuelve las apps ocultas (Hide).
            val flags = PackageManager.MATCH_UNINSTALLED_PACKAGES
            val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(flags)
            }
            val apps = packages.mapNotNull { packageInfo ->
                val appInfo = packageInfo.applicationInfo ?: return@mapNotNull null
                // Con MATCH_UNINSTALLED_PACKAGES aparecen paquetes sin instalar: se descartan.
                if ((appInfo.flags and ApplicationInfo.FLAG_INSTALLED) == 0) return@mapNotNull null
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
                // Si el PackageManager no devuelve una app oculta, se completa con la del Freezer.
                val known = apps.map { it.packageName }.toSet()
                val missing = freezerViewModel.selected.values.filter {
                    it.packageName !in known
                }
                allApps = (apps + missing).sortedBy { it.label.lowercase() }
                applyFilters()
            }
        }.start()
    }
}
