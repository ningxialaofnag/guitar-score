# V21-203 / S5 · V21-501：W-C 第五段 · S4 一次性严格响应解析器与拒绝分类（v82）

日期：2026-12-22。计划出处：[v81 §9/§10](V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md)、[v80 §7](V21-203-S5-WC-S4-REVIEWER-PROTOCOL-v80.md)、[v79 §5](V21-203-S5-S3-HOST-RUNNER-v79.md)、[v73 §5/§7](V21-203-S5-REAL-PRODUCER-WIRING-v73.md)、[实施计划](IMPLEMENTATION-PLAN.md) v81 下一轮。

> **状态：有界离线实现，仍未接引擎、未接真实模型。** 本轮只在 core commonMain 新增严格的 v81 响应解析与拒绝分类，在 commonTest 新增 17 条离线测试；没有新增 S4ReviewResult/S4ReviewUsage、prompt、真实 reviewer、transport 调用、用量/页证据或产品入口。Q-06、W-G05、W-G07 等门禁原样保持，**解析器返回 Accepted 只表示语法和绑定合法，不是允许执行**。

## 1. 本轮范围

按 v81 §9 的下一轮边界做“不接引擎、不产 `S4ReviewResult`、不写用量”的纯离线解析：

- 新增 [`S4OneShotProposalParser.kt`](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4OneShotProposalParser.kt)：纯 KMP，无平台/序列化/网络依赖。
- 新增 17 条测试 `S4OneShotProposalParserTest`，覆盖合法三动作/四补丁与严格拒绝分类。
- 为严格整数词法和复用冻结事件解码，改了两处既有内部工具：`StrictJson` 的 `RJson.Num` 保留原始数字词法（可选 `raw`，程序内构造仍可省略）；`LineResultParser.decodeEvent` 仅由 `private` 变 `internal`，让新解析器直接复用既有 22 字段事件严格校验。没有改两份 schema、`RecognitionContracts`、S4 类型/引擎/规则/模型/产品路径。

## 2. 解析器边界与数据

`S4OneShotProposalParser.RESPONSE_VERSION = "guitar-score.recognition.s4-one-shot-response/1"`，与 v81 提案一致，仍不是冻结契约。

### 2.1 成功只返回提案 DTO

- `S4ProposalV1(protocolVersion, redPointId, action, patch, reason)`；`action` 直接复用既有 `VerificationAction` 三值。
- `S4ProposalPatchV1` 是独立于 `S4Patch` 的提案 DTO，四类：`ReplaceEvent(measureNumber,eventId,replacement)`、`InsertEvent(measureNumber,index,event)`、`RemoveEvent(measureNumber,eventId)`、`RemoveUnknownSymbol(measureNumber,symbolId)`。
- **没有 observation 补丁**；事件仍是既有 `RecognitionEvent` 完整 DTO。
- 返回 sealed `S4ProposalParseResult`：`Accepted(proposal)` / `Rejected(rejection)`；拒绝对象含稳定 `code`、JSON `path`、诊断 `detail`。不返回 `S4ReviewResult`，不填 `evidenceCropSha256`/`usage`，不调用引擎/模型/缓存，不写文件或证据。

### 2.2 严格解析流程

1. 限长后调用既有 `StrictJson.parse`：拒绝非 JSON、围栏、前后解释、尾随、BOM、重复键、非有限数等（既有严格解析器行为）；根不是对象返回 `ROOT_NOT_OBJECT`。
2. 顶层键必须**恰为** `protocol_version,red_point_id,action,patch,reason`；缺键/多键（包括模型自报 `usage`、`evidence_crop_sha256`、`model_id` 等）一律 `ROOT_KEYS`。
3. `protocol_version` 必须精确匹配；`red_point_id` 必须非空白且等于调用方提供 `expectedRedPointId`（空白 expected 是调用方编程错误，抛 `IllegalArgumentException`，不是合法拒绝）。
4. `action` 只认现有三枚举名；`reason` 必须字符串且 `isBlank()` 为假；`UNCERTAIN`/`RULE_FALSE_POSITIVE` 必须 `patch=null`，`CORRECTED` 必须有对象补丁。
5. 补丁 `kind` 只认四个线上名；每类键集合封闭；`remove_*` 有非空字符串 id；`measure_number` 必须是 JSON 整数词法并落在 Int 范围；`index` 还必须非负并在 Int 范围。`1.0`、`1e0`、字符串、布尔等不是整数，分别 `FIELD_TYPE`；超 Int/负 index 为 `FIELD_RANGE`。
6. `event`/`replacement` 直接交未改语义的 `LineResultParser.decodeEvent`：22 字段全量、封闭、类型/枚举/范围/bbox 等与冻结 `line-result` 一致；其 `LineResultParseException.path` 原样进入 `Rejected.path`，code 统一 `EVENT_INVALID`。

`RJson.Num` 增加 `raw: String? = null`，仅保留解析到的数字原始词法；`stringify` 和数值语义不变。`LineResultParser.decodeEvent` 的校验逻辑未改，只是可见性给同模块解析器复用；因此不重复实现事件规则，也不会放宽 event 字段。

### 2.3 稳定拒绝码（15 个，测试逐项覆盖）

| code | 触发 |
|---|---|
| `TOO_LARGE` | 文本超过 `maxChars` |
| `JSON_SYNTAX` | `StrictJson` 语法/重复键/尾随/非法 JSON |
| `ROOT_NOT_OBJECT` | 根不是 JSON 对象 |
| `ROOT_KEYS` | 顶层缺/多键 |
| `PROTOCOL_VERSION` | 版本字符串不符 |
| `RED_POINT_ID` | 空白或与本次 redPoint.id 不符 |
| `ACTION` | 非三值/非字符串 |
| `REASON_BLANK` | reason 为空白 |
| `ACTION_PATCH` | 动作与 patch 的 null/非 null 矩阵不符 |
| `PATCH_NOT_OBJECT` | `CORRECTED.patch` 不是对象 |
| `PATCH_KEYS` | 补丁缺/多键 |
| `PATCH_KIND` | 未知 kind（包括 observation 补丁） |
| `FIELD_TYPE` | 字段类型/整数词法/非空字符串不合法 |
| `FIELD_RANGE` | 整数越 Int 范围或 index 为负 |
| `EVENT_INVALID` | 事件 22 字段严格解码失败 |

`RULE_FALSE_POSITIVE` 的纯语法合法响应可以解析（动作枚举需要覆盖），但解析器**不检查也不授权 Q-06/引擎分支**；真实调用依然关闭。工具调用/截断/拒答、传输失败、缺 usage 等不是 JSON 文本解析器能判断的，调用方必须先拒绝，当前没有适配器可调用它。

## 3. 实测验证

环境：JDK 21，`ANDROID_HOME=/Users/kevin/Library/Android/sdk`。全部为仓库内合成 JSON，不联网/不调模型。

| 命令 | 本轮结果 |
|---|---|
| `./gradlew :core:recognition:jvmTest --rerun-tasks` | **28 套件 / 347 测试 / 0 失败 / 0 error / 0 skipped**（v74 后核心为 27/330；本轮 +新 `S4OneShotProposalParserTest` **17** 条） |
| `./gradlew :ios:app:jvmTest --rerun-tasks` | **108 套件 / 877 测试 / 0 失败 / 0 error / 0 skipped**（回归，无新增 App 测试；验证内部 `StrictJson`/`LineResultParser` 改动未破 App） |
| `./gradlew :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain checkCoreDependencies` | **BUILD SUCCESSFUL**，111 tasks（25 executed / 86 up-to-date）；JVM/iOS 两目标/Android main 编译与依赖方向/平台边界检查通过 |

未跑 native/Android **测试**（既有 D-090 JVM-only 测试阻塞未修），只做编译；不宣称三端测试。核心 17 条新增测试覆盖：

1. 合法 `UNCERTAIN` 外层空白、版本、redPoint 绑定、reason 保留；
2. `RULE_FALSE_POSITIVE` 仅作语法，带 patch 拒绝；`UNCERTAIN` 带 patch 拒绝；
3. 完整 22 字段 `replace_event` 成功，检查事件关键字段与既有解码；
4. `insert_event`、`remove_event`、`remove_unknown_symbol` 三变体；
5. 模型自报 usage/hash/model_id 等额外根键拒绝；
6. 根非对象、根缺/多键拒绝；
7. 错版本、错/空白 redPoint 绑定拒绝；
8. 未知 action、`CORRECTED` 无补丁、`CORRECTED` 非对象补丁拒绝；
9. observation 补丁与未知/大小写不符 kind 拒绝；
10. 补丁缺/多键即使事件完整也拒绝；
11. 小数/指数/字符串整数、负 index、Int 溢出拒绝；
12. 空白 reason、event_id、symbol_id 拒绝；
13. 事件缺字段、额外字段、坏枚举、占位字符串拒绝；
14. Markdown 围栏、前后解释、尾随、重复键、截断、BOM 拒绝；
15. 超 `maxChars` 先行 `TOO_LARGE`；
16. 空白 expected redPoint id 属调用方错误；
17. `StrictJson` 保留 `12`/`12.0`/`1e2` 原始词法。

## 4. 机器证据与边界

- [v82 审计目录](evidence/route-detector-2026-12-22-v82-s4-one-shot-parser/README.md)：纯 stdlib 只读脚本，固定 **15** 个源/契约/提案哈希（新解析器、新测试、两处内部工具修改及未改 S4/协议/schema/v81/路线简报），实读常量/键集/拒绝码、逐项断言 15 个拒绝码都被测试引用、17 个 `@Test`、解析器代码不得引用 S4 reviewer/result/usage/engine/transport/model；新符号在其它生产 main 源码引用 **0**；生产 `S4ReviewResult`/引擎/Config 构造仍 **0**，`S4ReviewRequest` 构造仅引擎 1；并实读 core/App JUnit XML 的 28/347、108/877 与全部 0。
- 脚本不跑 Gradle、不执行 Kotlin、不联网/调模型、不写工作区；真实 runner 结果已由上面命令产生，脚本只对账已落盘 XML。
- **未改冻结契约/schema**：`RecognitionContracts.kt`、两份 line-result schema、S4 类型/引擎/RedPoint/EvidenceCrop/模型协议/v81 提案哈希全部未变。
- **无新产品 D**：未修 D。W-G05/W-G06/W-G07/W-G08/W-G09/W-G10、Q-02/Q-06、D-046–D-095 保持；未真实识读、未产页证据、未切产品、未宣称 K1–K6 或 S4 完成。

## 5. 本轮收尾与下一轮

- **计划出处**：v81 §9/§10 下一轮 v82；v80 §7；v79 §5；v73 §5/§7；实施计划 v81 下一轮。
- **完成项**：新增纯 KMP 严格解析器与 15 个拒绝码、提案 DTO 四补丁/动作矩阵；复用严格 JSON 事件解码，增加原始整数词法检查；17 条核心测试、core 347/347 与 App 877/877 JVM 回归、四目标+依赖检查通过；只读审计与文档落盘。
- **新登记的问题**：无新 D；无修复。Q-06 未裁定、真实 S4 reviewer/最高档/失败账目/页捕获未做；`Accepted` 不是执行权限。
- **下一轮 v83**：若仍无 Q-06 新裁定，只做 `S4ProposalV1` → 既有四类 `S4Patch` 的纯函数映射与离线测试（只构造 patch，不构造 `S4ReviewResult`/`S4ReviewUsage`、不调引擎/模型、不写证据/不切产品）；不新增 observation 写权。若用户先裁定 Q-06，则优先按其决定执行。
