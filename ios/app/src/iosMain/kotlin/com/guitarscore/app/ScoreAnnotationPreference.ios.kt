package com.guitarscore.app

import com.guitarscore.core.layout.AnnotationLevel
import platform.Foundation.NSUserDefaults

/**
 * iOS：与匿名统计开关一样走 NSUserDefaults（键带 com.guitarscore 前缀，卸载即清）。
 * 没用过设置时 `stringForKey` 为 null → 产品默认 PERFORMANCE。
 */
private class IosScoreAnnotationSettings : ScoreAnnotationSettings {
    private val defaults: NSUserDefaults get() = NSUserDefaults.standardUserDefaults

    override fun load(): AnnotationLevel =
        annotationLevelFromWire(defaults.stringForKey(KEY))

    override fun save(level: AnnotationLevel) {
        defaults.setObject(level.wire, forKey = KEY)
    }

    private companion object {
        const val KEY: String = "com.guitarscore.annotation.level"
    }
}

actual fun platformScoreAnnotationSettings(): ScoreAnnotationSettings = IosScoreAnnotationSettings()
