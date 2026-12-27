package com.guitarscore.core.layout

import com.guitarscore.contract.Event
import com.guitarscore.contract.Techniques

/**
 * 右手 pima 的「值得标」判定（防信息过密）。
 *
 * 用户明确要求：正常看谱时右手 pima 不应每个音都有，只在关键、难处理的地方偶尔出现
 * （2026-12-16 反馈）。指法求解器仍然为每个音算 pima；本策略只决定排版层是否把它
 * 显示出来，不改变 `FingeringAssignment`、清晰起见也不把判定写进契约。
 *
 * [AnnotationLevel.FULL]（校对/编辑）仍显示全部 pima；[AnnotationLevel.PERFORMANCE]
 * 只显示：
 * - 带轮指/轮扫/泛音等右手技法提示的音（技法本身要求读者知道用哪根手指）；
 * - 非常规的「手指—弦」组合：拇指 `p` 跑到 1–3 弦、无名指 `a` 跑到 4–6 弦、
 *   食指/中指落到 6 弦（这些通常是换弦/跨弦的难处）；
 * - 弦号或手指缺失/不是 p/i/m/a 的异常数据（保守显示，避免把未知当无难度）。
 *
 * 这是**显示密度策略**，不是音乐正确性判定；真正的 pima 仍由右手分配器给出。
 */
object PimaLabelPolicy {

    /** 这个音的右手 pima 是否值得在 PERFORMANCE 下显示。null 手指不显示。 */
    fun needsLabel(event: Event): Boolean =
        needsLabel(event.right_finger, event.string_id, event.techniques)

    /** 给排版内部模型（指法结果已覆盖字段）用的原始字段入口。 */
    fun needsLabel(
        rightFinger: String?,
        stringId: Int?,
        techniques: Techniques?,
    ): Boolean {
        val finger = rightFinger ?: return false
        if (techniques?.tremolo != null || techniques?.rasgueado != null || techniques?.harmonic != null) {
            return true
        }
        val string = stringId ?: return true
        if (string !in 1..6) return true
        if (finger !in setOf("p", "i", "m", "a")) return true
        return when (finger) {
            "p" -> string <= 3
            "a" -> string >= 4
            "i", "m" -> string == 6
            else -> false
        }
    }
}
