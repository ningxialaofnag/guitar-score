package com.guitarscore.app

import android.view.KeyEvent
import com.guitarscore.app.performance.PerformanceKeyHub

/**
 * 安卓宿主（T-0303/T-0402）：把 Activity 收到的硬件按键交给演奏会话。
 *
 * 与 iOS 的 `PedalBridge` 共用 [PerformanceKeyHub] 和 USB HID usage 映射表
 * （`performance/PerformanceControls.kt`），这里只多一层 Android
 * `KeyEvent.keyCode` → HID usage 的翻译。蓝牙翻页踏板/外接键盘接到平板上通常
 * 就是这些 keyCode；未映射的键返回 null，由 Activity 交回系统，不吞事件。
 *
 * 注意：Android 的 PAGE_DOWN/DPAD 等键码与 USB HID 数值不同，不能混用。
 */
object AndroidPedalBridge {
    /** Android `KeyEvent.keyCode` → USB HID Keyboard/Keypad usage；未映射返回 null。 */
    fun hidUsageFor(keyCode: Int): Long? = when (keyCode) {
        KeyEvent.KEYCODE_PAGE_DOWN -> 0x4EL
        KeyEvent.KEYCODE_DPAD_DOWN -> 0x51L
        KeyEvent.KEYCODE_DPAD_RIGHT -> 0x4FL
        KeyEvent.KEYCODE_SPACE -> 0x2CL
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> 0x28L
        KeyEvent.KEYCODE_PAGE_UP -> 0x4BL
        KeyEvent.KEYCODE_DPAD_UP -> 0x52L
        KeyEvent.KEYCODE_DPAD_LEFT -> 0x50L
        KeyEvent.KEYCODE_ESCAPE -> 0x29L
        KeyEvent.KEYCODE_P -> 0x13L
        else -> null
    }

    /** 返回 true 表示按键已被演奏会话消费（宿主据此吞掉事件）。 */
    fun handleKey(keyCode: Int): Boolean =
        hidUsageFor(keyCode)?.let { usage -> PerformanceKeyHub.dispatch(usage) } ?: false
}
