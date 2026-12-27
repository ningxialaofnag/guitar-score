# V21-203 · S3 accidental observation 一致性子例实现（v47）

日期：2026-12-22。计划出处：[v46 设计](V21-203-ACCIDENTAL-S3-DESIGN.md) / `IMPLEMENTATION-PLAN` V21-203。本轮只落设计中的 **R-04 单引用点对点子例**；不改契约、契约快照、规则编号、阈值、模型、producer、S4/S5 或产品。

## 1. 代码

- `core/recognition/.../validate/RecognitionRuleValidator.kt`
  - 只对 `schemaVersion == recognition.line_result/1.1`，在既有 R-04 检查之后追加 `checkR04SingleReferenceAccidentalObservations`。
  - 只处理 `AccidentalObservation` 且 `event_ids.size == 1`；其余（含 O-07 多引用）不判定。引用不存在、非 note 或缺 step/alter/octave 继续交给既有 R-09，不重复报。
  - 五种 glyph 的绝对 alter 映射：`sharp=1`、`flat=-1`、`natural=0`、`double_sharp=2`、`double_flat=-2`。与目标 note 的最终 `alter` 不等便报 `R-04` error。
  - 只读、不自动改写。`Violation.measure` 为目标所在小节；`bbox_in_page` 仍为 null；`evidence.expected/actual` 为期望/实际 alter；`details` 带 `rule=accidental_observation_consistency`、observation id、glyph、target event、observation/target bbox；`line_bbox` 用目标 note 的 bbox，方便后续回投定位。
  - 完全不读取 `confidence` 作阈值，不读取调号或依赖作用域；不从缺失 observation 推断无变音；不删除或抑制既有“同 (step,octave) alter 改变”的 R-04 violation。1.0 行为不变。

## 2. 新增 KMP 测试（6 个）

`core/recognition/.../validate/RecognitionRuleValidatorTest.kt` 新增：

1. `r04_accidentalObservationConsistentWithSingleTargetPassesForAllGlyphs`：五种 glyph 与对应 alter 正配。
2. `r04_accidentalObservationMismatchReportsSingleTargetEvidence`：错配仅报一条 R-04，检查 measure/expected/actual/details/bbox 证据。
3. `r04_accidentalObservationMismatchIgnoresConfidenceAndChecksAllGlyphValues`：五种 glyph 的错配；confidence=0.0 仍报；低 confidence 的 match 不报。
4. `r04_accidentalObservationConflictDoesNotRemoveLegacyScopeViolation`：同一目标有 sharp 正配 + natural 错配时只追加后者；既有作用域 R-04 保留，不互相 suppress。
5. `r04_accidentalObservationDefersMultiReferenceAndLeavesInvalidReferencesToR09`：多引用暂缓，不产出 R-04；rest / dangling 引用仍由 R-09 拦，不重复报。
6. `r04_accidentalObservationPointwiseCheckDoesNotUseKeyOrChangeV10Behaviour`：G 大调 F♯ cautionary sharp 不因 key 被报；1.0 即便直接构造 observations 也不走新检查，仍由 R-09 报 1.0 不得携带。

## 3. 验证

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
export ANDROID_HOME=$HOME/Library/Android/sdk
./gradlew --console=plain \
  :core:recognition:jvmTest :tools:recognition-cli:test \
  :core:recognition:compileKotlinIosSimulatorArm64 \
  :core:recognition:compileKotlinIosArm64 \
  :core:recognition:compileAndroidMain checkCoreDependencies --rerun-tasks
```

- `:core:recognition:jvmTest`：**10 套件 / 146 tests / 0 失败 / 0 错误 / 0 跳过**（原 140 + 新 6）。
- `:tools:recognition-cli:test`：**5 套件 / 22 tests / 0 失败**。
- iOS simulator arm64、iOS arm64、Android main 编译均通过；`checkCoreDependencies` 通过（core 无平台依赖）。
- 首次 iOS 编译发现新增 map 使用了仅 JVM 方便的 `putIfAbsent`，已在同一卡内改为公共 `containsKey + set`；随后三端通过。没有新增外部依赖。
- 未改 contracts/快照，无需重盖章；契约 schema 没有改变（`Violation.code` 仍只用 R-04）。

## 4. 真实输出只读复核

证据：[v47 README](evidence/route-detector-2026-12-22-v47-accidental-rule-implementation/README.md) 与 `s3-accidental-rule-audit.json`（SHA-256 `dcdb80fc8451cd07fc47f46e694bfd20eb3a58b18ab2740b69de6b3440fc4cca`，两次及异路径逐字节同）。

- 重建 `recognition-cli` 分发后，用现有 v17 只读 harness 调用**当前含新规则**的 KMP parser/validator 校验 4 份 v45 真实 p001 输出；文件哈希与 v45 摘要一致。
- 未修改的 4 份输出仍返回 **14 条 R-04**，全部是旧“合成小节桶作用域”输出；带新规则标记 `rule=accidental_observation_consistency` 的 violation 为 **0**。5 条真实观察均单引用 sharp→alter=1，点对点一致，与 v46 预期相同。
- 反事实验证：只在临时副本中把每条观察所指向 note 的 `alter` 从 1 改成 0，5 条观察分别令当前 validator 精确新增 **1 条**匹配该 observation id + target event 的 R-04；原文件哈希前后相同，原始副本未写回。临时副本删除，不入库成识别结果。
- 这不证明 5 个字形是真值正确、不报识别准确率/K1–K6；只是证明规则已在真实严格解析的 1.1 路径上生效。

## 5. 边界与下一项

- 已实现：`R-04` 单引用 accidental observation 点对点一致性规则；S3 中“已观察到的字形 vs 最终 alter”的矛盾可被路由。
- 仍未做：O-07 多引用语义、真实调号/小节作用域与后续同音持续、其他 7 类 observation 的 S3 规则；不改阈值/producer/模型。S4 仍无 observation 写/删 patch（O-05）；本轮产生的新 R-04 可进入既有路由，但若错的是 observation 本身，保守策略不能删它，本轮不设计/实施该修补。
- S5/Score/MusicXML/AcceptedPage/RecognitionEvidence/Q-02 仍停原边界；不切产品、不删旧 OMR。D-046–D-087 保持未修，本轮无新 D。
- **下一轮计划项**：仍在 V21-203，只读评审新 R-04 violation 进入既有 `RedPointCollector`/`EvidenceCropPlanner`/`S4VerificationEngine` 的保守路径（能否定位、是否会用整系统合成桶、没有 observation 补丁时如何待决），并据此整理 O-05/O-07 的决策；不改 S4/S5/契约或阈值。

