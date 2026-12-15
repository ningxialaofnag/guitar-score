package com.guitarscore.app

import com.guitarscore.core.layout.AnnotationLevel

/**
 * jvm：只用于单元测试，放在内存里，测试不写盘、不污染开发机。
 * 同一进程内保存的值对后续读取可见（与平台一致）。
 */
private object JvmScoreAnnotationSettings : ScoreAnnotationSettings {
    private var level: AnnotationLevel = DEFAULT_ANNOTATION_LEVEL

    override fun load(): AnnotationLevel = level

    override fun save(level: AnnotationLevel) {
        this.level = level
    }
}

actual fun platformScoreAnnotationSettings(): ScoreAnnotationSettings = JvmScoreAnnotationSettings
