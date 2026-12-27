package com.guitarscore.app

import platform.UIKit.UIApplication

actual fun setKeepScreenOn(enabled: Boolean) {
    UIApplication.sharedApplication.idleTimerDisabled = enabled
}
