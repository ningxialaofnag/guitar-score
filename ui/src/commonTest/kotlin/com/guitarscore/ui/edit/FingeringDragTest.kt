package com.guitarscore.ui.edit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** R104：指法编辑「拖动换按法」的纯边界，不靠真触摸才能验证。 */
class FingeringDragTest {

    private fun option(
        string: Int,
        fret: Int,
        finger: Int?,
        current: Boolean = false,
    ) = FingeringEditOptionView(
        stringNumber = string,
        fret = fret,
        leftFinger = finger,
        fingerLabel = fingerSymbol(finger),
        pitchName = "B3",
        isCurrent = current,
    )

    /** B3 的真实形态：2 弦空弦 + 3 弦 4 品四个手指 + 4 弦 9 品四个手指。 */
    private fun b3Options(): List<FingeringEditOptionView> = listOf(
        option(2, 0, null, current = true),
        option(3, 4, 1),
        option(3, 4, 2),
        option(3, 4, 3),
        option(3, 4, 4),
        option(4, 9, 1),
        option(4, 9, 2),
        option(4, 9, 3),
        option(4, 9, 4),
    )

    @Test
    fun sameStringAndFretWithFourFingersIsOneDragPosition() {
        val model = assertNotNull(fingeringDragModel("note-b3", b3Options()))
        assertEquals(3, model.positions.size, "8 个选项归为 3 处弦品位置，不能让用户逐指拖 8 格")
        assertEquals(
            listOf(Triple(2, 0, 1), Triple(3, 4, 4), Triple(4, 9, 4)),
            model.positions.map { Triple(it.stringNumber, it.fret, it.options.size) },
        )
        assertEquals(0, model.currentPositionIndex)
        assertTrue(model.canDrag)
        assertEquals("空", model.currentChoice?.currentOption?.fingerLabel)
    }

    @Test
    fun positionsSortByThickeningStringAndClampAtBothEnds() {
        val model = assertNotNull(
            fingeringDragModel(
                "n",
                // 故意乱序：向下拖（slots 变大）仍须按弦号 1→6 的方向走。
                listOf(
                    option(5, 14, 1),
                    option(2, 0, null, current = true),
                    option(4, 9, 1),
                    option(3, 4, 1),
                ),
            ),
        )
        assertEquals(listOf(2, 3, 4, 5), model.positions.map { it.stringNumber })
        assertEquals(1, fingeringDragTargetIndex(model, 1))
        assertEquals(3, fingeringDragTargetIndex(model, 99), "拖过最后一处应停在最后一处，不能绕回")
        assertEquals(0, fingeringDragTargetIndex(model, -99), "向上拖过第一处应停在当前（第一处）")
        assertEquals(5, fingeringDragTarget(model, 99)?.stringNumber)
        assertNull(fingeringDragTarget(model, 0), "没换位置就不是修改")
        assertNull(fingeringDragTarget(model, -1), "当前位置没有上一处时不能凭空造一个按法")
    }

    @Test
    fun targetKeepsCurrentFingerWhenPossibleOtherwiseUsesFirstAvailable() {
        val options = listOf(
            option(2, 3, 3, current = true),
            option(3, 4, 1),
            option(3, 4, 3),
            option(4, 9, 2),
        )
        val model = assertNotNull(fingeringDragModel("n", options))
        val next = assertNotNull(fingeringDragTarget(model, 1))
        assertEquals(3, next.stringNumber)
        assertEquals(4, next.fret)
        assertEquals(3, next.leftFinger, "新位置也能用 ③ 时沿用当前手指")
        val nextNext = assertNotNull(fingeringDragTarget(model, 2))
        assertEquals(4, nextNext.stringNumber)
        assertEquals(2, nextNext.leftFinger, "当前 ③ 在该处不可用时退到枚举的第一项")
    }

    @Test
    fun dragModelRequiresAnActualCurrentOptionAndAValidNote() {
        assertNull(fingeringDragModel("n", emptyList()))
        assertNull(fingeringDragModel("n", listOf(option(3, 4, 1))), "没有标当前的选项不能猜从哪里拖")
        val onlyOnePosition = listOf(option(2, 0, null, current = true), option(2, 0, 2))
        val model = assertNotNull(fingeringDragModel("n", onlyOnePosition))
        assertEquals(1, model.positions.size, "同一位置的多个手指不是别的位置")
        assertFalse(model.canDrag, "只有一处位置就没有可拖的按法")
        assertNull(fingeringDragTarget(model, 1))
        // 非法弦品选项不生成可落地的假位置。
        val sanitized = assertNotNull(
            fingeringDragModel(
                "n",
                listOf(option(3, 4, 1, current = true), option(0, 1, 1), option(7, 1, 1)),
            ),
        )
        assertEquals(listOf(3 to 4), sanitized.positions.map { it.stringNumber to it.fret })
        assertFalse(sanitized.canDrag)
    }

    @Test
    fun fingerButtonCandidatesStayWithinTheSelectedPosition() {
        val model = assertNotNull(fingeringDragModel("b3", b3Options()))
        val current = model.positions[1]
        assertEquals(listOf(1, 2, 3, 4), current.options.map { it.leftFinger })
        assertEquals(4, model.positions[2].options.size, "换到 4 弦 9 品后仍可用点按换该处的左手手指")
    }

    @Test
    fun barStatusLeadsWithDragTargetAndNeverPointsToANoteList() {
        val options = b3Options()
        val target = options[1]
        assertEquals(
            "松手用 3 弦 4 品 · ⓵",
            editBarStatus(
                hasSelection = true,
                dragPreview = target,
                message = "已换成这个按法。",
                messageIsError = false,
                canDrag = true,
                positionCount = 3,
            ),
            "拖动预览要压过旧回执，保证看到的是松手会用的那个按法",
        )
        val idle = editBarStatus(false, null, null, false, false, 0)
        assertTrue(idle.contains("点"))
        assertFalse(idle.contains("清单"), "改指法页的提示不能再把人指去右侧找音清单")
        assertTrue(editBarStatus(true, null, null, false, true, 3).contains("上下拖"))
        assertTrue(editBarStatus(true, null, null, false, false, 1).contains("没有别的按法"))
    }

    @Test
    fun dragSlotsRoundToNearestStepAndDirection() {
        assertEquals(0, fingeringDragSlots(0f, 28f))
        assertEquals(0, fingeringDragSlots(13f, 28f))
        assertEquals(1, fingeringDragSlots(14f, 28f))
        assertEquals(2, fingeringDragSlots(60f, 28f))
        assertEquals(-1, fingeringDragSlots(-20f, 28f))
        assertEquals(0, fingeringDragSlots(500f, 0f), "非法步长不能让界面乱跳")
    }
}
