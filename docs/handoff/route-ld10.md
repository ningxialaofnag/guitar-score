# 路线 L-D10：高把位密集 16 分、三声部交织、四音和弦与相邻二度记号

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-vertical-extents.md`](route-vertical-extents.md)、
> [`route-diff.md`](route-diff.md)（L-D10/L-D6/L-D2/L-D8）、
> [`route-accidental.md`](route-accidental.md)。

---

## 0. 一句话结论

L-D10 的场景表补齐了三个整页/视觉场景：**高把位两位品位密集 16 分**、
**三声部交织**、**四音和弦加临时记号与部分横按+伸展**；同时实现同列和弦里
**相邻二度临时记号的横向错开**（低音记号不动，高音记号左移一个记号宽），并把错开量
计入列宽模型的左包络与首列谱号让白。没有旧基线变化：既有 16 张视觉基线逐文件未变，
新增 3 张后 **19/19 0 px**。

**L-D10 仍部分对齐**：三声部在**同一 onset 共用一根符干**（这是 L-D6b 的既有设计），
二度音**符头本身仍共用 x**（本批只错开临时记号；**L-D10b 已补**，见 §6 与
[`route-second-noteheads.md`](route-second-noteheads.md)）；`position` 的真实 App 交互回环、
部分横按的真实演奏者复核仍未做。

## 1. 场景缺口与做法

路线 §11.3 的 L-D10 场景表里，本批之前缺三项整页/视觉场景（两位数品位密集 16 分、
三声部交织、四音和弦+临时记号）和两项几何（相邻二度记号错开、部分横按+伸展的完整
标注）。本批逐项落地：

### 1.1 相邻二度临时记号错开（ADR-056）

新增 `AccidentalStagger.shiftsSpaces(column, rules, stepsOf)`：

- 取同列里 `accidental_display != null` 且 `staffSteps` 可用的音，按半 space 步数排序；
- 步数**连续相差 1**（自然音级相邻 = 二度）的连续段内，从低到高第 i 个额外左移
  `i × accidental_width_spaces`；低音（i=0）不动；
- 只影响 `accidental` 字形的 x 与列宽模型，不改 `event_x` 的一列一 x，也不改符头；
- `GlyphFactory.emitAccidental` 增加 `shiftSpaces`；`MinWidthModel` 把 shift 加入
  `width5` 与左包络，间距下限沿用既有 `rightExtent[i] + leftExtent[i+1]`；
- `ScoreLayoutEngine.accidentalClefReserveSpaces` 取全曲最大 stagger 计入首列让白，
  避免带二度和弦的首列记号压进谱号盒；
- 无相邻二度记号的谱面完全不触发，所以旧视觉基线逐文件未变。

**限制**：相邻二度的**符头**仍共用同一个 `event_x`（未做符头左右错位）；本批只解决
传统制谱里最显眼的「两个记号叠在同一 x」问题。三个以上连续二度用「第 i 个左移 i 个
记号宽」的保守规则，真实制谱通常只分两列，后续可收窄为两列。

### 1.2 高把位密集 16 分（视觉 17）

- 2 小节，每小节 16 个 16 分，全在 1 弦 12–15 品（两位数），四音一组符杠，显式上符干；
- 每个音都有左手 1–4、右手 p/i/m/a；
- `Ld10ScenarioTest.dense_two_digit_sixteenths_...` 断言：32 个两位数品位全部印发、
  相邻列数字盒不重叠、32 根符干、32 个不同 event_x、每组两层符杠（整页 ≥16 条）；
- 视觉 `17-dense-sixteenths`：2 行、202 字形、36 KB；按行实测上留白/分页与
  `L-D6h` 的纵向测量一起工作。

### 1.3 三声部交织（视觉 18 + 单元测试）

- 每小节 3 个声部：v0 旋律（1 弦 12–15 品，四分）、v1 内声部（2 弦 5–8 品，拍间八分）、
  v2 低音（6 弦 3–6 品，四分）；
- 同一拍上 v0/v1?（v0 与 v2，以及 v1 若在同拍）共享一列：`Ld10ScenarioTest` 用 3 个声部、
  v1 八分从 0 开始，每拍三声部同 onset，断言 8 个不同 x、16 个符头、同列 3 个不同 y、
  品位数字 12/5/3 全部保留；
- 视觉 `18-three-voices`：1 行、158 字形、29 KB，3 个声部在拍点共列、拍间内声部穿行；
- **已知限制**：同一 onset 的多声部共用一根符干/一个符组方向（L-D6b 设计）；BELOW_TAB
  只放一行 pima，同列第二个及以后 pima 按 L-D8 规则丢弃。三声部的真实可读性仍需
  演奏者复核。

### 1.4 四音和弦 + 临时记号 + 部分横按/伸展（视觉 19）

- m0：两个四音和弦，每个含两对相邻二度（D#3/E3、G#4/A4 与 F#3/G3、A#4/B4），
  四音全带临时记号、品位数字、圈号与 pima；
- m1：部分横按（2–4 弦同品 7，指 1 去重为一个圈号）+ 伸展音（1 弦 10 品指 4）；另
  一个高把位四音和弦（12 品横按 + 10 品伸展）；
- 视觉 `19-chord-accidentals`：1 行、85 字形、21 KB，8 个临时记号形成 4 个不同 x
  （两对二度各「低音原位 + 高音左移」），16 个符头/品位数字；
- 单元测试 `...four_note_chord_with_adjacent_second_accidentals...` 还断言：前一小节
  末音的符头不被后一小节错开的和弦记号越过（包络下限生效）。

## 2. 决定（ADR-056）

1. **只错开记号，不错开符头。** 本批目标是「相邻二度临时记号的横向错开」；
   符头左右错位涉及符干连接、加线、宽度模型和惯用方向，另开批次。
2. **连续段按自然音级步数判定。** 以 `staffSteps` 连续差 1 为二度；不按 MIDI 半音，
   避免把增二度/减二等变化音程误当二度，也与谱面音高拼写一致。
3. **左移量为 i × 记号宽。** 不引入新规则字段；`LayoutRules` 版本不变
   （1.12.0），`RenderRules` 不变，契约/schema/MusicXML 不变。引擎版本
   `layout-engine/0.16.0→0.17.0`（几何可能变化，`layout_id` 因此失效缓存）。
4. **首列让白取全曲最大 stagger。** 与 L-D6a 的「全曲统一预留」同口径；只有含
   临时记号的谱面才生效。
5. **场景以视觉+单元测试双钉。** 视觉给「画出来」的基线，单元测试给「事件数/
   字号/位置」的可执行断言；两者都通过才算补齐。

## 3. 验证

- `AccidentalGlyphTest` +1（和弦二度错开一个记号宽、符头仍共 x）。
- 新增 `Ld10ScenarioTest` 3 例（密集 16 分、三声部同拍、四音和弦相邻二度 + 前列
  包络）；`:core:layout:jvmTest` **190→194**。
- 全仓 `jvmTest`：**1374→1378 全绿**。
- 视觉：**19/19 0 px**；新增 `17-dense-sixteenths`、`18-three-voices`、
  `19-chord-accidentals`；旧 16 张逐文件未变；基线 16→19 张、258→345 KB。
- 性能与旧用例：无新增逐帧开销（`AccidentalStagger` 只在含临时记号的列上建小表）；
  `LayoutPerformanceTest` 未改基线；全仓回归见 CI。
- 平台：`:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64`、
  `:android:androidApp:assembleDebug`（见提交/G0）。
- 无契约/schema/MusicXML/渲染规则改动；`FretLabelPolicy`、把位号、四档标注与
  `L-D6h` 纵向测量未改。

## 4. 已知限制

1. **二度符头共用 x（L-D10b 已补）**。本批（L-D10）时记号错开后相邻二度符头仍
   部分重叠；L-D10b 已改为低音不动、奇数位符头右移一个符头宽，并同步加线、附点、
   弧锚点与宽度模型，见 §6 与 `route-second-noteheads.md`。
2. **同 onset 多声部共用符干**。三声部同拍只有一根符干、一个符头方向；每声部独立
   符干/符尾/符杠需扩展 `RhythmPlan` 的「列内按声部分组」（**L-D11 已补**，
   见 [`route-multivoice.md`](route-multivoice.md)）。
3. **BELOW_TAB 只有一行 pima**。三声部同列第二个 pima 被丢弃；见 L-D8 记录。
4. **连续三个以上二度记号** 采用逐个再左移的保守规则，真实制谱通常两列；后续可
   收窄。
5. **视觉只覆盖默认 PAGE/FULL**；演奏模式三声部、四档标注下的这些新场景未单出
   基线（L-D5 几何不变性已有单元测试）。
6. **真实谱未逐页复核**；三声部/高把位的演奏可读性需真实演奏者确认。
7. **部分横按括号**仍未做；符杠缺口、装饰音类型/符尾已由 L-D6k/L-D6l 补上
   （[`route-beam-gap.md`](route-beam-gap.md)、[`route-grace-types.md`](route-grace-types.md)）。

## 5. 下一步

1. ~~二度符头左右错位（接本批的记号错开），并处理符干/加线连接~~（已由 L-D10b 完成）；
2. ~~同 onset 多声部独立符干/符尾（至少两路），再接三声部视觉~~（已由 L-D11 完成）；
3. 三声部 + 演奏模式/四档标注的 App 真机复核与截图；
4. L-D6 的 128 分及更短休止随后由 L-D6m 补上（`route-short-rests.md`、ADR-065；符杠缺口由 L-D6k 补、装饰音类型/符尾由 L-D6l 补、调号/拍号由 L-D6j 补、力度由 L-D6i 补，见各自 route 文档）；
5. 弧参与 `SystemVerticalExtents` 测量；真实出版谱逐页视觉抽查。

## 6. L-D10b 补记：二度符头左右错位（2026-12-16）

§4.1 与 §5.1 的遗留项已由下一批 L-D10b 补齐：

- 同列自然音级连续的二度段内，奇数位（从低到高）符头右移一个 `notehead_width_spaces`
  （两音二度 = 高音右移；三/四音连续按奇偶交替）；低音、`event_x`、符干/符尾/符杠
  留在原位；
- 同线位加线合并成横向并集以盖过被移符头；附点排到段内最右符头右侧，两音二度且
  低音在线上时低音附点下移一个间；同 system 的弧端点跟随被移符头；
- `MinWidthModel` 计入右移与附点右排的右包络；引擎 `0.17.0→0.18.0`；
- `SecondNoteheadTest` 9 例；`:core:layout:jvmTest` 194→203、全仓 jvmTest
  1378→1387；视觉 20/20 0 px（`19-chord-accidentals` 重出，新增
  `20-second-clusters`；旧 18 张逐文件未变；基线 19→20 张、345→366 KB）；
- 限制：三音以上连续二度的附点纵向避让未做、装饰音列不参与、同 onset 多声部仍共用
  符干、弧仍不进纵向避让。

详见 [`route-second-noteheads.md`](route-second-noteheads.md)、ADR-057。

## 7. L-D11 补记：同 onset 多声部独立符干/符尾（2026-12-16）

§4.2 与 §5.2 的遗留项已由下一批 L-D11 补齐：

- `RhythmPlan.columnStemGroups` 按 `voice_index` 把同列音符分组，每组自己的时值、
  显式/默认方向与有效符杠组；`GlyphFactory` 按组发符干/符尾，`BeamGroupPlan`
  带 `voiceIndex`，`emitBeamGlyphs` 的符干长度/层数只看本声部；
- `MinWidthModel` 传入同一份 `RhythmPlan`，符尾宽度按声部判断；弧的拱向改用音符所属
  声部的方向；引擎 `0.18.0→0.19.0`，规则/契约/RenderRules 未改；
- `MultiVoiceStemTest` 6 例；`:core:layout:jvmTest` 203→209、全仓 jvmTest
  1387→1393；视觉 `18-three-voices` 重出（158→166 字形），其余 19 张未变，
  20/20 0 px；
- 限制：同 onset 三声部仍只有左右两个符干位置，装饰音和弦仍共用一根符干，带符杠
  和弦的组方向仍只取带 `beam_group_id` 的音，真实出版谱未逐页复核。

详见 [`route-multivoice.md`](route-multivoice.md)、ADR-058。
