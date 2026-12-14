# 识别通道第四批：谱线语义化、小节划分与音高换算（T-0507）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 前三批：`omr-layout.md`（版面切分/视图/预处理）、`omr-inference.md`（会话注入/重叠窗口合并）、
> `omr-postprocess.md`（连通域提取/符头归属）。
> 本批仍是纯 Kotlin 后处理（零平台依赖），仍**没有**运行真实 ONNX 模型。

## 1. 做了什么

| 类型 | 文件 | 内容 |
|---|---|---|
| `OmrPlacedBlob` / `OmrSymbolAssigner` | `core/omr/.../OmrSymbolAssigner.kt` | 任意通道连通域 → 五线谱系统 + `staffStep`；未定位的保留为 null；与 `OmrNoteAssigner` 共用 `locateNotationSystem` / `staffStepAt` |
| `OmrBarline` / `OmrBarlineDetector` | `core/omr/.../OmrBarline.kt` | 从 seg 的「符干/休止符/小节线」通道识别小节线：高度 ≥ 3.0 个行距、宽 ≤ 1.0 个行距、竖向覆盖整组谱线；双小节线按 0.75 行距合并 |
| `OmrMeasureMap` | 同上 | 小节数量与「x 所属小节」：小节线在小节末尾，`measureIndexOf` = 严格位于 x 左侧的线数 |
| `OmrClef` / `OmrPitch` / `OmrPitchDecoder` | `core/omr/.../OmrPitch.kt` | `staffStep` → 书写音高 → 发声音高；调号（五度圈 −7..+7）与临时记号覆盖规则；`OmrClef` 含 TREBLE / TREBLE_8VB（吉他）/ BASS / ALTO / TENOR 的顶线书写位置与八度位移 |
| `OmrSystemReading` / `OmrNotatedNote` / `OmrNotationResult` / `OmrNotationReader` | 同上 | 把版面 + 符头 + seg 串成「小节 + 书写音高 + 发声音高」事件；按系统传入谱号与调号，缺省为吉他高音谱号（实音低八度、无升降号） |
| 测试 | `OmrSymbolAssignerTest.kt` / `OmrBarlineDetectorTest.kt` / `OmrPitchTest.kt` / `OmrNotationReaderTest.kt` | 新增 16 个 jvm 用例（2 + 5 + 6 + 3）；`OmrNoteAssigner` 改为复用共享定位函数，原用例不变 |

## 2. 用法

```kotlin
val layout = detectPageLayout(modelPage)                 // 第三批的版面（模型页坐标系）
val seg = OmrInference(segSession, preprocessor).infer(notationOnlyPage)
val shapes = OmrShapeExtractor(minArea = 4, minMeanProbability = 0.5).extractSeg(seg)

val result = OmrNotationReader().readBlobs(
    layout = layout,
    noteheads = shapes.noteheads,                        // 原始 OmrBlob
    seg = shapes,
    readings = mapOf(0 to OmrSystemReading(OmrClef.TREBLE_8VB, keyFifths = 2)), // 按系统覆盖
)
result.barlines       // 小节线（systemIndex, x, blob）
result.measures       // measureCount(i) / measureIndexOf(i, x)
result.notes          // OmrNotatedNote：systemIndex, measureIndex, pitch, soundingMidi
// notehead.staffStep 顶线 0；pitch 为书写拼写（含调号），soundingMidi 为发声音高（吉他 -12）
```

调号与临时记号也可以单独用 `OmrPitchDecoder`：

```kotlin
val decoder = OmrPitchDecoder()
decoder.keyAlterFor(2, PitchStep.F)                    // +1（D 大调的 F#）
decoder.decode(OmrClef.TREBLE_8VB, staffStep = 0, keyFifths = 2)   // F#5，实音 F#4
decoder.decode(OmrClef.TREBLE_8VB, staffStep = 0, keyFifths = 2,
    accidental = AccidentalDisplay.NATURAL)            // 临时还原覆盖调号 → F5
```

## 3. 关键约定

- **顶线为 0**：`staffStep` 沿用第三批，顶线 0、向下每半格 +1（线 0/2/4/6/8，间 1/3/5/7，越界 ±）。高音谱号顶线 F5、低音 A3、中音 G4、次中音 E4。
- **书写与发声音高分开**：`OmrPitch` 是书写拼写；`soundingMidi = writtenMidi + 12 * clef.soundingOctaveShift`。吉他默认 `TREBLE_8VB`，书写 F5 发 F4（MIDI 65）。
- **调号按音名作用**：升号顺序 F C G D A E B，降号 B E A D G C F；临时记号直接给绝对变化音（还原 0、升 +1、降 −1、重升/重降 ±2），覆盖调号。
- **小节线判定归一化到行距**：不依赖 DPI；高度阈值 3.0 × `linePitchPx` 用于排除符干（≈1.75）与四分休止符（≈1.5）；双小节线/反复线在 0.75 行距内合并。
- **小节归属**：小节线位于小节末尾；`measureIndexOf(x)` = 严格位于 x 左侧的线数。没有小节线的系统恒为 1 个小节（未完整识别的页不会切换成多小节）。`OmrNotatedNote.measureIndex` 是**页内连续小节号**：按版面从上到下累加各五线谱系统的小节数（TAB/UNKNOWN 不计），第 2 行接着第 1 行数；`OmrMeasureMap` 本身仍是按系统索引的。
- **未定位不丢**：未落在任何五线谱系统内容带的符头保留在结果里，`systemIndex/measureIndex/pitch/soundingMidi` 为 null。

## 4. 验证

- `:core:omr:jvmTest`：**74 个测试全部通过**（本批新增 16 个；含 2 个环境依赖用例）。
- `:core:omr:compileKotlinIosArm64` 编译通过。
- 用例覆盖：五种谱号顶线音高、高音谱号 −2..10 全部 `staffStep` 拼写、吉他谱号八度位移、五度圈 1..7 与 −7..−1 的升降号顺序、临时记号覆盖调号、越界五度圈/alter 拒绝、小节线几何过滤与双线合并、小节线左右归属、未知系统不抛异常、按系统覆盖谱号/调号、已定位符头与原始 blob 两条入口结果一致。

## 5. 仍未做

- **符头空心/实心与符干方向/节奏**：需要按连通域洞检测与符干配对，尚未实现。
- **符号分类**：谱号/调号/变音记号/休止符的类别识别（现在只做几何定位，`OmrSymbolAssigner` 输出全部候选；`readings` 由调用方给定）。
- **临时记号落位**：`OmrNotationReader` 暂不自动把 seg 的 `CLEF_KEY_ACCIDENTAL` 候选绑到符头，`accidental` 需直接调 `OmrPitchDecoder` 传入。
- **TAB 管线**：品位数字识别、六线位置 → 弦/品尚未开始。
- **平台侧 onnxruntime 三端适配器**、真实模型端到端、去倾斜、取消/超时、三关（真机耗时、20 页真值语料、版权方许可）均未完成。


## 6. 2026-12-14 补：页内小节号跨系统连续（T-0008 语料实测暴露）

T-0008 20 页语料首轮对比发现：`OmrNotatedNote.measureIndex` 之前是「系统内第几小节」，
每个系统都从 0 重新开始；渲染页上有 2 个五线谱系统时，第 2 行的小节 0..N 与第 1 行的
小节 0..N 撞号。语料对比按 `(小节号, 发声音高)` 匹配，撞号直接导致第二行音符都不可能命中，
小节级准确率也一起塌掉。

修复：`OmrNotationReader.read` 中先算 `globalMeasureOffset`（按 `layout.notationSystems()`
的 `index` 升序，累加 `measureCount(systemIndex)`；TAB/UNKNOWN 系统不计），音符/事件
的 `measureIndex = offset + measureIndexOf(systemIndex, x)`。临时记号作用域仍按系统内
小节生效，不受影响。

验证：`OmrNotationReaderTest.readsMeasuresAndGuitarSoundingPitches` 更新为全局编号
（第 1 个系统 3 个小节 → 第 2 个系统的第 1、2 小节是页内 3、4）；`:core:omr:jvmTest`
144 个用例全绿。
