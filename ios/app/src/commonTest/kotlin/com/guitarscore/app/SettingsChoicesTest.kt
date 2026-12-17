package com.guitarscore.app

import com.guitarscore.core.layout.AnnotationLevel
import com.guitarscore.contract.Strictness
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * R42：设置里两个多选一的选项页必须一次列全，并给每项一句不重复的白话说明。
 * 选项值与枚举共用同一份顺序，界面只按这份列表画，避免以后再退回暗改的胶囊开关。
 */
class SettingsChoicesTest {
    @Test
    fun annotationOptionsListAllFiveChoicesAndExplainWhatEachShows() {
        assertEquals(
            listOf(
                AnnotationLevel.FULL,
                AnnotationLevel.PERFORMANCE,
                AnnotationLevel.MINIMAL,
                AnnotationLevel.NONE,
                AnnotationLevel.TAB_ONLY,
            ),
            ANNOTATION_LEVEL_OPTIONS.map { it.value },
        )
        assertEquals(
            listOf("全部标注", "演奏默认", "极简", "仅五线谱", "仅六线谱"),
            ANNOTATION_LEVEL_OPTIONS.map { it.label },
        )
        assertTrue(ANNOTATION_LEVEL_OPTIONS.all { it.detail.isNotBlank() })
        assertEquals(5, ANNOTATION_LEVEL_OPTIONS.map { it.detail }.toSet().size)
    }

    @Test
    fun languageOptionsExplainOnlineTranslationAndFallbackBeforeChoosing() {
        assertEquals(
            listOf(
                MetadataTranslationMode.ORIGINAL,
                MetadataTranslationMode.BILINGUAL,
                MetadataTranslationMode.TRANSLATED,
            ),
            METADATA_LANGUAGE_OPTIONS.map { it.value },
        )
        assertEquals(
            listOf("原文", "中英对照", "只中文"),
            METADATA_LANGUAGE_OPTIONS.map { it.label },
        )
        assertTrue(METADATA_LANGUAGE_OPTIONS.all { it.detail.isNotBlank() })
        assertEquals(3, METADATA_LANGUAGE_OPTIONS.map { it.detail }.toSet().size)
        val original = METADATA_LANGUAGE_OPTIONS.first {
            it.value == MetadataTranslationMode.ORIGINAL
        }
        val translated = METADATA_LANGUAGE_OPTIONS.first {
            it.value == MetadataTranslationMode.TRANSLATED
        }
        assertTrue(original.detail.contains("不联网"))
        assertTrue(translated.detail.contains("失败时保留原文"))
        assertFalse(METADATA_LANGUAGE_OPTIONS.any { it.label == it.detail })
    }

    @Test
    fun appearanceOptionsExplainThatThemeAlsoChangesPaperAndScore() {
        assertEquals(AppAppearance.entries, APPEARANCE_OPTIONS.map { it.value })
        assertEquals(listOf("跟随系统", "浅色", "深色"), APPEARANCE_OPTIONS.map { it.label })
        assertTrue(APPEARANCE_OPTIONS.all { it.detail.isNotBlank() })
        assertEquals(3, APPEARANCE_OPTIONS.map { it.detail }.toSet().size)
        val dark = APPEARANCE_OPTIONS.first { it.value == AppAppearance.DARK }
        assertTrue(dark.detail.contains("纯黑"))
        assertTrue(dark.detail.contains("白色"))
        assertTrue(APPEARANCE_OPTIONS.first { it.value == AppAppearance.SYSTEM }.detail.contains("iPad"))
    }

    @Test
    fun defaultSpeedOptionsReuseReaderSpeedChoicesAndSummaryFallsBackToRate() {
        assertEquals(READER_SPEED_STEPS, DEFAULT_SPEED_OPTIONS.map { it.value })
        assertEquals(
            listOf("1.0×　原速", "0.75×　稍慢", "0.5×　半速"),
            DEFAULT_SPEED_OPTIONS.map { it.label },
        )
        assertEquals(
            READER_SPEED_OPTIONS.map { it.detail },
            DEFAULT_SPEED_OPTIONS.map { it.detail },
        )
        assertEquals("1.0×　原速", defaultSpeedChoiceValue(1.0))
        assertEquals("0.8×", defaultSpeedChoiceValue(0.8))
    }

    @Test
    fun defaultLoopOptionsReuseReaderLoopChoicesAndNameEachSummary() {
        assertEquals(
            listOf(ReaderLoopMode.OFF, ReaderLoopMode.WHOLE, ReaderLoopMode.PAGE),
            DEFAULT_LOOP_OPTIONS.map { it.value },
        )
        assertEquals(listOf("关", "整曲", "本页"), DEFAULT_LOOP_OPTIONS.map { it.label })
        assertEquals(
            listOf("不循环，播完就停", "整首播完，从头再播", "只重复当前这一页"),
            DEFAULT_LOOP_OPTIONS.map { it.detail },
        )
        assertEquals(
            listOf("关", "整曲循环", "本页循环"),
            ReaderLoopMode.entries.map(::defaultLoopChoiceValue),
        )
        assertEquals("不循环；这一首播完接着下一首指法谱", readerLoopModeDetail(ReaderLoopMode.OFF, true))
    }

    @Test
    fun practiceStrictnessOptionsListAllThreeLevelsAndExplainTolerance() {
        assertEquals(
            listOf(Strictness.STRICT, Strictness.STANDARD, Strictness.LENIENT),
            PRACTICE_STRICTNESS_OPTIONS.map { it.value },
        )
        assertEquals(
            listOf("严格", "标准", "宽松"),
            PRACTICE_STRICTNESS_OPTIONS.map { it.label },
        )
        assertTrue(PRACTICE_STRICTNESS_OPTIONS.all { it.detail.isNotBlank() })
        assertEquals(3, PRACTICE_STRICTNESS_OPTIONS.map { it.detail }.toSet().size)
        assertTrue(PRACTICE_STRICTNESS_OPTIONS.first { it.value == Strictness.STRICT }.detail.contains("±0.07"))
        assertTrue(PRACTICE_STRICTNESS_OPTIONS.first { it.value == Strictness.STANDARD }.detail.contains("默认"))
        assertTrue(PRACTICE_STRICTNESS_OPTIONS.first { it.value == Strictness.LENIENT }.detail.contains("±0.19"))
        for (value in Strictness.entries) {
            assertEquals(value, practiceStrictnessFromWire(value.wire))
            assertEquals(practiceStrictnessLabel(value), PRACTICE_STRICTNESS_OPTIONS.first { it.value == value }.label)
        }
        assertEquals(Strictness.STANDARD, practiceStrictnessFromWire(null))
        assertEquals(Strictness.STANDARD, practiceStrictnessFromWire("bogus"))
        assertEquals(Strictness.STANDARD, practiceStrictnessFromWire(""))
        assertEquals("标准", practiceStrictnessLabel(Strictness.STANDARD))
    }
}
