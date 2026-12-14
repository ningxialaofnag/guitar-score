# OMR 圈号指法识别（T-0507 第 14 批）

> 范围：五线谱上**圆圈包住数字 1–4**的左手手指标记，作为候选指法产出。
> 这是 T-0507 余项「五线谱指法圈号识别」的第一版实现；不改变 oemer 的四类符号分类，
> 也不替代指法算法（弦/品仍由 `core/fingering` 决定）。

## 1. 接口

新增 `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/OmrFingering.kt`：

```kotlin
data class OmrFingering(
    val finger: Int,          // 1=食指 2=中指 3=无名指 4=小指
    val centerX: Double, val centerY: Double,
    val radius: Double,       // 圆圈外接半径（像素）
    val confidence: Double,   // 内嵌数字与模板的软 IoU，0..1
    val bbox: PixelRect,
    val systemIndex: Int? = null,
    val noteIndex: Int? = null, // 指向 OmrPageReading.notes 的下标，未匹配为 null
)

class OmrFingeringDetector(val config: OmrFingeringConfig = OmrFingeringConfig()) {
    fun detect(image: GrayImage, layout: PageLayout? = null): List<OmrFingering>
    fun detectForReading(image: GrayImage, layout: PageLayout, notes: List<OmrNotatedNote>): List<OmrFingering>
}
```

`OmrPageRecognizer` 新增可选构造参数 `fingeringDetector: OmrFingeringDetector? = null`；
注入后在 `recognize()` 里对 **modelPage**（与 layout/notes 同一坐标系）检测并挂接，
结果写入 `OmrPageReading.fingerings`（默认空）。`postprocess()` 拿不到原图，不产出指法。
`detectForReading` 的挂接规则：同一五线谱系统、水平距离 ≤ 2.5×线距且最近的符头；
不满足的保留为未匹配候选。TAB / UNKNOWN 系统上的音符不参与挂接。

## 2. 算法（纯 commonMain，无平台依赖）

1. **二值化**：Otsu 全局阈值（全幅单色时掩码为空，不抛异常）。
2. **8 邻接连通域**：超过 `maxBboxSide`（默认 160 px）的域不保留像素，直接跳过，避免大黑块占内存。
3. **环筛选**：包围盒近方形（0.72–1.38）、尺寸 8–160 px（在五线谱系统带内时改为线距的 0.65–2.8 倍）、
   填充率 0.18–0.72、存在封闭空洞且空洞 ≥ 包围盒 12%。
4. **数字提取**：包围盒内从边界 4 邻接泛洪，到不了的非环像素即空洞；空洞里的暗像素就是数字。
5. **数字分类**：数字暗像素等比缩放到 5×7 网格并居中（不能按紧包围盒硬拉伸，否则「1」会变形），
   与 1–4 的 5×7 点阵模板做软 IoU（覆盖率连续值），取最高分且 ≥ 0.55 的类别。
6. 结果按 (y, x) 阅读顺序排序。

默认参数见 `OmrFingeringConfig`；后续用真值样本调阈值。

## 3. 验证

- 单元测试 `core/omr/src/commonTest/kotlin/com/guitarscore/core/omr/OmrFingeringTest.kt`（4 个）：
  ①–④ 同页按序检出（中心误差 ≤1.5 px、置信度过门限）；实心圆点/无数字空环/数字 5 不产出候选；
  圈号挂到同系统最近音符、超距为未匹配；TAB 系统音符不被挂接。
- `:core:omr:jvmTest` 全绿；`jvmTest` 全仓全绿；`:core:omr:compileKotlinIosArm64` 通过。
- 真实页观察（`OmrFingeringJvmFixtureTest`，`OMR_FINGERING_PAGES=/tmp/omrprobe/png`）：
  `lagrima-p1`、`sor-op60-real`、`alhambra-p1`、`romance-p1` 四张 1240×1754 页均为 **0 候选**，
  单页扫描 10–18 ms。这 4 页上目视没有圈号指法（只有无圈小数字/右手字母），所以只说明
  **不误报**，不说明召回率——真实圈号样本的准确率仍缺。

## 4. 已知限制（如实记录）

- 只认闭合圆环内的数字 1–4；不认无圈数字（如 sor 页的左手 1–4）、0/5–9、右手 p/i/m/a、
  方框/括号等写法；圆环断口或被数字压线时会漏。
- 模板只有 5×7 一档经典点阵，未用真实印刷体（Bravura 等）或手写样本训练；置信度只是模板相似度。
- 指法挂接只按同系统水平最近，未用「在音符上方还是下方」和逐小节排版约束；和弦/多声部可能挂错弦。
- 未接 UI、未接 MusicXML 导出；未接入 oemer 模型类别图（圈号不是 oemer 的四类之一，纯图像检测）。
- 仍缺：iOS/Android onnxruntime 适配器、去倾斜接入默认链、20 页准确率集（T-0008）、真实指法标注。
