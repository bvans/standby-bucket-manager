package com.bvans.standbybucket

import androidx.annotation.ColorRes

enum class StandbyBucket(
    val code: Int,
    val cliName: String,
    val label: String,
    val description: String,
    @ColorRes val colorRes: Int
) {
    EXEMPTED(5, "active", "EXEMPTED (5)", "不受限制（白名单/系统豁免，只读）", R.color.bucket_exempted),
    ACTIVE(10, "active", "ACTIVE (10)", "不限任务/闹钟/联网 · 推送最快，耗电最高", R.color.bucket_active),
    WORKING_SET(20, "working_set", "WORKING (20)", "轻微延迟非紧急任务 · 推送稳且较省电（推荐）", R.color.bucket_working_set),
    FREQUENT(30, "frequent", "FREQUENT (30)", "明显延后任务与闹钟 · 更省电，非系统推送易延迟", R.color.bucket_frequent),
    RARE(40, "rare", "RARE (40)", "大幅限任务并可能后台断网 · 易漏消息，省电强", R.color.bucket_rare),
    RESTRICTED(45, "restricted", "RESTRICTED (45)", "冻结大部分后台任务/联网 · 最省电，基本无后台", R.color.bucket_restricted),
    UNKNOWN(-1, "unknown", "UNKNOWN", "未知或未获取", R.color.bucket_unknown);

    companion object {
        val editableBuckets = listOf(ACTIVE, WORKING_SET, FREQUENT, RARE, RESTRICTED)

        fun fromCode(code: Int): StandbyBucket = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}
