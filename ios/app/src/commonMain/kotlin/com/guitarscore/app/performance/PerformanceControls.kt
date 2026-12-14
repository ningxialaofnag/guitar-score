package com.guitarscore.app.performance

import com.guitarscore.ui.performance.PerformanceSession

/**
 * 演奏模式的外部控制动作（T-0402）。
 *
 * 来源只有两类：硬件踏板/外接键盘（蓝牙翻页器通常模拟 PageDown / 方向键 / 空格），
 * 以及界面上的按钮。两者走同一条路径，避免「点屏幕能翻、踩踏板不能翻」的分叉。
 */
enum class PedalAction {
    /** 下一行：等价于 `PerformanceSession.onPedalPress()`（前进并暂停自动）。 */
    NEXT_ROW,

    /** 上一行：等价于 `previousManual()`。 */
    PREVIOUS_ROW,

    /** 暂停/继续自动推进。 */
    TOGGLE_PAUSE,
}

/**
 * 硬件键盘 usage → 动作的映射。
 *
 * 数值是 USB HID Keyboard/Keypad usage（与 iOS 的 `UIKeyboardHIDUsage` 是同一套），
 * 不是 macOS 的虚拟键码；所以 Swift 宿主直接把 `UIKey.keyCode.rawValue` 传进来即可。
 *
 * 选这些键的理由：市面蓝牙翻页踏板（iRig BlueTurn、Airturn、Donner 等）默认固件
 * 大多发 PageUp/PageDown 或方向键，部分发空格/回车。上一页只给 PageUp/↑/←，避免
 * 误触；暂停给 Esc 与 P 两个「不常被踏板占用」的键。
 */
object PerformanceKeyRules {
    // USB HID Keyboard/Keypad usages (0x07 page)
    const val SPACE: Long = 0x2C
    const val RETURN: Long = 0x28
    const val ESCAPE: Long = 0x29
    const val KEY_P: Long = 0x13
    const val PAGE_UP: Long = 0x4B
    const val PAGE_DOWN: Long = 0x4E
    const val RIGHT_ARROW: Long = 0x4F
    const val LEFT_ARROW: Long = 0x50
    const val DOWN_ARROW: Long = 0x51
    const val UP_ARROW: Long = 0x52

    /** 未知键返回 null：宿主不应吞掉它们（否则会挡住系统/其他控件的按键）。 */
    fun actionForHidUsage(usage: Long): PedalAction? = when (usage) {
        PAGE_DOWN, DOWN_ARROW, RIGHT_ARROW, SPACE, RETURN -> PedalAction.NEXT_ROW
        PAGE_UP, UP_ARROW, LEFT_ARROW -> PedalAction.PREVIOUS_ROW
        ESCAPE, KEY_P -> PedalAction.TOGGLE_PAUSE
        else -> null
    }
}

/**
 * 把动作交给演奏会话。返回会话是否真的改变了状态（宿主可据此决定是否「已处理」）。
 *
 * 防误触锁定期间踏板仍然有效：锁的是屏幕触摸（防止手掌/手腕碰翻页），不是脚。
 */
fun applyPedalAction(session: PerformanceSession, action: PedalAction): Boolean = when (action) {
    PedalAction.NEXT_ROW -> session.onPedalPress()
    PedalAction.PREVIOUS_ROW -> session.previousManual()
    PedalAction.TOGGLE_PAUSE -> session.togglePause()
}

/**
 * 硬件键盘事件总线：平台宿主（iOS 的 Swift UIViewController）把按键 usage 交给
 * [dispatch]，由当前注册的演奏会话处理。
 *
 * 为什么是单例而不是让 Swift 直接拿到 Kotlin 闭包：Kotlin 函数类型导出到 ObjC 是
 * `Function1` 接口，Swift 侧构造很别扭；导出一个普通方法让 Swift 调用最简单。
 * 同一时刻最多只有一个演奏会话，用 `onAction` 由 Compose 侧在 DisposableEffect 里注册。
 */
object PerformanceKeyHub {
    /** 当前演奏会话的动作处理器；null 表示没有会话在监听。 */
    var onAction: ((PedalAction) -> Boolean)? = null

    /** 返回 true 表示按键已被识别并交给当前会话（宿主据此吞掉事件）。 */
    fun dispatch(hidUsage: Long): Boolean {
        val action = PerformanceKeyRules.actionForHidUsage(hidUsage) ?: return false
        return onAction?.invoke(action) ?: false
    }
}
