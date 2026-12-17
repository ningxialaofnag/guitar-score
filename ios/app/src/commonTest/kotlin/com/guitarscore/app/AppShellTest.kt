package com.guitarscore.app

import com.guitarscore.app.omr.RecognitionSource
import com.guitarscore.contract.ParseException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BundledLibraryTest {

    @Test
    fun entries_have_unique_ids_and_bundled_assets() {
        val ids = BundledLibrary.entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "曲库 id 不能重复")
        assertTrue(BundledLibrary.entries.isNotEmpty())
        for (entry in BundledLibrary.entries) {
            assertTrue(entry.title.isNotBlank(), "${entry.id} 缺标题")
            assertTrue(entry.composer.isNotBlank(), "${entry.id} 缺作曲家")
            val path = BundledLibrary.assetPath(entry)
            val bytes = readBundledAsset(path)
            assertNotNull(bytes, "随包资源缺失：$path")
            assertTrue(bytes.isNotEmpty(), "资源为空：$path")
        }
    }

    @Test
    fun unknown_id_and_missing_asset_are_null_not_crash() {
        assertNull(BundledLibrary.find("no-such-score"))
        assertNull(readBundledAsset("Scores/no-such-score.musicxml"))
    }
}

class ScoreDocumentBuilderTest {

    @Test
    fun every_bundled_score_builds_a_nonempty_layout() {
        for (entry in BundledLibrary.entries) {
            val bytes = readBundledAsset(BundledLibrary.assetPath(entry))!!
            val document = ScoreDocumentBuilder.build(entry, bytes)
            assertTrue(document.pageCount >= 1, "${entry.id} 没有排出页")
            assertTrue(document.systemCount >= 1, "${entry.id} 没有排出谱行")
            assertTrue(document.timelineEventCount > 0, "${entry.id} 时间轴是空的")
            assertTrue(document.noteCount > 0, "${entry.id} 谱面没有音符")
            assertEquals(16, document.measureCount, "${entry.id} 黄金集应为 16 小节")
            assertTrue(document.candidateCount in 1..3, "${entry.id} 候选数越界：${document.candidateCount}")
            assertTrue(document.layout.pages.isNotEmpty(), "${entry.id} 页列表为空")
            // 第一页至少画了东西：谱行里必须有字形（不是空白页）
            val firstSystem = document.layout.pages.first().systems.first()
            assertTrue(firstSystem.glyphs.isNotEmpty(), "${entry.id} 第一行没有字形")
            // T-0508：校准器冷启动需要「秒/tick」提示；谱面有合法速度时必须给出正值。
            assertTrue(
                document.secondsPerTickHint > 0.0 && document.secondsPerTickHint < 0.01,
                "${entry.id} 秒/tick 提示异常：${document.secondsPerTickHint}",
            )
        }
    }

    @Test
    fun malformed_musicxml_fails_loudly_instead_of_returning_an_empty_score() {
        val entry = BundledLibrary.entries.first()
        assertFailsWith<ParseException> {
            ScoreDocumentBuilder.build(entry, "这不是 MusicXML".encodeToByteArray())
        }
    }
}

class LaunchArgumentsTest {

    @Test
    fun parses_open_flag_with_score_id() {
        assertEquals("sor-op60-no1-c-major", LaunchArguments.parseOpenScoreId(listOf("--open", "sor-op60-no1-c-major")))
        assertEquals("tarrega-lagrima-e", LaunchArguments.parseOpenScoreId(listOf("-AppleLanguages", "(zh)", "--open", "tarrega-lagrima-e")))
    }

    @Test
    fun no_flag_or_missing_value_returns_null() {
        assertNull(LaunchArguments.parseOpenScoreId(emptyList()))
        assertNull(LaunchArguments.parseOpenScoreId(listOf("--open")))
        assertNull(LaunchArguments.parseOpenScoreId(listOf("--open", "")))
    }

    @Test
    fun parses_audio_check_flags() {
        assertTrue(LaunchArguments.parseAudioCheck(listOf("--audio-check")))
        assertTrue(LaunchArguments.parseAudioCheck(listOf("--audio-check-start")))
        assertTrue(LaunchArguments.parseAudioCheckStart(listOf("--audio-check", "--audio-check-start")))
        assertTrue(!LaunchArguments.parseAudioCheckStart(emptyList()))
        assertTrue(LaunchArguments.parseAudioCheck(listOf("--loopback-check")))
        assertTrue(LaunchArguments.parseLoopbackCheck(listOf("--loopback-check")))
        assertTrue(!LaunchArguments.parseLoopbackCheck(listOf("--audio-check")))
    }

    @Test
    fun parses_tuner_and_metronome_tool_flags() {
        assertTrue(LaunchArguments.parseTuner(listOf("--tuner")))
        assertTrue(LaunchArguments.parseTuner(listOf("--tuner-demo")))
        assertTrue(!LaunchArguments.parseTuner(emptyList()))
        assertNull(LaunchArguments.parseTunerDemoCents(listOf("--tuner")))
        assertEquals(-12.0, LaunchArguments.parseTunerDemoCents(listOf("--tuner-demo")))
        assertEquals(0.0, LaunchArguments.parseTunerDemoCents(listOf("--tuner-demo", "0")))
        assertTrue(LaunchArguments.parseMetronome(listOf("--metronome")))
        assertTrue(LaunchArguments.parseMetronome(listOf("--metronome-start")))
        assertTrue(LaunchArguments.parseMetronomeStart(listOf("--metronome", "--metronome-start")))
        assertTrue(!LaunchArguments.parseMetronome(emptyList()))
        assertTrue(!LaunchArguments.parseMetronomeStart(emptyList()))
    }

    @Test
    fun parses_practice_flag() {
        assertTrue(LaunchArguments.parsePractice(listOf("--open", "sor-op60-no1-c-major", "--practice")))
        assertTrue(!LaunchArguments.parsePractice(listOf("--open", "sor-op60-no1-c-major")))
        assertTrue(!LaunchArguments.parsePractice(emptyList()))
    }

    @Test
    fun parses_autoplay_flag_only_when_present() {
        assertTrue(LaunchArguments.parseAutoplay(listOf("--open", "sor-op60-no1-c-major", "--autoplay")))
        assertTrue(!LaunchArguments.parseAutoplay(listOf("--open", "sor-op60-no1-c-major")))
        assertTrue(!LaunchArguments.parseAutoplay(emptyList()))
    }

    @Test
    fun parses_settings_and_about_flags() {
        assertTrue(LaunchArguments.parseSettings(listOf("--settings")))
        assertTrue(!LaunchArguments.parseSettings(emptyList()))
        assertTrue(LaunchArguments.parseAbout(listOf("--about")))
        assertTrue(!LaunchArguments.parseAbout(listOf("--settings")))
        assertTrue(!LaunchArguments.parseAbout(emptyList()))
    }

    @Test
    fun parses_import_source_flags() {
        assertTrue(LaunchArguments.parseImportChooser(listOf("--import-source")))
        assertTrue(!LaunchArguments.parseImportChooser(emptyList()))
        assertTrue(!LaunchArguments.parseImportChooser(listOf("--omr-demo")))
        assertEquals(RecognitionSource.PHOTO_LIBRARY, LaunchArguments.parseImportSource(listOf("--import-album")))
        assertEquals(RecognitionSource.CAMERA, LaunchArguments.parseImportSource(listOf("--import-camera")))
        assertNull(LaunchArguments.parseImportSource(listOf("--import-source")))
        assertNull(LaunchArguments.parseImportSource(emptyList()))
        assertEquals(RecognitionSource.FILE, LaunchArguments.parseImportSource(listOf("--import-file")))
        // 同时给多个时优先级固定：文件 > 相册 > 相机（只用于无头验收，行为要确定）。
        assertEquals(
            RecognitionSource.FILE,
            LaunchArguments.parseImportSource(listOf("--import-camera", "--import-album", "--import-file")),
        )
        assertEquals(
            RecognitionSource.PHOTO_LIBRARY,
            LaunchArguments.parseImportSource(listOf("--import-camera", "--import-album")),
        )
    }

    @Test
    fun parses_omr_preview_flag() {
        assertTrue(LaunchArguments.parseOmrPreview(listOf("--omr-demo", "--omr-preview")))
        assertTrue(!LaunchArguments.parseOmrPreview(listOf("--omr-demo")))
        assertTrue(!LaunchArguments.parseOmrPreview(emptyList()))
    }

    @Test
    fun parses_scan_demo_flag() {
        assertTrue(LaunchArguments.parseScanDemo(listOf("--scan-demo")))
        assertTrue(!LaunchArguments.parseScanDemo(listOf("--import-file")))
        assertTrue(!LaunchArguments.parseScanDemo(emptyList()))
    }

    @Test
    fun parses_original_demo_name() {
        assertEquals("manual.pdf", LaunchArguments.parseOriginalDemoName(listOf("--original-demo", "manual.pdf")))
        assertEquals(null, LaunchArguments.parseOriginalDemoName(listOf("--original-demo")))
        assertEquals(null, LaunchArguments.parseOriginalDemoName(listOf("--original-demo", "  ")))
        assertEquals(null, LaunchArguments.parseOriginalDemoName(emptyList()))
    }

    @Test
    fun parses_omr_preview_auto_flag() {
        assertTrue(LaunchArguments.parseOmrPreviewAuto(listOf("--omr-preview", "--omr-preview-auto")))
        assertTrue(!LaunchArguments.parseOmrPreviewAuto(listOf("--omr-preview")))
        assertTrue(!LaunchArguments.parseOmrPreviewAuto(emptyList()))
    }

    @Test
    fun parses_omr_demo_state_only_for_known_states() {
        assertEquals(
            OmrDemoState.RUNNING,
            LaunchArguments.parseOmrDemoState(listOf("--omr-demo", "--omr-demo-state", "running")),
        )
        assertEquals(
            OmrDemoState.FAILED,
            LaunchArguments.parseOmrDemoState(listOf("--omr-demo", "--omr-demo-state", "failed")),
        )
        assertNull(LaunchArguments.parseOmrDemoState(listOf("--omr-demo", "--omr-demo-state", "ready")))
        assertNull(LaunchArguments.parseOmrDemoState(listOf("--omr-demo", "--omr-demo-state")))
        assertNull(LaunchArguments.parseOmrDemoState(listOf("--omr-demo")))
        assertNull(LaunchArguments.parseOmrDemoState(emptyList()))
    }

    @Test
    fun parses_queue_preview_flags() {
        assertTrue(LaunchArguments.parseQueueOpen(listOf("--queue")))
        assertTrue(LaunchArguments.parseQueueOpen(listOf("--queue-demo")))
        assertTrue(LaunchArguments.parseQueueDemo(listOf("--queue-demo")))
        assertTrue(!LaunchArguments.parseQueueDemo(listOf("--queue")))
        assertTrue(!LaunchArguments.parseQueueOpen(emptyList()))
    }
}
