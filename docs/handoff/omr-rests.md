# 识别通道第八批：休止符候选提取与两阶段分类（T-0507）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 前七批：`omr-layout.md`、`omr-inference.md`、`omr-postprocess.md`、`omr-notation.md`、
> `omr-deskew.md`、`omr-rhythm.md`、`omr-symbols.md`。
> 本批把 oemer 的 `parse_rests` + 两阶段 `rests` / `rests_above8` 模型流程移植到纯 Kotlin；
> 真实 ONNX 端到端与平台适配器仍未接。

## 1. 做了什么

| 类型 | 文件 | 内容 |
|---|---|---|
| `OmrRestType` / `OmrRest` / `OmrRestDetector` | `core/omr/.../OmrRest.kt` | 休止符候选提取（排除小节线与已匹配符头的符干）→ 同一系统内按中心距离聚类合并断块 → 面积/高度/宽度几何过滤 → `rests.model` 粗分类，判为 `rest_8th` 时再跑 `rests_above8.model` 细分 |
| `OmrGlyphClassifier.predict` 新重载 | `core/omr/.../OmrSvm.kt` | 支持按任意 `PixelRect` 裁剪（合并不再对应单个连通域），并可传入 `excludeRects` 把同通道的小节线/符干包围盒涂黑（近似 oemer 先 `stems_rests - group_map - 小节线` 再取区域） |
| 测试 | `core/omr/src/commonTest/.../OmrRestTest.kt` | 新增 6 个 jvm 用例 |

## 2. 算法（对照 oemer==0.1.8 `symbol_extraction.parse_rests`）

输入：`SegShapes`（`seg_net` 类别图的连通域）、`PageLayout`、已定位符头（`OmrNotehead` 或原始 blob，内部用 `OmrNoteAssigner`）、与版面同坐标系的 `OmrClassMap`。

1. **候选来源**：`seg.stemsRestsBarlines`（符干/休止符/小节线合并通道）。
   - 排除 `OmrBarlineDetector` 判出的小节线；
   - 排除 `OmrStemDetector` 判出**且与某个符头几何匹配**的符干——对应 oemer 的
     `group_map`（把音符组的符干从通道里减掉）。匹配规则与 `OmrRhythmExtractor` 的符干配对
     同口径：同一系统、竖向覆盖符头质心 ±0.9 行距、横向在符头包围盒左右外扩 0.5 行距内；
   - 只在 `StaffKind.NOTATION` 系统内容带内取（TAB 区不参与）。
2. **聚类合并**：同一系统内按“包围盒中心欧氏距离 ≤ 1.2 × 行距”做并查集传递合并，把断成几块
   的休止符拼回一个候选框（oemer 用 `merge_nearby_bbox`，阈值为 1.2×单元尺寸）。
3. **过滤**：
   - 合并后包围盒面积须 > 0.7 × 行距²（oemer `filter_out_small_area`）；
   - 高度 ≤ 3.5 行距、宽度 ≥ 0.5 行距（oemer 在分类前逐个框检查，否则不送模型）。
4. **分类**：
   - 用 `rests.model` 分类，标签映射 `rest_whole → WHOLE_HALF`、`rest_quarter → QUARTER`、
     `rest_8th → 进入第二段`；
   - 当且仅当粗分类标签为 `rest_8th` 时，再跑 `rests_above8.model`，标签映射
     `rest_8th/rest_16th/rest_32nd/rest_64th → EIGHTH/SIXTEENTH/THIRTY_SECOND/SIXTY_FOURTH`；
   - 两阶段裁剪区域都取类别图 `STEM_REST_BARLINE` 通道的该候选框，并把同系统的小节线与
     已匹配符头的符干包围盒涂黑。
5. **落位**：候选框中心 y 定位到五线谱系统并换算 `staffStep`（与 `OmrNotehead` 同口径）。

`OmrRest` 保留 `coarsePrediction` 与 `finePrediction` 原始判决，便于回溯与调阈值。

## 3. 关键约定与已知差异

- **全休止符/二分休止符合并为 `WHOLE_HALF`**：oemer 的模型词表只有 `rest_whole`（形状
  相同、区别在贴线/挂线），本批照搬，`quarterBeats` 为 `null`，**不要当 0 参与小节拍数合计**。
  若要区分全休止符与二分休止符，需要另做以谱线位置为依据的几何判定（尚未做）。
- **八分及更短的拍数**：细分类命中后 `EIGHTH` 等给出确定拍数（以四分音符为 1）。
- **`group_map` 近似**：oemer 的 `group_map` 是逐像素的音符组区域；这里用“与符头几何匹配的
  符干 blob”的包围盒近似。未匹配到符头的孤立符干仍会留在候选里（oemer 也一样），再由尺寸
  过滤与模型判决处理。
- **行范围过滤**：oemer 用 `filter_out_of_range_bbox`（x 在 `zones` 内），这里用“质心在
  五线谱系统内容带内”代替（版面切分已保证系统带不重叠）。
- **聚类归一化**：oemer 用全页统一行距；这里按系统自己的行距，变行距页面上更稳。
- **裁剪排除是包围盒级**：`OmrBlob` 目前不保存逐像素集合，`excludeRects` 用被排除 blob
  的矩形近似；若小节线/符干包围盒与休止符框部分重叠，会把重叠矩形内的休止符像素也涂黑，
  这是与 oemer 逐像素相减的已知差异。
- **未做**：休止符附点（oemer `has_dot`，用 unet 符号通道右侧区域检测）、全休止符与二分
  休止符的区分、真实 `seg_net` 输出上的阈值标定。

## 4. 用法

```kotlin
val seg = OmrShapeExtractor().extractSeg(segClassMap)
val layout = detectPageLayout(grayPage)                        // 与 segClassMap 同坐标系
val noteheads = OmrNoteAssigner().assign(seg.noteheads, layout)

val detector = OmrRestDetector(
    restsModel = OmrSvmModel.decode(restsGsvmBytes),
    restsAbove8Model = OmrSvmModel.decode(restsAbove8GsvmBytes),
)
val rests = detector.detect(seg, layout, noteheads, classMap = segClassMap)
for (rest in rests) {
    // rest.type / rest.systemIndex / rest.staffStep / rest.rect / rest.sourceBlobs
    // rest.coarsePrediction / rest.finePrediction
}
```

也可用 `detectBlobs(seg, layout, seg.noteheads, classMap)` 直接传未归属的符头 blob。

休止符模型权重按 `core/omr/models/FETCH.md` 取回后用 `core/omr/models/export_gsvm.py`
导出（`rests.gsvm` 803 KB、`rests_above8.gsvm` 2.19 MB）；构造时会检查词表是否齐全。

## 5. 验证

- `:core:omr:jvmTest`：**122 个测试全部通过**（本批新增 6 个；含 2 个环境依赖用例）。
- 本批新增用例覆盖：
  - 25×12 休止符识别为 `QUARTER`、粗分类标签与 `staffStep` 正确；跨满谱线的小节线与已匹配
    符头的符干（宽 6 行距的“像休止符的符干”）都不产生休止符；
  - 断成两片的 6×6 小域按 1.2 行距阈值合并成 21×6 候选框、保留 2 个 sourceBlob；过高
    （>3.5 行距）与过窄（<0.5 行距）的候选被丢弃；
  - `rest_8th` 触发第二段模型，`rest_8th/rest_16th/rest_32nd/rest_64th` 映射到四种时值；
    `rest_quarter` / `rest_whole` 时 `finePrediction` 为 null；
  - TAB 区的休止符形候选不参与；
  - 两个模型缺词表、非法几何参数均在构造时拒绝。
- `OMR_GSVM_FIXTURES=/tmp/gsvm` 下运行 `OmrSvmModelJvmFixtureTest` 通过（4 个真实 oemer
  模型 × 64 个 LCG 用例，与 sklearn 一致）。
- `:core:omr:compileKotlinIosArm64` 编译通过。

## 6. 仍未做

- 休止符附点、全休止符/二分休止符区分；
- 调号与临时记号落位（分类后的 `SHARP/FLAT/NATURAL` 还没有按位置分调号/临时记号，也还没
  写进 `OmrSystemReading` / `OmrNotationReader`）；
- 谱号/调号通道的形态学开闭与 bbox 合并（`OmrSymbolClassifier` 仍直接用连通域包围盒）；
- 真实 ONNX 模型端到端与平台侧 onnxruntime 三端适配器；
- TAB 品位管线（T-0507B）、去倾斜接入默认预处理链、分系统倾斜/透视；
- 真实 `seg_net` 输出上的阈值/聚类距离/排除区域校验；
- 三关（真机耗时、20 页真值语料、版权方许可）仍未满足。
