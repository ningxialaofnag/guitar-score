> **范围更新（2026-12-14，ADR-012）**：识别范围只有五线谱，TAB 系统只涂白跳过、不识别不采用；T-0507B 已删除。下文有关「TAB 走独立管线」的描述为历史记录。

# 识别通道第七批：符号类别分类（SVM 推理）与 GSVM 权重格式（T-0507）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 前六批：`omr-layout.md`、`omr-inference.md`、`omr-postprocess.md`、`omr-notation.md`、
> `omr-deskew.md`、`omr-rhythm.md`。
> 本批把 oemer 的 4 个 sklearn RBF-SVC 符号分类器接到纯 Kotlin 后处理里；**已用真实
> oemer 权重与 sklearn 逐例对比验证**，但真实 ONNX 模型端到端仍未跑（平台适配器未接）。

## 1. 做了什么

| 类型 | 文件 | 内容 |
|---|---|---|
| `OmrSvmModel` / `OmrSvmPrediction` | `core/omr/.../OmrSvm.kt` | GSVM 二进制模型解码（严格校验，拒绝截断/尾随/尺寸不符）；RBF 核 + libsvm one-vs-one 决策与投票，与 sklearn `_dense_decision_function` 一致到 1e-14 |
| `OmrGlyphClassifier` / `resizeGlyphFeatures` | 同上 | 符号裁剪区域：类别图上按 blob 通道取二值 mask（255/0），按像素中心对齐双线性缩放到模型 40×70 并取整，再分类 |
| `OmrSymbolType` / `OmrClassifiedSymbol` / `OmrSymbolClassifier` | `core/omr/.../OmrSymbolClassifier.kt` | 照 oemer `parse_clefs_keys` 的几何规则把 seg 第 3 通道候选分成谱号（`clef` 模型）与调号/变音记号（`sfn` 模型）；两者都不满足的留 `UNKNOWN` 不送模型；TAB 区候选跳过 |
| `export_gsvm.py` | `core/omr/models/export_gsvm.py` | 把 `sklearn_models/<name>.model` 的 pickle dict 导出为 `.gsvm`（含 `--cases` 生成 sklearn 期望标签、`--verify` 独立解码复检） |
| 测试 | `OmrSvmTest.kt` / `OmrSymbolClassifierTest.kt` / `OmrSvmModelJvmFixtureTest.kt` / `OmrSvmTestFixtures.kt` | 新增 7 + 4 + 1 = 12 个 jvm 用例；真实模型用例由 `OMR_GSVM_FIXTURES` 控制，默认跳过 |

## 2. 为什么要在 Kotlin 里自己算 RBF

oemer 的 4 个 SVM（`clef` / `rests` / `rests_above8` / `sfn`）合计 1,556 个支持向量 × 2,800 维，
是 sklearn 的 RBF-SVC（不是神经网络），推理只需要：`_gamma`、`classes_`、`n_support_`、
`support_vectors_`、`_dual_coef_`、`_intercept_`。自己算省掉一次 ONNX 导出（21.8MB float64
图）和一个 session，权重压成 float32 原本约 17MB——实际发现支持向量全是 0..255 整数
（float64 存储），**按 u8 无损压缩后 4 个模型合计只有 4.39 MB**（`.gsvm` 实测字节：
clef 306 KB、rests 803 KB、rests_above8 2.19 MB、sfn 1.09 MB）。

## 3. GSVM 格式与导出

二进制布局（小端）见 `OmrSvmModel` KDoc 与 `export_gsvm.py` 顶部注释：

```
magic "GSVM" | u32 version=1 | u32 width | u32 height | u32 featureSize=width*height
f64 gamma | u32 classCount | classCount × (u32 len + UTF-8 name)
u32 supportCount | classCount × u32 nSupport
pairCount × f64 intercept                 # pairCount = K*(K-1)/2，顺序 (0,1),(0,2)…
(K-1) × supportCount × f64 dualCoef       # 行主序
supportCount × featureSize × u8 supportVectors
```

导出（需要 numpy + scikit-learn 才读得动 `.model` 里的 SVC pickle；权重不进仓库，按
`core/omr/models/FETCH.md` 取回）：

```bash
python -m venv /tmp/omrvenv && /tmp/omrvenv/bin/pip install numpy scikit-learn
/tmp/omrvenv/bin/python core/omr/models/export_gsvm.py \
  --models-dir core/omr/models/sklearn_models --out-dir /tmp/gsvm \
  --cases 64 --seed 12345 --verify
```

导出器会打印每个模型的字节数/类别/gamma/nSupport，并用独立解码器对 32 个随机输入与
sklearn `model.predict` 复检（4 个模型全一致）。

## 4. 用法

```kotlin
// 平台侧把导出的 .gsvm 读成 ByteArray（资产/下载文件均可）
val clefModel = OmrSvmModel.decode(clefBytes)
val sfnModel = OmrSvmModel.decode(sfnBytes)

val seg = OmrShapeExtractor(minArea = 4, minMeanProbability = 0.5).extractSeg(segMap)
val symbols = OmrSymbolClassifier(clefModel, sfnModel).classify(
    seg = seg,                   // 只用 seg.clefsKeysAccidentals
    layout = layout,             // detectPageLayout 的结果（同一坐标系）
    classMap = segMap,           // 用于按 blob 通道裁二值 mask
)
for (s in symbols) {
    // s.systemIndex / s.staffStep（已定位）；s.type: G_CLEF/F_CLEF/SHARP/FLAT/NATURAL/UNKNOWN
    // s.prediction: 原始 SVM 判决（label/classIndex/votes/decisions）或 null
}
```

单个符号分类也可以用 `OmrSvmModel.predict(DoubleArray(2800))` 或
`OmrGlyphClassifier(model).predict(region: GrayImage)` / `predict(classMap, blob)`。

## 5. 关键约定

- **one-vs-one 与 dualCoef 布局**：第 i 类支持向量用 `dualCoef[j-1]` 行、第 j 类用
  `dualCoef[i]` 行，加 `intercept[pair]`；`> 0` 投给类号小的 i，否则投给 j；得票最多者胜，
  平票取类号小者。这与 sklearn/libsvm 的 `_dense_decision_function` 以及 `predict` 完全一致
  （真实模型 4×64 组 LCG 特征 + 导出器 4×32 组随机特征零差异）。
- **符号几何规则**（行距归一化）：`areaSizeRatio = w*h/pitch² > 3.5` 且 `fillRatio < 0.45`
  → 谱号候选；否则 `w > 0.5 pitch 且 h > 0.5 pitch` → 调号/变音记号候选；其余 `UNKNOWN`
  （保留，不丢弃、不跑模型）。TAB/内容带外候选不归属五线谱系统，**不进入返回值**。
- **词表边界**：`clef` 模型只有 `gclef`/`fclef`（没有 C 谱号），`sfn` 只有
  `sharp`/`flat`/`natural`（没有重升/重降）。构造 `OmrSymbolClassifier` 时会检查模型标签
  是否齐全，缺了直接抛 `IllegalArgumentException`。
- **形状 ≠ 角色**：同一个 `SHARP` 可能是调号里的升号，也可能是符头前的临时升号；
  本批只给形状类别，调号/临时记号的归属要靠相对位置在后续批次里决定。
- **缩放差异**：`resizeGlyphFeatures` 用像素中心对齐的双线性插值替代 oemer 的 PIL
  `Image.resize`（L 模式默认 BICUBIC）；笔画边缘会有几个灰阶差，SVM 判决对这种扰动不敏感，
  但这不是逐位复现 oemer 的缩放。
- **裁剪差异**：oemer 在分类前对 clef/key 通道做了形态学开闭、bbox 合并与过滤；这里直接
  用连通域 bbox。

## 6. 验证

- `:core:omr:jvmTest`：**116 个测试全部通过**（本批新增 12 个；含 2 个环境依赖用例，
  其中真实模型用例已用 `OMR_GSVM_FIXTURES=/tmp/gsvm` 跑过）。
- **真实 oemer 权重验证**（2026-12-14，JVM）：4 个模型 / 256 个 LCG 随机特征用例
  **与 sklearn `predict` 全部一致**：clef 64/64、rests 64/64、rests_above8 64/64、sfn 64/64；
  解码耗时 0.2–3.1 ms，单次分类平均 0.5–1.3 ms（JVM 热态）。
- `:core:omr:compileKotlinIosArm64` 编译通过。
- 合成用例覆盖：二类决策符号与零决策归属、三类 one-vs-one 系数布局精确值、平票取小类号、
  特征维度不符拒绝、畸形 GSVM（魔数/版本/截断/尾部/尺寸/nSupport/gamma/重名）拒绝、
  中心对齐缩放取整、类别图裁剪与直接区域预测一致、越界通道/图外 blob 拒绝、
  谱号/调号/小符号/TAB 候选筛选与 F_CLEF/SHARP/FLAT/NATURAL 映射、缺标签模型与非法参数拒绝。

## 7. 仍未做

- **休止符分类**：已在第八批完成，见 `omr-rests.md`（`OmrRestDetector`：排除小节线与已匹配
  符头的符干、聚类合并、两阶段 `rests`/`rests_above8`）；谱号/调号通道的形态学开闭与 bbox
  合并仍没移植；
- **调号与临时记号落位**：已在第十批完成，见 `omr-keys.md`（`OmrSymbolInterpreter` +
  `OmrNotationReader` 的 `accidentals`）；临时记号作用域与系统内换谱号仍未做；
- 真实 ONNX 模型端到端与平台侧 onnxruntime 三端适配器；
- TAB 品位管线（T-0507B）、去倾斜接入默认预处理链、分系统倾斜/透视；
- 真实 seg_net 输出上的阈值/词表/缩放校验（目前只在合成类别图与真实 SVM 权重上验证）；
- 三关（真机耗时、20 页真值语料、版权方许可）仍未满足。
