package com.guitarscore.app

import com.guitarscore.core.layout.AnnotationLevel
import com.guitarscore.contract.Strictness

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
    APPEARANCE,
    DEFAULT_SPEED,
    DEFAULT_LOOP,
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

/**
 * R43：设置首屏最后一排胶囊也收成摘要行。主题三档的说明说清界面与谱纸
 * 一起变色，避免「深色只是换个外框」的误解；顺序仍跟 [AppAppearance.entries]。
 */
internal val APPEARANCE_OPTIONS: List<SettingsOption<AppAppearance>> =
    AppAppearance.entries.map { appearance ->
        SettingsOption(
            value = appearance,
            label = appearance.label,
            detail = when (appearance) {
                AppAppearance.SYSTEM -> "随 iPad 的明暗设置自动切换"
                AppAppearance.LIGHT -> "始终使用浅色界面，谱纸纯白、谱面黑色"
                AppAppearance.DARK -> "始终使用深色界面，谱纸纯黑、谱面白色"
            },
        )
    }

/**
 * R43：默认速度与看谱「工具 → 播放速度」共用同一份三档和说明。
 * 设置里多写清这是「新打开一首谱面时」的默认，不把看谱时的临时速度混进来。
 */
internal val DEFAULT_SPEED_OPTIONS: List<SettingsOption<Double>> =
    READER_SPEED_OPTIONS.map { option ->
        SettingsOption(
            value = option.rate,
            label = "${option.label}　${option.name}",
            detail = option.detail,
        )
    }

/**
 * R45：设置里的「默认循环」跟看谱「工具 → 循环」用同一份三档（关 / 整曲 / 本页）
 * 和说明。设置只决定新打开一首谱面时从哪一档开始，不把看谱中的临时调整写回默认。
 */
internal val DEFAULT_LOOP_OPTIONS: List<SettingsOption<ReaderLoopMode>> =
    ReaderLoopMode.entries.map { mode ->
        SettingsOption(
            value = mode,
            label = mode.label,
            detail = readerLoopModeDetail(mode),
        )
    }

/** 设置摘要行显示的默认速度，带原速/稍慢/半速的名称；不认识的旧值只写倍率。 */
internal fun defaultSpeedChoiceValue(rate: Double): String =
    DEFAULT_SPEED_OPTIONS.firstOrNull { kotlin.math.abs(it.value - rate) < 0.001 }
        ?.label
        ?: readerSpeedLabel(rate)

/** 设置摘要行显示的默认循环；写成完整词组，不让人猜「整曲」是开关还是模式。 */
internal fun defaultLoopChoiceValue(mode: ReaderLoopMode): String = when (mode) {
    ReaderLoopMode.OFF -> "关"
    ReaderLoopMode.WHOLE -> "整曲循环"
    ReaderLoopMode.PAGE -> "本页循环"
}

/**
 * R46：实时校准的「判定严格度」三档。旧侧栏只有三个并排小胶囊，只有选中项有底色，
 * 没说明各档差在哪，也看不出当前选的是哪一档。这里跟设置里的选择页共用同一列法：
 * 严格 / 标准 / 宽松各有白话说明，标准是默认。
 *
 * 说明里的数值就是 [CalibOptions] 的默认容差乘三档系数后的实际门限
 * （0.12 s / 50 音分 × 0.6、1.0、1.6）。界面不另写第二份门限，也不拿它改判定。
 */
internal val PRACTICE_STRICTNESS_OPTIONS: List<SettingsOption<Strictness>> = listOf(
    SettingsOption(
        value = Strictness.STRICT,
        label = "严格",
        detail = "稍有偏差就标出：节奏约 ±0.07 秒、音高 ±30 音分。适合已经弹熟、想抠细节的段落。",
    ),
    SettingsOption(
        value = Strictness.STANDARD,
        label = "标准",
        detail = "默认档：节奏约 ±0.12 秒、音高 ±50 音分。适合大多数日常练习。",
    ),
    SettingsOption(
        value = Strictness.LENIENT,
        label = "宽松",
        detail = "先放过小偏差：节奏约 ±0.19 秒、音高 ±80 音分。适合刚上手、还不稳定时。",
    ),
)

/** 选项页当前的标签；未知值退回默认「标准」，与偏好解码保持一致。 */
internal fun practiceStrictnessLabel(value: Strictness): String =
    PRACTICE_STRICTNESS_OPTIONS.firstOrNull { it.value == value }?.label ?: "标准"

/** 偏好解码：坏值或旧版本留下的未知值回「标准」，不抛异常。 */
internal fun practiceStrictnessFromWire(value: String?): Strictness =
    Strictness.entries.firstOrNull { it.wire == value } ?: Strictness.STANDARD
