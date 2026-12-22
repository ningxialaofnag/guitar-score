# v2.3 · 本地检测器正式宿主组件边界（JVM 宿主；仍非产品 S2）

2026-12-22。计划出处：`ROUTE-v2.3-SYMBOL-DETECTOR.md` §18 下一轮「收敛正式宿主组件边界（调用协议、版本/哈希、失败/缓存键）」。本轮交付可运行的 JVM 宿主组件、版本化本机 worker、调用协议、锁文件、失败/缓存语义与测试；没有切产品、没有调阈值、没有宣称 K1–K6。

## 1. 完成项

- **JVM 宿主组件** `tools/recognition-cli/.../localdetector/`：
  - `ProcessLocalDetectorTransport`：受管本机 worker（标准输入输出一行一个 JSON 信封），stderr 独立文件；启动/退出/超时/坏协议/错误信封均有类型化失败；超时杀进程，不自动重放已经发出的识别请求。
  - `LocalDetectorSystemRecognizer`：实现 `SystemRecognizer`（另有同步工作线程入口），启动握手身份必须等于 `lock.json`；拒绝 `quality != pass`、`no_staff`、不在 manifest 的 system、裁图像素尺寸或规范 PNG SHA 不符；worker 返回原文先核对 SHA-256，再用 `core` 冻结 `LineResultParser` 严格解析，并逐项绑定 `system_id`、原始 `crop_sha256`、`model_id/model_version/prompt_version`。只在全部成功后写进程内 LRU 缓存（默认 32 条）；失败一律不缓存。
  - `LocalDetectorCacheKeys`：键覆盖协议、模型/产物标签、真实代码/权重/参数哈希、设备、`preprocess_version`、原始裁图 SHA、`system_id`、`line_spacing_px`、`detector_width`。
  - `recognition-cli local-detect`：实际读取 `recognition-cli prepare` 的 PageManifest 与裁图，跑宿主边界并输出严格 `LineResult` 原文及摘要。
- **版本化 worker** `tools/local-pitch-detector/worker.py`（协议 `local-pitch-detector/1.0`）：
  - `describe/recognize/shutdown`；stdout 仅协议，错误映射为稳定 code/retryable，不输出半成品。
  - 身份：模型标签 + **真实源码内容** SHA-256 清单（worker、v13 适配器、v12 runner、v3 两个几何脚本、Copisteria `src/copisteria/**/*.py`）+ **两个真实权重**（`v7_obj-recall-30m_best.pt`、`evidence-2m.pt`）清单 SHA-256 + 参数/运行时版本哈希（detector 输入 2380/INTER_AREA、v12 后处理不变、CPU、实际 torch/numpy/pillow/opencv-python 版本）+ device。
  - `tools/local-pitch-detector/lock.json` 为当前本机实测身份锁；`--print-identity` 可随时复算。
  - 仍调用既有 v13 适配器和 v12 本地检测器，没有改检测/归类/后处理代码、阈值、真值或产物口径。
- **失败与缓存验证**：宿主单测覆盖握手/版本/权重/参数/裁图/预处理/线距变化、坏 JSON、严格解析失败、错系统/错裁图/错模型绑定、原文哈希不符、超时、崩溃 stderr、worker 拒绝、失败不入缓存、缓存命中不重调、容量淘汰；worker 单测覆盖身份随权重变化、请求校验、子进程失败、错输出、`order>1` 兼容路径。
- **文档**：`tools/local-pitch-detector/README.md` 记录协议字段、身份材料、缓存键公式、失败分类、运行方式与限制。

## 2. 真实运行（不是只跑假传输）

实测身份（`artifacts/worker-identity.json`，与 `lock.json` 一致）：

`source_sha256=bdd344631896056c5b14c816cf97fe51ca39f47faf1960efc3d092f585fe59b1`；`weights_sha256=0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd`；`params_hash=20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55`；device `cpu`；model `copisteria/copista-28m+v12-geometry` / `v12`。

命令（在仓库根）：

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
./gradlew :tools:recognition-cli:installDist
./tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli local-detect \
  --manifest /tmp/r5-s1-all/manifests/v21-s1-0.2/p000.manifest.json \
  --s1-dir /tmp/r5-s1-all --lock tools/local-pitch-detector/lock.json \
  --worker /Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python \
  --worker-arg "$PWD/tools/local-pitch-detector/worker.py" \
  --out-dir docs/recognition-v2.1/evidence/route-detector-2026-12-22-v14-host-boundary/artifacts/line-results \
  --timeout-ms 300000 > docs/recognition-v2.1/evidence/route-detector-2026-12-22-v14-host-boundary/artifacts/host-page1-summary.json
```

运行结果：真实 JVM 宿主从 S1 manifest/裁图走受管 worker 到冻结 LineResult：

| 系统 | 音高事件 | uncertainties | 与 v13 同页结果 |
|---|---:|---:|---|
| p000-s01 | 30 | 0 | 逐字节相同 `d3f0eeeae852…` |
| p000-s02 | 34 | 0 | 逐字节相同 `943702debfef…` |
| p000-s03 | 48 | 0 | 逐字节相同 `d3cc74a4e443…` |
| p000-s04 | 61 | 0 | 逐字节相同 `7336b018b974…` |
| 合计 | **173** | **0** | 4/4 |

宿主输出 4 份严格 LineResult 原文在 `artifacts/line-results/`；独立 draft 2020-12 JSON Schema 4/4 通过。现有冻结评分器 `recognition-cli score-pitch` 对 `truth-p001.json` 实跑：`systems_scored=4, systems_not_run=0, invalid_results=0, matched=164, wrong=0, missing=0, extra=0, uncertain=9, exact_definite_systems=2/4, complete=true`（`artifacts/host-page1-strict-score.json`）。**173 个页级音高与 164 确定 + 9 uncertain 的口径差保持原样，不称 173 个确定正确。** 同机实测 `time real 14.97s`（`artifacts/host-page1-time.txt`）：含 4 次独立 worker 请求（每次重新起适配器/加载模型；非缓存命中）和内部兼容垫片；不是 iPad / 完整产品耗时，也不是 K6。

失败冒烟：把 lock 的 `params_hash` 换成全 0 后运行 `local-detect`，进程退出 2，报「检测器握手身份与锁文件不一致」，输出目录未创建（在写任何 LineResult 之前拒绝）。

## 3. 验证命令与结果

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew :tools:recognition-cli:test :core:recognition:jvmTest \
  :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 \
  :core:recognition:compileAndroidMain checkCoreDependencies
/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python tools/local-pitch-detector/test_worker.py -v
```

- `:tools:recognition-cli:test`：**22/22 通过**（含新增本地检测边界 15 条：识别/缓存/准入 10 + 真实进程协议 5）。
- `:core:recognition:jvmTest`：**129/129 通过**（未改 core；报告沿用最近一次 JVM 单测）。
- `compileKotlinIosArm64`、`compileKotlinIosSimulatorArm64`、`compileAndroidMain`、`checkCoreDependencies`：**通过**；core 九模块依赖/平台禁令检查通过。
- Python worker 测试：**6/6 通过**（标准库假检测子进程，不需要仓库外权重）。

## 4. 边界、未完成与待决

1. **不是产品 S2/K1–K6**：本组件只是 JVM 研究宿主边界；仍依赖仓库外 Copisteria 权重/Python/OpenCV/PyTorch，不能在三端携带；未接产品按钮、队列、S3 全字段、S4、S5，也未改旧识别网关。置信度未标定、review 与严格 uncertain 不等价、全字段仍占位/null，均未变。
2. **未做未见样本复核**：本轮只复跑已见《彝族舞曲》第 1 页四系统，证明宿主边界真实可运行且产物与 v13 一致，不是新模型成绩/泛化。下一步仍在未用印刷版或真实扫描上验证。
3. **D-046 只登记未修**：默认 600dpi 对 Sor 六页仍会 6/6 skip；本组件未调 S1 阈值/配置、未绕行。处理顺序/阈值方案待用户决定。
4. **性能不是产品验收**：每系统起一次适配器/重载模型，一页 4 系统 14.97s；后续才考虑常驻多系统批处理、持久缓存与移动端方案。当前不把这个测量写成 K6 或 iPad 性能。
5. **冻结 v12 预热兼容**：v12 页级入口固定预热 `page-01-sys1.png`，因此 worker 在单系统 `order>1` 时临时加同裁图 order-1 预热垫片，只返回目标系统。p000 四系统逐字节对账说明该兼容没有改变目标结果；这是对冻结研究 runner 的权宜，不是产品接口。

## 5. 收尾

- 计划出处：`ROUTE-v2.3-SYMBOL-DETECTOR.md` §18 下一轮；`IMPLEMENTATION-PLAN.md` 2026-12-22 v13 后的下一项。
- 完成项：JVM 宿主组件（调用协议/握手锁/输入准入/严格绑定/类型化失败/成功缓存/CLI）＋版本化 worker 与真实权重/源码哈希锁＋测试＋p000 四系统真实端到端与严格评分证据。
- 新登记的问题：无新增；D-046（S1 默认 600dpi 拒收 Sor 六页）仍未关闭，既有 D-043/D-044/D-045 不因本轮改变。
- 下一轮计划项：在未用印刷版或真实扫描上做宿主边界复核；D-046 的阈值/处理顺序待用户决定，期间不改阈值、不宣称产品验收。
