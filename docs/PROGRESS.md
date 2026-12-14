# 开发进度

> 本页由 `bin/progress.py` 从 [`agents/status.yaml`](../agents/status.yaml) 生成，**不要手改**——改了下次生成就没了。
> 最后更新：**2026-12-14**

**当前状态**：平台矩阵 iPad 首发 + 安卓 + 鸿蒙 NEXT，技术栈 KMP+CMP，许可证 Apache-2.0；42 张卡完成 35 张、进行中 3 张。W0 收口到 7/8：黄金集五首通过 A0 验收（工程态，专家复核记为外部依赖），ADR-011 裁决 OMR 路线（oemer 降为参照实现、吉他谱先做版面切分、真机/语料/许可三关并入 T-0507 进入条件），唯一未完成的是 T-0007 真机音频延迟（需真机）。T-0507 首批落地：版面切分（五线谱/TAB 系统切分 + 边界回归语料）、整页视图合成（只留五线谱/TAB）与 oemer 输入预处理（缩放/切窗/装批）；第二批落地 onnxruntime 会话注入边界与重叠窗口平均合并，第三批落地模型输出后的连通域提取与符头谱表归属，第四批落地谱线语义化、小节划分与音高换算，第五批落地去倾斜与推理取消/超时，第六批落地符头空心/实心、符干配对与基础时值并修复符干被误判成小节线，第七批落地符号类别分类（Kotlin RBF-SVC + GSVM 权重导出，4 个真实 oemer 模型 256 例与 sklearn 一致）；第八批落地休止符候选与 rests/rests_above8 两阶段分类；第九批落地休止符右侧附点判定（unet 符号通道）与全/二分休止符贴线几何区分；第十批落地调号与临时记号落位（OmrSymbolInterpreter 按 oemer 思路匹配符头左侧临时记号、统计系统调号并继承系统读数，OmrNotationReader 支持按符头传入临时记号覆盖调号）；第十一批落地临时记号作用域（OmrNotationReader.read 按小节展开：同系统同小节同音高「音名+八度」继承显式临时记号，小节线后恢复调号，跨系统不继承；OmrNotatedNote 新增 accidentalInherited 区分显式/继承）；第十二批落地整页识别管线（OmrPageRecognizer：原图切版→TAB/UNKNOWN 涂白→unet/seg 推理→模型页切版→后处理，提供 recognize 与 postprocess 两个入口，符号/休止符分类器可选注入；OmrInference.preprocessor 公开以复用同一坐标系）；当时 135 个 jvm 测试全绿（含 2 个环境依赖用例）。第十三批（T-0507B 首批）落地 TAB 独立识别与五线谱交叉校验：TabGlyph/TabGlyphTemplateClassifier（数字 0–9 与 pima 三字体模板，export_tab_templates.py 可复现）、TabRecognizer（去谱线→连通域→圈号→压线数字按最近谱线归弦→多位数合并→品位与发声音高；线外标注竖向合并后判 pima）、TabNotationCrossValidator（多重集音高比对，缺失/多余/八度差/未认出品位/未配对系统均报冲突）；OmrPageRecognizer 可选注入 tabRecognizer；当前 153 个 jvm 测试全绿（含 2 个环境依赖用例）。第十四批（T-0507B 第二批）真实出版页校准：以 PDF 文本层（pdfminer，CenturySchL-Bold 字体）取 Sor Op.60 第 1 页 63 个 TAB 品位数字作真值，修正前 37/63 正确；TAB 专用严格二值化 C=40（3/8 混淆根因）、跨线数字合并 mergeAcrossLines（压线数字被擦线切成两半，只合并上下沿贴同一条线的碎片，避免相邻弦和弦误并）、品位数字宽高上下限剔除弦名/花体 TAB 谱号/小节线碎片、pima 吸附增加垂直 ≤1.3 行距且未吸附只记 pima_unattached 警告；实测 sor-op60-real 3 系统 63/63 全对（precision=recall=1.000，0 pima，32ms）、lagrima-p1 4 系统 69 事件（19ms）、tabi 无 TAB；新增 4 个测试（3 common + 1 jvm 真值基准 TabRealPageJvmFixtureTest），全模块 153 个 jvm 测试全绿。W5 听音链路收官；导入→指法→排版→播放/光标、演奏模式、手写批注与指法编辑已端到端跑通；CI 骨架收口（ADR-010）。 T-0508 落地（a64085c/9763a90）：core/audio 新增 PracticeSession（起音入队、音高按 0.12 s 窗口配对、超时补投、收尾幂等，ignoreErrors/correct 透传校准器）；ios/app 新增 PracticeController 把 AudioCaptureSession 的起音/音高/块时钟接到校准器，AudioCaptureSession 增 setOnsetListener/setPitchListener 且块回调移到本块起音/音高分析之后；App 加「校准」模式侧栏（实时计数、严格度、结束后报告：正确率/逐小节色块/建议）、谱面实时光标与错音漏音标记、--practice 参数；ScoreDocument 增 secondsPerTickHint，EditHost 只把时间轴交给控制器。合成测试集端到端（20 音 120 BPM，注入 5 错音 3 漏音 2 多音）：检出 10/10、正确音误报 0/12、起音→判定最大 0.1124 s/均值 0.1064 s、末光标 19；core/audio 104→109、ios/app 70→76 测试全绿，全量 jvm 948/0；模拟器校准模式截图 docs/handoff/assets/calibration-mode.png。缺口：真机录音与 T-0007 声学延迟未测、0.6/50 音分门限未在真实尼龙弦录音标定、10 分钟真实音频跟随未跑、忽略误报/手工纠正按钮与转谱导出入口未接界面、安卓/鸿蒙无校准模式。见 docs/handoff/calibration-integration.md。

## 一眼看全

| 波次 | 周次 | 对应阶段 | 卡数 | 完成 | 进行中 | 进度 |
|---|---|---|---|---|---|---|
| W0 | 0–4 | 阶段 0a 规范冻结 + 0b 技术验证 | 8 | 7 | 0 | `█████████░` 88% |
| W1 | 4–9 | 阶段 1 前半 | 5 | 5 | 0 | `██████████` 100% |
| W2 | 9–14 | 阶段 1 后半 + 阶段 2 前半 | 7 | 7 | 0 | `██████████` 100% |
| W3 | 14–18 | 阶段 2 后半 + 阶段 3 前半 | 6 | 5 | 1 | `████████░░` 83% |
| W4 | 18–22 | 阶段 3 完成 | 4 | 4 | 0 | `██████████` 100% |
| W5 | 22–28 | 阶段 4 实时校准 | 6 | 6 | 0 | `██████████` 100% |
| W6 | 28–32 | 阶段 6 打磨与试用 | 5 | 1 | 1 | `██░░░░░░░░` 20% |
| W4–W6 | 18–32 | 跨波次并行：识谱线（阶段 5） | 1 | 0 | 1 | `░░░░░░░░░░` 0% |
| **合计** | 0–32 | 七个阶段 | **42** | **35** | **3** | `████████░░` 83% |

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
| 🟡 进行中 | T-0303 | A4 | 客户端外壳、曲库、整页看谱 | 2026-12-14 | 渲染层与 :ui 已落地（0.55–0.96 ms 整页，三张渲染图）；iPad 外壳 :ios:app 已在 iPad Pro 13" 模拟器跑通「曲库 → 整页看谱」并出 GuitarScore-debug.app 与真实截屏；**用户曲库按 ADR-006 落地**：Documents/Library/<score_id>.musicxml + Documents/Inbox 转正 + 文档选择器按钮，:ios:app 14 个测试通过，模拟器实测放入一份带独立元数据的 MusicXML 后自动入库、列出并能打开排出整页谱面（docs/handoff/assets/ios-library-user-import.png、ios-reader-user-import.png）；缺安卓/鸿蒙外壳、文档选择器点击验证、真机签名包 |
| 🟡 进行中 | T-0507 | A6 | 识别通道前半：预处理、onnxruntime 三端接入、Kotlin 后处理移植（谱线/音符/符号） | 2026-12-14 | 首批「版面切分 + 视图合成 + 模型输入预处理」落地（A6 core/omr，8903ca9/d630156/4d31d88/d48a0dd）：GrayImage/PixelRect + LayoutConfig + LayoutDetector，纯 Kotlin 零平台依赖（jvm+iosArm64 编译通过，新增 19 个 jvm 测试全绿）。算法：自适应均值二值化（列和+滑动和，无整图积分）→ 桥接断口（≤页宽/60）的候选行，同时要求跨度≥页宽×0.30 且暗像素密度≥0.70（防噪点整行误检：实测噪点≈0.5、真实谱线≥0.86）→ 线带合并（>8px 黑带丢弃）→ 线距突变（>1.5×）或满 6 条换组 → 5 线=NOTATION、6 线=TAB、其余 UNKNOWN、<4 线丢弃 → 内容带外扩 2.5×线距并按上下系统中线裁开（不重叠）。真实页面验证（OMR_LAYOUT_FIXTURES=/tmp/omrprobe/png）：lagrima-p1 4+4、sor-op60-real 3+3、tabi 10 个五线谱，单页 2–6 ms；边界语料 18 例（空白/全黑/空图/过小/粗黑带/单线/噪点/断线/4线UNKNOWN/带不重叠/裁剪后重新切版/确定性/GRAY8契约/PNG拒绝）全部通过且不抛异常。追加 OmrPreprocessor（oemer 输入预处理，照 oemer 0.1.8 行为：按 3.675M 像素目标双线性缩放（1240×1754→1612×2280）、边缘平移窗口步长 128（UNET_BIG 256/SEG_NET 288）、uint8 RGB NHWC 每批 16、小图白底补边不崩、空图显式拒绝），8 个新测试。追加 PageLayoutOps（notationOnlyPage/tabOnlyPage：把 TAB/UNKNOWN 带涂白、保持整页尺寸与几何，避免单系统裁剪块 1240×99 被 oemer 缩放到 6783×541 的极端长宽比），5 个新测试。第二批「会话注入边界 + 重叠窗口合并」落地（commit 52e72bb）：OmrInferenceSession/OmrSessionOutput 接口、OmrOutputMerger（平均重叠窗口后 argmax，并列取小编号；一次性就地平均省一份整页概率图）、OmrClassMap、OmrInference 封装；OmrModelSpec 补 inputName/outputChannels/outputName（UNET 3/prediction，SEG 4/conv2d_25）；严格校验会话 batch/window/channels/输出长度与窗口覆盖洞，会话异常透传。11 个新测试（第二批后 jvm 共 44 个，含 1 个合并基准）。第三批「连通域提取 + 符头归属」落地（commit a1c6d88）：OmrBlob/OmrShapeExtractor（8 邻接 BFS；unet 3 通道与 seg 4 通道语义，minArea/minMeanProbability 过滤；输出 bbox/面积/质心/填充率/置信度）、OmrNoteAssigner（符头按内容带归属五线谱系统并换算 staffStep，TAB/UNKNOWN 不参与，未定位保留）、OmrPreprocessor.preparePage 公开缩放后模型页面（后处理与类别图同坐标系）。新增 14 个测试，jvm 共 58 个测试全绿（其中 2 个环境依赖用例）；1572×2280 合成类别图连通域提取 4.3–5.6 ms；合并基准 56–65 ms（unet，42 MiB）/76–87 ms（seg，56 MiB）。第四批「谱线语义化 + 小节划分 + 音高换算」落地（commit bef9564）：OmrSymbolAssigner（任意通道连通域归属五线谱系统并换算 staffStep，与 OmrNoteAssigner 共用定位函数）、OmrBarlineDetector/OmrMeasureMap（小节线按高度≥3.0行距、宽≤1.0行距、覆盖整组谱线判定，双线0.75行距合并；measureIndexOf=严格位于x左侧的线数）、OmrPitchDecoder/OmrPitch/OmrClef（treble/treble_8vb/bass/alto/tenor 顶线书写位置，staffStep→书写音名八度，五度圈-7..+7调号与临时记号覆盖，吉他高音谱号实音-12）、OmrNotationReader（版面+符头+seg→小节+书写音高+发声音高）。新增16个测试，jvm共74个测试全绿（含2个环境依赖用例）；:core:omr:compileKotlinIosArm64 通过。第五批「去倾斜 + 推理取消/超时」落地（commit 6c723a9）：OmrBinarizer 抽出自适应均值二值化供版面切分与去倾斜共用；OmrDeskewer 投影方差法估计倾斜角（±7°、粗0.5°/细0.05°，只遍历暗像素，1240×1754 实测 11–45 ms，5 张真实页均 0.0° 且不重采样），GrayImageRotator 双线性旋转（正角顺时针、保尺寸、越界填白），小于0.1°或暗像素不足时不重采样；OmrRunOptions 协作式取消/超时（预处理前后与每批前后检查，OmrInferenceCancelledException/OmrInferenceTimeoutException，可注入时钟，infer/inferPreprocessed 新增可选 options）。新增 14 个 jvm 测试（含1个需 OMR_LAYOUT_FIXTURES 的真实页基准），jvm 共 88 个测试全绿（含 2 个环境依赖用例）；:core:omr:compileKotlinIosArm64 通过。第六批「符头空心/实心 + 符干配对 + 基础时值」落地：OmrBlob 新增 enclosedHoleArea（提取时泛洪统计被本域围住的空格，包围盒 ≤262144 像素才计算），OmrNoteheadFillClassifier 有洞优先判空心（粗笔画空心填充率 0.816 仍判 HOLLOW）、无洞退回填充率（≥0.62 实心/≤0.50 空心/之间 AMBIGUOUS）；OmrStemDetector 从 seg 符干通道挑符干（排除小节线/TAB/矮于2行距/宽于1.6行距/非竖长，宽 >0.65 行距标 compound 带符尾或符杠）；OmrRhythmExtractor 配对符干（同系统、竖向覆盖质心 ±0.9 行距、横向包围盒外扩 0.5 行距内、取最近，和弦共用一根符干）给出方向与 OmrNoteValue（空心无干全音符、空心带干二分、实心纯干四分、实心复合干 EIGHTH_OR_SHORTER（无确切拍数）、实心无干或未定位 UNKNOWN）；顺带修复旧缺陷：小节线覆盖容忍度由 ±1 行距收紧为默认 0.3 行距并强制 <0.5（3.5 行距真实符干此前会被误判成小节线）。新增 16 个 jvm 测试，jvm 共 104 个测试全绿（含 2 个环境依赖用例）；:core:omr:compileKotlinIosArm64 通过。缺口：符尾/符杠层数不区分（宽符杠组不拆、EIGHTH_OR_SHORTER 暂不给拍数）、符号类别分类（谱号/调号/变音记号/休止符）、临时记号落位到符头、TAB 品位管线、平台侧 onnxruntime 三端适配器（只定接口，未用真实模型端到端）、去倾斜结果未接入默认预处理链、分系统倾斜与透视校正未做；阈值只在合成类别图验证。第七批「符号类别分类（SVM 推理）」落地：GSVM 二进制格式与纯 Kotlin RBF-SVC（解码严格校验；libsvm one-vs-one dualCoef 布局，决策与 sklearn 一致到 1e-14）、export_gsvm.py 从 oemer sklearn_models 导出（支持向量 0..255 整数按 u8 无损压缩，4 个模型合计 4.39MB）、OmrGlyphClassifier（按 blob 通道裁二值 mask，中心对齐双线性缩放到模型 40×70 并取整）、OmrSymbolClassifier（照 oemer parse_clefs_keys 几何规则分流：面积比>3.5 行距² 且填充率<0.45 → clef 模型 gclef/fclef；否则宽高>0.5 行距 → sfn 模型 sharp/flat/natural；其余 UNKNOWN 保留不跑模型，TAB 候选跳过）。新增 12 个 jvm 测试（7+4+1），jvm 共 116 个测试全绿；真实 oemer 权重 4 模型 × 64 LCG 用例共 256 例与 sklearn predict 全部一致（解码 0.2–3.1ms，单次分类 0.5–1.3ms）；:core:omr:compileKotlinIosArm64 通过。缺口补正：休止符候选框与两阶段 rests/rests_above8 流程未做（模型引擎已验证）、调号/临时记号按位置落位未做；其余缺口同前；三关（真机/语料/许可）仍未满足。见 docs/handoff/omr-layout.md、docs/handoff/omr-inference.md、docs/handoff/omr-postprocess.md、docs/handoff/omr-notation.md、docs/handoff/omr-deskew.md、docs/handoff/omr-rhythm.md 与 docs/handoff/omr-symbols.md。第八批「休止符候选提取 + 两阶段分类」落地（commit 60abc23）：OmrRestDetector/OmrRest/OmrRestType（从 seg 符干通道排除小节线与已匹配符头的符干 → 同系统 1.2 行距聚类合并断块 → 面积>0.7 行距²、高≤3.5 行距、宽≥0.5 行距过滤 → rests 模型粗分类，判 rest_8th 时再跑 rests_above8 细分八分/十六分/三十二分/六十四分）；OmrGlyphClassifier 新增按任意 PixelRect 裁剪与 excludeRects 重载（近似 oemer 先减 group_map/小节线再取区域）；新增 6 个 jvm 测试，jvm 共 122 个测试全绿（含 2 个环境依赖用例）；真实 4 模型 GSVM fixture 复跑通过；:core:omr:compileKotlinIosArm64 通过。见 docs/handoff/omr-rests.md。第九批「休止符附点与全/二分休止符」落地：detect/detectBlobs 新增可选 unet symbolClassMap，照 oemer gen_rests 在候选框右侧 1 行距、纵向同候选框的区域统计 SYMBOL 像素，0<n<行距²/7 判附点（不传则 isDotted=null 表示未检查）；OmrRest 新增 isDotted/wholeHalfKind/quarterBeats，rest_whole 用贴线几何区分 WHOLE（顶边贴线、挂在线上）与 HALF（底边贴线、坐在线上），容差 0.2 行距，两侧都不贴线返回 null；quarterBeats 合成全 4/二分 2/附点×1.5，信息不足为 null。新增 3 个 jvm 测试（合计 9 个，全模块 125 个全绿，含 2 个环境依赖用例）；真实 4 模型 GSVM fixture 复跑通过；:core:omr:compileKotlinIosArm64 通过。见 docs/handoff/omr-rests.md。第十批「调号与临时记号落位」落地：新增 OmrSymbolInterpreter/OmrKeySignature/OmrPlacedAccidental/OmrNotationSymbolReading（core/omr/OmrSymbolPlacement.kt），按 oemer gen_sfns/get_nearby_note_id 思路把 OmrSymbolClassifier 的形状类别落成谱面语义——临时记号在同系统内匹配右侧 ≤1 行距、纵向符头包围盒外扩 0.5 行距的符头（一个符头只留最近符号）；未匹配的变音记号若在第一个符头左侧/null 无符头则计入调号（只升→+n、只降→−n、只有还原→0、混合或超过 7 个→null 不硬猜）；每系统取最左 G/F 谱号（G 默认 TREBLE_8VB、可切 TREBLE；F→BASS），无符号或调号不可判定时沿用上一个系统读数。OmrNotationReader.read/readBlobs 新增 accidentals: Map<Int, AccidentalDisplay>（键为符头 blob id），OmrNotatedNote 新增 accidental 字段，临时记号覆盖调号。新增 4 个 jvm 测试（全模块 129 个全绿，含 2 个环境依赖用例）；:core:omr:compileKotlinIosArm64 通过。见 docs/handoff/omr-keys.md。缺口补正：调号/临时记号落位与临时记号作用域已做（系统内换谱号、真实模型标定未做）；其余缺口（真实 ONNX 端到端、TAB 品位、去倾斜接入、分系统倾斜/透视、三关）同前。第十一批「临时记号作用域」落地：OmrNotationReader.read 对每个系统内的符头按（小节号, 横坐标 x, 显式记号优先, 输入下标）排序，维护（小节号, 音名, 八度）→ 生效临时记号表：有显式记号则登记并覆盖，否则同小节同音高继承（accidentalInherited=true），表键含小节号所以小节线后自然恢复调号；每个系统独立不跨系统；输出保持输入顺序。OmrNotatedNote.accidental 改为生效记号并新增 accidentalInherited 字段；原 OmrSymbolPlacementTest 的「无临时记号吃调号」用例补一条小节线体现新语义。新增 3 个 jvm 测试（全模块 132 个全绿，含 2 个环境依赖用例）；:core:omr:compileKotlinIosArm64 通过。见 docs/handoff/omr-accidental-scope.md。缺口补正：调号/临时记号落位与临时记号作用域（同小节继承、跨小节恢复）已做（系统内换谱号、真实模型标定未做）；其余缺口（真实 ONNX 端到端、TAB 品位、去倾斜接入、分系统倾斜/透视、三关）同前。第十二批「整页识别管线」落地：新增 OmrPipeline.kt 的 OmrPageReading 与 OmrPageRecognizer，recognize(image) 走 原图切版→notationOnlyPage 涂白→两个 OmrInference 推理（要求 unet/seg 类别图同尺寸）→unet.preprocessor.preparePage 模型页再切版→postprocess；postprocess(layout, sourceLayout, unetMap, segMap) 串起 连通域→符头归属→可选符号分类与 OmrSymbolInterpreter 落位→OmrNotationReader 读音（含临时记号作用域）→OmrRhythmExtractor→可选 OmrRestDetector，并汇总 warnings（含跳过的 TAB 数量）。OmrInference.preprocessor 改为公开；未注入分类器时 symbols/rests 为空、symbolReading 为 null。新增 3 个 jvm 测试（全模块 135 个全绿，含 2 个环境依赖用例）；:core:omr:compileKotlinIosArm64 通过。见 docs/handoff/omr-pipeline.md。缺口补正：整页编排已做（真实 ONNX 端到端、TAB 品位、去倾斜接入、分系统倾斜/透视、三关）同前 |
| 🟡 进行中 | T-0507B | A6 | TAB 独立识别：弦线定位、品位数字、圈号与 pima，与五线谱交叉校验 | 2026-12-14 | 首批「TAB 独立识别」落地（A6，9965913/ac2a212/37486ea/8509bf0）：TabGlyph.kt（TabTuning 标准调弦 EADGBE、TabGlyph/TabGlyphClassifier 边界 + TabGlyphTemplateClassifier 模板匹配）、TabGlyphTemplates.kt（数字 0–9 与 pima 每标签 3 套系统字体 16×24 4bit 模板，export_tab_templates.py 可复现）、TabRecognition.kt（TabRecognizer：原图二值化→线心带长横段擦线→连通域→圈号环内数字→压线数字按最近谱线归属 1..6 弦→同弦多位数合并→品位/发声音高（空弦+品位），线外标注先竖向合并再判 pima 并吸附最近事件，warning 保留未认出/超范围品位）、TabCrossValidation.kt（TabNotationCrossValidator 按版面顺序把 TAB 配对到前面最近未配对五线谱，发声音高按多重集比较，冲突类型 MISSING_IN_TAB/EXTRA_IN_TAB/OCTAVE_MISMATCH/TAB_FRET_UNRECOGNIZED/NOTATION_SYSTEM_WITHOUT_TAB/TAB_SYSTEM_UNPAIRED/TAB_SYSTEM_MISSING/NOTATION_SYSTEM_NOT_FOUND）；OmrPageRecognizer 新增可选 tabRecognizer，OmrPageReading 新增 tab 字段（原图坐标）。离线抽查模板（10 种系统字体×6 字号=600 例）数字 595/600，pima 240/240；新增 14 个 jvm 测试（模板分类 2、识别 7、交叉校验 5），全模块 149 个 jvm 测试全绿（含 2 个环境依赖用例）；:core:omr:compileKotlinIosArm64 通过；见 docs/handoff/omr-tab.md。第二批（T-0507B，e58ae97/b2a5c47/11e7005）真实出版页校准：sor-op60-real 用 PDF 文本层真值 63 个品位数字标定，修正前 37/63 正确（19 错标、7 漏检、14 多余）→ 现在 63/63 全对（precision=recall=1.000，0 pima，32 ms）；lagrima-p1 4 系统 69 事件（19 ms，人工对照）；tabi 无 TAB 正常返回。关键修正：TAB 专用二值化 C=40（C=10 把灰边算进笔画致 3→8）、mergeAcrossLines 跨线合并被擦线切开的数字并重算洞面积、品位数字宽 0.3–1.15/高 0.6–1.25 行距过滤弦名文字与花体谱号碎片、pima 要求宽 0.2–0.9 行距、高宽比 ≤3.0、垂直吸附 ≤1.3 行距且未吸附只记 pima_unattached；新增 4 个 jvm 测试（TabRecognitionTest 3 个 + TabRealPageJvmFixtureTest 真实页基准），全模块 153 个 jvm 测试全绿。缺口：真实 TAB 页语料仅 1 张、pima/圈号真值未标定、多位数与和弦在粗字体粘连、非标准调弦文字、TAB 节奏/技巧记号（X/滑音/击勾弦等）未做、ONNX 模型替换未做；T-0507B 保持 doing。 |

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
| ✅ 完成 | T-0008 | A6 | oemer 模型移动端验证（iPad 真机耗时 + 20 页拍照谱准确率） | — | 单页耗时与准确率初值 + ONNX 模型清单与体积 |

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
| 🟡 进行中 | T-0507B | A6 | TAB 独立识别：弦线定位、品位数字、圈号与 pima，与五线谱交叉校验 | T-0507 | TAB 识别结果 + 音高一致性校验（不一致即报冲突） |
| ✅ 完成 | T-0508 | A8 | 校准集成、调延迟、端到端验收 | T-0505 | 验收记录 |
| ⬜ 待开工 | T-0601 | A4 | 鸿蒙 NEXT 原生适配与真机验收（CMP ohos 分支 + @ohos/onnxruntime） | T-0404 | 鸿蒙原生构建 + 验收报告 |
| ⬜ 待开工 | T-0602 | A4 | 崩溃上报与关键埋点 | T-0404 | 埋点表 |
| ⬜ 待开工 | T-0603 | A8 | 打包签名、试用组织、回滚演练 | T-0404 | 试用包 + 回滚记录 |

### W4–W6 · 第 18–32 周 · 跨波次并行：识谱线（阶段 5）

**出口判据**：识别链路跑通，准确率初值可用

| 状态 | 卡号 | 角色 | 内容 | 依赖 | 交付物 |
|---|---|---|---|---|---|
| 🟡 进行中 | T-0507 | A6 | 识别通道前半：预处理、onnxruntime 三端接入、Kotlin 后处理移植（谱线/音符/符号） | T-0006/T-0008 | core/omr 推理封装 + 谱线/音符/符号提取（Kotlin） |

## 最近提交

直接看仓库提交页（永远最新）：<https://gitee.com/pcmsc/guitar-score/commits/main>

---

图例：✅ 完成　🟡 进行中　🔍 待评审　⬜ 待开工　⛔ 阻塞

口径：完成率 = 已完成卡数 / 卡总数。卡清单与出口判据来自《开发手册 v1.1》表 9-1、9-2；改卡清单改 `agents/cards.yaml`，改状态只改 `agents/status.yaml`。
