# V21-203 · S5/Q-02 输入就绪与页级证据边界只读审计（v50）

日期：2026-12-22。计划出处：[ROUTE-v2.3](ROUTE-v2.3-SYMBOL-DETECTOR.md) §56 / [实施计划](IMPLEMENTATION-PLAN.md) V21-203 v49 的下一项（S5/Q-02 只读输入调研）。本轮只读核对 **Q-01 落地、v45 首个 observations producer 之后**当前真实能交给 S5 的输入、冻结 `Score` 字段与 `RecognitionEvidence` 页级生产边界；**不改 KMP/契约/S5 实现/阈值/producer/模型/产品，不造 AcceptedPage / Score / MusicXML / RecognitionEvidence / 证据包，不接真实模型。** Q-02 仍是待用户决定项，Q-06 仍未决。

## 1. 交付与输入

- 审计脚本：[audit_s5_q02_readiness_v50.py](evidence/route-detector-2026-12-22-v50-s5-q02-readiness/audit_s5_q02_readiness_v50.py)；机器结果：[s5-q02-readiness-v50.json](evidence/route-detector-2026-12-22-v50-s5-q02-readiness/s5-q02-readiness-v50.json)，SHA-256 `17086e7184dfc500e097eaca42582d45fa347052236c0635b8b86dcc6b13c30a`；摘要见 [README](evidence/route-detector-2026-12-22-v50-s5-q02-readiness/README.md)。
- 新放入证据目录的 `inputs/v45-p001/p001-s01..04.json` 是 **v45 真实输出的逐字节研究快照**：四个文件 SHA-256 与已提交 `real-run-summary.json` 的 `result_sha256` 逐个一致，且 `crop_sha256` 与已提交 v18 的 `p001` S1 manifest 四系统逐项一致（4/4）。它们是此前已见《彝族舞曲》p001 的 1.1 更新，不是新数据/新盲测/准确率，也不构成第二套结果。
- 源码/契约读取：`RecognitionServices.kt`、`RecognitionContracts.kt`、`RecognitionEvidenceJson.kt`、`RecognitionBookRunner.kt`、`S4VerificationTypes.kt`、`contracts/idl/Model.kt`、`recognition-evidence.schema.json`、v19 审计 JSON、v37 Q-02 提案和 v45 摘要；脚本对关键字段/实现空缺/校验条件做静态断言，所有输入相对路径/字节/哈希和源码行号在 JSON `inputs`、`implementations_and_evidence` 中。

## 2. Q-02A 的 `ScoreAssemblyContext` 覆盖了多少 `Score` 必填字段

本轮用脚本实际解析冻结 `Score` 与 v37 提案代码块中的 `ScoreAssemblyContext` 字段，不凭印象计数：

- 冻结 `Score` 共 **19** 个字段，其中 **18 必填**、`harmonies` 有默认空列表（可选容量，不等于 harmony 已识别）。
- 提案 `ScoreAssemblyContext` 共 **7** 字段：`scoreId/scoreRevision/meta/source/tuning/capo/ticksPerQuarter`，映射覆盖 `score_id/score_revision/meta/source/tuning/capo/ticks_per_quarter` **7/18 个必填字段**。
- **未覆盖 11 个必填字段**，分三类：

| 类别 | 数量 | 字段 | 说明 |
|---|---:|---|---|
| 契约常量/政策需写明 | 1 | `version` | 数据模型 semver 不是识别事实；需明确由契约常量/装配层固定，不能作为识别结果猜 |
| 依赖真实乐谱语义，当前被占位阻断 | 4 | `measures`、`slurs`、`key_signatures`、`time_signatures` | 需真实小节/时值/声部/拍号调号/全局 slur 身份与跨页装配；当前每系统单个合成桶、节奏/连线全 null |
| 无真实来源或未定政策（Q-02A 上下文未包含） | 6 | `parts`、`playback_map`、`tempo_map`、`rehearsal_marks`、`revision_history`、`unparsed_nodes` | `parts` 需 `Part(part_id,name,instrument,staff_count)`，无来源也无批准的默认单古典吉他声部；其余反复/跳转/速度/排练文字/初始修订历史/未知节点保留均无来源或政策；现有字段/文本为空不能当“确定没有” |

**新暴露的 Q-02 设计缺项**：

1. `parts` 没有列入提案上下文，`AcceptedPage`/`LineResult` 也没有声部名/乐器/谱表数。若要产 `Score`，必须用户批准“把 `parts` 加入显式上下文”或明确给出可校验的固定推导规则，不能由助手默认猜。
2. `Score` 的 `pitch_midi` 是**发声音高**，当前 1.1 仅给书写 `step/alter/octave`（G2 谱号等占位）；书写音到发声音的八度/调弦/变调夹换算规则没有在 Q-02A 边界里明确，需要专门定义/测试，不能把书写音直接当发声音。
3. `version`、`revision_history`、`unparsed_nodes` 的初始政策未写；`playback_map/tempo_map/rehearsal_marks` 也无上游真实结构。页级证据 finalizer 只汇总审计账，**不会补齐这些乐谱语义**；若未定，S5 只能保持阻塞而不能用默认值造 `Score`。

## 3. 当前 v45 p001 真实 1.1 输入的实际形状

四份快照全部严格按 v45 已记录哈希核对，汇总如下（**与 v19 的 103 份历史结果不混加；p001 是 v13 已见页的更新**）：

| 项目 | p001 四系统结果 |
|---|---:|
| LineResult 1.1 / 事件 / uncertainties | 4 / 266 / 16 |
| observations（全部 accidental，event_ids 全部存在） | 5（2/2/1/0） |
| 每行 measures 数 / 小节 number | 各 1 / 全 0 |
| measure attributes null / barline_end=unknown | 4 / 4；attributes 全 null |
| duration/type/onset/tie/slur/tuplet/notehead/finger_left/right/tech 为 null | 各 **266/266** |
| kind=note / rest=false / grace=false / dots=0 | 266/266；voice 全 `unspecified`、staff 全 1 |
| 顶层 clef/key/time | 均占位 G2 / fifths=0,mode=null / 4-4；4/4 行均带 `key_time_clef_placeholders_not_claims` 与 `milestone_pitch_only` 警告 |
| texts / unknown_symbols | 各 0 |

所以：**v45 只把 5 条 accidental observations 加到旧音高研究结果上，没有新增真实小节、时值、声部、休止、反复/速度/拍号/调号语义，也没有把 5 个观察当 Score 事实。** 它不解除 v19 的 D-053，也不能充当 S5 的“真实乐谱输入”。

## 4. 页级证据与装配实现仍缺什么（当前源码实测）

| 检查 | 结果 |
|---|---|
| `ScoreAssembler` 生产实现 | **0**；生产源码仅 `RecognitionServices.kt:109–110` 的接口声明，仍只 `assembleScore(pages: List<AcceptedPage>): AssembledDraft`，无 context 参数 |
| `RecognitionPageFinalizer` / 页级 finalizer 符号 | core/recognition 与 tools/recognition-cli 源码搜索 **0 命中**，无实现 |
| `AcceptedPage` | 必填 `manifest/lines/evidence`；`AssembledDraft` 的 `score` 可为 null 并带 pending/warnings/evidence |
| 真 `recognition.evidence/1.0` JSON 文档（evidence 树） | **0 份**；v19 17 个 manifest 页/69 声明系统/68 行中 16 页与 manifest 齐全，但可诚实构造 AcceptedPage 仍 **0**；v45 p001 四行与 manifest 4/4 匹配，也只多 4 份 LineResult 1.1，仍无页证据 |
| `S4VerificationOutcome.toRecognitionEvidence` | 每个**单行** outcome 各生成一个带 `manifest.pageIndex/pageId/sourceHash` 的**页形状** evidence，只含该行 ledger；一页多行不能直接当整页一份 evidence |
| `RecognitionEvidenceBundleBuilder.build` | 只接受 `RecognitionEvidence` + **单个 `LineResult`** + 可选 `resultJson`，并计算单行 `lineResultFingerprint(line)`；无多行 overload；本仓库 core main 也无 `LineResult` 的规范 JSON 编码器 |
| `PageRecognitionArtifact` / `RecognitionBookRunner` | `PageRecognitionArtifact` 保存 `resultJson` 与 `evidence`，**无 `lines`**；runner 仅核对 artifact 的 pageIndex/pageId 与 evidence.pageIndex，未核对 evidence 的 pageId/source/preprocess/resultJsonSha256（见下 D-088） |

因此 Q-02 至少还要明确页级输入输出契约：**页 result JSON 的规范序列化及页级指纹、每页恰一份 `RecognitionEvidence` 的聚合规则、每系统顺序/覆盖/绑定验收、页级 bundle 构建**。现有 `RecognitionEvidence` 字段是页级，但当前唯一生产器仍是“一行一份”，不能拿来充数。

## 5. Q-02 决策单补充（仍待用户决定）

原 [Q-02 提案](proposals/Q-02-S5-BOUNDARY-PROPOSAL.md) 仍为待批准：Q-02A 显式上下文 + 页级 finalizer/bundle，不改冻结 `Score`、不猜默认值、先写独立证据工作区。本轮只读使批准前需要补清的边界更具体：

| 编号 | 需用户决定/补明的事项 | 不改的后果 |
|---|---|---|
| Q-02-G1 | 是否批准 **context 再加 `parts`**（或明确批准一种声部推导规则）；`version`、初始 `revision_history` 的固定政策；书写音→发声音的换算约定 | 不补则 `Score` 的必填 `parts`/发声音高等无法诚实构造，不能宣称 S5 可产 `Score` |
| Q-02-G2 | `playback_map/tempo_map/rehearsal_marks/unparsed_nodes` 由哪一层/哪张卡产出，缺失时 S5 应阻塞留 pending 而非补空 | 否则只能默认/编造，违约；页级证据也不能让它们变真 |
| Q-02-G3 | 是否批准 Q-02B 页级 finalizer + 页级 bundle；页 result JSON 规范形状/页级指向/哈希规则由 A0 在批准后定义，并必须支持多系统、observations 与一条 result↔evidence 绑定 | 一行一份页形状 evidence + 单行 bundle 不能合法产 `AcceptedPage`；S5 保持未实现 |
| Q-02-G4 | 接受还是另定 D-088 的处理顺序：`RecognitionBookRunner` 证据身份/哈希校验缺口；任何页 finalizer/AcceptedPage 入口必须先自行重验，不把 runner 当已验收校验器 | 仍不接产品/不写真实证据；但接入时要先补或绕开该校验缺口（按台账另修，不本轮顺手改） |

**建议**：保留 Q-02A 方向、但把 `parts` 等补进显式上下文或政策，并坚持“真实小节/节奏/声部/元信息缺失就阻塞”；批准页级 finalizer/bundle 时只解决证据页身份与聚合，不把 S5 完成误写成已可产可演奏 Score。Q-06（S4 误报/子例守卫）仍未决，本轮不改变原建议。

## 6. 新登记 D-088（未修）

`RecognitionBookRunner.kt:155–161` 只校验 `artifact.pageIndex/pageId` 等于请求与 `artifact.evidence.pageIndex`；未校验 evidence 的 `pageId`、`sourceHash/preprocessVersion` 与 manifest 绑定、`evidence.resultJsonSha256 == sha256(artifact.resultJson)`、result JSON 能否解码为 lines/evidence，或 manifest 每系统恰一次。`PageRecognitionArtifact` init（`:25–37`）仅查 resultJson 非空/费用/耗时，且无 `lines`。既有错页测试（`RecognitionEvidenceCacheTest.kt:419–433`）把 artifact.pageId 与 evidence.pageId 一起设为 p999，先被 artifact 守卫拦住，未覆盖“artifact 页正确但 evidence 页/哈希不匹配”。

影响：该内存研究 runner 可能将证据身份/哈希与结果不一致的页记入 completed；**本轮未发现真实存储被写坏，也未修改/修复任何 runner 代码、门禁或产品**。已在 [docs/DEFECTS.md](../DEFECTS.md) 末尾登记 **D-088（未修）**。Q-02 的 finalizer/接受页入口验收必须把上述身份、顺序、crop 与结果/证据配对作为负例测试；按铁律后续统一按台账处理。

## 7. 结论、边界与下一项

- 本轮新事实：`ScoreAssemblyContext` 7/18 必填覆盖；`parts` 等 11 个未覆盖字段分类；v45 1.1 快照仅为 5 observations 增量、266 个事件节奏/拍号等仍占位；0 个 ScoreAssembler/页 finalizer 实现、0 份真实 evidence、0 个 AcceptedPage；页级生产/哈希/校验缺口明确；新登记 **D-088**（只登记未修）。
- 未做成：不实现 S5、不新增页面/模型调用、不改冻结 `Score`/契约/规则/阈值/producer、不造 Score/MusicXML/AcceptedPage/RecognitionEvidence/证据包、不切产品/不删旧 OMR；未新增准确率、K1–K6 或可交付声明。
- **下一轮仍按 V21-203/S5-Q-02 边界准备**：在用户裁定前，只读整理 Q-02 页级结果/证据验收与负例矩阵（含 D-088 身份/哈希/系统覆盖），或按用户新裁定执行；Q-02/Q-06 待决，D-046–D-088 保持未修。
