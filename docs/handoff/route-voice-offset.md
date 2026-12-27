# 路线 L-D12：同向多声部的符头/符干横向错位

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-multivoice.md`](route-multivoice.md)、
> [`route-second-noteheads.md`](route-second-noteheads.md)、
> [`route-diff.md`](route-diff.md)（L-D10/L-D11/L-D12）。

---

## 0. 一句话结论

同 onset 的多声部在 L-D11 里已经各有符干/符尾，但符干只能贴在 `event_x` 左右两侧，
两个都向上的声部（或两个都向下的声部）仍会共用同一根符干的位置，符头也叠在同一个
x 上。本批按**符干方向**分组，在同一方向的声部之间按**平均线位**排序：最低的声部
留在 `event_x`，其余依次右移一个 `notehead_width_spaces`，并且符头、加线、附点、
临时记号、符干、符尾、符杠和弧端点都跟着移动；TAB 侧的品位数字/圈号/pima 仍共用
`event_x`。方向相反的两声部、单声部与所有既有普通谱面逐位不变。

新视觉 `21-three-voice-offset` 是 1 小节 2 列 6 音，首列三声部中两路上行声部
（G4/A4 与 G3/A3）分开一个符头宽，另一路下行声部仍在左侧。普通视觉 **21/21 全 0 px**；
新增 6 个 `MultiVoiceStemTest`，`:core:layout:jvmTest` 209→**215**、全仓 `jvmTest`
1393→**1399** 全绿。引擎 `0.19.0→0.20.0`，`LayoutRules`/`RenderRules`/契约/schema/
MusicXML 均未改。

## 1. 设计

### 1.1 按方向分组，再按平均线位排等级

新增 `MultiVoiceDisplacement.offsets(groups, rules, stepsOf)`：

- 只处理同一列里 `StemGroupInfo.direction` 相同的组；每组取组内音符 `staffSteps`
  的平均值，按从低到高排序，平均值相同按 `voice_index`；
- 第 0 位偏移 0，第 1 位偏移一个符头宽，第 2 位偏移两个符头宽，依此类推；
- 方向相反的组不参与。两路一上一下时偏移都是 0，因此视觉 18 等既有谱面不变；
- 只看同一列。某列只有一路同向声部时没有偏移，单声部谱面零变化。

`StemGroupInfo` 新增 `xOffsetSpaces`（默认 0），`RhythmPlan.columnStemGroups` 在组建立
后填入。`event_x` 仍是每列唯一的横向来源（F-04）；偏移量只作用于五线谱侧的实际字形，
与 L-D10b 的符头错位同一思路。

### 1.2 为什么是一个符头宽

和 L-D10b 的二度高音右移保持一致：Bravura 符头宽 1.18 space，两个同向声部的符头
盒在 1.18 space 位移后刚好相接而不重叠。没有新增规则字段；若以后要给三声部更紧的
错位量，需要单独裁决并同时改宽度模型与视觉基线。

### 1.3 不和 L-D10b 叠加

L-D10b 的二度奇偶错位是**按列的全部音高**算的。若不处理，「两个同向声部正好是二度」
（例如 C4 与 D4 都向上）会被二度规则和声部规则各移一次，变成两个符头宽。

`SecondNoteheadDisplacement.of` 新增可选 `voiceShiftOf`：凡 `xOffsetSpaces > 0` 的音
不进入二度段的 `byStep`，因此只受声部整体位移控制；方向相反、没有声部位移的二度仍
按 L-D10b 处理。既有 `SecondNoteheadTest.second_across_voices_also_offsets_the_upper_head`
保持原预期（两个同向声部二度时只差一个符头宽）。

### 1.4 哪些字形跟着移动

`GlyphFactory.buildSlice` 按 `stemGroups` 建立 `note_id → xOffsetSpaces`，传给
`emitEventGlyphs`：

- 符头、加线、附点、临时记号按 `x + voiceShiftPx` 发射；
- 逐音/成杠的符干使用 `group.xOffsetSpaces`，符尾跟着符干；`emitBeamGlyphs` 每列用
  该声部的偏移计算符干与符杠起点；
- `ScoreLayoutEngine` 的 `ArcNoteAnchor.x` 同时加二度位移与声部位移，弧仍跟随音符；
- `MinWidthModel` 用同一 `xOffsetSpaces` 更新左右包络：右包络计入符头/加线/附点/
  符尾的右移，左包络扣除声部位移（临时记号也跟着走）；
- TAB 的 `fret_number`、`left_finger`、`right_finger` **不移动**，仍锚在 `event_x`，
  与「TAB 共用一列」的既有规则一致。

引擎版本 `layout-engine/0.19.0 → 0.20.0`；规则、渲染规则、契约/schema/MusicXML 未改。

## 2. 验证

### 2.1 单元测试

`MultiVoiceStemTest` 6→**12 例**，新增：

1. `three_same_direction_voices_are_offset_in_pitch_order`：三路都向上，按低/中/高
   分别偏移 0、1、2 个符头宽；既检查符干也检查符头中心。
2. `same_direction_voice_offset_is_reserved_by_the_width_model`：窄规则下两路同向
   声部的列距至少为 2 个符头宽，覆盖右移后的右包络。
3. `beamed_same_direction_voices_keep_distinct_stem_and_beam_x`：两路同向都成杠时
   四根符干与两条主符杠的 x 分别相差一个符头宽。
4. `tie_endpoints_follow_the_shifted_voice_head`：延音链起点/终点都落在被右移符头的
   左右缘。
5. `accidental_of_a_shifted_voice_moves_with_its_notehead`：临时记号跟着声部右移。
6. `ledger_and_dot_of_a_shifted_voice_follow_its_notehead`：加线中心与附点圆心都跟
   被移符头走。

既有测试更新两处：`MultiVoiceStemTest.two_voices_at_the_same_onset...` 断言反向声部
不位移（符头仍在 event_x）；`three_voices_at_the_same_onset_keep_three_stem_groups`
从「两个上行声部共用右侧」改为「较高上行声部右移一个符头宽」，并检查符头。
`Ld10ScenarioTest.three_voices_at_the_same_onset_share_one_column_but_keep_all_labels`
改为允许 `v1` 的符头在 `event_x + 一个符头宽`，同时确认三个 y 仍不同、TAB 品位数字
仍在 `event_x`。`SecondNoteheadTest` 不改。

结果：`:core:layout:jvmTest` 209→**215**；全仓 `jvmTest` 1393→**1399 全绿**
（core:audio 111、fingering 303、layout 215、model 10、musicxml 79、omr 258、
righthand 39、semantic 83、theory 32、ios:app 179、ui 90）。

### 2.2 视觉

新增 `21-three-voice-offset`（1 小节 2 列 6 音）：

- `v0` G4/A4（弦 1，3/5 品，向上）、`v1` C4/D4（弦 2，1/3 品，向下）、
  `v2` G3/A3（弦 4，5/7 品，向上）；首列三声部同 onset。
- 首列两路向上中，`v2` 在 `event_x`、`v0` 在 `event_x + 1.18 space`；`v1` 在
  `event_x` 左侧下行。三根符干分别为左、右、更右；三个符头 y 不同。
- manifest：43 字形（`barline=1,clef=1,fret_number=6,ledger_line=4,left_finger=6,
  notehead=6,right_finger=2,staff_line=5,stem=6,string_line=6`）；`right_finger=2`
  是 BELOW_TAB 只保留每列第一个 pima 的既有 L-D8 限制，不是本批回归。
- 旧 20 张逐文件未变；普通检查 **21/21 全 0 px**；基线 20→21 张、366→378 KB。

`core-test/visual/README.md`、`_ci/visual-check.sh` 的用例数同步到 21。

### 2.3 平台编译

`:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64` 与
`:android:androidApp:assembleDebug` 通过（Android SDK 在 `~/Library/Android/sdk`，
构建时显式设置 `ANDROID_HOME`）。

## 3. 已知限制 / 未做

1. **每列独立决定偏移**：同向声部只在同时出现的那一列错开；如果某声部的符杠跨过
   「只出现一路同向声部」的列，该声部在不同列的符干 x 会跳回/跳出。没有做整段
   voice lane 的统一偏移。
2. **三路以上同向的列宽**：按 0/1/2… 个符头宽线性增长，三路同向时列宽多出两个
   符头宽；没有压缩或交错复用。
3. **装饰音列不参与**：`columnStemGroups` 的装饰音仍是一组，多声部装饰音和弦
   共用一根符干（L-D6g/L-D11 限制）。**L-D13 已补**：共享同一装饰音列的多声部按
   `voice_index` 拆符干/斜杠；同向时以 `grace_notehead_width_spaces` 为步长错位
   （[`route-grace-chord-beams.md`](route-grace-chord-beams.md)）。
4. **带符杠和弦的组方向**仍只看带 `beam_group_id` 的音，未看本声部全组音符。
   **L-D13 已补**：方向改用本声部全组音。
5. **TAB 不跟着错位**：品位数字/圈号/pima 仍共用 `event_x`；如果希望 TAB 也按声部
   错位，需要单独裁决并改宽度模型。
6. **真实出版谱未逐页复核**；弧仍不进 `SystemVerticalExtents`，三音以上连续二度的
   附点纵向避让仍未做。

## 4. 下一步

1. ~~装饰音和弦按声部拆符干；带符杠和弦的组方向改用本声部全组音符~~（L-D13 已落）；
2. 同向声部跨列的统一 voice lane（含符杠跨过单声部列）与 TAB 是否跟随的裁决；
3. L-D6 剩余：符杠缺口、装饰音类型/符尾、调号/拍号（力度已由 L-D6i 补上，见 [`route-dynamics.md`](route-dynamics.md)）；
4. 弧参与 `SystemVerticalExtents`；真实出版谱逐页视觉抽查；
5. 三音以上连续二度附点避让（L-D10b 遗留）。

## 5. 影响文件

- `core/layout/MultiVoiceDisplacement.kt`（新）
- `core/layout/RhythmModel.kt`（`StemGroupInfo.xOffsetSpaces`、按方向算偏移）
- `core/layout/GlyphFactory.kt`（符头/加线/附点/记号/符干/符尾/符杠的声部位移）
- `core/layout/SecondNoteheadDisplacement.kt`（`voiceShiftOf`，避免与声部错位叠加）
- `core/layout/MinWidthModel.kt`（右包络/左包络/加线/附点/符尾按声部位移）
- `core/layout/ScoreLayoutEngine.kt`（弧端点、引擎 0.20.0）
- `core/layout/MultiVoiceStemTest.kt`、`Ld10ScenarioTest.kt`、`LayoutContractEdgeTest.kt`
- `core-test/visual/VisualMain.kt`、`README.md`、`baseline/21-three-voice-offset.png`、
  `manifest.txt`、`_ci/visual-check.sh`
- `docs/handoff/route-voice-offset.md`（新）、`route-multivoice.md`、`route-diff.md`、
  `agents/status.yaml`、`docs/PROGRESS.md`、`docs/adr/README.md`（ADR-059）
