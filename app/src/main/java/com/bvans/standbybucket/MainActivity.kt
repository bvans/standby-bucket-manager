package com.bvans.standbybucket

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.bvans.standbybucket.databinding.ActivityMainBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var adapter: AppAdapter

    private var allApps: List<AppItem> = emptyList()
    private val labelCache = HashMap<String, String>()
    private val iconCache = HashMap<String, android.graphics.drawable.Drawable?>()
    private var fcmStatus: FcmStatus = FcmStatus()
    private var selectedBucketCode: Int? = null
    private var pushFilterMode: Int = PUSH_FILTER_ALL
    private var isFcmTab: Boolean = false

    private val requestCodeShizuku = 1001

    private val binderListener = Shizuku.OnBinderReceivedListener {
        runOnUiThread { updateStatusUi(); if (ShizukuShell.hasPermission()) loadAllData() }
    }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        runOnUiThread { updateStatusUi() }
    }
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { code, result ->
        if (code == requestCodeShizuku) {
            runOnUiThread {
                updateStatusUi()
                if (result == PackageManager.PERMISSION_GRANTED) loadAllData()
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
                if (isFcmTab) showFcmGuideDialog() else showHelpDialog()
                true
            } else {
                false
            }
        }

        adapter = AppAdapter(
            onRowClick = { item -> showEditDialog(item) },
            onFcmClick = { item -> showFcmDetailDialog(item) },
            onMiPushClick = { item -> showMiPushDetailDialog(item) },
            onWarningClick = { item -> showWarningDialog(item) }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter

        binding.swipeRefresh.setOnRefreshListener { loadAllData() }
        binding.actionButton.setOnClickListener {
            if (!ShizukuShell.isAvailable()) {
                Toast.makeText(this, R.string.shizuku_not_running, Toast.LENGTH_SHORT).show()
            } else if (!ShizukuShell.hasPermission()) {
                Shizuku.requestPermission(requestCodeShizuku)
            } else {
                loadAllData()
            }
        }

        binding.fcmGuideButton.setOnClickListener { showFcmGuideDialog() }

        binding.searchInput.doAfterTextChanged { applyFilter() }
        binding.systemSwitch.setOnCheckedChangeListener { _, _ -> applyFilter() }

        binding.filterChips.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedBucketCode = when (checkedIds.firstOrNull()) {
                R.id.chipActive -> StandbyBucket.ACTIVE.code
                R.id.chipWorking -> StandbyBucket.WORKING_SET.code
                R.id.chipFrequent -> StandbyBucket.FREQUENT.code
                R.id.chipRare -> StandbyBucket.RARE.code
                R.id.chipRestricted -> StandbyBucket.RESTRICTED.code
                else -> null
            }
            applyFilter()
        }

        binding.pushFilterChips.setOnCheckedStateChangeListener { _, checkedIds ->
            pushFilterMode = when (checkedIds.firstOrNull()) {
                R.id.chipPushFcm -> PUSH_FILTER_FCM
                R.id.chipPushMi -> PUSH_FILTER_MIPUSH
                R.id.chipPushIssue -> PUSH_FILTER_ISSUE
                else -> PUSH_FILTER_ALL
            }
            applyFilter()
        }

        binding.bottomNav.setOnItemSelectedListener { item ->
            isFcmTab = item.itemId == R.id.tab_fcm
            updateTabUi()
            applyFilter()
            true
        }

        Shizuku.addBinderReceivedListenerSticky(binderListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)

        updateTabUi()
        updateStatusUi()
        if (ShizukuShell.hasPermission()) {
            loadAllData()
        }
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        super.onDestroy()
    }

    private fun updateTabUi() {
        binding.toolbar.title = if (isFcmTab) "推送诊断 (FCM / MiPush)" else getString(R.string.app_name)
        binding.fcmCard.visibility = if (isFcmTab) View.VISIBLE else View.GONE
        binding.pushChipsScroll.visibility = if (isFcmTab) View.VISIBLE else View.GONE
        binding.bucketChipsScroll.visibility = if (isFcmTab) View.GONE else View.VISIBLE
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
                val rootSuffix = if (RootShell.hasRoot()) " · Root 已就绪" else " · ADB 模式"
                binding.statusText.text = "Shizuku 已就绪$rootSuffix（点击标签查看详情）"
                binding.actionButton.setText(R.string.btn_refresh)
                binding.statusCard.setCardBackgroundColor(ContextCompat.getColor(this, R.color.status_ok_bg))
            }
        }
    }

    private fun renderFcmCard(status: FcmStatus) {
        val badgeBg = binding.fcmBadge.background.mutate() as? GradientDrawable
        when {
            !status.connected -> {
                binding.fcmBadge.text = "未连接"
                badgeBg?.setColor(Color.parseColor("#C62828"))
            }
            status.connects >= 30 || status.failedLogins > 0 -> {
                binding.fcmBadge.text = "已连接 · 重连偏多"
                badgeBg?.setColor(Color.parseColor("#EF6C00"))
            }
            else -> {
                binding.fcmBadge.text = "已连接"
                badgeBg?.setColor(Color.parseColor("#2E7D32"))
            }
        }
        val wlText = if (status.gmsInDozeWhitelist) "在白名单（正常）" else "不在白名单（建议保留）"
        binding.fcmDetails.text = buildString {
            appendLine("服务器：${status.endpoint}")
            appendLine("在线时长：${status.connectTime}  ·  重连：${status.connects} 次  ·  失败：${status.failedLogins} 次")
            appendLine("心跳：${status.heartbeat}")
            append("GMS Doze 白名单：$wlText")
        }
    }

    private fun loadAllData() {
        if (!ShizukuShell.hasPermission()) {
            binding.swipeRefresh.isRefreshing = false
            return
        }
        binding.swipeRefresh.isRefreshing = true
        lifecycleScope.launch {
            val (loadedFcm, loadedApps) = withContext(Dispatchers.IO) {
                coroutineScope {
                    val fcmDeferred = async { FcmInspector.fetchSystemFcmStatus() }
                    val bucketsDeferred = async { ShizukuShell.fetchAllBuckets() }
                    val pushDeferred = async { FcmInspector.inspectAllAppsPushSupport(packageManager) }
                    val pm = packageManager
                    val installed = pm.getInstalledApplications(PackageManager.GET_META_DATA)

                    val buckets = bucketsDeferred.await()
                    val pushMap = pushDeferred.await()
                    val fcm = fcmDeferred.await()

                    val apps = installed
                        .map { info ->
                            val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                                (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                            val code = buckets[info.packageName] ?: -1
                            val label = labelCache.getOrPut(info.packageName) {
                                pm.getApplicationLabel(info).toString()
                            }
                            val icon = if (iconCache.containsKey(info.packageName)) {
                                iconCache[info.packageName]
                            } else {
                                runCatching { pm.getApplicationIcon(info) }.getOrNull()
                                    .also { iconCache[info.packageName] = it }
                            }
                            AppItem(
                                packageName = info.packageName,
                                label = label,
                                icon = icon,
                                isSystem = isSystem,
                                bucket = StandbyBucket.fromCode(code),
                                pushInfo = pushMap[info.packageName] ?: PushInfo()
                            )
                        }
                        .sortedWith(
                            compareByDescending<AppItem> { it.pushInfo.hasDisabledPushComponent }
                                .thenBy { it.isSystem }
                                .thenBy { it.label.lowercase() }
                        )
                    fcm to apps
                }
            }
            fcmStatus = loadedFcm
            allApps = loadedApps
            renderFcmCard(fcmStatus)
            binding.swipeRefresh.isRefreshing = false
            applyFilter()
        }
    }

    private fun hasPushIssue(item: AppItem): Boolean {
        val p = item.pushInfo
        return p.hasDisabledPushComponent ||
            (p.supportsAnyPush && (!p.notificationsGranted ||
                item.bucket == StandbyBucket.RARE ||
                item.bucket == StandbyBucket.RESTRICTED))
    }

    private fun applyFilter() {
        val query = binding.searchInput.text?.toString()?.trim()?.lowercase().orEmpty()
        val showSystem = binding.systemSwitch.isChecked
        val filtered = allApps.filter { item ->
            val matchSystem = showSystem || !item.isSystem
            val matchQuery = query.isEmpty() ||
                item.label.lowercase().contains(query) ||
                item.packageName.lowercase().contains(query)
            val matchTab = if (isFcmTab) {
                when (pushFilterMode) {
                    PUSH_FILTER_FCM -> item.pushInfo.supportsFcm
                    PUSH_FILTER_MIPUSH -> item.pushInfo.supportsMiPush
                    PUSH_FILTER_ISSUE -> hasPushIssue(item)
                    else -> item.pushInfo.supportsAnyPush
                }
            } else {
                selectedBucketCode == null || item.bucket.code == selectedBucketCode
            }
            matchSystem && matchQuery && matchTab
        }
        adapter.submitList(filtered)
        val fcmCount = allApps.count { it.pushInfo.supportsFcm }
        val miCount = allApps.count { it.pushInfo.supportsMiPush }
        binding.countText.text = if (isFcmTab) {
            "显示 ${filtered.size} 个应用（总计 FCM: $fcmCount · MiPush: $miCount）"
        } else {
            "显示 ${filtered.size} / ${allApps.size} 个应用"
        }
    }

    private fun showHelpDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.bucket_help_title)
            .setMessage(R.string.bucket_help_body)
            .setPositiveButton("知道了", null)
            .show()
    }

    private fun showFcmGuideDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("什么是 FCM？新手 1 分钟看懂")
            .setMessage(
                "1. FCM（Firebase Cloud Messaging）是 Google 提供的系统级统一推送通道。\n" +
                    "   海外 App（如汇丰香港、PayPal、WhatsApp、Wise）大多靠它收消息。\n\n" +
                    "2. 为什么省电？\n" +
                    "   所有支持 FCM 的 App 共用 Google Play 服务的一条长连接（mtalk.google.com:5228），不需要每个 App 自己常驻后台。\n\n" +
                    "3. 在国内收不到推送通常查这 3 点：\n" +
                    "   • 顶部状态是否「已连接」（若重连几十/上百次，检查代理节点是否稳定）；\n" +
                    "   • 目标 App 的通知权限是否开启、standby-bucket 是否为 Working (20) 或 Active (10)；\n" +
                    "   • 目标 App 的推送组件（FCM / MiPush）是否被意外禁用。\n\n" +
                    "4. 关于 FCM Token 是否获取/过期：\n" +
                    "   每个应用的 Token 存放在各自私有 /data/data 目录及 Google 服务端。Shizuku 仅拥有 ADB shell 权限（非 Root），按 Android 沙盒规则无法读取其他应用的私有 Token，因此本页重点提供系统通道状态、组件健康度与权限/分组一键修复。"
            )
            .setPositiveButton("明白了", null)
            .show()
    }

    private fun showFcmDetailDialog(item: AppItem) {
        if (!ShizukuShell.hasPermission()) {
            Toast.makeText(this, R.string.shizuku_not_granted, Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            val (detail, bgMode) = withContext(Dispatchers.IO) {
                PushTokenInspector.inspectFcmDetail(item.packageName) to
                    ShizukuShell.getRunAnyInBackground(item.packageName)
            }
            val msg = buildString {
                appendLine("应用：${item.label} (${item.packageName})")
                appendLine("模式：${if (detail.hasRoot) "Root（已读取本地信息）" else "Shizuku ADB（无 Root）"}")
                appendLine()
                appendLine("【系统 FCM 通道】")
                appendLine("连接：${if (fcmStatus.connected) "已连接 (${fcmStatus.endpoint})" else "未连接"}")
                appendLine("在线时长：${fcmStatus.connectTime} · 重连：${fcmStatus.connects} 次 · 失败：${fcmStatus.failedLogins} 次")
                appendLine("心跳：${fcmStatus.heartbeat}")
                appendLine("GMS 白名单：${if (fcmStatus.gmsInDozeWhitelist) "已加入" else "未加入"}")
                appendLine()
                appendLine("【该应用状态】")
                appendLine("通知权限：${if (item.pushInfo.notificationsGranted) "已开启" else "已关闭"}")
                appendLine("待机分组：${item.bucket.label}")
                appendLine("后台运行(RUN_ANY_IN_BACKGROUND)：$bgMode")
                if (detail.hasRoot) {
                    appendLine()
                    appendLine("【本地 FCM Token 信息】")
                    appendLine("本地 Token：${if (detail.hasToken) detail.tokenPreview else "未检测到"}")
                    appendLine("创建/刷新时间：${detail.tokenTimestamp}")
                }
                appendLine()
                append(detail.rawHint)
            }
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle("FCM 推送详情")
                .setMessage(msg)
                .setPositiveButton("知道了", null)
                .setNeutralButton("修改待机分组") { _, _ -> showEditDialog(item) }
                .show()
        }
    }

    private fun showMiPushDetailDialog(item: AppItem) {
        if (!ShizukuShell.hasPermission()) {
            Toast.makeText(this, R.string.shizuku_not_granted, Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            val (detail, bgMode) = withContext(Dispatchers.IO) {
                PushTokenInspector.inspectMiPushDetail(item.packageName) to
                    ShizukuShell.getRunAnyInBackground(item.packageName)
            }
            val msg = buildString {
                appendLine("应用：${item.label} (${item.packageName})")
                appendLine("模式：${if (detail.hasRoot) "Root（已读取本地信息）" else "Shizuku ADB（无 Root）"}")
                appendLine()
                appendLine("【系统小米推送 (xmsf)】")
                appendLine("进程状态：${if (detail.xmsfRunning) "运行中" else "未运行"}")
                appendLine("Doze 白名单：${if (detail.xmsfWhitelisted) "已加入" else "未加入"}")
                appendLine()
                appendLine("【该应用状态】")
                appendLine("通知权限：${if (item.pushInfo.notificationsGranted) "已开启" else "已关闭"}")
                appendLine("待机分组：${item.bucket.label}")
                appendLine("后台运行(RUN_ANY_IN_BACKGROUND)：$bgMode")
                if (detail.hasRoot) {
                    appendLine()
                    appendLine("【本地 MiPush 注册信息】")
                    appendLine("regId：${if (detail.hasRegId) detail.regIdPreview else "未检测到"}")
                    appendLine("最后更新：${detail.lastUpdated}")
                }
                appendLine()
                append(detail.rawHint)
            }
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle("MiPush 推送详情")
                .setMessage(msg)
                .setPositiveButton("知道了", null)
                .setNeutralButton("修改待机分组") { _, _ -> showEditDialog(item) }
                .show()
        }
    }

    private fun showWarningDialog(item: AppItem) {
        val p = item.pushInfo
        if (p.hasDisabledPushComponent) {
            val msg = buildString {
                appendLine("「推送组件已禁用」是指该应用负责接收推送的后台服务或广播接收器被手动/系统禁用（出现在 disabledComponents 中），可能会导致收不到消息。")
                appendLine()
                appendLine("当前被禁用的组件：")
                p.disabledPushComponents.forEach { appendLine("• $it") }
                appendLine()
                append("提示：如果你平时不需要这个应用的推送，可以保持禁用；若像闲鱼一样收不到消息，点击下方按钮一键恢复。")
            }
            MaterialAlertDialogBuilder(this)
                .setTitle("${item.label} · 推送组件已禁用")
                .setMessage(msg)
                .setPositiveButton("一键启用全部") { _, _ ->
                    lifecycleScope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            p.disabledPushComponents.all { comp ->
                                ShizukuShell.enableComponent(item.packageName, comp).exitCode == 0
                            }
                        }
                        Toast.makeText(
                            this@MainActivity,
                            if (ok) "已启用全部被禁用的推送组件" else "部分组件启用失败",
                            Toast.LENGTH_SHORT
                        ).show()
                        loadAllData()
                    }
                }
                .setNegativeButton("取消", null)
                .show()
        } else {
            MaterialAlertDialogBuilder(this)
                .setTitle("${item.label} · 通知权限已关闭")
                .setMessage("该应用支持推送，但 Android 通知权限 (POST_NOTIFICATIONS) 当前是关闭状态。请前往系统「应用信息 → 通知管理」开启。")
                .setPositiveButton("知道了", null)
                .show()
        }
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

            val pushSummary = buildString {
                append("推送支持：")
                val parts = mutableListOf<String>()
                if (item.pushInfo.supportsFcm) parts.add("FCM")
                if (item.pushInfo.supportsMiPush) parts.add("MiPush")
                append(if (parts.isEmpty()) "未检测到" else parts.joinToString(" + "))
                append(" | 通知：${if (item.pushInfo.notificationsGranted) "已开" else "已关"}")
                if (item.pushInfo.hasDisabledPushComponent) {
                    append("\n⚠ 已禁用的推送组件：${item.pushInfo.disabledPushComponents.joinToString(", ")}")
                }
            }

            val builder = MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle("${item.label}\n${item.packageName}\n$pushSummary")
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

            if (item.pushInfo.hasDisabledPushComponent) {
                builder.setNeutralButton("一键启用推送组件") { _, _ ->
                    lifecycleScope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            item.pushInfo.disabledPushComponents.all { comp ->
                                ShizukuShell.enableComponent(item.packageName, comp).exitCode == 0
                            }
                        }
                        Toast.makeText(
                            this@MainActivity,
                            if (ok) "已启用全部被禁用的推送组件" else "部分组件启用失败",
                            Toast.LENGTH_SHORT
                        ).show()
                        loadAllData()
                    }
                }
            } else {
                builder.setNeutralButton("$toggleLabel\n(当前:$bgMode)") { _, _ ->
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
            }

            builder.setNegativeButton("取消", null).show()
        }
    }

    companion object {
        private const val PUSH_FILTER_ALL = 0
        private const val PUSH_FILTER_FCM = 1
        private const val PUSH_FILTER_MIPUSH = 2
        private const val PUSH_FILTER_ISSUE = 3
    }
}
