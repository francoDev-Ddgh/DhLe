package com.dhle.github

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.dhle.github.databinding.ItemAppBinding

class AppsAdapter : ListAdapter<AppEntry, AppsAdapter.ViewHolder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class ViewHolder(private val binding: ItemAppBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(app: AppEntry) {
            val context = binding.root.context
            binding.appIcon.setImageDrawable(app.icon)
            binding.appLabel.text = app.label
            binding.appPackage.text = app.packageName
            binding.appUid.text = context.getString(R.string.uid_format, app.uid)
            binding.appType.text =
                context.getString(if (app.isSystem) R.string.system_app else R.string.user_app)
            binding.appType.backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(
                    context,
                    if (app.isSystem) R.color.tag_system else R.color.tag_user
                )
            )
        }
    }

    private object Diff : DiffUtil.ItemCallback<AppEntry>() {
        override fun areItemsTheSame(oldItem: AppEntry, newItem: AppEntry): Boolean =
            oldItem.packageName == newItem.packageName

        override fun areContentsTheSame(oldItem: AppEntry, newItem: AppEntry): Boolean =
            oldItem == newItem
    }
}
