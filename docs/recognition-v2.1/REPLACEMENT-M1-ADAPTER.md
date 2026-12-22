# 识别替代 · M1 新识别输出对接记录

日期：2026-12-22。计划出处：[REPLACEMENT-CLOSURE-PLAN.md](REPLACEMENT-CLOSURE-PLAN.md) §2 M1、§3 本轮执行边界。

## 1. 完成项

M1 出口已验证：

- **新识别 → 校对页适配层**：`ios/app/.../omr/NewRecognitionAdapter.kt` 只接收新识别自己的 `LineResult` / `PageManifest`，不读取旧 `RecognitionOutcome`、旧草稿或旧 MusicXML。它把新识别的印刷有音高符头写入现有 `Score`/`OmrPageResult`、原图 bbox 和 `RecognizedNote`，并保留新识别的 warning/uncertainty。
- **固定输入实测**：用 v2.1 新识别真实输出 `p000-s01..s04`（4 行、173 个有音高符头，原证据 `docs/recognition-v2.1/evidence/route-detector-2026-12-22-v14-host-boundary/artifacts/line-results/`）经适配层得到 `OmrPageResult`：173 条 `recognized_notes`、非空 `score.measures`、音符 id 唯一且与谱面音符一一对应；经现有 `proofreadingIssues` 检查 **0 个 ERROR 阻断**。
- **识别入口改为调用新识别**：`recognizePickedFile` 不再调用 `recognizeWithLlm`/`LlmOmrAdapter.toProofreadingPage`，改为调用 `NewRecognitionRuntime`。运行时默认安装 `V21NewRecognitionEngine`：解码页 → S1 → 新 S2 逐系统执行器 → `LineResult` → 新适配层。旧识别代码暂时保留到 M4 删除，但产品入口没有旧调用、没有旧兜底。
- **失败语义**：新识别未通过页面质量检查、无谱表、非空页无音符、逐行识别失败都会抛出新识别自己的失败信息；不会回退旧识别。

## 2. 已知口径（本步不冒充真实语义）

当前新识别 `PitchLinePromptFactory`/`LineResult` 是已登记的 `milestone_pitch_only` 音高里程碑：只确定印刷有音高符头，时值、小节、声部、休止、指法、奏法仍未识别。适配层为了让现有校对页解析器得到非空且结构合法的 `Score`，按输入事件顺序每 4 个音放一小节、全部记为四分音符，余位补四分休止；每一页的 `warnings` 和每个 `OmrPageResult` 都明确写明“占位、不代表真实乐谱语义”。这是 M1 的结构适配占位，不是节奏识别结果，也不是准确率/K1–K6 声明。

本次没有修改新识别的提示词、模型、阈值、检测器或真值，没有重做识别实验。新识别尚未接 S3/S4/S5 页证据、整谱装配；当前只用于 M1 的输出闭环。

## 3. 本轮验证

环境：JDK 21，`ANDROID_HOME=/Users/kevin/Library/Android/sdk`。

| 检查 | 结果 |
|---|---|
| `./gradlew :ios:app:jvmTest --tests 'com.guitarscore.app.omr.NewRecognitionAdapterTest' --tests 'com.guitarscore.app.omr.NewRecognitionRealInputTest' --rerun-tasks` | **BUILD SUCCESSFUL**，5/5 |
| `./gradlew :ios:app:jvmTest --rerun-tasks` | **111 套件 / 887 测试 / 0 失败 / 0 error / 0 skipped** |
| `./gradlew :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain :ios:app:compileKotlinJvm` | **BUILD SUCCESSFUL** |

新增测试：

- `NewRecognitionAdapterTest` 3 条：固定音高行得到非空、无阻断的结构化校对页；manifest 的系统坐标映射到归一化页坐标；空输入/零音符/页号不一致显式拒绝。
- `NewRecognitionRealInputTest` 2 条：真实 v2.1 四行输出（173 音）经适配层通过现有校对校验；`recognizePickedFile` 只调用安装的新识别引擎并产出新识别结果，不调用旧路径。

## 4. 未做与下一步（M2）

- 本轮默认新引擎经跨目标编译和入口注入测试，但**没有发真实模型请求，也没有在构建好的 app 里走单页**。真实端点、模型名、推理档和新 S2 提示词的可运行性必须在 M2 的真入口实跑中验证；不宣称已经可用。
- M2 下一轮目标：在软件真实入口用单页走通新识别 → 校对页 → 保存 → 重开看谱/指法；如果真实端点/协议/schema 挡路，只修挡住 M2 的接线问题并留证据。

## 5. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` M1。
- **完成项**：新识别 → 校对页适配层；真实入口切换到 `NewRecognitionRuntime` 并默认安装 `V21NewRecognitionEngine`；固定真实新识别行结果与入口调用测试；跨目标编译与 App JVM 全量测试通过。
- **新登记的问题**：本轮无新产品 D；M1 的未验证边界（没有真实模型请求/没有 app 实跑）记在本文件 §4，进入 M2 首项实跑验证；适配层音高子集占位口径已显式写入 warning，后续审计再统一登记/处理。
- **下一轮计划项**：M2 单页闭环真入口实跑。

## 6. 2026-12-22 M2 实跑后的更正（保留上文历史）

上文“接入的是已验证新识别”的判断有误：v14 的真实身份是本地检测器 `copisteria/copista-28m+v12-geometry`（`local-pitch-detector/1.0`），不是 S2 大模型。当前 `V21NewRecognitionEngine` 经 `S2HostPageExecutor` + `PitchLinePromptFactory` 调用 LLM，本轮尚未真实联网验证；M2 真入口实跑在首行 `TOOL_ROUND_LIMIT` 失败，无法进入校对页。适配层和入口注入测试仍有效，但产品识别运行时必须改接已验证的本地检测器后才能视作 M1 落实。诊断见 [M2 真入口诊断](evidence/replacement-m2-2026-12-22-real-entry-diagnostic/README.md)。

## 7. 2026-12-22 返工完成记录

- `V21NewRecognitionEngine` 现在只做 S1 → 逐系统调用 `LocalRecognitionHostClient` → 严格 `LineResult` → 已有 `NewRecognitionAdapter`；不再接收 `ModelConfig`，不调用 `currentV21ModelTransport`、`S2HostPageExecutor` 或 `PitchLinePromptFactory`，也不读取旧 `LlmRecognitionEngine` 结果。它所需的本地检测器由既有 `LocalDetectorSystemRecognizer` 经本机回环宿主承载，模型/权重/门控/参数没有改动。
- 真实 App 入口验证：构建后的模拟器 App 对本机宿主逐行识别真实排印页 `original.png`，界面显示“本地检测器读取第 2/6…6/6 行”；得到校对页并保存，终止 App 后从新保存的 `mx-9d759b…` 重开看谱与指法页。6 份真实 LineResult 合计 150 有音高音符，保存的 MusicXML 也是 150 个有音高音符、38 小节、2 个结构占位休止。
- 新增严格传输协议/宿主/客户端测试、锁身份一致性测试与真实入口接线测试；`core:recognition`、`tools:recognition-cli`、`ios:app` 的 JVM 测试和 iOS/Android main 编译均通过。完整实跑与截图见 [M1/M2 单页闭环证据](evidence/replacement-m1-m2-2026-12-22-local-detector-single-page/README.md)。
- M1 出口重新满足；M2 单页闭环同时完成。D-096（2 个音暂时排不出指法）仅登记候选，未修；下一步按计划进入 M3。
