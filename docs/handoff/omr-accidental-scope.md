> **范围更新（2026-12-14，ADR-012）**：识别范围只有五线谱，TAB 系统只涂白跳过、不识别不采用；T-0507B 已删除。下文有关「TAB 走独立管线」的描述为历史记录。

# 识别通道第十一批：临时记号作用域（T-0507）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 前十批见 `omr-layout.md`、`omr-inference.md`、`omr-postprocess.md`、`omr-notation.md`、
> `omr-deskew.md`、`omr-rhythm.md`、`omr-symbols.md`、`omr-rests.md`、`omr-keys.md`。
> 本批把上一批落位出的临时记号按记谱法展开作用域；真实 ONNX 端到端与平台适配器仍未接。

## 1. 做了什么

| 类型 | 文件 | 内容 |
|---|---|---|
| `OmrNotationReader.read` | `core/omr/.../OmrPitch.kt` | 临时记号作用域展开：同系统、同小节、同音高（音名 + 八度）后续音符继承显式临时记号；小节线后恢复调号；跨系统不继承 |
| `OmrNotatedNote.accidental` | 同上 | 语义改为**生效**的临时记号（显式或继承） |
| `OmrNotatedNote.accidentalInherited` | 同上 | 新增；true 表示该记号是同小节内继承而来，不是本音符自己的记号 |
| 测试 | `core/omr/src/commonTest/.../OmrNotationReaderTest.kt` | 新增 3 个 jvm 用例；`OmrSymbolPlacementTest` 原有用例补一条小节线以体现新语义 |

## 2. 规则与算法

输入仍是 `OmrNotationReader.read/readBlobs` 的 `accidentals: Map<Int, AccidentalDisplay>`
（键为符头 blob id，可由 `OmrNotationSymbolReading.accidentalsByNoteId` 直接传入）。

1. 先用 [OmrBarlineDetector] + [OmrMeasureMap] 定出每个符头的小节号；未归属系统的符头不参与。
2. 对每个系统内的符头按 **(小节号, 横坐标 x, 显式记号优先, 输入下标)** 排序，维护
   `(小节号, 音名, 八度) → 当前生效临时记号` 表：
   - 若本音符有显式记号：表中登记为该记号并生效（升/降/还原，后续覆盖前面的）；
   - 否则查表：同小节同音高之前出现过显式记号就继承它并令 `accidentalInherited = true`；
     没有则 `accidental = null`，按调号读音；
   - 表键含小节号，因此小节线之后自然查不到 → 恢复调号（跨小节取消）；
   - 每个系统独立处理，系统间不继承（系统边界即小节边界）。
3. 生效的临时记号再交给 [OmrPitchDecoder.decode] 覆盖调号（还原号 = 0）；`OmrNotatedNote.accidental`
   记录生效记号，`pitch.alter` 与 `soundingMidi` 已是最终结果。未归属符头保持 `measureIndex/pitch/soundingMidi`
   为 null，并固定 `accidental = null, accidentalInherited = false`。

**为什么用「音名 + 八度」**：调号与临时记号按谱表位置（线/间）作用，同音名不同八度为不同谱表位置
（例如 F5 的升号不影响 F4），所以键必须带八度。**为什么同 x 显式优先**：同一横向位置上的重影符头
（连通域重复检测）若一个带显式记号、一个不带，先处理显式记号可让另一个一致地继承，避免输出依赖
输入顺序。输出 `OmrNotationResult.notes` 的顺序始终与输入 `noteheads` 一一对应。

## 3. 用法

```kotlin
val result = OmrNotationReader().read(
    layout = layout,
    noteheads = notes,
    seg = seg,
    readings = interpretation.readings,
    accidentals = interpretation.accidentalsByNoteId,
)
for (note in result.notes) {
    // note.accidental：生效临时记号（显式或继承）
    // note.accidentalInherited：true = 继承来的（可用于 UI 上只高亮显式记号或审核）
    // note.pitch.alter：调号 + 临时记号作用域展开后的最终变化音
}
```

## 4. 关键约定与已知限制

- **只按同一系统内的小节号切分**：系统内换谱号/调号不支持（沿用前批限制）；小节线漏检会让继承
  跨过真实小节边界，误检的小节线则会提前取消继承。依赖 `OmrBarlineDetector` 的阈值质量。
- **多声部**：同小节同音高不论声部都共享临时记号（与多数记谱法一致：临时记号作用于该谱表
  该音高），但需要精确到声部的复调记谱（例如不同声部同小节对同一音高写不同临时记号）
  无法区分——实际记谱也会用显式还原号/重写来解决，仍建议对密集谱人工复核。
- **重升/重降**：`sfn` 模型词表没有，输入类型 `AccidentalDisplay` 虽支持 ±2，本通道不会产生。
- **键只含 `(measure, step, octave)`**：同小节同一音高的第一次出现是否印刷了「提示性临时记号」
  不影响后续继承；若前一音高本身是小节外遗留误匹配，也会被继承，属上游匹配精度问题。
- **调号变更**：仍靠调号区的还原号 + 新升降号计数；小节中间的调号变更不支持。
- **跨小节取消是自然结果**：小节号变化即不再继承；若调用方没有可靠小节线，跨度会持续到系统末尾。

## 5. 验证

- `:core:omr:jvmTest`：**132 个测试全部通过**（本批新增 3 个；含 2 个环境依赖用例）。
- 新增用例覆盖：
  - 同小节 F5 显式升号被后续 F5 继承（`accidentalInherited = true`），F4 低八度不继承，
    小节线后恢复无升降调号且不继承；
  - 一个升号调（F#）下显式还原号覆盖调号并被继承，小节线后 F 回到 +1；D5 显式升号被继承后，
    新的显式降号覆盖并被继续继承；
  - 乱序输入时按 (小节, x) 正确传播、输出保持输入顺序；系统 1 不继承系统 0 的升号。
- 原 `OmrSymbolPlacementTest` 中「无临时记号时吃调号」的用例补了小节线，保持原测试意图。
- `:core:omr:compileKotlinIosArm64` 编译通过。
- `OMR_GSVM_FIXTURES=/tmp/gsvm` 下真实 4 模型 fixture 复跑通过（沿用上一批，不涉及新模型）。

## 6. 仍未做

- 系统内换谱号、C 谱号（中音/次中音）、重升/重降；
- 调号/临时记号在真实 `seg_net` + SVM 输出上的阈值与匹配窗口标定（当前是合成用例 + 权重验证）；
- 谱号/调号通道的形态学开闭与 bbox 合并（仍直接使用连通域）；
- 真实 ONNX 端到端与平台侧 onnxruntime 三端适配器；
- TAB 品位管线（T-0507B）、去倾斜接入默认预处理链、分系统倾斜/透视；
- 三关（真机耗时、20 页真值语料、版权方许可）仍未满足。
