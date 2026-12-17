package com.guitarscore.app

import com.guitarscore.core.layout.AnnotationLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * R44：看谱「显示选项」里的缩放三档与谱面标注五档都要明示，不能只靠当前底色。
 * 这里守住选项顺序、说明与选中语义的数据；界面按这份数据画。
 */
class ReaderDisplayOptionsTest {
    @Test
    fun zoomChoicesKeepTheThreeVisibleModesInOrderWithOwnHints() {
        assertEquals(
            listOf(
                ReaderZoomMode.WHOLE_PAGE,
                ReaderZoomMode.FIT_WIDTH,
                ReaderZoomMode.ACTUAL,
            ),
            READER_ZOOM_CHOICES.map { it.mode },
        )
        assertEquals(listOf("整页", "按宽", "100%"), READER_ZOOM_CHOICES.map { it.label })
        assertTrue(READER_ZOOM_CHOICES.all { it.hint.isNotBlank() })
        assertEquals(3, READER_ZOOM_CHOICES.map { it.hint }.toSet().size)
        assertTrue(READER_ZOOM_CHOICES.none { it.mode == ReaderZoomMode.CUSTOM })
    }

    @Test
    fun zoomSelectionIsAlsoWrittenInTheLabelAndCustomExplainsHowToGoBack() {
        val fitWidth = READER_ZOOM_CHOICES.first { it.mode == ReaderZoomMode.FIT_WIDTH }
        assertEquals("按宽　已选", readerZoomChoiceLabel(fitWidth, active = true))
        assertEquals("按宽", readerZoomChoiceLabel(fitWidth, active = false))
        for (choice in READER_ZOOM_CHOICES) {
            assertEquals(choice.hint, readerZoomModeHint(choice.mode))
        }
        val custom = readerZoomModeHint(ReaderZoomMode.CUSTOM)
        assertTrue(custom.contains("手动"))
        assertTrue(custom.contains("三种模式"))
        assertFalse(READER_ZOOM_CHOICES.any { it.hint == custom })

        val halfPage = readerZoomModeHint(ReaderZoomMode.FIT_WIDTH, halfPageTurns = true)
        assertTrue(halfPage.contains("半页翻页时按整页适配"))
        assertTrue(halfPage.contains("缩放暂不可用"))
        assertTrue(halfPage.contains("「按宽」"))
        assertTrue(readerZoomModeHint(ReaderZoomMode.CUSTOM, halfPageTurns = true).contains("「手动缩放」"))
    }

    @Test
    fun annotationMenuListsAllFiveExplanationsWithExactlyOneSelectedAndCanPick() {
        var picked: AnnotationLevel? = null
        val items = displayAnnotationMenuItems(AnnotationLevel.MINIMAL) { picked = it }

        assertEquals(
            listOf("全部标注", "演奏默认", "极简", "仅五线谱", "仅六线谱"),
            items.map { it.label },
        )
        assertEquals(ANNOTATION_LEVEL_OPTIONS.map { it.detail }, items.map { it.detail })
        assertEquals(listOf(false, false, true, false, false), items.map { it.selected })
        assertTrue(items.all { it.section == null && !it.destructive })

        items.first { it.label == "仅六线谱" }.onClick()
        assertEquals(AnnotationLevel.TAB_ONLY, picked)
    }
}
