# V21-203 / S5 · V21-501：同快照交接绑定守卫（v71，K-A）

日期：2026-12-22。计划出处：[v70 §8 下一项](V21-203-S5-HOST-STATE-v70.md) / [ROUTE-v2.3 §76](ROUTE-v2.3-SYMBOL-DETECTOR.md)。按既定计划连续推进，不等确认。

> **状态：纯 KMP 的 K-A 同快照绑定守卫与内部交接包装已实现，仍不接产品。** 宿主显式声明的快照 id、整谱 `score_id/score_revision` 与有序页身份/哈希必须与传入的整谱和 `Verified` 页一致，才会把原列表交给**未改动**的 v69 组合门禁；守卫拒绝时 `candidate=null、score=null`。**没有快照持久化、来源真实性证明、产品接线、真实模型/扫描、准确率、速度或 K1–K6。**

## 1. 本轮实现：先核同快照绑定，再交原 v69

新增 [S5SnapshotBinding.kt](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5SnapshotBinding.kt)（纯 KMP commonMain，236 行）：

- `S5SnapshotPageBinding(pageIndex,pageId,sourceHash,preprocessVersion,manifestSha256,resultSha256,evidenceSha256)`：一页的显式身份与三份内容哈希。
- `S5SnapshotBinding(snapshotId,scoreId,scoreRevision,pages)`：宿主从同一整本捕获时写下的显式声明。`snapshotId` 是不透明调用方 id，不是签名或持久化凭证。
- `S5SnapshotBindingGuard.check(snapshot,score,verifiedPages)` 返回 `Admitted(snapshotId,scoreId,scoreRevision,verifiedPages)` 或带唯一 `ScoreAssemblyRejection` 的 `Rejected`。
- `S5SnapshotBoundCandidateEntry.assemble(snapshot,score,contextEvidence,verifiedPages,supplements)` 先调守卫；**只有** `Admitted` 才调 v69 `S5ProductCandidateEntry.assemble`。`S5SnapshotBoundCandidateResult.admitted` 同时要求守卫和 v69 都准入，`score` 只在 `admitted=true` 时暴露；`rejections`/`gaps` 保留审计信息。守卫拒绝时 `candidate=null`，不触达 v69。

新增文件没有改 v69 的四个参数、签名、适配器先行与原门禁行为，也没有改 v68/v67/v66/v65、冻结 `Score`/页契约或产品代码。

## 2. 守卫逐项核对什么

顺序固定，遇第一处不符即拒绝（19 个 `snapshot_*` 拒绝码）：

1. 声明存在；`snapshotId`、`scoreId` 非空白；`scoreRevision>0`；至少声明一页。
2. 声明页位置从 0 连续；`pageId` 非空白且不重复；`sourceHash`/`preprocessVersion` 非空白；四个哈希字段（来源及三内容哈希）都是 64 位小写 hex。
3. 整谱非空、`score_id` 与 `score_revision` 均等于声明；随后 `verifiedPages` 可空性、非空和页数必须与声明完全相同。多页、少页都拒绝，不截断、不补页。
4. 逐页（按位置）对每个 `Verified` 再核：
   - `manifest/result/evidence` 的页序号、页 id、来源哈希、预处理版本彼此一致；
   - 从**实际对象**重算 `RecognitionPageResultJson.sha256(result)` 与 `RecognitionPageEvidenceJson.sha256(evidence)`，并核对 `evidence.result_json_sha256` 等于实际规范结果哈希；无法规范编码的异常转成拒绝，不向外抛；
   - `manifest.pageIndex/pageId` 对上声明位置/页 id；来源哈希、预处理版本对上声明；三项哈希分别对上 `manifestSha256/resultSha256/evidenceSha256`。

`manifestSha256` 取自 `Verified.result.manifestSha256`，等于独立页包校验过的原始 `manifest.json` 实际字节。`PageManifest` 只有解析后对象、没有原始文本，守卫不能从对象重建原始字节；它依赖调用方只提供既有 bundle verifier 产出的 `Verified`，并重核“对象内部 + 与声明”两层。`resultSha256/evidenceSha256` 则由守卫从实际 DTO 重算，不信任调用方给的派生值。

**边界说明（不夸大）**：这个守卫证明的是“传入的整谱与页和这份显式声明逐项一致”。它不证明 `snapshotId` 真实、不证明宿主确实在同一时刻捕获、不证明声明覆盖了实际全部页（若声明和实际页同时漏掉同一末页，守卫无从知道）。它也不修 **D-094**：若真实多页 PDF 的页 `sourceHash` 仍是整份文件哈希，来源声明即使一致，也只说明它们都这么写。要证明捕获完整性和真实性，仍需 P2 的可信宿主持久化根/快照来源，不在本轮范围。

## 3. 新测试 16 条及实测

新增 [S5SnapshotBindingTest.kt](../../core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/assemble/S5SnapshotBindingTest.kt)（354 行，16 条 `@Test`）。全部用合成整谱与直接构造的 `Verified` 夹具；测试不调用 finalizer/bundle verifier，不冒充真实页包或产品结果。

1. 全一致 → 经原 v69 仍出内部候选 `s5:p0:s0:e:n1`，守卫与候选均准入，重复结果确定；
2. 快照缺失 → `snapshot_binding_missing`，不进 v69、`candidate/score=null`；
3. 声明缺 id/整谱 id、修订号非正、零页 → 各自拒绝；
4. 整谱缺失/id 不同/revision 不同 → `snapshot_score_missing`/`snapshot_score_id_mismatch`/`snapshot_score_revision_mismatch`；
5. 已核页 null/空 → `snapshot_verified_pages_missing`/`snapshot_verified_pages_required`；
6. 声明页不从 0 起、顺序错或页 id 重复 → `snapshot_page_order_or_duplicate`；
7. 声明页 id/来源/预处理版本空白，或哈希不是小写 hex → `snapshot_page_identity_missing`/`snapshot_page_hash_invalid`；
8. 实际页比声明少或多 → `snapshot_page_count_mismatch`；
9. 实际页对调、复制或错页 → `snapshot_page_identity_mismatch`；
10. 来源哈希或预处理版本不符 → `snapshot_page_source_mismatch`；
11. 声明三项哈希任一不符 → `snapshot_page_hash_mismatch`（字段区分）；
12. `Verified.evidence.result_json_sha256` 不指向其实际结果 → `snapshot_page_internal_mismatch`，即使快照声明的是这份被改对象的哈希；
13. `manifest/result/evidence` 页身份互相矛盾 → 同样内部不符；
14. 页结果含非有限数导致无法规范编码 → `snapshot_page_unhashable`，返回拒绝而非抛异常；
15. 两页声明与实际有序两页都一致 → 仅守卫准入并保留顺序；
16. 绑定通过但 `supplements=null` → 守卫准入、v69 仍拒、`score=null`、`missing_host_supplements`，证明不绕过旧门禁。

**实测**（JDK 21、`ANDROID_HOME=/Users/kevin/Library/Android/sdk`）：

```text
./gradlew :core:recognition:jvmTest :tools:recognition-cli:test \
  :core:recognition:compileKotlinIosArm64 \
  :core:recognition:compileKotlinIosSimulatorArm64 \
  :core:recognition:compileAndroidMain checkCoreDependencies \
  --rerun-tasks --console=plain
```

- `:core:recognition:jvmTest` **26 套件/327 测试/0 失败/0 error/0 skipped**（v70 基线 25/311，+1 套件/+16）；
- `:tools:recognition-cli:test` **7 套件/26 测试/0 失败/0 error/0 skipped**（既有，无 CLI 改动）；
- JVM 测试编译执行；iOS arm64、iOS 模拟器 arm64、Android main 编译及根 `checkCoreDependencies` 通过；
- **未跑 native/Android 测试**（既有 D-090），不称三端测试通过；不把合成内部候选当产品验收。

## 4. 独立证据、边界与下一轮

- [v71 独立证据目录](evidence/route-detector-2026-12-22-v71-s5-snapshot-binding/README.md)：只读 stdlib 脚本 `audit_s5_snapshot_binding_v71.py`（SHA-256 `19a3ab77e7b48b26c11078f2d98d5c7ab2c685af69ba07e92d1ac6131ff892a9`）和单行 JSON（SHA-256 `d083efb2f1b03e594e558ca299b851ad08785c575affdddda172430d8efedbd6`）。脚本重读新源/测试并断言：四个新类型字段、19 个拒绝码、纯 commonMain 五个 import、守卫先于 v69 且拒绝时 `candidate=null`、score 受 admitted 门禁、v69 入口与签名仍原样；核对 v69/v68/v67/v65/page/冻结 Score/score schema 共 8 个源或契约哈希未变；产品与 CLI 调用为 0；从 JUnit XML 实读 26/327 与 7/26 及新套件 16/0/0/0。仓库根与 `/tmp` 两次 stdout 逐字节相同。
- **新登记问题**：本轮无新 D。D-094（多页 PDF 页哈希）、D-093（MusicXML 回读丢来源）、D-092（带和弦 schema）、D-090（native/Android 测试未跑）等保持未修，不在本轮越界修。
- **未做**：未接产品/runner/CLI/FailClosed；未实现真实页行捕获、页包产物、快照持久化/可信根或补全产物；未改页 finalizer/bundle/verifier/S4/模型/阈值/契约/存储；未联网、未调模型、未跑真实识别、未产真实证据包；不宣称真实准确率、速度或 K1–K6。
- **下一轮 v72（不等确认）**：K-A 后进入 **P0 捕获边界规格**——只读核对真实 LLM 路径从 `RecognitionOutcome` 到页 `Score` 的现有数据与 S1–S4 页层要求，给出“同一快照所需的页号/页身份/稳定事件 id/最终 `LineResult`/校核与未决账目”最小内部契约与不能靠现有字段猜出的缺口；只写规格与只读审计，不改冻结契约/产品、不造 `LineResult`。K-B 实现仍须等 P0 有真实页行输入，K-C 仍须等 P1 的真实 `Verified` 页，不能用候选 Score 反填。
