# 识别替代 · M1 返工与 M2 单页闭环（2026-12-22）

计划出处：[REPLACEMENT-CLOSURE-PLAN.md](../../REPLACEMENT-CLOSURE-PLAN.md) M1（M2 实跑后返工）、M2「单页闭环」。
本轮把产品新识别从接错的 S2 大模型改为已验证的本地检测器 `copisteria/copista-28m+v12-geometry`，并在构建出来的模拟器 app 上走通单页：新识别 → 校对页 → 保存 → 重开看谱 → 指法页。没有改检测模型、权重、阈值、提示词、真值或识别方法。

## 1. 本轮接线（计划允许的宿主承载）

- **共享严格协议** [LocalDetectorHostProtocol.kt](../../../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/localdetector/LocalDetectorHostProtocol.kt:25)：`local-recognition-host/1.0` 只传 App 已冻结 S1 的 `manifest_json + system_id + crop_png_base64`，返回 `identity + line_result_json + line_result_sha256`；严格拒绝缺字段、未知字段、重复键、错协议和坏身份。
- **本机宿主承载** [LocalRecognitionHostCli.kt](../../../../tools/recognition-cli/src/main/kotlin/com/guitarscore/tools/recognitioncli/localdetector/LocalRecognitionHostCli.kt:53)：`recognition-cli local-host` 只在 `127.0.0.1` 监听（默认 18788）；每个系统请求都经未改动的 `LocalDetectorSystemRecognizer` 做锁身份握手、S1 质量/裁图准入、worker 身份/原文哈希绑定、严格 `LineResultParser` 解析与成功缓存。没有识别逻辑、阈值或历史结果兜底。
- **App 新识别运行时** [V21NewRecognitionEngine.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/V21NewRecognitionEngine.kt:20)：S1 后逐系统调用 [LocalRecognitionHostClient](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt:48)；不再读取 `llm-provider.json`、不再构造 S2 提示词/HTTP 模型请求。客户端再次核对锁定身份（与 `tools/local-pitch-detector/lock.json` 逐字段一致）、原文 SHA-256、系统/裁图绑定及 model/prompt 身份；任一失败即失败，不回退旧识别或 LLM。
- **宿主地址**：模拟器/JVM 默认 `http://127.0.0.1:18788`，可用环境变量 `GUITAR_SCORE_RECOGNITION_HOST` 覆盖；Android 调试默认 `http://10.0.2.2:18788`。当前仍依赖外部 Python/PyTorch/OpenCV 与仓库外 Copisteria 权重，这是本机承载要求，不是三端自带识别器声明。
- **无头验收保存钩子**：`--omr-save-auto` 只用于模拟器无点击注入时验收；它调用与“保存到乐谱”按钮相同的 `saveCurrentOmr()`（[App.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt:2006)），不是另一条保存实现。

## 2. 真实宿主与真实 App 实跑

运行环境：本机 Mac arm64；JDK 21；已启动的 iPad Pro 13-inch (M5) 模拟器（UDID `FD76F0B0-8C0B-4995-956B-07FE0215752A`）；Python worker 使用 `/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python`。

1. `./gradlew :tools:recognition-cli:installDist`，启动 `recognition-cli local-host --lock tools/local-pitch-detector/lock.json --worker <Python> --worker-arg tools/local-pitch-detector/worker.py --port 18788`。`host-start.json`/`host-identity.json` 记录真实身份：`local-pitch-detector/1.0`、`copisteria/copista-28m+v12-geometry`、`v12`、`no-llm-prompt/v2.3-v12-s1-adapter`；`source_sha256=9d63f206…2d243c`、`weights_sha256=0d62838e…3822cd`、`params_hash=20a813f4…b329b55`、`cpu`。
2. 输入为真实排印页 `docs/handoff/prototype/proofreading-v1/original.png`（2380×3368，SHA-256 `89c942fd…2773`，`input-file.sha256`）。S1 得到 `p000`、6 个系统、quality=pass、version `v21-s1-0.2`。
3. 直接经宿主 HTTP 顺序识别这 6 个系统（App 已先命中过同键缓存），6/6 返回 `recognition.line_result/1.1`，0 invalid；合计 **150 个有音高音符、7 个 uncertainties、3 个 accidental observations**。原文和哈希见 `host-line-results/`、`host-page-summary.json`。
4. `OMR_TEST_PAGE=... bash ios/build_app.sh` 构建模拟器包；`xcrun simctl install booted ios/build/GuitarScore-debug.app`。启动参数：`--skip-guide --omr-demo --omr-preview --omr-preview-auto --omr-save-auto`。
5. 实跑界面顺序：
   - `01-app-local-detector-2of6.png`、`02-app-local-detector-6of6.png`：App 在「正在识别」中显示“新识别：本地检测器读取第 2/6 行”“6/6 行”，不是 LLM S2。
   - `03-app-proofreading-ready-unsaved.png`：校对乐谱出现五线谱与六线谱，页眉显示 `omr-page.png · 尚未保存`，按钮为“保存到乐谱”。
   - `04-app-proofreading-saved.png`：自动走同一保存处理后的页面：页眉“尚未保存”消失，按钮变为“打开曲谱”，显示已保存状态。
   - 从 App 容器读到新 `Originals/89c942fd03f7ffd3__omr-page.png`（与输入逐字节同 SHA-256）及新 `Library/mx-9d759b74b86111b742a56ade0b2247b0.musicxml`。保存文件 `saved-score.musicxml` **34,014 字节、SHA-256 `e57af1db…51e1`、38 小节、150 个有音高音符、2 个占位休止**；150 与 6 份真实 LineResult 合计一致。
   - 终止并重新启动构建后的 App：`xcrun simctl launch booted com.guitarscore.app --skip-guide --open mx-9d759b74b86111b742a56ade0b2247b0`。`05-app-reopen-reader.png`：重开后曲谱仍在，能进入看谱页并显示生成的六线谱。
   - 再以 `--open ... --edit` 启动。`06-app-reopen-fingering-edit.png`：打开指法编辑页，显示左手/右手指法、品位、把位以及“第 1/2 页”的指法信息。
6. 同一时间段内 App 的容器已由新保存动作写入上述原谱与乐谱文件；没有调用旧 `recognizeWithLlm`/`LlmOmrAdapter`。本次没有新增/修改任何识别准确率或性能结论。

## 3. 验证

| 检查 | 结果 |
|---|---|
| `:core:recognition:jvmTest` | **31 套件 / 378 测试 / 0 失败 / 0 error / 0 skipped**（新增 `LocalDetectorHostProtocolTest` 2 条） |
| `:tools:recognition-cli:test` | **8 套件 / 28 测试 / 0 失败 / 0 error / 0 skipped**（新增 `LocalRecognitionHostTest` 2 条） |
| `:ios:app:jvmTest` | **112 套件 / 892 测试 / 0 失败 / 0 error / 0 skipped**（新增 `LocalRecognitionHostClientTest` 4 条与保存钩子解析测试 1 条） |
| `:core:recognition:compileKotlinIosArm64`、`compileKotlinIosSimulatorArm64`、`compileAndroidMain`、`checkCoreDependencies` | 通过 |
| `:ios:app:compileKotlinIosArm64`、`compileKotlinIosSimulatorArm64`、`compileAndroidMain` | 通过 |
| `OMR_TEST_PAGE=... bash ios/build_app.sh` | 成功构建模拟器包（本机 `ios/build/GuitarScore-debug.app`） |
| 真实 `recognition-cli local-host` + 6 个真实 S1 系统的 HTTP 验证 | 6/6 返回严格 1.1 LineResult；合计 150 音；详见 `host-page-summary.json` |

## 4. M1/M2 状态与未做边界

- **M1**：返工完成。产品入口的真实新识别运行时已调用已验证本地检测器，不再调用未验证的 S2 大模型；真实固定输入经严格宿主/适配层得到非空、结构合法、可进入校对页的数据。此前“M1 已完成”的错误判断已由本轮代码、测试与真实 App 截图取代。
- **M2**：单页闭环通过。构建后的 App 内完成识别、校对页、保存，重开后看谱和进入指法页。采用仓库已有 `--omr-demo` + 本轮新增仅调试用 `--omr-save-auto` 的无头验收方式（模拟器无点击注入）；未见真实手点差异，因为它调用了同一个保存函数。
- **未做**：M3 的整本多页队列/合并、M4 全部入口清扫、M5 整体验收与封存；没有提前开始统一审计、调阈值、换模型或修历史缺陷。

## 5. 新登记问题（候选，未修）

- **D-096（候选，未排查根因）**：重开看谱提示“2 个音暂时排不出指法，其余音已生成六线谱”，指法页可见部分音符无品位/左右手数字。它不阻断 M2 的进入看谱/指法链路，但会影响“每个音都能按指法弹”的体验；按计划只登记候选台账，待 M5 后统一审计，不在本轮改指法算法、识别输出或阈值。证据：`05-app-reopen-reader.png`、`06-app-reopen-fingering-edit.png`、`saved-score.musicxml`。

## 6. 证据清单

| 文件 | 用途 |
|---|---|
| `01-…2of6.png`、`02-…6of6.png` | 构建 App 的本地检测器逐行进度（2/6、6/6） |
| `03-…unsaved.png` | 校对乐谱与未保存状态 |
| `04-…saved.png` | 保存后“打开曲谱”状态 |
| `05-…reader.png` | 终止重开后从已存 `mx-9d759b…` 打开看谱页，含六线谱 |
| `06-…fingering-edit.png` | 重开后进入指法编辑页（第 1/2 页） |
| `host-start.json`、`host-identity.json`、`host-stderr.txt` | 真实宿主启动与环境身份；stderr 为空 |
| `host-page-summary.json`、`host-line-results/p000-s01..s06.json` | 6 个真实 S1 系统经宿主返回的严格 LineResult 摘要与原文 |
| `run-summary.json`、`input-file.sha256`、`saved-original-link.txt` | 输入、身份、统计与原始/保存谱对应关系 |
| `saved-score.musicxml` | App 实际写到模拟器容器的新 MusicXML 副本（sha256 已记入 `run-summary.json`） |
| `SHA256SUMS` | 本目录证据文件 SHA-256 清单（不包含此清单自身） |
