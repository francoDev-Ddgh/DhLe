package com.dhle.github

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment

/** Página del Freezer: desde acá se eligen las apps que se van a congelar. */
class FreezerFragment : Fragment(R.layout.fragment_freezer) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<View>(R.id.selectAppsButton).setOnClickListener {
            (requireActivity() as MainActivity).openAppsTab()
        }
    }
}
