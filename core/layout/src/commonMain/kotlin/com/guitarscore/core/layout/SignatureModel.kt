package com.guitarscore.core.layout

import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.Score
import com.guitarscore.contract.TimeSignature

/**
 * 调号/拍号（L-D6j）：把 `Score.key_signatures` / `Score.time_signatures` 翻译成
 * **每个 system 要画的谱表级字形**与**首列前要预留的横向空间**。
 *
 * 坐标约定：
 * - 谱表级字形（`key_signature` / `time_signature`）**不派生自 `event_x`**，和谱号
 *   占位一样是系统前缀：行首的放在谱号右侧、首列左侧；小节中途的放在该小节线右侧。
 * - 调号用 SMuFL 的单个临时记号字形按五线谱线位摆放（高音谱号，E4 下方为 0 步）：
 *   升号顺序 F5,C5,G5,D5,A4,E5,B4 = 8,5,9,6,3,7,4 步；降号顺序
 *   B4,E5,A4,D5,G4,C5,F4 = 4,7,3,6,2,5,1 步。`fifths > 0` 取升号顺序前 n 个，
 *   `fifths < 0` 取降号顺序前 n 个；`fifths == 0` 不画（除非是取消前一个调号，
 *   见下）。
 * - 拍号是上下两个数字字形（`time_signature` 各一个，文本为数字串）。分子居中在
 *   五线谱上半部、分母居中在下半部；12/8 这类两位分子在字形盒内按数字并排。
 * - 调号**每个 system 行首重复**（有调号时）；拍号只在**曲首与变化处**出现，
 *   不在每一行行首重复（现代制谱惯例，见 [systemStartTime]）。
 * - 调号在**小节中途变化**时：新调号（若取消为 0，则用还原号按旧调号线位取消）
 *   画在该小节线之后、首音之前；拍号变化同理。
 *
 * 已声明的限制（本批）：
 * - 调号从多个升降号变为另一个非零调号时只画新调号，不补前后的还原号（只有变成
 *   0 才画还原）；同小节号重复条目按最后一个生效。
 * - 行首前缀占用的横向空间按行首实际签名计算；断行预算按全曲最大行首宽度
 *   （[maxStartGroupWidthSpaces]）保守预留。小节中途变化由间距下限（引擎应用）
 *   保证不压前一小节/小节线。
 * - 由 `Score.mode`（大/小调）不改变字形；调号只由 `fifths` 决定。
 */
internal data class KeySignatureSymbol(
    /** 契约 `AccidentalDisplay.wire` 的取值：sharp / flat / natural。 */
    val wire: String,
    /** 五线谱线位（半 space 步），0 = 最下面一条线 E4。 */
    val staffSteps: Int,
)

/** 一个要画的调号（0 个符号表示不画，不构造本对象）。 */
internal data class KeySignatureDisplay(val symbols: List<KeySignatureSymbol>)

/** 一个要画的拍号。数字串支持 12/8 这类两位分子/分母。 */
internal data class TimeSignatureDisplay(
    val beats: Int,
    val beatType: Int,
) {
    val numerator: String get() = beats.toString()
    val denominator: String get() = beatType.toString()

    /** 拍号字形盒按上下两行里较长的数字串定宽。 */
    val digitColumns: Int get() = maxOf(numerator.length, denominator.length)
}

/**
 * 一个 system 的签名计划：行首的调号/拍号（可为 null）与小节中途变化（按列偏移）。
 * 列偏移相对本 system 的 [SystemSlice.first_column]。
 */
internal data class SystemSignatures(
    val startKey: KeySignatureDisplay?,
    val startTime: TimeSignatureDisplay?,
    /** 列偏移 → 该小节线后的新调号。 */
    val midKey: Map<Int, KeySignatureDisplay> = emptyMap(),
    /** 列偏移 → 该小节线后的新拍号。 */
    val midTime: Map<Int, TimeSignatureDisplay> = emptyMap(),
) {
    val hasMidChanges: Boolean get() = midKey.isNotEmpty() || midTime.isNotEmpty()

    companion object {
        val NONE = SystemSignatures(startKey = null, startTime = null)
    }
}

/**
 * 从 [Score] 的签名列表计算「某小节生效的调号/拍号」「某小节是否显示变化」
 * 「行首要占多宽」。
 *
 * 所有查询都是按小节号的纯函数；`measure_index` 不要求连续（缺失的小节号按
 * 「上一个生效值」沿用）。列表不要求有序，内部按 `measure_index` 稳定排序。
 */
internal class SignatureContext(
    score: Score,
    private val rules: LayoutRules,
) {
    private val keyEntries: List<KeySignature> =
        score.key_signatures.sortedBy { it.measure_index }
    private val timeEntries: List<TimeSignature> =
        score.time_signatures.sortedBy { it.measure_index }
    private val firstMeasureIndex: Int = score.measures.minOfOrNull { it.measure_index } ?: 0

    /** 小节号集合（测试/引擎取「所有可能成为行首的小节」）。 */
    val measureIndexes: List<Int> = score.measures.map { it.measure_index }

    /** 小节 m 生效的调号五度圈位置（无条目 = 0，C/Am）。 */
    fun activeKeyFifths(measureIndex: Int): Int {
        var fifths = 0
        for (entry in keyEntries) {
            if (entry.measure_index > measureIndex) break
            fifths = entry.fifths
        }
        return fifths
    }

    /** 小节 m 生效的拍号；没有条目时返回 null。 */
    fun activeTime(measureIndex: Int): TimeSignature? {
        var value: TimeSignature? = null
        for (entry in timeEntries) {
            if (entry.measure_index > measureIndex) break
            value = entry
        }
        return value
    }

    /** 升号/降号的五线谱线位（半 space 步，高音谱号）。 */
    private fun keyDisplay(fifths: Int): KeySignatureDisplay? {
        val count = kotlin.math.abs(fifths)
        if (count == 0 || count > SHARP_STEPS.size) return null
        val steps = if (fifths > 0) SHARP_STEPS else FLAT_STEPS
        val wire = if (fifths > 0) "sharp" else "flat"
        return KeySignatureDisplay((0 until count).map { KeySignatureSymbol(wire, steps[it]) })
    }

    /** 取消调号：按旧调号的线位画还原号（旧调号 n 个就画 n 个）。 */
    private fun naturalDisplay(previousFifths: Int): KeySignatureDisplay? {
        val count = kotlin.math.abs(previousFifths)
        if (count == 0 || count > SHARP_STEPS.size) return null
        val steps = if (previousFifths > 0) SHARP_STEPS else FLAT_STEPS
        return KeySignatureDisplay((0 until count).map { KeySignatureSymbol("natural", steps[it]) })
    }

    /**
     * 小节 m 处的调号变化（仅当该小节有调号条目、且与前一有效调号不同）。
     * `fifths == 0` 且旧调号非零时画还原号取消；其它变化只画新调号。
     */
    fun keyChangeAt(measureIndex: Int): KeySignatureDisplay? {
        val entry = keyEntries.lastOrNull { it.measure_index == measureIndex } ?: return null
        val previous = if (measureIndex <= firstMeasureIndex) 0 else activeKeyFifths(measureIndex - 1)
        if (entry.fifths == previous) return null
        return if (entry.fifths == 0) naturalDisplay(previous) else keyDisplay(entry.fifths)
    }

    /**
     * system 行首的调号：有调号时重复本行生效调号；生效调号为 0 但该小节恰好是
     * 取消变化时画还原号；其余不画。
     */
    fun systemStartKey(measureIndex: Int): KeySignatureDisplay? {
        val active = activeKeyFifths(measureIndex)
        if (active != 0) return keyDisplay(active)
        return keyChangeAt(measureIndex)
    }

    /**
     * 小节 m 的拍号变化（该小节有拍号条目且与前一有效拍号不同；没有前一个时视为变化）。
     */
    fun timeChangeAt(measureIndex: Int): TimeSignatureDisplay? {
        val entry = timeEntries.lastOrNull { it.measure_index == measureIndex } ?: return null
        val previous = previousTimeBefore(measureIndex)
        if (previous != null && previous.beats == entry.beats && previous.beat_type == entry.beat_type) {
            return null
        }
        return TimeSignatureDisplay(entry.beats, entry.beat_type)
    }

    /**
     * system 行首的拍号：曲首显示本首拍号；之后只在「本行首小节恰好是拍号变化处」显示。
     * 行首不是变化处不重复拍号（与调号每行重复不同）。
     */
    fun systemStartTime(measureIndex: Int): TimeSignatureDisplay? {
        if (measureIndex == firstMeasureIndex) {
            val active = activeTime(measureIndex) ?: return null
            return TimeSignatureDisplay(active.beats, active.beat_type)
        }
        return timeChangeAt(measureIndex)
    }

    private fun previousTimeBefore(measureIndex: Int): TimeSignature? {
        var value: TimeSignature? = null
        for (entry in timeEntries) {
            if (entry.measure_index >= measureIndex) break
            value = entry
        }
        return value
    }

    /** 调号+拍号作为一组时的总宽（space）；两个都存在时中间留规则间隙。 */
    fun groupWidthSpaces(key: KeySignatureDisplay?, time: TimeSignatureDisplay?): Double =
        signatureGroupWidthSpaces(rules, key, time)

    /** 某小节作为 system 行首时签名组的总宽（space，0 表示行首不画签名）。 */
    fun startGroupWidthSpaces(measureIndex: Int): Double =
        groupWidthSpaces(systemStartKey(measureIndex), systemStartTime(measureIndex))

    /** 某小节作为行首时，签名组在「谱号右侧、首列左侧」需要的总宽（space）。 */
    fun startReserveSpaces(measureIndex: Int): Double {
        val width = startGroupWidthSpaces(measureIndex)
        return if (width > 0.0) rules.signature_gap_after_clef_spaces + width else 0.0
    }

    /** 所有小节中行首签名需要的最大预留（space），用于断行预算的保守上界。 */
    fun maxStartReserveSpaces(): Double =
        measureIndexes.maxOfOrNull { startReserveSpaces(it) } ?: 0.0

    private companion object {
        /** 高音谱号调号升号线位：F5,C5,G5,D5,A4,E5,B4（半 space 步）。 */
        val SHARP_STEPS = intArrayOf(8, 5, 9, 6, 3, 7, 4)

        /** 高音谱号调号降号线位：B4,E5,A4,D5,G4,C5,F4（半 space 步）。 */
        val FLAT_STEPS = intArrayOf(4, 7, 3, 6, 2, 5, 1)
    }
}

/** 调号字形组宽（space，0 表示不画）。与 [SignatureContext] 共用同一公式。 */
internal fun keySignatureWidthSpaces(rules: LayoutRules, display: KeySignatureDisplay?): Double {
    val count = display?.symbols?.size ?: 0
    if (count == 0) return 0.0
    return count * rules.key_signature_symbol_width_spaces +
        (count - 1) * rules.key_signature_symbol_gap_spaces
}

/** 拍号字形组宽（space，按上下两行较长的数字串）。 */
internal fun timeSignatureWidthSpaces(rules: LayoutRules, display: TimeSignatureDisplay?): Double {
    if (display == null) return 0.0
    return display.digitColumns * rules.time_signature_digit_width_spaces
}

/** 调号+拍号一组的总宽（space）；两个都存在时中间留规则间隙。 */
internal fun signatureGroupWidthSpaces(
    rules: LayoutRules,
    key: KeySignatureDisplay?,
    time: TimeSignatureDisplay?,
): Double {
    val keyWidth = keySignatureWidthSpaces(rules, key)
    val timeWidth = timeSignatureWidthSpaces(rules, time)
    val between = if (key != null && time != null) {
        rules.signature_gap_between_key_and_time_spaces
    } else {
        0.0
    }
    return keyWidth + between + timeWidth
}
