# V21-203 / S5 · V21-501：产品整谱状态审计与显式上下文化适配器（v68）

日期：2026-12-22。计划出处：[v67 §4 下一项](V21-203-S5-HOST-SUPPLEMENTS-v67.md) / [ROUTE-v2.3 §73](ROUTE-v2.3-SYMBOL-DETECTOR.md)。用户 2026-12-22 指示既定计划连续推进，常规口径按契约/国际惯例自行处理，不等确认。

> **状态：Phase D 第三段已落地。** 只读审计了产品现有 Score、校对态和 MusicXML 持久化边界；新增纯 KMP `S5ProductContextAdapter`，把当前完整 Score 搬运为 S5 的 18 项 `S5ScoreAssemblyContext`。Score 本身不能证明的定弦依据、声部偏移、9 类空集合凭据必须由宿主显式声明，否则维持原 Phase A 拒绝；不造默认值。**没有接产品、runner、CLI 或 FailClosed，没有真实识别结果、准确率、速度或 K1–K6。**

## 1. 只读审计：18 项上下文从哪里来

审计对象是产品当前数据形状与边界，不改产品代码：

- `contracts/idl/Model.kt:99` 的冻结 `Score` 有 18 项整谱上下文对应的成员；`OmrProofreading.kt:78–85` 的校对态直接持有当前页 `Score`，`withScore` 只替换 `proof.page.score`。这是整谱适配器的可读来源，但页校对稿还不是整本谱。
- `UserLibrary.kt:96–106` 把识别页缓存写成临时 `rqp-` id 的 MusicXML，再读取为 Score；这种页缓存只能校对/重建整本，不能冒充整谱上下文。适配器用显式 `stateScope` 拒绝它。
- `UserLibrary.kt:270–271` 的解析入口最终走 `MusicXmlScoreParser`；`MusicXmlParser.kt:204–215,245` 回读时固定重建 `source=IMPORT/MUSICXML/file_ref=null/raw_assets=[]` 与 `revision_history=[]`；`MusicXmlExporter.kt:177–183` 只保留 id/revision/capo（非标准时还保留 tuning id/name），没有写 OMR 来源/原始图资产/修订历史。**回读 Score 会丢掉 S5 所需来源证据，已登记 D-093；不修、不把 IMPORT 静默改回 OMR。**
- `ScoreMetadataOverrides.kt:7–16` 的曲名/作曲家覆盖明确只用于曲库显示，不写回 Score；因此 S5 `meta` 只取 `Score.meta`，不把显示覆盖冒充谱面证据。

| # | 18 项上下文 | 产品真实状态 / 本轮映射 | 缺失或不能证明时 |
|---|---|---|---|
| 1 | `score_id` | `Score.score_id`；适配器要求 `WHOLE_SCORE`，页缓存 `rqp-` 范围拒绝 | Score 为 null → `missing_context`；页形 `pNNN` 仍由 Phase A `unproven_score_id` 拒绝 |
| 2 | `score_revision` | `Score.score_revision` | Phase A 缺/小于 1 拒绝 |
| 3 | `meta` | `Score.meta`；与曲库显示覆盖分离 | 不采取显示覆盖；不造空 meta |
| 4 | `source` | 内存 `Score.source`；回读 MusicXML 的是 IMPORT/MUSICXML，不会视为 OMR | 原 Phase A 按 provenance/type/资产校验拒绝；D-093 |
| 5 | `revision_history` | `Score.revision_history`；回读固定为空 | 空列表须此集合自己的非空证明，否则 `empty_collection_unproven`；不造时间戳 |
| 6 | `tuning` | 显式 `tuningBasis`；未标非标才由 S5 标准规则解析，标了用完整快照；并与 Score.tuning 核对 | 缺依据→`missing_or_unproven_context`；依据和 Score 冲突→`product_score_tuning_conflict` |
| 7 | `capo` | `Score.capo` | 原 Phase A 0..24 校验；不默认 0 |
| 8 | `ticks_per_quarter` | `Score.ticks_per_quarter` | 原 Phase A 24..3840 校验；不默认 480 |
| 9 | `parts` | `Score.parts` | 原 Phase A 非空/唯一/staff_count 校验 |
| 10 | `writtenToSoundingSemitonesByPart` | **Score 无此字段**；只接受宿主按 part_id 显式映射 | 缺→`missing_or_unproven_context`；不从古典吉他或 capo 推 −12 |
| 11 | `playback_map` | `Score.playback_map` | repeats/voltas/jumps 全空须该集合非空证明 |
| 12 | `slurs` | `Score.slurs` | 空须证明 |
| 13 | `tempo_map` | `Score.tempo_map` | 空须证明 |
| 14 | `key_signatures` | `Score.key_signatures` | 空须证明 |
| 15 | `time_signatures` | `Score.time_signatures` | 空须证明 |
| 16 | `rehearsal_marks` | `Score.rehearsal_marks` | 空须证明 |
| 17 | `unparsed_nodes` | `Score.unparsed_nodes` | 空须证明 |
| 18 | `harmonies` | `Score.harmonies` | 空须证明；不凭可选字段省略推“无和弦” |

## 2. 纯 KMP 显式上下文化入口（`S5ProductContextAdapter.kt`，188 行）

- `S5ProductStateScope`：`WHOLE_SCORE` / `RECOGNITION_PAGE_CACHE` / `UNKNOWN`。只有宿主明确声明整谱才映射；其余直接 `unsupported_product_state_scope`、`context=null`，不会把一页临时 Score 当整谱。
- `S5ProductContextEvidence(stateScope, tuningBasis=null, writtenToSoundingSemitonesByPart=null, emptyCollectionAttestations=emptyMap())`：Score 外的宿主显式事实。`tuningBasis` 为空的阻挡与未标/已标的分辨；偏移为空阻挡；9 类空集合逐项要非空、非纯空白的凭据（各自独立，不共用一张总证明；空白等同未给）。
- `S5ProductEmptyCollection` 固定 9 项：`revision_history`、`playback_map`、`slurs`、`tempo_map`、`key_signatures`、`time_signatures`、`rehearsal_marks`、`unparsed_nodes`、`harmonies`。非空列表无需空凭据；空凭据不传给非空项。
- `S5ProductContextAdapter.adapt(score,evidence)` 只读映射并调用**未改动**的 `S5ContextAdmission.check(context)`；Score 为 null 时走原 `missing_context`。调弦与 Score 不一致额外报 `product_score_tuning_conflict`：`NotMarkedInVerifiedScore` 只能配标准快照，`Declared(t)` 要与 Score.tuning 完全相同；不静默用标准替换非标。
- 返回 `S5ProductContextAdaptation(context, admission, adapterRejections)`；`admitted` 同时要求 context 非空、无适配器拒绝、原 Phase A 通过。`rejections` 即有效 admission 的拒绝表。Phase A 原有码与语义不变：缺输入 `missing_or_unproven_context`、空集合 `empty_collection_unproven`、来源/身份/范围校验仍生效。

适配器只产**整谱上下文**，不产页/事件证据、不调用候选合成器、不写盘/读时钟/联网/调模型。新类型是 S5 内部工作类型，不是冻结契约 DTO。仍无任何真实产品调用方。

## 3. 验证与独立证据

新增 `S5ProductContextAdapterTest` **9 条**：

1. 以既有显式合成路径产出的冻结 Score 为输入，整谱映射 + 完整显式证据还原 18 项上下文并通过 Phase A；确定性、不改入参。
2. `score=null` → 无 context、`missing_context`。
3. 页缓存/未知范围 → `unsupported_product_state_scope`、`context=null`。
4. 缺 tuning basis → `context.tuning=null`、`missing_or_unproven_context`。
5. 缺声部偏移 → 不按 capo/part 名推导、原门禁拒绝。
6. 9 类空集合逐项删除凭据，以及逐项给空白凭据，均只报对应字段的 `empty_collection_unproven`。
7. 非空 `tempo_map` 无需空凭据且原样带入。
8. 显式声明标准配标准、声明快照配一致 Score 可通过；“未标”配非标准或声明快照与 Score 不一致均 `product_score_tuning_conflict`。
9. `p001` 页形 id 仍由 Phase A 拒；非 OMR 来源仍由原 OMR provenance 门禁拒，适配器不擅改。

**实测**（JDK 21、Android SDK）：`:core:recognition:jvmTest` **24 套件 / 301 测试 / 0 失败 / 0 error / 0 skipped**（v67 292 + 9）；`:tools:recognition-cli:test` **7 套件 / 26 测试 / 0 失败 / 0 error / 0 skipped**（既有，无 CLI 改动）；`:core:recognition:compileKotlinIosArm64`、`compileKotlinIosSimulatorArm64`、`compileAndroidMain`、`checkCoreDependencies` 通过。**未跑 native/Android 测试**（D-090 既有 commonTest JVM-only `.format` 未修）。9 条全部使用既有显式合成 Score/上下文夹具，不是实际模型、真实扫描或产品验收。

[v68 独立证据](evidence/route-detector-2026-12-22-v68-s5-product-context-adapter/README.md) 的只读脚本 `audit_s5_product_context_v68.py` 核对 JUnit（9 条、24/301、7/26）、适配器纯 KMP、消费冻结 Score、交未改动 Phase A、不产候选 Score、不碰旧产品边界、9 类空集合与两个适配器拒绝码；同时核对新适配器/测试、3 个既有 S5 源、冻结 `Model.kt`、2 个 MusicXML 回读/写出源、3 个产品状态/审计源共 11 个 SHA-256 未变。报告 `s5-product-context-v68-audit.json` SHA-256 `ec3f6c9feca733d9a30fe6f3ed1ff618ab25457c2de5f6e7f2c45a7c5a5dc56a`；仓库根与 `/tmp` 两次 stdout 逐字节相同。

## 4. 新登记问题、边界与下一轮

**新登记 D-093（未修）**：产品落盘回读用 MusicXML 重建 Score，固定写 `IMPORT/MUSICXML`、空 raw_assets、空 revision_history；因此回读 Score 不能作为 S5 的 OMR 来源/历史证据，经本适配器会由原 Phase A 拒绝。本轮只登记，不改产品存储、不绕门禁，也不把它说成现有看谱/校对功能损坏。

**未做**：未改产品导入/编辑/扫描路径，未真实采集产品调用点，未把 `S5ProductContextAdapter` 的输出交给 v67 候选桥（本轮只是 Phase A 上下文适配）；未补 original OMR 来源证据的持久化、未处理 D-046–D-093（D-090/D-092/D-093 保持）；未跑模型/整页扫描、未产 AcceptedPage/产品证据包、无准确率/速度/K1–K6。

**下一轮 v69（不等确认）**：先在纯 KMP 内部把 v68 已准入的整谱上下文与 v67 已核页/显式补充串成组合验收，证明缺上下文、错范围、缺空凭据、缺页/关系证据任一即 `score=null`，全部显式齐备才产内部候选；同时只读列出产品真正调用时所需的宿主持有值与时点，不接产品、不靠回读 Score 绕 D-093。真实模型识别与 K1–K6 仍未完成。
