package com.guitarscore.core.layout

/**
 * 品位数字的例外判定（《双谱表排版技术路线》§6.4 / F-D3）。
 *
 * 路线的前提是古典吉他手型「一品一指」：把位 = 食指所在品，手指 `f` 的自然落点是
 * `position + (f − 1)`。因此只要知道（把位号、左手圈号、弦线），这一处品位就能推出来，
 * 默认不标数字；**推不出来**的位置才必须标：
 *
 * - **伸展手型**：食指第 5 品、无名指第 8 品 → `5 + 3 − 1 = 7 ≠ 8`；
 * - **横按加特殊指位**：食指横按第 3 品、小指伸到第 7 品 → `3 + 4 − 1 = 6 ≠ 7`；
 * - **保留音/非同步指位**：保留音的手指落点与当前把位不按一品一指对应。
 *
 * 这三种情况都被同一条式子覆盖：`fret != position + left_finger − 1`。
 * 横按本身（食指按在把位品）是 `fret == position + 1 − 1`，不标；横按上的伸展音由
 * 上式判为 true。空弦（品位 0）永远不标（路线 L-D7「空弦不显示」）。
 *
 * 约束：
 * - 契约 `FingeringAssignment` 没有 `needsFretLabel` 字段，也不打算为此扩契约（F-D3、
 *   C-3、ADR-044）：本判定由排版层从 `(fret, position, left_finger)` 推导；
 * - 没有指法结果、或 `position` 缺失时无法推断，**保守取 true**（照旧显示所有非空弦
 *   品位数字），不把「不知道」当成「可省略」；
 * - 契约 `position=0`（开放把位）与 `position=1` **同属第一把位**（ADR-031）：公式里
 *   使用物理把位 `max(1, position)`。原始 `position=0` 的手型在求解器里表示「食指不
 *   参与、其余手指按 1、2、3 品」（如 ⓶ 按 1 品），若按原值 0 套公式会把它当成自然
 *   落点而省掉品位数字，显示出来的把位号却是 `I`——两者矛盾，读者会推出高 1 品的错音。
 *   统一到物理把位后，这类音在 `PERFORMANCE` 下会补标品位数字（ADR-045）；
 * - 该函数是纯函数，不含几何/避让，只回答「这个音要不要标数字」。
 */
object FretLabelPolicy {

    /**
     * 这个音是否需要单独标品位数字。
     *
     * @param fret 品位 0..19；0 = 空弦，恒 false；null 表示没有品位（休止符/null）→ false。
     * @param position 契约把位（食指所在品；0 = 开放把位，与 1 同属第一把位，按
     *   [physicalPosition] 归一）。null 表示指法未就绪 → 保守 true。
     * @param leftFinger 左手手指 1..4；空弦为 null。空弦已在 fret 分支排除；这里 null
     *   但 fret > 0 说明指法不完整 → 保守 true。
     */
    fun needsFretLabel(fret: Int?, position: Int?, leftFinger: Int?): Boolean {
        if (fret == null || fret <= 0) return false
        if (position == null || leftFinger == null) return true
        return fret != physicalPosition(position) + leftFinger - 1
    }
}
