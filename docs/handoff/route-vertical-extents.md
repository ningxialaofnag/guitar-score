# 路线 L-D6h：逐行纵向实测（上/下留白与 staff↔tab gap 按实际字形重算）

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、进度与差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-rhythm.md`](route-rhythm.md)、[`route-beam-slope.md`](route-beam-slope.md)、
> [`route-grace.md`](route-grace.md)、[`route-tab-zones.md`](route-tab-zones.md)（L-D8）、
> [`route-diff.md`](route-diff.md)（L-D6/L-D8/L-D9/L-D10）。

---

## 0. 一句话结论

排版引擎现在**按每行实际生成的字形**实测纵向需求：先量出本行最高/最低字形与
五线谱侧越过末线的最低点（含符干、符杠、符尾、加线、把位号、装饰音、休止符），
再把上留白、下留白与 staff↔tab gap 只增不减地撑到够用，并按本行实际 pitch 分页。
没有越界的普通行几何逐位不变（视觉 **16/16 0 px**）；极端高音的向上斜符杠与低音/
混合和弦的下符干不再进入相邻 system 的留白或压住 ABOVE_TAB 圈号。

**L-D6 仍部分对齐**：符杠缺口由 L-D6k 补、装饰音类型/符尾由 L-D6l 补（见
[`route-beam-gap.md`](route-beam-gap.md)、[`route-grace-types.md`](route-grace-types.md)）；
当时仍剩 128 分及更短休止（后续 L-D6m 已补，见 `route-short-rests.md`）；延音线/连音线弧仍不参与本批测量。

## 1. 为什么先做逐行纵向实测

L-D8 只为「低音区符头 + 左手圈号」按列算过 staff↔tab gap；上/下留白一直是固定的
3.0 / 2.0 space。L-D6b 的符干/符杠、L-D6f 的斜符杠、L-D6g 的装饰音、L-D9 的把位号
与加线都会打破这个假设：

- 显式上符干 + 高音（如 E4→C6）会把斜符杠整体移到五线谱首线以上 **3.93 space**，
  超过 3.0 space 的固定上留白；多行时最高字形会越过上一行的下留白甚至页面上边距。
- 低音上的下符干/下符杠（如 E4 显式向下，或 A3+E4 的混合和弦）会伸到五线谱末线
  以下 3.5–5.5 space；固定 4.0 space gap 还要放 ABOVE_TAB 的圈号（1 个圈号约 1.3
  space + 0.39/0.65 首线保留），圈号会被符干穿过。
- L-D9 的极端高音把位号也已记录「可能进入上一行 TAB 下方留白」。

上/下留白和分页是排版层（A3）唯一能修的；在渲染层裁切或加白都会破坏
`y_top/y_bottom` 与分页的一致性。

## 2. 决定（ADR-055）

1. **两阶段生成，测量不改显示规则。** `ScoreLayoutEngine.build` 拆成 3a 测量与 3b
   生成：3a 用 `yTop = 0`、**完整标注层 FULL** 生成一次本行字形（测量用一次性
   `AvoidanceLedger`），`SystemVerticalExtents.measure` 量出需求；3b 用最终 `yTop`
   与真实标注层级重新生成正式字形、`event_x` 与弧锚点。字形生成规则本身不变。
2. **量什么。** 最小/最大 `y`（上下留白）；五线谱侧字形越过五线谱末线的最低点
   （`staff_line`/`clef`/`ledger_line`/`notehead`/`rest`/`stem`/`flag`/`beam`/`dot`/
   `accidental`/`grace_slash`/`position`）。六线谱侧（`string_line`/`fret_number`/
   `left_finger`/`right_finger`）与贯通 `barline` 不算「五线谱侧下探」；`tie`/`slur`
   在全部 system 生成之后才追加，**本批不量**。
3. **逐列配对，不配全局最大值。** 非符杠字形按 `event_linear_index` 归列；符杠按
   几何覆盖范围归到它跨过的每一列（容差 = 符头半宽 + 符干粗 + 0.05 space）。
   每列的 gap 需求 = 本列五线谱侧最低点 + 本列 `leftMarkerCount × 字号` +
   本列 `leftMarkerReservePx`（首弦有品位数字时 0.65，否则 0.39）。与 L-D8 的
   `VerticalSpacing` 使用同一套计数/保留口径；把全行最大保留配给全行最低音会平白
   加高普通谱面（`01-open-string` 实测从 4.665 被抬到 4.925 space）。
4. **只增不减。** gap 以 L-D8 算出的值为下限；上/下留白以规则 `system_padding_*`
   为下限。引擎按 `sliceRules` 的 `content_height_px + topPadding + bottomPadding`
   分页（PERFORMANCE 仍一行一页）；`y_top` 仍是五线谱首线、`y_bottom` 仍是六线谱
   末线，向上撑高改变 `y_top` 与整行 y，向下撑高改变 `y_bottom`。
5. **测量固定 FULL 以保 L-D5 稳定性。** 标注层级只决定正式发射哪些字形；行高/
   分页/`event_x` 在 FULL / PERFORMANCE / MINIMAL / NONE 下完全一致。TAB 标记数量也
   按完整指法数据（不看层级），与 L-D8 一致。
6. **版本。** `ENGINE_VERSION` 0.15.0→**0.16.0**；`LayoutRules` 默认值未改
   （1.12.0 不变，没有新规则字段）、`RenderRules` 未改、契约/schema/MusicXML 未改。
   `layout_id` 已包含 `y_top`/`y_bottom`，撑高必然改变缓存键。
7. **下留白也量，但当前不会触发。** `bandBottom` 把 ABOVE_TAB/BELOW_TAB 标记限制在
   `tab_bottom + system_padding_bottom_spaces` 内，所以实测最低点不会超过默认下留白；
   该分支是给未来越过下边界的字形留的保险，本批的实测仍等于 2.0 space。

## 3. 实现落点

- 新增 `core/layout/SystemVerticalExtents.kt`：`SystemVerticalExtent`（top/bottom
  padding、staff↔tab gap、诊断用的 overflow 与最低五线谱侧 extent）与
  `SystemVerticalExtents.measure(...)`（字形分类、逐列归因、符杠几何归列、逐列配对）。
- `ScoreLayoutEngine.build`：3a 逐行测量 + 分页（`SystemVerticalPlan` 保存 xs、
  把位号、最终 `sliceRules`、page/index、`yTop`）；3b 正式生成、`event_x`、映射与
  弧锚点。`PositionLabelPlanner.plan` 只在 3a 调用一次，避免状态推进两次。
- `LayoutRules` KDoc 说明 `system_padding_*` 与 `staff_to_tab_gap_spaces` 现在是
  「只增不减的下限」；`ScoreLayoutEngine` KDoc 增加 §五之三并更新已知限制。
- 不改渲染层；`ui/SystemPainter` 与 `RenderRules` 未动。

## 4. 验证

- `VerticalExtentsTest`（core/layout，新增 6 例）：
  1. E4→C6 显式上符杠：`y_top` 从默认 `topMargin + 3.0 space` 抬高，实测上留白
     **3.93 space**，最高字形正好贴住页面上边距；
  2. E4 显式下符干 + 左手圈号：gap 从 4.0 撑到 **5.19 space**（3.5 符干 + 1.30 圈号 +
     0.39 首线保留），圈号顶不低于符干底；
  3. `01-open-string` 回归：G3 列 gap = **4.665 space**（用 0.39 保留，不用 E4 列的
     0.65）；
  4. A3+E4 显式下符杠跨两列：第二列（首弦品位数字，保留 0.65）的圈号按
     **7.45 space**（5.5 符杠 + 1.30 + 0.65）抬高；不把符杠归到第二列时会少 0.26；
  5. 四档标注层级的 `y_top`/`y_bottom`/`page_index`/`event_x` 完全一致（FULL 有
     `position` 字形、NONE 没有）；
  6. 12 个高音上符杠行、400×600 视口：断成多行、每页 2 行；全部字形在页边距内，
     `page_index` 不回退。
- `:core:layout:jvmTest`：184→**190**（新增 6 例）。
- 全仓 `./gradlew jvmTest`：1368→**1374 例全绿**（`core/audio` 111、`core/fingering`
  303、`core/layout` 190、`core/model` 10、`core/musicxml` 79、`core/omr` 258、
  `core/righthand` 39、`core/semantic` 83、`core/theory` 32、`ios/app` 179、`ui` 90）。
- 视觉：**16/16 0 px**，未重出任何基线（普通行几何不变；三个曾受全局配高影响的
  用例 `01-open-string`/`06-ledger-lines`/`16-grace-notes` 在逐列配对后逐像素一致）。
- 性能：`LayoutPerformanceTest` 200 小节 / 800 事件：1.50 mm **5.43 ms**（25 system
  / 4 页）、2.88 mm **5.31 ms**（67 system / 23 页）、演奏模式 **4.93 ms**（67 页）；
  预算 200 ms，余量约 37 倍。两遍字形生成使 200 小节从 L-D6b 时的约 3.4 ms 升到
  约 5.4 ms；仍远低于预算。纵向避让 800 列/2400 标记：**0.20 ms**（预算 5 ms）。
- 平台：`:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64`、
  `:android:androidApp:assembleDebug` 通过（`ANDROID_HOME=~/Library/Android/sdk`）。
- 无契约/schema/MusicXML/渲染规则改动。

## 5. 已知限制

1. **延音线/连音线弧不参与测量。** —— **已被 L-D6c 补记改掉**（2026-12-16，ADR-067）：
   引擎在 3a 以 `staff_top=0` 预生成弧并交给本对象测量，弧盒撑高上/下留白与逐列 gap；
   见 [`route-arc-extents.md`](route-arc-extents.md)。多弧错层与行内避让仍未做。
2. **下留白实测当前恒等于 2.0 space。** `VerticalAvoidance` 已把 TAB 标记限制在
   规则下留白内；若未来有字形突破 `bandBottom`（例如多行 pima/踏板标记），才会触发。
3. **符杠按覆盖范围归列时用整体最低点。** 斜符杠的最低点在某一端，却把整条符杠的
   最低点计入它跨过的每一列，属于保守上界；没有按 x 位置插值求每列处的 y。
4. **测量固定用 FULL。** 这是为了切换标注层级不改变行高/分页；代价是 NONE 层级
   仍按 FULL 的留白/高度排布（与 L-D5 的 `NONE` 不重排页是同一取舍）。
5. **符杠缺口（已由 L-D6k 补）。** 次层短桩现按 `beam_stub_gap_spaces=0.50` 与相邻
   符干留缺口（[`route-beam-gap.md`](route-beam-gap.md)、ADR-063）。
6. **装饰音类型/符尾（已由 L-D6l 补）。** 契约 1.2.0 的 `grace_type`/`grace_slash`
   驱动缩放符尾、斜杠开关与附点（[`route-grace-types.md`](route-grace-types.md)、ADR-064）；
   符尾/附点现按实际字形参与本批纵向实测。
7. **系统留白只按行，不做跨行碰撞迭代。** 一行撑高会推低后续行并可能改变分页，但
   不会为了少分页而压缩；也不与上一行的弧做碰撞检测。
8. **真实导入谱未逐页复核。** 新增能力只在合成用例与 16 个视觉基线上验证；真实
   出版谱的极端音高/多声部场景尚未逐页目视。

## 6. 下一步

1. ~~L-D10 高把位密集 16 分整页/视觉场景、三声部交织、四音和弦+临时记号~~ —— 已由 L-D10 系列补（`route-ld10.md` 等）；
2. ~~符杠缺口与短桩~~ —— **L-D6k 已落**（`route-beam-gap.md`、ADR-063）；
3. ~~弧参与纵向测量（先解决弧在 system 全部生成之后追加的顺序问题）~~ —— **已由 L-D6c 补记落到**（[route-arc-extents.md](route-arc-extents.md)、ADR-067）；
4. ~~装饰音类型进契约（RFC：保存 MusicXML `<type>` 与 `<slash>`），再做符尾/符杠~~ ——
   **L-D6l 已落**（[`route-grace-types.md`](route-grace-types.md)、ADR-064）；剩余装饰音连杠；
5. 调号/拍号（**L-D6j 已落**，见 [`route-key-time-signatures.md`](route-key-time-signatures.md)）；力度已由 L-D6i 补上，见 [`route-dynamics.md`](route-dynamics.md)；
6. 真实出版谱的整页视觉抽查与 L-D8/L-D9 的既有极端场景复测。
