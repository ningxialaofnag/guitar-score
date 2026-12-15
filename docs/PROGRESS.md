# 开发进度

> 本页由 `bin/progress.py` 从 [`agents/status.yaml`](../agents/status.yaml) 生成，**不要手改**——改了下次生成就没了。
> 最后更新：**2026-12-15**

**当前状态**：平台矩阵 iPad 首发 + 安卓 + 鸿蒙 NEXT，技术栈 KMP+CMP，许可证 Apache-2.0；按作者 2026-12-14 新版《详细方案 v1.3》《开发手册 v1.2》对齐后共 41 张卡（删除 T-0507B，Tab 不识别不采用，六线谱只由算法生成）：完成 37 张、进行中 2 张（T-0303 客户端外壳、T-0507 识别通道）、待开工 2 张（T-0007 真机音频延迟、T-0601 鸿蒙兼容层测试）。W0 收口 7/8：黄金集五首通过 A0 验收（专家复核为外部依赖），ADR-011 裁决 OMR 路线，唯一待真机的是 T-0007；T-0008 的 20 页准确率初值已交付（10 页清晰 + 10 页真实老扫描）。T-0507 已落 13 批：版面切分、视图合成、oemer 输入预处理；会话注入与重叠窗口合并；连通域与符头归属；小节划分与音高换算；去倾斜与取消/超时；符头空心/实心、符干配对与时值；GSVM RBF-SVC 符号分类（4 个真实模型 256 例与 sklearn 一致）；休止符两阶段分类；附点与全/二分休止符；调号与临时记号落位；临时记号作用域；整页管线 OmrPageRecognizer；真实 ONNX 端到端（JVM 适配器 OnnxRuntimeOmrSession，与 Python onnxruntime 参考逐值一致；lagrima-p1 1240x1754 用时 114156 ms、4 个五线谱系统、75 个音符候选（74 个定位）、20 小节；sor-op60-real 用时 107587 ms、3 个五线谱系统、147 个音符候选（141 个定位）、21 小节、休止符 3 个）。真实页质量缺口已记录：sor 谱号被判成 F_CLEF（应为 G 谱号低八度）、微小连通域被当成符头（147 个候选里含大量 1-3 像素碎片）、时值大量 UNKNOWN、lagrima 未识别出谱号；尚未建 20 页准确率集。按新路线：TAB 识别已从任务卡删除，core/omr 的 TAB 识别与交叉校验代码已移除；T-0507 第 14 批已落圈号指法识别第一版（OmrFingeringDetector：环状连通域 + 空洞内数字模板，接入 OmrPageRecognizer 可选指纹，合成 4 测试通过；真实 4 页 0 候选仅证明不误报）；剩余范围含平台适配器仅 JVM（iOS/Android 未接）、三关未满足。其余：W5 听音链路收官；导入→指法→排版→播放/光标、演奏模式、手写批注与指法编辑已端到端跑通；T-0508 校准集成已落地（PracticeSession + 校准模式侧栏 + 合成测试集端到端：检出 10/10、正确音误报 0/12、起音→判定最大 0.1124 s、均值 0.1064 s；缺口：真机录音与 T-0007 声学延迟未测、10 分钟真实音频未跑、安卓/鸿蒙无校准模式）；CI 骨架收口（ADR-010）。见 docs/handoff/omr-onnx.md、docs/handoff/route-alignment.md、docs/handoff/calibration-integration.md。T-0602 最小可用崩溃与关键埋点已落地（六事件埋点表、500 条本地队列、可关开关、崩溃符号 exception/unclean_exit、指标聚合），模拟器实测落盘；剩余网络传输未接与安卓/鸿蒙外壳复用。T-0603 试用包与回滚演练已落地（模拟器 release zip + 真机 arm64 未签名 IPA；manifest 记录提交/双包 sha256/架构/平台/无非系统动态库/未签名；clean 树 6a70277 打包，模拟器实际演练 基线179bd5a→候选6a70277→回滚基线 三步二进制哈希一致且进程存活；试用组织与签名路径见 docs/handoff/trial.md）。未完成的外部依赖：本机无 Apple 开发者证书，真机 IPA 未签名、未做 Xcode 工程/TestFlight 归档，免费证书路径需 Sideloadly/AltStore 重签；真实试用者招募未开始。 2026-12-15 晚 iOS P3 闭环：iOS ONNX Runtime 1.20.0 cinterop 适配器与 homr 模型随包构建；App 内新增「识别导入」（图片/PDF、PDF 页翻页、后台进度/60 秒超时/取消）、校对页（原图 bbox 双向定位、乐理问题列表、SLUR_PITCH_SAME 转延音线、确认保留、未处理 ERROR 阻止保存）、保存到曲库并打开、关于与许可页。模拟器实测清晰 2203x949 页 6.6 s、真实扫描页 15.6 s；:core:omr:jvmTest、:ios:app:jvmTest、:tools:omr-corpus:test 全绿，iosArm64 框架链接通过。2026-12-15 安卓 P3 闭环：ONNX Runtime Android 1.20.0（Java 绑定）+ AndroidHomrOnnxSession + 6 个 homr 模型随包；Pixel Tablet（Android 16/API 36）实测清晰 PNG 9.256 s、64 音、0 个乐理问题并成功保存曲库（mx-ad9c3d692f6e345a58f284a5a79c824f.musicxml）；84 页 PDF 第 1/84 页判封面无谱，第 9 页 19.498 s、5 个 MEASURE_DURATION_MISMATCH（与 iOS 一致）。首次失败两点已修：6 模型一次读入堆导致 decoder 处 OOM → 逐个读资产建会话；默认 Java 堆 192 MB 在 transformer 解码 OOM → Manifest largeHeap。Android 平台适配已接。剩余：真机、鸿蒙、识别准确率/三关、逐音音高/时值编辑、iOS 真机签名。详见 docs/handoff/android-shell.md、omr-homr-p3.md §4。 2026-12-15 安卓首版（T-0303/T-0507）：AGP 9.1.1 + Android-KMP 目标，共享 :ui 渲染层与 :ios:app 外壳出 Android 产物，:android:androidApp 打包 debug APK；Pixel Tablet 模拟器验证曲库、整页看谱、MusicXML 导入、听音自检 Android AudioRecord、系统返回键回曲库；ONNX Runtime Android 1.20.0 + 6 个 homr 模型随包，图像 9.256 s/64 音/0 问题、84 页 PDF 第 9 页 19.498 s/5 错误，保存曲库成功（详见 docs/handoff/android-shell.md）。

## 一眼看全

| 波次 | 周次 | 对应阶段 | 卡数 | 完成 | 进行中 | 进度 |
|---|---|---|---|---|---|---|
| W0 | 0–4 | 阶段 0a 规范冻结 + 0b 技术验证 | 8 | 7 | 0 | `█████████░` 88% |
| W1 | 4–9 | 阶段 1 前半 | 5 | 5 | 0 | `██████████` 100% |
| W2 | 9–14 | 阶段 1 后半 + 阶段 2 前半 | 7 | 7 | 0 | `██████████` 100% |
| W3 | 14–18 | 阶段 2 后半 + 阶段 3 前半 | 6 | 5 | 1 | `████████░░` 83% |
| W4 | 18–22 | 阶段 3 完成 | 4 | 4 | 0 | `██████████` 100% |
| W5 | 22–28 | 阶段 4 实时校准 | 6 | 6 | 0 | `██████████` 100% |
| W6 | 28–32 | 阶段 6 打磨与试用 | 4 | 3 | 0 | `████████░░` 75% |
| W4–W6 | 18–32 | 跨波次并行：识谱线（阶段 5） | 1 | 0 | 1 | `░░░░░░░░░░` 0% |
| **合计** | 0–32 | 七个阶段 | **41** | **37** | **2** | `█████████░` 90% |

## 里程碑

| | 里程碑 | 计划 | 状态 |
|---|---|---|---|
| M0 | W0 出口 —— 契约、模型、指板表、黄金集五首、四份验证结论齐备，无「待定」项 | 第 4 周（不变） | ⬜ |
| M1 | 能导入一首真谱并解出合法指法（硬约束零违反） | 第 14 周 | ⬜ |
| M2 | MVD 最小可交付 —— 三大功能都能真实练琴 | 第 30 周 | ⬜ |
| M3 | 功能齐备 —— 实时校准上线，转谱出口可用 | 第 38 周 | ⬜ |
| M4 | 正式版 —— 性能全部达标，首批 10–20 位用户试用 | 第 44 周 | ⬜ |

## 正在做的

| 状态 | 卡号 | 角色 | 内容 | 开工 | 说明 |
|---|---|---|---|---|---|
| 🟡 进行中 | T-0303 | A4 | 客户端外壳、曲库、整页看谱 | 2026-12-14 | 渲染层与 :ui 已落地（0.55–0.96 ms 整页，三张渲染图）；iPad 外壳 :ios:app 已在 iPad Pro 13" 模拟器跑通「曲库 → 整页看谱」并出 GuitarScore-debug.app 与真实截屏；**用户曲库按 ADR-006 落地**：Documents/Library/<score_id>.musicxml + Documents/Inbox 转正 + 文档选择器按钮，:ios:app 14 个测试通过，模拟器实测放入一份带独立元数据的 MusicXML 后自动入库、列出并能打开排出整页谱面（docs/handoff/assets/ios-library-user-import.png、ios-reader-user-import.png）。2026-12-15 安卓外壳第一版：AGP 9.1.1 + Android-KMP 目标给 core/contracts/ui/:ios:app 加 Android 产物；桌面/iOS/Android 共用 ScorePageView/PerformanceScoreView 与 Bravura；新增 AndroidMusicFont + ComposeRenderTarget；:android:androidApp 打包 11 MB debug APK。Pixel Tablet（Android 16/API 36）模拟器实测：冷启动曲库五首、打开 Sor/Adelita 整页谱面（谱号/指法圈/六线谱均正确）、系统文档选择器导入 .musicxml 入库（files/Library/<score_id>.musicxml）并再次打开、听音自检显示 Android AudioRecord；:android:androidApp:assembleDebug、全部 Android core/ui 编译、:ui/:ios:app jvmTest、iOS 编译通过。后续 2026-12-15 安卓 OMR 已接：APK 228 MB（6 模型+ORT 四 ABI）、ONNX Runtime Android 1.20.0、largeHeap、图像/PDF 识别与保存曲库均通（见 T-0507）。缺口：真实安卓平板未验、求解 400 ms 硬预算在模拟器上偶发 401 ms 超时后重试成功、鸿蒙外壳未出、iOS 真机签名包未出。2026-12-15 补：安卓系统返回键已接（PlatformBackHandler：听音自检/关于/识别校对/看谱 → 曲库，模拟器实测读谱页返回曲库）。详见 docs/handoff/android-shell.md。 |
| 🟡 进行中 | T-0507 | A6 | 识别通道：预处理、引擎接入、五线谱识别、指法标记识别 | 2026-12-15 | 识别通道实现（A6 core/omr）。已落 13 批：①版面切分 + 视图合成 + oemer 输入预处理（五线谱/TAB/UNKNOWN 系统切分，边界语料 18 例）；②会话注入边界 OmrInferenceSession + 重叠窗口平均合并 OmrOutputMerger/OmrClassMap；③连通域与符头归属；④小节划分与音高换算；⑤去倾斜与取消/超时；⑥符头空心/实心、符干配对与基础时值；⑦符号分类（Kotlin RBF-SVC 与 4 个真实 GSVM 权重，256 例与 sklearn 一致）；⑧休止符候选与 rests/rests_above8 两阶段；⑨附点与全/二分休止符；⑩调号与临时记号落位；⑪临时记号作用域；⑫整页管线 OmrPageRecognizer；⑬真实 ONNX 端到端（新增独立纯 JVM 验证模块 tools/omr-onnx 与 OnnxRuntimeOmrSession，uint8 NHWC 张量搬运；core 仍零平台依赖；与 Python onnxruntime 1.32.0 参考的 argmax 计数和抽样概率逐值一致；真实页 lagrima-p1 用时 123181 ms、4 个五线谱系统、75 个音符候选（74 定位）、20 小节；sor-op60-real 用时 107587 ms、3 个五线谱系统、147 个音符候选（141 定位）、21 小节）。已知质量不足：真实页符号分类仍差（lagrima 未识别出谱号、sor 三个谱号被判 F_CLEF）、微小连通域误作符头、时值大量 UNKNOWN；尚未做 20 页准确率。按作者新版 v1.3/手册 v1.2：T-0507B 已删除、TAB 不识别不采用，已移除 core/omr 的 TAB 识别与交叉校验代码；本卡范围改为「预处理、引擎接入、五线谱识别、指法标记识别」，尚未完成指法圈号识别、iOS/Android onnxruntime 适配器、去倾斜接入默认链、三关。第 14 批：圈号指法识别 OmrFingeringDetector（commonMain，Otsu 二值化 + 8 邻接连通域 + 近方形空心环筛选 + 空洞内数字等比缩放到 5×7 网格与 1–4 点阵模板软 IoU；结果含 finger/center/radius/confidence/bbox/systemIndex/noteIndex；OmrPageRecognizer 可选注入并在 recognize() 对 modelPage 检测、同系统水平最近挂到 notes 下标；合成 4 测试通过，jvmTest 全仓全绿，compileKotlinIosArm64 通过；真实 4 页均 0 候选只证明不误报，召回率缺真值样本）。第 15 批：去倾斜接入默认识别链（OmrPageRecognizer 默认 deskewer=OmrDeskewer()，先校正再切版；平直页不重采样；OmrPageReading 新增 skewAngleDegrees/deskewApplied，校正时 warnings 说明；deskewer=null 可关闭；新增 3 个管线测试，:core:omr:jvmTest 141 全过、全仓 jvmTest 909 全过、iOS 编译通过）。见 docs/handoff/omr-onnx.md、docs/handoff/route-alignment.md、docs/handoff/omr-fingering.md、docs/handoff/omr-deskew.md。第 16 批：T-0008 语料暴露的版面/小节修复——LayoutConfig 默认 minLineSpanFraction 0.30→0.15、gapToleranceFraction 1/60→1/40、新增 maxLineThicknessHeightFraction=0.02 与 extentTolerancePitches=4（行尾短系统、放大后厚谱线、断口桥接、短横线不并入谱线组）；OmrNotatedNote.measureIndex 改为页内连续小节号（跨五线谱系统累加）；新增 3 个版面测试、更新 1 个小节号测试，:core:omr:jvmTest 144 全过，真实页 fixtures 期望不变。T-0008 工具侧显式加 OmrShapeExtractor(minArea=4,minMeanProbability=0.5)（仅 p08 单点验证）。仍缺调号识别、符头去噪全量验证、时值标定、老教材 5/6 线误判、小节线检出、平台适配器与三关。；第 17 批：LayoutDetector 修复退化页页边线并入五线谱（groupLines 对前两条线间距估算失真导致 5 线+页边线=6 线→误判 TAB→整页涂白，oldbook 8 页曾全空）；分组后按组内中位线距拆分异常大间隔（splitOutlierGaps），新增测试 farFullWidthBorderLineDoesNotTurnNotationIntoTab；并给 tools/omr-corpus 增加 mask 子命令（去倾斜+切版+TAB 涂白）与 homr 子命令（P1 接入验证）。重跑 20 页 Kotlin 链 F1=0.360（旧 0.340），oldbook 不再输出空。 2026-12-15：同图 OSMD 语料（修正 OSMD 8vb 排版后）Kotlin 基线 clear 10 页 F1=0.003、退化 10 页 0.037、合计 0.018、小节级 0/139；homr 同图 F1=0.998、小节级 0.993；差距结构性。P2 已移植 homr 词表、EncodedSymbol/SymbolDuration 与通用 ONNX 会话接口/JVM 适配器（对照测试与真实 segnet 前向通过），许可文件落 core/omr/LICENSE-HOMR.md；M2 全部完成：autocrop（3 组合成页字节一致）/resize（灰度+RGB 逐字节一致）/CLAHE（196x137 差 19/26852、真实页差 3/5,208,960，最大差 1）/segnet（480x360 及真实页掩码逐位一致），真实页整链对照脚本 HomrPipelineParityTest；下一步 M3，平台 ONNX 绑定未接。 2026-12-15：homr P2 移植 M3–M5 完成：几何/轮廓/谱表、符头/bar line、staff relations、staff 准备/去透视、transformer encoder/decoder、数字识别、cleanup、system repair、MusicXML 全量；测试 HomrGeometryParityTest/HomrTransformerParityTest/HomrMusicXmlParityTest/HomrFullPipelineParityTest 通过；许可文件与 About 声明待 UI。 2026-12-15 P3 已落数据层：8vb clef 规范化（generateHomrMusicXml normalizeClefOctaves，默认兼容 homr，pipeline 启用标准写法）、每符号/每音符原图 bbox（HomrImageBox，真实页 228/228 音符有框、217/217 发声音符映射回 token）、手写指法候选（OmrFingeringDetector，仅候选不改写自动结果）、OmrPageResult 适配器（ios/app HomrOmrAdapter）、TAB 跳过开关（skipTabSystems）；测试 GuitarOctaveNormalizationTest/HomrOmrAdapterTest/HomrFullPipelineParityTest bbox 断言通过。P3 剩余：校对界面、App 内识别入口、平台 ONNX 绑定/模型随包/许可页、P4 准确率。详见 docs/handoff/omr-homr-p3.md。 P3 真实页乐理校验：5 ERROR(SLUR_PITCH_SAME)、1 WARN(ACCIDENTAL_REDUNDANT)、0 INFO，保留为校对界面问题提示；适配器完成 Score→MusicXML→Score 导出往返测试。 2026-12-15 晚 iOS P3 闭环：iOS ONNX Runtime 1.20.0 cinterop 适配器与 homr 模型随包构建；App 内新增「识别导入」（图片/PDF、PDF 页翻页、后台进度/60 秒超时/取消）、校对页（原图 bbox 双向定位、乐理问题列表、SLUR_PITCH_SAME 转延音线、确认保留、未处理 ERROR 阻止保存）、保存到曲库并打开、关于与许可页。模拟器实测清晰 2203x949 页 6.6 s、真实扫描页 15.6 s；:core:omr:jvmTest、:ios:app:jvmTest、:tools:omr-corpus:test 全绿，iosArm64 框架链接通过。剩余：Android 外壳与 ORT 绑定、逐音音高/时值编辑、真机签名。详见 docs/handoff/omr-homr-p3.md §4。 2026-12-15 第 18 批：校对页补逐音音高/时值编辑（ProofreadingEdits.transposeNote / setNoteDuration / durationChoices + NoteEditControls）。音高同时改实音与记谱拼写、保留谱号八度位移，按当前调号选升降号，并用 ScoreSemantics.resolveAccidentals 反复归一化本小节临时记号（补必要记号、去多余记号）；时值支持 1/32–全音符与附点，同和弦成员同改、同声部后续事件平移，重算小节长度与后续 start_tick（改回拍号长度可消除 MEASURE_DURATION_MISMATCH）；选中项不随 model 替换丢失，编辑后清 savedScoreId。ProofreadingFlowTest 新增 5（共 8）通过；:ios:app:compileKotlinIosArm64、:android:androidApp:assembleDebug 通过。Pixel Tablet 模拟器实测 render-page-1 64 音/0 错/14437 ms：C4→C#4 后保存的 MusicXML 首音 alter=1 + sharp；1/4→附点1/4 触发 2160 vs 1920 的 MEASURE_DURATION_MISMATCH 并禁用保存，退回后清零可保存并打开曲谱。见 docs/handoff/omr-proofreading-edits.md。 2026-12-15 第 19 批：吉他省写 8vb 规则落进 HomrPipeline（assumeGuitarOctaveClef 默认 false，iOS/Android 识别入口显式开启、CLI 用 --guitar-8vb；仅在 normalizeClefOctaves 生成标准 MusicXML 时生效）：未带八度记号的普通 G2 生成为显式 8vb 并保持书写音高，显式 8vb/8va 不重复位移；core 默认关闭以避免误伤 20 页语料中本就没有 8vb 的 p20。GuitarOctaveNormalizationTest 新增普通 G2 与关闭开关对照 2 用例通过；真实扫描页 doc01 p0033（2173×3071、8 系统、217 音符）用 --guitar-8vb 重跑首音书写 C5 输出 soundingMidi=60（修复前相当于 72），与 homr token LCS/bbox 对照继续通过。见 docs/handoff/omr-homr-p3.md §1.7。 2026-12-15 第 20 批：真实出版谱圈号检测重写。新增 tools/omr-corpus fingering/layout 子命令；检测由「连通块是方环」改为「页面封闭空洞 + 环内数字」，圈与谱线/延长线粘连仍可检出；数字分类换 5×7 多字体软模板（0–9 各 3 套，源自 Times New Roman/Georgia/Arial），只产出 1–4，5–9/0 分类后丢弃，阈值 0.45；填充率上限 0.80 排除符干/符梁围出的矩形空白里未圈数字；系统归属允许内容带上下 2×线距。138 页真实出版谱抽样 268 候选/67 页、均值 97 ms/页；doc12 p0030 14/14 正确且 5/6 排除，doc21 p0021 15 个 ④ 全对，doc01 p0055 抽查一致。重要发现：出版谱圈号多为弦号 1–6、未圈 0–4 才是指法，项目 F-07 相反；落 ADR-013，仍按规格产出候选不自动写入，UI/warnings 改「圈号候选（可能是弦号或指法）」；未圈指法、圈 5–6、p/i/m/a 仍缺（p/i/m/a 是真实缺口）。灰度 PNG 加载绕过 getRGB 色彩空间转换。T-0507 仍 doing。 2026-12-15 第 21 批（右手 p/i/m/a 候选）：新增 OmrRightHandFingeringDetector（commonMain，纯图像：Otsu + 8 邻接连通域，取五线谱外字形，点并入成带点 i，20×12 网格 168 个多字体模板软 IoU ≥0.54，尺寸/宽高比 + 平均笔触深度 ≤0.0875×线距门限；只认未圈小写字母）。OmrPageReading.rightHandFingerings 与 OmrPageRecognizer 可选注入；HomrRecognitionResult.rightHandFingerings/rightHandFingeringMatches（HomrPipeline 默认启用，按 note token 横向最近挂接）；App 校对页 HomrProofreadingPage.rightHandMatches 与 warnings；omr-corpus pima 子命令与 crop 输出；均只作候选，不写入音符/MusicXML。单测 4 个；138 页抽样 1184 候选/85 页（i392/a363/m266/p163），检测 69–118 ms/页；doc12 p0030 15/19 命中且 15 个全对、doc01 p0084 30 个全对、doc16 p0001 0 候选，doc07 p0080 有「Harm.」文字 m 误报且 p 指法/力度不可分；仍缺圈内 pima、贴符梁字母（doc12 p0030 漏 4 个）、手写体/力度消歧、真机耗时。落 ADR-014，T-0507 仍 doing。 2026-12-15 第 22 批（homr 管线手指法端到端接线修复）：发现 HomrPipeline 对未去倾斜原图 detectPageLayout，斜页得 0 个系统导致 rightHandFingerings 恒空（doc12 p0030 原图 systems=0、去倾斜 7 个）。抽出 detectFingeringCandidates：OmrDeskewer 整页去倾斜→版面→左右手检测→DeskewMapping 将中心与 bbox 转回原图坐标；新增 HomrFingeringCandidatesTest（1.5° 合成斜页与平直页）；omr-corpus homr-kotlin 新增 --dump-fingerings，灰度 PNG 直接取栅格复制 RGB（避免 getRGB 色彩空间转换导致同一页 pima 15→10）。真实 6 模型端到端：doc12 p0030 8.5 s 右手 15 候选 15 挂接（与独立 pima 一致，映射后落点目视正确）、doc01 p0084 8.9 s 30 候选 29 挂接、doc16 p0001 10.6 s 0 候选；仍只作候选。G0 A6 通过（306 行）。 第 23 批（2026-12-15 贴符梁字母召回）：OmrRightHandFingeringDetector 新增谱表外符梁擦除（水平行程≥2.0×线距且竖向连成≥3行才擦，上下各扩1行；谱线按厚度算谱表内、单行文字连笔不擦），贴梁被削字形改用顶部行模板比对+放宽尺寸门限+独立 minDetachedLetterConfidence（默认0.54），符梁残角不参与 i 的点合并、窄高带点符干拒绝。单测 11 个全绿；138 页抽样 1184→1204 候选（+20；逐张核对 18 个贴梁真字母、2 个页脚 guitar 文字误报）、旧候选未丢；doc12 p0030 15/19→17/19；真实 6 模型端到端 doc12 17 候选/17 挂接、doc01 31/30、doc16 0 候选；见 docs/handoff/omr-fingering.md §6.7。 第 24 批（2026-12-15 圈内右手字母）：规格 §6.3.2 的圈内 pima——抽出共用封闭空洞扫描 OmrClosedHoleScanner（圈号检测改用，138 页 268 行结果不变）；OmrRightHandFingeringDetector 新增 detectCircledLetters（圈直径 0.65–2.8×线距、环内字形走同一套 20×12 模板、阈值 0.55、i 必须有点、circled=true、不重复出未圈副本），并用 5×7 数字模板（OmrCircleDigits）复核挡住真实粗体圈号 6/2 被认成 a（0.54/0.51）。单测 15 个全绿；138 页抽样右手 1204→1204（新增/丢失各 0）、圈号 268 不变、真实页圈内候选 0；检测 169–193 ms/页（多一次整页空洞扫描 +0.08 s）。见 docs/handoff/omr-fingering.md §6.8。 第 25 批（2026-12-15 贴符干字母）：右手字母压在音符符干上会与谱表外符干合成高连通域被字高门限丢弃；把符梁擦除的行线距计算抽成 exteriorRowPitch 供两处共用，新增 eraseStemRuns（detachStemRuns 默认开；谱表外逐列连续墨迹 ≥2.2×线距、相邻列合并组宽 ≤0.35×线距的竖直行程连同左右/上下各 1 px 擦除，粗括号/边框/大号标题竖笔整组不擦）；字母被削掉的是一侧窄条，仍按完整字形门限分类、不套贴梁放宽门限；贴着符干的小点不参与 i 的点合并。单测 15→19（贴符干 a 检出/关闭开关漏检/i 自身竖笔与点不被擦/符干+断奏点 0 候选/门限校验）；core:omr:jvmTest 199 个全绿、tools:omr-corpus:test、ios:app:jvmTest 全绿；138 页抽样右手 1204→1205（+1、丢失 0；新增为 doc07 p0063 压在符干顶端的斜体 a，放大目视确认）、圈号 268 行不变；真实 6 模型端到端 doc12 17/17、doc01 31/30、doc16 0 候选不变；检测读数 244–329 ms/页（机器 load 9–20）。见 docs/handoff/omr-fingering.md §6.9。 第 26 批（2026-12-15 指法候选落点与校对采用）：规格 §6.3.2 的「归属最近音符→映射」此前只存 (voiceIndex,tokenIndex)、校对页只显示候选个数；HomrFingeringMatch/HomrRightHandFingeringMatch 新增 noteId（HomrPipeline 用生成器同一符号实例解析 n{part+1}-{measureIndex}-{seq}，CLI --dump-fingerings 末尾加 note_id 列）；新增 ProofreadingEdits.applyRightHandFingering 与校对页「选中音后点候选字母采用」（人工确认才写 right_finger，来源 ORIGINAL_PRINT，不改音高/时值/review_status，不自动写；圈号候选仍只显示计数）。测试 :core:omr:jvmTest 199、:tools:omr-corpus:test 18、:ios:app:jvmTest 98 全绿（ProofreadingFlowTest 8→9：采用写入/来源/导出 <pluck>/非法输入 null）；真实 6 模型端到端 doc12 p0030 25 个挂接（右手 17+圈号 8）全部带 note_id 且 25/25 均存在于生成的 246 个 note_id，doc01 p0084 38/38、doc16 p0001 0/0，右手候选数不变；:ios:app:compileKotlinIosArm64、:android:androidApp:assembleDebug 通过。见 docs/handoff/omr-fingering.md §6.10。 第 27 批（2026-12-15 圈号候选采用）：校对页对选中音的圈号候选给出「弦N」「左N」按钮——人工点选才把 1–6 写成 string_id 或把 1–4 写成 left_finger，来源 ORIGINAL_PRINT（新增 ProofreadingEdits.applyStringNumber/applyLeftHandFinger，共用 writeFingering；不改音高/时值/其他指法字段与 review_status；越界/未知音/休止符/装饰音返回 null；不校验音高与弦相容）。自动识别结果不变；导出对应 <string>/<fingering> 并再解析回同值。:ios:app:jvmTest 98→99（ProofreadingFlowTest 9→10）全绿，iOS/Android 编译通过；UI 未逐屏走。圈内 5–6 弦号与未圈 0–4 指法仍是别的语义通道；贴加线字母、手写体、力度 p 语义、真机耗时仍在；T-0507 仍 doing。见 docs/handoff/omr-fingering.md §6.11、ADR-015。 第 28 批（2026-12-15 圈内弦号 5–6 独立通道）：按 ADR-013 把圈内 5–6 从「分对后丢弃」改为独立弦号候选通道——OmrFingeringDetector 新增 detectCircled() 一次空洞扫描同时产出左手 1–4 与弦号 5–6（新 OmrCircledStringNumber），detect()/detectStringNumbers() 保留，0/7–9 仍丢弃；OmrPageReading.circledStringNumbers、HomrRecognitionResult.circledStringNumbers/stringNumberMatches（HomrStringNumberMatch 带 noteId）与 HomrFingeringCandidates.stringNumbers 一次扫描并映射回原图；App HomrProofreadingPage.stringNumberMatches + 校对页「弦5/弦6」采用按钮（仅 5/6，走 applyStringNumber，不自动写入）+ 计数与警告；CLI fingering 新增 --strings-out（crop 带 s 前缀）与 homr-kotlin --dump-fingerings 的 S 行。测试 :core:omr:jvmTest 199→203、:ios:app:jvmTest 99→100、:tools:omr-corpus:test 18 全绿；138 页抽样 1–4 仍 268 行不变、新增圈内弦号 90 个（53×⑤+37×⑥、37 页），抽查截图均为真弦号；真实 6 模型端到端 doc12 p0030 新增 S 候选 3/3 挂接（note_id 均在解析后 246 个 note_id 中），doc01 p0084、doc16 p0001 无 5/6；iOS/Android 编译通过。未圈 0–4 指法、贴加线字母、手写体、力度 p 语义、真机耗时仍在；T-0507 仍 doing。见 docs/handoff/omr-fingering.md §6.12、ADR-013 补记。 第 29 批（2026-12-15 未圈左手数字 0–4）：新增 OmrUncircledFingerDetector/OmrUncircledFinger（commonMain，谱表外连通域 + 5×7 多字体数字模板只收 0–4 + 圆形空洞排除圈内数字 + 右手字母 p/i/m/a 拒绝 + 正上方 i 点/右下反复句点/紧邻字形上下文过滤 + 平均笔画深度门限）；OmrPageReading.uncircledFingers（可选注入）与 HomrPipeline 默认启用（去倾斜检测并映射回原图，HomrUncircledFingerMatch 带 note_id 横向挂接）；App warnings 与 HomrProofreadingPage.uncircledFingerMatches 透传，校对页选中音后 1–4 给「左N」按钮人工采用为 left_finger（来源 ORIGINAL_PRINT），0=空弦只提示不写入（契约 left_finger=null）；CLI 新增 digits 子命令与 homr-kotlin --dump-fingerings 的 U 行。测试 :core:omr:jvmTest 203→213、:ios:app:jvmTest 100→102、:tools:omr-corpus:test 18 全绿，iOS/Android 编译通过；138 页真实出版谱抽样 2858 个候选/109 页（0:333、1:1007、2:439、3:332、4:747，检测约 120–140 ms/页），doc12 p0030 66 个（0 1 3 4 / 1 2 4 1 两组共 8 个全部正确）、doc15 p0006 114、doc16 p0008 83、doc21 p0021 87 等与目视一致；低候选页已知误报：和弦名 C9/ad、反复记号方框数字、粗体 28 的 2、页面小竖块，粗体实心 4 被判 1、3 被判 4（doc06 p0042）、粗体 8 被判 4（doc20 p0010）；真实 6 模型端到端 doc12 p0030 U 候选 66/挂接 61（note_id 全在 246 个重建 note_id 内）、doc01 p0084 8/7（290 个内）、doc16 p0001 37/37（333 个内），三页 9.8/9.7/11.2 s，L/R/S 三通道与第 28 批一致。仅谱表外、不分离贴符梁/符干/加线数字，手写体与真机耗时仍缺；本批 UI 未逐屏模拟器走；T-0507 仍 doing。见 docs/handoff/omr-fingering.md §6.13、ADR-016。 第 30 批（2026-12-15 清晰印刷谱 30 页验收）：新增 tools/omr-corpus/gaps_real.py 与 merge_clear30.py——GAPS（xavriley/GAPS，MIT，固定提交 b4c89a33…、20 文件 SHA-256）取 20 首真实古典吉他独奏谱：只留 P1 五线谱（P2 TAB 不渲染）、transpose -12 折成 8vb 谱号、每首前至多 20 小节，OSMD 3.0.0 渲染（1160 CSS px、2×、裁边 40）→ truth → homr-kotlin --guitar-8vb → compare；与既有 OSMD 清晰 10 页合成阶段 5 的「清晰现代印刷谱 30 页」。结果（/tmp/omr-clear30/report）：30 页真值 5282 音、OMR 5222、命中 5189，P/R/F1=0.994/0.982/0.988（OSMD 10 页 1.000、GAPS 20 页 0.987，单页最低 g05 0.944）；严格小节级 419/486=0.862、命中时值 4877/5189=0.940、时值可判率 1.000；20 页 GAPS 小节数/边界全一致、DP 无跳小节，OSMD 10 页严格小节级 90/90。结论：N-23 音符级 ≥92% 在清晰 30 页上达标；「小节结构 ≥98%」按小节数/边界口径 30/30 页一致，但按 compare.py 严格小节级（同小节音高集合全等）0.862 未达 98%（保留为更严内容指标）。GAPS 的 20 页还带 2177 个左手指法（0:253、1:541、2:482、3:442、4:459）与 79 个 `<words>` 单字母 p/i/m/a（p 与力度记号在 MusicXML 文本里无法区分），本批未评指法通道。OSMD 10 页用 --guitar-8vb 重跑与既有 exact 结果逐行一致。限制：页面为 MusicXML 渲染的清晰页、非扫描/拍照/手写/TAB 混合；单页修正 ≤3 分钟（需真人）、真机耗时仍未测；T-0507 仍 doing。见 docs/handoff/omr-clear30.md、ADR-017。 第 31 批（2026-12-15 GAPS 指法真值评估与 note_id 错位修复）：`omr-corpus truth` TSV 末尾加 left_finger/right_finger/string_id 三列；新增 tools/omr-corpus/gaps_fingering.py（逐页重新导出真值 → homr-kotlin --guitar-8vb --dump-fingerings → OMR MusicXML 再解析得 note_id→(小节,音高) → 按 compare.py 多重集对齐后评未圈 0–4 通道）。发现并修复生成侧 note_id 与解析侧错位：HomrMusicXml 原本按 m.items 插入顺序数 seq，writePart 却按 voice 升序再按时间重排（rebalance_voices 把 upper2 排到 voice 2），解析器又按文档 <note> 出现顺序编号；复声部小节导致 HomrOmrAdapter 的 bbox 与 L/R/S/U 候选挂接都错位（第 26 批只校验存在、未发现）。修法：HomrMusicXmlWriter 新增 writtenHomrNotes(measure) 与写 XML 共用 voices(measure) 顺序，HomrMusicXml 按此编号；新增单测 HomrMusicXmlParityTest.generatedNoteIdsFollowWrittenNoteOrderInMultiVoiceMeasures；--dump-tokens 追加 imageCoordinates 与 note_id 两列。修复后 g01 挂对 1→24/39。20 页 GAPS 基线（/tmp/omr-gaps-fing/report）：真值 1–4 指法 1924、候选 1541、挂接 883、挂对 750 → 条件召回 750/1902=39.4%、总体 39.0%、附加精度（按 match）799/1463=54.6%（值错 301、真值无 1–4 误挂 363、多挂冲突音 261）；候选检出 1–4 1332/1924=69.2%，分指法 0 82.6%、1 40.9%、2 80.3%、3 82.1%、4 78.6%（数字 1 召回明显低）；空弦 0 真值 253/候选 209/挂接 201 仅统计（契约不存 0）。已知主因：OSMD 和弦指法竖排堆在谱表上方，按横向最近挂接会把同 x 的多个数字都挂到最上面的音；谱表内/贴符干符梁数字未识别。限制：清晰渲染页非扫描、同音高重复音多重集对齐可能错配；T-0507 仍 doing。见 docs/handoff/omr-fingering.md §6.14、ADR-018。 第 32 批（2026-12-15 GAPS 指法三处缺陷：首行系统、和弦竖排、数字 1）：①LayoutDetector.groupLines 的横向范围检查原为左右端绝对差 ≤ extentTolerancePitches×线距，GAPS g02/g10 等页乐器名 "Steel Guitar" 正好压在谱表中线上，接长该线后被当短横线踢出组，5 线拆成 2+1+2 碎片整组丢弃（detectPageLayout g10 10/11、g02 4/5 个系统，首行系统指法候选整批消失）；改为只挡明显更短的线（left≤中位left+tol 且 right≥中位right−tol），更长照收；新增 LayoutDetectorTest.lineExtendedByInstrumentLabelStaysInStaff。②和弦竖排指法全部挂到最高音：OSMD 把同一时刻（可跨声部）多个音的指法竖叠在最高音上方、纵向顺序与音高一致；旧 HomrPipeline 的 U 挂接逐个候选按横向最近再纵向最近，整列都挂最上音；HomrGeneratedNote 新增 start（小节内 divisions），新增 HomrFingerMatcher：按 (part, measure, start) 分组，落在组最高音上方 13×线距、横向 2.5×线距内的候选归该组，组内候选与音符都按 y 从高到低配对，候选多于音符时多余保持未挂接，谱表下方候选退回旧最近规则；新增 HomrFingerMatchingTest（8 例）。③数字 1 召回低：GAPS/OSMD 渲染页数字高 20 px、线距 20 px（1.0 倍），旧 minHeightPitches=1.05 把 20 px 高字形整类挡掉（"1" 恰为 20 px；probe 确认 classifyGlyph 给 1=0.61–0.81、字母 null、笔画深度 1.07–1.28，只被高度门限误伤）；下限改 0.9，新增 OmrUncircledFingerTest.acceptsDigitOnlyOnePitchTall。GAPS 20 页新基线（/tmp/omr-gaps-fing/report）：候选 1541→2135、挂接 883→1550、挂对 750→1456，条件召回 750/1902=39.4%→1456/1902=76.6%，总体召回 39.0%→75.7%；附加精度（1–4 与空弦 0 都算值对）1658/2006=82.7%（1–4 音上 1459/1554=93.9%，值错 95；空弦 0 音上 199 对/15 错；真值无任何指法的音上误挂 238）；冲突音 261→5；分指法候选检出 0 98.8%、1 96.3%、2 96.3%、3 102.7%（多检 12）、4 97.2%。评测脚本 gaps_fingering.py 新增 read_xml_fingers（按 MusicXmlParser 的 note_id 规则解析真值 XML 含 0），把 0 空弦的挂接也判对错、误挂重新定义为真值该音无任何指法。测试 :core:omr:jvmTest 224、:tools:omr-corpus:test 19、:ios:app:jvmTest 102 全绿，G0 A6 通过（12 文件/566 行）。限制：漏检部分数字时仍按顶部对齐；L/S 圈号弦号与 R 右手 pima 仍用旧最近规则；真实扫描/手写体准确率未测；T-0507 仍 doing。见 docs/handoff/omr-fingering.md §6.15、ADR-019。 第 33 批（2026-12-15 倚音小字号指法与全通道和弦挂接）：①minHeightPitches 0.9→0.8：GAPS g15/g17 倚音的指法跟小音符缩到 0.85 倍线距（17 px / 20 px），旧下限整类挡掉（g15 候选 107/136）；g15 107→118、g17 75→81；g08/g18/g12 等页 17 px 小节号也进候选（+11，多数挂不上，U 误挂 238→243、冲突 5→10）。GAPS 20 页 U 基线：候选 2164、match 2042、挂接 1564、挂对 1465，条件召回 76.6%→77.0%（1465/1902）、总体 75.7%→76.1%、附加精度 82.7%→82.3%（1671/2030）、1–4 音上 93.9%→93.6%（1473/1573）。②HomrFingerMatcher 新增通用入口（HomrFingerPoint），圈号左手 L、圈号弦号 S、右手 p/i/m/a R 与未圈 U 共用 (part, 小节, start) 分组 + 按 y 从上到下配对；旧 R 规则纵向只 8 倍线距，g07 字母排在指法/符梁上方 8–12 倍，整列漏挂。③gaps_fingering.py 新增 R 通道评估（GAPS 可见 <words> 单字母按 direction 拍位归属最高音；<pluck> 不渲染不计）：R 候选 86、match 73→81、挂接 42→50、挂对 39→45，条件召回 50.0%→57.7%（45/78）、总体 49.4%→57.0%，附加精度 55.9%→55.6%（45/81；31 误挂中 16 个是无 pima 页面的字母误检）。L/S 在 GAPS 无真值（<string> 只在 P2 TAB、左手指法渲染未圈数字），仅验证候选与测试不回归，真实出版谱 138 页挂接未逐页复核。测试 :core:omr:jvmTest 225（新增 HomrFingerMatchingTest.genericPointsMatchRightHandLettersFarAboveTheChord）、:tools:omr-corpus:test 19、:ios:app:jvmTest 102 全绿，:core:omr:compileKotlinIosArm64 通过；CLI digits 加 --min-height/--no-neighbor 调试参数。限制：g15 余 18 个密集指法被相邻字形过滤拒掉（关掉会 20 页多约 300 个速度/小节号候选，未放宽）；谱表内/贴谱线数字、手写体、真机耗时未解决。见 docs/handoff/omr-fingering.md §6.16、ADR-020。 第 34 批（2026-12-15 上下文过滤）：U 未圈数字新增音符列上下文（OmrFingerNoteColumn；HomrPipeline 用 token 中心、detectForReading 用 notehead 中心、去倾斜页反向映射），相邻字形组仅在相邻字形全可分类为 0–4、候选置信度 ≥0.60、音符列横向 ≤0.8 倍线距且纵向 2.0–14 倍线距时放行；R 右手字母新增同排紧邻字形过滤（间隙 ≤0.8 倍线距、高度比 0.55–1.8、纵向重叠过半）拒绝 Andante mosso/con expresion/Brillante 等词语里的 a/i/m/p。GAPS 20 页：U 候选 2164→2192、match 2042→2066、挂接 1564→1581、挂对 1465→1477，条件召回 77.0%→77.7%（1477/1902）、总体 76.1%→76.8%，附加精度（含空弦 0）82.3%→81.9%（1683/2054）、1–4 音上 93.6%→93.4%（1485/1590），误挂 243→250、值错 100→105；逐页 g15 88→94、g04 42→45、g08 113→115、g20 65→66，g06 保持 86。R 候选 86→63、match 81→60、误挂 31→10、精度 55.6%→75.0%，挂对 45/召回 57.7% 不变（残留 10 个力度/孤立字母误挂）。测试 :core:omr:jvmTest 225→228、:tools:omr-corpus:test 19、:ios:app:jvmTest 102 全绿，compileKotlinIosArm64 通过。限制：U 例外仍可能放行个别小节号，密集指法缺层时竖排配对上移，R 召回（g07 31/60）待查，谱表内数字/手写体/真机耗时未测；T-0507 仍 doing。见 docs/handoff/omr-fingering.md §6.17、ADR-021。 第 35 批（2026-12-15 音符位置以检测符头为准 + 版面两处修复）：HomrNoteheadAlignment 用检测符头中心校正解码器 attention 位置偏差（新 HomrEncodedSymbol.noteheadCenter，不改 coordinates/imageCoordinates 与 imgpos；按谱号常数 position=d+c、同谱表继承谱号、同 position 未用符头按 x 最近+优先不后退、两声部同度复用同一符头 1.0 线距内、同 y/x 按 note_id 序号配对）；HomrPipeline 的 fingerNotes（U/R/L/S 共用）与 U 音符列改用 noteheadCenter；LayoutConfig 新增 extentMaxLengthRatio=2.0（短符梁组不再吞全宽顶线）与 maxGroupingLines=12（分组先多收再拆离群线，避免 6 行截断挤掉第 5 线），修复 GAPS g07/g11/g19 整行 UNKNOWN，20 页未知系统 3→0；138 页真实出版谱去倾斜抽样无 UNKNOWN 页 81→93、UNKNOWN 系统 54→52、NOTATION 净增 22（+43/−21）。GAPS 20 页 U 挂接 1581→1611、挂对 1477→1525（条件召回 77.7%→80.2%、总体 76.8%→79.3%，附加精度含 0 81.9%→95.2%、1–4 音上 93.4%→94.6%，误挂 250→266、值错 105→87、空弦 0 错 16→1）；R 候选 63→75、挂对 45→66（条件召回 57.7%→84.6%、附加精度 75.0%→97.1%，误挂 10→3），g07 R 31→51、U 136→157。逐页 U 下降：g06 86→66、g20 66→52、g18 89→79、g12 92→84、g03 33→25、g04 45→40、g19 24→19、g05 40→36、g15 94→91（净 +48）；原因：符头 position 按 0.5 线距取整个别跨半步边界差 1（g06 E3 实测 -7 vs -6；放宽 ±1 净收益为负已撤回）、多声部 x 交错导致长串错位，下一步存连续 position 只对边界符头放宽。测试 :core:omr:jvmTest 228→238（HomrNoteheadAlignmentTest 8、同度排序 1、版面符梁 1）、:tools:omr-corpus:test 19（4 个 ONNX 对照测试排除 _fp16）、:ios:app:jvmTest 102、:core:omr:compileKotlinIosArm64 全绿；--dump-tokens 末尾加符头中心两列。未改 U 邻字阈值与 L/S；真实扫描页指法未重跑；T-0507 仍 doing。见 docs/handoff/omr-fingering.md §6.18、ADR-022。 第 36 批（2026-12-15 版面候选线重复行合并与组内短符梁剔除）：LayoutDetector.groupLines 分组前 mergeDuplicateLines（相邻候选线间距 ≤ 前后相邻间距较小者 ×0.35 视为同一谱线被行扫描拆开的重复行，保留较宽那条的 y 与范围、厚度相加）；分组与 splitOutlierGaps 后 dropGrosslyShortLines（宽度 < 组内中位宽度 × minLineWidthRatio=0.5 去掉，贴梁不再让 5 线谱变 6 线 TAB）；保留第 35 批 extentMaxLengthRatio=2.0 与 maxGroupingLines=12；layout --dump-lines 输出未分组候选线；试过 HomrNote 连续 position 边界放宽 ±1（GAPS 20 页 U 挂对 1525→1516、挂接 1611→1605、match 2113→2106、值错 87→90）与 ±1.5（7 页复测无回收），已全部撤回。138 页真实出版谱去倾斜抽样（同一脚本重测基线）：NOTATION 735→761、TAB 35→33、UNKNOWN 52→43、无 UNKNOWN 页 99→103、系统总数 822→837，无一页 NOTATION 数下降；仍变差：doc03-p0001 TAB 4→5、doc04-p0004 UNKNOWN 1→2、doc04-p0009 UNKNOWN 0→1、doc06-p0158 TAB→UNKNOWN、doc17-p0040 UNKNOWN 0→2、doc20-p0074 UNKNOWN 0→1。GAPS 20 页版面 110/0/0，指法 U/R 指标与第 35 批完全一致（U 候选/match/挂接/挂对 2208/2113/1611/1525，条件召回 80.2%；R 挂对 66、条件召回 84.6%）。测试 :core:omr:jvmTest 239、:tools:omr-corpus:test 19、:ios:app:jvmTest 102、compileKotlinIosArm64 全绿；T-0507 仍 doing。见 docs/handoff/omr-fingering.md §6.19、docs/handoff/omr-layout.md §8、ADR-023。 |

## 全部任务卡

### W0 · 第 0–4 周 · 阶段 0a 规范冻结 + 0b 技术验证

**出口判据**：无「待定」项；许可证与渲染方案各有结论

| 状态 | 卡号 | 角色 | 内容 | 依赖 | 交付物 |
|---|---|---|---|---|---|
| ✅ 完成 | T-0001 | A0 | 契约与数据模型定稿（9 个接口 + 5 个 schema） | — | contracts/ 全量 + 符合性测试骨架 |
| ✅ 完成 | T-0002 | A2 | 指板表与定弦生成器（120 位全对） | T-0001 | core/theory + 单元测试 |
| ✅ 完成 | T-0003 | A7 | 黄金集标注协议 + 首批五首 | T-0002 | core-test/golden 五首 + 协议文档 |
| ✅ 完成 | T-0004 | A8 | 测试基建与 CI 骨架（KMP 三目标 + 四条边界检查） | T-0001 | CI 流水线（jvm/iosArm64/ohosArm64 三目标全绿 + kmp-target-check） |
| ✅ 完成 | T-0005 | A3 | 渲染方案十项验证（spike，不合并） | — | 验证报告 + ADR |
| ✅ 完成 | T-0006 | A0 | 许可证法律结论（AGPL 三选一） | — | 书面结论 |
| ⬜ 待开工 | T-0007 | A5 | 音频链路延迟实测（目标机型） | — | 实测数据表 |
| ✅ 完成 | T-0008 | A6 | 五线谱识别准确率初测（20 页自建样本，清晰谱与老教材各半） | — | 准确率初值 + 结论 |

### W1 · 第 4–9 周 · 阶段 1 前半

**出口判据**：能导入一首真谱并解出合法指法

| 状态 | 卡号 | 角色 | 内容 | 依赖 | 交付物 |
|---|---|---|---|---|---|
| ✅ 完成 | T-0101 | A2 | 演奏顺序展开 + 死循环防护 | T-0001 | core/semantic 展开器 |
| ✅ 完成 | T-0102 | A2 | 变音作用域固化 + 乐理校验 | T-0101 | 校验器 + 用例集 |
| ✅ 完成 | T-0103 | A2 | MusicXML 导入与往返保真 | T-0001 | core/musicxml + 往返测试 |
| ✅ 完成 | T-0104 | A1 | 音高→弦品候选枚举 | T-0002 | core/fingering 候选枚举 |
| ✅ 完成 | T-0105 | A1 | 手型模型（含横按与部分横按） | T-0104 | HandShape 生成 |

### W2 · 第 9–14 周 · 阶段 1 后半 + 阶段 2 前半

**出口判据**：硬约束 0 违反；前三候选 ≥80%

| 状态 | 卡号 | 角色 | 内容 | 依赖 | 交付物 |
|---|---|---|---|---|---|
| ✅ 完成 | T-0201 | A1 | 硬约束过滤 + 按把位分段的张力模型 | T-0105 | 过滤器 + 违反=0 断言 |
| ✅ 完成 | T-0202 | A1 | 软代价函数（六项） | T-0201 | 代价明细 |
| ✅ 完成 | T-0203 | A1 | 束搜索（束宽 64）与性能达标 | T-0202 | ≤400ms 实测 |
| ✅ 完成 | T-0204 | A1 | 右手 p i m a 分配（含轮指） | T-0203 | core/righthand |
| ✅ 完成 | T-0205 | A1 | 局部重算与逐音锁定 | T-0203 | ≤120ms 重算 |
| ✅ 完成 | T-0206 | A8 | 命令行 score-lint（批量求解/导出/打表） | T-0203 | tools/score-lint |
| ✅ 完成 | T-0207 | A3 | 排版骨架：断行、两端对齐、共用横坐标 | T-0001 | core/layout + 0.5px 断言 |

### W3 · 第 14–18 周 · 阶段 2 后半 + 阶段 3 前半

**出口判据**：x 差 <0.5px；竖屏 16 磅无遮挡

| 状态 | 卡号 | 角色 | 内容 | 依赖 | 交付物 |
|---|---|---|---|---|---|
| ✅ 完成 | T-0301 | A3 | 指法标记布局与纵向避让（七级优先级） | T-0207 | 避让算法 + 碰撞断言 |
| ✅ 完成 | T-0302 | A3 | 按 system 取子集（演奏模式基础） | T-0207 | 子集坐标不变断言 |
| 🟡 进行中 | T-0303 | A4 | 客户端外壳、曲库、整页看谱 | T-0207 | 可运行安装包 |
| ✅ 完成 | T-0304 | A4 | 演奏模式（按行放大 + 自动推进） | T-0302 | 线距 ≥2.5mm 实测 |
| ✅ 完成 | T-0305 | A4 | 指法编辑与锁定界面 | T-0205 | 重算不覆盖断言 |
| ✅ 完成 | T-0306 | A7 | 视觉回归（十个关键用例） | T-0207 | 快照基线 |

### W4 · 第 18–22 周 · 阶段 3 完成

**出口判据**：第 22 周达到 MVD

| 状态 | 卡号 | 角色 | 内容 | 依赖 | 交付物 |
|---|---|---|---|---|---|
| ✅ 完成 | T-0401 | A4 | 播放与光标跟随（≤16ms） | T-0303 | 播放器 + 光标 |
| ✅ 完成 | T-0402 | A4 | 踏板、常亮、防误触 | T-0304 | 设备实测记录 |
| ✅ 完成 | T-0403 | A4 | 手写笔批注层与坐标同步 | T-0304 | ≤50ms + 不漂移 |
| ✅ 完成 | T-0404 | A8 | MVD 集成打表 + 性能逐项达标 | T-0401…T-0403 | MVD 包 + 打表报告 |

### W5 · 第 22–28 周 · 阶段 4 实时校准

**出口判据**：延迟与检出达标；10 分钟不脱轨

| 状态 | 卡号 | 角色 | 内容 | 依赖 | 交付物 |
|---|---|---|---|---|---|
| ✅ 完成 | T-0501 | A5 | PCM 采集封装与降噪（平台侧） | T-0404 | audio 接入层 |
| ✅ 完成 | T-0502 | A5 | 起音检测（谱通量 + 自适应阈值，≤60ms） | T-0501 | OnsetEvent 流 |
| ✅ 完成 | T-0503 | A5 | 音高检测（概率 YIN，≤120ms） | T-0502 | PitchResult |
| ✅ 完成 | T-0504 | A5 | 节拍网格 + 窗口增量对齐（≤8ms） | T-0503 | Calibrator |
| ✅ 完成 | T-0505 | A5 | 错误分级、置信度门限、逐音报告 | T-0504 | PracticeReport |
| ✅ 完成 | T-0506 | A5 | 转谱出口（单声部） | T-0504 | 可编辑谱面 |

### W6 · 第 28–32 周 · 阶段 6 打磨与试用

**出口判据**：第 32 周正式版

| 状态 | 卡号 | 角色 | 内容 | 依赖 | 交付物 |
|---|---|---|---|---|---|
| ✅ 完成 | T-0508 | A8 | 校准集成、调延迟、端到端验收 | T-0505 | 验收记录 |
| ⬜ 待开工 | T-0601 | A4 | 鸿蒙兼容层测试 | T-0404 | 兼容性报告 |
| ✅ 完成 | T-0602 | A4 | 崩溃上报与关键埋点 | T-0404 | 埋点表 |
| ✅ 完成 | T-0603 | A8 | 打包签名、试用组织、回滚演练 | T-0404 | 试用包 + 回滚记录 |

### W4–W6 · 第 18–32 周 · 跨波次并行：识谱线（阶段 5）

**出口判据**：识别链路跑通，准确率初值可用

| 状态 | 卡号 | 角色 | 内容 | 依赖 | 交付物 |
|---|---|---|---|---|---|
| 🟡 进行中 | T-0507 | A6 | 识别通道：预处理、引擎接入、五线谱识别、指法标记识别 | T-0006/T-0008 | 五线谱识别结果 + 指法圈号识别（作为候选指法） |

## 最近提交

直接看仓库提交页（永远最新）：<https://gitee.com/pcmsc/guitar-score/commits/main>

---

图例：✅ 完成　🟡 进行中　🔍 待评审　⬜ 待开工　⛔ 阻塞

口径：完成率 = 已完成卡数 / 卡总数。卡清单与出口判据来自《开发手册 v1.1》表 9-1、9-2；改卡清单改 `agents/cards.yaml`，改状态只改 `agents/status.yaml`。
