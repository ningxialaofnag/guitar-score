# 五线谱识别准确率初测：20 页自建语料与可重跑流水线（T-0008）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 前情：ADR-011 裁决后 T-0008 改为「五线谱识别准确率初测（20 页自建样本，清晰谱与老教材各半）」。
> 本批交付 20 页自建语料、真值导出与对比工具，并跑出**初值**；结论与限制见 §4。

## 1. 做了什么

| 类型 | 文件 | 内容 |
|---|---|---|
| 新验证模块 | `tools/omr-corpus/` | 纯 JVM 装配/验证模块（不是业务模块，`core/` 零平台依赖不变）：`build.gradle.kts`、`Main.kt`、`compare.py`、`prepare_corpus.py`、`render_pages.sh`、`run_omr.sh`、`sources.tsv`、`README.md` |
| 真值导出 | `omr-corpus truth --score <musicxml> --out <tsv>` | 解析 MusicXML，导出**印出**音符（不按反复展开）：小节、onset、时值、发声音高 MIDI；休止符跳过 |
| 真实模型评测 | `omr-corpus recognize --page <png> --models ... --gsvm ... --out <tsv>` | 复用 `tools/omr-onnx` 的 `OnnxRuntimeOmrSession` + `core/omr` 的 `OmrPageRecognizer`，接 4 个 GSVM 权重（clef/sfn/rests/rests_above8），输出 PAGE 与 NOTE 行（含用时、系统数、谱号读数、时值/符号/休止符分布；新增 `--threads` 限制 intra-op 线程、`--id` 指定页号） |
| 语料生成 | `prepare_corpus.py`、`render_pages.sh` | 20 份 MusicXML 用 `:ui:preview` 渲染 1240×1754 白底页 → 裁掉空白 → `clear/p01–p10` 清晰页；p11–p20 叠加**合成退化**（旋转 ±1.6°、泛黄纸面/污渍、高斯模糊、噪声、降分辨率到 0.78–0.90、JPEG 55–75）→ `oldbook/p11–p20` |
| 对比 | `compare.py` | 音符级 P/R/F1（按 `(小节, 发声音高)` 多重集）、小节级准确率（同小节多重集完全一致）、时值准确率（仅对命中配对；WHOLE/HALF/QUARTER 判，八分及更短/UNKNOWN 视为不可判），输出 `report.md`/`report.json` |
| 单测 | `tools/omr-corpus/src/test/.../TruthDumpTest.kt` | 2 个用例：8 列/顺序/音高范围；反复样例**印出 65 音而不是展开 105 个线性事件** |

模型（`core/omr/models/unet_big`、`seg_net`）与 4 个 GSVM 权重（`/tmp/gsvm`）都不进仓库，仍为**仅研究**（ADR-011），不得进 Apache-2.0 发行包。

## 2. 20 页语料

20 份源谱（`tools/omr-corpus/sources.tsv`）各只占 1 页：5 首黄金集、10 段技术路线练习、
4 份 MusicXML 样例、1 份转谱示例。清晰集 p01–p10，老教材退化集 p11–p20：

| 页 | 集 | 源谱 | 图像尺寸 | 小节 | 真值音符 |
|---|---|---|---|---:|---:|
| p01 | clear | sor-op60-no1-c-major.musicxml | 1232x428 | 16 | 64 |
| p02 | clear | tarrega-lagrima-e.musicxml | 1234x445 | 16 | 70 |
| p03 | clear | tarrega-adelita-e-minor.musicxml | 1233x430 | 16 | 84 |
| p04 | clear | sor-b-minor-study.musicxml | 1232x433 | 16 | 89 |
| p05 | clear | giuliani-op1-no1-c-major.musicxml | 1233x428 | 16 | 64 |
| p06 | clear | 01-single-line-scale.musicxml | 328x233 | 2 | 8 |
| p07 | clear | 02-alberti-arpeggio.musicxml | 328x233 | 2 | 8 |
| p08 | clear | 03-dense-four-note-chords.musicxml | 231x237 | 2 | 16 |
| p09 | clear | 04-open-four-note-chords.musicxml | 231x248 | 2 | 16 |
| p10 | clear | 05-melody-and-bass.musicxml | 282x250 | 2 | 10 |
| p11 | oldbook | 06-cross-measure-tie.musicxml | 227x208 | 2 | 6 |
| p12 | oldbook | 07-partial-barre.musicxml | 216x199 | 2 | 10 |
| p13 | oldbook | 08-high-position.musicxml | 352x218 | 4 | 16 |
| p14 | oldbook | 09-slide-and-ornament.musicxml | 285x236 | 2 | 10 |
| p15 | oldbook | 10-real-excerpt.musicxml | 430x214 | 4 | 23 |
| p16 | oldbook | omitted_accidentals.musicxml | 446x193 | 4 | 15 |
| p17 | oldbook | repeats_voltas_ds_al_coda.musicxml | 1082x401 | 16 | 65 |
| p18 | oldbook | simple_monophonic.musicxml | 522x214 | 8 | 16 |
| p19 | oldbook | three_voices.musicxml | 581x226 | 4 | 31 |
| p20 | oldbook | transcribed-demo.musicxml | 364x193 | 4 | 12 |

说明：
- 渲染器 `:ui:preview` 的页面只在上方排 1–2 行谱，空白很大；`prepare_corpus.py` 按内容包围盒裁剪
  （保留 40 px），因此 2 小节练习页裁完只有 231×233 左右的窄图。OMR 预处理会缩放到约 3.675M 像素。
- **oldbook 是合成退化，不是真实旧书扫描件**；它只制造偏色/旋转/模糊/噪声/低清晰度，
  不等于真实老教材的印刷缺陷、手写批注、装订阴影等。

## 3. 准确率初值

**状态：20 页全量跑批进行中；下面是已完成的前 5 页（清晰集 p01–p05）阶段性首值。**
对比脚本对未完成的页按 `missing` 计、不计入分母；下表可复现于 `/tmp/omr-corpus/report/`。

| 页 | 集 | 真值音符 | OMR 音符 | 命中 | 精确率 | 召回率 | F1 | 小节对/总 | 时值对/命中 | 谱号读数 |
|---|---|---|---|---|---|---|---:|---:|---:|---|---|---|
| p01 sor-op60-no1 | clear | 64 | 59 | 29 | 0.492 | 0.453 | 0.472 | 1/16 | 0/29 | 2×TREBLE_8VB |
| p02 lagrima | clear | 70 | 57 | 31 | 0.544 | 0.443 | 0.488 | 0/16 | 0/31 | 1×TREBLE_8VB |
| p03 adelita | clear | 84 | 62 | 29 | 0.468 | 0.345 | 0.397 | 0/16 | 0/29 | 1×TREBLE_8VB |
| p04 sor-b-minor | clear | 89 | 70 | 12 | 0.171 | 0.135 | 0.151 | 0/16 | 0/12 | 2×TREBLE_8VB（含 1 个 UNKNOWN 符号） |
| p05 giuliani-op1-no1 | clear | 64 | 60 | 25 | 0.417 | 0.391 | 0.403 | 1/16 | 0/25 | 2×TREBLE_8VB |
| **小计（5 页）** | clear | **371** | **308** | **126** | **0.409** | **0.340** | **0.371** | **2/80 = 0.025** | **0/126** | — |

单页用时（串行、默认线程）：p05 122.3 s、p01 119.0 s；p02–p04 在 4 路×4 线程抢核下为 553–579 s。

观察：
- 谱号全部读成 `TREBLE_8VB/0`（吉他高音谱号，正确）；本批渲染页的谱号没有出现 `omr-onnx.md` 里真实
  出版页那种 G→F 误判。
- 音符级 F1 0.15–0.49（5 页合计 0.371），小节级只有 2/80 完全正确：小节线检出偏少/偏位，
  p02–p04 的 OMR 小节只有 12 个（真值 16），且 OMR `measureIndex` 只到 8 左右，说明**小节映射**
  是最先崩的一环，音符级也受连带影响。
- 时值判出率约 1%（几乎全是 UNKNOWN），命中里的时值正确率 0/126。
- p04（89 个音、2 行）最差（F1 0.151），notes 数 70 但命中仅 12，出现大量重复/错位音高；
  需要按音高错位类型再拆因。
- 清晰页已是这种水位；10 页 oldbook 的退化版本还在排队跑，预期更低。

> 完整 20 页（10 clear + 10 oldbook）跑完后更新本表与结论；串行约 2 分钟/页。

## 4. 结论与 T-0008 状态

- **初值（清晰集前 5 页）**：音符级 F1 ≈ 0.37（0.15–0.49）、小节级 2.5%、时值基本判不出。
  与「辅助草稿 + 人工校对」的产品定位距离明确，不建议任何自动化文案；20 页全量结论待跑完。
- **T-0008 保持 doing 的理由**：(1) 20 页只完成 5 页；(2) 即便 20 页跑完，oldbook 集是合成退化、
  **不是真实老教材扫描件**，还需要真实扫描件与人工真值才能关闭本卡。
- 已交付的可复跑流水线（渲染 → 裁剪/退化 → 真值 → 真实模型识别 → 对比）可以持续用于后续
  算法迭代与 20 页复测；两个单测钉住真值口径（印出音符、反复不展开）。
- 本批不改 OMR 算法；暴露出的优先级：小节线/小节映射 → 符头去噪（真实页 1–3 px 碎片）→ 时值
  （符干/符梁）→ 谱号/调号在真实出版页上的误判（沿用 `omr-onnx.md` 的缺口清单）。

## 5. 复现与限制

复现命令见 `tools/omr-corpus/README.md`。单页真实模型识别约 2 分钟（CPUExecutionProvider，12 核默认线程）；
20 页用 `OMR_THREADS=4`、4 路并行约需 20–30 分钟（`run_omr.sh` 支持断点续跑，已有非空 TSV 跳过）。

限制：
- 对比只按（小节，发声音高）多重集，不比较 onset/voice、不比较符干/符尾/连线/附点、不比较指法；
- OMR 的 note 顺序是版面抽取顺序（按音高/位置分组），不是阅读顺序；对比不受影响，但
  `OmrPageReading.notes` 作为「乐谱顺序」使用时需要调用方按小节+位置重新排序（记录在案，未改核心）；
- 时值只统计 OMR 能判出的 WHOLE/HALF/QUARTER；本初测中 UNKNOWN 占绝大多数，所以时值指标只说明
  「这次几乎判不出时值」，不代表节奏算法完全无效；
- 真实老教材扫描件 10 页仍缺；本初测的 oldbook 集只是合成退化，**不能替代真实扫描件**。
