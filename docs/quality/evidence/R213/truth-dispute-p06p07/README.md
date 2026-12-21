# R213 p06/p07：独立印刷字面仲裁、p07 界栏纠错与真实残余

日期：2026-12-22。计划出处：[R213 观察优先计划 §20 收尾](../../../R213-observation-first-plan.md#20-相邻-p06p07-r1r10盲测调号修正重放与通用回收基线2026-12-22)
的下一轮：先不读预测地对 p06/p07 做印刷字面独立仲裁，再据真实残余做局部恢复。
本轮只做真值仲裁、物理小节重映射和评分；**没有新增观察API调用**，未改生产识别链、契约、规范
`truth.musicxml`/`page-map.json`、正式门槛，也未改 r1–r10 任何冻结响应或预测文件。

## 1. 独立图像仲裁

两个独立子代理分别只读 `runs/p06/input-raw.png`、`runs/p06/preprocess/p06-system-01..06.png`
和 `runs/p07/input-raw.png`、`runs/p07/preprocess/p07-system-01..06.png`；它们不读模型预测、
响应、旧真值、页表或已有仲裁，自己裁剪放大后逐小节清点。任务是每个**实际印出的有音高符头**
（实心/空心、全部和弦成员、震写出来的每个重复头、小号倚音若有）的记谱音高与拼写；不含时值、
声部、读序验收。输出保留为原始首读：

- [arbiter-p06.json](arbiter-p06.json)：m87–98，**259** 个头；
- [arbiter-p07.json](arbiter-p07.json)：m99–110，**288** 个头。

两名仲裁最初都按 r10 报告拿到 p06 12小节 / p07 13小节的范围；主代理在回图时发现 p07 第2系统
的假界栏并通知 p07 仲裁，要求以印刷起始号与真实贯穿小节线为准重新交付。最终 p07 文件已明确更
正为 m99–110 的12个物理小节，并记录 x≈2886 是符干而非小节线。原 r1/r10 文件没有改。

## 2. 根因：p07 自动界栏把符干当小节线（D-038）

| 证据 | 事实 |
|---|---|
| p07 六个系统开头印刷号 | 99、101、103、105、107、109（[s3=103 放大](root-review/p07-system3-printed-label-103.png)） |
| 每系统真实内部贯穿小节线 | 1条；每系统2小节，共12小节 |
| r1/r10 检测的 p07 结构 | 13段，在系统2的 x≈2886 又多切一刀；后面整体号+1并虚增m111 |
| x≈2886 实际是什么 | m102 内低音 C5 的符干；[局部放大](p07-s2-false-bar-x2886.png)可见其上端接符头/符梁、不贯穿到小节线高度 |
| 为什么像素检测放行 | 该列墨柱 lo=412、hi=573；staff_top=418.5、staff_bottom=571；超出谱表只有6.5/2px，落在容差8px内 |

`detect_interior_barlines()` 因此需后续补区分“孤立贯穿小节线”和“连接符头的符干”的几何/端点
证据（已经登记 D-038，本轮未改检测函数）。计划 §20 原写的 p07 m99–111、13小节和旧真值诊断分
（p07 82/156=52.56%、总计240/323=74.30%）均因错误编号对齐而**作废，不得引用**；§20 已加更正
注记。原始成绩文件保留作为探测过程/缺陷证据，不静默改写。

本轮的补救只做在独立对照层：冻结 r10 的 p07 记录102+103按原顺序合并回物理m102，旧104–111
依次重映射为103–110。`prediction-physical-measures.json`仅含各物理小节的冻结预测音高列表与来源
记录号；总数仍 **543**。该重映射不修改任何原始 `responses/`、`prediction.json`、`summary.json`
或旧 `scorecard.json`。

## 3. 主代理根像素核对与两处仲裁订正

对两份独立首读与冻结预测的差异逐小节放大回图。p07 的5个差异小节全部由原图确认仲裁；p06 的
m97/m98 是**仲裁首读的定位/拼写错误**，m95 是真实遗漏。各图在 `root-review/`：

| 小节 | 独立首读 | 根像素判定 | 可核查依据 |
|---|---|---|---|
| p06 m97 起始空心 | C4 | **Bb3** | [宽图](root-review/p06-m97-low-head-wide.png)：系统6底线E4中心 y=519.5、线距38.25；白头中心 y≈575.9，在E4下1.47格=B3间，C4加线只是横过头部上缘。两降号→Bb3；冻结H2及旧truth同为Bb3 |
| p06 m98 起始空心 | E4 | **Eb4** | [局部](root-review/p06-m98-low-head-without-natural.png)：头在最低E4线上，左侧只有指法1，无还原号；系统6两降号→Eb4。冻结H0及旧truth同为Eb4 |
| p06 m95 低音 | G3、Bb4 | **确认真实遗漏** | [G3空心](root-review/p06-m95-G3-hollow.png)在A3下加线间；低音组模型已报告Bb4（F19）但raw uncertain且测量峰17.98<强核18.0；H3被r7宽空心守卫拒绝 |
| p07 m100 起始空心 | Eb4 | **确认** | [在最低E4线上、无临时号，两降号→Eb4](root-review/p07-m100-Eb4-hollow.png) |
| p07 m101 两次低E5 | E♮5×2 | **确认** | [第一次前清楚印♮](root-review/p07-m101-E5-natural.png)，第二次无新号、同小节同八度沿用；预测按调号写成Eb5×2 |
| p07 m104 两次低E5 | E♮5×2 | **确认** | [第一次前清楚印♮](root-review/p07-m104-E5-natural.png)，第二次沿用；预测写成Eb5×2 |
| p07 m105 两次低F5 | F#5×2 | **确认** | [第一次前清楚印♯](root-review/p07-m105-F5-sharp.png)，第二次沿用；预测写成F5×2 |
| p07 m106 起始空心 | D3 | **确认** | [下方第4条加线的空心D3](root-review/p07-m106-D3-hollow.png)清楚，预测未给该头自动音高 |

`reconcile_print_truth.py`只把 m97/pitches 的 `C4`→`Bb3`、m98的`E4`→`Eb4`两处写进对照层，
并在 `print-literal-p06p07.json.root_reconciliation_p06` 记录原因与原首读哈希；两份 arbiter 文件
逐字保留，不覆盖首读。未把预测的价值装进 truth：两处都是原先**与预测不同**的格，经独立像素
几何/调号规则才订正，订正后与预测的一致只是结果。

最终印刷物理分母：p06 **259**、p07 **288**、合计 **547**。本轮只仲裁唯一印刷符头音高/拼写多重集；
没有创建正式事件角色真值，`event_by_measure`为兼容评分器仅镜像物理列表，**不得**把该列当声部/事件
口径成绩或正式验收。

## 4. 冻结 r10 按真实物理小节评分（不是产品验收）

`prediction-physical-measures.json` + `print-literal-p06p07.json` →
[scorecard.json](scorecard.json)（由既有 `score_adjacent_next.py`计算，0新调）：

| 口径 | 自动=预测 | 正确 | 覆盖率 | 自动精度 | 错/多 | 未覆盖 |
|---|---:|---:|---:|---:|---:|---:|
| p06 · 印刷唯一符头259 | 257 | **257/259** | **99.23%** | **100.00%** | 0 | 2 |
| p07 · 印刷唯一符头288 | 286 | **280/288** | **97.22%** | **97.90%** | 6 | 8 |
| 合计 · 印刷唯一符头547 | 543 | **537/547** | **98.17%** | **98.90%** | 6 | 10 |

这是**同一套通用观察/回收流程首次不靠旧缩写真值的两页泛化实测**，只统计印刷有音高符头音高/
拼写，不能扩大到全谱、正式事件/时值/读序/声部或产品验收，也不把低于100称为达标。旧 r10 输出
中 p06 的31+6+6+…等列表未变，只修正 p07 与物理小节的对应关系。

## 5. 真实残余：只有5小节

| 页/物理小节 | 自动数 | 正确 | 印刷应有而漏 | 自动给了但错 | 已知原因（待下一步局部恢复） |
|---|---:|---:|---|---|---|
| p06 m95 | 22 | 22 | G3、Bb4 | — | G3空心像素被r7宽规则拒绝；Bb4已有raw uncertain报告F19，峰17.98差0.02未过强核；非模型完全漏看 |
| p07 m100 | 23 | 23 | Eb4 | — | r6模型已报raw hollow起点；独立像素候选H0（cx70.72,cy446.77）实际存在，但模型粗y偏133px未获配；r7错误把两个白色指法数字配成Eb5并已撤回，真Eb4仍留红 |
| p07 m101 | 24 | 22 | E♮5×2 | Eb5×2 | 低音第一次E5前有显式♮，初读accidental=none；程序按两降号得Eb5×2 |
| p07 m104 | 24 | 22 | E♮5×2 | Eb5×2 | 同m101，初始低E5未报显式♮ |
| p07 m105 | 24 | 22 | F#5×2 | F5×2 | 初始低F5未报显式♯，程序按自然F5×2 |
| p07 m106 | 23 | 23 | D3 | — | r6模型已报raw hollow起点；独立像素候选H0（cx79.02,cy558.76）存在，但粗y偏196px未获配，未自动定位 |

合计漏10、错/多6。残余集中两类：**起始低音空心头的定位/准入**（p06m95 G3、p07m100 Eb4、
p07m106 D3）和**低音声部显式临时变音的作用域**（p07m101/104的E♮5与m105的F#5）。m95另一个
漏音Bb4是模型已标疑、测量刚低于既有强核门限，不是要改阈值来凑一分。

## 6. 文件、复算与用量

- 独立首读：[arbiter-p06.json](arbiter-p06.json)、[arbiter-p07.json](arbiter-p07.json)；
- 根对账/复核图：`root-review/`、[p07假界栏放大](p07-s2-false-bar-x2886.png)；
- 生成器：[reconcile_print_truth.py](reconcile_print_truth.py)；
- 对照层与重映射：[print-literal-p06p07.json](print-literal-p06p07.json)、
  [prediction-physical-measures.json](prediction-physical-measures.json)；
- 评分：[scorecard.json](scorecard.json)。

复算（0新调）：

```bash
python3 docs/quality/evidence/R213/truth-dispute-p06p07/reconcile_print_truth.py
PYTHONPATH=tools/llm-omr/observation /tmp/r210-candidates/venv-oemer/bin/python \
  tools/llm-omr/observation/score_adjacent_next.py \
  --prediction docs/quality/evidence/R213/truth-dispute-p06p07/prediction-physical-measures.json \
  --truth-overlay docs/quality/evidence/R213/truth-dispute-p06p07/print-literal-p06p07.json \
  --out docs/quality/evidence/R213/truth-dispute-p06p07/scorecard.json
```

本轮观察API新增调用 **0**、token **0**、API费 **$0**；两个独立仲裁的图像读取不是生产观察API
调用，未混入之前119次用量。观察回归在本轮重跑 **48/48 通过**（`unittest -v`，1.398s）。

**新登记**：D-038（p07符干误判为界栏及旧诊断分作废）；D-036/D-037仍待用户/第三人复核，维持。
不改主真值/page-map，不修生产链，不把本对照层当正式订正结果。

## 7. 下一轮

只按以上真实残余做局部恢复：先恢复三枚已有模型raw报告/几何证据的起始低音空心头（p06m95 G3、
p07m100 Eb4、p07m106 D3），以及p06m95 Bb4的已标疑强核；用宽上下文/局部放大重新观察，每次都
保留原始报告与严格准入。再做p07m101/104/105的低音临时变音独立复核（♮/♯字形与同小节作用域），
未获充分证据的继续留红。不调全局阈值凑分，不改规范真值/正式门槛，不扩到p08+，不先做推理档位
A/B或生产化。
