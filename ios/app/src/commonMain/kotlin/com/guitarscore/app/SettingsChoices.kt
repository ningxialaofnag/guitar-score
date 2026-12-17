package com.guitarscore.app

import com.guitarscore.core.layout.AnnotationLevel

/**
 * R42：设置里「指法标注」「曲名语言」两组多选一的选项页数据。
 *
 * 旧版把候选做成一行小胶囊，只有选中项的说明会出现在下方。用户想比较
 * 「演奏默认」和「极简」有什么区别，只能先点一下改变设置再看；本页把
 * 所有选项、各自说明和当前选中项一次列全，点选才生效，返回不改设置。
 *
 * 选项值和顺序仍来自原来的枚举，说明复用已经过产品文案的 displayHint / hint；
 * 这里只负责把标签与说明绑定到同一个列表，界面不再手写第二份。
 */
internal enum class SettingsChoiceSheet {
    ANNOTATION,
    LANGUAGE,
}

internal data class SettingsOption<T>(
    val value: T,
    val label: String,
    val detail: String,
)

internal val ANNOTATION_LEVEL_OPTIONS: List<SettingsOption<AnnotationLevel>> =
    AnnotationLevel.entries.map { level ->
        SettingsOption(
            value = level,
            label = level.displayName,
            detail = level.displayHint,
        )
    }

internal val METADATA_LANGUAGE_OPTIONS: List<SettingsOption<MetadataTranslationMode>> =
    MetadataTranslationMode.entries.map { mode ->
        SettingsOption(
            value = mode,
            label = mode.label,
            detail = mode.hint,
        )
    }
