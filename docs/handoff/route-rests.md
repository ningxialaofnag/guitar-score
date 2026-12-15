# 路线 L-D6e：休止符时值字形

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、进度与差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-dots.md`](route-dots.md)（L-D6d 附点）、
> [`route-rhythm.md`](route-rhythm.md)（L-D6b 节奏字形）、
> [`route-diff.md`](route-diff.md)（L-D6/L-D10）。

---

## 0. 一句话结论

L-D6e 落地休止符时值字形：休止符不再一律画四分，而是按 `Event.duration_tick` 产出
`rest.text = whole/half/quarter/eighth/sixteenth/thirty_second/sixty_fourth`，渲染层映射
Bravura `U+E4E3..U+E4E9`。**不新增契约字段**：全小节休止用排版内部的小节时长上下文
判定（`onset=0` 且时值覆盖小节），所以 2/4、3/4、6/8 的全小节休止也画成全休止符。
全休止符挂在线 4、二分休止符坐在中线 3，其余休止符以中线为 SMuFL 原点；渲染层按
**原点**而不是墨迹中心落笔。**L-D6 仍是部分对齐**：装饰音符干、斜符杠/缺口、
128 分及更短休止仍未做（后续：128–1024 分已由 L-D6m 补上，见
[`route-short-rests.md`](route-short-rests.md)；装饰音类型/符尾由 L-D6l 补上）。

## 1. 为什么不能只按 `duration_tick` 取整

`Rhythm.valueOf` 把时值向下取整到基本时值（四分=1、二分=2、全=4）。对音符这没问题，
但休止符有两个额外语义：

1. **全小节休止**：制谱惯例不论拍号都在小节中央画全休止符。3/4 的全小节休止是
   1440 tick @ 480，向下取整得到二分休止（2 ≤ 3 < 4），形状会错。2/4 同理。
2. **同形不同义**：3/4 里真正的二分休止（960 tick）与「全小节只有 2 拍」不是一回事；
   只能由小节时长区分，不能把所有 960+ 的休止都当全休止。

因此 `Rhythm.restValueOf` 先看「从 0 开始且时值 ≥ 小节时长」→ 全休止，否则按
`duration_tick` 取基本时值；`duration_tick <= 0` 的异常/缺时值数据退回四分休止
（保持旧数据读法）。

小节时长不经过契约：`LayoutEvent` 新增内部字段 `measure_duration_tick: Tick = 0L`，
由 `layoutModel` 从外层 `Measure.duration_ticks` 带入。它只用于排版判定，不改
`Event`、不进 `layout_id` 契约输出。手工构造的 `LayoutEvent` 默认 0，不启用全小节判定。

## 2. 实现

### 2.1 时值与语义 token

- `Rhythm.restValueOf(event, tpq)`：非休止符返回 null；全小节休止返回 `WHOLE`；否则
  `valueOf(duration_tick, tpq) ?: QUARTER`。`Rhythm.valueOf` 本身仍对休止符/装饰音返回
  null，符干/符尾/符杠推导不会被休止符误触发。
- `GlyphFactory` 的 `rest` 字形：`text` 从 `null` 改为 `NoteValue.wire`
  （`whole`/`half`/`quarter`/`eighth`/`sixteenth`/`thirty_second`/`sixty_fourth`）。
  旧数据没有 token 的情况由渲染层退回四分。
- `Rhythm.restOriginAboveMiddleSpaces(value, rules)`：全休止符返回
  `whole_rest_staff_position_steps × 0.5`（默认 2 步 = 1 space），其余 0。

### 2.2 竖直定位

SMuFL 的休止符 `y = 0` 是字形**原点**（不是墨迹中心）：

- 全休止符：原点在线 4（中线以上 1 space），字形向下悬挂；
- 二分休止符：原点在中线 3，字形向上坐；
- 四分/八分/十六分/三十二分/六十四分：原点在中线，字形按字体自身轮廓上下伸展。

排版层的 `rest` 字形盒中心 = 上述原点（`y = staffY − offset − height/2`），渲染层
`SystemPainter.drawRest` 把基线落在盒心（`baselineY = frame.py(盒心)`），横向仍按
墨迹 `ink.centerX` 居中到事件 x。这样全休止符从第四线向下挂、二分坐中线，短休止符
不会被「墨迹居中」整体上移。旧实现把墨迹中心对齐盒心，只对四分休止近似正确。

没有音乐字体时仍降级为实心方块；时值区分在降级路径不体现（不画豆腐块）。

### 2.3 规则/缓存键

- `LayoutRules` 新增 `whole_rest_staff_position_steps: Int = 2`（0 = 中线，2 = 第四线；
  构造期校验 0..8）。
- 规则 1.9.0→**1.10.0**（演奏预设 `1.10.0-space2.88mm`）、`ENGINE_VERSION`
  0.12.0→**0.13.0**、`layout_id` 加入该字段。`RenderRules` 未加参数（渲染层只按
  字形盒中心作为原点落笔，没有第二套几何）。

### 2.4 渲染映射

`Smufl` 新增 `REST_WHOLE/EIGHTH/SIXTEENTH/THIRTY_SECOND/SIXTY_FOURTH` 与
`rest(wire)`：

| wire | SMuFL |
|---|---|
| `whole` | U+E4E3 |
| `half` | U+E4E4 |
| `quarter` | U+E4E5 |
| `eighth` | U+E4E6 |
| `sixteenth` | U+E4E7 |
| `thirty_second` | U+E4E8 |
| `sixty_fourth` | U+E4E9 |
| null / 未知 | U+E4E5（兼容旧数据，不塞 .notdef） |

Bravura 的休止符原点位置依据 SMuFL 规范（`restWhole` 挂在线 4、`restHalf` 坐在线 3；
MNX 文档把二者的 conventional staff position 分别写作 2 和 0），不规则字形的墨迹
上下伸展由字体轮廓完成，布局层不按墨迹重算。

## 3. 验证

- `RestGlyphTest`（core/layout）10 例：七种时值 token；全休止符原点在线 4 且
  `event_x` 正确；二分及更短原点在中线；附点全休止符保留 whole 且点在第三间；
  0 时长退回四分；3/4 全小节休止仍 whole；3/4 的 960 tick 仍 half；规则 steps=3
  把全休止符移到中线以上 1.5 space；`AnnotationLevel.NONE` 仍发射；帮助函数边界。
  `:core:layout:jvmTest` 160→**170**。
- `RestGlyphTest`（ui）3 例：七个 token 映射；每个休止符的 `x`/`baselineY` 精确落在
  盒心与墨迹横向居中；旧数据的空 token 仍画四分。`:ui:jvmTest` 85→**88**。
- `LayoutContractEdgeTest` 的引擎版本断言更新到 0.13.0。
- 全仓 `./gradlew jvmTest`：**1352 例全绿**（1339→1352，新增 13 例）。
- 视觉：第 15 个用例 `15-rhythm-rests`（2 小节、8 个休止符：全、二分、四分、八分、
  十六分、三十二分、两个六十四分，填满 4/4），`VISUAL_UPDATE=1` 后普通检查
  **15/15 0 px**；旧 14 张逐文件未变（含 `14-dots` 的附点四分休止）。基线 15 张
  合计 **235 KB**（单张 ≤200 KB）。
- 平台：`:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64`、
  `:android:androidApp:assembleDebug` 通过。
- 无契约/schema/MusicXML 改动；`:core:musicxml:jvmTest` 保持 79。

## 4. 限制与下一步

1. **128 分及更短**：L-D6m 已把 `NoteValue` 扩到 1024 分（`route-short-rests.md`、
   ADR-065，视觉新增 27）；更短于 1024 分的时值按 1024 分处理。
2. **MusicXML 的 `<rest measure="yes">`**：契约没有 `measure` 标记字段。解析器仍把
   它读成普通休止符；只要其 `duration_tick` 等于小节时长且从 0 开始，排版就能认出
   全小节休止。如果导入数据把小节休止的时值写得短于小节时长，仍会按时值取整。
3. **休止符显示位置**：MusicXML 的 `display-step/display-octave` 仍未进契约，也不支持
   休止符移出中线；`unparsed_nodes` 保留原文。
4. **字体缺失降级**：无音乐字体时所有休止符都画同一个小方块（不崩、不画豆腐块），
   但不区分时值。
5. **宽度模型**：`MinWidthModel` 对休止符仍按符头宽 1.18 space 占位；Bravura 的
   六十四分休止墨迹宽约 1.69 space，默认 2.0 space 间距足够，但规则把最小间距调得
   很小时相邻休止符可能相碰。本批未为每类休止符单独扩宽。
6. **系统留白（L-D6h 已补上）**：高休止符（六十四分向下 3 space）等实际字形现在按行
   参与上/下留白与 gap 的实测（只增不减、按实际 pitch 分页，见
   [route-vertical-extents.md](route-vertical-extents.md)）；本批只改休止符字形。
7. **下一步**：斜符杠/符杠缺口、装饰音符干；L-D10 的高把位密集 16 分整页场景仍待补。
