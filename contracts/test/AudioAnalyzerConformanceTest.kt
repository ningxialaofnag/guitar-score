@file:Suppress("unused")

package com.guitarscore.contract

object AudioAnalyzerConformanceTest {

    /** 静音段不得产生起音。 */
    fun silence_produces_no_onsets() {
        TODO(
            """
            1. 生成 1 s 全零 PCM（48 kHz，单声道）；
            2. onset(chunk, ctx) 返回空列表；
            3. 不得用“低置信度起音”充数。
            """.trimIndent()
        )
    }

    /** 已知起音时刻误差在容差内。 */
    fun known_onset_is_detected_within_tolerance() {
        TODO(
            """
            1. 合成 0.5 s 处起始的 440 Hz 衰减正弦；
            2. onset 返回至少 1 条，time_seconds 在 0.5 s ± 容差（<=60 ms 预算内）；
            3. 每条带 confidence/strength/frame_index，confidence in 0..1。
            """.trimIndent()
        )
    }

    /** A4 音高与置信度。 */
    fun pitch_of_a4_is_midi_69_with_confidence() {
        TODO(
            """
            1. 440 Hz 纯音窗口：detected=true，midi_pitch=69，cents_offset 在 ±5 音分；
            2. confidence 显式存在且 in 0..1；
            3. 静音窗口：detected=false，midi_pitch/frequency_hz/cents_offset 均为 null，confidence<0.6。
            """.trimIndent()
        )
    }

    /** 噪声低置信，不得被当成确定。 */
    fun noise_yields_low_confidence_or_no_pitch() {
        TODO("白噪声窗口：detected=false 或 confidence<0.6；不得返回高置信的任意音高。")
    }

    /** 幂等与预算。 */
    fun analysis_is_deterministic_and_within_budget() {
        TODO(
            """
            1. 同一 PCM 重复 onset/pitch：逐字段相等；
            2. 单块 onset 耗时 <= 60 ms；单窗口 pitch <= 120 ms（目标机打表）。
            """.trimIndent()
        )
    }
}
