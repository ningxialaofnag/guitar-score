# R213 p04/p05 r12：残余 T0/H1 的定向字形裁决（r11 后最终观察）

日期：2026-12-22。计划出处：[R213 观察优先计划 §18](../../../R213-observation-first-plan.md#18-相邻-p04p05-r8r10整和弦上下文字形清点与像素锚定) 的下一轮；针对 r11 的负/部分结果做**新的预声明**局部裁决，不扩页、不使用真值挑目标、不改生产 Kotlin 链或规范真值。

## 1. 为什么再做一轮、如何防事后挑票

r11 预声明的严格规则没有触发：m76 三次都报 T0 附近小号实心头，但字形是
`natural` 而非规则要求的 `sharp`；m81 的目标 H1 三次都被认成手写指法，
而同图正对照 H0 第三次被认错，故整轮两项目标都未改。r11 的原始票不覆盖、
不改分；下一步按观察计划继续，只把问题拆窄并**先写下新准入规则**：

- **m76**：只问紧贴已确认小号实心符头左侧的独立印刷字形，不报音高，
  只允许 sharp/flat/natural/none；三次 fresh 关闭推理、全部 `uncertain=false`
  且三票同一才准入，然后程序用已测 `staff_position=3`（C5 谱位）加该字形
  经 `convert_all` 算音高。
- **m81**：只问 H1 指定轮廓是印刷符头、手写指法还是其它；三次 fresh
  关闭推理都 confident 且都归入非符头类（`handwritten_fingering` 或
  `other_nonpitched_symbol`）才删去 D4；不再把邻近 H0 作为必须同时答对的
  第二条件（该条件已在 r11 负记录中证明会让整次准入因模型偶发混淆而失败）。

本裁决使用 r11 同一组未标注裁图（完整小节 + 原 3× 放大），另写新提示；
6 次调用前已写定脚本与规则，真值未载入。r11 的 predeclared strict rule 和
它的失败仍保留为不可忽略的负结果，不宣称 r11 已通过，也不把 r11 中
“只取 H1 三次正确、忽略 H0 一次错”的票事后当准入。

## 2. 实际结果（两条预声明准入都满足）

- **p05 m76 字形**：三次全部 `{"glyph":"natural","uncertain":false}`。
  回答均描述“两条竖笔 + 中间斜向白色窗口”；一次还明确排除上方斜线（符尾）、
  下方手写2和更左调号升号。程序接上 r6 已测的 T0 小号实心符头
  （cx361.0, cy277.5, staff_position3），`accidental="natural"`；
  `convert_all` 按调号 F#1/临时 natural 算出 **C5**。m76 自动数 7→8：
  `C5, E5, F#5, C#6, C#6, F#5, C#6, F#5`。
  注意：这是**与冻结对照 `C#5` 不同的图像观察**，不是把期望值改成 C5；
  据此登记 **D-037**，未知该争议是否成立前不把它计作正确。
- **p05 m81 H1**：三次全部 `{"target_class":"handwritten_fingering",
  "uncertain":false}`（digit 自报 0，两个回答都指向“斜向白色椭圆环”、
  “非空心符头”）；H1 被标 `uncertain=true`、
  `reason=r11_contextual_handwritten_fingering_not_notehead`，
  不再进入自动预测。m81 自动数 11→10，预测与冻结印刷对照的 10 枚
  `D3,F#5,C6,D6,F#5,C6,D6,F#5,C6,D6` 全部一致。

## 3. 冻结对照计分（不修改任何真值）

仍对冻结 `../truth-dispute-p04p05/print-literal-p04p05.json`（p04 304 + p05 191 = 495）计分：

| 口径 | 自动=预测 | 正确 | 覆盖率 | 自动精度 | 错/多 | 未覆盖 |
|---|---:|---:|---:|---:|---:|---:|
| r10 · 冻结印刷唯一符头495 | 495 | 493/495 | 99.60% | 99.60% | 1 | 1 |
| **r12 · 冻结印刷唯一符头495** | **495** | **493/495** | **99.60%** | **99.60%** | **2** | **2** |
| r12 · 原 XML 事件500 | 495 | 493/500 | 98.60% | 99.60% | 2 | 7 |

- p04：预测304，正确 **303/304=99.67%**；p05：预测191，正确 **190/191=99.48%**。
  r12 后只剩两处 multiset 差异，且**两处都是已登记的冻结真值争议**：
  p04 m60 的 D-036（预测 A5♮，对照 Ab5）和 p05 m76 的 D-037（预测 C5♮，对照 C#5）。
  其余33小节逐音 multiset 全部一致；p05 m81 的 extra D4 已消失。
- **不是正式 495/495**：若用户或第三人复核确认 D-036 与 D-037 两处印刷对照
  均以图像为准（A5♮、C5♮），才可把印刷图像口径记为 495/495；本报告不把
  假设计入正式分，不宣称产品验收、全谱或其它页面泛化。

## 4. 用量、复算与测试

- r12 共 6 次真实调用（0 缓存命中），普通输入 1,674、缓存读 5,760、输出 392
  token；按本机配置约 **$0.000504**；接口 `latency_s` 合计 **6.301 秒**。
  逐条 `response.usage`、prompt/image SHA 与文本在 `responses/`、`targets.json`。
- 复算：`PYTHONPATH=tools/llm-omr/observation /tmp/r210-candidates/venv-oemer/bin/python
  tools/llm-omr/observation/run_adjacent_next_residual_adjudication.py`
  读取 r11 裁图与既有 r12 响应（不传 `--provider`）应 6 缓存命中、本次执行 0 新调，输出同样 prediction 与 summary 判定（summary 的 `network_calls_this_execution` 会随复算记 0，证据调用量看 `response_files_retained=6`）；
  `score_adjacent_next.py --prediction .../prediction.json --truth-overlay
  docs/quality/evidence/R213/truth-dispute-p04p05/print-literal-p04p05.json
  --out .../scorecard.json` 得本表。真值只在预测写入之后读取。
- 测试新增两条（r11 负/部分记录不被误用；r12 两次准入、C5/H1、冻结分数与争议保持），
  全组 **47/47** 通过。
- 边界：只评 p04/p05 两页**印刷有音高符头、记谱音高与升降拼写多重集**；
  不含时值、读序、声部、连音、产品识别链或正式门槛。D-035/D-036/D-037 保持，
  未改 canonical truth、未改 `print-literal`、未改任何生产代码。

收尾：计划出处 §18 下一轮；完成项为 r11 完整负/部分结果、r12 新预声明两项目标
6 次调用与准入、m76 得 T0=C5♮（D-037）、m81 删 H1、最终预测495/495自动项
其中493对冻结对照、47/47测试；新登记 **D-037**；下一轮先等用户对 D-036/D-037
的裁定，同时按计划只扩到下一组相邻整页做泛化验证（不改正式真值/生产链），
不把这两页的争议口径当作全谱成绩。
