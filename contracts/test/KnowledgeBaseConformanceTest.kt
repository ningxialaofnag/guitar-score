@file:Suppress("unused")

package com.guitarscore.contract

/**
 * 契约符合性测试骨架 —— 由消费方写、实现方跑（手册 §3.6）。
 *
 * 现在没有实现，所以每个用例体是 TODO；TODO 的字符串写的是**消费方期望的断言**，
 * 实现方把 TODO 换成真实断言即可。不要为了让测试变绿改这里的期望。
 */
object KnowledgeBaseConformanceTest {

    /** H1：非法版本号必须回退默认值，不许抛到上层。 */
    fun load_invalid_version_falls_back_without_throwing() {
        TODO(
            """
            给定 KnowledgeBase.load("999.999.999")：
            1. 不抛异常（runCatching.isSuccess == true）；
            2. handle.is_fallback == true；
            3. handle.effective_version == 内置默认版本；
            4. handle.fallback_reason 非空；
            5. 回退后 fretPitch(1, 0) 仍 == 64。
            """.trimIndent()
        )
    }

    /** 120 个弦品位置全对（阶段 0a 验收）。 */
    fun fret_pitch_all_120_positions_correct() {
        TODO(
            """
            对 stringId in 1..6、fret in 0..19 全部 120 个组合：
            标准定弦空弦 64/59/55/50/45/40，每升一品 +1；
            fretPitch(s, f) == openMidi[s] + f，逐点断言；
            越界（stringId=0/7、fret=-1/20）抛 IllegalArgumentException。
            """.trimIndent()
        )
    }

    /** 未知定弦回退标准定弦，线数恒为 6。 */
    fun unknown_tuning_falls_back_to_standard_six_strings() {
        TODO(
            """
            tuning("no_such_tuning") 不抛；返回 tuning_id=="standard"；
            strings.size == 6；string_id 严格 1..6；
            特殊调弦（如 drop_d）只改 open_pitch_midi，strings.size 仍 == 6（F-06）。
            """.trimIndent()
        )
    }

    /** 权重表未知版本回退，且七项非负。 */
    fun unknown_weights_fall_back_and_are_non_negative() {
        TODO(
            """
            weights("9.9.9") 不抛；is_fallback == true；
            weights.weights 的 move/stretch/hold/melody/righthand/barre/position 全部 >= 0；
            七项之和在 1.0 ± 1e-9（默认表）。
            """.trimIndent()
        )
    }

    /** 幂等：同版本重复 load 返回等值句柄。 */
    fun load_is_idempotent() {
        TODO("同一 version 连续 load 两次，断言两个 KbHandle 逐字段相等；tuning/weights 结果也相等。")
    }
}
