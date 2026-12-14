package com.guitarscore.core.model

/**
 * 一把吉他的定弦，从最低音弦（第 6 弦）到最高音弦（第 1 弦）排列。
 *
 * 本版本只覆盖 6 弦标准定弦；变调夹不改变这里的数据，由指法求解在坐标换算时处理。
 * 特殊调弦（DADGAD、Drop D 等）后续通过 rules/ 的版本化配置注入，不在模型层写死。
 */
data class Tuning(val pitches: List<Pitch>) {

    init {
        require(pitches.size == STANDARD_STRING_COUNT) {
            "古典吉他定弦必须恰好 $STANDARD_STRING_COUNT 根弦，实际 ${pitches.size}"
        }
        require(pitches.zipWithNext().all { (low, high) -> low < high }) {
            "定弦必须从低到高排列：${pitches.map { it.fullName }}"
        }
    }

    val stringCount: Int get() = pitches.size

    /** 第 1 弦为最高音弦。越界直接抛异常，不做静默夹取。 */
    fun pitchOfString(stringNumber: Int): Pitch {
        require(stringNumber in 1..stringCount) { "弦号必须在 1..$stringCount，实际 $stringNumber" }
        return pitches[stringCount - stringNumber]
    }

    companion object {
        const val STANDARD_STRING_COUNT = 6

        /** 标准定弦 E2–A2–D3–G3–B3–E4。 */
        val Standard: Tuning = Tuning(
            listOf(
                Pitch.fromName("E", 2),
                Pitch.fromName("A", 2),
                Pitch.fromName("D", 3),
                Pitch.fromName("G", 3),
                Pitch.fromName("B", 3),
                Pitch.fromName("E", 4),
            )
        )
    }
}
