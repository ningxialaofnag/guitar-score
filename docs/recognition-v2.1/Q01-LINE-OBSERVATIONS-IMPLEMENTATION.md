# Q-01 `LineResult 1.1` 双版本解析与 observations 实现记录

日期：2026-12-22。用户明确批准「开始 A0 契约、双版本解析实施」（Q-01 / RFC-2026-008），并授权按既定计划继续、不必逐项再等确认。本记录对应 V21-203 接入准备落地；**批准不等于已经产出了 observations，更不等于准确率/产品 K1–K6 达标**。

## 1. 已落地的契约（A0）

- 新增 `contracts/recognition/schema/line-result-1.1.schema.json`，实例版本 `recognition.line_result/1.1`，文档版本 `1.1.0`。冻结的 `line-result.schema.json`（1.0）未改，1.1 是追加版本。
- 1.1 在 1.0 原有字段上新增必填 `observations[]`；observations 为 8 种 kind 的严格 `oneOf`：`accidental`、`stem`、`finger_left`、`finger_right`、`barre`、`volta`、`tuplet_group`、`octave_shift`。`measures[].events[]` 仍是最终语义权威。
- 契约 README 落定 Q-01 审阅口径：
  - O-01：`confidence` 必须是同 kind/同对象 producer 分，不是校准概率；没有就省略，不复用错类/子对象分，不把几何真值写 1.0；
  - O-02：`bbox` 是完整观察对象，不用邻近标签/数字/端点顶替；barre 约定须固定；空 `event_ids` 只表未关联，不表无影响；
  - O-03：`normal` 必须独立证成，不从 `actual` 猜；未证前不输出 tuplet_group；
  - O-04：八类不是全谱符号全集；
  - O-05：S4 不允许静默删 observation；删除被引用事件/破坏 note-only 引用的替换保守拒绝/回滚；
  - O-06：`accidental/stem/finger_*/barre/octave_shift` 非空引用仅 note；`tuplet_group/volta` 可引用 note 或 rest。
- `contracts/recognition/validate_recognition_schemas.py` 已纳入 1.1 schema 哨兵校验（5 个 schema）。外部 Draft 2020-12 `check_schema` 五份均通过；`contracts/.snapshot` 已由 A0 重盖章。

## 2. 已落地的 KMP（A6）

| 文件/层 | 实现 |
|---|---|
| `contracts/RecognitionContracts.kt` | 新 `LINE_RESULT_1_1` 常量、`SUPPORTED_LINE_RESULTS`、`LineObservation` sealed interface 及 8 个 typed data class；`LineResult.observations` 默认空表 |
| `identify/LineResultParser.kt` | 先按 `schema_version` 分派：1.0 保持原 12 个根键且拒绝 observations；1.1 必填 observations。严格解码各 kind、可选 nullable 字段、枚举、数值范围、bbox、唯一 observation id、event_ids 唯一/存在/主体类型；未知版本、额外字段、缺字段均拒绝 |
| `validate/RecognitionRuleValidator.kt` | R-09 接受明确的 1.0/1.1 版本集合；1.0 出现 observations 报错；1.1 检查 observation id 唯一、bbox/confidence、必填 event_ids、重复引用、悬空引用和 note/rest 主体约束（S4 改后复验同样生效） |
| `verify/S4VerificationEngine.kt` | 保守 O-05/O-06 防护：被 observation 引用的事件不可 `RemoveEvent`；被 note-only observation 引用的 note 不可 `ReplaceEvent` 为 rest/非 note。无关 observation 在合法删除其他事件时保留 |
| `evidence/RecognitionCache.kt` | `canonicalLine` 对 1.1/非空 observations 追加完整确定性的 observation 段（id/kind/bbox/confidence/event_ids/各 kind 字段），使 S4 cache key 与证据 line fingerprint 绑定 observations；合法 1.0 空 observations 指纹保持原路径 |

**没有做**：没有改 S5/ScoreAssembler，没有生成 `LineResult`/Score/MusicXML/AcceptedPage/证据包，没有改 detector/阈值/模型/产品按钮。R-04/R-05/R-08 旧事件语义规则未伪装成已消费 observations；它们未来使用观察项需另行定义并测试。

## 3. 验证

```bash
JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home \
  ./gradlew :core:recognition:jvmTest --rerun-tasks
```

- `:core:recognition:jvmTest --rerun-tasks`：**10 套件 / 140 测试 / 0 失败 / 0 错误 / 0 跳过**（实现前 129）。新增覆盖：1.1 8 类解析、1.0 拒绝 observations、1.1 缺 observations、重复 observation id、悬空/重复 event_ids、note-only vs rest、非法枚举；R-09 版本/引用/重复；S4 被引用事件删除/note→rest 拒绝与无关 observation 保留；fingerprint/S4 cache key 随 observations 变化。
- 编译：`:core:recognition:compileKotlinJvm`、`:core:recognition:compileKotlinIosArm64`、`:core:recognition:compileKotlinIosSimulatorArm64`、`:core:recognition:compileAndroidMain` 与 `checkCoreDependencies` 均通过（Android 使用 `ANDROID_HOME=$HOME/Library/Android/sdk`；KMP core 无平台依赖）。
- 契约：`python3 contracts/recognition/validate_recognition_schemas.py` -> 5 schema OK；Draft 2020-12 元校验 5/5 OK。
- G0 结果（2026-12-22）：
  - A0 契约批次（`39627f21..68a987e5`，5 文件 / 57 行）：写权、依赖、core 无平台依赖、契约快照、提交格式、改动规模均通过；仅既有 `T-XXXX` 卡号检查失败。
  - A6 实现提交 `4212dc00`（9 文件 / 616 行）：写权、依赖、core 无平台依赖、契约快照、提交格式、改动规模均通过；仅既有 `T-XXXX` 卡号检查失败。
  - 首次 A0 提交后为消除 schema 行数膨胀，随后将新 schema 压缩为单行并重盖章；本报告按最终净变更和最终快照复核。D-085 未修。

## 4. 边界与后续

- v38–v41 的真实证据结论在当轮不变：当时 **0/8 类可完整诚实填充 observation**。本次 Q-01 实现只落契约/解析/校验/防护，不代表其余类别已有 producer。**后续 v45 已补首个真实 `accidental` producer 并接入 local-detector worker（真实 p001 4 系统 5 条合法 observations；见 [V21-203-ACCIDENTAL-OBSERVATIONS.md](V21-203-ACCIDENTAL-OBSERVATIONS.md)）**；其余 7 类仍缺同 kind 分数、实体符干框、手别语义、整对象几何等，继续按证据边界推进。
- 用户已授权继续按既定计划，不再逐项等确认；后续可继续在已批准方向内推进 raw→observations 的正式 producer/验证和 S3/S4/S5 边界，但不得把夹具/合成值冒充真实识别，也不得把历史 99.62% 音高子集当产品验收。
- 关联：`ROUTE-v2.3` §48–§50、`IMPLEMENTATION-PLAN.md` V21-203、`contracts/recognition/README.md`、v42 接缝审计、v43 夹具矩阵。
