# V21-203 / S5 · V21-501：显式宿主补充证据入口与内部候选桥（v67）

日期：2026-12-22。计划出处：[v66 §5 下一项](V21-203-S5-UPSTREAM-PROJECTION-v66.md) / [ROUTE-v2.3 §72](ROUTE-v2.3-SYMBOL-DETECTOR.md)。用户 2026-12-22 指示既定计划连续推进，常规口径按契约/国际惯例自行处理，不等确认。

> **状态：Phase D 第二段已实现。** v66 只读投影 + 宿主显式补充 + 显式 S5 上下文，可经未改动 Phase A/B/C 与共享 `ScoreSemantics.validate` 产出**内部候选 Score**；测试只证明合成显式证据通路，**真实模型输出/应用产品路径未接入，CLI/FailClosed 仍恒 `score=null`**。不是实际识别、准确率、速度或 K1–K6。

## 1. 新增入口（`S5UpstreamSupplements.kt`，441 行，纯 KMP）

| 类型 | 含义 / 显式性要求 |
|---|---|
| `S5UpstreamMeasureAddress(pageIndex,systemIndex,measureInSystem)` | 按 v66 稳定地址补值，不用列表位置或显示小节号当键 |
| `S5UpstreamMeasureSupplement(durationQuarters?, voices?)` | 小节名义时值与 `voice↔part/staff/voiceIndex` 绑定；null 即未提供，仍阻塞 |
| `S5UpstreamEventSupplement(voice?, accidentalDisplay?, property?)` | 事件声部、显式印刷临时记号（含 `VerifiedNone`）、完整 `S5EventPropertyEvidence`；`Missing` 是未核验，不是已补 |
| `S5UpstreamSupplements(measures,events,ties?,slurs?,unresolvedItems?)` | 全部按显式键/地址给值；`ties/slurs` 是完整成对边列表，`null` 未提供，`emptyList()` 是显式没有；未决列表合并来源 uncertainties/pending/violations 后为空时，宿主必须给非空 `emptyAttestation` |
| `S5UpstreamSupplementMerger.merge(projection,supplements)` | 生成 `S5ScoreEvidence` + 剩余缺口；只有全部必需 S5 事实可用才没有缺口 |
| `S5UpstreamCandidateEntry.assemble(context, verifiedPages, supplements)` | 投影→合并→未改动 `S5CandidateScoreAssembler.assemble`；返回合并证据、候选结果与缺口；另有接收已投影结果的 overload |

**门禁顺序**：v66 结构/源语义缺口先判硬失败（页身份/顺序、source 缺 step/alter/octave/onset/duration、非法有理数、重复事件 id、休止与音高冲突、源音高/声部非法等）→ 不可补；硬缺口存在直接不构造 evidence/Score。随后按地址合并补充并保留剩余缺口，最后所有覆盖均具备才让现有 Phase A/B/C 与 validate 定夺；**只要还有任何 merger 缺口，即使下层级偶然接受，也强制 `admitted=false, score=null` 并把缺口转成拒绝码**。因此 v67 不绕过、不弱化既有门。

## 2. 合并与冲突规则

- 小节：从 projection 地址补 `durationQuarters` 与 `voices`；每项缺失有独立码，已有的来源值与宿主值不等记 `host_measure_duration_conflict`/`host_measure_voices_conflict` 并保留来源；补充里不存在的地址记 `unknown_measure_supplement`。
- 事件：补 `voice`、`accidentalDisplay`、`property`。属性按字段合并：`chordGroup/beamGroup/dots/graceType/graceSlash/graceStealTime/techniques/dynamics/velocity/stemDirection/reviewStatus` 为 `S5PrintedFact`，`articulations/ornaments` 为 `S5VerifiedList`，`fingering` 为 `NotAssigned/Assigned`。任意字段 null 记缺失；`Missing` 记未核验；空列表无凭据记 `unproven_host_empty_list`；宿主与投影已有事实不同（如 dots=0 却补 1、非装饰音却补 grace 专属值）记 `host_event_property_conflict` **保留来源**；属性 `ref` 与地址不同记 `host_event_property_ref_mismatch`。`unknown_event_supplement` 不静默忽略；事件声部必须在该小节 `voices` 内，否则 `host_event_voice_not_in_measure`。
- 分组：`chordGroup/beamGroup` 仅在 `Present(localLabel)` 时写回 Phase B 的 `localChordId/localBeamGroupId`；全局 `s5:p…:s…:c:…`/`b:…` 仍由现有 Phase B 生成，不另造 ID。`VerifiedNone` 才是单音/无符尾组，`Missing`/null 不成组。若投影已有组标签且冲突记 `host_event_group_conflict`。
- 来源指号：来源 `finger_left/finger_right` 是明确语义值。宿主 `NotAssigned` 但有指号、或 `Assigned` 的左右指与来源不一致 → `host_event_fingering_source_conflict`，不拿宿主覆盖来源。`tech` 自由文本不能解析成冻结 `Techniques` 子结构，仍不猜；`notehead/tuplet/text/observations` 为辅助或未映射，保留来源投影但不冒充 S5 事实。
- 延音/连音：只接受宿主显式完整的 `S5TieEvidence`/`S5SlurEvidence`（组号/slur_id、两端地址、kind）；不把 v66 的端点布尔值自动配对。延音与连音仍分离，slurs 还要与 `context.slurs` 完全一致（Phase B 原有交叉核对）；悬空/断链/冲突由现有关系门拒绝。
- 未决：投影 uncertainties→pending→violations 原对象原顺序 + 宿主 `unresolvedItems.items`；合并为空必须有宿主 `emptyAttestation`。未决不消音，Phase C 继续阻断。

共 **28 个显式宿主/合并缺口码**（脚本清单与源码一致），另有 v66 的 51 个投影观察码与 18 项上下文未建立清单。它们不是新冻结契约，只是 S5 内部工作类型/拒绝码。

## 3. 验证

新增 `S5UpstreamSupplementsTest` **17 条**：
- 完整显式补充→经未改动 Phase A/B/C→唯一小节/单事件候选 Score 成功，voice/note_id/dots/accidental 正确；
- 空 supplement 暴露全部缺失并拒绝；null supplement 不造 evidence；结构缺口与源语义硬缺口不能被补充修复；
- dots 冲突保留来源并拒绝；property ref 不符拒绝；
- `chordGroup=Present` 写回局部标签并产出共享全局 chord_id；显式延音边产出合法首/尾 `TieState`；显式连音与宿主 context 一致才通过、不等拒绝；
- 来源 pending 原样保留且阻断；空未决/空属性列表缺凭据拒绝；`ties/slurs=null` 与显式空表区分；
- 未知小节/事件地址、事件声部不在小节列表、来源指号与宿主指法冲突均阻塞；显式 voice/accidental 正确带入；确定性与不改入参。

**实测**（JDK 21、Android SDK）：`:core:recognition:jvmTest` **23 套件 / 292 测试 / 0 失败 / 0 error / 0 skipped**（v66 275 + 17）；`:tools:recognition-cli:test` **7 套件 / 26 测试 / 0 失败 / 0 error / 0 skipped**（既有）；`:core:recognition:compileKotlinIosArm64`、`compileKotlinIosSimulatorArm64`、`compileAndroidMain`、`checkCoreDependencies` 通过。**未跑 native/Android 测试**（D-090 既有 commonTest JVM-only `.format` 未修）。17 条全部是显式合成页包/宿主补充/显式上下文，不是实际模型或产品实跑。

独立证据：[v67 证据](evidence/route-detector-2026-12-22-v67-s5-host-supplements/README.md) 的只读脚本 `audit_s5_supplements_v67.py` 核对 JUnit（17 条、23/292、7/26）、28 个宿主缺口码、纯 KMP、确实调用未改动的候选合成器，以及 8 个既有 S5 源文件 + 3 个冻结契约文件 SHA-256 未变。报告 `s5-host-supplements-v67-audit.json` SHA-256 `a63fb47bcfdd0ceac214a4d18d8eeef8da01eadaf8c510146a8b5c9c7f36ba50`；仓库根与 `/tmp` 两次 stdout 逐字节相同。

## 4. 边界与下一轮（v68）

**未做**：未从真实产品导入/编辑状态构造 `S5ScoreAssemblyContext`（18 项仍需调用方显式提供）；未把页包/补充接进真实 host、runner、CLI 或 `FailClosedScoreAssembler`；未调模型、未实际扫描、无速度/准确率/AcceptedPage/产品证据包；未修 D-046–D-092（D-090/D-092 保持）；不改冻结契约/旧 finalizer/S4/runner/CLI/产品。候选 Score 仅内部显式证据验收；带和弦的严格 JSON Schema 仍受 D-092 影响，不宣称通过。

**下一轮 v68（不等确认）**：推进 Phase D 第三段——只读审计产品现有导入/编辑/扫描运行时的真实状态字段，映射到 S5 的 18 项整谱上下文（身份/修订/meta/来源与资产/历史/调弦/capo/TPQ/parts/偏移/结构/小节级标记/unparsed 等）；凡实际状态没有或无法证明的（尤其非标定弦完整快照、空列表凭据、时间戳），用可确定的纯 KMP 显式适配器承载并保持阻塞，不默认造值。仍不切 FailClosed/CLI/产品，不声称真实识别或 K1–K6。
