# 依赖与许可登记表

**引入任何第三方库、组件或模型权重之前，先在这里查一行；表里没有的，加一行再引入。** 这是 G0 提交门的第 8 条红线，也是 [ADR-003](adr/README.md) 的执行载体。

结论只分三档：

| 标记 | 含义 | 许可类型 |
|---|---|---|
| 🟢 **可搬** | 复制进本仓库、修改、随产品分发、商用，都允许。义务只有一条：保留对方的版权声明与许可证原文，并在本表登记。 | MIT / BSD-2 / BSD-3 / Apache-2.0 / ISC / Zlib / Unlicense |
| 🟡 **只隔离** | 代码不得进入 `client/` 与 `core/`。GPL / AGPL 只能放在 `services/` 下以独立进程运行，经 HTTP / gRPC / CLI 通信；LGPL 只能动态链接并允许用户替换该库。 | LGPL-2.1 / LGPL-3.0 / GPL-2.0 / GPL-3.0 / AGPL-3.0 / MPL-2.0（可链接，改动需回流） |
| 🔴 **不用** | 商业授权、仅研究/非商业、来源不明、仓库里没有 LICENSE 文件、带用途或地区限制。 | 各种自定义「社区许可」、SSPL、BUSL、CC-BY-NC |

> 本表的许可证以各项目 `LICENSE` 文件为准，结论需在**实际引入时复核一次**并记下版本号。项目改许可不是没有先例（如部分库从 MIT 转 BSL）。

> **2027-01-01 许可更新**：应用主体许可改为 **CC BY-NC 4.0（禁止商业用途）**，取代原 Apache-2.0；必须保留原作者署名及本许可声明，未经作者书面许可不得用于任何商业目的或直接/间接获利。第三方组件、模型与标注其他许可的派生文件（如 PDFBox-Android、Copisteria 代码、homr 派生文件）保留各自原有许可。产品识谱主链与在用的具体模型/组件见下文「模型与当前使用清单」。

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
| 旧 OMR 归档代码 | 仅历史对照；不在当前产品运行链或发行包，也不再作为新功能依赖 | 原 AGPL-3.0 + app permission（仅适用于未清理归档） | 不作为候选；不进入 App，旧源码许可头保留至归档清理 |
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

## 模型与当前使用清单

**截至 2026-12-22，当前实际使用的模型与第三方组件如下。** 模型代码、模型权重与在线 API 服务是三件事：采用前分别核对版本、许可与服务条款，并在本表登记。

| 名称 | 版本 / 模型 ID | 用途 | 许可与调用方式 | 落点 |
|---|---|---|---|---|
| **DeepSeek-V4.1-Flash**（DeepSeek Flash） | 默认 API 模型 ID `deepseek-flash`；服务端具体快照以 DeepSeek 公告为准 | 默认识谱多模态模型：读谱、差异校准、复核 | **MIT License**（模型代码与权重；[官方模型卡](https://huggingface.co/deepseek-ai/DeepSeek-V4.1-Flash)、[许可原文](https://huggingface.co/deepseek-ai/DeepSeek-V4.1-Flash/blob/main/LICENSE)）；本应用经用户配置的 API 调用，**不随包分发模型权重**，API 服务与计费适用 DeepSeek 条款 | `core/llmomr/`、`ios/app/src/commonMain/kotlin/com/guitarscore/app/llm/`、`ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/LlmOmrAdapter.kt`；配置在应用私有目录，不入仓库 |
| PDFBox-Android | 2.0.27.0 | 安卓原谱页面整理（页序、旋转、移除页） | Apache-2.0；AAR 随安卓端打包 | `ios/app/src/androidMain`（依赖仅安卓） |
| Apache PDFBox | 3.0.5 | 识别 CLI/离线工具的 PDF 页渲染 | Apache-2.0；仅 JVM 工具，不进 App 包 | `tools/recognition-cli/`、`tools/llm-omr/` |

### 调用与分发边界

- 本软件不自建识别服务端；默认使用用户配置的 DeepSeek API，也可在设置中改接其他兼容端点或模型。云端模型会在用户配置并识别时收到当前待识页图，不能对外声称「全离线」。
- 模型权重不随 App 分发。改接其他模型时，其代码、权重、服务与计费分别适用对应模型卡和服务条款；不得把任意模型名都写成已在本应用内可用。
- 仅研究/非商业权重不得随包分发；如将来要在端上内置模型，必须单列其版本、权重许可、来源与安装包落点，不能沿用旧条目或默认可用。
- 旧 OMR 引擎、ONNX 运行时与相关权重已退出产品运行链和安装包，不再作为新引入候选；仓库内尚未清理的旧归档源码保留各自原有 LICENSE，清理按既定计划另行执行。相关旧实验、ADR 与手稿是历史记录，不代表当前状态。
- 应用安装包的「关于与许可」页只列当前在用的应用许可、模型与组件；应用主体为 CC BY-NC 4.0（禁止商业用途，[LICENSE](../LICENSE)）。

## 登记格式

新增一行时写清五件事：**名称 / 版本号 / 用途 / 许可证 / 落在哪个目录**。缺任何一项，视为未登记，提交门可拒。

```
- VexFlow 4.2.x | 五线谱渲染 | MIT | client/render/
```
