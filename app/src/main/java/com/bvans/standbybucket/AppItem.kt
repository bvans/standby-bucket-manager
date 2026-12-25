package com.bvans.standbybucket

import android.graphics.drawable.Drawable

data class AppItem(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isSystem: Boolean,
    val bucket: StandbyBucket,
    val pushInfo: PushInfo = PushInfo()
)
