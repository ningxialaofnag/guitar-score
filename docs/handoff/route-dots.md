# 路线 L-D6d：附点

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、进度与差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-arcs.md`](route-arcs.md)（L-D6c 弧）、
> [`route-rhythm.md`](route-rhythm.md)（L-D6b 节奏字形）、
> [`route-min-width.md`](route-min-width.md)（宽度与包络）、
> [`route-diff.md`](route-diff.md)（L-D6/L-D10）。

---

## 0. 一句话结论

L-D6d 落地附点：契约 1.1.0 新增可选 `Event.dots`（0=无附点、1..N=印刷附点数、
null=旧数据/未携带），MusicXML 解析/导出保留 `<dot>` 个数；排版层由 `Rhythm.dotsOf`
取「显式值优先、null 按时值保守推断」，在符头或休止符右侧发射开放 kind `dot`；
`MinWidthModel` 把附点计入 `width5`/右包络，间距下限随之生效；渲染层按字形盒画
实心圆。**L-D6 仍是部分对齐**：休止符时值字形、装饰音符干、斜符杠/缺口等仍未做。

## 1. 为什么需要契约 MINOR

`Event` 过去只有 `duration_tick`，没有 `dots`。附点时值可以推回基本时值（例如
720 tick 的四分=附点四分），但同一时值可以有不同记号组合：附点八分三连音
（`eighth + dot + time-modification 3:2`）的时值与普通八分完全相同（240 tick @480）。
只在排版时按时值猜，会把前者画成/导出成普通八分。`type`/`time-modification`
也没有契约字段，因此本批只补「印刷附点个数」这一个最小信息。

按 `contracts/README.md` 的变更分级，新增可选字段属于 **MINOR**（不是只改文档的
`PATCH`）：`Event.dots: Int? = null`，契约 1.0.0→**1.1.0**（RFC-2026-004）。

- `null`：旧数据、手工构造、音频转写或其他没有携带附点的来源；排版层按时值推断、
  导出沿用旧推导，保持兼容。
- `0`：明确无附点（MusicXML 解析会为每个音符写入 `<dot>` 的实际个数，所以无附点
  也是 0）。
- `1..N`：印刷附点个数（不设上限；通常 0/1/2）。

新增字段为可选，1.0.0 的数据仍可读；实例级 `version` 由 `MODEL_VERSION` 统一升到
1.1.0，历史代码不要依赖旧版本号做拒绝式判断。

## 2. 实现

### 2.1 契约与 MusicXML

- `contracts/idl/Model.kt`：`Event` 末尾新增 `val dots: Int? = null`；
  `CONTRACT_VERSION`/`MODEL_VERSION` 1.0.0→1.1.0；`event.schema.json` 增加可选
  `dots`（integer/null，minimum 0，无 upper bound），五个 schema 与文档头同步升 1.1.0，
  `contracts/.snapshot` 已用 `_ci/g0.sh --seal` 重盖章。
- `MusicXmlParser`：直接数 `note.childrenOf("dot").size` 写入 `EventBuilder.dots`；
  无法与 type/duration 对齐时仍如实记录印刷信息，同时按既有约定把原始
  `<type>/<dot>` 放进 `unparsed_nodes`。
- `MusicXmlExporter`：`notatedType(durationTicks, tpq, preferredDots)` 在显式
  `dots` 非 null 时只尝试该附点数，从而把「附点八分三连音」写回
  `eighth + dot + time-modification`；找不到精确组合时省略 `<type>`，不伪造附点。
  有 `type`/`dot`/`time-modification` 未解析片段时仍由片段写回，避免重复 `<dot/>`。

### 2.2 排版

- `Rhythm.dotsOf(event, tpq)`：`Event.dots` 非 null 直接用；null 时调用
  `inferredDots(durationTick, tpq)`，按「基本时值 × (2 − 2^-dots)」匹配 0..3 个附点；
  基本时值沿用 `Rhythm.valueOf` 的向下取整。显式 0 不推断（明确的“无附点”）。
- `GlyphFactory.emitAugmentationDots`：在音符/休止符**右侧**发射 `dot` 字形。
  - 点中心 x = 符头（或休止符）右缘 + `gap` + `radius` + i×`spacing`；
  - 符头在线（`staffSteps` 为偶数）时点中心上移半个 space，落在上方的间里；
    在间里时保持与符头同高；休止符居中于中线，点落在中线上方；
  - 半径/间隙/中心距来自 `LayoutRules` 新增的 3 个字段；
  - 节奏字形，`AnnotationLevel.NONE` 仍发射；不进纵向避让（只改 y 的机制不适用于
    “点必须在符头右侧”）。
- `MinWidthModel`：`dotAdvance = gap + 2×radius + (dots−1)×spacing`（space）。
  `width5` 相加；`rightExtent = max(符头/加线半宽, 符头半宽 + dotAdvance)`；
  休止符同样加；`SpacingModel` 的包络下限 `rightExtent[i] + leftExtent[i+1]` 自然生效。
  `widthT` 不变（附点在五线谱侧）。
- 规则/缓存键：`LayoutRules` 新增
  `augmentation_dot_radius_spaces=0.18`、
  `augmentation_dot_gap_spaces=0.32`、
  `augmentation_dot_spacing_spaces=0.50`；规则 1.8.0→**1.9.0**（演奏预设同步
  `1.9.0-space2.88mm`）、`ENGINE_VERSION` 0.11.0→**0.12.0**；
  `layout_id` 加入 3 个字段。`RenderRules` 未加参数（渲染层只按盒心画圆），
  仍为 1.1.0。

### 2.3 渲染

- `ui/SystemPainter` 新增 `KIND_DOT` / `drawDot`：取 `glyph.x/y/width/height` 的盒心，
  以 `min(width, height)/2` 为半径调用 `RenderTarget.oval(...)` 画实心圆；
  阴影/颜色用 `RenderRules.ink`。没有新几何规则，也没有第二套 x。

## 3. 验证

- 契约：`python3 contracts/validate_schemas.py` 通过（5 个 schema、F-03/F-04 哨兵）。
- `MusicXmlDotsTest` 4 例：附点音符/休止符与复附点往返、附点八分三连音的
  `dots` + `time-modification` 往返、无附点写 0、手工事件 `dots=null` 兼容；
  `:core:musicxml:jvmTest` 75→**79**。
- `DotGlyphTest` 8 例：线上音点上移、间里音同高、复点间距、休止符附点、
  null 推断/显式 0、附点三连音显式优先、NONE 仍发射、宽度与间距下限；
  `:core:layout:jvmTest` 152→**160**；`RendererContractTest` 新增 dot 圆心/半径断言，
  `:ui:jvmTest` 84→**85**。
- 全仓 `./gradlew jvmTest`：**1339 例全绿**。
- 视觉：第 14 个用例 `14-dots`（3 小节、固定视口下 1 行；9 音符 + 1 休止符 = 10 事件、
  9 个附点），旧 13 张逐文件未变，`VISUAL_UPDATE=1` 只新增基线，普通检查
  **14/14 0 px**；基线 14 张合计 223 KB。
- 平台：`:core:layout:compileKotlinIosArm64`、`:core:musicxml:compileKotlinIosArm64`、
  `:ui:compileKotlinIosArm64` 与 Android `:android:androidApp:assembleDebug` 通过
  （本机 `ANDROID_HOME=$HOME/Library/Android/sdk`）。
- G0：A0 契约 `75b9a70`、A2 MusicXML `15e777d`、A3 排版 `a7a07b1`、A7 视觉
  `6429e27`、A8 CI 注释 `87512aa` 通过（A3 用显式 `G0_RANGE` 复核）。
- 推送：Gitee 远端当时已先有未修订的契约提交 `534867b`（本地随后 `--amend` 为
  `75b9a70`）；本轮用 `git merge -s ours` 保留远端历史并保持已修正的树，再快进推送
  （merge `15224fb`），未改写远端历史。

## 4. 限制与下一步

1. **休止符时值字形仍未实现**：目前所有休止符都画成四分休止，附点只是加在它右侧；
   视觉 14 号用例特意使用附点四分休止，避免把错误的二分休止形状写进基线。
2. **和弦第二度（L-D10b 部分补）**：二度符头已横向错位（`route-second-noteheads.md`）；
   段内附点排到最右符头右侧，两音二度且低音在线上时低音附点下移到线下方；三音以上
   连续二度的附点纵向避让仍未做，其他同列多音仍可能落进同一 y。
3. **纵向**：附点不进 `VerticalAvoidance`（列内 TAB 标记避让）；但 L-D6h 起附点作为
   五线谱侧字形参与本行上/下留白与 gap 的实测（只增不减，见
   [route-vertical-extents.md](route-vertical-extents.md)）。
4. **来源覆盖**：MusicXML 解析已写 `Event.dots`；音频转写、手工构造仍为 null，
   依靠时值推断；其他导入来源若需要精确附点应显式填 `dots`。
5. **导出片段**：当 `unparsed_nodes` 已含 `<dot>` 片段时导出优先写回原片段；若以后
   编辑器允许单独改 `dots` 而不同步清除片段，需要另设计合并规则。
6. **后续**：休止符时值字形、装饰音符干、斜符杠/符杠缺口、力度（系统上留白重算已由
   L-D6h 补上）、
   调号/拍号；L-D10 的高把位密集 16 分整页、三声部交织、四音和弦加临时记号等场景。

## 5. 文件

- 契约：`contracts/idl/Model.kt`、`contracts/schema/event.schema.json`（及兄弟 schema
  与文档头版本）、`contracts/README.md`、`contracts/schema/README.md`。
- MusicXML：`core/musicxml/.../MusicXmlParser.kt`、`MusicXmlExporter.kt`、
  `MusicXmlDotsTest.kt`、`MusicXmlTestSupport.kt`。
- 排版/渲染：`core/layout/.../RhythmModel.kt`、`GlyphFactory.kt`、
  `LayoutRules.kt`、`MinWidthModel.kt`、`ScoreLayoutEngine.kt`、`DotGlyphTest.kt`、
  `LayoutContractEdgeTest.kt`、`ui/.../SystemPainter.kt`、`RendererContractTest.kt`。
- 视觉/CI：`core-test/visual/...`（`VisualMain.kt`、`README.md`、baseline/manifest）、
  `_ci/visual-check.sh`。
