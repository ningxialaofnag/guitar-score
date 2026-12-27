package com.guitarscore.core.fingering

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * 手型值对象（[HandShape] / [Barre] / [FingerPlacement]）的不变式测试。
 *
 * 这些测试关心的是「非法手型根本表示不出来」——任务卡第 1 条要求的结构约束必须由
 * 数据类自己守住，而不是靠枚举器「碰巧不产生」。枚举器的行为在
 * [HandShapeEnumeratorTest] 里测。
 */
class HandShapeTest {

    private val enumerator = FretCandidateEnumerator()

    private fun c(stringNumber: Int, fret: Int): FretCandidate =
        enumerator.requireCandidate(stringNumber, fret)

    private fun shape(vararg placements: FingerPlacement): HandShape =
        HandShape(placements.toList())

    // ── 合法手型的派生量 ────────────────────────────────────────────────────

    @Test
    fun cMajorShapeCarriesTheDocumentedDerivedValues() {
        // C 大调：5 弦 3 品⓷ / 4 弦 2 品⓶ / 3 弦空弦 / 2 弦 1 品⓵ / 1 弦空弦
        val cMajor = shape(
            FingerPlacement(0, c(5, 3), LeftFinger.RING),
            FingerPlacement(1, c(4, 2), LeftFinger.MIDDLE),
            FingerPlacement(2, c(3, 0), null),
            FingerPlacement(3, c(2, 1), LeftFinger.INDEX),
            FingerPlacement(4, c(1, 0), null),
        )
        assertEquals(3, cMajor.stops.size)
        assertEquals(2, cMajor.openPlacements.size)
        assertEquals(3, cMajor.fingerCount)
        assertNull(cMajor.barre)
        assertEquals(1, cMajor.position)
        assertEquals(0, cMajor.maxStretch)
        assertFalse(cMajor.isWideSpan)

        // 伸展直接复用 T-0104：空弦不参与物理伸展。
        assertEquals(2, cMajor.span.span) // 3 - 1
        assertEquals(1, cMajor.span.lowestFrettedFret)
        assertEquals(3, cMajor.span.highestFrettedFret)
        assertEquals(2, cMajor.span.openStringCount)
        assertEquals(ChordConstraints.span(cMajor.placements.map { it.candidate }), cMajor.span)
    }

    @Test
    fun allOpenChordHasNoFingersAndOpenPosition() {
        val open = shape(
            FingerPlacement(0, c(1, 0), null),
            FingerPlacement(1, c(2, 0), null),
            FingerPlacement(2, c(3, 0), null),
        )
        assertEquals(0, open.stops.size)
        assertEquals(0, open.fingerCount)
        assertEquals(0, open.position)
        assertEquals(0, open.span.span)
        assertEquals(0, open.maxStretch)
        assertNull(open.barre)
        assertTrue(open.span.isAllOpen)
    }

    @Test
    fun wideSpanIsAFlagNotARejection() {
        // 1 弦 1 品⓵ + 2 弦 5 品⓸：跨度 4（⓸ 自然可及 +3，伸 1 品）。
        val wide = shape(
            FingerPlacement(0, c(1, 1), LeftFinger.INDEX),
            FingerPlacement(1, c(2, 5), LeftFinger.PINKY),
        )
        assertEquals(4, wide.span.span)
        assertEquals(1, wide.maxStretch)
        assertTrue(wide.isWideSpan, "跨度 4 品应标记为宽（高代价提示），但手型依然成立")
        assertEquals(HandShape.WIDE_SPAN_FRETS, 4)
    }

    @Test
    fun positionFollowsIndexOrIsInferredFromTheLowestFinger() {
        // ⓵ 参与：把位 = ⓵ 的品。
        val withIndex = shape(
            FingerPlacement(0, c(1, 2), LeftFinger.INDEX),
            FingerPlacement(1, c(2, 3), LeftFinger.MIDDLE),
        )
        assertEquals(2, withIndex.position)

        // ⓵ 不参与：把位 = 最低按弦品 - (最低手指号 - 1)。⓶ 按 2 品 ⇒ 把位 1。
        val withoutIndex = shape(
            FingerPlacement(0, c(2, 2), LeftFinger.MIDDLE),
            FingerPlacement(1, c(3, 3), LeftFinger.RING),
        )
        assertEquals(1, withoutIndex.position)
        assertEquals(LeftFinger.MIDDLE, withoutIndex.fingerFor(0))
        // ⓶ 自然可及 把位+1 = 2（正好）、⓷ 自然可及 把位+2 = 3（正好）：没有伸展。
        assertEquals(0, withoutIndex.maxStretch)
    }

    @Test
    fun placementAndFingerLookupByNoteIndex() {
        val cMajor = shape(
            FingerPlacement(0, c(5, 3), LeftFinger.RING),
            FingerPlacement(1, c(3, 0), null),
            FingerPlacement(2, c(2, 1), LeftFinger.INDEX),
        )
        assertEquals(5, cMajor.placementFor(0)!!.stringNumber)
        assertEquals(LeftFinger.RING, cMajor.fingerFor(0))
        assertEquals(3, cMajor.placementFor(1)!!.stringNumber)
        assertNull(cMajor.fingerFor(1))
        assertEquals(LeftFinger.INDEX, cMajor.fingerFor(2))
        assertNull(cMajor.placementFor(99))
        assertNull(cMajor.fingerFor(99))
    }

    // ── 硬不变式 1：一根弦只一个落位 ────────────────────────────────────────

    @Test
    fun sameStringTwiceIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            shape(
                FingerPlacement(0, c(2, 1), LeftFinger.INDEX),
                FingerPlacement(1, c(2, 1), LeftFinger.MIDDLE),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            shape(
                FingerPlacement(0, c(2, 1), LeftFinger.INDEX),
                FingerPlacement(1, c(2, 5), LeftFinger.MIDDLE),
            )
        }
    }

    // ── 硬不变式 2：一根手指只按一个品位 ────────────────────────────────────

    @Test
    fun oneFingerOnTwoDifferentFretsIsUnrepresentable() {
        // 任务卡的例子：⓵ 既按 1 品又按 3 品（非横按）必须被拒。
        val error = assertFailsWith<IllegalArgumentException> {
            shape(
                FingerPlacement(0, c(2, 1), LeftFinger.INDEX),
                FingerPlacement(1, c(3, 3), LeftFinger.INDEX),
            )
        }
        assertTrue(error.message!!.contains("两个不同品位"), "错误信息要说清是一指两品：${error.message}")

        // 同一根手指按同一个品的多根弦是**横按**，是合法的。
        val barre = shape(
            FingerPlacement(0, c(1, 2), LeftFinger.INDEX),
            FingerPlacement(1, c(2, 2), LeftFinger.INDEX),
        )
        assertEquals(2, barre.barre?.stoppedStringCount)
    }

    // ── 硬不变式 3：手指与品位同序 ──────────────────────────────────────────

    @Test
    fun crossFingeringIsRejected() {
        val error = assertFailsWith<IllegalArgumentException> {
            shape(
                FingerPlacement(0, c(2, 3), LeftFinger.INDEX),
                FingerPlacement(1, c(3, 1), LeftFinger.MIDDLE),
            )
        }
        assertTrue(error.message!!.contains("不同序"), "错误信息要说清是跨指：${error.message}")
    }

    // ── 横按：大横按 / 部分横按 ─────────────────────────────────────────────

    @Test
    fun indexBarreOverAllSixStringsIsAFullBarre() {
        // F 大调 1 品：⓵ 同时按住 1/2/6 弦（覆盖区间被 3/4/5 弦的高品撑满到 6 根弦）。
        val f = shape(
            FingerPlacement(0, c(6, 1), LeftFinger.INDEX),
            FingerPlacement(1, c(5, 3), LeftFinger.RING),
            FingerPlacement(2, c(4, 3), LeftFinger.PINKY),
            FingerPlacement(3, c(3, 2), LeftFinger.MIDDLE),
            FingerPlacement(4, c(2, 1), LeftFinger.INDEX),
            FingerPlacement(5, c(1, 1), LeftFinger.INDEX),
        )
        val barre = f.barre!!
        assertEquals(1, barre.fret)
        assertEquals(1..6, barre.stringRange)
        assertEquals(3, barre.stoppedStringCount)
        assertEquals(6, barre.coveredStringCount)
        assertTrue(barre.isFull)
        assertFalse(barre.isPartial)
        assertTrue(barre.covers(3))
        assertTrue(barre.covers(6))
    }

    @Test
    fun indexBarreOverTwoStringsIsAPartialBarre() {
        val shape = shape(
            FingerPlacement(0, c(5, 3), LeftFinger.RING),
            FingerPlacement(1, c(4, 3), LeftFinger.PINKY),
            FingerPlacement(2, c(3, 2), LeftFinger.MIDDLE),
            FingerPlacement(3, c(2, 1), LeftFinger.INDEX),
            FingerPlacement(4, c(1, 1), LeftFinger.INDEX),
        )
        val barre = shape.barre!!
        assertEquals(1..2, barre.stringRange)
        assertEquals(2, barre.stoppedStringCount)
        assertEquals(2, barre.coveredStringCount)
        assertTrue(barre.isPartial)
        assertFalse(barre.isFull)
    }

    @Test
    fun singleIndexPressIsNotABarre() {
        val shape = shape(
            FingerPlacement(0, c(2, 1), LeftFinger.INDEX),
            FingerPlacement(1, c(3, 0), null),
        )
        assertNull(shape.barre)
    }

    @Test
    fun barreMustNotDampenAnOpenString() {
        // ⓵ 按 1 弦与 3 弦的 1 品 ⇒ 覆盖区间 1..3；2 弦空弦会被按住 ⇒ 非法。
        val error = assertFailsWith<IllegalArgumentException> {
            shape(
                FingerPlacement(0, c(1, 1), LeftFinger.INDEX),
                FingerPlacement(1, c(3, 1), LeftFinger.INDEX),
                FingerPlacement(2, c(2, 0), null),
            )
        }
        assertTrue(error.message!!.contains("空弦"), "错误信息要说清空弦冲突：${error.message}")
    }

    @Test
    fun barreBeyondTheBarreCandidateRangeIsRejected() {
        // T-0104 的裁决：横按候选 = 按弦且品位 1..12。13 品的「两弦同品」只能分指按。
        val error = assertFailsWith<IllegalArgumentException> {
            shape(
                FingerPlacement(0, c(1, 13), LeftFinger.INDEX),
                FingerPlacement(1, c(2, 13), LeftFinger.INDEX),
            )
        }
        assertTrue(error.message!!.contains("横按候选"), "错误信息要指出横按候选范围：${error.message}")
    }

    // ── 结构校验 ────────────────────────────────────────────────────────────

    @Test
    fun emptyOrMalformedPlacementListsAreRejected() {
        assertFailsWith<IllegalArgumentException> { HandShape(emptyList()) }
        // 落位必须按 noteIndex 升序。
        assertFailsWith<IllegalArgumentException> {
            shape(
                FingerPlacement(1, c(1, 0), null),
                FingerPlacement(0, c(2, 1), LeftFinger.INDEX),
            )
        }
        // 同一个音不能出现两次。
        assertFailsWith<IllegalArgumentException> {
            shape(
                FingerPlacement(0, c(1, 0), null),
                FingerPlacement(0, c(2, 1), LeftFinger.INDEX),
            )
        }
        // 空弦必须没有手指、按弦必须有手指。
        assertFailsWith<IllegalArgumentException> { FingerPlacement(0, c(1, 0), LeftFinger.INDEX) }
        assertFailsWith<IllegalArgumentException> { FingerPlacement(0, c(1, 1), null) }
        assertFailsWith<IllegalArgumentException> { FingerPlacement(-1, c(1, 0), null) }
    }

    @Test
    fun barreRejectsInconsistentConstruction() {
        assertFailsWith<IllegalArgumentException> { Barre(0, 1..6, 2) }
        assertFailsWith<IllegalArgumentException> { Barre(1, 2..1, 2) }
        assertFailsWith<IllegalArgumentException> { Barre(1, 1..2, 1) } // 只按 1 根不叫横按
        assertFailsWith<IllegalArgumentException> { Barre(1, 1..2, 3) } // 超过覆盖弦数
        assertFailsWith<IllegalArgumentException> { Barre(1, 0..2, 2) } // 弦号越界
        assertEquals(2, Barre(1, 1..2, 2).coveredStringCount)
        assertTrue(Barre(1, 1..2, 2).isPartial)
        assertTrue(Barre(1, 1..6, 2).isFull)
    }

    // ── 签名（契约 hand_shape_id 的候选） ───────────────────────────────────

    @Test
    fun signatureIsStableAndDescribesThePhysicalShape() {
        val a = shape(
            FingerPlacement(0, c(1, 1), LeftFinger.INDEX),
            FingerPlacement(1, c(2, 2), LeftFinger.MIDDLE),
        )
        val b = shape(
            FingerPlacement(0, c(1, 1), LeftFinger.INDEX),
            FingerPlacement(1, c(2, 2), LeftFinger.MIDDLE),
        )
        val differentFinger = shape(
            FingerPlacement(0, c(1, 1), LeftFinger.MIDDLE),
            FingerPlacement(1, c(2, 2), LeftFinger.RING),
        )
        assertEquals(a, b)
        assertEquals(a.signature, b.signature)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a.signature, differentFinger.signature)

        // 签名可复现、不含随机/时间成分：同一实例读两次一样。
        assertTrue(a.signature.contains("barre:none"))
        assertEquals(HandShapeEnumerator.ALGO_VERSION, "fingering-hand-shape/1.0.0")
    }

    @Test
    fun signatureKeepsTheOldStringOrderAndOpenStringMarker() {
        // R124 用 1..6 弦单趟扫描替代 sortedBy/map+sorted；锁住原排序规则：
        // 按弦音按弦号升序，空弦段只写一次 |open，再按弦号升序追加 .N。
        val cMajor = shape(
            FingerPlacement(0, c(5, 3), LeftFinger.RING),
            FingerPlacement(1, c(4, 2), LeftFinger.MIDDLE),
            FingerPlacement(2, c(3, 0), null),
            FingerPlacement(3, c(2, 1), LeftFinger.INDEX),
            FingerPlacement(4, c(1, 0), null),
        )
        assertEquals(
            "barre:none|2:1@1|4:2@2|5:3@3|open.1.3",
            cMajor.signature,
        )
    }

    @Test
    fun toStringIsReadableAndMentionsTheBarre() {
        val f = shape(
            FingerPlacement(0, c(6, 1), LeftFinger.INDEX),
            FingerPlacement(1, c(5, 3), LeftFinger.RING),
            FingerPlacement(2, c(4, 3), LeftFinger.PINKY),
            FingerPlacement(3, c(3, 2), LeftFinger.MIDDLE),
            FingerPlacement(4, c(2, 1), LeftFinger.INDEX),
            FingerPlacement(5, c(1, 1), LeftFinger.INDEX),
        )
        val text = f.toString()
        assertTrue(text.contains("full-barre@1[1..6]"), text)
        assertTrue(text.contains("pos=1"), text)
    }

    @Test
    fun physicalKeyMatchesSignatureIdentityIncludingOpenStrings() {
        // R127：SoftCostModel 的手指状态/张力等缓存从 String 签名键换成 physicalKey。
        // 两个键必须表达同一手型身份；特别锁住「同一按弦落位，有没有空弦」不能撞键。
        val stoppedOnly = shape(FingerPlacement(0, c(2, 1), LeftFinger.INDEX))
        val stoppedPlusOpen = shape(
            FingerPlacement(0, c(2, 1), LeftFinger.INDEX),
            FingerPlacement(1, c(1, 0), null),
        )
        assertNotEquals(stoppedOnly.signature, stoppedPlusOpen.signature)
        assertNotEquals(stoppedOnly.physicalKey, stoppedPlusOpen.physicalKey)

        val cMajor = shape(
            FingerPlacement(0, c(5, 3), LeftFinger.RING),
            FingerPlacement(1, c(4, 2), LeftFinger.MIDDLE),
            FingerPlacement(2, c(3, 0), null),
            FingerPlacement(3, c(2, 1), LeftFinger.INDEX),
            FingerPlacement(4, c(1, 0), null),
        )
        val copied = cMajor.copy(placements = cMajor.placements.toList())
        assertEquals(cMajor.signature, copied.signature)
        assertEquals(cMajor.physicalKey, copied.physicalKey)
        assertNotEquals(0L, cMajor.physicalKey)
    }

    @Test
    fun signatureIsBuiltOnceAndKeepsTheSameTextAcrossCopies() {
        // R128：签名改为首次读取时才构造并缓存；热路径不再给每个枚举/延音增强手型
        // 造 String。缓存只影响性能，文本与副本必须和之前完全一样。
        val original = shape(
            FingerPlacement(0, c(5, 3), LeftFinger.RING),
            FingerPlacement(1, c(4, 2), LeftFinger.MIDDLE),
            FingerPlacement(2, c(3, 0), null),
            FingerPlacement(3, c(2, 1), LeftFinger.INDEX),
            FingerPlacement(4, c(1, 0), null),
        )
        val first = original.signature
        assertSame(first, original.signature, "再次读取签名应复用同一个 String")
        assertEquals(first, original.copy().signature, "副本首次读取仍产生逐字符相同的签名")
        assertTrue(first.contains("barre:none"))
    }
}
