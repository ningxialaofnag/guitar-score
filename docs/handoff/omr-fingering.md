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

## 2. 算法（2026-12-15 重写；纯 commonMain，无平台依赖）

1. **二值化**：Otsu 全局阈值（全幅单色时掩码为空，不抛异常）。
2. **找封闭空洞**：从页面四边泛洪空白（4 邻接），到不了的空白就是被墨迹围住的内部空洞。
   圈号、字母 o/a、空心符头都会形成空洞，后面靠尺寸/近方形/环内数字筛。
   这样**不要求圈是独立连通域**：圈与谱线、延长线、符干粘连时，内孔仍然封闭。
3. **空洞筛选**：空洞 bbox 近方形（0.72–1.38）、边长 8–160 px、填充率 0.12–0.80。
   上限 0.80 专门排除符干/符梁/谱线围出的矩形空白——真实页那些空白里常有**未圈**的 0/4 指法，
   误当成「圈内数字」会出假候选（实测 doc21 p0021 曾因此多出 2 条）。
4. **尺寸**：给出 `layout` 时按最近五线谱系统的线距再筛 0.65–2.8 倍；系统允许在内容带上下各
   多 2×线距（圆号常在低音加线外）。挂接（`detectForReading`）只做同系统水平最近，≤2.5×线距。
5. **数字提取**：在空洞 bbox 内对墨迹做 8 邻接泛洪；与 bbox 边界连通的墨迹属于圈/谱线，
   连不到边界的墨迹才是环内数字（数字不碰圈；碰圈时会漏，见限制）。
6. **数字分类**：数字暗像素等比缩放到 5×7 网格并居中（不能按紧包围盒硬拉伸，否则「1」会变形），
   与 0–9 各三套 5×7 软模板（Times New Roman / Georgia / Arial 的字形覆盖率，十六进制存在源码里）
   做软 IoU（min/max 连续值）。取最高分类别；只有 1–4 且分数 ≥ 0.45 才产出，0 与 5–9 分对后丢弃。
   保留 0/5–9 模板是为了让弦号 5、6 等被正确分类再排除，而不是低分误撞进 1–4。
7. 结果按 (y, x) 阅读顺序排序。

为什么不用「整块连通域是方环」：真实谱里圈号常粘着谱线/延长线，整块连通域可能是几千像素的谱表。
为什么不用更高网格：8×12 模板在 40 个真实圈号样本上只有 30/40（该字体的「4」会丢），5×7 反而 40/40。

## 3. 验证

- 单元测试 `core/omr/src/commonTest/kotlin/com/guitarscore/core/omr/OmrFingeringTest.kt`（7 个）：
  ①–④ 同页按序检出；实心圆点/空环/数字 5 不产出候选；同系统最近音符挂接；TAB 音符不挂接；
  带下方 1.5×线距的圈号仍归到系统并挂接、5×线距的不挂；圈与「——」延长线粘连仍检出且滑窗去重；
  符干/符梁围出的矩形空白里未圈的数字不产出候选。
- `:core:omr:jvmTest` 全绿；`:tools:omr-corpus:test` 全绿（2026-12-15 本批）。
- 旧四张真实页（`OmrFingeringJvmFixtureTest`，`OMR_FINGERING_PAGES=/tmp/omrprobe/png`）：
  lagrima-p1、sor-op60-real、alhambra-p1、romance-p1 仍为 0 候选（目视没有圈号），只证明不误报。

## 4. 真实出版谱抽样（T-0507 第 20 批，2026-12-15）

新增工具（只有本机有页面/PDF 时可跑，不提交图片）：

- `omr-corpus fingering --page <png> [--out <tsv>] [--crop-dir <dir>] [--min-conf <0..1>] [--no-deskew]`：
  跑检测器输出候选 TSV；`--crop-dir` 把每个候选连同 3×线距上下文放大 3 倍供人工核对。
- `omr-corpus layout --page <png> [--no-deskew]`：打印系统、线数、线距、内容带，供排查真实页。

抽样：`~/Downloads/曲谱` 23 本出版吉他谱，每本取 6 个有音符的页面（不足 6 页全取），共 **138 页/300 dpi**，
pypdfium2 渲染、宽度上限 2500。逐页扫描（JVM 单页，含版面和图检测）：

- 共 **268 个候选**，分布在 **67/138 页**；单页平均 **97 ms**（含版面检测，最慢约 130 ms）。
- doc12 p0030（杨雪霏《Romance de Amor》）：14 个候选，1–4 的逐个人工核对全部正确；同页的圈 5、6 被正确排除。
- doc21 p0021（阿瓜多）：15 个候选全是圈 ④；曾因符梁/符干围出的矩形空白里未圈数字多出 2 条，已由填充率上限排除。
- doc01 p0055（塔雷加练习曲）：20 个候选逐张放大截图抽查均为圈号（该页同时明确可见圈 ⑤，未被产出）。
- 真实页上圈号常常与谱线/延长线粘连；旧「整块连通域是方环」在这些页上几乎检不出。

**语义发现（重要）**：抽样的出版谱普遍用**未圈数字 0–4** 标左手手指、用**圈号 1–6** 标弦号。
例：doc12 p0030 同页既有 `1 2 4 3`/`0 1 3 4`（未圈指法）也有 `③——②——`、`②`、`④`（弦号）；
doc16 p0006（科斯特 25 首练习曲）全为未圈指法，除标题处的练习编号 ⑦ 外没有圈号；doc02 p0034 的圈 ④ 紧贴低音加线、周围指法都是未圈数字。
项目自有排版规格 F-07（`docs/process.md`）则规定左手指法写作 ⓵⓶⓷⓸。因此 OMR 的「圈内 1–4」在真实谱上
很可能是弦号而不是手指——ADR-013 记录了这个差异：仍按作者规格把圈内 1–4 作为候选指法产出，但不自动写入，
UI 与 warnings 明确提示「可能是弦号或指法」。

实现细节提醒：灰度 PNG 若经 Java `getRGB` 读会做灰度→sRGB 色彩空间转换，阈值和笔画粗细都会变
（doc21 p0021 曾因此把 3 个 ④ 误判成 1）；`tools/omr-corpus` 的 `loadGray` 已改为灰度图直接取栅格值。

## 5. 已知限制（如实记录）

- 只认**封闭圆环**内的数字 1–4；不认未圈数字（真实出版谱里左手 0–4 的主流写法）、圈 5–6（弦号）、
  右手 p/i/m/a、方框/括号等写法；圆环断口、数字压线或数字与圈粘连时会漏。
- 模板是字体生成的 5×7 软模板，不是真实扫描训练；用 40 个真实圈号数字（doc12/doc21）校准，
  1–4 最低分 0.504，阈值取 0.45。样本仍少、字体覆盖有限，需继续扩真值。
- 圈号到音符只按同系统水平最近；未用「音符上/下方」「和弦/多声部」约束；只产出候选，不改写音符和 MusicXML。
- UI 目前只在校对页显示候选数量与「可能是弦号或指法」的警告，未逐条列出/确认；`OmrFingering` 未进 MusicXML 导出。
- p/i/m/a 右手字母（开发手册 v1.2 / ADR-012 第 5 条要求）**尚未实现**，是 T-0507 真实缺口；
  此外真实设备耗时（三关之一）仍需真机实测。T-0507 保持 doing。
- 相关记录：ADR-013（`docs/adr/README.md`）、T-0507 卡备注、HOMR 流水线 `HomrPipeline` 的 `fingerings/fingeringMatches`。
