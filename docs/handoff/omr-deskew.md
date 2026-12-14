# 识别通道第五批：去倾斜与推理取消/超时（T-0507）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 前四批：`omr-layout.md`、`omr-inference.md`、`omr-postprocess.md`、`omr-notation.md`。
> 本批补的是两条预处理/调度缺口：扫描/拍照页的倾斜校正，以及推理运行的取消与超时。
> 仍然是纯 Kotlin、零平台依赖、未运行真实 ONNX 模型。

## 1. 做了什么

| 类型 | 文件 | 内容 |
|---|---|---|
| `OmrBinarizer` | `core/omr/.../OmrBinarization.kt` | 把 `LayoutDetector` 的自适应均值二值化抽成共享实现，版面切分与去倾斜共用同一套阈值规则（行为不变，`LayoutDetector` 原 18 个测试全绿） |
| `SkewEstimate` / `OmrDeskewer` / `OmrDeskewResult` | `core/omr/.../OmrDeskew.kt` | 投影方差法估计内容倾斜角（±7°、粗步长 0.5°、细步长 0.05°）；小于 `minCorrectionDegrees`（0.1°）或暗像素不足时不重采样、直接返回原图 |
| `GrayImageRotator` | 同上 | 双线性灰度旋转（正角度顺时针、保持宽高、越界填白、`angleDegrees == 0` 返回拷贝）；`deskew` 内部按 −angle 校正 |
| `OmrRunOptions` / `OmrInferenceCancelledException` / `OmrInferenceTimeoutException` | `core/omr/.../OmrInference.kt` | 协作式取消与时间预算；`OmrInference.infer` / `inferPreprocessed` 新增可选 `options` 参数（都有默认值，原调用不变） |
| 测试 | `OmrDeskewerTest.kt` / `OmrRunOptionsTest.kt` / `OmrDeskewerJvmFixtureTest.kt` | 新增 7 + 6 + 1 个 jvm 用例；真实页面基准（需 `OMR_LAYOUT_FIXTURES`，默认跳过） |

## 2. 去倾斜

### 算法

1. 用 `OmrBinarizer.adaptiveMean` 得到暗像素集合（与版面切分同一阈值，抗拍照阴影）；
2. 对候选角度 α 把每个暗像素绕页面中心旋转 −α，按行累加，得分 = Σ 行计数²；α 等于真实倾斜角时谱线落进同一行、投影最尖；
3. 先 ±`maxAngleDegrees`（7°）粗搜（0.5°），再在最优角 ±粗步长内细搜（0.05°）；
4. 复杂度 O(候选角数 × 暗像素数)，只遍历暗像素，不旋转整图。

角度符号：**正数表示内容向右下斜（顺时针倾斜）**，校正时把页面逆时针转回同角度。`OmrDeskewer.deskew` 返回 `OmrDeskewResult(image, estimate, applied)`；角度绝对值 < 0.1° 时 `applied=false` 且返回原图对象，避免平直扫描件被插值糊一次。

### 用法

```kotlin
val image = /* 平台侧解码后的 GrayImage */
val deskewed = OmrDeskewer().deskew(image)
val page = deskewed.image                    // 后续 detectPageLayout / preparePage 用这张
val layout = detectPageLayout(page)
// deskewed.estimate: angleDegrees（内容倾斜角）、darkPixels、reliable
```

### 实测（本机 2026-12-14，`OMR_LAYOUT_FIXTURES=/tmp/omrprobe/png`）

| 页面 | 尺寸 | 暗像素 | 估计角度 | 估计耗时 |
|---|---|---|---|---|
| lagrima-p1.png | 1240×1754 | 133,716 | 0.0° | 45 ms |
| sor-op60-real.png | 1240×1754 | 95,531 | 0.0° | 23 ms |
| tabi.png | 858×1057 | 89,159 | 0.0° | 11 ms |
| romance-p1.png | 1240×1754 | 135,255 | 0.0° | 19 ms |
| alhambra-p1.png | 1240×1754 | 136,715 | 0.0° | 19 ms |

这些电子排版页都是正的，0.0° 且 `applied=false`（不重采样）；真实倾斜角真值要等拍照语料。

合成页验证：直线基线估计 0.0°；旋转 +2.0°/−1.5°/+3.25° 的页估计误差 ≤ 0.25°；校正后残余 ≤ 0.35°。

### 局限

- 只做全局小角度（默认 ±7°）；不做透视/弯曲/局部倾斜校正；
- 只估计整页角度，不做分系统角度；
- 旋转保持宽高不变，小角度裁掉四角（填白）；大角度/整页旋转会裁掉更多，需要时用 `GrayImageRotator.rotate` 自行处理。

## 3. 取消与超时

```kotlin
val options = OmrRunOptions(
    isCancelled = { jobCancelled },        // 协作式取消检查
    timeoutMillis = 15_000,                // 从调用起算的时间预算；null = 不限
)
val map = OmrInference(session, preprocessor).infer(image, options)
```

- 检查点：预处理前、预处理后、每个会话批次之前/之后；
- 取消抛 `OmrInferenceCancelledException`（message 带阶段，如「第 2 批之后」）；超时抛 `OmrInferenceTimeoutException(timeoutMillis, elapsedMillis)`；
- `session.run` 是阻塞调用，无法被抢占：超时/取消**只在批次边界生效**，单批会完整跑完；
- `clockMillis` 可注入（测试用）；不传时默认 `kotlin.time.TimeSource.Monotonic`；
- `inferPreprocessed(page, options)` 与 `infer(image, options)` 同样接受 `options`；不传时行为与之前一致，零额外开销（只在每个批次边界做两次布尔/空值判断）。

## 4. 验证

- `:core:omr:jvmTest`：**88 个测试全部通过**（本批新增 14 个，含 1 个默认跳过的真实页面基准；含 2 个环境依赖用例）。
- `:core:omr:compileKotlinIosArm64` 编译通过。
- 用例覆盖：直线 0°、三个已知倾斜角估计误差、2.5° 校正后残余、平直页不重采样、空白页/1×1/空图不可靠且不崩溃、旋转方向与全白页、非法参数拒绝；取消（预处理前/批次后）、超时（注入时钟 600ms×2 > 1000ms，精确记录 elapsed=1200）、`inferPreprocessed` 取消、宽松超时跑完 6 批、非法选项拒绝。

## 5. 仍未做（第五批时的清单）

- 符头空心/实心与符干节奏、符号类别分类（谱号/调号/变音记号/休止符）、临时记号落位到符头、TAB 品位管线；
- 平台侧 onnxruntime 三端适配器与真实模型端到端；
- 分系统倾斜、透视/弯曲校正；
- 三关（真机耗时、20 页真值语料、版权方许可）仍未满足。

> 其中「去倾斜接入默认链」已在第 15 批完成（见 §6）；符头/节奏/符号/临时记号/整页管线/
> JVM ONNX 适配器分别见 `omr-rhythm.md`、`omr-symbols.md`、`omr-accidental-scope.md`、
> `omr-pipeline.md`、`omr-onnx.md`；TAB 识别已随 ADR-012 删除。

## 6. 第 15 批：去倾斜接入默认识别链（T-0507）

**改动**：`OmrPageRecognizer` 新增构造参数 `deskewer: OmrDeskewer? = OmrDeskewer()`（默认开启）。
`recognize(image)` 的顺序变为「先去倾斜 → 原图版面切分 → 涂白 TAB → 两次模型推理 → 模型页切版 →
后处理 → 指法检测」。角度低于 `minCorrectionDegrees`（默认 0.1°）或估计不可靠时**不重采样**，
后续流程拿到的还是原始对象；只有真正倾斜的页面才做双线性旋转（宽高不变）。

- `OmrPageReading` 新增两个带默认值的字段：`skewAngleDegrees`（估计的内容倾斜角，正=向右下斜）
  与 `deskewApplied`（本次是否真的重采样校正）。`postprocess()` 拿不到原图，恒为 `0.0 / false`。
- 真正校正时 `warnings` 追加一条说明：「页面倾斜 X.XX° 已校正（双线性旋转，宽高不变）」。
- 坐标口径：`sourceLayout`/`layout`/所有 `notes`/`fingerings` 的坐标都在**校正后**的页面上；
  校正保持宽高不变，因此像素坐标与原图仅是旋转关系（没有现成的逆变换矩阵，需要回映原图的
  调用方请自行用 `GrayImageRotator.rotate(image, +angle)` 复算）。调用方如果已经自己 deskew 过，
  必须传 `deskewer = null` 避免二次旋转。
- 取消/超时只覆盖推理批次的边界；去倾斜估计（真实页 10–45 ms）不检查 `OmrRunOptions`。

**验证**（本批新增 `OmrPipelineTest` 3 个用例，共 6 个）：
- 平直合成页（五线谱 + TAB）：`skewAngleDegrees == 0.0`、`deskewApplied == false`、无倾斜 warning，
  原图两个系统照常切出；
- 同一页 `GrayImageRotator.rotate(+2.0°)` 后：`deskewApplied == true`，估计角度与 2° 误差 ≤ 0.3°，
  warnings 含「倾斜…已校正」，校正后仍切出五线谱 + TAB 两个系统；
- `deskewer = null`：对同样的倾斜页不校正、字段为 0/false、无倾斜 warning（旧行为）。

`./gradlew :core:omr:jvmTest` 141 个用例全过；全仓 `./gradlew jvmTest` 909 个用例全过、0 失败；
`:core:omr:compileKotlinIosArm64` 通过。真实电子排版页（lagrima/sor/romance/alhambra）第五批实测均 0°，
默认链对它们不重采样（只增加 10–45 ms 估计）；真实 114 s/页级模型端到端耗时不受影响。
