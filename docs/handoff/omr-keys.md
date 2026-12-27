> **范围更新（2026-12-14，ADR-012）**：识别范围只有五线谱，TAB 系统只涂白跳过、不识别不采用；T-0507B 已删除。下文有关「TAB 走独立管线」的描述为历史记录。

# 识别通道第十批：调号与临时记号落位（T-0507）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 前九批见 `omr-layout.md`、`omr-inference.md`、`omr-postprocess.md`、`omr-notation.md`、
> `omr-deskew.md`、`omr-rhythm.md`、`omr-symbols.md`、`omr-rests.md`。
> 本批把 `OmrSymbolClassifier` 的**形状类别**落成谱面语义：每个系统读出的谱号、调号数值，
> 以及符号到符头左侧的临时记号。真实 ONNX 端到端与平台适配器仍未接。

## 1. 做了什么

| 类型 | 文件 | 内容 |
|---|---|---|
| `OmrPlacedAccidental` | `core/omr/.../OmrSymbolPlacement.kt` | 已匹配到符头的临时记号（符号 + 符头 blob id + 升/降/还原） |
| `OmrKeySignature` | 同上 | 一个系统作为调号使用的变音记号及五度圈结论（含升降/还原个数与无法判定时的 null） |
| `OmrNotationSymbolReading` | 同上 | 分类结果 → 每系统 `OmrSystemReading`、调号证据、临时记号；`accidentalsByNoteId` 可直接喂给读音器 |
| `OmrSymbolInterpreter` | 同上 | 按 oemer `gen_sfns` / `get_nearby_note_id` 思路做临时记号匹配、调号统计、系统读数继承 |
| `OmrNotationReader.read` / `readBlobs` | `core/omr/.../OmrPitch.kt` | 新增可选 `accidentals: Map<Int, AccidentalDisplay>`（键为符头 blob id），传入 `OmrPitchDecoder.decode` 覆盖调号 |
| `OmrNotatedNote.accidental` | 同上 | 记录匹配到的临时记号（调号不在这里，已并入 `pitch.alter`） |
| 测试 | `core/omr/src/commonTest/.../OmrSymbolPlacementTest.kt` | 新增 4 个 jvm 用例 |

## 2. 算法

输入是 `OmrSymbolClassifier.classify(...)` 的结果、`PageLayout` 和已归属/原始符头。

1. **临时记号匹配**（对照 oemer `get_nearby_note_id`）：对每个 `SHARP`/`FLAT`/`NATURAL` 符号，
   在**同一系统**内找右侧符头：
   - 符头左边缘须在符号右边缘的 `[−0.5, +1.0]` 行距内（默认
     `horizontalSearchInPitches = 1.0`，允许少量重叠）；
   - 符号质心须在符头包围盒上下各外扩 `verticalSearchInPitches`（默认 0.5）行距内；
   - 多个符头取「横向间隙 + 纵向中心差」最小者；一个符头匹配多个符号时只保留最近的一个
     （避免重影/重复检测），其余不参与调号统计。
2. **调号统计**：没有匹配到符头的升/降/还原号，并且位于本系统第一个符头左侧（或本系统没有
   符头）的，算作调号区；系统第一个符头右侧的孤立符号忽略（避免小节中间的漏匹配临时记号
   污染调号）。
   - 只出现升号 → `+个数`；只出现降号 → `−个数`；
   - 只有还原号 → `0`（取消前调）；还原号与新升降号混排时按新的升降号计数；
   - 升降同时出现、或数量超过 `maxKeySignatureSymbols`（默认 7）→ `keyFifths = null`
     （不硬猜），原始符号仍保存在 `OmrKeySignature.symbols`。
3. **系统读数**（`OmrNotationSymbolReading.readings`）：
   - 谱号取本系统最左侧的 `G_CLEF`/`F_CLEF`；G 谱号默认按吉他记谱解释为
     `OmrClef.TREBLE_8VB`（可用 `gClefReading = OmrClef.TREBLE` 切回普通高音谱号），
     F 固定 `OmrClef.BASS`；
   - 本系统有可判定的调号就用它；没有印谱号/调号或调号无法判定时**沿用上一个系统的读数**；
     第一个系统用 `OmrSystemReading()` 默认值（吉他高音谱号、实调 0 个升降号）。
4. **读音**：`OmrNotationReader` 在换算音高时把 `accidentals[符头 blob id]` 传给
   `OmrPitchDecoder.decode`，临时记号覆盖调号（还原号 = 0）；`OmrNotatedNote.accidental`
   保留临时记号供回溯，`pitch.alter` 已含调号与临时记号的最终结果。

## 3. 用法

```kotlin
val seg = OmrShapeExtractor().extractSeg(segClassMap)
val layout = detectPageLayout(grayPage)
val notes = OmrNoteAssigner().assign(seg.noteheads, layout)

val symbols = OmrSymbolClassifier(clefModel, sfnModel).classify(seg, layout, segClassMap)
val interpretation = OmrSymbolInterpreter().interpret(symbols, layout, notes)

val result = OmrNotationReader().read(
    layout = layout,
    noteheads = notes,
    seg = seg,
    readings = interpretation.readings,
    accidentals = interpretation.accidentalsByNoteId,
)
for (note in result.notes) {
    // note.pitch / note.soundingMidi 已应用谱号、调号与临时记号
    // note.accidental 是匹配到的临时记号（没有则 null）
}
// interpretation.keySignatures[systemIndex] 可查看调号证据与无法判定的原因
```

## 4. 关键约定与已知限制

- **模型只有 G/F 谱号**：`clef` 模型没有 C 谱号，中音/次中音谱号会被归到最接近的 G/F；本批
  不做额外识别，也不支持系统内换谱号（只取最左侧谱号）。
- **调号区是位置启发式**：依赖「系统开头、未匹配符头的变音记号就是调号」。若第一个符头前
  的临时记号距符头超过 1 行距，会误算进调号；多声部/密集排版或低分辨率时需要调参或人工复核。
- **临时记号匹配是包围盒几何**：oemer 用 `note_id` 逐像素图沿符号质心行向右扫 1 个单元；
  这里用「系统 + 水平窗 + 纵向窗口」近似，不对 `OmrBlob` 做逐像素查询。
- **只有单升/单降/还原**：`sfn` 模型词表没有重升/重降；调号数量上限 7。
- **临时记号作用域**：由 `OmrNotationReader.read` 展开（见 `omr-accidental-scope.md`）：
  同系统同小节同音高（音名 + 八度）继承显式记号，跨小节恢复调号；不同八度、跨系统不继承。
- **调号变更**：靠调号区里的还原号 + 新升降号计数；系统内（小节中间）的调号变更不支持。

## 5. 验证

- `:core:omr:jvmTest`：**129 个测试全部通过**（本批新增 4 个；含 2 个环境依赖用例）。
- 本批新增用例覆盖：
  - 两个系统的 G/F 谱号、2 升/−1 降调号、升/降/还原三种临时记号匹配（还原号覆盖调号 F#、
    升号把 D 变 D#、降号把 E 变 E♭），以及第一个符头右侧的孤立升号既不配符头也不计入调号；
  - 系统 1 无符号时沿用系统 0 的谱号与调号；全空回到默认读数；G 谱号默认 TREBLE_8VB 与
    显式切回 TREBLE；
  - 只有还原号 → 调号 0；系统 0 两个降号、系统 1 升降同时出现 → 系统 1 结论 null 且沿用
    系统 0；超过 7 个升号 → null；
  - 搜索窗外（距符头 38px > 1 行距）且不在调号区的孤立升号被忽略。
- `:core:omr:compileKotlinIosArm64` 编译通过。
- `OMR_GSVM_FIXTURES=/tmp/gsvm` 下真实 4 模型 fixture 复跑通过（沿用上一批，不涉及新模型）。

## 6. 仍未做

- 系统内换谱号、C 谱号（中音/次中音）、重升/重降；
- 调号/临时记号在真实 `seg_net` + SVM 输出上的阈值与匹配窗口标定（当前是合成用例 + 权重验证）；
- 谱号/调号通道的形态学开闭与 bbox 合并（仍直接使用连通域）；
- 真实 ONNX 端到端与平台侧 onnxruntime 三端适配器；
- TAB 品位管线（T-0507B）、去倾斜接入默认预处理链、分系统倾斜/透视；
- 三关（真机耗时、20 页真值语料、版权方许可）仍未满足。
