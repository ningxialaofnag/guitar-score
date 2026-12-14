# 识别通道第十三批：TAB 独立识别首批（T-0507B）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 前置：`omr-layout.md`（版面切分把六线系统判为 TAB）、`omr-pipeline.md`（整页管线把 TAB 涂白后跳过）。
> 本批把「TAB 系统 → 弦/品位/圈号/pima + 与五线谱音高交叉校验」做成纯 Kotlin 管线；
> 平台侧 ONNX 适配器、真实 TAB 页语料与准确率基线仍未接。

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
   `OmrBinarizer.adaptiveMean` 二值化；
2. **擦谱线**：只在已知线心 ± 厚度范围内、把连续暗像素长度 ≥ `staffLineRunInPitches × 行距`
   （默认 0.9）的行段擦掉——数字横笔画短于这个阈值，不会被擦；
3. **连通域**：内容带内 8 邻接 BFS，得到每个字形的紧裁掩码、面积、质心、洞面积（`enclosedHoleArea`）；
4. **圈号**：宽、高都 ≥ `ringMinWidth/HeightInPitches`（默认 0.9）且洞面积/包围盒 ≥
   `ringMinHoleRatio`（默认 0.22）的连通域判为环；环内找中心在环内、包围盒在环内（±2px）的最大连通域，
   按 DIGITS 分类。内圈数字 1..6 → `TabStringMarker(string)`；否则 `string = null` 并计 warning。
   环和环内数字都不再进入品位/标注；
5. **角色归属**：剩余字形按质心到最近谱线的垂直距离分流——
   - ≤ `onLineToleranceInPitches`（默认 0.4）行距：压在线上，算品位数字（不够最小高度/面积的碎片丢弃）；
     线从上到下依次是第 1..6 弦；
   - 否则若 ≤ `annotationMaxDistanceInPitches`（默认 1.8）行距：线外标注（pima / i 的点等）；
   - 更远：带外装饰，忽略；
6. **多位数品位**：同一弦上的字形按 x 排序，相邻包围盒间隙 ≤ `maxDigitGapInGlyphHeights × 较高字形高度`
   且垂直中心差 ≤ `maxDigitVerticalDeltaInPitches` 时合并（`12`、`10`…），逐字分类后拼数字；
   有未认出字母、前导零或超过 `maxFret` 时 `fret/midi = null` 并记 warning，事件仍保留；
   发声音高 = `TabTuning.soundingMidi(string, fret, openMidi)`；
7. **pima**：线外标注先做竖向合并（横向重叠 ≥ 较窄者一半、竖向间隙 ≤ 0.4 行距、合并后不超高——
   把 `i` 的点与竖笔拼回一个字形），再用 PIMA 候选集分类；命中 p/i/m/a 的吸附到同系统水平
   距离最近的品位事件（≤ `pimaAttachDistanceInPitches`，默认 2.0 行距），否则 `eventIndex = null`。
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

- **谱线前提**：数字处谱线断开/留白（制谱常规）；数字直接压在连续谱线上的页面，数字会与线连成
  一个连通域而漏检（需要更复杂的线擦除/骨架修复）；
- 数字必须垂直居中压在线上（质心 ±0.4 行距），不居中（如某些把数字放在线上方的 TAB 版式）会漏检；
- 只支持标准调弦 EADGBE（可传自定义 `openMidi` 六元组，但无图形上的调弦文字识别）；
- 不识别 TAB 的节奏符干/符杠/时值、击勾弦/滑音/推弦/闷音 X、泛音等技巧记号；圈号只支持 1..6；
- pima 位置与吸附是启发式（按 x 最近），字母分类可能与上方速度/文字符号混淆；
- `OmrPageRecognizer` 的 `postprocess` 不再自动跑 TAB；需调用方注入 `tabRecognizer` 或自行调 `TabRecognizer`；
- 没有真实 TAB 页语料与人工复核，阈值只在合成页验证；
- 真实 ONNX 端到端、`onnxruntime` 三端适配器、去倾斜接入默认链、三关（真机/语料/许可）仍未完成。

## 6. 验证

- `:core:omr:jvmTest`：**149 个测试全部通过**（新增 14 个：模板分类 2、识别 7、交叉校验 5；其中
  含 2 个环境依赖用例）；新增测试覆盖：标准调弦、单/多位数品位与六弦归属、圈号 ③ 不产生多余
  品位事件、pima `i` 的点竖合并与事件吸附、超出最大品位报 warning、识别不出字母仍保留事件、
  无 TAB 系统/空内容带/版面尺寸不符边界、模板分类器点阵数字、交叉校验多重集匹配/缺失/多余/八度差/
  未认出品位/未配对系统/无 TAB 不适用；
- `:core:omr:compileKotlinIosArm64` 通过；
- `ROLE=A6 bash _ci/g0.sh` 通过；
- 模板生成可复现：`/usr/bin/python3 core/omr/models/export_tab_templates.py`。
