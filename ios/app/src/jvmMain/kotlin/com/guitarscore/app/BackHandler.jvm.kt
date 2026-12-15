package com.guitarscore.app

import androidx.compose.runtime.Composable

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    // jvm 仅用于单元测试，没有返回键。
}
