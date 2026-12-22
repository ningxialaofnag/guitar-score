# S3 规则校验（V21-301）实现与验证

> 2026-12-22。范围只到 `core/recognition/validate/`：把已解析的 `LineResult` 当待检稿，用确定性代码挑矛盾并返回 `Violation`，只路由，不改音高/时值，不调用模型。
> 本卡完成不等于 S2 识别准确、S4 自动修正或 K1–K6 验收；当前真实模型首行探针仍不合格（D-043）。

## 交付

- `core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/`
  - `Rational.kt`：纯 KMP 精确有理数，只含校验所需的解析/加/乘/比较；不接受小数、`+`、`1/0`。
  - `RecognitionRuleValidator.kt`：`SystemValidator` 实现，`RuleConfig` 阈值、`RuleCarry` 跨行状态、R-01…R-13、`Violation` 输出。
- `core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidatorTest.kt`：**37 个测试**，逐条覆盖正例、反例与边界。
- 未改 `contracts/recognition`、旧 OMR/`core/llmomr`、产品 UI；未写数据库；无网络调用。

## R-01…R-13 行为

| 编号 | 本卡确定性检查 | 级别 | 明确不能判定/留给后续 |
|---|---|---|---|
| R-01 | 每个小节按 `voice` 分别求和（四分=1；拍号容量 `beats*4/beat_type`）。有合法 `onset` 时按同一 onset 和弦取最大结束点；无 onset 时退化为时值相加。`duration` 为 null 的占位时值不冒充 0。整首第一行首个不完整小节按弱起放行，过满仍报。 | error | 拍号/时值缺失或非法由 R-09/R-10 暴露，不猜总和；弱起判定只用上下文与行首位置，无独立“弱起”标记。 |
| R-02 | 以 `ValidationContext.expectedStartMeasure` 为起点，本行第 i 个物理小节必须等于 `start+i`；空小节列表报错。跨行/页由调用方传对起点。 | error | 反复/一二房展开不在此层，按原谱印刷顺序展开另在 S5。 |
| R-03 | 顶层 `key` 与首小节 `attributes.key` 冲突报错；后续小节边界上的 `attributes.key` 视为“明确标注”并允许。 | error | 冻结 `LineResult` 没有“调号变更标注”字段，无法证明/否定一个调号是否实际印在谱面；不根据音符 alter 的统计猜调号变化。 |
| R-04 | 每小节按 `(step,octave)` 记录第一个音的 `alter`；后面同 `(step,octave)` 的 alter 改变即标红；不同八度独立，换小节失效。**1.1 追加**：`accidental` observation 仅当单引用合法 note 时，glyph 绝对变化量（sharp=1/flat=-1/natural=0/double_sharp=2/double_flat=-2）必须等于目标 `alter`；否则报 R-04。多引用 O-07 暂缓；不看 confidence、不用调号/作用域猜，不抑制旧检查。 | error（疑似红点） | 没有显式印刷临时/还原号字段（1.0）或只有有限 1.1 accidental observations；真实谱上同小节后音若确实新印了临时记号可能触发旧子例；1.1 一致性子例仅证明字段点对点一致，不证明字形/音高真实正确。交 S4 回原图判，不由规则自动删/改。 |
| R-05 | 同声部内，带合法非负 `onset` 与正时值的音：下一个 onset 早于前音结束即重叠报错（同 onset 和弦列除外）；非法 onset 报错；同声部跨不同 staff 报错。 | error | 冻结字段无符干方向，不能验证“符干方向一致”；缺时值的占位音不验“时值齐整”，由 R-10 在有 type 时负责。 |
| R-06 | 行内/跨行延音线：`stop` 必须匹配已有同音高（step+alter+octave）的 `start`；无匹配、错音高、末尾未闭合报错；休止/无音高符头带 tie 报错。跨行用 `validateLine(..., carry, isFinalLine=false)`。 | error | tie 无独立 id，只按同音高一一消耗；不验证两端间是否被别的声部插音，不推断图中弧线是否真的是 tie。 |
| R-07 | 连音线：停止端必须存在打开的 start，不能落在休止/非音符；未闭合在最终行报错；跨行由 `RuleCarry.openSlurs` 传递；同事件 start+stop 的一音弧允许。 | error | slur 无独立 id，多个同时打开的线只以数量配对；不判图中弧线语义（圆滑/连奏）或音高合理性。 |
| R-08 | `finger_left` 只能是 1..4、`finger_right` 只能是 p/i/m/a，且只能归属 `kind=note` 的事件。 | error | 冻结字段是每事件的指法值，不是独立印刷标记框/标记 id；无法发现“一枚圈号被重复挂给两个音”或验证与符头距离，故不声称完整覆盖唯一归属与紧邻。 |
| R-09 | 逐项复查根/属性/事件/文字/未知符号/不确定项：必填语义、音高齐全（note）、rest 与 kind 一致、音高/confidence/dots/staff/voice 范围、事件 id 唯一、bbox 有限且在 `[0,1]`、x1>x0/y1>y0、pageIndex 与 systemId 一致、confidence；不确定项引用的事件/小节必须存在。 | error | schema 必填键/枚举/范围解析边界仍由 `LineResultParser` 负责；本卡对直接构造的 DTO 再做语义检查，不替代解析器。 |
| R-10 | `type` 合法集合；`duration` 必须严格有理数且为正；`duration` 必须等于 `type × 附点 × normal/actual`（五线谱常用全/二分/四分/八分/16/32/64，breve，dots 0..3，tuplet actual/normal≥1）；非 grace 有 type 却 duration=null 报错；tuplet 非法报错。 | error | grace 只验合法集合，不验不占拍的时值；`type=null` 且 `duration` 为 null 是未识别占位，不报 R-10。 |
| R-11 | 同一行内 `texts` 与 `unknown_symbols` 两两求 bbox 交集；交集面积占较小框面积 ≥ `RuleConfig.elementOverlapRatio`（默认 0.90）时发 warning。 | warning | 当前只能比较行内归一化坐标；`Violation.bboxInPage` 需 V21-401 获得 `ManifestSystem.transform` 后回投。文字与谱线/符头的合理覆盖不按此阈值判“叠到离谱”。 |
| R-12 | 每个 `unknownSymbols` 条目逐项发 warning，保留 id、描述、confidence，并在 evidence.details 留行内 bbox；空列表不发。 | warning | 是否漏认未知符号要靠 S4 的盲读/文字召回；本规则不推断图里是否有未报的符号。 |
| R-13 | 顶层起始 `clef/key/time` 必须与 `ValidationContext.initialAttributes` 一致（该值由调用方按上一行末有效属性及行首明确重印的变化给出）；不一致报错，details 带 previousLineEndAttributes 与 callerMarkedLineStartChange。 | error | 行内后续小节 `attributes` 变化由显式属性驱动、允许；本卡不自行读取原图判断谱号/调号/拍号字形。 |

## 只读与白名单边界

- 校验器全程只读 DTO，不修改 `LineResult`，不产生“已修正”结果，不静默删除不确定项/未知符号/违规。
- **没有自动改写**：本卡对所有命中只输出 `Violation`，等价于“白名单为空”；没有越权修改音高、时值、声部、连线、指法或文字。后续 S4 的修正建议必须由程序检查范围、原图依据与审计记录后才能接受，不属于 V21-301。
- `Violation.id` 形如 `v-<systemId>-<序号>`，同输入稳定；`pageIndex/systemId/measure/severity/message/evidence` 来自程序输入，不来自模型自报 confidence。
- `Violation.bboxInPage` 当前恒为 null（DTO 允许 null）；行内 bbox 放在 `evidence.details`，不能在缺少 transform 时伪造原页坐标。V21-401 接入几何映射后再填。

## 跨行状态

- `validateSystem(result, context)`：满足 `SystemValidator` 接口，等价于空 carry 且 `isFinalLine=true`；行末未闭合 tie/slur 报 error。
- `validateLine(result, context, carry, isFinalLine)`：返回 `RuleLineOutcome(violations, carry)`；非最后一行传 `isFinalLine=false`，把未闭合的 tie 按同音高、slur 按打开数量传给下一行；最终行 `isFinalLine=true` 仍打开则报错。调用方必须按原谱行顺序调用，模型不接触 carry。

## 验证（2026-12-22）

环境：JDK 21.0.2；`ANDROID_HOME=$HOME/Library/Android/sdk`。

```bash
JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home \
  ANDROID_HOME=$HOME/Library/Android/sdk \
  ./gradlew --console=plain :core:recognition:jvmTest :tools:recognition-cli:test \
  :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileKotlinIosArm64 \
  :core:recognition:compileAndroidMain checkCoreDependencies --rerun-tasks
```

- `:core:recognition:jvmTest`：**98/98，0 失败**（原 61 + 新 37）。
- `:tools:recognition-cli:test`：**4/4，0 失败**。
- iOS arm64、iOS simulator arm64、Android main 编译通过；`checkCoreDependencies` 通过（`core:recognition` 依赖保持 `contracts`、`core:model` 与已登记 kotlinx 库）。
- 每条规则都有正反例：R-01 完整/三连音/弱起/和弦列/非弱起缺时值；R-02 连续/跳号/空；R-03 顶层与首小节冲突/后续明确变更；R-04 同音高变化/异八度/换小节/保持；R-05 重叠/和弦同时/顺次/跨 staff/负 onset；R-06 配对/错音高/无 start/未闭合/跨行 carry/休止；R-07 配对/无 start/未闭合/休止/跨行 carry/一音弧；R-08 合法/休止带指法/非法圈号与右手；R-09 完整/缺音高/零宽 bbox/重复 id/悬空 uncertainty/页序号错；R-10 普通/附点/复附点/三连音/错值/缺 duration/非法 type/附点/有理数/零时值/tuplet；R-11 重叠 warning/不相交；R-12 逐项 warning 含 bbox/空；R-13 一致/clef-key-time 不符/调用方标注变更/行内小节属性变化；另有只读、确定性、Violation id 唯一断言。

## 已知边界 / 待决

1. 由于冻结 `LineResult` 缺少显式临时记号、符干方向、独立指法标记框等字段，R-03/R-04/R-05/R-08 是“现有字段可证范围”实现，不宣称已覆盖用户补订 §8 的每一个语义子句；按推进铁律登记 D-044，不改契约、不借机扩字段。
2. 原页 bbox 回投、最终行边界由调用方给出的 `ManifestSystem.transform`/行顺序负责，已在 V21-401 接续；本卡没有真实页面上的新准确率数字（D-043 仍为负结果）。
3. 本卡不修 S2 慢/错模型，不换模型、不改读法；下一计划项按依赖推进 V21-401（标红来源合并/局部裁图），真实识别硬阻塞仍待用户决定。

## v47 追加：1.1 accidental observation 的 R-04 子例（2026-12-22）

按 [v46 设计](V21-203-ACCIDENTAL-S3-DESIGN.md) 落 `checkR04SingleReferenceAccidentalObservations`：只在 `recognition.line_result/1.1` 启用，只处理 `AccidentalObservation` 且 `event_ids.size==1`；目标必须是同行的 note 且 step/alter/octave 存在（不存在/rest/悬空留给 R-09，不重复报）。`sharp→1`、`flat→-1`、`natural→0`、`double_sharp→2`、`double_flat→-2`，与 `event.alter` 不等则发 `R-04` error。`expected`/`actual` 为期望/实际 alter，`details` 含 `rule=accidental_observation_consistency`、observation/glyph/target，`line_bbox` 取目标 note；`bbox_in_page` 仍 null，由 V21-401 回投。**不读 confidence 作阈值、不用调号或合成小节作用域猜、不修改/抑制原有 R-04、不自动改写事件**。O-07 多引用仍未定，跳过；这不是全作用域或完整印刷证据验证。

验证：新 6 个测试（五 glyph 正配、错配证据、低 confidence 错配、冲突保留旧检查、多引用/非法引用分工、key cautionary 与 1.0 不变）。`:core:recognition:jvmTest --rerun-tasks` **10 套件/146 测试/0 失败**（原 140 +6）；`:tools:recognition-cli:test` **22/22**；JVM/iOS arm64/sim/Android main 与 `checkCoreDependencies` 通过。重建 CLI 后用当前 parser/validator 实审 4 份 v45 真实 p001 输出：未改输出仍 14 条旧 R-04、新子例 0；临时副本逐条 alter 1→0 反事实 5/5 各新增 1 条匹配 R-04。详见 [v47 实现记录](V21-203-ACCIDENTAL-S3-IMPLEMENTATION.md) 与证据目录；不改契约/快照，无新 D。
