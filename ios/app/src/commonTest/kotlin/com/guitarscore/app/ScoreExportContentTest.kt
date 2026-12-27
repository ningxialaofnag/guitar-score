package com.guitarscore.app

import com.guitarscore.contract.Event
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * R55：单曲导出必须把“用户已经保存的修改”写进文件，而不是把导入时的原字节原样交回。
 *
 * 这三条分别锁住：没改就仍原样；只改曲名作曲家时把两项写进 MusicXML；
 * 改过指法并保存后，导出文件里对应音（以及当前自动重算的邻音）的弦/品/手指都在。
 */
class ScoreExportContentTest {

    private fun fixture(): Pair<LibraryEntry, ByteArray> {
        val entry = assertNotNull(BundledLibrary.entries.firstOrNull { it.id == "tarrega-lagrima-e" })
        val bytes = assertNotNull(readBundledAsset(BundledLibrary.assetPath(entry)))
        return entry to bytes
    }

    private fun parse(bytes: ByteArray): Score =
        MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)

    private fun events(score: Score): List<Event> =
        score.measures.flatMap { measure -> measure.voices.flatMap { voice -> voice.events } }

    @Test
    fun untouched_export_is_the_exact_original_bytes() {
        val (entry, original) = fixture()
        val exported = musicXmlBytesForExport(entry, original, null, emptyList())
        assertTrue(original.contentEquals(exported), "没改任何东西时应保持 R14 的原字节导出")
    }

    @Test
    fun export_applies_user_title_and_composer_without_losing_notes() {
        val (entry, original) = fixture()
        val before = parse(original)
        val exported = musicXmlBytesForExport(
            entry,
            original,
            ScoreMetadataOverride(title = "R55 导出校验", composer = "R55 作曲家"),
            emptyList(),
        )
        val after = parse(exported)
        assertEquals("R55 导出校验", after.meta.title, "文件内的曲名应是用户保存的新曲名")
        assertEquals("R55 作曲家", after.meta.composer, "文件内的作曲家应是用户保存的新作曲家")
        assertEquals(before.measures.size, after.measures.size)
        assertEquals(events(before).size, events(after).size, "只改元数据不能少一个音")
        assertEquals(events(before).map { it.note_id }, events(after).map { it.note_id })
        assertTrue(String(exported).contains("<movement-title>R55 导出校验</movement-title>"))
        // 只改名字不写指法：不应顺手把求解器的技术标记塞进文件。
        assertTrue(events(after).all { it.string_id == null && it.fret == null })
        assertTrue(String(exported).contains("R55 作曲家"), "composer 应进 MusicXML 的 creator")
    }

    @Test
    fun export_applies_saved_fingering_edits_for_the_edited_note_and_its_current_neighbours() {
        val (entry, original) = fixture()
        val host = ScoreDocumentBuilder.buildEditHost(entry, original)
        val row = host.rows().firstOrNull { r ->
            host.optionsFor(r.noteId).any { option ->
                !option.isCurrent && (option.stringNumber != r.stringNumber || option.fret != r.fret)
            }
        }
        assertNotNull(row, "验收谱应有一个带换弦换品替代按法的音")
        val option = assertNotNull(host.optionsFor(row.noteId).firstOrNull { o ->
            !o.isCurrent && (o.stringNumber != row.stringNumber || o.fret != row.fret)
        })
        assertIs<FingeringEditResult.Applied>(
            host.applyFingering(row.noteId, option.stringNumber, option.fret, option.leftFinger),
        )
        val saved = host.editLog()
        assertTrue(saved.isNotEmpty())

        val exported = musicXmlBytesForExport(entry, original, null, saved)
        val after = parse(exported)
        val byId = events(after).associateBy { it.note_id }
        val edited = assertNotNull(byId[row.noteId])
        assertEquals(option.stringNumber, edited.string_id, "导出文件应有用户改成的弦号")
        assertEquals(option.fret, edited.fret, "导出文件应有用户改成的品位")
        assertEquals(option.leftFinger, edited.left_finger, "导出文件应有用户改成的左手指")

        // 不只是改的那一个音：保存记录重放后的邻音/全部当前指法也都应写进去。
        val currentRows = host.rows()
        for (current in currentRows) {
            val event = assertNotNull(byId[current.noteId], "导出丢了音 ${current.noteId}")
            assertEquals(current.stringNumber, event.string_id, "${current.noteId} 弦号")
            assertEquals(current.fret, event.fret, "${current.noteId} 品位")
            assertEquals(current.leftFinger, event.left_finger, "${current.noteId} 左手指")
        }
        assertEquals(events(parse(original)).size, events(after).size, "写指法不能改音符总数")
        assertEquals(parse(original).measures.size, after.measures.size)
    }

    @Test
    fun export_combines_title_and_fingering_edits_in_one_file() {
        val (entry, original) = fixture()
        val host = ScoreDocumentBuilder.buildEditHost(entry, original)
        val row = host.rows().firstOrNull { r ->
            host.optionsFor(r.noteId).any { option ->
                !option.isCurrent && (option.stringNumber != r.stringNumber || option.fret != r.fret)
            }
        }
        assertNotNull(row)
        val option = assertNotNull(host.optionsFor(row.noteId).firstOrNull { o ->
            !o.isCurrent && (o.stringNumber != row.stringNumber || o.fret != row.fret)
        })
        assertIs<FingeringEditResult.Applied>(
            host.applyFingering(row.noteId, option.stringNumber, option.fret, option.leftFinger),
        )
        val exported = musicXmlBytesForExport(
            entry,
            original,
            ScoreMetadataOverride(title = "夜曲（重命名）", composer = "用户作曲家"),
            host.editLog(),
        )
        val after = parse(exported)
        assertEquals("夜曲（重命名）", after.meta.title)
        assertEquals("用户作曲家", after.meta.composer)
        val edited = assertNotNull(events(after).firstOrNull { it.note_id == row.noteId })
        assertEquals(option.fret, edited.fret)
        assertEquals(option.stringNumber, edited.string_id)
        assertEquals(parse(original).score_id, after.score_id, "导出仍应是同一份谱")
    }
}
