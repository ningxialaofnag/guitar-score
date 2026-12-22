# 识别替代 · M4 全部入口替换干净（2026-12-22）

计划出处：[REPLACEMENT-CLOSURE-PLAN.md](../../REPLACEMENT-CLOSURE-PLAN.md) M4「全部入口替换干净」。
本轮只清产品识别入口与接线，不提前做 M5 真实谱页整体验收，不开始统一审计，不修 D-096。

## 1. 轮内改动

1. **删除旧大模型识别桥**：删除 `ios/app/.../omr/LlmOmrAdapter.kt`，并从 `LlmRuntime.kt` 删除 `recognizeWithLlm`、旧模型配置解析、旧端点传输、旧调用链保存辅助。旧 `RecognitionProofreadingPage` 数据结构原样移到独立文件，仍由 `NewRecognitionAdapter` 填充。
2. **删除旧识别模型配置入口**：设置页不再显示「识别模型与 API Key」；同时删除 `ModelProviderScreen`、配置草稿/预设编辑器、模型配置读写、`--model-config` 验收开关和对应 15 条旧配置测试。它们已不对应本机检测器，继续显示会让用户误以为改 API Key 能影响新识别。删除旧功能测试不是改断言求绿；现有识别测试保留并新增守卫。
3. **接通三种来源的错误文案**：抽出 `recognitionPickFailureMessage(source, result)`，文件、相册、相机三个来源共用；取消静默留在原页，不可用/失败带来源名和原因。单页失败仍走 `OmrUiState.Failed` 的「识别失败」面板；队列仍用 `FAILED` 原因与「重试」。
4. **加生产入口守卫测试**：`RecognitionEntryReplacementGuardTest` 检查生产四源集不含旧识别/旧模型配置符号，App 只有单页和队列两处 `recognizePickedFile(` 调用，且 `NewRecognitionRuntime.recognize(` 只在唯一入口 `recognizePickedFile` 内。另加 `RecognitionEntryMessageTest`，并给既有空/无音高/错页号拒绝测试补明确文案断言。

## 2. 全部识别入口清单（生产代码）

| 入口 | 产品接线 | 实际识别 | 旧识别/兜底 |
|---|---|---|---|
| 识别导入 → 文件 / 相册 / 相机 | `RecognitionImportScreen` → `chooseRecognitionSource` → `pickRecognitionSource`（iOS/Android actual）→ `startRecognition` | `recognizePickedFile` → `NewRecognitionRuntime.recognize` | 无 |
| 单页取消 / 失败重试 | 取消清除当前页任务；失败面板「重试」→ `startRecognition` | 同一条 `recognizePickedFile` | 无 |
| 曲库导入原谱（PDF/图片） | 只归档原谱；识别从原谱查看器进入 | 同 `openProofreadingPage` | 无 |
| 扫描原谱（相机单张、相册多张/单选） | 只做转正/裁边并按页归档为原谱 PDF，之后由原谱查看器「识别」进入 | `openProofreadingPage` → 未缓存页才 `startRecognition` | 无 |
| 原谱查看器「识别这一页」/ 曲库原谱「识别」 | `openProofreadingPage`：已有 `rqp-` 页缓存只读回保存稿；未缓存页进入质量检查 | `startRecognition` → `recognizePickedFile` | 无 |
| 识别队列「添加文件」 | `chooseQueueFile` → `enqueueRecognitionFile` → `ensureQueueWorker` → `runQueueJob` | 同一条 `recognizePickedFile` | 无 |
| 队列取消 / 重试 / 终止续跑 | 取消只改排队状态并停当前 worker；重试重排队；恢复只补未完成页 | `runQueueJob` → `recognizePickedFile` | 无 |
| 整本合并 / 打开校对 | 逐页结果先写 `rqp-` 缓存，全部完成才合并；校对缓存的邻页只读回 | 不再调用识别；首次识别仍走上面同一条 | 无 |

控制台来源选择、原谱查看器和队列按钮都进入上表同一条函数链，没有并排旧按钮、旧算法名分支或失败后回退。扫描原谱只归档不识别，原谱查看器再按当前页走新识别。

## 3. 错误 / 取消 / 无结果提示

| 情况 | 结果与提示 |
|---|---|
| 文件/相册/相机不可用或失败 | 带来源名和原因；如「相机不可用：…」「相册失败：…」，由 `RecognitionEntryMessageTest` 对三种来源逐一验证 |
| 来源选择取消 | 不报错、保持当前页 |
| 单页识别失败 | `OmrUiState.Failed` → 校对页标题「识别失败」→ `FailedPanel` 显示原因、提供「重试」与「返回乐谱」 |
| 单页用户取消 | 取消运行中任务并清掉识别页，不报错误 |
| 页面无谱表/无系统行/质量不过/无有效音高 | 新引擎或新适配层抛出明确原因；空行、无音高、页号不一致的文案由 `NewRecognitionAdapterTest` 断言，单页/队列均显示该原因 |
| 队列失败 / 取消 / 重试 | `FAILED` 显示原因和「重试」；`CANCELLED` 显示「已取消」及「重试/移除」；`retryQueueJob` 走同一条新识别 worker |

M4 没有为提示另写一套识别管线，提示只接到现有单页状态/队列状态。

## 4. 验证结果

- 静态清扫：生产 `commonMain/iosMain/androidMain/jvmMain` 对旧 `recognizeWithLlm`、`LlmOmrAdapter`、`LlmRecognitionEngine`、旧模型配置文件/环境变量/开关无匹配；详见 `source-audit.txt`。
- `./gradlew :ios:app:jvmTest --rerun-tasks`：**111 套件 / 882 测试 / 0 失败 / 0 error / 0 skipped**。M4 新守卫与文案测试共 4 条通过；旧识别真实入口测试仍通过。总数下降是删除 15 条专属旧模型配置功能的旧测试、同时新增 4 条守卫/文案测试。详见 `test-summary.json`。
- `./gradlew :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain`：**BUILD SUCCESSFUL**。
- `bash ios/build_app.sh`（`OMR_TEST_PAGE` 指向真实验证页）：**构建出 `ios/build/GuitarScore-debug.app`**，可执行文件 122,925,664 字节，SHA-256 见 `build-summary.json`。
- 历史 `core/llmomr` 引擎与 `tools/llm-omr` 命令行仍在仓库作为历史模块；它们不是 App 生产入口，App 生产源集对旧引擎零引用，未把它们作为结果兜底。新识别的 S1、宿主协议、检测器身份/阈值/权重均未改。

## 5. 收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` M4。
- **完成项**：清理旧适配器/旧 LLM 桥/旧模型配置入口与开关；清单覆盖文件、相册、相机、原谱查看器、队列、重试、取消、续跑、无结果提示；新增静态与文案守卫；App JVM 测试、三端 main 编译、模拟器 App 构建全部通过。
- **新登记的问题**：无。D-096 保留候选原状未修；未开始统一审计。
- **下一轮计划项**：M5整体验收并封存——在构建好的 app 上以真实谱页走单页和整本，留输入、界面状态和产物，之后才冻结替代闭环并进入第一次统一审计。

## 6. 证据文件

| 文件 | 用途 |
|---|---|
| `source-audit.txt` | 生产源集清扫、入口/重试/来源选择行号、旧引擎只留历史模块的核对输出 |
| `test-summary.json` | 测试命令、套件/测试计数和新增或移除测试说明 |
| `build-summary.json` | 三端编译结果、构建 App 路径、可执行文件大小与 SHA-256 |
| `SHA256SUMS` | 本目录证据文件校验清单（不包含自身） |
