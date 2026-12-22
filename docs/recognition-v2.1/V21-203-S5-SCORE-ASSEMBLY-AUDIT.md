# V21-203/S5 · V21-501 进展：Score 汇总输入审计与 fail-closed 装配器（v56）

日期：2026-12-22。计划出处：[ROUTE-v2.3 §61](ROUTE-v2.3-SYMBOL-DETECTOR.md) 的下一项「继续 S5/V21-501 未阻塞纯工程准备（ScoreAssembler 空壳/拒绝路径或 G1/G2 缺口梳理）」；[v55 实现记录](V21-203-S5-PAGE-FINALIZER-IMPLEMENTATION.md) §5。

**一句话**：把已验证页输入到 `ScoreAssembler` 之间的入口做成了可运行、可测的**纯 KMP 只读审计与明确拒绝**；它会把「数据缺口」与「尚未批准的全局政策」分开列出，绝不生成空壳冒充的 Score。**本轮没有让自动识谱达到可用状态，没有真实 Score/MusicXML，也不是 S5 完成。**

## 1. 授权与边界

用户在 v55 前再次明确「所有的事我都同意你继续推进，不要停下来等」；沿用已批准的 `G3-APPROVE-BOUNDED` 页层范围。本轮只新增 S5 组装入口的纯 KMP 审计、既有 `ScoreAssembler` 接口内的 fail-closed 中间实现、测试和只读 CLI 诊断。**没有修改任何冻结契约/schema、Score、旧单行/页编码器、bundle、runner、S4、模型、阈值或产品。**

G1/G2 没有因本轮获得默认值：`parts`、版本/修订、调弦/变调夹、tick 换算、播放结构等仍缺，故任何输入都不会在本轮产生 `Score`。Q-06 也不重新解释：pending/uncertain 原样保留并作为数据缺口报告，不消音、不改写。

## 2. 新增交付物

| 位置 | 内容 |
|---|---|
| `core/recognition/.../assemble/ScoreAssemblyAudit.kt` | 纯 commonMain：`ScoreAssemblyGap`（带可定位 page/page_id/system/measure/event 的代码和说明）、`ScoreAssemblyPolicyGap`、`ScoreAssemblyAuditReport`、`ScoreAssemblyAuditor.audit(pages)`；`asAcceptedPage()` 只把已取到的 `PageBundleVerificationResult.Verified` 映射到既有 `AcceptedPage`，映射本身不再验包 |
| `core/recognition/.../assemble/FailClosedScoreAssembler.kt` | 实现既有 `ScoreAssembler` 接口：`score` 恒为 null，按输入顺序保留页证据与原 pendingList，返回确定性的三条 warning（未装配原因、按代码排序的数据缺口计数、未定政策代码） |
| `core/recognition/.../assemble/ScoreAssemblyAuditTest.kt` | 新增 10 项纯 KMP 测试 |
| `tools/recognition-cli/.../ScoreAssemblyAuditCli.kt` | 新只读命令 `score-assembly-audit --dir --expected-root`：**先从磁盘四文件字节调用既有独立 verifier 验包**，随后审计并输出 JSON 摘要；不写文件、不调模型 |
| `tools/recognition-cli/.../PageBundleVerifyCli.kt` | 抽出 `verifyPageBundleDirectory()` 给两条 CLI 共用；旧 `verify-page-bundle` 输出与退出码语义不变 |
| `tools/recognition-cli/.../ScoreAssemblyAuditCliTest.kt` | 新增 2 项 CLI 测试：存盘合成包只读审计；篡改后先验包拒绝 |

**无新契约文件**；`contracts/recognition` 哨兵仍 `7 schema(s)` 正常，旧快照未动。`AcceptedPage`/`ScoreAssembler`/`AssembledDraft` 既有签名未改。

## 3. 审计实际检查什么

审计只做**输入完整性与覆盖**的前置判断，不判断音高/节奏/声部音乐正确性，也不替代页 verifier。按页输入顺序稳定输出 gap：

- 页与页之间：空输入 `no_pages`；`page_index` 非严格递增 `page_index_not_increasing`（不替你重排）；非法页身份；`quality.status != pass`；`no_staff`；空 systems；重复 system_id/order。
- 页证据绑定：`evidence.pageIndex/pageId/sourceHash/preprocessVersion` 与 manifest 不一致；`resultJsonSha256` 缺失或非 64 位 hex；每条 `pendingList` 都报 `unresolved_pending`（保留原因/measure）。
- 系统覆盖：`lines.size` 与 `systems.size` 不符；line 的 `system_id`/crop 哈希与对应 manifest 不一致；未知 LineResult 版本；每条 uncertainty 报 `uncertain_event`。
- 小节：无 measure；`barline_end=unknown`；**尚未定义 Score 映射**的 text/unknown_symbol 逐项报告。
- 事件：note 的 `step/octave/alter` 任一为空报 `missing_pitch`；全部事件 `duration/onset` 为空、非装饰音 `type` 为空分别报告；`voice` 空白或不区分大小写的 `unspecified` 报 `unspecified_voice`；rest 不要求音高。grace 允许缺 type（Score 有独立可选 grace_type），但仍必须解释时值与 onset。

**覆盖边界**：null tie/slur 在冻结行 schema 里是合法可空值，本审计不把它直接当「缺失」；但它也不证明跨系统 tie/slur 语义完整。`observations` 是辅助印刷证据，不替代最终语义，本审计不把它当阻塞项，也不据此补字段。已报告的缺口数量是审计计数，不是准确率、人工修复量或验收分。

## 4. 显式未定的政策（不猜默认）

`ScoreAssemblyAuditor.POLICY_GAPS` 固定报告 4 组，源自冻结 `Score` 必填字段与 v50 的 7/18 覆盖结论：

1. `score_identity_and_revision`：`version/score_id/score_revision/meta/source/revision_history`；
2. `instrument_setup_and_parts`：`tuning/capo/ticks_per_quarter/parts`；
3. `performance_and_notation_maps`：`playback_map/slurs/tempo_map/key_signatures/time_signatures/rehearsal_marks/unparsed_nodes`；
4. `written_to_sounding_and_tick_conversion`：`pitch_midi/pitch_name/onset_tick/duration_tick/staff_index/voice_index/part_id` 的批准换算/归属规则。

即使合成页面事件字段齐全、数据检查零缺口，`policyGaps` 仍非空，`scoreAssemblyBlocked=true`，`FailClosedScoreAssembler` 仍返回 `score=null`。这条正例只证审计不会误报字段缺口，**不证 Score 可装配**。

## 5. 真实执行与验证

| 验证 | 结果 |
|---|---|
| 核心 JVM 测试 `./gradlew :core:recognition:jvmTest --rerun-tasks` | **12 套件 / 172 tests / 0 failures / 0 errors / 0 skipped**（v55 162 → +10 `ScoreAssemblyAuditTest`） |
| CLI 测试 `./gradlew :tools:recognition-cli:test --rerun-tasks` | **7 套件 / 26 tests / 0 failures / 0 errors / 0 skipped**（v55 24 → +2 `ScoreAssemblyAuditCliTest`） |
| 跨端 main 编译与依赖 | `compileKotlinJvm`、`compileKotlinIosArm64`、`compileKotlinIosSimulatorArm64`、`compileAndroidMain`、`checkCoreDependencies` **通过**；曾用 JVM-only `toSortedMap()` 被 iOS arm64 编译发现，改为 common `sortedBy` 后重跑通过 |
| Native/Android 测试 | **未跑**：D-090 旧 commonTest 的 JVM-only `.format` 仍阻止 native 测试编译；不宣称三端测试/金字节实跑 |
| 已安装 CLI 对 v55 合成存储包正例 | 退出 0；pages=1/system=2/measure=2/event=2/note=2/rest=0；data_gaps=2（`uncertain_event=1`, `unresolved_pending=1`），policy_gaps=4，`data_checks_passed=false`，`score_assembly_blocked=true`，`score_produced=false`；stdout SHA-256 `2c95597117987cc95297fdc3cb5be73d0901194340ac7096cebab6539a8631bb` |
| CLI 负例 | 错外部根退出 2 `bundle_root_mismatch`；缺目录退出 2；stdout 均空；与既有验包语义一致 |
| 只读验证 | CLI 测试审计前后逐字节比较四份原包文件一致；包根仍 `a9a2b97f86ee4d3baa56a407cbfd50a19bfb03ff7f947c91c492b6c2eef1e804` |

证据目录：[v56 `evidence/route-detector-2026-12-22-v56-s5-score-assembly-audit/`](evidence/route-detector-2026-12-22-v56-s5-score-assembly-audit/README.md)（`cli/` 保存正反 stdout/stderr/退出码、`cli-summary.txt`）。

## 6. 未做/不宣称/新登记

- **不是 S5/V21-501 完成**：本轮没有生成任何 `Score` 或 MusicXML，没有完成真实小节/节奏/声部/跨页映射、指法渲染或产品切换；`score_produced=false` 对所有输入成立。已实现的是输入审计和如实拒绝的中间装配器。
- **不是真实识别**：实跑输入是 v55 合成页包；data gap 2 是合成输入里故意保留的不确定性/未决项，不是模型错误率。没有新增真实样张、盲测、准确率或速度数字；99.62%/99.11% 等历史数字仍只是既有研究结果，不是 K1–K6。
- **未改未修**：D-046–D-090 全部保持登记未修（含 D-088 runner 旧缺口、D-089 旧单行编码器 Map 顺序、D-090 native 测试编译）；未改旧单行/页包、runner、S4、模型/阈值、产品、旧 OMR。**本轮新登记产品缺陷 0**（自己新代码的 JVM-only API 在提交前由跨端编译拦下并修正，不留作已知缺陷）；**新登记工程门禁 D-091 未修**：v56 把 A0 文档与 A6 代码合成一个提交，`ROLE=A6` 报 14 个 docs/evidence 越界，`ROLE=A0` 报 7 个 core/CLI 越界，两路均因 21 文件/818 行超过 800 行门而红；其余 G0 项（KMP 编译、依赖/平台边界、契约快照、格式/卡号）通过。按推进铁律只登记，不改 G0/roster、不重写已提交历史；后续应按角色拆小提交。
- **下一轮计划项（仍在 V21-501）**：在不猜默认的前提下，把 `policyGaps` 细化成「显式上下文输入提案 + 逐项 G1/G2 待决清单（字段、合法来源、缺失时拒绝条件、所需测试）」，继续纯只读准备；只有用户明确批准具体默认/映射后才实现真实字段换算。同时保持 S5 失败不产 Score，不把审计/拒绝计数当音乐验收。

## 7. 文件索引

- KMP：`core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/{ScoreAssemblyAudit.kt,FailClosedScoreAssembler.kt}`；测试 `core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/assemble/ScoreAssemblyAuditTest.kt`。
- CLI：`tools/recognition-cli/src/main/kotlin/com/guitarscore/tools/recognitioncli/{ScoreAssemblyAuditCli.kt,PageBundleVerifyCli.kt,Main.kt}`；测试 `ScoreAssemblyAuditCliTest.kt`。
- 证据：`docs/recognition-v2.1/evidence/route-detector-2026-12-22-v56-s5-score-assembly-audit/`。
- 计划/路线：`docs/recognition-v2.1/IMPLEMENTATION-PLAN.md`、`docs/recognition-v2.1/ROUTE-v2.3-SYMBOL-DETECTOR.md` 追加 v56。
