> **范围更新（2026-12-14，ADR-012）**：识别范围只有五线谱，TAB 系统只涂白跳过、不识别不采用；T-0507B 已删除。下文有关「TAB 走独立管线」的描述为历史记录。

# 识别通道第六批：符头空心/实心、符干配对与基础时值（T-0507）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 前五批：`omr-layout.md`、`omr-inference.md`、`omr-postprocess.md`、`omr-notation.md`、`omr-deskew.md`。
> 本批仍为纯 Kotlin 后处理（零平台依赖），**没有**运行真实 ONNX 模型；阈值只在合成类别图上验证。

## 1. 做了什么

| 类型 | 文件 | 内容 |
|---|---|---|
| `OmrBlob.enclosedHoleArea` | `core/omr/.../OmrBlobs.kt` | 连通域提取时顺便统计「被本域围住、与包围盒外部不连通」的像素数（空心符头的中空部分）；只在包围盒 ≤ 262,144 像素时计算，大块保守记 0 |
| `OmrNoteheadFill` / `OmrNoteheadFillClassifier` | `core/omr/.../OmrRhythm.kt` | 符头实心/空心/灰区；**有洞优先判空心**，无洞退回填充率阈值（≥0.62 实心、≤0.50 空心、之间灰区） |
| `OmrStem` / `OmrStemDirection` / `OmrStemDetector` | 同上 | 从 seg 的「符干/休止符/小节线」通道挑符干：排除小节线、TAB/内容带外、矮于 2 行距、宽于 1.6 行距、非竖长的块；宽于 0.65 行距标 `compound`（带符尾/连符杠） |
| `OmrNoteValue` / `OmrNoteRhythm` / `OmrRhythmExtractor` | 同上 | 符头 + 符干配对（同一系统、竖向覆盖质心 ±0.9 行距、横向在包围盒外扩 0.5 行距内、取质心 x 最近）→ 方向 + 时值；`extractBlobs` 是原始 blob 入口 |
| `OmrBarlineDetector.coverageToleranceInPitches` | `core/omr/.../OmrBarline.kt` | 谱线竖向覆盖容忍度由固定 ±1 行距收紧为默认 **0.3 行距**（必须 < 0.5，否则 3.5 行距的符干会被误判成小节线）；批内新发现的实际缺陷 |
| 测试 | `OmrRhythmTest.kt` / `OmrBlobsTest.kt` / `OmrBarlineDetectorTest.kt` | 新增 13 + 1 + 2 = 16 个 jvm 用例 |

### 顺带修掉的旧缺陷：符干被当成小节线

小节线与符干在 seg_net 里同属一个通道、都是细长竖条。旧判定允许 `top <= 顶线 + 1 行距` 且 `bottom >= 底线 - 1 行距`：
真实符干长 3.5 行距（中线附近符头向上/向下），贴顶线符头向下符干（y=50→85）与贴底线符头向上符干（y=55→90）都能通过旧的 ±1 行距检查，会被误判成小节线。现在改为默认 ±0.3 行距，并且构造时**强制小于 0.5 行距**：3.5 行距符干从几何上至少缺 0.5 行距，不可能再覆盖满整组谱线。合成用例 `realisticStemsAreNotBarlinesUnderTightCoverageTolerance` 钉住这两个位置。

## 2. 用法

```kotlin
val layout = detectPageLayout(modelPage)
val seg = OmrInference(segSession, preprocessor).infer(notationOnlyPage)
val shapes = OmrShapeExtractor(minArea = 4, minMeanProbability = 0.5).extractSeg(seg)

val rhythms = OmrRhythmExtractor().extractBlobs(
    layout = layout,
    noteheads = shapes.noteheads,     // 原始 OmrBlob，内部先做 OmrNoteAssigner
    seg = shapes,
)
for (r in rhythms) {
    // r.notehead.systemIndex / staffStep（未定位为 null）
    // r.fill      SOLID / HOLLOW / AMBIGUOUS
    // r.stem      配到的 OmrStem（含 compound）或 null
    // r.direction UP / DOWN / null
    // r.value     WHOLE / HALF / QUARTER / EIGHTH_OR_SHORTER / UNKNOWN
}
```

和第四批的音符事件按 `notehead.blob.id` 对齐即可得到「小节 + 音高 + 时值」：

```kotlin
val notation = OmrNotationReader().readBlobs(layout, shapes.noteheads, seg)
val rhythmById = rhythms.associateBy { it.notehead.blob.id }
```

符头实心/空心也可单用：`OmrNoteheadFillClassifier().classify(blob)`。

## 3. 关键约定与判定规则

- **中空面积优先**：空心符头的中空部分被符头像素完全围住，实心符头没有洞。粗笔画空心（7×7 外框、内空 3×3）填充率高达 0.816，只看填充率会判错；有洞时直接判 `HOLLOW`。洞内即使穿过其它类别像素（谱线等）也算洞——泛洪只按「是不是本域像素」判断。
- **填充率兜底**：≤2 像素的「洞」视为噪点；无洞时 `fillRatio >= 0.62` 实心、`<= 0.50` 空心，之间 `AMBIGUOUS`（不猜时值）。
- **时值口径**：
  - 空心 + 无符干 → `WHOLE`（4 拍）；
  - 空心 + 有符干 → `HALF`（2 拍）；
  - 实心 + 纯符干 → `QUARTER`（1 拍）；
  - 实心 + 复合符干（宽 > 0.65 行距，带符尾或连着一段符杠）→ `EIGHTH_OR_SHORTER`（**无确切拍数，`quarterBeats=null`**）；
  - 实心 + 无符干 → `UNKNOWN`（正常谱面不该出现，多半是符干没检出）；
  - `AMBIGUOUS` 或符头不在任何五线谱系统（TAB 区/页边）→ `UNKNOWN`。
- **符干配对**：同一系统内，符干包围盒要覆盖符头质心高度 ±0.9 行距，且 x 区间与符头包围盒左右外扩 0.5 行距后的区间相交；多个候选取质心 x 最近的。**一根符干可以配多个符头**（和弦），不消耗候选。
- **方向**：符干竖向中点高于符头质心为 `UP`，否则 `DOWN`。
- **不丢候选**：`extract` 返回与输入符头同顺序、同数量；未定位的符头 `stem/direction` 为 null、`value` 为 `UNKNOWN`，`fill` 仍然给出。

## 4. 验证

- `:core:omr:jvmTest`：**104 个测试全部通过**（本批新增 16 个，其中 1 个环境依赖用例未触发）。
- `:core:omr:compileKotlinIosArm64` 编译通过。
- 用例覆盖：粗笔画空心靠洞判对（填充率 0.816）、C 形开口不算洞、洞内含其它类别像素仍算洞、无洞时填充率三档、2 像素噪点洞不覆盖实心、阈值非法拒绝；符干排除小节线/矮符干/TAB/宽符杠组、纯符干与复合符干、两根符干取最近、和弦共用符干、竖向/横向容差外忽略、空心带符干→二分、空心无符干→全、实心缺符干→UNKNOWN、未定位符头→UNKNOWN、两个入口一致、参数非法拒绝；小节线 3.5 行距符干不被误判、覆盖容忍度必须 <0.5。

## 5. 仍未做

- **符尾/符杠层数**：连成一片的宽符杠组（宽 > 1.6 行距）不拆成单根符干，这类音符会落到 `UNKNOWN`；`compound` 也只到「八分及更短」，不区分八分/十六分/三十二分；
- **符号类别分类**：谱号/调号/变音记号/休止符的类别识别（`OmrSymbolAssigner` 仍只做几何定位）；
- **临时记号自动落位**：`OmrNotationReader` 仍不自动把 `CLEF_KEY_ACCIDENTAL` 候选绑到符头；
- **TAB 品位管线**（T-0507B 独立卡）、**平台侧 onnxruntime 三端适配器与真实模型端到端**；
- **去倾斜结果接入默认预处理链**、分系统倾斜/透视校正；
- 阈值只在**合成类别图**上验证，未用真实 seg_net 输出标定；
- 三关（真机耗时、20 页真值语料、版权方许可）仍未满足。
