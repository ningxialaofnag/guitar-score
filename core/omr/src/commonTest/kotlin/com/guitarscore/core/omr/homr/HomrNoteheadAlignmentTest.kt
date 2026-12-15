package com.guitarscore.core.omr.homr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * T-0507 第 35 批：音符 token 的 attention 位置偏差用检测到的符头中心校正。
 *
 * 音符 token 的 x 来自解码器 attention，GAPS g07 实测 8/42 个偏 45–145 px；符头检测的位置
 * 准确，位置编号 `position` 与音名的全音阶步数只差一个由谱号决定的常数。这里用合成谱表
 * 验证「谱号偏移 + 同位置符头配对 + 和弦内同 x」的规则。
 */
class HomrNoteheadAlignmentTest {

    private val unit = 11.67

    private fun note(position: Int, x: Double, y: Double): HomrNote = HomrNote(
        HomrEllipseBox(x, y, 10.0, 8.0, 0.0, emptyList()),
        position,
        null,
        null,
        HomrPoint(x, y),
    )

    private fun noteWithContinuousPosition(
        position: Int,
        continuousPosition: Double,
        x: Double,
        y: Double,
    ): HomrNote = HomrNote(
        HomrEllipseBox(x, y, 10.0, 8.0, 0.0, emptyList()),
        position,
        null,
        null,
        HomrPoint(x, y),
        continuousPosition,
    )

    private fun token(
        pitch: String,
        x: Double,
        y: Double,
        rhythm: String = "note_8",
    ): HomrEncodedSymbol = HomrEncodedSymbol(
        rhythm = rhythm,
        pitch = pitch,
        coordinates = x.toFloat() to y.toFloat(),
    )

    private fun G2Notes(): List<HomrNote> = listOf(
        // B4（position 5，G2 谱号）与 G3（position -4）在同一和弦列，x 相同；
        // 后面同音高的音符依次右移。
        note(5, 720.0, 128.0),
        note(-4, 720.2, 180.5),
        note(5, 790.0, 128.2),
        note(-4, 790.6, 180.5),
        note(5, 861.0, 128.0),
        note(-4, 861.4, 180.3),
        // 高音区：A5=11、G5=10、B5=12。
        note(11, 357.0, 93.5),
        note(10, 366.0, 99.5),
        note(11, 414.0, 93.4),
        note(10, 443.0, 99.2),
        note(12, 472.0, 88.7),
        note(11, 501.0, 94.3),
        note(10, 530.0, 99.7),
    )

    @Test
    fun clefOffsetsFollowStaffPositions() {
        assertEquals(-29, HomrNoteheadAlignment.clefOffset("clef_G2"))
        assertEquals(-29, HomrNoteheadAlignment.clefOffset("clef_G2_8vb"))
        assertEquals(-17, HomrNoteheadAlignment.clefOffset("clef_F4"))
        assertEquals(-23, HomrNoteheadAlignment.clefOffset("clef_C3"))
        assertNull(HomrNoteheadAlignment.clefOffset("clef_TAB5"))
        assertEquals("clef_G2", HomrNoteheadAlignment.baseClef("clef_G2_8vb"))
        // A5 = 5*7+5 = 40 → position 11。
        assertEquals(40, HomrNoteheadAlignment.diatonicStep("A5"))
        assertEquals(11, HomrNoteheadAlignment.diatonicStep("A5")!! + -29)
        assertNull(HomrNoteheadAlignment.diatonicStep("A#"))
        assertNull(HomrNoteheadAlignment.diatonicStep("_"))
    }

    @Test
    fun wrongAttentionXIsReplacedByTheNoteheadInTheSamePosition() {
        // 先一个 A5（pos 11，符头 357），再一个 G5：attention x=300 落在 G5（366）与更右的
        // G5（530）之间，但序列上在 357 之后，必须配到 366 而不是左侧 366 之前/右侧 530。
        val symbols = listOf(
            HomrEncodedSymbol("clef_G2_8vb"),
            token("A5", 357.0, 93.5),
            token("G5", 300.0, 99.5),
        )
        val aligned = HomrNoteheadAlignment.align(symbols, G2Notes(), inheritedClef = null, linePitch = unit)
        assertEquals(HomrPoint(357.0, 93.5), aligned.centers[1])
        assertEquals(HomrPoint(366.0, 99.5), aligned.centers[2])
    }

    @Test
    fun monotonicOrderDisambiguatesRepeatedSamePitchWithBadAttentionX() {
        // g07 的实际情形：A5(501) 之后的 G5 token x=459 处于两个 G5 符头 366 与 530 之间且
        // 更靠近 530；单纯最近会选 530（这里选对），但 x=440 时最近会选 366（错的）——
        // 序列约束（x 不小于上一个已配符头）把它推到 530（偏移 90 px ≈ 7.7 线距，仍在
        // 第 40 批的 8 线距上限内）。
        val symbols = listOf(
            HomrEncodedSymbol("clef_G2"),
            token("A5", 501.0, 93.0),
            token("G5", 440.0, 99.0),
        )
        val aligned = HomrNoteheadAlignment.align(symbols, G2Notes(), inheritedClef = null, linePitch = unit)
        assertEquals(HomrPoint(501.0, 94.3), aligned.centers[1])
        assertEquals(HomrPoint(530.0, 99.7), aligned.centers[2])
    }

    @Test
    fun noteheadFarBeyondTheAttentionOffsetIsNotStolenFromAnotherMeasure() {
        // GAPS g02 m1 实测：同谱表同 position 的下一个小节符头在 x=530（偏移约 430 px），
        // 按旧规则会抓过来当本音符头，导致音符列拆分错误。第 40 批：超过 8 线距的候选
        // 不采用，该 token 保持无中心（上游退回解码器坐标）。
        val symbols = listOf(
            HomrEncodedSymbol("clef_G2"),
            token("G5", 100.0, 99.0),
        )
        val aligned = HomrNoteheadAlignment.align(symbols, G2Notes(), inheritedClef = null, linePitch = unit)
        assertTrue(1 !in aligned.centers)
    }

    @Test
    fun chordMembersShareTheSameXAndGetTheirOwnPitchPostion() {
        // B4 与 G3 同时发声（同 x 720），后面另一个 B4/G3 和弦（x 790）。
        val symbols = listOf(
            HomrEncodedSymbol("clef_G2"),
            token("B4", 720.0, 128.0),
            HomrEncodedSymbol("chord"),
            token("G3", 720.0, 180.0),
            token("B4", 790.0, 128.0),
            HomrEncodedSymbol("chord"),
            token("G3", 790.0, 180.0),
        )
        val aligned = HomrNoteheadAlignment.align(symbols, G2Notes(), inheritedClef = null, linePitch = unit)
        assertEquals(HomrPoint(720.0, 128.0), aligned.centers[1])
        assertEquals(HomrPoint(720.2, 180.5), aligned.centers[3])
        assertEquals(HomrPoint(790.0, 128.2), aligned.centers[4])
        assertEquals(HomrPoint(790.6, 180.5), aligned.centers[6])
    }

    @Test
    fun inheritedClefIsUsedWhenTheSystemHasNoClefToken() {
        val symbols = listOf(token("A5", 357.0, 93.5), token("G5", 366.0, 99.5))
        val aligned = HomrNoteheadAlignment.align(
            symbols, G2Notes(), inheritedClef = "clef_G2_8vb", linePitch = unit,
        )
        assertEquals(HomrPoint(357.0, 93.5), aligned.centers[0])
        assertEquals(HomrPoint(366.0, 99.5), aligned.centers[1])
        assertEquals("clef_G2_8vb", aligned.clef)
    }

    @Test
    fun missingClefIsRecoveredFromTheBestMatchingOffset() {
        // 没有谱号 token，也没有继承：用 A5/G5/A5 三个音与符头比对，-29 命中最多。
        val symbols = listOf(token("A5", 357.0, 93.5), token("G5", 366.0, 99.5), token("A5", 414.0, 93.4))
        val aligned = HomrNoteheadAlignment.align(symbols, G2Notes(), inheritedClef = null, linePitch = unit)
        assertNull(aligned.clef)
        assertEquals(HomrPoint(357.0, 93.5), aligned.centers[0])
        assertEquals(HomrPoint(366.0, 99.5), aligned.centers[1])
        assertEquals(HomrPoint(414.0, 93.4), aligned.centers[2])
    }

    @Test
    fun tokenWhosePositionHasNoNoteheadKeepsItsOriginalPosition() {
        val symbols = listOf(
            HomrEncodedSymbol("clef_G2"),
            token("A5", 357.0, 93.5),
            token("C8", 400.0, 80.0),
            token("G5", 366.0, 99.5),
        )
        val aligned = HomrNoteheadAlignment.align(symbols, G2Notes(), inheritedClef = null, linePitch = unit)
        assertTrue(2 !in aligned.centers)
        assertEquals(HomrPoint(357.0, 93.5), aligned.centers[1])
        assertEquals(HomrPoint(366.0, 99.5), aligned.centers[3])
    }

    @Test
    fun twoVoicesInUnisonReuseOneVisibleNoteheadWithoutStealingTheNextOne() {
        // GAPS g01 实测：两个声部在同一个位置同时弹 E3，谱面只有一个符头；第二个 token
        // 若继续找「下一个同位置符头」会把下一小节的同名音占掉，后面整串错位。
        val notes = listOf(note(5, 720.0, 128.0), note(5, 790.0, 128.2))
        val symbols = listOf(
            HomrEncodedSymbol("clef_G2"),
            token("B4", 720.0, 128.0),
            token("B4", 720.4, 120.0),
            token("B4", 790.0, 128.0),
        )

        val aligned = HomrNoteheadAlignment.align(symbols, notes, inheritedClef = null, linePitch = unit)

        assertEquals(HomrPoint(720.0, 128.0), aligned.centers[1])
        assertEquals(HomrPoint(720.0, 128.0), aligned.centers[2])
        assertEquals(HomrPoint(790.0, 128.2), aligned.centers[3])
    }

    @Test
    fun noteheadOnTheRoundingBoundaryIsAcceptedForTheNeighbouringStep() {
        // 第 42 批：连续位置 4.45 取整为 4，离 4/5 边界只剩 0.05 个半线距（约 0.3 px）；
        // 解码器 token 给的音高对应 position 5（G2 下 B4），应是同一个符头。
        val notes = listOf(noteWithContinuousPosition(4, 4.45, 100.0, 100.0))
        val symbols = listOf(HomrEncodedSymbol("clef_G2"), token("B4", 100.0, 94.0))
        val aligned = HomrNoteheadAlignment.align(symbols, notes, inheritedClef = null, linePitch = unit)
        assertEquals(HomrPoint(100.0, 100.0), aligned.centers[1])
    }

    @Test
    fun noteheadOnTheRoundingBoundaryIsAlsoAcceptedFromAbove() {
        // 对称情形：连续位置 5.45 取整为 5，token 对应 position 4（G2 下 A4）。
        val notes = listOf(noteWithContinuousPosition(5, 5.45, 100.0, 100.0))
        val symbols = listOf(HomrEncodedSymbol("clef_G2"), token("A4", 100.0, 106.0))
        val aligned = HomrNoteheadAlignment.align(symbols, notes, inheritedClef = null, linePitch = unit)
        assertEquals(HomrPoint(100.0, 100.0), aligned.centers[1])
    }

    @Test
    fun noteheadWellInsideTheStepKeepsExactPositionOnly() {
        // 连续位置 4.1 离边界很远：不是取整歧义，不能拿来顶替 position 5 的符头。
        val notes = listOf(noteWithContinuousPosition(4, 4.10, 100.0, 100.0))
        val symbols = listOf(HomrEncodedSymbol("clef_G2"), token("B4", 100.0, 94.0))
        val aligned = HomrNoteheadAlignment.align(symbols, notes, inheritedClef = null, linePitch = unit)
        assertTrue(aligned.centers.isEmpty())
    }

}
