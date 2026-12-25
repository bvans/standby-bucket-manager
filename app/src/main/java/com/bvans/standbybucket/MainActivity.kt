package com.bvans.standbybucket

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.bvans.standbybucket.databinding.ActivityMainBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: AppAdapter

    private var allApps: List<AppItem> = emptyList()
    private var selectedFilterCode: Int? = null

    private val requestCodeShizuku = 1001

    private val binderListener = Shizuku.OnBinderReceivedListener {
        runOnUiThread { updateStatusUi(); if (ShizukuShell.hasPermission()) loadApps() }
    }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        runOnUiThread { updateStatusUi() }
    }
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { code, result ->
        if (code == requestCodeShizuku) {
            runOnUiThread {
                updateStatusUi()
                if (result == PackageManager.PERMISSION_GRANTED) loadApps()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbar.inflateMenu(R.menu.main_menu)
        binding.toolbar.setOnMenuItemClickListener { menuItem ->
            if (menuItem.itemId == R.id.action_help) {
                showHelpDialog()
                true
            } else {
                false
            }
        }

        adapter = AppAdapter { item -> showEditDialog(item) }
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter

        binding.swipeRefresh.setOnRefreshListener { loadApps() }
        binding.actionButton.setOnClickListener {
            if (!ShizukuShell.isAvailable()) {
                Toast.makeText(this, R.string.shizuku_not_running, Toast.LENGTH_SHORT).show()
            } else if (!ShizukuShell.hasPermission()) {
                Shizuku.requestPermission(requestCodeShizuku)
            } else {
                loadApps()
            }
        }

        binding.searchInput.doAfterTextChanged { applyFilter() }
        binding.systemSwitch.setOnCheckedChangeListener { _, _ -> applyFilter() }
        binding.filterChips.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedFilterCode = when (checkedIds.firstOrNull()) {
                R.id.chipActive -> StandbyBucket.ACTIVE.code
                R.id.chipWorking -> StandbyBucket.WORKING_SET.code
                R.id.chipFrequent -> StandbyBucket.FREQUENT.code
                R.id.chipRare -> StandbyBucket.RARE.code
                R.id.chipRestricted -> StandbyBucket.RESTRICTED.code
                else -> null
            }
            applyFilter()
        }

        Shizuku.addBinderReceivedListenerSticky(binderListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)

        updateStatusUi()
        if (ShizukuShell.hasPermission()) {
            loadApps()
        }
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        super.onDestroy()
    }

    private fun updateStatusUi() {
        when {
            !ShizukuShell.isAvailable() -> {
                binding.statusText.setText(R.string.shizuku_not_running)
                binding.actionButton.setText(R.string.btn_refresh)
                binding.statusCard.setCardBackgroundColor(ContextCompat.getColor(this, R.color.status_warn_bg))
            }
            !ShizukuShell.hasPermission() -> {
                binding.statusText.setText(R.string.shizuku_not_granted)
                binding.actionButton.setText(R.string.btn_grant)
                binding.statusCard.setCardBackgroundColor(ContextCompat.getColor(this, R.color.status_warn_bg))
            }
            else -> {
                binding.statusText.setText(R.string.shizuku_ready)
                binding.actionButton.setText(R.string.btn_refresh)
                binding.statusCard.setCardBackgroundColor(ContextCompat.getColor(this, R.color.status_ok_bg))
            }
        }
    }

    private fun loadApps() {
        if (!ShizukuShell.hasPermission()) {
            binding.swipeRefresh.isRefreshing = false
            return
        }
        binding.swipeRefresh.isRefreshing = true
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val buckets = ShizukuShell.fetchAllBuckets()
                val pm = packageManager
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
                    .map { info ->
                        val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                            (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                        val code = buckets[info.packageName] ?: -1
                        AppItem(
                            packageName = info.packageName,
                            label = pm.getApplicationLabel(info).toString(),
                            icon = runCatching { pm.getApplicationIcon(info) }.getOrNull(),
                            isSystem = isSystem,
                            bucket = StandbyBucket.fromCode(code)
                        )
                    }
                    .sortedWith(compareBy<AppItem> { it.isSystem }.thenBy { it.label.lowercase() })
            }
            allApps = loaded
            binding.swipeRefresh.isRefreshing = false
            applyFilter()
        }
    }

    private fun applyFilter() {
        val query = binding.searchInput.text?.toString()?.trim()?.lowercase().orEmpty()
        val showSystem = binding.systemSwitch.isChecked
        val filtered = allApps.filter { item ->
            (showSystem || !item.isSystem) &&
                (selectedFilterCode == null || item.bucket.code == selectedFilterCode) &&
                (query.isEmpty() ||
                    item.label.lowercase().contains(query) ||
                    item.packageName.lowercase().contains(query))
        }
        adapter.submitList(filtered)
        binding.countText.text = "显示 ${filtered.size} / ${allApps.size} 个应用"
    }

    private fun showHelpDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.bucket_help_title)
            .setMessage(R.string.bucket_help_body)
            .setPositiveButton("知道了", null)
            .show()
    }

    private fun showEditDialog(item: AppItem) {
        if (!ShizukuShell.hasPermission()) {
            Toast.makeText(this, R.string.shizuku_not_granted, Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            val bgMode = withContext(Dispatchers.IO) { ShizukuShell.getRunAnyInBackground(item.packageName) }
            val buckets = StandbyBucket.editableBuckets
            val labels = buckets.map { "${it.label} — ${it.description}" }.toTypedArray()
            val checkedIdx = buckets.indexOfFirst { it.code == item.bucket.code }

            var selectedIdx = checkedIdx.coerceAtLeast(0)
            val toggleLabel = if (bgMode == "allow") "限制后台 (ignore)" else "允许后台 (allow)"

            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle("${item.label}\n${item.packageName}")
                .setSingleChoiceItems(labels, checkedIdx) { _, which -> selectedIdx = which }
                .setPositiveButton("应用分组") { _, _ ->
                    val target = buckets[selectedIdx]
                    lifecycleScope.launch {
                        val (res, updatedCode) = withContext(Dispatchers.IO) {
                            val r = ShizukuShell.setBucket(item.packageName, target)
                            r to ShizukuShell.getBucket(item.packageName)
                        }
                        if (res.exitCode == 0) {
                            allApps = allApps.map {
                                if (it.packageName == item.packageName) {
                                    it.copy(bucket = StandbyBucket.fromCode(updatedCode))
                                } else it
                            }
                            applyFilter()
                            Toast.makeText(
                                this@MainActivity,
                                "已设置为 ${StandbyBucket.fromCode(updatedCode).label}",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            Toast.makeText(
                                this@MainActivity,
                                "修改失败: ${res.error.ifBlank { res.output }}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
                .setNeutralButton("$toggleLabel\n(当前:$bgMode)") { _, _ ->
                    val nextMode = if (bgMode == "allow") "ignore" else "allow"
                    lifecycleScope.launch {
                        val res = withContext(Dispatchers.IO) {
                            ShizukuShell.setRunAnyInBackground(item.packageName, nextMode)
                        }
                        val msg = if (res.exitCode == 0) {
                            "RUN_ANY_IN_BACKGROUND 已改为 $nextMode"
                        } else {
                            "失败: ${res.error.ifBlank { res.output }}"
                        }
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("取消", null)
                .show()
        }
    }
}
