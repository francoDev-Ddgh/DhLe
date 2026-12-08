package com.dhle.github

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter

/** Orden del dock: 0 = Freezer, 1 = Apps, 2 = Settings. */
class DockPagerAdapter(activity: FragmentActivity) : FragmentStateAdapter(activity) {
    override fun getItemCount(): Int = 3

    override fun createFragment(position: Int): Fragment = when (position) {
        1 -> PageFragment.newInstance(R.string.apps, R.string.apps_placeholder)
        2 -> PageFragment.newInstance(R.string.settings, R.string.settings_placeholder)
        else -> PageFragment.newInstance(R.string.freezer, R.string.freezer_placeholder)
    }
}
