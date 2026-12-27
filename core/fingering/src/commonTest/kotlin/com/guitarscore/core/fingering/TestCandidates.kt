package com.guitarscore.core.fingering

import kotlin.test.assertNotNull

/** 测试用的反查助手：位置必须存在（超出音域/越界时直接失败，而不是悄悄返回 null）。 */
internal fun FretCandidateEnumerator.requireCandidate(stringNumber: Int, fret: Int): FretCandidate =
    assertNotNull(
        candidateAt(stringNumber, fret),
        "期望 $stringNumber 弦 $fret 品是可枚举候选，实际不在音域内",
    )

/** 按 (弦号, 品位) 对候选列表做断言用的投影。 */
internal fun List<FretCandidate>.positions(): List<Pair<Int, Int>> =
    map { it.stringNumber to it.fret }
