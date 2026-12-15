# 路线 L-D10b：同列二度音的符头左右错位

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-ld10.md`](route-ld10.md)、[`route-accidental.md`](route-accidental.md)、
> [`route-dots.md`](route-dots.md)、[`route-arcs.md`](route-arcs.md)、
> [`route-diff.md`](route-diff.md)（L-D10）。

---

## 0. 一句话结论

同列里自然音级连续的**二度**不再把两个符头叠在同一个 `event_x` 上：
按从低到高的奇偶位，**奇数位符头右移一个符头宽**（两音二度 = 高音右移；
三/四音连续二度按奇偶交替）。低音仍在 `event_x`，符干/符尾/符杠留在原位，
临时记号仍在整列左侧的记号列；加线**按线位合并成横向并集**以盖过被移的符头，
附点排到本段最右符头之后（两音二度的低音在线上时，低音附点改放到线下方的间），
弧端点跟随被移的符头。版心宽度模型的右包络同步计入。没有二度同列的谱面零变化
（视觉旧 18 张逐文件未变；19 因本身含二度而重出）。

L-D10 遗留的「二度符头仍共用 x」已补；同 onset 多声部的独立符干/符尾已由 L-D11
补（见 [`route-multivoice.md`](route-multivoice.md)）。**L-D10b 仍部分对齐**：
装饰音列不参与错位，三音以上连续二度的附点纵向避让未做。

## 1. 为什么是「右移一个符头宽」

传统制谱里二度的两个符头必须横向错开。本实现先量了 Bravura 实际墨迹：
`noteheadBlack`/`noteheadHalf` 宽 1.18 space、高 1.0 space；两个符头纵向相差半 space
时，横向错开 0.5/0.6 space 仍有约 32%/27% 的墨迹重叠（`/tmp` 自测渲染，不可入库），
移位 1.16 space 才基本分开，1.18 space（正好一个符头宽）完全不重叠。
因此不用「半宽」，取 `notehead_width_spaces`；这样两符头盒相接，上符干恰在低音右缘
与高音左缘的接触点，下符干仍贴低音左缘。

选择**高音右移、低音不动**而不是两音各移一半：`event_x` 仍是排版的唯一横向来源
（F-04），符干/符尾/符杠/品位数字/圈号/pima 都不需要跟着算第二套 x；
被移的只是五线谱侧的一个字形和它的附属字形。

### 1.1 连续二度（三音以上）

同一段连续自然音级里按奇偶交替：第 0、2、4… 位不动，第 1、3、5… 位右移一个符头宽。

- C–D–E：C、E 在原位（二者是三度，1 space 的纵向间距 > 0.95 space 符头盒高），
  D 右移；三对里任何相邻二度都不再共 x；
- D–E–F–G：D、F 原位，E、G 右移；E 与 G 是三度同 x，同样靠纵向间距分开。

好处是**符干仍在原位**（UP 在低音右缘 / DOWN 在低音左缘），符尾、符杠、斜符杠、
符干长度都不变；不需要引入「多声部独立符干」那套更大的改动。
这不是唯一可能的制谱方案（LilyPond 对三音以上连续二度允许符头重叠），但保证任意
长度都不重叠、且改动面最小。

### 1.2 附点

- 二度段里的所有音：附点统一排到**本段最右符头**（右移后的高音）右侧；
  否则低音的附点会落在被右移的高音符头里。附点 x 用 `dotShiftSpaces`（= 一个符头宽）。
- 两音二度、**低音在线上**、高音在间里时，两个附点按默认都会落在高音所在的间：
  低音附点改放到它线**下**的间（Gould 的 “lower part on a line: drop the dot into
  the space below”），两个附点在纵向相隔 1 space。
- 三音以上连续二度的附点仍可能挤进同一个间；本批未做多间避让（见 §4）。

### 1.3 加线

没有二度时，同列各音 x 相同，`removeDuplicateLedgerLines` 同 y 只留一条。
符头右移后若仍只留低音那条，高音符头会缺一截加线。改为**同线位横向取并集**：
合并成一条从最左符头左侧出边到最右符头右侧出边的 `ledger_line`。
两侧出边仍取 `(ledger_line_width_spaces − notehead_width_spaces)/2 = 0.26 space`；
没有二度时并集就是原来的 1.7 space 宽，旧行为逐位不变。合并行的
`event_linear_index` 沿用首条（同一列内归列/避让/宽度记账不靠它区分多音）。

### 1.4 临时记号与弧

- 临时记号列不变：仍锚在 `event_x` 左侧，L-D10 的相邻二度记号错开（高音记号再左移
  一个记号宽）继续有效；不会因为符头右移而把记号也搬走。
- `ArcModel` 的端点由引擎收集的 `ArcNoteAnchor` 给出。本批在引擎里用同一个
  `SecondNoteheadDisplacement` 计算，把被右移符头的锚点也右移一个符头宽；
  同 system 的延音线/连音线从被移符头的右缘起弧。

### 1.5 宽度模型

`MinWidthModel` 对每个音新增 `headShift` 与 `dotShift`：
`width5` 计入右移量；`rightExtent` 取 `max(headHalf + headShift,
hw + dotAdvance + dotShift)`；加线取 `ledgerWidth + headShift`；左包络不变
（右移不产生新的左伸出）。相邻列间距仍由既有的
`max((minW[i]+minW[i+1])/2, rightExtent[i] + leftExtent[i+1])` 保证；
无二度的列逐位不变。

## 2. 决定（ADR-057）

1. **右移量为一个符头宽（`notehead_width_spaces`），低音不动。** 不引入新规则字段，
   `LayoutRules` 版本不变（1.12.0）、`RenderRules` 不变、契约/schema/MusicXML 不变。
2. **连续段奇偶交替**，符干/符尾/符杠原位；三音以上不重叠。
3. **段内附点右对齐；两音二度低音在线上时低音附点下移一个间。**
4. **同线位加线合并取并集**；弧锚点跟随被移符头。
5. **引擎版本 `layout-engine/0.17.0 → 0.18.0`**（同一 `layout_id` 的缓存键含引擎
   版本，几何变化不会命中旧缓存）。
6. **装饰音列不参与**：装饰音是小符头列，留待单独批次；本批 `column.is_grace`
   直接返回空表，行为不变。

## 3. 验证

- 新增 `SecondNoteheadTest` **9 例**：
  1. 两音二度上音符头右移一个宽、符头盒相接、上符干在原位；
  2. 下符干时低音仍左、高音仍右、符干贴低音左缘；
  3. 三音连续二度奇偶交替、低/高音同 x 且纵向 1 space 不撞、符干不动；
  4. 不同声部同拍的二度也按同规则错位；
  5. A3/B3 低音区二度：共享加线合并到高符头右侧，低音专属加线仍在低音中心；
  6. C4/D4 附点二度：两个附点同 x 且在高符头右侧留 gap，低音附点下移 1 space、
     两附点不重叠；
  7. 被移符头右缘的延音线起点；
  8. 二度 + 两个临时记号：记号仍锚在 `event_x` 左侧、L-D10 错开保持；
  9. 后一列不压住被右移的符头。
- 更新 `AccidentalGlyphTest`（和弦二度记号用例：符头不再共 x）与
  `LayoutContractEdgeTest`（引擎版本 0.18.0）。
- `:core:layout:jvmTest` **194→203**；全仓 `jvmTest` **1378→1387 全绿**
  （core:audio 111、fingering 303、layout 203、model 10、musicxml 79、omr 258、
  righthand 39、semantic 83、theory 32、ios:app 179、ui 90）。
- 视觉：**20/20 0 px**。`19-chord-accidentals` 重出（8 个记号位置不变，两对二度
  的符头不再叠成一团）；新增第 20 个用例 `20-second-clusters`（4 小节 20 事件、
  98 字形：两/三/四音连续二度、附点二度、低音区加线、下符干、二度临时记号、
  被右移符头上的延音线）；旧 18 张逐文件未变；基线 19→20 张、345→366 KB
  （单张 ≤200 KB）。
- `:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64`、
  `:android:androidApp:assembleDebug` 通过。
- 仪器：`_ci/g0.sh`（见提交）。

## 4. 已知限制 / 未做

1. **三音以上连续二度的附点纵向避让未做**：两音二度已按 Gould 处理；四音以上
   （如 D–E–F–G 附点）仍可能有附点落进同一间。真实制谱里这种组合也少见。
2. **装饰音列不参与错位**：装饰音和弦里若有二度，小符头仍共 x（`column.is_grace`
   返回空表）。
3. **同 onset 多声部共用一根符干**（L-D6b 既有设计，本批不改；**L-D11 已补**，
   见 [`route-multivoice.md`](route-multivoice.md)）；不同声部的同拍二度已按同规则
   错位。
4. **弧仍不进纵向避让/分页**（L-D6c 既有限制）；本批只让弧端点跟随被移符头。
   视觉 20 的附点二度与延音线分在不同小节，避免把「弧与附点相撞」的独立限制
   写进同一个基线。
5. **演奏模式/四档标注下的新场景未单出基线**；`event_x`/断行/分页不变（宽度模型
   变，但只在含二度的列），`PERFORMANCE`、`MINIMAL`、`NONE` 只过滤标记字形。
6. **真实出版谱未逐页复核**；音高/时值/指法均未改，视觉只覆盖构造谱。
7. **三音以上连续二度、二度附点的符号选择仍需演奏者/制谱者复核**。

## 5. 下一步

1. ~~同 onset 多声部独立符干/符尾（至少两路），接三声部视觉~~（已由 L-D11 完成）；
2. 三音以上连续二度的附点纵向避让（或改用多条附点列）；
3. 装饰音和弦的二度错位（小符头宽的比例规则）；
4. L-D6 剩余：符杠缺口、装饰音类型/符尾、调号/拍号（力度已由 L-D6i 补上，见 [`route-dynamics.md`](route-dynamics.md)）；
5. 三声部 + 演奏模式/四档标注的 App 真机复核与截图；
6. 弧参与 `SystemVerticalExtents` 测量；真实出版谱逐页视觉抽查。

## 6. 影响文件

- `core/layout/SecondNoteheadDisplacement.kt`（新）
- `core/layout/GlyphFactory.kt`（符头/加线/附点/ledger 合并）
- `core/layout/MinWidthModel.kt`（右移与附点位移的右包络）
- `core/layout/ScoreLayoutEngine.kt`（弧锚点、引擎版本 0.18.0）
- `core/layout/SecondNoteheadTest.kt`（新，9 例）
- `core/layout/AccidentalGlyphTest.kt`、`LayoutContractEdgeTest.kt`
- `core-test/visual/VisualMain.kt`、`README.md`、`visual-check.sh`、
  `baseline/19-chord-accidentals.png`、`baseline/20-second-clusters.png`、`manifest.txt`
- `docs/handoff/route-second-noteheads.md`（新）、`route-ld10.md`、`route-diff.md`、
  `docs/adr/README.md`（ADR-057）、`agents/status.yaml`、`README.md`、`docs/PROGRESS.md`
