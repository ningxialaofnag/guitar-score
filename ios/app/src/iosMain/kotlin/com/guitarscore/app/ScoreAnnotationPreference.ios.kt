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

    override fun loadTabRhythm(): Boolean =
        if (defaults.objectForKey(TAB_RHYTHM_KEY) == null) {
            true
        } else {
            defaults.boolForKey(TAB_RHYTHM_KEY)
        }

    override fun saveTabRhythm(enabled: Boolean) {
        defaults.setBool(enabled, forKey = TAB_RHYTHM_KEY)
    }

    private companion object {
        const val KEY: String = "com.guitarscore.annotation.level"
        const val TAB_RHYTHM_KEY: String = "com.guitarscore.tab.rhythm"
    }
}

actual fun platformScoreAnnotationSettings(): ScoreAnnotationSettings = IosScoreAnnotationSettings()
