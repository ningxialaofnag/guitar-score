# V21-203 / S5 · V21-501：真实生产者接线设计（v73）

日期：2026-12-22。计划出处：[v72 §5 下一轮](V21-203-S5-CAPTURE-BOUNDARY-v72.md) / [ROUTE-v2.3 §78](ROUTE-v2.3-SYMBOL-DETECTOR.md)。按既定计划连续推进，不另问常规工程口径。

> **状态：只读接线设计与审计。** 本轮不改/新增 KMP、CLI、契约、规则、模型、存储或产品代码；未联网、未调模型、未跑真实识别；新增测试 0。下面出现的 `W-A…W-D` 是**待实现工作段**，不是已存在接口，也不是新冻结契约。

## 1. 结论：先在哪落地，最终在哪捕获

**第一处可落地的真实生产者边界是 S1 真实页输出：应用已解码的一页 → S1 的 `PageManifest + manifestJson + crops/cropPngs`。** 它位于 `inspectPickedPage`/解码之后、任何识别之前，由模型无关的既有 `S1PagePreprocessor` 完成主要工作，只需一条薄的宿主适配和一个纯 KMP 的 manifest 规范编码器。它可以把真实页变成**真实 v2.1 对象**，但还不是可装配页、更不是 Score。

**P0 最终页捕获点不变**：仍在逐系统最终 `LineResult` 与完整 `S4VerificationOutcome` 成立之后、进入任何校对 `Score`/MusicXML 之前（v72 §1）。S1 产出不等于捕获；不能把 S1 的 manifest 或旧 `RecognitionOutcome` 直接装成 `S5CapturedPage`。

现在的实际状态不是“差一个捕获 writer”，而是新链**没有生产组合根**：

| 新链环节 | 已有实现（可运行、合成测试） | 真实产品路径 | 缺的第一件东西 |
|---|---|---|---|
| S1 | `S1PagePreprocessor.preprocess` 返回 `PreprocessOutcome` | 0 次调用；产品仍走 `core/llmomr` 的 `PagePreprocessor.prepare` | 真实解码页 → S1 的宿主适配、core 规范 manifest 编码 |
| S2 | `AgentSystemRecognizer`、`PitchLinePromptFactory`、工具白名单、严格解析 | 0 次调用；产品仍走旧 `LlmRecognitionEngine` | 生产用 `RecognitionModelTransport`；逐系统调用与结果汇聚 |
| S3 | `RecognitionRuleValidator.validateLine`，S4 内部实际调用 | 0 次调用新规则链 | 真实 `ValidationContext`、跨行 `RuleCarry` 的宿主构造 |
| S4 | `S4VerificationEngine.verify` 可接注入 reviewer | 0 个实际调模型/终审的生产 reviewer（只有要求注入 delegate 的缓存装饰器） | 真实 reviewer/终审适配；Q-06 仍待定 |
| S5 P0 | v72 内部形状提案；K-A 等纯函数/合成测试 | 0 个真实生产输入 | 上面四段真实对象齐备后才可捕获 |

当前产品路径的旧结果不能补救成新链输入：`RecognitionOutcome.measures` 是扁平 `DraftMeasure`，其 `DraftEvent` 没有 `id/bbox/confidence/observations`，`systemRanges` 是引擎私有字段，`validation` 是旧的内部 `ValidationReport`，没有 S3 `Violation` 或 S4 账目。回读 `Score`/MusicXML 同样不行（D-093）。因此**不是给 `LlmRecognitionEngine` 加一个 result mapper，而是让新的真实页生产者按 v2.1 接口产出对象**；旧链在新链通过 K1–K6 并切换前保持原产品行为。

## 2. 真实数据起点与既有机能

只读核对（见 [v73 机器证据](evidence/route-detector-2026-12-22-v73-s5-real-producer-wiring/README.md)）：

- 真实页入口 `recognizePickedFile` 先得到 `PageInspection.decoded: DecodedPageImage(width,height,rgb)`；之后调用旧 `recognizeWithLlm`（其内部再跑 `PagePreprocessor.prepare`），最后 `LlmOmrAdapter.toProofreadingPage` 产单页 `Score`。
- `PickedRecognitionFile` 有 `name`、`bytes`、`isPdf`；`PageInspection` 有实际 `pageIndex/pageCount`。识别期间旧 `recognizeWithLlm` 仍把传给引擎的页号固定为 0、返回后才在 `RasterPage` 用真实页号（P0-G03、D-094 保持）。
- `DecodedPageImage` 只有 `bitmap/width/height/rgb`，**没有测得 DPI**；`RasterPage.dpi=300` 是现有展示/记录常量，不能拿来冒充新 S1 的实测 DPI。
- `GrayPage(width,height,pixels)` 是 S1 输入；`DecodedPageImage.rgb` 是交错的 8-bit RGB。宿主需要确定性转灰度（当前产品路径已有同式 `(77*r+150*g+29*b) shr 8`），不能把 RGB 字节直接塞给 `GrayPage`，也不能拿旧 `GrayImage` 当新 `GrayPage`。
- `S1PagePreprocessor.preprocess(raw, config, originalBytes?, sourceDpi?, pageIndex, pageLabel?)`：返回 `PreprocessOutcome(manifest, crops, cropPngs)`；页 id 由真实 `pageIndex` 生成 `pNNN`；`originalBytes` 缺省时以 `GrayPng.encode(raw)` 的字节为 `source.file_hash`；`sourceDpi=null` 时 `source.dpi=null`，而 `render_dpi` 取配置目标值（非实测值）。这三点必须在适配器中对上，不能误传整份 PDF 或伪造 DPI。

## 3. 第一段 W-A：S1 真实页输出生产者（下一步先做）

### 3.1 边界与输入口径

宿主在已经拿到 `PageInspection.decoded`、且确认 `pageIndex in 0 until pageCount` 后，调用一条新的应用层薄适配（建议放在 `ios/app/...` 的新 v21 边界文件；**不先改旧 `recognizeWithLlm`**）。输入固定为：

- 真实 `decoded.rgb/width/height` 与真实 `pageIndex`；
- `PickedRecognitionFile.isPdf` 与 `bytes`；
- 宿主确实知道的 `sourceDpi`（目前 `DecodedPageImage` 取不到，先传 `null`）；
- 显式 `PreprocessConfig`（默认 `v21-s1-0.2`，版本/参数哈希仍由 S1 计算）。

**来源字节三分法（不猜）：**

| 来源 | 传给 S1 的 `originalBytes` | `source.file_hash` 的真实含义 |
|---|---|---|
| 单张图片文件（`isPdf=false`，`file.bytes` 就是这一页原文件） | `file.bytes` | 该图片原文件字节 SHA-256 |
| PDF 的某一页 | **不传**；绝不传整份 PDF 字节 | S1 对该页 canonical 灰度 PNG (`GrayPng.encode(raw)`) 的 SHA-256 |
| 相册/相机单图 | 选中的单张图片字节 | 该单张图片原文件字节 SHA-256 |

PDF 页不传整份文件即绕开 D-094 的错误页身份，但**不修 D-094、不宣称 PDF 容器已被哈希绑定**；`source.file_hash` 只表示表中所述字节。将来若宿主能提供精确的每页原始渲染字节，再显式传入并另记来源，不在本段猜。

**DPI 口径**：本段 `sourceDpi=null`；manifest 的 `source.dpi=null`，`render_dpi` 是 S1 目标渲染尺度，不是从图片元数据测得的 DPI。若以后有真实 DPI 元数据才显式传入；不把旧 `RasterPage.dpi=300` 搬过来。

### 3.2 要加的最小代码件

1. **core 纯 KMP 规范 manifest 编码**：把当前只在 `tools/recognition-cli` 的 `object ManifestJson.encode(PageManifest)` 能力下沉到 `core/recognition` 的 `PageManifestJson`（或同包新规范编码文件），沿用现有字段顺序、数值舍入/格式、字符串转义与换行，**逐字节与现有 CLI 输出一致**。CLI 的 `ManifestJson.encode` 改为委托，不再有两份格式。它是内部规范化编码，不改 `page-manifest.schema.json`、不新增 wire 版本，也不改 `PageManifestJson.parse` 的严格行为。理由：真实路径不能依赖 CLI，且 P0 要的 `manifestJson` 必须是 S1 结果的唯一原文字节，不能事后格式化第二遍。
2. **应用层 S1 适配器**：`DecodedPageImage.rgb → GrayPage` 确定性灰度转换；按 §3.1 选 `originalBytes/sourceDpi/pageIndex`；调用未改的 `S1PagePreprocessor.preprocess`；立即把返回的 `manifest` 用上面唯一的 core 编码器编为一份 `manifestJson` 并保存。输出内部记录只包含 `PreprocessOutcome`、`manifestJson`、明确的来源字节口径、S1 实际耗时；它不是 P0 `S5CapturedPage`，也不造 `pageWallMs/cachePolicyVersion/stageTimings` 的最终页语义。
3. **不切产品**：本段只在新的内部边界/测试路径可用；`recognizePickedFile` 仍走旧链。后续由 W-B/W-C/W-D 组成新链并经 K1–K6、切换验收后才切产品。

### 3.3 W-A 的完成断言（待开发，本轮未执行）

- 同一解码页重复调用，`manifestJson` 逐字节同且 `PageManifestJson.parse(manifestJson) == manifest`，`sha256(manifestJson)=manifestSha256`；与旧 CLI 编码器对同一输入的字节一致。
- `manifest.pageIndex/pageId` 来自真实页号，所有系统 `system_id` 为 `pNNN-sNN`、`crop_sha256` 等于对应 `cropPngs[systemId]` 字节哈希。
- 单图传原字节、PDF 不传整份字节、未知 DPI 为 null；不把整份 PDF 哈希写成页哈希，不把 300 常量写成实测 DPI。
- pass 页输出非空 crops；`skipped`/`reject` 只保留真实 manifest 与原因，不产被识别页、不进入 S2、更不捕获成功页。不改旧路径、不新增冻结契约、不宣称 K1–K6。

## 4. W-B：S2 真实逐系统识别（W-A 之后）

`AgentSystemRecognizer(transport, promptFactory, …)` 是既有 S2 执行器；它把提示词哈希、参数哈希、实际模型/推理档、每次调用/工具/重试记入 `IdentifyTrace`，并在失败时抛携带 trace 的 `IdentifyException`。当前缺口是：

1. **没有生产 `RecognitionModelTransport`**。新协议 `RecognitionModelRequest` 携带 messages（user/assistant/tool、图片）、白名单 tools；响应要返回 `toolCalls` 与 `rawResponse`。旧 `ModelTransport`/`ModelRequest/ModelResponse` 不支持 assistant/tool 消息、工具定义或 tool-call 响应，不能无损包装成新协议。下一步需在新的宿主适配中按当前 `llm-provider.json` 的端点/模型/协议/鉴权/推理档等实参实现新传输（或仅对明确支持的协议先实现，但不静默降级），并把真实响应映射为 `RecognitionModelResponse`；凭据不进入 trace/证据。
2. **逐系统顺序与继承**：只处理 S1 `quality.status=="pass"` 且系统非空的页；严格按 `manifest.systems` 顺序。首系统 `inherited=null`，后续系统的 `inherited` 只能取上一系统真实最终行的谱号/调号/拍号；不得硬编码 G/4/4/1。每系统用 `crops[systemId]`，`ModelProfile.modelId/reasoningEffort` 取真实配置，版本未知保持 null；不把 UI 文案当实际档位。
3. **S2 当前里程碑的真实范围**：现有生产提示词工厂 `PitchLinePromptFactory` 明确是音高/顺序子集，产物带 `milestone_pitch_only` 且时值/声部等为未识别占位。它可作为真实里程碑行结果进 S3/S4 管线观察，但**绝不能被当作完整识谱产品结果或通过 S5/K1–K6**。S2 当前直读质量已止损，是否/如何把新传输用于正式全字段路线属于既定质量路线结论；本段只接接口，不改提示词、不换模型、不降标准、不借它证明准确率。

**S2 调用账目另有一个必须正面处理的接线缺口**：`S4VerificationOutcome.toPageLineOutcome()` 只把 S4 自己的 `ledger.calls` 写入页证据 `calls`，没有 S2 `IdentifyTrace.calls` 的位置；且 `IdentifyCallRecord` 没有 `startedAt/costUsd`（`EvidenceCall` 有）。所以“真实 S2 调用能算出证据”不是自动成立：W-B 需在宿主侧记录每次真实调用的开始时间、实际 usage/费用（未知 null）与 trace，W-C/W-D 前必须明确 S2 calls 如何进入页证据（不能静默丢、不能拿旧诊断日志充数、不能把未知费用当 0）。这涉及证据口径/可能的新内部账本；本轮不擅自扩冻结 `EvidenceCall` 契约，登记为待接线/待 A0 口径项 **W-G05**。

## 5. W-C：S3/S4 的真实完成态（W-B 之后，受 Q-06 约束）

- S3 不需要独立第二套引擎：`S4VerificationEngine.verify` 内部调用同一个 `RecognitionRuleValidator.validateLine`，`S4VerificationOutcome.violations` 是程序接受修改后的最新 S3 结果（减去有证据的误报）。因此最终页捕获取 S4 返回的整份对象，不另重算/删改。S3 独立首轮可仅用于诊断，不进最终证据。
- 宿主必须为每系统提供真实 `ValidationContext(pageIndex, expectedStartMeasure, initialAttributes, previousLineEndAttributes)` 与按序累积的 `RuleCarry`，以及 `isFinalLine`（该页最后系统才 true，或由整本续行上下文决定）；这些目前只有测试构造，无生产 builder。`expectedStartMeasure`、首行初始属性必须来自真实页/识别结果的显式状态；禁止硬编码测试里的 `startMeasure=5`、`G/4/4` 或默认 carry。该 builder 及跨页/页尾未完线的策略在实现前要定清，登记 **W-G06**。
- S4 调用需要整页 `GrayPage`、同一 `manifest`、当前行、真实 carry/context、真实 `reviewerModel/finalModel`、满足最高档要求的 final 配置及真实 `S4RedPointReviewer`。**当前实际调用模型/终审的生产 reviewer 实现数为 0**：生产源码里只有 `CachingS4RedPointReviewer` 这个要求注入 delegate 的缓存装饰器，测试里是 lambda/桩（恒 UNCERTAIN 只是测试探针，不是模型校核）。真实 reviewer 要接收红点、候选行、程序裁出的高清证据图、轮次/阶段/预处理版本/模型/预算，返回被引擎白名单再检查的提案与真实 usage。Q-06（误报消音/observation 冲突补丁的自动结案语义）仍待定；裁定前不接会自行 `RULE_FALSE_POSITIVE` 或改写 observation 的真实模型闭环。可如实保留 pending 的捕获形状不等于已有可接受校核。登记 **W-G07**。
- 即使 W-C 有真实 reviewer，S4 `ledger` 也只描述 S4 调用；W-B/W-C 必须共同满足 §4 的 S2 调用账目口径，否则页证据的 `calls/totals` 只覆盖校核阶段，不能称整页全成本证据。

## 6. W-D：P0 捕获与 finalizer 交接（所有前置齐后才做）

只有 W-A/B/C 对同一页真实完成时，宿主编排器才可构造 v72 的 `S5CapturedPage`：

1. 保留 W-A 的同一 `manifest` 与**同一份字节** `manifestJson`，不重新编码；
2. 逐系统取 `crop` 与最终 `S4VerificationOutcome`，按 manifest 原序核对 length/systemId/cropSha/manifest 身份；整份 outcome 原样携带（violations/pending/ledger/initialRedPoints/budget 均不筛）；
3. 事件 id 非空且每系统内唯一由捕获先校验，不重编号；observations/uncertainties 原样引用。解析器的重复 id 被 `associate` 吞掉的 P0-G13 不由它修；
4. `cachePolicyVersion` 非空显式值、`pageWallMs` 是整页实测（不从 call latency 和/或旧 `elapsedMs` 推）、`stageTimings` 是宿主显式计时；三者只在整页完成时给出，缺一就不形成捕获。页计时起止和阶段命名沿用待定的 POL-03/stage_timings 口径，不被本设计顺带定死（登记 **W-G08**）；
5. 任何系统 S2 失败/重试耗尽、缺 final outcome、manifest 不一致、没有真实 reviewer 结果 → **整页不捕获**，没有部分页；失败本身只记运行错误，不伪造成 S4 pending/通过；
6. K-B 捕获实现**仍需单独实现闸门**：v72 §4 的第 7 条要求真实生产者齐备。W-A/B/C 中任一未真正接到真实对象，`S5CapturedPage` 仍不可由合成 S4 outcome 冒充。捕获成功只说明对象如实，不表示 finalizer Accepted、S5 Score 或产品验收；那仍是后续既有 finalizer/verifier 与 K1–K6。

## 7. 落地顺序与最小改动面

| 顺序 | 工作段 | 主要新增/改动面（设计建议，未实现） | 何时可做 |
|---|---|---|---|
| 1 | **W-A S1 真实页输出** | `core/recognition/page` 规范 manifest 编码（下沉唯一格式，CLI 委托）；`ios/app` 新 S1 适配文件；对应纯/宿主测试 | **下一步可做**，不依赖 reviewer/Q-06，不切产品 |
| 2 | W-B S2 生产传输与逐系统编排 | app 新 `RecognitionModelTransport` 实现（现有配置映射+协议工具调用）；新 v2.1 宿主执行器；S2 调用账目宿主侧载体 | 先可纯接口/合成传输测试；真实模型调用须遵守既定质量路线和预算 |
| 3 | W-C S3/S4 上下文与真实校核 | 宿主 context/carry builder；生产 `S4RedPointReviewer` 适配；Q-06 裁定后接自动结案 | Q-06/真实 reviewer 未齐前不能宣称完成 |
| 4 | W-D P0 捕获 → finalizer | 实现 v72 `S5CapturedPage` 捕获与测试；再接既有 `RecognitionPageFinalizer`/bundle/verifier | 必须等真实 S1/S2/S3/S4 输入存在；不要提前造 K-B 成功样例 |

**为什么第一步选 W-A 而不是先写 `S5CapturedPage`**：W-A 是真页进入新 v2.1 对象链的第一处，模型无关、可独立验证、不会伪造任何识别/校核结论；`S5CapturedPage` 需要 S1–S4 真实成果，先写它只能继续拿合成 `S4VerificationOutcome` 做测试，不能减少真实接线风险，反而可能把“能捕获空壳”误当进展。旧 `LlmRecognitionEngine` 与现有旧 `ModelTransport` 都不改、不删；产品现行为不动。

接线缺口编号汇总（均为设计待办，不是 D 缺陷编号）：

| 编号 | 缺口 | 归属 |
|---|---|---|
| W-G01 | 应用解码页与新 S1 没有生产调用连接；真实页号、灰度转换未接 | W-A |
| W-G02 | 来源字节口径与实测 DPI：PDF 不能传整份字节（D-094），`DecodedPageImage` 无实测 DPI | W-A |
| W-G03 | 规范 manifest 编码只在 CLI；真实路径没有可生成原始 `manifestJson` 的 core 编码器 | W-A |
| W-G04 | 没有生产 `RecognitionModelTransport`；旧 `ModelTransport` 不支持工具/多角色消息，不能直接替代 | W-B |
| W-G05 | S2 `IdentifyTrace.calls` 未进入 S4→`PageLineOutcome` 的 calls（只取 `ledger.calls`）；`IdentifyCallRecord` 缺 `startedAt/costUsd` 等，S2 账目口径待定 | W-B/W-C |
| W-G06 | `ValidationContext`、首行初始属性、跨行 carry、`expectedStartMeasure`、`isFinalLine` 无生产 builder | W-C |
| W-G07 | 无实际校核/终审的生产 reviewer；Q-06 未定前不能自动结案 | W-C |
| W-G08 | 整页 `pageWallMs/cachePolicyVersion/stageTimings` 的计时起止和阶段命名仍待定（POL-03 等），不能从单段耗时拼造 | W-D |

## 8. 只读证据、边界与下一轮

- [v73 机器证据](evidence/route-detector-2026-12-22-v73-s5-real-producer-wiring/README.md)：stdlib 只读脚本实读并固定 25 个源/契约文件哈希；直接核对真实路径调用、旧/新协议结构差异、既有 S1/S2/S3/S4 签名与字段、生产 transport 实现为 0、实际校核 reviewer 为 0（唯一实现是委托缓存装饰器）、产品新链调用为 0、S4→页证据只取 ledger.calls（S2 trace 未进入；`IdentifyCallRecord` 对 `EvidenceCall` 缺 7 个直接字段）、S1 manifest 编码只在 CLI、P0 类型仍不存在；输出仓库根与 `/tmp` 两次逐字节一致。脚本 SHA-256 `c72d37317e2b8cec613f7c6a0536abb16842af8be801234d153ceecda4a73924`，单行 JSON SHA-256 `e99a55f01dba24221d4c154808be4289fd91bc1608655d44651f8e89e483bd23`。脚本不改任何被审计文件。
- **本轮只写文档与只读审计**：未改/新增 KMP、CLI、契约、规则、模型、存储或产品代码；未联网、未调模型、未跑真实识别；未跑 Gradle、新增测试 0。v57 的 30 条 S5 端到端、v71 327/327、v72 审计均属历史，不当成本轮新执行。
- **新登记问题：无新产品 D**。D-090（native/Android 测试未跑）、D-092（带和弦 schema）、D-093（回读来源）、D-094（PDF 页资产哈希）等保持未修；Q-02/Q-06 待定保持。W-G01–W-G08 是接线设计缺口/待办，不是缺陷台账编号。
- **下一轮 v74**：按 W-A 实现第一处真实生产者：core 纯 KMP manifest 规范编码（与现 CLI 字节一致）+ 真实解码页的 S1 宿主适配（真实页号、来源字节三分法、无实测 DPI 不伪造）+ 正反测试；不切产品，不造 `LineResult`/捕获页/Score。若实现中发现需改路线或冻结契约，立即停报用户，不自行改。

## 9. 本轮收尾（计划出处 / 完成项 / 新登记问题 / 下一轮）

- **计划出处**：`V21-203-S5-CAPTURE-BOUNDARY-v72.md` §5 下一轮、`IMPLEMENTATION-PLAN.md` V21-203 v72。
- **完成项**：本 v73 接线设计 + 只读机器审计；明确 W-A 为第一处可落地真实生产者、P0 最终捕获点不变、W-B/W-C/W-D 的前置和最小改动面。
- **新登记问题**：无新产品 D；W-G01–W-G08 为设计缺口/待办，另 D-046–D-094 与 Q-02/Q-06 保持。
- **下一轮**：v74 / W-A，先实现规范 manifest 编码与 S1 真实页输出适配及测试，不切产品。
