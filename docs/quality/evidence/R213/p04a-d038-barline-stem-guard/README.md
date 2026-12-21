# P-04 A 第一项：D-038 符干被误判为小节线（已修）

日期：2026-12-22。授权：负责人回复“好，全部按建议。”，P-04 A 批准在限定范围阶段门之后
按 **D-038 → D-039 → D-041** 一次一项修；本文件只记录第一项 D-038。未开始 D-039/D-041，
未改模型提示词、识别结果、真值、门槛或生产 Kotlin 识别链。

## 1. 先失败后修

在改实现前先补测试：

- `test_d038_false_stem_barlines_are_rejected_without_losing_true_bars`：
  p06–p10 每系统期望的真实小节线（p06 s1 的 3765 仍可由底层检测器发现，builder 另按尾部
  courtesy 规则排除）；明确要求 p07 s2、p08 s3、p09 s1 不再返回 2886/3505/2804。
- 既有 `test_p06p07_layout_courtesy_bar_and_system_key_replay` 的旧断言把 D-038 的
  p07=13 段写成“正确”，按已知真实物理小节改为 **12 段**。

实现前运行两条测试均失败：`[2268, 2886] != [2268]` 与 `13 != 12`。改完后两条及全量
观察回归通过（见 §4）。

## 2. 根因与实现

旧 `detect_interior_barlines()` 只要求竖线在五线谱高度内连续、上下越界各不超过 8 px。
符干也可满足这个条件。实际复发三处是**连着实心符头的符干**：

| 页/系统 | 伪界栏 x | 所在真实小节 | 连着的符头竖跨 |
|---|---:|---|---:|
| p07 s2 | 2886 | p07 m102 | 27 px |
| p08 s3 | 3505 | p08 m116 | 27 px |
| p09 s1 | 2804 | p09 m124 | 27 px |

新逻辑只加在 `tools/llm-omr/observation/run_adjacent_probe.py` 的候选线验收：

1. 对已通过原全高条件的候选线，检查其竖向范围 `lo..hi` 内**非谱线行**；
2. 在这些行上，取与候选列 `[start,end]` 相交的最长连续墨迹宽；若比自身宽多超过
   `NOTEHEAD_ATTACHMENT_WIDTH_MARGIN=6 px`，记为“有附着墨迹”；
3. 跳过谱线所在行但不打断竖向连续（符头常跨过一条谱线），把连续附着行合并为区段，
   取最大竖向跨度；
4. 若该跨度 ≥ `NOTEHEAD_MIN_SPAN_STAFF_SPACES=0.55 × 谱线间距`，就判为实心符头连着的
   符干并排除；纯小节线、被细连音线/符梁短促穿过的真小节线保留。

这不是“把已有阈值调松/调紧”：没有改整页高度、`fraction>0.88`、纵向越界 8 px 等原有
门限，也没有在评分后重映射；只是补了“整高竖线若连着音符头则是符干”的结构证据。
可重复检查见 [recheck_d038.py](recheck_d038.py) 与其输出 [recheck.json](recheck.json)。

## 3. 同批冻结原图复算

先在 `pre-fix/` 保存修改前的 p07/p08/p09 自动布局原字节（SHA-256 以
`04078f4b…`/`a0978375…`/`afe1f431…` 开头），然后仅对冻结 `runs/p06`–`p10`
的同一批预处理 PNG 运行 `build_page_layout`（零模型调用，零新图）。结果：

| 页 | 修前段数 | 修后段数 | 修后每系统 |
|---|---:|---:|---|
| p06 | 12 | 12 | 1,3,2,2,2,2 |
| p07 | 13 | **12** | 2,2,2,2,2,2 |
| p08 | 13 | **12** | 2,2,2,2,2,2 |
| p09 | 13 | **12** | 2,2,2,2,2,2 |
| p10 | 12 | 12 | 2,2,2,2,2,2 |

- 三条伪界栏 `2886/3505/2804` 的附着符头竖跨均为 **27 px**，阈值为 **20.83–20.97 px**；
  均被排除，系统内真实界线保留（p07 s2 只留 2268，p08 s3 只留 2163，p09 s1 只留 2213）。
- 回归扫描全 p02–p10：仍保留的候选线里最大附着竖跨是 **p05 s1 x1770 的 12 px**
  （细连音线穿过真小节线），低于最小的 20.83 px；p06–p10 修后保留候选线的附着跨度最大 0。
  无真小节线因新规则丢失。
- 旧的 p02–p05（含双小节线/反复）、p06 尾部 courtesy、p10 终止小节线布局均保持正确。

## 4. 验证与边界

- `python -m unittest tools/llm-omr/observation/test_observation.py`：**63/63 通过**
  （签后基线 62 条 + 本次 D-038 一条；无回归）。
- `verify_observation_stage_closure.py` 仍退出 0：签过阶段门的 51 份锁文件、28 个阶段、
  2685 印刷头与 p02a 494/495 结果不变；manifest 的签后说明只追加/更新修复状态。
- 旧 r1/r10/r11 响应、预测与 `prediction-physical-measures.json` 重映射不改；评分仍保留
  历史重映射口径。本轮没有拿新布局重调模型或改分数、真值、阈值。
- 边界：修的是 `tools/llm-omr/observation` 的观察原型检测函数；不宣称生产 Kotlin 识别链已修。
  下一项按授权顺序是 **D-039**（跨形态关联把实心报告配到空心白隙），需另补失败用例后再修。

## 5. 复算

```bash
PY=/tmp/r210-candidates/venv-oemer/bin/python
$PY tools/llm-omr/observation/run_adjacent_next_probe.py --layout-only --pages p06,p07,p08,p09,p10
$PY docs/quality/evidence/R213/p04a-d038-barline-stem-guard/recheck_d038.py
$PY -m unittest tools/llm-omr/observation/test_observation.py
```
