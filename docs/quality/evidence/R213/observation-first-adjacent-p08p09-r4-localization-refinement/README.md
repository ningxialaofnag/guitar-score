# R213 p08/p09 r4：紧裁局部化复核与最终 576/576

日期：2026-12-22。计划出处：[计划 §23 下一轮](../../../R213-observation-first-plan.md#23-相邻-p08p09独立印刷仲裁调号重放d-038复发与未修复盲测基线2026-12-22)。
r3 的标准放大图已含真实候选，但多处同时把邻近手写指法放得很大；模型把指法笔画当成目标中心，造成
三票一致读错、三票分裂或把白色间隙读成邻近实心符头。r4 不修改 r3、不放松三票门，改用更紧的局部放大
重看这 8 项，并显式把“由谱线/符干围出的空白间隙非符号”列为分类选项。**r4 仍是同批真值审计后的定向恢复，
不是新页盲测。**

## 1. 紧裁后的 8 项（各 3 次 fresh 关推理）

- **5 个实心候选在三票中一致准入**：p08 m111 F10（A6）、p08 m117 F0（D6）、p09 m125 F19（E5）、
  p09 m127 F15（B5）、p09 m132 F10（G5）。60–120 px 紧裁只保留目标头及其符干/加线，排除邻近手写数字；
  三次均 `printed_filled_notehead`。位置/音高仍由冻结像素测量、调号和谱位规则得到。
- **2 个白色间隙一致筛除非符头**：p08 m122 H1、p09 m133 H3 的三票均为 `blank_gap_not_symbol`；它们是
  符干/符梁之间白隙，冻结 r2 的实心模型报告错误地占用了这两个 hollow 候选并产出 E5、C5。
  r4 仅将两条标记为不确定并保留原始字段供审计；对应真实实心头 F2、F20 已由 r3 各自独立三票准入。
- **1 个印刷还原号一致更正**：p08 m114 B5 第一音 F6 的紧裁（只留目标头与左侧记号）三票均 `natural`；
  按既有同小节同八度作用域，三个 `Bb5` 全部由规则改为 `B♮5`。

r4 用量：真实调用 **24** 次，输入 `10223` tokens、cache read `27136`、输出 `1244`，latency_s 合计
`18.676`。全 8 项 3/3 合法自信一致，没有拒绝票。`prediction.json` SHA-256
`aa3c27ea36c95460f3cfdaef74d4fb0412d65c4a19fa6902515de2fff9af866f`；实体物理重映射
`prediction-physical-measures.json` SHA-256 `9a45d531da9308193d8ecbc8100a5f90188373ed96182d6c011bb3d4bc72db96`。

## 2. 最终复评（冻结独立印刷对照层）

| 阶段 | 自动=预测 | 正确 | 覆盖率 | 自动精度 | 错/多 | 未覆盖 | 全对小节 |
|---|---:|---:|---:|---:|---:|---:|---:|
| r2 新页盲测基线 | 549 | 525/576 | 91.15% | 95.63% | 24 | 51 | 7/24 |
| r3 审计后第一轮定向 | 573 | 568/576 | 98.61% | 99.13% | 5 | 8 | 16/24 |
| r4 审计后紧裁完成 | **576** | **576/576** | **100.00%** | **100.00%** | **0** | **0** | **24/24** |

p08 288/288、p09 288/288。见 [scorecard.json](scorecard.json)、[summary.json](summary.json) 和
[逐项根因审计](../truth-dispute-p08p09/residual-audit.json)。

**边界（不得扩大）**：这是 p08/p09 两页印刷有音高符头的记谱音高/拼写多重集；两页均是审计后定向恢复，
不能写成“新留出页盲测 100%”、整首作品 100%、全谱库泛化、事件角色/时值/声部/读序或生产 App 验收。
初次盲测 91.15% 与恢复后 576/576 两个数字必须并行报告。D-036/D-037 仍待裁定；D-038 保持未修；
新登记的 D-039 为冻结 v2 中实心报告可被配到 hollow 白隙候选的跨形态关联缺陷，r4 的局部筛除不是修该缺陷。

## 3. 复算与回归

```bash
PYTHONPATH=tools/llm-omr/observation /tmp/r210-candidates/venv-oemer/bin/python \
  tools/llm-omr/observation/run_adjacent_next_p08p09_refinement.py \
  --provider /tmp/gs-llm-r213/provider.json
PYTHONPATH=tools/llm-omr/observation /tmp/r210-candidates/venv-oemer/bin/python \
  tools/llm-omr/observation/score_adjacent_next.py \
  --prediction docs/quality/evidence/R213/observation-first-adjacent-p08p09-r4-localization-refinement/prediction-physical-measures.json \
  --truth-overlay docs/quality/evidence/R213/truth-dispute-p08p09/print-literal-p08p09.json \
  --out docs/quality/evidence/R213/observation-first-adjacent-p08p09-r4-localization-refinement/scorecard.json
```

r3/r4 新增两条回归：票门/未准入保留/无静默改分，以及紧裁完成、两白隙筛除、576 对照复评。
观察测试 **55/55 通过**。
