# 开发进度

> 本页由 `bin/progress.py` 从 [`agents/status.yaml`](../agents/status.yaml) 生成，**不要手改**——改了下次生成就没了。
> 最后更新：**2026-12-15**

**当前状态**：平台矩阵 iPad 首发 + 安卓 + 鸿蒙 NEXT，技术栈 KMP+CMP，许可证 Apache-2.0；按作者 2026-12-14 新版《详细方案 v1.3》《开发手册 v1.2》对齐后共 41 张卡（删除 T-0507B，Tab 不识别不采用，六线谱只由算法生成）：完成 36 张、进行中 3 张（T-0008 五线谱识别准确率初测、T-0303 客户端外壳、T-0507 识别通道）、待开工 2 张（T-0007 真机音频延迟、T-0601 鸿蒙兼容层测试）。W0 收口 7/8：黄金集五首通过 A0 验收（专家复核为外部依赖），ADR-011 裁决 OMR 路线，唯一待真机的是 T-0007；T-0008 按新定义重新打开，缺口是 20 页自建样本（清晰谱与老教材各半）的音符级准确率初值。T-0507 已落 13 批：版面切分、视图合成、oemer 输入预处理；会话注入与重叠窗口合并；连通域与符头归属；小节划分与音高换算；去倾斜与取消/超时；符头空心/实心、符干配对与时值；GSVM RBF-SVC 符号分类（4 个真实模型 256 例与 sklearn 一致）；休止符两阶段分类；附点与全/二分休止符；调号与临时记号落位；临时记号作用域；整页管线 OmrPageRecognizer；真实 ONNX 端到端（JVM 适配器 OnnxRuntimeOmrSession，与 Python onnxruntime 参考逐值一致；lagrima-p1 1240x1754 用时 114156 ms、4 个五线谱系统、75 个音符候选（74 个定位）、20 小节；sor-op60-real 用时 107587 ms、3 个五线谱系统、147 个音符候选（141 个定位）、21 小节、休止符 3 个）。真实页质量缺口已记录：sor 谱号被判成 F_CLEF（应为 G 谱号低八度）、微小连通域被当成符头（147 个候选里含大量 1-3 像素碎片）、时值大量 UNKNOWN、lagrima 未识别出谱号；尚未建 20 页准确率集。按新路线：TAB 识别已从任务卡删除，core/omr 的 TAB 识别与交叉校验代码已移除；T-0507 第 14 批已落圈号指法识别第一版（OmrFingeringDetector：环状连通域 + 空洞内数字模板，接入 OmrPageRecognizer 可选指纹，合成 4 测试通过；真实 4 页 0 候选仅证明不误报）；剩余范围含平台适配器仅 JVM（iOS/Android 未接）、三关未满足。其余：W5 听音链路收官；导入→指法→排版→播放/光标、演奏模式、手写批注与指法编辑已端到端跑通；T-0508 校准集成已落地（PracticeSession + 校准模式侧栏 + 合成测试集端到端：检出 10/10、正确音误报 0/12、起音→判定最大 0.1124 s、均值 0.1064 s；缺口：真机录音与 T-0007 声学延迟未测、10 分钟真实音频未跑、安卓/鸿蒙无校准模式）；CI 骨架收口（ADR-010）。见 docs/handoff/omr-onnx.md、docs/handoff/route-alignment.md、docs/handoff/calibration-integration.md。T-0602 最小可用崩溃与关键埋点已落地（六事件埋点表、500 条本地队列、可关开关、崩溃符号 exception/unclean_exit、指标聚合），模拟器实测落盘；剩余网络传输未接与安卓/鸿蒙外壳复用。T-0603 试用包与回滚演练已落地（模拟器 release zip + 真机 arm64 未签名 IPA；manifest 记录提交/双包 sha256/架构/平台/无非系统动态库/未签名；clean 树 6a70277 打包，模拟器实际演练 基线179bd5a→候选6a70277→回滚基线 三步二进制哈希一致且进程存活；试用组织与签名路径见 docs/handoff/trial.md）。未完成的外部依赖：本机无 Apple 开发者证书，真机 IPA 未签名、未做 Xcode 工程/TestFlight 归档，免费证书路径需 Sideloadly/AltStore 重签；真实试用者招募未开始。 2026-12-15 晚 iOS P3 闭环：iOS ONNX Runtime 1.20.0 cinterop 适配器与 homr 模型随包构建；App 内新增「识别导入」（图片/PDF、PDF 页翻页、后台进度/60 秒超时/取消）、校对页（原图 bbox 双向定位、乐理问题列表、SLUR_PITCH_SAME 转延音线、确认保留、未处理 ERROR 阻止保存）、保存到曲库并打开、关于与许可页。模拟器实测清晰 2203x949 页 6.6 s、真实扫描页 15.6 s；:core:omr:jvmTest、:ios:app:jvmTest、:tools:omr-corpus:test 全绿，iosArm64 框架链接通过。2026-12-15 安卓 P3 闭环：ONNX Runtime Android 1.20.0（Java 绑定）+ AndroidHomrOnnxSession + 6 个 homr 模型随包；Pixel Tablet（Android 16/API 36）实测清晰 PNG 9.256 s、64 音、0 个乐理问题并成功保存曲库（mx-ad9c3d692f6e345a58f284a5a79c824f.musicxml）；84 页 PDF 第 1/84 页判封面无谱，第 9 页 19.498 s、5 个 MEASURE_DURATION_MISMATCH（与 iOS 一致）。首次失败两点已修：6 模型一次读入堆导致 decoder 处 OOM → 逐个读资产建会话；默认 Java 堆 192 MB 在 transformer 解码 OOM → Manifest largeHeap。Android 平台适配已接。剩余：真机、鸿蒙、识别准确率/三关、逐音音高/时值编辑、iOS 真机签名。详见 docs/handoff/android-shell.md、omr-homr-p3.md §4。 2026-12-15 安卓首版（T-0303/T-0507）：AGP 9.1.1 + Android-KMP 目标，共享 :ui 渲染层与 :ios:app 外壳出 Android 产物，:android:androidApp 打包 debug APK；Pixel Tablet 模拟器验证曲库、整页看谱、MusicXML 导入、听音自检 Android AudioRecord、系统返回键回曲库；ONNX Runtime Android 1.20.0 + 6 个 homr 模型随包，图像 9.256 s/64 音/0 问题、84 页 PDF 第 9 页 19.498 s/5 错误，保存曲库成功（详见 docs/handoff/android-shell.md）。

## 一眼看全

| 波次 | 周次 | 对应阶段 | 卡数 | 完成 | 进行中 | 进度 |
|---|---|---|---|---|---|---|
| W0 | 0–4 | 阶段 0a 规范冻结 + 0b 技术验证 | 8 | 6 | 1 | `████████░░` 75% |
| W1 | 4–9 | 阶段 1 前半 | 5 | 5 | 0 | `██████████` 100% |
| W2 | 9–14 | 阶段 1 后半 + 阶段 2 前半 | 7 | 7 | 0 | `██████████` 100% |
| W3 | 14–18 | 阶段 2 后半 + 阶段 3 前半 | 6 | 5 | 1 | `████████░░` 83% |
| W4 | 18–22 | 阶段 3 完成 | 4 | 4 | 0 | `██████████` 100% |
| W5 | 22–28 | 阶段 4 实时校准 | 6 | 6 | 0 | `██████████` 100% |
| W6 | 28–32 | 阶段 6 打磨与试用 | 4 | 3 | 0 | `████████░░` 75% |
| W4–W6 | 18–32 | 跨波次并行：识谱线（阶段 5） | 1 | 0 | 1 | `░░░░░░░░░░` 0% |
| **合计** | 0–32 | 七个阶段 | **41** | **36** | **3** | `█████████░` 88% |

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
| 🟡 进行中 | T-0008 | A6 | 五线谱识别准确率初测（20 页自建样本，清晰谱与老教材各半） | 2026-12-14 | 按作者新版《开发手册 v1.2》重新定义为「五线谱识别准确率初测」，要求 20 页自建样本（清晰印刷谱与老教材扫描件各半）的音符级准确率初值；旧定义下做的 oemer 模型验证成果保留（ADR-011，docs/handoff/oemer-spike.md §9：oemer 真实出版页 109.89 s 但结构性错误，本仓两份合成页在 parse_clefs_keys 崩溃；CoreML EP 只接住 86/1577 与 94/1619 节点）。目前缺 20 页真值语料与准确率统计，故保持 doing。已具备：oemer 两个 ONNX 模型与 4 个 SVM 权重、本机研究页（lagrima-p1、sor-op60-real、tabi 等）与合成样例页、Kotlin 真实模型整页管线（见 T-0507 与 docs/handoff/omr-onnx.md）。验收缺口：20 页样本、音符级与小节级准确率、单页修正耗时。2026-12-14 第 1 批：新增纯 JVM 语料/评测模块 tools/omr-corpus（truth 导出 MusicXML 印出音符 TSV；recognize 用真实 unet/seg+4 个 GSVM 跑单页并输出 TSV；prepare_corpus.py 裁剪并生成 10 页清晰 + 10 页合成退化 oldbook 样式；compare.py 算音符/小节/时值准确率；2 个真值单测）；20 份源谱各 1 页（5 黄金集 + 10 路线练习 + 4 样例 + 1 转谱示例），模型/权重仍仅研究不进仓。清晰集前 5 页初值：真值 371 音、OMR 308 音、命中 126，P=0.409 R=0.340 F1=0.371，小节级 2/80=0.025，命中时值 0/126，谱号 5 页均 TREBLE_8VB；单页约 2 分钟（20 页全量串行跑批进行中，oldbook 是合成退化不是真实扫描件）。见 docs/handoff/omr-corpus.md。第 2 批：修复识别链三处（行尾短系统/放大后厚谱线与断口/页内连续小节号，T-0507 第 16 批）后 20 页完整重跑——清晰 10 页真值 429 音、OMR 551 音、命中 174，P=0.316 R=0.406 F1=0.355，小节级 7/90；老教材退化 10 页真值 204 音、OMR 117 音、命中 47，P=0.402 R=0.230 F1=0.293，小节级 6/49（其中 8 页因退化后 5 线被误判成 6 线 TAB 整带涂白而输出为空）；两集合计 F1=0.340、命中时值正确率 0/221、小节级 13/139；调号一律读成 0、p04 F1 0.176 最差、p06–p10 假阳性高。工具已显式加 OmrShapeExtractor(minArea=4,minMeanProbability=0.5)，仅 p08 单点验证（候选 62→40、F1 0.205→0.286），全量未重跑。合成 oldbook 不能替代真实老教材扫描件，T-0008 保持 doing。；2026-12-15 P0/P1：按批准计划以 homr 1.0.0 为参照完成同台评测（docs/handoff/omr-engine-benchmark.md）。新建 OSMD 真实制谱语料（同一 20 份源谱：clear p01–p10，oldbook p11–p20 为合成退化）；homr CPU 清晰集 429 音命中 417，P=0.981 R=0.972 F1=0.977，小节级 0.867，命中时值 0.986，中位 2.72 s/页；合成退化集 F1=0.894、小节 0.735；合计 F1=0.950、小节 0.820。原 :ui:preview 20 页语料（渲染器缺调号拍号符干符杠临时记号连线）homr 原始整页 18 页 F1=0.767（p08/p09 报 No staffs found），mask 后 20 页 F1=0.696；现有 Kotlin 链在同图重跑 20 页 F1=0.360（修版面 bug 后，旧值 0.340）。决定换 homr 内核但暂不并入业务模块；P1 已在 tools/omr-corpus 增加 homr 子命令（外部 homr CLI→MusicXML→现有 MusicXmlScoreParser→内部 Score，支持 TSV/曲库目录），20 页复现上述数字，score-lint check 15/20 页通过、5 页拦住 MEASURE_DURATION_MISMATCH，solve p01 跑通；详见 docs/handoff/omr-homr-p1.md。真实老教材扫描件仍待作者提供，现有「真实样本」PDF 也是自制简化页；T-0008 保持 doing。许可：app permission 不要求整体 AGPL，但 homr 派生文件须 AGPL+声明，P2 搬代码前需作者确认混排方案，见 docs/handoff/omr-homr-license.md。 2026-12-15：作者接受混排并批准 P2。修正 OSMD 语料（OSMD 3.0.0 对 8vb 谱号排版再高八度→高音被 homr 4-space 谱表区拒绝，首版小节级 0.867 作废）；修正后 homr clear 10 页 429/429 音，F1=1.000、小节级 1.000、命中时值 0.981；合成退化 F1=0.995、小节级 0.980、命中时值 0.847；p16 仅余省写重升号 1 小节；合计 F1=0.998、小节级 0.993。同图 Kotlin 基线（同修正 20 页）clear F1=0.003、退化 0.037、合计 0.018、小节级 0/139、200–280 s/页，旧预览语料仍 0.360（同命令复跑 p01 一致）。发现 homr 输出把 clef-octave-change 折进 pitch，P0/P1 适配器均归一化，P1 4 测试通过、20 页复现、score-lint 18/20 过（p19/p20 MEASURE_DURATION_MISMATCH）。真实曲谱 ~/Downloads/曲谱 25 PDF/1888 页，去重 23 份/1644 页，real_sweep.py 全量完成（2026-12-15 03:37）：ok 1544、no_staff 100、error/timeout 0，424,577 音符/39,996 小节；谱号 1238 页普通 G2、244 页 G2(-1)；无真值，仅结构统计（见 docs/handoff/omr-real-corpus.md）。P2 启动：许可文件、词表/EncodedSymbol/符号时值、HomrOnnx 接口+JVM ORT 适配器；M2 全部完成：autocrop/resize/CLAHE/segnet 与 homr 对照（合成页 autocrop/resize 字节一致；真实页整链 resize 逐字节、CLAHE 3/5,208,960 像素差 1、segnet 掩码逐位一致），下一步 M3。 2026-12-15：homr P2 核心链完成（M3–M5，详见 docs/handoff/omr-homr-p2.md）：纯 Kotlin `omr-corpus homr-kotlin` 单页端到端（8 系统 34 小节、9–10 s/页），真实扫描页与 homr 1.0.0 token LCS 369/374=98.66%（4 处差异逐条解释，均为顶层图像数值噪声）；同一 staff 图像下 Kotlin 与 Python parse_staffs 的 374 个 token 完全一致；M6 平台 ONNX Runtime 绑定（Android/iOS）与 App 内入口尚未做。 2026-12-15 P4 预跑（纯 Kotlin homr 链，omr-corpus homr-kotlin + compare.py，/tmp/osmd-corpus-fixed）：清晰 10 页 429/429 音 P/R/F1=1.000/1.000/1.000、小节级 1.000、命中时值 0.981；合成退化老教材 10 页 204 音命中 203、F1 0.995、小节级 0.980、命中时值 0.847；合计 633 音命中 632、F1 0.998、小节级 0.993、命中时值 0.938，1.2–3.2 s/页；与 homr Python 参考 P0 修正后数字逐项一致。真实曲谱扫描件（1888 页）仍无真值，不参与准确率统计。 2026-12-15 晚 iOS P3 闭环：iOS ONNX Runtime 1.20.0 cinterop 适配器与 homr 模型随包构建；App 内新增「识别导入」（图片/PDF、PDF 页翻页、后台进度/60 秒超时/取消）、校对页（原图 bbox 双向定位、乐理问题列表、SLUR_PITCH_SAME 转延音线、确认保留、未处理 ERROR 阻止保存）、保存到曲库并打开、关于与许可页。模拟器实测清晰 2203x949 页 6.6 s、真实扫描页 15.6 s；:core:omr:jvmTest、:ios:app:jvmTest、:tools:omr-corpus:test 全绿，iosArm64 框架链接通过。剩余：Android 外壳与 ORT 绑定、逐音音高/时值编辑、真机签名。详见 docs/handoff/omr-homr-p3.md §4。 2026-12-15 第 20 批：真实老扫描初测与测量口径修正——给 homr-kotlin TSV 增加精确 quarterBeats 列并用新列重跑 20 页，音高/小节数字不变（F1 0.998、小节 0.993），clear/oldbook 命中配对时值正确率由 0.981/0.847 改为 1.000/1.000（旧值为八分及更短不可判的口径限制）；新增 tools/omr-corpus/public_real.py，从 liebharc/sheet-music-photos 固定提交取 7 页 CC0 人工核验公版老扫描（200 dpi，真值 1933 音、OMR 1937 音），严格 F1 0.823、小节级 0.661、命中时值 0.915；小节序列对齐后音符 F1 0.989（差在 p1 漏一个 1 音符小节、p3 多一个 OMR 小节等结构问题，不是音高分类）。真实老扫描人工核验集目前 7/10 页，T-0008 保持 doing；见 docs/handoff/omr-public-real.md。 |
| 🟡 进行中 | T-0303 | A4 | 客户端外壳、曲库、整页看谱 | 2026-12-14 | 渲染层与 :ui 已落地（0.55–0.96 ms 整页，三张渲染图）；iPad 外壳 :ios:app 已在 iPad Pro 13" 模拟器跑通「曲库 → 整页看谱」并出 GuitarScore-debug.app 与真实截屏；**用户曲库按 ADR-006 落地**：Documents/Library/<score_id>.musicxml + Documents/Inbox 转正 + 文档选择器按钮，:ios:app 14 个测试通过，模拟器实测放入一份带独立元数据的 MusicXML 后自动入库、列出并能打开排出整页谱面（docs/handoff/assets/ios-library-user-import.png、ios-reader-user-import.png）。2026-12-15 安卓外壳第一版：AGP 9.1.1 + Android-KMP 目标给 core/contracts/ui/:ios:app 加 Android 产物；桌面/iOS/Android 共用 ScorePageView/PerformanceScoreView 与 Bravura；新增 AndroidMusicFont + ComposeRenderTarget；:android:androidApp 打包 11 MB debug APK。Pixel Tablet（Android 16/API 36）模拟器实测：冷启动曲库五首、打开 Sor/Adelita 整页谱面（谱号/指法圈/六线谱均正确）、系统文档选择器导入 .musicxml 入库（files/Library/<score_id>.musicxml）并再次打开、听音自检显示 Android AudioRecord；:android:androidApp:assembleDebug、全部 Android core/ui 编译、:ui/:ios:app jvmTest、iOS 编译通过。后续 2026-12-15 安卓 OMR 已接：APK 228 MB（6 模型+ORT 四 ABI）、ONNX Runtime Android 1.20.0、largeHeap、图像/PDF 识别与保存曲库均通（见 T-0507）。缺口：真实安卓平板未验、求解 400 ms 硬预算在模拟器上偶发 401 ms 超时后重试成功、鸿蒙外壳未出、iOS 真机签名包未出。2026-12-15 补：安卓系统返回键已接（PlatformBackHandler：听音自检/关于/识别校对/看谱 → 曲库，模拟器实测读谱页返回曲库）。详见 docs/handoff/android-shell.md。 |
| 🟡 进行中 | T-0507 | A6 | 识别通道：预处理、引擎接入、五线谱识别、指法标记识别 | 2026-12-14 | 识别通道实现（A6 core/omr）。已落 13 批：①版面切分 + 视图合成 + oemer 输入预处理（五线谱/TAB/UNKNOWN 系统切分，边界语料 18 例）；②会话注入边界 OmrInferenceSession + 重叠窗口平均合并 OmrOutputMerger/OmrClassMap；③连通域与符头归属；④小节划分与音高换算；⑤去倾斜与取消/超时；⑥符头空心/实心、符干配对与基础时值；⑦符号分类（Kotlin RBF-SVC 与 4 个真实 GSVM 权重，256 例与 sklearn 一致）；⑧休止符候选与 rests/rests_above8 两阶段；⑨附点与全/二分休止符；⑩调号与临时记号落位；⑪临时记号作用域；⑫整页管线 OmrPageRecognizer；⑬真实 ONNX 端到端（新增独立纯 JVM 验证模块 tools/omr-onnx 与 OnnxRuntimeOmrSession，uint8 NHWC 张量搬运；core 仍零平台依赖；与 Python onnxruntime 1.32.0 参考的 argmax 计数和抽样概率逐值一致；真实页 lagrima-p1 用时 123181 ms、4 个五线谱系统、75 个音符候选（74 定位）、20 小节；sor-op60-real 用时 107587 ms、3 个五线谱系统、147 个音符候选（141 定位）、21 小节）。已知质量不足：真实页符号分类仍差（lagrima 未识别出谱号、sor 三个谱号被判 F_CLEF）、微小连通域误作符头、时值大量 UNKNOWN；尚未做 20 页准确率。按作者新版 v1.3/手册 v1.2：T-0507B 已删除、TAB 不识别不采用，已移除 core/omr 的 TAB 识别与交叉校验代码；本卡范围改为「预处理、引擎接入、五线谱识别、指法标记识别」，尚未完成指法圈号识别、iOS/Android onnxruntime 适配器、去倾斜接入默认链、三关。第 14 批：圈号指法识别 OmrFingeringDetector（commonMain，Otsu 二值化 + 8 邻接连通域 + 近方形空心环筛选 + 空洞内数字等比缩放到 5×7 网格与 1–4 点阵模板软 IoU；结果含 finger/center/radius/confidence/bbox/systemIndex/noteIndex；OmrPageRecognizer 可选注入并在 recognize() 对 modelPage 检测、同系统水平最近挂到 notes 下标；合成 4 测试通过，jvmTest 全仓全绿，compileKotlinIosArm64 通过；真实 4 页均 0 候选只证明不误报，召回率缺真值样本）。第 15 批：去倾斜接入默认识别链（OmrPageRecognizer 默认 deskewer=OmrDeskewer()，先校正再切版；平直页不重采样；OmrPageReading 新增 skewAngleDegrees/deskewApplied，校正时 warnings 说明；deskewer=null 可关闭；新增 3 个管线测试，:core:omr:jvmTest 141 全过、全仓 jvmTest 909 全过、iOS 编译通过）。见 docs/handoff/omr-onnx.md、docs/handoff/route-alignment.md、docs/handoff/omr-fingering.md、docs/handoff/omr-deskew.md。第 16 批：T-0008 语料暴露的版面/小节修复——LayoutConfig 默认 minLineSpanFraction 0.30→0.15、gapToleranceFraction 1/60→1/40、新增 maxLineThicknessHeightFraction=0.02 与 extentTolerancePitches=4（行尾短系统、放大后厚谱线、断口桥接、短横线不并入谱线组）；OmrNotatedNote.measureIndex 改为页内连续小节号（跨五线谱系统累加）；新增 3 个版面测试、更新 1 个小节号测试，:core:omr:jvmTest 144 全过，真实页 fixtures 期望不变。T-0008 工具侧显式加 OmrShapeExtractor(minArea=4,minMeanProbability=0.5)（仅 p08 单点验证）。仍缺调号识别、符头去噪全量验证、时值标定、老教材 5/6 线误判、小节线检出、平台适配器与三关。；第 17 批：LayoutDetector 修复退化页页边线并入五线谱（groupLines 对前两条线间距估算失真导致 5 线+页边线=6 线→误判 TAB→整页涂白，oldbook 8 页曾全空）；分组后按组内中位线距拆分异常大间隔（splitOutlierGaps），新增测试 farFullWidthBorderLineDoesNotTurnNotationIntoTab；并给 tools/omr-corpus 增加 mask 子命令（去倾斜+切版+TAB 涂白）与 homr 子命令（P1 接入验证）。重跑 20 页 Kotlin 链 F1=0.360（旧 0.340），oldbook 不再输出空。 2026-12-15：同图 OSMD 语料（修正 OSMD 8vb 排版后）Kotlin 基线 clear 10 页 F1=0.003、退化 10 页 0.037、合计 0.018、小节级 0/139；homr 同图 F1=0.998、小节级 0.993；差距结构性。P2 已移植 homr 词表、EncodedSymbol/SymbolDuration 与通用 ONNX 会话接口/JVM 适配器（对照测试与真实 segnet 前向通过），许可文件落 core/omr/LICENSE-HOMR.md；M2 全部完成：autocrop（3 组合成页字节一致）/resize（灰度+RGB 逐字节一致）/CLAHE（196x137 差 19/26852、真实页差 3/5,208,960，最大差 1）/segnet（480x360 及真实页掩码逐位一致），真实页整链对照脚本 HomrPipelineParityTest；下一步 M3，平台 ONNX 绑定未接。 2026-12-15：homr P2 移植 M3–M5 完成：几何/轮廓/谱表、符头/bar line、staff relations、staff 准备/去透视、transformer encoder/decoder、数字识别、cleanup、system repair、MusicXML 全量；测试 HomrGeometryParityTest/HomrTransformerParityTest/HomrMusicXmlParityTest/HomrFullPipelineParityTest 通过；许可文件与 About 声明待 UI。 2026-12-15 P3 已落数据层：8vb clef 规范化（generateHomrMusicXml normalizeClefOctaves，默认兼容 homr，pipeline 启用标准写法）、每符号/每音符原图 bbox（HomrImageBox，真实页 228/228 音符有框、217/217 发声音符映射回 token）、手写指法候选（OmrFingeringDetector，仅候选不改写自动结果）、OmrPageResult 适配器（ios/app HomrOmrAdapter）、TAB 跳过开关（skipTabSystems）；测试 GuitarOctaveNormalizationTest/HomrOmrAdapterTest/HomrFullPipelineParityTest bbox 断言通过。P3 剩余：校对界面、App 内识别入口、平台 ONNX 绑定/模型随包/许可页、P4 准确率。详见 docs/handoff/omr-homr-p3.md。 P3 真实页乐理校验：5 ERROR(SLUR_PITCH_SAME)、1 WARN(ACCIDENTAL_REDUNDANT)、0 INFO，保留为校对界面问题提示；适配器完成 Score→MusicXML→Score 导出往返测试。 2026-12-15 晚 iOS P3 闭环：iOS ONNX Runtime 1.20.0 cinterop 适配器与 homr 模型随包构建；App 内新增「识别导入」（图片/PDF、PDF 页翻页、后台进度/60 秒超时/取消）、校对页（原图 bbox 双向定位、乐理问题列表、SLUR_PITCH_SAME 转延音线、确认保留、未处理 ERROR 阻止保存）、保存到曲库并打开、关于与许可页。模拟器实测清晰 2203x949 页 6.6 s、真实扫描页 15.6 s；:core:omr:jvmTest、:ios:app:jvmTest、:tools:omr-corpus:test 全绿，iosArm64 框架链接通过。剩余：Android 外壳与 ORT 绑定、逐音音高/时值编辑、真机签名。详见 docs/handoff/omr-homr-p3.md §4。 2026-12-15 第 18 批：校对页补逐音音高/时值编辑（ProofreadingEdits.transposeNote / setNoteDuration / durationChoices + NoteEditControls）。音高同时改实音与记谱拼写、保留谱号八度位移，按当前调号选升降号，并用 ScoreSemantics.resolveAccidentals 反复归一化本小节临时记号（补必要记号、去多余记号）；时值支持 1/32–全音符与附点，同和弦成员同改、同声部后续事件平移，重算小节长度与后续 start_tick（改回拍号长度可消除 MEASURE_DURATION_MISMATCH）；选中项不随 model 替换丢失，编辑后清 savedScoreId。ProofreadingFlowTest 新增 5（共 8）通过；:ios:app:compileKotlinIosArm64、:android:androidApp:assembleDebug 通过。Pixel Tablet 模拟器实测 render-page-1 64 音/0 错/14437 ms：C4→C#4 后保存的 MusicXML 首音 alter=1 + sharp；1/4→附点1/4 触发 2160 vs 1920 的 MEASURE_DURATION_MISMATCH 并禁用保存，退回后清零可保存并打开曲谱。见 docs/handoff/omr-proofreading-edits.md。 2026-12-15 第 19 批：吉他省写 8vb 规则落进 HomrPipeline（assumeGuitarOctaveClef 默认 false，iOS/Android 识别入口显式开启、CLI 用 --guitar-8vb；仅在 normalizeClefOctaves 生成标准 MusicXML 时生效）：未带八度记号的普通 G2 生成为显式 8vb 并保持书写音高，显式 8vb/8va 不重复位移；core 默认关闭以避免误伤 20 页语料中本就没有 8vb 的 p20。GuitarOctaveNormalizationTest 新增普通 G2 与关闭开关对照 2 用例通过；真实扫描页 doc01 p0033（2173×3071、8 系统、217 音符）用 --guitar-8vb 重跑首音书写 C5 输出 soundingMidi=60（修复前相当于 72），与 homr token LCS/bbox 对照继续通过。见 docs/handoff/omr-homr-p3.md §1.7。 |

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
| 🟡 进行中 | T-0008 | A6 | 五线谱识别准确率初测（20 页自建样本，清晰谱与老教材各半） | — | 准确率初值 + 结论 |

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
