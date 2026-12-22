# V21-203 / S5 · V21-501：产品整谱上下文与上游候选的内部组合门禁（v69）

日期：2026-12-22。计划出处：[v68 §4 下一项](V21-203-S5-PRODUCT-CONTEXT-v68.md) / [ROUTE-v2.3 §74](ROUTE-v2.3-SYMBOL-DETECTOR.md)。用户 2026-12-22 指示既定计划连续推进，常规口径按契约/国际惯例自行处理，不等确认。

> **状态：纯 KMP 内部组合门禁已落地，仍不接产品。** 新增 `S5ProductCandidateEntry.assemble(score, contextEvidence, verifiedPages, supplements)`，把 v68 已准入的整谱上下文交未改动的 v67 候选桥。整谱上下文缺失/错范围/缺空凭据/调弦冲突/缺声部偏移，或页/关系/补充/未决证据任一不成立，均 `score=null`；全部显式齐备时才产内部候选 Score。**没有调用方接入产品、runner、CLI 或 FailClosed，没有真实模型、整页扫描、准确率、速度或 K1–K6。**

## 1. 本轮实现：先过适配器门，再准进上游候选桥

新增纯 KMP `core/recognition/.../assemble/S5ProductCandidateComposition.kt`：

- `S5ProductCandidateEntry.assemble(score, contextEvidence, verifiedPages, supplements)` 第一层先调用**未改动**的 `S5ProductContextAdapter.adapt`。只要 `admitted=false` 或 `context=null`，就在投影/候选之前停止，返回 `upstream=null` 和只含适配器拒绝的 `S5ScoreCandidateResult(admitted=false, score=null)`。
- 这一步必须独立成门：v68 调弦冲突时 `context` 仍可能是非空对象（只是 `admitted=false`）；若不先拦，后面就可能不是由适配器自己的拒绝来把关。不能把“上下文对象非空”误当“已准入”。
- 通过后才调用**未改动**的 `S5UpstreamCandidateEntry.assemble(context, verifiedPages, supplements)`。页顺序/身份/来源、投影、显式补充、关系、未决项与 v65 的 Phase A/B/C、原 `ScoreSemantics.validate` 仍由 v67/v66/v65 既有门槛负责。
- 返回 `S5ProductCandidateResult(adaptation, upstream, candidate)`；`admitted` 同时要求适配器已准入、`upstream != null`、`upstream.gaps` 为空、`candidate.admitted` 且 `candidate.score != null`；`score` 只有在 `admitted` 为真时才暴露，否则恒 `null`。`rejections` 汇总适配器和上游拒绝，`gaps` 保留 v66/v67 原始缺口（适配器先拒绝时为空）。

本文件只有上述组合入口与结果类型，不重写 v68/v67/v66/v65/v62 任何既有函数，不调用模型，不读盘/时钟/网络，不改冻结 `Score` 或任何旧 `ScoreAssembler`/`FailClosedScoreAssembler` 签名与行为。

## 2. 组合验收：10 条新测试及实测

新增 `S5ProductCandidateCompositionTest` **10 条**，全部用已有的显式合成 `Score`、已核页包、显式补充和上下文：

1. 整谱适配准入 + 已核页 + 显式补充齐全 → 产出内部候选 Score（`note_id=s5:p0:s0:e:n1`），结果确定、可重复；
2. `score=null` → `missing_context`，不进上游，`score=null`；
3. `RECOGNITION_PAGE_CACHE`/`UNKNOWN` 范围 → `unsupported_product_state_scope`，不进上游；
4. 9 类空集合凭据逐项缺失 → 对应字段 `empty_collection_unproven`，不进上游；
5. 非标 Score 配“未标”依据造成**适配器独有** `product_score_tuning_conflict`，即使 `context` 非空也绝不进上游；
6. 缺按声部书写→发声偏移 → `missing_or_unproven_context`，不按 capo/声部名猜；
7. 空/缺已核页、页序从 1 开始 → `verified_pages_required`/`missing_verified_pages`/`page_order_gap_or_duplicate`，`score=null`；
8. 缺成对 tie 或 slur 证据（`null` 与显式空表区分）→ `missing_host_tie_evidence`/`missing_host_slur_evidence`；
9. 页和上下文都齐但补充为 `null` → `missing_host_supplements`，不降低上下文门禁本来通过的事实；
10. 页来源有未决 `PendingItem` → 保留原 `p1`，`unresolved_items_present`，即使显式凑齐其他字段仍不出 Score。

**实测**（JDK 21、`ANDROID_HOME=/Users/kevin/Library/Android/sdk`）：

```text
./gradlew :core:recognition:jvmTest :tools:recognition-cli:test \
  :core:recognition:compileKotlinIosArm64 \
  :core:recognition:compileKotlinIosSimulatorArm64 \
  :core:recognition:compileAndroidMain checkCoreDependencies \
  --rerun-tasks --console=plain
```

- `:core:recognition:jvmTest`：**25 套件 / 311 测试 / 0 失败 / 0 error / 0 skipped**（v68 为 24/301，+10）；
- `:tools:recognition-cli:test`：**7 套件 / 26 测试 / 0 失败 / 0 error / 0 skipped**（既有，无 CLI 改动）；
- `compileKotlinIosArm64`、`compileKotlinIosSimulatorArm64`、`compileAndroidMain`、根 `checkCoreDependencies` 通过；
- **未跑 native/Android 测试**（既有 D-090：JVM-only `.format` 未修），不宣称三端测试通过；只宣称 iOS arm64/iOS 模拟器 arm64/Android main 编译通过。
- 全部输入都是合成显式证据；内部候选不是产品 `AcceptedPage`、不是产品证据包、不是实际识别结果或准确率。

## 3. 只读列出现在产品真正调用时需要的宿主持有值与时点

### 3.1 当前产品可观察到的真实节点（只读，不改）

| 节点 | 真实行为 | 对 v69 调用的意义 |
|---|---|---|
| 识别页生成 | `LlmOmrAdapter.toProofreadingPage` 把结果解析成页 `Score` 并补 `OMR` 来源/原图 `RawAsset`（`LlmOmrAdapter.kt:30–43`）；`recognizePickedFile` 返回单页 `ProofreadingModel`（`OmrProofreading.kt:4241`），其 `score` 是校对页（`:78`） | 这是**原页内存态**，不是整本；单页识别行不能直接充当整本 18 项上下文 |
| 队列完成一页 | `App.kt:1472` 的 `runQueueJob` 拿到 `model` 后，把该页写为 `rqp-` MusicXML（`:1504`，`UserLibrary.kt:96–100`），全部页到齐再 `finalizeBookIfComplete`（`:1508`） | 写入前只在瞬时有单页 `model.score`；整本化发生在读完各页缓存之后，没有把“同版本已核页包+整谱”留在产品状态 |
| 页缓存回读 | `UserLibrary.readRecognitionPage` 读 `rqp-` 字节并经 `parse` 回读（`UserLibrary.kt:103–106`）；v68 已证回读固定 `IMPORT/MUSICXML/raw_assets=[]/revision_history=[]` | 不能把回读页或由它合并的整本当原 OMR 来源证据（D-093，未修） |
| 整本重组/保存 | `OmrBookPersistence.kt:23–36` 逐页 `readRecognitionPage` → `OmrBookMerger.merge` → `MusicXmlWriter.write(published)` → `library.importScore`；`OmrBookMerger` 是纯数据合并（`OmrBookMerger.kt:33`） | 合并后的整本 `Score` 只在函数内临时存在，且输入是已回读页；输出经 MusicXML 再入曲库，不能绕 D-093 |
| 校对保存 | `App.kt:2075–2143` 先 `writeRecognitionPage(savedModel.score)`，再尝试 `finalizeBookIfComplete(...rebuild=true)` | 可用的是单页校对稿；保存时先序列化/回读，整本并非“原内存 OMR 证据” |

**结论**：产品当前没有可直接获得“整谱上下文 + 同版本已核页包 + 显式补充”四件套的调用点；本轮不接产品，也不把 MusicXML 回读结果伪装成原始证据。

### 3.2 调用 `S5ProductCandidateEntry.assemble` 时宿主必须另外持有/提供的值

| 宿主持有/提供的输入 | 必须在什么时点取得 | 当前产品状态（只读） |
|---|---|---|
| `score`: 当前完整曲目的内存 `Score` | 整本页到齐并冻结后、任何 MusicXML 落盘回读之前；或由证据保全的表示读取 | 现有整本由 `rqp-` 回读合并后立即序列化，**没有合格的整本内存点**；回读会触发 D-093 原 Phase A 拒绝 |
| `contextEvidence.stateScope=WHOLE_SCORE` | 调用点显式声明整本范围；`rqp-` 页缓存或未知范围不能自行升级 | 当前只有页校对/页缓存对象，`WHOLE_SCORE` 无产品调用方声明 |
| `tuningBasis`: `NotMarkedInVerifiedScore` 或 `Declared(完整快照)` | 已核整本谱的记谱事实确定后、适配器调用前；按用户裁定“未标非标即标准，标了按标注”取值，并与 `Score.tuning` 一致 | 需宿主明确知道“来源谱面是否标了非标”；当前页/整本对象本身没有“未标”凭据，不能凭默认快照猜测 |
| `writtenToSoundingSemitonesByPart`: part_id→半音偏移 | 声部/乐器语义确定后、候选装配前；每声部显式给 | 冻结 `Score` 无此字段；现有产品只在 `Score`/capo/声部名上有信息，**不足以推出偏移**；不得从古典吉他惯例或 capo 推 −12 |
| 9 类空集合各自 `emptyCollectionAttestations` | 整本快照冻结时，对每个实际为空的 `Score` 集合单独给非空凭据（非空项无需空凭据） | 当前产品没有携带“已核显式没有”的逐集合证明；持久化还会丢修订历史，故不能以空列表代替证明 |
| `verifiedPages`: 原顺序 0..n−1 的已核页包列表，含 manifest/result/evidence 和哈希 | 每页 finalizer 与独立 bundle verifier 已通过后到整本候选装配前；须属于同一整本快照 | 产品当前保留的是页 `Score`/MusicXML，不是 `PageBundleVerificationResult.Verified` 列表；纯 KMP 页层与 verifier 尚无产品调用点 |
| `supplements` 的 measure 部分：各小节 `durationQuarters` 与 `voices` 绑定 | 读取 v66 缺口后、候选前，按页/系统/小节地址供值；缺一小节仍阻塞 | 产品没有 S5 的逐小节已核名义时值/`S5VoiceBinding` 表单；不能把 `Score` 反填当独立上游证据 |
| `supplements` 的 event 部分：每事件 `voice`、`accidentalDisplay`、完整 `S5EventPropertyEvidence` | 同上；按页/系统/本地事件 id 逐项供值；来源已有事实不得被宿主覆盖 | 现有页数据缺多处 S5 必填语义（v66 已列），产品也没有这些显式证据对象 |
| `supplements.ties`/`slurs`: 显式成对关系或显式空列表 | 投影到事件后、候选前；`null` 是缺证据而非无关系 | 页 DTO 只有逐端布尔值，产品没有成组 tie/slur 证据；不能自动配对或造组号 |
| `supplements.unresolvedItems`: 最终未决列表；若合并后为空要非空凭据 | 页来源 uncertainties/pending/violations 已保留并与宿主未决合并后、候选前 | 产品当前没有把页级未决按 v67 形式聚合；任何真实未决必须阻断，不能清空来求通过 |
| 同快照约束：整本 `score_id/score_revision` 与页包集合属于同一版本 | 调用时由宿主绑定并保证；v69 接口没有快照 token，也不会自己核验这层关联 | 产品尚无不可变整本快照标识/绑定；这是接线前必须补的宿主义务，不是 v69 自动保证 |

以上是**调用所需值与取得时点**的只读清单，不新增产品 API 或契约。当前最直接的缺口是：整本原证据内存点、已核页包、逐项宿主补充/空凭据以及同快照绑定都不在产品路径中。

## 4. 独立证据、边界与下一轮

- [v69 独立证据](evidence/route-detector-2026-12-22-v69-s5-product-candidate-composition/README.md) 的只读脚本 `audit_s5_product_candidate_v69.py` 核对：组合文件纯 KMP、消费冻结 `Score`、调用 v68/v67 既有入口、适配器守卫在上游调用之前、`score` 受 `admitted` 门禁、无产品/CLI 调用方；JUnit 新套件 10 条与总数 25/311、CLI 7/26；2 个新文件与 22 个既有 S5/冻结/产品文件的 SHA-256 未变；5 处产品锚点仍存在。报告 SHA-256 `c228805721533e8fd12f1779cd27ba74b8e5fc441bce1bdd2aa857d20c3757d5`；从仓库根与 `/tmp` 运行 stdout 逐字节相同。
- **新登记问题**：本轮无新 D。D-090（native/Android 测试未跑）、D-092（带和弦严格 schema 缺陷）、D-093（MusicXML 回读丢来源证据）保持未修；D-046–D-093 未在后续统一修复阶段前逐项修。
- **未做**：未接产品/runner/CLI/FailClosed，未改页 finalizer/bundle/verifier/S4/模型/阈值/契约/存储，未造真实 `AcceptedPage`/证据包/整本真实候选，未跑真实识别/扫描、准确率、速度或 K1–K6。
- **下一轮 v70（不等确认）**：基于本节清单，只读核对真实识别输出/页校对态/`rqp-` 缓存/整本重组各节点能直接供出哪些宿主值、哪些必须另产证据；给出“不绕 D-093、不改冻结契约”的最小接线前置清单与可先实现的纯 KMP 适配点。仅做未越界的准备，不等用户确认；仍不把回的 MusicXML 冒充 OMR 来源。
