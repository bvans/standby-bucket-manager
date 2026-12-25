package com.bvans.standbybucket

data class FcmStatus(
    val connected: Boolean = false,
    val endpoint: String = "未知",
    val connectTime: String = "-",
    val connects: Int = 0,
    val failedLogins: Int = 0,
    val heartbeat: String = "-",
    val lastPing: String = "-",
    val gmsInDozeWhitelist: Boolean = false,
    val rawSummary: String = ""
)

data class PushInfo(
    val supportsFcm: Boolean = false,
    val supportsMiPush: Boolean = false,
    val hasDisabledPushComponent: Boolean = false,
    val disabledPushComponents: List<String> = emptyList(),
    val notificationsGranted: Boolean = true
) {
    val supportsAnyPush: Boolean get() = supportsFcm || supportsMiPush
}
