# 路线 L-D6a：临时记号字形与实际左右包络

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、进度与差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-min-width.md`](route-min-width.md)（L-D2 名义宽度）、
> [`route-tab-zones.md`](route-tab-zones.md)（L-D8 三区，临时记号作为标记障碍）、
> [`route-diff.md`](route-diff.md)（L-D6/L-D10）。

---

## 0. 一句话结论

L-D2 预留的临时记号宽度落地为真实字形：`GlyphFactory` 对所有
`Event.accidental_display != null` 的音符（含 NONE 层级）发射开放 kind
`accidental`，`text` 用契约 wire 值（sharp/flat/natural/double_sharp/double_flat），
由 `ui/SystemPainter` 映射为 SMuFL（Bravura U+E260..U+E264）。同时补掉 L-D2 记录
的「不对称包络」限制：间距下限取
`max((minWidth[i]+minWidth[i+1])/2, rightExtent[i] + leftExtent[i+1])`，带临时记号
的列不再按对称半宽预留；含临时记号的谱面统一多为首列让出 0.49 space，保证首列临时
记号不压谱号盒。无临时记号的谱面与视觉基线逐像素不变。

`:core:layout:jvmTest` 113→121（+8），`:ui:jvmTest` 79→81（+2），全仓 `jvmTest`
1292 例全绿；视觉回归扩到 **11 个用例**，10 张旧基线未变，新用例 `11-accidentals`
与全部 11 张均为 0 px；iOS arm64 与 Android debug 编译通过；A0/A7/A3 的 G0 均通过
（`86c6c5a` 门禁脚本 / `374df80` 视觉 / `abba1b8` 实现 / `ebc1437` 测试，文档提交见
`git log`）。**L-D6 仍是部分对齐**：本批只做临时记号；附点、符干、符尾、符杠、延音线
与连音线弧尚未发射。

## 1. 路线规格与差异

《双谱表排版技术路线》：

- §5.3 / §6.2：临时记号属于五线谱侧的必需字形，必须由排版层产出，不能由渲染层临时画；
- §4.2：`width5` 包含临时记号宽，`minWidth = max(width5, widthT, MIN_EVENT_WIDTH)`；
- §4.3：相邻中心距修正用最小宽度；L-D2 按路线字面对半使用后记录「临时记号实际只占
  左侧，真正的左右包络应分别取 `rightExtent[i] + leftExtent[i+1]`，留待字形落地后收紧」；
- §7.x：临时记号是第 2 级优先级（决定音高），与符头/谱线绑定，不可移动。

L-D2 之后的状态：`MinWidthModel` 已按 `accidental_display` 预留 1.0 space 名义宽度，
但 `GlyphFactory` 没有发射 `accidental`；`ui/SystemPainter` 把它当未知 kind 跳过；
`MinWidthModel` 的左右包络是对称的。这三点是本批的输入。

## 2. 裁决（ADR-048）

### 2.1 字形接口：开放 kind + 契约 wire 文本

`Glyph.kind = "accidental"`（开放字符串，不改契约；与 `position`/`ledger_line` 同一
先例），`Glyph.text` 用 `AccidentalDisplay.wire`。排版层不持有 SMuFL 码位；渲染层
`Smufl.accidental(wire)` 映射，未知值跳过（不塞 .notdef）。无音乐字体时降级为正文
字符 ♯/♭/♮/𝄪/𝄫，但 `musicTexts()` 为空（不往 MUSIC 面塞码位）。

几何：

- 中心 y = 该音符头中心（`VerticalMapper.staffY`）；和弦里每个音各按自己的音高；
- x 右边缘 = 符头左边缘 − `accidental_gap_spaces`，宽度 =
  `accidental_width_spaces`，高度 = `accidental_height_spaces`（只用于避让盒）；
- `event_linear_index` 指向该事件；text 与 shape 都从 `event_x` 派生；
- 所有标注层级都发射（含 `NONE`）：临时记号决定音高，不是指法提示。

### 2.2 名义宽度保留路线公式，间距下限增加实际左右包络

路线 §4.3 修正公式假定每个事件以 `event_x` 为中心、宽度对称。临时记号只占左侧，
实际包络是 `left = 符头半宽 + gap + 记号宽`、`right = 符头/加线半宽（与 TAB 标记
半宽取大）`。本批**不改** L-D2 的 `minWidthSpaces`（仍是
`max(width5, widthT, MIN_EVENT_WIDTH)`，`width5` 仍是符头宽 + 临时记号宽），
新增 `MinWidthModel.extentsSpaces` 给实际左右包络，间距下限取：

```
gap(i) = max(时间弹性间距,
             (minWidth[i] + minWidth[i+1]) / 2,
             rightExtent[i] + leftExtent[i+1]) × space_px
```

无临时记号时 `leftExtent = rightExtent = minWidth / 2`，第三项与第二项恒等，几何与
L-D2 逐位相同。前一列无记号、后一列带记号时：名义半宽和 1.68 space，实际包络
0.59 + 1.69 = **2.28 space**，后者接管；两列都带记号时名义 2.18、实际 2.28，仍是
2.28。反方向（前有记号、后无记号）实际包络 1.18，名义 1.68 接管——这是路线
`minWidth` 的保守下限，不因为临时记号只占左侧就缩小。

### 2.3 首列谱号留白

首列中心 = `左边界 + system_indent_spaces`；`clef_first_column_gap_spaces` 默认
1.20 只保证半个符头（0.59）不压谱号。首列若带临时记号，其左包络为
`符头半宽 + gap + 记号宽 = 0.59 + 0.10 + 1.00 = 1.69`，比 1.20 多：

```
多让出 = max(0, 符头半宽 + gap + 记号宽 − clef_first_column_gap)
       = max(0, 0.59 + 0.10 + 1.00 − 1.20) = 0.49 space
```

排版断行在构造 system 之前完成，无法预知哪一列会成为行首，因此**只要谱面含任一临时
记号就全曲统一多让 0.49 space**；无临时记号的谱面不付这个空间。代价是含临时记号的
谱面每次换行变窄 0.49 space，可能改变断行（可接受，视觉/测试都只对无记号谱面钉旧
几何）；收益是首列临时记号必然在谱号占位盒之外。

### 2.4 临时记号作为标记障碍

`VerticalPriority.of("accidental")` 原本就是第 2 级（不可移动）；本批把
`"accidental"` 加进 `blocksMarkers`，使低音音符头伸进 TAB 标记带时，ABOVE_TAB 的
圈号/品位数字会绕开临时记号盒（`vertical avoid` 的实心盒障碍逻辑）。把位号的
文字避让也把临时记号计入障碍（高音区的临时记号可能向上伸出五线谱）。

### 2.5 同列和弦记号的横向错开（L-D6a 时未做，L-D10 已补）

第 2 级字形不可移动、所有事件共用同一个 `event_x`（F-04）。L-D6a 时同列相邻二度/
三度的两个临时记号共用 x，竖直距离不足时可能相接；当时认为错开需要「同列事件横向
偏移」的新机制，会破坏「事件中心 = event_x」的现有断言，留待专门的同列排版批次
（ADR-048 记录为限制）。2026-12-16 的 L-D10 已补「只错开记号、不动 event_x/符头」的
方案（`AccidentalStagger`，见 ADR-056 与 `route-ld10.md`）：相邻二度里高音记号左移一个
记号宽并计入列宽，符头仍共用 x。

## 3. 实现

### 3.1 `core/layout`

- `MinWidthModel.kt`：新增 `ColumnWidthMetrics` / `HorizontalExtents` /
  `metrics(column)` / `extentsSpaces(column)`；`minWidthSpaces` 保持 L-D2 公式；包络
  按符头/加线半宽、临时记号左包络（符头半宽 + gap + 宽度）、TAB 品位/圈号/pima 半宽
  取最大；逐事件、然后逐列取最大。
- `LayoutModel.kt` 的 `SpacingModel.gaps`：为每列算 `metrics`，间距下限取
  `max((minWidth[i]+minWidth[i+1])/2, rightExtent[i]+leftExtent[i+1])`；末项仍是最小
  间距占位。
- `LayoutRules.kt`：新增 `accidental_gap_spaces = 0.10`、
  `accidental_height_spaces = 2.4`；`accidental_width_spaces` 的校验由 `>= 0` 收紧为
  `> 0`；`DEFAULT_RULES_VERSION` 1.5.0→1.6.0，演奏预设同步
  `layout-rules/1.6.0-space2.88mm`。
- `GlyphFactory.kt`：`emitEventGlyphs` 发射 `accidental`（在加线之后、符头之前）；
  `positionLabelDrafts` 的障碍集合加入 `accidental`；文件头补字形说明。
- `ScoreLayoutEngine.kt`：新增 `accidentalClefReserveSpaces(columns)`，只要任一事件有
  `accidental_display != null` 就为首列多让 0.49 space；`layout_id` 哈希追加
  `accidental_gap_spaces`/`accidental_height_spaces`；`ENGINE_VERSION` 0.8.0→0.9.0。
- `VerticalAvoidance.kt`：`blocksMarkers` 加入 `"accidental"`；文件头说明第 2 级现在
  真的会产出。

### 3.2 `ui/render`

- `Smufl.kt`：新增五个码位常量（E260–E264）、`accidental(wire)` 与
  `accidentalFallback(wire)`。
- `SystemPainter.kt`：新增 `KIND_ACCIDENTAL` 分支与 `drawAccidental`。有音乐字体时
  用 4-space em、按墨迹中心对齐字形盒中心；无音乐字体时用正文符号、按 advance 居中；
  两种情况都只用 `glyph.x/y/width/height`，不算第二套 x。

### 3.3 视觉回归

- `core-test/visual/src/.../VisualMain.kt`：新增 `11-accidentals`（F#4/Bb4/C#5/G4，
  升/降/升/还原，首列是升号）；`note()` 加可选 `accidental` 参数；结构自检要求 4 个
  符头与 4 个记号且含 sharp/flat/natural。
- `core-test/visual/baseline/11-accidentals.png` + `manifest.txt` 第 11 行；十张旧
  基线未变。
- `_ci/visual-check.sh`（A0，`86c6c5a`）：不再硬编码「正好 10 张」，改为基线目录
  非空 + 体积预算，由 `VisualMain` 按用例逐个核对（缺哪个用例的基线就失败）；
  `_ci/g0.sh` 的通过行同步去掉写死数字（在随后的 A0 文档提交里）。

## 4. 测试与验证

### 4.1 新增/更新

- `AccidentalGlyphTest` **7 例**：符头左侧与同高、无 `accidental_display` 不发射、
  五种 wire 值全覆盖、同列和弦两个记号同 x 各自跟符头、首列记号不压谱号且首列中心
  右移 0.49 space、NONE 层级仍发射、窄间距下 L-02 实际碰撞断言（前一列符头右缘 ≤
  后一列记号左缘）。
- `MinWidthTest`：`accidental` 名义宽度例更名并更新口径；`accidental_columns...`
  期望 2.18→2.28；新增 `asymmetric_accidental_extents_drive_gap_floor`；规则校验补
  `width=0`、`gap<0`、`height=0`。合计 +1（11→12）。
- `LayoutAvoidanceTest`：断言 `blocksMarkers("accidental")`。
- `LayoutContractEdgeTest`：引擎版本断言到 `layout-engine/0.9.0`。
- `RendererContractTest` **+2**：SMuFL 映射与墨迹居中；无音乐字体时降级正文符号。

### 4.2 实测

| 项目 | 结果 |
|---|---|
| `:core:layout:jvmTest` | 121 例全绿（113→121，+8） |
| `:ui:jvmTest` | 81 例全绿（79→81，+2） |
| 全仓 `./gradlew jvmTest` | 1292 例全绿 |
| 视觉回归 | **11/11，全部 0 px**；旧十张逐文件未变；新 `11-accidentals` 已看图 |
| `:ios:app:compileKotlinIosArm64` | 通过 |
| `:android:androidApp:assembleDebug` | 通过（`ANDROID_HOME=$HOME/Library/Android/sdk`） |
| G0 | A0 `86c6c5a`、A7 `374df80`、A3 `abba1b8` / `ebc1437` 均通过（另见文档提交） |

格式检查/G0 的视觉行虽然显示「10 用例」，实际运行的是当时的 11 张；随后 A0 提交把
输出改成「逐用例比对」消除误导（见文件清单）。

## 5. 限制与下一步

1. **L-D6 只完成临时记号**：附点（契约 `Event` 无字段，需 PATCH）、符干/符尾/符杠
   （需先定 `Event.stem_direction` 与 `beam_group_id` 的语义）、延音线/连音线弧
   （`tie`/`slur` 字形与弧几何）均未发射；调号/拍号也仍未画。
2. **同列和弦临时记号**：L-D6a 时相邻二度共用 x；L-D10 已补相邻二度记号错开
   （ADR-056，符头仍共用一个 x，不破坏 F-04）。
3. **首列让白是全局保守值**：任一临时记号都会让整曲每行少 0.49 space；无临时记号
   谱面不受影响。真实谱面若只有中段一个临时记号，前几行也会变窄。
4. **真实曲谱复核未做**：视觉用例是构造谱；MusicXML 导入的 `accidental_display`
   由 `MusicXmlParser`/`AccidentalInference` 填充，已有 `AccidentalInferenceTest`
   管数据，但未把含临时记号的真谱逐页渲染看一遍。
5. **L-02 只有临时记号列的窄间距断言**：没有对任意字形做整 system 两两包围盒不相交
   的通用测试；宽字形/符干/连音弧落地后需要补通用的 L-02 断言。
6. **下一步优先 L-D6b 符干/符尾/符杠**（决定时值与节奏，是当前谱面最缺的可读性
   信息），先补 `stem` 字形的宽度与方向；随后 L-D6c 延音线/连音线弧与附点契约
   PATCH；L-D4 纯五线谱重排、L-D10「高把位密集 16 分」整页/视觉场景仍未做。

## 6. 文件清单

- 新增：`core/layout/src/commonTest/.../AccidentalGlyphTest.kt`、本文件、ADR-048、
  `core-test/visual/baseline/11-accidentals.png`。
- 修改：`core/layout` 的 `MinWidthModel.kt`、`LayoutModel.kt`、`LayoutRules.kt`、
  `GlyphFactory.kt`、`ScoreLayoutEngine.kt`、`VerticalAvoidance.kt`、
  `MinWidthTest.kt`、`LayoutAvoidanceTest.kt`、`LayoutContractEdgeTest.kt`；
  `ui` 的 `Smufl.kt`、`SystemPainter.kt`、`RendererContractTest.kt`；
  `core-test/visual` 的 `VisualMain.kt`、`README.md`、`visual.init.gradle`、
  `baseline/manifest.txt`；`_ci/visual-check.sh`、`_ci/g0.sh`；
  `docs/handoff/route-diff.md`、`route-min-width.md`、`agents/status.yaml`、
  `docs/PROGRESS.md`、`docs/adr/README.md`。
