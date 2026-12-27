package com.guitarscore.app

import android.view.WindowManager

/** 安卓：演奏/练习时给窗口加 FLAG_KEEP_SCREEN_ON（T-0402）。 */
actual fun setKeepScreenOn(enabled: Boolean) {
    val window = AndroidHost.activityOrNull()?.window ?: return
    runCatching {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}
