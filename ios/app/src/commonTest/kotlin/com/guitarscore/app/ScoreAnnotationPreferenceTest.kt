package com.guitarscore.app

import com.guitarscore.contract.Strictness
import com.guitarscore.core.layout.AnnotationLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * 路线 §7.2 / ADR-044 的平台接入（T-0301 的 App 侧）：
 * - 产品默认层级是 PERFORMANCE，编辑指法的校对场景强制 FULL；
 * - 换层级通过 ScoreEditHost.setAnnotationLevel 重排文档（字形集合变了，横向列坐标不变；
 *   NONE 纯五线谱按 L-D4 重新竖向分页）；
 * - 偏好存储对未知值退回默认，不崩。
 */
class ScoreAnnotationPreferenceTest {

    private fun firstEntry() = BundledLibrary.entries.first()

    private fun loadBytes(): ByteArray =
        readBundledAsset(BundledLibrary.assetPath(firstEntry()))!!

    private fun glyphKinds(document: ScoreDocument): List<String> =
        document.layout.pages
            .flatMap { it.systems }
            .flatMap { it.glyphs }
            .map { it.kind }

    @Test
    fun wire_parsing_round_trips_and_falls_back_to_product_default() {
        for (level in AnnotationLevel.entries) {
            assertEquals(level, annotationLevelFromWire(level.wire))
        }
        assertEquals(AnnotationLevel.PERFORMANCE, annotationLevelFromWire(null))
        assertEquals(AnnotationLevel.PERFORMANCE, annotationLevelFromWire("bogus"))
        assertEquals(AnnotationLevel.PERFORMANCE, annotationLevelFromWire(""))
        assertEquals(AnnotationLevel.PERFORMANCE, DEFAULT_ANNOTATION_LEVEL)
    }

    @Test
    fun in_memory_settings_starts_at_default_and_remembers_saved_level() {
        val settings = InMemoryScoreAnnotationSettings()
        assertEquals(AnnotationLevel.PERFORMANCE, settings.load())
        settings.save(AnnotationLevel.MINIMAL)
        assertEquals(AnnotationLevel.MINIMAL, settings.load())
        assertFalse(settings.loadTabRhythm(), "TAB 节奏默认关（产品化 R1）")
        settings.saveTabRhythm(false)
        assertFalse(settings.loadTabRhythm())
        assertFalse(settings.loadKeepAwake(), "屏幕常亮默认关")
        settings.saveKeepAwake(true)
        assertTrue(settings.loadKeepAwake())
    }

    @Test
    fun playback_defaults_start_at_original_speed_and_are_remembered() {
        val settings = InMemoryScoreAnnotationSettings()
        assertEquals(1.0, settings.loadDefaultSpeed(), "默认速度 1.0×")
        assertFalse(settings.loadLoopPlayback(), "循环默认关")
        settings.saveDefaultSpeed(0.75)
        settings.saveLoopPlayback(true)
        assertEquals(0.75, settings.loadDefaultSpeed())
        assertTrue(settings.loadLoopPlayback())
        val preset = InMemoryScoreAnnotationSettings(initialDefaultSpeed = 0.5, initialLoopPlayback = true)
        assertEquals(0.5, preset.loadDefaultSpeed())
        assertTrue(preset.loadLoopPlayback())
    }

    @Test
    fun default_loop_mode_remembers_three_choices_and_keeps_legacy_boolean_in_sync() {
        for (mode in ReaderLoopMode.entries) {
            assertEquals(mode, readerLoopModeFromWire(mode.wire))
        }
        assertEquals(ReaderLoopMode.OFF, readerLoopModeFromWire(null))
        assertEquals(ReaderLoopMode.OFF, readerLoopModeFromWire("bogus"))

        val settings = InMemoryScoreAnnotationSettings()
        assertEquals(ReaderLoopMode.OFF, settings.loadDefaultLoopMode(), "默认循环关")
        settings.saveDefaultLoopMode(ReaderLoopMode.PAGE)
        assertEquals(ReaderLoopMode.PAGE, settings.loadDefaultLoopMode())
        assertTrue(settings.loadLoopPlayback(), "非关的默认循环对旧 Boolean 也是开")
        settings.saveDefaultLoopMode(ReaderLoopMode.WHOLE)
        assertEquals(ReaderLoopMode.WHOLE, settings.loadDefaultLoopMode())
        settings.saveLoopPlayback(false)
        assertEquals(ReaderLoopMode.OFF, settings.loadDefaultLoopMode())
        assertFalse(settings.loadLoopPlayback())

        val legacyOn = InMemoryScoreAnnotationSettings(initialLoopPlayback = true)
        assertEquals(ReaderLoopMode.WHOLE, legacyOn.loadDefaultLoopMode(), "旧的循环开迁移为整曲")
        legacyOn.saveDefaultLoopMode(ReaderLoopMode.PAGE)
        assertEquals(ReaderLoopMode.PAGE, legacyOn.loadDefaultLoopMode())
    }

    @Test
    fun metronome_spec_preference_is_empty_by_default_and_remembered() {
        val settings = InMemoryScoreAnnotationSettings()
        assertNull(settings.loadMetronomeSpec())
        settings.saveMetronomeSpec("GS-METRO-v1;bpm=96;beats=9;subdivision=3;accent=0")
        assertEquals(
            "GS-METRO-v1;bpm=96;beats=9;subdivision=3;accent=0",
            settings.loadMetronomeSpec(),
        )
        assertEquals(
            "saved",
            InMemoryScoreAnnotationSettings(initialMetronomeSpec = "saved").loadMetronomeSpec(),
        )
    }

    @Test
    fun tuner_preferences_are_empty_by_default_and_remembered() {
        val settings = InMemoryScoreAnnotationSettings()
        assertNull(settings.loadTunerPreferences())
        settings.saveTunerPreferences("GS-TUNER-v1;a4=442;lock=4")
        assertEquals("GS-TUNER-v1;a4=442;lock=4", settings.loadTunerPreferences())
        assertEquals(
            "saved",
            InMemoryScoreAnnotationSettings(initialTunerPreferences = "saved").loadTunerPreferences(),
        )
    }

    @Test
    fun practice_strictness_defaults_to_standard_and_remembers_all_three_wire_values() {
        val settings = InMemoryScoreAnnotationSettings()
        assertEquals(Strictness.STANDARD.wire, settings.loadPracticeStrictness())
        assertEquals(Strictness.STANDARD, practiceStrictnessFromWire(settings.loadPracticeStrictness()))
        for (strictness in Strictness.entries) {
            settings.savePracticeStrictness(strictness.wire)
            assertEquals(strictness.wire, settings.loadPracticeStrictness())
        }
        val preset = InMemoryScoreAnnotationSettings(initialPracticeStrictness = Strictness.LENIENT.wire)
        assertEquals(Strictness.LENIENT, practiceStrictnessFromWire(preset.loadPracticeStrictness()))
        assertEquals(
            Strictness.STANDARD,
            practiceStrictnessFromWire("not-a-strictness"),
            "存储被改坏时回到标准档",
        )
    }

    @Test
    fun product_default_and_tab_only_document_differ_in_staff_glyphs() {
        val entry = firstEntry()
        val bytes = loadBytes()
        val tabOnly = ScoreDocumentBuilder.build(entry, bytes, AnnotationLevel.TAB_ONLY)
        val kinds = glyphKinds(tabOnly)
        for (kind in listOf("staff_line", "clef", "notehead", "stem", "beam", "rest")) {
            assertFalse(kinds.any { it == kind }, "TAB_ONLY 必须隐藏五线谱字形 $kind")
        }
        assertTrue(kinds.any { it == "string_line" }, "TAB_ONLY 保留六线谱弦线")
        assertTrue(kinds.any { it == "fret_number" }, "TAB_ONLY 保留品位数字")
        assertTrue(kinds.any { it == "tab_stem" }, "TAB_ONLY 保留 TAB 自身节奏")
        assertTrue(kinds.any { it == "string_name" }, "TAB_ONLY 保留 TAB 标头")
    }

    @Test
    fun product_default_keeps_full_tab_and_hides_hand_markers() {
        val entry = firstEntry()
        val bytes = loadBytes()
        val performance = ScoreDocumentBuilder.build(entry, bytes)
        val full = ScoreDocumentBuilder.build(entry, bytes, AnnotationLevel.FULL)

        val perfFrets = glyphKinds(performance).count { it == "fret_number" }
        val fullFrets = glyphKinds(full).count { it == "fret_number" }
        assertTrue(fullFrets > 0, "全标必须含品位数字")
        assertEquals(fullFrets, perfFrets, "演奏默认仍显示全部六线谱品位数字")
        assertFalse(
            glyphKinds(performance).any { it == "left_finger" },
            "演奏默认不显示左手圈号",
        )
        assertTrue(
            glyphKinds(full).any { it == "left_finger" },
            "全标模式仍保留左手圈号供校对",
        )
        assertTrue(
            glyphKinds(performance).count { it == "right_finger" } <
                glyphKinds(full).count { it == "right_finger" },
            "演奏默认只显示难处的 pima",
        )
        // 默认构造等于显式 PERFORMANCE。
        val explicit = ScoreDocumentBuilder.build(entry, bytes, AnnotationLevel.PERFORMANCE)
        assertEquals(glyphKinds(explicit), glyphKinds(performance))
    }

    @Test
    fun full_performance_and_minimal_keep_pagination_and_none_reflows_vertically() {
        val entry = firstEntry()
        val bytes = loadBytes()
        val full = ScoreDocumentBuilder.build(entry, bytes, AnnotationLevel.FULL)
        val fullSystems = full.layout.pages.flatMap { it.systems }

        // 仍画六线谱的三档：分页、行高、列坐标全不变。
        for (level in listOf(
            AnnotationLevel.PERFORMANCE,
            AnnotationLevel.MINIMAL,
        )) {
            val document = ScoreDocumentBuilder.build(entry, bytes, level)
            val systems = document.layout.pages.flatMap { it.systems }
            assertEquals(full.pageCount, document.pageCount, "$level 分页必须不变")
            assertEquals(fullSystems.size, systems.size, "$level 谱行数必须不变")
            for ((a, b) in fullSystems.zip(systems)) {
                assertEquals(a.measure_span, b.measure_span, "$level 小节范围必须不变")
                assertEquals(a.event_x, b.event_x, "$level 列坐标必须不变")
                assertEquals(a.y_top, b.y_top, "$level 行高必须不变")
                assertEquals(a.y_bottom, b.y_bottom, "$level 行高必须不变")
            }
        }

        // NONE 纯五线谱：横向断行/列坐标不变，但去掉六线谱竖向空间后重新分页（L-D4）。
        val none = ScoreDocumentBuilder.build(entry, bytes, AnnotationLevel.NONE)
        val noneSystems = none.layout.pages.flatMap { it.systems }
        assertEquals(fullSystems.size, noneSystems.size, "纯五线谱不改横向断行")
        for ((a, b) in fullSystems.zip(noneSystems)) {
            assertEquals(a.measure_span, b.measure_span, "NONE 小节范围必须不变")
            assertEquals(a.event_x, b.event_x, "NONE 列坐标必须不变")
            assertTrue(
                b.y_bottom - b.y_top < a.y_bottom - a.y_top,
                "NONE 行高必须只剩五线谱：${b.y_bottom - b.y_top} vs ${a.y_bottom - a.y_top}",
            )
        }
        assertTrue(none.pageCount <= full.pageCount, "纯五线谱只能减少页数")
    }

    @Test
    fun none_hides_tab_lines_and_all_annotations_but_keeps_notation() {
        val entry = firstEntry()
        val bytes = loadBytes()
        val none = ScoreDocumentBuilder.build(entry, bytes, AnnotationLevel.NONE)
        val kinds = glyphKinds(none)
        assertFalse(kinds.any { it == "string_line" }, "NONE 必须隐藏六线谱弦线")
        assertFalse(kinds.any { it == "fret_number" }, "NONE 不印品位数字")
        assertFalse(kinds.any { it == "left_finger" }, "NONE 不印左手圈号")
        assertFalse(kinds.any { it == "right_finger" }, "NONE 不印右手 pima")
        assertTrue(kinds.any { it == "notehead" }, "五线谱音符仍在")
        assertTrue(kinds.any { it == "barline" }, "小节线仍在")
    }

    @Test
    fun host_switch_rebuilds_and_is_idempotent_without_touching_playback_or_coordinates() {
        val entry = firstEntry()
        val bytes = loadBytes()
        val host = ScoreDocumentBuilder.buildEditHost(entry, bytes)
        assertEquals(AnnotationLevel.PERFORMANCE, host.annotation, "产品默认应为 PERFORMANCE")
        val before = host.document

        val after = host.setAnnotationLevel(AnnotationLevel.NONE)
        assertNotSame(before.layout, after.layout, "换层级必须重建排版")
        assertSame(host.document, after, "宿主文档必须同步换成新排版")
        assertEquals(AnnotationLevel.NONE, host.annotation)
        assertFalse(glyphKinds(after).any { it == "string_line" })
        assertSame(before.playback, after.playback, "换层级不应重建播放表")
        assertEquals(before.measureCount, after.measureCount)
        assertEquals(before.timelineEventCount, after.timelineEventCount)
        val beforeXs = before.layout.pages.flatMap { it.systems }.map { it.event_x }
        val afterXs = after.layout.pages.flatMap { it.systems }.map { it.event_x }
        assertEquals(beforeXs, afterXs, "换层级不得改列坐标")

        val again = host.setAnnotationLevel(AnnotationLevel.NONE)
        assertSame(after, again, "同层级必须是幂等 no-op")
        assertSame(after.layout, again.layout)
    }

    @Test
    fun level_survives_after_fingering_edit_and_re_solve() {
        val entry = firstEntry()
        val bytes = loadBytes()
        val host = ScoreDocumentBuilder.buildEditHost(entry, bytes, AnnotationLevel.NONE)
        val row = host.rows().firstOrNull { row ->
            host.optionsFor(row.noteId).any { option ->
                option.isCurrent.not() &&
                    (option.stringNumber != row.stringNumber || option.fret != row.fret)
            }
        }
        assertTrue(row != null, "内置曲目应至少有一个换弦换品替代按法")
        val option = host.optionsFor(row!!.noteId).first { it.isCurrent.not() }
        assertEquals(
            true,
            host.applyFingering(row.noteId, option.stringNumber, option.fret, option.leftFinger)
                is FingeringEditResult.Applied,
        )
        assertEquals(AnnotationLevel.NONE, host.annotation)
        assertFalse(
            glyphKinds(host.document).any {
                it == "string_line" || it == "fret_number" || it == "left_finger" || it == "right_finger"
            },
            "改指法重建后仍应沿用 NONE",
        )

        host.reSolveAll()
        assertEquals(AnnotationLevel.NONE, host.annotation)
        assertFalse(glyphKinds(host.document).any { it == "string_line" })
    }

    @Test
    fun launch_flag_parses_all_levels_and_rejects_unknown_values() {
        for (level in AnnotationLevel.entries) {
            assertEquals(level, LaunchArguments.parseAnnotationLevel(listOf("--annotation-level", level.wire)))
        }
        assertEquals(AnnotationLevel.MINIMAL, LaunchArguments.parseAnnotationLevel(listOf("--annotation-level", "MINIMAL")))
        assertEquals(null, LaunchArguments.parseAnnotationLevel(emptyList()))
        assertEquals(null, LaunchArguments.parseAnnotationLevel(listOf("--annotation-level")))
        assertEquals(null, LaunchArguments.parseAnnotationLevel(listOf("--annotation-level", "bogus")))
        // 不干扰既有参数。
        assertEquals(
            "sor-op60-no1-c-major",
            LaunchArguments.parseOpenScoreId(listOf("--annotation-level", "none", "--open", "sor-op60-no1-c-major")),
        )
    }
}
