# v88 · Q-06 R-04 自动修正方向改造只读审计

对应报告：[V21-203-S5-WC-S4-R04-AUTOMATIC-CORRECTION-v88.md](../../V21-203-S5-WC-S4-R04-AUTOMATIC-CORRECTION-v88.md)。

## 文件

- `audit_r04_automatic_correction_v88.py`：纯 Python 标准库只读脚本。
- `r04-automatic-correction-v88-audit.json`：单行、确定性 JSON 结果。

## 运行

在仓库根：

```sh
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v88-r04-automatic-correction/audit_r04_automatic_correction_v88.py
```

脚本不运行 Gradle/Kotlin、不发模型请求、不联网、不写工作区；JUnit 计数来自报告 §4 列出的本轮 `--rerun-tasks` 产出。

## 断言与摘要

- **154 条断言全部通过**，固定 **19** 个输入 SHA-256（改动的生产/测试源码、三份未改的冻结 schema）。
- 核对 `R04Subcase` 只有 `AccidentalScope`（小节/音名/八度/firstEventId/changedEventId）与 `AccidentalObservationConflict`（小节/observationId/targetEventId）两类结构化身份；`R04Subcase.kt` 不读 message/details、不做字符串解析。
- 核对 `RuleLineOutcome.r04Subcases` 与每条 R-04 Violation id 一一绑定；红点采集把身份放进 `RedPointTrigger.r04Subcase`、把目标 event/bbox 带入红点，且**两个不同的 R-04 子例不会合并为同一个红点**；引擎把初始结构化子例交给采集器，并在接受修正后用重验结果刷新当前子例集合。
- 核对请求/响应/提示词协议均升版到 **v2**：请求 `guitar-score.recognition.s4-one-shot-request/2`、响应 `guitar-score.recognition.s4-one-shot-response/2`、提示词 `v21-s4-one-shot-2.0.0`；user JSON 的 trigger 仅在存在结构化子例时增加 `r04_subcase`（`accidental_scope` 6 字段 / `accidental_observation_conflict` 4 字段），其余既有 7 字段与顶层 10 字段不变。
- 核对补丁由“四类”扩为 **六类**：原 `replace_event`/`insert_event`/`remove_event`/`remove_unknown_symbol` 加 `replace_accidental_observation`、`remove_accidental_observation`；后两类为封闭键、只接受 `AccidentalObservation`，`event_ids` 非空、严格复用行解析器解码，错误码新增 `OBSERVATION_INVALID`；通用 `replace_observation`/`delete_observation` 等仍拒绝。
- 核对 `S4Patch` 新两变体、提案→`S4Patch` 纯映射、请求提示词写明：不得对含 R-04 的红点选 `RULE_FALSE_POSITIVE`；必须按局部图决定改音符、改 glyph、删误检 observation 或 `UNCERTAIN`；只可针对 `r04_subcase` 指明的目标，证据不足只留该红点 pending。
- 核对 **旧整页守卫已移除**（全局生产源码不存在 `S4AutomaticReviewGuard` / `blocksAutomaticReview` / `Q-06 待决`），改为 `S4R04ReviewPolicy`：R-04 的 `RULE_FALSE_POSITIVE` 一律拒绝；所有 R-04 修补必须带结构化子例，缺身份 fail-closed；`ReplaceEvent` 只能改子例目标事件；`ReplaceAccidentalObservation` 只可改 glyph，id/bbox/event_ids 不可改；`RemoveAccidentalObservation` 只可删指定子例的误检；R-04 不能用插删事件或删未知符号绕过。
- 核对白名单后仍走原 S3 重验：`newR04Subcases` 由重验结果重新计算，`resolvedByCurrentState` 与 `triggersResolved` 都按子例身份判断（两处 `if (subcase in currentR04Subcases) return false`），`passed=false` 时不提交新工作稿并把 `CorrectionRecord.revalidationPassed=false` 留账。
- 核对 engine 9 个新 R-04 自动修正测试（音符改对、glyph 改对、误检删除、误报被拒只留单 pending、无关目标被拒、错修回滚、作用域自动改、独立子例不阻断其它红点、两条观察子例分别修正），以及 parser/mapper/request/validator/redpoint 的新测试名；旧 `r04BlocksWholePageBeforeReviewerAndPreservesWorklineViolationsAsPending` 已不存在。
- 读取本轮 JUnit：core **30 套件 / 376 tests / 0 failures / 0 errors / 0 skipped**；`S4VerificationEngineTest` 27/0、`S4OneShotProposalParserTest` 19/0、`S4ProposalPatchMapperTest` 8/0、`S4OneShotRequestFactoryTest` 7/0、`RecognitionRuleValidatorTest` 46/0、`RedPointsAndCropTest` 9/0、`RecognitionEvidenceCacheTest` 10/0。App **108 / 877 / 0 / 0 / 0**。
- 核对 `S4OneShotProposalParser.parse(` 与 `S4ProposalPatchMapper.map(` 的生产调用仍为 **0**，engine 不构造 `S4ReviewResult`；无真实 reviewer/传输/模型调用，未切产品，不是 K1–K6 验收。
- 三份冻结 schema（1.1 行、Violation、Evidence）与本轮无关的 v87 绑定文件哈希固定未改；未新增产品缺陷 D。

脚本 SHA-256：`a65447096ee1b3b6de9c796d225af68462d746fa7fc909402a4211acc57af22f`。  
输出 JSON SHA-256：`445ebd8b4fb78370ff5625504ee2d46bd8cf9a667ad6f2ce7dae09c9d01679ed`。  
`py_compile` 通过并清理 `__pycache__`；仓库根与 `/tmp` 各运行一次，逐字节一致。
