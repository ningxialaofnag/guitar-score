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
| M2 | `autocrop.py`、`resize.py`、`color_adjust.py`、`segmentation/inference_segnet.py` | `homr/HomrPreprocess.kt`、`HomrSegnet.kt` | **部分完成**：resize/CLAHE/segnet 已移植并对照通过；autocrop 待移植。详见 §5 |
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
- **M2 已落地 resize / CLAHE / segnet 三段（autocrop 仍缺）**：
  - `homr/HomrPreprocess.kt`：`HomrResize` 按 homr `resize.py` 固定宽 1920（Python 银行家舍入），
    双三次缩放按 Pillow 13.0.0 `ImagingResampleInner` 移植（22 位定点系数、先横后竖的判定、
    8 位中间结果）；`HomrClahe` 按 OpenCV 4.x `createCLAHE(1.0, 8x8)` 移植（reflect-101 补齐、
    裁剪/再分配、LUT 与 float32 双线性插值）。
  - `homr/HomrSegnet.kt`：320 窗/step 320、NCHW float32、tile 边缘白底 255、
    `extract_patch` 的左上对齐、按 tile argmax、重叠处平均后按整数截断（复现
    `merge_patches` cast 到 int64）、5 个掩码。
  - 对照（2026-12-15，合成无版权图像 fixture）：
    - resize 上采样 47x31→64x42 与下采样 97x61→64x42：与 Pillow 输出**逐字节一致**
      （`HomrPreprocessParityTest`）。
    - CLAHE 196x137：19/26852 像素与 OpenCV 输出差 1、最大差 1（JVM 与 OpenCV 编译器在
      exact .5 处的浮点差异）；测试门限为差异像素 ≤0.1% 且 maxDiff≤1。
    - segnet 480x360（2x2 瓦片、有重叠）：与 homr 1.0.0 CPU 参考的 5 个掩码**逐位一致**
      （`HomrSegnetParityTest`，需本机模型；fixture 见 `tools/omr-corpus/src/test/resources/homr/`）。
  - 未完成：`autocrop.py`（彩色图 + morphology + findContours/凸包/去背景）尚未移植；
    全页串联预处理（autocrop→resize→CLAHE→segnet）的固定页对照也待补。
- 下一步：M2 收口（autocrop、全页对照）→ M3 staff detection/relations/note detection。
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
