# v74 机器证据：W-A 真实页 S1 输出

日期：2026-12-22。对应 [v74 实现说明](../../V21-203-S5-S1-REAL-PAGE-OUTPUT-v74.md)。本轮实现 core 规范 manifest 编码、CLI 委托与 App 内部 S1 适配器；**没有接产品入口**，不产 `LineResult`、`S5CapturedPage`、页包或 `Score`。

## 复现

先运行本轮实跑命令（JDK 21，Android 编译需 `ANDROID_HOME=/Users/kevin/Library/Android/sdk`）：

```bash
./gradlew :core:recognition:jvmTest --rerun-tasks
./gradlew :tools:recognition-cli:test --rerun-tasks
./gradlew :ios:app:jvmTest --rerun-tasks
./gradlew :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain :ios:app:compileKotlinIosArm64 :ios:app:compileKotlinIosSimulatorArm64 :ios:app:compileAndroidMain checkCoreDependencies
```

再运行只读审计：

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v74-s1-real-page-output/audit_s1_real_page_output_v74.py
```

脚本用 `__file__` 定位仓库根，可从仓库根或 `/tmp` 等任意目录运行。退出码 0 表示只读断言成立；失败非 0 并报 `v74 audit failed: …`。它只读源码/文档/已完成的 JUnit XML，**不运行 Gradle、不写工作区、不联网、不调模型、不调用产品入口**。没有测试 XML 时会失败，必须先跑测试。

## 哈希

| 文件 | SHA-256 |
|---|---|
| `audit_s1_real_page_output_v74.py` | `ff7df9b5b448c4b490a02027ce2cdd92797b2f47f94d5ce96b865438c52e7b39` |
| `s1-real-page-output-v74-audit.json` | `6d007d8aeb9d3926279915c8ea72798a960903af5b2a9bd444e93dd46a8449f0` |

JSON 是 `ensure_ascii=False, sort_keys=True`、紧凑分隔符的单行 UTF-8。仓库根与 `/tmp` 各运行一次，输出逐字节相同（`cmp` 退出 0）。脚本的 `implementation_and_tests` 固定了本轮 7 个改/新增文件的哈希，`anchored_unchanged` 固定了 11 个未改旧文件（旧 S1、旧产品入口、finalizer、schemas 等）的哈希，共 18 个。

## 机器可核结论

- **唯一编码在 core**：`object PageManifestJson` 有 `encode` 与未改行为的严格 `parse`；旧 CLI `ManifestJson.encode` 是一行委托，不再有第二份布局/bbox/数字 writer。旧 CLI 改动前生成的两份金样（带转义/透视/舍入的 1984 字节与空系统 461 字节）逐字节固定在 core 测试，SHA-256 分别为 `5a20576e…8558b4b`、`63f45e75…fb4957`。
- **适配器只做 S1**：`S1RealPageProducer.produce(PageInspection,…)` 生成确定的 `GrayPage`，调用未改的 `S1PagePreprocessor`；输出字段固定为 `outcome/manifestJson/manifestSha256/sourceByteBasis/s1ElapsedMs`，imports 仅 S1/PNG/hash/time 相关，不引用模型、校核、finalizer、捕获或 Score。它不筛 `quality.status`。
- **来源与 DPI**：单图 `originalBytes=file.bytes`、口径 `ORIGINAL_PAGE_FILE`；PDF `originalBytes=null`、口径 `CANONICAL_GRAY_PNG`，绝不把整份 PDF 字节传给 S1；`measuredSourceDpi=null` 为默认，manifest `source.dpi=null`，`render_dpi` 是 S1 目标值。已有测试用真实 `PageInspection` 形状与合成像素验证真实页号/系统 id/crop SHA/来源哈希。
- **D-095 数值规范化**：倾斜页真实触发 S1 内存全精度 Double 与规范 JSON 六位小数不等；适配器 encode→parse→re-encode 校验后以读回 manifest 作为 `outcome.manifest`，crops/cropPngs 原样。旧 S1/finalizer 不改，问题登记在 `docs/DEFECTS.md` D-095；不把该边界处理冒充通用修复。
- **未接产品**：全生产源码中 `S1RealPageProducer` 只出现在自身声明；`S1PagePreprocessor(` 生产构造点只有旧 CLI 与新适配器。旧 `OmrProofreading.kt`/`LlmRuntime.kt`/`LlmOmrAdapter` 等保持原哈希，App 对旧 `:core:llmomr` 依赖保留。新 `core:recognition` 依赖只给 W-A 边界用。

## 本轮实跑的 JUnit 汇总（由脚本读取）

| 模块 | 套件 | 测试 | 失败 | error | skipped | 新/触及 |
|---|---:|---:|---:|---:|---:|---|
| `core:recognition:jvmTest` | 27 | 330 | 0 | 0 | 0 | 新 `PageManifestJsonEncodingTest` 3 |
| `tools:recognition-cli:test` | 7 | 26 | 0 | 0 | 0 | `ManifestJsonTest` 1（新增核心 parity 断言） |
| `ios:app:jvmTest` | 104 | 830 | 0 | 0 | 0 | 新 `S1RealPageProducerTest` 7 |

核心/CLI/App 的 JVM、iOS arm64、iOS simulator arm64、Android main 编译和 `checkCoreDependencies` 本轮成功；native/Android 测试没有跑（D-090 未修），所以不宣称三端测试。全部是离线合成夹具；无真实模型/网络/真实扫描准确率、无 K1–K6。

## 边界

- `status=bounded_s1_adapter_implemented_and_tested_not_wired_into_product`。
- 不改冻结契约，不新增 wire 版本；不改旧 S1、旧识别链、模型或 UI。
- 不产生 `LineResult`、`S5CapturedPage`、`AcceptedPage`、`RecognitionPageEvidenceBundle`、`Score`、MusicXML。真实页进 P0 捕获仍 0，具备真实 reviewer/流水的整页仍 0。
- W-G04–W-G08 仍未做；D-095 新登记；D-046–D-094、Q-02/Q-06 保持。
