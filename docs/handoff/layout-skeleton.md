# 排版骨架（T-0207）交接：断行、间距、分页、glyph 坐标约定

> 交接对象：**T-0301**（指法标记与纵向避让）、**T-0302**（按 system 取子集）、**T-0306**（视觉回归）、
> **A4 渲染层**。本文只写 `core/layout/` 这一层的事实与约定；排版之外的（渲染、交互、持久化）不在这里。
>
> 落盘：2026-12-14，**RFC-2026-002 + RFC-2026-003 落地后重写**（`build` 必须收 `LinearTimeline`，
> 且排版按记谱顺序、反复段落只印一遍）。
> 所有数字都是本机实测，测量代码就在仓库里（第 9 节有命令）；「未做」的地方一律写「未做」。

---

## 0. 一句话结论

排版骨架已经成立：**输入 = Score + LinearTimeline + FingeringResult + Viewport**，
输出 = **按记谱顺序**切好的 system（每个小节恰好印一次）、以及全系统唯一的一套 `event_x`；
`timeline` 只提供「线性序号 → 谱面位置」的映射。
200 小节 / 800 事件的整曲重排实测 **1.4–2.1 ms**（预算 200 ms，余量 ≥95 倍），
`jvmTest` **64 条断言**、`iosArm64` 编译都在门里。

它**还不是一张好看的谱**：没有纵向避让、没有符干/符桁/连音线弧/临时记号/调号拍号宽度，
反复段落只印一遍但**还没画反复记号**。这些明确列在第 7 节，不是「应该没问题」。

| 文件 | 职责 |
|---|---|
| `core/layout/.../LayoutRules.kt` | 全部阈值（线距、弦距、留白、间距系数、字形尺寸）。算法函数里不写魔数 |
| `core/layout/.../LayoutModel.kt` | 线性事件 → 列 → 断行 → 两端对齐 → 页面几何；每条规则的判据写在这里 |
| `core/layout/.../GlyphFactory.kt` | 字形装配（骨架字形），坐标只从 `event_x` 派生 |
| `core/layout/.../ScoreLayoutEngine.kt` | `LayoutEngine.build` 实现、前置条件、预算/取消、`built_from`、`layout_id` |
| `core/layout/.../ScoreLayoutResult.kt` | `LayoutResult` 实现；额外提供按 system 失效（实现扩展） |
| `core/layout/src/commonTest/...` | **64 条断言**（结构 / event_x / 断行 / 分页 / 反复与映射 / 避让 / 加线 / 契约边界 / 性能） |

---

## 1. 输入契约与拒绝路径

```kotlin
fun build(score, timeline, fingering, vp, mode, opts = LayoutOptions()): LayoutResult
```

前置条件（不满足一律抛 `ContractPreconditionException`，`contract = "build"`）：

1. `vp.width_px > 0 && vp.height_px > 0`；
2. `timeline.score_revision == score.score_revision`（过期时间轴**必须拒绝**）；
3. `score.score_revision == fingering.timeline_revision`（过期指法拒绝）；
4. `timeline.events[i].linear_index == i`（`LinearTimeline` 的不变量；实现拿线性序号当映射
   数组的下标，破坏它就没法保证每个序号都有谱面位置）；
5. 每个线性事件都能按 `note_id` 在乐谱里找到谱面事件，且它的 `score_measure_index` 与该事件
   所在小节一致——否则 `eventX(li)` 无处可指；`note_id` 在乐谱里重复也让映射有歧义，一并拒绝。

**指法缺失不拒绝**：指法未就绪（候选为空）时用 Event 上已选定的字段继续出谱（契约要求
「谱面先出来」）。指法按 `note_id` 关联：一个谱面位置只有一处指法，同一 `note_id` 的多个
`FingeringAssignment`（反复时每遍一条）取 `linear_index` 最小的一条，保证确定性。

取消与预算：`opts.cancellation` 在若干处轮询（摊平后、分列后、每 64 个 system），
`opts.time_budget_ms`（默认 200）按实测耗时判定，超了抛 `BudgetExceededException`。

---

## 2. 横向坐标只有一个来源（F-04 / 契约 H5）

**列（`LayoutColumn`）= 同一个谱面位置**：同一小节、同一 onset 的全部事件。
一列只有一个 x，列内所有事件（和弦音、多声部同时发声）共享它。

- `SystemLayout.event_x` 按**印出来的事件**逐项排列（一列内的和弦音各占一项、值相同）；
- `LayoutResult.eventX(li)` 先查「线性序号 → 谱面位置」映射，再读同一项，**逐位相等**，
  不是「差 <0.5 px」；
- 无反复时线性序号在行内连续，`event_x[li - span.from]` 恰好等于 `eventX(li)`；
  有反复时 `linear_index_span` 非连续（第 8 节），**只能用 `eventX`**，不要用减法当下标；
- 五线谱/六线谱/光标/高亮/批注锚点全部读它。`GlyphFactory` 里字形只做
  `x ± 字宽/2`，因此**符头中心、品位数字中心、pima 中心都精确等于 event_x**（测试逐 glyph 断言）。

按 system 取子集时返回的是**页面逻辑坐标**，不重新从 0 起算：同一列的 `event_x` 项与
`layout.eventX(li)` 完全相等，相邻间距差也是 0.0（无反复谱面上 `system(i).event_x[k]` 与
`layout.eventX(span.from + k)` 逐位相等，测试就是这么断言的）。

`PAGE` 与 `PERFORMANCE` 模式的断行、对齐完全相同（只依赖可用宽），因此 `event_x` 逐位相同；
只有 `SPREAD` 因为每页宽度减半会得到另一套（合法的）x。

---

## 3. 断行规则（`breakSystems` / `chooseBreakEnd`）

按优先级写死，只有这一套：

1. **只在小节线上断**：从装得下的最后一列往前找，取「能装下的最后一条小节线」。
   因此小节永远不会被切成两行，`measure_span` 天然是连续区间。
2. **当前小节装不下就整行溢出**，不把小节内部当断点。
3. **延音链封边**：`tie.tie_group_id` 相连的事件之间的所有边界都禁止断（`blockedBoundaries`）。
   若范围内没有可用小节线，**向后扩到第一条可用小节线**——溢出优先于拆延音。
   - 连音线（`slur_ids`）**不**封边：制谱惯例允许连音线跨行（F-03 把两套结构分开）。
   - 同一条延音链的列在**记谱顺序**里单调递增，所以「取该 group 的首末两列」就是要封的区间；
     旧框架的「按遍切链」是「印两遍」的补丁，已随 RFC-2026-003 删除。
4. 最后一个 system 允许不满（是否拉满见第 4 节）。

排版按记谱顺序，行内小节号只会单调前进，因此**不需要**「反复回跳强制换行」这类规则
（旧框架的 `forcedBreakColumns` 已删）。

取消检查粒度：每 64 个 system 一次（`CANCEL_CHECK_INTERVAL`）。

---

## 4. 间距模型与两端对齐

```
gap(i) = (minimum_note_spacing_spaces
          + quarter_note_extra_spacing_spaces × sqrt(到下一个列的 tick 差 / ticks_per_quarter))
         × space_px          上限 maximum_note_spacing_spaces
```

默认：最少 2 space，四分音符额外 1.6 space → **四分音符间距 3.6 space = 28.08 px**（线距 1.50 mm 时）。

- 用**记谱位置的绝对 onset 之差**（`measure.start_tick + event.onset_tick`）。列的位置只由
  记谱结构决定，与遍数无关——反复不会让同一列得到两个 x。
- 为什么 sqrt：严格按时间比例会把 16 分音符挤成一条线，按对数会让长音太短；sqrt 是制谱惯例的折中。
- 坏数据（记谱时间不单调）时退回「本列时值」，不让间距塌成 0。

两端对齐：除最后一个 system 外，按间距**比例**把剩余宽度摊进去，并强制最后一列精确落在右边界
（不留浮点尾巴）；最后一个 system 不拉满（契约允许，也避免单行被拉成稀疏谱）；
自然宽已经超过可用宽（延音造成的溢出）时**不压缩**——压缩会把间距压到最小值以下，比溢出更坏。

---

## 5. 纵向几何与分页：为什么是 7 行而不是 9 行

**T-0303 重算过**（`staff_to_tab_gap_spaces` 2.0 → 4.0，给低音区的 2 条加线留位置；
推导见 `renderer.md` §6.7b）。一个 system 的内容高（以 space 为单位）：

```
五线谱 4（5 线，线距 1 space）
+ 空隙 4（staff_to_tab_gap_spaces；原 2）
+ 六线谱 5 × 2（6 弦，弦距 2 space）= 10
= 18 space（原 16）
system 重复间距 = 18 + 上留白 3 + 下留白 2 = 23 space（原 21）
```

线距 1.50 mm、5.20 px/mm → 1 space = 7.8 px → 23 space = **179.4 px**。
iPad Pro 13" 竖屏逻辑分辨率 1032×1376，页边距 6 space = 46.8 px：

```
可用高 = 1376 − 2×46.8 = 1282.4 px
1282.4 / 179.4 = 7.15  → 每页 7 行（T-0303 前是 7.83 → 同为 7 行）
```

反事实：若把六线谱弦距改成**五线谱的 1 space**，内容高变 13 space（原 11）、重复间距 18 space = 140.4 px，
`1282.4 / 140.4 = 9.13` → **每页 9 行**（T-0303 前是 10 行：空隙多了 2 space，商从 10.27 掉到 9.13）。
这一条是 spike T-0005「弦距 2 space 会把整页行数压下去」在实现里的落点，`LayoutPageTest`
两条断言分别钉住 7 与 9（且断言内容高差恰好 5 space——两档只差弦距，空隙相同）。

水平方向同一条约束，但**首列要让过谱号**（T-0303，(a)）：可放音符的宽度 =
`usable_width − system_indent_spaces`（0.3 + 2.8 + 1.2 = 4.3 space，见 §6）。

- 1.50 mm：可用宽 938.4 px，扣掉 33.5 px 后 904.9 px；8 小节需要 31 × 3.6 space = 111.6 space
  = 870.5 px ≤ 904.9 → **仍是每行 8 小节 = 25 个 system = 4 页**（与 T-0303 前相同）。
- 2.88 mm：页边距按 space 放大到 89.9 px，可用宽 852.3 px，扣掉 indent 64.4 px 后 787.9 px；
  4 小节需要 15 × 3.6 space = 808.5 px > 787.9 → **3 小节/行 = 67 个 system / 23 页**
  （T-0303 前是 4 小节/行 = 50 system / 17 页）。
  **旧值放得下 4 小节，是因为首列音符压在谱号上**（renderer.md §6.7a 的 bug）；
  修掉重叠必然要付这段横向空间。若要在大线距下保住 4 小节/行，该调的是
  `page_margin_spaces` 或给演奏模式一套更小的边距规则，**不是**把首列塞回谱号底下。

三种 `LayoutMode` 只影响分页几何（`PageGeometry`）：

| mode | 页面几何 | 分页 |
|---|---|---|
| `PAGE` | 整页 = 视口 | 每页 `pageCapacity` 个 system |
| `SPREAD` | 横屏：两页左右并排（各半宽，中缝 8 space）；竖屏：两页上下叠放（各半高，宽度不变） | 每页 `pageCapacity` 个 system |
| `PERFORMANCE` | 与 `PAGE` 相同 | **一行一页**，渲染层直接裁切当前行 |

竖屏双页宽度不变 → `event_x` 与单页逐位相同；横屏双页每页半宽 → 断行重排（`event_x` 变，合法）。

---

## 6. glyph 坐标约定（渲染层必读）

契约只给了 `Glyph(x, y, width, height, text, kind, event_linear_index)`，没写坐标锚点。
本实现定下来的是：

- **`x / y` 是字形包围盒的左上角**（不是基线、不是中心、不是相对 advance）。页面逻辑坐标，左边缘 = 0。
- 文本型字形的 **`height` 就是字号**（Skia `FontSize` 直接用它），**不要**按 advance 判字号
  （spike §2.3：20 px em 下 `fingering1` 的 advance 只有 7.6 px，但墨迹高 1.14 em）。
- 事件字形（`notehead` / `rest` / `fret_number` / `left_finger` / `right_finger`）的
  **中心 = event_x**，且都带 `event_linear_index`；与事件无关的字形（谱线、谱号、小节线）为 `null`。
- 尺寸（space）：符头 1.18 × 0.95；文字字号 1.30，单字符估算宽 0.62（只用于留白）；
  谱线粗 0.085；小节线粗 0.12；加线宽 1.70。全部来自 `LayoutRules`，渲染层不要各算一套。
- 谱线：五线谱 5 条，`y = staff_top + i × 1 space`（i = 0..4）；六线谱 6 条，
  `y = tab_top + (string − 1) × 2 space`，**1 弦在最上、6 弦在最下**。
- **首列让过谱号**（T-0303）：谱号占位 `x = page_margin + clef_inset_spaces`（0.3 space）、
  `width = clef_width_spaces` = **2.8 space**（覆盖 Bravura 墨迹实宽 2.68 space）；
  首列中心 `event_x[0] = page_margin + system_indent_spaces`（0.3 + 2.8 + 1.2 = **4.3 space**），
  因此符头左缘在谱号占位盒右缘之外。**谱线仍从 `page_margin` 画起**（谱号画在谱线之上、
  首列之前），真正被内缩的只有「可放音符的那一段」。
- **加线（`ledger_line`，T-0303）**：谱表外的音按线位补短横线。线心 = `y + height/2`、
  线粗 = `height`、横向以 `event_x` 为中线、宽 1.7 space（符头 1.18 + 每侧 0.26 出边——
  取 1.2 时符头会把线整条盖住，见 `LayoutRules.ledger_line_width_spaces`）。
  线位是半 space 的偶数倍：谱表下方 −2、−4…（C4 = 1 条、A3/G3 = 2 条），上方 +10、+12…。
- 五线谱音高基准：**最下面一条线 = E4**（`VerticalMapper.E4_DIATONIC_INDEX`），
  自然音级差 1 个 → 半个 space。休止符画在第三线附近。
- 小节线：列间小节线画在「前一列到本列的中点」；行尾小节线画在内容右边界
  （对齐行 = 可用宽右边界；不对齐的末行 = 最后一个音 + 2 space）。
- `glyph_id` 形如 `s{systemIndex}-g{序号}`，同一 system 内唯一；`glyphs` 的**顺序是固定的**
  （先五线谱线、再六线谱线、再谱号、再逐列事件与列间小节线、最后收尾小节线），
  所以同输入的 `glyphs` 列表逐字段相等（幂等断言依赖这一点）。

`kind` 当前会出现：`staff_line`、`string_line`、`ledger_line`、`clef`、`notehead`、`rest`、
`fret_number`、`left_finger`、`right_finger`、`barline`、`accidental`、`position`、
`stem`、`flag`、`beam`、`tie`、`slur`。契约示例里的 `other` 仍**未产出**。
（`position` 是 L-D9 新增的开放 kind；`tie`/`slur` 的几何编码见
[`route-arcs.md`](route-arcs.md)。）

`Glyph.kind` 在契约里是**开放字符串**（`contracts/idl/Model.kt` 的 KDoc 与
`layout-result.schema.json` 都只给了示例列表，没有 enum），所以新增 `ledger_line`
**不需要改契约**、也不需要 A0 盖章；但示例列表因此少了这个名字，A0 同步一下文档即可
（本轮不动 `contracts/`）。

---

## 7. 未做（以及它会怎么坏）

按对用户体验的影响排序，都属于 T-0301 / T-0306 或后续卡：

1. ~~**纵向避让**~~ → **已完成（T-0301，提交 53872b7 / 0d58485）**，**T-0303 增补**：
   符头/休止符/加线**落进标记带时**当固定障碍（`VerticalPriority.blocksMarkers`），
   标记绕开它们；结构线（谱线/弦线/小节线/谱号）仍然不是障碍——品位数字必须居中在弦线上。
   现在走「发射草稿 → 逐列避让 → 装配」三阶段，`VerticalAvoidance.kt` 按七级优先级排布：
   符头与谱线 > 临时记号/调号/拍号/谱号 > 延音线/连音线 > 品位数字 > 左手圈号 >
   右手 pima > 力度速度表情；第 1–3 级不可移动。纵向方向：圈号在上、品位数字居中弦线、pima 在下。
   每列取「锚点 + 已放置盒的正上/正下方边界点」为候选，选最近位移；位移上限 4 space。
   极端拥挤不抛异常，丢弃并记账（不变式：留下的最高 rank ≤ 丢弃的最低 rank）。
   实测整页 200 小节 / 800 列 / 2400 标记 **0.138–0.147 ms**（预算 5 ms）。
   **只改 y，x 一律来自 `event_x`**——测试钉住了「event_x 不受标记数量影响」。
2. **空小节不占宽度**。没有事件的小节不产生列，因此不出现在行宽里，只在 `measure_span` 里记账；
   谱面上会表现为「小节号连续但少一条小节线」。修法要引入「空小节占位列」，会动断行与对齐，属于新卡。
3. **反复在页面上看不出来**（见第 8 节）：段落只印一遍是对的，但**没有画 `|:` `:|` 与一二房**，
   读者看不出哪里要反复。渲染层要画反复记号，需要「反复记号在谱面上的位置」，
   目前 `LayoutResult` 里没有（时间轴只给线性序号 → 位置，不给记号）。
4. ~~**谱表外加线**~~ → **已完成（T-0303）**：`ledger_line`（第 1 级、不可移动），
   线位由音高算（§6），谱表间隙提到 4 space 给它留位置（§5）。
   仍缺：符干、符桁、连音线弧、临时记号、调号/拍号/速度记号宽度；谱号只占位不画字形
   （渲染层按 SMuFL 4 space 尺度自己画）。
5. 末行不拉满、慢速乐段不压缩；没有手工断行覆盖（「宁可挤一点也不换行」）。
6. 断行不感知旋律/乐句；没有「避免连续 3 行在同一位置换行」一类审美规则。
7. `LayoutOptions.rules_version` 只记录进 `built_from`（缓存键），**不切换规则**：
   几何永远来自构造 `ScoreLayoutEngine` 时传入的 `LayoutRules`。没有规则注册表，也不假装有。
8. `invalidate(reason)` 契约上没有行号 → 只能整页失效。实现里额外给了
   `ScoreLayoutResult.invalidateSystems(reason, indices)`（按 system 脏集），但消费方拿到的静态类型是
   `LayoutResult`，看不到；要真用局部重绘得走 RFC 扩到 `LayoutResult`（A0 已裁决「暂不扩」）。

---

## 8. 反复谱面：按记谱顺序只印一遍（RFC-2026-003）

**这是本卡最容易被带偏的一条，写清楚：**

- 排版遍历 `score.measures` **一次**，每个小节在谱面上**恰好出现一次**。`|:` `:|` 只影响演奏，
  不影响印出来的内容——一首 32 小节、反复 5 次的曲子仍然印 32 小节，不是 160 小节。
- `timeline` **不进几何**：它只用来建「线性序号 → 谱面位置」的映射
  （`LayoutModel.columnByLinearIndex`；结果是 `ScoreLayoutResult.columnIndexOf / systemIndexOf`，
  内部 API，渲染层用 `eventX` 就够）。
- 同一 `note_id` 的多遍映射到**同一个列**，因此 `eventX(li)` 对多遍返回同一个 x。
  光标跟随的正确用法是「取播放头所在 `linear_index` 的 `eventX`」——多遍共享 x 是期望行为。
- `linear_index_span` 因此可能**非连续**：一行里既有第 1 遍的 m0..m1、也有第 2 遍的 m0..m1 时，
  区间是 `0..23`，但中间 `8..15` 印在别的行。`event_x` 按印出来的事件逐项排列，
  所以 **`event_x[li - span.from]` 只在无反复（行内线性序号连续）时成立**。
  `LayoutTimelineTest.linear_index_span_may_be_non_contiguous_inside_one_system` 用
  「400 px → 两行、第一行 span 0..23 但只有 8 项 event_x、linear 8 在第二行」把这条钉住。
- `measure_span` 按记谱顺序推进，单行 `from <= to`、相邻行不前移也不重叠；
  `applyMeasureCoverage` 补齐空小节与首尾 → 契约的「覆盖全部小节且不重叠」**现在自然成立**
  （旧框架下这一条与「有反复的谱面」互斥，RFC-2026-003 消掉了那个冲突）。

### 8.1 旧框架删掉了什么（防止有人再补回来）

按演奏顺序展开时，两个「补丁规则」是必须的；现在它们都是错的：

| 旧规则 | 为什么要删 |
|---|---|
| 反复回跳强制换行（`forcedBreakColumns`） | 只在「一行跨越两遍、小节号先增后减」时才必要；按记谱顺序排版不会发生 |
| 延音链按「播放顺序相邻」切链 | 只在同一条 group id 被印两遍时才需要；现在每列只出现一次，首末两列即全链 |

### 8.2 还没做的：反复记号本身

谱面只印一遍，但**没有 `|:` `:|`、没有一二房、没有双小节线**，读者看不出哪里要反复。
这属于渲染层（T-0306）；它需要的数据（记号在小节里的位置）契约里还没有。

---

## 9. 性能实测（以及怎么复现）

环境：macOS 27.0.1 / arm64 / OpenJDK 21.0.2，200 小节 × 4 事件 = 800 事件的谱面，
预热 3 次后 7 次取中位数，四轮：

T-0303 重测（2026-12-14，同一台机器，同一条命令）：

| 场景 | 实测 | system / 页 |
|---|---|---|
| 线距 1.50 mm（竖屏整页） | **1.4–2.1 ms** | 25 / 4（不变） |
| 切到 2.88 mm | **1.3–1.9 ms** | **67 / 23**（原 50 / 17，见 §5 的横向重算） |
| 2.88 mm 演奏模式 | **1.2–1.5 ms** | **67 / 67**（原 50 / 50） |
| 纵向避让（800 列 / 2400 标记） | **0.13–0.24 ms**（预算 5 ms） | — |

预算 200 ms（N-06），最慢 2.1 ms → **余量 ≥95 倍**。
system 数变多是「首列让过谱号」的直接后果（§5），不是排版变慢。
比「按演奏顺序展开」那一版慢约 0.3 ms：多的是按 (小节, onset) 分列时逐小节摊平、
把「线性序号 → 列」映射建出来（`HashMap` + 800 次查找）、以及谱面事件要保留
`linear_indices` 列表（同一音多遍）。单声部小节不再重复排序（`Measure.scheduledEvents`），
这是把那 0.3 ms 压回去的主要一招。

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew :core:layout:jvmTest --tests '*LayoutPerformanceTest*' --rerun-tasks --no-build-cache
# 打印在 core/layout/build/test-results/jvmTest/TEST-...LayoutPerformanceTest.xml 的 <system-out> 里
```

⚠️ 数字是 **JVM 单线程**的；iOS 只验证了编译，没测运行时性能（spike 的数字来自模拟器/桌面，
不要拿来当 iPad 真机数）。

---

## 10. 断言地图（64 条）

（数字是 `./gradlew :core:layout:jvmTest` 跑完 `build/test-results/jvmTest/*.xml` 的实测条数，
不是估值。T-0301 加进来时这张表漏了 `LayoutAvoidanceTest`，T-0303 一并补齐。）

| 测试类 | 条数 | 钉住的东西 |
|---|---|---|
| `LayoutStructureTest` | 15 | 覆盖完整不重叠、递进 span、纵向不重叠、越界、失效标记、过期拒绝、空指法/空谱、幂等（逐位）、两端对齐（首列 = 左边界 + 谱号缩进、谱线仍从页边距起）、**首列让过谱号**、glyph 结构、休止符、和弦共享一列 |
| `LayoutEventXTest` | 5 | 五线谱/六线谱两条读路同值（0.0 容差）、子集坐标与整页相等、PAGE/PERFORMANCE 断行与 x 相同、SPREAD 重排后子集不变、glyph 中心 = event_x（含 `ledger_line`） |
| `LayoutLineBreakTest` | 4 | 无延音时按小节线断、跨小节延音不拆、连音线不封边、延音封边后提前断行 |
| `LayoutPageTest` | 4 | 每页 7 行（2 space 弦距 + 4 space 空隙，23 space/行）、1 space 时 **9 行**（反事实对照）、竖屏双页堆叠且 x 不变、横屏行数更少 |
| `LayoutTimelineTest` | 9 | **反复只印一遍**（与非反复版 system / 小节区间 / event_x 逐位相同）、同一 note 的多遍共享 x 与列（且回跳点 x 变小）、映射覆盖全部线性事件且不同音不并列、`linear_index_span` 非连续、指法按 note_id 且一个音只印一处、过期时间轴拒绝、非连续线性序号拒绝、线性事件在乐谱里找不到时拒绝、时间轴变化改 layout_id |
| `LayoutAvoidanceTest` | 12 | 碰撞不重叠、带边界、高优先级不动、方向约定（圈上/数字中/pima 下）、同级整字高错开、极端拥挤按优先级丢弃并记账、位移上限、正常谱面零丢弃、幂等、x 不受标记影响、七级优先级表（含 `ledger_line` 与 `blocksMarkers`） |
| `LayoutLedgerLineTest` | 8 | **加线条数**（C4=1 / A3=2 / G3=2、谱表内 0、上方 +10 起）、线位网格、中心 = event_x 且比符头宽、同列共享只画一次、第 1 级不可移动且标记让路、低音区本列标记仍居弦线、休止符无加线 |
| `LayoutContractEdgeTest` | 5 | 取消、零预算、`built_from`（engine 0.4.0）、缓存键（viewport/mode/rules/revision）、按 system 失效 |
| `LayoutPerformanceTest` | 2 | 200 小节重排 ≤200 ms、避让 ≤5 ms（每次重新实测并打印） |

加断言时的约定：**不要**写「差不多个位数」的容差——坐标断言用 `0.0` / `1e-9`；
幂等断言用 `List.equals` 与 `toBits()`；所有断言都写在 `commonTest`（同一份在 jvm 与 iOS 上都要成立）。

---

## 11. 给下一张卡的接口点

**T-0301 纵向避让 — 已完成**
- 实现在 `VerticalAvoidance.kt`：`MarkerPriority` 七级枚举 + 逐列分配器 + `AvoidanceReport` 记账；
- 接入点是 `GlyphFactory.emitEventGlyphs` 的三阶段改写，只改 `y`，`x` 从 `event_x` 原样带出；
- 新增规则 `marker_max_displacement_spaces = 4.0`，`DEFAULT_RULES_VERSION` 1.0.0 → 1.1.0，
  `ENGINE_VERSION` 0.2.0 → 0.3.0（规则进 `layout_id` 哈希）；
- `ScoreLayoutResult.avoidance` 是实现扩展、非契约字段；
- 已知取舍：拥挤时低优先级**整类丢弃**（不变式干净，代价是六音密集和弦会丢掉全部 pima）；
  「就近」可能把圈号推到弦线下方（要严格分侧就得加侧向约束、牺牲可放置数）。

**T-0303 三处排版正确性 — 已完成（本轮）**
- (a) 首列让过谱号：`LayoutRules.system_indent_spaces`（0.3 + 2.8 + 1.2 = 4.3 space），
  `ScoreLayoutEngine` 用它算 `contentLeft / contentWidth`，**可放音符的宽度因此减少**；
  `clef_width_spaces` 2.0 → 2.8（覆盖 Bravura 墨迹 2.68）；
- (b) `staff_to_tab_gap_spaces` 2.0 → 4.0：每页 7 行不变，但 2.88 mm 下 4 小节/行 → 3 小节/行（§5）；
- (c) `ledger_line`：`GlyphFactory.emitLedgerLines` + `VerticalMapper.ledgerLineSteps`；
  第 1 级、不可移动；`VerticalPriority.blocksMarkers` 让符头/休止符/加线成为标记的障碍；
- 规则版本 1.1.0 → **1.2.0**，`ENGINE_VERSION` 0.3.0 → **0.4.0**（几何与字形集合都变了）。

**T-0302 按 system 取子集**
- 已实现：`LayoutResult.system(i)` + `eventX(li)`，子集内是页面坐标、相对间距不变；
- `PERFORMANCE` 模式已经是一行一页（`pages.size == system_count`，每页 1 个 system），
  渲染层放大时**不要再乘缩放写回坐标**，只做 `Glyph → 设备坐标` 的 `Transform`。

**T-0306 视觉回归 / A4 渲染层**
- 只画不算：x 只能来自 `event_x`，字母/数字的字号用 `height`；
- **高亮/光标**：同一 `note_id` 的多遍共享同一个 x（第 8 节）。想要「当前在第几遍」必须用
  `timeline.events[li].pass_number` 自己标，不能指望 x 区分；`Glyph.event_linear_index`
  取的是**最早一遍**的序号，别拿它当「当前播放位置」。
- 反复记号、谱号字形、符干符桁都需要新数据（见第 7 节第 3、4 条），不要在渲染层临时补算 x。
- `ledger_line` 已由排版层产出（T-0303），渲染层按谱线同一种画法落笔（线心 = `y + height/2`）；
  新增 kind 时记得在 `SystemPainter` 加一条分支 + 一条契约测试，否则会被记进
  `RenderStats.unknown_kinds` 而不画出来。

---

## 12. 踩坑记录（真正踩到的）

1. **`contracts/.snapshot` 与 `contracts/build/`**：G0 会跑 Gradle，`contracts/build/` 每次被改写；
   快照必须排除它（T-0004 已修），否则门禁结果不确定。
2. **`git status` 里 `core/musicxml/` 的未跟踪文件不是我的**：A2 的 MusicXML 导入在并行做，
   `git add core/layout/` 时不要手滑 `git add -A`（会把别人的半成品带进提交，也会让 G0 边界检查变红）。
3. **Gradle 构建缓存会让「重复跑性能测试」打印同一组数字**：`rm -rf build/test-results` 不够，
   要 `--rerun-tasks --no-build-cache`，否则你会以为性能稳定得像假的（第一次我就被这个骗过）。
4. **契约快照过期时的 G0 是红的**：A0 改契约后必须 `bash _ci/g0.sh --seal` 重新盖章，
   否则所有角色的 G0 都会报「契约被改动且没有 RFC」。
5. **「按演奏顺序排版」这个方向本身就是错的，而且错得很贵**：它推出「反复段落印两遍」，
   32 小节反复 5 次就印成 160 小节——产品直接用不了。它不是 A/B 方案里的一个选项，
   是第一版实现的前提错了。教训：**发现前提错就当轮停手**，别在错误框架上继续铺测试；
   这版为此删掉了两条属于旧框架的断言（回跳换行、按遍切链），而不是把它们放宽成「差不多」。
6. **改一个间距会连锁三处**（T-0303 实测代价）：把 `staff_to_tab_gap_spaces` 从 2 提到 4，
   除了行数（7 行没变，但 1-space 反事实从 10 行变 9 行）以外，还会改变**避让带的高度**，
   进而改变「六弦墙」这类极端拥挤断言的 placed/dropped 计数。同类还有：首列缩进会改变
   `usableWidth`，让窄视口断行断言的 fixture 宽度（320 px）连一整个小节都装不下。
   做法：**先算清楚要动哪几条断言、为什么动**，再改；不要为了「测试全绿」去放宽断言。
7. **`event_x.size == span 长度` 与「span 允许非连续」互斥**：`LayoutEngine.md` 的
   「对齐」条款与 `eventX` 的「等于 `event_x[li - span.from]`」仍是旧的连续假设
   （`SystemLayout` 的 KDoc 也还写着「长度 = span 长度」）。实现按「`event_x` 按印出顺序、
   `eventX` 查映射」落地：无反复谱面上两者数值仍然相同，有反复时只有 `eventX` 可用。
   **契约文档需要 A0 同步**（已上报），实现没有为了让文档自洽而撒谎。
