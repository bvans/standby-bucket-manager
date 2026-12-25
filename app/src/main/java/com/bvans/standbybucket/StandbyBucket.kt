package com.bvans.standbybucket

import androidx.annotation.ColorRes

enum class StandbyBucket(
    val code: Int,
    val cliName: String,
    val label: String,
    val description: String,
    @ColorRes val colorRes: Int
) {
    EXEMPTED(5, "active", "EXEMPTED (5)", "系统豁免 / Doze 白名单", R.color.bucket_exempted),
    ACTIVE(10, "active", "ACTIVE (10)", "活跃（最宽松，几乎不限后台）", R.color.bucket_active),
    WORKING_SET(20, "working_set", "WORKING (20)", "常用（推荐：省电与推送平衡）", R.color.bucket_working_set),
    FREQUENT(30, "frequent", "FREQUENT (30)", "较常使用（适度限制）", R.color.bucket_frequent),
    RARE(40, "rare", "RARE (40)", "极少使用（严限，易触发断网）", R.color.bucket_rare),
    RESTRICTED(45, "restricted", "RESTRICTED (45)", "受限（最严格限制）", R.color.bucket_restricted),
    UNKNOWN(-1, "unknown", "UNKNOWN", "未知或未获取", R.color.bucket_unknown);

    companion object {
        val editableBuckets = listOf(ACTIVE, WORKING_SET, FREQUENT, RARE, RESTRICTED)

        fun fromCode(code: Int): StandbyBucket = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}
