package com.guitarscore.app

import com.guitarscore.app.performance.PerformanceKeyHub

/**
 * Swift 宿主（ios/host/main.swift）收取硬件键盘/蓝牙踏板按键的入口。
 *
 * Swift 只能方便地调用普通方法（Kotlin 函数类型导出成 ObjC 接口很难构造），所以这里
 * 只暴露 `handleKey(hidUsage:)`：传入 `UIKey.keyCode.rawValue`（USB HID usage），
 * 由 [PerformanceKeyHub] 映射成演奏动作并交给当前会话。返回 true 表示已处理。
 */
object PedalBridge {
    fun handleKey(hidUsage: Int): Boolean = PerformanceKeyHub.dispatch(hidUsage.toLong())
}
