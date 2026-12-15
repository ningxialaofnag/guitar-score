# 路线 L-D13：装饰音多声部符干 + 带符杠和弦的全组方向

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-grace.md`](route-grace.md)、[`route-multivoice.md`](route-multivoice.md)、
> [`route-voice-offset.md`](route-voice-offset.md)、[`route-diff.md`](route-diff.md)（L-D11–L-D13）。

---

## 0. 一句话结论

本批补 L-D11/L-D12 留下的两个多声部缺口：

1. **装饰音列按声部拆符干/斜杠**。`RhythmPlan.columnStemGroups` 的 `column.is_grace`
   分支不再固定生成一组，而是按 `voice_index` 分组；每组方向取本组自己的显式声明或
   默认方向。多个声部同向时复用 L-D12 的 `MultiVoiceDisplacement`，但步长改用**装饰音
   符头宽**；方向相反时分居左右。`GlyphFactory` 逐个符干组发一根缩短符干 + 一条斜杠，
   `MinWidthModel` 把装饰音声部的横向位移计入包络。
2. **带符杠和弦的方向看本声部全组音**。`RhythmPlan.beamGroups` 选方向前，先取该符杠组
   各列中、同一声部的全部非休止非装饰音，再用这些音找显式方向或按中线默认；不再只
   看带 `beam_group_id` 的那一个音。`emitBeamGlyphs` 的符干长度/层数原本已按本声部
   全组音算，本批只补方向来源。

新增视觉 `22-grace-beamed-chords`（2 小节 13 事件、77 字形）；普通视觉 **22/22 全 0 px**。
新增 3 个单元测试，`:core:layout:jvmTest` **215→218**、全仓 `jvmTest` **1399→1402**
全绿。引擎 `layout-engine/0.20.0→0.21.0`，`LayoutRules`/`RenderRules`/契约/schema/
MusicXML 均未改。

## 1. 设计

### 1.1 装饰音列按声部拆组

`buildColumns` 仍把同一 onset 的装饰音按连续相同 `chord_id` 折成一列（L-D6g/L-D11
不变）；变化在 `RhythmPlan.columnStemGroups`：

- `notes = column.events.filter { !it.is_rest }` 按 `source.voice_index` 分组；
- 每组的方向 = `Rhythm.explicitDirection(groupEvents)`，否则用
  `Rhythm.defaultDirection(groupEvents.mapNotNull(vertical::staffSteps), middleLineStep)`；
- 组仍带 `value = Rhythm.columnValue(...)`（装饰音列为 null）、`beamGroupId = null`；
- 多组时调用 `MultiVoiceDisplacement.offsets(..., headWidthSpaces =
  grace_notehead_width_spaces)`：同向按平均线位排序，第 1 位起依次右移一个**装饰音符头宽**
  （`grace_notehead_width_spaces = 0.885 space`）；方向相反的两组不参与位移。

单声部装饰音和弦只有一组，几何与 L-D6g 逐位不变。

### 1.2 装饰音符干、斜杠与宽度

`GlyphFactory` 对 `column.is_grace` 不再只取 `stemGroups.firstOrNull()`，而是遍历所有
组调用 `emitGraceRhythmGlyphs(..., group)`：

- 符干锚点取组内音符；UP 贴符头右缘、DOWN 贴左缘，并加上 `group.xOffsetSpaces`；
- 斜杠中心 y 取本组音符平均高度、x 加同一位移；每个声部一条斜杠；
- 符干长度/粗细仍是 `grace_stem_*`，不猜时值，仍不发符尾/符杠。

`MinWidthModel` 的装饰音分支读取 `rhythmPlan.stemGroupFor(event)?.xOffsetSpaces`：
- 名义宽度 = `max(grace 符头宽, grace 斜杠宽) + voiceShift`（加临时记号/加线时照旧）；
- 左包络同理扣掉位移，右包络加上位移；因此被右移的装饰音声部不会压到下一列。

`MultiVoiceDisplacement.offsets` 新增可选参数 `headWidthSpaces`，默认
`rules.notehead_width_spaces`，普通列行为不变。

### 1.3 带符杠和弦的方向

`RhythmPlan.beamGroups` 先按 `Rhythm.validBeamGroupIds` 过滤，再对每个有效组：

1. `voiceIndex = groupEntries.first().second.source.voice_index`；
2. `columnIndices = groupEntries.map { it.first }.distinct().sorted()`；
3. `voiceNotes` = 这些列里 `!is_rest && !is_grace && voice_index == voiceIndex` 的全部音；
4. 显式方向取 `voiceNotes` 中第一个非 null 的 `stem_direction`；否则用 `voiceNotes`
   的全部线位调用 `Rhythm.defaultDirection`；
5. `BeamGroupPlan` 用该方向和 `voiceIndex`、`columnIndices`。

原来只把 `groupEntries`（带 beam id 的音）交给方向判定。和弦里只有最高音带 id 时，
低音虽然同一根符干，却不参与方向，可能把整组判成反方向。本批不改
`emitBeamGlyphs` 的取音规则（L-D11 起已按本声部全组音取符干长度/层数）。

### 1.4 版本与不变式

引擎 `layout-engine/0.21.0`；`LayoutRules`、`RenderRules` 未加字段，契约/schema/
MusicXML 未改。`event_x` 仍是每列唯一横向来源；TAB 品位数字/圈号/pima 仍锚在
`event_x`，装饰音声部位移只作用于五线谱侧字形和宽度包络。

## 2. 验证

### 2.1 单元测试

`MultiVoiceStemTest` 12→**13 例**，新增：

- `beam_group_direction_uses_all_chord_notes_in_the_voice`：两个八分和弦，只有最高音
  D5 带 `beam_group_id`，同声部低音 G3 把整组方向拉成 UP；断言一条主符杠、两根符干、
  每根符干贴在各自列的符头右侧，符杠在符头上方。

`GraceGlyphTest` 9→**11 例**，新增：

- `grace_chord_with_two_voices_gets_a_stem_and_slash_per_voice`：同一装饰音和弦里
  v0 向上、v1 向下，共享 `chord_id` 仍在同一列；两根符干分别贴左右缘、两条斜杠；
- `same_direction_grace_voices_are_offset_by_a_grace_head_width`：两个都向上的装饰音
  声部，低者原位、高者右移一个装饰音符头宽；两条斜杠同步平移。

结果：`:core:layout:jvmTest` 215→**218 例**；全仓 `jvmTest` 1399→**1402 全绿**
（core:audio 111、fingering 303、layout 218、model 10、musicxml 79、omr 258、
righthand 39、semantic 83、theory 32、ios:app 179、ui 90）。

### 2.2 视觉

新增 `22-grace-beamed-chords`（m0：装饰音列内两路反向声部 + 两个全音符；
m1：四个八分和弦只有最高音带 beam id + 一个二分休止符）：

- m0：装饰音列两根符干（v0 UP 贴右、v1 DOWN 贴左）、两条 `grace_slash`；两个全音符
  显式反向，主音列仍同 `event_x`；
- m1：一条主符杠、4 根符干、0 个符尾，方向由低音 G3 决定为 UP；
- manifest：13 事件、77 字形（`grace_slash=2, beam=1, stem=6, ...`）；旧 21 张逐文件
  未变；普通检查 **22/22 全 0 px**；基线 21→22 张、378→397 KB。

`core-test/visual/README.md` 与 `_ci/visual-check.sh` 的用例数同步到 22。

### 2.3 平台编译

`:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64` 与
`:android:androidApp:assembleDebug` 通过（Android 构建显式设置 `ANDROID_HOME`）。

## 3. 已知限制 / 未做

1. **装饰音列的“多声部”只会在共享同一列时触发**：`buildColumns` 仍按同一 onset 的
   连续相同 `chord_id` 折列；不同 `chord_id` 的独立装饰音本来就会各占一列，不会因为
   本批改动合并。跨列的统一装饰音 voice lane 未做。
2. **装饰音仍无时值/符尾/符杠**：契约装饰音 `duration_tick=0`，不猜八分/十六分；
   本批只拆符干和斜杠。
3. **同向装饰音声部按一个装饰音符头宽线性增长**：三路以上为 0、1、2 倍装饰音符头宽；
   宽度模型已同步（`grace_notehead_width_spaces`）。
4. **带符杠组跨多声部仍只按第一个声部**：若数据把同一 `beam_group_id` 给多个声部，
   `BeamGroupPlan.voiceIndex` 仍取第一个事件所属声部；本批只补“同声部和弦全组音”，
   不改变该既有约定。
5. **带符杠和弦组跨列仍按每列偏移**：`emitBeamGlyphs` 逐列取本声部 `xOffsetSpaces`；
   某列只有一路同向声部时偏移为 0，跨列统一 voice lane 未做。
6. **TAB 不跟随声部/装饰音位移**：品位数字、圈号、pima 仍共用 `event_x`；装饰音的
   小符头/斜杠已随声部移动，但 TAB 标记不移动。
7. **真实出版谱未逐页复核**；装饰音临时记号仍按普通大小；弧不进纵向避让。

## 4. 下一步

1. 同向声部跨列的统一 voice lane（含符杠跨过单声部列）；
2. TAB 是否跟随声部位移的裁决；
3. L-D6 剩余：符杠缺口、装饰音类型/符尾、调号/拍号（力度已由 L-D6i 补上，见 [`route-dynamics.md`](route-dynamics.md)）；
4. 弧参与 `SystemVerticalExtents`；真实出版谱逐页视觉抽查；
5. 三音以上连续二度附点避让（L-D10b 遗留）。

## 5. 影响文件

- `core/layout/MultiVoiceDisplacement.kt`（`headWidthSpaces` 可选参数）
- `core/layout/RhythmModel.kt`（`beamGroups` 全声部音、装饰音按声部拆组、
  `offsetSameDirection`、`RhythmPlan.rules` 持有）
- `core/layout/GlyphFactory.kt`（装饰音逐组符干/斜杠、声部位移）
- `core/layout/MinWidthModel.kt`（装饰音声部位移包络）
- `core/layout/ScoreLayoutEngine.kt`（引擎 0.20.0→0.21.0）
- `core/layout/MultiVoiceStemTest.kt`、`GraceGlyphTest.kt`、`LayoutContractEdgeTest.kt`
- `core-test/visual/src/com/guitarscore/visual/VisualMain.kt`、`README.md`、
  `baseline/22-grace-beamed-chords.png`、`manifest.txt`、`_ci/visual-check.sh`
- `docs/handoff/route-grace-chord-beams.md`（新）、`route-grace.md`、
  `route-multivoice.md`、`route-voice-offset.md`、`route-diff.md`、
  `agents/status.yaml`、`docs/PROGRESS.md`、`docs/adr/README.md`（ADR-060）
