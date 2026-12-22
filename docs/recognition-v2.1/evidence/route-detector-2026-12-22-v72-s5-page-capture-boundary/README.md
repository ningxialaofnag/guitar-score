# v72 · S5 P0 真实页捕获边界：独立只读证据

日期：2026-12-22。对应规格：[V21-203-S5-CAPTURE-BOUNDARY-v72.md](../../V21-203-S5-CAPTURE-BOUNDARY-v72.md)。

## 内容

- `audit_s5_page_capture_boundary_v72.py`：纯标准库只读审计脚本，SHA-256 `53cb75be2bc74067db7ee25622ad2f873e0868ba1bc04e518ee88696b4fb2213`。
- `s5-page-capture-boundary-v72-audit.json`：脚本输出（单行 JSON），SHA-256 `cafa707b12f2fd49fba34d152657b1ff35dbd6cbb30c937488fa2422d2a47251`。

## 怎么跑

```sh
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v72-s5-page-capture-boundary/audit_s5_page_capture_boundary_v72.py
```

脚本从仓库根或 `/tmp` 运行，stdout 都逐字节等于已存 JSON。它只读源码、冻结契约与规格文本；**不编译、不跑测试、不调模型、不写识别结果**。

## 本轮核对结果

- 固定审计 24 个源/契约文件的 SHA-256：真实 LLM 运行时、旧预处理/引擎、MusicXML 读入、适配器、S1–S4 契约与 finalizer、v71 守卫、CLI、六份冻结 schema；检查前后均等于清单。本轮没有改动这些文件。
- 直接读构造器核对 11 个类型：`RecognitionOutcome` 10 字段、`DraftMeasure` 4、`DraftEvent` 18、`ModelCallTrace` 17、`EvidenceCall` 20、`DraftChange` 6、`RecognitionSnapshot` 7、`PageLineOutcome` 5、`PageFinalizationRequest` 6、`S4VerificationOutcome` 8、`PreprocessOutcome` 3（manifest/crops/cropPngs，无 `manifestJson`）。
- 真实路径（`core/llmomr` 全部 commonMain 与三个 app 调用链文件）对 `S1PagePreprocessor`、`PageManifest`、`LineResult`、`S4VerificationOutcome`、`RecognitionPageFinalizer`、`S5SnapshotBinding` 的命名命中均为 **0**；`S5CapturedPage`/`S5CapturedLine` 在现有 Kotlin 源中均为 **0**。
- 逐项断言 P0-G01–G13（详见规格 §3）：真实调用用 `PagePreprocessor.prepare(gray)`；`PageRecognitionInput` 固定传页号 `0`；`recognizeWithLlm` 签名无 `pageIndex`；真实 `RasterPage.page_id="${file.name}#p${pageIndex+1}"` 与整份文件 SHA 在识别返回后才赋值；旧 `PreparedGrayPage` 仅 6 参构造且 `derivedSha256` 为空映射；`systemRanges` 是引擎私有字段，不在 outcome；`DraftEvent` 没有 `id/bbox/confidence/observations`；adapter 写 `confidence=1.0`、`PageQuality(1.0, emptyList())`，真正路径无 finalizer/S4 账目；`ModelCallTrace` 的 17 字段里没有证据调用契约的 12 项字段（完整无映射集合未声称）；`ManifestJson.encode` 只由 CLI 调用；`LineResultParser` 用 `associate { it.id to it.kind }`，`duplicate_local_event_id` 目前只在 S5 `S5PageSemantics` 拒绝。
- `ModelCallTrace → EvidenceCall` 所核对的无直接来源 12 项：`attemptId/systemId/cropSha256/modelVersion/promptVersion/promptHash/paramsHash/cacheKey/cacheHit/startedAt/costUsd/rawResponseSha256`。其中有的需宿主显式补值，不能猜；本表不声称是全部字段差异。
- 规格列出的 `P0-G01..G13` 在审计报告中逐项出现；报告还保留命中清单、字段全表、24 个锚点哈希与 `gradle_runs=0,new_kmp_tests=0`。仓库根与 `/tmp` 两次 stdout 逐字节相同，并与已存 JSON 一致。

## 边界

这是只读规格与审计，不是实现。没有新增/修改 KMP、CLI、规则、模型、产品、存储或冻结契约；没有真实页捕获、真实 `LineResult`、`S4VerificationOutcome`、`Verified`、证据包、候选/最终 `Score`。P0 是下一实现项的验收口径，当前**可直接进入 P0 捕获的真实页为 0、可交现有页 finalizer 的真实页为 0**。D-090/D-092/D-093/D-094 等保持未修；本轮无新 D。不宣称真实识别、准确率、速度或 K1–K6。
