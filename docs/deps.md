# 依赖与许可登记表

**引入任何第三方库、组件或模型权重之前，先在这里查一行；表里没有的，加一行再引入。** 这是 G0 提交门的第 8 条红线，也是 [ADR-003](adr/README.md) 的执行载体。

结论只分三档：

| 标记 | 含义 | 许可类型 |
|---|---|---|
| 🟢 **可搬** | 复制进本仓库、修改、随产品分发、商用，都允许。义务只有一条：保留对方的版权声明与许可证原文，并在本表登记。 | MIT / BSD-2 / BSD-3 / Apache-2.0 / ISC / Zlib / Unlicense |
| 🟡 **只隔离** | 代码不得进入 `client/` 与 `core/`。GPL / AGPL 只能放在 `services/` 下以独立进程运行，经 HTTP / gRPC / CLI 通信；LGPL 只能动态链接并允许用户替换该库。 | LGPL-2.1 / LGPL-3.0 / GPL-2.0 / GPL-3.0 / AGPL-3.0 / MPL-2.0（可链接，改动需回流） |
| 🔴 **不用** | 商业授权、仅研究/非商业、来源不明、仓库里没有 LICENSE 文件、带用途或地区限制。 | 各种自定义「社区许可」、SSPL、BUSL、CC-BY-NC |

> 本表的许可证以各项目 `LICENSE` 文件为准，结论需在**实际引入时复核一次**并记下版本号。项目改许可不是没有先例（如部分库从 MIT 转 BSL）。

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
| ONNX Runtime | 模型推理运行时（端上与服务端都能用） | MIT |
| TensorFlow Lite | 端上推理运行时 | Apache-2.0 |
| whisper.cpp | 语音/音频转写，体积小可端上跑 | MIT |
| PaddleOCR | 文字检测与识别（谱面文字、标题、作曲者） | Apache-2.0 |
| Tesseract | OCR 备选 | Apache-2.0 |
| FastAPI / uvicorn | 服务端胶水层 | MIT / BSD-3-Clause |

### 🟡 只隔离 —— 能用，但守住边界

| 库 / 组件 | 用途 | 许可证 | 怎么用 |
|---|---|---|---|
| Audiveris | OMR（糊谱 → MusicXML） | AGPL-3.0 | **仅服务端独立进程**，禁止进 `client/`、`core/`，禁止随安装包分发 |
| Verovio | MEI/MusicXML 排版（可当对照参考） | LGPL-3.0 | 动态链接，允许替换；或同样放服务端 |
| FluidSynth | SoundFont 音源合成 | LGPL-2.1 | 动态链接，允许替换 |
| LilyPond | 排版引擎（学习对象） | GPL-3.0 | **只读不搬**：学它的对齐与断行算法，不复制代码 |
| MuseScore | 排版与指法参考 | GPL-3.0 | 同上，只读不搬 |

### 🔴 不用 —— 看着免费，碰了要付代价

| 库 / 组件 | 用途 | 许可证 | 替代 |
|---|---|---|---|
| aubio | 基频、起音检测 | GPL-3.0 | librosa（ISC）/ 自写概率 YIN |
| Essentia | 音频分析全家桶 | AGPL-3.0 | librosa + 自研 |
| Ultralytics YOLO | 目标检测（谱面元素定位） | AGPL-3.0 | ONNX Runtime + 自训/宽松许可权重 |
| MuPDF | PDF 渲染 | AGPL-3.0 | PDFium（BSD-3-Clause） |
| MuseScore 官方 SoundFont | 音源 | 单独授权，禁商用分发 | 自购授权 / 公有领域音源采样 |
| 各类「仅研究」权重 | OMR、版面分析 | 非商业 | 找 Apache-2.0 / MIT 版本，或服务端自建 |

## 模型权重另行登记

模型的许可证与代码库无关，**必须单独记一行**。「免费下载」不等于「可以打包分发」或「可以商用」。

| 权重 | 用途 | 许可证 | 结论 |
|---|---|---|---|
| Whisper（tiny / base / small） | 音频转写 | MIT | 🟢 可端上 |
| PaddleOCR 检测/识别模型 | 谱面文字 | Apache-2.0 | 🟢 可端上 |
| Qwen 系列（Apache 版本） | 辅助理解 | Apache-2.0 | 🟢 需核实具体版本条款 |
| 通用 ONNX 小模型（自训） | 元素分类 | 自有 | 🟢 |
| Llama 系列 | — | 自定义社区许可（含用户量与用途限制） | 🔴 暂不引入 |
| 各类扩散模型变体 | — | 多为非商业 | 🔴 不用 |

## 登记格式

新增一行时写清五件事：**名称 / 版本号 / 用途 / 许可证 / 落在哪个目录**。缺任何一项，视为未登记，提交门可拒。

```
- VexFlow 4.2.x | 五线谱渲染 | MIT | client/render/
```
