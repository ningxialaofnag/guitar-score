# R213 p06/p07 r11：按印刷字面残余做定向局部恢复

日期：2026-12-22。计划出处：[计划 §21 收尾](../../../R213-observation-first-plan.md#21-相邻-p06p07独立印刷字面仲裁d-038-物理小节纠正与真实残余2026-12-22)
的下一轮。r10 的冻结盲预测按独立印刷真值重映射后为 **537/547＝98.17%**；本轮只处理其5个
非全对物理小节的7个证据缺口，**不是新页盲测**。同一组页已经做过真值审计，因此本轮100%是
审计后的局部修复结果，不能冒充留出集泛化、盲测100%或产品验收。

## 1. 本轮做了什么

- **不增目标、不调全局阈值**：只取 r10 已留红/已测量但未准入的四枚起始低音候选，以及三处
  低音声部已测到错误拼写的第一次临时变音位置。目标来自真实残余账与冻结测量坐标；prompt和
  图中都不写目标音名、期望标签、真值或候选ID。
- **七个目标、六小节、每次3票**：`targets.json`在任何本轮响应前生成，保存每个prompt哈希、
  裁图哈希、锚点、归一化目标位置和预声明准入规则。全部 fresh、`thinking=disabled`、
  `deepseek-flash`；每次给两张无标注原图：完整小节 + 保留上下文/五线谱的放大低音区局部。
- **两类独立问题分开问**：
  - `target_class`（4个）：只问归一化坐标约定位的那个轮廓是印刷空心、印刷实心、手写指法
    或其它非音高符号；三个都解析、confident且类别一致才准入。程序只采用冻结像素候选的
    测量中心，音高仍由既有谱位/调号/小节作用域规则算出，不抄模型音高。
  - `glyph_only`（3个）：只问指定实心低音头左侧紧贴的局部印刷字形是 sharp/flat/natural/none；
    不报告音高。三个都解析、confident且同一字形才接收；再让既有确定规则重算整小节，第一次
    的 explicit ♮/♯ 按同小节同八度作用域自然传到第二次。
- **没有改主真值/生产链**：印刷对照层、r1–r10响应/预测都不改；新预测由 r10 的物理重映射
  +本轮7个准入组成，独立写在 `prediction.json`。原始21份响应逐份存于 `responses/`。

## 2. 逐目标三票与结果

| 页/物理小节 | 目标（冻结锚点） | 票1 / 票2 / 票3 | 准入后结果与规则 |
|---|---|---|---|
| p06 m95 | H3，原 r7 被拒空心，cx400.155,cy485.796 | hollow / hollow / hollow | **G3**；恢复已测H3，不再被宽椭圆阈值误杀；低音G3空心进入，自动22→23 |
| p06 m95 | F19，原raw uncertain实心，cx892,cy313 | filled / filled / filled | **Bb4**；模型标疑由独立形状读解除，保留测量值；自动23→24 |
| p07 m100 | H0，原未获配的成对白瓣空心，cx70.717,cy446.770 | hollow / hollow / hollow | **Eb4**；用冻结像素中心；模型旧粗y偏133px未获配，现由形状读确认H0是印刷空心；自动23→24 |
| p07 m106 | H0，原未获配的成对白瓣空心，cx79.022,cy558.762 | hollow / hollow / hollow | **D3**；用冻结像素中心；旧粗y偏196px未获配，现确认H0；自动23→24 |
| p07 m101 | F3，第一枚低E5位置，cx1048.246,cy351.598 | natural / natural / natural | F3 accidental none→**natural**；规则算E♮5，同小节第二枚F0也由局部作用域得**E5**；错Eb5×2消除 |
| p07 m104 | F1，第一枚低E5位置，cx735.959,cy239.281 | natural / natural / natural | F1 none→**natural**；规则算E♮5，同小节第二枚F0也改**E5**；错Eb5×2消除 |
| p07 m105 | F9，第一枚低F5位置，cx1015,cy219 | sharp / sharp / sharp | F9 none→**sharp**；规则算F♯5，同小节第二枚F7也改**F#5**；错F5×2消除 |

21次真实调用全部得到合法、自信、每目标3票一致的读取；没有空白、分歧或拒绝。票面中模型对
G3/P07m106均描述为带白心/附点/加线的独立印刷空心头；对两处E5描述为两竖笔+中间斜笔形成斜
白窗的还原号；对F5描述为两竖线+两斜杠上下白孔的升号。原始响应（含usage/latency_s）逐份保留。

准入明细见 `summary.json.votes`/`changes`；`targets.json`保留7个目标的完整prompt和未标注
裁图路径。`crops/`只含由原图直接切出的图，无红圈、文字或答案。

## 3. 分数提升（只对冻结印刷对照评分）

| 阶段 | 自动=预测 | 正确 | 覆盖率 | 自动精度 | 错/多 | 未覆盖 |
|---|---:|---:|---:|---:|---:|---:|
| r10 冻结盲预测，物理重映射后（r10旧文件不改） | 543 | **537/547** | **98.17%** | **98.90%** | 6 | 10 |
| r11 审计后定向恢复 | **547** | **547/547** | **100.00%** | **100.00%** | **0** | **0** |

分页：p06 **259/259**、p07 **288/288**，24/24小节的印刷有音高符头音高/拼写多重集一致。
提升来自4次“自动数补齐”（G3、Bb4、Eb4、D3：543→547）和6个错拼写纠正（E♮5×2两次、
F♯5×2一次：错6→0），正好消除 r10 全部10项问题（10漏+6错中的6错）。

- 100%仅指这两页的**印刷唯一有音高符头音高/拼写多重集**，且是同一批真值审计后针对性重读；
  不包括时值、声部、读序、事件角色、整本、p08+、跨字体/清晰度或生产验收。
- 未改正式门槛/主真值，不把本实验100%写成产品100%；D-036/D-037仍待用户裁定；D-038仍
  是已登记未修的实验界栏缺陷，原 r10 文件保持冻结，本轮从其物理重映射层继续。

## 4. 用量与测试

- 21次真实调用（7目标×3），API返回 `input_tokens=11866`、
  `cache_creation_input_tokens=0`、`cache_read_input_tokens=17024`、`output_tokens=1072`；
  `latency_s`合计 **23.862秒**。重放准入（从缓存响应）和新评分0新调，不重复入账。
- 观察回归新增3条：印刷对照/根订正、r10假界栏物理重映射、r11三票一致且只改7个目标；
  共 **51/51 通过**（`unittest -v`，1.335s）。

## 5. 文件与复算

- [targets.json](targets.json)：预声明7目标/prompt/裁图哈希/准入规则；
- [summary.json](summary.json)：21票原始解析、准入、7项改动与API用量；
- [prediction.json](prediction.json)：物理小节编号的r11最终预测（547自动）；
- [scorecard.json](scorecard.json)：对[印刷对照层](../truth-dispute-p06p07/print-literal-p06p07.json)的评分；
- `responses/`：21份原始响应；`crops/`：未标注完整小节与放大局部；
- 代码：[run_adjacent_next_residual_recovery.py](../../../../tools/llm-omr/observation/run_adjacent_next_residual_recovery.py)、
  [test_observation.py](../../../../tools/llm-omr/observation/test_observation.py)。

从已保存响应复算（不触网、不重调）：

```bash
PYTHONPATH=tools/llm-omr/observation /tmp/r210-candidates/venv-oemer/bin/python \
  tools/llm-omr/observation/run_adjacent_next_residual_recovery.py
PYTHONPATH=tools/llm-omr/observation /tmp/r210-candidates/venv-oemer/bin/python \
  tools/llm-omr/observation/score_adjacent_next.py \
  --prediction docs/quality/evidence/R213/observation-first-adjacent-p06p07-r11-residual-recovery/prediction.json \
  --truth-overlay docs/quality/evidence/R213/truth-dispute-p06p07/print-literal-p06p07.json \
  --out docs/quality/evidence/R213/observation-first-adjacent-p06p07-r11-residual-recovery/scorecard.json
PYTHONPATH=tools/llm-omr/observation /tmp/r210-candidates/venv-oemer/bin/python \
  -m unittest tools.llm-omr.observation.test_observation -v
```

## 6. 收尾

计划出处：§21下一轮。完成项：7目标×3定向观察、4空缺补齐与3处作用域纠正、547/547对照评分、
51/51回归。新登记：无（D-036/D-037待裁定；D-038仍已登记未修）。下一轮：p06/p07审计修复
闭环；下一组相邻整页按尚未为这些页设过的新盲测继续；先用印刷系统起始号/真贯穿小节线核对
自动分页（防D-038重演），仍只做印刷有音高符头音高/拼写，不扩推理档位或生产链。
