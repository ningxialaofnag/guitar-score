# Q-02 提案：S5 装配上下文与页级证据生产边界

> **状态：待用户决定，未实现。** 本稿只是把 Q-02 的缺口写成可选择的接口边界；不改 `contracts/`、`Score`、S4 引擎或产品存储。当前 V21-501 `ScoreAssembler` 仍无实现，不能据此宣称 S5 已接。

## 1. 现已核实的缺口

- v19 对 103 份本地检测严格结果清点：`AcceptedPage` 需要的 `RecognitionEvidence` 在生产源码/仓库中 0 份；有 `PageManifest` 的 17 页可无造假构造 `AcceptedPage` 的页数也是 **0**。v18 的 UNCERTAIN 桩审计 JSON 不是 `recognition.evidence/1.0` 证据。
- `AcceptedPage` 只有 `manifest`、`lines: List<LineResult>`、`evidence`；冻结 `Score` 还必填 `score_id`、`score_revision`、`meta`、`source`、`tuning`、`capo`、`ticks_per_quarter`（见 `contracts/idl/Model.kt`）。**没有入口携带这些值，不能默认假设标准调弦/无变调夹/某个标题或随意生成 score_id。**
- `S4VerificationEngine` 一次处理一行并返回 `S4VerificationOutcome`（含 `line`、`violations`、`pendingList`、`ledger`）；其 `toRecognitionEvidence(...)` 产出的是**一行**的 evidence，而 `RecognitionEvidence` 的字段是**页级**（`pageIndex/pageId/sourceHash`）。一页多行时，没有已实现的页级汇总器，不能直接把某一行 evidence 当整页。
- `RecognitionEvidenceBundleBuilder.build(evidence, line, resultJson)` 要求单个 `LineResult` 并生成 `line_fingerprint`；没有多行页的 result.json 或页级 bundle 构建器。`RecognitionBookRunner`/`BookCheckpointStore` 只有内存断点接口，不是证据持久化接口。
- 即使 Q-01 获批并填好 `observations`，**没有 Q-02 的输入/证据边界仍不能合法产 `AcceptedPage`→`Score`**；同样，Q-02 获批也不能修复 D-044 的观测字段缺口。两题应分别决定。

## 2. 建议方案（Q-02A：纯函数边界，优先）

### 2.1 显式装配上下文

给 `ScoreAssembler` 的显式输入增加一个非冻结 JSON 契约的 KMP 参数（建议名，最终由 A0 定）：

```kotlin
data class ScoreAssemblyContext(
    val scoreId: String,
    val scoreRevision: Long,
    val meta: ScoreMeta,
    val source: ScoreSource,
    val tuning: Tuning,
    val capo: Int,
    val ticksPerQuarter: Int,
)
```

- 调用方必须显式给出这些来源事实；**不猜默认值、不从图片标题乱填**。缺失时 S5 应返回阻塞/警告，不造 Score。
- `ScoreAssembler.assembleScore(pages, context)` 仍纯代码、不调模型、不改 `Score` 字段；不把识别调用的 token/cost/call 混进 `Score`。
- 印刷页→排版页的映射不往冻结 `Score` 里加字段；建议由识别装配结果（`AssembledDraft` 的附加可选字段或在 `core/recognition/assemble` 的独立映射对象）带出。具体是否改 `AssembledDraft` 需 A0 在批准后定。`AssembledDraft` 和 `AcceptedPage` 是 KMP 接口类型，不是已盖章的 JSON wire schema。
- `tuning/capo` 只影响实际发声，不改 F-06 六线谱六线约束；`ticks_per_quarter` 需在跨页唯一，无法由观测确定时不得随手设值。

### 2.2 页级证据必须有唯一生产者

建议新增纯函数（未实现）`RecognitionPageFinalizer` / `RecognitionPageEvidenceAssembler`：

1. 输入：一页的冻结 `PageManifest` + 按系统顺序排列的多个 `S4VerificationOutcome` + 实际墙钟/缓存策略版本 + 确定性页结果序列化；
2. 核对页号/页 id/系统 id 一一对应，不能漏行/重行/跨页混入；一行失败不得伪装整页成功；
3. 按系统顺序聚合 `calls`、`violations`、`corrections`、`pendingList`，未知 cost 仍保持 null，不能以 0 冒充；保留旧 `uncertainties` 和 unresolved pending；
4. 由程序计算 `resultJsonSha256` 并组装唯一一份页级 `RecognitionEvidence`，再经新的页级 bundle 函数写 `result.json`、`evidence.json`、`checksums.json`；不拿单行 evidence 顶替整页；
5. 结果只到“证据包/建议稿”，不是 G2 通过或产品自动验收。

### 2.3 持久化/职责建议

- `core/recognition` 只产出纯字节/对象和哈希，不做平台文件 IO。由宿主（`tools/recognition-cli` 或产品识别任务所在层）在**独立的识别工作区**原子写入结果与 `recognition.evidence/1.0` 证据包；不改现有 `Score` 库/既有 OMR 数据。
- 先保留“checkpoint store”的断点职责，不把 `BookCheckpointStore` 当最终证据存储；最终证据包必须是经 `RecognitionEvidenceBundleBuilder` 一类严格校验的不可变文件，带 SHA-256。
- 若产品要求把识别证据入用户库：这是另一个用户数据模型/备份恢复/清理决策，当前不越界；建议先不进 `Score` 库。

## 3. 备选与拒绝理由

| 选项 | 内容 | 问题 |
|---|---|---|
| Q-02A（建议） | 显式 `ScoreAssemblyContext` + 页级 finalizer + 页级 bundle，不改冻结 `Score` | 需新增一个 KMP 上下文参数与页级组装器；实现范围明确、无需假数据 |
| Q-02B | 给 `AcceptedPage` 或 `Score` 塞 tuning/meta/证据字段 | 改冻结/共享类型，波及 UI/库/导出；没有证据前更贵 |
| Q-02C | 继续只用现有 `AcceptedPage`，由调用方把 `Score` 建好再传 | 绕过 `ScoreAssembler`，等于没有装配且把真实逻辑藏到调用方；不可验收 |
| 不做 | 等 V21-203 字段补全再开 S5 | 可以保持零假数据；但 `Score` 仍不可从识别结果产出，用户需明确接受停在这 |

## 4. 待用户决定（Q-02）

- **Q-02a**：是否批准 Q-02A 方向：`ScoreAssembler` 增加显式 `ScoreAssemblyContext`（scoreId/修订/meta/source/tuning/capo/ticksPerQuarter），文档映射作为识别侧附带结果，不改冻结 `Score` 字段？
- **Q-02b**：是否批准增加**页级** `RecognitionPageFinalizer` 与页级证据 bundle 生产（单页多条 LineResult 汇总成一份 `RecognitionEvidence`）；最终证据仅写独立识别工作区，先不进 `Score` 库？
- 若只批准其中一项，另一项仍未决；未批准前不实现 S5、不造 `AcceptedPage`/`RecognitionEvidence`/`Score`。

## 5. 与当前授权的关系

用户已要求“先做不越界部分”，因此本轮只准备本提案、Q-01 草案和 schema 校验夹具；这些是文档/证据，不是接口或契约批准。当前可继续的仍是只读/离线研究，不把 `ScoreAssembler` 写空实现、不用 `scoreId="..."` 占位或默认调弦凑 `AcceptedPage`。D-053 保持未修。
