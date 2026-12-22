# 本机音高检测器 · 宿主组件边界（v2.3-v14）

这仍是一个**研究原型宿主的边界组件**，不是产品 S2 / K1–K6 完成：

- JVM 侧在 `tools/recognition-cli/.../localdetector/`：受管 worker 进程、握手身份锁、输入准入、严格 `LineResult` 校验、内存成功缓存、`SystemRecognizer` 适配与 `local-detect` 验收入口。
- Python 侧 `worker.py`：把现有 v13 S1→本地检测→严格 `LineResult` 适配器包在 `local-pitch-detector/1.0` 进程协议后，并由 `observation_producer.py` 把适配器的 1.0 音高结果升级为 1.1：只附加有同类原始检测类、原始置信度和完整字框且几何关联到已接受音符的 `accidental` 观察；其余 7 类不发射。检测器本身仍依赖仓库外 Copisteria 权重和 Python/OpenCV/PyTorch，不改检测阈值或 v12 后处理。
- **没有改** `contracts/`、`core/recognition`、KMP 三端依赖、产品识别按钮/队列/模型网关。不是三端可携带识别器，也不关闭 D-043/D-046。

## 1. 调用协议（一行一条 JSON 信封）

stdout 只允许协议信封；stderr 只写诊断。请求字段：`{"jsonrpc":"2.0","id":<整数>,"method":...,"params":{...}}`。

| method | params | result |
|---|---|---|
| `describe` | `{}` | 身份对象（见下） |
| `recognize` | `system_id`, `crop_png`（宿主临时目录里的规范原始裁图 PNG 绝对路径）, `crop_sha256`, `preprocess_version`, `line_spacing_px`, `detector_width=2380` | `identity`, `line_result_json`（1.1 严格 JSON 字符串，包含 observations；无原始证据文件时调试适配器可保留 1.0）, `line_result_sha256`, 可选 `elapsed_ms` |
| `shutdown` | `{}` | `{}` 后 worker 退出 |

错误信封：`{"jsonrpc":"2.0","id":...,"error":{"code":"...","message":"...","retryable":false}}`。worker 的稳定错误码有 `INVALID_REQUEST`、`UNSUPPORTED`、`CROP_HASH_MISMATCH`、`INFERENCE_TIMEOUT`、`INFERENCE_FAILED`、`OUTPUT_INVALID`、`METHOD_NOT_FOUND`；宿主遇到 `INFERENCE_TIMEOUT` 时先超时杀 worker。缺少字段、id 不一致、非 JSON、重复键都是协议错误，**不返回半成品**。

## 2. 握手身份与版本/哈希

`describe` / 每个 `recognize` 响应都带同一身份，字段：

| 字段 | 含义 |
|---|---|
| `protocol_version` | `local-pitch-detector/1.0` |
| `model_id` / `model_version` | `copisteria/copista-28m+v12-geometry` / `v12` |
| `prompt_version` | `no-llm-prompt/v2.3-v12-s1-adapter`（非 LLM，沿用产物标签） |
| `source_sha256` | 真实代码内容的规范清单哈希：`worker.py`、`observation_producer.py`、v13 适配器、v12 runner、v3 `staff_grid.py`/`shape_filter.py`、`copisteria/src/copisteria/**/*.py` |
| `weights_sha256` | 两个真实权重文件的清单哈希：`v7_obj-recall-30m_best.pt`、`evidence-2m.pt` |
| `params_hash` | `2380px / INTER_AREA / v12 阈值不变 / 使用 S1 线距提示 / cpu`，加实际安装的 torch/numpy/pillow/opencv-python 版本 |
| `device` | 固定 `cpu`（子进程强制 `CUDA_VISIBLE_DEVICES=""`） |

宿主启动时先用外部 `lock.json` 的期望身份调用 `describe`，逐字段相等才允许识别；每次响应身份也必须相等。**`lock.json` 是当前本机权重/代码/运行时的实测锁，不是指标声明**；任何文件/权重/运行时变化都会使握手拒绝，直到重新生成并审阅锁。

层级边界：worker 返回严格 `LineResult` JSON 字符串（真实适配器路径为 1.1，含 `observations`）；宿主不用宽松 JSON 重组乐谱，而是用 `core` 的 `LineResultParser` 按版本严格解析，并核对 `system_id`、`crop_sha256`（原始 S1 裁图）、`model_id/model_version/prompt_version` 与握手身份一致。

## 3. 输入准入与缓存键

宿主在调用 worker 前拒绝：manifest schema 不支持、`quality != pass`、`no_staff=true`、system 不属于该 manifest、像素尺寸不符、把裁图像素按规范 `GrayPng` 重新编码后 SHA-256 不等于 `manifest.crop_sha256`。CLI 读图时还先核对裁图文件字节哈希、要求 8-bit 单通道 PNG 且尺寸与 manifest 一致。

缓存键是以下字段长度前缀规范化后的 SHA-256（不是 LLM prompt cache key）：

`protocol_version + model_id + model_version + prompt_version + source_sha256 + weights_sha256 + params_hash + device + preprocess_version + crop_sha256 + system_id + line_spacing_px + detector_width`。

只缓存完成身份、原文哈希、严格解析、字段绑定全部校验的成功结果；同键命中不再调 worker。异常/拒绝/超时/坏输出**一律不入缓存**。当前只有 JVM 进程内 LRU（默认 32 条），持久化缓存不在本组件。

## 4. 失败语义

- `LocalDetectorRejectedException(code, retryable)`：worker 或宿主明确拒绝，请求无效/当前环境失败。
- `LocalDetectorTimeoutException`：等待超过 timeout；宿主杀死 worker，不自动重发。
- `LocalDetectorUnavailableException`：worker 不存在、提前退出或写管道失败，附有上限 1500 字符的 stderr 尾部。
- `LocalDetectorProtocolException`：身份不符、id 不匹配、坏 JSON、原文哈希不符等。
- `LocalDetectorBindingException`：冻结严格解析失败，或解析结果的系统/裁图/模型身份未绑定到本次请求。

进程协议没有自动重试；重试由上层在全量成功后重新决定。`INFERENCE_TIMEOUT` 标为 retryable 只表示错误分类，宿主不会静默重放已发出的请求。

## 5. 运行与验证

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
./gradlew :tools:recognition-cli:installDist :tools:recognition-cli:test

CLI=tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli
PY=/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python
"$CLI" local-detect \
  --manifest /tmp/r5-s1-all/manifests/v21-s1-0.2/p000.manifest.json \
  --s1-dir /tmp/r5-s1-all --lock tools/local-pitch-detector/lock.json \
  --worker "$PY" --worker-arg "$PWD/tools/local-pitch-detector/worker.py" \
  --out-dir /tmp/local-detect-p000 --timeout-ms 300000
```

`--worker-arg` 里的脚本路径用绝对路径（worker 的 cwd 是隔离临时目录）。Python worker 自测（仅标准库，用假检测子进程）：

```bash
PY=/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python
"$PY" tools/local-pitch-detector/test_worker.py -v
"$PY" tools/local-pitch-detector/worker.py --print-identity
```

当前实测见 `docs/recognition-v2.1/evidence/route-detector-2026-12-22-v14-host-boundary/README.md`：真实 p000 四系统经 JVM 宿主得到 173 个音高事件，4/4 严格可读，输出与 v13 逐字节相同；Kotlin 边界测试 15/15、Python worker 测试 6/6；全部 CLI 22/22、core recognition JVM 129/129，三端/依赖检查通过。

未用数字印刷版 / 真实扫描复核见 `docs/recognition-v2.1/evidence/route-detector-2026-12-22-v15-host-unseen-review/README.md`：Leyenda 第 1 页 S1 切出 5 系统，但整页在 s01 以 `INFERENCE_FAILED` 失败（D-047）；逐系统单跑 s02–s05 得到 4 份严格结果。真实扫描 `scan72` 第 4 页 S1 只切出 1 个系统（D-049），该系统经宿主得到 1 份 37 事件结果；第 3 页同一路径在适配器五线定位失败（D-050）；含 JBIG2 的扫描 PDF 经当前 CLI 渲染全白（D-048）。5 份结果独立 draft 2020-12/schema/身份绑定校验通过，仅证明格式与绑定，无新样本真值、不报准确率；本轮未修不绕行。

## 6. 已知限制

- 每个 `recognize` 目前都启动一次 v13 适配器子进程并重新加载模型；4 系统一页实测 14.97 s（本机 Mac，不含预留缓存命中，非 iPad/产品端到端）。缓存只省同键重复调用。
- 冻结 v12 的页级入口无条件预热 `page-01-sys1.png`。worker 为了处理单系统 `order>1`，在内部临时 manifest 里加同裁图 order-1 预热垫片；只返回目标系统结果，不影响目标裁图的独立检测（4 系统已实测与 v13 全页逐字节相同）。这只是对冻结研究 runner 的兼容，不是产品设计。
- `LineResult` 仍是音高 + 印面观察里程碑：`clef/key/time/小节/时值/声部/文字/指法` 等占位/null 明示，不是 K1–K6；`observations` 目前只由 `accidental` 的真实原始检测产出（同 kind 分、整字形框、v12 既有 shape gate、几何附着到首个音符事件），其余 7 类为 0；观察不修语义事件，置信度仍是 detector-local 未标定，review 与严格 uncertain 不等价。
- 不支持非默认 Copisteria 路径、非 2380 检测宽度、未做持久缓存/跨进程缓存、未做并发/多条 worker 池；v15 的有界未用样本复核已暴露真实扫描/未见印刷版的输入与检测缺口（D-047–D-050），不能据 p000 或 5 份格式可读宣称通用边界通过；D-046 保持登记，均未修、未绕行、未调阈值。
