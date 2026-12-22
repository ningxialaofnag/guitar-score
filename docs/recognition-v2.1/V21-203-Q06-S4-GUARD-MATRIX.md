# V21-203 · Q-06 选项、现有 S4 守卫边界与条件测试矩阵（v49，只读）

日期：2026-12-22。计划出处：[ROUTE-v2.3](ROUTE-v2.3-SYMBOL-DETECTOR.md) §55 / [实施计划](IMPLEMENTATION-PLAN.md) V21-203 v48 的下一项。本轮只把 v48 已观察到的路由结果，与当前 S4 源码守卫、契约 O-05/O-06、Q-06 可选策略和未来验收用例对齐；**不改 KMP、S3/S4 规则、冻结契约、producer、阈值、模型或产品，不接真实模型，不把 Q-06 的助手建议当作用户决定。**

## 1. 证据与输入

- 证据脚本：[audit_q06_s4_guard_matrix_v49.py](evidence/route-detector-2026-12-22-v49-q06-s4-guard-matrix/audit_q06_s4_guard_matrix_v49.py)；机器可读结果：[q06-s4-guard-matrix-v49.json](evidence/route-detector-2026-12-22-v49-q06-s4-guard-matrix/q06-s4-guard-matrix-v49.json)，SHA-256 `262d9550c8263f400b90f472c855e3722c78d497552ffd6e38879e44c4f1be60`；摘要见 [README](evidence/route-detector-2026-12-22-v49-q06-s4-guard-matrix/README.md)。
- 只读输入：当前 KMP 的 `S4VerificationEngine.kt`、`S4VerificationTypes.kt`、`RedPoints.kt`、`S4VerificationEngineTest.kt`，`contracts/recognition/README.md`，以及 v48 的 `s4-accidental-routing-audit.json`。每个输入的相对路径、字节数、SHA-256 和命中的源码行号都在 JSON 的 `inputs` / `existing_guard_boundary` 中。
- 脚本只读文件和写本目录 JSON；不运行 KMP/模型、不联网、不改输入或原谱。同目录两次及异输出路径的 JSON 逐字节相同；打印的“输出文件路径”不同属正常。
- 本轮没有新增 KMP 测试或运行新动态用例；下文 **Q06-T01–T16 是用户选定 Q-06 后的待实现测试矩阵**。v48 的 10 个反事实例仍是已见样本上的临时诊断输入，不是新盲测、真实模型成绩或准确率。

## 2. 当前 S4 到底挡住了什么、没挡什么

| 边界 | 当前源码事实 | 对 Q-06 的含义 |
|---|---|---|
| `S4Patch` 白名单 | 只有 `ReplaceEvent` / `InsertEvent` / `RemoveEvent` / `RemoveUnknownSymbol` 4 个；**没有 observation 修改/删除补丁** | 错的是印刷 observation 时，现有 S4 没有「显式修正/移除观察项」的合法路径（`S4VerificationTypes.kt:51`） |
| `ReplaceEvent` 的观察守卫 | 只拦 `patch.eventId` 被 note-only observation 引用且 `replacement.kind != "note"`（`S4VerificationEngine.kt:511–518`） | note→rest 被拒；但 **note→note 的 `alter`/`step`/`octave` 等改动放行**，因此「只改 event 来满足 observation」在守卫层面是允许的，再由 S3 重验裁决 |
| `RemoveEvent` 的观察守卫 | 任何被 observation 引用的 event 一律拒绝删除（`S4VerificationEngine.kt:565–570`） | O-05 保守规则有效；不能静默级联删观察项；既有单测 `removeEventReferencedByObservationIsRejectedAndLeavesLineUnchanged`（`:622`） |
| `RULE_FALSE_POSITIVE` | 只要求组非空、全部 trigger 是 `S3_VIOLATION`、`referenceId` 非空、当前重验能找到匹配 violation；**没有 observation / 子例专属守卫**（`S4VerificationEngine.kt:279–315`） | 只要组是纯 S3，校核员就能把整组标为规则误报；引擎收下 `resolved=true` 和 suppressor ids/fingerprints，但 **不改 `workingLine`/observations** |
| 误报「匹配哪条」 | `triggerMatchesViolation` 用 `ruleCode` + `measure` + `severity` + **message** 匹配（`S4VerificationEngine.kt:666–671`），整组 id 全部进 suppressor | 新一致性子例与旧 R-04 同 code/measure 时无法只消新子例；10/10 实测连旧+新整组一并消音 |
| 结案判定 | `resolvedByCurrentState` / `triggersResolved` 只看 `it.code == code && (t.measure == null || it.measure == t.measure)`（`S4VerificationEngine.kt:437,461`） | 不能区分 R-04 下的旧作用域规则与新 observation 一致性子例；合并组里改对了新子例也可能因旧 R-04 未清而回滚 |
| 子例身份是否结构化 | `RedPointTrigger` 只有 `source/referenceId/severity/message/eventId/measure/ruleCode`，**无 `details` 字段**（`RedPoints.kt:22–33`）；collector 只把 `v.id`、`${v.code} ${v.message}`、`v.code` 带入 S3 trigger（`RedPoints.kt:101` 起），`Violation.details` 不进入 trigger | 若 B/C/D 要「只拦一致性子例」，**必须先补一个机器可读的子例标识/结构化保留路径**；靠解析中英混合 message 或 observation id 字符串不是可靠守卫，也不能据此宣称已实现 |
| 契约边界 | `contracts/recognition/README.md:80,85–87`：事件语义权威、O-06 引用主体、O-05 尚无 observation 修改/删除、任何新增 observation 白名单须另行评审并留审计 | 选项 C 的观察项补丁不是本轮能顺手加的代码；需单独批准/评审，不能静默放开写权 |

### 2.1 v48 数值在本审计中重算核对

脚本从已提交 v48 JSON 重新聚合（未重跑 KMP），断言与 v48 报告一致：

- 原始 4 系统：**266 事件 / 16 uncertainties / 5 条 observations / 14 条旧 R-04 / 0 条新规则**；红点 7/8/6/0，calls 8/8/8/0，pending 7/8/6/0，合计 red points 21、calls 24、pending 21。
- 10 个临时反事实例（5 alter 1→0 + 5 glyph sharp→natural）：新 R-04 全部进入既有旧 R-04 组；组 id 仍只有 `rp-p001-s01-001` / `s02-001` / `s03-001`；宽 4527/4423/4547px；`measure=0`、`Violation.bboxInPage=null`、红点/trigger `eventId=null`、observation 只在 message 中。每组旧 triggers 为 `[4,4,3,7,3,3,3,7,7,4]`（按 alter 5 例、glyph 5 例顺序，见 JSON），组 triggers `[5,5,4,8,4,4,4,8,8,5]`。
- 脚本化 `false_positive_new_rule`（非模型）：10/10 目标组 `resolved_after=true`、新规则从 active 消失、**整组旧+新 id 全部进入 false-positive suppressor**、`working_line_changed=false`、observations 不变。整系统仍不 `fullyResolved`（其他红点 pending）。
- 脚本化 `fix_target_to_glyph`（非模型，改 event 的 alter）：10/10 目标组未结案，每次 3 次尝试都 `reverted_revalidation_failed`（共 30 条 `CorrectionRecord` 全 `revalidation_passed=false`）；新规则仍 active、工作稿/observations 不变、整系统不 `fullyResolved`。**这只证 v48 合并占位组里会被旧 R-04 拖回滚，不证在干净行上只改 event 会自动通过，也不证它安全。**

## 3. Q-06 选项（必须由用户裁定）

Q-06 的问题是：**当印刷 observation 字形与目标音的最终 `alter` 矛盾被 S3 报为 R-04 后，S4 可以用什么方式把它从 active 中结案？** 下列是互斥的政策档，B/C/D 都要求先有结构化子例标识；不要只看 R-04 编号。助手建议不是批准。

| 档 | 策略 | 可自动结案？ | 风险 / 代价 |
|---|---|---|---|
| **A 维持现状** | 纯 S3 组可 `RULE_FALSE_POSITIVE` 消音；也可只改 event 后重验 | 可以：误报消音，或改 event 重验通过 | v48 已证 10/10 可让矛盾从 active 消失但数据不改；只改 event 若观察项本身错，会把正确 event 改成迎合错观察项。**不推荐作为真实模型接入后的常态** |
| **B 仅禁误报消音** | 含结构化一致性子例的红点组拒绝 `RULE_FALSE_POSITIVE`；仍允许现有白名单改 event；错在 observation 时无修改通道 | 仅在改 event 经 S3 重验通过时；否则 pending | 比 A 安全，但如果错的是 observation，只能留 pending 或（有风险地）改 event；不能显式纠观察项 |
| **C 禁消音 + 显式 observation 白名单** | 同 B 禁误报；另案评审后增加最小的观察项 Replace/Remove 补丁，绑定 observation id、证据图、旧/新值、原因、轮次，每次修改过严格解析与 S3 | 改 event 或改/删 observation 经重验通过时可结案；其余 pending | 给校核员新增写权，需单独批准/评审、新增审计字段与测试；仍不能凭错观察项自动改写，只是把可修正对象扩大到证据链两端 |
| **D 暂不自动结案** | 只要组含该一致性子例：拒绝 `RULE_FALSE_POSITIVE`，也拒绝只靠改 event/observation 自动结案；恒 pending 交人工；其他规则照旧 | 否 | 全部留人工，修复量较高；但在定位/裁图（D-051/D-052）、真实模型 S4、observation 审计补丁都未落地前最不容易悄悄放过矛盾 |

**助手建议**：本轮立即采用 **D 的操作冻结**——不把该 R-04 子例接真实模型 S4、不把误报消音或只改 event 当作纠正；在用户裁定前保留 pending。若以后要求自动纠错，目标优先 **C**（先 B 的禁止消音 + 结构化子例标识，再加经单独评审的 observation 白名单与审计）；**不建议 A**。若只想最小改动，可先选 **B**，但需接受「错在 observation 时只能 pending」并明确是否允许仅改 event 自动结案（B 下默认允许，若不允许则会退化为 D）。

## 4. 待实现测试矩阵（按选项条件）

完整逐选项预期在 JSON `test_matrix`（16 条）；下表列出场景与关键验收。**状态是计划，不是已运行的新结果**；当前列若写「既有单测」是仓库已有测试，若写 v48 是上一轮实测。

| ID | 场景 | 关键验收 / 选项差异 |
|---|---|---|
| Q06-T01 | 仅新一致性子例 R-04，校核员报规则误报 | A 接受消音但数据不变；B/C/D 拒绝，零 suppressor，pending |
| Q06-T02 | 旧作用域 R-04 + 新子例混在同组，报规则误报 | A 整组旧+新全部消音（v48 10/10）；B/C/D 整组拒绝，新旧 violation 均保留 |
| Q06-T03 | 不含一致性子例的普通纯 S3 误报 | 四档均保持既有允许行为，不能扩大误伤 |
| Q06-T04 | 干净行上只改目标 note 的 alter 到 glyph 对应值，其他合法 | A/B/C 允许，S3 重验通过才结案；D 直接拒绝；当前代码静态放行，v48 合并组回滚不代表本用例 |
| Q06-T05 | `ReplaceEvent` 后仍与 glyph 不一致 | 四档均回滚/拒绝，pending，纠正账 `revalidation_passed=false` |
| Q06-T06 | 合并组里改 alter 清掉新子例但旧 R-04 仍在 | A/B 回滚 pending；C 回滚 pending（需另解旧 R-04）；D 拒绝 pending；对应 v48 10/10、30 条 failed 记录 |
| Q06-T07 | 校核员要 `ReplaceObservation` 修 glyph/关联 | A/B/D 无该 operation 或不允许，pending；C 按审计白名单替换，重验通过才结案 |
| Q06-T08 | 校核员要 `RemoveObservation` 删误检观察项 | A/B/D 不可用，pending；C 可记旧对象/原因/图哈希后删除并重验，其他未解触发仍在则 pending |
| Q06-T09 | observation 补丁后仍不一致 / 重复 id / 悬空引用 / 主体非法 | 仅 C 适用：拒绝或重验失败回滚；原稿与 observations 原样，无悬空 |
| Q06-T10 | 删除被 observation 引用的 event | 四档均拒绝（既有 O-05 单测、v48 静态）；不能静默级联 |
| Q06-T11 | 把被观察的 note 改成 rest | 四档均拒绝（既有 O-05 单测） |
| Q06-T12 | 删除未被引用的 unrelated event，空引用 barre 观察项保留 | 四档均保持允许（既有单测 `unrelatedBarreObservationSurvivesAcceptedRemoveEvent`） |
| Q06-T13 | 改写/本地化 R-04 message，子例身份仍应正确 | B/C/D 的前提：用结构化子例标识，不靠 message 匹配；当前 trigger 无 details，是待补缺口 |
| Q06-T14 | 同组两条子例，只修好一条，另一条仍矛盾 | B/C 需按结构化子例逐条确认，仍 pending，不能借粗粒度 R-04 误结案；D pending；A 可整组被误报消音 |
| Q06-T15 | C 接受 observation 修正后的缓存/证据/审计 | 需新增 observation 补丁与 CorrectionRecord 审计，并验证缓存/证据含新 observations；当前 v44 只覆盖输入指纹 |
| Q06-T16 | 低 confidence observation 与 1.0 无 observations | 低分不能绕过策略（v47 已测不看 confidence）；1.0 不触发新子例，A/B/C/D 均不改变 1.0 行为 |

## 5. 本轮结论、边界与下一项

- **结论**：Q-06 的四个政策档和 16 条条件测试矩阵已落盘；当前 S4 的白名单、O-05 守卫、误报无子例守卫、粗粒度 R-04 匹配、trigger 丢 details 均有源码行锚点和 v48 数值复核。**没有改任何 KMP/契约/规则/阈值/producer/模型/产品，也没有新增缺陷编号（O-07、Q-02、D-046–D-087 不变）。**
- **仍待用户裁定**：Q-06 选 A/B/C/D；若选 B/C，是否允许「只改 event、不改 observation」来结案。未裁定前按建议的 D 操作冻结，不接真实模型 S4；不擅自实施 observation 写权或修改 S4 守卫。
- **下一轮仍在 V21-203（不越界部分）**：做 S5/Q-02 的只读输入调研，核对当前可诚实送进 `ScoreAssembler` 的输入/证据边界与缺口（沿用 v19/v37；不改契约、不造 Score/MusicXML/AcceptedPage/RecognitionEvidence，不切产品）。
- 复现：见 [evidence README](evidence/route-detector-2026-12-22-v49-q06-s4-guard-matrix/README.md)。
