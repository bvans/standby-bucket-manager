package com.bvans.standbybucket

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bvans.standbybucket.databinding.ItemAppBinding

class AppAdapter(
    private val onRowClick: (AppItem) -> Unit,
    private val onFcmClick: (AppItem) -> Unit,
    private val onMiPushClick: (AppItem) -> Unit,
    private val onWarningClick: (AppItem) -> Unit
) : ListAdapter<AppItem, AppAdapter.VH>(Diff) {

    object Diff : DiffUtil.ItemCallback<AppItem>() {
        override fun areItemsTheSame(oldItem: AppItem, newItem: AppItem) =
            oldItem.packageName == newItem.packageName

        override fun areContentsTheSame(oldItem: AppItem, newItem: AppItem) =
            oldItem.label == newItem.label &&
                oldItem.isSystem == newItem.isSystem &&
                oldItem.bucket == newItem.bucket &&
                oldItem.pushInfo == newItem.pushInfo
    }

    inner class VH(private val binding: ItemAppBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: AppItem) {
            binding.appIcon.setImageDrawable(item.icon)
            binding.appLabel.text = if (item.isSystem) "${item.label} [系统]" else item.label
            binding.appPackage.text = item.packageName
            binding.bucketBadge.text = item.bucket.label
            val bg = binding.bucketBadge.background.mutate() as? GradientDrawable
            bg?.setColor(ContextCompat.getColor(binding.root.context, item.bucket.colorRes))

            val p = item.pushInfo
            binding.tagFcm.visibility = if (p.supportsFcm) View.VISIBLE else View.GONE
            if (p.supportsFcm) {
                (binding.tagFcm.background.mutate() as? GradientDrawable)
                    ?.setColor(Color.parseColor("#1565C0"))
                binding.tagFcm.setOnClickListener { onFcmClick(item) }
            } else {
                binding.tagFcm.setOnClickListener(null)
            }

            binding.tagMiPush.visibility = if (p.supportsMiPush) View.VISIBLE else View.GONE
            if (p.supportsMiPush) {
                (binding.tagMiPush.background.mutate() as? GradientDrawable)
                    ?.setColor(Color.parseColor("#EF6C00"))
                binding.tagMiPush.setOnClickListener { onMiPushClick(item) }
            } else {
                binding.tagMiPush.setOnClickListener(null)
            }

            val warningText = when {
                p.hasDisabledPushComponent -> "推送组件已禁用"
                p.supportsAnyPush && !p.notificationsGranted -> "通知权限关闭"
                else -> null
            }
            binding.tagWarning.visibility = if (warningText != null) View.VISIBLE else View.GONE
            if (warningText != null) {
                binding.tagWarning.text = warningText
                (binding.tagWarning.background.mutate() as? GradientDrawable)
                    ?.setColor(Color.parseColor("#C62828"))
                binding.tagWarning.setOnClickListener { onWarningClick(item) }
            } else {
                binding.tagWarning.setOnClickListener(null)
            }

            binding.bucketBadge.setOnClickListener { onRowClick(item) }
            binding.root.setOnClickListener { onRowClick(item) }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(getItem(position))
}
