# 和弦名：MusicXML `harmony`、五线谱之上渲染与校对页点选输入（L-D16，T-0301）

> 2026-12-16 · A0 / A2 / A3 / A4 / A7 · 契约 **1.3.0**（RFC-2026-006）· 承接 L-D15。
> 主题：谱面能显示「C / Am / F#m7b5/E」这样的和弦名，导入导出不丢，扫描校对时能点选写入/删除。
>
> 后续补记（同日）：契约 **1.4.0**（RFC-2026-007）起 `<frame>` 解析/导出到
> `HarmonyMark.frame: ChordFrame?`，指板图的排版/渲染尚未接线，见 `docs/adr/README.md`
> ADR-081 与 `annotation-density.md`。和弦名只在显式数据/人工输入时出现，不自动生成。

## 1. 为什么做这一批

用户给出的吉他 TAB 参考图里，五线谱上方有和弦名；这是古典吉他谱「指法图」之外最基本的
和声提示。L-D15 后五线谱/六线谱的延音、连音、技法字母已齐，但 `Score` 与 MusicXML 都
还没有和弦标记字段。本批只做**和弦名**，不做六弦指板网格图。

视觉基线 `31-chord-symbols`（上半部）：

![和弦名视觉基线](../../core-test/visual/baseline/31-chord-symbols.png)

Android 模拟器真实点选（原图/识别/保存链路）的截图见 §6。

## 2. 契约：1.3.0 新增可选 `Score.harmonies`

新增 `HarmonyMark`（`contracts/idl/Model.kt`，字段与 `score.schema.json` 逐字一致）：

| 字段 | 类型 | 说明 |
|---|---|---|
| `measure_index` | int ≥ 0 | 所在小节下标 |
| `tick_in_measure` | tick | 小节内位置，0 为小节起始 |
| `text` | string | 谱面显示名，非空，如 `C` / `Am` / `F#m7b5/E` |
| `root_step` | `PitchStep` | MusicXML `<root><root-step>` 的 A–G |
| `root_alter` | int −2..2 | 根音升降 |
| `kind` | string | MusicXML `<kind>` 的 wire 值，如 `major`、`minor-seventh` |
| `kind_text` | string? | `<kind text="...">` 原文；没有为 null |
| `bass_step` / `bass_alter` | `PitchStep?` / int? | 转位低音；无 `<bass>` 为 null |

- `Score.harmonies: List<HarmonyMark> = emptyList()` 追加在 `Score` 末尾，**可选、非必填**；
  1.2.0 的旧数据仍合法，Kotlin 构造无需改。
- `CONTRACT_VERSION`/`MODEL_VERSION` 1.2.0 → **1.3.0**；五份 schema 的顶层版本一起升；
  `score.schema.json` 新增 `harmonies` 属性与 `harmony_mark` 定义，`required` 里不加该字段。
- 所有 `contracts/` 文档版本头、`README`、`schema/README` 同步；`contracts/.snapshot` 重盖章。
- RFC：**RFC-2026-006**（可选字段，MINOR 兼容；旧 1.2.0 数据仍可读）。

## 3. MusicXML 解析与导出

### 3.1 解析

在 `MusicXmlParser.parseMeasure` 中把 `<harmony>` 交给 `handleHarmony`：

- `root`、`kind`、`bass`、`offset` 四项进模型；`offset` 按 divisions 换算成 tick，
  再加到解析到该元素时的 `cursor`（绝大多数文件不带 offset，结果是 0）。
- 只接受 `<root-step>`/`<root-alter>`、`<bass-step>`/`<bass-alter>`；step 必须 A–G，
  alter 必须 −2..2。
- 含 `<degree>`、`<staff>` 等没有模型字段的 `<harmony>` **整条**进
  `unparsed_nodes`（不解析出半个和弦），导出时原文放回，符合 H2。
- 只有 `<function>` 没有 `<root>` 的 `<harmony>` 同样整条保留。
- 六弦 `<frame>` 按契约 1.4.0 映射为 `ChordFrame`（弦/品/手指/横按）；非六弦、横按不配对、
  品位超出 `first-fret` 图示范围等仍把整条 `<harmony>` 放进 `unparsed_nodes`。
- 多声部重复声明同一和弦时按完整结构 `distinct()`，再按 `(measure, tick, text, kind)` 排序。

### 3.2 显示名

`core/musicxml/HarmonyText.kt`（新增）是唯一拼写规则，解析器与校对页人工输入共用：

- `pitchName`：`C`、`C#`、`Cb`、`C##`、`Cbb`；
- `kindSuffix`：`major` → 空，`minor` → `m`，`dominant` → `7`，`half-diminished` → `m7b5`，
  `major-seventh` → `maj7`，`dominant-ninth` → `9` 等；`other` → 空；未知 kind 原样显示；
- `<kind text>` 存在时优先用它的文字；
- 有低音时追加 `/<bass>`。

### 3.3 导出

`MusicXmlWriter.writeHarmonies` 在小节开头、音符之前写 `<harmony>`：

- 写 `root`（`root-step`，非 0 时写 `root-alter`）、`kind`（有 `kind_text` 时写 `text` 属性）、
  可选 `bass`；`tick_in_measure > 0` 时写 `<offset>`（导出 `divisions == ticks_per_quarter`，
  所以 offset 就是 tick）。
- 解析器在 cursor=0 时读 offset，因此同一份数据「解析 → 导出 → 再解析」逐字段一致。

## 4. 排版与渲染（契约未改，仍是开放 kind）

### 4.1 横向锚点与 F-04

和弦名不是事件，但**横向位置仍只由列决定**（F-04）：

- 对每个和弦，在所在小节内找 `onset_tick` **不晚于** `tick_in_measure` 的最后一列，
  左边缘贴该列的 `event_x`；
- 没有更早列时吸附到小节第一列；tick 落在两列之间时吸附到前一列（**没有单独的拍位 x**）；
- 小节没有任何列（空小节/越界小节）时不画，不凭空占位。

### 4.2 纵向与叠层

- 从五线谱首线向上，扫描所有水平相交的既有字形（符头、符杆、弧、把位号等）和已放下的
  和弦名，取最高者之上再留 `chord_symbol_gap_spaces`；
- 同一列/相邻拍盒宽相交的多个和弦名因此向上叠层，不压在一起；
- 字符宽用 `chord_symbol_char_width_spaces = 0.85` 的保守估算（大写/`#`/`b`/`/` 比普通
  文字宽），只用于重叠检测；真实落笔点在 `event_x`（见 4.3）；
- 加入 `SystemVerticalExtents` 的实测后，上留白不足会撑高行距；没有和弦的谱面几何不变。

### 4.3 渲染

- 新开放 kind `chord_symbol`，`ui/SystemPainter.drawChordSymbol` 用正文字体**左对齐**在
  字形盒左边缘（即排版层的列 x），不按盒宽居中；
- `Glyph.text` 即显示名，`Glyph.height` 是字号；`event_linear_index = null`。

### 4.4 规则版本

- 新增 `LayoutRules.chord_symbol_gap_spaces = 0.40`、`chord_symbol_char_width_spaces = 0.85`
  （进 `layout_id`）；规则 **1.20.0 → 1.21.0**，演奏预设同步
  `layout-rules/1.21.0-space2.88mm`；
- `ScoreLayoutEngine.ENGINE_VERSION` **0.31.0 → 0.32.0**；
- 契约 1.3.0、MusicXML 有改；`RenderRules` 不变。

## 5. 校对页点选输入（无键盘）

`ProofreadingDirectScreen` 的每个非装饰音音符弹层新增「和弦」行：

- 已有和弦时显示「改和弦（F#m7b5/E）」，否则「添加和弦」；
- 打开和弦面板：根音 C–B、升降 ♭♭/♭/♮/♯/♯♯、性质 12 种（大三/m/7/maj7/m7/m7b5/dim/
  aug/sus4/6/9/m9）、低音无/C–B、低音升降；顶部实时显示「当前：… · 写入后：…」；
- 「写入」按选中音的 `measure_index + onset_tick` 调用
  `ProofreadingEdits.setHarmony`；同一位置覆盖旧和弦；「删除」调用 `deleteHarmony`；
- 所有写入走 `withEditedScore`，进撤销/重做、清已保存标记；校验 0 错；
- 当音符所在 onset 有和弦时，**不显示时值徽标**（它原本画在音符上方，会盖住和弦名）；
  点音符仍可打开时值与和弦弹层。

`ProofreadingEdits` 新增纯函数：

- `harmonyAt(score, measureIndex, tickInMeasure)`；
- `setHarmony(score, measureIndex, tickInMeasure, rootStep, rootAlter, kind,
  kindText = null, bassStep = null, bassAlter = null)`：校验小节/tick/升降/kind，生成
  `HarmonyMark`（显示名走 `HarmonyText`），同位置替换、revision+1、完全相同不升 revision；
- `deleteHarmony(score, measureIndex, tickInMeasure)`：删该位置全部和弦，越界返回 null，
  没有可删时原样返回。

小节结构编辑（删/拆/合并/插空小节）也会同步重映射 `harmonies`，不会丢或重复。

## 6. 验证

### 6.1 单测

- 新增 `MusicXmlHarmonyTest` 4 例：普通和弦与 offset、升号根音/转位低音/`kind text`/
  offset、带 degree 的 harmony 整条进 unparsed、只有 function 的 harmony 进 unparsed；
  `MusicXmlTestSupport.assertScoresEqual` 增加了 `harmonies` 比较。
- 新增 `ChordSymbolGlyphTest` 6 例：锚 `event_x` 且在五线谱之上、tick 吸附与同列叠层、
  纯五线谱下仍显示、越界小节不画、盒宽相交时纵向不重叠、低音文本。
- `RendererContractTest` 新增 1 例：`chord_symbol` 走已知文字通路且左对齐。
- `ProofreadingFlowTest` +2：小节删/拆/合并/插空小节重映射和弦；人工 set/delete 校验、
  同位置覆盖、no-op、导出再导入。
- 合计：`core:layout 277 → 283`、`ui 103 → 104`、`core:musicxml 84 → 88`、
  `:ios:app 285 → 287`；全仓 `jvmTest` **1593 → 1606 项，0 失败**。

### 6.2 视觉

- 新增 `31-chord-symbols`（2 小节 8 事件 75 字形、6 个和弦名，其中含 `F#m7b5/E`）；
- 旧 30 张逐文件未变；普通检查 **31/31 0 px**；基线 30→31 张、673→692 KB；
- 结构自检：6 个和弦名文本、所有和弦名底边 < 五线谱首线。

### 6.3 平台与真机/模拟器

- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 通过；
- Android Pixel Tablet API 36 模拟器真实点击 n24-app-p01.png（原文件 64 音/0 错）：
  - 选第 4 小节首音 → 时值弹层出现「添加和弦」→ 选 F / ♯ / m7b5 / 低音 E →
    预览「F#m7b5/E」→ 写入后谱面显示 `F#m7b5/E`、仍 0 错；
  - 时值徽标自动让位，不再遮挡和弦名；
  - 保存到曲库，取回 `files/Library/mx-cd91957e7a20891a60383eb86ce38526.musicxml`，
    第 4 小节含 `<harmony><root><root-step>F</root-step><root-alter>1</root-alter></root>
    <kind>half-diminished</kind><bass><bass-step>E</bass-step></bass></harmony>`（无 offset，
    即 onset 0）；
  - 再点该音 →「改和弦（F#m7b5/E）」→ 删除，谱面和弦消失、时值徽标恢复；撤销一步，
    和弦恢复且徽标再次让位。
  - 截图：`android-chord-editor-2026-12-16.png`、
    `android-chord-applied-2026-12-16.png`、`android-chord-applied-crop-2026-12-16.png`、
    `android-chord-undone-2026-12-16.png`。
- **更正（2026-12-16 用户反馈后）**：上面那张 `F#m7b5/E` 截图是验证人工输入时临时点上去的
  测试数据，不是软件自动识别/自动补的和弦；它已从模拟器演示谱中删除。正常导入的
  n24-app-p01 没有和弦，校对页也不显示和弦。软件不会自动生成和弦名或指板图。
- 未重新点验 iPad 真机/模拟器（无法注入触摸）；iOS 只做到编译。

### 6.4 提交

- 契约：`1ce6f51`（A0，RFC-2026-006，G0 通过）· 契约快照重盖章
- MusicXML：`9985f8c`（A2）· 抽 `HarmonyText`：`1c9ab8f`（A2）
- 排版：`4ec8955`、`65e5f01`（A3）· 视觉：`d6a8c3f`（A7，31/31）
- 校对页重映射：`a8feff1`（A4）· 人工输入：`54f0fb1`、`c1f5c65`（A4）

## 7. 限制与未做

- 没有六弦指板网格图的**渲染**（数据层已通，见 ADR-081）；没有 OMR 自动识别和弦名
  （只在 MusicXML 有 `<harmony>` 或人工输入时显示）。
- MusicXML 的 `<degree>`（加音/变化音）、`<staff>`、`<function>` 不映射；
  含这些元素的 `<harmony>` 整条保留为 unparsed，不显示。
- 人工输入只有固定调色板（12 种性质），不能键入任意文本；`<kind text>` 只在未改性质时保留。
- tick 不落在列上时吸附到前一列（没有独立时间轴 x）；同一小节多个同 tick 和弦只保留一个。
- 和弦名不做横向间距/最小宽度推挤；长名与相邻拍相交时只向上叠层，可能增加行高；一行内
  没有列的空小节/越界小节不画和弦；多声部和弦没有 part 归属（`Score.harmonies` 是谱面级）。
- 只按高音谱表的五线谱上方排；TAB 侧不显示和弦名；纯五线谱 NONE 仍显示。
- 同一行内连续的相同和弦名只显示一次（2026-12-16 用户反馈“不是每一个都要出现”）；
  数据本身不删，换和弦后再回来仍会显示。和弦名不自动生成：没有 `<harmony>` 也没有人工输入的
  谱面不会凭空出现和弦。
- 没有在其它 MusicXML 软件（MuseScore/Finale）复核导出；未在 iPad 真机点击新面板；
  Android 只在 Pixel Tablet API 36 模拟器上验证；真实老扫描页未逐页检查。
