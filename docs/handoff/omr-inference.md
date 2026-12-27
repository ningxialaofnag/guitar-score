# 识别通道第二批：ONNX 会话注入边界与重叠窗口输出合并（T-0507）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 前一批：`docs/handoff/omr-layout.md`（版面切分、视图合成、输入预处理）。
> 本批交付 `core/omr` 的 **会话注入接口**、**重叠窗口合并** 与 **类别图结果**；
> 平台侧真正的 onnxruntime 适配器（jvm / iOS / 鸿蒙）与后处理（谱线/符头/符号提取）
> 仍是后续批次。本批没有运行真实 ONNX 模型。

## 1. 做了什么

| 类型 | 文件 | 内容 |
|---|---|---|
| `OmrModelSpec` 扩展 | `core/omr/.../OmrPreprocessor.kt` | 增加 `inputName`、`outputChannels`、`outputName`；`UNET_BIG` = `input`/3/`prediction`，`SEG_NET` = `input`/4/`conv2d_25`；校验通道数 2..128 |
| `OmrSessionOutput` | `core/omr/.../OmrInference.kt` | 平台会话返回的 NHWC float32 softmax 概率批次 |
| `OmrInferenceSession` | 同上 | 平台注入点：`val spec: OmrModelSpec` + `fun run(OmrInputBatch): OmrSessionOutput` |
| `OmrOutputMerger` | 同上 | 窗口概率逐像素累加、除以覆盖次数、argmax；`finish()` 一次性且就地平均 |
| `OmrClassMap` | 同上 | 整页类别图：逐像素类别、平均后概率、类别直方图、窗口数 |
| `OmrInference` | 同上 | 标准入口：`infer(GrayImage)` = 预处理 → 逐批 `session.run` → 合并 → 类别图 |
| 测试 | `core/omr/src/commonTest/.../OmrInferenceTest.kt` | 11 个新用例；截至本批合计 44 个 jvm 测试（含 1 个真实页面切版 fixture 与 1 个默认跳过的合并基准） |
| 基准 | `core/omr/src/jvmTest/.../OmrInferenceJvmBenchTest.kt` | 真实页面尺寸的合并耗时基准，默认跳过（`OMR_BENCH=1` 开启） |

没有新增第三方依赖，没有改 `contracts/`。`core/omr` 仍可在 jvm 与 iosArm64 上编译。

## 2. 用法

```kotlin
// 平台侧写一个薄适配器（伪代码；各端 ORT API 不同，但都只搬张量）：
class OrtSession(...) : OmrInferenceSession {
    override val spec = OmrModelSpec.UNET_BIG
    override fun run(input: OmrInputBatch): OmrSessionOutput {
        // input.rgbUint8 是 uint8 NHWC [batch, window, window, 3]，不做外部归一化
        // 输入名用 spec.inputName，输出名用 spec.outputName
        // 取回 float32 [batch, window, window, outputChannels] 后：
        return OmrSessionOutput(input.batch, spec.patchSize, spec.outputChannels, floats)
    }
}

val inference = OmrInference(OrtSession(...))
val map = inference.infer(grayImage)          // 内部按 3.675M 像素目标缩放并切 128 步长窗口
val staffPixels = map.classAt(x, y)            // 0/1/2（背景/谱线/符号）或 0..3（seg_net）
val confidence = map.probabilityAt(x, y, 1)    // 跨重叠窗口平均后的概率
```

也可以把已经生成的 `OmrPreprocessedPage` 直接交给 `inferPreprocessed(page)`（复用切窗结果、
分步调试或平台侧自己调度批次）；`OmrOutputMerger` 拆出来公开，是为了自定义调度时复用同一份
合并语义。

## 3. 合并算法（与 oemer 0.1.8 一致）

对照 `oemer/inference.py` 的「Merge prediction patches」段：

1. 对每个窗口位置 `(x, y)`，把该窗口的 `[window, window, channels]` 概率加到整页累加器上；
   每个像素维护一个覆盖计数（每个窗口只加一次计数，不是每通道一次）。
2. 所有窗口加完后，逐像素除以覆盖计数（**平均概率**），再取概率最大的类别。
3. 并列（相等最大值）时取编号较小的类别，与 `np.argmax` 行为一致。
4. 边缘窗口按 `page.positions` 平移回图内导致的重复覆盖，同样按平均处理，而不是后写覆盖。

**为什么必须平均而不是覆盖**：重叠区的两个窗口看到不同上下文，后写会让窗口顺序决定结果。
测试里专门造了「B 窗口的类 1 概率更高、但 A+B 平均后仍是类 0」的场景：若实现成后写覆盖，
该用例会失败。见 `mergerAveragesAllWindowsAtEdgeOverlapInsteadOfOverwriting`。

**覆盖完整性**：`finish()` 检查每个像素至少被一个窗口覆盖，否则抛 `IllegalStateException`
并指出像素坐标。`OmrPreprocessor` 的步长若被设得大于窗口边长，会出现覆盖洞；这条检查
让这类配置错误显式暴露，而不是把未识别区悄悄当成背景。

**一次性就地平均**：`finish()` 成功后把累加缓冲原地除以覆盖计数并把该缓冲交给 `OmrClassMap`，
不再另分配一份整页平均概率图。之后 `addPatch` 或再次 `finish` 会抛 `IllegalStateException`。
1612×2280 页面的平均概率图：unet 3 通道约 42 MiB，seg 4 通道约 56 MiB；覆盖计数另占 14 MiB，
单个 16 窗批次的输出约 12–21 MiB。合并器本身不持有平台会话，会话输出由适配器负责释放。

## 4. 校验（显式失败，不静默丢结果）

`OmrInference` 对会话返回逐项校验，任一不符即 `IllegalArgumentException`：

- 构造时：`OmrPreprocessor.spec` 必须等于 `session.spec`（同一模型规格，含 id/窗口/通道/输入输出名）；
- 输入批次：规格、窗口、`batch ≥ 1`、`rgbUint8.size == batch×window×window×3`、窗口位置数量足够；
- 会话输出：`batch`、`window`、`channels` 与输入一致，`probabilities.size == batch×window×window×channels`；
- 页面与预处理的规格不一致、会话抛出的异常原样向上传播（不吞、不转成空类别图）。

注意：会话输出仅校验形状与顺序，**不校验概率有限性或 0..1 范围**（那需要再扫一遍整批数据，
留给平台适配器按 ORT 输出类型保证；若后续发现脏输出，可在适配器里做一次 NaN/范围检查）。
批次内窗口顺序必须与 `page.positions` 行优先顺序一致；适配器不得重排或丢窗。

## 5. 测试与实测

`JAVA_HOME=$(bash _ci/jdk-home.sh) ./gradlew :core:omr:jvmTest`：**44 个测试全部通过**（本批新增 11 个；另有环境依赖的 fixture 与合并基准各 1 个），新增 11 个：

| 用例 | 验证点 |
|---|---|
| `mergerAveragesOverlappingWindowsBeforeArgmax` | 平均后再 argmax；逐通道概率被正确平均；类别计数 |
| `mergerAveragesAllWindowsAtEdgeOverlapInsteadOfOverwriting` | 两次重叠均为平均，专门抓「后写覆盖」 |
| `argmaxTieUsesLowestChannelLikeNumpy` | 并列取小编号 |
| `mergerRejectsBadGeometryAndUncoveredPixels` | 尺寸/窗口/通道/位置/长度前置条件；空合并与覆盖洞；失败后可补窗；finish 一次性 |
| `inferenceCoversEveryPixelAcrossBatchesInRowMajorOrder` | 80×80 页 16 窗、每批 3 → 6 次会话调用；窗口顺序与逐像素类别全对；整页入口与预处理入口一致 |
| `inferenceHandlesPaddedPagesAndTreatsPaddingAsWhite` | 20×10 小图补白到 32×32；补白区为白类 |
| `inferenceUsesSessionSpecForBothOemerModels` | 2 通道 unet 规格与 4 通道 seg 规格都能透传、接收与合并 |
| `constructorRejectsSessionPreprocessorSpecMismatch` | 会话/预处理规格不一致在构造或调用时拒绝 |
| `sessionOutputShapeMismatchesAreRejectedWithClearMessages` | batch/window/channel/长度不符各自的报错 |
| `sessionExceptionPropagatesAndMissingCoverageIsDetected` | 会话异常透传；伪造窗口位置造成覆盖洞被合并器发现 |
| `inputBatchMismatchInPreprocessedPageIsRejected` | 伪造页面规格在入口被拒 |

`OmrPreprocessorTest.defaultSpecsMatchOemerModels` 追加了 4 项元数据断言（3/4 通道、
`prediction`/`conv2d_25`、输入名 `input` 及非法参数拒绝）。

**真实页面尺寸的合并基准**（`OMR_BENCH=1`，假会话返回真实形状的均匀概率，只测校验/累加/平均/argmax，
不含 ONNX 推理；1240×1754 输入、目标 1612×2280、204 个窗口、13 个批次）：

| 模型 | 窗口/通道 | 平均概率图 | 5 次耗时（ms） |
|---|---|---|---:|
| `oemer-unet-big` | 256 / 3 | 42 MiB | 56.3, 56.4, 58.6, 61.3, 65.0 |
| `oemer-seg-net` | 288 / 4 | 56 MiB | 77.1, 77.3, 77.4, 78.4, 83.5 |

复现命令：

```bash
OMR_BENCH=1 JAVA_HOME=$(bash _ci/jdk-home.sh) \
  ./gradlew :core:omr:jvmTest --tests '*OmrInferenceJvmBenchTest*' --info
```

这些数字只代表共享层的合并开销，**不是**单页端到端耗时；oemer 的真实推理耗时见
`oemer-spike.md` §3（本机 Python CPU 约 103–119 s/页），平台侧 ORT 接入后仍要按真机重测。

## 6. 仍未做 / 后续批次

- **平台侧 onnxruntime 适配器**：jvm、iOS（onnxruntime-objc）、鸿蒙（`@ohos/onnxruntime`）三端；
  本仓库的 `core/` 按契约零平台依赖，适配器只能放在各平台外壳里，本批只定了接口与校验。
- **真实模型端到端**：本批没有用两个 `model.onnx` 跑 `OmrInference`；会话输出是确定性假数据。
  下一步先做 JVM 桌面适配器，用真实模型核对输入名/输出名/uint8 NHWC/平均合并与 oemer 参考输出。
- **后处理移植**：`OmrClassMap` 之后还要做谱线提取、符头/符干/符尾/小节线/谱号/调号/拍号提取、
  去倾斜、系统重建与字形分组。当前类别图只有像素级语义，没有 bbox 或音符。
- **取消与超时**：`core/omr` 的推理层还没有接 `OmrEngine` 的取消/预算；待契约装配时加入。
- **内存**：整页概率图在手机上仍不小（42–56 MiB）；若真机内存吃紧，需要把合并改成按条带流式
  或降精度存储，待 T-0507 真机验证后决定。
- **三关不变**：T-0507 进入条件（真机耗时、20 页真值语料、版权方书面许可）仍未满足。

## 7. 本次变更

| 路径 | 说明 |
|---|---|
| `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/OmrInference.kt` | 新增：会话接口、输出 DTO、合并器、类别图、推理封装 |
| `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/OmrPreprocessor.kt` | `OmrModelSpec` 增加输入/输出通道与名称；`spec` 改为公开；更新类注释 |
| `core/omr/src/commonTest/kotlin/com/guitarscore/core/omr/OmrInferenceTest.kt` | 新增（11 用例） |
| `core/omr/src/commonTest/kotlin/com/guitarscore/core/omr/OmrPreprocessorTest.kt` | 模型元数据与非法参数断言 |
| `core/omr/src/jvmTest/kotlin/com/guitarscore/core/omr/OmrInferenceJvmBenchTest.kt` | 新增（默认跳过的基准） |
| `docs/handoff/omr-inference.md` | 本文件 |
