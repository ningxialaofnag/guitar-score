package com.guitarscore.core.layout

import com.guitarscore.contract.BudgetExceededException
import com.guitarscore.contract.BuiltFrom
import com.guitarscore.contract.ContractPreconditionException
import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.Glyph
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
 * # 五、分页与竖屏行数（[LayoutRules] 的 2 space 弦距 + 4 space 谱表间隙）
 *
 * 一个 system 的纵向内容是：五线谱 4 space + 间隙 4 space（T-0303 由 2 提到 4，
 * 给低音区的 2 条加线留位置）+ 六线谱 5 × [LayoutRules.tab_string_spacing_spaces] space
 * = 18 space，加上下留白 5 space 共 23 space。iPad Pro 13" 竖屏（1032×1376 逻辑 px，
 * 线距 1.50 mm ≈ 7.8 space px）：
 * 可用高 1282.4 px / 179.4 px ≈ **7.15 → 每页 7 行**（与 T-0303 之前同为 7 行；见
 * `LayoutPageTest` 的重算）。L-D8 起含「低音区符头 + 左手圈号」的行会按
 * [VerticalSpacing] 自适应加高 staff↔tab gap，这些行的 pitch 变大；分页改成按每行
 * 实际 pitch 顺序装填，因此可能比 7 行少（`VerticalZonesTest.adaptive_gap_repaginates...`）。
 * 没有圈号或没有低音区的普通行仍保持 23 space 的默认 pitch；L-D6h 起，符干/符杠/加线
 * 等实际越过固定留白/间距的行也会按实测撑高（见 §五之三）。
 * 如果按五线谱的 1 space 弦距算（spike 明确说会压品位数字），则变成每页 9 行 ——
 * 这就是 spike「整页行数被弦距压掉」在实现里的落点。
 *
 * 横向同理：每个 system 首列之前要让出 `system_indent_spaces`（谱号占位，
 * [LayoutRules.system_indent_spaces]），所以「一行放几个小节」按 `usable_width − indent`
 * 算。1.50 mm 下 8 小节/行（25 system）不变；2.88 mm 下由 4 小节/行降为 3 小节/行
 * （200 小节 → 67 system / 23 页，`LayoutPerformanceTest` 每次重测并打印）。
 * 这不是回归：旧值能放下 4 小节，是因为首列音符**压在谱号上**（§6.7a 的 bug）。
 *
 * # 五之二、谱号占位与谱表外加线（T-0303）
 *
 * - **首列让过谱号**：`clef.x = 左边界 + clef_inset_spaces`，谱号占位宽 2.8 space
 *   （覆盖 Bravura 墨迹 2.68 space），首列中心在 `左边界 + system_indent_spaces`
 *   （0.3 + 2.8 + 1.2 = 4.3 space）。谱线仍从页面左边界画起；可放音符的宽度相应扣掉
 *   indent。见 [LayoutRules.system_indent_spaces] 与 `LayoutStructureTest`。
 * - **加线**（`GlyphFactory.emitLedgerLines`）：谱表外的音按半 space 线位补 `ledger_line`
 *   字形（第 1 级、不可移动）；`staff_to_tab_gap_spaces = 4` 保证 2 条加线的低音区不
 *   压到六线谱首线。
 *
 * # 五之三、逐行纵向实测（L-D6h，2026-12-16）
 *
 * 上/下留白（`system_padding_top_spaces` / `_bottom_spaces`）与 staff↔tab 间距都不再是
 * 固定值：`ScoreLayoutEngine.build` 分两阶段（3a 测量 / 3b 生成）。3a 先用 `yTop=0`、
 * 完整标注层 FULL 生成一次本行字形，`SystemVerticalExtents.measure` 量出本行实际
 * 最高/最低字形与每列五线谱侧越过末线的最低点（含符干、符杠、符尾、加线、把位号、
 * 装饰音、休止符；符杠按几何覆盖归列），再算出只增不减的上留白、下留白与 gap，
 * 并按本行实际 pitch 分页；3b 再用最终 `yTop` 与真实标注层级正式生成字形与 `eventX`。
 * 测量固定用 FULL、TAB 标记按完整指法数据计数，因此切换标注层级不改变行高/分页
 * （L-D5 稳定性）。没有越界的普通行几何逐位不变（视觉 16/16 0 px）。
 * 延音线/连音线弧仍在全部 system 生成后追加，但 L-D6c 补记起在测量阶段先按
 * `staff_top=0` 预生成同一套弧，让弧盒参与上/下留白与逐列 gap 实测（只增不减）；
 * 最终弧的 y 相对谱表不变，跨行中间的整行弧按横向覆盖归列（见 `route-arcs.md`）。
 *
 * # 五之四、纯五线谱重排（L-D4，2026-12-16）
 *
 * `AnnotationLevel.NONE` 只留五线谱：系统内容高是五线谱的 4 space，不再加上
 * `staff_to_tab_gap_spaces` 与六线谱的 10 space 空白，分页按纯谱内容高重新装填
 * （`LayoutRules.contentHeightSpaces(annotation)`）。测量阶段改用 NONE 字形，只量
 * 五线谱侧（符头/符干/符杠/加线/休止/调号拍号）与力度；力度在纯谱下改排在五线谱
 * 下方（`GlyphFactory` 按 `annotation.showsTab` 选锚点），下越界按五线谱末线量。
 * 横向断行、`event_x` 与 system 数不变；只有 NONE 与其余三档之间分页/行高不同，
 * FULL/PERFORMANCE/MINIMAL 之间仍逐位一致。
 *
 * # 六、纵向避让（T-0301，只改 y）
 *
 * 六线谱的品位数字/左手圈号/右手 pima 由 `ABOVE_TAB` / `TAB` 两区避让，
 * L-D14 起 TAB 自身节奏直接挂在 `BELOW_TAB`（不参与避让）。`GlyphFactory` 先按锚点
 * 发射草稿，再由 [VerticalAvoidance] 逐列
 * 分配：按七级优先级定序、取最近空位、不重叠；区外或超过
 * [LayoutRules.marker_max_displacement_spaces] 的标记按优先级丢弃并记进
 * `ScoreLayoutResult.avoidance`。**只改 y**：`event_x` 与「字形中心 = event_x」不受影响。
 *
 * 优先级、方向约定与算法依据全部写在 `VerticalAvoidance.kt` 的文件头 KDoc 里；
 * 本节只记它对整体几何的影响：圈号与 pima 都在首线之上，所以标记不会越过最后一条
 * 五线谱线；TAB 节奏在六线谱下方，由实测字形撑高 system 下留白。
 * **L-D8 起 y_top/y_bottom 不再固定**：`VerticalSpacing` 会在低音区 + 圈号时加高本行
 * gap，分页按实际 pitch 顺序装填（见上节与 `LayoutRules.staff_to_tab_gap_spaces` 的
 * 注释）。没有这类内容的行与 T-0303 时的几何完全一致。
 *
 * # 七、性能（实测，2026-12-14，macOS 27.0.1 / arm64 / OpenJDK 21.0.2）
 *
 * 200 小节 × 4 事件 = 800 个线性事件的整曲谱面，`build` 全流程（摊平谱面 →
 * 分列 → 断行 → 两端对齐 → 分页 → 字形 → 纵向避让）。T-0301 加入避让后重测
 * （预热 3 次后取 7 次中位数，多轮）：
 *
 * - 线距 1.50 mm（竖屏整页，25 system / 4 页）：**1.4–2.1 ms**
 * - 切到 2.88 mm（67 system / 23 页，T-0303 前是 50/17 —— 见 §五的横向说明）：
 *   **1.3–1.9 ms**
 * - 2.88 mm 演奏模式（一行一页，67 页）：**1.2–1.5 ms**
 * - 其中**纵向避让**（800 列 / 2400 个标记，带加线/符头障碍）：稳态
 *   **0.13–0.24 ms**（独立预热 10 轮后取 9 轮中位数），**预算 5 ms → 余量 ≥20 倍**。
 * - 契约预算 200 ms（N-06），最慢 2.1 ms → 余量 **≥95 倍**。
 *
 * 区间而不是单点：本机同时跑着并行卡的 Gradle 构建，同一份代码安静时 1.3–1.5 ms
 * （与 T-0207 交接单记录的 1.38–1.50 ms 一致）、有竞争时 2.0–2.1 ms。不管哪一档，
 * 都离 200 ms 很远；避让本身的稳态值不受这个影响（0.13–0.24 ms）。
 *
 * L-D6b 加入节奏字形后，同一 `LayoutPerformanceTest` 在安静环境测得 1.50 mm
 * **3.4 ms**、2.88 mm **3.0 ms**、演奏模式 **2.3 ms**（`RhythmPlan` 按全局列只
 * 算一次、所有 system 复用；若每个 system 重算会到 ~9 ms）。仍远低于 200 ms 预算。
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
 * 1. 未做附点、连音线弧、调号/拍号宽度；谱号只占位不画字形。临时记号已由 L-D6a
 *    补上，符干/符尾/符杠与空心符头已由 L-D6b 补上（斜符杠由 L-D6f、休止符时值
 *    由 L-D6e、装饰音小符头/符干/斜杠由 L-D6g 补上；L-D6h 起上/下留白与 staff↔tab gap
 *    按本行实际字形实测，只增不减（见下方 §五之三；`SystemVerticalExtents`）；
 *    符杠缺口仍未做）。力度记号已由 L-D6i 补上（`dynamic` 字形在六线谱下方，实测下留白）；
 *    调号/拍号仍未画。
 * 2. 谱表外加线只覆盖「音高需要的横线」，还没有 8va 括号。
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
    /**
     * 标注密度（路线 §7.2；ADR-044）。只决定**发射哪些字形**（六线谱弦线/品位数字/圈号/
     * pima），不参与列、x、断行、分页与 system 几何；默认 [AnnotationLevel.FULL] 与
     * 平台接入前的产品输出逐字形相同。
     */
    val annotation: AnnotationLevel = AnnotationLevel.FULL,
    /**
     * 识别导入按原谱页拆分后重新合并的曲子：这些小节必须是新一页的第一小节。
     * 默认空集，不影响普通 MusicXML 已有的自动分页。空页（该小节没有列）用
     * 「第一列 measure_index ≥ 断点」定位，仍能从一个确定的 system 起页。
     */
    val pageBreakBeforeMeasures: Set<Int> = emptySet(),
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

        // L-D6b：节奏计划只依赖全局列与规则，按一次算好给所有 system 的 GlyphFactory；
        // 每个 system 重算会随着行数线性放大（200 小节实测从 ~2 ms 涨到 ~9 ms）。
        // L-D11：同一份计划也交给间距模型，符尾宽度按声部判断。
        val rhythmPlan = RhythmPlan(columns, rules, score.ticks_per_quarter)
        val spacing = SpacingModel(rules, score.ticks_per_quarter, rhythmPlan)
        val gaps = spacing.gaps(columns)
        // L-D6j：调号/拍号。先算出所有签名与间距下限（小节中途的签名变化需要在
        // 该小节线前留出签名组宽度，取间距下限而不是新造第二套 x 来源）。
        val signatures = SignatureContext(score, rules)
        applySignatureGapFloors(columns, gaps, signatures, rhythmPlan, score.ticks_per_quarter)
        val blocked = blockedBoundaries(columns, score.ticks_per_quarter)

        // 2) 页面几何 + 断行。
        val kind = mode.toKind()
        val geometry = PageGeometry.of(rules, vp.width_px, vp.height_px, kind, vp.orientation)
        // 谱号占住 system 首列之前的横向空间（T-0303）：首列中心 = 左边界 + indent，
        // 可放音符的宽度相应减少，否则首列的符头左半会挂到谱线外、右半压住谱号。
        // L-D6a：只要谱面含临时记号，首列就可能是带临时记号的列，其左包络比符头半宽更宽；
        // 全曲统一多让出「临时记号左包络 − 谱号到首列的间隙」（默认 0.49 space），保证
        // 首列临时记号不压谱号盒。保守做法换来实现简单，无临时记号的谱面几何不变。
        val accidentalReserve = accidentalClefReserveSpaces(columns)
        // L-D6j：断行预算按全曲最大行首签名预留（哪一个小节会成为行首要断行后才知道），
        // 每个 system 生成时再按本行行首实际签名取较小的缩进；行尾仍贴同一右边界。
        val maxIndentSpaces = rules.system_indent_spaces + accidentalReserve +
            signatures.maxStartReserveSpaces()
        val breakIndentPx = maxIndentSpaces * rules.space_px
        val contentWidth = (geometry.usable_width - breakIndentPx).coerceAtLeast(rules.space_px)
        val contentRight = geometry.left_margin + geometry.usable_width
        val automaticSlices = breakSystems(columns, gaps, blocked, contentWidth, rules.max_measures_per_system) {
            opts.cancellation.throwIfCancelled(CONTRACT_NAME)
        }
        val pageBreakColumns: Set<Int> = if (kind == LayoutModeKind.PAGE && pageBreakBeforeMeasures.isNotEmpty()) {
            pageBreakBeforeMeasures.mapNotNull { mark ->
                columns.indexOfFirst { it.measure_index >= mark }.takeIf { it >= 0 }
            }.toSet()
        } else {
            emptySet()
        }
        val slices = splitSlicesAtPageBreaks(automaticSlices, columns, pageBreakColumns)
        applyMeasureCoverage(slices, score)

        // 3) 逐 system：对齐 → 纵向位置 → 字形 → 线性序号映射。
        //
        // L-D8 起每个 system 的 staff↔tab 间距可以不同（低音区 + 左手圈号时按路线 §7.4
        // 「拉开两谱表之间的距离」自动加高）。因此分页改成按实际高度顺序装填，不再假设
        // 所有 system 共用同一个 system_pitch / capacity。默认几何下结果与旧的
        // `index / capacity` 完全一致（同 pitch 的贪心装填）。PERFORMANCE 仍是一行一页。
        val pageAvailablePx = geometry.page_height - 2.0 * geometry.top_margin
        var currentPage = 0
        var pageUsedPx = 0.0
        val eventCount = timeline.events.size
        // linear_index → (system 下标, 该事件在本 system event_x 里的下标)
        val systemByLinearIndex = IntArray(eventCount) { UNMAPPED }
        val offsetByLinearIndex = IntArray(eventCount) { UNMAPPED }
        val systemList = ArrayList<SystemLayout>(slices.size)
        // L-D6c：延音线/连音线弧要连到两端符头，连音线还允许跨 system。先把每个
        // 音符的页面位置收集起来，等全部 system 生成后再按行追加弧字形。
        val arcAnchors = HashMap<String, ArcNoteAnchor>()
        val arcSystemGeometries = ArrayList<ArcSystemGeometry>(slices.size)
        // L-D15：六线谱弧自己的锚点与系统几何（首线 y 为 staffTop）。
        val tabArcAnchors = HashMap<String, ArcNoteAnchor>()
        val tabArcSystemGeometries = ArrayList<ArcSystemGeometry>(slices.size)
        var printedEventCount = 0

        // ── 3a) L-D6h 纵向实测：量出每行真正的上下需求，再决定分页与 yTop。 ──
        //
        // 为什么不能沿用固定留白：L-D8 只按「低音区符头 + 左手圈号」算 staff↔tab gap，
        // 上/下留白一直是 3.0 / 2.0 space。而符干、符杠（L-D6b/L-D6f）、装饰音（L-D6g）、
        // 把位号（L-D9）与加线实际画出来可能比这更高/更低——极端高音的斜符杠会进入相邻
        // system 的空间，下符干/混合和弦会压到 ABOVE_TAB 的圈号或六线谱首线。
        //
        // 做法：先用「临时 yTop = 0 + 完整标注层 FULL」生成一次本行字形，量出实际
        // 最小/最大 y 与五线谱侧越过末线的最低点，得到只增不减的上留白、下留白和 gap；
        // 再用这些规则分页（本行 pitch 会变大），最后用最终 yTop 正式生成字形。
        // 用 FULL 测量而不是实际 annotation，是为了让切换标注层级不改变行高/分页
        // （L-D5 的稳定性）；TAB 侧标记的数量/保留也按完整指法数据算，与 L-D8 一致。
        val measurements = ArrayList<SystemMeasurement>(slices.size)
        // L-D4 纯五线谱重排：NONE 只留五线谱，不占六线谱的间隙与弦线高度。
        // 其余三档仍按完整双谱表测量与分页，所以 FULL/PERFORMANCE/MINIMAL 之间
        // 行高、分页与 event_x 仍逐位一致（L-D5 稳定性）。
        val pureStaff = !annotation.showsTab
        // A-2 仅六线谱：只量六线谱侧字形，行高按六线谱高度（不含五线谱与中间 gap）。
        val pureTab = !annotation.showsStaff
        val measureAnnotation = when {
            pureStaff -> AnnotationLevel.NONE
            pureTab -> AnnotationLevel.TAB_ONLY
            else -> AnnotationLevel.FULL
        }
        // 把位号（L-D9）：状态跨 system 保留，只在物理把位变化处产出（ADR-045）。
        // 在测量阶段按行依次调用一次，结果同时用于正式生成，避免推进两次状态。
        val positionLabelPlanner = PositionLabelPlanner()
        // L-D6c 补记：弧在 3b 才按最终 yTop 追加。这里先以每行 staff_top=0 预生成
        // 同一套弧，让弧参与纵向实测；弧相对谱表的高度不依赖分页，所以预生成量到的
        // 上/下越界与最终弧一致。
        val measureArcAnchors = HashMap<String, ArcNoteAnchor>()
        val measureArcGeometries = ArrayList<ArcSystemGeometry>(slices.size)
        // 没有弧的谱面（绝大多数）不走预生成：弧锚点收集与第二次字形表构建都省掉，
        // 性能用例的 800 事件谱面保持原耗时。
        val allArcLinks = arcLinks(columns, score)
        val hasArcLinks = allArcLinks.isNotEmpty()
        // L-D15：六线谱上方自己的弧带。只在本行确有 TAB 弧时预留；TAB 全隐藏
        // （NONE）时不参与，保持纯五线谱重排。带高在 gap/实测/生成三处同一口径。
        val tabArcLanes = if (hasArcLinks && annotation.showsTab) {
            tabArcLaneSpacesBySystem(slices, columns, allArcLinks, rules)
        } else {
            DoubleArray(slices.size)
        }
        for (index in slices.indices) {
            if (index % CANCEL_CHECK_INTERVAL == 0) {
                opts.cancellation.throwIfCancelled(CONTRACT_NAME)
            }
            val slice = slices[index]
            // 最后一个 system 默认不拉满；其余按比例拉满到右边界。
            // R6：READING 规则允许最后一行也拉满，但至少 2 个小节才拉（一个小节硬拉满太稀）。
            val isLast = index == slices.size - 1
            val lastMeasures = slice.measure_to - slice.measure_from + 1
            val justified = !isLast || (rules.justify_last_system && lastMeasures >= 2)
            // L-D6j：本行行首实际要画的调号/拍号决定本行缩进与可用宽（没有签名的行
            // 不浪费空间；断行预算已按全曲最大签名宽度留好，所以不会放不下）。
            val systemSignatures = systemSignaturesFor(signatures, slice, columns)
            val indentSpaces = rules.system_indent_spaces + accidentalReserve +
                signatures.startReserveSpaces(slice.measure_from)
            val systemLeft = geometry.left_margin + indentSpaces * rules.space_px
            val systemWidth = (geometry.usable_width - indentSpaces * rules.space_px)
                .coerceAtLeast(rules.space_px)
            // R6：对齐行在收尾小节线前预留 trailing 空间，免得最后一列的品位数字被小节线压住。
            val columnSpanWidth = if (justified && rules.justified_trailing_gap) {
                (systemWidth - rules.trailing_barline_spaces * rules.space_px)
                    .coerceAtLeast(rules.space_px)
            } else {
                systemWidth
            }
            val xs = positionColumns(
                slice = slice,
                gaps = gaps,
                leftMargin = systemLeft,
                usableWidth = columnSpanWidth,
                justify = justified,
            )
            val tabArcLaneSpaces = if (pureStaff) 0.0 else tabArcLanes[index]

            // L-D8 纵向自适应：按本行所有列求出需要的 staff↔tab gap（只增不减）。
            // 纯五线谱没有六线谱侧标记，gap 不参与分页/几何；仍按规则原值保留，
            // 使 VerticalMapper 的 TAB 坐标（仅诊断/未用）稳定。
            val gapSpaces = if (pureStaff || pureTab) {
                rules.staff_to_tab_gap_spaces
            } else {
                VerticalSpacing.requiredStaffToTabGapSpaces(
                    rules = rules,
                    columns = columns,
                    firstColumn = slice.first_column,
                    columnCount = slice.column_count,
                    tabArcLaneSpaces = tabArcLaneSpaces,
                )
            }
            val baseRules = if (gapSpaces > rules.staff_to_tab_gap_spaces + 1e-9) {
                rules.copy(staff_to_tab_gap_spaces = gapSpaces)
            } else {
                rules
            }
            val positionLabels = positionLabelPlanner.plan(
                columns = columns,
                firstColumn = slice.first_column,
                columnCount = slice.column_count,
            )
            // 测量用一次性记账本：正式结果的 avoidance 汇总只来自 3b 的正式生成。
            val measured = GlyphFactory(
                baseRules,
                measureAnnotation,
                score.ticks_per_quarter,
                rhythmPlan,
                tabArcLaneSpaces,
            ).build(
                systemIndex = index,
                slice = slice,
                xs = xs,
                justified = justified,
                leftMargin = geometry.left_margin,
                rightEdge = contentRight,
                yTop = 0.0,
                columns = columns,
                ledger = AvoidanceLedger(),
                positionLabels = positionLabels,
                signatures = systemSignatures,
                harmonies = score.harmonies,
                expressionTexts = score.expression_texts,
                rehearsalMarks = score.rehearsal_marks,
                tempoMarks = score.tempo_map,
                hairpins = score.hairpins,
                techniqueTexts = score.technique_texts,
            )

            if (hasArcLinks) {
                // 弧锚点与系统几何：staff_top=0，与 `measured` 同一坐标系。x 的两种位移
                // （二度符头错位、同向声部右移）与 3b 用同一张表，保证量到的弧就是会画出的弧。
                val measureVertical = VerticalMapper(baseRules, staff_top = 0.0, pureTab = pureTab)
                for (columnOffset in 0 until slice.column_count) {
                    val globalColumn = slice.first_column + columnOffset
                    val column = columns[globalColumn]
                    val columnDirection = rhythmPlan.columnInfo[globalColumn].direction
                    val x = xs[columnOffset]
                    val secondShifts = SecondNoteheadDisplacement.of(
                        column,
                        baseRules,
                        measureVertical::staffSteps,
                    ) { event -> rhythmPlan.stemGroupFor(event)?.xOffsetSpaces ?: 0.0 }
                    for (event in column.events) {
                        if (event.is_rest) continue
                        val stemGroup = rhythmPlan.stemGroupFor(event)
                        measureArcAnchors[event.note_id] = ArcNoteAnchor(
                            systemIndex = index,
                            x = x + (secondShifts.shiftSpaces(event) +
                                (stemGroup?.xOffsetSpaces ?: 0.0)) * baseRules.space_px,
                            centerY = measureVertical.staffY(event),
                            direction = stemGroup?.direction ?: columnDirection,
                            linearIndex = event.primary_linear_index,
                        )
                    }
                }
                val measureSystemRight = if (justified) {
                    contentRight
                } else if (xs.isNotEmpty()) {
                    xs[xs.size - 1] + baseRules.trailing_barline_spaces * baseRules.space_px
                } else {
                    contentRight
                }
                measureArcGeometries.add(
                    ArcSystemGeometry(
                        staffTop = 0.0,
                        leftBoundaryX = geometry.left_margin,
                        rightBoundaryX = measureSystemRight,
                    ),
                )
            }
            measurements.add(
                SystemMeasurement(
                    index = index,
                    slice = slice,
                    xs = xs,
                    justified = justified,
                    rules = baseRules,
                    positionLabels = positionLabels,
                    signatures = systemSignatures,
                    glyphs = measured,
                ),
            )
        }

        // 把预生成的弧并入测量字形；没有弧的谱面直接用测量字形，不做多余复制。
        val measuredGlyphLists = if (hasArcLinks && annotation.showsStaff) {
            val measuredSystems = measurements.map { m ->
                SystemLayout(
                    system_index = m.index,
                    page_index = 0,
                    measure_span = MeasureSpan(from = m.slice.measure_from, to = m.slice.measure_to),
                    linear_index_span = LinearSpan(from = 0, to = 0),
                    y_top = 0.0,
                    y_bottom = 0.0,
                    event_x = emptyList(),
                    glyphs = m.glyphs,
                )
            }
            appendArcGlyphs(
                systems = measuredSystems,
                score = score,
                columns = columns,
                rules = rules,
                anchors = measureArcAnchors,
                geometries = measureArcGeometries,
            ).map { it.glyphs }
        } else {
            measurements.map { it.glyphs }
        }

        val plans = ArrayList<SystemVerticalPlan>(slices.size)
        for (position in measurements.indices) {
            if (position % CANCEL_CHECK_INTERVAL == 0) {
                opts.cancellation.throwIfCancelled(CONTRACT_NAME)
            }
            val m = measurements[position]
            val extent = SystemVerticalExtents.measure(
                rules = m.rules,
                contentHeightPx = m.rules.contentHeightPx(measureAnnotation),
                glyphs = measuredGlyphLists[position],
                columns = columns,
                firstColumn = m.slice.first_column,
                columnCount = m.slice.column_count,
                xs = m.xs,
                columnByLinearIndex = model.columnByLinearIndex,
                tabArcLaneSpaces = if (pureStaff) 0.0 else tabArcLanes[position],
            )
            val sliceRules = m.rules.copy(
                staff_to_tab_gap_spaces = if (pureStaff || pureTab) {
                    m.rules.staff_to_tab_gap_spaces
                } else {
                    extent.staffToTabGapSpaces
                },
                system_padding_top_spaces = extent.topPaddingSpaces,
                system_padding_bottom_spaces = extent.bottomPaddingSpaces,
            )
            val topPaddingPx = sliceRules.system_padding_top_spaces * sliceRules.space_px
            val bottomPaddingPx = sliceRules.system_padding_bottom_spaces * sliceRules.space_px
            val pitchPx = sliceRules.contentHeightPx(annotation) + topPaddingPx + bottomPaddingPx
            val pageIndex: Int
            val yTop: Double
            if (kind == LayoutModeKind.PERFORMANCE) {
                pageIndex = m.index
                yTop = geometry.top_margin + topPaddingPx
            } else {
                val forcedBreak = pageUsedPx > 0.0 && m.slice.first_column in pageBreakColumns
                if (forcedBreak || (pageUsedPx > 0.0 && pageUsedPx + pitchPx > pageAvailablePx + 1e-9)) {
                    currentPage++
                    pageUsedPx = 0.0
                }
                pageIndex = currentPage
                yTop = geometry.top_margin + topPaddingPx + pageUsedPx
                pageUsedPx += pitchPx
            }
            plans.add(
                SystemVerticalPlan(
                    index = m.index,
                    slice = m.slice,
                    xs = m.xs,
                    justified = m.justified,
                    rules = sliceRules,
                    pageIndex = pageIndex,
                    yTop = yTop,
                    positionLabels = m.positionLabels,
                    signatures = m.signatures,
                ),
            )
        }

        // R6（仅整页阅读）：剩余高度平均分给同一页的相邻 system，页脚不再堆一大块留白。
        // 每行 pitch 不同，按实际内容高累计；只有一行的页面不分（单行页应顶端起排）。
        if (kind == LayoutModeKind.PAGE && rules.distribute_system_gaps) {
            var from = 0
            while (from < plans.size) {
                var to = from + 1
                while (to < plans.size && plans[to].pageIndex == plans[from].pageIndex) to++
                if (to - from > 1) {
                    var used = 0.0
                    for (position in from until to) {
                        val plan = plans[position]
                        used += plan.rules.contentHeightPx(annotation) +
                            (plan.rules.system_padding_top_spaces + plan.rules.system_padding_bottom_spaces) *
                            plan.rules.space_px
                    }
                    val spare = pageAvailablePx - used
                    if (spare > 1e-9) {
                        val extraPerGap = minOf(
                            spare / (to - from - 1),
                            rules.max_extra_system_gap_spaces * rules.space_px,
                        )
                        var shift = 0.0
                        for (position in from + 1 until to) {
                            shift += extraPerGap
                            plans[position] = plans[position].copy(yTop = plans[position].yTop + shift)
                        }
                    }
                }
                from = to
            }
        }

        // ── 3b) 用最终几何正式生成字形、事件映射与弧锚点。 ──
        // 纵向避让的记账本（T-0301）：一次 build 一个，最后汇总进结果的 `avoidance`。
        val avoidanceLedger = AvoidanceLedger()
        for (plan in plans) {
            val index = plan.index
            val slice = plan.slice
            val sliceRules = plan.rules
            val xs = plan.xs
            val yTop = plan.yTop
            val yBottom = yTop + sliceRules.contentHeightPx(annotation)
            val arcVertical = VerticalMapper(sliceRules, staff_top = yTop, pureTab = pureTab)
            val finalTabArcLaneSpaces = if (pureStaff) 0.0 else tabArcLanes[index]

            val glyphs = GlyphFactory(
                sliceRules,
                annotation,
                score.ticks_per_quarter,
                rhythmPlan,
                finalTabArcLaneSpaces,
            ).build(
                systemIndex = index,
                slice = slice,
                xs = xs,
                justified = plan.justified,
                leftMargin = geometry.left_margin,
                rightEdge = contentRight,
                yTop = yTop,
                columns = columns,
                ledger = avoidanceLedger,
                positionLabels = plan.positionLabels,
                signatures = plan.signatures,
                harmonies = score.harmonies,
                expressionTexts = score.expression_texts,
                rehearsalMarks = score.rehearsal_marks,
                tempoMarks = score.tempo_map,
                hairpins = score.hairpins,
                techniqueTexts = score.technique_texts,
            )

            // event_x 按**印出来的顺序**一项一个事件；同一列的事件共享列 x（F-04）。
            // 重复的段落只印一次，所以一项 event_x 可能对应多个线性序号。
            var offset = 0
            var spanFrom = Int.MAX_VALUE
            var spanTo = Int.MIN_VALUE
            val eventX = ArrayList<Double>(slice.column_count)
            for (columnOffset in 0 until slice.column_count) {
                val globalColumn = slice.first_column + columnOffset
                val column = columns[globalColumn]
                val columnDirection = rhythmPlan.columnInfo[globalColumn].direction
                val x = xs[columnOffset]
                // L-D10b：弧端点跟随被右移的二度符头（与 GlyphFactory 同一张错位表）。
                val secondShifts = SecondNoteheadDisplacement.of(
                    column,
                    sliceRules,
                    arcVertical::staffSteps,
                ) { event -> rhythmPlan.stemGroupFor(event)?.xOffsetSpaces ?: 0.0 }
                for (event in column.events) {
                    eventX.add(x)
                    for (linearIndex in event.linear_indices) {
                        systemByLinearIndex[linearIndex] = index
                        offsetByLinearIndex[linearIndex] = offset
                        spanFrom = minOf(spanFrom, linearIndex)
                        spanTo = maxOf(spanTo, linearIndex)
                    }
                    if (!event.is_rest) {
                        val stemGroup = rhythmPlan.stemGroupFor(event)
                        arcAnchors[event.note_id] = ArcNoteAnchor(
                            systemIndex = index,
                            // L-D12：同向声部的整体右移也带走弧端点；否则弧会从邻声部
                            // 的符头起/止。
                            x = x + (secondShifts.shiftSpaces(event) +
                                (stemGroup?.xOffsetSpaces ?: 0.0)) * sliceRules.space_px,
                            centerY = arcVertical.staffY(event),
                            // L-D11：多声部时弧的拱向跟随该音所属声部的符干方向。
                            direction = stemGroup?.direction ?: columnDirection,
                            linearIndex = event.primary_linear_index,
                        )
                        // L-D15：六线谱弧端点。x 仍取 event_x（TAB 数字不跟五线谱
                        // 的声部/二度偏移）；y 统一在本行六线谱弧带的底线。
                        val fret = event.fret
                        if (annotation.showsTab && fret != null &&
                            event.string_id in 1..sliceRules.tab_string_count
                        ) {
                            tabArcAnchors[event.note_id] = tabArcAnchor(
                                systemIndex = index,
                                x = x,
                                tabTopY = arcVertical.tab_top,
                                rules = sliceRules,
                                fretText = fret.toString(),
                                linearIndex = event.primary_linear_index,
                            )
                        }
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

            systemList.add(
                SystemLayout(
                    system_index = index,
                    page_index = plan.pageIndex,
                    measure_span = MeasureSpan(from = slice.measure_from, to = slice.measure_to),
                    linear_index_span = span,
                    y_top = yTop,
                    y_bottom = yBottom,
                    event_x = eventX.toList(),
                    glyphs = glyphs.toList(),
                ),
            )
            // 行首半弧从谱线左端开始（跨行连音线在制谱惯例里从行首起）；行尾半弧到
            // 本行谱线实际结束处为止（末尾系统不满行时谱线按 trailing barline 收缩，
            // 和 GlyphFactory 使用同一规则）。
            val systemRight = if (plan.justified) {
                contentRight
            } else if (xs.isNotEmpty()) {
                xs[xs.size - 1] + sliceRules.trailing_barline_spaces * sliceRules.space_px
            } else {
                contentRight
            }
            arcSystemGeometries.add(
                ArcSystemGeometry(
                    staffTop = yTop,
                    leftBoundaryX = geometry.left_margin,
                    rightBoundaryX = systemRight,
                ),
            )
            if (annotation.showsTab) {
                tabArcSystemGeometries.add(
                    ArcSystemGeometry(
                        staffTop = arcVertical.tab_top,
                        leftBoundaryX = geometry.left_margin,
                        rightBoundaryX = systemRight,
                    ),
                )
            }
        }

        // L-D6c：按已收集的音符锚点追加延音线/连音线弧（不改变既有字形顺序与 id）。
        val systems = if (annotation.showsStaff) {
            appendArcGlyphs(
                systems = systemList,
                score = score,
                columns = columns,
                rules = rules,
                anchors = arcAnchors,
                geometries = arcSystemGeometries,
            )
        } else {
            systemList
        }
        // L-D15：六线谱侧延音/连音弧（含 H/P/sl. 技法字母）。只在该行有 TAB 弧时
        // 才有弧带预算与锚点；TAB 全隐藏（NONE）时不画。
        val systemsWithTabArcs = if (annotation.showsTab && tabArcAnchors.isNotEmpty()) {
            appendArcGlyphs(
                systems = systems,
                score = score,
                columns = columns,
                rules = rules,
                anchors = tabArcAnchors,
                geometries = tabArcSystemGeometries,
                tabSide = true,
            )
        } else {
            systems
        }

        // 4) 分页：页面本身只是 system 的分组 + 分页标记。
        val pages = buildPages(systemsWithTabArcs)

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
            layout_id = buildLayoutId(
                score, timeline, vp, mode, builtFrom, systemsWithTabArcs, printedEventCount, annotation,
            ),
            score_revision = score.score_revision,
            viewport = vp,
            mode = mode,
            pages = pages,
            built_from = builtFrom,
            systems = systemsWithTabArcs.toList(),
            event_count = eventCount,
            systemByLinearIndex = systemByLinearIndex,
            offsetByLinearIndex = offsetByLinearIndex,
            columnByLinearIndex = model.columnByLinearIndex,
            build_elapsed_nanos = elapsed.inWholeNanoseconds,
            avoidance = avoidanceLedger.toReport(),
        )
    }

    // ── 前置条件 ───────────────────────────────────────────────────────────

    /**
     * L-D6a：含临时记号的谱面需要比 [LayoutRules.clef_first_column_gap_spaces] 多让出的
     * 首列空间（space）。首列临时记号左边缘 = 首列中心 − (符头半宽 + gap + 记号宽)；
     * 要求它不越过谱号盒右缘（首列中心 − clef_first_column_gap），所以
     * 多让出 = max(0, 符头半宽 + gap + 记号宽 − clef_first_column_gap)。
     *
     * 这是全曲统一预留（排版的断行在构造 system 之前完成，无法预知哪一列会成为行首）；
     * 只有谱面里存在 `accidental_display != null` 的事件时才生效，所以无临时记号的谱面
     * 与 L-D2 / 视觉基线逐像素相同。
     */
    private fun accidentalClefReserveSpaces(columns: List<LayoutColumn>): Double {
        val hasAccidental = columns.any { column ->
            column.events.any { it.source.accidental_display != null }
        }
        if (!hasAccidental) return 0.0
        // L-D10：和弦相邻二度会让高音记号再左移，首列让白按最坏的一列算。
        val vertical = VerticalMapper(rules, staff_top = 0.0)
        val maxStagger = columns.maxOfOrNull { column ->
            AccidentalStagger.shiftsSpaces(column, rules, vertical::staffSteps)
                .values.maxOrNull() ?: 0.0
        } ?: 0.0
        val reserve = rules.notehead_width_spaces / 2.0 +
            rules.accidental_gap_spaces +
            rules.accidental_width_spaces -
            rules.clef_first_column_gap_spaces +
            maxStagger
        return reserve.coerceAtLeast(0.0)
    }

    /**
     * L-D6j：把「某小节起有调号/拍号变化」所需的签名组宽度写成**间距下限**：
     * 该小节线到签名组左缘、签名组到首列左包络之间都要留出规则间隙。
     *
     * 签名组的位置由 GlyphFactory 右对齐到「首列 x − 左包络 − 间隙」，小节线仍是
     * 相邻两列的中点。因此 prev→next 的间距至少要是
     * `2 × (左包络 + 签名组宽 + 签名-首列间隙 + 小节线-签名间隙)`，否则签名会
     * 跨过小节线或压到首列。只在确实有变化的边界抬高（普通边界行为不变）。
     */
    private fun applySignatureGapFloors(
        columns: List<LayoutColumn>,
        gaps: DoubleArray,
        signatures: SignatureContext,
        rhythmPlan: RhythmPlan,
        ticksPerQuarter: Int,
    ) {
        val beamed = Rhythm.validBeamGroupIds(columns, ticksPerQuarter = ticksPerQuarter)
        val widthModel = MinWidthModel(rules, ticksPerQuarter, beamed, rhythmPlan)
        for (index in 1 until columns.size) {
            val column = columns[index]
            if (!column.is_measure_start) continue
            val measureIndex = column.measure_index
            val key = signatures.keyChangeAt(measureIndex)
            val time = signatures.timeChangeAt(measureIndex)
            if (key == null && time == null) continue
            val groupWidth = signatures.groupWidthSpaces(key, time)
            val leftExtent = widthModel.extentsSpaces(column).leftSpaces
            val floorSpaces = 2.0 * (
                leftExtent +
                    rules.signature_gap_to_first_column_spaces +
                    groupWidth +
                    rules.signature_gap_after_barline_spaces
                )
            val boundary = index - 1
            val floorPx = floorSpaces * rules.space_px
            if (gaps[boundary] < floorPx) gaps[boundary] = floorPx
        }
    }

    /** 本 system 的行首签名与小节中途变化（按相对列偏移）。 */
    private fun systemSignaturesFor(
        signatures: SignatureContext,
        slice: SystemSlice,
        columns: List<LayoutColumn>,
    ): SystemSignatures {
        var startKey: KeySignatureDisplay? = null
        var startTime: TimeSignatureDisplay? = null
        var midKey: MutableMap<Int, KeySignatureDisplay>? = null
        var midTime: MutableMap<Int, TimeSignatureDisplay>? = null
        for (offset in 0 until slice.column_count) {
            val column = columns[slice.first_column + offset]
            if (!column.is_measure_start) continue
            val measureIndex = column.measure_index
            if (offset == 0) {
                startKey = signatures.systemStartKey(measureIndex)
                startTime = signatures.systemStartTime(measureIndex)
            } else {
                signatures.keyChangeAt(measureIndex)?.let { display ->
                    val map = midKey ?: HashMap<Int, KeySignatureDisplay>().also { midKey = it }
                    map[offset] = display
                }
                signatures.timeChangeAt(measureIndex)?.let { display ->
                    val map = midTime ?: HashMap<Int, TimeSignatureDisplay>().also { midTime = it }
                    map[offset] = display
                }
            }
        }
        return SystemSignatures(
            startKey = startKey,
            startTime = startTime,
            midKey = midKey ?: emptyMap(),
            midTime = midTime ?: emptyMap(),
        )
    }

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

    /** 在识别原谱的页边界切开自动断行结果：一页对应一个或多个完整 system。 */
    private fun splitSlicesAtPageBreaks(
        slices: List<SystemSlice>,
        columns: List<LayoutColumn>,
        breakColumns: Set<Int>,
    ): List<SystemSlice> {
        if (breakColumns.isEmpty()) return slices
        val out = ArrayList<SystemSlice>(slices.size + breakColumns.size)
        for (slice in slices) {
            var start = slice.first_column
            while (start < slice.end_column) {
                val cut = breakColumns
                    .filter { it > start && it < slice.end_column }
                    .minOrNull() ?: slice.end_column
                out.add(
                    SystemSlice(
                        first_column = start,
                        end_column = cut,
                        measure_from = columns[start].measure_index,
                        measure_to = columns[cut - 1].measure_index,
                    ),
                )
                start = cut
            }
        }
        return out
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
        annotation: AnnotationLevel,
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
        // 标注层级改变字形集合（六线谱弦线/品位数字/圈号/pima），必须进缓存键。
        hash.add(annotation.wire)
        hash.add(rules.staff_space_mm)
        hash.add(rules.px_per_mm)
        hash.add(rules.max_measures_per_system)
        hash.add(if (rules.distribute_system_gaps) 1 else 0)
        hash.add(rules.max_extra_system_gap_spaces)
        hash.add(if (rules.justify_last_system) 1 else 0)
        hash.add(if (rules.justified_trailing_gap) 1 else 0)
        hash.add(rules.tab_string_spacing_spaces)
        hash.add(rules.marker_max_displacement_spaces)
        // T-0303 新增/改动的几何字段一并进哈希：`rules_version` 仍是主键，但同一份规则集
        // 被代码里换掉某一个字段（测试常用 `LayoutRules(...)` 局部改）时不能沿用旧缓存。
        hash.add(rules.staff_to_tab_gap_spaces)
        hash.add(rules.clef_inset_spaces)
        hash.add(rules.clef_width_spaces)
        hash.add(rules.clef_first_column_gap_spaces)
        hash.add(rules.ledger_line_width_spaces)
        hash.add(rules.position_label_gap_spaces)
        hash.add(rules.tab_marker_gap_font_heights)
        // L-D2：最小宽度模型读这些字段，改任一值都可能改变 gap（尤其最小间距/弹性系数
        // 调小或字形宽度变化时），必须进缓存键。
        hash.add(rules.minimum_note_spacing_spaces)
        hash.add(rules.quarter_note_extra_spacing_spaces)
        hash.add(rules.maximum_note_spacing_spaces)
        hash.add(rules.minimum_event_width_spaces)
        hash.add(rules.accidental_width_spaces)
        hash.add(rules.accidental_gap_spaces)
        hash.add(rules.accidental_height_spaces)
        hash.add(rules.pima_width_font_heights)
        // L-D6c：弧的拱高/端点偏移会改变 tie/slur 字形，必须进缓存键。
        hash.add(rules.tie_arc_bulge_spaces)
        hash.add(rules.slur_arc_bulge_spaces)
        hash.add(rules.arc_endpoint_offset_spaces)
        hash.add(rules.arc_min_span_spaces)
        hash.add(rules.arc_stack_gap_spaces)
        hash.add(rules.arc_stack_max_shift_spaces)
        // L-D6d：附点几何；旧数据 dots=null 时按 duration 推断，也受下列字段影响。
        hash.add(rules.augmentation_dot_radius_spaces)
        hash.add(rules.augmentation_dot_gap_spaces)
        hash.add(rules.augmentation_dot_spacing_spaces)
        // L-D6e：全休止符原点（staff position）改变休止符字形 y。
        hash.add(rules.whole_rest_staff_position_steps)
        // L-D6f：符杠斜率上限改变符杠/符干几何。
        hash.add(rules.beam_slope_limit_spaces_per_space)
        // L-D6k：符杠短桩长度/缺口改变次层符杠字形（同一 rules_version 下局部改字段
        // 也要换 layout_id）；同时把一直由符杠几何使用、此前未显式入哈希的厚度/层间距补上。
        hash.add(rules.beam_thickness_spaces)
        hash.add(rules.beam_gap_spaces)
        hash.add(rules.beam_stub_width_spaces)
        hash.add(rules.beam_stub_gap_spaces)
        // L-D6g：装饰音缩放/间距改变小符头、符干、斜杠与列间距。
        hash.add(rules.grace_note_scale)
        hash.add(rules.grace_note_spacing_spaces)
        // L-D6i：力度字形位置/盒高/宽度估算改变字形与行高，必须进缓存键。
        hash.add(rules.dynamic_height_spaces)
        hash.add(rules.dynamic_width_per_char_spaces)
        hash.add(rules.dynamic_gap_below_markers_spaces)
        hash.add(rules.notehead_width_spaces)
        hash.add(rules.text_font_height_spaces)
        hash.add(rules.text_char_width_spaces)
        hash.add(rules.text_ink_height_ratio)
        hash.add(rules.tab_technique_label_height_spaces)
        hash.add(rules.tab_string_name_gap_spaces)
        hash.add(rules.tab_label_font_height_spaces)
        hash.add(rules.system_bracket_gap_spaces)
        hash.add(rules.system_bracket_thickness_spaces)
        hash.add(rules.measure_number_gap_spaces)
        hash.add(rules.measure_number_top_gap_spaces)
        hash.add(printedEventCount)
        for (system in systems) {
            hash.add(system.system_index)
            hash.add(system.page_index)
            // L-D8：每个 system 的 staff↔tab 间距可能因低音区 + 左手圈号而不同；y 进缓存键，
            // 否则「相同 event_x/glyph 数、不同自适应高度」的两份结果会撞 layout_id。
            hash.add(system.y_top)
            hash.add(system.y_bottom)
            hash.add(system.measure_span.from)
            hash.add(system.measure_span.to)
            hash.add(system.linear_index_span.from)
            hash.add(system.linear_index_span.to)
            system.event_x.forEach { hash.add(it) }
            hash.add(system.glyphs.size)
        }
        return "layout-${hash.hex()}"
    }

    /** 3a 量完一行后交给 3b 的定型结果（L-D6h）。 */
    private data class SystemMeasurement(
        val index: Int,
        val slice: SystemSlice,
        val xs: DoubleArray,
        val justified: Boolean,
        val rules: LayoutRules,
        val positionLabels: List<PositionLabel>,
        val signatures: SystemSignatures,
        val glyphs: List<Glyph>,
    )

    private data class SystemVerticalPlan(
        val index: Int,
        val slice: SystemSlice,
        val xs: DoubleArray,
        val justified: Boolean,
        val rules: LayoutRules,
        val pageIndex: Int,
        val yTop: Double,
        val positionLabels: List<PositionLabel>,
        val signatures: SystemSignatures,
    )

    internal companion object {
        /** 契约里的 `contract` 名，出现在异常信息里。 */
        const val CONTRACT_NAME: String = LAYOUT_CONTRACT_NAME

        const val ENGINE_VERSION: String = "layout-engine/0.38.0"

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
