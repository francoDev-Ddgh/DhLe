package com.dhle.github

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.activity.OnBackPressedCallback
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.dhle.github.databinding.FragmentAppsBinding
import java.util.Locale

class AppsFragment : Fragment(R.layout.fragment_apps) {
    private enum class Filter { ALL, USER, SYSTEM }

    private var _binding: FragmentAppsBinding? = null
    private val binding get() = _binding!!

    private val adapter = AppsAdapter()
    private var allApps: List<AppEntry> = emptyList()
    private var filter = Filter.ALL
    private var query = ""
    private var searchExpanded = false
    private var appsLoading = false
    private var suppressFilterListener = false

    // Modo selección (se entra desde el botón del Freezer).
    private var selectionMode = false
    private var filterBeforeSelection = Filter.ALL
    private val checkedPackages = mutableSetOf<String>()

    private val searchHandler = Handler(Looper.getMainLooper())
    private val applySearchRunnable = Runnable { applyFilters() }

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
        restoreUiState(savedInstanceState)

        binding.appsList.layoutManager = LinearLayoutManager(requireContext())
        binding.appsList.adapter = adapter
        adapter.onToggleSelection = { app -> toggleChecked(app) }

        binding.toolbar.inflateMenu(R.menu.apps_toolbar_menu)
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_search -> {
                    toggleSearch()
                    true
                }

                else -> false
            }
        }

        renderFilterChips()
        binding.filterGroup.setOnCheckedStateChangeListener { _, _ ->
            if (suppressFilterListener) return@setOnCheckedStateChangeListener
            val newFilter = when (binding.filterGroup.checkedChipId) {
                R.id.filterAllChip -> Filter.ALL
                R.id.filterUserChip -> Filter.USER
                R.id.filterSystemChip -> Filter.SYSTEM
                else -> null
            }
            if (newFilter != null && newFilter != filter) setFilter(newFilter)
        }

        binding.searchInput.doAfterTextChanged { editable ->
            query = editable?.toString().orEmpty()
            searchHandler.removeCallbacks(applySearchRunnable)
            searchHandler.postDelayed(applySearchRunnable, SEARCH_DEBOUNCE_MS)
        }

        binding.deselectAllButton.setOnClickListener {
            checkedPackages.clear()
            adapter.updateChecked(emptySet())
            updateSelectionBar()
        }
        binding.selectAllButton.setOnClickListener {
            checkedPackages.addAll(adapter.currentList.map { it.packageName })
            adapter.updateChecked(checkedPackages.toSet())
            updateSelectionBar()
        }
        binding.acceptSelectionButton.setOnClickListener { acceptSelection() }

        // El callback de búsqueda se agrega después: si ambos están activos, gana búsqueda.
        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            selectionBackCallback
        )
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, searchBackCallback)

        if (selectionMode) restoreSelectionUi()
        if (searchExpanded) {
            binding.searchLayout.visibility = View.VISIBLE
            binding.searchInput.setText(query)
        }
    }

    override fun onResume() {
        super.onResume()
        searchBackCallback.isEnabled = searchExpanded
        if (freezerViewModel.selecting && !selectionMode) enterSelectionMode()
        selectionBackCallback.isEnabled = selectionMode
        // Se recarga al volver a la pestaña: la lista nunca queda con iconos
        // de un estado anterior a congelar/descongelar en el Freezer.
        if (!appsLoading) loadApps()
    }

    override fun onPause() {
        super.onPause()
        // Si se sale de la pestaña sin aceptar, la selección se descarta.
        // Una rotación no es "salir": ahí el estado se guarda y se restaura.
        if (selectionMode && !requireActivity().isChangingConfigurations) {
            freezerViewModel.selecting = false
            exitSelectionMode()
        }
        searchBackCallback.isEnabled = false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_QUERY, query)
        outState.putString(KEY_FILTER, filter.name)
        outState.putBoolean(KEY_SEARCH_EXPANDED, searchExpanded)
        outState.putBoolean(KEY_SELECTION_MODE, selectionMode)
        outState.putString(KEY_FILTER_BEFORE, filterBeforeSelection.name)
        outState.putStringArrayList(KEY_CHECKED, ArrayList(checkedPackages))
    }

    private fun restoreUiState(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) return
        query = savedInstanceState.getString(KEY_QUERY).orEmpty()
        filter = runCatching {
            Filter.valueOf(savedInstanceState.getString(KEY_FILTER).orEmpty())
        }.getOrDefault(Filter.ALL)
        filterBeforeSelection = runCatching {
            Filter.valueOf(savedInstanceState.getString(KEY_FILTER_BEFORE).orEmpty())
        }.getOrDefault(Filter.ALL)
        searchExpanded = savedInstanceState.getBoolean(KEY_SEARCH_EXPANDED, false)
        selectionMode = savedInstanceState.getBoolean(KEY_SELECTION_MODE, false)
        checkedPackages.clear()
        checkedPackages.addAll(
            savedInstanceState.getStringArrayList(KEY_CHECKED).orEmpty()
                .filter { !PackageNames.isBlocked(it) }
        )
    }

    override fun onDestroyView() {
        searchHandler.removeCallbacks(applySearchRunnable)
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
        updateSelectionBar()
    }

    private fun restoreSelectionUi() {
        adapter.setSelectionMode(true, checkedPackages.toSet())
        binding.selectionBar.visibility = View.VISIBLE
        selectionBackCallback.isEnabled = true
        updateSelectionBar()
    }

    private fun exitSelectionMode() {
        selectionMode = false
        checkedPackages.clear()
        adapter.setSelectionMode(false, emptySet())
        binding.selectionBar.visibility = View.GONE
        selectionBackCallback.isEnabled = false
        // Restaura el filtro que había antes de entrar a seleccionar.
        if (filter != filterBeforeSelection) setFilter(filterBeforeSelection)
        updateSelectionBar()
    }

    private fun toggleChecked(app: AppEntry) {
        if (!checkedPackages.add(app.packageName)) checkedPackages.remove(app.packageName)
        adapter.updateChecked(checkedPackages.toSet())
        updateSelectionBar()
    }

    private fun updateSelectionBar() {
        if (_binding == null) return
        binding.acceptSelectionButton.text =
            getString(R.string.accept_selection_count, checkedPackages.size)
    }

    private fun acceptSelection() {
        val vm = freezerViewModel
        val byPackage = allApps.associateBy { it.packageName }
        val previous = vm.selected.toMap()
        vm.selected.clear()
        checkedPackages.forEach { pkg ->
            val entry = byPackage[pkg] ?: previous[pkg]
            if (entry != null && !PackageNames.isBlocked(entry.packageName)) {
                vm.selected[pkg] = entry
            }
        }
        // Una app que se quitó de la selección ya no puede quedar "congelada".
        vm.frozenRecords.keys.retainAll(vm.selected.keys)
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
        renderFilterChips()
        applyFilters()
    }

    /** Chips segmentados visibles: el filtro activo siempre se ve, sin menú overflow. */
    private fun renderFilterChips() {
        if (_binding == null) return
        suppressFilterListener = true
        try {
            binding.filterGroup.check(
                when (filter) {
                    Filter.ALL -> R.id.filterAllChip
                    Filter.USER -> R.id.filterUserChip
                    Filter.SYSTEM -> R.id.filterSystemChip
                }
            )
        } finally {
            suppressFilterListener = false
        }
    }

    private fun applyFilters() {
        if (_binding == null) return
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
        binding.appsEmptyText.visibility =
            if (filtered.isEmpty() && !appsLoading) View.VISIBLE else View.GONE
    }

    private fun loadApps() {
        if (appsLoading) return
        appsLoading = true
        if (_binding != null) {
            binding.appsLoading.visibility = View.VISIBLE
            binding.appsEmptyText.visibility = View.GONE
        }

        val host = requireActivity()
        val appContext = host.applicationContext
        Thread({
            val computed = runCatching {
                val pm = appContext.packageManager
                // MATCH_UNINSTALLED_PACKAGES también devuelve las apps ocultas (Hide).
                val flags = PackageManager.MATCH_UNINSTALLED_PACKAGES
                val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getInstalledPackages(flags)
                }
                packages.mapNotNull { packageInfo ->
                    val appInfo = packageInfo.applicationInfo ?: return@mapNotNull null
                    // Con MATCH_UNINSTALLED_PACKAGES aparecen paquetes sin instalar: se descartan.
                    if ((appInfo.flags and ApplicationInfo.FLAG_INSTALLED) == 0) return@mapNotNull null
                    // Shizuku, Dhizuku y la propia DhLe no se ofrecen para congelar.
                    if (PackageNames.isBlocked(packageInfo.packageName)) return@mapNotNull null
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
                }.sortedBy { it.label.lowercase(Locale.ROOT) }
            }.getOrDefault(emptyList())

            host.runOnUiThread {
                appsLoading = false
                if (!isAdded || _binding == null) return@runOnUiThread
                binding.appsLoading.visibility = View.GONE
                // Si el PackageManager no devuelve una app oculta, se completa con la del Freezer.
                val known = computed.map { it.packageName }.toSet()
                val missing = freezerViewModel.selected.values.filter {
                    it.packageName !in known && !PackageNames.isBlocked(it.packageName)
                }
                allApps = (computed + missing).sortedBy { it.label.lowercase(Locale.ROOT) }
                applyFilters()
            }
        }, "dhle-load-apps").start()
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 150L
        const val KEY_QUERY = "query"
        const val KEY_FILTER = "filter"
        const val KEY_SEARCH_EXPANDED = "searchExpanded"
        const val KEY_SELECTION_MODE = "selectionMode"
        const val KEY_FILTER_BEFORE = "filterBeforeSelection"
        const val KEY_CHECKED = "checkedPackages"
    }
}
