package com.guitarscore.app

/**
 * 屏幕常亮开关（T-0402）。
 *
 * 演奏/练习时用户双手在琴上，不能每 30 秒去点一下屏幕。进入演奏模式时打开，
 * 退出时恢复系统默认。平台实现：
 * - iOS：`UIApplication.sharedApplication.idleTimerDisabled`
 * - jvm：仅测试用的空实现（不影响桌面测试）
 */
expect fun setKeepScreenOn(enabled: Boolean)
