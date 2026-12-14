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

### 1.6 乐理校验实跑（真实页 doc01 p0033）

- `ScoreSemantics.validate` 对真实页识别结果：**5 个 ERROR（全部 `SLUR_PITCH_SAME`）**、1 个 WARN
  （`ACCIDENTAL_REDUNDANT`，n1-22-1 的 flat 作用域冗余）、0 个 INFO。
- 这 5 条是 homr 对同音连线的读法问题（同音相连应是 tie 不是 slur）；按路线要求保留为校对界面
  的 ERROR 级问题提示，不在导出前静默改成延音线（改与不改都要让用户看到依据）。校对界面需支持
  这类问题的逐条确认/修正，这也是 P3 剩余 UI 工作的一部分。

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
