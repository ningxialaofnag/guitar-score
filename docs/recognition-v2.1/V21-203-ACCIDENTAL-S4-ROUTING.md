# V21-203 · accidental observation 的 R-04 进入既有 S4 路由（v48，只读审计）

日期：2026-12-22。计划出处：`ROUTE-v2.3` §54 / `IMPLEMENTATION-PLAN` V21-203 v47 的下一项。本轮只读核对 v47 新增的单引用 accidental `R-04` 进入 `RedPointCollector` → `EvidenceCropPlanner` → `S4VerificationEngine` 的实际路径；不改 KMP、冻结契约、规则、引擎、阈值、producer、模型或产品开关，不接真实校核模型。

## 1. 输入与方法

- 输入仍是 v45 已见样本 p001 的 **4 个真实 `LineResult 1.1`**：266 个音高事件、16 个 uncertainties、5 条 accidental observations（全 `sharp`、全单 note 引用）。原文件 SHA-256 与 v45 摘要逐个一致；审计前后原文件哈希不变。
- 原始输出直接读入当前 KMP：仍是 **14 条旧 R-04（3+7+4+0，合成单小节桶作用域假象）**，新子例 **0**。这与 v47 相同，不是新成绩。
- 只在临时目录生成两类反事实副本，共 **10 例**：
  1. `alter-01..05`：把该 observation 指向的 note `alter 1→0`（v47 的扰动）；
  2. `glyph-01..05`：把 observation `glyph sharp→natural`，note 不变（更孤立：不改旧 R-04 的输入）。
  每个临时副本当前 parser/validator 都恰好多出 **1 条**带 `rule=accidental_observation_consistency` 的 R-04；其余旧 R-04 在 `glyph` 族逐例不变，在 `alter` 族因目标本身参与旧作用域而部分变化（4/4/3/7/3 条），这也是合成桶的占位现象。临时副本不是识别结果，不入库为 `LineResult`，不写回原文件。
- 通过证据专用 Java harness 实际调用当前 `LineResultParser`、`RecognitionRuleValidator`、`RedPointCollector.collect`、`EvidenceCropPlanner.crop`、`S4VerificationEngine.verify`。上下文沿用 v17 最有利自洽占位 `self0final`，S4 配置沿用 v18 的 `high/maxCalls=8/2 review+1 final/0.6/0.5/±1 小节/2 行距`；**不是产品默认/验收配置**。
- 注入的 reviewer 都是进程内确定性桩、0 token、无网络：`always_uncertain`；以及两种只用于走代码分支的假设提案 `fix_target_to_glyph`（对含新规则 R-04 的组提出 `ReplaceEvent(alter→glyph 对应 alter)`）和 `false_positive_new_rule`（对该组提出 `RULE_FALSE_POSITIVE`）。后两者**不读原图、不是模型决定，也不是「正确修法」**。
- 证据：[v48 README](evidence/route-detector-2026-12-22-v48-accidental-s4-routing-audit/README.md)、[审计 JSON](evidence/route-detector-2026-12-22-v48-accidental-s4-routing-audit/s4-accidental-routing-audit.json)（SHA-256 `201c678c00ef4c613a913b8d93eb0df7f5467800790d87f23d19cf1c2527050c`）、`S4ObservationAuditHarness.java`、`audit_s4_accidental_routing_v48.py`。7 组 harness 调用各连续两次 stdout 逐字节相同，整份审计异路径重跑一致。

## 2. 基线：真实 v45 输出的既有 S4 路径

| 系统 | 事件 | uncertainties | observations | 旧 R-04 | 红点 | calls | pending | R-04 组 triggers |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| p001-s01 | 63 | 6 | 2 | 3 | 7 | 8 | 7 | 3 |
| p001-s02 | 71 | 6 | 2 | 7 | 8 | 8 | 8 | 7 |
| p001-s03 | 72 | 4 | 1 | 4 | 6 | 8 | 6 | 4 |
| p001-s04 | 60 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |

与 v18 同一现象：s01–s03 的所有红点各共用**一张整行级裁图**（同一系统 `png_sha256`/像素 SHA/像素框），红点框是 `measure=0` 的事件并集；像素框分别为 `4527×233`、`4423×219`、`4547×233`，宽为 manifest 系统框的 92.67%/90.54%/93.08%。s04 的 `calls=0/pending=0/fullyResolved=true` 仍是空真，不代表正确。

## 3. 新 R-04 的定位和裁图：进入旧 R-04 组，没有独立位置

10/10 反事实例：

- 新违反的 `Violation.measure=0`，`Violation.bboxInPage=null`；`details` 含 `observation=<id>`、`target_event=<id>`、`observation_bbox`、`target_bbox`，但 collector **没有读取 evidence details/目标 bbox**。
- collector 给所有 S3 violation 的 `RedPoint.eventId=null`、`RedPointTrigger.eventId=null`；新 R-04 的唯一 observation id / target event id 只保留在**字符串 message**里（`红点.trigger.message` 含 observation id）。这不是结构化 observation 引用。
- 它按 `measure=0` 使用 `measureBoxes(0)`（整系统全部事件框的并集）作为 bbox；结果与基线旧 R-04 组**同 id、同 bbox、同 crop**。它被合并进**既有旧 R-04 红点组**，没有新增红点：s01 7、s02 8、s03 6 与各自基线相同。
- 因此它继承 D-052 的整行重复证据：系统内所有红点仍共用一张裁图；本例 3 个系统分别为 7/8/6 次裁图评估→1 张 PNG。新规则没有改善、也不能绕过 D-051（S3 占位边界）或 D-052（S4 定位/裁图）的缺口。

| case | 系统 | 旧 R-04 | 新规则 R-04 | 红点 | 新规则所在组 | 组内旧+新 triggers | crop | always_uncertain 下组结果 |
|---|---|---:|---:|---:|---|---:|---|---|
| alter-01 | p001-s01 | 4 | 1 | 7 | 原 R-04 组 | 4+1 | 4527×233 | pending  violation，3 次调用后不确定 |
| alter-02 | p001-s01 | 4 | 1 | 7 | 原 R-04 组 | 4+1 | 4527×233 | 同上 |
| alter-03 | p001-s02 | 3 | 1 | 8 | 原 R-04 组 | 3+1 | 4423×219 | 同上 |
| alter-04 | p001-s02 | 7 | 1 | 8 | 原 R-04 组 | 7+1 | 4423×219 | 同上 |
| alter-05 | p001-s03 | 3 | 1 | 6 | 原 R-04 组 | 3+1 | 4547×233 | 同上 |
| glyph-01 | p001-s01 | 3 | 1 | 7 | 原 R-04 组 | 3+1 | 4527×233 | 同上 |
| glyph-02 | p001-s01 | 3 | 1 | 7 | 原 R-04 组 | 3+1 | 4527×233 | 同上 |
| glyph-03 | p001-s02 | 7 | 1 | 8 | 原 R-04 组 | 7+1 | 4423×219 | 同上 |
| glyph-04 | p001-s02 | 7 | 1 | 8 | 原 R-04 组 | 7+1 | 4423×219 | 同上 |
| glyph-05 | p001-s03 | 4 | 1 | 6 | 原 R-04 组 | 4+1 | 4547×233 | 同上 |

所有 10 例的旧 R-04 仍在 `violations_after`，新 R-04 也仍 active；没有规则误删、没有修正、`workingLineChanged=false`。`always_uncertain` 下该组各消耗 2 次 review + 1 次 final（均 `unresolved`），组 pending 原因 `校核/终审仍报不确定，未解决`；全系统 calls 仍为 8，其他红点按原预算进 pending。由于桩恒 `UNCERTAIN`，这只能证明接线/预算/账本，**不是模型校核效果**。

## 4. 两个脚本化提案暴露的现有边界

**不是模型结果**；只用于确认「没有 observation 补丁时，现有白名单会怎样」。

1. `fix_target_to_glyph`：10/10 都走 `CORRECTED` → S3 重验 → `reverted_revalidation_failed`，每次系统调用 8 次，组 3 次尝试（2 review+1 final）均回滚；每次留下 3 条 `revalidationPassed=false` 的 CorrectionRecord，最终 `workingLineChanged=false`、observations 未变、新 R-04 仍 active、组仍 pending。拒绝原因同时出现 `重验出现新 error：R-04 小节=0` 和/或 `原红点仍有触发未解决`：新 R-04 与旧 R-04 共用 `code=R-04、measure=0` 的触发/红点；现有 `triggersResolved` 以规则号+小节判断，无法把新子例与同组旧占位 R-04 分开。**即使脚本化地把目标 alter 改成与 glyph 一致，也不能把整组结案或保留该修改。**
2. `false_positive_new_rule`：10/10 只在 `s4_review` 第一次就 `RULE_FALSE_POSITIVE` → 红点组 `resolvedAfter=true`，新 R-04 从 `active_violations` 消失；同时该组内全部旧+新 R-04 的 violation id 被记入 `ruleFalsePositiveViolationIds`（4/4/4/4/4/4/4/8/8/5 个），**workingLineChanged=false、observations 未变**。即：当前引擎允许用一个「规则误报」结案把 observation↔alter 不一致从 active violations 消掉，但矛盾数据仍在工作稿里，没有任何 observation 修正或事件修正。其余红点仍按预算 pending（8 calls；本样本 `fullyResolved=false`），所以组的「resolved」不是整系统通过。

静态契约事实（`contracts/recognition/README.md` 与当前源码）：

- O-05 保守守卫已存在：`RemoveEvent` 被 observation 引用的事件会被拒绝；note-only observation 引用的 note 不能用 `ReplaceEvent` 改成 rest/非 note；本轮没有改动。
- 但 `S4Patch` 白名单只有 ReplaceEvent/InsertEvent/RemoveEvent/RemoveUnknownSymbol，**没有任何 observation 修改/删除补丁**。所以若错的是 observation glyph、目标引用或侧别，没有白名单路径直接修 observation；允许的路径只剩改被引用 event（如 alter）或 `RULE_FALSE_POSITIVE` 把 R-04 从 active 中消掉。
- 1.1 cache/line fingerprint 已包含 observations（v44 已落）；这是输入绑定的覆盖事实，不等于 S4 可以修改 observation。
- 多引用 O-07 仍未定；本样本 5 条全单引用，不受其影响，也不因此被解决。

## 5. 本轮结论 / 待决 Q-06

- **能进入 S4，但只能作为既有整行 R-04 组的一条 trigger 进入。** 新规则在真实 v45 输出仍是 0 条；10 个临时反事实例中它能被 collector 看到、进入真实裁图/账本/预算/重验路径，但没有独立红点、结构化 target event 或目标级裁图。它继承 D-051/D-052，不使自动校核可交付。
- **无新 D。** D-051/D-052 的既有缺口在本轮再次被实际复现；没有证据证明新规则本身误报/漏报、模型修复率或准确率，未改任何产品代码/契约/阈值/模型/producer。
- **新增必须由用户裁定的策略项 Q-06（S4 如何守 observation 一致性 R-04）**：是否允许现有两条路径结案：
  - 路径 A：`RULE_FALSE_POSITIVE` 可把 observation↔alter 不一致从 active violations 消掉，但保留原 observations 与 event（本审计 10/10 可复现）；
  - 路径 B：改被引用 event（如 alter）来满足 observation，但没有 observation 修正；且当前占用位 R-04 合并导致脚本化正确修改也回滚。
  - 助手建议在用户裁定前**不把该规则接入真实模型 S4**；优先方案是待 observation 专用白名单补丁/真实定位明确后，使检查能被带原图依据地修正并重验，而不是用 `RULE_FALSE_POSITIVE` 消音；若用户要求最小安全，则先限制该子例不允许 `RULE_FALSE_POSITIVE`/不得通过只改 event 来「满足」不一致证据，保留 pending。修复动作/契约之外的改法不由本轮擅定。
- 下一轮在 V21-203 继续只读整理 Q-06 的选项/测试矩阵与 Q-02/S5 边界（不再改 S4/S3/KMP，不接真实模型）；没有新的授权前不实施 observation 补丁、不改 S4 路由、不切产品。

## 6. 复现

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v48-accidental-s4-routing-audit/audit_s4_accidental_routing_v48.py
```

需要本机现有 v45 临时产物 `/tmp/r12-local-p001-all/p001-s0{1..4}.json`、对应 PDF 与已安装的 CLI jar（`./gradlew :tools:recognition-cli:installDist`）；外部路径可用脚本参数覆盖。脚本不改原文件、不联网、不调用模型。
