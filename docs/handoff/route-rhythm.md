# 路线 L-D6b：符干、符尾、符杠与空心符头

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、进度与差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-accidental.md`](route-accidental.md)（L-D6a 临时记号）、
> [`route-min-width.md`](route-min-width.md)（L-D2 宽度模型）、
> [`route-diff.md`](route-diff.md)（L-D6/L-D10）。
>
> 后续（2026-12-16）：本文「未做」中的延音线/连音线弧已由 L-D6c 补上，见
> [`route-arcs.md`](route-arcs.md)；斜符杠已由 L-D6f 补上，见
> [`route-beam-slope.md`](route-beam-slope.md)；装饰音独立列与小符头/符干/斜杠已由
> L-D6g 补上，见 [`route-grace.md`](route-grace.md)。系统留白/gap 由 L-D6h 按行实测补上，见 [`route-vertical-extents.md`](route-vertical-extents.md)。符杠缺口由 L-D6k 补上（[`route-beam-gap.md`](route-beam-gap.md)）、装饰音类型/符尾由 L-D6l 补上（[`route-grace-types.md`](route-grace-types.md)）；128–1024 分时值由 L-D6m 补上（[`route-short-rests.md`](route-short-rests.md)）。弧参与纵向测量等其余限制仍以本文为准。

---

## 0. 一句话结论

L-D6 的节奏字形落地：`GlyphFactory` 从契约 `Event.duration_tick` 推导基本时值
（全/二分/四分/八分/十六分/三十二分/六十四分，附点向下取整），按 `stem_direction` 或
五线谱中线/和弦离中线距离决定符干方向，发射 `stem` / `flag` / `beam` 三种开放 kind；
二分与全音符的 `notehead.text` 记 `"half"` / `"whole"`，渲染层用 Bravura 二分符头
（空心）绘制。有效符杠组（至少两列、组内每个事件八分及更短）由
`Event.beam_group_id` 给出：组内不逐音符尾，符干统一到由整组最高/最低音决定的水平
符杠；十六分及以上按层数发多层符杠，混合时值只对需要的连续列发次层符杠（单列用
短桩）。符杠组加入断行禁断（与延音链同一套差分标记），组不会被切到两行。

`core:layout` 121→142（+21）、`ui` 81→83（+2），全仓 `jvmTest` **1315 例全绿**；
视觉回归扩到 **12 个用例**，旧 11 张因新增符干全部按新规则重出并逐张查看，新
`12-rhythm` 覆盖全/二分、符干上下、逐音符尾、八分/十六分符杠；重跑 **12/12 全 0 px**。
iOS arm64 与 Android `assembleDebug` 编译通过。（上段是 L-D6b 当时状态；此后
L-D6c 弧、L-D6d 附点、L-D6e 休止符时值、L-D6f 斜符杠、L-D6g 装饰音小符头/符干/
斜杠均已落地；L-D6h 补上逐行纵向实测（上/下留白与 gap）；L-D6i 力度、L-D6j 调号/拍号、
L-D6k 符杠缺口、L-D6l 装饰音类型/符尾/斜杠语义、L-D6m 128–1024 分时值均已落地。
仍缺弧参与纵向测量。**L-D6 的时间/字体项已全部补齐**。）

## 1. 路线规格与差异

《双谱表排版技术路线》：

- §5.3 / §6.2：符头、符干、符尾、符杠属于五线谱侧必需字形，必须由排版层产出，不能由
  渲染层临时画；
- §4.2–4.3：`width5` 包含符干/符尾宽度（L-D2 已预留临时记号与加线，符干/符尾留待本批）；
- §7.x：符头/符干/符尾/符杠决定节奏，标注层级（`NONE` 等）不能隐藏它们；
- L-D10 的测试场景要求「高把位密集 16 分」可用（本批只给机制与单元测试，未补整页场景）。

L-D6a 之后的状态：`GlyphFactory` 只发 `staff_line`/`string_line`/`ledger_line`/`barline`/
`clef`/`notehead`/`rest`/`fret_number`/`left_finger`/`right_finger`/`position`/`accidental`；
所有符头都是实心黑符头、没有符干/符尾/符杠；`ui/SystemPainter` 对 `stem`/`beam` 等
kind 走未知跳过。契约 `Event` 已带 `stem_direction`（枚举 UP/DOWN）与 `beam_group_id`，
无需改契约。

## 2. 裁决（ADR-049）

### 2.1 时值、符头填充与方向

- 基本时值由 `duration_tick / ticks_per_quarter` 向下取不大于它的最大值：全=4、二分=2、
  四分=1、八分=0.5、十六分=0.25、三十二分=0.125、六十四分=0.0625（四分音符为 1）。
  附点/连音时值因此落到正确的基本时值；附点本身仍由后续批次/契约 PATCH 处理。
  0 tick（装饰音）不发射任何节奏字形，避免把装饰音误判成某个时值。
- `NoteValue` 的内部枚举同时给出 `flags`（0/1/2/3/4）与 `needsStem`；全音符无符干，
  二分/全音符 `isOpenHead`。`notehead.text` 只在这两种写 `"half"` / `"whole"`，
  其余为 null（实心）。
- **全音符也用二分符头字形**：Bravura 的 `noteheadWhole` 墨迹宽 1.688 space，会超出
  排版盒 1.18 space；二分/全音符的区分由「有没有符干」完成。这个取舍避免在 L-D6b
  里同时改符头宽度模型与 x。
- 方向优先级：`Event.stem_direction` 显式值 > 符杠组方向 > 单列默认方向。单列默认：
  中线以下向上、中线以上向下；跨中线和弦看哪侧离中线更远，相等时向下；和弦（同列）
  共用一根符干，取列内第一个显式声明（没有就用整列音符算默认）。多声部同 onset 也
  按同列处理（本批不做按声部拆符干），记为限制；**L-D11 已补**按声部分组，见
  [`route-multivoice.md`](route-multivoice.md)。

### 2.2 符干几何

- 符干实心矩形，宽 `stem_thickness_spaces=0.10`（渲染层按 `fillRect`）。
- 向上：`x = event_x + 符头半宽 − 符干粗`，从本列最低符头中心起，向上伸到
  「本列最高符头中心 − stem_length」；向下相反，`x = event_x − 符头半宽`。
  `stem_length_spaces=3.5`。
- 符干端点/长度只由排版层决定（修复了「渲染层算 x」的接口方向，F-04 仍成立：x 只从
  `event_x` 派生）。
- 符干在 `NONE` 标注层级也发射：它决定节奏，不是指法提示。

### 2.3 符尾（`flag`）

- 每个未成杠的八分及更短音符发一个 `flag` 字形；`text` 是开放语义 token
  `"eighth_up"` / `"sixteenth_down"` 等，渲染层 `Smufl.flag(token)` 映射到 Bravura
  U+E240..（`eighth`/`sixteenth`/`thirty_second`/`sixty_fourth`；L-D6m 起时值枚举
  扩到 128–1024 分，对应 `hundred_twenty_eighth`…`thousand_twenty_fourth`）。
- 只从符干右缘向右伸，因此**只扩大右包络**：上符干 `+0.59 + 1.25 = 1.84` space，
  下符干 `−0.59 + 0.10 + 1.25 = 0.76` space；`flag_width_spaces=1.25`，
  `flag_height_spaces=3.9`（盒只是元数据，渲染按真实字体墨迹对齐）。
- 关键渲染约定：**上符干的墨迹从杆端向下、下符干从杆端向上**（SMuFL flag 的 origin
  在杆端）。`SystemPainter.drawFlag` 不按盒中心对齐，而是把墨迹顶（上）/底（下）对到
  `glyph.y`（上）/`glyph.y + glyph.height`（下）；否则多旗符尾会跑到杆端之外。
  无音乐字体时退化为一条从杆端向右的短斜线。
- 同列和弦只发一个符尾（与共用符干一致）。

### 2.4 符杠（`beam`）

- 有效符杠组：至少跨两列，且组内每个事件都有符尾（八分及更短），且没有休止/装饰音。
  单列组、含四分/二分/全音符的组不算有效；这些事件退回逐音符尾，不画「跨不过去」的
  符杠。
- 组方向取组内第一个显式 `stem_direction`，否则用组内全部音符的离中线距离定；组内
  所有列的符干共用这个方向。
- 符杠高度：以组内最高音/最低音中心为基准，再伸 `stem_length`；上符干组符杠在顶、
  下符干组在底。组内所有符干延伸到主符杠内缘（主符杠覆盖杆端，视觉上连续）。
- 主符杠跨全组；第 2..N 层只覆盖 `flags > level` 的连续列：连续 2 列以上发跨段，
  单列（例如 16 分夹在八分中）发短桩，短桩在组首向右、组尾或孤立时向左
  （`beam_stub_width_spaces=1.25`）。
- 符杠是**水平矩形**（`beam_thickness_spaces=0.50`，`beam_gap_spaces=0.25`）；斜杠
  和符杠缺口未做。
- 符杠组加入断行禁断：`blockedBoundaries(columns, ticksPerQuarter)` 现在同时读延音链与
  有效符杠组，用差分数组把组内首末列之间的边界全部封住（单列/无效组不封）。与延音链
  一样，宁可让这一行溢出也不拆符杠组。
- 符杠组只按 `beam_group_id` 分组；同一列若同时属于两个有效组（多声部同 onset）取
  列内第一个出现的组（记为限制）；**L-D11 已补**按声部分别成组。

### 2.5 横向宽度与规则版本

`MinWidthModel` 构造参数增加 `ticksPerQuarter` 与 `beamedGroups`（`SpacingModel` 传入
`Rhythm.validBeamGroupIds` 的结果）。逐音符尾（不在有效符杠组内）时：

- `width5` 名义宽度 = 符头宽 + 临时记号宽（如有）+ `flag_width_spaces`；
- 实际右包络 = max(符头/加线半宽, 符干右缘 + `flag_width_spaces`)，左包络不变；
- 有效符杠组内不逐音符尾，因此不额外计符尾宽；符杠只在列间，不超出列包络；
- `stem` 位于符头半宽内，本身不增加宽度；TAB 侧 `widthT` 未加符干（符干在五线谱侧）。

`LayoutRules` 1.6.0→1.7.0（新增 7 个字段：`stem_length_spaces=3.5`、
`stem_thickness_spaces=0.10`、`flag_width_spaces=1.25`、`flag_height_spaces=3.9`、
`beam_thickness_spaces=0.50`、`beam_gap_spaces=0.25`、`beam_stub_width_spaces=1.25`；
全部带非负/正值校验），`ENGINE_VERSION` 0.9.0→0.10.0；契约未改。

### 2.6 渲染层接口（`ui`）

- `SystemPainter` 的 `when` 新增 `stem`（实心矩形）、`beam`（实心矩形）、`flag`
  （SMuFL 文字）；`drawNotehead` 按 `glyph.text` 选 `NOTEHEAD_HALF`（`"half"` /
  `"whole"`）或 `NOTEHEAD_BLACK`（其余/空）。
- `Smufl` 新增 `NOTEHEAD_HALF`、`notehead(style)`、`flag(token)`。
- 渲染层不改 `event_x`、不重算符干长度；`stem`/`beam` 的盒全部来自排版层。
- 未知 kind 跳过的行为不变；原来的测试用 `"stem"` 当未知 kind 样例，现改为 `"tie"`。

## 3. 验证

| 项 | 结果 |
|---|---|
| `:core:layout:jvmTest` | 121→**142**（新增 `RhythmGlyphTest` 21 例：时值/方向、空心符头、逐音符尾、和弦共享、休止符、NONE 层级、八分/十六分/混合符杠、无效组回退、断行禁断、宽度/包络与间距） |
| `:ui:jvmTest` | 81→**83**（`Smufl` token 映射 + 渲染层符干/符杠/符尾落笔与杆端对齐） |
| 全仓 `jvmTest` | **1315 例全绿**（0 失败/0 错误/0 跳过） |
| 视觉回归 | 12 用例；旧 11 张按新规则重出并逐张查看，`12-rhythm` 新增；**12/12 全 0 px** |
| 平台编译 | iOS arm64、Android `assembleDebug` 通过 |
| 排版性能 | 200 小节/800 事件整曲：1.50 mm **3.4 ms**、2.88 mm **3.0 ms**、演奏模式 **2.3 ms**（预算 200 ms；`RhythmPlan` 全局只算一次、所有 system 复用） |
| G0 | 本批 A3 实现/测试、A7 视觉、A0 文档提交分别通过（见 `git log`） |

视觉回归的旧 11 张并非「行为回归」：所有四分音符在本批之前没有符干，本批按路线补上
符干；符头、TAB 数字、圈号、pima、x 坐标与分页均不变。新用例 `12-rhythm` 的 12 个
事件：全音符 1（空心无符干）、二分 2（空心有符干、一上一下）、十六分 4（两层符杠）、
八分 2（一层符杠）、未成杠八分 2（两个符尾）、四分 1（一根符干）——共 11 根符干、
3 条符杠、2 个符尾、3 个空心符头；结构自检逐项断言。

## 4. 已知限制

1. **符号形状**：符杠已可倾斜（L-D6f，见 `route-beam-slope.md`）；仍无符杠缺口、
   折线，未按斜率避让相邻符头；
2. **系统留白（L-D6h 已补上）**：符干/符杠可能超出谱表上方（显式上符干或跨中线和弦
   的高音）；L-D6h 起逐行按实际字形实测上/下留白与 staff↔tab gap（只增不减、按实际
   pitch 分页，见 [route-vertical-extents.md](route-vertical-extents.md)）；弧参与测量已由 L-D6c 补记落到（[route-arc-extents.md](route-arc-extents.md)、ADR-067）；
3. **多声部**：L-D11 已按 `voice_index` 拆符干/符尾/符杠，并让符尾宽度与弧方向按
   声部判断；同 onset 三声部仍只有左右两个符干位置，装饰音和弦仍共用一根符干，
   带符杠和弦的组方向仍只看带 `beam_group_id` 的音（见
   [`route-multivoice.md`](route-multivoice.md)）；
4. **装饰音**：L-D6g 已画小符头/缩小的符干/斜杠并独立成列；L-D6l 起契约 1.2.0 的
   `grace_type`/`grace_slash` 驱动 1–8 层缩放符尾（eighth–1024th）、斜杠开关与缩放附点
   （[`route-grace-types.md`](route-grace-types.md)）；仍不连杠，quarter+ 仍画小黑符头/符干；
5. **休止符**：L-D6e 已按 `duration_tick` 画全/二分/四分/八分/十六分/三十二分/六十四分；128–1024 分已由 L-D6m 补上，`display-step` 未进契约；
6. **附点**：L-D6d 已补 `Event.dots`（契约 1.1.0）与附点字形；和弦第二度点仍不横向错开；
7. **连音线/延音线弧**：L-D6c 已发 `tie`/`slur`；L-D6c 补记起弧参与行高/gap 实测（[route-arc-extents.md](route-arc-extents.md)、ADR-067），多弧错层与行内避让未做；
8. **L-D10 场景**：高把位密集 16 分的整页/视觉场景未补；本批只加了单元测试与
   `12-rhythm` 视觉用例；
9. **真实导入谱**：未逐页复核（上一批已记）；OMR/MusicXML 的 `beam_group_id` 是否
   完整保留要看上游，本批不修上游；
10. **符干/符尾/符杠与纵向避让**：这些 kind 未进 `VerticalAvoidance` 的优先级/障碍集合
    （未知 kind 原样保留）；当显式下符干/符尾探入 TAB 标记带时，低优先级标记不会因它
    让路（当前默认方向与视觉用例中未出现重叠）。

## 5. 下一步

1. L-D6c 连音线/延音线弧已完成（`route-arcs.md`）；
2. L-D6d 附点已完成（契约 1.1.0 `Event.dots`；`route-dots.md`、ADR-051）；
3. 休止符时值字形已完成（L-D6e）；装饰音符干/小符头/斜杠已完成（L-D6g），装饰音类型/符尾/斜杠语义/缩放附点已完成（L-D6l，`route-grace-types.md`、ADR-064）；128–1024 分休止已由 L-D6m 补上；
4. 符杠缺口（系统上留白按符干重算已由 L-D6h 补上）；
5. L-D10 高把位密集 16 分整页视觉场景、带临时记号和弦场景。
