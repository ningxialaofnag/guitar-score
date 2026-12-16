package com.guitarscore.core.layout

import com.guitarscore.contract.BudgetExceededException
import com.guitarscore.contract.CancellationToken
import com.guitarscore.contract.ContractCancelledException
import com.guitarscore.contract.InvalidateReason
import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LayoutOptions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * 契约边界：取消、硬预算、`built_from`、缓存键、按 system 失效。
 *
 * 其中「按 system 失效」是**实现扩展**：契约的 `invalidate(reason)` 只带原因，没有行号，
 * 已经写进交接单作为契约缺口（局部重绘 0.51 ms 要靠行级脏集才有意义）。
 */
class LayoutContractEdgeTest {

    @Test
    fun cancelled_build_throws_and_does_not_return_partial_result() {
        val score = simpleScore(4)
        val engine = ScoreLayoutEngine()
        assertFailsWith<ContractCancelledException> {
            engine.build(
                score = score,
                timeline = timelineOf(score),
                fingering = emptyFingering(score.score_revision),
                vp = portraitViewport(),
                mode = LayoutMode.PAGE,
                opts = LayoutOptions(cancellation = CancellationToken { true }),
            )
        }
    }

    @Test
    fun zero_budget_throws_budget_exceeded() {
        val score = simpleScore(4)
        assertFailsWith<BudgetExceededException> {
            buildLayout(score, opts = LayoutOptions(time_budget_ms = 0))
        }
    }

    @Test
    fun built_from_records_engine_font_and_requested_rules_version() {
        val withOverride = buildLayout(
            simpleScore(4),
            opts = LayoutOptions(rules_version = "layout-rules/test-9"),
        )
        assertEquals("layout-rules/test-9", withOverride.built_from.rules_version)
        // 0.2.0：反复段落由「按遍数展开」改为「按记谱顺序只印一遍」（RFC-2026-003）。
        // 0.3.0：加纵向避让（T-0301）——字形 y 与字形集合都可能变（极端拥挤时丢弃低优先级标记），
        // 语义变了就必须换版本号，缓存键才不会串。
        // 0.4.0：谱号占位/首列缩进 + 谱表外加线 + 谱表间隙 2 → 4 space（T-0303）——
        // x（首列）、y（低音区/加线）与字形集合（新增 ledger_line）都变了。
        // 0.5.0：新增标注密度四档（AnnotationLevel，ADR-044）——默认 FULL 输出不变，
        // 但字形集合随层级可变、layout_id 必须把层级算进缓存键。
        // 0.8.0：L-D2 最小横向宽度模型（MinWidthModel）——间距取下限
        // max(时间弹性间距, (minWidth[i]+minWidth[i+1])/2)；默认谱面几何不变。
        // 0.10.0：L-D6b 符干/符尾/符杠与空心符头。
        // 0.11.0：L-D6c 延音线/连音线弧（跨 system 时为行尾/行首半弧）。
        // 0.12.0：L-D6d 附点（Event.dots / 旧数据按时值推断）与宽度右包络。
        // 0.14.0：L-D6f 斜符杠（beam.text 携带斜率千分比；水平符杠仍 text=null）。
        // 0.15.0：L-D6g 装饰音独立列、小符头与斜杠（符干缩放）。
        // 0.16.0：L-D6h 纵向实测（按实际字形重算上/下留白与 staff↔tab gap）。
        // 0.17.0：L-D10 和弦相邻二度临时记号错开（左包络变大）。
        // 0.22.0：L-D6i 力度记号字形（六线谱下方，实测下留白）。
        // 0.23.0：L-D6j 调号/拍号系统前缀（首行/行首缩进与签名字形）。
        // 0.25.0：L-D6l 装饰音类型符尾/斜杠语义/缩放附点（契约 1.2.0）。
        // 0.26.0：L-D6m 时值映射扩到 128–1024 分（音符符尾/休止符字形）。
        // 0.27.0：L-D4 纯五线谱（NONE）不占六线谱竖向空间，按纯谱重排分页。
        // 0.28.0：L-D6c 补记 延音线/连音线弧参与纵向实测（撑高留白/gap，改分页）。
        // 0.29.0：L-D6c 补记二 同侧重叠弧错层（更长的弧增大拱高让开里面已放的弧）。
        // 0.31.0：L-D15 六线谱自身延音/连音弧与 H/P/sl. 技法字母（弧带）。
        // 0.32.0：L-D16 和弦名字形（MusicXML harmony；五线谱之上，锚 event_x）。
        assertEquals("layout-engine/0.32.0", withOverride.built_from.engine_version)
        assertEquals("smufl-bravura/1.0.0", withOverride.built_from.font_version)

        val default = buildLayout(simpleScore(4))
        assertEquals(LayoutRules.DEFAULT_RULES_VERSION, default.built_from.rules_version)
    }

    @Test
    fun layout_id_changes_whenever_the_cache_key_changes() {
        val score = simpleScore(10)
        val baseline = buildLayout(score)
        assertEquals(baseline.layout_id, buildLayout(score).layout_id, "同输入必须同 layout_id")

        // viewport 变 → 缓存键变
        assertNotEquals(
            baseline.layout_id,
            buildLayout(score, viewport = portraitViewport(width = 900.0)).layout_id,
        )
        // mode 变 → 缓存键变（PAGE 与 PERFORMANCE 的 x 相同，但分页不同）
        assertNotEquals(
            baseline.layout_id,
            buildLayout(score, mode = LayoutMode.PERFORMANCE).layout_id,
        )
        // 规则变（线距）→ 断行变 → layout_id 必须变
        assertNotEquals(
            baseline.layout_id,
            buildLayout(score, rules = LayoutRules(staff_space_mm = 2.88)).layout_id,
        )
        // score_revision 变 → 缓存键变
        val revised = simpleScore(10, scoreRevision = TEST_SCORE_REVISION + 1)
        assertNotEquals(baseline.layout_id, buildLayout(revised).layout_id)
    }

    @Test
    fun per_system_invalidation_targets_selected_rows_only() {
        val layout = buildLayout(simpleScore(60))
        assertTrue(layout.invalidated_system_indices.isEmpty())
        assertTrue(layout.is_valid)

        layout.invalidateSystems(InvalidateReason.EDIT, listOf(2))
        assertFalse(layout.is_valid)
        assertEquals(setOf(2), layout.invalidated_system_indices)
        assertTrue(layout.isSystemInvalidated(2))
        assertFalse(layout.isSystemInvalidated(0))

        // 坐标只在重建时变：标脏本身不改变任何旧坐标。
        val before = layout.eventX(8)
        layout.invalidateSystems(InvalidateReason.EDIT, listOf(0, 1))
        assertEquals(setOf(0, 1, 2), layout.invalidated_system_indices)
        assertEquals(before, layout.eventX(8))

        // 契约级 invalidate 没有行号 → 保守地全部标脏。
        layout.invalidate(InvalidateReason.VIEWPORT)
        assertEquals(layout.system_count, layout.invalidated_system_indices.size)

        assertFailsWith<IndexOutOfBoundsException> {
            layout.invalidateSystems(InvalidateReason.EDIT, listOf(layout.system_count))
        }
    }
}
