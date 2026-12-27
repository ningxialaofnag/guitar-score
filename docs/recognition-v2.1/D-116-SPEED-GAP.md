# D-116 · 单页识别速度独立台账（只登记，不修；方向待查，未验证）

- **日期**：2026-12-27。**来源**：用户 2026-12-27 指示——把“快不快”从 D-053 拆出去单独立号；本轮只“查方向”，不“修”。
- **范围**：只管速度（G-B「同一最终候选包、最终设备上，从用户确认『开始识别』到『校对乐谱』首屏可操作」的全链路墙钟，验收页最慢值也必须 ≤10.0 秒；原文见 [REFINEMENT-PLAN §2](REFINEMENT-PLAN.md)）。**不管认得对不对**——正确性仍是 D-053（唯一 running），D-116 不改 D-053 的队列、验收标准或口径一个字。
- **状态**：只登记，不修。下面五条全部是「**待查、未验证**」，只进档案，不改产品行为、不写进验收结论。

## 一、现在什么水平（已有实测，只引用，未新测）

### 真 iPad（唯一验收口径来源；最后实测 2026-12-25）

来源：[D-053 精修记录 §155–§156](evidence/refinement-5-d053-2026-12-23/README.md)（R208/R209；App `89a43ef2…`、host source `eeee3227…`、weights `0d62838e…22cd`、params `20a813f4…9b55`；真机 看谱PAD、临时 LAN 桥 `192.168.1.11:19000 → 127.0.0.1:18958`）。

| 页 | 到完整可校对（触点为起点） | 备注 |
|---|---|---|
| 第 7 页 | **9.80–9.85 秒** | 唯一 20fps 录屏完整定界且 ≤10.0 秒的页 |
| 第 8 页 | 11.90–12.00 秒 | 到校对，>10 秒 |
| 第 9 页 | 11.55–11.65 秒 | 到校对，>10 秒 |
| 第 10 页 | 10.60–10.70 秒 | 到校对，>10 秒 |
| 第 11 页 | 10.49–10.51 秒 | 到校对，>10 秒 |
| 第 12 页 | 16.85–16.95 秒 | 到校对，>10 秒（最慢） |
| 第 13 页 | — | 识别失败（fail-closed，D-053 时值缺口；不计速度页） |
| 第 14 页 | 首请求→末响应 11.9917 秒 | 4/4 HTTP200；无完整校对帧/截图，UI 完成未观测 |
| 第 15 页 | 未测 | — |
| 第 1–6 页 | 约 10.05–11.4 秒（仅诊断包围） | 第 2 页 10.052s、第 4 页 10.6–11.4s、第 5 页 10.483s（末响应）、第 6 页 9.452–10.372s 边界不能签认；第 1/3 页无完整校对帧 |

**结论：真 iPad 单页约 8–16.9 秒，多页 >10 秒，G-B 未达。** 整本 15 页无同包完整 20fps 取证。

### 模拟器 confirm→READY（仅开发定位，**不是 G-B**）

- 最近多轮**中位约 7.4–8.1 秒**：R209 7.369（7.354–9.607）、R210 7.372（7.357–9.789）、R211 7.682（7.359–10.977，3 页>10s）。
- 也有更差轮：R212 7.682、R214 **10.964**（8.288–14.899，10 页>10s）、R204 9.509（4 页>10s）。各轮范围约 5.7–11.0 秒不等。
- 来源：D-053 精修记录 §148（R202）、§152–§153（R204/205）、§158–§162（R210–214）及 `artifacts/after-slice1*/r*-app-timings.json`。

### 其它诊断数字（不可当验收）

- **R225 离线固定重放** `elapsed_ms`（[replay-summary.json](evidence/refinement-5-d053-2026-12-23/artifacts/after-slice185/replay63/replay-summary.json)）：63 请求 2.7–17.8 秒/系统（中位 5.47），按页合计 15.5–39.7 秒（中位 24.9）。**每请求是 CLI 另行起子进程/加载模型**，不能直接等同 App 常驻宿主。
- **R231 QA 实捕代理 upstream**（[r231-proxy-timings.jsonl](evidence/refinement-5-d053-2026-12-23/artifacts/after-slice185/audit-qa/live/r231-proxy-timings.jsonl)）：63 请求合计 409.8 秒，单系统 2.3–16.4 秒，按页 13.3–47.0 秒。**同机还在跑模拟器 + 代理逐请求写盘**，不可与 confirm→READY 直接比较。

## 二、速度往哪修：五条方向（全部「待查、未验证」）

### 1. 运行时（待查、未验证）

- **现状**：检测器 PyTorch + OpenCV；device 固定 `cpu`；`worker.py` 子进程环境里 `CUDA_VISIBLE_DEVICES=""`（强制关 GPU）。
- **要查**：宿主改 **MPS / Core ML** 后单页多久；检测器（约 30M + 2M 证据模型）能不能转 **Core ML** 或 **ONNX Mobile** 放到端上跑。
- **已知线索**：`tools/local-pitch-detector/worker.py`（env `CUDA_VISIBLE_DEVICES`、device cpu）；模型/权重 SHA `0d62838e…22cd`、params `20a813f4…9b55`；`LocalRecognitionHost.kt` 的 `VERIFIED_LOCAL_DETECTOR_IDENTITY(device=cpu)`。
- **回答要写的**：单页秒数（只调优能到几秒 / 端侧化能到几秒）、要改什么、要多久。

### 2. 链路（待查、未验证）

- **现状**：每请求 走 iPad HTTP → 宿主 → Python 子进程 → JSON 信封 → 裁图 PNG 落临时目录 → SHA256 校验 → OpenCV 解码。
- **要查**：每段各占多少时间；**落盘和校验在同步路上到底吃掉多少**。
- **已知线索**：`worker.py`（`tempfile.mkdtemp`、写 crop/context 等 PNG、逐个 SHA-256 校验、`cv2` 解码）；`LocalDetectorHostProtocol` 的 base64 请求体（R231 实捕每系统请求 1.7–1.8 MB、每页 7–9 MB）；代理计时显示 `upstream_s` 占绝对大头，`body_read_s` 仅 0.6–0.8 ms（代理侧读数，非宿主内部拆分）。
- **回答要写的**：各段秒数占比；不落盘/校验前置等各自能省多少。

### 3. 分片（待查、未验证）

- **现状**：一页被切成 S1/S2/S3 好几片**串行**请求（15 页 → 63 个 `/v1/recognize-system` 请求，4–5 系统/页）。
- **要查**：串行累加占总时长多少，能不能**整页一次过**。
- **已知线索**：已观测到第 14 页首请求→末响应 **11.9917 秒**；R231 代理 upstream 按页合计 13.3–47.0 秒（含环境干扰）；`V21NewRecognitionEngine.kt` 按系统逐条调用 `recognizeSystem`（串行循环）。
- **回答要写的**：串行 sum 秒数 / 启动固定开销；整页一次过的可行性与代价。

### 4. 同步后处理（待查、未验证）

- **现状**：`worker.py` 同步路径上依次调用 `semantic_producer` → `observation_producer` → `expression_text_producer` → `section_mark_producer` → `tempo_producer` → `hairpin_producer` → `technique_text_producer`（后 5 个所属：hairpin、technique_text、expression_text、section_mark、tempo）；文字类（expression_text、section_mark、tempo、technique_text）带 **RapidOCR**。
- **要查**：各自单页耗多少；**OCR 能不能只对可疑区域跑、不用每片都跑**。
- **已知线索**：`worker.py:583–620`；`expression_text_producer._engine()` 是固定 RapidOCR 3.10.1（onnxruntime 1.32.0，PP-OCRv6_det_small/rec_small）；`technique_text_producer` 只用下方 context、也走 `expression_text_producer._engine()`；`tempo_producer`、`section_mark_producer` 同上 OCR；`hairpin_producer` 纯 OpenCV/numpy。
- **回答要写的**：每个 producer 的毫秒数；OCR 调用次数/占比；可疑区域 ROI 化能省多少。

### 5. 判据（待查、未验证）

- **必须先给**：「**只调优**」（MPS、不落盘、请求并行）能到几秒；「**端侧化**」能到几秒；**各自要改多少**。
- 判据只用 D-053 既有 G-B 口径（真 iPad，确认→可校对首屏，最慢页 ≤10.0 秒）；不另设标准、不改验收口径。
- 以上四条数据补齐后，再给 两档判据 的结论；本轮**没有**任何预测数字被验证。

## 三、本轮边界与记录

- 本轮只做“查方向”：翻了现有证据、日志、历史耗时（上述引用），**未改**识别链路运行时代码、运行时/框架、阈值/权重、契约、truth、验收口径、产品行为；**未新跑**实跑（0 分钟；不占工期、不另起试验）。
- 若后续需要补测：仅允许用现成识别 CLI 对已有裁图跑、不改任何配置、总共不超过半小时；测前另行登记。
- `acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`、`real_ipad_tested=false`；D-053 仍唯一 running、未验收。
