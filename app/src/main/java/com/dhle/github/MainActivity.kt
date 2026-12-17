package com.dhle.github

import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.viewpager2.widget.ViewPager2
import com.dhle.github.databinding.ActivityMainBinding
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var dhizukuPermissionRequested = false
    private var shizukuPermissionRequested = false

    val freezerViewModel: FreezerViewModel by viewModels()
    val settingsViewModel: SettingsViewModel by viewModels()

    private val shizukuPermissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == ShizukuManager.REQUEST_CODE) {
                runOnUiThread {
                    if (grantResult == PackageManager.PERMISSION_GRANTED) {
                        showReady()
                    } else {
                        checkPrivilege()
                    }
                }
            }
        }

    // Historial de pestañas visitadas, para que "Atrás" vuelva a la anterior.
    private val history = ArrayDeque<Int>().apply { addLast(0) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Tras una rotación no se vuelve a disparar solo el pedido de permiso
        // ni se pierde la pestaña en la que estaba el usuario.
        dhizukuPermissionRequested =
            savedInstanceState?.getBoolean(KEY_DHIZUKU_REQUESTED, false) ?: false
        shizukuPermissionRequested =
            savedInstanceState?.getBoolean(KEY_SHIZUKU_REQUESTED, false) ?: false
        val restoredPage = (savedInstanceState?.getInt(KEY_PAGE, 0) ?: 0).coerceIn(0, 2)
        history.clear()
        history.addLast(restoredPage)

        applyInsets()
        setupDock(restoredPage)
        setupBackNavigation()

        binding.actionButton.setOnClickListener { onAction() }
        binding.retryButton.setOnClickListener { checkPrivilege() }
        binding.switchModeButton.setOnClickListener { switchWorkMode() }

        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_DHIZUKU_REQUESTED, dhizukuPermissionRequested)
        outState.putBoolean(KEY_SHIZUKU_REQUESTED, shizukuPermissionRequested)
        outState.putInt(KEY_PAGE, binding.viewPager.currentItem)
    }

    // Se ejecuta cada vez que la app vuelve a primer plano: revalida el permiso.
    override fun onResume() {
        super.onResume()
        checkPrivilege()
    }

    /** La llama Settings cuando cambia el modo de trabajo. */
    fun onWorkModeChanged() = checkPrivilege()

    /** Edge-to-edge: el contenido respeta barras de estado, navegación y recortes. */
    private fun applyInsets() {
        val base = resources.getDimensionPixelSize(R.dimen.page_padding)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.pagerContainer.updatePadding(top = bars.top)
            binding.bottomNav.updatePadding(
                left = bars.left,
                right = bars.right,
                bottom = bars.bottom
            )
            binding.errorContent.updatePadding(
                left = bars.left + base,
                right = bars.right + base,
                top = bars.top + base,
                bottom = bars.bottom + base
            )
            insets
        }
    }

    private fun setupDock(initialPage: Int) {
        binding.viewPager.adapter = DockPagerAdapter(this)
        binding.viewPager.offscreenPageLimit = 2
        binding.viewPager.setCurrentItem(initialPage, false)
        binding.bottomNav.selectedItemId = menuIdFor(initialPage)

        binding.bottomNav.setOnItemSelectedListener { item ->
            val position = positionFor(item.itemId)
            if (binding.viewPager.currentItem != position) {
                binding.viewPager.setCurrentItem(position, false)
            }
            recordNavigation(position)
            true
        }

        binding.viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                val id = menuIdFor(position)
                if (binding.bottomNav.selectedItemId != id) {
                    binding.bottomNav.selectedItemId = id
                }
                recordNavigation(position)
            }
        })
    }

    /** "Atrás" (gesto o 3 botones) vuelve a la pestaña anterior; nunca cierra la app. */
    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.errorContent.visibility == View.VISIBLE) return

                if (history.size > 1) {
                    history.removeLast()
                    navigateTo(history.last())
                } else if (binding.viewPager.currentItem != 0) {
                    history.clear()
                    history.addLast(0)
                    navigateTo(0)
                }
                // En la pestaña inicial el evento se consume: la app no se cierra.
            }
        })
    }

    /** Abre la pestaña de Apps en modo selección (botón del Freezer). */
    fun openAppsTabForSelection() {
        freezerViewModel.selecting = true
        navigateTo(1)
    }

    /** Vuelve al Freezer (Aceptar o cancelar la selección de apps). */
    fun backToFreezer() = navigateTo(0)

    private fun navigateTo(position: Int) {
        if (binding.viewPager.currentItem != position) {
            binding.viewPager.setCurrentItem(position, false)
        }
        val id = menuIdFor(position)
        if (binding.bottomNav.selectedItemId != id) {
            binding.bottomNav.selectedItemId = id
        }
    }

    private fun recordNavigation(position: Int) {
        if (history.lastOrNull() != position) history.addLast(position)
    }

    private fun positionFor(menuId: Int): Int = when (menuId) {
        R.id.nav_apps -> 1
        R.id.nav_settings -> 2
        else -> 0
    }

    private fun menuIdFor(position: Int): Int = when (position) {
        1 -> R.id.nav_apps
        2 -> R.id.nav_settings
        else -> R.id.nav_freezer
    }

    /** Revalida el privilegio del modo de trabajo elegido. */
    private fun checkPrivilege() {
        binding.switchModeButton.text = getString(
            when (settingsViewModel.workMode) {
                SettingsViewModel.WorkMode.SHIZUKU -> R.string.switch_to_dhizuku
                SettingsViewModel.WorkMode.DHIZUKU -> R.string.switch_to_shizuku
            }
        )
        when (settingsViewModel.workMode) {
            SettingsViewModel.WorkMode.SHIZUKU -> checkShizuku()
            SettingsViewModel.WorkMode.DHIZUKU -> checkDhizuku()
        }
    }

    private fun checkShizuku() {
        when {
            !ShizukuManager.isInstalled(this) -> showError(
                title = getString(R.string.shizuku_not_installed_title),
                message = getString(R.string.shizuku_not_installed_message),
                actionLabel = null
            )

            !ShizukuManager.isRunning() -> showError(
                title = getString(R.string.shizuku_not_running_title),
                message = getString(R.string.shizuku_not_running_message),
                actionLabel = getString(R.string.open_shizuku)
            )

            !ShizukuManager.hasPermission() -> {
                showError(
                    title = getString(R.string.shizuku_permission_title),
                    message = getString(R.string.shizuku_permission_message),
                    actionLabel = getString(R.string.request_permission)
                )
                if (!shizukuPermissionRequested) {
                    shizukuPermissionRequested = true
                    ShizukuManager.requestPermission()
                }
            }

            else -> showReady()
        }
    }

    private fun checkDhizuku() {
        when (DhizukuDetector.check(this)) {
            DhizukuStatus.READY -> showReady()

            DhizukuStatus.NOT_INSTALLED -> showError(
                title = getString(R.string.error_not_installed_title),
                message = getString(R.string.error_not_installed_message),
                actionLabel = null
            )

            DhizukuStatus.NOT_ACTIVE -> showError(
                title = getString(R.string.error_not_active_title),
                message = getString(R.string.error_not_active_message),
                actionLabel = getString(R.string.open_dhizuku)
            )

            DhizukuStatus.PERMISSION_DENIED -> {
                showError(
                    title = getString(R.string.error_permission_title),
                    message = getString(R.string.error_permission_message),
                    actionLabel = getString(R.string.request_permission)
                )
                // Al abrir la app, despertamos la pantalla de confirmación una sola vez.
                if (!dhizukuPermissionRequested) {
                    dhizukuPermissionRequested = true
                    requestDhizukuPermission()
                }
            }
        }
    }

    private fun onAction() {
        when (settingsViewModel.workMode) {
            SettingsViewModel.WorkMode.SHIZUKU -> when {
                !ShizukuManager.isRunning() -> ShizukuManager.openShizuku(this)
                !ShizukuManager.hasPermission() -> ShizukuManager.requestPermission()
                else -> checkPrivilege()
            }

            SettingsViewModel.WorkMode.DHIZUKU -> when (DhizukuDetector.check(this)) {
                DhizukuStatus.NOT_ACTIVE -> DhizukuDetector.openDhizuku(this)
                DhizukuStatus.PERMISSION_DENIED -> requestDhizukuPermission()
                else -> checkDhizuku()
            }
        }
    }

    private fun requestDhizukuPermission() {
        DhizukuDetector.requestPermission {
            // El callback de Dhizuku puede llegar desde un hilo Binder.
            runOnUiThread { checkPrivilege() }
        }
    }

    /** Cambia entre Shizuku y Dhizuku desde la pantalla de error. */
    private fun switchWorkMode() {
        settingsViewModel.workMode =
            when (settingsViewModel.workMode) {
                SettingsViewModel.WorkMode.SHIZUKU -> SettingsViewModel.WorkMode.DHIZUKU
                SettingsViewModel.WorkMode.DHIZUKU -> SettingsViewModel.WorkMode.SHIZUKU
            }
        dhizukuPermissionRequested = false
        shizukuPermissionRequested = false
        checkPrivilege()
    }

    private fun showReady() {
        binding.mainContent.visibility = View.VISIBLE
        binding.errorContent.visibility = View.GONE
    }

    private fun showError(title: String, message: String, actionLabel: String?) {
        binding.mainContent.visibility = View.GONE
        binding.errorContent.visibility = View.VISIBLE
        binding.errorTitle.text = title
        binding.errorMessage.text = message
        if (actionLabel == null) {
            binding.actionButton.visibility = View.GONE
        } else {
            binding.actionButton.visibility = View.VISIBLE
            binding.actionButton.text = actionLabel
        }
    }

    private companion object {
        const val KEY_PAGE = "page"
        const val KEY_DHIZUKU_REQUESTED = "dhizukuPermissionRequested"
        const val KEY_SHIZUKU_REQUESTED = "shizukuPermissionRequested"
    }
}
