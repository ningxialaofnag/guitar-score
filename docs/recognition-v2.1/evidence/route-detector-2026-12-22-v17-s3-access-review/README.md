# v17 S3 接入评审：占位 `LineResult` 在现有规则校验器下哪些规则没有真正执行

2026-12-22。计划出处：`ROUTE-v2.3` §22 下一轮；承接 v12 bridge §2.1 的 S3 接入前置检查。范围是**只读**审计已冻结的本地检测桥接结果，不改检测器、模型、阈值、提示词、`contracts/`、`core/recognition/` 规则或验证器、产品入口/开关。不是新识别轮次，不报新准确率，不是 K1–K6 或产品验收。

## 1. 输入与复现

- 读取仓库里全部**本地检测器产出的严格 `LineResult` 证据集**，按文件 SHA-256 去重：

| 数据集 | 系统 | 音高事件 | `uncertainties` | 合成小节桶 |
|---|---:|---:|---:|---:|
| v12 Sor 六页研究桥接 | 35 | 1108 | 79 | 35 |
| v13《彝族舞曲》15 页 S1→本地检测适配 | 63 | 3159 | 79 | 63 |
| v15 未用《Leyenda》第1页逐系统成功（s02–s05） | 4 | 144 | 9 | 4 |
| v15 真实扫描第4页唯一成功系统 `p003-s01` | 1 | 37 | 0 | 1 |
| **唯一合计** | **103** | **4448** | **167** | **103** |

v14 JVM 宿主重新产出的 4 份 `p000-s01..s04` 与 v13 同名文件逐字节相同（4/4 SHA-256 相等），只是同一批输入的独立宿主复跑，不能另计成 4 个新系统。v15 的 `p000-s01` 推理失败、无严格产物，不计入；v12/v13/v15 的其它筛选/报告 JSON（manifest、summary、schema 报告）不是 `LineResult`，不喂给严格解析器。

实际执行现有 KMP 类（证据目录外的产品源码未改）：

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:$PATH"
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v17-s3-access-review/audit_s3_access.py
```

- `S3AccessAuditHarness.java` 是仅用于本证据的 JVM 小工具：逐份调用现有 `LineResultParser.parse`，再调用现有 `RecognitionRuleValidator.validateLine(result, context, RuleCarry(emptyList,0), isFinalLine=true)`（默认 `RuleConfig`）。不是自写规则复刻；例外见下文 R-09 等。
- `audit_s3_access.py` 只做输入清单/占位字段统计、编译运行该工具、汇总实际 `Violation`。脚本用 Python 标准库；Java harness 的依赖只用现有 CLI 分发目录里的已构建 jar。若该目录缺失，先执行 `./gradlew :tools:recognition-cli:installDist`。
- 同一模式连续运行两次并由脚本比较 stdout，逐字节相同；另把审计 JSON 输出到新临时路径重跑，与入库 `s3-access-audit.json` 逐字节相同（SHA-256 `fe157a696115a052721a514278d61e1de95b781e373174a2f5b7d2e2f75cb54e`）。103/103 严格解析通过，无解析异常。
- 完整逐份哈希、占位统计、每次调用摘要、全部 56 条 self-context R-04 输出在 `s3-access-audit.json`。

## 2. 两个明确标注的调用上下文

`ValidationContext` 是 S3 调用方必须提供的输入；当前桥接结果没有真实小节起点、真实调号/拍号上下文。为测“现有验证器实际会做什么”，只运行以下两个模式：

1. **`self0final`：最有利且自洽的占位上下文。** `pageIndex` 从 `system_id` 的 `pNNN` 取；`expectedStartMeasure=0`；`initialAttributes` 逐份直接复制该 `LineResult` 自己的 `clef/key/time`；`previousLineEndAttributes=null`；空 `RuleCarry`；`isFinalLine=true`。
2. **`start1control`：反事实敏感性对照。** 只把 `expectedStartMeasure` 改为 1，其余同上。**这不是已证实的真实小节起点，也不是建议产品配置**；只用来说明起点为 0 的“通过”由调用方怎么给决定。

下文所有“0 条”都是在这两个条件下对现有校验器的观察，不是规则质量或谱面正确性的认证。

## 3. 占位字段实盘

103 份唯一结果共 4448 个事件、103 个 `measures`。全部输入的实际值：

- 4448/4448：`duration=null`、`type=null`、`onset=null`、`tie=null`、`slur=null`、`tuplet=null`、`finger_left=null`、`finger_right=null`、`tech=null`、`notehead=null`；`dots=0`、`rest=false`、`grace=false`、`voice="unspecified"`、`staff=1`。
- 每份结果只有 1 个 `number=0` 的合成小节桶，承载**整个系统**的全部音高候选；103/103 `measures[0].attributes=null`，不是真实小节边界。
- 顶层属性是每份固定占位：`clef=G/2/oct=0` 103/103、`key.fifths=0, mode=null` 103/103、`time=4/4` 103/103。
- `texts` 总条目 0、`unknown_symbols` 总条目 0；`uncertainties` 167 条（v12 79、v13 79、v15 Leyenda 9、扫描 1 份 0）是 v12 `review=true` 旗标桥接，不是 S3 报出的违规。
- 103/103 `warnings` 都声明 `milestone_pitch_only`、`treble_only`、`key_time_clef_placeholders_not_claims`。这些是音高符头子集原型，不是全字段识别。

## 4. 实跑结果

### 4.1 `self0final`

- 103 份中 **19 份有输出、84 份无输出**；总违规 **56 条，全部是 `R-04`/error**。
- 按数据集：v12 13 份系统有输出、23 条 R-04；v13 6 份系统有输出、33 条 R-04；v15 5 份均无输出。
- 全部 56 条都是同一种现有规则：在**合成小节桶 number=0** 内，同一 `(step, octave)` 的后续事件 `alter` 与首事件不同。例：`p000-s01`（v12 桥）G5 先 alter=1、n011 为 alter=0，输出：“小节 0 的 G5 先为 alter=1，后一个事件 n011 改为 alter=0；临时记号不能在小节内无依据改变其作用域”。完整列表在审计 JSON 的 `validator_outcomes.self0final_r04_outputs`。

**如何读这 56 条**：它们是真实 validator 返回值，但作用域是整系统合并桶，不是原谱小节。跨过真实小节线的合法 `alter` 变化、同一真实小节内的实际临时/还原号都可能落入同一桶；当前输出没有真实小节边界可区分（D-044 已登记 R-04 无“显式印刷临时号/还原号”字段的语义缺口）。因此不能把这 56 条写成“56 个真实记谱错误”，也不能直接作为 S4 的已定位修正依据。

### 4.2 `start1control`（只用于敏感性对照）

- 总违规 159 条：**R-02 103 条**（103/103 系统各 1 条，因为每份合成桶 number=0 而调用方要求起点 1），外加与原模式相同的 R-04 56 条。
- 这直接证明 `self0final` 的 R-02=0 并不是“小节编号通过”，只是调用方把起点设成与统一占位 0 一致。它也不能证明真实谱的小节起点就是 0 或 1。该对照数不计为真实小节号缺陷数。

### 4.3 逐规则结论（先看“校验器有没有执行到判定”）

| 规则 | 对当前 103 份输入的观察（self0） | 接入判断 |
|---|---|---|
| R-01 小节时值总和 | 0 条；4448/4448 `duration=null` | **未评估**：每个有事件的 voice 都含 null duration，校验器直接跳过；0 不代表时值正确。 |
| R-02 小节号连续 | 0 条；`start1control` 103 条 | **由占位调用上下文决定**：全部音被合在一个编号 0 的合成桶，缺真实起点/小节边界；0 无证明力。 |
| R-03 调号冲突 | 0 条；`attributes` 非 null 0/103，顶层 key 全为占位 0 | **空转**：没有首小节调号可比较；无法验证实际调号或变化。 |
| R-04 临时记号作用域 | **56 条 error（19 份系统）** | **有输出但作用域失真**：运行在整系统合成桶而非真实小节；不能直接当真实错误/修正路由。 |
| R-05 声部重叠/符干 | 0 条；`onset=null` 4448/4448、`duration=null` 4448/4448、voice 全 `unspecified` | **未评估**：没有定时事件进入检查，0 不代表声部/重叠/方向正确。 |
| R-06 延音线 | 0 条；`tie=null` 4448/4448 | **空转**：未提供延音线，不能把 null 当图上不存在；0 不证明配对正确。 |
| R-07 连音线 | 0 条；`slur=null` 4448/4448 | **空转**：未提供连音线，0 不证明端点/跨行正确。 |
| R-08 指法归属 | 0 条；左右手字段均 null 4448/4448 | **空转**：原型只输出音高符头，0 不说明图上无指法标记或归属正确（另有 D-044 字段边界）。 |
| R-09 必填/结构语义 | 0 条；103/103 严格解析通过 | **只跑了结构检查**：ID/bbox/范围/引用等可见字段合规；不校验音高正确，也不能把全占位误当“已识别”。 |
| R-10 时值与类型 | 0 条；`type=null`、`duration=null` 4448/4448，dots 全 0 | **未评估**：时值等式检查不执行，只检查 dots 范围；0 不代表节奏正确。 |
| R-11 文字/未知符号叠放 | 0 条；texts 0 条、unknownSymbols 0 条 | **无对象可比较**：0 不代表文字/符号位置正确。 |
| R-12 未知符号警告 | 0 条；unknownSymbols 0 条 | **上游没报不代表图上没有**：原型未做未知符号识别，不能把无 warning 写成“无漏认未知符号”。 |
| R-13 起始谱号/调号/拍号延续 | 0 条；`initialAttributes` 从同份结果自复制 | **循环自洽**：把同一占位对象传给比较器，相等是构造使然；0 不能证明 G2/0/4-4 被识别，也不是 K1/K2。 |

## 5. 结论、缺陷登记与下一步

**结论**：当前本地检测严格结果“能通过冻结 `LineResultParser` 严格解析”是真的；但把占位符直接送进现有 S3，不代表已做完整规则校验。多数规则因 null/空值未执行到判定，R-02/R-13 的 0 由调用方自洽上下文造成，唯一实际报出的 R-04 又运行在整系统合成桶。**不得把整体少量违规或 R-04 条数写成规则通过率、准确率、人工修复量或产品可用结论；也不能让这些合成桶红点直接驱动 S4 自动修正。**

按执行期只登记规则，本轮把此接入缺口登记 **D-051**（未修，不改契约/规则/验证器/S2）。D-046–D-050 保持已登记未修。研究与既有程序资产（S3 37 条单测、S4 引擎脚本化测试等）的测试通过仍只证明各自已有范围，不能替代这条真实数据接入评审。

**下一轮计划项**：继续只读做 **S4 接入评审**——核对当前本地检测严格输出（已知占位、167 个桥接 uncertainty、只有整系统合成小节桶）进入既有 `RedPointCollector` / 标红裁图与 `S4VerificationEngine` 时，哪些输入能定位、哪些路由/裁图会被占位或缺少 bbox/真实小节边界阻断；不改契约、规则、引擎、阈值或产品开关，仍不宣称 S4 真实校核/终审已接入。
