package com.guitarscore.core.layout

import com.guitarscore.contract.ContractPreconditionException
import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LayoutOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * RFC-2026-003：排版按**记谱顺序**，反复段落只印一遍；[com.guitarscore.contract.LinearTimeline]
 * 只用来建「线性序号 → 谱面位置」的映射。
 *
 * 这是对旧框架（按演奏顺序展开、每遍各印一处）的纠正。旧框架下两条断言已经删掉：
 * 「反复必须从新行开始」与「延音链按遍切链」——它们都是在弥补「印两遍」这个错误前提。
 *
 * 现在钉住的是：
 * 1. **只印一遍**：反复版与非反复版的 system / 列 / 小节区间逐位相同；
 * 2. **多遍共享 x**：同一 `note_id` 的 `linearIndex = 0` 与 `= 16` 取到同一个 x；
 * 3. **映射覆盖全部线性事件**：每个 `linear_index` 都能查到位置，不同 `note_id`
 *    不会落到同一列（同刻和弦除外）；
 * 4. **`linear_index_span` 允许非连续**：一个 system 里可以既有第 1 遍的 m3、
 *    也有第 2 遍的 m4，中间那些序号印在别的行；
 * 5. 时间轴过期 / 线性序号不连续 / 线性事件在乐谱里找不到对应事件 → 必须拒绝。
 */
class LayoutTimelineTest {

    /** 4 小节 × 4 个四分音符 = 16 个线性事件/遍；`:|` 反复 → 32 个。 */
    private val repeatedPlayback = listOf(0, 1, 2, 3, 0, 1, 2, 3)

    // ── 1. 只印一遍 ────────────────────────────────────────────────────────

    @Test
    fun repeated_score_prints_the_same_page_as_the_unrepeated_one() {
        val score = simpleScore(4)
        val once = buildLayout(score, timeline = timelineOf(score, playback = listOf(0, 1, 2, 3)))
        val twice = buildLayout(score, timeline = timelineOf(score, playback = repeatedPlayback))

        // 时间轴大小确实变了（这是输入），但印出来的东西不能变。
        assertEquals(16, once.event_count)
        assertEquals(32, twice.event_count, "4 小节来两遍 = 32 个线性事件")

        assertEquals(once.system_count, twice.system_count, "反复不得改变行数")
        assertEquals(16, twice.totalEventXSize(), "16 个谱面事件，不是 32 —— 反复段落只印一遍")
        assertEquals(once.totalEventXSize(), twice.totalEventXSize())

        for (index in 0 until once.system_count) {
            val a = once.system(index)
            val b = twice.system(index)
            assertEquals(a.measure_span, b.measure_span, "system $index 的小节区间必须相同")
            assertEquals(a.event_x, b.event_x, "system $index 的坐标必须逐位相同（与遍数无关）")
        }

        // 小节恰好覆盖一次：不是 0..3 出现两遍。
        val spans = (0 until twice.system_count).map { twice.system(it).measure_span }
        var cursor = 0
        for (span in spans) {
            assertEquals(cursor, span.from, "小节区间必须按记谱顺序连续推进")
            assertTrue(span.to >= span.from)
            cursor = span.to + 1
        }
        assertEquals(4, cursor, "4 小节每个恰好出现一次")
    }

    // ── 2. 多遍共享同一个 x ────────────────────────────────────────────────

    @Test
    fun repeated_note_gets_one_x_for_all_passes() {
        val score = simpleScore(4)
        val playback = repeatedPlayback
        val timeline = timelineOf(score, playback = playback)
        val layout = buildLayout(score, timeline = timeline)

        for (offset in 0 until 16) {
            assertEquals(
                timeline.events[offset].note_id,
                timeline.events[offset + 16].note_id,
                "第 $offset 个事件在第二遍里是同一个 note",
            )
        }

        // 同一 note 的两遍：同一个 x、同一个谱面列、同一行。
        for (offset in 0 until 16) {
            val firstPass = offset
            val secondPass = offset + 16
            assertEquals(
                layout.eventX(firstPass),
                layout.eventX(secondPass),
                0.0,
                "linear $firstPass 与 $secondPass 是同一个音，必须共享同一个 x",
            )
            assertEquals(
                layout.columnIndexOf(firstPass),
                layout.columnIndexOf(secondPass),
                "同一 note 的多遍必须映射到同一个谱面列",
            )
            assertEquals(layout.systemIndexOf(firstPass), layout.systemIndexOf(secondPass))
        }

        // 反过来：坐标必须随谱面位置前进，而不是随线性序号单调 —— 回跳点 x 变小。
        assertTrue(
            layout.eventX(16) < layout.eventX(15),
            "第二遍的第一个音印在第一遍的后面（x 更小），因为它是 m0 不是 m3",
        )
    }

    // ── 3. 映射覆盖全部线性事件，且不把不同音并到一列 ──────────────────────

    @Test
    fun every_linear_event_maps_to_its_printed_position() {
        val score = simpleScore(4)
        val timeline = timelineOf(score, playback = repeatedPlayback)
        val layout = buildLayout(score, timeline = timeline)

        // 每个线性序号都能查到位置（越界会在 eventX 里抛）。
        for (linearIndex in 0 until timeline.events.size) {
            val column = layout.columnIndexOf(linearIndex)
            assertTrue(column >= 0, "linear $linearIndex 必须映射到一个谱面列")
            val system = layout.systemIndexOf(linearIndex)
            assertTrue(system in 0 until layout.system_count)
            val systemX = layout.system(system).event_x
            val x = layout.eventX(linearIndex)
            assertTrue(x in systemX.first()..systemX.last(), "linear $linearIndex 的 x 落在本行内")
            assertTrue(systemX.any { it == x }, "linear $linearIndex 的 x 必须是本行 event_x 的一项")
        }

        // 列与 x 一一对应：同列必同 x，不同列必不同 x。
        val xByColumn = HashMap<Int, Double>()
        for (linearIndex in 0 until timeline.events.size) {
            val column = layout.columnIndexOf(linearIndex)
            val x = layout.eventX(linearIndex)
            val known = xByColumn.put(column, x)
            if (known != null) {
                assertEquals(known, x, 0.0, "同一列 ${column} 的 x 必须完全一致")
            }
        }
        assertEquals(
            xByColumn.size,
            xByColumn.values.toSet().size,
            "不同列不能落到同一个 x：$xByColumn",
        )

        // 同一个 x 只能对应同一个 note_id（本谱面是单声部、无和弦）。
        val noteIdsByX = LinkedHashMap<Double, MutableSet<String>>()
        for (linearIndex in 0 until timeline.events.size) {
            val ids = noteIdsByX.getOrPut(layout.eventX(linearIndex)) { LinkedHashSet() }
            ids.add(timeline.events[linearIndex].note_id)
        }
        for ((x, ids) in noteIdsByX) {
            assertEquals(1, ids.size, "x=$x 同时对应多个 note：$ids（不同音不能共用一列）")
        }

        // 不同 note 落在不同列。
        assertNotEquals(layout.columnIndexOf(0), layout.columnIndexOf(1))
        assertNotEquals(layout.columnIndexOf(0), layout.columnIndexOf(4))
    }

    // ── 4. linear_index_span 允许非连续 ─────────────────────────────────────

    @Test
    fun linear_index_span_may_be_non_contiguous_inside_one_system() {
        // 400 px 时一行只放得下 2 个小节（每小节 4 个四分音符）。
        val score = simpleScore(4)
        val layout = buildLayout(
            score,
            timeline = timelineOf(score, playback = repeatedPlayback),
            viewport = portraitViewport(width = 400.0),
        )

        assertEquals(2, layout.system_count, "400 px 下 4 小节排两行")
        val first = layout.system(0)
        val second = layout.system(1)

        // 第 1 行印的是 m0、m1：它们的线性序号是 {0..7} ∪ {16..23}，中间 8..15 在下一行。
        assertEquals(0, first.measure_span.from)
        assertEquals(1, first.measure_span.to)
        assertEquals(0, first.linear_index_span.from)
        assertEquals(23, first.linear_index_span.to, "区间首尾跨到第二遍的 m1")
        assertEquals(8, first.event_x.size, "只印了 8 个谱面事件")
        assertEquals(
            first.linear_index_span.to - first.linear_index_span.from + 1,
            24,
            "span 长度 24 但只有 8 项 event_x —— 中间有 16 个序号印在别的行",
        )

        // 8 落在第一行的 span 里，却不在第一行：这就是「非连续」的可观测形式。
        assertTrue(8 in first.linear_index_span.from..first.linear_index_span.to)
        assertEquals(1, layout.systemIndexOf(8), "linear 8 印在第二行")
        assertEquals(1, layout.systemIndexOf(24), "第二遍的 m2 也印在第二行")

        // 第二行：{8..15} ∪ {24..31}。
        assertEquals(2, second.measure_span.from)
        assertEquals(3, second.measure_span.to)
        assertEquals(8, second.linear_index_span.from)
        assertEquals(31, second.linear_index_span.to)
        assertEquals(8, second.event_x.size)

        // 同一行内 event_x 严格升序（16 个列都是不同的谱面位置）。
        for (index in 0 until layout.system_count) {
            val xs = layout.system(index).event_x
            for (offset in 1 until xs.size) {
                assertTrue(xs[offset] > xs[offset - 1], "system $index 的 event_x 必须严格升序")
            }
        }
    }

    // ── 5. 指法按 note_id 关联，且一个谱面位置只出一处指法 ──────────────────

    @Test
    fun fingering_follows_note_id_and_is_printed_once() {
        // 单小节 + 反复两遍 = 8 个线性事件；谱面仍只有 4 个音。
        val score = simpleScore(1)
        val timeline = timelineOf(score, playback = listOf(0, 0))
        assertEquals(8, timeline.events.size)

        val fingering = fingeringWithAssignments(
            scoreRevision = score.score_revision,
            assignments = listOf(
                fingeringAssignment("m0e0", linearIndex = 0, stringId = 2, fret = 0, leftFinger = 1, rightFinger = "p"),
                fingeringAssignment("m0e0", linearIndex = 4, stringId = 6, fret = 12, leftFinger = 4, rightFinger = "a"),
            ),
        )
        val layout = buildLayout(score, timeline = timeline, fingering = fingering)

        val frets = layout.pages.flatMap { it.systems }.flatMap { it.glyphs }
            .filter { it.kind == "fret_number" }
        assertEquals(4, frets.size, "4 个谱面事件各一处品位数字，不是 8 处")

        // 同一个音只能挂最早一遍的指法（linear 0），第二遍那条（linear 4）没有第二个字形。
        val printedNote = frets.filter { it.event_linear_index == 0 }
        assertEquals(1, printedNote.size, "m0e0 只有一个品位数字字形")
        assertEquals("0", printedNote.single().text, "取线性序号最小的那条指法")
        assertTrue(frets.none { it.event_linear_index == 4 }, "第二遍不另出字形")
        assertEquals(layout.eventX(0), layout.eventX(4), 0.0)
    }

    // ── 6. 拒绝坏输入 ──────────────────────────────────────────────────────

    @Test
    fun stale_timeline_is_rejected() {
        val score = simpleScore(4)
        val staleTimeline = timelineOf(score, scoreRevision = score.score_revision + 1)

        val error = assertFailsWith<ContractPreconditionException>("时间轴版本与乐谱版本不一致必须拒绝") {
            ScoreLayoutEngine().build(
                score = score,
                timeline = staleTimeline,
                fingering = emptyFingering(score.score_revision),
                vp = portraitViewport(),
                mode = LayoutMode.PAGE,
                opts = LayoutOptions(),
            )
        }
        assertTrue(
            error.message.orEmpty().contains("stale timeline"),
            "错误信息必须说清是时间轴过期：${error.message}",
        )
    }

    @Test
    fun timeline_with_non_contiguous_linear_index_is_rejected() {
        // LinearTimeline 的不变量是 events[i].linear_index == i；实现用序号做映射数组
        // 的下标，破坏它就没法保证每个序号都有谱面位置，所以宁可早退。
        val score = simpleScore(2)
        val timeline = timelineOf(score)
        val broken = timeline.copy(
            events = timeline.events.mapIndexed { position, event ->
                if (position == 1) event.copy(linear_index = 5) else event
            },
        )
        assertFailsWith<ContractPreconditionException> {
            ScoreLayoutEngine().build(
                score = score,
                timeline = broken,
                fingering = emptyFingering(score.score_revision),
                vp = portraitViewport(),
                mode = LayoutMode.PAGE,
                opts = LayoutOptions(),
            )
        }
    }

    @Test
    fun timeline_event_without_a_score_counterpart_is_rejected() {
        // 时间轴里出现乐谱没有的 note：线性序号没法落到谱面上，eventX(li) 无解。
        val score = simpleScore(2)
        val timeline = timelineOf(score)
        val ghost = timeline.copy(
            events = timeline.events.mapIndexed { position, event ->
                if (position == 2) event.copy(note_id = "ghost") else event
            },
        )
        val error = assertFailsWith<ContractPreconditionException> {
            ScoreLayoutEngine().build(
                score = score,
                timeline = ghost,
                fingering = emptyFingering(score.score_revision),
                vp = portraitViewport(),
                mode = LayoutMode.PAGE,
                opts = LayoutOptions(),
            )
        }
        assertTrue(
            error.message.orEmpty().contains("找不到"),
            "错误信息必须说清是找不到谱面事件：${error.message}",
        )
    }

    @Test
    fun different_timeline_changes_layout_id() {
        // 同一份乐谱（2 小节 × 4 事件）：顺序奏一遍 = 8 个线性事件；每小节各来两遍 = 16 个。
        val score = simpleScore(2, eventsPerMeasure = 4)
        val once = timelineOf(score, playback = listOf(0, 1))
        val twice = timelineOf(score, playback = listOf(0, 0, 1, 1))

        val onceLayout = buildLayout(score, timeline = once)
        val twiceLayout = buildLayout(score, timeline = twice)

        assertEquals(8, onceLayout.event_count)
        assertEquals(16, twiceLayout.event_count)
        // 谱面完全一样（只印一遍），但「线性序号 → 坐标」的映射不同。
        assertEquals(onceLayout.system(0).event_x, twiceLayout.system(0).event_x)
        assertNotEquals(
            onceLayout.layout_id,
            twiceLayout.layout_id,
            "时间轴是缓存键的一部分：换展开方式必须换 layout_id",
        )
    }
}
