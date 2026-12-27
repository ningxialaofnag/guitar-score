# V21-203 / S5 · V21-501：P0 真实页捕获边界规格（v72）

日期：2026-12-22。计划出处：[v71 §4 下一项](V21-203-S5-SNAPSHOT-BINDING-v71.md) / [ROUTE-v2.3 §77](ROUTE-v2.3-SYMBOL-DETECTOR.md)。按既定计划连续推进，不等确认。

> **状态：只读规格与审计，未改 KMP、契约、产品、模型或存储，未实现捕获类型或生产者。** 结论：当前真实 LLM 路径 **可直接进入 P0 捕获的页为 0、可交现有页 finalizer 的页为 0**。现成 `PageFinalizationRequest`/`S4VerificationOutcome` 已足以承载“最终页行 + 校核与未决账目”，但真实路径在转成校对 `Score` 前没有这些对象；必须新增一层显式捕获，不能从草稿、校对 `Score` 或 MusicXML 回读倒推。

## 1. 边界放在哪里

真实调用链如下（只读锚点见 [v72 机器证据](evidence/route-detector-2026-12-22-v72-s5-page-capture-boundary/README.md)）：

```text
recognizePickedFile
  → recognizeWithLlm：PagePreprocessor.prepare（core/llmomr，不是 S1）
  → LlmRecognitionEngine.recognize → RecognitionOutcome（草稿模型）
  → saveLlmRunEvidenceJson（诊断调用日志）
  → LlmOmrAdapter：MusicXML 解析成单页 Score + 补写 OMR 来源
  → ProofreadingModel / OmrPageResult（校对态）
```

**P0 唯一建议边界：`LlmRecognitionEngine` 产出最终页行并经 S3/S4 得到最终校核结果之后、`LlmOmrAdapter.toProofreadingPage` 之前。** 捕获记录只搬运已经成立的页身份、最终 `LineResult` 与账目；一旦进入 adapter，`DraftMeasure` 被折叠成 `Score`，系统边界、事件局部 id、最终行与校核账目都无法再无损恢复。

## 2. 最小内部交接形状（提案，不是既有类型或冻结契约）

P0 不改现有 `PageFinalizationRequest`、`S4VerificationOutcome`、`PageLineOutcome` 或任何 wire schema。所需最小内部记录可命名为：

```kotlin
data class S5CapturedPage(
    val captureId: String,                    // 宿主为一次页捕获生成，非认证凭证
    val manifest: PageManifest,               // S1 的类型化产物
    val manifestJson: String,                 // 将原样进入页包的唯一 manifest 文本
    val lines: List<S5CapturedLine>,          // 与 manifest.systems 同长、同序
    val cachePolicyVersion: String,           // 页 finalizer 显式输入
    val pageWallMs: Long,                     // 显式实测，不由调用耗时相加
    val stageTimings: List<StageTiming>,      // 显式提供；无默认值
)

data class S5CapturedLine(
    val systemIndex: Int,                     // = manifest.systems 的位置，0 起连续
    val systemId: String,                     // 必须同时等于 manifest 与 verification.line
    val cropSha256: String,                   // 必须同时等于 manifest 与 verification.line
    val verification: S4VerificationOutcome,  // S4 最终结果；最终 LineResult = verification.line
)
```

- **页号/页身份**：只由 `manifest` + `manifestJson` 派生，不另抄一份可变字符串。`manifestJson` 经既有 `PageManifestJson.parse` 必须与 `manifest` 完全相等；`pageIndex∈0..999`，`pageId="p"+三位页号`，二者必须对应；`preprocessVersion` 非空；`manifestSha256=sha256(manifestJson 的 UTF-8 字节)`。`sourceHash` 就是 `manifest.source.fileHash`。
- **最终行**：每个系统一条 `verification.line`，不是 `DraftMeasure`、不是校对 `Score`、不是 `rqp-` 回读谱。`lines.size==manifest.systems.size`，逐位核对 `systemIndex/systemId/cropSha256` 和 `verification.manifest==manifest`，禁止排序、补行、截断或复用上一轮草稿。
- **稳定事件 id**：最终 `LineResult` 内每个 `RecognitionEvent.id` 非空白，且在同一页/系统内（跨所有小节）唯一；`observations`/`uncertainties` 引用沿用原 id。捕获不重新编号，不用序号或 `mx-` 回读 id 代替。S5 的全局键仍由既有 `S5StableIds` 生成为 `s5:p{page}:s{system}:e:{localEventId}`。
- **校核与未决账目**：整份 `S4VerificationOutcome` 原样保留，含 `line`、`violations`、`pendingList`、`ledger.attempts/calls/corrections/resolvedRedPointIds/ruleFalsePositiveViolationIds`、`carry`、`initialRedPoints`、`budgetExhausted`。页 finalizer 输入继续只经既有 `S4VerificationOutcome.toPageLineOutcome()` 取得其合同子集，不另造账目、不去重、不删悬空旧引用。
- **未决不冒充通过**：捕获允许如实保留非空 `pendingList`/violations；捕获准入不等于 S5 可装配。后续原 finalizer 仍按其规则处理，原 S5 门禁仍会因未决拒绝；P0 不清空、不改写、不补“已核验为空”。
- **页级显式值**：`cachePolicyVersion` 非空白，`pageWallMs>=0` 且为页级实测，`stageTimings` 由宿主显式提供（空列表只表示明确未提供，不表示 0）；缺值就不形成 `S5CapturedPage`，不默认 `0`/`""`/空列表。

**上限**：这是一份**页级、内存、内部**交接提案。`captureId` 不是 v71 的 `snapshotId`，不认证、不持存；P0 不产 `RecognitionPageResult`/`RecognitionEvidence`/四文件包/`Verified`，不处理整谱 `Score`、S5 context、supplements 或相同快照绑定。页包由既有 finalizer/bundle/verifier 在 P1 生成，整本快照与绑定仍属 P2/P5。

## 3. 对回真实路径：现有字段能做什么、还缺什么

`RecognitionOutcome` 的 10 个字段、`DraftMeasure` 的 4 个字段和 `DraftEvent` 的 18 个字段均按源码核对（见机器证据 `types`）。能直接取得的只有最终草稿、模型调用日志、内部 `ValidationReport`、改动说明和最终 MusicXML；它们都不是上述捕获对象。

| 缺口 | 真实路径现状（截至本轮只读核对） |
|---|---|
| P0-G01 | 无 `S5CapturedPage`/`captureId` 或等价页捕获记录；真实调用链没有 P0 入口。 |
| P0-G02 | `recognizeWithLlm` 调的是 `core/llmomr` 的 `PagePreprocessor.prepare`，不是 `core/recognition` 的 `S1PagePreprocessor.preprocess`；真实路径没有 S1 `PageManifest`、`stageVersions`、`cropPngs` 或原始 `manifest.json`。不能把 `v21-s1-0.2` 冒充这条旧预处理链的版本。 |
| P0-G03 | `recognizeWithLlm` 固定构造 `PageRecognitionInput(title, 0, ...)`；`recognizePickedFile` 传入的 `pageIndex` 在识别返回后才用于 `RasterPage`，`RecognitionOutcome` 没有页号/页 id，页码在识别阶段丢失。 |
| P0-G04 | 真入口 `RasterPage.page_id="${file.name}#p${pageIndex+1}"`、`assetSha=sha256Hex(file.bytes)`；这不是 S1 的 `pNNN`/系统 `pNNN-sNN`，且资产哈希是整份选择文件（**D-094 未修**）。PageManifest 的 `source.fileHash` 与页图身份也不能据此证明。 |
| P0-G05 | `PreparedGrayPage` 只有尺寸、斜角、框、系统灰图；`derivedSha256` 默认空且 `prepare` 未填。无预处理版本/参数哈希，无每系统 PNG 与 `cropSha256`；`ModelImage.id` 不是页包裁图哈希。 |
| P0-G06 | `RecognitionOutcome.measures` 是全页扁平草稿；`systemRanges` 是引擎私有临时字段，不在结果中。无法从 outcome 恢复“哪个系统对应哪条最终行”及逐系统 `systemId/cropSha256`。 |
| P0-G07 | `DraftEvent` 18 字段没有 `id`、bbox、confidence 或 observations；`DraftChange.location` 是叙述字符串。不能从顺序/坐标补稳定事件 id，也不能还原 `observations`/uncertainty 的事件引用。 |
| P0-G08 | outcome 没有最终 `LineResult` 的逐行身份、clef/key/time、模型/提示词版本、`schemaVersion`/`coordinateSpace`；`traces` 是逐次模型请求记录，不是最终行。无 S3 最终规则结果和 S4 `S4VerificationOutcome`/`S4AuditLedger`。 |
| P0-G09 | `RecognitionOutcome.validation` 是内部 `ValidationReport`，`changes` 是无 id 的 `DraftChange`；与冻结的 `Violation`/`CorrectionRecord`/`EvidenceCall`/`PendingItem` 不同。无调用 attempt id、修正 id、证据裁图哈希、复核/重验状态、未决 id。 |
| P0-G10 | `RecognizedNote.confidence=1.0` 和 `PageQuality(1.0,…)` 是 adapter 写的展示值；`ProofreadingModel.elapsedMs` 也不是带语义的页 finalizer 计时。真实路径无 `cachePolicyVersion`、显式 `stageTimings`，且 `LlmOmrAdapter` 没有页 finalizer 调用。 |
| P0-G11 | `ModelCallTrace` 17 字段不能直接变现有 `EvidenceCall` 20 字段：无直接来源的至少包括 `attemptId/systemId/cropSha256/modelVersion/promptVersion/promptHash/paramsHash/cacheKey/cacheHit/startedAt/costUsd/rawResponseSha256`（有些可由宿主显式补，不能猜）。`outcomeEvidenceJson` 是诊断运行日志，不是页证据，也没有规范结果/证据哈希。 |
| P0-G12 | `ManifestJson.encode` 只在 `tools/recognition-cli`，真实产品路径不产 `manifestJson`；`PreprocessOutcome` 只有类型化 manifest。P0 要求原始文本正是 finalizer 和 v71 将来要绑定的字节，不能事后重排后冒充。 |
| P0-G13 | 现有 `LineResultParser` 严格校验行字段/引用和 observation id，但用 `associate { it.id to it.kind }` 建事件表，没有事件 id 页/系统内唯一性拒绝。该唯一性目前由 S5 `resolveEvents` 的 `duplicate_local_event_id` 把关；P0 必须在捕获时先保证，不能依赖解析器或 finalizer 补查。 |

**可确定搬运的现成类型**：`PageFinalizationRequest(manifest, manifestJson, outcomes, cachePolicyVersion, pageWallMs, stageTimings)`、`PageLineOutcome`、`S4VerificationOutcome`/`toPageLineOutcome()`、`toRecognitionEvidence()` 已存在且本轮未改。P0 的缺口不是再发明时值/音高/声部语义，而是让真实生产线**先产出并保留**这些已定义对象；这仍需要 S1–S4 的真实接线，不能用合成夹具冒充。

## 4. 捕获实现前必须满足的断言（下一实现项的验收口径，本轮执行 0）

1. 合法一页经捕获只得到一条记录；`lines` 顺序/长度与 manifest 全同，逐项绑定一致，输入对象不被改写，重复调用结果确定。
2. 缺/空 `captureId`、`manifestJson` 解析失败或与 `manifest` 不等、`pageId` 与 `pageIndex` 不匹配、非 `pNNN`/`pNNN-sNN` 身份、缺系统/多行/错序/重复系统、`cropSha256` 不符 → 整页拒绝，无部分捕获。
3. `verification.manifest` 与页 manifest 不一致、`verification.line` 不是该系统的 final line、`LineResult` 经严格解析后与输入不等 → 拒绝。
4. 最终行空/空白或同页系统内重复事件 id → 拒绝；不同系统的同一局部 id 可各自存在（由 S5 命名空间区分）。捕获不重编号、不把 `DraftEvent` 当 `LineResult`。
5. 非空 `pendingList`、原 `violations`、`calls`、`corrections`、attempts 与 false-positive id 原样保留；不静默丢弃、不补造、不把捕获成功当 S5 通过。
6. 无 `cachePolicyVersion`、负/缺 `pageWallMs`、缺 `stageTimings` 输入 → 不形成捕获；不默认 0/空版本。
7. 真实入口允许做 `S5CapturedPage` 的唯一路径必须先由 S1 产出 manifest+原始 JSON、S2 产出逐系统 `LineResult`、S3 校验、S4 产出完整 `S4VerificationOutcome`，且全部真实来源可对账。**当前这些输入对真实 LLM 路径均未成立，所以 K-B 编码实现仍不能开工；先接真实生产者，不用合成 `S4VerificationOutcome` 冒充真实页行。**

## 5. 验证、边界与下一轮

- [v72 独立证据](evidence/route-detector-2026-12-22-v72-s5-page-capture-boundary/README.md)：纯标准库只读脚本 `audit_s5_page_capture_boundary_v72.py`（SHA-256 `53cb75be2bc74067db7ee25622ad2f873e0868ba1bc04e518ee88696b4fb2213`）与单行 JSON（SHA-256 `cafa707b12f2fd49fba34d152657b1ff35dbd6cbb30c937488fa2422d2a47251`）。脚本重读真实 LLM 路径、S1–S4、页 finalizer、v71 守卫及冻结 schema；直接核对 11 个类型的构造器字段，其中 `RecognitionOutcome` 10、`DraftMeasure` 4、`DraftEvent` 18、`ModelCallTrace` 17、`EvidenceCall` 20；逐项断言 P0-G01–G13 并读出 `ModelCallTrace → EvidenceCall` 中 12 个无直接来源字段；真实路径对 `S1PagePreprocessor/PageManifest/LineResult/S4VerificationOutcome/RecognitionPageFinalizer/S5SnapshotBinding` 的引用为 0；24 个源/契约锚点 SHA-256 均与清单一致；输出仓库根与 `/tmp` 两次逐字节相同。
- **本轮只写文档与只读审计**：不改/新增 KMP、CLI、契约、规则、producer、模型或产品；未联网、未调模型、未跑真实识别；未跑单元测试、新增测试 0。当前仍 **不存在可直接交给 v71/v69 的真实页捕获**，不宣称 S5、真实识别、准确率、速度或 K1–K6。
- **新登记问题：无新 D**。D-094（多页 PDF 页资产哈希）、D-093（回读丢来源）、D-092（带和弦 schema）、D-090（native/Android 测试未跑）等保持未修；本轮 G 编号是 P0 规格缺口，不是缺陷台账编号。
- **下一轮 v73（不等确认，仍不造 LineResult）**：按本节确定的最小捕获形状，对既有 S1/S2/S3/S4 的真实接口与当前 `LlmRecognitionEngine` 交接做只读接线设计，明确第一处可落地的真实生产者边界（谁提供 S1 manifest/原始 JSON、逐系统 `LineResult`、S3/S4 账目）及其最小改动面；若需要改既定路线或冻结契约，只报告待用户决定，不自行改。K-B 实现继续等真实生产者输入，P1/K-C 等真实 `Verified` 页。
