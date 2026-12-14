package com.guitarscore.core.theory

import com.guitarscore.core.model.Pitch
import com.guitarscore.core.model.Tuning

/**
 * 内置定弦目录。
 *
 * `core/model/Tuning.kt` 只写死了 [Tuning.Standard]；特殊调弦按模型层注释的约定
 * 由 rules/ 的版本化配置注入，不在模型层硬编码。本对象是 T-0002 在 `core/theory`
 * 内提供的最小目录，用于生成器测试、知识库 id 解析与后续 rules 注入的兜底。
 *
 * 约定：
 * - id 统一小写 + 下划线，例如 `"standard"`、`"drop_d"`、`"dadgad"`；
 *   [byId] 会做 trim、转小写、把 `-`/空格归一成 `_`，所以 `"Drop D"` 也能命中。
 * - 每个定弦按 6 弦（最低）→ 1 弦（最高）排列，与 [Tuning] 一致。
 * - 特殊调弦**只改音高，不改变弦数**（F-06，恒 6 根）。
 */
object GuitarTunings {

    /** 标准定弦 id。 */
    const val STANDARD_ID: String = "standard"

    /** Drop D 定弦 id。 */
    const val DROP_D_ID: String = "drop_d"

    /** DADGAD 定弦 id。 */
    const val DADGAD_ID: String = "dadgad"

    /**
     * 标准定弦 E2–A2–D3–G3–B3–E4（MIDI 40/45/50/55/59/64）。
     * 直接复用模型层的唯一权威实例。
     */
    val standard: Tuning = Tuning.Standard

    /**
     * Drop D：6 弦降全音，D2–A2–D3–G3–B3–E4（MIDI 38/45/50/55/59/64）。
     * 其余五根弦与标准定弦相同。
     */
    val dropD: Tuning = Tuning(
        listOf(
            Pitch.fromName("D", 2),
            Pitch.fromName("A", 2),
            Pitch.fromName("D", 3),
            Pitch.fromName("G", 3),
            Pitch.fromName("B", 3),
            Pitch.fromName("E", 4),
        )
    )

    /**
     * DADGAD：D2–A2–D3–G3–A3–D4（MIDI 38/45/50/55/57/62）。
     * 2 弦降全音到 A3、1 弦降全音到 D4。
     */
    val dadgad: Tuning = Tuning(
        listOf(
            Pitch.fromName("D", 2),
            Pitch.fromName("A", 2),
            Pitch.fromName("D", 3),
            Pitch.fromName("G", 3),
            Pitch.fromName("A", 3),
            Pitch.fromName("D", 4),
        )
    )

    /** 全部内置定弦，按 id 索引；顺序稳定（standard → drop_d → dadgad）。 */
    val all: Map<String, Tuning> = linkedMapOf(
        STANDARD_ID to standard,
        DROP_D_ID to dropD,
        DADGAD_ID to dadgad,
    )

    /** 按 id 取定弦；未知 id 返回 null（是否回退由调用方决定，知识库回退 standard）。 */
    fun byId(id: String): Tuning? = all[normalizeId(id)]

    /** id 归一化：trim、转小写、`-`/空格转 `_`。 */
    fun normalizeId(id: String): String =
        id.trim().lowercase().replace('-', '_').replace(' ', '_')
}
