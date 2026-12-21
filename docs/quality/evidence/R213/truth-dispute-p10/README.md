# R213 p10：末页独立印刷仲裁、盲测基线、残余定向恢复与 272/272

日期：2026-12-22。计划出处：[R213 观察优先计划 §24 下一轮](../../../R213-observation-first-plan.md)。
本页是同一份十页《Un Sueño en la Floresta》的最后一页；p11 不在该 10 页语料中，下一页 PDF
是另一首作品。本轮只做印刷有音高符头的记谱音高/拼写多重集，不评时值、声部、读序或生产验收，
不改生产识别链、规范 truth/page-map 或正式门槛。

## 1. 输入与页边界

- 同一 `/tmp/gs-quality/sueno/r206-sueno-10p.pdf`（SHA-256 `568b0d6a…bb464`）的 PDF 第 10 页，
  pypdfium 600dpi 灰阶 7017×4961，存为
  [`runs/p10/input-raw.png`](../runs/p10/input-raw.png)（SHA-256
  `05e52b0d9780f834b33bb5e62090d3d009ca922077650c8330f3db86fb8ed7fc`）。
- 既有 `prepare_adjacent_pages.py --page p10` 得 6 个系统、无内容改动。纯像素 `detect_interior_barlines`
  自动分出 **12 段 = 2/2/2/2/2/2 小节**，与页面真实贯穿小节线一致；本页没有
  D-038 那种把符干当界栏的自动切分 ([autolayout](../runs/p10/autolayout.json))。
- 印刷系统起始号（[六系统标签放大](root-review/p10-printed-measure-numbers.jpg)）为
  **135/137/139/141/143/145**；每系统实际 2 小节，末系统在 x≈3401 处真实小节线后为终止和弦，
  无另印起号，顺编为 m146。物理范围 **m135–146，12 小节**。
- **D-040 规范 truth/page-map 与新页冲突（只登记未修）**：[规范 page-map](../../../truth/un-sueno-en-la-floresta/page-map.json)
  仍写 p10=m135–150（16 小节）；规范 `truth.musicxml` 在 p10 有 16 小节/189 个事件，
  与印刷页的 12 小节/272 个印刷符头不一致。独立仲裁和评分只依据图像；规范 XML/page-map 未改。
  这与既有 D-035（p04/p05 的页表边界与 PDMX 震音缩写）同类，但 p10 的差数是 4 小节并影响曲尾，
  因此独立登记 D-040，留待阶段结束后裁定。

## 2. 两路隔离印刷仲裁与冻结对照层

两个隔离读者只读 `input-raw.png`、`preprocess/score-clean-gray.png` 和
`preprocess/p10-system-01..06.png`，不看模型响应、预测、规范 truth、page-map 或旧报告：

- [arbiter-p10-a.json](arbiter-p10-a.json)
- [arbiter-p10-b.json](arbiter-p10-b.json)

二者独立给出同一物理范围 m135–146，**每小节计数 24×11 + 8 = 272**（m146 终止和弦 8 枚），
**12 小节的有序写谱音高数组逐项完全相同**，`uncertainties=[]`。六个系统均为高音谱号、一个升号 F#；
每枚实际印出的符头都计入（三叠重复符头按三枚计，终止和弦两列共 8 枚；符干/梁/加线/指法/变音号不计）。
[`reconcile_print_truth.py`](reconcile_print_truth.py) 对该一致性做断言并冻结
[`print-literal-p10.json`](print-literal-p10.json)：`physical_by_measure` 键为 135–146，
`event_by_measure` 仅镜像物理口径、未仲裁事件角色。主代理的像素/放大根复核见
[`root-review/`](root-review)。

## 3. 冻结盲测（r1）与零调用调号重放（r2）

- **r1 新盲测**：`run_adjacent_next_probe.py --pages p10 --first-measure 135 --provider …`，
  12 小节按宽度自动切片共 **60 次** fresh deepseek-flash、`thinking=disabled` 调用；
  使用既有 shape-first v2 最终审计配置与默认一升号。原始票/裁图/冻结预测全在
  [`observation-first-adjacent-p10-r1`](../observation-first-adjacent-p10-r1/prediction.json)。
  API `input_tokens=43520`、cache read 0、`output_tokens=9456`，latency 合计约 51.98 s。
- **r2 调号零新调重放**：逐系统看印刷调号确认全页一个升号 F#（[system-key-map.json](system-key-map.json)），
  用 `run_adjacent_next_key_replay.py` 重放 r1；记录仍 12 条、自动仍 254，未改 r1 原始响应。
  [`r2 prediction`](../observation-first-adjacent-p10-r2-key-aware-replay/prediction.json)。
- **未修复盲测基线（对印刷对照层，r2，0 新调）**：

| 口径 | 自动=预测 | 正确 | 覆盖率 | 自动精度 | 错/多 | 未覆盖 | 全对小节 |
|---|---:|---:|---:|---:|---:|---:|---:|
| p10 · 印刷唯一符头 272 | 254 | **250/272** | **91.91%** | **98.43%** | 4 | 22 | 3/12 |

  3 个全对小节是 m136/m139/m140；非全对 9 小节是 m135/m137/m138/m141/m142/m143/m144/m145/m146。
  自动数按 r2：22,24,24,21,24,24,23,22,21,22,21,6。详见 [scorecard.json](scorecard.json)。
  **这是新页真实盲测，不是 100%，也不能拿审计后恢复值替换。**

## 4. 残余审计（只登记，不修核心）

[`residual-audit.json`](residual-audit.json) 逐项列出 baseline 的 4 个错/多和 22 个缺失真实符头：

- **4 个错/多**：
  - 3 个是 **D-039 在 p10 复发**：模型 filled 报告被配给 hollow 白隙候选：m138 H1/H2 均误得 A4
    （r3 三票均判手写指法 1，筛除）；m144 H1 误得 E5（r3 分裂未动，r4 紧裁三票 `blank_gap_not_symbol`，筛除）。
  - 1 个是 m137 `F176` 的 tiny filled 距离峰落在已有空心 G3 `H4` 的深色上缘（中心距 16.824 px，
    小于一个谱步 19 px），误得 A3；r3 三票均判该点属于 `printed_hollow_notehead`，r4 据同一 H4 的几何
    与三票语义把它作为重复碎片筛除，保留真正的 H4=G3。
- **22 个缺失**：11 个是已存在但粗报告未认领的普通 filled 强候选、3 个是已存在未认领的 compact diamond-core；
  7 个是粗检没走到（符干并入核心）的实心菱形头，由局部距离变换在 ±30 px 间隙量出中心；
  1 个是已量到但 raw uncertain 的 m143 H2 空心 G3。7 条无形状候选的 pending 报告**没有**
  被自动当成真值/准入；所有准入均另需三票。
- **D-041 新登记（只登记未修）**：v2 形状候选检测器对“符干并入实心菱形核心”的 7 枚头漏检
  （compact diamond 的 core 高/宽界限），并在 m137 空心头边缘收出 tiny filled 重复候选 F176。
  本轮用局部受控测量/紧裁恢复，未改 `notehead_measure_v2.py`。

## 5. 审计后定向恢复（r3 / r4 / r5，均保留前阶段）

| 阶段 | 新调用 | 改变 | 自动=预测 | 正确 | 覆盖率 | 自动精度 | 错/多 | 未覆盖 |
|---|---:|---|---:|---:|---:|---:|---:|---:|
| r2 冻结盲测 | 0（保留 r1 60 次） | 调号重放 | 254 | 250/272 | 91.91% | 98.43% | 4 | 22 |
| r3 残余定向 | 26 目标×3 = **78** | 18 个改变；8 个未准入未改 | 268 | 266/272 | 97.79% | 99.25% | 2 | 6 |
| r4 紧裁局部化 | 7 目标×3 = **21** | 6 个投票改变 + 1 个几何重复筛除；X1 仍分裂不猜 | 271 | 271/272 | 99.63% | 100.00% | 0 | 1 |
| r5 单独菱形复核 | 1 目标×3 = **3** | X1 8×紧裁新三票一致后准入 | **272** | **272/272** | **100.00%** | **100.00%** | **0** | **0** |

- **r3（[summary](../observation-first-adjacent-p10-r3-residual-recovery/summary.json)）**：
  26 目标=21 admit、1 resolve、4 screen；其中 7 个局部测得隐藏候选。78 次调用后，18 个改变=
  10 个普通未认领 filled +6 个局部隐藏菱形 +2 个手写指法白隙筛除；8 个未获 3/3 自信一致的
  目标（含 F176、H2、X1 及 5 个被邻近数字/变音号干扰的普通候选）原样保留。
  API input 38494、cache read 82904、output 4302，latency 约67.109 s。
- **r4（[summary](../observation-first-adjacent-p10-r4-localization-refinement/summary.json)）**：
  7 目标×3=21 次；4 个普通 filled 用排除相邻手写数字/变音号的紧裁图获 3/3；
  m143 H2 用排除左侧手写0的紧裁图获 3/3 hollow，释放 G3；m144 H1 3/3 white gap 筛除；
  m137 F176 作为 H4 同一空心头的重复碎片几何筛除。m146 X1 仍 1 个 `other_nonpitched_symbol`
  对 2 个 `printed_filled_notehead`，未达到门槛，**没有**写进 r4。
  API input 9031、cache read 22652、output 1096，latency 约22.732 s。
- **r5（[summary](../observation-first-adjacent-p10-r5-column-disambiguation/summary.json)）**：
  只剩 m146 X1 一个目标；r3/r4 的 6×图仍带邻近印刷指法 1。r5 另制一个仅包住菱形块及符干/加线的
  8×新紧裁图（[detail](../observation-first-adjacent-p10-r5-column-disambiguation/crops/p10-m146-X1-isolated-detail.png)，
  仍只输入无标注原图+归一化坐标），三次 fresh 关闭推理全部 `printed_filled_notehead`，按门槛准入。
  API input 1206、cache read 1920、output 170，latency 约4.696 s。
- 最终 stage 自动 272、对冻结印刷对照层 **272/272 = 100%**，自动精度 100%，错/多 0、未覆盖 0，
  12/12 小节全对（前11节各24、末节8）。前四阶段预测/响应/裁图全部保留，未覆盖改写。
- 本轮脚本记录的 API fresh 调用合计 60+78+21+3=**162 次**；两份独立仲裁子是隔离读者，不混入上述 API 用量账。

## 6. 边界与下一项

- **不得扩大**：272/272 是同一张 p10 上按审计后的定向恢复结果，**不是新页盲测 100%、不是整曲 100%、
  不是完整时值/声部/读序/事件角色/产品验收**。原始盲测 250/272=91.91% 必须并行保留；
  p01–p10 的每页结论各自只覆盖其印刷有音高符头音高/拼写多重集，不能相加成产品准确率。
- 本轮未改生产 Kotlin 识别链、校验器、门槛、规范 truth.musicxml/page-map 或 D-028–D-039 的修复状态。
- **待用户裁定**：D-036/D-037（p04/p05 的 Ab5/natural 与 m76 grace natural）、D-038（假界栏根因，未修）、
  D-039（跨形态关联，p10 再复发）、D-040（p10 规范页表/p10 曲尾与印刷页 12 小节冲突）、
  D-041（实心菱形候选漏检/空心边缘 tiny 重复）。
- p10 是这份 10 页《Un Sueño》语料的最后一页；**p11 不存在**（原书下一页 PDF 是另一首《Etude No.7》）。
  因此下一轮不造 p11、不扩到另一首；按既定路线等待用户对上述真值/缺陷与是否开始阶段收尾/汇总作裁定。

收尾：计划出处§24下一轮；完成项为 p10 600dpi 输入/自动分页/两份独立印刷仲裁272头、
60次新盲测与零调用调号重放、基线250/272、残余审计、r3/r4/r5 受控恢复272/272、
D-040/D-041登记与D-039 p10复发追加、观察回归 **59/59通过**；下一轮不生成不存在的 p11，
保留原始盲测并整理待裁定项。
