# v73 只读机器证据：真实生产者接线设计

日期：2026-12-22。对应 [v73 设计与收尾](../../V21-203-S5-REAL-PRODUCER-WIRING-v73.md)。本目录只有文档、纯标准库只读审计脚本与它的单行 JSON 输出；无 KMP、CLI、契约、规则、producer、模型或产品源码改动。

## 复现

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v73-s5-real-producer-wiring/audit_s5_real_producer_wiring_v73.py
```

脚本用 `__file__` 定位仓库根，可从仓库根或 `/tmp` 等任意目录运行。退出码 0 表示所有只读断言成立；失败时退出非 0 并给出 `v73 audit failed: …`。脚本只读源文件和文档，不写工作区、不联网、不调模型、不调用 Gradle。

## 哈希

| 文件 | SHA-256 |
|---|---|
| `audit_s5_real_producer_wiring_v73.py` | `c72d37317e2b8cec613f7c6a0536abb16842af8be801234d153ceecda4a73924` |
| `s5-real-producer-wiring-v73-audit.json` | `e99a55f01dba24221d4c154808be4289fd91bc1608655d44651f8e89e483bd23` |

JSON 是 `sort_keys=True`、紧凑分隔符的单行 UTF-8。仓库根与 `/tmp` 各运行一次，输出逐字节相同（`cmp` 退出 0）。本轮 doc 正文另计哈希，不写死在脚本里；25 个被审计源/契约哈希固定在脚本 `EXPECTED_UNCHANGED` 并写入 JSON `anchored_files`。

## 本轮实读的结论

- **真实产品路径仍是旧链**：`recognizePickedFile` → `recognizeWithLlm`（`PagePreprocessor.prepare` + `LlmRecognitionEngine`）→ `LlmOmrAdapter.toProofreadingPage`。应用 commonMain 对 `S1PagePreprocessor/AgentSystemRecognizer/RecognitionRuleValidator/S4VerificationEngine/S4VerificationOutcome/PageFinalizationRequest/RecognitionPageFinalizer/S5CapturedPage` 的引用命中均为 0。
- **真实页可用输入**：`DecodedPageImage(bitmap,width,height,rgb)`、`PageInspection(file,pageIndex,pageCount,decoded,quality)`；没有 DPI 字段，RGB 与 S1 的 `GrayPage(width,height,pixels)` 类型不同。既有 RGB→灰度公式是 `(77*r+150*g+29*b) shr 8`。
- **S1 可运行但未在产品接线**：`S1PagePreprocessor.preprocess` 返回 `PreprocessOutcome(manifest,crops,cropPngs)`；`pageId="p"+pageIndex 三位`；`originalBytes ?: GrayPng.encode(raw)` 决定 `file_hash`；`sourceDpi ?: config.targetRenderDpi`，`source.dpi` 保留 `sourceDpi`（可 null）。生产构造点仅 CLI `Main.kt`，应用 0。
- **manifest 原始文本无 core 编码器**：`ManifestJson.encode` 只在 CLI `Main.kt`，其生产调用点仅该文件；core `PageManifestJson` 只有 parse。P0 需要的原始字节目前不能由真实应用路径产出。
- **旧传输不能替代新 S2**：旧 `ModelRequest` 字段仅 `model/system/userText/images/effort/maxTokens/temperature`，旧 `ModelResponse` 无 toolCalls/rawResponse；新 `RecognitionModelRequest` 有 messages/tools，新 `RecognitionModelResponse` 有 toolCalls/rawResponse。新 `RecognitionModelTransport` 生产实现 0，测试替身存在；`AgentSystemRecognizer` 生产构造点仅自身声明（应用/工具不构造）。
- **S2 提示词只是里程碑**：`PitchLinePromptFactory` 版本 `v21-s2-pitch-1.0.0`，明确 `milestone_pitch_only`、尚未识别字段占位（如 `duration=null`）；不得当全字段产品结果。
- **S3/S4 存在但缺真实上下文/reviewer**：`RecognitionRuleValidator.validateLine` 存在，`S4VerificationEngine.verify` 内部实际调用它；生产 `ValidationContext(` 构造点仅其 data class 声明，应用/工具测试外 0。生产 `S4RedPointReviewer` 实现只有 `CachingS4RedPointReviewer`（要求注入 delegate 的缓存装饰器），没有实际调模型的校核/终审者；测试 lambda 分布 2 个测试文件。
- **S2 调用账目不能自动进页证据**：`S4VerificationOutcome.toPageLineOutcome()` 的 `calls = ledger.calls`，只含 S4 自己的调用。新 `IdentifyCallRecord` 16 字段相对 `EvidenceCall` 20 字段直接缺 `attemptId/stage/systemId/cropSha256/cacheHit/startedAt/costUsd`；无 S2 trace 投影。设计登记 W-G05，未改冻结契约。
- **P0 捕获类型仍未实现**：生产源码 `S5CapturedPage/S5CapturedLine` 命中 0。Proposal 仍在文档层；不能把本轮设计当捕获实现。

## 边界

- `status=read_only_wiring_design_not_implemented`；`test_execution={gradle_runs:0,new_kmp_tests:0}`。本轮不重跑/不冒称历史 327/327、30/30 或 native 测试。
- 无新产品 D；未修 D-046–D-094、Q-02/Q-06 不变；W-G01–W-G08 为设计缺口/待办。
- 不产生任何真实 `LineResult`、`S5CapturedPage`、`RecognitionPageResult`、完整 `RecognitionEvidence`、页包、`Score`、MusicXML 或产品验收结论。
