# 依赖与许可登记表

**引入任何第三方库、组件或模型权重之前，先在这里查一行；表里没有的，加一行再引入。** 这是 G0 提交门的第 8 条红线，也是 [ADR-003](adr/README.md) 的执行载体。

结论只分三档：

| 标记 | 含义 | 许可类型 |
|---|---|---|
| 🟢 **可搬** | 复制进本仓库、修改、随产品分发、商用，都允许。义务只有一条：保留对方的版权声明与许可证原文，并在本表登记。 | MIT / BSD-2 / BSD-3 / Apache-2.0 / ISC / Zlib / Unlicense |
| 🟡 **只隔离** | 代码不得进入 `client/` 与 `core/`。GPL / AGPL 只能放在 `services/` 下以独立进程运行，经 HTTP / gRPC / CLI 通信；LGPL 只能动态链接并允许用户替换该库。 | LGPL-2.1 / LGPL-3.0 / GPL-2.0 / GPL-3.0 / AGPL-3.0 / MPL-2.0（可链接，改动需回流） |
| 🔴 **不用** | 商业授权、仅研究/非商业、来源不明、仓库里没有 LICENSE 文件、带用途或地区限制。 | 各种自定义「社区许可」、SSPL、BUSL、CC-BY-NC |

> 本表的许可证以各项目 `LICENSE` 文件为准，结论需在**实际引入时复核一次**并记下版本号。项目改许可不是没有先例（如部分库从 MIT 转 BSL）。

> **2026-12-15 许可例外（ADR-030）**：识别引擎 homr 1.0.0 的代码为 AGPL-3.0 并附 **homr app permission**，权重为 **CC BY-SA 4.0**。作者已接受「主体 Apache-2.0 + homr 派生文件保持 AGPL」；从 homr 拷贝/翻译的 Kotlin 文件直接放在 `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/homr/`，**不按上面的「AGPL 不得进 core」隔离**，但必须保留 `AGPL-3.0-or-later` + app permission 许可头并随仓库提供对应源码。声明见 `core/omr/LICENSE-HOMR.md` 与 `docs/handoff/omr-homr-license.md`。此例外只覆盖 homr，不适用于其他 AGPL/GPL 库。

## 候选清单（按本项目方向）

### 🟢 可搬 —— 这些随时能用

| 库 / 组件 | 用途 | 许可证 |
|---|---|---|
| VexFlow | 五线谱渲染（六线谱要自绘，但事件与排版模型可复用） | MIT |
| OpenSheetMusicDisplay | MusicXML → 渲染，工程化程度高 | BSD-3-Clause |
| abcjs | ABC 记谱解析与渲染 | MIT |
| music21 | 乐理分析、MusicXML 读写（Python，适合做校验工具） | BSD-3-Clause |
| PDFium（经 pdfrx / pdfium_flutter） | PDF 渲染 | BSD-3-Clause |
| librosa | 音频特征、起音、节拍（Python，做离线分析与标定工具） | ISC |
| ONNX Runtime | 模型推理运行时（端上） | MIT |
| ONNX Runtime Java 1.20.0 | 真实模型 JVM 验证：`tools/omr-onnx`（T-0507）；MIT，jar 约 93 MB 不进仓库；core/ 不依赖 | MIT |
| PDFBox-Android 2.0.27.0 | 安卓原谱页面整理（已保存 PDF 的页序、旋转、移除页）；落点 `ios/app/src/androidMain`（Gradle `pdfbox-android`，3.2 MB AAR，仅安卓） | Apache-2.0 |
| TensorFlow Lite | 端上推理运行时 | Apache-2.0 |
| whisper.cpp | 语音/音频转写，体积小可端上跑 | MIT |
| PaddleOCR | 文字检测与识别（谱面文字、标题、作曲者） | Apache-2.0 |
| Tesseract | OCR 备选 | Apache-2.0 |
| kotlinx-coroutines-core 1.10.2 | KMP 协程（S2 模型调用器 suspend 编排；`core/recognition`，`core/llmomr` 已用同版本） | Apache-2.0 |
| FastAPI / uvicorn | 服务端胶水层（**本项目不用**，无服务端） | MIT / BSD-3-Clause |

### 🟡 只隔离 —— 能用，但守住边界

| 库 / 组件 | 用途 | 许可证 | 怎么用 |
|---|---|---|---|
| Audiveris | OMR（糊谱 → MusicXML） | AGPL-3.0 | 🟡 **仅在改 AGPL 路线下可用**：安卓可跑（ART 执行 Java 字节码），iOS 不可；无服务端 |
| **homr 1.0.0（代码）** | OMR 完整管线（谱表检测/去透视、staff relations、transformer encoder/decoder、数字、cleanup、MusicXML）；Kotlin 移植在 `core/omr/.../homr/` | **AGPL-3.0 + homr app permission** | **例外（ADR-030）**：不隔离；派生文件保留 AGPL-3.0-or-later + app permission 头并随仓库提供源码；App 关于页与随包 Licenses 展示 `Uses homr ... AGPL-3.0` |
| Verovio | MEI/MusicXML 排版（可当对照参考） | LGPL-3.0 | 动态链接、允许替换；移动端静态打包需评估 |
| FluidSynth | SoundFont 音源合成 | LGPL-2.1 | 动态链接，允许替换 |
| LilyPond | 排版引擎（学习对象） | GPL-3.0 | **只读不搬**：学它的对齐与断行算法，不复制代码 |
| MuseScore | 排版与指法参考 | GPL-3.0 | 同上，只读不搬 |

### 🔴 不用 —— 看着免费，碰了要付代价

| 库 / 组件 | 用途 | 许可证 | 替代 |
|---|---|---|---|
| aubio | 基频、起音检测 | GPL-3.0 | librosa（ISC）/ 自写概率 YIN |
| Essentia | 音频分析全家桶 | AGPL-3.0 | librosa + 自研 |
| Ultralytics YOLO | 目标检测（谱面元素定位） | AGPL-3.0 | **本项目不可用**（无服务端）；改用 YOLOX / RT-DETR / PP-YOLOE（均 Apache-2.0，能力同级） |
| MuPDF | PDF 渲染 | AGPL-3.0 | PDFium（BSD-3-Clause） |
| MuseScore 官方 SoundFont | 音源 | 单独授权，禁商用分发 | 自购授权 / 公有领域音源采样 |
| 各类「仅研究」权重 | OMR、版面分析 | 非商业 | 找 Apache-2.0 / MIT 版本，或服务端自建 |

## 模型权重另行登记

模型的许可证与代码库无关，**必须单独记一行**。「免费下载」不等于「可以打包分发」或「可以商用」。

### 本项目没有服务端，所以只有一条路

**本软件不设服务端、全离线运行。** 这一条砍掉了「放服务器隔离」这个常用解法，只剩端上一条路：

| 用法 | 能否采用 |
|---|---|
| 权重打包进 App，端上推理 | ✅ 唯一位置 |
| 权重跑在远端服务器，App 走 HTTP | ❌ 违反产品约束（不做服务端） |
| 调用第三方云 API（OCR / OMR） | ❌ 同上：需要联网，且把用户谱面传出去 |
| 仅研究 / 非商业权重 | ❌ 一律不用 |

**端上能放什么，取决于主仓库选哪条许可证路线（2026-12-15 起为混合许可）：**

- **现状（ADR-003 + ADR-030）**：主体 Apache-2.0；识别采用 homr（AGPL-3.0 附 app permission，派生文件保持 AGPL 并公开源码）+ 官方 ONNX 权重（CC BY-SA 4.0，署名）；除此之外仍只能放 MIT / Apache-2.0 / BSD 的权重。
- **纯 AGPL-3.0（无 app permission）**：不适用；不要借 homr 例外放行其他 AGPL/GPL 库（如 Audiveris、YOLO）。

### 按任务看，本项目的真实需求

| 任务 | 宽松解（能进 App） | 只能服务端的 | 判断 |
|---|---|---|---|
| **谱面符号识别（OMR）** | **homr 1.0.0**（AGPL-3.0 附 app permission；权重 CC BY-SA 4.0）——见 ADR-030 例外 | —（不做服务端） | 已采用；oemer 降为参照实现，不进发行包 |
| 谱面几何（五线检测、歪斜矫正、行分割） | OpenCV（Apache-2.0）+ 投影/形态学，**不需要模型** | — | 传统 CV 就够 |
| 谱面元素定位（符头、符干、连音线） | YOLOX / RT-DETR / PP-YOLOE（均 Apache-2.0） | — | 有同级宽松替代 |
| 谱面文字（标题、作曲者、速度记号） | PaddleOCR / Tesseract（均 Apache-2.0） | — | 直接用 |
| 音频起音、音高、节奏 | librosa（ISC）+ Basic Pitch（Apache-2.0） | — | 直接用 |
| 指法生成 | —— 不需要模型，规则 + 搜索 | — | 见 ADR-007 |

**结论（2026-12-15）：OMR 已按 ADR-030 采用 homr 的许可例外，端上离线推理，不再走服务端；其余任务全部有 Apache-2.0 / ISC 的现成解，直接打包进 App。**

### 一个必须纠正的误解：「自研模型」≠「从零训练」

- **从零训练通用视觉/OMR 大模型**：确实做不了，也不该做。
- **用现成宽松骨干 + 少量自有数据微调**：几十到几百张标注，几天到两周。这是「调参 + 标数据」，不是「研发大模型」。
- **传统 CV**：五线谱是强结构图像，投影、连通域、形态学、霍夫变换往往比深度学习更稳、更快、更可解释。**Audiveris 本身就是传统 CV + 符号匹配，不是神经网络**——所以它在服务器上跑不需要 GPU。
- **买 API**：按量付费的商业 OCR / OMR，零许可风险、零训练成本。贵，但省人。

### 权重清单

| 权重 | 用途 | 许可证 | 结论 |
|---|---|---|---|
| Whisper（tiny / base / small） | 音频转写 | MIT | 🟢 可端上 |
| PaddleOCR 检测/识别 | 谱面文字 | Apache-2.0 | 🟢 可端上 |
| YOLOX / RT-DETR / PP-YOLOE | 元素定位 | Apache-2.0 | 🟢 可端上，需微调 |
| Basic Pitch | 起音/音高 | Apache-2.0 | 🟢 可端上 |
| **homr 模型 6 个 ONNX**（segnet、encoder、decoder、staff relations、staff pieces、numbers；官方未修改，SHA-256 见 `docs/handoff/omr-engine-benchmark.md` §1.1） | 谱表检测/关系、符号识别、数字 | **CC BY-SA 4.0**（署名；修改版同许可公开） | 🟡 已采用（ADR-030）：App 关于页与随包 Licenses 署名；训练数据条款待法务确认 |
| **oemer 权重 `unet_big/model.onnx`**（oemer 0.1.8 Release `checkpoints`，SHA256 见 `core/omr/models/FETCH.md`） | 五线谱线/符号分割 | 代码 MIT；**权重受训练数据限制**：上游 README 写 1st model 用 CvcMuscima-Distortions 训练，CVC-MUSCIMA 下载条款为「non-commercial and research purposes only」，MIT 不覆盖权重 | 🔴 **仅研究/原型**：不进 Apache-2.0 发行包；本地原型可用。商用前需版权方书面确认（T-0008 / ADR-011） |
| **oemer 权重 `seg_net/model.onnx`** | 符头/符干/谱号等分割 | 代码 MIT；训练数据 DeepScores-extended（DeepScoresV2 经 API 核实为 CC BY 4.0，可商用但需署名） | 🟡 权重许可较 unet 清楚，但与 unet 同链使用，整体仍受上一行约束 |
| **oemer SVM 分类器**（`sklearn_models/*.model`：clef/rests/rests_above8/sfn） | 谱号/休止符/升降号分类（推理期用） | 随 oemer 仓库分发（MIT）；**训练数据未在报告中标明** | 🟡 待确认（不作为独立引入项；随权重链一起评估） |
| Audiveris 内置分类器 | 符号识别 | AGPL-3.0 | 🟡 仅 AGPL 路线；安卓可跑，iOS 不可 |
| Ultralytics YOLO 系列 | 检测 | AGPL-3.0 | 🔴 不可用；端上用 YOLOX 等 Apache 替代 |
| Qwen 系列 | 辅助理解 | **逐版本不同**：部分 Apache-2.0，部分自有许可 | 🟡 用前查该版本 LICENSE |
| Llama 系列 | — | 自定义社区许可（允许商用但有条件：月活阈值、署名、不得用于训练竞品） | 🟡 逐条核，非必要不引入 |
| 各类扩散模型变体 | — | 多为非商业 | 🔴 不用 |

## 登记格式

新增一行时写清五件事：**名称 / 版本号 / 用途 / 许可证 / 落在哪个目录**。缺任何一项，视为未登记，提交门可拒。

```
- VexFlow 4.2.x | 五线谱渲染 | MIT | client/render/
```
