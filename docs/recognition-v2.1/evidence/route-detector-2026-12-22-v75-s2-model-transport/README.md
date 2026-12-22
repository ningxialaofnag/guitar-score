# v75 机器证据：W-B 第一段 S2 宿主模型传输适配

日期：2026-12-22。对应 [v75 实现说明](../../V21-203-S5-MODEL-TRANSPORT-v75.md)。本轮在 App 新内部边界实现 `RecognitionModelHttpTransport`（Anthropic Messages / OpenAI 兼容 Chat Completions），只在内存替身 HTTP 上离线测试；**没有接 S2 宿主执行器，也没有切产品**。无联网、无真实模型调用、无真实识谱。

## 复现

先运行本轮实跑命令（JDK 21，Android 编译需 `ANDROID_HOME=/Users/kevin/Library/Android/sdk`）：

```bash
./gradlew :ios:app:jvmTest --rerun-tasks
./gradlew :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain checkCoreDependencies
```

再运行只读审计：

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v75-s2-model-transport/audit_s2_model_transport_v75.py
```

脚本用 `__file__` 定位仓库根，可从仓库根或 `/tmp` 等任意目录运行。退出码 0 表示全部只读断言成立；失败非 0 并报 `v75 audit failed: …`。它只读源码/已完成的 JUnit XML，**不运行 Gradle、不写工作区、不联网、不调模型、不导入应用代码、不调用产品入口**。没有本轮 App JUnit XML 时会失败，必须先跑测试。

## 哈希

| 文件 | SHA-256 |
|---|---|
| `audit_s2_model_transport_v75.py` | `875b5c97e8c91425fee53f74ecba283d36c34ccbd9d510b16608676992e3748b` |
| `s2-model-transport-v75-audit.json` | `cbb40232b764f4d7d62aa4e5e0cdcda3afe48760bafc025dc7dc770a588cecd5` |
| App 传输实现 `RecognitionModelHttpTransport.kt` | `f99660998b647247e5ba03f04f13a75cabbd291d898710ca114794101fcd5d81` |
| App 传输测试 `RecognitionModelHttpTransportTest.kt` | `f0c7ae0a59a9e609832dc5910c6228125df4e16af5809647bd730623e6a4ee58` |

JSON 是 `ensure_ascii=False, sort_keys=True`、紧凑分隔符的单行 UTF-8。仓库根与 `/tmp` 各运行一次，stdout 逐字节相同（`cmp` 退出 0），stderr 空。`implementation_and_tests` 固定本轮 2 个新增文件；`anchored_unchanged` 固定 8 个未改旧文件（冻结新模型协议、旧 `ModelTypes`、旧两个 wire transport、旧 `LlmRuntime`、W-A 适配器、产品 `OmrProofreading`、App 依赖构建文件），共 10 个。

## 机器可核结论

- **有界实现**：新类实现冻结 `RecognitionModelTransport.complete(request): RecognitionModelResponse`；成功的两协议解析器都返回 `rawResponse = raw`（HTTP body 原文），两协议都要求显式非负输入/输出 token 整数（共 4 个 usage 字段读取）。源码无固定 `http://`/`https://` 地址，复用注入的 `HttpWireTransport`/端点 helper。
- **协议映射**：Anthropic 的 `tool_use`/`tool_result`/`input_schema`/`thinking`/`output_config` 与 OpenAI 的 `tool_calls`/`tool_call_id`/`reasoning_effort`/`image_url` 以及共用 `prompt_tokens`/`completion_tokens`/`input_tokens`/`output_tokens` 标记都在新源码中；历史工具调用参数在 Anthropic 必须是 JSON 对象、在 OpenAI 保留原始字符串。
- **凭据与副作用**：token 仅在内存请求头使用；错误消息对 `config.token` 做 `[REDACTED]`；测试断言 token 不进入请求体、不在 provider 错误消息中、网络异常不携带 cause。新传输源码没有文件写入、打印、保存证据或调用旧识别器的 token；不写 trace/证据文件。
- **未接产品**：扫描 6 个生产源码根（commonMain/androidMain/iosMain/jvmMain 及旧 llmomr/新 recognition core）共 100+ Kotlin 文件，`RecognitionModelHttpTransport` 与 `currentV21ModelTransport` **只出现在新实现自身文件**；旧 `currentLlmTransport`/产品入口哈希未变。新工厂内部声明存在，但调用点 0。
- **离线替身**：新测试用 `RecordingHttp : HttpWireTransport` 捕获实际序列化的请求并回放合成响应；无 `java.net.`/`HttpClient`/`URL(`/OkHttp/socket/platformPostJson 调用，不建连接。机器审计只确认代码与 JUnit，不把测试夹具当真实端点。
- **JUnit 实读**：App JVM 完整套件 **105 / 840 tests / 0 failures / 0 errors / 0 skipped**，新 `RecognitionModelHttpTransportTest` **10** 条且测试用例名称逐项匹配、无 stdout/stderr。core/CLI 测试本轮未重跑（代码未改）；编译命令另行实跑成功，但不写入 JUnit 计数、不宣称 native/Android 测试。

## 边界与待办

- `status=bounded_host_model_transport_implemented_and_tested_offline_not_wired_into_product`。
- 不改冻结 `RecognitionModelProtocol.kt`、旧 `ModelTypes`/旧两条 wire transport/旧工厂/产品/W-A，不新增依赖或 wire 版本。
- **W-G09**：非空 `extra_body` 与未开启 `sendReasoningEffort` 的 OpenAI 供应商 native 推理开关未映射，新传输联网前拒绝；旧链 `extraBody` 行为未改。
- **W-G10**：S2 工具结果可带 PNG；Anthropic `tool_result` 支持保留图片，OpenAI Chat Completions 的 tool 消息本映射只支持文本，带图时明确拒绝而非静默丢图；OpenAI 兼容 profile 的带图工具回合仍需后续明确端点能力/映射。
- W-G05 S2 调用账目/页证据口径未做；W-G06–W-G08 未做；无真实模型/网络/识别准确率/速度/K1–K6，无新产品 D，D-046–D-095、Q-02/Q-06 保持。
