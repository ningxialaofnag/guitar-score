# 第一次统一审计 · 第 24 段 E-05 替换干净（2026-12-23）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」；本段只审最后一项入口专项 **E-05「替换干净」**：生产入口只走新运行时；无旧识别调用/配置入口/兜底；源码、包内可见提示；必要时用真实入口观察。**只检查、留证据、登记缺陷，未改产品源码、模型、阈值或旧期望。**

**结论：部分通过。** 生产入口接线是干净的：233 个产品 Kotlin 源文件中，旧识别/旧适配器/旧模型配置入口符号 0 条；`recognizePickedFile` 仅声明 1 处、App 仅两条调用（单页与队列），`NewRecognitionRuntime.recognize` 只有 1 处调用；唯一实现 `V21NewRecognitionEngine` → 本机宿主已验证本地检测器 `copisteria/copista-28m+v12-geometry`，身份不符/宿主失败直接抛错，没有旧识别兜底；入口守卫本轮重跑 **2/2 通过**。M5 封存可执行包中能读到新识别/本地检测器身份，读不到旧入口/旧模型配置符号。**但包内可见提示仍不干净**：既有 **D-103（中，未修）** 在关于页仍把识谱模型写成已退出的 DeepSeek Flash 云端模型并称可接其他兼容模型（[关于页截图](../ap19/screens/ap19-06-about.png)）；本轮同时真界面新登记 **D-105（低，未修）**：当前入口新建的两条新识别任务失败后，整理同一原谱并保存，成功回执仍写「旧识别队列任务已移除」，失败说明也写「旧识别不会兜底」。故本段不能记通过。

## 1. 对象、范围与产物

- **被测包**：M5 同一封存 `ios/build/GuitarScore-debug.app`，`0.2.0 (20261219)`；可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`。本轮开始、测试后和复位后哈希相同；未重建 App、未改产品源码。[设备与包](artifacts/e05-device-and-app.txt)
- **设备**：AP20 专用模拟器 `GuitarScore-FirstAudit-AP20`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `8DDAC5D8-91DE-4AB1-9239-31A512450556`，竖屏浅色），51 本真实封存基线（`Documents` 364 文件、偏好 `31aca3f7…`）。
- **只读自动审计**：[`audit_e05.py`](audit_e05.py)，只读生产源集与同一封存可执行包，不执行 App、不联网、不调用模型；输出 [e05-source-audit.json](artifacts/e05-source-audit.json)（8,306 B，结果可重复）。扫描范围是 `ios/app/src/{commonMain,iosMain,androidMain,jvmMain}` 共 **233 个 `.kt`**，不含测试源集。
- **守卫重跑**：`JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home ./gradlew :ios:app:jvmTest --tests com.guitarscore.app.omr.RecognitionEntryReplacementGuardTest --rerun-tasks --console=plain` → **BUILD SUCCESSFUL，2 测试 / 0 失败 / 0 error / 0 skipped**（0.145 s）。[总结](artifacts/e05-guard-test-summary.txt)
- **本轮真界面复现**：新建临时工程 `/private/tmp/ipad-uitest-e05`（源归档 [测试](test/R232E05AuditTests.swift)、[工程](test/project.yml)、[宿主](test/HostApp.swift)），`xcodebuild build-for-testing` 后仅跑 `E05UITests/R232E05AuditTests/testE05D105OrganizerReceiptAfterCurrentQueueFailure`，**100.820 秒、0 失败**（[原始日志](logs/e05-d105.log)、[观察摘录](artifacts/e05-d105-observation.txt)、[2 张 2064×2752 截图](screens/)）。

## 2. 生产入口与封存包：新运行时是唯一接线

| 检查 | 实测 | 判定 |
|---|---|---|
| 旧识别/旧适配器/旧配置入口 `recognizeWithLlm`、`LlmOmrAdapter`、`LlmRecognitionEngine`、`ModelProviderScreen`、`llm-provider.json`、`GUITAR_SCORE_LLM_CONFIG`、`--model-config`、`识别模型与 API Key` | 233 个生产源文件中全部 **0 条** | 无旧调用/入口/配置符号 |
| `recognizePickedFile(` | 共 3 处：`OmrProofreading.kt:4241` 声明；`App.kt:1276` 单页识别、`App.kt:1518` 队列任务 | 文件/相册/相机/查看器/队列/重试/续跑全部先汇入这唯一函数 |
| `NewRecognitionRuntime.recognize(` | 仅 `OmrProofreading.kt:4271` 一处；`NewRecognitionRuntime.install(` 生产 **0 处** | 只有唯一入口能调用运行时 |
| 新运行时实现 | 唯一 `V21NewRecognitionEngine`（`V21NewRecognitionEngine.kt:20-22`），在 `NewRecognitionRuntime.kt:28` 默认装配；默认客户端 `LocalRecognitionHostClient()` | 不是旧引擎，也没有并排第二条链 |
| 身份/失败分支 | `LocalRecognitionHost.kt:24-33` 锁定 `copisteria/copista-28m+v12-geometry` / `v12` / `no-llm-prompt/v2.3-v12-s1-adapter` / `cpu`；身份、哈希、系统、裁图、模型不符直接 `NewRecognitionFailedException`；网络/非 200 也抛同一个新识别错误（`:84-125`）；`startRecognition` catch 后只设 `OmrUiState.Failed`（`App.kt:1290-1319`），不调用旧引擎 | 无旧识别兜底 |
| 宿主地址 | `GUITAR_SCORE_RECOGNITION_HOST` 仅作本地宿主地址覆盖（iOS 默认 `http://127.0.0.1:18788`、Android 默认 `http://10.0.2.2:18788`），不是旧模型配置入口 | 无配置界面回归 |
| 封存包旧入口/旧配置标识（UTF-8 / UTF-16LE） | `recognizeWithLlm`、`LlmOmrAdapter`、`LlmRecognitionEngine`、`ModelProviderScreen`、`llm-provider.json`、`GUITAR_SCORE_LLM_CONFIG`、`--model-config`、`识别模型与 API Key` 各 **0 / 0** | 包内无可达旧入口/配置标签 |
| 封存包新本地身份 | `新识别：已验证本地检测器`、`新识别：本地检测器读取第 `、`新识别：校正、裁切、分行`、`copisteria/copista-28m+v12-geometry`、`no-llm-prompt/v2.3-v12-s1-adapter` 各 1 处（UTF-16LE） | 包内是新本地识别 |

**真实入口此前已逐项走过**：E-01 文件/识别导入、E-02 相册/相机、E-03 原谱查看器/曲库长按、E-04 识别队列/整本，均见「新识别：本地检测器读取第 … 行」且保存/重开正常（除已登记 D-097/D-098 的失败回执/样本问题）；A-P19 的设置无旧模型配置入口。本轮未重复烧这些全流程；E-05 用全生产源集与同一封存二进制补上全局接线/可见残词检查，并额外真界面复现 D-105，本轮复现的 2 条队列错误仍含 D-097/D-098 的既有 traceback/失败现象（不改判、不另编号）。

## 3. 新登记 D-105（低，未修）：当前新识别任务在回执/失败说明中仍被叫「旧识别」

- **真实步骤（100.820 秒、0 失败）**：51 本基线上从「添加 → 识别导入 → 按页识别整本 PDF」用系统 Files 选入真实 2 页原谱 `r160-lagrima.pdf`（441,615 B，SHA-256 `ecb663a8…4545442`），得 `已加入后台识别队列：r160-lagrima.pdf 2 页，原乐谱已归档。`；队列实际由当前新识别处理，两条都显示 `新识别在 p000-s01 / p001-s01 行失败：新识别：本机识别宿主返回失败` 并进入 `失败 2 页`（[队列截图](screens/e05-d105-03-current-new-recognizer-queue-both-failed.png)）。返回曲库打开同一原谱 `r160-lagrima, 2 页`，更多 → 整理页面，第 1 页向右转 90°，点「保存整理后的原谱」；**成功回执实读 `页面已更新：现在共 2 页；旧识别队列任务已移除`**（[回执截图](screens/e05-d105-06-save-receipt-still-says-old-recognition-queue.png)、[日志摘录](artifacts/e05-d105-observation.txt)）。这两条任务本轮从当前入口新建，不是升级前的旧任务。
- **同次失败说明**：两条错误文案末尾都附 `旧识别不会兜底`（[队列截图](screens/e05-d105-03-current-new-recognizer-queue-both-failed.png) 可见；与 D-097 的 traceback 泄漏不是同一项）。
- **只读定位**：`App.kt:3793-3796` 的 `hadOldQueueRows = recognitionQueue.jobs.any { it.originalId == oldId }` 命中任意状态（含本轮当前新识别的失败/已完成/排队）的任务就 `withoutOriginal(oldId)`；`:3941` 对任意命中固定拼 `；旧识别队列任务已移除`，`:3971` 进 `originalEditNotice` 显示。`LocalRecognitionHost.kt:86,91` 的当前新识别连接/宿主失败文案固定以「旧识别不会兜底」收尾。整理转页/清任务本身成功，问题只在这组面向用户的措辞把本轮新识别说成旧识别、并向用户暴露内部架构说明。
- **影响/状态**：低优先级文案/体验；不证明存在旧识别调用、旧配置入口或实际回退，也不导致数据丢失。只登记未修，未改文案/源码。

## 4. 已有 D-103 在 E-05 中仍然成立（不另编号）

同一封存包可执行文件的 UTF-16LE 文案逐条命中（各 1 次）：`DeepSeek Flash · 识谱模型`、`本应用默认通过 DeepSeek API 调用多模态模型 DeepSeek-V4.1-Flash`、`也可在设置中接入其他兼容模型`、`DeepSeek 模型许可`；源码在 `AboutScreen.kt:34,105-119`。实际关于页画面、当前真实本地检测器身份和 D-103 原登记见 [AP19 证据](../ap19/README.md) 与 [关于页截图](../ap19/screens/ap19-06-about.png)。因此包内可见提示并不可称「替换干净」：既有 D-103 + 新 D-105。

## 5. 边界与未宣称

- **非入口历史代码仍存在**：`ios/app/src/commonMain/.../recognition/v21/RecognitionModelHttpTransport.kt` 等停止路线的实验类仍留在源集，前者只在自身声明，其他生产源引用 **0**、封存包中类名标识 UTF-8/UTF-16LE **0/0**；`core/llmomr` 历史模块仍作为工程依赖保留（共享类型/质量预处理等），但无旧识别调用/入口。它们未被产品入口实例化，故不当作旧调用/配置入口/兜底，也不在 E05 顺手删除；后续修复队列不得借此扩范围。
- E-05 不以静态扫描冒充准确率/速度验收；识别/速度硬指标仍未达标、未测。未上 iPad 真机，仍为模拟器。未重测 D-096–D-104；D-096、D-097、D-098 在本轮 D-105 路径自然再现，保持未修。
- 本轮测试结束后必须硬恢复：AP20 `Documents` 对 `/private/tmp/r202-start` `diff -qr` **0 行**，**364 文件 / 51 原谱 / 219 页稿 / 51 整本 / 309 Library**，偏好 SHA-256 `31aca3f7…e1e49`（同基线），目录权限 755，封存包 SHA 未变。见 [复位记录](artifacts/e05-reset-final.txt)。产品源码 0 改动（`git diff -- ios core tools contracts` 空）。

## 6. 复现

```bash
cd /Users/kevin/看谱软件/guitar-score
python3 docs/recognition-v2.1/evidence/first-unified-audit-2026-12-22/e05/audit_e05.py \
  > /tmp/e05-source-audit.json
JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home ./gradlew :ios:app:jvmTest \
  --tests com.guitarscore.app.omr.RecognitionEntryReplacementGuardTest --rerun-tasks --console=plain
# 真界面：把 test/ 三文件放 /private/tmp/ipad-uitest-e05，生成工程后 build-for-testing；
# 模拟器 App 容器 Documents/E05-fixtures/r160-lagrima.pdf 仅走系统 Files 选择器点选，不写 Originals/Library。
xcodebuild test-without-building -project /private/tmp/ipad-uitest-e05/IPadUITestE05.xcodeproj \
  -scheme E05UITests -destination "id=$(cat /private/tmp/ap20-udid)" \
  -derivedDataPath /private/tmp/gs-first-audit-e05-derived \
  -resultBundlePath /private/tmp/gs-first-audit-e05-d105.xcresult \
  -only-testing:'E05UITests/R232E05AuditTests/testE05D105OrganizerReceiptAfterCurrentQueueFailure'
xcrun xcresulttool export attachments --path /private/tmp/gs-first-audit-e05-d105.xcresult \
  --output-path /private/tmp/e05-att-d105
```

## 7. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；入口专项 **E-05 替换干净**（FIRST-UNIFIED-AUDIT 最后一项）。
- **完成项**：M5 同一封存包/AP20 51 本基线；233 生产源 + 封存包全局只读审计证新运行时唯一接线、无旧调用/旧配置入口/兜底，守卫 2/2；真界面 100.820 秒 0 失败复现整理回执，登记 D-105；既有 D-103 在包内确认仍成立；测试后全恢复，产品源码 0 改动。**第一次统一审计全部 20 条主路径 + 6 项入口专项至此走完**（通过/部分通过按各段记录，不宣称产品可交付）。
- **新登记的问题**：**D-105（低，未修）**：当前新识别的已失败任务在原谱整理保存回执被称「旧识别队列任务已移除」，失败说明也附「旧识别不会兜底」。D-103（中，未修）既有；D-096–D-104 未修。
- **下一轮计划项**：按《识别精修计划》立即做 **精修 0 · 审计收口与缺陷登记造册**：把本轮与历史缺陷逐条核实现态/分类/证据/根因归属/优先级/验收，写公开登记册；再排修复队列（每条一卡）；仍不提前修缺陷。
