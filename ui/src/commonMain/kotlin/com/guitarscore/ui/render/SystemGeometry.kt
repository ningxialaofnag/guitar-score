package com.guitarscore.ui.render

import com.guitarscore.contract.SystemLayout

/**
 * 从一个 system 的字形列表里**读回**纵向几何（不做任何横向推断）。
 *
 * 为什么从字形读而不是问排版层要：契约 `SystemLayout` 只给了 `y_top/y_bottom` 与
 * `glyphs`，没有「space 是多少、谱线在哪」。谱线字形本身就是最权威的来源（它们由
 * `GlyphFactory` 按 `LayoutRules` 产出），从它们反推 space 比在渲染层写死
 * `1.50 mm × 5.20` 更安全：换线距（演奏模式 2.88 mm）时渲染层一行不用改。
 *
 * 纯读、不改 `sys`。字形不足时相应几何为 null，由调用方降级而不是猜。
 */
internal class SystemGeometry(
    /** 五线谱线 y（升序，首线到末线）。 */
    val staff_line_ys: List<Double>,
    /** 六线谱弦线 y（升序，1 弦到 6 弦）。 */
    val string_line_ys: List<Double>,
    /** 1 staff space 的逻辑像素；无法推导时为 null。 */
    val space: Double?,
) {

    /** 谱号基线 y；没有足够的谱线时为 null。 */
    fun clefBaselineY(fromBottom: Int): Double? {
        if (staff_line_ys.size < fromBottom) return null
        return staff_line_ys[staff_line_ys.size - fromBottom]
    }

    companion object {
        private const val STAFF_LINE_KIND = "staff_line"
        private const val STRING_LINE_KIND = "string_line"

        fun from(sys: SystemLayout): SystemGeometry {
            val staffYs = ArrayList<Double>()
            val stringYs = ArrayList<Double>()
            for (glyph in sys.glyphs) {
                when (glyph.kind) {
                    STAFF_LINE_KIND -> staffYs.add(glyph.y + glyph.height / 2.0)
                    STRING_LINE_KIND -> stringYs.add(glyph.y + glyph.height / 2.0)
                }
            }
            staffYs.sort()
            stringYs.sort()

            val derived: Double? = when {
                staffYs.size >= 2 -> staffYs[1] - staffYs[0]
                // 六线谱弦距 = 2 space（LayoutRules 的硬约定，见 layout-skeleton.md §5）。
                stringYs.size >= 2 -> (stringYs[1] - stringYs[0]) / TAB_SPACING_IN_SPACES
                else -> null
            }
            return SystemGeometry(staffYs, stringYs, derived?.takeIf { it > 0.0 })
        }

        private const val TAB_SPACING_IN_SPACES = 2.0
    }
}
