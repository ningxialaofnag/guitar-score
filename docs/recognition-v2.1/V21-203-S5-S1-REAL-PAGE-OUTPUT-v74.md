# V21-203 / S5 · V21-501：W-A 真实页 S1 输出（v74）

日期：2026-12-22。计划出处：[v73 接线设计 §3/§7](V21-203-S5-REAL-PRODUCER-WIRING-v73.md)（W-A）、[实施计划](IMPLEMENTATION-PLAN.md) v73 下一轮。按既定计划连续推进，不改路线、不另问常规工程口径。

> **状态：W-A 有界组件已实现并通过离线测试；没有接入任何产品入口。** 真实产品仍走旧 `recognizePickedFile → recognizeWithLlm → LlmOmrAdapter`；新链仍不产 `LineResult`、不形成 `S5CapturedPage`、不切产品、不宣称 S5/准确率/速度/K1–K6。

## 1. 本轮做了什么

第一处真实生产者边界已经可以运行：**已解码的一页 → 确定的灰度转换 → 未改动的 `S1PagePreprocessor` → 唯一规范 `manifestJson` + 真实 `PreprocessOutcome`**。这是新链的 S1 输出对象，不是捕获成功页。

| 交付 | 文件 | 内容 |
|---|---|---|
| core 唯一规范编码 | [PageManifestJson.kt](../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/PageManifestJson.kt#L20-L113) | `object PageManifestJson` 公开；新增 `encode(PageManifest): String`，从旧 CLI 原样下沉字段顺序、六位小数舍入、数字格式、转义与换行；原 `parse` 的严格行为不变 |
| CLI 委托 | [Main.kt](../../tools/recognition-cli/src/main/kotlin/com/guitarscore/tools/recognitioncli/Main.kt#L246-L248) | `ManifestJson.encode(m) = PageManifestJson.encode(m)`；旧布局/第二份 bbox/数字 writer 已移除，CLI `prepare` 仍写同一字节 |
| App 真实页适配 | [S1RealPageProducer.kt](../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/S1RealPageProducer.kt#L19-L130) | 新的 v21 内部边界；`S1RealPageProducer.produce(PageInspection, PreprocessConfig, measuredSourceDpi?)` 输出 `S1RealPageOutput` |
| App 依赖 | [ios/app/build.gradle.kts](../../ios/app/build.gradle.kts) | commonMain 新增 `implementation(project(":core:recognition"))`，旧 `:core:llmomr` 依赖保留；没有改 UI/识别入口 |
| 测试 | [PageManifestJsonEncodingTest.kt](../../core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/page/PageManifestJsonEncodingTest.kt)、[S1RealPageProducerTest.kt](../../ios/app/src/commonTest/kotlin/com/guitarscore/app/recognition/v21/S1RealPageProducerTest.kt)、[ManifestJsonTest.kt](../../tools/recognition-cli/src/test/kotlin/com/guitarscore/tools/recognitioncli/ManifestJsonTest.kt) | 新 3 条编码测试、7 条 App 适配测试及 CLI 委托一致性断言 |

## 2. W-A 行为口径

### 2.1 规范 manifest 编码

- 旧 CLI 在改动前先产出两份金样，保存在测试里：带两系统/转义/控制字符/透视/六位舍入的 **1984 字节**原文（SHA-256 `5a20576e…8558b4b`）与空系统 **461 字节**原文（SHA-256 `63f45e75…fb4957`）；新 core 编码逐字节相等，且 parse→typed manifest→re-encode 字节相同。
- 新编码仍是 `recognition.page_manifest/1.0`，没有新 wire 版本，未改 `page-manifest.schema.json` 或任何冻结 DTO。
- CLI `ManifestJson.encode` 只剩一行委托；core 是唯一格式来源。

### 2.2 真实页输入与来源字节

`S1RealPageProducer.produce` 只读取真实 `PageInspection` 的 `decoded.width/height/rgb`、真实 `pageIndex/pageCount`、选中 `file.isPdf/bytes`；不读旧 `RecognitionOutcome`、草稿或校对 Score。

- 页号先查 `0 until pageCount`，再查现有 `pNNN` 可表示的 `0..999`；错误在进入 S1 前抛出 `IllegalArgumentException`。
- RGB 严格校验恰为 `width*height*3` 字节（防截断/补零），用旧路径同一确定性公式 `((77*r + 150*g + 29*b) shr 8).coerceIn(0,255)` 转新 `GrayPage`；不把旧 `GrayImage` 当新类型。
- 单张图片/相册/相机：`originalBytes=file.bytes`；`manifest.source.file_hash` 是该图片原文件字节 SHA-256，口径 `ORIGINAL_PAGE_FILE`。
- PDF 某一页：`originalBytes=null`；S1 以它自己生成的 canonical 灰度 PNG 取哈希，口径 `CANONICAL_GRAY_PNG`。**不传整份 PDF 容器字节**，所以不会把整份文件哈希配给页；这不修 D-094，也不宣称 PDF 页对象/渲染字节已绑定。
- `measuredSourceDpi` 默认 `null`，当前真实 `DecodedPageImage` 没有 DPI 元数据；manifest `source.dpi=null`，`render_dpi` 取 S1 默认目标 `600.0`，只是目标渲染尺度，不是实测 DPI。不得传旧 `RasterPage.dpi=300`；若将来宿主确有实测值才可显式传入（S1 仍校验正有限数）。
- 计时只包住 S1 `preprocess` 一次调用，字段 `s1ElapsedMs` 只表示 S1 实际耗时；不是整页墙钟、`stage_timings` 或费用。

### 2.3 输出与状态

`S1RealPageOutput` 只有 `outcome`、`manifestJson`、`manifestSha256`、`sourceByteBasis`、`s1ElapsedMs` 五个字段。`manifestSha256` 是 UTF-8 `manifestJson` 字节的实际 SHA-256。`outcome.crops`/`cropPngs` 保持 S1 返回的原对象/原字节，不重编码裁图。

适配器不筛 S1 状态：`pass` 有真实系统/裁图；空白页仍 `skipped/noStaff/systems=[]`；过暗等仍 `reject` 并保留真实质量检查和原因。`skipped`/`reject` 同样返回真实 manifest 原文与哈希，调用方不得当成功页；本对象没有任何识别、校核、捕获或 Score 字段。

## 3. 规范化发现：D-095（本轮只登记，不改旧 S1/finalizer）

实跑倾斜合成页时发现：S1 在内存里返回未量化 Double；旧 CLI 编码规则会把每个数舍入到六位小数再写文本。因此 `raw.manifest != PageManifestJson.parse(PageManifestJson.encode(raw.manifest))`。新测试中 `assertNotEquals(raw.manifest, result.outcome.manifest)` 实际通过，证明这个差异真实存在。

既有 `RecognitionPageFinalizer` 会先 parse 原始 JSON，再与请求里的 typed manifest 严格判等，不一致即 `manifest_mismatch`。所以不能把 S1 原始高精度 DTO 和它的规范 JSON 直接配给下游。

**W-A 的边界处理**：适配器只编码一次 → 严格 parse 读回 → 再编码验证字节非漂移 → 用 `raw.copy(manifest=typedManifest)` 作为 `outcome.manifest`。这样 `outcome.manifest == PageManifestJson.parse(manifestJson)` 且再次编码逐字节同；裁图对象/字节不动。只是把内存数对齐到既有 CLI 原始字节的六位小数表示，不新增字段、不改值来源、不改 S1/finalizer。已登记 **D-095**，以后接 finalizer 的通用路径不得再拿未量化 DTO 直接比较。

## 4. 验证实跑

环境：JDK 21，`ANDROID_HOME=/Users/kevin/Library/Android/sdk`；全部为本地离线合成夹具，无网络/模型调用/真实样本准确率。

| 命令 | 结果 |
|---|---|
| `./gradlew :core:recognition:jvmTest --rerun-tasks` | **27 套件 / 330 测试 / 0 失败 / 0 error / 0 skipped**（原 327 + 新 `PageManifestJsonEncodingTest` 3） |
| `./gradlew :tools:recognition-cli:test --rerun-tasks` | **7 套件 / 26 测试 / 0 失败 / 0 error / 0 skipped**（含修改后的 `ManifestJsonTest` 委托断言） |
| `./gradlew :ios:app:jvmTest --rerun-tasks` | **104 套件 / 830 测试 / 0 失败 / 0 error / 0 skipped**（原 823 + 新 `S1RealPageProducerTest` 7） |
| `./gradlew :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain checkCoreDependencies` | 成功；两个模块的 JVM、iOS arm64、iOS simulator arm64、Android main 编译与 core 依赖方向/平台边界检查通过 |

**未做/不宣称**：native/Android 测试没有跑（既有 D-090 的可移植性阻塞未修）；本轮 App 测试是 JVM 合成 RGB 和真实 `PageInspection`/`PickedRecognitionFile` 对象，不证明真机解码、真实扫描页质量或端到端识别；未跑真实 `decodeRecognitionPage`、模型、finalizer/bundle、整本、K1–K6。

新增测试逐项覆盖：

- core：旧 CLI 两份金样逐字节/SHA/长度；parse 读回严格等于规范化 manifest 且再编码相同；非有限数拒绝。
- App：真实 `PageInspection` 第 2/5 页两系统输出 `p002-s01/s02`、裁图大小/SHA 与 PNG 字节一致、manifest 解析/再编码/哈希一致、重复调用字节同；PDF 第 3/10 页哈希等于 canonical 灰度 PNG 且不等于整份 PDF 字节；RGB 公式与非法字节数；空白 skipped、过暗 reject 均保留原因、无裁图无成功页；倾斜页内存全精度 vs 规范读回归一化；页号越界/pNNN 超限/RGB 长度错在 S1 前拒绝。

## 5. 机器证据与边界

- [v74 证据目录](evidence/route-detector-2026-12-22-v74-s1-real-page-output/README.md)：只读审计脚本 SHA-256 `ff7df9b5…2e7b39`，单行 JSON SHA-256 `6d007d8a…8449f0`；仓库根与 `/tmp` 运行输出逐字节同。脚本不运行 Gradle，只读已完成的 JUnit XML 和源码；JUnit 计数上面已列。JSON 固定已改/新增文件哈希及 11 个未改旧文件哈希。
- **不改旧链**：`OmrProofreading.kt`、`LlmRuntime.kt`、`PageRecognition.kt`、`S1PagePreprocessor.kt`、`RecognitionPageFinalizer.kt`、冻结 manifest schema 等哈希与改动前一致。生产源码中 `S1RealPageProducer` 只出现于自身声明，无产品/UI/识别入口调用；`S1PagePreprocessor(` 构造点只有旧 CLI 与这个新适配器。
- **仍未做**：W-B 的 S2 生产 `RecognitionModelTransport` 不存在（W-G04），S2 calls 进入页证据的账目口径未定（W-G05）；W-C 的 `ValidationContext`/carry builder、生产 reviewer 与 Q-06（W-G06/G07）；W-D 整页捕获/finalizer 接线与页计时口径（W-G08）。W-G01 页号/灰度接线与 W-G03 编码器已在新的独立边界实现，W-G02 的来源字节/默认 DPI 口径已落适配器，但都未接产品且 D-094 不因此修复。真实页能进 P0 捕获的数量仍是 **0**，可交 finalizer 的仍是 **0**。
- **新登记问题**：D-095（规范数值量化与 finalizer 严格等值，旧 S1/finalizer 未改；W-A 边界已读回）。D-046–D-094、Q-02/Q-06 保持；无其它新 D。

## 6. 下一轮（v75 / W-B 第一段，仍不切产品）

按 v73 §4/§7 顺序进入 W-B：先只读核对当前旧 `ModelConfig`/`currentLlmTransport`/`PlatformHttp` 的请求-响应与协议能力，为 v2.1 `RecognitionModelTransport` 做最小宿主适配规格——明确 messages/tools/tool_calls/rawResponse 的协议映射、仅支持明确已知协议且不静默降级、凭据不入 trace/证据；随后可在 **本地替身 HTTP** 上实现并测试新传输映射。不改变旧 transport/模型配置/产品路径，不发真实模型请求，不把当前 `milestone_pitch_only` 提示词冒充全字段结果；逐系统执行器/S2 调用账目 W-G05 另段处理。若发现需改路线或冻结证据契约，停报用户。

## 7. 本轮收尾

- **计划出处**：`V21-203-S5-REAL-PRODUCER-WIRING-v73.md` §3/§7（W-A）；`IMPLEMENTATION-PLAN.md` v73 下一轮。
- **完成项**：core `PageManifestJson.encode` 唯一编码 + CLI 委托；真实解码页的 `S1RealPageProducer` 适配与 10 条新测试（3 core + 7 app）；旧 CLI 金样、字节/哈希/来源/DPI/状态/路径边界均实跑核对；更新机器证据、实施计划、ROUTE、进度总览与看板。
- **新登记的问题**：D-095；D-046–D-094、Q-02/Q-06 保持；W-G04–W-G08 是接线待办不是 D。
- **下一轮**：v75 / W-B 第一段——新 `RecognitionModelTransport` 宿主适配的最小规格/实现与本地替身测试；不切产品，不造捕获页/Score。
