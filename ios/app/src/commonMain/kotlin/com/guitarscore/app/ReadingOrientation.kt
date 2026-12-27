package com.guitarscore.app

/**
 * 看谱页的竖屏策略（用户反馈，2026-12-16）：
 * - 进入看谱（ReaderScreen 显示乐谱）时锁定竖屏，横屏不再进入双页/横向看谱；
 * - 回到曲库、设置、工具等操作页时恢复系统自动旋转，横屏只用于设置和操作。
 *
 * 平台实现负责把「当前是否在看谱」交给系统：iOS 通过窗口场景的
 * supportedInterfaceOrientations + requestGeometryUpdate；Android 通过
 * Activity.requestedOrientation；jvm 测试目标为空实现。
 */
expect fun setReadingPortraitLock(enabled: Boolean)
