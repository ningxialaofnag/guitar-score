> **范围更新（2026-12-14，ADR-012）**：识别范围只有五线谱，TAB 系统只涂白跳过、不识别不采用；T-0507B 已删除。下文有关「TAB 走独立管线」的描述为历史记录。

# 识别通道首批：版面切分、视图合成与模型输入预处理（T-0507）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 依据：ADR-011（oemer 降为参照实现、吉他谱输入先做版面切分）。
> 本轮交付 **版面切分器**、**只留五线谱/TAB 的整页视图合成** 与 **oemer 风格模型输入预处理**
> （`core/omr`）+ 边界回归用例 + 真实页面验证；onnxruntime 会话注入与输出合并/后处理移植
> 仍留在 T-0507 后续批次。

## 1. 做了什么、为什么先做它

ADR-011 的证据：oemer 直接吃「五线谱 + TAB」页会把 TAB 当成第二个低音谱表、品位数字当成符头
（`oemer-spike.md` §9）。所以送进五线谱引擎之前必须先切版：一页切成若干 **谱表系统**，
分出 **记谱五线谱（5 线）** 与 **六线 TAB（6 线）**，再分别走五线谱引擎与 T-0507B 的 TAB 管线。

本轮在 `core/omr` 落地（纯 Kotlin、零平台依赖，jvm 与 iosArm64 共用）：

| 文件 | 内容 |
|---|---|
| `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/GrayImage.kt` | 8 位灰度栅格（0=黑，255=白）、`PixelRect`、`GrayImage.crop`、`GrayImage.fromRasterPage`（只接 GRAY8；PNG/JPEG 由平台侧解码） |
| `.../PageLayout.kt` | `StaffKind`（NOTATION / TAB / UNKNOWN）、`StaffLine`、`StaffSystem`（线 + 线距 + 内容带）、`PageLayout`（`notationSystems()` / `tabSystems()` / `unknownSystems()` / `warnings`） |
| `.../LayoutConfig.kt` | 算法参数与默认值（下表），全部有范围校验 |
| `.../LayoutDetector.kt` | `LayoutDetector(config).detect(image)` 与便捷函数 `detectPageLayout(image)` |
| `.../OmrPreprocessor.kt` | `OmrModelSpec`（UNET_BIG 256 / SEG_NET 288）、`OmrPreprocessor`（缩放→切窗→装批）、`OmrPreprocessedPage`、`OmrInputBatch` |
| `.../PageLayoutOps.kt` | `notationOnlyPage(image, layout)`、`tabOnlyPage(image, layout)`：把不属于目标类别的系统带涂白，保持整页几何 |
| `core/omr/src/commonTest/.../LayoutDetectorTest.kt` | 18 个用例（合成页绘图、边界输入、契约对接） |
| `core/omr/src/commonTest/.../OmrPreprocessorTest.kt` | 8 个用例（缩放目标、窗口位置、批次布局、单像素取值、小图补白、双线性、前置条件） |
| `core/omr/src/commonTest/.../PageLayoutOpsTest.kt` | 5 个用例（只留五线谱/TAB、UNKNOWN 从两视图移除、空结果拷贝、尺寸不匹配拒绝） |
| `core/omr/src/jvmTest/.../LayoutDetectorJvmFixtureTest.kt` | 可选的真实页面验证（`OMR_LAYOUT_FIXTURES` 指向 PNG 目录才跑） |

删除 `Placeholder.kt`（模块已有真实实现）。`core/omr/build.gradle.kts` 只加了
`commonTest.dependencies { implementation(kotlin("test")) }`，没有新增外部依赖。

### 对外用法

```kotlin
val image = GrayImage(width, height, grayBytes)          // 平台侧解码 PNG/JPEG 后按 GRAY8 传入
val layout = detectPageLayout(image)                      // 系统带不重叠、页内、含自己的谱线
val notationPage = notationOnlyPage(image, layout)        // TAB/UNKNOWN 带涂白，保持整页几何
val preprocessed = OmrPreprocessor(OmrModelSpec.UNET_BIG).preprocess(notationPage)
// preprocessed.batches：uint8 RGB NHWC 张量批次 → 交平台侧注入的 onnxruntime 会话
// 另：layout.notationSystems() / tabSystems() 给逐系统信息；tabOnlyPage(image, layout) 给 T-0507B
```

## 2. 算法与参数

1. **自适应均值二值化**：暗像素条件 `pixel < 窗口均值 − C`，窗口 = max(21, min(宽,高)/32) 取奇数。
   用「列和 + 横向滑动和」实现，O(宽×高) 时间、O(宽) 额外内存（没有整张积分图）。
   对拍照阴影有鲁棒性；纯白页/纯黑页不会误检。
2. **候选谱线行**：逐行扫描，允许 ≤ 断口容忍（max(8px, 页宽/60)）的小断口，累计跨度内**暗像素数**
   与**密度**。跨度 ≥ 页宽 × 0.30 且密度 ≥ 0.70 才算候选行。
   （只看跨度或只看暗像素数会把随机噪点整行收进来——实测噪点密度约 0.5，真实谱线 ≥ 0.86。）
3. **合并线带**：连续候选行合并；厚度 > 8px 的黑带丢弃（粗黑边、扫描阴影）。
4. **分组**：相邻线距 > 组内中位线距 × 1.5，或组满 6 条，就换组。
5. **分类**：5 条 → NOTATION；6 条 → TAB；其余 4–6 线组 → UNKNOWN。少于 4 条的组丢弃并记 warning。
6. **内容带**：每组上下各外扩 2.5 倍线距，再在相邻系统之间按两条线中点裁开；
   左右固定为整页宽。上下系统内容带**不重叠、不舍缝、不越页**。

| 参数 | 默认 | 依据（实测） |
|---|---:|---|
| `minLineSpanFraction` | 0.15 | 真实出版页系统约 70% 宽；但行尾短系统（2–3 小节，约 24% 宽）也要检出，0.30 会整行丢掉 |
| `gapToleranceFraction` | 1/40 | 150dpi 页约 31px；经预处理放大 8 倍的小图断口约 47px，1/60 会把谱线拆散 |
| `minLineDensity` | 0.70 | 真实谱线 ≥0.86（最密被覆盖的 TAB 线 0.896；合成页 ≥0.97）；随机噪点最高 0.55 |
| `maxLineThicknessPx` | 8 | 真实谱线 1–2px；粗黑带/黑边 >8px；实际上限取 `max(8, 页高×0.02)`，见下 |
| `maxLineThicknessHeightFraction` | 0.02 | 小图放大到 3.675M 像素后 1px 谱线被插值成 10+ 行，固定 8px 会把整页谱线丢光 |
| `extentTolerancePitches` | 4.0 | 组内各线横向范围允许偏离中位值 4 倍线距；挡住 TAB 上方短横线/文字线并入谱线组 |
| `minStaffLines` / `maxStaffLines` | 4 / 6 | 五线谱 5 线、TAB 6 线；缺线组归 UNKNOWN |
| `groupingGapRatio` | 1.5 | 组内线距实测 10–15px；组间（五线谱↔TAB、上下系统）≥38px |
| `marginSpaces` | 2.5 | 覆盖符干/符尾/加线外延；相邻带按中线裁开 |
| `adaptiveWindowMin` / `Divisor` | 21 / 32 | 1240×1754 页窗口 39px（与原型脚本一致） |
| `adaptiveC` | 10 | 与实测原型一致 |

## 2b. 模型输入预处理（`OmrPreprocessor`）

严格按 `docs/handoff/oemer-spike.md` §2.1 的 oemer 0.1.8 行为实现，不依赖 onnxruntime：

1. **缩放到约 3.675M 像素**：`ratio = sqrt(3_675_000 / (w*h))`，四舍五入（oemer 源码上界写成
   `435000` 少一个 0，导致任何页面都被缩放；本实现照实复现，`targetPixels` 可参数化）。
   双线性插值（与 cv2 默认 INTER_LINEAR 同思路，不保证逐位一致）。
   实测 1240×1754 → 1612×2280（3,675,360 px，误差 <0.01%）。
2. **切窗口**：窗口 = 模型输入边长（`UNET_BIG` 256 / `SEG_NET` 288），步长 128；
   一条轴上的起点为 `0, 128, …` 直到 `length - window`，边缘窗口平移回图内（会重复覆盖）。
3. **组装 uint8 RGB NHWC 批次**：灰度三通道取同一值，**不做归一化**（ONNX 首节点自己 Cast），
   每批 16 个窗口；`OmrInputBatch.rgbUint8[(b*W + y)*W + x)*3 + c]`，`c=0,1,2` 对应 R、G、B。
4. **小图补白**：缩放后仍小于窗口的页面用白色（255）补到窗口边长，不抛异常；
   `OmrPreprocessedPage.padded` 标记是否补过。空图在 `preprocess` 前就抛 `IllegalArgumentException`
   （调用方缺陷，与版面切分的「边界输入返回空结果」约定区分：空图不会走到预处理）。

测试用例（`OmrPreprocessorTest`，8 个全绿）：默认窗口 256/288、1240×1754 的缩放尺寸、
坐标轴窗口位置含边缘平移（12 个 x 起点、步长 128、末位 1356）、80×60 页的批次布局与逐像素
RGB 取值、16 窗口按 3 装批的批次切分与行优先顺序、20×10 小图补白不崩、双线性常量/角点/中心值、
空图与非法参数的显式拒绝。**本批未验证**：与 cv2 缩放结果的逐位对比、真实 ONNX 会话调用的
张量名/形状对接、重叠窗口输出合并（argmax / 平均）。

## 2c. 视图合成：只留五线谱或 TAB 的整页（`PageLayoutOps`）

- `notationOnlyPage(image, layout)`：把 `TAB` 与 `UNKNOWN` 系统的内容带涂白，`NOTATION` 系统原样保留；
- `tabOnlyPage(image, layout)`：只把 `TAB` 系统涂白，`NOTATION` 与 `UNKNOWN` 都保留
  （2026-12-16 第 46 批实现；homr 管线跳过 TAB 时用它，原因见
  `docs/handoff/omr-tab-skip.md`）。

**为什么保持整页尺寸而不是直接喂 `system.band` 裁剪块**：oemer 的预处理按「整页目标 3.675M 像素」
缩放，单系统带很扁（合成样例五线谱带约 1240×99），直接缩放会被放大成 6783×541 的极端长宽比；
保持整页宽高比、只把 TAB 区域涂白，模型输入尺寸与整页一致，谱表几何也与整页坐标对齐。
系统带之外的像素（标题、文字等）原样保留；原图不被修改（返回新 [GrayImage]）。

测试（`PageLayoutOpsTest`，7 个全绿）：只留五线谱后重新切版只剩 1 个 5 线 NOTATION 系统、
只留 TAB 后只剩 1 个 6 线 TAB 系统、UNKNOWN 组在两个视图里都被移除、空切版结果返回独立拷贝、
页面与切版结果尺寸不一致时抛 `IllegalArgumentException`；第 46 批新增
`tabOnlyPageWhitensTabButKeepsNotationAndUnknown` 与
`sixLinesWithStemsAreNotationNotTab`（见 §9）。

## 3. 真实页面验证（本机实测）

测试图不入库（出版谱有版权，见 `oemer-spike.md` §9）。运行方式：

```bash
OMR_LAYOUT_FIXTURES=/tmp/omrprobe/png JAVA_HOME=$(bash _ci/jdk-home.sh) \
  ./gradlew :core:omr:jvmTest --tests '*LayoutDetectorJvmFixtureTest*' --info
```

`2026-12-14` 结果（JVM 桌面，`java -version` 见 `jdk-home.sh`；耗时是单页切版实测）：

| 页面 | 尺寸 | 检出五线谱系统 | 检出 TAB 系统 | UNKNOWN | 耗时 |
|---|---|---:|---:|---:|---:|
| `lagrima-p1.png`（本仓合成样例，五线谱 + TAB） | 1240×1754 | 4 | 4 | 0 | 6 ms |
| `sor-op60-real.png`（真实出版吉他谱页，单谱表 + 6 线 TAB） | 1240×1754 | 3 | 3 | 0 | 6 ms |
| `tabi.png`（oemer 自带钢琴大谱表页） | 858×1057 | 10 | 0 | 0 | 2 ms |

与页面实际结构一致：合成样例是 4 组「五线谱 + TAB」；真实页 3 组；钢琴页 10 个五线谱系统（没有 TAB）。
切版耗时在毫秒级，相对 oemer 的 100+ s 可以忽略；但**这本身不是识别结果**，只是把输入喂对。
在真实页面上再跑一遍整条「切版 → 裁剪 → 预处理」链路的耗时与张量形状没有单独记录——预处理
目前只在合成小图上验证（见 §2b）；真实页面的 `OmrPreprocessor` 结果可在后续批次用
`OMR_LAYOUT_FIXTURES` 同样的方式补测。

## 4. 边界回归语料（含 oemer 两个崩溃用例的对应物）

oemer 原型的崩溃点：`symbol_extraction.parse_clefs_keys` → `bbox.merge_nearby_bbox` 在空 bbox 上
`IndexError`（`oemer-spike.md` §9.1）。本模块的对应约定是：**任何边界输入都返回空结果 + warning，
不抛异常**。单测覆盖（`LayoutDetectorTest`，18 个，JVM 全绿）：

| 用例 | 输入 | 期望 |
|---|---|---|
| 空白页 | 320×240 全白 | 0 系统 + `no_staff_lines` |
| 全黑页 | 320×240 全黑 | 0 系统 + `no_staff_lines`（不崩） |
| 空图 / 过小图 | 0×0、8×8 | 0 系统 + `image_too_small` |
| 粗黑带 | 31px 高实心黑条 | 被厚度上限挡掉，0 系统 + `no_staff_lines` |
| 单线 | 只有一条谱线 | 0 系统 + `no_staff_systems` |
| 随机噪点 | 确定性伪随机 320×240 | 0 系统（密度门槛生效） |
| 断线谱 | 每条线被 8px 断口切开 5 处 | 仍检出 5 线 NOTATION |
| 4 线组 | 4 条线 | 1 个 UNKNOWN，不进 `notationSystems()` |
| 带不重叠 | 紧邻的 5 线 + 6 线 | 内容带按中线裁开，不重叠且都在页内 |
| 裁剪后再切版 | 五线谱/TAB 各自的内容带 | 裁出块只含 1 个系统（5 线 / 6 线） |
| 确定性 | 同一输入两次 | `PageLayout` 逐字段相等 |
| 契约对接 | GRAY8 `RasterPage` | 正常转换并切版；PNG/JPEG 页被明确拒绝（提示需平台解码） |
| 栅格校验 | 尺寸/裁剪越界 | `IllegalArgumentException`（调用方缺陷显式暴露） |

## 5. 已知局限与后续

- **不做倾斜校正**：小角度倾斜靠断口桥接容忍；大倾斜拍照先要平台侧做纠偏（记入 T-0507 后续）。
- **系统左右边界取整页宽**：不做内容 x 范围裁剪；纵向带已按中线切分。
- **4 线组归 UNKNOWN**：不猜成五线谱，宁可让人工/下一阶段处理；UNKNOWN 系统不进五线谱引擎。
- **不做跨页合并**，不识别谱号/调号/拍号（那是后续音符/符号后处理）。
- **单系统裁剪块不直接进 oemer 预处理**：1240×99 的带按 3.675M 像素缩放会变成 6783×541 的极端
  长宽比；本批用整页视图（涂白 TAB）保持 1612×2280，单系统裁剪块的目标像素策略留待后续验证。
- **PNG/JPEG 解码未进 core**：按平台依赖铁律留给平台侧；GRAY8 已可直接对接。
- **未接 onnxruntime**：本批做了版面切分 + 模型输入预处理（缩放/切窗/装批）；会话注入边界
  与输出合并（重叠窗口平均 + argmax）已在下一批 `docs/handoff/omr-inference.md` 落地，
  平台侧真实 ORT 适配器与符号/音符后处理翻译仍在 T-0507 后续批次。
  主引擎资格仍需过 ADR-011 的真机/语料/许可三关。

## 6. 本次变更

| 路径 | 说明 |
|---|---|
| `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/GrayImage.kt` | 新增 |
| `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/PageLayout.kt` | 新增 |
| `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/LayoutConfig.kt` | 新增 |
| `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/LayoutDetector.kt` | 新增 |
| `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/OmrPreprocessor.kt` | 新增 |
| `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/PageLayoutOps.kt` | 新增 |
| `core/omr/src/commonTest/kotlin/com/guitarscore/core/omr/LayoutDetectorTest.kt` | 新增（18 用例） |
| `core/omr/src/commonTest/kotlin/com/guitarscore/core/omr/OmrPreprocessorTest.kt` | 新增（8 用例） |
| `core/omr/src/commonTest/kotlin/com/guitarscore/core/omr/PageLayoutOpsTest.kt` | 新增（5 用例） |
| `core/omr/src/jvmTest/kotlin/com/guitarscore/core/omr/LayoutDetectorJvmFixtureTest.kt` | 新增（真实页面验证，按环境变量启用） |
| `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/Placeholder.kt` | 删除 |
| `core/omr/build.gradle.kts` | 只加 commonTest 的 kotlin("test") |
| `docs/handoff/omr-layout.md` | 本文件 |

没有修改 `contracts/`、`agents/`、`docs/adr/` 或其他 `core/` 模块。


## 7. 2026-12-14 第 16 批：短行尾系统与放大后谱线（T-0008 语料实测暴露）

20 页语料首轮识别时暴露了三类版面切分缺口（与 T-0507 第 15 批去倾斜同链）：

| 现象（语料页） | 根因 | 修复 |
|---|---|---|
| p02/p03 只识别出第一行系统，第二行（3 个小节）整行丢失 | 行尾短系统只占页宽约 24%，被 `minLineSpanFraction=0.30` 拒掉 | 默认降到 0.15；同时给分组加「横向范围一致性」守卫（`extentTolerancePitches=4`），防止短横线（符梁、文字下划线、TAB 上方短线）并入谱线组；0.15 在真实出版页 lagrima/sor/tabi 上的系统数不变（4/4、3/3、10/0） |
| p06–p10（裁到 231–328 px 宽的小页）整页 `no_staff_lines`，所有音符无系统/无小节/全 UNKNOWN | 预处理把整页放大到 3.675M 像素（放大 6.9–9.2 倍），1px 谱线被双线性插值成 10–15 行；`maxLineThicknessPx=8` 把所有谱线当粗黑带丢掉 | 厚度上限改为 `max(maxLineThicknessPx, 页高×0.02)`（`maxLineThicknessHeightFraction`）；240 px 高的边界用例上限仍是 8px，31px 粗黑带照旧被拒 |
| p08（密集四音和弦）谱线被符头覆盖成短段，谱线组被拆散只剩 TAB | 预处理放大后断口绝对值变大，而 `gapToleranceFraction=1/60` 乘的是放大后的页宽（31px），小于实际断口（约 47px） | `gapToleranceFraction` 默认改为 1/40（@1240 约 31px；320 px 噪点页仍取下限 8px） |

**验证**：新增 3 个 `LayoutDetectorTest` 用例（短行尾系统、短横线不并入、放大后 12px 厚谱线），
`:core:omr:jvmTest` 144 个用例全绿（原 141 + 新增 3）；`OMR_LAYOUT_FIXTURES=/tmp/omrprobe/png`
的 3 张真实页面期望不变（lagrima 4/4、sor 3/3、tabi 10/0，unknown 均 0）。
用同参数 Python 复现在 20 页语料的 10 张清晰页模型页（缩放后）上全部检出 `[5,6]`（p01–p05 为两个
`[5,6]` 对），即每个记谱系统 + 下方 TAB 都被正确切出，不再整行丢失。

**未改动**：oemer 模型、后处理、识别链其余部件均未动；校验参数仍按原表；短行尾系统的
`extent` 仍以整条谱线为准（系统左右边界仍取整页宽）。

## 8. 2026-12-15 第 36 批：候选线重复行合并与组内短符梁剔除

第 35 批的宽度比与分组上限修好了 GAPS 的符梁问题，但 138 页真实出版谱抽样里部分系统
5 线变 4 线。`layout --dump-lines` 排查后新增两步（细节、全部页级差异与指标见
`docs/handoff/omr-fingering.md` §6.19 与 ADR-023）：

1. **分组前合并重复行**：行扫描把一条谱线拆成上下两行（如全宽行 + 3 px 下方的右侧短行），
   两行不连续但都过谱线阈值。相邻候选线间距 ≤ 前后相邻间距较小者 × 0.35 时合并，
   **保留较宽那条**的 y 与左右范围、厚度相加。`ref` 用前后两侧间距的较小值，避免组末尾
   （后面是系统间大空白）两线被误并。
2. **分组后剔短符梁**：`splitOutlierGaps` 之后按组内中位宽度去掉 `< minLineWidthRatio`
   （默认 0.5）的线；贴得近的符梁（间距 ≤ 1.5 倍线距）不再让 5 线谱变成 6 线 TAB。
3. 保留第 35 批的 `extentMaxLengthRatio=2.0`、`maxGroupingLines=12`。

`LayoutConfig` 新增 `minLineWidthRatio=0.5`；`LayoutDetector.dumpDetectedLines` 与
`omr-corpus layout --dump-lines` 输出未分组的 `y thickness left right` 供排查。

验证（138 页，同一脚本重测基线）：NOTATION 735→761、TAB 35→33、UNKNOWN 52→43、无
UNKNOWN 系统页 99→103、系统总数 822→837；没有任何一页 NOTATION 数下降。仍变差的页与
GAPS 20 页（110/0/0 不变）见 §6.19。


## 9. 2026-12-16 第 46 批：六线组按符干判 TAB

密集吉他记谱的符梁也是一条几乎通栏的横线，与 5 条谱线等距，5 线谱会被分成 6 线并
误判成 TAB；App 的 `skipTabSystems` 会把误判的系统带涂白，纯五线谱页因此丢音
（doc13-p0008 6 个系统全是这样）。本批在 `LayoutDetector` 分类前对 6 线组数符干列：
每条 x 列在谱线上下各一线距内最长连续暗像素落在 `[2.2, 3.8] × 线距` 的列数，
超过 `LayoutConfig.tabMaxStemColumns`（默认 40）判 NOTATION，否则 TAB。真 TAB 只有
数字（≤1.5 倍）与通高小节线（≥4 倍），实测最多 27 列；被误判的五线谱 49 列起。

138 页真实出版谱抽样（同一脚本）：NOTATION 761→767、TAB 33→27、UNKNOWN 43 不变、
含 TAB 的系统页 10→7（doc13-p0008 4 个、doc13-p0015 1 个、doc12-p0010 1 个回到
NOTATION；doc03 的 27 个真 TAB 与 doc00 一个鬼影六线组仍为 TAB）。`PageLayoutOpsTest`
新增 2 例（5→7）。详细验证、识别抽检与限制见 `docs/handoff/omr-tab-skip.md`、ADR-074。
