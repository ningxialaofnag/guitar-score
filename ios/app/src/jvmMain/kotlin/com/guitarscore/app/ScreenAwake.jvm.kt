package com.guitarscore.app

actual fun setKeepScreenOn(enabled: Boolean) {
    // jvm 目标只用于桌面单元测试，没有屏幕需要保持常亮。
}
