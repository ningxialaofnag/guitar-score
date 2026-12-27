package com.guitarscore.core.musicxml

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.contract.Event
import com.guitarscore.contract.PitchStep
import com.guitarscore.contract.Score
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 导入期补 `<accidental>`（T-0103 补充，lead 裁决）。
 *
 * MusicXML 的 `<accidental>` 是可选元素：`<pitch><alter>` 已经给出绝对音高。源文件省略记号
 * 是**记谱者的省略**，不是错误；但 `core/semantic` 的 `validate` 要求「alter ≠ 作用域值
 * 时必须显式写记号」。裁决是**导入层按「调号 + alter」补出 `accidental_display`**，
 * `validate` 保持严格判定不变。
 *
 * 这些用例逐条固定判定口径：
 *
 * 1. `alter` ≠ 作用域值、没写记号 → 补；
 * 2. `alter` = 作用域值、写了记号 → 原样保留（提醒性记号）；
 * 3. `alter` = 作用域值、没写记号 → 不补；
 * 4. 源文件写了但与 `alter` 矛盾 → 保留源文件，导入层不改写（由 `validate` 报）。
 */
class AccidentalInferenceTest {

    // ── 补 / 不补的四个分支 ────────────────────────────────────────────────

    @Test
    fun omitted_sharp_is_filled_from_alter() {
        // C 大调，F♯4 只写 alter=1、不写 <accidental>。
        val score = parseMusicXml(singleMeasureNote(note("F", 1, 4)))
        val event = measureEvents(score, 0).single()
        assertEquals(1, event.alter)
        assertEquals(AccidentalDisplay.SHARP, event.accidental_display, "省略的升号必须补出来")
    }

    @Test
    fun alter_matching_key_signature_needs_no_accidental() {
        // G 大调（fifths=1）：F 天然就是 F♯，alter=1 与调号一致，不需要记号。
        val score = parseMusicXml(keyedMeasure(1, note("F", 1, 4)))
        assertNull(measureEvents(score, 0).single().accidental_display)
    }

    @Test
    fun natural_cancelling_key_signature_is_filled() {
        // G 大调，F♮4 只写 <pitch> 没有 <alter>：必须补还原号，否则读谱会按调号奏成 F♯。
        val score = parseMusicXml(keyedMeasure(1, note("F", 0, 4)))
        val event = measureEvents(score, 0).single()
        assertEquals(0, event.alter)
        assertEquals(AccidentalDisplay.NATURAL, event.accidental_display)
    }

    @Test
    fun double_sharp_and_double_flat_are_filled() {
        val score = parseMusicXml(singleMeasureNote(note("F", 2, 4) + note("B", -2, 4)))
        val events = measureEvents(score, 0)
        assertEquals(AccidentalDisplay.DOUBLE_SHARP, events[0].accidental_display)
        assertEquals(AccidentalDisplay.DOUBLE_FLAT, events[1].accidental_display)
    }

    @Test
    fun courtesy_accidental_is_kept_even_when_alter_matches_scope() {
        // G 大调、F♯4 本不需要记号，但记谱者写了：保留（提醒性记号）。
        val score = parseMusicXml(
            keyedMeasure(1, note("F", 1, 4, extra = "<accidental>sharp</accidental>")),
        )
        assertEquals(AccidentalDisplay.SHARP, measureEvents(score, 0).single().accidental_display)
    }

    @Test
    fun written_accidental_wins_over_the_computed_display() {
        // 源数据自相矛盾（alter=0 却写 sharp）：导入层不改写源文件，保留 sharp，交给 validate 报。
        val score = parseMusicXml(
            singleMeasureNote(note("F", 0, 4, extra = "<accidental>sharp</accidental>")),
        )
        assertEquals(AccidentalDisplay.SHARP, measureEvents(score, 0).single().accidental_display)
    }

    // ── 作用域：继承、小节线、休止符、延音线 ──────────────────────────────

    @Test
    fun in_measure_inheritance_needs_no_second_accidental() {
        // 同一个 F♯4 在小节内再次出现，作用域已生效：不补。
        val score = parseMusicXml(
            singleMeasureNote(
                note("F", 1, 4, extra = "<accidental>sharp</accidental>") + note("F", 1, 4),
            ),
        )
        val events = measureEvents(score, 0)
        assertEquals(AccidentalDisplay.SHARP, events[0].accidental_display)
        assertNull(events[1].accidental_display, "同小节继承不该再画一次升号")
    }

    @Test
    fun different_octave_is_out_of_scope() {
        // R3：F♯4 不作用于 F5。
        val score = parseMusicXml(
            singleMeasureNote(note("F", 1, 4) + note("F", 1, 5)),
        )
        val events = measureEvents(score, 0)
        assertEquals(AccidentalDisplay.SHARP, events[0].accidental_display)
        assertEquals(AccidentalDisplay.SHARP, events[1].accidental_display, "F5 需要自己的升号")
    }

    @Test
    fun rest_does_not_clear_the_scope() {
        val score = parseMusicXml(
            singleMeasureNote(note("F", 1, 4) + restNote() + note("F", 1, 4)),
        )
        val events = measureEvents(score, 0)
        assertEquals(AccidentalDisplay.SHARP, events[0].accidental_display)
        assertNull(events[2].accidental_display)
    }

    @Test
    fun scope_clears_at_barline() {
        // R2：过小节线清空，所以第二个小节里的 F♯ 要重新画。
        val score = parseMusicXml(
            scoreXml(
                """
                <measure number="1">
                  <attributes><divisions>2</divisions></attributes>
                  ${note("F", 1, 4)}
                  ${restNote()}
                </measure>
                <measure number="2">
                  ${note("F", 1, 4)}
                  ${restNote()}
                </measure>
                """.trimIndent(),
            ),
        )
        assertEquals(
            AccidentalDisplay.SHARP,
            measureEvents(score, 0).first().accidental_display,
        )
        assertEquals(
            AccidentalDisplay.SHARP,
            measureEvents(score, 1).first().accidental_display,
            "小节线之后必须重新补出升号",
        )
    }

    @Test
    fun tie_carryover_suppresses_the_repeated_accidental() {
        // R5：跨小节延音线把链首的 alter 种进终点小节，终点及随后同音名同八度的音都不补。
        val score = parseMusicXml(
            scoreXml(
                """
                <measure number="1">
                  <attributes><divisions>2</divisions></attributes>
                  ${note("F", 1, 4)}
                  ${note("F", 1, 4)}
                  ${note("G", 0, 4)}
                  ${note("F", 1, 4, tie = "start")}
                </measure>
                <measure number="2">
                  ${note("F", 1, 4, tie = "stop")}
                  ${note("F", 1, 4)}
                  ${note("G", 0, 4)}
                  ${note("A", 0, 4)}
                </measure>
                """.trimIndent(),
            ),
        )
        assertNull(measureEvents(score, 1)[0].accidental_display, "延音线终点由链首延续，不补记号")
        assertNull(measureEvents(score, 1)[1].accidental_display, "同小节后续同音名的音也不补")
    }

    @Test
    fun two_voices_share_one_scope() {
        // 契约 §5 的状态键是 (小节, 八度, 音名)，没有声部维度：两个声部共享作用域。
        val score = parseMusicXml(
            scoreXml(
                """
                <measure number="1">
                  <attributes><divisions>1</divisions></attributes>
                  ${note("F", 1, 4, duration = 4, voice = "1")}
                  <backup><duration>4</duration></backup>
                  ${note("F", 1, 4, duration = 4, voice = "2")}
                </measure>
                """.trimIndent(),
            ),
        )
        val measure = score.measures[0]
        assertEquals(2, measure.voices.size)
        assertEquals(AccidentalDisplay.SHARP, measure.voices[0].events[0].accidental_display)
        assertNull(measure.voices[1].events[0].accidental_display, "第二个声部共享第一个声部建立的升号")
    }

    // ── 导出 / 往返 ────────────────────────────────────────────────────────

    @Test
    fun inferred_accidental_is_written_back_and_round_trips() {
        val original = parseMusicXml(
            singleMeasureNote(note("F", 1, 4) + note("F", 1, 4) + restNote()),
        )
        val exported = MusicXmlWriter.write(original)
        assertTrue(
            exported.contains("<accidental>sharp</accidental>"),
            "补出来的记号必须写回 <accidental>：$exported",
        )
        val reparsed = parseMusicXml(exported)
        assertScoresEqual(original, reparsed, "inferred-accidental")
        // 再导出一次仍然幂等。
        assertEquals(exported, MusicXmlWriter.write(reparsed))
    }

    @Test
    fun natural_filled_for_key_signature_round_trips_as_natural() {
        val original = parseMusicXml(keyedMeasure(1, note("F", 0, 4) + restNote()))
        val exported = MusicXmlWriter.write(original)
        assertTrue(exported.contains("<accidental>natural</accidental>"), exported)
        assertScoresEqual(original, parseMusicXml(exported), "inferred-natural")
    }

    // ── 夹具 ───────────────────────────────────────────────────────────────

    private fun measureEvents(score: Score, index: Int): List<Event> {
        val measure = score.measures.first { it.measure_index == index }
        return measure.voices.flatMap { it.events }
    }

    /** 单个 4/4 小节、C 大调（没有 `<key>`），divisions=2（四分音符 = 2 tick）。 */
    private fun singleMeasureNote(content: String): String = scoreXml(
        """
        <measure number="1">
          <attributes><divisions>2</divisions></attributes>
          $content
        </measure>
        """.trimIndent(),
    )

    /** 单小节 + 显式调号（fifths 可正可负）。 */
    private fun keyedMeasure(fifths: Int, content: String): String = scoreXml(
        """
        <measure number="1">
          <attributes>
            <divisions>2</divisions>
            <key><fifths>$fifths</fifths><mode>major</mode></key>
          </attributes>
          $content
        </measure>
        """.trimIndent(),
    )

    /**
     * 一个四分音符。`tie` 为 `"start"` / `"stop"` 时同时写 `<tie>` 与 `<tied>`
     * （与真实 MusicXML 一致）；`extra` 追加在 `</note>` 前，用来塞 `<accidental>`。
     */
    private fun note(
        step: String,
        alter: Int,
        octave: Int,
        duration: Int = 2,
        voice: String = "1",
        tie: String? = null,
        extra: String = "",
    ): String = buildString {
        append("<note><pitch><step>$step</step>")
        if (alter != 0) append("<alter>$alter</alter>")
        append("<octave>$octave</octave></pitch>")
        append("<duration>$duration</duration><voice>$voice</voice><type>quarter</type>")
        if (tie != null) {
            append("<tie type=\"$tie\"/><notations><tied type=\"$tie\"/></notations>")
        }
        append(extra)
        append("</note>")
    }

    private fun restNote(): String =
        "<note><rest/><duration>2</duration><voice>1</voice><type>quarter</type></note>"

    private fun scoreXml(measures: String): String = """
        <score-partwise version="4.0">
          <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
          <part id="P1">
            $measures
          </part>
        </score-partwise>
    """.trimIndent()
}
