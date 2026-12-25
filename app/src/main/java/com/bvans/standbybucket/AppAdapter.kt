package com.bvans.standbybucket

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bvans.standbybucket.databinding.ItemAppBinding

class AppAdapter(
    private val onItemClick: (AppItem) -> Unit
) : ListAdapter<AppItem, AppAdapter.VH>(Diff) {

    object Diff : DiffUtil.ItemCallback<AppItem>() {
        override fun areItemsTheSame(oldItem: AppItem, newItem: AppItem) =
            oldItem.packageName == newItem.packageName

        override fun areContentsTheSame(oldItem: AppItem, newItem: AppItem) =
            oldItem.label == newItem.label &&
                oldItem.isSystem == newItem.isSystem &&
                oldItem.bucket == newItem.bucket
    }

    inner class VH(private val binding: ItemAppBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: AppItem) {
            binding.appIcon.setImageDrawable(item.icon)
            binding.appLabel.text = if (item.isSystem) "${item.label} [系统]" else item.label
            binding.appPackage.text = item.packageName
            binding.bucketBadge.text = item.bucket.label
            val bg = binding.bucketBadge.background.mutate() as? GradientDrawable
            bg?.setColor(ContextCompat.getColor(binding.root.context, item.bucket.colorRes))
            binding.root.setOnClickListener { onItemClick(item) }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(getItem(position))
}
