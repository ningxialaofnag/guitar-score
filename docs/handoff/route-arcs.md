# 路线 L-D6c：延音线与连音线弧

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、进度与差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-rhythm.md`](route-rhythm.md)（L-D6b 符干/符尾/符杠）、
> [`route-diff.md`](route-diff.md)（L-D6/L-D10）、[`renderer.md`](renderer.md)（字形盒约定）。

---

## 0. 一句话结论

L-D6c 落地 `tie` / `slur` 两种开放 kind：延音线由 `tie.tie_group_id` 的相邻起止事件
成对生成，连音线直接按 `Score.slurs` 的 `from_note_id`→`to_note_id` 生成；弧的两端连到
符头侧缘，拱向取符干反方向。同一 system 画完整弧；连音线跨 system 时，起点行画到行尾、
中间行画满整行、终点行从行首画到目标音符。排版层用二次贝塞尔曲线的盒 + 千分比文本
编码取代契约新字段，渲染层据此重建曲线并用 24 段短折线画出来。

`core:layout` 142→**152**（+10）、`ui` 83→**84**（+1），全仓 `jvmTest` **1326 例全绿**；
视觉回归扩到 **13 个用例**，`07-cross-bar-tie` / `08-slurs` 回填真实弧、新增
`13-slur-across-systems` 覆盖跨行半弧，**13/13 全 0 px**；iOS arm64 与 Android
`assembleDebug` 编译通过。契约未改。仍**未做**：休止符时值字形、
弧的纵向避让/分页重算、多弧错层、斜符杠/符杠缺口、装饰音符干。**L-D6 仍是部分对齐**。

## 1. 路线规格与差异

`route-diff.md` 的 L-D6 要求五线谱侧的字形由排版层产出，L-D6b 之后仍缺
延音线/连音线弧。当时的实际情况：

- `Event.tie` 与 `Event.slur_ids`/`Score.slurs` 早已在契约中，且 F-03 明确区分
  延音线（同音时值合并，不可拆行）与连音线（连音/滑音/击勾弦，可跨行）；
- `GlyphFactory` 只看得见单个 system，无法知道另一端是否在别的 system；
- `ui/SystemPainter` 把 `tie` / `slur` 当未知 kind 跳过（原测试还用 `tie` 当未知样例）；
- `LayoutRules` 没有弧的拱高/端点参数，`RenderRules` 没有弧的笔宽。

L-D6c 因此不是「再加一种字形」那么简单，而是「等所有 system 都排完，再按全局音符
位置补弧」。本批不做契约 PATCH，也不改变 `event_x`、断行与分页的结果。

## 2. 裁决（ADR-050）

### 2.1 弧在引擎层、最后追加

`ScoreLayoutEngine.build` 在逐 system 排版时记录每个非休止音符的
`{systemIndex, x, 符头中心 y, 列符干方向, linearIndex}`，以及每行的
`{staffTop, 左边界, 右边界}`。所有 system 排完后调用
`appendArcGlyphs`，按 `tie`/`slur` 请求生成弧字形并追加到对应 system 的 glyph 列表
末尾。既有 glyph 的顺序、`glyph_id` 与几何逐项不变；`glyph_id` 从原数量继续编号。

**不选**「在 `GlyphFactory` 里临时看邻列」：那样只能画同 system 的弧，跨行连音线要么
丢失，要么需要在排版后回改字形；**不选**「渲染层按 event_x 重算」：那会制造第二套
横坐标，违反 F-04。

### 2.2 延音线配对

按 `tie_group_id` 收集印刷顺序的成员；相邻两项 `a,b` 满足
`a.is_tie_start && b.is_tie_stop` 时生成 `a→b` 一条弧。中间事件（同时是终点与起点）
自然产生相邻两段；缺起点/终点的组不猜、不画。弧形挂在起点事件的
`event_linear_index` 上。

延音链仍然由 `blockedBoundaries` 禁止跨行；本批没有放宽这条。若数据异常导致两端
分属不同 system，源码走与连音线相同的半弧逻辑（不会丢弧），但正常排版不应出现。

### 2.3 连音线

直接取 `Score.slurs`，从 `from_note_id` 到 `to_note_id`；端点 note_id 在排版锚点里
找不到时跳过。`Event.slur_ids` 是契约引用，不重复生成弧。连音种类
（hammer_on/pull_off/slide/legato）目前不改变形状，也不参与拱向。

### 2.4 同 system 的端点与拱向

- 横向：起点符头**右缘** → 终点符头**左缘**（`event_x ± notehead_width/2`）；
- 纵向：端点从符头中心沿拱向偏移 `arc_endpoint_offset_spaces=0.38`；
- 拱向：符干的反方向（符干向上 → 弧在下；符干向下 → 弧在上）；全音符没有符干，
  用所在列默认方向（中线以下向上 → 弧在下）。连音线整条按**起点**符干方向，
  暂不按端点/种类换向；
- 拱高：延音线 0.60 space、连音线 0.85 space。这里的拱高是弧中点相对两端点
  连线的视觉凸出量；实际二次曲线控制点偏移是它的 2 倍；
- 弧不进入 `VerticalAvoidance`，也不改变 `y_top/y_bottom` 或分页。

### 2.5 跨 system 的半弧

起点行：起点符头右缘 → 本行谱线右端；中间行：本行谱线左端 → 右端；终点行：
本行谱线左端 → 终点符头左缘。左端取谱线左端（`leftMargin`，谱号之前），与制谱
惯例一致；右端取本行谱线实际结束处（末行不拉满时就是
`最后一个符头 + trailing_barline_spaces`）。半弧的 y 用本行对应音符的
符头高度；中间行按两端符头的谱表相对高度线性过渡。起点半弧挂起点事件、
终点半弧挂终点事件，中间行弧的 `event_linear_index` 为 null。

**边界情况**：两端对齐会把每行的最后一列中心强制落到右边界（
`positionColumns` 的既有行为），所以「从行尾最后一个音起的连音线」的符头右缘
已在右边界之外。若直接按「起点 → 右边界」计算，横向宽度会变负，起点半弧消失。
裁决：增加 `arc_min_span_spaces=1.0`，起点半弧至少延伸到「符头右缘 + 1 space」
（略微越过谱线右端），保证弧不丢；`ArcGlyphTest` 有专门用例。视觉 13 号用例的起点
不是行尾最后列，因此没有使用这条越线兜底。

### 2.6 字形盒与渲染编码

契约 `Glyph` 没有曲线控制点字段，本批不改契约。弧字形：

- `kind`：`"tie"` 或 `"slur"`；
- `x/width`：弧的左端与水平跨度；
- `y/height`：弧的包围盒（包含控制点）；
- `text`：`"u:<左端点千分比>:<右端点千分比>"` 或 `"d:..."`。分数是端点 y 在盒高内
  的 0..1000 千分比；`u` 向上拱（控制点在盒顶），`d` 向下拱（控制点在盒底）。

控制点在盒的水平中点。渲染层用二次贝塞尔公式重建曲线，按 24 段短折线落笔
（`RenderTarget.line`，三端无需 Path API）；端点/拱高/方向全部来自字形盒与
`text`，没有按序号或总宽重算 x。笔宽来自新增的
`RenderRules.arc_stroke_spaces=0.10`（属于「怎么落笔」）。

### 2.7 规则版本、缓存键与契约

`LayoutRules` 新增 `tie_arc_bulge_spaces=0.60`、`slur_arc_bulge_spaces=0.85`、
`arc_endpoint_offset_spaces=0.38`、`arc_min_span_spaces=1.0`；规则版本
1.7.0→**1.8.0**（演奏预设同步为 `layout-rules/1.8.0-space2.88mm`），
`ENGINE_VERSION` 0.10.0→**0.11.0**，`layout_id` 加入四个弧字段；字形数本来就在哈希里。
`RenderRules` 新增 `arc_stroke_spaces`，版本 1.0.0→**1.1.0**。`contracts/` 未改。

## 3. 验证

| 项 | 结果 |
|---|---|
| `:core:layout:jvmTest` | 142→**152**（新增 `ArcGlyphTest` 10 例：延音弧方向/链/缺端点、连音弧端点、跨三行半弧、行尾最后音最小跨度、NONE 层级、规则校验） |
| `:ui:jvmTest` | 83→**84**（新增弧的盒/控制点重建与 24 段落笔断言；未知 kind 样例从 `tie` 改成 `other`） |
| 全仓 `jvmTest` | **1326 例全绿**（0 失败/0 错误/0 跳过） |
| 视觉回归 | 13 用例；`07`/`08` 因新增真实弧重出、`13-slur-across-systems` 新增，其余 10 张逐文件未变；**13/13 全 0 px** |
| 平台编译 | iOS arm64（`:core:layout`/`:ui`）与 Android `assembleDebug` 通过 |
| 排版性能 | 200 小节/800 事件：1.50 mm **3.5 ms**、2.88 mm **3.2 ms**、演奏模式 **4.1 ms**（预算 200 ms；该基准谱面不含延音/连音，弧的额外开销未单独计时） |
| G0 | A3 实现 `4175e88`、A3 测试 `6300a02`、A7 视觉 `f160715`、A8 注释 `af9f71d` 分别通过；A0 文档提交见 `git log` |

视觉回归的 `13` 号：8 小节、800×1000 固定视口下断成 2 行（前 6 小节在上、后 2 小节
在下），连音线从 m4e0 跨到 m6e3；上一行画「m4 首音 → 行尾」起点半弧，下一行画
「行首 → m6 末音」终点半弧。`07` 的延音弧、`08` 的三条连音弧都逐张放大看过。

## 4. 已知限制

1. **纵向避让/分页**：弧不参与 `VerticalAvoidance` 的避让搜索（仍不移动 pima/圈号/
   把位号）；**L-D6c 补记（2026-12-16，ADR-067）已让弧参与 L-D6h 的
   逐行纵向实测**——上/下留白与逐列 staff↔tab gap 会把弧盒算进去并影响分页，详见
   [route-arc-extents.md](route-arc-extents.md)；高音弧与把位号的行内碰撞、低音弧与
   TAB 标记的避让顺序仍未裁决；
2. **多弧**：多条连音线/延音线端点接近或重合时的错层已由 L-D6c 补记二落地
   （[route-arc-stack.md](route-arc-stack.md)、ADR-068）：同 system 同侧、横向相交的
   弧按跨度从短到长处理，后来较长的弧增大拱高让出净空，端点不动；
   异侧、跨 system 与采样点/最大抬升等边界见该文件 §4；
3. **连音线方向**：整条按起点符干，不按两端或连音种类变化；
4. **跨行半弧**：起点行/终点行使用本行音符高度，中间行线性过渡，不保证跨系统视觉连续；
5. **最小跨度兜底**：行尾最后列起弧时会略微越过谱线右端；这是对两端对齐既有行为的
   局部补丁，不是重新定义断行边界；
6. **契约与输入**：仍只按 `Score.slurs` 画弧，悬挂引用/缺端点跳过；没有 S 形/波浪形
   连线，不按 `SlurKind` 改变形状；
7. **休止符/装饰音**：连音端点若是休止或没有 lyric-like 的锚点则跳过；装饰音符干
   仍未做；
8. **宽度**：弧不改变 `MinWidthModel`/间距；弧的纵向越界目前不引发横向避让。
   L-D10b 起弧端点 x 跟随被右移的二度符头（引擎用同一张错位表，见
   [`route-second-noteheads.md`](route-second-noteheads.md)）。

## 5. 下一步

1. L-D6d 附点已完成（契约 1.1.0 `Event.dots`、`route-dots.md`、ADR-051）；
2. 休止符时值字形（全/二分/八分/十六分）与装饰音符干；
3. 斜符杠/符杠缺口；系统上留白已由 L-D6h 按符干/符杠实测；**弧参与纵向实测已由
   L-D6c 补记落到**（[route-arc-extents.md](route-arc-extents.md)、ADR-067）；
4. L-D10 高把位密集 16 分整页视觉场景、带临时记号和弦场景；
5. 若以后要弧参与排版避让，需要先决定弧与 TAB 标记/把位号的优先级，并更新
   `VerticalAvoidance` 的障碍集合与分页预算。

## 6. 补记（2026-12-16，ADR-067）

弧参与 L-D6h 纵向实测已落：`ScoreLayoutEngine` 3a 先以 `staff_top=0` 预生成同一套
延音线/连音线弧，`SystemVerticalExtents` 把 `tie`/`slur` 纳入五线谱侧并按横向覆盖
归列（中间行 `event_linear_index=null` 也计），弧盒撑高上/下留白与逐列 gap 并影响
分页；最终 3b 仍按真实 `yTop` 生成弧。视觉 07/08/13 三张重出、旧 25 张未变、28/28
0 px。`ENGINE_VERSION` 0.27.0→0.28.0，规则/RenderRules/契约未改。本文件 §4.1 的
「不参与 L-D6h 逐行纵向实测」自本补记起失效；§4 其余限制（行内碰撞、跨行过渡等）
仍有效。详见 [`route-arc-extents.md`](route-arc-extents.md)。

## 7. 补记（2026-12-16，ADR-068）

同 system、同侧、横向相交的多条弧现在会错层：按跨度从短到长处理，后来的较长弧
只增大拱高，在 17 个内部采样点上向拱向让出 `arc_stack_gap_spaces`（默认 0.35
space），端点 y 不变；新增 `arc_stack_max_shift_spaces=4.0` 限制最大抬升。
规则 1.17.0→1.18.0、引擎 0.28.0→0.29.0；`ArcStackTest` 4 例、视觉新增
`29-arc-stack`、旧 28 张未变、29/29 0 px。本文件 §4.2 的「不做错层偏移」自本补记起
失效；其余限制（跨行层级、把位号/力度行内避让、真实谱复核）仍有效。详见
[`route-arc-stack.md`](route-arc-stack.md)。
