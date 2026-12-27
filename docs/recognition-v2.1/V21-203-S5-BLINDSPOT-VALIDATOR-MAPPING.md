# V21-203 / S5 · V21-501：v58 三十二个 Schema 盲点 × 既有校验器只读映射（v59）

日期：2026-12-22。计划出处：v58 报告 §4「下一轮」/ [ROUTE-v2.3 §64](ROUTE-v2.3-SYMBOL-DETECTOR.md)：把 v58 的 32 个 `schema_blind_spot` 逐项对照仓库已有 `core/semantic` 等通用校验器，区分**已有可复用的装配后不变量**与**必须新增的 S5 专属语义/宿主义务**；只出映射，不改/不接代码、不产 Score。

> **范围**：在证据目录内用只读 Java harness 把 v58 定义的探针构造成冻结契约 DTO，实际调用**未改动、未重建**的既有 `ScoreSemantics.validate(Score)` 与 `validateTabPitch(Score)`。探针只是内存合成见证，不是可接受 Score，不是 S5 实现/测试通过；未改任何 KMP/CLI/契约/规则/producer/模型/产品，未联网、未跑 Gradle、未调用 `ScoreAssembler`/编码器/finalizer。G1/G2 仍待用户裁定，D-046–D-091 不变。

## 1. 结果先看

证据：`evidence/route-detector-2026-12-22-v59-s5-blindspot-validator-map/blindspot-validator-map-v59.json`，SHA-256 `8aa3dfe156fdac5a7a3e08b9e8d2fbe4b166ec9a025355bff334ffd85cd5a973`。仓库根与 `/tmp` 两次运行 stdout 逐字节一致，harness 内部连续两次输出亦逐字节一致；33 个探针（P01 基线 + 32 盲点）全部正常返回、**0 异常抛出**；每个探针的观测 Issue code 列表均等于脚本事先断言。

| 结果 | 探针数 | 含义 |
|---|---:|---|
| P01 基线不报 | 1 | 最小合成形状在既有乐理校验下 0 条；它本来也不判断来源/批准 |
| **REUSE：既有 `validate` 报出** | **7** | 通用不变量能在**装配完成后的 Score** 上抓到这个状态，可作为第二道防线复用 |
| **NEW：既有 `validate` 一条不报** | **25** | 冻结 schema 与既有乐理校验都看不到，必须由 S5/宿主新增专属门槛 |
| `validateTabPitch` 报出 | 0 | 33/33 为 0 条；这些探针没有 string_id/fret，该独立校对器不适用 |

**端到端 S5 测试被既有校验器单独满足：0/30。** 本轮执行 S5 测试 0、新 KMP/CLI 测试 0、未跑 Gradle；上文执行的是 33 次既有校验器调用，不能写成 7 个 S5 测试通过。

**7 个 REUSE 的关键限定**：它们都在 `Score` 已经构造出来之后才运行，只查**结果态**，只能当**装配后的第二道通用不变量**，不能替代 S5 在产 Score 之前对上下文、来源、观察应用、未决状态的专属门槛。例如 P27 只查最终显示号与 alter 是否不一致，查不出显示号是否由 accidental 观察自动写入；P26 只查 Score 内小节下标，查不到页/系统来源顺序与覆盖。把 7 个 REUSE 当 S5 前置能力会漏掉这些来源门槛。

## 2. 可复用的 7 个既有通用不变量（装配后）

| v58 盲点探针 | 测试 | 既有 `validate` 实测报出 | 既有源码位置 | S5 仍必须做的部分 |
|---|---|---|---|---|
| P19-repeat-target-99 | S5CTX-19 | `REPEAT_OUT_OF_BOUNDS` | `checkRepeats` `ScoreValidator.kt:197` | 只映射已验证反复/房/跳转并证明来源；范围通过≠观察有效 |
| P20-slur-dangling-from | S5CTX-20 | `SLUR_NOTE_NOT_FOUND` | `validateSlur` `:655` | 跨行/页成对解析、未闭合与悬空拒绝、空=已证没有 |
| P20-slur-id-unresolved | S5CTX-20 | `SLUR_NOT_DECLARED` | `checkSlurs` `:621` | 同上；声明↔引用双向检查只是结果态兜底 |
| P20-hammer-target-has-right-finger | S5CTX-20 | `SLUR_PITCH_SAME` + `SLUR_TARGET_RIGHT_FINGER_NOT_NULL` | `validateSlur` `:655` | 探针起止是同一事件故同时触发同音错；击中目标右手约束是真检测。跨行/页配对及「右手空仅已证没有」仍须 S5 |
| P21-time-on-missing-measure | S5CTX-21 | `TIME_SIGNATURE_OUT_OF_RANGE` | `checkMeasureDurations` `:139` | 作用域跨页延续；占位 4/4、C、Am 不得无来源写入 |
| P26-measure-index-gap | S5CTX-26 | `MEASURE_INDEX_NOT_CONTIGUOUS` | `checkMeasureStructure` `:112` | 页/系统/小节来源顺序、覆盖、缺页/重复（AcceptedPage 输入）不在 Score 内，须 S5 |
| P27-display-sharp-with-natural-alter | S5CTX-27 | `ACCIDENTAL_ALTER_MISMATCH` | `checkAccidentals` `:800` | 只查最终「显示号↔拼写 alter」一致；**查不出**显示号是否由 accidental 观察自动写入，也不能为缺显示证明背书——「观察不当最终 alter/显示号、缺证明不猜」仍须 S5 |

**两个看起来该报却不报的探针（设计含义）**：

- `P21-default-looking-44`：既有校验把 0 号短小节当弱起（`isPickup`），480 tick 的 4/4 被接受、0 条——所以「无来源的占位 4/4」只能由 S5 来源门槛拒绝，不能指望时长校验。
- `P22-tempo-on-missing-measure`：`ScoreValidator` 完全不读 `tempo_map`，越界小节引用 0 条——tempo 引用/来源是 S5 必须新增的（或在别处正式扩展校验器），不是已有能力。

## 3. 必须新增的 25 个 S5 专属/宿主义务

下表“无报出”= 既有 `ScoreSemantics.validate` 与 `validateTabPitch` 在该合成状态上均 0 条。每个探针完整的 `s5_or_host_requirement` 在报告 `probe_rows[]`。按性质归并：

| 类别 | 探针（测试） | S5 / 宿主必须新增的判定（既有校验看不到） |
|---|---|---|
| 契约常量/身份 | P04-other-semver（04）、P05-id-looks-like-page（05）、P06-revision-high-empty-history（06） | version 对已批常量/兼容范围；score_id 来自显式上下文、禁页号/标题/随机补造；纯装配不自增、与宿主历史一致 |
| 元信息/来源真实性 | P07-title-arbitrary-string（07）、P08-provenance-import（08）、P08-asset-valid-shape（08） | meta 只取已证上下文、OCR 标题不写入；OMR 路径限定 provenance/type；raw_asset file_ref/sha256/尺寸绑定真实源文件，不只看 64 位十六进制形状 |
| 乐器设置 | P09-tuning-unknown-id、P09-tuning-duplicate-string-id（09）、P12-parts-duplicate-id、P12-voice-dangling-part（12） | tuning_id 已批或显式快照、未知不回退默认、六弦自洽、弦号唯一；part_id 唯一；voice.part_id 必须存在（既有校验器不读 tuning/parts 引用） |
| 音高书写↔发声 | P13-wrong-octave-in-range、P13-name-disagrees-step（13） | 按已批换算与显式上下文核对 `pitch_midi` 与 step/alter/octave/pitch_name（capo 只加一次）；音名由书写拼写规范生成/核对，不直接收模型字符串。既有校验不比较 MIDI 与拼写 |
| 时值/时序 | P14-rounded-looking-integer（14）、P15-first-measure-starts-999（15）、P16-history-bad-timestamp、P16-history-empty（16） | 有理数时值换算不取整；小节 start_tick/duration 从已证时序构造与累计（既有只查内容溢出/拍号长度，且 0 号短小节有弱起豁免）；自己严格解析 RFC3339 UTC，不靠本机缺失的 schema format；初始空历史政策 |
| 占位与「缺失≠已证没有」 | P17-placeholder-shaped-zeros（17）、P18-playback-explicit-empty（18）、P22-all-mark-collections-empty（22） | 缺时值/onset/voice 不得填 0 默认、保留缺失凭据；保留 `barline_end=unknown`，空 playback_map 不等于已证无反复；tempo/rehearsal/harmony 空集合只在已证没有时可接受 |
| 未决/无损/唯一 | P23-unparsed-empty-raw（23）、P24-duplicate-note-id（24）、P25-pending-review-status-accepted（25）、P28-optional-articulation-present（28） | unparsed_nodes 用上游无损账本要求真实非空片段/路径/顺序；全局唯一 note_id 与引用同步重写（既有 `eventById`/`associateBy` 会静默覆盖重复 ID，不报）；pending/uncertainty/violation 运行时保留并阻塞；articulations 等可空属性不得静默丢失上游内容或观测 |
| 拍号/tempo 来源与引用 | P21-default-looking-44（21）、P22-tempo-on-missing-measure（22） | 占位 4/4 的来源门槛（弱起豁免导致不报）；tempo 小节引用/来源（`ScoreValidator` 不检查 tempo_map） |

逐条（32 行）表格、每条既有校验器原始 Issue（code/severity/measure_index/note_id/message）与既有测试级汇总见报告 `probe_rows` / `per_test`（有盲点的 23 个测试：5 个至少一个 REUSE，18 个全部 NEW；另 7 个测试 S5CTX-01/02/03/10/11/29/30 无盲点探针，不在本轮）。

## 4. 其它既有工具为何不能再抵扣

- `contracts/validate_schemas.py`：只验 schema 文件自身（Draft、`$ref`、`additionalProperties`、结构哨兵），不校验实例；v58 已验的冻结 Score/Event schema 是唯一实例层通用形状门。
- `core/recognition/validate/RecognitionRuleValidator.validateLine(LineResult)`：识别行层的 R-01…R-13（含 v47 accidental 观察点对点 R-04），消费 `LineResult` 不是 `Score`，不适用这 32 个 Score 探针；S3 能提前阻挡部分上游问题，但不能替代 S5 对冻结 Score 的语义/来源检查。
- `tools/score-lint check`：`Pipeline.load` 强制 MusicXML 输入再导入成 Score，然后调同一个 `ScoreSemantics.validate`；不读冻结 Score JSON，不是第二套不变量。
- `ScoreSemantics.resolveAccidentals`：issues 是 `validate` 的子集（`ACCIDENTAL_PIPELINE_CODES`），无新判据。
- `PlaybackExpander`：是展开器不是校验器，未调用；本映射不主张展开结果能发现这些盲点。

## 5. 结论与下一步

1. **可复用的只有 7 个结果态通用不变量**（反复范围、连音线引用/端点/目标右手、拍号引用范围、小节下标连续、显示号↔alter 一致）；S5 设计应把它们列为装配后必跑的第二道门（或由批准的校验管线保证必跑），不要重写同样逻辑。
2. **25 个是 S5/宿主必须新增的**：其中真正的「乐理关系」只占一小部分，多数是**来源/上下文/换算/未决保留**，单靠给 `Score` 加校验或改 schema 解决不了；v57 提案要求保留显式来源凭据/宿主导入账本/上游无损账本的判断继续成立。
3. **不能因 7/32 已能被通用校验器报出就宣布 S5 有 7 条测试可过**：端到端 S5 测试仍 0/30，且 REUSE 探针的 S5 来源义务仍全在。
4. **下一轮仍 V21-501，用户批准 G1/G2 政策前只读**：把本映射并入 v57 提案 §7 的批准包——按既有 REUSE 职责分工（S5 只做前置门槛+调用已既有通用校验），把 25 条 NEW 归入 G1/G2 分项决策清单（每条注明要批准哪条政策、不批的缺失行为与可测拒绝路径）；不实现、不造 Score/证据。

## 6. 边界与复现

- 报告含：v58 报告/脚本哈希、harness 哈希、4 个 `core/semantic` 源文件哈希、所用全部 jar（含 `core/semantic/build/libs/semantic-jvm-0.1.0-SNAPSHOT.jar`，SHA-256 `5364ab4c…a230`；**它不在已安装 CLI 的 lib/ 中**，harness 将其置于 classpath 首位；源码最后改动 2026-12-19、jar 构建 2026-12-21，未重建）、方法（调用了什么/没调用什么、harness 跑 2 次同字节、Gradle 未跑）。
- 探针 JSON 仅在运行时临时目录内生成并清理，不提交任何 Score 文档；未造 AcceptedPage/证据包/MusicXML/真实识别结果。
- 复现：

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
PYTHONPATH=/tmp/gs-jsonschema python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v59-s5-blindspot-validator-map/audit_blind_spots_v59.py
```

- **新登记的问题**：无新产品缺陷，D-046–D-091 不变，Q-02/Q-06 仍待用户裁定；新增的只是设计映射证据（7 REUSE / 25 NEW），不是 S5 实现或 bug。
- **下一轮计划项（仍在 V21-501，批准前只读）**：按第 5 节第 4 条，把 25 条 NEW 按 G1/G2 决策分项整理成批准清单（每条：政策问题、建议选项、不批时的拒绝/阻塞行为、对应 v57 待实现测试），不实现、不产 Score。
