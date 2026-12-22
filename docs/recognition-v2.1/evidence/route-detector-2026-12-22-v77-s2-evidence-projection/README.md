# v77 · S2 宿主调用账目到 EvidenceCall 候选的只读审计

日期：2026-12-22。对应实现说明：[V21-203-S5-S2-EVIDENCE-PROJECTION-v77.md](../../V21-203-S5-S2-EVIDENCE-PROJECTION-v77.md)。

## 内容

- `audit_s2_evidence_projection_v77.py`：只读 stdlib 审计。只读取仓库源码/schema 和本轮已生成的 App JUnit XML；不跑 Gradle、不联网、不调用模型、不导入应用类、不写工作区。
- `s2-evidence-projection-v77-audit.json`：脚本 stdout 的单行 JSON（sort_keys、compact、末尾一个换行）。

脚本 SHA-256：`f6c9bc4f00762306c22de7a6acb7ec76c95814cc2e516d9e2b26e8085013f93f`。
报告 JSON SHA-256：`2f2a2a25e2d2403539b33a2d4ce276acb4dc03c68aa9a2b7d9756e01d18b9446`。

## 固定事实

- 新实现 `S2HostEvidenceProjection.kt` 哈希 `9c22ec63…463634`，测试 `S2HostEvidenceProjectionTest.kt` 哈希 `4426cc40…29378b`。
- 仅把既有 `S2HostUtcFormat` 的可见性从 `private` 改为 `internal`，`S2HostPageExecution.kt` 新哈希 `421b50fa…84230b`；其调用/失败/观察对账逻辑当轮不改。
- 12 个锚定的冻结/依赖文件哈希未变，包括 `recognition-evidence.schema.json`、`RecognitionContracts.kt`、`RecognitionModelProtocol.kt`、`AgentSystemRecognizer.kt`、`RecognitionPageFinalizer.kt`、`PageEvidenceJson.kt`、S4 验证类型/引擎、既有 S1/HTTP 传输、`OmrProofreading.kt`、App 构建文件。
- 实读 schema：`EvidenceCall` 为 20 个字段的封闭对象；stage 枚举为 `s2_initial/s2_blind/s2_line/s4_review/s4_final/s4_second_opinion`；`raw_response_sha256` 必填且为 64 位小写 hex；token 为非负整数；`cost_usd` 和 `error` 可空；totals 的 cost 可空。
- finalizer 仍拒绝重复 `attempt_id`，任一调用 cost=null 则整页总费用 null；S4 `toPageLineOutcome` / `toRecognitionEvidence` 仍只取自己的 `ledger.calls`，所以 S2 调用必须通过显式合并才进入。
- 新增源码只把记录变成 `EvidenceCall` 候选/合并候选，不构造 `RecognitionEvidence`，不调用 finalizer/bundle/页捕获，不写文件、不联网、无产品调用点。
- 实读 App JUnit：全量 **107 套件 / 863 测试 / 0 失败 / 0 errors / 0 skipped**；新 `S2HostEvidenceProjectionTest` **15/15 通过**。
- 边界：全部为合成/内存夹具；没有真实模型/真实识谱、S3/S4/S5 运行、证据包、准确率/速度或 K1–K6。W-G05 仍只剩内部候选政策，未写页证据、未接产品；传输失败没有无损契约表达，保持整份阻塞。

## 复跑

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v77-s2-evidence-projection/audit_s2_evidence_projection_v77.py
```

脚本不运行测试；JUnit XML 由本轮已执行的 `./gradlew :ios:app:jvmTest --rerun-tasks` 产生。仓库根和 `/tmp` 工作目录运行，stdout 应逐字节一致。
