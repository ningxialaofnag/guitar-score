# R213 p08/p09 r3：盲测残余审计后的第一轮定向恢复

日期：2026-12-22。计划出处：[计划 §23 下一轮](../../../R213-observation-first-plan.md#23-相邻-p08p09独立印刷仲裁调号重放d-038复发与未修复盲测基线2026-12-22)。
本阶段只处理 r2 冻结盲测的 17 个非全对物理小节中能回指到像素候选/字形/已有测量的证据缺口。
这是**知道同批独立印刷真值后的定向复核**，不是新盲测；r1 原始响应、r2 调号重放、主 truth/page-map 和生产识别链均未改。

## 1. 从 525/576 到 568/576

| 阶段 | 自动=预测 | 正确 | 覆盖率 | 自动精度 | 错/多 | 未覆盖 |
|---|---:|---:|---:|---:|---:|---:|
| r2 冻结盲测 | 549 | 525/576 | 91.15% | 95.63% | 24 | 51 |
| r3 审计后定向恢复 | **573** | **568/576** | **98.61%** | **99.13%** | 5 | 8 |

r3 结果见 [scorecard.json](scorecard.json)，p08=283/288、p09=285/288。
**仍有 8 个非全对/带多余项的小节，未在此阶段宣称 90 或 100 通过。**

## 2. 37 个证据目标与三票门

37 目标 = 31 个符号位置分类 + 6 个只读临时记号字形。每目标 fresh、thinking disabled、3 票；
只有三次均合法 JSON、`uncertain=false` 且标签完全一致才可应用。prompt 与裁图不含音高、真值、期望答案、
候选 ID 或任何页码答案；裁图/响应哈希均落在 [targets.json](targets.json) 与 `responses/`。

- **19 个未认领像素候选准入**：冻结 `measure_shape_first_v2` 已量到这些实心核；原始模型报告没有覆盖它们，
  或匹配时留成未认领。独立紧邻图三票 `printed_filled_notehead` 后，仅将已量到的中心交给既有谱位/调号/
  小节作用域规则换算。没有从真值复制音名或坐标。
- **5 个已有候选解除模型/边界疑问**：p08 old111 F4、old123 F22/F3、p09 old126 F14（旧裁剪左边界残缺）、
  old130 F16，三票一致为印刷实心，才清 uncertain。p09 m124 F14 的上下文改用真实物理小节
  p09 x2213..4092 的全段，不再受旧伪界栏切断；候选中心与确定性换算仍来自冻结测量。
- **5 个只读字形更正**：p08 m113 第一高 E（F22）与第一低 E（F0）各三票 natural，按既有同小节同八度
  作用域修正 E6/E5；p08 m115 印刷空心低 F（H3）三票 sharp，F4→F#4；p08 m121 首 D5 F21 与 p09 m130
  首 D5 F21 各三票 none，去掉冻结 raw 误报的 sharp，D#5→D5。所有音高由既有规则重算，不要求模型报音名。
- r3 中只取得一票的 `printed_filled` 猜测（如 p09 m127 F15）没有进入结果；门禁表现见 summary votes。

r3 用量：真实调用 **111** 次，输入 `53505` tokens、cache read `101358`、输出 `5970`，latency_s 合计
`87.435`。`prediction.json` SHA-256 `911ce56d54b1093ffcdac561d14d24806799bfaeb8806a0aef84a8d6d759d1ee`。

## 3. 未被 r3 准入的 8 项（保留 r3 冻结结果）

| 目标 | 三票 | r3 动作 |
|---|---|---|
| p08 m111 F10 | handwritten_fingering ×3 | 不加入（实际中心落在实心符头，手写3在旁，见 r4） |
| p08 m117 F0 | handwritten_fingering ×3 | 不加入（同上，见 r4） |
| p08 m122 H1 | printed_filled_notehead ×3 | 不筛除；之后发现是实心 raw 报错配到白色空隙 |
| p09 m125 F19 | handwritten_fingering ×3 | 不加入（同上，见 r4） |
| p09 m127 F15 | handwritten / printed_filled / printed_filled | 无一致票，不加入 |
| p09 m132 F10 | handwritten / printed_filled / handwritten | 无一致票，不加入 |
| p09 m133 H3 | printed_filled_notehead ×3 | 不筛除；之后发现是白色空隙被实心 raw 占用 |
| p08 m114 B5 glyph | natural / none / natural | 未一致，不改 accidental |

这些未准入项未被静默改成期望值，也没有因为它们不计分而从响应证据中删除。r4 只对上述 8 项做更紧的
局部放大复核；r3 全部响应/预测保留。

## 4. 复算

```bash
PYTHONPATH=tools/llm-omr/observation /tmp/r210-candidates/venv-oemer/bin/python \
  tools/llm-omr/observation/run_adjacent_next_p08p09_recovery.py \
  --provider /tmp/gs-llm-r213/provider.json
PYTHONPATH=tools/llm-omr/observation /tmp/r210-candidates/venv-oemer/bin/python \
  tools/llm-omr/observation/score_adjacent_next.py \
  --prediction docs/quality/evidence/R213/observation-first-adjacent-p08p09-r3-residual-recovery/prediction-physical-measures.json \
  --truth-overlay docs/quality/evidence/R213/truth-dispute-p08p09/print-literal-p08p09.json \
  --out docs/quality/evidence/R213/observation-first-adjacent-p08p09-r3-residual-recovery/scorecard.json
```

脚本已有响应时只本地复算，不重复请求；provider 配置不在仓库，密钥不出现在证据或 report 中。
残余根因分类见 [residual-audit.json](../truth-dispute-p08p09/residual-audit.json)。下一阶段是
[r4 紧裁复核](../observation-first-adjacent-p08p09-r4-localization-refinement/README.md)。
