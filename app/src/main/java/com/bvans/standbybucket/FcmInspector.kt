package com.bvans.standbybucket

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

object FcmInspector {

    fun fetchSystemFcmStatus(): FcmStatus {
        val gcmDump = ShizukuShell.exec(
            "dumpsys activity service com.google.android.gms/.gcm.GcmService"
        ).output

        val whitelistOut = ShizukuShell.exec("dumpsys deviceidle whitelist").output
        val gmsWhitelisted = whitelistOut.lineSequence().any {
            it.contains("com.google.android.gms")
        }

        if (gcmDump.isBlank()) {
            return FcmStatus(
                connected = false,
                endpoint = "未获取到 GcmService",
                gmsInDozeWhitelist = gmsWhitelisted,
                rawSummary = "可能未安装 Google Play 服务或 Shizuku 无输出"
            )
        }

        val endpoint = Regex("""connected=([^\s,]+)""")
            .find(gcmDump)?.groupValues?.getOrNull(1)
            ?.let { raw ->
                val port = Regex("""port=(\d+)""").find(gcmDump)?.groupValues?.getOrNull(1)
                if (port != null) "$raw:$port" else raw
            }
            ?: "未连接"

        val connected = gcmDump.contains("connected=") && !gcmDump.contains("connected=null")
        val connects = Regex("""connects=(\d+)""")
            .find(gcmDump)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val failedLogins = Regex("""failedLogins=(\d+)""")
            .find(gcmDump)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val connectTime = Regex("""connectTime=([^\s]+)""")
            .find(gcmDump)?.groupValues?.getOrNull(1) ?: "-"
        val heartbeat = Regex("""Heartbeat:\s*([^\n]+)""")
            .find(gcmDump)?.groupValues?.getOrNull(1)?.trim() ?: "-"
        val lastPing = Regex("""Last ping:\s*([^\s]+)""")
            .find(gcmDump)?.groupValues?.getOrNull(1) ?: "-"

        return FcmStatus(
            connected = connected,
            endpoint = endpoint,
            connectTime = connectTime,
            connects = connects,
            failedLogins = failedLogins,
            heartbeat = heartbeat,
            lastPing = lastPing,
            gmsInDozeWhitelist = gmsWhitelisted,
            rawSummary = gcmDump.lineSequence().take(12).joinToString("\n")
        )
    }

    /**
     * Collect push-support metadata (FCM / MiPush) using PackageManager, including
     * disabled components detected via MATCH_DISABLED_COMPONENTS.
     */
    fun inspectAllAppsPushSupport(pm: PackageManager): Map<String, PushInfo> {
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS
        val fcmPackages = HashSet<String>()
        val miPushPackages = HashSet<String>()
        val disabledByPkg = HashMap<String, MutableList<String>>()

        // Modern FCM service
        val fcmIntent = Intent("com.google.firebase.MESSAGING_EVENT")
        pm.queryIntentServices(fcmIntent, flags).forEach { ri ->
            val si = ri.serviceInfo ?: return@forEach
            fcmPackages.add(si.packageName)
            if (!si.enabled) {
                disabledByPkg.getOrPut(si.packageName) { mutableListOf() }.add(si.name)
            }
        }

        // Legacy GCM/FCM receiver
        val gcmIntent = Intent("com.google.android.c2dm.intent.RECEIVE")
        pm.queryBroadcastReceivers(gcmIntent, flags).forEach { ri ->
            val ai = ri.activityInfo ?: return@forEach
            fcmPackages.add(ai.packageName)
            if (!ai.enabled) {
                disabledByPkg.getOrPut(ai.packageName) { mutableListOf() }.add(ai.name)
            }
        }

        // MiPush receiver/service
        val miPushActions = listOf(
            "com.xiaomi.mipush.RECEIVE_MESSAGE",
            "com.xiaomi.mipush.MESSAGE_ARRIVED"
        )
        miPushActions.forEach { action ->
            pm.queryBroadcastReceivers(Intent(action), flags).forEach { ri ->
                val ai = ri.activityInfo ?: return@forEach
                miPushPackages.add(ai.packageName)
                if (!ai.enabled) {
                    disabledByPkg.getOrPut(ai.packageName) { mutableListOf() }.add(ai.name)
                }
            }
        }

        // Check ONLY actually disabled push components via awk over dumpsys package
        val awkCmd = "dumpsys package | awk '/^  Package \\[/{p=\$0; sub(/.*\\[/,\"\",p); sub(/\\].*/,\"\",p); d=0; next} /disabledComponents:/{d=1; next} /enabledComponents:/{d=0; next} /^  Package|^$/{d=0} d && (\$0 ~ /XMPushService|NetworkStatusReceiver|FirebaseMessagingService/){gsub(/^[ \\t]+/,\"\"); print p \"=\" \$0}'"
        val disabledDump = ShizukuShell.exec(awkCmd).output
        disabledDump.lineSequence().forEach { line ->
            val idx = line.indexOf('=')
            if (idx <= 0) return@forEach
            val pkg = line.substring(0, idx).trim()
            val comp = line.substring(idx + 1).trim()
            if (comp.contains("XMPushService") || comp.contains("NetworkStatusReceiver")) {
                miPushPackages.add(pkg)
            } else {
                fcmPackages.add(pkg)
            }
            val list = disabledByPkg.getOrPut(pkg) { mutableListOf() }
            if (!list.contains(comp)) list.add(comp)
        }

        // Notification permission state (Android 13+)
        val allPkgs = fcmPackages + miPushPackages
        val result = HashMap<String, PushInfo>(allPkgs.size)
        for (pkg in allPkgs) {
            val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.checkPermission(android.Manifest.permission.POST_NOTIFICATIONS, pkg) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
            val disabled = disabledByPkg[pkg].orEmpty()
            result[pkg] = PushInfo(
                supportsFcm = fcmPackages.contains(pkg),
                supportsMiPush = miPushPackages.contains(pkg),
                hasDisabledPushComponent = disabled.isNotEmpty(),
                disabledPushComponents = disabled,
                notificationsGranted = notifGranted
            )
        }
        return result
    }
}
