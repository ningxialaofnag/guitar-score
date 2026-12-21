# R213 p08/p09：独立印刷仲裁、调号零调用重放与调号换页盲测基线

日期：2026-12-22。计划出处：[计划 §22 收尾](../../../R213-observation-first-plan.md#22-相邻-p06p07-r11按字面残余做定向局部恢复2026-12-22)
下一轮：扩到下一组相邻整页做新盲测，并先用印刷起始号/真实小节线核对自动分页。本文件记录
p08/p09 的输入、独立印刷字面仲裁、零调用调号重放、D-038再次触发的物理重映射和**未修复的
真实盲测基线**；本轮没有新增局部恢复调用，也没有改生产识别链、正式门槛或规范truth/page-map。

## 1. 输入与独立印刷字面仲裁

从同一 `/tmp/gs-quality/sueno/r206-sueno-10p.pdf` 的 PDF 第8/9页（PyMuPDF/pypdfium 600dpi）
得灰阶7017×4961原图：`runs/p08/input-raw.png`、`runs/p09/input-raw.png`。既有
`prepare_adjacent_pages.py` 做同一600dpi去斜/净化，各得到6个系统。没有读页表/真值来选
切片；切图仅由程序检测的像素界栏产生。

两个独立隔离读者只读各自 `input-raw.png` 与 `preprocess/pXX-system-01..06.png`，自行裁剪放大，
不看模型响应/预测、旧真值、页表或既有仲裁。各自交付：

- [arbiter-p08.json](arbiter-p08.json)：**m111–122，12小节均为24枚，共288个印刷有音高符头**；
- [arbiter-p09.json](arbiter-p09.json)：**m123–134，12小节均为24枚，共288个印刷有音高符头**。

两页均为6系统、每系统2个物理小节；印刷系统起始号分别是 p08 **111/113/115/117/119/121**、
p09 **123/125/127/129/131/133**。两首读 `uncertainties=[]`，并逐一列出每小节的写法、重复组、
空心/实心低音、局部变音和作用域。主代理抽查 p08 m113 的600dpi放大（[原图](root-review/p08-m113-natural-signs.png)）：
调号两降号之外确有独立♮，该小节高/低E读本位，与仲裁一致；p09独立读未发现需要根订正的差异。
本阶段没有第三人复核，因此是**独立首读对照层**，不改正式真值。

可见调号（没有用旧truth）：
- p08系统1、2及系统3前半（m111–m115）为两个降号（B♭、E♭）；
- p08系统3双纵线前印还原号取消B♭/E♭并加F♯，**m116起至系统6为1个升号F♯**；
- p09全部6系统为1个升号F♯。

## 2. D-038 在 p08/p09 再次触发与物理重映射

自动界栏对两页都错切成13段（p08旧111–123、p09旧124–136），不是真实小节数：

| 页/系统 | 错误界栏 | 原图像素事实 | 正确物理范围 |
|---|---|---|---|
| p08 s3 | x≈3505 | [m116内部低音符干](root-review/p08-s3-false-bar-x3505.png)，不是贯穿小节线；s3实际只有m115、m116，下一系统印117（[见s4](root-review/p08-system4-printed-117.jpg)） | p08 m111–122；旧116+117→物理116，旧118–123→117–122 |
| p09 s1 | x≈2804 | [m124内部低音符干](root-review/p09-s1-false-bar-x2804.png)，不是贯穿小节线；s1实际只有m123、m124，下一系统印125（[见s2](root-review/p09-system2-printed-125.jpg)） | p09 m123–134；旧124→123，旧125+126→124，旧127–136→125–134 |

`reconcile_print_truth.py`只在对照/评分层撤销这两个假分隔，不改r1响应、r1原预测、autolayout或
D-038登记；D-038保持未修，且在台账中追加了 p08/p09 复发证据。重映射后自动总数不变：
549＝p08 274+p09 275。

## 3. 调号零调用重放（r1→r2）

冻结r1探针沿用第一组默认 `KEY_FIFTHS=1`（一个升号）。这对p09全部和p08 m116以后正确，但
p08 m111–m115实际为两降号，直接评分会错杀正确的B/E拼写。因此：

1. 先冻结r1全部120次原始响应/预测（提交 `cd6...` 见git log）；不修改r1。
2. 以仅看印刷谱号后调号的 `key-map-p08p09.json` 零新调重放：
   `run_adjacent_next_key_replay.py --base ...p08p09-r1/prediction.json --out ...p08p09-r2-key-aware-replay`，
   并扩展可选 `--measure-key-map` 处理p08系统3换调号发生在小节之间（旧r1的115→-2；
   旧116、117都是物理m116的两段→+1）。p09全六系统+1。
3. 重放只改确定规则的调号解释，不重问模型；r2自动总数仍549。
   p08 m111–m115以-2重算，m116起+1；p09全+1。

## 4. 未修复的真实盲测基线（r2重放+物理重映射后）

用既有 `score_adjacent_next.py` 对[印刷对照层](print-literal-p08p09.json)评分，见
[scorecard.json](scorecard.json)。**这不是产品验收，也还没有做局部恢复**：

| 页/口径 | 自动=预测 | 正确 | 覆盖率 | 自动精度 | 错/多 | 未覆盖 | 全对小节 |
|---|---:|---:|---:|---:|---:|---:|---:|
| p08 · 印刷唯一符头288 | 274 | **253/288** | **87.85%** | **92.34%** | 21 | 35 | 5/12 |
| p09 · 印刷唯一符头288 | 275 | **272/288** | **94.44%** | **98.91%** | 3 | 16 | 2/12 |
| 合计 · 印刷唯一符头576 | 549 | **525/576** | **91.15%** | **95.63%** | 24 | 51 | 7/24 |

这里只是印刷有音高符头的记谱音高/拼写多重集；未仲裁事件角色，`event_by_measure`仅镜像物理，
不作事件口径或时值/声部/读序/产品验收。p08、p09是**新的盲测页**，未按其真值修过任何目标；
整体91.15%低于前组审计后结果，也不冒充100%。

### 非全对小节（17小节；用于下一轮局部恢复，不是已修复）

p08（7小节）：
- m111 自动20/24：少A6×3、C6；m122自动21/24：少C6×2、G5；m117自动22/24：少E5、D6。
- m113自动19且仅3个对：局部♮漏读导致大量E被按调号写成E♭；m114自动24但3个B♭5应为B♮5；
  m115低音F4应为F♯4；m121自动D#5应为D5。

p09（10小节，多数只漏一个低音）：
- m124少F#5；m125少E5；m127少B5；m128少E6；m129少C6；m130少B5×3、D5×2且错D#5×2；
  m131少B5；m132少G5；m133自动C5但应为D5；m134少C5×2、E5。
- 这些计数是审计后的真实残余，不能当作模型在该页“全对”；具体候选/原因未在本轮分析，
  下一轮先从冻结响应/测量逐项审计，再决定可逆的局部恢复，不调全局阈值凑分。

## 5. 用量与测试

- r1新盲测真实调用 **120次**，全部 `thinking=disabled`、fresh deepseek-flash局部切片；API
  `input_tokens=86566`、`cache_creation_input_tokens=0`、`cache_read_input_tokens=0`、
  `output_tokens=20810`；接口 `latency_s` 合计约116.26秒（未估算价格）。
- r2调号重放0新调、仲裁/评分0新调；r1/r2原始文件保持不变。
- 观察回归新增2条（576印刷头/24物理小节对照、调号重放+假界栏重映射与分数），总 **53/53 通过**
  （`unittest -v`，1.318s）。

文件：`arbiter-p08.json`、`arbiter-p09.json`、`key-map-p08p09.json`、
`reconcile_print_truth.py`、`print-literal-p08p09.json`、`prediction-physical-measures.json`、
`scorecard.json`、`root-review/`；r1原始调用/切片在
[r1 summary](../observation-first-adjacent-p08p09-r1/summary.json)同目录的
`prediction.json`/`responses/`/`crops/`；重放见
[r2目录](../observation-first-adjacent-p08p09-r2-key-aware-replay/)。

复算：

```bash
PYTHONPATH=tools/llm-omr/observation /tmp/r210-candidates/venv-oemer/bin/python \
  tools/llm-omr/observation/run_adjacent_next_key_replay.py \
  --base docs/quality/evidence/R213/observation-first-adjacent-p08p09-r1/prediction.json \
  --out docs/quality/evidence/R213/observation-first-adjacent-p08p09-r2-key-aware-replay \
  --key-map docs/quality/evidence/R213/truth-dispute-p08p09/system-key-map.json \
  --measure-key-map docs/quality/evidence/R213/truth-dispute-p08p09/measure-key-map.json
python3 docs/quality/evidence/R213/truth-dispute-p08p09/reconcile_print_truth.py
PYTHONPATH=tools/llm-omr/observation /tmp/r210-candidates/venv-oemer/bin/python \
  tools/llm-omr/observation/score_adjacent_next.py \
  --prediction docs/quality/evidence/R213/truth-dispute-p08p09/prediction-physical-measures.json \
  --truth-overlay docs/quality/evidence/R213/truth-dispute-p08p09/print-literal-p08p09.json \
  --out docs/quality/evidence/R213/truth-dispute-p08p09/scorecard.json
```

（`system-key-map.json`/`measure-key-map.json`与合并记录 `key-map-p08p09.json`内容一致；
实际执行命令已固定在该文件与r2 `summary.json`的 `key_signature_map`/`measure_key_overrides`。）

## 6. 收尾

计划出处：§22下一轮。完成项：p08/p09 600dpi输入/预处理、120次新盲测、两份独立印刷24×12小节
仲裁（各288）、D-038复发的像素根因与物理重映射、零调用调号重放及未修复盲测基线525/576
（p08 253/288、p09 272/288）、53/53测试。新登记：无新编号；D-038在原条目追加p08/p09复发。
下一轮：逐条审计 p08 的7个/p09的10个非全对物理小节，先查漏音是模型漏报/测量未配还是显式
临时变音漏读，再做受控局部恢复；仍只评印刷有音高符头音高/拼写，不调全局阈值、不改主真值/
生产链，不先做推理档位A/B；D-036/D-037仍待裁定。
