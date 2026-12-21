# R213 p01 · 第12轮：三次独立变音读取的保守一致票（单页原型终点）

日期：2026-12-22。`run_p01_round12_specialist_consensus.py` 读取第6、10、11轮的三份
冻结局部响应，**零新增调用**；从第9轮继承所有形状测量修复，仅按三票一致修改变音字段。

## 准入规则

每个目标候选只统计非 uncertain 的局部票；至少有 **2/3** 同意一个与当前不同的标签，
且修正仅限两类：撤销现有误报为 `none`，或补缺失的显式 `sharp`。给原本无记号的音
新增 natural/flat 一律不接收：三重复读中这些标签反复被手写指法笔画误导，不能作为
印刷字形的事实。每一张票、被拒的多数和原因全在 `summary.json` 的 `all_disagreements`。

| 候选 | 基线误读 | R6 / R10 / R11 票 | 准入 | 音高 |
|---|---|---|---|---:|
| m02 H0 | natural（指法1） | flat / none / none | none | C5不变 |
| m02 H1 | flat（指法2） | none / none / none | none | **Ab3→A3** |
| m02 H2 | natural（指法0） | none / none / none | none | D4不变 |
| m06 H4 | none（漏升号） | sharp / none / sharp | sharp | **A5→A#5** |

反例：m04 H2 虽有两票 flat，但 flat 属于拒绝的新增类，且像素中是手写指法而非印刷变音，
保持 none，不把 C4 改成 Cb4。m12/m14 的孤立 sharp 票也只有1票，不入自动结果。

## 最终实测（p01 单页原型）

| 口径 | 自动确认=预测 | 正确 | 覆盖率 | 自动精度 | 自动错/多 | 未覆盖 |
|---|---:|---:|---:|---:|---:|---:|
| 唯一印刷符头 219（诊断口径） | 219 | **219** | **100.00%** | **100.00%** | 0 | 0 |
| 原冻结 XML 事件 243（正式冻结口径） | 219 | **219** | **90.12%** | **100.00%** | 0 | 24 |

结论边界：**在 R213 p01、`deepseek-flash` 关推理、固定原图和冻结真值上，印刷有音高
符头的记谱音高多重集已 219/219；原243事件口径为219/243=90.12%。**原口径余24不是
未识别的印刷符头，而是 m21–m25 跨声部同音同 onset 的重复事件只印一个符头；是否把
正式分母改为219仍由用户决定，本轮未擅改冻结真值或产品门槛。评分仍是音高多重集，
没有逐实体真值坐标/演奏时序或时值声部验收；这是单页可行性样机，不是 App 全谱100%。

## 有效方法用量

有效路线不是每轮总和，而是最终依赖的调用：初始69（R2密集18 + R3切片51）、R4受控
补看45、三次独立变音复读90（R6/R10/R11），合计 **204 次**。用量合计输入
**101,617**、输出 **15,080** token，共116,697；按配置单价输入$0.15/M、输出$0.60/M，
约 **$0.02429/页**。各次 latency_s 合计约 **159.8 秒**（模型接口等待，不是端到端）。
若只算前114次则为95.9秒；新增90次复读是最终100%与防止变音乱改的代价。R1/R2的
旧整页初读及被弃方案没有计入这204次。响应缓存不含鉴权头。

## 复算

```bash
PY=/tmp/r210-candidates/venv-oemer/bin/python
$PY tools/llm-omr/observation/run_p01_round7_recover_low_hollow.py
$PY tools/llm-omr/observation/run_p01_round8_unclaimed_wide_hollow.py
$PY tools/llm-omr/observation/run_p01_round9_resolve_strong_filled_uncertainty.py
$PY tools/llm-omr/observation/run_p01_round12_specialist_consensus.py
$PY -m unittest -v tools/llm-omr/observation/test_observation.py  # 29/29
```

收尾：计划出处为 [R213 观察优先计划](../../../R213-observation-first-plan.md) §12 下一步；
完成项为三次独立复读的保守一致票、m02 A3 与 m06 A#5 修复、双口径完整报告与回归测试；
新登记无产品缺陷编号；下一步扩到相邻页验证跨页泛化，不改生产 Kotlin 链、真值和门槛。
