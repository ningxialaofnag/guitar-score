# V21-203 · S5/Q-02 页级结果 / 证据验收与负例矩阵（v51）

日期：2026-12-22。计划出处：[ROUTE-v2.3](ROUTE-v2.3-SYMBOL-DETECTOR.md) §57 / [实施计划](IMPLEMENTATION-PLAN.md) V21-203 v50 的下一项。**只读**：调用当前已安装编译的 KMP `RecognitionBookRunner` 运行合成内存负例，并把未来页级验收条件写成测试计划；**不改 KMP/契约/规则/阈值/producer/模型/产品，不实现 finalizer/S5，不造 AcceptedPage / Score / MusicXML / 真实 RecognitionEvidence 或证据包。** Q-02（G1–G4）、Q-06 仍待用户裁定。

## 1. 交付物与确定性

- 审计脚本：[audit_page_evidence_matrix_v51.py](evidence/route-detector-2026-12-22-v51-s5-q02-page-evidence-matrix/audit_page_evidence_matrix_v51.py)；Java 探针：[ProbeBookRunner.java](evidence/route-detector-2026-12-22-v51-s5-q02-page-evidence-matrix/ProbeBookRunner.java)；机器结果：[page-evidence-matrix-v51.json](evidence/route-detector-2026-12-22-v51-s5-q02-page-evidence-matrix/page-evidence-matrix-v51.json)，SHA-256 `5130823a81c1308b1f286b24d3d14df120b88924ab6a26de1eff797a33782f95`；[README](evidence/route-detector-2026-12-22-v51-s5-q02-page-evidence-matrix/README.md)。
- 对象是**合成内存数据**：探针直接调用已安装 JAR 的真实类，不联网、不调模型。`VALID_A`/`VALID_B` 仅是占位 JSON 字节，用于检查哈希/内容绑定，不是 `LineResult`、不是新识别结果、不写进产品目录。
- 两次直接调用 stdout 逐字节相同；脚本重跑 JSON 哈希相同。记录的安装 JAR SHA-256 `e7438ec0…652f32`（源码最后提交 `76066ceb`）；重新编译的 `core/recognition/build/libs` 同哈希。
- 既有回归仅作基线未改坏证据：`:core:recognition:jvmTest --rerun-tasks` **10 套件 / 146 测试 / 0 失败 / 0 错误 / 0 跳过**。

## 2. 当前 runner 实际行为：17 例动态探针

`source_anchors` 实测 `RecognitionBookRunner.kt`：`:156` 只查 artifact.pageIndex/pageId 与请求，`:159` 只查 evidence.pageIndex；`:162` 即写 completed；`:147` 对已有断点键直接 resumed。`PageRecognitionArtifact` 声明 `:25–39`，没有 `lines`；runner 内无 `evidence.pageId/sourceHash/preprocessVersion/resultJsonSha256`、无 JSON 解析/SHA 调用。`RecognitionEvidenceBundleBuilder.build` 仍是单 `LineResult` 参数。

**结果：1 个正确基线被接受（desired）；16 个负例中只有 3 个被现有守卫拒绝（desired），13 个仍报 `allCompleted=true`（不期望）。**

| 用例 | 注入（仅该差异或列出的组合） | 当前实际结果 | 应有验收 |
|---|---|---|---|
| B0 | 全部一致，0/p000，单页单系统 | 成功 `[0]`，ran `[0]` | 接受到下游（非 G2） |
| N01 | artifact.pageIndex=1、pageId=p001（请求 0/p000） | **拒绝**：任务返回页身份不一致 | 拒绝 |
| N02 | artifact.pageId=p999 | **拒绝**：任务返回页身份不一致 | 拒绝 |
| N03 | evidence.pageIndex=1 | **拒绝**：Evidence 页序号不一致 | 拒绝 |
| N04 | artifact 正确，evidence.pageId=p999 | **成功**，completed `[0]` | 拒绝（D-088） |
| N05 | evidence.sourceHash `e×64→f×64` | **成功** | 拒绝（D-088） |
| N06 | evidence.preprocessVersion→`s1-other/9.9` | **成功** | 拒绝（D-088） |
| N07 | resultJsonSha256 指向 `f×64` | **成功** | 拒绝（D-088） |
| N08 | 有 resultJson 但 evidence.resultJsonSha256=null | **成功** | 拒绝（D-088） |
| N09 | resultJson=`not-json`，evidence 哈希改配它 | **成功** | 拒绝（D-088） |
| N10 | resultJson=VALID_A，哈希却指向 VALID_B | **成功** | 拒绝（D-088） |
| N11 | resultJson=`{}`（合法 JSON、无 lines），哈希配它 | **成功** | 拒绝（D-088） |
| N12 | evidence.schemaVersion=`recognition.evidence/9.9` | **成功** | 待 finalizer 拒绝；相邻观察 |
| N13 | evidence.sourceHash=`not-a-sha256`（违反冻结 schema 格式） | **成功** | 待 finalizer 拒绝；相邻观察 |
| N14 | evidence.totals.wallMs=999 vs artifact.elapsedMs=10 | **成功** | 策略待 Q-02-G3 明确；相邻观察 |
| N15 | 两页请求；第 1 页 artifact=1/p001，evidence.pageIndex=1 但 pageId=p000、sourceHash=`e×64`（第 0 页的） | **两页都成功** `[0,1]` | 拒绝（D-088） |
| N16 | 断点预置正确页键的 completed，artifact 的 evidence.pageId=p999；再 run 同页 | taskCalls=0、resumed `[0]`、**成功** | finalizer 必须拒绝（D-088） |

**结论（只读动态复现）**：D-088 不再只是静态缺口。已登记的核对缺失可以在合成通过路径上实际触发：**N04–N11、N15、N16 共 10 个直接落在 D-088 的负例均被当前 runner 记成功/续用**。本轮**不修** D-088，也不宣称真实磁盘数据已坏。N12–N14 是相邻未校验项（schema 版本/哈希格式/账目一致性），暂只列为待 Q-02 策略，不另登记缺陷；尤其不得把 runner 的 `allCompleted`、断点命中或 `resumedPages` 当页验收通过。

## 3. 待实现验收 / 负例矩阵（AC-01–AC-24，只写计划，未运行）

状态：页 finalizer / 页级 bundle 未实现、未批准落地；**以下 24 条均为待实现测试设计，`executedCount=0`，不是已过测试，也不冒充 S5/K1–K6。** 约束以冻结 evidence schema、现有 `AcceptedPage`/`RecognitionEvidence` 形态与 Q-02 提案方向为据；标“A0 定/待 Q-02”的部分必须批准后先明确，不能由实现者拍板默认。

| 编号 | 类别 | 验收或负例 | 期望 |
|---|---|---|---|
| AC-01 | 页身份 | 一页多系统，artifact/manifest/evidence 页身份、来源、preprocess、result 哈希一致，outcomes 按 manifest 顺序一一对应 | 接受为候选页，产一份完整页结果/一份页级 evidence；非 G2 |
| AC-02 | 页身份 | artifact.pageIndex ≠ manifest.pageIndex | 拒绝，不产 AcceptedPage |
| AC-03 | 页身份 | artifact.pageId ≠ manifest.pageId | 拒绝 |
| AC-04 | 页身份 | evidence.pageIndex ≠ manifest.pageIndex | 拒绝 |
| AC-05 | 页身份 | evidence.pageId ≠ manifest.pageId（artifact 正确） | 拒绝 |
| AC-06 | 来源 | evidence.sourceHash ≠ manifest.source.fileHash，或非 64 位小写 hex | 拒绝 |
| AC-07 | 来源 | evidence.preprocessVersion ≠ manifest.preprocessVersion | 拒绝 |
| AC-08 | 证据结构 | evidence.schemaVersion ≠ `recognition.evidence/1.0` | 拒绝 |
| AC-09 | 证据结构 | evidence.cachePolicyVersion 空；或最终 evidence 缺必填/字段格式不合 schema | 拒绝，不先使用结构坏对象 |
| AC-10 | 结果绑定 | resultJson 不能严格 JSON 解析（截断/尾随垃圾/非法转义等） | 拒绝 |
| AC-11 | 结果绑定 | 合法 JSON 但无 lines、lines=[] 而 manifest 有系统、或形状不合页结果约定 | 拒绝；页结果完整形状由 A0 批准后定 |
| AC-12 | 结果绑定 | evidence.resultJsonSha256 ≠ 写入字节哈希；有 result 却为 null；或 null 却带 result | 拒绝 |
| AC-13 | 页结果覆盖 | result.lines 数目/系统 id/顺序 ≠ manifest.systems（少/多/重/乱序/跨页） | 拒绝，不靠排序掩盖 |
| AC-14 | 页结果覆盖 | line.systemId 或 cropSha256 ≠ 对应 ManifestSystem | 拒绝 |
| AC-15 | 校核覆盖 | outcomes 相对 manifest.systems 缺项/重复/多项/越界页/乱序 | 拒绝；与结果 lines 是同一有序系统集合 |
| AC-16 | 失败隔离 | 多系统页中恰一系统无 outcome/校核失败，其余成功 | 整页不 AcceptedPage；不拼局部成功；留原因/pending |
| AC-17 | 空页政策 | manifest.systems=[]（noStaff/skipped/reject 等） | 待 Q-02-G3 定明确 skipped 语义或拒绝；不静默当有内容页 |
| AC-18 | 聚合完整 | 多系统 outcomes 的 calls/violations/corrections/pending_list 按顺序汇总且保留行内 observations/uncertainties；调序/漏项/重复会体现 | 完整保留、不静默丢/混项；独立同类问题不去重合并 |
| AC-19 | 聚合账目 | totals.calls ≠ calls.size、token 和不一致、任一 cost 未知却写 0/数值、wallMs 口径不符 | 计数/token 程序核对；未知 cost 保 null；wallMs 策略 Q-02-G3 定 |
| AC-20 | 不丢语义 | 1.1 `LineResult` 的 observations（例：v45 5 条 accidental）与 uncertainties（例：16 条）进页结果 | 规范序列化/重读全保留；只用合成夹具，不冒充实测输出 |
| AC-21 | 规范编码 | 同组有序多行（含 observations）编码两次；再改一字段/一观测/一顺序 | 两次字节/哈希相同；任何语义变动哈希变；**规范 JSON 形状/版本待 A0，当前核心 encoder 0** |
| AC-22 | 页级 bundle | 带 result 的页级 bundle 产 result/evidence/checksums；再分别篡改 result/evidence/checksum | 需新页级 API（非单 LineResult builder）；哈希可重算校验、篡改被拒；不能拿单行 line_fingerprint 当页指纹 |
| AC-23 | 断点重入 | 从已有断点恢复的 artifact evidence 页 id/来源/哈希错（D-088）；runner 报 allCompleted/resumed | finalizer/AcceptedPage 每次独立重验并拒绝；runner 状态/断点键不能当通过 |
| AC-24 | 输出契约 | finalizer 输出 evidence 经冻结编码重读与原 DTO 不等，或不合 `recognition.evidence/1.0` schema | 不出证据包/测试失败；结构与页绑定都过才可给 bundle |

**矩阵与实现的边界**：AC-01–AC-24 说明“以后要验什么”，不是新增现行契约。Q-02-G3 未批准前不新增 `RecognitionPageFinalizer` 符号或页级结果 schema；AC-17、AC-19 wallMs、AC-21 编码形状等需要 A0/用户先定。Q-06（误报/子例）仍未决，本矩阵不把自动结案当期望。

## 4. 决策仍待用户，未改变原建议

Q-02 仍待决定：[Q-02 提案](proposals/Q-02-S5-BOUNDARY-PROPOSAL.md) 的上下文 + 页级 finalizer/bundle 方向，以及 v50 暴露的 G1–G4（`parts` 等 11 个 Score 必填未覆盖、真实语义缺失须阻塞、页 result JSON/页证据边界、D-088 顺序）。Q-06 仍待决定：不接真实模型 S4，不把 observation 不一致误报消音或只改 event 当纠正；助手建议按 D 操作冻结，后续自动化优先 C。**本轮无新决策、无新缺陷 D 编号。**

## 5. 结论与下一项

- 计划出处：V21-203 / S5-Q-02 v50 下一项（页级结果/证据验收与负例矩阵，含 D-088）。
- 完成项：只读动态探针 17 例（1 正确基线、16 负例；3 拒绝、13 仍成功）实际复现 D-088；落盘 24 条待实现验收矩阵；两次/重跑逐字节同；既有 JVM 146/146。未修 D-088、未实现 finalizer/S5、未造真实结果/证据/Score。
- 新登记的问题：0（D-088 已在 v50 登记，本轮增动态证据；N12–N14 记为相邻观察待策略）。
- 下一轮：仍按 V21-203/S5-Q-02，在用户裁定前只读准备页级验收的**合成多系统夹具与手算期望**（聚焦 AC-18–AC-24 的调用/违规/修订/pending 聚合、unknown cost、未解项保留与规范编码边界），或按用户新裁定执行；Q-02/Q-06 待决，D-046–D-088 保持未修，不宣称 S5/K1–K6。
