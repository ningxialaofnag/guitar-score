package com.guitarscore.core.layout

import com.guitarscore.contract.BudgetExceededException
import com.guitarscore.contract.BuiltFrom
import com.guitarscore.contract.ContractPreconditionException
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.LayoutEngine
import com.guitarscore.contract.LayoutMode
import com.guitarscore.contract.LayoutOptions
import com.guitarscore.contract.LayoutResult
import com.guitarscore.contract.LinearSpan
import com.guitarscore.contract.MODEL_VERSION
import com.guitarscore.contract.MeasureSpan
import com.guitarscore.contract.PageBreak
import com.guitarscore.contract.PageBreakKind
import com.guitarscore.contract.PageLayout
import com.guitarscore.contract.Score
import com.guitarscore.contract.SystemLayout
import com.guitarscore.contract.Viewport
import com.guitarscore.contract.throwIfCancelled
import kotlin.time.TimeSource

/**
 * T-0207 排版骨架：[LayoutEngine] 的第一版实现。
 *
 * 目标不是「好看的谱」，而是把后面所有卡片都要依赖的结构立住：
 * **一行怎么分、x 从哪里来、取一行时坐标不变、失效粒度按行。**
 *
 * # 一、横向坐标只有一个来源（F-04 / 契约 H5）
 *
 * 全部事件先折成**列**（同一小节、同一 onset 的事件，含和弦音与多声部同时发声）。
 * 一列只有一个 x，列内所有事件共享它。`event_x` 由列 x 展开而来，五线谱与六线谱
 * 读的是同一份数组；渲染层没有任何第二套坐标可算。
 *
 * - `eventX(li)` = 包含 li 的 system 的 `event_x[li - span.from]`，逐位相等（不是近似）；
 * - 同一事件在 PAGE 与 PERFORMANCE 两种 mode 下 x 完全相同（断行与对齐只依赖可用宽，
 *   不依赖分页）；SPREAD 因为每页宽度减半，会得到另一套（合法的）x。
 *
 * # 二、断行规则（细节在 [breakSystems]）
 *
 * 1. 一行只装完整小节：优先在「能装下的最后一条小节线」断；
 * 2. 延音链（`tie.tie_group_id`）跨过的边界不许断，跨小节延音线两端必然同行；
 *    连音线（`slur_ids`）不在此列 —— 制谱惯例允许它跨行（F-03 把两者分开）。
 * 3. 延音链把可断点封住时，**宁可让这一行溢出也不拆延音**；溢出会记录在
 *    system 的宽度里，留给渲染层裁切/告警。
 *
 * # 三、两端对齐（[positionColumns]）
 *
 * 自然间距 = 最小间距 + 弹性项（`sqrt(到下一个事件的四分音符数)`）。除最后一个
 * system 外，按比例把剩余宽度摊进间距，并强制最后一列精确落在右边界；最后一个
 * system 允许不满（契约允许「可选择不拉满」，也避免单行被拉成稀疏谱）。
 *
 * # 四、分页与竖屏行数（[LayoutRules] 的 2 space 弦距）
 *
 * 一个 system 的纵向内容是：五线谱 4 space + 间隙 2 space + 六线谱
 * 5 × [LayoutRules.tab_string_spacing_spaces] space = 16 space，加上下留白 5 space
 * 共 21 space。iPad Pro 13" 竖屏（1032×1376 逻辑 px，线距 1.50 mm ≈ 7.8 space px）：
 * 可用高 1282.4 px / 163.8 px ≈ **7.83 → 每页 7 行**。
 * 如果按五线谱的 1 space 弦距算（spike 明确说会压品位数字），则变成每页 10 行 ——
 * 这就是 spike「整页行数由 10 降到 7」在实现里的落点。
 *
 * # 五、性能（实测，2026-12-14，macOS 27.0.1 / arm64 / OpenJDK 21.0.2）
 *
 * 200 小节 × 4 事件 = 800 事件的整曲谱面，`build` 全流程（摊平 → 分列 → 断行 →
 * 两端对齐 → 分页 → 字形）实测（预热 3 次后取 7 次中位数）：
 *
 * - 线距 1.50 mm（竖屏整页，25 system / 4 页）：**0.82–0.99 ms**
 * - 切到 2.88 mm（50 system / 17 页）：**0.82–1.00 ms**
 * - 2.88 mm 演奏模式（一行一页，50 页）：**0.85–0.94 ms**
 * - 预算 200 ms（N-06）；最慢一次 1.00 ms，余量仍 **≥195 倍**。
 *
 * 区间是同一台机器上多轮（每轮 7 次取中位数）的实测范围，抖动来自共享机器负载，
 * 不是算法的不确定性（同输入 `layout_id` 与坐标逐位相等，见幂等断言）。
 *
 * 测量命令：`./gradlew :core:layout:jvmTest --tests '*LayoutPerformanceTest*'`。
 * 数字由 `LayoutPerformanceTest` 每次跑测试时重新实测并打印，不是估的，也不是
 * 拿 spike 的渲染层数字顶替。
 * 它不是渲染层那个「<0.01 ms 的重排」——spike §2.4 明说那 200 ms 预算几乎全在
 * 上游布局，本实现就是那份上游。
 *
 * # 六、已知限制（如实列出，不在本卡范围内）
 *
 * 1. **契约缺口：没有 `LinearTimeline` 入参。** 本实现的线性序号按「谱面顺序 +
 *    `(onset, voice, note_id)`」自行编号，等价于「没有反复的谱面」；有反复/跳转时
 *    与 A2 展开后的线性序号不一致。详见 [flattenScore] 的 KDoc。修法是 A0 走 RFC
 *    给 `build` 增加 timeline 参数（或让 `LayoutOptions` 携带编号表），**不要在排版
 *    里偷偷展开反复**。
 * 2. 未做纵向避让：左手圈号/右手字母可能与相邻弦线的数字碰撞（T-0301 的七级优先级）。
 * 3. 未做符干、符桁、连音线弧、临时记号、调号/拍号宽度；谱号只占位不画字形。
 * 4. 末行不拉满、慢速乐段不压缩（没有「宁可挤一点也不换行」的手工断行覆盖）。
 * 5. 断行不感知旋律/乐句；没有「避免连续 3 行在同一个位置换行」一类审美规则。
 * 6. `LayoutOptions.rules_version` 只作为缓存键标签记录进 `built_from`，**不切换规则**：
 *    几何永远来自构造 [ScoreLayoutEngine] 时传入的 [LayoutRules]。规则下发的注册表
 *    是后续卡片的事，这里不假装它已经存在。
 * 7. 契约的 `invalidate(reason)` 没有行号，因此它只能整页失效。按 system 的局部
 *    重绘（spike：单行 0.51 ms vs 整页 7.04 ms）需要一个带 system 集合的契约重载；
 *    在此之前实现里额外提供了 [ScoreLayoutResult.invalidateSystems]（消费方拿不到
 *    静态类型，需 RFC 扩展到 `LayoutResult`）。
 */
class ScoreLayoutEngine(
    /** 规则集。换线距（1.50 → 2.88 mm）就是换一个 [LayoutRules]，算法代码不动。 */
    val rules: LayoutRules = LayoutRules(),
) : LayoutEngine {

    override fun build(
        score: Score,
        fingering: FingeringResult,
        vp: Viewport,
        mode: LayoutMode,
        opts: LayoutOptions,
    ): LayoutResult {
        val started = TimeSource.Monotonic.markNow()
        validatePreconditions(score, fingering, vp)
        opts.cancellation.throwIfCancelled(CONTRACT_NAME)

        // 1) 摊平 + 分列：列是「event_x 唯一」的物理载体。
        val events = flattenScore(score, fingering)
        val columns = buildColumns(events)
        opts.cancellation.throwIfCancelled(CONTRACT_NAME)

        val measureStarts = score.measures.associate { it.measure_index to it.start_tick }
        val spacing = SpacingModel(rules, score.ticks_per_quarter)
        val gaps = spacing.gaps(columns, measureStarts)
        val blocked = blockedBoundaries(columns)

        // 2) 页面几何 + 断行。
        val kind = mode.toKind()
        val geometry = PageGeometry.of(rules, vp.width_px, vp.height_px, kind, vp.orientation)
        val slices = breakSystems(columns, gaps, blocked, geometry.usable_width) {
            opts.cancellation.throwIfCancelled(CONTRACT_NAME)
        }
        applyMeasureCoverage(slices, score)

        // 3) 逐 system：对齐 → 纵向位置 → 字形。
        val capacity = when (kind) {
            LayoutModeKind.PERFORMANCE -> 1
            else -> pageCapacity(geometry, rules)
        }
        val glyphFactory = GlyphFactory(rules)
        val systems = ArrayList<SystemLayout>(slices.size)
        for (index in slices.indices) {
            if (index % CANCEL_CHECK_INTERVAL == 0) {
                opts.cancellation.throwIfCancelled(CONTRACT_NAME)
            }
            val slice = slices[index]
            // 最后一个 system 不拉满；其余按比例拉满到右边界。
            val justified = index < slices.size - 1
            val xs = positionColumns(
                slice = slice,
                gaps = gaps,
                leftMargin = geometry.left_margin,
                usableWidth = geometry.usable_width,
                justify = justified,
            )

            val pageIndex: Int
            val slot: Int
            if (kind == LayoutModeKind.PERFORMANCE) {
                pageIndex = index
                slot = 0
            } else {
                pageIndex = index / capacity
                slot = index % capacity
            }
            val yTop = geometry.top_margin +
                rules.system_padding_top_spaces * rules.space_px +
                slot * rules.system_pitch_px
            val yBottom = yTop + rules.content_height_px

            val eventX = ArrayList<Double>(slice.column_count)
            for (offset in 0 until slice.column_count) {
                val column = columns[slice.first_column + offset]
                for (unused in column.events) {
                    // 同列所有事件共享同一个 x —— F-04 的实现点。
                    eventX.add(xs[offset])
                }
            }

            val firstEventIndex = columns[slice.first_column].events.first().linear_index
            val lastEventIndex = columns[slice.end_column - 1].events.last().linear_index

            val glyphs = glyphFactory.build(
                systemIndex = index,
                slice = slice,
                xs = xs,
                justified = justified,
                leftMargin = geometry.left_margin,
                rightEdge = geometry.right_edge,
                yTop = yTop,
                columns = columns,
            )

            systems.add(
                SystemLayout(
                    system_index = index,
                    page_index = pageIndex,
                    measure_span = MeasureSpan(from = slice.measure_from, to = slice.measure_to),
                    linear_index_span = LinearSpan(from = firstEventIndex, to = lastEventIndex),
                    y_top = yTop,
                    y_bottom = yBottom,
                    event_x = eventX.toList(),
                    glyphs = glyphs.toList(),
                ),
            )
        }

        // 4) 分页：页面本身只是 system 的分组 + 分页标记。
        val pages = buildPages(systems)

        val elapsed = started.elapsedNow()
        if (elapsed.inWholeNanoseconds > opts.time_budget_ms.toLong() * NANOS_PER_MILLI) {
            throw BudgetExceededException(
                contract = CONTRACT_NAME,
                budget_ms = opts.time_budget_ms,
                elapsed_ms = elapsed.inWholeMilliseconds,
            )
        }

        // `opts.rules_version` 目前只是缓存键标签：真正的几何来自构造时的 [rules]，
        // 还没有「按版本号装规则」的注册表（规则下发是后续卡片的事）。不谎称它生效，
        // 但必须记录调用方请求的版本，否则缓存会串。
        val builtFrom = BuiltFrom(
            engine_version = ENGINE_VERSION,
            font_version = FONT_VERSION,
            rules_version = opts.rules_version ?: rules.rules_version,
        )

        return ScoreLayoutResult(
            version = MODEL_VERSION,
            layout_id = buildLayoutId(score, vp, mode, builtFrom, systems, events.size),
            score_revision = score.score_revision,
            viewport = vp,
            mode = mode,
            pages = pages,
            built_from = builtFrom,
            systems = systems.toList(),
            event_count = events.size,
            build_elapsed_nanos = elapsed.inWholeNanoseconds,
        )
    }

    // ── 前置条件 ───────────────────────────────────────────────────────────

    private fun validatePreconditions(
        score: Score,
        fingering: FingeringResult,
        vp: Viewport,
    ) {
        if (vp.width_px <= 0.0 || vp.height_px <= 0.0) {
            throw ContractPreconditionException(
                CONTRACT_NAME,
                "viewport must be positive, got ${vp.width_px} x ${vp.height_px}",
            )
        }
        if (score.score_revision != fingering.timeline_revision) {
            throw ContractPreconditionException(
                CONTRACT_NAME,
                "stale fingering: score.score_revision=${score.score_revision} " +
                    "but fingering.timeline_revision=${fingering.timeline_revision}",
            )
        }
    }

    // ── 小节覆盖与分页 ──────────────────────────────────────────────────────

    /**
     * 让 system 的 `measure_span` 覆盖**全部**小节且不重叠（含没有事件的小节）。
     *
     * 断行只在小节线上发生，所以每个 system 天然覆盖连续区间；这一步把「中间空小节」
     * 与「开头/结尾空小节」补进相邻 system。契约的后置条件因此对空小节也成立。
     */
    private fun applyMeasureCoverage(slices: List<SystemSlice>, score: Score) {
        if (slices.isEmpty() || score.measures.isEmpty()) return

        slices.first().measure_from = score.measures.first().measure_index
        for (index in 0 until slices.size - 1) {
            val nextFrom = slices[index + 1].measure_from
            val candidate = nextFrom - 1
            if (candidate >= slices[index].measure_from) {
                slices[index].measure_to = candidate
            }
        }
        slices.last().measure_to = score.measures.last().measure_index
    }

    private fun buildPages(systems: List<SystemLayout>): List<PageLayout> {
        if (systems.isEmpty()) {
            // 空谱（0 小节或 0 事件）：仍返回一页空页，满足 schema pages.minItems = 1。
            return listOf(PageLayout(page_index = 0, systems = emptyList(), page_breaks = emptyList()))
        }

        val pageOrder = ArrayList<Int>()
        val systemsByPage = LinkedHashMap<Int, MutableList<SystemLayout>>()
        for (system in systems) {
            val container = systemsByPage.getOrPut(system.page_index) {
                pageOrder.add(system.page_index)
                ArrayList()
            }
            container.add(system)
        }

        val pages = ArrayList<PageLayout>(pageOrder.size)
        pageOrder.forEachIndexed { orderIndex, pageIndex ->
            val pageSystems = systemsByPage.getValue(pageIndex)
            val breaks = if (orderIndex < pageOrder.size - 1) {
                // 分页是「排版算出来的」，不是作者写的，所以记 HARD；
                // 作者强制分页（PageBreakKind 的另一路）留给后续卡片。
                listOf(
                    PageBreak(
                        after_system_index = pageSystems.last().system_index,
                        kind = PageBreakKind.HARD,
                    ),
                )
            } else {
                emptyList()
            }
            pages.add(
                PageLayout(
                    page_index = pageIndex,
                    systems = pageSystems.toList(),
                    page_breaks = breaks,
                ),
            )
        }
        return pages
    }

    // ── layout_id ──────────────────────────────────────────────────────────

    /**
     * 稳定的 `layout_id`：缓存键至少要含 score_revision + viewport + mode + rules_version
     * （契约 §5）。这里把「实际产出」也一起哈希进去——断行/分页一变，id 必变。
     *
     * 用 FNV-1a 而不是 `hashCode()`：跨平台、跨版本都必须可复现，不能被 String 实现的
     * 细节绑架。
     */
    private fun buildLayoutId(
        score: Score,
        vp: Viewport,
        mode: LayoutMode,
        builtFrom: BuiltFrom,
        systems: List<SystemLayout>,
        eventCount: Int,
    ): String {
        val hash = StableHash64()
        hash.add(score.score_id)
        hash.add(score.score_revision)
        hash.add(vp.width_px)
        hash.add(vp.height_px)
        hash.add(vp.orientation.wire)
        hash.add(vp.scale)
        hash.add(mode.wire)
        hash.add(builtFrom.engine_version)
        hash.add(builtFrom.font_version)
        hash.add(builtFrom.rules_version)
        hash.add(rules.staff_space_mm)
        hash.add(rules.px_per_mm)
        hash.add(rules.tab_string_spacing_spaces)
        hash.add(eventCount)
        for (system in systems) {
            hash.add(system.system_index)
            hash.add(system.page_index)
            hash.add(system.measure_span.from)
            hash.add(system.measure_span.to)
            hash.add(system.linear_index_span.from)
            hash.add(system.linear_index_span.to)
            system.event_x.forEach { hash.add(it) }
            hash.add(system.glyphs.size)
        }
        return "layout-${hash.hex()}"
    }

    internal companion object {
        /** 契约里的 `contract` 名，出现在异常信息里。 */
        const val CONTRACT_NAME: String = "build"

        const val ENGINE_VERSION: String = "layout-engine/0.1.0"

        /** SMuFL 字体版本占位；字体字节由平台侧注入，排版只记版本用于复现。 */
        const val FONT_VERSION: String = "smufl-bravura/1.0.0"

        private const val NANOS_PER_MILLI: Long = 1_000_000L
    }
}

/**
 * 极小的确定性哈希（FNV-1a 64 位）。跨平台一致，不依赖 `String.hashCode`。
 *
 * 只用于 `layout_id`，不参与任何几何计算。
 */
internal class StableHash64 {
    private var hash: Long = 0xcbf29ce484222325uL.toLong()

    fun add(value: Long) {
        var remaining = value
        repeat(8) {
            hash = (hash xor (remaining and 0xFFL)) * FNV_PRIME
            remaining = remaining ushr 8
        }
    }

    fun add(value: Int) = add(value.toLong())

    fun add(value: Double) = add(value.toBits())

    fun add(value: String) {
        add(value.length)
        for (char in value) add(char.code)
    }

    fun hex(): String = hash.toULong().toString(16).padStart(16, '0')

    private companion object {
        const val FNV_PRIME: Long = 0x100000001b3L
    }
}
