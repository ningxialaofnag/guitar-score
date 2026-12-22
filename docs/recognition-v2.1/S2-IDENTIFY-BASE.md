# S2 识别基础设施（V21-201）实现与验证

> 2026-12-22。范围只到 V21-201：`LineResult` 严格解析 + 一行一审的多轮工具白名单调用器。
> 不代表 S2 识别准确率、当前里程碑或 K1–K6 已验收；行提示词内容与固定真值评测在 V21-202。

## 交付

- `core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/identify/`
  - `StrictJson.kt`：纯 KMP 严格 JSON 模型；拒绝重复键、非有限数、未闭合字符串、注释、尾随内容，并限制输入长度/嵌套深度。
  - `LineResultParser.kt`：按冻结 `contracts/recognition/schema/line-result.schema.json` 解码 `LineResult`。
  - `RecognitionModelProtocol.kt`：模型/工具消息、响应、提示词可注入契约、调用记录与失败类型。
- `core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/agent/`
  - `RecognitionTools.kt`：四个白名单工具的程序实现（纯 KMP、只操作当前行）。
  - `AgentSystemRecognizer.kt`：实现 `SystemRecognizer`，并另提供带完整 trace 的 `recognizeSystemWithTrace`。
- `core/recognition/build.gradle.kts`：新增 `kotlinx-coroutines-core`（commonMain）与测试依赖；均为已有 `org.jetbrains.kotlinx` 许可范围。
- 未改 `contracts/recognition`、未改旧 OMR / `core/llmomr` / App UI。

## 行为

### 严格解析

1. 所有 schema 必填字段（包括可空字段）必须出现；缺失与 `null` 不混同。
2. 每个对象按冻结 schema 拒绝额外字段；枚举、整数性、数值范围、`hex64`、rational、bbox `[0,1]` 与 `x1>x0 / y1>y0` 都检查。
3. 根对象 `schema_version`、`coordinate_space`、`system_id`、`crop_sha256` 校验；不接受 Markdown 围栏、解释文字或尾随内容。
4. 失败抛带 JSON 路径的 `LineResultParseException`；不修补缺项、不把失败响应当结果。

### 一行一审调用器

1. `recognizeSystemWithTrace(request)` 一次只处理一个 `SystemRecognitionRequest`，初始消息为本行裁图无损 PNG + 注入的提示词；不跨行保存模型上下文。
2. 工具调用可多轮：每轮程序校验调用 id/name/参数 JSON 后只执行白名单内工具，结果作为 TOOL 消息回给模型；最终只接受**不带工具调用的严格 `LineResult` JSON**。
3. 默认安全上限：`maxToolRounds=4`，`maxParseRetries=1`（首次失败最多重问一次），`maxModelCallsPerLine=8`。超限抛 `IdentifyException` 并带已有 trace；不会接受半成品。**这是单行调用保护，不是整页 ≤8 次的页面调度预算**（页面级预算/续跑在 V21-403）。
4. 解析失败可把错误路径与“只输出冻结 schema JSON”的纠正提示回给模型；重试仍有界。模型返回的 `system_id`/`crop_sha256` 与请求不一致按无效结果处理；模型自报的 `model_id/model_version/prompt_version` 不采信，由程序按实际配置/提示词覆盖。
5. 每次模型调用记录在 `IdentifyTrace.calls`：`model_id`、`model_version`、`prompt_version`、实际计算的 `prompt_hash`、**实际放入请求的** `reasoning_effort`、程序计算的 `params_hash`、`request_sha256`、`raw_response_sha256`、`cache_key`、耗时、token、stop reason、error。调用方在 `ModelProfile` 中声明的哈希不会直接当事实。
6. 传输异常包成 `TRANSPORT_ERROR`；trace 只记录异常类型，不把传输异常的原始消息或潜在凭据写入 trace，原始 cause 留给宿主按安全策略处理。

### 白名单工具（程序侧）

| 工具 | 行为 | 关键边界 |
|---|---|---|
| `crop_zoom` | 按归一化 bbox 对当前行裁图，整数倍 1..4 最近邻放大；返回 PNG、程序算出的像素框/尺寸/裁图 SHA-256 | 输出超过 8,000,000 像素返回 `image_too_large`；不接受文件路径 |
| `get_line_hint` | 返回程序传入的上一行末有效谱号/调号/拍号，首页首行返回 null | 不接受参数、不读取历史文件 |
| `symbol_table_lookup` | 在宿主注入的符号表精确查询 | 无网络；查不到返回 `found=false`，不猜内容 |
| `report_uncertain` | 登记模型自报的不确定项并生成 id | 由调用器并入最终 `LineResult.uncertainties`；不删除模型最终结果里的不确定项 |

模型若请求白名单外名称（如 `read_file`、写库工具），程序**在派发前拒绝**，回 `{"ok":false,"error":"tool_not_allowed"}`，在 trace 记 `allowedByWhitelist=false`、`executed=false`；参数不是 JSON 对象或参数校验失败的调用不会产生文件/库副作用，只返回结构化错误并留痕。工具实现不持有任何文件系统、数据库或网络句柄。

## 验证（2026-12-22）

环境：JDK 21.0.2；`ANDROID_HOME=$HOME/Library/Android/sdk`。

```bash
JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home ./gradlew --console=plain :core:recognition:jvmTest
JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home ANDROID_HOME=$HOME/Library/Android/sdk \
  ./gradlew --console=plain :core:recognition:compileKotlinIosSimulatorArm64 \
  :core:recognition:compileKotlinIosArm64 :core:recognition:compileAndroidMain checkCoreDependencies
```

实际结果：

- `:core:recognition:jvmTest`：**48/48，0 失败**（既有 `RecognitionSkeletonTest` 10 + `S1PreprocessTest` 18；新增 `LineResultParserTest` 10 + `AgentSystemRecognizerTest` 10）。
- iOS arm64、iOS simulator arm64、Android main 编译通过；`checkCoreDependencies` 通过（`core:recognition` 只依赖 `contracts`、`core:model` 与已登记的 `org.jetbrains.kotlinx` 库）。
- 解析测试覆盖完整字段、可空字段与缺失区别、Markdown/尾随文字、嵌套额外字段、重复键/坏 JSON/NaN、非法枚举/schema 版本、非整数/越界、非法 rational/hex/bbox、输入上限。
- 调用器测试覆盖：单行调用与实际元数据绑定、trace 哈希/token/耗时、解析失败重问一次与上限停止、调用预算、四工具多轮（crop 图尺寸/哈希、行属性提示、符号查询、报告不确定项合并）、未知工具拒绝且文件路径不进结果、非法参数结构化错误、工具轮数上限、错行 `system_id` 拒绝、传输异常不泄露异常原文。

## 顺序与页边界说明

- 本卡只在单行内工作；每行绑定 `system_id=pNNN-sNN` 与 `crop_sha256`，错行、错裁图直接拒绝，不会把结果贴到另一行。页→行顺序由 S1 PageManifest 与后续汇总层负责，本卡不生成全局顺序。
- 正式页面级顺序校验、断点续跑与跨页汇总在 V21-403 / V21-501 实现；本卡不能用默认单行预算推导整页/整本预算。

## 尚未做 / 不声称

- 未发任何真实模型网络请求；测试使用脚本化假传输。宿主把新协议映射到 OpenAI/Anthropic 兼容端点的适配器（包括工具调用/图像回传）尚未实现；`V21-011` 的现有网关不是新 `core/recognition` 的传输实现。
- 未写正式 S2 行提示词，未做固定清晰页逐行真值评测，**没有新的准确率或速度数字**；99.62% 仍是 r218 旧评测口径，不是本卡结果。
- 未接入产品“点识别”按钮、扫描/导入阶段判定、S3 规则、S4 自动纠错/终审、页面级缓存或 S5 汇总；`V21-202` 及后续卡继续。
