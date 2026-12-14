> **范围更新（2026-12-14，ADR-012）**：识别范围只有五线谱，TAB 系统只涂白跳过、不识别不采用；T-0507B 已删除。下文有关「TAB 走独立管线」的描述为历史记录。

# 识别通道第十二批：整页识别管线编排（T-0507）

> 角色 A6 · 2026-12-14 · 机器：Mac16,8 / Apple M4 Pro（12 核）/ 24 GB / macOS 27.0.1
> 前十一批见 `omr-layout.md`、`omr-inference.md`、`omr-postprocess.md`、`omr-notation.md`、
> `omr-deskew.md`、`omr-rhythm.md`、`omr-symbols.md`、`omr-rests.md`、`omr-keys.md`、
> `omr-accidental-scope.md`。本批把此前各批部件串成一次调用；真实 ONNX 端到端与平台适配器仍未接。

## 1. 做了什么

| 类型 | 文件 | 内容 |
|---|---|---|
| `OmrPageReading` | `core/omr/.../OmrPipeline.kt` | 一页识别结果：原图/模型页两套版面、unet/seg 连通域、小节线与映射、音高音符、节奏、休止符、符号分类与落位、warnings |
| `OmrPageRecognizer` | 同上 | 整页编排：原图切版 → TAB/UNKNOWN 涂白 → unet/seg 推理 → 模型页切版 → 后处理；提供 `recognize(image)` 与 `postprocess(layout, sourceLayout, unetMap, segMap)` 两个入口 |
| `OmrInference.preprocessor` | `core/omr/.../OmrInference.kt` | 由 private 改为公开属性：上层用同一预处理器的 `preparePage` 得到与类别图同坐标系的页面切版，避免重复硬编码缩放参数 |
| 测试 | `core/omr/src/commonTest/.../OmrPipelineTest.kt` | 新增 3 个 jvm 用例 |

## 2. 流程与坐标契约

`recognize(image)`：

1. **原图版面切分**（`detectPageLayout(image)`）得到 `sourceLayout`，含五线谱、TAB、UNKNOWN；
2. **非五线谱涂白**（`notationOnlyPage(image, sourceLayout)`）保持整页尺寸，只把 TAB/UNKNOWN
   的内容带涂白——这就是 ADR-011 的「吉他谱先做版面切分」，防止 TAB 被 oemer 当成第二低音谱表；
3. 注入的 `unetInference` 与 `segInference` 各自对同一张涂白页跑
   「预处理 → 会话 → 重叠窗口合并」；结果类别图必须**同尺寸**，否则抛
   `IllegalArgumentException`（宁可失败也不让两套类别图错位叠加）；
4. 用 unet 的 `preprocessor.preparePage(notationPage)` 得到模型页面（与类别图同一缩放/补边），
   再切版得到 `layout`——这一套坐标才与类别图、连通域、布局一致；
5. `postprocess(...)` 完成后处理。

`postprocess(layout, sourceLayout, unetMap, segMap)`：

1. `OmrShapeExtractor.extractUnet/extractSeg` → `unetShapes`/`segShapes`（8 邻接连通域）；
2. `OmrNoteAssigner.assign(segShapes.noteheads, layout)` → 已归属符头（系统 + staffStep）；
3. 若注入了 `OmrSymbolClassifier`：分类 → `OmrSymbolInterpreter.interpret` → 每系统谱号/调号读数与
   符头-临时记号映射；
4. `OmrNotationReader.read`：小节线检测、小节映射、临时记号作用域展开、音高/实音换算 → `notes`；
5. `OmrRhythmExtractor.extract`：与 `notes` 同顺序、同数量的符头填充、符干与基础时值 → `rhythms`；
6. 若注入了 `OmrRestDetector`：`detect(segShapes, layout, noteheads, segMap, symbolClassMap = unetMap)`
   → `rests`；
7. 汇总 warnings：两套版面的 warnings + 跳过的 TAB 数量说明。

## 3. 用法

```kotlin
val recognizer = OmrPageRecognizer(
    unetInference = OmrInference(unetSession),   // 256×256×3，unet_big
    segInference = OmrInference(segSession),     // 288×288×4，seg_net
    symbolClassifier = OmrSymbolClassifier(clefModel, sfnModel), // 可选
    restDetector = OmrRestDetector(restsModel, restsAbove8Model), // 可选
)
val reading = recognizer.recognize(pageImage)
for (note in reading.notes) {
    // note.measureIndex / note.pitch / note.soundingMidi / note.accidental / note.accidentalInherited
}
reading.rhythms[i]   // 与 reading.notes[i] 一一对应
reading.warnings     // 含跳过的 TAB 数量、版面降级信息
```

平台侧若需要分步执行（自己的调度/缓存），可拿到 `OmrInference` 的类别图后直接调用
`postprocess(layout, sourceLayout, unetMap, segMap)`；layout 必须与两张类别图同坐标系。

未注入 `symbolClassifier`/`restDetector` 时 `symbols`/`rests` 为空、`symbolReading` 为 null，
其余阶段照常执行——平台可以先把模型接上，再分发 GSVM 权重。

## 4. 关键约定与已知限制

- **输入只支持五线谱**：TAB/UNKNOWN 只是被涂白并记入 warnings，**尚未识别**（T-0507B）。
- **仍需要平台侧 ONNX 适配器**：`recognize` 依赖注入的 `OmrInferenceSession`；真实 onnxruntime
  三端适配器仍未实现，测试用内存假会话验证编排与坐标。
- **两次推理的预处理各跑一次**，再加上 `preparePage` 做切版，共三次整页缩放；目前以正确性优先，
  后续可复用预处理结果降低开销。
- **两模型类别图必须同尺寸**：默认两模型都按 3.675M 像素目标缩放、切窗 256/288，通常一致；
  极端长宽比页面若两者补白尺寸不同会显式失败。
- **去倾斜/分系统倾斜/透视仍未接入**默认链。
- **符号/休止符需显式注入**分类器，否则对应结果为空而不是瞎猜；真实 GSVM 权重不进仓库。
- **整页识别无准确率基线**：没有 20 页真值语料与人工复核（三关之一），当前只用合成类别图/假会话验证。
- **页面文字/标题**不在识别范围；`sourceLayout.systems` 之外内容原样传进模型但后处理不使用。

## 5. 验证

- `:core:omr:jvmTest`：**135 个测试全部通过**（本批新增 3 个；含 2 个环境依赖用例），
  `:core:omr:compileKotlinIosArm64` 通过。
- 新增用例覆盖：
  - 用合成的 unet/seg 类别图 + 手工版面跑 `postprocess`：符头贴顶线、符干、小节线 → 两个四分音符
    分属小节 0/1、音高 F5、实音 65；未注入符号/休止符检测器时结果为空且 warnings 为空；
  - 构造「五线谱 + TAB」合成灰度页跑 `recognize`：原图切出 1 个五线谱 + 1 个 TAB，TAB 涂白后
    模型页只剩 1 个五线谱系统，假会话被调用，warnings 说明跳过的 TAB；
  - 类别图尺寸不一致、unet/seg 通道数不足时显式报 `IllegalArgumentException`。
- `OMR_GSVM_FIXTURES=/tmp/gsvm` 下真实 4 模型 GSVM fixture 复跑通过（沿用上一批）。

## 6. 仍未做

- 真实 ONNX 端到端与平台侧 onnxruntime 三端适配器（core 已可用假会话跑通整页编排）；
- TAB 品位管线（T-0507B）：弦线定位、品位数字、圈号/pima、与五线谱音高交叉校验；
- 去倾斜接入默认预处理链、分系统倾斜/透视校正；
- 系统内换谱号、C 谱号、重升/重降；
- 真实模型输出上的阈值标定与 20 页真值语料评测；
- 三关（真机耗时、20 页真值语料、版权方许可）仍未满足。
