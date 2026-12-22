# v71 · S5 K-A 同快照交接绑定守卫：独立证据

日期：2026-12-22。对应报告：[V21-203-S5-SNAPSHOT-BINDING-v71.md](../../V21-203-S5-SNAPSHOT-BINDING-v71.md)。

## 内容

- `audit_s5_snapshot_binding_v71.py`：只读 stdlib 审计脚本，SHA-256 `19a3ab77e7b48b26c11078f2d98d5c7ab2c685af69ba07e92d1ac6131ff892a9`。
- `s5-snapshot-binding-v71-audit.json`：脚本输出（单行 JSON），SHA-256 `d083efb2f1b03e594e558ca299b851ad08785c575affdddda172430d8efedbd6`。

## 怎么跑

先跑报告 §3 的 Gradle 命令产生本轮测试 XML，再执行：

```sh
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v71-s5-snapshot-binding/audit_s5_snapshot_binding_v71.py
```

脚本从仓库根或 `/tmp` 运行，stdout 都应逐字节等于已存 JSON。它读取测试 XML，所以不会把旧测试报告当本轮新增实测。

## 本轮核对结果

- 新实现 `S5SnapshotBinding.kt` **236 行**，SHA-256 `58538a02ee9da786151ab5175a0ccfca434072cee2ecc9bf615a4ca99901b548`；新测试 `S5SnapshotBindingTest.kt` **354 行 / 16 条 `@Test`**，SHA-256 `94c6fdd13d0bb53498476f4b617873ad360b8e90940ad693ff3a6db8a3a7d33c`。
- 新类型字段：页绑定 7 项（页位置/id/来源/预处理版本 + manifest/result/evidence 三哈希）；整体声明 4 项；`Admitted` 保留声明的快照 id、整谱 id/revision 与实际已核页；包装结果保留 `binding` 与 `candidate`。
- 新源只有 5 个 commonMain import：冻结 `Score`、`PageBundleVerificationResult`、`PageCanonical`、`RecognitionPageEvidenceJson`、`RecognitionPageResultJson`；纯 KMP，无平台/文件/时钟/网络/模型依赖。
- 19 个稳定拒绝码逐项在源中实际出现。守卫在实际页上重算 result/evidence 规范 JSON 哈希，核对 `evidence.result_json_sha256`、三对象身份和声明的三项哈希；无法编码转为拒绝。`manifestSha256` 由 `Verified.result.manifestSha256` 绑定，不声称从 `PageManifest` 重建了原始 manifest 字节。
- 包装入口先调 `S5SnapshotBindingGuard.check`；只有 `Admitted` 才调 `S5ProductCandidateEntry.assemble`。守卫拒绝时 `candidate=null`，`score` 只在 `admitted` 时暴露。
- **未改动**：v69 `S5ProductCandidateComposition.kt`（仍为原四参数入口，不含 `S5Snapshot`）、v68 适配器、v67 宿主补充、v65 候选、`PageModels.kt`、冻结 `Model.kt` 与 `score.schema.json` 共 8 个文件 SHA-256 全部与清单一致。
- 产品/CLI（`ios/app/src`、`tools/recognition-cli/src`、`android` 现有源）对 `S5SnapshotBindingGuard`/`S5SnapshotBoundCandidateEntry`/`S5SnapshotBinding` 的调用命中均为 **0**，没有接线。
- 实读本轮 JUnit XML：recognition **26 套件 / 327 测试 / 0 失败 / 0 error / 0 skipped**；新套件 **16 / 0 / 0 / 0**；CLI **7 套件 / 26 测试 / 0 失败 / 0 error / 0 skipped**。相对 v70 的 25/311 是 +1 套件/+16 条。
- 独立脚本两次（仓库根与 `/tmp`）stdout 逐字节相同，并等于已存单行 JSON。

## 边界

本轮是纯 KMP 内部守卫与合成夹具测试。未改/新增产品、CLI、runner、FailClosed、页 finalizer/bundle/verifier、S4、模型、规则或存储；未运行真实识别、未联网、未生成真实 `Verified` 页/证据包/候选。`snapshotId` 只是调用方不透明 id，守卫不认证其真实性，也不证明捕获完整；多页 PDF 页哈希问题 **D-094** 保持未修。不宣称真实识别准确率、速度或 K1–K6。
