package com.bvans.standbybucket

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FcmAppDetail(
    val hasRoot: Boolean,
    val hasToken: Boolean = false,
    val tokenPreview: String = "未检测到",
    val tokenTimestamp: String = "-",
    val appIdFileFound: Boolean = false,
    val rawHint: String = ""
)

data class MiPushAppDetail(
    val hasRoot: Boolean,
    val xmsfRunning: Boolean = false,
    val xmsfWhitelisted: Boolean = false,
    val hasRegId: Boolean = false,
    val regIdPreview: String = "未检测到",
    val lastUpdated: String = "-",
    val rawHint: String = ""
)

object PushTokenInspector {

    private fun mask(value: String): String {
        val v = value.trim()
        return if (v.length <= 16) v else "${v.take(10)}...${v.takeLast(6)}"
    }

    private fun formatEpoch(millis: Long): String {
        if (millis <= 0L) return "-"
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        return sdf.format(Date(millis))
    }

    fun inspectFcmDetail(pkg: String): FcmAppDetail {
        if (!RootShell.hasRoot()) {
            return FcmAppDetail(
                hasRoot = false,
                rawHint = "当前仅使用 Shizuku（ADB 非 Root 权限），无法读取 /data/data/$pkg/shared_prefs/ 下的私有 Token 文件。\n授予 Root（KernelSU/Magisk）权限后，此处可查看本地 Token 是否已生成及刷新/创建时间。"
            )
        }

        val appIdPath = "/data/data/$pkg/shared_prefs/com.google.android.gms.appid.xml"
        val res = RootShell.exec("cat '$appIdPath' 2>/dev/null")
        val xml = res.output
        if (xml.isBlank()) {
            return FcmAppDetail(
                hasRoot = true,
                appIdFileFound = false,
                rawHint = "未找到 com.google.android.gms.appid.xml（该应用可能尚未初始化 Firebase 或未注册过 FCM Token）。"
            )
        }

        // Extract |T| token entry: {"token":"...","appVersion":"...","timestamp":171...}
        val tokenMatch = Regex("""&quot;token&quot;:&quot;([^&]+)&quot;|"token":"([^"]+)"""").find(xml)
        val token = tokenMatch?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }.orEmpty()

        val tsMatch = Regex("""&quot;timestamp&quot;:(\d+)|"timestamp":(\d+)""").find(xml)
        val ts = tsMatch?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }?.toLongOrNull() ?: 0L

        val creMatch = Regex("""name="[^"]*\|S\|cre">(\d+)<""").find(xml)
        val creTs = creMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L

        val bestTs = if (ts > 0L) ts else creTs
        val fileStat = RootShell.exec("stat -c %Y '$appIdPath' 2>/dev/null").output.trim().toLongOrNull() ?: 0L
        val displayTime = when {
            bestTs > 0L -> formatEpoch(bestTs)
            fileStat > 0L -> formatEpoch(fileStat * 1000L) + " (文件修改时间)"
            else -> "-"
        }

        return FcmAppDetail(
            hasRoot = true,
            hasToken = token.isNotBlank(),
            tokenPreview = if (token.isNotBlank()) mask(token) else "文件中未找到 token 字段",
            tokenTimestamp = displayTime,
            appIdFileFound = true,
            rawHint = if (token.isNotBlank()) {
                "说明：FCM Token 没有固定倒计时有效期；通常在应用重装、清数据、长期离线（约数月）或服务端主动轮换时失效，是否被服务端吊销只能由应用下次联网确认。"
            } else {
                "找到了 appid.xml，但未解析出活跃 Token（可能仅初始化了 InstanceID / Firebase）。"
            }
        )
    }

    fun inspectMiPushDetail(pkg: String): MiPushAppDetail {
        val xmsfRunning = ShizukuShell.exec("pidof com.xiaomi.xmsf").output.isNotBlank()
        val whitelistOut = ShizukuShell.exec("dumpsys deviceidle whitelist").output
        val xmsfWhitelisted = whitelistOut.lineSequence().any { it.contains("com.xiaomi.xmsf") }

        if (!RootShell.hasRoot()) {
            return MiPushAppDetail(
                hasRoot = false,
                xmsfRunning = xmsfRunning,
                xmsfWhitelisted = xmsfWhitelisted,
                rawHint = "当前仅使用 Shizuku（ADB 非 Root 权限），无法读取 /data/data/$pkg/shared_prefs/mipush*.xml。\n授予 Root 权限后可查看本地 MiPush regId 及更新时间。"
            )
        }

        val prefsRes = RootShell.exec("ls /data/data/$pkg/shared_prefs/mipush*.xml 2>/dev/null")
        val firstFile = prefsRes.output.lineSequence().map { it.trim() }.firstOrNull { it.isNotBlank() }
        if (firstFile == null) {
            return MiPushAppDetail(
                hasRoot = true,
                xmsfRunning = xmsfRunning,
                xmsfWhitelisted = xmsfWhitelisted,
                rawHint = "未找到 mipush*.xml（该应用可能尚未向小米推送完成注册）。"
            )
        }

        val xml = RootShell.exec("cat '$firstFile' 2>/dev/null").output
        val regId = Regex("""name="regId"[^>]*>([^<]+)<""").find(xml)?.groupValues?.getOrNull(1).orEmpty()
        val mtimeSec = RootShell.exec("stat -c %Y '$firstFile' 2>/dev/null").output.trim().toLongOrNull() ?: 0L

        return MiPushAppDetail(
            hasRoot = true,
            xmsfRunning = xmsfRunning,
            xmsfWhitelisted = xmsfWhitelisted,
            hasRegId = regId.isNotBlank(),
            regIdPreview = if (regId.isNotBlank()) mask(regId) else "未找到 regId",
            lastUpdated = if (mtimeSec > 0L) formatEpoch(mtimeSec * 1000L) else "-",
            rawHint = "来源：${firstFile.substringAfterLast('/')}"
        )
    }
}
