> **已撤销（2026-12-14，ADR-012）**：作者新版《详细方案 v1.3》§6.3.1 规定识别范围只有五线谱、六线谱只由算法生成、不识别原图 TAB；《开发手册 v1.2》已删除 T-0507B。本文件记录的 TAB 识别实现与校准已从 `core/omr` 移除（git 历史保留），仅作历史资料。识别范围与任务卡现状见 `route-alignment.md`。

# 识别通道第十三/十四批：TAB 独立识别（T-0507B）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 前置：`omr-layout.md`（版面切分把六线系统判为 TAB）、`omr-pipeline.md`（整页管线把 TAB 涂白后跳过）。
> 本批把「TAB 系统 → 弦/品位/圈号/pima + 与五线谱音高交叉校验」做成纯 Kotlin 管线；
> 平台侧 ONNX 适配器仍未接。第二批（§7）用一张真实出版吉他谱页把识别阈值校准到
> 63/63 个品位数字全对，并修掉「数字压在连续谱线上被擦线切成两半」的漏检。

## 1. 做了什么

| 类型 | 文件 | 内容 |
|---|---|---|
| 调弦与字形类型 | `core/omr/.../TabGlyph.kt` | `TabTuning`（标准调弦 EADGBE，弦 1 = 高音 e′ = 最上面一条线）、`TabGlyphAlphabet`、`TabGlyph`、`TabGlyphPrediction`、`TabGlyphClassifier` 接口、`TabGlyphTemplateClassifier`（内置模板匹配） |
| 模板与导出脚本 | `TabGlyphTemplates.kt`、`core/omr/models/export_tab_templates.py` | 数字 0–9 与 p/i/m/a 每标签 3 套字体（Arial Bold / Times New Roman Bold / Courier New Bold）的 16×24、4bit 量化模板（共 42×384 个 4bit 值）；脚本可复现生成 |
| TAB 识别 | `core/omr/.../TabRecognition.kt` | `TabRecognitionConfig`、`TabFretEvent`、`TabStringMarker`、`TabPima`、`TabSystemReading`、`TabPageReading`、`TabRecognizer` |
| 交叉校验 | `core/omr/.../TabCrossValidation.kt` | `TabNotationCrossValidator`、`TabConflictKind`、`TabConflict`、`TabCrossCheck`、`TabCrossValidation` |
| 管线接入 | `core/omr/.../OmrPipeline.kt` | `OmrPageRecognizer` 新增可选 `tabRecognizer`；`OmrPageReading` 新增 `tab: TabPageReading? = null`（未注入为 null，既有调用不破坏） |
| 测试 | `commonTest/.../TabGlyphClassifierTest.kt`、`TabRecognitionTest.kt`、`TabCrossValidationTest.kt` | 新增 14 个 jvm 用例（合计 149 个，全绿） |

## 2. 识别流程

`TabRecognizer().recognize(image, layout)`，其中 `layout` 必须是**原图坐标系**的
`detectPageLayout(image)` 结果（TAB 识别不走模型页缩放）：

1. 只处理 `StaffKind.TAB` 的六个线系统（不够六条线记 warning 仍继续）；整页用
   `OmrBinarizer.adaptiveMean` 二值化，但 TAB 用自己的偏移 `glyphBinarizationC`（默认 40，
   比版面切分的 10 严格：C=10 会把抗锯齿灰边算成笔画，数字变粗后 3/8 易混）；
2. **擦谱线**：只在已知线心 ± 厚度范围内、把连续暗像素长度 ≥ `staffLineRunInPitches × 行距`
   （默认 0.9）的行段擦掉——数字横笔画短于这个阈值，不会被擦；
3. **连通域 + 跨线合并**：内容带内 8 邻接 BFS，得到每个字形的紧裁掩码、面积、质心、洞面积
   （`enclosedHoleArea`）；数字压在连续谱线上时，擦线会把数字切成上下两半，因此先做
   `mergeAcrossLines`：对每条谱线找「下沿贴线」的上半块与「上沿贴线」的下半块（距线心
   ≤ max(2px, 厚度/2 + 1.5px)、横向重叠 ≥ 较窄者 60%、合并后不超高）并并回一个字形；
   相邻两弦的数字间隙在两条线中间、不贴线，不会被错误合并；合并后重算封闭洞面积；
4. **圈号**：宽、高都 ≥ `ringMinWidth/HeightInPitches`（默认 0.9）且洞面积/包围盒 ≥
   `ringMinHoleRatio`（默认 0.22）的连通域判为环；环内找中心在环内、包围盒在环内（±2px）的最大连通域，
   按 DIGITS 分类。内圈数字 1..6 → `TabStringMarker(string)`；否则 `string = null` 并计 warning。
   环和环内数字都不再进入品位/标注；
5. **角色归属**：剩余字形按质心到最近谱线的垂直距离分流——
   - ≤ `onLineToleranceInPitches`（默认 0.4）行距：压在线上，算品位数字。高位数字要求
     高 `0.6..1.25` 行距、宽 `0.3..1.15` 行距（真实品位数字约高 0.87–0.93、宽 0.53–0.67 行距；
     弦名文字约高 0.53、宽 1.0–1.2，花体 TAB 谱号碎片高 1.4–1.5，小节线碎片宽 2–3px），
     线从上到下依次是第 1..6 弦；
   - 否则若 ≤ `annotationMaxDistanceInPitches`（默认 1.8）行距：线外标注（pima / i 的点等）；
   - 更远：带外装饰，忽略；
6. **多位数品位**：同一弦上的字形按 x 排序，相邻包围盒间隙 ≤ `maxDigitGapInGlyphHeights × 较高字形高度`
   且垂直中心差 ≤ `maxDigitVerticalDeltaInPitches` 时合并（`12`、`10`…），逐字分类后拼数字；
   有未认出字母、前导零或超过 `maxFret` 时 `fret/midi = null` 并记 warning，事件仍保留；
   发声音高 = `TabTuning.soundingMidi(string, fret, openMidi)`；
7. **pima**：线外标注先做竖向合并（横向重叠 ≥ 较窄者一半、竖向间隙 ≤ 0.4 行距、合并后不超高——
   把 `i` 的点与竖笔拼回一个字形），合并后要求宽 `0.2..0.9` 行距、高 ≥ 0.35 行距、高宽比 ≤ 3.0
   （排除 2–3px 宽的小节线竖条）；再用 PIMA 候选集分类；命中 p/i/m/a 的吸附到同系统中
   水平距离最近、且垂直中心差 ≤ `pimaAttachVerticalDistanceInPitches`（默认 1.3 行距）的品位事件
   （水平 ≤ `pimaAttachDistanceInPitches`，默认 2.0 行距）。吸附不到事件的字母不再作为
   `TabPima` 输出（它们多是标题/弦名/五线谱文字），只计 warning `pima_unattached:N`。
   分类时 DIGITS 与 PIMA 候选集互斥，避免 `a` 被认成 `8`、`i` 被认成 `1`。

输出坐标全部是**原图像素**。`OmrPageReading.layout` 是模型页坐标，两者不要混用；
`OmrPageRecognizer` 注入 `TabRecognizer` 时会把原图 + 原图 `sourceLayout` 的结果放进 `reading.tab`。

## 3. 模板分类器

- 归一化：字形掩码按紧包围盒做「像素中心对齐双线性」缩放到 16×24（与
  `resizeGlyphFeatures` 同公式），量化到 0..15；模板由 `export_tab_templates.py` 用同一公式生成；
- 判决：与候选字符集（DIGITS 或 PIMA）所有字体模板做 Pearson 相关，取最高分；
  低于阈值（默认数字 0.35、pima 0.30）返回 `label = null`，`confidence` 为最高相关系数；
- 离线抽查（macOS 10 种系统字体 × 6 字号，600 例）：数字 595/600 命中（99.2%），
  pima 240/240 命中（字母候选集仅 p/i/m/a）；测试用的 5×7 点阵数字 10/10；
- 模板来源是系统字体渲染后的二值小图（不发行字体文件）；只覆盖常见印刷粗体，
  手写体/装饰体不在范围内；真实 TAB 页准确率**未标定**；
- `TabGlyphClassifier` 是可注入接口，平台后续可换成 ONNX/自训练模型，`TabRecognizer` 无需改动。

## 4. 交叉校验

```kotlin
val layout = detectPageLayout(image)
val tab = TabRecognizer().recognize(image, layout)
// 1) 整页：用同一张图跑 OmrPageRecognizer 得到 reading（有 TAB 时先原图切版）
val report = TabNotationCrossValidator().validate(reading, tab)
if (!report.isConsistent) {
    for (c in report.conflicts) println("${c.kind}: ${c.message}")
}
// 2) 或者自己配对后逐对校验
val check = TabNotationCrossValidator().crossCheck(
    tabSystemIndex = 1, notationSystemIndex = 0,
    notationNotes = notesOfSystem0, tabSystem = tab.systems.first(),
)
```

- **配对**：按原图版面系统顺序扫描，TAB 配对它前面最近的、未配对的五线谱系统
  （常见版式「五线谱在上、TAB 在下」）；页面有 TAB 时每个五线谱系统都应有一个紧随其后的 TAB，
  否则报 `NOTATION_SYSTEM_WITHOUT_TAB`；`requireEveryNotationSystem = false` 可关闭这一条；
- **音高口径**：五线谱侧取 `OmrNotatedNote.soundingMidi`（已含吉他高音谱号低八度），
  TAB 侧取 `TabFretEvent.midi`（空弦 + 品位）；两边按**多重集**比较（和弦顺序无关）；
- **冲突类型**：
  - `MISSING_IN_TAB` / `EXTRA_IN_TAB`：五线谱有而 TAB 没有 / TAB 有而五线谱没有；
  - `OCTAVE_MISMATCH`：两边音高整差 12（记谱口径/八度换算问题）；
  - `TAB_FRET_UNRECOGNIZED`：TAB 事件品位没认出，无法参与比对；
  - `NOTATION_SYSTEM_WITHOUT_TAB`、`TAB_SYSTEM_UNPAIRED`、`TAB_SYSTEM_MISSING`、
    `NOTATION_SYSTEM_NOT_FOUND`：版面配对/系统映射问题；
- **系统号映射**：原图第 k 个五线谱系统 ↔ 模型页第 k 个记谱系统（按 `reading.layout.notationSystems()`
  顺序）。模型页漏检/多检会报 `NOTATION_SYSTEM_NOT_FOUND` 或产生错配，这是当前切版一致性的已知前提；
- 页面没有 TAB 时 `applicable = false`、冲突为空（`isConsistent = true` 仅表示无可校验内容），
  `warnings` 含 `no_tab_systems`；TAB 系统的警告汇总到 `report.warnings`（前缀 `tab_system_#N:`）。

## 5. 已知限制

- **谱线前提**：数字压在连续谱线上的页面已能用「跨线合并」修复（§7 实测），前提是擦线只抹掉
  数字的窄行；若线很粗/数字很矮导致擦掉数字中部大段笔画，形状仍会缺损；
- 数字必须垂直居中压在线上（质心 ±0.4 行距），不居中（如某些把数字放在线上方的 TAB 版式）会漏检；
- 相邻弦的数字若在字体上粘连（数字高 ≥ 行距），会连成一个连通域；真实页 15px 行距下
  数字高约 13–14px、仍有 1px 间隙；更粗的字体需要先把和弦列按行切分；
- 只支持标准调弦 EADGBE（可传自定义 `openMidi` 六元组，但无图形上的调弦文字识别）；
- 不识别 TAB 的节奏符干/符杠/时值、击勾弦/滑音/推弦/闷音 X、泛音等技巧记号；圈号只支持 1..6；
- 真实真值标定只完成 1 张出版页（63 个品位数字，见 §7）；pima/圈号在真实 TAB 上的准确率
  **未标定**（该页 TAB 没有 pima 与圈号），pima 过滤阈值（宽/高/高宽比/吸附距离）只有合成用例守门；
- `OmrPageRecognizer` 的 `postprocess` 不再自动跑 TAB；需调用方注入 `tabRecognizer` 或自行调 `TabRecognizer`；
- 真实 ONNX 端到端、`onnxruntime` 三端适配器、去倾斜接入默认链、三关（真机/语料/许可）仍未完成。

## 6. 验证

- `:core:omr:jvmTest`：**153 个测试全部通过**（第一批新增 14 个：模板分类 2、识别 7、交叉校验 5；
  第二批新增 4 个：跨线数字修复、相邻弦和弦不误并、文字块/未吸附 pima 过滤、真实页基准
  `TabRealPageJvmFixtureTest`；其中 3 个是环境/本地语料依赖用例）；第一批测试覆盖：标准调弦、
  单/多位数品位与六弦归属、圈号 ③ 不产生多余品位事件、pima `i` 的点竖合并与事件吸附、超出最大
  品位报 warning、识别不出字母仍保留事件、无 TAB 系统/空内容带/版面尺寸不符边界、模板分类器
  点阵数字、交叉校验多重集匹配/缺失/多余/八度差/未认出品位/未配对系统/无 TAB 不适用；
- `:core:omr:compileKotlinIosArm64` 通过；
- `ROLE=A6 bash _ci/g0.sh` 通过；
- 模板生成可复现：`/usr/bin/python3 core/omr/models/export_tab_templates.py`；
- 真实页基准（需本地测试图，未入库）：
  `OMR_LAYOUT_FIXTURES=/tmp/omrprobe/png JAVA_HOME=$(bash _ci/jdk-home.sh) ./gradlew :core:omr:jvmTest --tests '*TabRealPageJvmFixtureTest*' --info`
  → sor-op60-real.png 63 个事件 32 ms、lagrima-p1.png 69 个事件 19 ms、tabi.png 无 TAB。

## 7. 第二批：真实出版谱页校准（2026-12-14）

### 7.1 真值来源与范围

- 页面：`/tmp/omrprobe/png/sor-op60-real.png`（真实出版吉他谱页，Sor Op.60 No.1，1240×1754，
  单页 3 个 TAB 系统；图片因版权不入库）；另有 `lagrima-p1.png`（本仓合成五线谱+TAB 样例页，
  4 个 TAB 系统）与 `tabi.png`（钢琴大谱表，无 TAB）。
- 真值：该 PDF 带文本层，用 `pdfminer.six` 取 `CenturySchL-Bold` 字体、字号约 8.3pt 的字符坐标，
  按页面缩放换成像素坐标、按最近的 TAB 谱线归弦，得到 **63 个品位数字坐标**（0–4 品，单页）。
  与识别结果按「同系统同弦、x 差 ≤ 1 行距」配对统计。
- 校准过程中发现并修正了四处问题：

| 问题（修正前实测） | 原因 | 修正 |
|---|---|---|
| 63 个真值数字里只有 37 个正确：19 个读成错数字（3→8、0→7/9 等）、7 个漏检，另有 14 个多余事件 | 版面切分默认二值化 C=10 把抗锯齿灰边算进笔画，数字变粗；线擦除把压线数字切成上下两半后，两半各自又矮又小 | TAB 专用 `glyphBinarizationC=40`；`mergeAcrossLines` 把上下两半并回（并重新统计洞面积）；品位数字最小高度 0.45→0.6 行距 |
| 弦名文字（Mi/Si/Sol/Ré/La/Mi）、花体 TAB 谱号、小节线残段被当成品位/指法 | 这些字形也会压线或落在线外，旧几何阈值太宽 | 品位数字宽 `0.3..1.15`、高 `0.6..1.25` 行距；标注宽 `0.2..0.9`、高 ≥0.35、高宽比 ≤3.0 |
| pima 误检（`Guitare` 字母、五线谱低音 2 被吸成 `a`/`i`） | 只按水平距离吸附，没看垂直距离；离事件很远的字母也照输出 | 吸附加垂直 ≤1.3 行距；吸附不到的字母只计 `pima_unattached:N` 警告 |
| 和弦列（同一 x 多根弦）漏掉 0 | 旧合并逻辑把同一列的多张数字跨相邻线并在一起（合并后超高被丢） | `mergeAcrossLines` 只合并「上下沿贴同一条线」的碎片，且有效距离有上下界 |

### 7.2 结果（当前代码，2026-12-14 实跑）

| 页面 | TAB 系统 | 品位事件（逐系统） | 与真值对比 | pima | 耗时 |
|---|---|---|---|---|---|
| sor-op60-real.png | 3 | 17 / 21 / 25 = 63 | 63 正确、0 错标、0 漏检、0 多余（precision 1.000 / recall 1.000） | 0（3 条 `pima_unattached`） | 32 ms |
| lagrima-p1.png | 4 | 19 / 16 / 16 / 18 = 69 | 人工对照版面逐个核对（含 `12`/`10` 多位数） | 0 | 19 ms |
| tabi.png | 0 | — | 返回 `no_tab_systems` | — | — |

说明：这 63 个数字的真值是单页单谱面字体（Century Schoolbook Bold）样本，**不是**全字体/全
扫描质量准确率；lagrima 页只做了人工目视核对，没有逐坐标真值表；pima 与圈号未能在这张出版页上
得到正例。下一步仍需 20 页级真值语料与 ONNX 分类器替换。

### 7.3 新增测试

- `TabRecognitionTest`：`digitOnContinuousStaffLineIsRepairedAfterLineErasure`（压线数字被整行擦掉后
  跨线合并回 0）、`chordDigitsOnAdjacentStringsStaySeparate`（弦距 15px 的相邻弦和弦不误并）、
  `headerTextAndUnattachedPimaAreNotEmitted`（宽文字块不成品位、离事件远的字母只记警告）；
- `jvmTest/TabRealPageJvmFixtureTest`：需 `OMR_LAYOUT_FIXTURES` 指向本地测试图目录，断言两张
  真实/样例页的系统数、逐系统事件数、无未认出品位、pima 数 0、无预期外警告；`tabi.png` 走
  无 TAB 分支。图片不入库，CI 上自动跳过。
