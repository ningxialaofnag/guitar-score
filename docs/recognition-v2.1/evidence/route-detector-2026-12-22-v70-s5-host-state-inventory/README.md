# v70 · S5 真实识别与宿主状态只读盘点：独立证据

日期：2026-12-22。对应报告：[V21-203-S5-HOST-STATE-v70.md](../../V21-203-S5-HOST-STATE-v70.md)。

## 内容

- `audit_s5_host_state_v70.py`：只读 stdlib 审计脚本，SHA-256 `4aec194874404b0b4d6e082921e0a455eddadea69791b528c77fae5fcbc33bec`。
- `s5-host-state-v70-audit.json`：脚本输出（单行 JSON），SHA-256 `c0ef58b982e48505e98d073977a1d3f479a9eecb610da2e204e671e017f3be26`。

## 怎么跑

本轮是只读源码盘点，没有修改或新增 KMP/产品代码；直接运行即可，无需先跑 Gradle：

```sh
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v70-s5-host-state-inventory/audit_s5_host_state_v70.py
```

在仓库根与 `/tmp` 下分别运行，stdout 逐字节一致，并与已存 JSON 一致。

## 本轮核对结果

- 源码字段：`RecognitionOutcome` 10 个字段、`ProofreadingModel` 9 个构造字段、`QueuedProofreading` 8 个字段、`OmrPageResult` 9 个字段；`RecognitionOutcome` 不含 `Score`/`LineResult`/`PageManifest`/`RecognitionPageResult`/`RecognitionEvidence`/`Verified`；`ProofreadingModel` 没有保留 outcome。
- 页层：真实 `recognizePickedFile` 的 `ProofreadingModel` 只有单页 `proof.page.score`；`recognized_notes.confidence` 和 `PageQuality` 在 `LlmOmrAdapter` 中写死为 1.0；页状态不含 `PageBundleVerificationResult.Verified`。
- 持久化：`rqp-` 写 `MusicXmlWriter.write(score.copy(score_id=id))`，读用 `parse(bytes)`；解析器固定 `IMPORT/MUSICXML`、空 `raw_assets`、空 `revision_history`；`OmrBookMerger` 从这些回读页合并，随后再写 MusicXML 入曲库。
- 交接：v69 四个参数加同快照绑定逐项对账均 `admissible_complete_supply=false`；v68 的 18 项 context 有 16 项可从 Score 结构取值，但没有任何可从当前产品完整提交的 context；verified 页与独立 supplements 均为 0。
- 前置清单 6 项（P0–P5）和可先实现的纯 KMP 点 3 项（K-A/K-B/K-C）；下一轮首选 K-A 同快照交接绑定守卫。
- 新登记 **D-094（未修）**：多页 PDF 的 `RawAsset.sha256` 使用 `sha256Hex(file.bytes)`（整份选中文件），但 asset 只声明页级 `file_ref`/尺寸；S5 Phase A 只查 hex 形状，不能证明该哈希对应这一页图。单图没有多页共用歧义；单页 PDF 若要求栅格页图像哈希，也同样不是。
- 22 个被审计源文件与冻结契约 SHA-256 未变；v69 报告/审计 JSON/审计脚本三哈希未变。
- 产品/CLI 对 `S5ProductCandidateEntry`、`S5ProductContextAdapter`、`S5UpstreamCandidateEntry` 的调用均为 0；产品对 `RecognitionPageFinalizer`/`RecognitionPageEvidenceBundleBuilder` 的调用为 0。

## 边界

本轮未调用模型、未联网、未跑新识别、未写真实 `AcceptedPage`/证据包/Score；未修改 KMP、产品、契约、规则、模型或存储；未执行单元测试任务，新增 KMP 测试 0。提交门 G0 只做 KMP 目标编译与边界/规模等检查（视觉回归按 `VISUAL_SKIP=1` 跳过），不代表跑过单元测试。只做只读盘点、登记 D-094 并准备下一轮 K-A；不宣称真实识别准确率、速度或 K1–K6。
