# homr 端上推理移植 P2（T-0008 / T-0507）

> 角色 A6 · 2026-12-15 开始 · 作者已接受「主体 Apache-2.0 + 从 homr 移植部分保持 AGPL-3.0 并写声明」，
> 批准 P2 开始。目标：把 homr 1.0.0 的推理链移植进 KMP，在 iPad/Android 上后台识别单页，
> 不依赖外部 Python 进程；目标单页 ≤60 秒（平板实测校准），不阻塞看谱，可取消/失败降级。

## 1. 先看现成移植（事实，避免重造轮子）

| 项目 | 形态 | 许可 | 覆盖 | 结论 |
|---|---|---|---|---|
| homr 1.0.0（上游） | Python + 6 个 ONNX（segnet、encoder、decoder、staff_relations ×2、numbers） | AGPL-3.0 + app permission；权重 CC BY-SA 4.0 | 完整管线，我们 P0/P1 的参考 | **唯一权威参考**；数字/行为以它为准 |
| [Andromr](https://github.com/aicelen/Andromr) | Android APK，Kivy UI + **Java 推理**（encoder/segnet 走 LiteRT，decoder 走 onnxruntime Android）；`java/Staff2Score.java`、`java/LiteRTModel.java` 等 | AGPL-3.0 | 旧版 homr 的 encoder/decoder 推理，未覆盖 staff detection/relations/去透视等整页管线 | 可参考 Android 端 ORT/LiteRT 的调用方式；模型版本与输入接口需对照 homr 1.0.0 重核，不能直接当完整后端 |
| [homr-rs](https://github.com/pzfreo/homr-rs) | Rust/WASM 移植（实验性，README 明说 AI 写成、不保证正确）；自带简化 ONNX 执行器，支持 509/465 版 encoder、segnet、页/谱表处理、MusicXML | AGPL-3.0 | 自称 pipeline/encoder/decoder 已移植，但模型编号与我们用的 617 不同，未提 staff_relations/numbers | 可作算法对照，**不直接引入**（版本不一致 + 实验性 + KMP 跨平台集成成本） |

计划不改：按 homr 1.0.0 的代码逐模块移植到 Kotlin；Andromr 只作 Android 端接线参考，homr-rs 只作
算法对照。这样与 P0/P1 的数字、模型文件、行为一一对应。

## 2. 模块边界与许可

- 派生代码集中放 `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/homr/`（同模块内独立包），
  每个文件写 `SPDX-License-Identifier: AGPL-3.0-or-later` + app permission 说明；目录级许可/声明：
  `core/omr/LICENSE-HOMR.md`、`core/omr/LICENSE-AGPL-3.0.txt`。
- 非派生代码（现有 `core/omr`、App、平台适配）继续 Apache-2.0；独立模块只通过接口使用 homr 派生代码。
- 模型：官方 6 个 ONNX（CC BY-SA 4.0，未修改）不进 git；SHA-256 清单在
  `docs/handoff/omr-engine-benchmark.md` §1.1。About/许可页声明由 A4/UI 落地前需在任务卡里挂上。
- 平台适配（ONNX Runtime 的 Android/iOS 绑定）不能进 `core/omr`（core 零平台依赖）；先在
  `tools/omr-corpus`（A6）做 JVM 对照验证，Android/iOS 侧另提需求单。

## 3. 移植顺序（每步都要有与 Python 参考的对照）

| 步骤 | 模块（homr 1.0.0） | Kotlin 落点 | 对照/验收 |
|---|---|---|---|
| M1 | `transformer/vocabulary.py` 词表 | `HomrVocabulary.kt` | **已完成**：六张词表（285/7/5/96/17/72 项）逐项与 Python `Vocabulary()` 一致，`HomrVocabularyParityTest` 通过（482 项 fixture） |
| M1b | 通用张量/会话接口 | `homr/HomrOnnx.kt` | **已完成**：f32/f16/i64、具名多输入多输出/Cache；JVM 适配器 `tools/omr-corpus/HomrOnnxRuntime.kt` 已用 segnet 真实模型前向通过（`HomrOnnxRuntimeTest`） |
| M2 | `autocrop.py`、`resize.py`、`color_adjust.py`、`segmentation/inference_segnet.py` | `homr/HomrAutocrop.kt`、`HomrPreprocess.kt`、`HomrSegnet.kt` | **已完成**：三段预处理 + 真实页整链对照通过。详见 §5 |
| M3 | `staff_detection.py`、`staff_dewarping.py`、`staff_regions.py`、`staff_relations.py`、`bounding_boxes.py`、`note_detection.py` | `homr/HomrStaff*.kt` | staff 数量/中心/系统分组/谱表图像逐页对照 |
| M4 | `transformer/staff2score.py`、`encoder_inference.py`、`decoder_inference.py` | `homr/HomrTransformer.kt` | 同一 staff 图像：encoder context、每步 6 个 token + 坐标一致（先 argmax token，再浮点误差表） |
| M5 | 序列清理、`music_xml` 生成/后处理（或映射到内部 Score） | `homr/HomrScoreAssembler.kt` | 与 homr MusicXML/内部 Score 对照；谱号八度、省写临时记号、吉他 8vb 规则 |
| M5a | `transformer/vocabulary.py` 的 `SymbolDuration`/`EncodedSymbol`/kern 解析/articulation/slur 工具 | `homr/HomrSymbols.kt` | **已完成**：`HomrSymbolsTest`（16 组 kern 时值 + 符号操作）与 Python 1.0.0 对照通过 |
| M6 | 平台接入：后台任务、进度、取消、超时、失败降级、原图区域定位 | 平台外壳 + P3 | 模拟器/真机；取消/失败不损坏曲库；≤60 秒/页 |

## 4. 模型 I/O（实测 onnxruntime 1.32.0 CPU，2026-12-15）

| 模型 | 输入 | 输出 |
|---|---|---|
| segnet (`segnet_308...onnx`) | `input` f32 [batch,3,320,320] | `output` f32 [batch,6,320,320] |
| encoder (`encoder...617...onnx`) | `input` f32 [1,1,256,1280] | `output` f32 [1,1280,512] |
| decoder (`decoder...617...onnx`) | `rhythms/pitchs/lifts/articulations/slurs` i64 [1,1]；`context` f32 [1,cache_exists,512]；`cache_len` i64 [1]；`cache_in0..31` f32 [1,8,seq,64] | `out_rhythms` [1,1,285]、`out_pitchs` [1,1,72]、`out_lifts` [1,1,7]、`out_positions` [1,1,5]、`out_articulations` [1,1,96]、`out_slurs` [1,1,17]、`attention` [2]；`cache_out0..31` |
| staff relations (`staff_relations_pdmx2...onnx`) | `crop` f32 [batch,5,96,96] | `logits` f32 [batch,3] |
| staff pieces (`staff_pieces_h1...onnx`) | `crop` f32 [batch,5,40,192]、`features` f32 [batch,5] | `logits` f32 [batch,2] |
| numbers (`numbers_v1.onnx`) | `crops` f32 [batch,1,80,48] | `numerator` [batch,2,11]、`denominator` [batch,7]、`count` [batch,3,11] |

这些 I/O 已写入 `core/omr/.../homr/HomrOnnx.kt` 的 `HomrOnnxModels` 常量；Kotlin/JVM 适配器
`tools/omr-corpus/.../HomrOnnxRuntime.kt` 已用 segnet 真实模型做过一次前向（`HomrOnnxRuntimeTest` 通过）。
注意 segnet 输入布局是 **NCHW**（[batch,3,320,320]），不是 oemer 的 NHWC；encoder 输入是单通道灰图。

## 5. 当前进度（2026-12-15）

- 已落地许可文件：`core/omr/LICENSE-HOMR.md`、`core/omr/LICENSE-AGPL-3.0.txt`。
- 已落地 M1：`homr/HomrVocabulary.kt` + `jvmTest/.../HomrVocabularyParityTest.kt` +
  `jvmTest/resources/homr/vocabulary.tsv`（AGPL 派生 fixture）；`:core:omr:jvmTest` 通过。
- 已落地 M1b：`homr/HomrOnnx.kt`（张量/会话接口 + 六个模型的 I/O 常量）、
  `tools/omr-corpus/.../HomrOnnxRuntime.kt`（JVM ORT 适配器）与 segnet 前向 smoke test。
- 已落地 M5a：`homr/HomrSymbols.kt`（`HomrRational`、`HomrSymbolDuration`、`HomrEncodedSymbol`、
  kern 时值解析、articulation/slur 拆分）与 `HomrSymbolsTest`；`:core:omr:jvmTest` 全绿。
- **M2 已完成（autocrop / resize / CLAHE / segnet，2026-12-15）**：
  - `homr/HomrAutocrop.kt`：按 `autocrop.py` 移植（OpenCV 8U BGR2GRAY 定点系数 9798/19235/3735、
    B 通道主色阈值、7x7 close + 9x9 erode、最大 8 连通域、纸张色度判定、7x7 blur + 5x5 dilate
    去除纸外桌面、凸包填充）。最大轮廓用最大 8 连通域近似（30 个真实页抽样 bbox 与 OpenCV
    `findContours` 最大轮廓全部一致；差分的合成测试里也逐字节一致）。
  - `homr/HomrPreprocess.kt`：`HomrResize`（RGB/灰度都按 Pillow 13.0.0 BICUBIC、22 位定点、
    先横后竖判定）；`HomrGrayscale`；`HomrClahe`（OpenCV 5.1.0 CLAHE）。**OpenCV 5.1 的 CLAHE
    即使宽高能被 8 整除也会补 `8 - w%8` / `8 - h%8` 像素（1920 宽时 tile 宽是 241 不是 240）**，
    已按实测行为实现。
  - `homr/HomrSegnet.kt`：320 窗/step 320、NCHW float32、tile 边缘白底 255、
    `extract_patch` 的左上对齐、按 tile argmax、重叠处平均后按整数截断（复现
    `merge_patches` cast 到 int64）、5 个掩码。
  - 对照（2026-12-15，fixture 均为合成无版权图像）：
    - autocrop：整页原样返回、桌面上的轴对齐纸张（含桌面/纸张边）、旋转 7° 纸+阴影三组，
      与 homr 1.0.0 输出**偏移、尺寸、RGB 字节全部一致**（`HomrAutocropParityTest`）。
    - resize：灰度与 RGB 的上/下采样各两组，与 Pillow 输出**逐字节一致**；`BGR2GRAY` 与
      OpenCV 输出逐字节一致（`HomrPreprocessParityTest`）。
    - CLAHE：196x137 合成页与 OpenCV 输出差 19/26852 像素、最大差 1（JVM 与 OpenCV 编译器在
      exact .5 处的舍入差）；测试门限为差异像素 ≤0.1% 且 maxDiff≤1。
    - segnet 480x360（2x2 瓦片、有重叠）：与 homr 1.0.0 CPU 参考的 5 个掩码**逐位一致**
      （`HomrSegnetParityTest`，需本机模型）。
    - 真实页整链（`HOMR_PIPELINE_REF` 可选测试 `HomrPipelineParityTest`，样本 doc01 p0033，
      2173x3071 扫描页）：autocrop 返回 `(0,0)` 原页；resize 后 1920x2713 RGB **逐字节一致**；
      BGR2GRAY+CLAHE 差 **3/5,208,960 像素、最大差 1**；segnet 掩码**逐位一致**。
  - 测试 fixture：`core/omr/src/jvmTest/resources/homr/preprocess/`、
    `tools/omr-corpus/src/test/resources/homr/`；真实页对照数据只放 `/tmp`，不进仓库。
- **M3 谱表检测（2026-12-15）**：
  - `homr/HomrGeometry.kt`：OpenCV `minAreaRect`（凸包 + 对边扫描）、`boxPoints`、
    `intersectConvexConvex`/`pointPolygonTest`（`do_polygons_overlap`），以及 `cv2.rotatedRectangleIntersection`
    的 float32 逐运算移植（`isIntersecting`，含零宽高矩形返回 NONE、贴边/角点算相交、同矩形 FULL 行为）。
  - `homr/HomrContours.kt`：`findContours(RETR_TREE, CHAIN_APPROX_SIMPLE)` 等价的外轮廓链码扫描 + 简化、
    `createRotatedBoundingBoxes`、`mergeOverlayingBoundingBoxes`、`TouchFilter`。
  - `homr/HomrStaffDetection.kt`：`prepare_staff_image`、`make_lines_stronger`、`StaffLineSegment`、
    `StaffAnchor`、`connect_staff_lines`、`find_staff_anchors`、`are_lines_parallel/crossing`、
    `begins_or_ends_on_one_staff_line`、`find_raw_staffs_by_connecting_line_fragments`、
    `remove_duplicate_staffs`、`merge_staffs_in_same_row`、`resample_staff(s)`、`filter_edge_of_vision`、
    `filter_neighbor_page`、`find_staffs_without_clef`、`predict_other_anchors_from_clefs`、`break_wide_fragments`。
  - 真实扫描页（doc01 p0033，1920×2713）对照：895 个 staff fragment 与 OpenCV **逐框同中心同尺寸**
    （最小二乘中心差 < 0.001；2 个 45° 退化并列框形状等价）；谱表 8 个、每表 5 线、x/y 范围与逐点位置一致
    （采样最大差 0.5 px；8 个表里 7 个网格点数完全一致，1 个差 1 点，来自一个 bar-line 锚点在 float32
    边界上的归属差异）。`HomrStaffDetectionRefTest` 通过。
  - 已知残余差异：`minAreaRect` 用 double 实现，OpenCV 旋转卡壳是 float32，个别中心/尺寸差 1 ulp
    （≤0.0005 px）；极少数轴对齐贴边判定因此翻转，最多影响一个锚点/一个重采样点，不影响谱表范围与线位置。
- **M3 其余部分完成（2026-12-15）**：
  - `HomrEllipse.kt`：`fitEllipse`（OpenCV fitEllipseNoDirect 两阶段拟合，法方程解；真实页 200 个
    符头中心/尺寸与 OpenCV 差 <0.001 px，角度/长宽对调属同一椭圆）、`ellipse2Poly`、
    `createBoundingEllipses`（合并组按 minAreaRect 重拟合，与 Python 输出同中心同尺寸，仅 45° 并列
    情形交换长宽/角度）。
  - `HomrNoteDetection.kt`、`HomrBarLineDetection.kt`：符头/符干合并、符头簇拆分、bar line 过滤与挂载。
    真实页：200 符头、569 符干、239 条 bar 候选；bar line 检测 37 条 vs Python 36 条（ours 包含
    Python 的全部 36 条，多的一条来自符头中位高度 15.0 vs 14.849 的阈值边界）；用我们自己的
    bar line 做谱表检测仍得到同样的 8 个谱表。
  - `HomrStaffRelations.kt`、`HomrImageOps.kt`：staff_relations_pdmx2（竖排配对）与 staff_pieces_h1
    （同行残片合并）两个模型、page_channels（INTER_AREA 缩放、5 通道、float32）、crop 重采样、
    np.interp/polyfit 外推、group_staffs/join_staff_pieces。参考页 8 个 staff 输出 8 个单 staff 系统
    （所有 pair 概率 separate≈1.0），与 Python 一致。
  - `HomrStaffRegions.kt`、`HomrDewarp.kt`、`HomrStaffParsing.kt`：区域计算、staff 准备流程
    （缩放/裁剪/去透视/去边黑块/白底画布 256×1280）与坐标映射；Delaunay 用 Bowyer-Watson
    替代 Subdiv2D（共圆并列时对角线可能不同），warp 用目标三角形内 inverse mapping + 双线性采样。
  - `HomrModel.kt`、`HomrSystemRepair.kt`、`HomrSymbolCleanup.kt`、`HomrNumberRecognition.kt`、
    `HomrStaffParser.kt`、`HomrPipeline.kt`：Staff/MultiStaff 模型、system_repair 全量、
    remove_duplicated_symbols + triplet_restoration、numbers_v1 数字识别（Otsu、warpAffine、多测度休止符）、
    parse_staffs 多声部装配与页面/原图坐标映射。
- **M4 transformer 完成**：`HomrTransformer.kt`（encoder/decoder/KV cache/贪心解码/staff2score、
  256×1280 归一化、TrOmr 画布、OpenCV INTER_LINEAR 8U 缩放）。对照：合成 staff 上 token 全同、
  encoder max diff <1e-3；真实 staff_00 上 28 个 token 字段全同、encoder diff <1e-3、attention
  坐标最大差 2.09 px（JVM ORT 1.20 vs Python ORT 的 fp32 累加顺序差异）；`HomrTransformerParityTest` 通过。
- **M5 MusicXML 生成完成**：`HomrMusicXml*.kt`（music_xml 包 + music_xml_generator 全量移植，
  ElementTree 风格精确输出）。`HomrMusicXmlParityTest` 5 个测试：p02 真实页 + 8 组合成 token 的
  11 份 XML 与 Python `generate_xml` **逐字节一致**；p02 DOM 结构检查（16 小节、69 音符）。
- **端到端 `omr-corpus homr-kotlin`**：新增子命令，直接跑纯 Kotlin 链：页面 RGB → autocrop →
  resize/CLAHE → segnet → 符号检测 → staff 检测/关系/system repair → staff 准备/去透视 →
  transformer + 数字识别 → cleanup → MusicXML；模型目录布局与 homr 安装包一致，单页 2173×3071
  本机 CPU 实测约 9–10 秒（JVM，8 线程；参考页）。
- **端到端对照（真实页 doc01 p0033，8 系统）**：
  - 8 个 staff、8 个单 staff 系统、34 小节、216/217 个音高音符与 Python 完全一致；
  - 最终 token 372（Python）vs 374（Kotlin），LCS 369 → **98.66%**；差异 4 处：
    staff 1 的 A6→B6、staff 3 的 C4→D3 与 G4→G3、staff 6 的 lift b→_；另 cleanup 多 1 个和弦音。
  - 用同一组我们的 staff 图像（`/tmp/homr-full-ref/ours_staffs`）在 Python 参考实现上重跑
    `parse_staffs`，得到与 Kotlin **完全相同的 374 个 token**：说明 parse_staffs、数字识别、
    cleanup、MusicXML 装配与 Python 行为一致；剩余差异全部来自上游图像数值噪声。
  - 图像差异来源（逐条解释）：
    1. `minAreaRect` 用 double 实现，OpenCV 旋转卡壳是 float32：多数 fragment 参数差 ≤1 ulp
       （≤0.0005 px），个别轴对齐贴边判定翻转 → 锚点 201 vs 202、个别 staff 网格点差 1–6 个；
       staff 1 的 maxY 差 0.4 px 使该 staff 后续缩放因子略变（裁剪图宽 1293 vs 1299），导致
       1 个音高 token 翻转。
    2. 本机 OpenCV 5.1.0 的 resize 走 KleidiCV/carotene HAL，舍入与规范 C++ 定点实现差 ≤1 灰度
       （重下采样可达 4）；Kotlin 实现的是规范算法。参考 staff 图像与我们的 staff 图像：多数
       staff 最终画布 max diff ≤3 灰度（差异像素约 1–3%），个别 1 灰度差已足以让 transformer
       在一两个低置信 token 上翻转（C4/D3、G4/G3、lift b/_）。
    3. Bowyer-Watson vs OpenCV Subdiv2D 的共圆并列对角线不同：中间 dewarped 图像差异大，但
       经过裁剪到 staff 区域后最终画布差异仍 ≤3 灰度（除 staff 1 的缩放差异）。
  - `HomrFullPipelineParityTest` 固化该对照（缺 /tmp/homr-full-ref 或模型时跳过）：
    断言 staff 数 8、系统结构、每 voice LCS≥98%、MusicXML 34 小节。
- **纯 Kotlin 链 20 页准确率（P4 预跑，2026-12-15，CPU）**：用 `omr-corpus homr-kotlin` 在
  `/tmp/osmd-corpus-fixed`（clear 10 页 + oldbook 合成退化 10 页）上逐页跑完并用 `compare.py` 对真值：
  - 清晰 10 页：真值 429、输出 429、命中 429 → P/R/F1 = **1.000/1.000/1.000**，小节级 **1.000**，
    命中时值正确率 0.981（p02/p03/p04 各少量八分/十六分时值误判，音高全部正确），
    单页 1.2–3.2 s（JVM CPU，页面越宽越慢）。
  - 老教材合成退化 10 页：真值 204、输出 204、命中 203 → P/R/F1 = **0.995**，小节级 **0.980**，
    命中时值正确率 0.847；唯一音高错误在 p16（14/15，小节 3/4）。
  - 合计 20 页：633 音、命中 632 → **F1 0.998**，小节级 **0.993**，命中时值 0.938。
  - **2026-12-15 时值口径修正**：旧 TSV 把八分及更短时值统一归成 `EIGHTH_OR_SHORTER`（不可判），
    所以上面的 0.981/0.847/0.938 是测量限制。`omr-corpus homr-kotlin` 的 NOTE 行新增精确
    `quarterBeats` 列后，同 20 页重跑：音高/小节数字不变（F1 0.998、小节 0.993），
    命中配对时值正确率 clear/oldbook/合计 = **1.000/1.000/1.000**。真实老扫描 10 页初测见
    `docs/handoff/omr-public-real.md`。
  - 与 homr 1.0.0 Python 参考在修正 OSMD 语料上的 P0 数字（clear 1.000 / oldbook 0.995 /
    合计 0.998、小节级 0.993）**逐项一致**，说明 Kotlin 端上链在真实语料上复现了参考引擎的准确率。
  - 报告：`/tmp/osmd-corpus-fixed/report-homr-kotlin-all20/report.{md,json}`（临时产物，不进仓库）；
    复跑命令见本文件 §5 与 `tools/omr-corpus/README.md`。
- **M6 平台接入（未开始）**：core 的接口只依赖 [HomrOnnxSession]；Android（ORT Java）与 iOS
  （ORT Objective-C API）适配器、后台任务/取消/进度、About 许可页尚未落地。
  当前只有 JVM 适配器 `JvmHomrOnnxSession`（tools/omr-corpus）与纯逻辑测试。
- 下一步（P2 收尾）：平台 ONNX Runtime 绑定与 App 内后台识别入口；再把 M3 的 float32 细节
  （可选）对齐以消掉 staff 1 的网格差异，然后进入 P3（吉他 8vb 后处理、校对闭环、bbox）。
- 平台绑定（Android/iOS ONNX Runtime）尚未开始；P2 的完成时间受此影响，App 内识别入口仍待 P3。

## 6. 风险与注意

- **模型输入/输出 dtype**：上游 CPU 路径 segnet/encoder/decoder 用 fp32；decoder KV cache 是
  32 层 × 8 heads × 64 dim（`cache_in0..31`/`cache_out0..31`），`cache_len` 为 int64。Kotlin 接口
  必须保留 dtype/形状，不能统一成 float。
- **尺寸固定**：encoder 输入 [1,1,256,1280]、decoder 最多 608 步、segnet tile 320、页宽缩到 1920；
  这些常量来自 `Config`，不能凭经验改。
- **数值环境**：ONNX Runtime 版本/后端（XNNPACK/CoreML）可能改变 argmax；必须先做 fp32 CPU 基线，
  再谈移动端加速。原 P0 的 `--gpu no` 就是为此。
- **许可**：移植文件的 AGPL 头、仓库许可例外说明、App 内 About/许可页声明三件事必须一起完成；
  目前前两件已做，第三件在 UI 层（不是 A6 写权）。

## 6. P2 M6（iOS 部分，2026-12-15 晚）

- 平台绑定已落 `ios:app` 的 iosMain：`IosHomrOnnxSession` 实现公共 `HomrOnnxSession` 接口，
  ONNX Runtime 1.20.0 由 `ios/fetch_onnxruntime.sh` 从官方 NuGet 获取（MIT，静态 xcframework，
  二进制不进库）；`core/omr` 保持零平台依赖。
- 模拟器实测：清晰 2203×949 页约 6.6 s、真实扫描页约 15.6 s；完成后可直接进入 P3 校对页并保存
  到曲库。性能关键修正：KV cache 输入拷贝从 Kotlin 逐元素循环改为 `memcpy`（decoder 每步
  1 s → 10–15 ms）。
- Android 仍缺（外壳 `android/*` 尚未开工）；iOS 真机包尚未签名/安装，模拟器与 `iosArm64`
  框架链接均已验证。详见 `docs/handoff/omr-homr-p3.md` §4。
