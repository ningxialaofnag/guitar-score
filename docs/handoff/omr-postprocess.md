> **范围更新（2026-12-14，ADR-012）**：识别范围只有五线谱，TAB 系统只涂白跳过、不识别不采用；T-0507B 已删除。下文有关「TAB 走独立管线」的描述为历史记录。

# 识别通道第三批：连通域提取与符头归属（T-0507）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 前两批：`omr-layout.md`（版面切分/视图/预处理）、`omr-inference.md`（会话注入/重叠窗口合并）。
> 本批交付模型输出之后的 **后处理第一层**：`OmrClassMap` → 连通域候选（谱线/符号/符头等），
> 以及把符头候选按版面定位到五线谱系统并换算为 `staffStep`。仍然没有真正运行 ONNX 模型；
> 没有做符干节奏、谱号/调号读音、TAB 品位数字识别。

## 1. 做了什么

| 类型 | 文件 | 内容 |
|---|---|---|
| `OmrUnetChannel` / `OmrSegChannel` | `core/omr/.../OmrBlobs.kt` | 两个官方模型的输出通道常量（unet 3 类、seg 4 类） |
| `OmrBlob` | 同上 | 8 邻接连通域：bbox、面积、质心、填充率、平均/峰值置信度 |
| `OmrShapeExtractor` | 同上 | `extractBlobs(map, channel)`；按通道语义的 `extractUnet` / `extractSeg`；可按最小面积与平均置信度过滤 |
| `UnetShapes` / `SegShapes` | 同上 | 按模型语义分组的候选集合 |
| `OmrNotehead` / `OmrNoteAssigner` | `core/omr/.../OmrNoteAssigner.kt` | 符头候选归入五线谱系统，换算成以顶线为 0 的 `staffStep`（半格单位） |
| `OmrPreprocessor.preparePage` | `core/omr/.../OmrPreprocessor.kt` | 公开「与推理完全同一规则」的缩放/补白整页，供版面切分与后处理共用同一坐标系 |
| 测试 | `OmrBlobsTest.kt` / `OmrNoteAssignerTest.kt` / `OmrPreprocessorTest.kt` | 新增 14 个 jvm 用例（7 + 6 + 1） |

没有新增第三方依赖，没有改 `contracts/`；`core/omr` 仍可在 jvm 与 iosArm64 编译。

## 2. 用法

```kotlin
val notationOnly = notationOnlyPage(page, detectPageLayout(page))   // 原图坐标，先把 TAB 涂白
val preprocessor = OmrPreprocessor(OmrModelSpec.SEG_NET)
val modelPage = preprocessor.preparePage(notationOnly)               // 与类别图同一坐标系
val layout = detectPageLayout(modelPage)                             // 缩放后的五线谱/TAB 系统
val segMap = OmrInference(segSession, preprocessor).infer(notationOnly)
val shapes = OmrShapeExtractor(minArea = 4, minMeanProbability = 0.5).extractSeg(segMap)
val notes = OmrNoteAssigner().assign(shapes.noteheads, layout)
// notes[i].systemIndex：所属五线谱系统；staffStep：顶线 0 / 间 1 / 二线 2 … 底线 8 / 越界为负或 >8
```

通道语义（与 `oemer` `constant_min.py` / `ete.py` 一致）：

| 模型 | 通道 | 含义 | 提取入口 |
|---:|---|---|---|
| unet_big | 1 | 谱线 + 加线 | `extractUnet().staffLines` |
| unet_big | 2 | 非谱线符号 | `extractUnet().symbols` |
| seg_net | 1 | 符干 + 休止符 + 小节线 | `extractSeg().stemsRestsBarlines` |
| seg_net | 2 | 符头 | `extractSeg().noteheads` |
| seg_net | 3 | 谱号 + 调号 + 变音记号 | `extractSeg().clefsKeysAccidentals` |

注意：`unet_big` 与 `seg_net` 的通道 2 编号相同、语义不同；`extractUnet` 只接受 3 通道类别图，
`extractSeg` 只接受 4 通道类别图，传错会抛 `IllegalArgumentException`。

## 3. 算法与口径

### 3.1 连通域（`OmrShapeExtractor`）

- 固定 **8 邻接**：斜着的符头碎片、扫描倾斜造成的斜接谱线不会被拆成两个域；
- 逐像素扫描 + BFS：每遇到一个未访问的同类像素就完整遍历它的连通域；队列与 visited 数组
  都是 `宽×高` 量级，时间 O(宽×高)、额外内存 O(宽×高)（1612×2280 页约 18–22 MB）；
- 过滤在完整 BFS **之后** 才做，因此小噪点被丢弃不会把连通域切碎；
- `minArea`（默认 1）与 `minMeanProbability`（默认 0.0，范围 [0,1]）是可选降噪门槛；
- 结果顺序按行优先扫描（先遇到的最上行/最左像素），过滤后从 0 连续编号，确定性可复现；
- 每个 `OmrBlob` 记录 `area`、质心、bbox、`fillRatio`、`meanProbability`、`peakProbability`。
  这些都是**几何/置信度事实**，不做语义分类；空心符头/实心符头、谱号/休止符等留给
  后续分类器与形状规则。

### 3.2 符头归属（`OmrNoteAssigner`）

- 输入：[`SegShapes.noteheads`]、与类别图**同坐标系**的 `PageLayout`；
- 只有 `NOTATION` 系统参与匹配（TAB/UNKNOWN 不接五线谱符头）；
- 规则：符头质心 y 落入某系统内容带 `[band.top, band.bottom)` 即归该系统；内容带由
  `LayoutDetector` 生成、相邻系统按中线裁开，所以不会双重归属；
- `staffStep = round((centroidY - topLineY) / (linePitchPx / 2))`：顶线 0，第一间 1，
  第二线 2，……，底线 8；顶线以上为负、底线以下 >8。**它是谱表位置，不是音高**，
  还需谱号与调号才能换成音名；
- 落在所有内容带之外的符头保留在结果中，`systemIndex` 与 `staffStep` 同时为 null；
  不猜系统，也不丢弃；
- 行距为 0 的系统视为调用方数据缺陷，抛 `IllegalArgumentException`。

### 3.3 `preparePage` 的坐标契约

`OmrPreprocessor.preparePage(image)` 与 `preprocess` 使用相同缩放/补白规则，返回
`scaledWidth × scaledHeight` 的灰度页。模型类别图、版面切分、符头归属必须都在这个坐标系里；
直接对原始 1240×1754 页面切版再拿去匹配 1612×2280 类别图会错位。本批把这一点做成公开方法，
并在测试里用「preparePage → detectPageLayout → OmrClassMap → extractSeg → assign」串通验证。

## 4. 测试与实测

`JAVA_HOME=$(bash _ci/jdk-home.sh) ./gradlew :core:omr:jvmTest`：**58 个测试全部通过**
（其中 2 个是环境依赖用例：真实页面切版 fixture 与合并基准，默认直接返回；本批新增的 14 个
均为常驻断言用例）：

| 用例 | 验证点 |
|---|---|
| `OmrBlobsTest.extractsEightConnectedComponentsWithGeometryAndConfidence` | BFS 归属、bbox/面积/质心/填充率/平均与峰值置信度、8 邻接斜接、过滤后重新编号 |
| `diagonalOnlyPixelsAreOneComponentUnderEightConnectivity` | 只有对角相邻的像素必须合并；距离 2 的必须分开 |
| `filtersByAreaAndMeanProbabilityWithoutBreakingLargeComponents` | 最小面积/平均置信度过滤；小噪点旁的大连通域不被切碎 |
| `handlesEmptyMasksAndImageBorders` | 空掩码返回空；贴四边的连通域不越界不裁切 |
| `unetAndSegWrappersUseOemerChannelSemantics` | 3 通道 unet 的谱线/符号与 4 通道 seg 的符干/符头/谱号按通道语义分组 |
| `wrapperChannelCountsAndPreconditionsAreEnforced` | 通道数不匹配、通道越界、非法过滤参数被显式拒绝 |
| `extractionIsDeterministic` | 同一类别图两次提取逐字段一致 |
| `OmrNoteAssignerTest.assignsStaffStepsRelativeToTopLineAndSkipsTabAndGaps` | 顶线/间/线/底线/上方位置换算；系统间空隙与 TAB 带不归属；未定位符头保留 |
| `bandBoundaryIsInclusiveOnTopAndExclusiveOnBottom` | 内容带边界半开区间，避免无主/双主 |
| `emptyInputsAndEmptyLayoutAreSafe` | 空输入、空版面、只有 TAB 的页面不崩 |
| `noteheadRecordsRequireSystemAndStepTogether` | `systemIndex`/`staffStep` 必须同时有值或同时为空 |
| `integratesPreparedPageLayoutWithSegNoteheadBlobs` | `preparePage → 版面切分 → 类别图 → 连通域 → 归属` 全链路坐标一致 |
| `zeroLinePitchIsRejectedInsteadOfReturningGarbage` | 行距为 0 的系统显式拒绝 |
| `OmrPreprocessorTest.preparePageMatchesPreprocessedDimensionsAndPadsTinyImages` | `preparePage` 与 `preprocess` 尺寸一致；小图补白为白底 |

**真实页尺寸基准**（`OMR_BENCH=1`，假会话/合成类别图，不含 ONNX 推理）：

```bash
OMR_BENCH=1 JAVA_HOME=$(bash _ci/jdk-home.sh) \
  ./gradlew :core:omr:jvmTest --tests '*OmrInferenceJvmBenchTest*' --info
```

| 项 | 输入 | 5 次耗时（ms） |
|---|---|---:|
| `extractUnet`（1572×2280，20 个 2px 谱线连通域 + 100 个 4×4 符号块） | 3 通道类别图 | 4.3, 4.4, 5.3, 5.5, 5.6 |
| 合并层（上一批，1612×2280，204 窗） | unet 3 通道 / seg 4 通道 | 55.7–65.0 / 76.3–86.8 |

连通域提取是 CPU 毫秒级，远小于模型推理本身；真实模型输出上的连通域数量与形态仍待平台侧
ORT 接入后验证（本批只验证合成类别图，不能拿来说明真实谱面准确率）。

## 5. 仍未做 / 后续

- **谱线语义化**：目前 `staffLines` 是类别 1 的连通域，不等于已按系统分好的五条谱线；
  谱线排序、断线补齐、与 `LayoutDetector` 的几何对齐还没做；
- **符号分类**：`symbols`/`clefsKeysAccidentals` 只有 bbox，没有谱号/调号/升降号/休止符/
  小节线分类（oemer 用 4 个 RBF-SVM 分类器，需要移植；也尚未做）。
- **符头精分类**：没有空心/实心（全音符/二分音符/四分音符）判定、没有去噪形态学、
  没有把分裂的符头合并；`OmrNotehead` 也不含节奏信息。
- **音高**：`staffStep` 是谱表位置，缺谱号/调号/加线规则，尚不能换算为音名/八度与指法输入。
- **TAB**：`T-0507B` 的弦线定位、品位数字、圈号与 pima 识别完全没开始。
- **真实模型**：三端仍是接口边界，JVM/iOS/鸿蒙 ORT 适配器与真实模型的端到端验收不在本批。
- **取消/超时**：`OmrInference` 与提取器都还没有接取消检查；T-0507 的三关（真机/语料/许可）
  仍未满足。

## 6. 本次变更

| 路径 | 说明 |
|---|---|
| `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/OmrBlobs.kt` | 新增：通道常量、`OmrBlob`、`OmrShapeExtractor`、unet/seg 分组结果 |
| `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/OmrNoteAssigner.kt` | 新增：`OmrNotehead`、`OmrNoteAssigner` |
| `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/OmrPreprocessor.kt` | 新增 `preparePage`；`preprocess` 改用它，行为不变 |
| `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/OmrInference.kt` | `OmrClassMap` 增加同模块内读取类别/概率的零检查访问器（供提取器用） |
| `core/omr/src/commonTest/kotlin/com/guitarscore/core/omr/OmrBlobsTest.kt` | 新增（7 用例） |
| `core/omr/src/commonTest/kotlin/com/guitarscore/core/omr/OmrNoteAssignerTest.kt` | 新增（6 用例） |
| `core/omr/src/commonTest/kotlin/com/guitarscore/core/omr/OmrPreprocessorTest.kt` | 新增 `preparePage` 用例（+1） |
| `core/omr/src/jvmTest/kotlin/com/guitarscore/core/omr/OmrInferenceJvmBenchTest.kt` | 追加连通域提取基准（默认跳过） |
| `docs/handoff/omr-inference.md` | 修正「截至上一批的测试总数」为 44（含默认跳过的基准） |
| `docs/handoff/omr-postprocess.md` | 本文件 |
