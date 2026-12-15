package com.guitarscore.app

import androidx.compose.runtime.Composable

/**
 * 平台返回键/手势（T-0303 安卓外壳补丁）：Android 交给系统 BackHandler，
 * iOS 与 jvm 测试目标没有硬件返回键，实现为空。
 *
 * 共享界面把所有「返回上一层」的状态转换集中在 [GuitarScoreApp]：曲库/看谱/识别校对/
 * 听音自检/关于，按屏幕优先级回退；没有可回退的界面时 enabled=false，交给系统退出。
 */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)
