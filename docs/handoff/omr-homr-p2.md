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
- 下一步：M3 其余部分（note_detection、bar_line_detection、staff_relations、staff_regions、staff_dewarping）；
  然后 M4 transformer（encoder/decoder/staff2score）与 M5（number_recognition/system_repair/MusicXML）。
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
