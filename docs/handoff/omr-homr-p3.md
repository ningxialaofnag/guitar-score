# homr P3：吉他后处理与校对闭环（T-0008 / T-0507）

> 角色 A6 · 2026-12-15 · 接在 P2 核心链（`docs/handoff/omr-homr-p2.md`）之后。

## 1. 本轮已落地的 P3 部分

### 1.1 吉他 8vb 谱号规范化（回归）

- homr 1.0.0 的 MusicXML builder 会把 `clef-octave-change` 折进 `<pitch>`（8vb 下输出发声音高），
  同时保留 `<clef-octave-change>-1</clef-octave-change>`，标准读法会再降一次八度。
- `generateHomrMusicXml` / `HomrPartBuilder` 新增 `normalizeClefOctaves` 开关：
  - 默认 `false`，保持与 Python homr **逐字节一致**（现有 11 份 XML 对照测试不变）；
  - `true` 时 `clef-octave-change` 不再折进音高，输出标准 MusicXML（书写音高 + 八度谱号），
    由现有 `MusicXmlScoreParser` 按谱号八度换算发声音高。
- `HomrPipeline` 默认 `normalizeClefOctaves = true`，因此生产链路的 MusicXML 与内部 Score
  发声音高正确：`G2 8vb` 下书写 `C5/E5/G5` 解析为 MIDI `60/64/67`。
- 回归：`GuitarOctaveNormalizationTest`（`tools/omr-corpus`，2 个测试）。

### 1.2 原图区域定位（bbox）

- `HomrEncodedSymbol` 新增 `imageBox: HomrImageBox?`（输入图像像素坐标，left/top/right/bottom）。
- `HomrStaffParser.parseStaffImage` 在把符号中心映射回原图时，按谱表几何（`staff.getAt(x)` 的线距
  `averageUnitSize`）给每个符号算矩形半宽/半高（符头/休止/谱号/调号/拍号/小节线/八度线/力度），
  四个角经 `HomrStaffMapping.toPage` → `pageToInput` 变换后取外接框。
- 真实扫描页对照（`HomrFullPipelineParityTest`）：374 个 token 中 270 个带 bbox（另 104 个是
  `chord`/`newline` 结构 token）；**228 个音符/休止全部有 bbox**，全部落在原图内、中心点落在框内；
  217 个发声音符（Score 事件逐个）都能通过 `generatedNotes` 映射回带 bbox 的 token。
- `generateHomrMusicXmlDocument` 新增返回 `HomrGeneratedNote(noteId, partIndex, measureIndex, seq,
  symbol)`，其中 `note_id` 与 `MusicXmlScoreParser` 的 `n{part+1}-{measureIndex}-{seq}` 完全一致，
  用于把 bbox/置信度挂到内部 Score 事件。原有 `generateHomrMusicXml` 行为不变。

### 1.3 手写指法候选（不与自动结果混写）

- 现有 `OmrFingeringDetector` 接到 `HomrPipeline`（可选，默认开启）：在原图灰度上检测圈号，
  结果放在 `HomrRecognitionResult.fingerings`；按最近音符（输入图坐标、距离上限 `max(4*radius, 80)`）
  生成 `fingeringMatches(voiceIndex, tokenIndex, finger, confidence, centerX, centerY, radius)`。
- 明确约束：**不改写**任何 token 的 rhythm/pitch/lift/articulation/slur/position；不写入 Score 的
  `string_id/fret/left_finger/right_finger`。`HomrOmrAdapterTest` 断言自动结果的事件这四个字段仍为 null。
- 未匹配到音符的候选仍保留在 `fingerings`，由校对界面决定用途。

### 1.4 合约结果适配（`HomrOmrAdapter`，`ios/app`）

- `ios:app` 新增 `app/omr/HomrOmrAdapter.kt`（装配层，依赖 `:core:omr` + `:core:musicxml`）：
  - `toOmrPageResult(result, RasterPage, pageIndex, elapsedMs, ...)`：
    解析 homr MusicXML 为 `Score`，把 `source` 置为 `OMR/IMAGE` 并挂 `raw_assets(ORIGINAL)`；
    对每个发声音符生成 `RecognizedNote(note_id, normalized BoundingBox, provenance=PRINTED,
    is_handwritten_fingering=false)`；休止符进 `unparsed_symbols`（reason=recognized rest）；
    手写指法只产生 warning，不写进 Score；
  - `toProofreadingPage(...)` 额外带回 `fingeringMatches`，供后续校对界面使用。
  - `HomrOmrAdapterTest`（jvmTest）：8vb 发声音高、每个发声音符都有归一化 bbox、事件指法字段为 null、
    `ScoreSemantics.validate` 无 ERROR、手写候选产生 warning、Score→MusicXML（`MusicXmlWriter`）→Score
    往返后发声音高/时值一致（保存/导出数据层）。
- 限制：`raw_assets[0].sha256` 由调用方传入（`:core:musicxml` 的 SHA-256 是 internal），默认占位
  64 个 0；平台入口应在调用前用真实原图字节哈希填入。

### 1.5 TAB 系统跳过（保持原红线）

- `HomrPipeline` 新增 `skipTabSystems`（默认 false）：为 true 时在 CLAHE/segnet 之前用现有
  `detectPageLayout` 找到非五线谱系统并用 `notationOnlyPage` 整带涂白；坐标不变（涂白的是同一页面）。
  未加此步时与 homr 参考一致；加此步仍不识别 TAB、不产生 TAB 结果。
- **2026-12-16 第 46 批修正**：原实现把 `UNKNOWN` 也涂白，10 页真实老扫描里 4 页因此丢掉
  真五线谱（App 路径 F1 0.9978→0.751）。现在 `skipTabSystems` 默认只用 `tabOnlyPage`
  涂 TAB，`UNKNOWN` 保留给 homr；并用符干列判据防止密集符梁的 5 线谱被误判成 TAB
  （旧行为保留为 `skipUnknownSystems` 诊断开关）。详见 `docs/handoff/omr-tab-skip.md`、ADR-074。

### 1.6 乐理校验实跑（真实页 doc01 p0033）

- `ScoreSemantics.validate` 对真实页识别结果：**5 个 ERROR（全部 `SLUR_PITCH_SAME`）**、1 个 WARN
  （`ACCIDENTAL_REDUNDANT`，n1-22-1 的 flat 作用域冗余）、0 个 INFO。
- 这 5 条是 homr 对同音连线的读法问题（同音相连应是 tie 不是 slur）；按路线要求保留为校对界面
  的 ERROR 级问题提示，不在导出前静默改成延音线（改与不改都要让用户看到依据）。校对界面需支持
  这类问题的逐条确认/修正，这也是 P3 剩余 UI 工作的一部分。

### 1.7 吉他省写 8vb 规则（普通 G2 谱号）

- 真实老版吉他谱常把 8vb 省写成普通 G2：谱面音高是书写音高，实际发声低一个八度。
  real-sweep 的 1,544 个 `ok` 页里有 1,238 页是普通 G2、仅 244 页带 `G2(-1)`；此前链路只处理
  显式 8vb，真实页实音整体高一个八度（例如 p0033 首音书写 C5 被当成 MIDI 72）。
- `HomrPipeline` 新增 `assumeGuitarOctaveClef`（默认 `false`；本产品在 iOS/Android
  识别入口显式开启，CLI 用 `--guitar-8vb` 开启）：在 `normalizeClefOctaves` 生成标准
  MusicXML 时，把未带八度记号的 G2 写成语义等价的
  `<clef-octave-change>-1</clef-octave-change>`，`<pitch>` 保持书写音高；显式
  `clef_G2_8vb` / `clef_G2_8va` 原样保留，不重复位移。core 默认关闭是为了不改变
  homr 对照与 20 页自建语料：其中 p20 `transcribed-demo.musicxml` 本来就没有 8vb 谱号，
  全局开启会把这份非吉他写法样本整体误降八度。
- 回归：`GuitarOctaveNormalizationTest.plainGuitarTrebleClefGetsImplicit8vb` 断言普通 G2 下
  书写 C5 解析为发声中音 C4（MIDI 60），并保留关闭开关的对照用例；真实扫描页 doc01 p0033
  用 `omr-corpus homr-kotlin --guitar-8vb` 重新跑通（2,173×3,071、8 系统、217 音符），
  首音书写 C5 现在输出 `soundingMidi=60`。与 homr 1.0.0 的 token LCS 与 bbox 对照测试
  继续通过。

## 2. 尚未完成（P3 剩余，不粉饰）

- **校对界面**：`ios:app` 目前只有曲库/看谱/编辑/演奏/批注/听音页，没有「识别导入 → 校对」页面；
  bbox 与指法候选已在数据层可用，但 UI 点击跳转、逐音修正、保存/导出尚未接上。
- **App 内识别入口**：需要平台侧 `HomrOnnxSession` 实现（iOS ONNX Runtime Objective-C/C API，Android
  ORT Java）+ 后台任务/进度/取消；当前只有 JVM 适配器（`tools/omr-corpus`），Android 外壳尚未开工。
- **模型随包与许可页**：6 个 ONNX（约 170 MB）未进仓库，About/许可页声明 `Uses homr ... AGPL-3.0`
  与权重 CC BY-SA 署名未落地；M3 许可文件已就绪。
- **小节级 bbox**：当前按符号给框；小节/系统级区域可由音符 bbox 聚合，未单独实现。
- **准确率验收（P4）**：清晰现代印刷谱/真实老教材的分项指标与单页修正计时尚未跑。
- **KMP 编译**：本轮已修掉 commonMain 中的 JVM-only API（`Math.*` → `kotlin.math.*`、`Map.putIfAbsent`、
  `toSortedSet()`、iOS 下 `String.toByteArray()` → `encodeToByteArray()`），
  `:core:omr:compileKotlinIosSimulatorArm64` 与 `:ios:app:compileKotlinIosSimulatorArm64` 均通过。

## 3. 已知数值差异（沿用 P2）

真实扫描页 doc01 p0033 上，P2 端到端 token LCS 98.66%；差异来自
`minAreaRect` float32 vs double 的 1 ulp 边界、OpenCV 本机 HAL 与原规范 resize 的 ≤1 灰度舍入、
Bowyer-Watson vs Subdiv2D 的共圆对角线。同一 staff 图像下，Kotlin 与 Python `parse_staffs`
的 374 个 token 完全一致，说明后续识别/清理/装配无行为偏差。

## 4. P3 闭环落地（2026-12-15 晚，iOS 端）

### 4.1 平台 ONNX Runtime（P2 M6 的 iOS 部分）

- `ios/fetch_onnxruntime.sh`：从官方 NuGet 包 `Microsoft.ML.OnnxRuntime 1.20.0`（MIT）解出
  `onnxruntime.xcframework`（真机 arm64 + 模拟器 arm64/x86_64 的静态 framework），并校验 nupkg
  SHA-256；二进制放 `ios/third_party/`，不进 git。
- `ios/app/src/nativeInterop/cinterop/onnxruntime.def` + `ios/app/build.gradle.kts`：Kotlin/Native
  cinterop 绑定 ONNX Runtime C API；`ios:app` 的 `iosMain` 实现 `IosHomrOnnxSession : HomrOnnxSession`
  （f32/f16/i64、多输入多输出、KV cache 全部走 `OrtValue` 拷贝；`core/omr` 仍零平台依赖）。
- `ios/build_app.sh`：自动调用 fetch 脚本、最终链接 `-framework onnxruntime`；把本地 homr 的
  6 个官方未修改 ONNX 以规范名拷进应用包 `Models/`（`HOMR_MODELS_DIR` 可覆盖来源）；同时拷
  `Licenses/`（ONNX Runtime LICENSE/ThirdPartyNotices、homr 许可）。模型与二进制不进库。
- 性能修正：初版在 `IosHomrOnnxSession.run` 用 Kotlin 逐元素循环拷贝 32 个 KV cache 输入，
  模拟器 Debug 构建下每步 decoder 约 1 s（整页超 60 s 超时）。改为 `usePinned` + `memcpy`
  后 decoder 约 10–15 ms/步、encoder 约 0.24 s、segnet 约 0.4 s/瓦片。
- 模拟器实测（iPad Pro 13" M5，Debug 构建，4 线程）：
  - 清晰现代排版 p01（2203×949，3 个谱表、64 音符）：**约 6.6 s/页**，0 错 0 警；
  - 真实扫描页 `real-lagrima-p1`（2480×3509）：**约 15.6 s/页**，16 个
    `MEASURE_DURATION_MISMATCH`（页面为 9/8，小节读出 2400 tick；属于识别质量问题，不是入口失败）；
  - 用户 PDF《吉他练习曲全集 塔雷加》第 9 页（84 页，PDFKit 栅格 2400 宽）：约 19.7 s，71 音符、
    5 个 `MEASURE_DURATION_MISMATCH`（该页是目录页，说明栏有迷你五线谱）。
- 取消/超时/降级：`HomrPipeline.recognizePage` 新增 `onProgress` 与 `isCancelled`；transformer
  decoder 每步、谱表之间、各阶段之间都会检查取消；应用层 60 s 超时抛出 `OmrTimeoutException`，
  取消与失败不会写入曲库；模型缺失/非乐谱页/`No staffs` 都有中文原因并停在失败页，不崩溃。

### 4.2 图片/PDF 识别导入

- 曲库顶部新增「识别导入」，系统文档选择器接受图片与 PDF；PDF 用 PDFKit 在设备上栅格到
  2400 宽，页码从 1 开始显示；失败页/校对页可翻上一页、下一页重新识别（PDF 的页码总数来自
  PDFKit）。
- 识别在 `Dispatchers.Default` 后台运行，进度按「解码页面 → 加载模型 → 分割谱表 → 识别音符
  i/n → 生成 MusicXML → 乐理校验」显示；任何时刻可取消，回到曲库。
- 识别完成后走 `HomrOmrAdapter`：原图 bbox、8vb 发声音高、手写指法候选（只展示不写入）、
  乐理校验（`ScoreSemantics.validate`）统一进入 `ProofreadingModel`。

### 4.3 校对界面（`ProofreadingScreen`）

- 左侧原图 + 每个音符/休止的 bbox 叠加；点图上的框或右侧音符列表双向选中并高亮；bbox 来自
  原图坐标归一化，选中的音符显示音名与原图百分比位置。
- 右侧显示「校验 N 错 · N 警 · N 提」、识别耗时、手写指法候选数量、未映射符号数量，以及逐条
  `Issue`（严重级别、稳定错误码、消息、小节、音符 id）。点问题可定位到对应音符框。
- `SLUR_PITCH_SAME` 提供「转为延音线」：`ProofreadingEdits.applySlurAsTie` 移除该 slur、清掉
  两端 `slur_ids`、写入起止 tie 与共享 `tie_group_id`，重新校验后错误消失（F-03）；其余问题
  必须逐条「确认保留」，未处理的 ERROR 会阻止保存（按钮显示待处理数量）。
- 保存：`MusicXmlWriter.write(score)` → `UserLibrary.importScore`，入 `Documents/Library` 并
  在曲库出现；保存后可直接「打开曲谱」进看谱页。保存失败显示原因，不清空当前校对页。
- 测试：`ProofreadingFlowTest` 覆盖 SLUR_PITCH_SAME 检出 → 转延音线 → 校验通过 → 写 MusicXML →
  重新解析 tie 保留 → 入内存曲库；非同音 slur 拒绝转换；issueKey 稳定唯一。
  `:core:omr:jvmTest`、`:ios:app:jvmTest`、`:tools:omr-corpus:test` 全绿；
  `:ios:app:linkDebugFrameworkIosSimulatorArm64` 与 `:ios:app:linkDebugFrameworkIosArm64` 均通过。

### 4.4 许可页与模型状态

- 2026-12-15 起曲库页底部不再显示模型状态/许可链接/统计开关：改为曲库顶部「设置」→「关于与许可」页，
  写明 Uses homr ... licensed under AGPL-3.0、homr app permission、派生代码 AGPL-3.0-or-later、
  模型 CC BY-SA 4.0 署名、ONNX Runtime MIT，以及本机模型状态（ONNX Runtime x.y · 6 个模型齐备 / 缺少模型清单）。

### 4.5 仍缺（外部/后续）

- **Android / 鸿蒙平台**：Android 的 ORT 绑定、外壳与校对页已接入（见 `android-shell.md`）；
  鸿蒙 `ohos/` 仍未开始（T-0601 外部工具链）。
- **逐音修正范围**：`SLUR_PITCH_SAME`（转延音线）之外，2026-12-15 已补音高 ±半音/±八度与
  时值逐级编辑、小节内临时记号归一化、小节长度与后续起始 tick 重算
  （见 `omr-proofreading-edits.md`）；拍号与调号已分别由 `omr-time-signature.md`、
  `omr-key-signature.md` 补上；连线、小节级增删/拆分仍然没有界面。
  `MEASURE_DURATION_MISMATCH` 可通过改时值修复，但改音高/时值不自动改拍号或拆小节；
  改调号会按新调号重读未被临时记号/延音线固定的音。
- **模型随包/发布**：模型与 ORT 二进制仍靠构建脚本从本机获取；正式包需要在打包流水线带上
  `HOMR_MODELS_DIR` 与模型许可说明（许可页已就绪）。
- **真实老曲谱验收**：真实 PDF 页（如塔雷加练习曲）已能导入和校对，但深度误差（9/8 小节被读成
  2400 tick 等）说明「辅助录入」定位不变；P4 的真值与人工修正计时仍未做。
