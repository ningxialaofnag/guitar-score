# V21-203 / S5 · V21-501：W-C 第一段 · S3 输入上下文与 S4 校核 / Q-06 只读边界（v78）

日期：2026-12-22。计划出处：[v77 §6 下一轮](V21-203-S5-S2-EVIDENCE-PROJECTION-v77.md#6-下一轮v78--wc-第一段仍不切产品)、[v73 §5/§7](V21-203-S5-REAL-PRODUCER-WIRING-v73.md)、[实施计划](IMPLEMENTATION-PLAN.md) v77 下一轮。

> **状态：只读核对完成。** 本轮没有改或新增 KMP、CLI、契约、规则、模型、产品代码，没有联网、调真实模型、跑真实识读、写页证据或运行 Gradle，新增 KMP 测试 0；无新产品缺陷 D。结论是 W-C 目前还不能靠“把已有对象接上”完成：S3 的独立上下文没有生产来源，S4 没有真实 reviewer，Q-06 未定下的自动结案路径在源码里仍可走。下一轮可以先做不依赖模型与 Q-06 的 S3 纯内部输入/顺序核验；真实 S4 必须等 reviewer 与 Q-06 边界。

## 1. 本轮核对结果

| 问题 | 源码事实 | 对 W-C 的含义 |
|---|---|---|
| S3 上下文有没有生产构造？ | `ValidationContext` 4 字段；生产 `commonMain`/App `commonMain`/CLI 中构造命中 **0**，只有测试构造。 | 不能宣称为已有真实 S3 运行。 |
| S1/S2 输出够不够？ | PageManifest、ManifestSystem、LineResult、S1RealPageOutput、PreprocessOutcome、S2HostPageRun 均不带 `expectedStartMeasure` / 独立预期属性 / `RuleCarry` / `isFinalLine`。 | 需宿主显式输入页/整本状态；从候选行复制会把校验变成自证。 |
| 跨行/跨页状态从哪来？ | `validateSystem` 固定空 carry + 最后一行；`validateLine` 必须按顺序传上一行实际 `RuleLineOutcome.carry`。v76 的 `inherited` 只是上一系统 S2 的 clef/key/time。 | 必须把 S3 的 carry 串起来；页最后一行不一定是整本最后一行。 |
| S4 外部输入齐不齐？ | Collector 接受 manifest/当前行/S3 violations/三类外部信号；引擎实际只收当前一行，三类外部信号默认空且生产构造 **0**。 | 漏认、盲读差异、终审信号没有生产来源，不能当成“没有异常”。 |
| 真实 reviewer 有没有？ | 生产 `main` 唯一实现是 `CachingS4RedPointReviewer`，必须注入 delegate；生产构造 `S4ReviewResult` **0**，App `main` 对 S3/S4 新链符号引用 **0**。 | 缓存装饰器不是真实校核；没有 prompt/tools/结果解析适配。 |
| Q-06 能不能先接自动结案？ | trigger 无结构化 details；误报路径只查纯 S3，不重验也不改数据；`ReplaceEvent` 允许 note→note 改 alter。 | 当前 R-04 一致性子例仍可被整组消音或被只改事件满足；裁定前不得接到真实模型闭环。 |

## 2. S3：ValidationContext 每个字段的真实来源

[`ValidationContext`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt#L55-L60) 只有四个字段；[`RuleCarry`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt#L37-L53) 另外只有 `openTies` / `openSlurs`。字段之间不能互相替代：

| 字段 | 当前冻结/现有产出能否提供 | 验证器如何使用 |
|---|---|---|
| `pageIndex` | S1 `PageManifest.pageIndex` 有；S1/S2 页对象也能读。 | R-09 检查 `LineResult.systemId` 的 `pNNN` 与它一致；写入 `Violation.pageIndex`。 |
| `expectedStartMeasure` | **不能唯一得到**。Manifest/系统/行/宿主页运行均无此字段；现有测试传字面量（如 5、1、0）。 | R-02 要求第 i 个物理小节号等于 `expectedStartMeasure + i`；R-01 的弱起还按它是否 `<= 1` 放行。用当前行首小节号反填会把 R-02 变成自证。 |
| `initialAttributes` | **没有独立预期值**。`LineResult.clef/key/time` 是待检候选，不能拿来作为应有的起始属性。 | R-13 把它与候选行顶层的 clef/key/time 比较。原设计口径是调用方按上一行末有效属性及行首明确重印的变化给出；目前没有 builder。 |
| `previousLineEndAttributes` | 不是独立事实；需要上一行有效末尾属性。S2 `inherited` 只是上一行候选值，不等于已校验的预期。 | 只在 R-13 的 `details` 中生成 `previousLineEnd` 和 `callerMarkedLineStartChange = prev != null && initialAttributes != prev` 诊断，不参与另一套判定，也没有独立的“明确变更”布尔字段。 |

补充的跨行状态：

- [`validateSystem`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt#L77-L78) 固定使用 `RuleCarry()` 与 `isFinalLine=true`；它只能做单行/最后一行，不能拿来做多行/跨页延音线、连音线。顺序校验必须调用 `validateLine`，把上一行返回的 `RuleLineOutcome.carry` 原样交给下一行。
- [`S4VerificationEngine.verify`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt#L53-L79) 默认 `carry=RuleCarry()`、`isFinalLine=true`，真实接线时必须显式传。初次 S3 和修改后的 S3 重验都已接收同一 context/carry/isFinalLine，并保存重验后的 carry；问题在宿主尚未提供这些值。
- `isFinalLine` 必须由宿主说明“本次连续校验序列的终点”。若一页的最后系统之后还有下一页且有未闭合 tie/slur，把它传 true 会报 error 并清空 carry；不能仅按页内最后一行默认 true。S1/S2 现有输出不记录这个整本状态。
- S3 的 `Violation.bboxInPage` 始终为 null，行内 bbox 只进 evidence/details；原页坐标要等 S4 收到 manifest transform 和原页后才能回投。这是既有边界，不是新缺陷。

### 2.1 现有 S1/S2 输出逐项形状

机器审计实读构造器字段（不是靠命名猜测）：

- `PageManifest`: `pageIndex,pageId,preprocessVersion,renderDpi,source,systems,noStaff,quality,warnings,stageVersions,schemaVersion,originalPreserved`。
- `ManifestSystem`: `systemId,order,bboxInPage,cropRef,cropSha256,cropSizePx,transform,lineSpacingPx`。
- `LineResult`: `systemId,cropSha256,modelId,modelVersion,promptVersion,clef,key,time,measures,uncertainties,schemaVersion,coordinateSpace,observations`。
- `S1RealPageOutput`: `outcome,manifestJson,manifestSha256,sourceByteBasis,s1ElapsedMs`；`PreprocessOutcome` 只有 `manifest,crops,cropPngs`。**没有原整页 `GrayPage`**，而 S4 的裁图需要它。
- `S2HostPageRun.Completed`: `pageIndex,pageId,manifestSha256,systems`；`S2HostRecognizedSystem`: `systemId,order,cropSha256,inherited,outcome,calls`。没有 S3 context/carry；`inherited` 是上一系统 S2 输出的 clef/key/time，不是预期属性。

因此不能从现有 S2 `LineResult` 直接“补一个 context”了事：`pageIndex` 与系统身份可绑定，但至少缺 **页/整本起始小节号、独立预期起始属性、先前有效末尾属性/行首明确变化、S3 carry、终止标志** 的宿主依据。期望起始值和预期属性应由真实页/整本状态显式给出；没有就阻塞，不能硬编码 `startMeasure=5`、G/4/4 或默认 carry。

## 3. S4：现有真实输入、裁图与 reviewer 缺口

### 3.1 RedPointCollector 与 EvidenceCropPlanner 的输入

- [`RedPointInput`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/RedPoints.kt#L61-L69) 是 `manifest,lines,violations,missingRecall,blindDifferences,finalReviews` 六字段。引擎只传 `lines=listOf(workingLine)`，即当前系统的当前工作稿和当前 S3 违规；没有把别的系统混入本次。合规检查要求 line/Violation 的页与系统属于 manifest；外部信号还要求页一致、正面积 bbox。
- [`ExternalRedPointSignal`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/RedPoints.kt#L50-L59) 有 `pageIndex,systemId,measure,eventId,bboxInPage,referenceId,severity,message`；引擎的 `missingRecall/blindDifferences/finalReviews` 默认空。生产 `main` 构造它 **0**，即这三类来源当前没有生产生成器；默认空只是“本次没给”，不是“原图没有遗漏”。
- [`EvidenceCropPlanner`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/EvidenceCrop.kt#L61-L118) 的输入是**原整页 `GrayPage`、同一 manifest、当前行、红点**。它先核对原页宽高等于 `manifest.source`，只用 manifest 的 system transform 把行内框投影到原页，按相邻小节与 lineSpacing padding 从原页 `page.crop` 裁切，再算像素 SHA-256 与确定性 PNG 字节 SHA-256；不重采样，不用模型自报 bbox 决定页面范围。S1/S2 现有输出不带原整页，调用方必须显式保留并与同一 manifest 绑定。
- S4 引擎构造 collector/cropPlanner 时从 `S4Config` 取低置信阈值、合并 IoU、邻小节数、横纵 padding；`S4Config.highestReasoningEffort` **无默认值且必须非空**，终审模型 [`reasoningEffort` 必须精确等于它](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt#L70-L72)。但生产 main 没有构造 `S4Config`/`S4VerificationEngine`，也没有读取供应商真实最高档的工厂；“传了某个最高档字符串”本身不证明它是真实最高档。

### 3.2 S4RedPointReviewer 与正式校核缺口

[`S4RedPointReviewer.review(S4ReviewRequest): S4ReviewResult`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt#L108-L138) 是唯一被引擎调用的 reviewer 边界：

- request 8 字段：`redPoint,line,crop,round,stage,preprocessVersion,model,remainingBudgetCalls`；result 5 字段：`action,patch,reason,evidenceCropSha256,usage`；usage 9 字段含 token/cost/raw response SHA/stop/error/cacheHit。引擎或程序拥有轮次、预算、阶段、最高档校验，不交给模型自报。
- 生产 `main` 唯一具体实现是 [`CachingS4RedPointReviewer`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionCache.kt#L146-L189)。它把请求交给注入的 `delegate: S4RedPointReviewer`；缓存未命中就调 delegate，缓存命中改写为 `cacheHit=true`、零 token/零费用并保留原响应 SHA。它本身不是模型实现，生产里也没有 delegate、S4 prompt/tool/结果解析器或 `S4VerificationEngine` 调用点；App commonMain 对 `S4Config/S4RedPointReviewer/S4ReviewRequest/S4ReviewResult/S4VerificationEngine/ExternalRedPointSignal/RecognitionRuleValidator/ValidationContext` 的引用均为 **0**。测试里的 lambda/固定 UNCERTAIN 响应不算生产 reviewer。
- `S4Config.maxCalls/maxReviewRoundsBeforeFinal/maxFinalRounds` 是预算来源；真实 adapters 必须把请求里的本轮/阶段/剩余预算送给模型并仍由程序做白名单与重验。没有这个 adapter，就不能声称已执行真实校核或终审。
- 相关既有行为，**不是本轮新 D**：reviewer 抛异常时，引擎会构造 `S4ReviewUsage(rawResponseSha256=ZERO_SHA, tokenIn=0, tokenOut=0, error=reviewer_error:…)` 并投影为 `EvidenceCall`（[`:229`–`:255`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt#L229-L255)、[`:234`–`:240`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt#L234-L240)）。全零 SHA/0 token 是占位，不是观察值；它与 v77 已采用的无响应/未知用量整份阻塞政策冲突。W-C 真实接线不得把它当作真实调用/成本证据，须在 W-G05/W-G07 口径下处理。本轮不改该行为。

## 4. Q-06：未裁定前必须保持禁用的自动结案路径

Q-06 仍是[待用户裁定项](V21-ROUTE-DECISION-BRIEF.md#L25)：含印刷 `accidental` observation 与目标 note 最终 `alter` 矛盾被 S3 报 R-04 时，S4 能否 `RULE_FALSE_POSITIVE` 消音、能否只改 event、是否另立 observation 修补。**助手此前建议按 D 操作冻结不是用户裁定，本轮不把它当批准。**

当前源码仍具有以下能力：

1. **无结构化子例身份**：`RedPointTrigger` 只有 `source,referenceId,severity,message,eventId,measure,ruleCode`，没有 `details`。Collector 只把 `"${v.code} ${v.message}"` 和 code 装进 trigger；`Violation.evidence.details`（含 `rule=accidental_observation_consistency`、observation id 等）不进入 S4 trigger。`triggerMatchesViolation` 靠 `ruleCode + measure + severity + message` 匹配，不能可靠区分 R-04 旧作用域子例与新 observation 一致性子例。
2. **误报整组消音**：`RULE_FALSE_POSITIVE` 只要求整组非空、全部 trigger 来自 S3、referenceId 非空、当前重验能按上述键找到对应违规。它不查 observation/子例，不调用 S3 重验，也不改工作稿，直接把当前匹配到的 Violation id 与 `code+measure+severity+message` 指纹加入 suppressor，并 `resolved=true`。若旧 R-04 与新一致性子例按同小节/重叠框进入同一 group，两条 trigger 都能命中，整组旧新一起消音；整组内容判断发生在 `resolved` 之前，没有只保留旧子例的通道。
3. **只改 event 可满足 observation**：`S4Patch` 只有 `ReplaceEvent / InsertEvent / RemoveEvent / RemoveUnknownSymbol`，没有 observation 替换/删除。`ReplaceEvent` 的观察守卫只拦“被 note-only observation 引用且 replacement.kind != note”；note→note 改 `alter/step/octave` 放行，`line.observations` 原样复制。之后只有 S3 重验。目标是否“解决”仍用 coarse 的 `code+measure` 判断，`resolvedByCurrentState` 和 `triggersResolved` 都只看 R-04 code 加 measure，不分子例。干净行如果只剩该一致性子例，改 event 使 R-04 消失就可通过 `targetGone + 无新 error`；混合旧 R-04 时则会被旧的同类 violation 拖回滚（v48 10/10）。两种情况都不能区分策略。
4. **既有安全守卫仍然保留**：被任何 observation 引用的 note 不能 `RemoveEvent`，不能改成非 note；未引用的 event 可以删，空引用 barre observation 保留。没有 observation 修改/删除补丁，不得在 Q-06 外顺手放宽 O-05/O-06 或新增写权。

因此，**Q-06 未裁定前，真实模型 S4 接线必须保持关闭**，至少以下路径不能被当作自动结案：

- 对含 accidental-observation 一致性子例的红点组接受 `RULE_FALSE_POSITIVE`；
- 只靠 `ReplaceEvent` 改 note 的 alter/step/octave 来满足印刷字形，从而把一致性子例标为 corrected/resolved；
- 用 `resolvedByCurrentState` / `triggersResolved` 的“R-04+measure 消失”把该子例自动记为已解决；
- 自动改写/删除 observation（当前无该补丁，也不授权新增）；
- 用 `pendingList.isEmpty()` / `fullyResolved=true` 把该子例缺少决定说成页已接受。

这不阻止其他规则和普通纯 S3 误报的既有行为，也不允许无关文件越界修改。要选择性禁令，需要结构化子例标识和用户选定的 A/B/C/D；当前 trigger 缺 details，改代码须另立项。

## 5. 可确定的 W-C 纯内部边界 vs 必须等待

| 可确定的纯内部边界（可在 v79 做，仍不切产品） | 必须等待 / 当前保持关闭 |
|---|---|
| 新增 App 内部 S3 输入核验/顺序 runner：同页 `S1RealPageOutput` 与 `S2HostPageRun.Completed` 的 pageId/pageIndex/manifest SHA/manifest 原文以及系统顺序/ID/crop SHA 逐项绑定；任一缺失/重复/错序/篡改整页不跑。 | S4 真实模型 reviewer/prompt/tools/结果 parser、生产 `S4Config` 与引擎、真实最高推理档选择（W-G07）。 |
| 显式宿主 seed：`expectedStartMeasure`、`initialAttributes`、`previousLineEndAttributes`、是否连续序列起点、`isFinalLine`；不允许从当前行或模型返回反填，缺就 Blocked。 | Q-06 用户裁定与结构化守卫（当前不能选择性阻断，自动结案必须禁用）。 |
| 只把实际上一系统 `RuleLineOutcome.carry` 传给下一系统；空 carry 只在显式序列起点允许；保留每行 Violations 与 carry，不删、不改、不替模型重编号。 | `missingRecall` / `blindDifferences` / `finalReviews` 的真实生成器与校验证据（当前生产构造 0）。 |
| 不调用模型/permit S4/finalizer/页捕获；不构造 `RecognitionEvidence`、`AcceptedPage`、`Score`、证据包或磁盘证据。 | S4 失败证据的未知量化口径（现有全零占位不可当真实）；W-G05 仍未闭环。 |
| 后续 S4 需要的原整页由调用方显式保留并按同一 manifest 宽高校验；本轮只记录要求，不把该页藏进合成对象。 | W-D 页捕获/finalizer、真实 S1/S2/S3/S4 同页全链、整谱 S5、K1–K6、速度、产品切换与清理。 |

**建议下一步 v79**：只实现上述 App 内部 S3 输入核验/顺序 runner 及合成离线测试，先过“真实上下文从哪来、如何逐行传 carry、缺什么必须拒绝”这一不依赖真实模型/Q-06 的一步；不改 `RecognitionRuleValidator`/S4/契约/产品，不出 Violation 之外的页结果或证据。

## 6. 机器证据与验证

- [v78 审计目录](evidence/route-detector-2026-12-22-v78-s5-wc-context-reviewer/README.md)：`audit_wc_context_reviewer_v78.py` 是纯 stdlib 只读脚本，固定 **18 个**源/契约/文档输入 SHA-256；实读 4 个 ValidationContext 字段及其消费点、S1/S2 输出构造器、Collector/Crop/Engine/Reviewer 字段和实现计数、Q-06 trigger/误报/ReplaceEvent/粗粒度结案源码，并扫描生产目录断言 App main 对新链引用为 0。
- 脚本 SHA-256 `63eba74cc1a406c108bae37c41a4fa39e3eab549a9f213059aa99715cbd00833`；单行报告 JSON SHA-256 `5a8b06c84e80f57f6a1b6dd4b9a50aa20cca2c72a9c9753c9487fb744c924375`。`py_compile` 通过；仓库根与 `/tmp` 两次运行 stdout 逐字节相同、stderr 空。
- 本轮没有修改 KMP/CLI/契约/规则/模型/产品，没有改动源码或测试；锚定的 18 个输入哈希全部未变，没有新依赖，没有联网、真实模型、真实识读、页证据或产品切换。未跑 Gradle；新增 KMP 测试 0；native/Android 测试未跑（D-090 保持）。

## 7. 本轮收尾

- **计划出处**：`V21-203-S5-S2-EVIDENCE-PROJECTION-v77.md` §6、`V21-203-S5-REAL-PRODUCER-WIRING-v73.md` §5/§7、`IMPLEMENTATION-PLAN.md` v77 下一轮。
- **完成项**：只读核对四字段 S3 context/RuleCarry/isFinalLine 的真实来源和已有输出缺口；核对 S4 collector/crop/engine/reviewer 输入与生产实现计数；明确 Q-06 未定下必须禁用的自动结案路径；列出可确定的 S3 纯内部边界与必须等待项；只读审计脚本、单行 JSON、文档落盘并验证确定性。
- **新登记的问题**：无新产品 D 编号；未修复 D。W-G06（真实 S3 上下文/carry 无 builder）与 W-G07（无真实 reviewer、Q-06 未决）经本轮确认并细化为上述缺口；W-G05（失败/未知用量无可无损表达的页证据口径，S4 现以全零占位）与 W-G08 保持；Q-02/Q-06 仍待用户。
- **下一轮**：v79 / W-C 第二段——在 App 内部实现只做输入核验与逐行传递的 S3 runner（显式宿主 seed、无默认假值、不调 S4/reviewer/模型、不写页证据/产品），并用合成离线测试验证；真实 S4 仍等 Q-06/真实 reviewer。
