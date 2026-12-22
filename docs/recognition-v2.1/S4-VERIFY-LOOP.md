# V21-402 S4 程序闭环与审计账

> 2026-12-22。范围：`core/recognition/verify/` 的**程序侧**闭环——标红、裁图、校核提案、白名单修改、S3 重验、预算内重试、最高档终审、再验、`pendingList`、调用/修改/拒绝留账。
> 本卡不包含真实模型校核适配器/提示词/联网验收，也没有改变 D-043：S2 真实首行仍不合格。以下成绩全部是确定性测试替身下的程序自检，不是模型准确率。

## 交付

- `core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt`
  - `S4Config`、`S4ReviewStage`、`S4Patch`、`S4ReviewUsage`、`S4ReviewRequest`、`S4ReviewResult`、`S4RedPointReviewer`、`S4AttemptRecord`、`S4AuditLedger`、`S4VerificationOutcome`。
- `core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt`
  - `S4VerificationEngine.verify(...)`：单系统/行的程序闭环；返回工作稿、跨行 carry、活动 Violations、pendingList、审计账。
  - `S4VerificationOutcome.toRecognitionEvidence(...)`：按冻结 `RecognitionEvidence` DTO 组装 calls/corrections/pendingList/totals。
- `core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngineTest.kt`：**14 个测试**。
- `RedPointTrigger` 增补内部字段 `measure`、`ruleCode`（不写入冻结契约），便于重验时按原规则/原小节核对；未改 `contracts/recognition`、旧 OMR/`core/llmomr`、产品 UI。

## 程序闭环顺序

1. 输入一页原页栅格、`PageManifest`、本行 `LineResult`、`ValidationContext`、上一行 `RuleCarry` 和 `isFinalLine`。
2. 首次确定性 S3 `validateLine`，用 V21-401 `RedPointCollector` 归并 S3、uncertain、低置信、未知符号、漏认、盲读差异、终审异常，并生成每项原页局部高清裁图。
3. 对每个红点，先做「当前状态是否已自动消失」检查（如前一修正顺带修好另一 Violation）；已消失的不再调用模型。
4. 校核轮（默认最多 2 次）：调用 `S4RedPointReviewer.review(request)`；请求带红点、当前工作稿、本次原页裁图 PNG、轮次、角色、实际模型档位、剩余预算。
5. 提案经程序校验：
   - 证据必须绑定本次裁图的 `pngSha256`；理由不能为空；其他动作不得夹带修改。
   - `CORRECTED` 只接受 `S4Patch` 白名单（见下）；程序先在草稿上应用，再立即跑 S3。
   - 重验必须同时满足：① 原红点的全部触发已解决；② 没有出现新的 S3 error key（规则编号+小节+消息）。任何一条不满足就回滚工作稿，但保留 `revalidationPassed=false` 的修改账和拒绝原因。
   - `RULE_FALSE_POSITIVE` 只可用于纯 S3 红点（不能拿来消掉 uncertain/漏认/盲读差异），不修改稿；程序按原触发的规则编号/小节/级别/消息匹配当前重验结果（Violation id 每次重验会重编号，不能拿旧 id 误删新违规），匹配到的原 Violation id 留在审计账，活动违规输出中按语义指纹剔除。
   - `UNCERTAIN` 不结案、不修改稿。
   - 模型调用报错/抛异常也占一次预算并写 error，不当作成功。
6. 校核轮后仍未解决且有预算：用**终审模型**再发起最多 1 次（可配置）`FINAL_REVIEW`。请求不带此前对话，只给该红点的当前稿、原图证据和轮次；引擎要求 `finalModel.reasoningEffort == config.highestReasoningEffort`，否则在发起任何调用前拒绝。终审的修正同样走白名单 + S3 再验。
7. 仍未解决（无论重验失败、仍报不确定、提案非法、调用失败或预算用尽）一律生成 `PendingItem`；`fullyResolved` 仅当 `pendingList.isEmpty()`。调用数达到 `maxCalls` 且有 pending 时 `budgetExhausted=true`，不会多调一次，也不会把未解决写成通过。

> 预算：`maxCalls` 是本次 `verify` 调用最多发起的校核/终审模型调用数，默认 8。调用方需要按页汇总预算时，把本页剩余额度传入；缓存命中不调用模型属于 V21-403。

## 白名单 `S4Patch`

| 操作 | 允许范围 | 程序强制检查 |
|---|---|---|
| `ReplaceEvent(measureNumber,eventId,replacement)` | 音乐字段替换同一事件 | 小节/事件必须在红点范围内；`id` 不变；`bbox` 不变；至少一个字段实际变化；不得把高置信事件降成新的低置信红点；改后必须过 S3 |
| `InsertEvent(measureNumber,index,event)` | 补漏认等插入事件 | 事件级红点不能插入；事件 id 非空且全行唯一；index 合法；新事件置信度不得直接低于低档门限；**MISSING_RECALL 红点只允许 InsertEvent**，改已有音不能冒充补漏 |
| `RemoveEvent(measureNumber,eventId)` | 删多认/噪声事件 | 小节/事件必须在红点范围内；若留下悬空 uncertainty，S3 R-09 会成为新 error 并回滚 |
| `RemoveUnknownSymbol(measureNumber,symbolId)` | 删除有依据的假未知符号 | 必须是该红点的 `UNKNOWN_SYMBOL` 目标，或该红点含 S3 `R-12`；只删 unknownSymbols 项，不动音符 |

- 不在白名单的改动（文本、调号/拍号/谱号、属性、原始 bbox、事件 id、跨小节批量修改）一律拒绝并进后续轮/终审/pending；不会靠模型自动改。
- 每条被接受的 `ReplaceEvent` 只记录实际变化的字段：`before`/`after` 是字段名到旧值/新值的映射（bbox 用四数列表，tie/slur/tuplet 用普通 map，便于后续 JSON 化）。
- 修改账 `CorrectionRecord` 含：`correctionId`、`round`、`trigger`（S3/uncertain/低置信/unknown_symbol/盲读漏认→second_opinion/终审→final_audit）、目标事件与小节、原页 bbox、`before`、`after`、`reason`、`evidenceCropSha256`（裁图 PNG 字节哈希）、`modelId`、真实 `reasoningEffort`、`appliedAt`、`revalidationPassed`。
- 被回滚的修改同样留一条 `revalidationPassed=false` 的账，但不出现在最终工作稿；`S4AttemptRecord` 另记录 `reverted_revalidation_failed` 与具体重验问题。

## 审计账与旧不确定

- `S4AuditLedger`：
  - `attempts`：每次校核/终审尝试（轮次、角色、动作、是否接受、结果 `resolved`/`rule_false_positive`/`reverted_revalidation_failed`/`unresolved`/`rejected_evidence`/`rejected_patch`/`call_error`、理由、拒绝原因、对应修改 id、对应 call 下标）。
  - `corrections`：冻结 `CorrectionRecord` 列表，包含成功与回滚的修改尝试。
  - `calls`：冻结 `EvidenceCall` 列表；`stage=s4_review/s4_final`，带实际模型/版本/提示词版本与哈希/参数哈希/实际推理强度/裁图哈希/开始时间/耗时/token/费用/原始响应哈希/错误；`cacheHit=false`（本卡无缓存）。`attemptId`、`cacheKey` 由程序确定性计算，不取模型自报。
  - `resolvedRedPointIds`、`ruleFalsePositiveViolationIds`。
- `line.uncertainties` **从不删除**：被校核/终审带证据解决的旧 uncertain，仍保留在工作稿中，但由 `ledger.resolvedRedPointIds` 记明已解决，不再进 `pendingList`；未解决的进 pending，不会被静默清零。后续 S5 必须消费 `pendingList`/审计账，而不是把原始 `uncertainties` 当作全部未决项。
- `toRecognitionEvidence` 输出冻结 `RecognitionEvidence` DTO：`violations` 为最新 S3 减去已记录规则误报，`corrections` 含全部修改尝试，`pendingList` 为未决项，`totals` 从真实 calls 汇总（有任一费用为空时总费用保持 null，不造数）。未生成最终结果 JSON，因此 `resultJsonSha256` 由调用方在序列化后给，默认 null。

## 验证（2026-12-22）

环境：JDK 21.0.2；`ANDROID_HOME=$HOME/Library/Android/sdk`。

```bash
JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home \
  ANDROID_HOME=$HOME/Library/Android/sdk \
  ./gradlew --console=plain :core:recognition:jvmTest :tools:recognition-cli:test \
  :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileKotlinIosArm64 \
  :core:recognition:compileAndroidMain checkCoreDependencies
```

- `:core:recognition:jvmTest`：**120/120，0 失败**（V21-401 的 106 + 本卡 14）。
- `:tools:recognition-cli:test`：**4/4，0 失败**。
- iOS arm64、iOS simulator arm64、Android main 编译通过；`checkCoreDependencies` 通过。
- 14 个新测试覆盖（全部用确定性脚本化 `S4RedPointReviewer`，非真实模型）：
  1. 校核员改全音符 → S3 重验通过 → `CorrectionRecord` 原/新/理由/图哈希/轮次/模型/真实档位/时间齐全；`EvidenceCall` 与 `RecognitionEvidence` totals 对齐；旧 `Uncertainty` 仍在稿中；
  2. 错改后重验仍不过 → 回滚工作稿、保留 false 修改账、自动升级终审；证明终审请求用独立 final 模型与 `high` 档、轮次递增，最后仍不确定 → pending；
  3. 校核 `UNCERTAIN` 后终审带证据改对 → 再验通过并结案，最终模型/档位/轮次写入修改账与调用账；
  4. `maxCalls=1` 时校核一次后预算耗尽 → 不发第二次/终审、`budgetExhausted=true`、pending + 细节预算用尽、原 Violation 保留；
  5. 纯 S3 红点被有证据认定为规则误报 → 不修改稿、不进 pending、活动 Violations 剔除但 Violation id 留在账；费用为空时总费用保持 null；
  6. 提案证据哈希不是本次裁图 → `rejected_evidence`、不写修改、不改变稿、预算仍计 1 次并 pending；
  7. 改另一个事件/改 bbox → `rejected_patch`、无修改、pending（红点范围与字段白名单）；
  8. 漏认红点插入新音 → 通过再验并记录 `before=null`、新事件映射、`second_opinion` 触发；
  9. 未知符号 + R-12：删除污点符号后两红点一起结案，第二个不再重复调模型；R-12/unknown 来源均可审计；
  10. 混合 uncertain 的红点不能用 `RULE_FALSE_POSITIVE` 消掉，旧 uncertainty 列表原样保留、不结案；
  11. 漏认红点用改已有音冒充补漏 → 拒绝；
  12. 改受保护 bbox → 拒绝；
  13. 终审模型档位低于声明的最高档 → 发起任何调用前抛错。
  14. 前一小节修正导致 S3 Violation 重编号后，后一红点的 `RULE_FALSE_POSITIVE` 仍按语义匹配并只剔除该规则对应的违规，不误删其他小节。

> 以上为程序逻辑自检，未接入真实模型校核员，未在真实谱上跑 S4，未产生任何新的识别准确率/速度/成本实测数字。

## 边界 / 下一步

1. 真实模型校核适配器、S4 提示词与严格提案 JSON 解析尚未实现；`S4RedPointReviewer` 是宿主/模型插入边界。本卡不调用网络、不写库。
2. 本卡按单系统/行运行；页级多行调度、把每行 carry 串起来和整页/整本预算汇总属于后续装配（或调用方按页组合）。
3. 缓存、断点续跑、证据包编码与费用汇总已由后续 V21-403 的核心基础设施接续（见 `S4-EVIDENCE-CACHE.md`：内存 store、无磁盘实现）；本卡已把所有调用的真实用量字段接到 `EvidenceCall`/`RecognitionEvidence.totals`。
4. 真实模型质量/速度硬阻塞与 D-043/D-044 未变；下一计划项按顺序为 V21-403，不换路线、不改模型。
