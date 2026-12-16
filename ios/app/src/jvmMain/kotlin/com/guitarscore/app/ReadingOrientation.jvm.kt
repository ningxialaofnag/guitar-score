package com.guitarscore.app

actual fun setReadingPortraitLock(enabled: Boolean) {
    // jvm 目标只用于桌面单元测试，没有窗口方向。
}
