package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * R48：首启上手速览的内容与「已看过」偏好。
 * 手势必须把读者的五个主要动作说完；三处最常找的入口各有一条；
 * 已看过标志默认 false，保存后读回 true（产品只在第一次启动时自动弹）。
 */
class WelcomeGuideTest {

    @Test
    fun gestures_name_the_five_reader_actions() {
        assertEquals(5, WELCOME_GUIDE_GESTURES.size)
        val titles = WELCOME_GUIDE_GESTURES.map { it.title }
        assertEquals(
            listOf("轻点中间", "点按左右两侧", "左右轻扫", "双击中间", "长按谱面"),
            titles,
        )
        val joined = WELCOME_GUIDE_GESTURES.joinToString("\n") { it.title + "：" + it.detail }
        assertTrue(joined.contains("顶栏"))
        assertTrue(joined.contains("上一页"))
        assertTrue(joined.contains("下一页"))
        assertTrue(joined.contains("缩放"))
        assertTrue(joined.contains("批注"))
    }

    @Test
    fun places_point_at_tools_add_and_page_turner() {
        val titles = WELCOME_GUIDE_PLACES.map { it.title }
        assertEquals(listOf("顶栏最右的「•••」（工具）", "翻页踏板或外接键盘", "曲库的「＋ 添加」"), titles)
        assertTrue(titles.first().contains("•••"), "指南必须指向用户看得见的省略号图标")
        val joined = WELCOME_GUIDE_PLACES.joinToString("\n") { it.detail }
        assertTrue(joined.contains("节拍器"))
        assertTrue(joined.contains("调音器"))
        assertTrue(joined.contains("实时校准"))
        assertTrue(joined.contains("PageDown"))
        assertTrue(joined.contains("导入原谱"))
    }

    @Test
    fun guide_rows_all_have_a_detail_sentence() {
        for (row in WELCOME_GUIDE_GESTURES + WELCOME_GUIDE_PLACES) {
            assertTrue(row.title.isNotBlank())
            assertTrue(row.detail.length >= 5, "「${row.title}」的说明太短")
        }
    }

    @Test
    fun welcome_seen_preference_defaults_false_and_remembers() {
        val settings = InMemoryScoreAnnotationSettings()
        assertFalse(settings.loadWelcomeSeen(), "新装应还没有看过上手速览")
        settings.saveWelcomeSeen(true)
        assertTrue(settings.loadWelcomeSeen(), "点过开始使用后应记住")
    }

    @Test
    fun skip_guide_argument_is_only_explicit() {
        assertTrue(LaunchArguments.parseSkipGuide(listOf("--skip-guide")))
        assertFalse(LaunchArguments.parseSkipGuide(listOf("--open", "tarrega-lagrima-e")))
        assertFalse(LaunchArguments.parseSkipGuide(emptyList()))
    }
}
