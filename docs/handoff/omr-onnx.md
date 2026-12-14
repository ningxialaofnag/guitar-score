# 识别通道第十三批：真实 ONNX 端到端（JVM）与路线对齐（T-0507）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 前十二批见 `omr-layout.md`、`omr-inference.md`、`omr-postprocess.md`、`omr-notation.md`、
> `omr-deskew.md`、`omr-rhythm.md`、`omr-symbols.md`、`omr-rests.md`、`omr-keys.md`、
> `omr-accidental-scope.md`、`omr-pipeline.md`。
> **路线对齐**：作者 2026-12-14 新版定稿把识别范围收窄为仅五线谱，T-0507B（TAB 独立识别）已删除；
> 本批同时移除 TAB 识别实现，详见 `route-alignment.md` 与 ADR-012。

## 1. 做了什么

| 类型 | 文件 | 内容 |
|---|---|---|
| ONNX 适配器 | `tools/omr-onnx/src/main/kotlin/com/guitarscore/tools/omronnx/OnnxRuntimeOmrSession.kt` | 第一个平台侧 `OmrInferenceSession` 实现：`OrtEnvironment/OrtSession` 打开真实模型；输入 `rgbUint8` 作 `uint8 NHWC [batch, window, window, 3]`；输出 `float32 [batch, window, window, channels]` 转 `OmrSessionOutput`；校验规格、窗口、通道、形状、输出名 |
| 模块落位 | `tools/omr-onnx/build.gradle.kts`、`settings.gradle.kts` | 新独立纯 JVM 验证模块（非业务模块）。**不放 `core/omr`**：core 必须零平台依赖（由 `checkCoreDependencies` 强制），onnxruntime 及其 JNI 原生库属于平台/验证外壳 |
| 依赖 | `tools/omr-onnx/build.gradle.kts` | `com.microsoft.onnxruntime:onnxruntime:1.20.0`（MIT；jar 约 93 MB，不进仓库）；`core/omr` 依赖表保持 contracts/model 两项，`commonMain` 与 iosArm64 不受影响 |
| 适配器单测 | `tools/omr-onnx/src/test/kotlin/.../OnnxRuntimeAdapterJvmTest.kt` | 2 个用例：真实模型对固定 LCG 批次（batch=2）与 Python onnxruntime 1.32.0 的参考输出逐值一致；缺失模型显式失败、规格不匹配显式失败 |
| 整页端到端 | `tools/omr-onnx/src/test/kotlin/.../OmrOnnxRealPageJvmFixtureTest.kt` | 1 个用例（需环境变量）：真实 unet/seg 模型 + 四个真实 GSVM 分类器，对 lagrima-p1.png 与 sor-op60-real.png 跑完整 `OmrPageRecognizer` |
| 路线对齐 | 见 `route-alignment.md`、ADR-012 | 识别范围仅五线谱；删除 `TabGlyph.kt`、`TabGlyphTemplates.kt`、`TabRecognition.kt`、`TabCrossValidation.kt` 及对应测试、`export_tab_templates.py`；`OmrPageReading.tab` / `tabRecognizer` / `tabOnlyPage` 移除；TAB 系统只涂白并写入 warnings |

## 2. 适配器语义（与 oemer 0.1.8 模型实测一致）

用 onnxruntime 1.32.0 读取模型 IO：

| 模型 | 输入 | 输出 | 对应 `OmrModelSpec` |
|---|---|---|---|
| `core/omr/models/unet_big/model.onnx` | `input` `[batch,256,256,3]` **uint8** | `prediction` `[batch,256,256,3]` float32 | `UNET_BIG`（256/3/`prediction`） |
| `core/omr/models/seg_net/model.onnx` | `input` `[batch,288,288,3]` **uint8** | `conv2d_25` `[batch,288,288,4]` float32 | `SEG_NET`（288/4/`conv2d_25`） |

- **不做外部归一化**：模型图内第一步 Cast 把 uint8 转 float；不要除以 255、不要 mean/std、不要 NHWC↔NCHW 转置。
- 输出已经是逐像素 softmax 概率（实测每个像素各类和为 1，`0.9999998..1.0000002`）。
- ORT Java 的 `OnnxTensor.createTensor(env, ByteBuffer, shape)` 默认把字节缓冲当 **int8**，必须显式传 `OnnxJavaType.UINT8`；否则报 `Unexpected input data type. Actual: (tensor(int8)) , expected: (tensor(uint8))`。这是实现时踩到的坑。
- `OrtSession.SessionOptions` 默认 `ALL_OPT`；`intraOpThreads=0` 用 ORT 默认线程数。`close()` 只关本会话，不关进程级 `OrtEnvironment`。

## 3. 与 Python 参考逐值一致

固定 LCG 输入（`state = (state*1103515245+12345) & 0x7fffffff`，取 `(state>>16)&0xFF`，seed=12345，batch=2，NHWC 连续字节）分别喂两个模型，Python onnxruntime 1.32.0 CPUExecutionProvider 输出作为参考（tests 里打表）：

| 模型 | argmax 各类像素数（Python = Kotlin） | 抽样像素概率（Python = Kotlin，±1e-4） | JVM ORT 1.20.0 用时（batch=2） |
|---|---|---|---|
| unet_big | `[123978, 1726, 5368]` | (0,0,0) `[0.769114,0.065185,0.165701]` 等 4 点 | 338 ms |
| seg_net | `[165423, 246, 219, 0]` | (0,0,0) `[0.857634,0.088840,0.044388,0.009138]` 等 5 点 | 619 ms |

结论：JVM 适配器的 dtype、NHWC 布局、输入输出名、概率搬运与参考实现一致；`OmrInference` 的窗口合并与后续后处理拿到的是与 oemer 同口径的类别概率。

## 4. 真实页端到端结果（现状基线，不是准确率）

运行命令：

```bash
OMR_ONNX_MODELS=$PWD/core/omr/models OMR_LAYOUT_FIXTURES=/tmp/omrprobe/png \
OMR_GSVM_FIXTURES=/tmp/gsvm JAVA_HOME=$(bash _ci/jdk-home.sh) \
./gradlew :tools:omr-onnx:test --tests '*OmrOnnxRealPageJvmFixtureTest*' --info
```

| 页 | 尺寸 | 总耗时（含两份模型 + 后处理） | 原图系统 | 音符候选 / 已定位 | 小节合计 | 符号分类 | 休止符 | 时值分布 | 谱号读数 |
|---|---|---|---|---:|---:|---|---|---|---|
| lagrima-p1.png | 1240×1754 | 121271 ms | 4 五线谱 + 4 TAB | 75 / 74 | 20 | UNKNOWN 24，NATURAL 4 | 0 | UNKNOWN 17，QUARTER 58 | 四个系统都是默认 TREBLE_8VB/0（**未认出谱号**） |
| sor-op60-real.png | 1240×1754 | 131383 ms | 3 五线谱 + 3 TAB | 147 / 141 | 21 | F_CLEF 3，NATURAL 21，SHARP 1，FLAT 1，UNKNOWN 77 | QUARTER 2，EIGHTH 1 | UNKNOWN 71，QUARTER 53，WHOLE 23 | 三个系统都是 BASS/0（**把 G 谱号误判成 F 谱号**） |

测试断言只检查结构性不变量：已定位音符存在且小节号非负、节奏与音符逐条等长、MIDI 在 0..127、TAB 系统只被跳过并在 warnings 说明。没有准确率断言（20 页真值集属 T-0008，尚未建立）。

### 4.1 已暴露的质量缺口（必须诚实记录）

1. **谱号/调号识别不可用**：sor 三个 G 谱号被判 `F_CLEF`（与 oemer 端到端把谱号判成 F 的现象一致），lagrima 一个谱号都没认出来。根因可能是 `OmrSymbolClassifier` 对 clef 的几何筛选（面积比 >3.5、填充率 <0.45）或 `OmrGlyphClassifier` 的 40×70 mask 归一化与真实谱号风格不匹配；需要用真实符号样本标定，不能靠合成用例交付。
2. **微小连通域被当成符头**：sor 的 147 个音符候选里有大量面积 1–3 像素的碎片（例如 area=1、2 的 blob 进入 notes），说明 seg 通道阈值/后处理过滤在真实模型概率图上偏松，导致 `UNKNOWN` 时值占比高（UNKNOWN 71/147）。
3. **时值与拍号未闭环**：QUARTER/WHOLE/UNKNOWN 之外没有符梁层数；小节合计（21）与真实乐谱小节数尚未人工核对，`measureIndex` 存在 0..7 的跳号，说明小节线检测在真实页上也不稳。
4. **性能**：单页 121–131 s（CPU，M4 Pro 12 核；两页该轮回归合计 253.9 s），符合 ADR-011「后台导入 1–2 分钟/页」的产品形态，但远未进 15 s 交互预算；CoreML/移动端未测。
5. **符号与谱表几何**：曲谱符号（谱号）被真实系统错误地归到 `seg` 候选；需要先做 20 页样本上的分项统计再改算法。

## 5. 平台状态与三关

| 端 | 状态 | 说明 |
|---|---|---|
| JVM（桌面/测试） | ✅ 真实模型端到端 | `tools/omr-onnx` 的 `OnnxRuntimeOmrSession` + 两个真实模型 + 完整 `OmrPageRecognizer` + 两页实测；`checkCoreDependencies` 通过（core 仍零平台依赖） |
| Android | ❌ 未接 | 工程只有空壳目录；同一套 Java API，依赖换 `onnxruntime-android` 后本适配器可直接复用 |
| iOS | ❌ 未接 | 需要 OBJC/C API 的独立适配器；本轮未验证 iosArm64 链接 onnxruntime，仅保证 `commonMain` 编译通过 |
| 鸿蒙 | ❌ 未接 | 按新版手册 T-0601 改为「鸿蒙兼容层测试」，本轮不动 |

三关（ADR-011）仍全部未满足：真机性能、权重版权方书面许可、真实 10–20 页准确率。权重许可仍为 🔴 仅研究，不得进 Apache-2.0 发行包。

## 6. 测试与验证

- `core/omr` jvmTest：**133** 个用例（上一批 153；-20 个因 ADR-012 删除的 TAB 识别/交叉校验/页面视图测试）。
- `tools/omr-onnx` test：**3** 个用例（2 个适配器单测 + 1 个整页 fixture；无环境变量时 fixture 直接 return，设置后两页约 4 分 14 秒跑完）。
- 全量测试（`./gradlew test` 与 `jvmTest` 结果合计）：**931 通过 / 0 失败**（上一批 948；-20 +3）。`checkCoreDependencies` 通过。G0 结果见本轮提交说明与 `docs/PROGRESS.md`。
- 未修改 `contracts/`、`rules/`；未在 `commonMain` 增加第三方依赖。

## 7. 下一步（按新版路线）

1. 指法圈号识别（T-0507 新验收项，详细方案 §6.3.2）：音符上下方小圆轮廓 → 圈内数字 1–4 / pima 字母 → 最近音符归属 → 映射 LeftFinger/RightFinger（来源 ORIGINAL_FINGERING）。旧的 TAB 数字/pima 模板已在 git 历史中可参考，但需按五线谱标注几何重新实现与标定。
2. 用 20 页自建样本做分项准确率（T-0008 重新打开）：音符级、小节级、调号/拍号、时值；当前只有 oemer spike 与两页结构基线。
3. 修谱号/符头真实页质量问题，再评 iOS/Android 适配器。
