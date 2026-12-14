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
import com.guitarscore.contract.LinearTimeline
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
 * 全部谱面事件先折成**列**（同一小节、同一 onset 的事件，含和弦音与多声部同时发声）。
 * 一列只有一个 x，列内所有事件共享它。`event_x` 由列 x 展开而来，五线谱与六线谱
 * 读的是同一份数组；渲染层没有任何第二套坐标可算。
 *
 * - `eventX(li)` = 包含 li 的那个**谱面事件**在本行 `event_x` 里的那一项；
 * - 同一事件在 PAGE 与 PERFORMANCE 两种 mode 下 x 完全相同（断行与对齐只依赖可用宽，
 *   不依赖分页）；SPREAD 因为每页宽度减半，会得到另一套（合法的）x。
 *
 * # 二、排版按记谱顺序，不按演奏顺序（RFC-2026-003，契约硬约束）
 *
 * 遍历 `score.measures` 一次，**每个小节恰好印一次**；反复段落靠反复记号表示，
 * 不把同一段音乐印两遍（按遍数印会把 32 小节反复 5 次的曲子印成 160 小节）。
 * 因此：
 * - 列的 x 只由记谱结构（小节起点、onset、时值）决定，与遍数无关；
 * - [LinearTimeline] 不参与几何，只用来建「线性序号 → 谱面位置」的映射；
 * - 同一 `note_id` 的多遍映射到同一列，`eventX()` 对多遍返回同一个值；
 * - `linear_index_span` 记录本行印出的事件所覆盖的线性序号区间，**允许非连续**
 *   （一个 system 里既有第 1 遍的 m3、也有第 2 遍的 m4 时，中间那些序号在本行不出现）；
 * - `measure_span` 按记谱顺序推进，单行内 `from <= to`，相邻行不前移也不重叠——
 *   契约里「覆盖全部小节且不重叠」这一条现在自然成立（旧框架下它和有反复的谱面
 *   互斥，RFC-2026-003 消掉了这个冲突）。
 *
 * # 三、断行规则（细节在 [breakSystems]）
 *
 * 1. 一行只装完整小节：优先在「能装下的最后一条小节线」断；
 * 2. 延音链（`tie.tie_group_id`）跨过的边界不许断，跨小节延音线两端必然同行；
 *    连音线（`slur_ids`）不在此列 —— 制谱惯例允许它跨行（F-03 把两者分开）。
 * 3. 延音链把可断点封住时，**宁可让这一行溢出也不拆延音**；溢出会记录在
 *    system 的宽度里，留给渲染层裁切/告警。
 *
 * # 四、两端对齐（[positionColumns]）
 *
 * 自然间距 = 最小间距 + 弹性项（`sqrt(到下一个事件的四分音符数)`）。除最后一个
 * system 外，按比例把剩余宽度摊进间距，并强制最后一列精确落在右边界；最后一个
 * system 允许不满（契约允许「可选择不拉满」，也避免单行被拉成稀疏谱）。
 *
 * # 五、分页与竖屏行数（[LayoutRules] 的 2 space 弦距）
 *
 * 一个 system 的纵向内容是：五线谱 4 space + 间隙 2 space + 六线谱
 * 5 × [LayoutRules.tab_string_spacing_spaces] space = 16 space，加上下留白 5 space
 * 共 21 space。iPad Pro 13" 竖屏（1032×1376 逻辑 px，线距 1.50 mm ≈ 7.8 space px）：
 * 可用高 1282.4 px / 163.8 px ≈ **7.83 → 每页 7 行**。
 * 如果按五线谱的 1 space 弦距算（spike 明确说会压品位数字），则变成每页 10 行 ——
 * 这就是 spike「整页行数由 10 降到 7」在实现里的落点。
 *
 * # 六、纵向避让（T-0301，只改 y）
 *
 * 六线谱的品味数字/左手圈号/右手 pima 由同一根弦线上下的三块区域分走，弦距只有 2 space
 * 而文字盒高 1.3 space，相邻弦之间必然互相压。`GlyphFactory` 先按锚点发射草稿，再由
 * [VerticalAvoidance] 逐列分配：按七级优先级定序、取最近空位、不重叠；带外或超过
 * [LayoutRules.marker_max_displacement_spaces] 的标记按优先级丢弃并记进
 * `ScoreLayoutResult.avoidance`。**只改 y**：`event_x` 与「字形中心 = event_x」不受影响。
 *
 * 优先级、方向约定与算法依据全部写在 `VerticalAvoidance.kt` 的文件头 KDoc 里；
 * 本节只记它对整体几何的影响：标记不会越过最后一条五线谱线，也不会越过
 * `tab_bottom + system_padding_bottom_spaces`，所以 `SystemLayout` 的 y_top/y_bottom
 * 与分页行数（每页 7 行）都不变——避让不重新分页。
 *
 * # 七、性能（实测，2026-12-14，macOS 27.0.1 / arm64 / OpenJDK 21.0.2）
 *
 * 200 小节 × 4 事件 = 800 个线性事件的整曲谱面，`build` 全流程（摊平谱面 →
 * 分列 → 断行 → 两端对齐 → 分页 → 字形 → 纵向避让）。T-0301 加入避让后重测
 * （预热 3 次后取 7 次中位数，多轮）：
 *
 * - 线距 1.50 mm（竖屏整页，25 system / 4 页）：**1.42–2.40 ms**
 * - 切到 2.88 mm（50 system / 17 页）：**1.32–2.44 ms**
 * - 2.88 mm 演奏模式（一行一页，50 页）：**1.25–1.68 ms**
 * - 其中**纵向避让**（800 列 / 2400 个标记）：稳态 **0.138–0.147 ms**（独立预热 10 轮后
 *   取 9 轮中位数），首次进入（JIT 未编译）0.11–0.65 ms；**预算 5 ms → 余量 ≥34 倍**。
 * - 契约预算 200 ms（N-06），最慢 2.44 ms → 余量 **≥82 倍**。
 *
 * 区间而不是单点：本机同时跑着并行卡的 Gradle 构建，同一份代码安静时 1.3–1.5 ms
 * （与 T-0207 交接单记录的 1.38–1.50 ms 一致）、有竞争时 2.3–2.4 ms。不管哪一档，
 * 都离 200 ms 很远；避让本身的稳态值不受这个影响（0.14 ms 上下）。
 *
 * T-0207 那一版比「按演奏顺序展开」慢约 0.3 ms：多的是逐小节摊平、建「线性序号 → 列」
 * 映射、以及谱面事件要保留多遍的 `linear_indices`；单声部小节不重复排序
 * （`Measure.scheduledEvents`）是主要优化点。T-0301 的避让是逐列贪心（候选位置完备、
 * 每列 O(k²)，k = 本列标记数 ≤ 3 × 和弦音数），没有全局优化，也不需要。
 *
 * 数字由 `LayoutPerformanceTest` 每次跑测试时重新实测并打印，不是估的，也不是
 * 拿 spike 的渲染层数字顶替。测量命令：
 * `./gradlew :core:layout:jvmTest --tests '*LayoutPerformanceTest*'`。
 * 它不是渲染层那个「<0.01 ms 的重排」——spike §2.4 明说那 200 ms 预算几乎全在
 * 上游布局，本实现就是那份上游。
 *
 * # 八、已知限制（如实列出，不在本卡范围内）
 *
 * 1. 未做符干、符桁、连音线弧、临时记号、调号/拍号宽度；谱号只占位不画字形。
 * 3. 未画反复记号/一二房：排版只印一遍是对的，但页面上**还看不出哪里是反复**
 *    （没有 `|:` / `:|` 与房号）。反复记号的绘制属于渲染层（T-0306 视觉回归）。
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
        timeline: LinearTimeline,
        fingering: FingeringResult,
        vp: Viewport,
        mode: LayoutMode,
        opts: LayoutOptions,
    ): LayoutResult {
        val started = TimeSource.Monotonic.markNow()
        validatePreconditions(score, timeline, fingering, vp)
        opts.cancellation.throwIfCancelled(CONTRACT_NAME)

        // 1) 摊平 + 分列：列是「event_x 唯一」的物理载体。
        //    顺序是记谱顺序（遍历 score.measures 一次），timeline 只提供线性序号映射。
        val model = layoutModel(score, timeline, fingering)
        val columns = model.columns
        opts.cancellation.throwIfCancelled(CONTRACT_NAME)

        val spacing = SpacingModel(rules, score.ticks_per_quarter)
        val gaps = spacing.gaps(columns)
        val blocked = blockedBoundaries(columns)

        // 2) 页面几何 + 断行。
        val kind = mode.toKind()
        val geometry = PageGeometry.of(rules, vp.width_px, vp.height_px, kind, vp.orientation)
        val slices = breakSystems(columns, gaps, blocked, geometry.usable_width) {
            opts.cancellation.throwIfCancelled(CONTRACT_NAME)
        }
        applyMeasureCoverage(slices, score)

        // 3) 逐 system：对齐 → 纵向位置 → 字形 → 线性序号映射。
        val capacity = when (kind) {
            LayoutModeKind.PERFORMANCE -> 1
            else -> pageCapacity(geometry, rules)
        }
        val glyphFactory = GlyphFactory(rules)
        // 纵向避让的记账本（T-0301）：一次 build 一个，最后汇总进结果的 `avoidance`。
        val avoidanceLedger = AvoidanceLedger()
        val eventCount = timeline.events.size
        // linear_index → (system 下标, 该事件在本 system event_x 里的下标)
        val systemByLinearIndex = IntArray(eventCount) { UNMAPPED }
        val offsetByLinearIndex = IntArray(eventCount) { UNMAPPED }
        val systems = ArrayList<SystemLayout>(slices.size)
        var printedEventCount = 0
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

            // event_x 按**印出来的顺序**一项一个事件；同一列的事件共享列 x（F-04）。
            // 重复的段落只印一次，所以一项 event_x 可能对应多个线性序号。
            var offset = 0
            var spanFrom = Int.MAX_VALUE
            var spanTo = Int.MIN_VALUE
            val eventX = ArrayList<Double>(slice.column_count)
            for (columnOffset in 0 until slice.column_count) {
                val column = columns[slice.first_column + columnOffset]
                val x = xs[columnOffset]
                for (event in column.events) {
                    eventX.add(x)
                    for (linearIndex in event.linear_indices) {
                        systemByLinearIndex[linearIndex] = index
                        offsetByLinearIndex[linearIndex] = offset
                        spanFrom = minOf(spanFrom, linearIndex)
                        spanTo = maxOf(spanTo, linearIndex)
                    }
                    offset++
                }
            }
            printedEventCount += eventX.size

            // 本行连一个线性序号都没有（时间轴没覆盖到本行）：退化成 0..0，
            // 这样的行不会被 `eventX` 选中（event_count 里没有它的序号）。
            val span = if (spanTo >= spanFrom) {
                LinearSpan(from = spanFrom, to = spanTo)
            } else {
                LinearSpan(from = 0, to = 0)
            }

            val glyphs = glyphFactory.build(
                systemIndex = index,
                slice = slice,
                xs = xs,
                justified = justified,
                leftMargin = geometry.left_margin,
                rightEdge = geometry.right_edge,
                yTop = yTop,
                columns = columns,
                ledger = avoidanceLedger,
            )

            systems.add(
                SystemLayout(
                    system_index = index,
                    page_index = pageIndex,
                    measure_span = MeasureSpan(from = slice.measure_from, to = slice.measure_to),
                    linear_index_span = span,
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
            layout_id = buildLayoutId(score, timeline, vp, mode, builtFrom, systems, printedEventCount),
            score_revision = score.score_revision,
            viewport = vp,
            mode = mode,
            pages = pages,
            built_from = builtFrom,
            systems = systems.toList(),
            event_count = eventCount,
            systemByLinearIndex = systemByLinearIndex,
            offsetByLinearIndex = offsetByLinearIndex,
            columnByLinearIndex = model.columnByLinearIndex,
            build_elapsed_nanos = elapsed.inWholeNanoseconds,
            avoidance = avoidanceLedger.toReport(),
        )
    }

    // ── 前置条件 ───────────────────────────────────────────────────────────

    private fun validatePreconditions(
        score: Score,
        timeline: LinearTimeline,
        fingering: FingeringResult,
        vp: Viewport,
    ) {
        if (vp.width_px <= 0.0 || vp.height_px <= 0.0) {
            throw ContractPreconditionException(
                CONTRACT_NAME,
                "viewport must be positive, got ${vp.width_px} x ${vp.height_px}",
            )
        }
        // RFC-2026-002/003：时间轴与乐谱版本不一致必须拒绝，不得静默排版——否则会拿旧
        // 线性序号去配新乐谱，光标/高亮全错位，而且错得很安静。
        if (timeline.score_revision != score.score_revision) {
            throw ContractPreconditionException(
                CONTRACT_NAME,
                "stale timeline: score.score_revision=${score.score_revision} " +
                    "but timeline.score_revision=${timeline.score_revision}",
            )
        }
        if (score.score_revision != fingering.timeline_revision) {
            throw ContractPreconditionException(
                CONTRACT_NAME,
                "stale fingering: score.score_revision=${score.score_revision} " +
                    "but fingering.timeline_revision=${fingering.timeline_revision}",
            )
        }
        // LinearTimeline 的不变量：events[i].linear_index == i。实现用「线性序号做数组
        // 下标」建映射，破坏它就没法保证每个序号都有位置，所以宁可早退一个明确的错误，
        // 也不要把错位静默地画出来。
        timeline.events.forEachIndexed { position, event ->
            if (event.linear_index != position) {
                throw ContractPreconditionException(
                    CONTRACT_NAME,
                    "timeline.events[$position].linear_index=${event.linear_index}；" +
                        "LinearTimeline 要求线性序号 0 起连续",
                )
            }
        }
    }

    // ── 小节覆盖与分页 ──────────────────────────────────────────────────────

    /**
     * 让 system 的 `measure_span` 覆盖**全部**小节且不重叠（含没有事件的小节）。
     *
     * 排版按记谱顺序、断行只在小节线上发生，所以相邻 system 天然覆盖连续区间；
     * 这一步把「中间空小节」与「开头/结尾空小节」补进相邻 system，使
     * 「每个小节恰好出现一次」对空小节也成立。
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
     * 时间轴决定「线性序号 → 坐标」的映射，映射变了 `eventX` 的返回值就变了，
     * 所以时间轴也必须进哈希：`version / score_revision / total_ticks / events.size`
     * 以及每个事件的 `(score_measure_index, pass_number)`（展开的形状）。
     * 不哈希每个事件的 onset：坐标只由乐谱决定，onset 不改变任何输出（RFC-2026-003），
     * 哈希它只会让缓存白白失效。
     *
     * 用 FNV-1a 而不是 `hashCode()`：跨平台、跨版本都必须可复现，不能被 String 实现的
     * 细节绑架。
     */
    private fun buildLayoutId(
        score: Score,
        timeline: LinearTimeline,
        vp: Viewport,
        mode: LayoutMode,
        builtFrom: BuiltFrom,
        systems: List<SystemLayout>,
        printedEventCount: Int,
    ): String {
        val hash = StableHash64()
        hash.add(score.score_id)
        hash.add(score.score_revision)
        hash.add(timeline.version)
        hash.add(timeline.score_revision)
        hash.add(timeline.total_ticks)
        hash.add(timeline.events.size)
        for (event in timeline.events) {
            hash.add(event.score_measure_index)
            hash.add(event.pass_number)
        }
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
        hash.add(rules.marker_max_displacement_spaces)
        hash.add(printedEventCount)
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
        const val CONTRACT_NAME: String = LAYOUT_CONTRACT_NAME

        const val ENGINE_VERSION: String = "layout-engine/0.3.0"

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
