package com.guitarscore.app

import androidx.compose.runtime.Composable

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    // iOS 没有系统返回键；界面内的「返回」按钮走各自的 onBack。
}
