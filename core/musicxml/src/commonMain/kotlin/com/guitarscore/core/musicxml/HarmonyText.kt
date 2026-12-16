package com.guitarscore.core.musicxml

import com.guitarscore.contract.PitchStep

/**
 * 和弦标记的显示文本（契约 1.3.0 `HarmonyMark.text`）。
 *
 * MusicXML 的 `<harmony>` 是结构化数据（根音 + kind + 可选 bass）；谱面只画显示名。
 * 解析器和校对页的人工输入必须共用这一份规则，否则 MusicXML 导入的 "Cmaj7" 与
 * 手工选的同一个和弦会显示成两种写法。
 *
 * 只负责拼字符串，不读写 Score，也不做音乐理论推断：`kind` 取 MusicXML 的取值，
 * `<kind text>` 存在时优先使用其文字；没有 `text` 时使用内置后缀表；未知 kind
 * 原样显示，避免吞掉信息。
 */
object HarmonyText {
    /** 根音/低音的音名拼写：C、C#、Cb、C##、Cbb。 */
    fun pitchName(step: PitchStep, alter: Int): String = when (alter) {
        0 -> step.wire
        1 -> step.wire + "#"
        2 -> step.wire + "##"
        -1 -> step.wire + "b"
        -2 -> step.wire + "bb"
        else -> step.wire
    }

    /**
     * 组成完整显示名，如 `C`、`Am`、`F#m7b5/E`。`kindText` 优先于后缀表；
     * `bassStep` 非空时追加 `/<bass>`（`bassAlter` 默认 0）。
     */
    fun format(
        rootStep: PitchStep,
        rootAlter: Int,
        kind: String,
        kindText: String? = null,
        bassStep: PitchStep? = null,
        bassAlter: Int? = null,
    ): String = buildString {
        append(pitchName(rootStep, rootAlter))
        append(kindText?.takeIf { it.isNotEmpty() } ?: kindSuffix(kind))
        if (bassStep != null) {
            append('/')
            append(pitchName(bassStep, bassAlter ?: 0))
        }
    }.trim()

    /**
     * MusicXML `<kind>` 的显示后缀。`major` 不加后缀（C 就是 C）；`other` 没有
     * 通用符号，返回空串；未知 kind 原样显示，至少不把信息吞掉。
     */
    fun kindSuffix(kind: String): String = when (kind) {
        "major" -> ""
        "minor" -> "m"
        "augmented" -> "aug"
        "diminished" -> "dim"
        "dominant" -> "7"
        "major-seventh" -> "maj7"
        "minor-seventh" -> "m7"
        "diminished-seventh" -> "dim7"
        "augmented-seventh" -> "aug7"
        "half-diminished" -> "m7b5"
        "major-minor" -> "m(maj7)"
        "major-sixth" -> "6"
        "minor-sixth" -> "m6"
        "dominant-ninth" -> "9"
        "major-ninth" -> "maj9"
        "minor-ninth" -> "m9"
        "dominant-11th" -> "11"
        "major-11th" -> "maj11"
        "minor-11th" -> "m11"
        "dominant-13th" -> "13"
        "major-13th" -> "maj13"
        "minor-13th" -> "m13"
        "suspended-second" -> "sus2"
        "suspended-fourth" -> "sus4"
        "power" -> "5"
        "other" -> ""
        else -> kind
    }
}
