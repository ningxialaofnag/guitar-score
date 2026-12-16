package com.guitarscore.app

import android.content.pm.ActivityInfo

actual fun setReadingPortraitLock(enabled: Boolean) {
    val activity = AndroidHost.activityOrNull() ?: return
    activity.requestedOrientation = if (enabled) {
        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    } else {
        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
}
