# 路线 L-D11：同 onset 多声部独立符干/符尾

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-rhythm.md`](route-rhythm.md)、[`route-ld10.md`](route-ld10.md)、
> [`route-second-noteheads.md`](route-second-noteheads.md)、
> [`route-diff.md`](route-diff.md)（L-D10/L-D11）。

---

## 0. 一句话结论

同 onset 的多声部不再被合成一根符干。每个 `voice_index` 在自己的列里形成
`StemGroupInfo`：时值、显式/默认符干方向、有效符杠组都按本声部取。符干仍只贴
`event_x` 左右两侧（向上在右缘、向下在左缘），所以两路声部自然分在左右；符尾是否
画、符杠层数、弧的拱向与符尾右包络也都按声部判断。单声部列仍只有一组，既有全部
几何（含视觉 01–17、19、20）逐像素未变；三声部视觉 18 因拍点多出 8 根符干而重出。

后续 L-D12 已补同向声部的第三种几何：同一方向的多路声部按平均线位从低到高依次
右移一个符头宽，见 [`route-voice-offset.md`](route-voice-offset.md)。本页保留
L-D11 的独立符干/符尾基线；三声部同向、更多路的列宽压缩与跨列 voice lane 仍未做。

## 1. 设计

### 1.1 符干组按 `voice_index` 拆分

`RhythmModel.kt` 新增：

- `StemGroupInfo(voiceIndex, events, value, direction, beamGroupId)`；
- `RhythmPlan.columnStemGroups`：装饰音列仍是一组（L-D6g 行为）；普通列按
  `voice_index` 分组，组内只含该声部的非休止符/非装饰音符；
- `RhythmPlan.stemGroupFor(event)`：按 `note_id` 找所属组，供宽度模型和弧使用。

`direction` 的优先级不变：本组有效符杠组方向 → 本组显式 `stem_direction` →
用本组音高离中线的距离取默认方向。`value` 只取本组的最短基本时值，因此另一声部的
十六分不会让本声部的八分符干凭空多一层符尾/符杠。

单声部列只有一个 `voice_index`，组内音符与旧代码 `column.events.filter { !rest }`
相同，方向/时值/符杠 id 也与旧 `ColumnRhythmInfo` 相同，所以既有单声部几何逐位不变。

### 1.2 符干/符尾发射

`GlyphFactory` 逐列遍历 `columnStemGroups`，每组调用
`emitColumnRhythmGlyphs(..., group, beamedHere)`：

- 组在本 system 内完整成杠时跳过逐音符干（交给 `emitBeamGlyphs`）；
- 未成杠时按本组 `value.flags` 发逐音符尾；
- 符干仍从本组最高/最低符头中心量起，长度仍为 `stem_length_spaces`。

`emitGraceRhythmGlyphs` 的装饰音和弦仍共用一根符干（本批不改）。

### 1.3 符杠组带声部

`BeamGroupPlan` 新增 `voiceIndex`（组内第一个事件的 `voice_index`）。
`emitBeamGlyphs` 在每列取本声部的音符来计算符干长度、符尾层数和锚点，不再把同列
另一声部算进来。两个声部同 onset 各自成杠时，分别画自己的主/次符杠与符干。

`RhythmPlan.beamGroups` 的方向仍取组内带 `beam_group_id` 的事件（与 L-D6b 相同）；
带符杠的和弦若只有个别音带 `beam_group_id`，方向可能没看全整组和弦，这是既有
限制，本批未改（见 §3）。

### 1.4 宽度模型与弧

- `MinWidthModel` 增可选 `rhythmPlan`。引擎把同一份 `RhythmPlan` 先于
  `SpacingModel` 构造并传入；宽度模型据此按声部判断 `hasOwnFlag` 与符尾方向，
  不再用「整列是否有人成杠」一刀切。直接构造模型的测试不传时保持旧口径。
- `ScoreLayoutEngine` 给 `ArcNoteAnchor` 的 `direction` 改用
  `rhythmPlan.stemGroupFor(event)?.direction`；同 onset 两声部的延音线各自按本声部
  符干反向拱起。
- 引擎版本 `layout-engine/0.18.0 → 0.19.0`。`LayoutRules`、`RenderRules`、契约、
  schema、MusicXML 均未改。

## 2. 验证

新增 `MultiVoiceStemTest` **6 例**：

1. 同 onset 两声部各一根符干；高音向下贴左缘、低音向上贴右缘，均从自己的符头中心量起；
2. 一声部成杠、另一声部逐音八分：符杠 1 条、符尾 1 个、符干 3 根，符尾不因同列有人
   成杠而被吞掉；
3. 窄规则下，上述混合列的间距把另一声部的符尾右包络算进去（不再只按「有人成杠」）；
4. 两声部同 onset 各自八分成杠：4 根符干、2 条主符杠、0 个符尾，高音向下的符杠在
   低音向上的符杠之上；
5. 三声部同拍：三根符干分属三个 `voice_index`，不被合并；同向的两个声部共用右侧
   符干位置（三声部几何限制）；
6. 两声部同音延音：向上的声部弧在下（`d`）、向下的声部弧在上（`u`），各一条 tie。

结果：`:core:layout:jvmTest` **203→209**；全仓 `jvmTest` **1387→1393 全绿**
（core:audio 111、fingering 303、layout 209、model 10、musicxml 79、omr 258、
righthand 39、semantic 83、theory 32、ios:app 179、ui 90）。
视觉：`18-three-voices` 重出（158→**166 字形**；拍点 16→24 根符干、8 个符尾不变），
其余 19 张逐文件未变；普通检查 **20/20 0 px**；基线仍 20 张，manifest 合计 365 KB。
`:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64`、
`:android:androidApp:assembleDebug` 通过。

## 3. 已知限制 / 未做

1. **同 onset 三声部同向的第三种几何**：L-D11 时符干只能贴符头左缘或右缘，两个都
   向上的声部会共用右侧位置（视觉 18 的拍点只有两声部）。L-D12 已按平均线位把
   较低声部留在原位、其余右移一个符头宽（[`route-voice-offset.md`](route-voice-offset.md)）；
   同向三路以上按 0/1/2… 个符头宽线性增长，跨列 voice lane 仍未做。
2. **装饰音列仍共用一根符干**：`column.is_grace` 走既有 L-D6g 单组路径；多声部装饰音
   和弦未拆。**L-D13 已补**：共享同一装饰音列的多声部按 `voice_index` 拆组，各组
   自己的符干/斜杠，并可按装饰音符头宽错位（[`route-grace-chord-beams.md`](route-grace-chord-beams.md)）。
3. **带符杠的和弦方向仍未看全整组**：`RhythmPlan.beamGroups` 的方向只从带
   `beam_group_id` 的事件取，与 L-D6b 相同；如果只有和弦的一个音带 id，方向可能
   只看该音。`emitBeamGlyphs` 的符干长度/层数已按本声部全部音计算。**L-D13 已补**：
   方向改用本声部在符杠组各列里的全部非休止非装饰音。
4. **符杠组与声部**：`BeamGroupPlan.voiceIndex` 取组内第一个事件；若数据把同
   `beam_group_id` 跨多个声部（不符合当前 MusicXML 解析器的用法），只有第一个声部
   会画符干/符杠。
5. **仅左右两列**：本批没有符头横向错位、没有符干共享/分叉的第三种几何；三声部
   声部方向相同会重叠。
6. **真实出版谱未逐页复核**；视觉只用构造谱。弧仍不进纵向避让/分页（L-D6c 限制）。

## 4. 下一步

1. 三声部同 onset 的演奏模式/四档标注视觉与 App 截图（同向错位已由 L-D12 补）；
2. ~~装饰音和弦按声部拆符干；带符杠和弦的组方向改用本声部全组音符~~（L-D13 已落，
   见 [`route-grace-chord-beams.md`](route-grace-chord-beams.md)）；
3. L-D6 剩余：符杠缺口、装饰音类型/符尾、调号/拍号（力度已由 L-D6i 补上，见 [`route-dynamics.md`](route-dynamics.md)）；
4. 弧参与 `SystemVerticalExtents`；真实出版谱逐页视觉抽查；
5. 三音以上连续二度附点避让（L-D10b 遗留）。

## 5. 影响文件

- `core/layout/RhythmModel.kt`（`StemGroupInfo`、`columnStemGroups`、`stemGroupFor`、
  `BeamGroupPlan.voiceIndex`、`columnValue/explicitDirection` 的 `List<LayoutEvent>` 重载）
- `core/layout/GlyphFactory.kt`（按组发符干/符尾、符杠按声部取音、装饰音方向）
- `core/layout/MinWidthModel.kt`、`LayoutModel.kt`（`SpacingModel` 传 `rhythmPlan`）
- `core/layout/ScoreLayoutEngine.kt`（先建 `RhythmPlan`、弧方向、引擎 0.19.0）
- `core/layout/MultiVoiceStemTest.kt`（新，6 例）、`LayoutContractEdgeTest.kt`
- `core-test/visual/VisualMain.kt`、`README.md`、`baseline/18-three-voices.png`、
  `manifest.txt`
- `docs/handoff/route-multivoice.md`（新）、`route-diff.md`、`route-ld10.md`、
  `agents/status.yaml`、`docs/PROGRESS.md`、`docs/adr/README.md`（ADR-058）
