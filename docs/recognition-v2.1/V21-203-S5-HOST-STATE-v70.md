# V21-203 / S5 · V21-501：真实识别与宿主状态只读盘点（v70）

日期：2026-12-22。计划出处：[v69 §4 下一项](V21-203-S5-PRODUCT-CANDIDATE-v69.md) / [ROUTE-v2.3 §75](ROUTE-v2.3-SYMBOL-DETECTOR.md)。按既定计划继续，不等确认。

> **状态：只读盘点，未改 KMP、契约、产品、模型或存储，未接产品。** 本轮把 v69 所需的四件输入（整谱 `Score`、显式 `contextEvidence`、已核页 `verifiedPages`、显式 `supplements`）逐节点对回真实识别输出与产品状态。结论是：**当前没有一处能完整供出四件套；可完整交给 v69 的整谱快照为 0、verified 页为 0、独立 supplements 为 0。** 另在真实入口的页级来源元数据中发现并登记 **D-094（未修）**。

## 1. 六个现有节点分别持有什么

| 节点 | 可直接取得 | 不能直接充当 S5/v69 输入 |
|---|---|---|
| `RecognitionOutcome`（`LlmRecognitionEngine.recognize` 后、`LlmOmrAdapter` 前） | `status/message`、`initialAttributes`、`DraftMeasure[]`（含 bbox 与 `DraftEvent[]`）、`uncertainties`、`validation`、`musicXml`、`changes`、`traces`、`snapshots`；ACCEPTED 分支已验证 `validation.passed`、未再改动、`uncertainties` 空 | 没有 `Score`；没有 `LineResult`、`PageManifest`、`RecognitionPageResult`、`RecognitionEvidence`、`AcceptedPage`、`PageBundleVerificationResult.Verified`；没有按页/系统的结果与稳定局部事件 id；`DraftEvent` 也没有临时记号、附点、和弦/符梁组、指法、复核状态等字段 |
| `ProofreadingModel` / `RecognitionProofreadingPage` / `OmrPageResult`（`recognizePickedFile` 后） | 单页 `proof.page.score`（由模型 MusicXML 解析，`mx-<hash>`）、`recognized_notes`、`warnings`、`quality`、`elapsedMs`、`issues`、`decoded`、`pageIndex/pageCount`、`autoRepair`；内存中 `Score.source` 被改写成 `OMR/IMAGE` + 一个 ORIGINAL `RawAsset` | 只是**单页校对态**，不是整本；`OmrPageResult` 是校对显示 DTO，不是已验证页；没有 `verifiedPages`、页四文件包、宿主 context 凭据或 supplements。`recognized_notes.confidence=1.0`、`quality=PageQuality(1.0, …)` 是写死的展示值，不是真实置信度/质量证据 |
| `QueuedProofreading`（识别队列） | 与页校对态相同的 `proof`/`issues`/`elapsedMs`/`quality`/`autoRepair`，有意去掉解码图；仅本次进程内存中的逐页结果 | 单队列项不是整本；无整本快照、无证据包、无 attestations/supplements；重启不保留 |
| `rqp-` 页缓存回读（`UserLibrary.readRecognitionPage`） | 用 `MusicXmlWriter` 写出的单页 MusicXML 回读出的 `Score`；`rqp-<原谱 id>-<页号>`、保存的 revision/capo/tuning、由解析器重建的 measure/event | 回读固定 `IMPORT/MUSICXML`、`raw_assets=[]`、`revision_history=[]`（D-093）；是页缓存 Score，不是 `Verified` 页；无整本范围、宿主凭据或 supplements |
| `OmrBookMerger.merge` 的临时整本 | 把 `rqp-` 回读页合并成 `mx-book-<原谱 id>`；页偏移/前缀重写、`raw_assets` 拼接、`revision_history` 拼接，随后立即 `MusicXmlWriter.write` + `importScore` 落库 | 输入页在合并前已过 MusicXML 回读，来源/资产/历史已丢；`merge` 还做页偏移、音符/弧线归一化；没有 `Verified` 页列表、整本快照 token、宿主凭据与 supplements |
| 落库后整本 `library.readScore(mx-book-*)` | 可解析回稳定的整本 `Score`（id/revision/meta/小节等），供现有看谱、校对、曲库功能使用 | 写回/再读仍是 `IMPORT/MUSICXML`、空 `raw_assets`、空 `revision_history`；不能绕过 D-093 当 S5 来源 |

只读代码锚点见 [v70 机器证据](evidence/route-detector-2026-12-22-v70-s5-host-state-inventory/s5-host-state-v70-audit.json) 的 `host_nodes` 与 `source_anchors`。`RecognitionOutcome` 的十个字段、`ProofreadingModel`/`QueuedProofreading` 的构造字段、`OmrPageResult` 的九个字段已由脚本按源码重读并断言。

## 2. 逐项对回 v69 的交接输入

| v69 输入 | 真实识别/页校对态 | `rqp-` / 整本节点 | 结论 |
|---|---|---|---|
| `score: Score?`（带 OMR 来源的整谱） | 只有单页 `ProofreadingModel.score` 或队列页；ACCEPTED 的 `RecognitionOutcome` 还没有 `Score` | 缓存/整本均为 `IMPORT/MUSICXML`，空 raw_assets/历史（D-093） | **0 个可用整谱快照**；页态不能冒充整本，回读不能冒充 OMR 来源 |
| `contextEvidence: S5ProductContextEvidence` | 不存在：没有 `stateScope`、定弦依据、声部书写→发声偏移、九类空集合 attestation | 同样不存在；Score 的默认值/空列表不等于已核凭据 | **0 套** |
| `verifiedPages: List<PageBundleVerificationResult.Verified>?` | 不存在：没有 `LineResult`/`PageManifest`/页结果/页证据，`OmrPageResult` 不是 `Verified` | 缓存只是 MusicXML 页；整本只是合并 Score；都没有页包 | **0 个 Verified 页** |
| `supplements: S5UpstreamSupplements?` | 没有独立证据对象；`DraftEvent` 有 voice/staff/onset/duration/grace/tie/slur 标记等部分草稿事实，但没有稳定事件 id 或 v66 投影地址，且不能替换源事实 | 产品 Score 有目标模型字段，但拿它去填 v67 supplements 是循环取证，不允许 | **0 套** |
| 同快照绑定（v69 明确由宿主保证） | 无快照 id；页态是临时单页 | 缓存页 id 会被重写；合并自行设 id/revision，没有不可变 capture id | **0 个绑定** |

ACCEPTED 的 `RecognitionOutcome` 虽然可保证未决 uncertainties 为空，但它未被 `ProofreadingModel`/队列/缓存保留；转换成 `Score` 后也没有把页 pending/violations/页 manifest 等证据留下来。不能从“模型这一页通过了它的内部验证”推出“已满足 S5 的页证据与整谱提交流程”。

## 3. 整谱 18 项上下文：有值不等于可用

v68 的 18 项 context 中，**16 项**的结构值可直接从当前 `Score` 取：`score_id`、`score_revision`、`meta`、`source`、`revision_history`、`capo`、`ticks_per_quarter`、`parts`、`playback_map`、`slurs`、`tempo_map`、`key_signatures`、`time_signatures`、`rehearsal_marks`、`unparsed_nodes`、`harmonies`。另外两项必须由宿主在 Score 之外明示：

- `tuning`：实际上取 `NotMarkedInVerifiedScore`（未标非标→标准）或 `Declared(完整快照)`；标准默认值本身不证明“谱面未标”；当前产品没有这份宿主依据。
- `writtenToSoundingSemitonesByPart`：当前 `Score` 无此字段，产品只持有 `Score`/capo/声部名，不能推出 −12 或 0。

此外九类空集合各需独立凭据（非空项不需要）：`revision_history`、`playback_map`、`slurs`、`tempo_map`、`key_signatures`、`time_signatures`、`rehearsal_marks`、`unparsed_nodes`、`harmonies`。产品当前没有携带这些“已核验为空”的凭据；空列表来自解析器/默认值，不等于已证没有。加上 `stateScope=WHOLE_SCORE` 也无人声明，因此**当前可直接交给 v69 的 context 为 0 套**，不是把 Score 16 个字段抄过去就通过。

## 4. supplements 与原件来源的可用程度

- 小节名义时值、measure voice↔part/staff/voiceIndex 的**独立**绑定、每个事件的完整属性表，当前产品没有按 v66 地址供给的显式对象；`DraftEvent` 只有部分草稿字段。用目标 `Score` 回填等于拿输出当输入证据。
- tie/slur：`DraftEvent` 只有 `tieStart/tieStop`、`slurStart/slurStop` 数字，不是成对 `S5TieEvidence`/`S5SlurEvidence`，也没有与 v66 页局部事件 id 的对应。
- 未决：ACCEPTED 分支的 uncertainties 为空，但产品没保留页与 outcome 的 pending/violations，也没有将宿主未决合并后为空所要求的已核凭据。

## 5. 新登记 D-094（未修）：多页 PDF 的每页 RawAsset 用了整份文件哈希

真实入口在 [OmrProofreading.kt:4289](</Users/kevin/看谱软件/guitar-score/ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt#L4289>) 算：

```text
assetSha = sha256Hex(file.bytes)
```

然后 [LlmOmrAdapter.kt:38–41](</Users/kevin/看谱软件/guitar-score/ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/LlmOmrAdapter.kt#L38-L41>) 给该页 Score 写 `RawAsset`：`asset_id="page-<page.page_id>"`、`kind=ORIGINAL`、`file_ref=page.page_id`，但 `sha256=assetSha`（整份选中文件的字节哈希），`width_px`/`height_px` 是这一页解码图的尺寸。对多页 PDF，各页原始图是分别栅格化的页图，却共用整个 PDF 文件的哈希，`file_ref` 又写成页 id；而 [S5ScoreContext.kt:173–183](</Users/kevin/看谱软件/guitar-score/core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/S5ScoreContext.kt#L173-L183>) 的 Phase A 只检查 64 位小写 hex 和正宽高，不验证哈希内容身份，所以这个 `RawAsset` 形状能过但**不能证明哈希对应这一页原始图**。

单图没有多页共用同一哈希的歧义；单页 PDF 只有一个页，但若要求哈希精确对应栅格页图像字节，它仍是整份 PDF 文件哈希而不是页图像哈希。现有看谱、校对、曲库功能不依赖这个哈希，不能据此说现有功能坏了。只登记未修，不改产品/契约。它和 D-093 不同：D-093 是落盘回读丢了来源；D-094 是仍带 OMR 来源的内存页对象里，页资产哈希不是页图像内容哈希。

## 6. 最小接线前置清单（不改冻结契约、不绕 D-093）

1. **P0 · 先留下真实页行与页身份**：在 `LlmOmrAdapter` 把 `RecognitionOutcome` 压成页 `Score` 之前，留下每系统最终接受的 `LineResult`、页号/页 id/源哈希/预处理版本/manifest 及 S3 规则、S4 校核、未决账目。当前 LLM 路径 `RecognitionOutcome` 无这些字段。
2. **P1 · 过既有页 finalizer/bundle/verifier**：把 P0 的线结果喂现有页层，产出并独立核验四文件页证据包，保留 `PageBundleVerificationResult.Verified` 的有序列表。产品当前没有对页层 finalizer/bundle 的调用。
3. **P2 · 固定一个整本原证据快照**：在定义好的整本时点，保留整谱 `Score` 与它的 OMR 来源/原图资产/修订历史，不能经 MusicXML 往返；或另存来源证据并显式重新绑定。必须解决 D-093 与 D-094；不得把 `IMPORT` 静默改回 `OMR`。
4. **P3 · 宿主明示 evidence**：给出 `stateScope=WHOLE_SCORE`、按实际谱面取定弦依据、每个声部的书写→发声半音偏移、九类空集合各自凭据及适用时的未决空凭据；不设 −12/0/480 等默认，不清空真实未决。
5. **P4 · 由来源事实生成 supplements**：按 v66 的页/系统/小节/事件地址，用独立页/来源证据填小节时值、voice 绑定、事件属性、成对 tie/slur、最终未决；缺失、Missing、冲突保持阻塞，不能从候选 Score 反填。
6. **P5 · 同快照绑定后只调一次 v69**：用不可变快照把整谱 `score_id/score_revision` 与有序页包 identity/manifest/result/evidence 哈希绑在一起；调 `S5ProductCandidateEntry.assemble`，任一不成立均 `score=null`。v69 当前没有 snapshot 参数，这是宿主义务。

## 7. 可先实现的纯 KMP 适配点

- **K-A（下一轮首选）同快照交接绑定守卫**：v69 自己已说明同快照由宿主保证但签名没有 token；可先做纯 KMP 内部类型/检查，输入显式快照 id、整谱 id/revision 与有序页 identity/哈希，只让一致的 `Verified` 页包通过，缺失/重复/乱序/错配均拒绝。不改 v69 既有入参和门禁行为，不改产品/契约；用合成 `Score` + `Verified` 页测试。
- **K-B** `RecognitionOutcome`→页行捕获适配：当前没有 `LineResult`/页 id 稳定事件，先做只会把草稿猜成证据；要等 P0 的真实页行与契约接口。
- **K-C** `Verified` 页→v67 supplements 构造器：要等 P1 的真实 `Verified` 页和 v66 投影地址；只能搬运已核来源事实，不能读回目标 Score。

本轮不实现 K-A/K-B/K-C，因为计划项是只读盘点；K-A 已列下一轮首选。

## 8. 验证、边界与下一轮

- 本轮证据：[v70 README](evidence/route-detector-2026-12-22-v70-s5-host-state-inventory/README.md) 与 `audit_s5_host_state_v70.py`。脚本从源码重读六个节点、v69 四个参数+snapshot 缺口、18 项 context、九个空凭据、v68/v67 锚点，并断言产品/CLI 对 `S5ProductCandidateEntry`、`S5ProductContextAdapter`、`S5UpstreamCandidateEntry` 及产品对页 finalizer/bundle 的调用均为 **0**；核对 22 个源文件与冻结契约的 SHA-256 未变，v69 报告/审计/脚本三哈希未变。
- 两个不同工作目录运行脚本，stdout 逐字节一致并等于已存审计 JSON。**本轮未改/新增 KMP 或产品代码、未执行单元测试任务、新增 KMP 测试 0**；提交门 G0 另做 KMP 目标编译与边界/规模等检查（不代表单测），不把 v69 的 25 套件/311 条或三端编译当本轮新执行。
- **新登记 D-094（未修）**；D-093、D-092、D-090 及 D-046–D-094 中其余问题仍按台账保持未修。未联网、未调模型、未写真实识别结果、未实现产品接线；不宣称真实识别准确率、速度或 K1–K6。
- **下一轮 v71（不等确认）**：按 §7 实现 **K-A 同快照交接绑定守卫**（纯 KMP，内部合成测试，不改冻结契约/不接产品），并证明缺快照、错页 id/哈希、乱序重复或整谱 revision 不一致时不出候选，全部一致时才交既有 v69 组合门禁。真实页行捕获、页包持久化与产品接入仍按 P0–P5 留待后续，不急绕 D-093/D-094。
