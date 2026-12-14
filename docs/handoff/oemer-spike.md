> **范围更新（2026-12-14，ADR-012）**：识别范围只有五线谱，TAB 系统只涂白跳过、不识别不采用；T-0507B 已删除。下文有关「TAB 走独立管线」的描述为历史记录。

# oemer ONNX 模型验证（T-0008）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 结论先行：**两个模型能在 onnxruntime 上跑通，但按 oemer 默认参数，单页 CPU 推理约 103–119 s、后处理约 17–22 s，端到端约 123–125 s；离 15 s 预算差 7–8 倍。加上第一个模型的训练数据是非商用许可，oemer 不能按原样作为产品主引擎。** 详见第 6 节。
>
> **2026-12-14 追加（§9，评审轮）**：真实吉他谱页（五线谱 + TAB）能跑通但结果结构性错误（TAB 被当第二谱表，谱号/拍号/音高全错，109.89 s）；本仓合成样例页直接在后处理崩溃。**路线裁决以 ADR-011 为准，吉他谱输入必须先做版面切分。**

---

## 0. TL;DR

| 问题 | 实测/结论 |
|---|---|
| 模型多大 | ONNX 两个共 **109,216,219 B（104.2 MiB）**；SVM 四个共 **34,897,157 B（33.3 MiB）**；合计 **137.4 MiB** |
| 单页 CPU 推理 | `unet_big` 中位数 **32.733 s**；`seg_net` 中位数 **85.922 s**；分模型合计 **118.655 s**。同一页整链路单次实测 **103.3 s**（热降频/线程差异，范围 103–119 s） |
| 后处理 | Python 参考实现 **17.2 s（清晰谱）/ 21.6 s（拍照谱）** |
| 端到端 | 清晰谱 **122.7 s**；拍照谱 **124.9 s** |
| 后处理代码量 | **4,186 行**非空非注释（raw 5,417 行，含 MusicXML 生成）；不含 MusicXML 是 **3,302 行**（raw 4,304 行） |
| 15 s 预算 | **不达标。** 默认差 8 倍；即使 batch=1、step=256、Kotlin 重写后处理，乐观估计仍在 20–35 s；INT8 + CoreML 未验证 |
| 最大风险 | ① 性能；② 第一个模型训练数据 CVC-MUSCIMA 是**非商用**，MIT 只覆盖代码，不自动覆盖权重；③ oemer 是钢琴谱 OMR，**没有吉他 TAB/指法/技巧** |
| 结论 | **不能按原样当主引擎。** 可作为识别内核候选，但必须先过“iPad 真机性能 + 权重法务 + 吉他语义”三关 |

---

## 1. 模型清单

### 1.1 文件、大小、SHA256

全部实测于 2026-12-14，字节数与上游 Release/PyPI wheel 一致。

| 文件（`core/omr/models/` 下） | 字节 | MiB | SHA256 |
|---|---:|---:|---|
| `unet_big/model.onnx` | 70,767,752 | 67.49 | `37512e858731096439746f60b377c049f07055b4a23ec6eb9a178ce92cfba174` |
| `seg_net/model.onnx` | 38,448,467 | 36.67 | `ed2e1a86ea75712ee6cdc740e96f7a36753543cf9bb980227c071c9256d9d82e` |
| `unet_big/arch.json` | 85,942 | 0.08 | `4d1c81ea4e3c2c379120afd9af9d33e4ac1fa3e3797ce1bd0dd88af4be223d20` |
| `unet_big/metadata.pkl` | 100 | 0.00 | `3e792857c2be583f3e774a0278c458d0c26908165a37f3b5fa3a4d1069a774fa` |
| `seg_net/arch.json` | 69,254 | 0.07 | `bc946ef5c5a72f5888540a66dbbdd175e81a2d9a5bb632475481c205fc05c937` |
| `seg_net/metadata.pkl` | 99 | 0.00 | `30807e33a339c7009411deb815e07f29d894c3e7a68141d76a6ba800abe0b21f` |
| `sklearn_models/clef.model` | 2,445,079 | 2.33 | `5ad9c21ed98242be117a69d01c8d92717c6546e89f3f0267e43e2a41a06cbfda` |
| `sklearn_models/rests.model` | 6,391,054 | 6.10 | `b079103783e6c6994b3f01bff722efceb72f43ffb2122068748caec936d6077f` |
| `sklearn_models/rests_above8.model` | 17,383,144 | 16.58 | `3deae5548686ccd77e4bcf88408ed9068d1f049b8f4d271a93fab6ba90a3af00` |
| `sklearn_models/sfn.model` | 8,677,880 | 8.28 | `9e85b4e974b2b9043a7944a8ef8346e66ee4c857488157241487c67b095682d2` |

来源：
- ONNX：<https://github.com/BreezeWhite/oemer/releases/tag/checkpoints>（`1st_model.onnx` → `unet_big/model.onnx`，`2nd_model.onnx` → `seg_net/model.onnx`，发布日 2021-11-25）。
- `arch.json` / `metadata.pkl` / SVM：PyPI `oemer==0.1.8` wheel。
- 取回与校验脚本见 [`core/omr/models/FETCH.md`](../../core/omr/models/FETCH.md)。

> Release 里还有 `1st_weights.h5` / `2nd_weights.h5`（TensorFlow 权重，70,977,288 / 38,570,576 B）。本目录**不取**：onnxruntime 只用 `model.onnx`，`.h5` 只在 `--use-tf` 的 TensorFlow 路径需要，移动端不用。

### 1.2 为什么不进 git

单页 OMR 权重合计 137.4 MiB，远超“单个大文件 50MB”的警戒线。本目录下已加 `.gitignore`（忽略 `*.onnx` / `*.model`），根 `.gitignore` 也忽略了 `core/omr/models/**/*.onnx` 与 `**/*.pkl`。分发建议：

1. **GitHub Release / 对象存储 / CDN**，App 首次启动或构建时下载；
2. iOS 可用 **On-Demand Resources**；
3. 如果一定要进仓库，用 **Git LFS**，并在 CI 拒绝 `>10MB` 的普通 blob。

### 1.3 模型图事实

用 `onnx` 1.23.2 读取：

| 模型 | IR / opset | 生成器 | 节点数 | 参数量 | 权重字节 |
|---|---|---|---|---:|---:|
| `unet_big` | IR 4 / opset 9 | tf2onnx 1.10.0 | 1,577 | 17.63 M | 70.5 MB |
| `seg_net` | IR 4 / opset 9 | tf2onnx 1.10.0 | 1,619 | 9.55 M | 38.2 MB |

两个模型都是 fp32。图里有大量 `Cast` / `Transpose` / `Shape` / `Reshape` / `Slice`（tf2onnx 从 Keras NHWC 转 NCHW 的产物），这对移动端 ORT 的算子覆盖和 CoreML EP 的分区不友好，见 §6.1。

---

## 2. 输入输出规格

> 这一节全部来自实际读 `oemer/inference.py`、`oemer/constant.py`、`oemer/constant_min.py`、`oemer/ete.py`，并用 onnxruntime 的 `session.get_inputs()/get_outputs()` 核对过，不是猜的。

### 2.1 预处理（`oemer/inference.py:14-27, 64-83`）

1. 读图：`cv2.imread()` 得到 **BGR**，再 `Image.fromarray()` / `convert("RGB")`。注意：PIL 把 BGR 数组当 RGB 用，所以送进模型的通道顺序实际是 **B、G、R**。黑白谱影响很小，彩色/偏色照片会有轻微差异。
2. 缩放：目标 3,000,000–4,350,000 像素。源码条件写成 `3000000 <= pis <= 435000`，上界少了一个 0，**这个条件永远为假**，所以任何真实页面都会被缩放；按 `ratio = sqrt((3M/pis + 4.35M/pis)/2)` 缩到约 **3.67M 像素**。这是一个应该修但暂时不影响结论的 bug。
3. 归一化：**没有外部归一化**。ONNX 输入类型就是 `uint8`，图里第一个节点是 `Cast`（uint8→float），直接吃 0–255 的像素值。不要自行除以 255，也不要做 mean/std。
4. 切 patch：`win = input_shape[1]`（unet 256，seg 288），`step=128`，`batch=16`。边界处把窗口左/上平移回图内，所以边缘 patch 会重复。
5. 合并：重叠区域累加后除以覆盖次数（平均），再 `argmax` 得到 `H×W` 的类别图。

### 2.2 `unet_big`（第一个模型）

```text
input  name = "input"      shape = [B, 256, 256, 3]   dtype = uint8
output name = "prediction" shape = [B, 256, 256, 3]   dtype = float32 (softmax)
```

| 通道 | 含义 | 证据 |
|---:|---|---|
| 0 | background | `ete.py:56-57` 只用 1/2 |
| 1 | staffline（五线谱线 + 加线） | `staff = where(map==1)` |
| 2 | symbols（所有非谱线符号） | `symbols = where(map==2)` |

### 2.3 `seg_net`（第二个模型）

```text
input  name = "input"      shape = [B, 288, 288, 3]   dtype = uint8
output name = "conv2d_25"  shape = [B, 288, 288, 4]   dtype = float32 (softmax)
```

| 通道 | 含义 | 证据 |
|---:|---|---|
| 0 | background | `ete.py:67-69` 只用 1/2/3 |
| 1 | stems + rests + barlines | `constant_min.py:5` |
| 2 | noteheads | `constant_min.py:6` |
| 3 | clefs + keys + accidentals | `constant_min.py:7` |

### 2.4 两个坑：`constant.py` 和 `metadata.pkl`

- **`oemer/constant.py` 里的 14 类 `CLASS_CHANNEL_LIST` 不是这两个模型的输出定义。** 它列了 14 类（实心/空心/全音符、旗、符杠、小节线、变音记号、调号、休止符、连音线、谱号、拍号……）+ background + others，共 16 通道。但实际 `train.py:14` 和 `build_label.py:9` 导入的是 `constant_min`（3 类 + background = 4），发布的两个 ONNX 也分别是 **3 通道 / 4 通道**。`constant.py` 在当前 0.1.8 里是死代码，不要拿它解释输出。
- **`arch.json` 里的 Keras 输入名不是 ONNX 输入名。** `arch.json` 写的是 `input_score_48` / `input_1`，但两个 ONNX 的输入名其实都叫 **`input`**。oemer 的代码硬编码 `{"input": batch}`（`inference.py:92`），所以能跑；自己接的时候请用 `session.get_inputs()[0].name`，不要信 `arch.json` 或 `metadata.pkl`。
- `metadata.pkl` 里只有 `input_shape` / `output_shape` / `output_names`，且 `output_names` 与 ONNX 一致（`prediction` / `conv2d_25`）；输入名不在里面。

### 2.5 后处理的 SVM 分类器

`sklearn_models/` 里是 **4 个 RBF-SVC**，不是神经网络。`inference.predict()` 把 bbox 裁出来、缩到 40×70 灰度、拉平成 2,800 维，再 `model.predict()`：

| 文件 | 类别 | 支持向量 | `C` | `gamma`（fit 后固定） |
|---|---|---:|---:|---:|
| `clef.model` | `gclef` / `fclef` | 109 | 1.0 | 3.4067585336282755e-08 |
| `rests.model` | `rest_whole` / `rest_quarter` / `rest_8th` | 285 | 1.0 | 3.900537253575828e-08 |
| `rests_above8.model` | `rest_8th` / `rest_16th` / `rest_32nd` / `rest_64th` | 775 | 1.0 | 4.09180492496675e-08 |
| `sfn.model` | `sharp` / `flat` / `natural` | 387 | 1.0 | 3.735638202689685e-08 |

**能不能转 ONNX？能。** 用 `skl2onnx 1.21.0`（target_opset=13）导出成功，4 个文件合计 **21.8 MB**，在 200 个随机 patch 上与 sklearn 的 `predict` **100% 一致**。但更推荐在 Kotlin 里直接实现 RBF 核（约 100 行，权重转 float32 后约 17 MB），理由：

- 少一个 ONNX 图、少一次 session 调度；
- 4 个模型一共 1,556 个支持向量 × 2,800 维，单次分类 ~4.4M 次乘加，移动端毫秒级；
- ONNX 导出的是 float64 支持向量的图，体积 21.8MB；float32 重打包更小。

训练代码 `classifier.py` 不需要移植；推理只需要 `inference.predict()` 那 12 行 + 4 个 `.model` 文件。

---

## 3. 实测耗时

### 3.1 测试条件

| 项 | 值 |
|---|---|
| 机器 | Mac16,8 / Apple M4 Pro / 12 核 / 24 GB |
| 系统 | macOS 27.0.1 |
| Python | 3.12.13（uv cpython，venv） |
| onnxruntime | 1.32.0，`CPUExecutionProvider` |
| 测试图（拍照谱） | oemer 仓库 `figures/tabi.jpg`，1681×1740 真实钢琴谱照片，缩放到 1884×1950 = 3.674 M px，每模型 **240** 个 patch |
| 测试图（清晰谱） | oemer 仓库 `figures/tabi.png`，858×1057 同曲清晰排版图，缩放到 1727×2128 = 3.675 M px，每模型 **238** 个 patch |

> 说明：oemer 仓库没有 A4 扫描件。`tabi.png` 是同一首曲子的清晰排版图，用它作为“清晰印刷谱”的代理；两张图 resize 后像素数几乎一样，推理耗时可横向比较。没有使用任何自绘假图。

### 3.2 模型推理（oemer 默认：batch=16、step=128、默认线程，3 次取中位数）

| 模型 | 输入 | patch 数 | 3 次实测（s） | 中位数（s） | ms/patch |
|---|---|---:|---|---:|---:|
| `unet_big` | 256×256 | 240 | 33.444 / 32.733 / 31.846 | **32.733** | 136.4 |
| `seg_net` | 288×288 | 240 | 85.922 / 80.274 / 91.702 | **85.922** | 358.0 |

**分模型中位数合计：118.655 s。**

> 口径：分模型 3 次只计 `sess.run` 的循环（不含 patch 合并/argmax）；oemer 的 `generate_pred()` 还包含读图、缩放、合并和 argmax，所以两者不能逐项相加到毫秒。

同一台机器上，oemer 自己的 `generate_pred()`（两个模型串行、含读图/缩放/合并/argmax）单次实测：

| 图 | `generate_pred` 实测 |
|---|---:|
| `tabi.jpg`（拍照） | **103.317 s** |
| `tabi.png`（清晰） | **105.527 s** |

为什么比 118.7 s 低？连续 4 次全页推理会热降频，分模型 3 次中位数是在更热的机器状态下取的；单次冷启动更接近 103–106 s。**报告取保守值 118.7 s，同时保留 103.3 s 的整链路实测**。无论取哪个，都远高于 15 s。

### 3.3 后处理（用 `--save-cache` 缓存预测，单独计时；含 147 MB pickle 的加载）

拍照谱 `tabi.jpg`：

| 阶段 | 累计（s） | 单阶段（s） |
|---|---:|---:|
| 载入缓存 + 缩放 + dewarp | 2.680 | 2.680 |
| staffline_extraction | 3.043 | 0.363 |
| notehead_extraction | 5.551 | 2.508 |
| note_group_extraction | 11.542 | 5.991 |
| symbol_extraction | 12.336 | 0.794 |
| rhythm_extraction | 21.563 | 9.227 |
| build MusicXML | 21.582 | 0.019 |
| 写文件 | 21.582 | 0.000 |
| **合计** | **21.582** | |

清晰谱 `tabi.png`：

| 阶段 | 累计（s） | 单阶段（s） |
|---|---:|---:|
| 载入缓存 + 缩放 + dewarp | 2.370 | 2.370 |
| staffline_extraction | 2.744 | 0.374 |
| notehead_extraction | 5.266 | 2.522 |
| note_group_extraction | 11.238 | 5.972 |
| symbol_extraction | 11.872 | 0.634 |
| rhythm_extraction | 17.201 | 5.329 |
| build MusicXML | 17.216 | 0.015 |
| 写文件 | 17.216 | 0.000 |
| **合计** | **17.216** | |

`rhythm_extraction` 是后处理里最重的一步（拍照谱 9.2 s，清晰谱 5.3 s），其次是 `note_group_extraction`（约 6 s）。`build_system` 本身很快（约 15–20 ms），慢的是 rhythm/group 的启发式扫描。

### 3.4 其他测量（用于优化判断）

**batch size（单 patch，CPU）**

| 模型 | batch=1 | batch=16 | 结论 |
|---|---:|---:|---|
| `unet_big` | 82.6 ms | 136.4 ms/patch | batch=1 快 1.65× |
| `seg_net` | 175.7 ms | 358.0 ms/patch | batch=1 快 2.04× |

oemer 默认的 `batch_size=16` 在 Apple Silicon CPU 上是**反优化**：大 batch 的 per-patch 时间反而更高。移动端应从 batch=1 或 batch=2 开始标定。

**线程数（`unet_big` 单 patch，CPU）**

| `intra_op_num_threads` | 中位数 |
|---:|---:|
| 1 | 305 ms |
| 4 | 148 ms |
| 8 | 104 ms |
| 默认（不显式设置） | 82.6–339 ms，不稳定 |

M4 Pro 是 P/E 核混合，ORT 默认线程数会过订阅，且 `inter_op_num_threads` 没设时结果抖动很大；同一台机器上从 82.6 ms 到 339 ms 都出现过。**必须在目标设备上重新标定**，不能直接把 Mac 的最优值搬到 iPad。

**CoreML EP（macOS）**

| 模型 | CPU | CoreML EP |
|---|---:|---:|
| `unet_big` 单 patch | 82.6 ms | 96.2 ms |
| `seg_net` 单 patch | 175.7 ms | 164.1 ms |
| `seg_net` fixed-batch=1 单 patch | 133.0 ms | 3,501.6 ms |

CoreML EP **没有实质加速**（unet 反而更慢；seg 只快 7%），大概率是因为动态 shape / 大量 Cast/Transpose/Shape 导致 CoreML 只拿到部分子图、其余回退 CPU。这直接打掉了“iPad 上 CoreML/ANE 会自动把 100 s 变 5 s”的假设；**必须真机验证，不能按乐观假设做预算。**

**固定 batch=1**

- `seg_net`：把输入第 0 维改成 1 后可以跑，CPU 从 175.7 ms → 133.0 ms（快 24%）。
- `unet_big`：同样的改法**失败**，ONNX shape inference 在 `ConvTranspose` 上报错（`ShapeInferenceError`）。要固定 batch，得从 Keras 重新导出或做图手术；不是改一下维度就行。

**模型加载**

CPU session 创建约 0.1–0.3 s；CoreML EP 首次创建 `unet_big` 约 0.9 s。移动端可忽略，但要算进冷启动。

### 3.5 优化空间估算（全部是外推，不是实测）

以拍照谱 240 patch 为基准，单 patch 用 batch=1 的实测值（unet 82.6 ms、seg 175.7 ms）：

| 配置 | 推理（估算） | Python 后处理 | 合计（估算） | 备注 |
|---|---:|---:|---:|---|
| oemer 默认（batch=16, step=128） | 103–119 s | 17–22 s | **123–125 s** | 实测 |
| batch=1, step=128 | ~62 s | 17–22 s | ~80–84 s | 无质量风险 |
| batch=1, step=256（patch 240→64） | ~17 s | 17–22 s | ~34–39 s | 接缝/精度待验 |
| batch=1, step=320（patch 240→42） | ~11 s | 17–22 s | ~28–33 s | 接缝/精度风险更高 |
| 再把后处理改 Kotlin（估 2×） | ~11 s | ~9–11 s | ~20–22 s | 未实测 |
| 再加 INT8 量化（估 2–4×） | ~3–6 s | ~9–11 s | ~12–17 s | 精度未验 |

结论：**只靠“改 batch/线程”不够；要接近 15 s，必须同时动 patch 重叠、量化、后处理语言，而且每一步都要用准确率换。** 目前没有任何一项在 iPad 上验证过。

---

## 4. 后处理移植量

统计口径：`wc -l` 的 raw 行数，以及用 Python `tokenize` 去掉空行、注释、docstring 后的 **code 行数**。只统计 `oemer==0.1.8` 的推理链路；训练/工具代码单独列。

### 4.1 推理链路（需要移植）

| 模块 | raw | code | 干什么 | 难度 | 关键依赖 |
|---|---:|---:|---|---|---|
| `ete.py` | 293 | 224 | 端到端编排：推理→dewarp→各 extractor→MusicXML | 低 | numpy |
| `inference.py` | 145 | 121 | ONNX 会话、缩放、切 patch、合并、argmax | 低 | onnxruntime, PIL, cv2 |
| `dewarp.py` | 390 | 303 | 建网格、估计弯曲、`cv2.remap` 去弯曲 | **中高** | scipy griddata/interp1d, sklearn LinearRegression, cv2 |
| `staffline_extraction.py` | 734 | 573 | 五线检测、峰值、跨区对齐、track 推断 | **高** | scipy find_peaks, sklearn KMeans/LinearRegression, cv2 |
| `notehead_extraction.py` | 514 | 389 | 音符头 bbox、实心/空心、符干方向 | **中高** | cv2 形态学/轮廓, scipy.ndimage |
| `note_group_extraction.py` | 427 | 324 | 音符头和弦分组、符干方向、组校验 | **高** | cv2, scipy.ndimage |
| `symbol_extraction.py` | 504 | 382 | 小节线/谱号/调号/休止符 + SVM 分类 | **中高** | cv2, scipy.ndimage, SVM |
| `rhythm_extraction.py` | 684 | 522 | 附点、符杠/旗、节奏类型 | **高** | cv2 轮廓/多边形, scipy.ndimage |
| `build_system.py` | 1,113 | 884 | 小节/声部/时值/音高 → MusicXML | **中高** | 纯 Python + ElementTree |
| `bbox.py` | 183 | 146 | 轮廓、bbox、合并、重叠删除、HoughLines | 中 | cv2, sklearn AgglomerativeClustering |
| `utils.py` | 103 | 74 | unit size、最近谱表、斜率 | 低 | sklearn LinearRegression |
| `layers.py` | 42 | 25 | 全局 ndarray 注册表 | 低 | numpy |
| `morph.py` | 29 | 17 | 开/闭/击中击不中 | 低 | cv2 |
| `general_filtering_rules.py` | 37 | 31 | bbox 越界/小面积过滤 | 低 | — |
| `constant.py` | 44 | 34 | 14 类旧通道定义（死代码） | 低 | — |
| `constant_min.py` | 16 | 12 | 3 类 + background 定义 | 低 | — |
| `dense_dataset_definitions.py` | 78 | 77 | 训练标签颜色表 | 低 | — |
| `exceptions.py` | 28 | 14 | 异常类型 | 低 | — |
| `logger.py` | 49 | 32 | 日志 | 低 | — |
| `__init__.py` | 4 | 2 | `MODULE_PATH` | 低 | — |
| **合计（含 MusicXML）** | **5,417** | **4,186** | | | |
| **合计（不含 `build_system.py`）** | **4,304** | **3,302** | | | |

### 4.2 不移植的代码

| 模块 | raw | code | 说明 |
|---|---:|---:|---|
| `train.py` | 604 | 460 | 训练脚本 |
| `classifier.py` | 309 | 247 | SVM 训练/调参（推理不需要） |
| `models/unet.py` | 238 | 173 | Keras UNet 定义（训练用） |
| `models/naive_conv.py` | 41 | 31 | 训练用 |
| `build_label.py` | 109 | 90 | 造标签工具 |
| `convert_to_onnx.py` | 40 | 31 | TF→ONNX 工具 |
| `draw_teaser.py` | 56 | 44 | 调试图 |
| `barline_extraction.py` | 96 | 72 | **死代码**：0.1.8 里没有任何 import |
| **合计** | **1,493** | **1,148** | |

> 全仓库 Python 共约 **6,910 raw 行**（含空 `models/__init__.py`；文件末尾无换行的差异会让 `wc -l` 少算 1–2 行）。ADR-004 写的“约 5000 行”对应推理链路的 raw 5,417 行，是准确的；按非空非注释算是 4,186 行。

### 4.3 外部依赖怎么替

| Python 依赖 | 用在哪 | 移动端替代 | 工作量 |
|---|---|---|---|
| OpenCV（形态学、轮廓、`remap`、`HoughLinesP`、`resize`） | 几乎所有 extractor | Android/iOS 原生 OpenCV；KMP 用 cinterop。或自写形态学/连通域 | 中 |
| `scipy.signal.find_peaks` | staffline 峰值 | 自写一维峰值 + 距离/高度阈值（~50 行） | 低 |
| `scipy.ndimage.label` | 连通域 | `cv2.connectedComponentsWithStats` | 低 |
| `scipy.interpolate.griddata` / `interp1d` | dewarp 映射 | 双线性/薄板样条自写，或 OpenCV `remap` + 一维插值 | 中 |
| `sklearn.linear_model.LinearRegression` | 谱线斜率、dewarp | 最小二乘闭式解（~20 行） | 低 |
| `sklearn.cluster.KMeans` | 谱表分组 | 一维 k-means（~50 行） | 低 |
| `sklearn.cluster.AgglomerativeClustering` | bbox 合并 | 并查集/距离阈值聚类（~50 行） | 低 |
| `sklearn.svm.SVC` | 谱号/休止符/升降号 | ONNX（21.8 MB）或 Kotlin RBF SVM（~100 行，17 MB float32） | 低–中 |
| `PIL` | 读图/缩放 | 平台 Image API / Skia | 低 |
| `matplotlib` | 只 import，不参与产物 | 不需要 | — |

注意：`cv2` 调用里有约一半是 `putText` / `rectangle` / `line` / `fillPoly` 这类**调试画图**，生产移植可以直接删掉，真实 CV 面比 183 个 `cv2.` 调用看起来小。

### 4.4 移植周期判断

- 纯代码量 4,186 行（含 MusicXML），按 150–250 行/人天，约 **17–28 人天**只是“敲完”。
- 这些代码是**启发式 + 阈值**，难点在调参和回归测试，不在行数；加上 iOS/Android 的 OpenCV 封装、SVM 重写、MusicXML 兼容、测试语料，**2–3 人月（40–60 人天）仍然成立**，而且不含准确率调优和吉他 TAB。
- 如果砍掉 `build_system.py`（4,304 raw / 3,302 code），自己写一个更简单的 MusicXML serializer，可以省 884 code 行，但 `build_system` 里的声部/时值/调号逻辑仍要重写，省不了多少。

---

## 5. 一页账

### 5.1 实测总耗时

| 阶段 | A4 清晰谱（`tabi.png`） | 手机拍照谱（`tabi.jpg`） |
|---|---:|---:|
| 读图 + 缩放到 3.67M px | < 0.1 s | < 0.1 s |
| 模型推理（unet + seg，默认参数） | 105.5 s（单次整链路） | 103.3 s（单次整链路） |
| 后处理（Python） | 17.2 s | 21.6 s |
| **合计** | **122.7 s** | **124.9 s** |

（推理行是 oemer `generate_pred()` 的单次实测；后处理行是缓存预测后的单次实测。两者相加会略高估，因为缓存读写在本机约 1–2 s；真实单进程端到端大约 **120–123 s**。无论怎么算，量级不变。）

### 5.2 15 s 预算能不能接受

**按现有证据：不能。**

- 默认端到端 **123–125 s**，是 15 s 的 **8.2–8.3 倍**。
- 最激进的、无质量验证的组合（batch=1 + step=320 + Kotlin 后处理 + INT8）估算 **12–17 s**，刚好在预算边缘；其中 INT8 和 step=320 都会掉准确率，且没有任何一项在 iPad 上测过。
- 即使只做“无质量风险”的优化（batch=1、线程标定），也还有 **~80 s**。
- 后处理本身在 Python 里就要 17–22 s；**不改语言、不改算法，光推理达标也没用**。

### 5.3 iPad 视角

- M4 Pro 的 CPU 单核/多核与 iPad M4 同代，但 iPad 的持续功耗/散热更差，**CPU 只会更慢，不会更快**。
- CoreML EP 在 macOS 上对本模型**没有加速**（§3.4）。iPad 的 CoreML/ANE 是否能把两个 UNet 接过去，取决于动态 shape、Cast/Transpose 和算子覆盖，**必须真机验证**；不能拿“有 ANE”当性能预算。
- 内存：Python 参考实现单页缓存是 **147 MB** 的 int64 类别图；我们的双模型脚本峰值 RSS 到过 ~3.8 GB（同时持有两个模型的中间结果）。Kotlin 用 `ByteArray`/`Bitmap` 可以压到几十 MB，但 iPad 上仍要实测峰值，尤其是老机型。
- 结论：**在 iPad 真机跑出 ≤15 s 之前，不能把 oemer 写进产品性能预算。** 如果产品能接受“后台导入、1–2 分钟、带进度条”，那 oemer 的耗时是可用的；但这就不是 `docs/product.md` 里写的 ≤15 s 了，需要产品侧重新决策。

---

## 6. 风险与结论

### 6.1 风险排序

**① 性能（blocker）**

默认 123–125 s/页，离 15 s 差 8 倍。优化到 30–40 s 有路径，但需要改 patch 重叠、量化、Kotlin 后处理，且每一步都用准确率换；15 s 目前没有证据支撑。CoreML/ANE 在 Mac 上没有加速，iPad 未知。

**② 权重许可（blocker，法务）**

- oemer 仓库代码是 **MIT**（[LICENSE](https://github.com/BreezeWhite/oemer/blob/main/LICENSE)），可以搬、可以改、可以商用。
- 但 `README` 明确写：第一个模型用 **CvcMuscima-Distortions** 训练，第二个用 **DeepScores-extended** 训练。
- CVC-MUSCIMA 的下载条款是 **“non-commercial and research purposes only”**（<https://dag.cvc.uab.es/dataset/cvc-muscima/>）；它的派生 Distortions 数据集大概率继承同一限制。
- DeepScoresV2（Zenodo record 4012193）经 API 核实是 **CC BY 4.0**，商用可以，但要署名。
- **MIT 只覆盖代码，不自动覆盖权重和训练数据。** 在法务给出结论前，`1st_model.onnx` 应按 `docs/deps.md` 的 🔴“仅研究/非商业”处理，不能打进商业发行包。
- 建议：给 `docs/deps.md` 增加一行“oemer 模型权重（1st/2nd）”，把代码许可和权重许可分开记；在 ADR-004 里补一条“权重许可待确认”的风险。

**③ 吉他语义缺失（产品级 blocker）**

- oemer 是**钢琴/大谱表 OMR**：`build_system.py` 输出 `part-name=Piano`、`<staves>2</staves>`、G/F 两个谱号；`staffline_extraction` 的 track 推断也按多声部谱表来。
- 4 个分割通道里没有 **TAB 六线谱、弦号/品位、左手指法、右手拨弦、击勾滑揉、泛音、推弦** 这些类别。SG 项目要的“古典吉他谱务”如果包含 TAB/指法，oemer 只能给标准五线谱草稿，TAB/指法必须另做一条管线。
- 如果产品只要求“五线谱草稿 + 人工校对”，oemer 够用；如果 TAB 是核心卖点，oemer **不是完整引擎**，只是前半段。

**④ 后处理移植量与准确率（high）**

- 4,186 行 code（含 MusicXML），2–3 人月；难点是启发式阈值，不是行数。
- 我们只验证了“能出 MusicXML”，没有验证准确率（T-0008 原计划要 20 页拍照谱的 note-level 准确率）。本次输出的 MusicXML 里 **没有 `<time>` 拍号**，时值出现 8/12/16/24/32/48 混用；源曲是 6/8，输出明显不可直接使用。teaser 图（[`assets/oemer-teaser.jpg`](assets/oemer-teaser.jpg)）显示音符头/分组/小节线检测得不错，**弱点是后处理和 MusicXML 语义，不是分割模型**。
- 结论：模型可用，后处理需要重写 + 大量校对规则；不要按“翻译 4,000 行”估工期，要按“重写 + 调参 + 测试语料”估。

**⑤ 模型工程（medium）**

- opset 9、1,577/1,619 节点、大量 Cast/Transpose/Shape；ORT mobile 的精简 build 可能缺算子，需要 full mobile build 或自定义 op 集。
- 固定 batch=1 对 `unet_big` 直接改维度会 `ShapeInferenceError`；移动端要固定 shape，得从 Keras 重导或做图手术。
- CoreML EP 在 Mac 上没有实质加速；iPad 需要真机跑 `CoreMLExecutionProvider` 并检查分区日志。
- 建议产物：`model_fp32.onnx`（现在这两个）+ 一个 `model_int8.onnx`（QDQ 量化）+ 一个固定 shape 的移动版；三者都要过同一套回归图。

**⑥ 分发与仓库体积（low，但已处理）**

- 137.4 MiB 权重不进 git；`core/omr/models/FETCH.md` 给了 curl + SHA256；`.gitignore` 已忽略 `*.onnx` / `*.model`。
- 正式分发建议 Release / CDN / On-Demand Resources，不要依赖开发者本地文件。

### 6.2 结论

**oemer 能不能当主引擎？**

**按 2026-12-14 的证据：不能按原样当主引擎。**

它“能跑”的部分是实的：
- 两个 ONNX 在 onnxruntime 上跑通，输入输出、通道语义、预处理都核对过；
- 模型体积 104.2 MiB（ONNX）+ 33.3 MiB（SVM），可以分发；
- 分割质量从 teaser 看是像样的，音符头/分组/小节线基本都找到了；
- 代码 MIT，后处理可以合法重写。

但它“不能当主引擎”的三条也是实的：
1. **性能**：默认 123–125 s/页，15 s 预算差 8 倍；最激进的优化估算才摸到 12–17 s，且未验证。
2. **许可**：第一个模型的训练数据是非商用 CVC-MUSCIMA；MIT 不覆盖权重。
3. **吉他语义**：没有 TAB/指法/技巧，输出是钢琴大谱表。

**建议的决策路径：**

- **保留 oemer 作为“识别内核候选 / 原型”**，不要现在把它写死成产品主引擎。
- 用 **2 周**做三件事，任何一件失败就降级：
  1. iPad 真机（至少 M1/M2 一台）跑 `CoreMLExecutionProvider` + batch=1 + step=256/320，记录单页耗时和峰值内存；目标 ≤15 s，达不到就记录实际值。
  2. 法务确认 `1st_model.onnx` 的权重是否可以商用；不确认就不进发行包。
  3. 用 10–20 页真实古典吉他谱（五线谱 + TAB）跑准确率，确认 oemer 对单谱表/吉他记谱的召回；TAB 单独做。
- 如果三件事都过，oemer 可以作为主引擎的“五线谱识别”部分，TAB/指法另做；如果性能或许可任一不过，**转自研轻量模型**（用 DeepScores CC BY 4.0 训练一个更小的分割网，或把 oemer 蒸馏到 MobileNet-UNet），并把 OMR 改成“后台导入、1–2 分钟、进度条”的产品形态，而不是 15 s 交互。
- 不建议转 homr：它是 AGPL-3.0，和当前 Apache-2.0 路线冲突，且同样解决不了吉他语义。

**最大的坑：不是模型跑不跑得动，而是“模型能跑”被误当成“产品能上”。** 真正的坑是 **性能预算（8×）** 和 **权重许可（非商用）**；这两个都不是工程调优能单独解决的。

---

## 7. 复现

### 7.1 环境

本次验证的 Python 环境有一个坑：DSH 自带的 `python3` 带 hardened runtime（TeamID `NAN929V4UM`），而 `site-packages` 里的 `onnxruntime_pybind11_state.so` 是 ad-hoc 签名（无 TeamID），直接 import 会报：

```text
code signature ... not valid for use in process:
mapping process and mapped file (non-platform) have different Team IDs
```

这是 macOS 库校验，不是 onnxruntime 的问题。本次的绕法是：用 uv 的 cpython 3.12.13 建一个 `/tmp` venv，把 DSH 的 `onnxruntime` / `numpy` / `PIL` 复制进去（venv 的 python 是 ad-hoc 签名，不启用 library validation），然后：

```bash
python3 -m pip install "opencv-python-headless<5" scipy scikit-learn matplotlib typing_extensions
```

**OpenCV 必须 <5**：OpenCV 5.1 的 `cv2.HoughLinesP` 返回形状变了，oemer 0.1.8 的 `bbox.find_lines()` 会 `IndexError`；降到 4.14.0 后正常。这也说明 oemer 的依赖上限没有 pin 死，CI 里要锁 `opencv-python-headless<5`。

### 7.2 最小加载/检查

```python
import onnxruntime as rt, numpy as np
s = rt.InferenceSession("core/omr/models/unet_big/model.onnx",
                        providers=["CPUExecutionProvider"])
print([(i.name, i.shape, i.type) for i in s.get_inputs()])
print([(o.name, o.shape, o.type) for o in s.get_outputs()])
x = np.zeros((1, 256, 256, 3), dtype=np.uint8)   # 注意 uint8，无归一化
y = s.run(None, {s.get_inputs()[0].name: x})[0]
print(y.shape, y.dtype)  # (1,256,256,3) float32, softmax
```

### 7.3 端到端

```bash
# 把 oemer 0.1.8 源码放到 /tmp/oemer-run，按 FETCH.md 放好 checkpoints
PYTHONPATH=/tmp/oemer-run python3 -m oemer.ete page.jpg -o out/
```

oemer 的 `inference.py` 在 macOS 上默认用 `CoreMLExecutionProvider`；本次为了测 CPU 基线，临时把 run copy 改成 `["CPUExecutionProvider"]`。产品集成时不要改上游，按平台配置 EP。

### 7.4 测试图

- `figures/tabi.jpg`：<https://raw.githubusercontent.com/BreezeWhite/oemer/main/figures/tabi.jpg>
- `figures/tabi.png`：<https://raw.githubusercontent.com/BreezeWhite/oemer/main/figures/tabi.png>

两张都是 oemer 仓库的真实乐谱图，没有自绘。

---

## 8. 本次变更

| 路径 | 说明 |
|---|---|
| `core/omr/models/unet_big/model.onnx` | 本地文件，**被 .gitignore 忽略**，70,767,752 B |
| `core/omr/models/seg_net/model.onnx` | 本地文件，**被 .gitignore 忽略**，38,448,467 B |
| `core/omr/models/sklearn_models/*.model` | 本地文件，**被 .gitignore 忽略**，合计 34,897,157 B |
| `core/omr/models/unet_big/{arch.json,metadata.pkl}` | 小文件，可入库（metadata.pkl 被根 .gitignore 的 `**/*.pkl` 忽略） |
| `core/omr/models/seg_net/{arch.json,metadata.pkl}` | 同上 |
| `core/omr/models/FETCH.md` | 取模型 + SHA256 校验 + 分发建议 |
| `core/omr/models/.gitignore` | 忽略 `*.onnx` / `*.model` |
| `docs/handoff/oemer-spike.md` | 本报告 |
| `docs/handoff/assets/oemer-teaser.jpg` | 本次实测的检测结果缩略图（证据） |

没有修改 `contracts/`、`agents/`、`docs/adr/`、`README.md` 或其他 `core/` 模块；没有 git commit / push。

---

## 9. 追加实测：吉他谱（五线谱 + TAB）实图（2026-12-14，T-0008 评审轮）

A0 评审 T-0008 时补跑：把「真实出版吉他谱页」和「本仓合成样例页」分别喂给 `oemer==0.1.8`，
回答「吉他的『五线谱 + TAB』双谱表输入到底能不能直接吃」。环境在本机重建（原 `/tmp` 环境已清）：

```bash
uv venv --python ~/.local/bin/python3.12 venv
uv pip install --python venv/bin/python --no-deps "oemer==0.1.8"   # wheel 自带 checkpoints/*/arch.json、metadata.pkl 与 sklearn_models/*.model
uv pip install --python venv/bin/python numpy pillow onnxruntime scipy scikit-learn matplotlib tqdm typing_extensions "opencv-python-headless<5"
# onnxruntime-gpu 没有 macOS wheel，所以必须 --no-deps；两个 model.onnx 软链到 core/omr/models/
# 注意：oemer.ete 不会自动建 -o 输出目录，先 mkdir -p
```

> 输入说明：真实出版谱是 IMSLP/Wikimedia 上的 Sor Op.60 No.1 校订版（PPS 110330，©2012 Pierre Perol-Schneider），
> **只在本机做研究性测试，不入库**；页图与输出都留在 `/tmp/omrprobe/`，按上一段可复现。合成样例页就是 `../样本-吉他/lagrima.pdf`。

### 9.1 结果

| 输入 | 页内容 | 结果 | 耗时 | 关键事实 |
|---|---|---|---:|---|
| 真实出版谱 Sor Op.60 No.1 第 1 页（PDF→PNG 150 dpi，1240×1754） | 3 行「单谱表 + 6 线 TAB」+ 调弦示意 | **跑通**，产出 MusicXML（26,224 B）与 teaser | **109.89 s** | 见 9.2 |
| 合成样例 `lagrima.pdf` 第 1 页（1240×1754） | 4 行「五线谱 + TAB」 | **崩溃**：`symbol_extraction.parse_clefs_keys` → `bbox.merge_nearby_bbox` IndexError（空 bbox 未保护） | 119.70 s 后崩 | 检出 8 个谱表带（把 TAB 也算谱表） |
| 同上裁掉 TAB、只留 4 个五线谱系统（1240×470） | 4 个单谱表系统 | **同一处崩溃** | 113.68 s 后崩 | 合成样例的谱号/调号像素没进 seg 通道 3 → 空 bbox |
| 对照：oemer 自带 `tabi.png`（钢琴大谱表） | 2 谱表 | pipeline 走完；仅因 `-o` 目录未建在写文件一步 FileNotFoundError | 177 s（与上行并行抢 CPU） | 环境可复现 §3 的结论 |

CoreML EP 两次会话日志一致：`unet_big` 只把 **86/1577** 个节点交给 CoreML、`seg_net` 是 **94/1619**——其余回退 CPU。

### 9.2 真实吉他谱页的输出是错的（结构层面）

`omr/sor/sor-op60-real.musicxml` 的结构统计：

| 项 | 实测 | 应该是 |
|---|---|---|
| `part-name` / `staves` | `Piano` / `2` | 吉他单谱表（+ 独立 TAB） |
| 谱号 | 两个都是 **F（bass）** | 上谱表 G（8 下） |
| `<time>` 元素 | **0 个** | 4/4 |
| 小节数 | 16 | 16（对了） |
| 音符事件 | 94（67 个带音高 + 27 个休止） | 页面约 16 小节、每小节 4 个四分音符上下 |
| 时长类型 | 63 个 quarter + 4 个 half | 有全/二分/八分等 |
| 音高分布 | 以 **B2(12)、E3(9)、D3(7)、F3(7)、G3(7)** 为主 | 页面上是 C 大调、旋律在 G3–C5 一带 |

teaser 图（`omr/sor/sor-op60-real_teaser.png`）直接显示了原因：**每个 TAB 谱表开头都被标了 `F_CLEF`**——
oemer 把 6 线 TAB 当成第二个（低音）谱表，TAB 里的品位数字被当成符头参与音高计算，于是音高分布被低音数字污染。

### 9.3 结论（给 ADR-011 的证据）

1. **oemer 能「跑通」真实吉他谱页，但结果结构性错误**：TAB 被当第二谱表、谱号全错、无拍号、音高分布不对。
   → 吉他谱（含 TAB）**必须先做版面切分**，把 TAB 系统从谱面拆出去；TAB 走独立管线（T-0507B），五线谱系统才可能喂 oemer。
2. **后处理很脆弱**：同一个后处理在我们的合成样例页上直接 `IndexError`（空 bbox 路径没保护），
   说明这 4,186 行启发式在移植为 Kotlin 时必须重写异常路径并配回归语料——不能按「翻译 4,000 行」估工期。
3. **CoreML 只接住 5%–6% 的节点**（86/1577、94/1619），Mac 上两次观测一致；「iPad ANE 会加速」仍无证据，
   真机耗时仍必须实测。
4. **耗时同量级**：真实吉他页 109.89 s/页（Mac CPU、默认参数，比钢琴页 123–125 s 略快），仍远超 15 s 交互预算。
