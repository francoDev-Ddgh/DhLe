package com.dhle.github

import android.content.res.ColorStateList
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.dhle.github.databinding.ItemAppBinding

class AppsAdapter : ListAdapter<AppEntry, AppsAdapter.ViewHolder>(Diff) {

    /** En modo selección se muestra el check y la fila alterna la selección. */
    private var selectionMode = false
    private var checkedPackages: Set<String> = emptySet()
    var onToggleSelection: ((AppEntry) -> Unit)? = null

    fun setSelectionMode(enabled: Boolean, checked: Set<String>) {
        selectionMode = enabled
        checkedPackages = checked
        if (itemCount > 0) notifyItemRangeChanged(0, itemCount)
    }

    fun updateChecked(checked: Set<String>) {
        val previous = checkedPackages
        checkedPackages = checked
        currentList.forEachIndexed { index, app ->
            if ((app.packageName in previous) != (app.packageName in checked)) {
                notifyItemChanged(index)
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemAppBinding) :
        RecyclerView.ViewHolder(binding.root) {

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

            val checked = app.packageName in checkedPackages
            binding.appCheck.visibility = if (selectionMode) View.VISIBLE else View.GONE
            binding.appType.visibility = if (selectionMode) View.GONE else View.VISIBLE
            binding.appCheck.isChecked = checked

            // TalkBack: la fila táctil tiene que anunciar si está seleccionada.
            val stateText = context.getString(
                if (checked) R.string.app_selected else R.string.app_not_selected
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                binding.root.stateDescription = if (selectionMode) stateText else null
            } else if (selectionMode) {
                binding.root.contentDescription =
                    context.getString(R.string.app_row_selected, app.label, stateText)
            }

            binding.root.setOnClickListener(
                if (selectionMode) View.OnClickListener { onToggleSelection?.invoke(app) } else null
            )
        }
    }

    private object Diff : DiffUtil.ItemCallback<AppEntry>() {
        override fun areItemsTheSame(oldItem: AppEntry, newItem: AppEntry): Boolean =
            oldItem.packageName == newItem.packageName

        override fun areContentsTheSame(oldItem: AppEntry, newItem: AppEntry): Boolean =
            oldItem.hasSameContent(newItem)
    }
}
