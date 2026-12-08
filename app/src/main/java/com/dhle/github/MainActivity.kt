package com.dhle.github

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

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var permissionRequestedThisSession = false

    val freezerViewModel: FreezerViewModel by viewModels()

    // Historial de pestañas visitadas, para que "Atrás" vuelva a la anterior.
    private val history = ArrayDeque<Int>().apply { addLast(0) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyInsets()
        setupDock()
        setupBackNavigation()

        binding.actionButton.setOnClickListener { onAction() }
        binding.retryButton.setOnClickListener { checkDhizuku() }
    }

    // Se ejecuta cada vez que la app vuelve a primer plano: revalida el permiso.
    override fun onResume() {
        super.onResume()
        checkDhizuku()
    }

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

    private fun setupDock() {
        binding.viewPager.adapter = DockPagerAdapter(this)
        binding.viewPager.offscreenPageLimit = 2
        binding.viewPager.setCurrentItem(0, false)
        binding.bottomNav.selectedItemId = R.id.nav_freezer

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
                if (!permissionRequestedThisSession) {
                    permissionRequestedThisSession = true
                    requestPermission()
                }
            }
        }
    }

    private fun onAction() {
        when (DhizukuDetector.check(this)) {
            DhizukuStatus.NOT_ACTIVE -> DhizukuDetector.openDhizuku(this)
            DhizukuStatus.PERMISSION_DENIED -> requestPermission()
            else -> checkDhizuku()
        }
    }

    private fun requestPermission() {
        DhizukuDetector.requestPermission {
            // El callback de Dhizuku puede llegar desde un hilo Binder.
            runOnUiThread { checkDhizuku() }
        }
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
}
