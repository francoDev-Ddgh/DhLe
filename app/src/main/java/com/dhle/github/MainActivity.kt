package com.dhle.github

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.dhle.github.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var permissionRequestedThisSession = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.actionButton.setOnClickListener { onAction() }
        binding.retryButton.setOnClickListener { checkDhizuku() }
    }

    // Se ejecuta cada vez que la app vuelve a primer plano: revalida el permiso.
    override fun onResume() {
        super.onResume()
        checkDhizuku()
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
        binding.helloText.text = getString(R.string.hello_world)
        binding.dhizukuStatus.text = getString(R.string.dhizuku_ready)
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
