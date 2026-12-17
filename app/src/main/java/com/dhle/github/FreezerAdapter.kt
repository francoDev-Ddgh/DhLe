package com.dhle.github

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.dhle.github.databinding.ItemFreezerAppBinding

/** Fila del Freezer: la app y si está congelada. */
data class FreezerRow(val app: AppEntry, val frozen: Boolean)

class FreezerAdapter : ListAdapter<FreezerRow, FreezerAdapter.ViewHolder>(Diff) {

    /** Congela/descongela una sola fila (botón al final de la tarjeta). */
    var onToggleFrozen: ((FreezerRow) -> Unit)? = null

    /** false durante una operación en lote: las acciones individuales se deshabilitan. */
    var actionsEnabled: Boolean = true
        private set

    fun setActionsEnabled(enabled: Boolean) {
        if (actionsEnabled == enabled) return
        actionsEnabled = enabled
        if (itemCount > 0) notifyItemRangeChanged(0, itemCount)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemFreezerAppBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemFreezerAppBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(row: FreezerRow) {
            val context = binding.root.context
            renderIcon(row.app.icon, row.frozen)
            binding.appLabel.text = row.app.label
            binding.appPackage.text = row.app.packageName
            binding.appStatus.text = context.getString(
                if (row.frozen) R.string.status_stopped else R.string.status_running
            )
            binding.appStatus.setTextColor(
                ContextCompat.getColor(
                    context,
                    if (row.frozen) R.color.status_stopped else R.color.status_running
                )
            )

            binding.freezeToggleButton.setImageResource(
                if (row.frozen) R.drawable.ic_unfreeze else R.drawable.ic_freezer
            )
            binding.freezeToggleButton.contentDescription = context.getString(
                if (row.frozen) R.string.unfreeze_app else R.string.freeze_app,
                row.app.label
            )
            binding.freezeToggleButton.isEnabled = actionsEnabled
            binding.freezeToggleButton.visibility =
                if (actionsEnabled) View.VISIBLE else View.INVISIBLE
            binding.freezeToggleButton.setOnClickListener { onToggleFrozen?.invoke(row) }
        }

        /**
         * Congelada: ícono en escala de grises y atenuado.
         *
         * El Drawable de [AppEntry] se comparte entre listas, así que el gris se
         * aplica sobre una copia aislada: mutar el original dejaba el color
         * "a medias" al descongelar.
         */
        private fun renderIcon(icon: Drawable?, frozen: Boolean) {
            if (frozen && icon != null) {
                val gray = icon.constantState?.newDrawable()?.mutate() ?: icon.mutate()
                gray.setColorFilter(
                    ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
                )
                binding.appIcon.setImageDrawable(gray)
                binding.appIcon.alpha = 0.6f
            } else {
                binding.appIcon.setImageDrawable(icon)
                binding.appIcon.alpha = 1f
            }
        }
    }

    private object Diff : DiffUtil.ItemCallback<FreezerRow>() {
        override fun areItemsTheSame(oldItem: FreezerRow, newItem: FreezerRow): Boolean =
            oldItem.app.packageName == newItem.app.packageName

        override fun areContentsTheSame(oldItem: FreezerRow, newItem: FreezerRow): Boolean =
            oldItem.frozen == newItem.frozen && oldItem.app.hasSameContent(newItem.app)
    }
}
