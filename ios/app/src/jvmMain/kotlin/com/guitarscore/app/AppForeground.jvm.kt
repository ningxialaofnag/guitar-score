package com.guitarscore.app

import androidx.compose.runtime.Composable

/** jvm 只跑纯逻辑 / 排版测试；没有窗口生命周期，始终视为前台。 */
@Composable
internal actual fun rememberAppForeground(): Boolean = true
