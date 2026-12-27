# V21-203 / S5 · V21-501：Phase D 上游字段适配审计与只读投影（v66）

日期：2026-12-22。计划出处：[v65 §5 下一项](V21-203-S5-ASSEMBLY-IMPLEMENTATION-v65.md) / [ROUTE-v2.3 §71](ROUTE-v2.3-SYMBOL-DETECTOR.md)。用户 2026-12-22 指示既定计划连续推进，常规口径按契约/国际惯例自行处理，不等确认。

> **状态：Phase D 第一段完成——上游已验证页包到 S5 工作类型的只读投影与字段缺口审计已落纯 KMP，17 条测试通过。仍不产 `S5ScoreEvidence`/Score，未接真实模型输出或产品路径。** 只映射上游明确存在的事实；缺少的 S5 必填事实 51 类缺口全部显式记录。**S5CTX-01..30 上一轮 30/30 是显式合成证据验收，本轮没有新增真实识别结果、准确率、速度或 K1–K6 宣告。**

## 1. 输入与结论（`S5UpstreamProjection.kt`，406 行）

输入是 `List<PageBundleVerificationResult.Verified>?`（页 finalizer/验证器已核过的 manifest + page result + evidence），不是裸模型文本。输出 `S5UpstreamProjectionResult` 含：页/系统/小节投影、**部分** `mappedMeasures` / `mappedEvents` / `partialEventProperties`、原样保留的 `unresolvedItems`、确定顺序的 `gaps`（51 个稳定代码）以及 18 项 `contextNotEstablished`。函数只读，不读时钟/文件/网络，不调模型/S4，不改入参。

**先判结构，再投影**：输入为空/页号不从 0 连续/页身份或来源哈希/预处理版本/证据页身份不一致/系统数或系统身份与 manifest 不符 → 返回空投影，只留缺口。之后才按原页→原系统→小节/事件顺序映射，不重排、不补页、不补小节。

## 2. 字段审计：能确定搬运的与不能搬运的

| 上游字段（Verified 页包） | 本轮处理 | 依据 / 缺口 |
|---|---|---|
| `manifest.page_index/page_id`、`result.page_index/page_id/source_hash/preprocess_version/manifest_sha256`；`manifest.systems[]` 列表顺序与 `system_id/crop_sha256/order` | 映射到 `S5UpstreamPageProjection/SystemProjection`；小节地址和事件引用用显式页/系统下标与行内下标 | 页包已核；`systemIndex` 取 manifest systems 列表位置，`manifestOrder` 原值保留；不一致直接拒绝，不重新编号 |
| `measure.number`（整数） | `displayNumber = number.toString()` | 只改显示值的类型表示，不推号、不补“12a”等来源没有的后缀 |
| 小节名义时值 | **不映射，`missing_measure_duration`** | `RecognitionMeasure` 无名义时值字段；v63 起禁止用拍号/最长事件/固定 4/4 反推。`mappedMeasures.durationQuarters` 保持 null |
| `event.voice`（字符串）、`staff`（1..8） | **不构造 `S5VoiceBinding`，`missing_voice_binding`** | 缺 `partId` 与整数 `voiceIndex`；按行内每个 (staff, voice) 报缺口，不把 "1"/"upper" 猜成整数，也不假定只有一个 part |
| `event.id/rest/kind/grace/step/alter/octave` | 映射到 `S5LocalNoteRef`（经 `mappedEvents` 字段）与 `S5EventEvidence` 对应字段 | 字符串 pitch step 只接受 A..G；`kind` 与 `rest` 冲突、休止符同时带书写音高、非休止符缺 step/alter/octave 均记缺口，原值保留 |
| `event.onset/duration` 精确有理数字符串（也允许 null） | 解析为 `S5QuarterDuration`，**保留原分子/分母**（如 `2/4` 仍是 2/4） | 仅接受契约正则允许的整数/有理数；负值、非法分母/格式、Long 溢出记 `invalid_upstream_rational`；null 分别记 `missing_event_onset`/`missing_event_duration`；本轮不做 tick 换算、不四舍五入 |
| `event.dots`（契约必填整数 0..3） | `0 → S5PrintedFact.VerifiedNone`；正数 → `Present(dots)`；负数记缺口 | 0 是来源明确携带的附点数，不是“缺字段默认 0”。本轮只写入**部分** `S5EventPropertyEvidence.dots` |
| `event.type` 仅对 `grace=true` | 非装饰音：`graceType/graceSlash/graceStealTime` 均 `VerifiedNone`（不适用）；装饰音：非空 type → `Present(type)`，null → `missing_grace_type` | 非装饰音的普通 type 不是 grace_type；`graceSlash`/`graceStealTime` 对装饰音仍无字段 → 缺口 |
| `event.accidental_display` / 印刷临时记号 | **恒 null，`missing_accidental_display`** | `RecognitionEvent` 无此语义字段；v1.1 `AccidentalObservation` 只辅助，v63 明确不填入 alter/accidentalDisplay；本轮不提升观察 |
| `chord_id` / 符尾组 | **恒 null，`missing_chord_group` / `missing_beam_group`** | LineResult 无组标识；不把同时发声音、notehead 或同拍猜成和弦/符尾组 |
| 其余 Event 属性：articulations、ornaments、techniques、dynamics、velocity、stem_direction、fingering、review_status | **全部 null 并逐项记缺口** | 来源无这些字段；`tech`/`finger_left`/`finger_right` 是自由文本或部分指号，不能升级成 `Techniques` 子结构、`Assigned/NotAssigned` 或印刷事实；`review_status` 不拿 pending 情况替代，pending 另走未决账本 |
| `tuplet`、`notehead`、非空 `tech`、非空左右手指号 | 原值留在来源投影；分别记 `tuplet_not_mapped` / `notehead_not_mapped` / `tech_text_not_structured` / `fingering_text_not_assignable` | 冻结 Score 无对应 tuplet/notehead 字段或无法结构化；不删、不猜、不冒充已映射 |
| `tie.start/stop`、`slur.start/stop/kind` | **不配对、不生成 `S5TieEvidence/S5SlurEvidence`**，有端点事件即记缺口 | 上游只有逐端布尔值和可空 kind，没有延音组/端点对/slur_id；不按同音相邻、栈或最近端点自动配对（F-03 两套关系仍分离） |
| `measure.texts`、`unknown_symbols`、`warnings`、manifest `warnings` | 原值留在 `S5UpstreamMeasureProjection.source` / page 投影；逐项缺口 | 自由文本不推出 tempo/rehearsal/meta；未知符号缺 UnparsedNode 的父路径、来源格式、原始片段，不能伪造 `raw_fragment`；告警不静默吞 |
| `line.observations`（v1.1） | 原样在 Verified 输入中；不写 S5 语义字段，每条 observation 记 `observation_not_mapped` | 仅辅助证据；不把 glyph/direction/指号观察变成事件 alter、accidental、stem、fingering |
| `line.uncertainties`、`evidence.pending_list`、`evidence.violations` | 按线顺序 uncertainties → pending → violations 原样装成 `S5UnresolvedEvidence`；逐条记缺口 | 保留原对象/编号/原因，未决阻断；空列表只表示来源没有报告，**不是** S5 `S5VerifiedList` 的空凭据 |

**边界**：文本/未知符号等原始信息并未丢弃在投影里；它们只是不能变成冻结 Score 的字段，因此有显式缺口。`unresolved_items` 的已证空凭据必须由宿主显式给，本轮不给默认。

## 3. 整谱上下文尚不能建立（18 项）

`S5UpstreamProjection.CONTEXT_NOT_ESTABLISHED` 固定列出：`score_id`、`score_revision`、`meta`、`source`、`revision_history`、`tuning`、`capo`、`ticks_per_quarter`、`parts`、`written_to_sounding_semitones_by_part`、`playback_map`、`slurs`、`tempo_map`、`key_signatures`、`time_signatures`、`rehearsal_marks`、`unparsed_nodes`、`harmonies`。页包只含其中来源哈希、像素尺寸、调号/拍号/速度文本、音符指号等局部材料，不能单独构成满足 Phase A 的完整显式上下文；本轮不构造 `S5ScoreAssemblyContext`，不让宿主不存在的值取默认，**调弦仍按用户裁定——未标非标即标准，标了按谱面完整快照；常规口径按契约/国际惯例**。

## 4. 验证与独立证据

- 新增 `S5UpstreamProjectionTest` **17 条**：地址/顺序/有理数原样、非法/缺失有理数、dots=0 与 grace 适用性、grace type 有/无、观察不提升、未决原顺序保留、空未决不是凭据、无对应字段不静默丢、文本/未知符号/告警保留、多页多系统不重排、页序/重复页/身份不符 fail-closed、重复事件 id/kind-rest 冲突/休止带音高、voice 仅按 (staff, voice) 缺口不猜整数、投影部分清单仍不能产候选 Score、确定性与不改入参。**全部使用显式合成 Verified 页包，不冒充真实模型/页扫描。**
- 实测命令与结果：`:core:recognition:jvmTest` **22 套件 / 275 测试 / 0 失败 / 0 error / 0 skipped**（v65 258 + 新 17）；`:tools:recognition-cli:test` **7 套件 / 26 测试 / 0 失败 / 0 error / 0 skipped**（既有）；`:core:recognition:compileKotlinIosArm64`、`compileKotlinIosSimulatorArm64`、`compileAndroidMain`、`checkCoreDependencies` 通过。**未跑 native/Android 测试**（D-090 既有 commonTest JVM-only `.format` 未修）；不宣称三端金字节/真实模型实测。
- [v66 审计证据](evidence/route-detector-2026-12-22-v66-s5-upstream-adapter/README.md) 的 `audit_s5_upstream_v66.py` 只读核对：JUnit 的 17 条投影测试与 22/275、7/26 总数、51 个缺口码清单与源码一致、无 Score 合成/无 JVM-only import、7 个冻结契约/页识别源码哈希未变。报告 `s5-upstream-v66-audit.json` SHA-256 `14e7cd219efdad85e471a8f6b1a8cbb162243e42e953082644a87cc61a2be806`；仓库根与 `/tmp` 两次 stdout 逐字节相同。

## 5. 边界与下一轮（v67）

**未做**：没有把 `S5UpstreamProjectionResult` 变成完整 `S5ScoreEvidence`；没有 `S5ScoreAssemblyContext` 的宿主装配/已证空/定弦/TPQ/parts/偏移/结构等输入；没有把缺的 measure duration、voice binding、Event 属性、延音/连音成对与组证据补上；没有实际模型输出、AcceptedPage/整本页包到 S5 的业务路径；`FailClosedScoreAssembler`/CLI/产品仍恒 `score=null`；未修 D-046–D-092（D-090/D-092 保持）；不改任何冻结契约/旧 finalizer/S4/runner/CLI/产品。

**下一轮 v67（不等确认）**：进入 Phase D 第二段——定义并实现 S5 内部**显式宿主补充证据**入口（仍纯 KMP）：对 v66 已列缺口按稳定事件/小节地址要求来源人员或上游给出显式值（小节名义时值、voice↔part/staff/voiceIndex 绑定、Event 属性证据、延音/连音成对与组、已证空凭据等），逐项核验且冲突/悬空/未提供保持阻塞；只有 v66 投影+显式补充能覆盖全部 S5 必需事实且通过 Phase A/B/C 与未改动 validate 时，才产内部候选 Score，仍不切产品、不宣称 K1–K6。
