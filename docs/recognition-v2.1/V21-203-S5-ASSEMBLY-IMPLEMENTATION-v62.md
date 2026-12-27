# V21-203 / S5 · V21-501：显式上下文入口与 Phase A 实现（v62）

日期：2026-12-22。计划出处：v61 §5 下一项 / [ROUTE-v2.3 §68](ROUTE-v2.3-SYMBOL-DETECTOR.md)：按 v61 的 15 项惯例处理与用户 2026-12-22 QQ 裁定，把 S5 显式上下文改为可实施规格并落第一段纯 KMP 代码（上下文准入）。

> **状态：部分实现，尚不能产 Score。** 本轮新增纯 KMP 上下文准入（Phase A）与 11 个 JVM 单测，**未改冻结契约**，未改既有 `ScoreAssembler`/`FailClosedScoreAssembler` 的签名或行为，未接模型/CLI 产品路径，未造 Score、AcceptedPage、证据包或 MusicXML。v57 的 30 条 S5 端到端待实现测试仍是 `executed=false/passed=null`（**0/30**）；本轮 11 条是新的入口门槛单测，不能冒充它们通过。

## 1. 用户裁定（沿用 v61，不再询问）

- **定弦（UC-01）**：标准定弦是默认；谱面没有标非标准定弦就按标准定弦；谱面标了非标准定弦就按谱面标注的来。按客观谱面事实处理，不需要用户批准。**未知 `tuning_id` 本身不再导致拒绝**；但若谱面已标非标准却快照缺失/不完整/自相矛盾，必须阻塞，不能悄悄回到标准。
- **常规口径（UC-02）**：其他常规乐理、技术口径按国际惯例和现有契约自行处理，不把问题抛给用户。

## 2. 新增的 S5 上下文模型（`core/recognition/.../assemble/S5ScoreContext.kt`）

这些是 S5 内部的**未冻结工作类型**，不是新契约，也不写进任何现有 schema。既有 `ScoreAssembler.assembleScore(pages)` 保持原样，仍由 `FailClosedScoreAssembler` 返回 `score=null`。

| 类型 / 字段 | 含义与规则 |
|---|---|
| `S5ScoreAssemblyContext` | 显式上下文的全部字段均可空；`null` 表示没提供，不能当作空数组/0/默认值。 |
| `scoreId: String?` | 宿主/乐谱库稳定 ID；空或页号形状 `pNNN` 拒绝；不从页号/标题/时间/随机数补。 |
| `scoreRevision: Long?` | 显式修订号 ≥1；纯装配不自增。 |
| `meta: ScoreMeta?` | 整对象缺失拒绝；已提供时各子字段可以全为 null；不从 OCR 标题猜。 |
| `source: ScoreSource?` | 本 S5 OMR 路径只接受 `provenance=omr`、`type=image/pdf`；必须有非空 `source_file_ref` 和非空 `raw_assets`；每个资产要有非空 `asset_id`/`file_ref`、64 位小写 hex `sha256`、正宽高。真正字节哈希核对属于宿主/证据层。 |
| `tuning: S5TuningEvidence?` | `NotMarkedInVerifiedScore` → 使用标准六弦快照；`Declared(Tuning)` → 使用谱面标注的完整六弦快照（不看 id 白名单）。 |
| `capo: Int?` | 必须显式；`0` 才表示无变调夹；范围 0..24。 |
| `ticksPerQuarter: Int?` | 必须显式；范围 24..3840；不自动选 480/960。 |
| `parts: List<Part>?` | 至少一个；`part_id` 非空且唯一；`staff_count` 为 1 或 2；不按页数合成默认声部。 |
| `writtenToSoundingSemitonesByPart: Map<String, Int>?` | 书写→发声的半音偏移按声部显式给出（不含 capo）；键必须与 `parts` 的 id 集合完全相等。显式 `-12` 合法，省略不默认。 |
| `revisionHistory: S5VerifiedList<RevisionEntry>?` | 显式空 + 非空 `emptyAttestation`（宿主“尚无历史的新记录”）可通过；缺输入阻塞，不补造条目/时间戳；每条 `revision` ≥1 且不重复、`actor`/`change_kind` 非空、时间戳严格 `YYYY-MM-DDTHH:MM:SS(.f1..9)?Z` 且日期时间合法（无小写 t/z、无时区偏移、无闰秒）。 |
| `playbackMap: S5VerifiedPlayback?` | 必须显式；repeats/voltas/jumps 全空时必须有非空 `emptyAttestation`。 |
| `slurs` / `tempoMap` / `keySignatures` / `timeSignatures` / `rehearsalMarks` / `unparsedNodes` / `harmonies` | 均为 `S5VerifiedList<T>?`；字段缺失阻塞；列表空必须有非空 `emptyAttestation`（已证没有）；非空不需要空证明。`harmonies` 在冻结 Score 虽可选，但缺省不表示原谱没有和弦，所以本入口要求显式给值或已证空。 |
| `S5ContextAdmissionResult` | `admitted`、`derivedVersion`（准予时才为 `MODEL_VERSION`）、`resolvedTuning`（准予时给出标准或标注快照）、确定性顺序的 `rejections`（`code` / `field` / `detail`）。 |

**标准定弦常量**（由 `MODEL_VERSION` 派生）：`tuning_id=standard`，弦 1..6 的空弦 MIDI 为 `64,59,55,50,45,40`（E4、B3、G3、D3、A2、E2）。只在 `NotMarkedInVerifiedScore` 时自动采用；不把标准定弦写回输入页。

**已实现的主要拒绝码**（全部是 S5 入口设计码，当前只在 Phase A 使用）：`missing_context`、`missing_or_unproven_context`、`unproven_score_id`、`unsupported_provenance_for_omr_path`、`unsupported_source_type_for_omr_path`、`unverified_source_asset`、`tuning_snapshot_inconsistent`、`invalid_capo`、`invalid_ticks_per_quarter`、`parts_required`、`invalid_part_identity`、`parts_duplicate_or_unproven`、`invalid_part_staff_count`、`empty_collection_unproven`、`invalid_history_entry`、`invalid_history_timestamp`。

## 3. 本轮边界能做到什么

- Phase A 只判定“显式上下文本身是否完整、自洽、可进入下一阶段”，**不产生任何 Score/Measure/Event**。即使 `admitted=true`，也不代表页面数据齐备，更不代表 S5 或产品可用。
- 旧路径保持不变：`ScoreAssemblyAuditor` 审计仍报告原四组 `policyGaps`；`FailClosedScoreAssembler` 仍恒 `score=null`。没有修改 `ScoreAssemblyAudit.kt`、`FailClosedScoreAssembler.kt` 或 `RecognitionServices.kt`。
- 本轮未实现：小节时序/弱起/连续累计、显示小节号映射、有理数 tick 换算、书写→发声音高（`writtenMidi + explicitWrittenToSoundingSemitones + capo`）、书写名规则、全局唯一 `note_id` 映射与引用改写、跨页 tie/slur、反复/房/跳转范围、key/time 作用域、观察不自动改写、无损账本条目、页面数据到 Score 对象构造、与既有 `ScoreSemantics.validate` 的接入及 v57 30 条测试。

## 4. 验证（实际执行）

命令（JDK 21；Android SDK 指向本机 `/Users/kevin/Library/Android/sdk`）：

```bash
./gradlew :core:recognition:jvmTest :core:recognition:compileKotlinIosArm64 \
  :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain \
  checkCoreDependencies --console=plain
./gradlew :tools:recognition-cli:test --console=plain
```

- `:core:recognition:jvmTest`：**13 套件 / 183 测试 / 0 失败 / 0 error / 0 skipped**（既有 12 套件 172 条 + 新 `S5ContextAdmissionTest` 11 条）；新增测试覆盖：有效上下文、缺上下文与缺字段、标准/谱面非标定弦、坏定弦不回落标准、身份/修订、OMR 来源与资产、空历史凭据与坏 RFC3339、capo、TPQ、parts 与偏移表、空集合已证空。
- 本轮补跑 `:tools:recognition-cli:test`：**7 套件 / 26 测试 / 0 失败 / 0 error / 0 skipped**（既有测试；未新增 CLI 行为）。
- JVM main、iOS arm64、iOS simulator arm64、Android main 编译通过；`checkCoreDependencies` 通过。
- **未执行 native 测试**（D-090 既有 commonTest 的 JVM-only `.format` 仍使 iOS 测试编译不过，本轮未修）；不宣称三端测试金字节实跑。未跑 schema 探针、未重跑 v58/v59，也不把既有 183/26 冒充 30 条 S5 测试。

## 5. 下一轮计划（v63，不再等用户）

1. **Phase B（页面到 Score 语义）**：在 `assemble/` 增补显式证据类型与纯函数：`S5MeasureEvidence`（页/系统/行内小节号定位、显示 `number`、`start_tick`/`duration_ticks`、每小节 voice↔part/staff 绑定；首小节从 0、后续连续累计）与 `S5EventDisplayEvidence`（按页/系统/小节/事件给 `accidental_display` 等打印事实，观察只作辅助、不自动改写；缺事实阻塞）。实现精确有理数×显式 TPQ（整除不取整、装饰音 0）、书写名用 `PitchCodec.writtenName` 规则、`soundingMidi = writtenMidi + explicitWrittenToSoundingSemitones + capo`（越 0..127 拒绝、capo 只加一次）、稳定全局 `note_id`（页/系统身份+局部 id）与引用改写。
2. **Phase C（合成与总验收）**：把 Phase A 上下文、Phase B 页面事实拼装为 `Score` 候选（仍不改冻结契约），先过内部全部门槛，再交既有 `ScoreSemantics.validate`（不修改该校验器）及冻结 `score.schema.json` 验收；按 v57 30 条逐条落地并如实标记执行，另补 I-05 `measure.number`、I-14 `harmonies` 两条验收计划。
3. 在以上完成前，`FailClosedScoreAssembler` 与旧 CLI/产品路径不动，不宣称 S5、自动校核、准确率/速度或 K1–K6 完成。

## 6. 证据与边界

- 代码提交 `511cf40d`：`S5ScoreContext.kt`（356 行）+ `S5ContextAdmissionTest.kt`（270 行）。本文件为 A0 文档，与代码提交分开。
- 新登记产品缺陷：0；D-046–D-091 不变。`tuning` 按 UC-01 的代码落实只在 Phase A 入口，尚未在完整装配中生效；v60 仍作历史证据，v61 为口径收口。
