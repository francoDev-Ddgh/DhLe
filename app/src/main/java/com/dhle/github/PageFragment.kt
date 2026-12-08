package com.dhle.github

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.fragment.app.Fragment

/** Página genérica del dock: título + descripción. */
class PageFragment : Fragment(R.layout.fragment_page) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val args = requireArguments()
        view.findViewById<TextView>(R.id.pageTitle).text = getString(args.getInt(ARG_TITLE))
        view.findViewById<TextView>(R.id.pageSubtitle).text = getString(args.getInt(ARG_SUBTITLE))
    }

    companion object {
        private const val ARG_TITLE = "title"
        private const val ARG_SUBTITLE = "subtitle"

        fun newInstance(titleRes: Int, subtitleRes: Int) = PageFragment().apply {
            arguments = Bundle().apply {
                putInt(ARG_TITLE, titleRes)
                putInt(ARG_SUBTITLE, subtitleRes)
            }
        }
    }
}
