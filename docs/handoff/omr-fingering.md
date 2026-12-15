# OMR 指法标记识别：圈号数字与右手字母（T-0507 第 14–24 批）

> 范围：五线谱上的两类候选指法——**圆圈包住数字 1–4**的左手标记（第 14–20 批，§1–§5）
> 与**右手字母 p/i/m/a**（未圈字形第 21 批，§6；圈内字形第 24 批，§6.8）。
> 两者都是纯图像后处理，不改变 oemer/homr 的符号词表，也不替代指法算法（弦/品仍由
> `core/fingering` 决定）；结果只作为候选，不写入音符或 MusicXML。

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

- 本检测器只认**封闭圆环**内的数字 1–4；不认未圈数字（真实出版谱里左手 0–4 的主流写法）、圈 5–6（弦号）、
  方框/括号等写法；圆环断口、数字压线或数字与圈粘连时会漏。右手字母 p/i/m/a 由 §6 的
  [OmrRightHandFingeringDetector] 单独识别（未圈小写字母），不经过本检测器。
- 模板是字体生成的 5×7 软模板，不是真实扫描训练；用 40 个真实圈号数字（doc12/doc21）校准，
  1–4 最低分 0.504，阈值取 0.45。样本仍少、字体覆盖有限，需继续扩真值。
- 圈号到音符只按同系统水平最近；未用「音符上/下方」「和弦/多声部」约束；只产出候选，不改写音符和 MusicXML。
- UI 目前只在校对页显示候选数量与「可能是弦号或指法」的警告，未逐条列出/确认；`OmrFingering` 未进 MusicXML 导出。
- 右手字母 p/i/m/a 已按**未圈小写字母**实现（§6）：模板分类 + 笔画深度门限，候选不写入。
  仍未覆盖圈内 pima、手写体、紧贴符梁/符干的字母；p 指法与力度记号 p/mf 无法从字形区分，
  必须人工确认。真实设备耗时（三关之一）仍需真机实测。T-0507 保持 doing。
- 相关记录：ADR-013（`docs/adr/README.md`）、T-0507 卡备注、HOMR 流水线 `HomrPipeline` 的 `fingerings/fingeringMatches`。


## 6. 右手字母 p/i/m/a（T-0507 第 21 批，2026-12-15）

开发手册 v1.2 / ADR-012 第 5 条要求 T-0507 识别五线谱上的 p/i/m/a 右手字母。真实出版谱里
它们是**未圈的小写字母**（正体或斜体衬线），排在谱表上方（高音/加线之外）或下方（低音/加线之外）
靠近对应音符的空白处；F-07 同样是「右手只用小写 p i m a」。规格 §6.3.2 把 pima 写在
「小圆形轮廓内」，但抽样出版谱没有给右手字母画圈，因此本批按未圈字形实现。

### 6.1 接口

新增 `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/OmrRightHandFingering.kt`：

```kotlin
data class OmrRightHandFingering(
    val letter: String,          // "p" / "i" / "m" / "a"
    val centerX: Double, val centerY: Double,
    val confidence: Double,      // 与模板的软 IoU，0..1
    val bbox: PixelRect,
    val systemIndex: Int? = null,
    val noteIndex: Int? = null,  // OmrPageReading.notes 下标，未匹配为 null
    val circled: Boolean = false, // 画在圆圈里（第 24 批，§6.8）；未圈字母为 false
)

class OmrRightHandFingeringDetector(val config: OmrRightHandFingeringConfig = ...) {
    fun detect(image: GrayImage, layout: PageLayout): List<OmrRightHandFingering>
    fun detectForReading(image: GrayImage, layout: PageLayout, notes: List<OmrNotatedNote>): List<OmrRightHandFingering>
}
```

- `OmrPageReading` 新增 `rightHandFingerings`；`OmrPageRecognizer` 新增可选构造参数
  `rightHandFingeringDetector`，未注入为空，注入后在 `recognize()` 里对 `modelPage` 检测并挂到
  `notes` 下标（与圈号检测同一坐标系）。
- `HomrRecognitionResult` 新增 `rightHandFingerings` / `rightHandFingeringMatches`；
  `HomrPipeline` 默认启用右手检测器，按识别出的 note token 横向最近挂接。
- App 校对页 `HomrProofreadingPage.rightHandMatches` 与 warnings 提示「右手字母候选 N 个
  （p/i/m/a，可能含力度记号，仅候选，不写入自动结果）」；`tools/omr-corpus pima` 输出候选 TSV
  与放大截图供本地核对。

### 6.2 算法与门限

1. **Otsu 二值化**（与圈号检测同规则）。
2. **整页 8 邻接连通域**；每个连通域找最近的 NOTATION 五线谱系统（按 bbox 到谱表上下沿的
   竖向距离，允许离谱表最多 11× 线距——高音符带大量加线时字母离五线谱本身很远）。
3. **谱表外字形筛选**：与五条谱线竖直重叠的连通域（符头、谱号、休止符、谱线本身）跳过；
   尺寸在 [0.3, 2.9]×线距高、[0.08, 3.4]×线距宽、面积 ≥3、宽 > 4.5×高 的符梁/加线跳过；
   小点（≤0.45×线距、面积 ≤40）单独存为候选点。
4. **点的合并**：窄竖笔（宽 ≤0.55×线距、高 ≥0.5×线距）上方 0.6×线距内、水平偏差
   ≤0.35×线距 的小点并入该字形，组成带点的 `i`；未合并的点不产出候选。
5. **模板分类**：字形等比缩放到 20×12 网格（保留 m 宽 i 窄的比例）与 168 个模板做软 IoU；
   目标类为 p/i/m/a，拒绝类为数字 0–9、罗马数字 I/V/X/C/L/D/M、f/l/t；模板来自 Times New Roman /
   Georgia / Arial 的正体、斜体以及 Times New Roman Bold Italic。软 IoU ≥ **0.54** 且最高类必须是
   目标字母。
6. **尺寸/宽高比门限**（× 线距）：`i` 必须有合并的点，宽 0.18–0.62、高 1.15–1.8；`a` 宽 0.45–1.2、
   高 0.75–1.35、宽高比 0.5–1.05；`m` 宽 0.85–1.75、高 0.75–1.35、宽高比 1.05–1.9；`p` 宽 0.45–1.15、
   高 1.0–1.8、宽高比 0.4–0.95。不符合对应字形比例的候选直接丢弃。
7. **平均笔画深度门限**：字形墨迹到最近背景的精确欧氏距离变换均值 ≤ **0.0875×线距**。
   常规印刷字母约 0.06–0.085×线距，粗体动态记号（p/mf）、标题文字、实心符头约 0.09–0.25×线距；
   单靠模板会把数字 2 判成 a、把符头判成 m/a，这一条是抗误报的关键。
8. **音符挂接**（`detectForReading`）：按横向最近找音符（|dx| ≤ 2.5×线距），要求候选在
   该音符所在系统的五条谱线之外、|dy| ≤ 8×线距；挂不上保留为未匹配候选。纯 `detect` 的
   `systemIndex` 只是最近谱表系统，挂接后改成音符所在系统。

### 6.3 验证

- 单元测试 `core/omr/src/commonTest/kotlin/com/guitarscore/core/omr/OmrRightHandFingeringTest.kt`
  （4 个）：p/i/m/a 在谱表上下按位置检出；数字 2/1、实心符头、无点竖笔不产出；横向最近挂接；
  TAB 系统不参与挂接。字形用 Times New Roman 38 pt 的低分辨率栅格（与真实页同形）。
- `:core:omr:jvmTest` 全绿；`tools/omr-corpus pima` 在 300 dpi 页面上检测阶段 69–118 ms/页
  （不含版面切分），138 页抽样见 §6.4。
- 圈号检测的旧验证（§3）不变；圈号与右手字母是两套独立候选，不互相改写。

### 6.4 真实出版谱抽样（138 页，300 dpi）

同一批 23 本出版吉他谱、每本 6 个有音符页面（与 §4 的 138 页相同）：

- 共 **1184 个候选，分布在 85/138 页**（53 页 0 候选）；按字母：i 392、a 363、m 266、p 163。
- doc12 p0030（杨雪霏《Romance de Amor》）：**15 个候选（a1/i5/m4/p5）**，逐个人工核对全部正确。
  该页可见的 pima 共约 19 个：第 60 小节第一小节 4×m+3×i、第二小节 2×m+1×i、第三小节
  1×a+2×i+1×m，末小节 5×p。漏掉的 4 个分别是第二小节贴着符梁的 2×m+1×i（连成大连通域）和
  第三小节一个得分 0.51 低于门限的 m；即该页 **precision 15/15、recall 15/19**。
- doc01 p0084（塔雷加 No.13，2006 SoundArt 版）：30 个候选（i26/a3/p1），放大截图逐个核对
  全部为 pima 字母；无数字/符头误报。
- doc15 p0020（现代练习曲）：183 个候选（i53/m62/a38/p30），整页叠加图抽查均为右手字母。
- doc07 p0080（塔雷加，SoundArt 版）：125 个候选；抽查发现文字「Harm.」中的 `m` 也被当作候选
  （至少 1 个文字误报），其余抽查的字母多为真实 pima；该页大量 `p` 位于低音下方，**无法区分是指法 p
  还是力度 p**。
- doc16 p0001（科斯特练习曲旧版）：**0 个候选**——该页只有未圈左手指法数字与力度 `mf/p`，旧版本
  的模板直出曾误报 `m`/`a`，加了笔画深度门限后清零。可作为「无 pima 页不误报」的对照。
- 另：doc07 页 p0080 的检查说明文字/力度误报仍存在（见上）；真实页的 pima 字体和字号范围较大，
  阈值仍按线距自适应，但 300 dpi ~20 px 线距是最佳工作点。

### 6.5 已知限制

- **圈内 p/i/m/a 自第 24 批起识别**（§6.8）：走封闭空洞法 + 同一套字母模板 + 5×7 数字复核，
  `circled=true`；字母碰到圆圈、圆环有断口时会漏。真实 138 页出版谱里没有圈内 pima，
  该通道在本机抽样上 0 候选（只做过 2 个粗体圈号数字的防误报核对）。
- **贴符梁的字母**已在第 23 批用符梁长行程擦除找回（§6.7）；**贴符干/加线**的仍会漏（不做竖直
  符干擦除，会把字母自身削断）。被符梁削掉接触行的字形模板分会下降，默认阈值下仍可能漏（doc12
  p0030 的 2 个 m 之一就是 0.47）。
- **p 指法与力度记号 p/mf、文字中的 a/m/i 仍可能混淆**：字形相同，模板无法从语义上区分；
  `Harm.` 的 `m` 是实例。设计上只产出候选、不自动写入，UI/警告要求人工确认；不建议在没有校对
  步骤的场景下使用。
- **字体覆盖有限**：模板只有 7 套西文印刷字体；手写体、粗体、非衬线特殊字体召回会下降。
  尺寸/宽高比门限只适用于印刷体，手写指法不保证。
- **挂接规则简单**：横向最近、谱表外、纵向 ≤8×线距；同一音符可被多个候选挂上，未检查符干上下侧/
  声部/和弦；不做左右手联合推断。
- **不改变 MusicXML/音符**：候选项只进 `OmrPageReading`/`HomrRecognitionResult` 与校对页。
  T-0507 仍为 doing；真实设备耗时三关仍未满足。
- 相关记录：ADR-014（`docs/adr/README.md`）。

### 6.6 homr 管线端到端接线与去倾斜修复（第 22 批）

- **发现并修复**：`HomrPipeline` 原先直接对未去倾斜原图 `detectPageLayout`，斜页得到 0 个系统，
  `rightHandFingerings` 恒为空——doc12 p0030 原图实测 `systems=0`、去倾斜后 7 个（pima 的 `--no-deskew`
  对照也是 0）。现抽出 `detectFingeringCandidates`：`OmrDeskewer` 整页去倾斜 → 版面 → 字形/圈号检测 →
  用 `DeskewMapping` 按同一角度把中心和 bbox 转回原图坐标（校对页叠加、音符挂接都用原图坐标）。
  左手圈号与右手字母走同一条路径。
- **回归测试**：`HomrFingeringCandidatesTest`（合成 1.5° 斜页检出 `m` 且映射回原图中心 ≤3px；
  平直页坐标不变）。
- **CLI**：`omr-corpus homr-kotlin --dump-fingerings <tsv>` 输出左右手候选与挂接行；灰度 PNG 直接读
  栅格值并复制 R=G=B（ImageIO 的 `getRGB` 会把灰度当线性空间转 sRGB，同一页实测 pima 候选从 15
  掉到 10）。App 端 iOS `Bitmap.readPixels`、Android `Bitmap.getPixels` 得到的也是 R=G=B，CLI 与之同口径。
- **真实模型端到端**（6 个 homr 模型，CPU，无标题/无 8vb）：
  - doc12 p0030：8.5 s，右手 **15 候选 / 15 挂接**（a1/i5/m4/p5），与 §6.4 的独立 pima 检测一致；
    左手圈号 14 候选 / 9 挂接。15 个候选按映射后坐标逐个裁剪目视，落点都在原图字母上。
  - doc01 p0084：8.9 s，右手 **30 候选 / 29 挂接**（a3/i26/p1），与 §6.4 一致（1 个 i 未挂到音符）。
  - doc16 p0001：10.6 s，右手 **0 候选**（该页只有未圈左手数字与力度），负对照成立。
  - 管线输出仍只是候选：MusicXML 与 voices 不因手指法改变；`rightHandFingerings` 的
    `systemIndex`/`layout` 来自去倾斜后的版面。
- 本批**未**解决：贴符梁/符干字母的召回（§6.4 的 15/19）、圈内 pima、字体覆盖。后续批次继续。

### 6.7 贴符梁字母召回：符梁擦除 + 被削字形模板比对（第 23 批）

**问题**：§6.4 的 doc12 p0030 四个漏检里，3 个（第二小节 2×m+1×i）是字母底端紧贴符梁，与符梁连成
207×149 px 的大连通域被尺寸门限丢掉；另 1 个 m 是独立字形但模板分 0.50 低于 0.54。

**改法**（`OmrRightHandFingeringDetector`，新增 `detachBeamRuns` 默认开）：

1. **谱表外的符梁擦除**：Otsu 后、连通域前，在「离最近 NOTATION 系统谱表外且在搜索边距内」的行上
   找长度 ≥ 2.0×线距 的水平墨迹行程；只擦**竖着连成 ≥3 行**（相邻行重叠 ≥ 一半）的行组，并上下
   各扩 1 行（接触行就是字母与符梁的接缝）。擦除像素记入 `beamMask`。
2. **两条防误伤（都是实测踩坑后补的）**：
   - 谱线有厚度（2–3 px）。必须把最上/最下谱线的墨迹（含 1 px 抗锯齿边）都算作谱表内，且一行只要
     落在**任一**系统的谱线墨迹内就不擦；否则会把谱线自身最外一行当长行程擦掉，把变音记号/加线从
     谱线上切下来形成假字母（过渡版本里 doc19 p0011 的升号碎片曾被认成 p）。
   - 单行长行程不能当符梁：斜体文字连笔在 Otsu 图里也能到 41 px（超过 2500 宽页 2.0×18.8 线距），
     擦掉会把页脚「Tamulionis」切成片段、出一个 0.46 的假 p。符梁厚 4–10 行，所以要求竖向 ≥3 行。
3. **被削字形按顶部行比对**：贴着符梁的字母会被擦掉与符梁重叠的 1–3 行（高度只剩 12–15 px），
   完整字形的模板分会被拉到 0.36–0.52。对包围盒四周碰到 `beamMask` 的字形改用：
   垂直贴顶归一化 → 只与模板顶部 `floor(h/scale)` 行比软 IoU（被盖住的底部行不参与）→ 尺寸门限放宽
   （m/a 高度下限 0.75→0.55、宽高比上限 1.9→2.6 / 1.05→1.4；p/i 同理）→ 阈值用单独的
   `minDetachedLetterConfidence`（默认仍 0.54，见下）。
4. **符梁残角与符干不当 i**：贴着 `beamMask` 的小点（符梁端头/擦除残角）不参与点合并；“贴梁的 i
   若宽 <0.32×线距且高 >1.5×线距就拒绝”（挡「符干+断奏点」）。

**验证**：

- `OmrRightHandFingeringTest` 增到 **11 个**：贴梁 a 检出 + `detachBeamRuns=false` 对照；被削字形在默认
  阈值下不检出、`minDetachedLetterConfidence=0.45` 时 m/i 检出；`beamRunLengthPitches` 校验；单行长行程
  不擦；3 px 谱线最外行不擦；窄高带点符干拒绝；符梁残角不当 i 点。`:core:omr:jvmTest`、
  `:tools:omr-corpus:test` 全绿。
- **138 页同一批重跑**：**1184 → 1204 个候选（+20），85/138 页不变，旧 1184 个一个未丢**。新增 20 个
  逐张放大核对：**18 个是贴符梁的右手字母**（doc07 p0063 6×a、p0097 2×m+2×i+a、p0080 3×a；doc01 p0026
  a+i、p0055 p、p0084 i；doc12 p0030 i+m），**2 个是页脚文字「guitar.」的 i/m**（与 §6.5 的「Harm.」
  同类文字误报）。
- **doc12 p0030**：15/19 → **17/19**（新增贴梁 i 与贴梁 m，17/17 正确）；余下 2 个都是 m：一个贴梁但
  被削后模板分 0.47，一个独立字形 0.50（§6.4 的边界）。
- **真实 6 模型端到端**（CPU）：doc12 p0030 **17 候选 / 17 挂接**、9.5 s（原 15/15、8.5 s）；
  doc01 p0084 **31 / 30**、9.8 s（原 30/29、8.9 s）；doc16 p0001 **0 候选**、11.3 s（负对照不变）。
- **阈值权衡**：默认 0.54 下新增 20 个里 18 个真（90%）；把 `minDetachedLetterConfidence` 降到 0.45–0.50
  能再召回 doc12 的贴梁 m，但 138 页上多出数字碎片/文字假阳性（0.45 时 +48 个候选中约一半为假）。
  因此默认取 0.54，低阈值只留作调试参数。
- 仍缺：贴符干/加线的字母、圈内 pima、手写体、力度 p 语义、真机耗时。**T-0507 仍 doing**。

### 6.8 圈内右手字母：封闭空洞 + 5×7 数字复核（第 24 批）

**问题**：规格 §6.3.2 要求「圆形区域内的字形识别为数字 1–4（左手）或字母 p/i/m/a（右手）」。
第 20 批的圈号检测器只分类圈内数字 1–4；圈内 pima 一直是 §6.5 里的空缺。`OmrFingering`
的字段是 `finger: Int`（左手手指），把字母塞进去会改语义和所有下游；右手字母已有
[OmrRightHandFingering]，所以圈内字母归到右手检测器，`circled=true`。

**改法**：

1. **共用空洞扫描**：新增 `OmrClosedHole.kt`（`OmrClosedHoleScanner`：从页面四边泛洪外部
   空白 → 到不了的空白是封闭空洞，取 bbox/面积 → 环内不与空洞边界连通的墨迹）；
   `OmrFingeringDetector` 改用该工具，行为不变（138 页圈号候选 268 行逐行一致）。
2. **圈内字母**：`OmrRightHandFingeringDetector` 新增 `detectCircledLetters`（默认开）。
   整页 Otsu + 符梁擦除后，先用同一套空洞法找小圆圈（空洞近方形 `circleMinAspect=0.72..1.38`、
   边长 8 px 起、直径 `0.65–2.8 × 线距`、填充率 `0.12–0.80`，与圈号检测器同值）、只取谱表外的
   （圈内字母要排在音符上方/下方）；环内墨迹归一化到 20×12、对 168 个字母模板（含数字 0–9、
   罗马数字、f/l/t 拒绝类）分类，阈值 `minCircledLetterConfidence = 0.55`；'i' 必须有点
   （环内墨迹 ≥2 个 8 邻接连通域）；平均笔画深度 ≤0.0875×线距。产物 `circled=true`，中心取圈心、
   bbox 取圈外沿（洞 bbox 外扩 2 px）。
3. **数字复核（实测踩坑后补）**：刚放开通道时 138 页多出 2 个候选，逐张放大都是真实**粗体圈号
   数字**——doc07 p0030 的 ⑥ 被 20×12 字母模板认成 `a` 0.54，doc08 p0042 的 ② 认成 `a` 0.51；
   只有字母模板的拒绝类（数字 0–9 各三套字体）挡不住粗体数字。把圈号检测器的 5×7 数字模板与
   分类抽成 `OmrCircleDigits`（`OmrCircleDigits.kt`）：对通过字母阈值的圈内候选再分一次，数字
   得分 ≥ 字母得分就按数字拒绝；'i' 例外（它要求有点=两连通域，数字 1 是无点单连通域）。
4. **防重复**：被接受的圈内字母，其圆圈连通域（包围盒包住空洞）与环内字形/点（包围盒落在空洞内）
   在后续连通域扫描里跳过，不再按未圈字母出一遍。
5. **出口**：`circled` 进 `OmrRightHandFingering`；`omr-corpus pima` TSV 末尾加 `circled` 列；
   `HomrOmrAdapter` 警告在存在圈内候选时写「其中圈内 N 个」。挂接、校对页、MusicXML 不变。

**验证**：

- `OmrRightHandFingeringTest` 11 → **15**：圈内 m/i/a/p 各出 1 个（`circled=true`、不重复出未圈
  副本）；圈内数字 1/2、空圈、圈内小竖笔 0 候选；圈内 a 沾着谱表最上线仍检出（证明按空洞而不是
  连通域找圈）；真实粗体圈内 6/2 的内孔字形在阈值放到 0.45 时仍被数字复核拒绝。
  `OmrFingeringTest` 7 个不变（空洞工具重构后）。`:core:omr:jvmTest`、`:tools:omr-corpus:test`、
  `:ios:app:jvmTest` 全绿；`HomrOmrAdapterTest` 新增「其中圈内 N 个」警告断言（2 个通过）。
- **138 页同一批抽样**：右手字母 **1204 → 1204**（去掉 2 个数字误报后与基线完全一致：新增 0、
  丢失 0、改动 0）；圈号候选 **268 行逐行一致**；圈内通道在真实出版谱上 0 候选。
  doc12 p0030 仍 17 个（真实页 pima 不画圈）、doc01 p0084 31、doc16 p0001 0。
- **耗时**（JVM，`omr-corpus pima` 报的 detect 部分，不含去倾斜/切版）：**169–193 ms/页**
  （doc12 169 / doc01 193 / doc16 189 / doc07 173 / doc08 174）；比第 23 批的 69–118 ms 多约
  0.08 s，来自多一次整页空洞泛洪（O(宽×高)；2500×3500 页临时多占约 8.6 MB 布尔 + 34 MB 队列，
  随检测结束释放）。圈号检测（`omr-corpus fingering`）实测 67–83 ms/页。
- **已知限制**：圈内字母须完整落在内孔，碰圈/圆有断口会漏；模板与阈值只对 2 个真实粗体数字和
  合成字形标定，真实圈内 pima 正例仍为 0（出版谱不用这种写法），因此该通道的**召回没有真实
  正例证据**，只能证明不误报且合成能检出。
- 仍未完成：贴符干/加线字母、手写体、力度 p 语义、真机耗时。**T-0507 仍 doing**。

### 6.9 贴符干字母：谱表外竖直长行程擦除（第 25 批）

**问题**：右手字母排在谱表上/下方，常紧挨甚至压在音符的符干上，与符干合成一个高连通域，
被字高门限（≤2.9×线距）直接丢掉。第 23 批只解决了**水平**符梁，代码注释里曾判断
「竖直符干擦除会把字母自身削断」而没做。实测字母自身最高约 1.8×线距（p 含下伸部），
而谱表外一段符干通常 ≥2.2×线距：按「同一列里连续墨迹很长」就能把符干列挑出来，只擦
符干及左右/上下各 1 px，字母自己的竖笔（≤1.8×线距）不会被擦。

**改法**：

1. `eraseBeamRuns` 里的行线距计算抽成 `exteriorRowPitch(h, systems)`，符梁与符干擦除共用
   （只算一次；仍只给「谱表外且在搜索边距内」的行线距，谱线按 1 px 抗锯齿边算谱表内）。
2. 新增 `eraseStemRuns`（默认开，`detachStemRuns=true`）：只看谱表外的行；逐列找连续墨迹
   行程，长度 ≥ `stemRunLengthPitches`（默认 2.2）×线距的入选；相邻列上竖直重叠 ≥ 较短
   行程一半的行程并成一组（同一根符干的 1–4 列），整组宽 > `stemRunMaxWidthPitches`
   （默认 0.35）×线距的不擦（粗括号/页面边框/大号标题竖笔）；擦除时左右、上下各扩 1 px，
   记进 `stemMask`。水平谱线在谱表内不参与；加线是水平短行程（约 1.7–1.8×线距），
   竖扫不会选中它。
3. 连通域扫描里与 `stemMask` 相邻的字形记 `Glyph.stemCut`（诊断用）；分类仍按完整字形
   阈值，**不**套贴梁的 `minDetachedLetterConfidence` 与放宽门限——符干削掉的是一侧窄条，
   不是整行顶部；贴着 `stemMask` 的小点不参与 i 的点合并（挡住符干顶端的断奏点/附点）。
4. 配置校验 `stemRunLengthPitches ≥ 2.0`、`stemRunMaxWidthPitches > 0`。
5. `omr-corpus pima` / `HomrPipeline` 的接口与输出都不变（仍只作候选，不写 MusicXML）。

**验证**：

- `OmrRightHandFingeringTest` 15 → **19** 全绿：贴符干的 a 检出（关掉 `detachStemRuns=false`
  则漏检且不产出别的候选）；i 自己的竖笔 + 点不被擦（仍 1 个 i）；符干 + 顶端断奏点擦后
  0 候选；配置门限校验。`:core:omr:jvmTest` 全绿（199 个测试、0 失败）；
  `:tools:omr-corpus:test`、`:ios:app:jvmTest` 全绿。
- **138 页同一批抽样**（`/tmp/fingering-survey/pages`）：右手 **1204→1205**（新增 1、
  丢失 0），圈号 **268 行不变**；新增的 1 个放大目视：**doc07 p0063 的斜体 a**
  （「C.2」段落下方、压在音符符干顶端，红框落在字母上；不是文字/数字），旧 1204 个未丢。
- **真实 6 模型端到端**（CPU）：doc12 p0030 17 候选/17 挂接、doc01 p0084 31/30、
  doc16 p0001 0 候选，与第 24 批一致（这三页没有贴符干字母）。
- **耗时**：抽样页 detect 读数 244–329 ms/页，当时机器 load 9–20（高于第 24 批测时的环境）；
  新增开销是一次 O(宽×高) 逐列扫描 + 少量行程合并，行线距与符梁擦除共用。
- **限制**：138 页里只多找到 1 个贴符干字母——印刷谱里压符干本就少见，收益小但精确
  （1/1 目视为真、0 新增假阳性、0 丢失）；贴**加线**字母（水平短行程，不在竖扫范围）、
  手写体、力度 p 语义、真机耗时仍在。**T-0507 仍 doing**。

### 6.10 指法候选落点 note_id 与校对页采用（第 26 批）

**问题**：§6.3.2 要求「归属最近音符 → 映射 LeftFinger/RightFinger」。候选的挂接此前只在
`HomrFingeringMatch` / `HomrRightHandFingeringMatch` 里存 `(voiceIndex, tokenIndex)`，App 校对页
只显示候选个数，用户既看不出候选属于哪个音，也没有「采用」入口——ADR-013/014 决定不自动写入
（出版谱圈号多为弦号；p 可能是力度记号），说「必须由人在校对页确认」，但确认入口此前不存在。

**改法**：

1. 核心 `HomrFingeringMatch` / `HomrRightHandFingeringMatch` 增加 `noteId: String? = null`，
   口径同 `MusicXmlScoreParser` 的 `n{part+1}-{measureIndex}-{seq}`。`HomrPipeline` 在挂接时用
   生成器持有的**同一符号实例**（`document.notes.firstOrNull { it.symbol === symbol }?.noteId`）
   解析；该 token 没有生成音符时为 null。`omr-corpus homr-kotlin --dump-fingerings` 的 TSV 在末尾
   增加 `note_id` 列（其余列与行序不变）。
2. `ProofreadingEdits.applyRightHandFingering(score, noteId, letter)`：校对页人工确认后，把
   p/i/m/a 写到该事件的 `right_finger`，`fingering_source = FingeringSource.ORIGINAL_PRINT`
   （契约对应路线文档的 ORIGINAL_FINGERING）；不改音高/时值/其他指法字段，也不改
   `review_status`（音高/时值仍是自动识别结果）。非法字母、找不到音、休止符/装饰音返回 null，
   不产出部分修改的 Score。
3. 校对页：选中一个音后，若它有右手候选，在音符编辑区显示「字母 + 置信百分比」，点字母即
   采用（写进当前 Score 并重跑乐理校验、清 `savedScoreId`）；已采用且来源为 ORIGINAL_PRINT 的
   按钮显示 ✓。候选计数行提示「可能含力度记号；选中音后点字母可写入指法」。
   **圈号候选仍只显示计数**：出版谱圈号多为弦号（ADR-013），把它采用为 LeftFinger 还是
   string_id 需要单列交互，本批不做，不自动写。
4. 自动识别结果不变：`HomrOmrAdapter` 的 Score 事件仍不带指法，警告文案不变；只有用户在校对页
   逐音点选后才写 `right_finger`。

**验证**：

- `:core:omr:jvmTest` **199**、`:tools:omr-corpus:test` **18**、`:ios:app:jvmTest` **98** 全绿。
  `ProofreadingFlowTest` 8→**9**：采用 `m` 后目标事件 `right_finger=m`、
  `fingering_source=ORIGINAL_PRINT`、`score_revision+1`、其他事件逐字段不变；导出 MusicXML 含
  `<pluck>m</pluck>` 且再解析回 `m`；非法字母、未知 note_id、休止符均返回 null。
- **真实 6 模型端到端**（CPU）：doc12 p0030 右手挂接 17 个、圈号挂接 8 个（共 25）**全部带
  note_id**，且 25/25 均出现在按解析器口径从生成的 MusicXML 重建的 246 个 note_id 集合里
  （即「归属最近音符」现在能让校对页定位到具体事件）；doc01 p0084 右手 30 + 圈号 8（共 38）
  全部有效、doc16 p0001 0/0。右手候选/挂接数与前批一致（17/30/0），没有改变识别结果。
- **构建**：`:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 通过。
- **限制**：圈号候选的「弦号/左手指」语义确认与采用不在本批；本批把右手采用链路打通，UI 没有在
  模拟器里逐屏走（junit 只覆盖数据层 Edited Score 与导出）。贴加线字母、手写体、力度 p 语义、
  真机耗时仍在。**T-0507 仍 doing**。

### 6.11 圈号候选的人工采用：弦号 / 左手指二选一（第 27 批）

**问题**：第 26 批打通了右手字母的「选中音 → 点字母 → 写入 `right_finger`」，但圈号候选仍只显示
计数。出版谱圈号多为弦号、项目 F-07 约定为左手指法（ADR-013），两种语义像素上无法区分；用户
既无法把 ⓷ 写成该音的弦号，也无法写成左手手指，等于这类候选只能看不能用。

**改法**：

1. `ProofreadingEdits.applyStringNumber(score, noteId, stringNumber)`：人工确认后把 1–6 写到该音的
   `string_id`，`fingering_source = FingeringSource.ORIGINAL_PRINT`；`applyLeftHandFinger(score,
   noteId, finger)` 把 1–4 写到 `left_finger`，同样记 `ORIGINAL_PRINT`。都复用私有的
   `writeFingering`（只替换目标事件、`score_revision + 1`），不改音高/时值/其他指法字段与
   `review_status`；找不到音、休止符/装饰音、越界数字返回 null；不校验音高与该弦是否相容
   （原谱转写，矛盾交给乐理校验提示）。
2. 校对页：选中音后，若它有圈号候选，逐个显示「圈号 N 置信度%」+ 两个按钮「弦N」「左N」，
   点哪个写入对应字段并重算校验、清 `savedScoreId`；当前事件已按同值 ORIGINAL_PRINT 采用时按钮
   显示 ✓。计数行文案改为「圈号候选 …（可能是弦号或左手指法；选中音后可选用作弦号或左手，不自动写入）」。
3. 自动识别结果不变：`HomrOmrAdapter` 生成的 Score 仍不带指法；只有用户在校对页逐音点选才写
   `string_id` / `left_finger`。导出 MusicXML 对应 `<technical><string>N</string>` /
   `<fingering>N</fingering>`。

**验证**：

- `:ios:app:jvmTest` **99** 全绿（`ProofreadingFlowTest` 9→**10**）：采用弦号后 `string_id=3`、
  `left_finger/right_finger` 仍 null、来源 `ORIGINAL_PRINT`、`score_revision+1`、其余事件逐字段
  不变、校验无 ERROR、导出含 `<string>3</string>` 且再解析回 3；采用左手指后 `left_finger=2`、
  `string_id` 仍 null、导出含 `<fingering>2</fingering>` 且再解析回 2；越界数字（0/7、0/5）、
  未知音、休止符均返回 null。`:core:omr:jvmTest` 199、`:tools:omr-corpus:test` 18 未受影响。
  `:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 通过。
- **限制**：UI 未在模拟器里逐屏走（junit 只覆盖数据层与导出）；圈内 5–6 的弦号、未圈 0–4 的
  指法仍是别的语义通道，不在本批。贴加线字母、手写体、力度 p 语义、真机耗时仍在。**T-0507 仍 doing**。

### 6.12 圈内弦号 5–6 的独立通道（第 28 批）

**问题**：第 20 批起 `OmrCircleDigits` 已能分对 0–9，但 `OmrFingeringDetector` 只把 1–4 作为候选，
5–6 分对后直接丢弃（ADR-013 决定 1）。真实出版谱圈号 1–6 多为弦号（ADR-013），其中 ⑤/⑥ **不可能**
是左手指，等于这批候选看得见类别却用不上；校对页只有 1–4 的「弦N/左N」按钮。

**改法**：

1. 核心 `OmrFingeringDetector` 新增 `detectCircled(image, layout): OmrCircledNumbers`：一次空洞扫描同时
   产出 `fingerings`（1–4，`OmrFingering`）与 `stringNumbers`（5–6，新 `OmrCircledStringNumber`）；数字分类
   接受 1–6，0/7–9 仍丢弃。`detect()` 与 `detectStringNumbers()` 保留、各取一路；`detectCircledForReading`
   对两条通道做同样的「同系统、水平最近」挂接。旧 `OmrPageRecognizer` 的 `OmrPageReading` 新增
   `circledStringNumbers` 字段，识别时一次扫描同时填两条通道。
2. `HomrPipeline`：`HomrFingeringCandidates` 增加 `stringNumbers`（`detectFingeringCandidates` 用同一次
   `detectCircled`，去倾斜后映射回原图）；`HomrRecognitionResult` 增加 `circledStringNumbers` 与
   `stringNumberMatches`（新 `HomrStringNumberMatch`，含 `noteId`，与 `HomrFingeringMatch` 用同一套
   token→生成音符解析）。
3. App：`HomrProofreadingPage` 增加 `stringNumberMatches`；`HomrOmrAdapter` 透传并在 warnings 注明
   「圈内弦号候选 N 个（⑤/⑥，只可能是弦号）」；校对页选中音后对 5/6 候选只显示「弦5/弦6」按钮
   （人工点选才写 `string_id`，走第 27 批的 `applyStringNumber`；不自动写入），计数行加圈内弦号数。
4. CLI：`omr-corpus fingering` 新增 `--strings-out <tsv>`（crop 文件名带 `s` 前缀，便于目视核对）；
   `homr-kotlin --dump-fingerings` 增加 `S` 行（candidate / match，含 note_id）；`--out` 的 1–4 格式不变。

**验证**：

- `:core:omr:jvmTest` **203** 全绿（199 → 203：`OmrFingeringTest` 新增 3 个用例——⑤/⑥ 只进弦号通道、
  0/7–9 两条通道都不产出、弦号按同系统水平最近挂接；`HomrFingeringCandidatesTest` 新增 1 个斜页用例
  验证去倾斜后检出 ⑤ 并按 DeskewMapping 映射回原图）。`:ios:app:jvmTest` **100** 全绿（99 → 100：
  `HomrOmrAdapterTest` 验证弦号候选透传、警告、带 note_id 且不写入事件）。`:tools:omr-corpus:test` 18 全绿。
  `:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 通过。
- **138 页真实出版谱抽样**（与第 25 批同一批 `/tmp/fingering-survey/pages`）：1–4 圈号仍为 **268** 行
  （与上批逐行数量一致，未被新通道影响）；新增圈内弦号 **90** 个（⑤ 53、⑥ 37），分布在 **37** 页；
  每页 1–6 行，检出读数 60–82 ms/页。doc00 p0061（8 个）、doc12 p0030（3 个：2×⑤+1×⑥）、
  doc21 p0021（4 个）、doc15 p0020（7 个）、doc13 p0001（5 个）、doc15 p0011（5 个）、doc19 p0011（2 个）、
  doc00 p0018（1 个）等 11 张放大截图逐一目视为真圈内 5/6；其中 doc12 p0030 第 20 批曾记为「5/6 排除」，
  现在 3 个都能作为弦号候选出现，与 14 个 1–4 圈号并存。
- **真实 6 模型端到端**（CPU，`homr-kotlin --guitar-8vb --dump-fingerings`）：doc12 p0030 新增 S 候选 3、
  3/3 挂接（note_id `n1-0-2` / `n1-24-1` / `n1-24-2`，三者均在按解析器口径重建的 246 个 note_id 中），
  L 候选 14/挂接 8、R 候选 17/17 与本批前一致；doc01 p0084 与 doc16 p0001 该页无 5/6，S 行 0/0；
  三页耗时 9.0 / 8.7 / 10.3 s，识别音数与前批一致（236/263/301 音符 token）。
- **限制**：未圈 0–4 左手手指、圈内 0/7–9、贴加线字母、手写体、力度 p 语义、真机耗时仍未解决；
  本批 UI 未在模拟器里逐屏走（junit 只覆盖数据层与导出）；**T-0507 仍 doing**。

### 6.13 未圈左手数字 0–4（第 29 批）

**问题**：ADR-013 记录了出版谱的事实：真实出版吉他谱普遍用**未圈数字 0–4**标左手手指
（0=空弦、1–4=食指–小指），圈号 1–6 多为弦号；第 24–28 批只做了圈号 1–6 与右手 p/i/m/a，
笔记仍写着「未圈 0–4 的指法是另一个语义通道」。这是 T-0507「指法标记识别」剩余的最大缺口。

**改法**：

1. 核心新增 `OmrUncircledFinger`（finger 0–4、center、confidence、bbox、systemIndex/noteIndex）
   与 `OmrUncircledFingerDetector`（commonMain，纯图像）：
   Otsu 二值化 → 整页 8 邻接连通域 → 只保留五线谱系统五条谱线之外、字形尺寸/面积合理的连通域
   （高度 1.05–1.9 × 线距、宽度 0.15–1.15 × 线距）→ 落在圆形空洞里的字形跳过（圈内数字由
   `OmrFingeringDetector` 产出，同一标记不双通道重复）→ 20×12 右手字母模板若最高分为
   p/i/m/a 则按字母拒绝（小写 p 在 5×7 数字模板下会被误判为 0：0.52）→ 5×7 多字体数字模板
   （`OmrCircleDigits.classifyGlyph`，与圈内数字共用）只收 0–4（门限 0.45）→ 平均笔画深度
   ≤ 0.11 × 线距（指法数字实测约 0.074–0.095；粗体拍号/页码更大）→ 上下文过滤：
   正上方 0.6×线距内有孤立小点按字母 i 拒绝；右下 0.7×线距内有句点按反复记号「1.」「2.」拒绝；
   左右 1.2×线距内紧邻同尺寸字形（高度比 0.45–2.4）按罗马数字/多位数字/文字行整组拒绝。
   低阈值 0.45 与圈号检测一致；实际真页命中分数 0.50–0.86。
2. 接入：`OmrPageReading.uncircledFingers`（`OmrPageRecognizer` 可选注入 `uncircledFingerDetector`，
   默认 null，注入后 `recognize` 在 modelPage 上检测并挂到最近音符）；`HomrPipeline` 默认启用
   （`detectFingeringCandidates` 第 4 个参数，去倾斜→版面→检测→`DeskewMapping` 转回原图坐标），
   新增 `HomrUncircledFingerMatch`（带 note_id，按 note token 横向最近 ≤2.5×线距、纵向 ≤8×线距）
   与 `HomrRecognitionResult.uncircledFingers/uncircledFingerMatches`。自动识别结果不改。
3. App：`HomrProofreadingPage.uncircledFingerMatches` 透传；warnings 增加「未圈左手数字候选 N 个
   （0–4；出版谱常用作左手指法，仅作为候选）」。校对页选中音后逐候选显示「未圈 N 置信度%」：
   1–4 给「左N」按钮（走既有 `applyLeftHandFinger`，人工点选才写 `left_finger`，来源
   ORIGINAL_PRINT）；0 只显示「0 = 空弦（契约用 left_finger=null，不需要写入）」，不提供写入。
   计数行增加「未圈左手数字候选 N 个」。
4. CLI：新增 `omr-corpus digits --page … [--out] [--crop-dir] [--no-deskew] [--min-conf]`（与
   `fingering`/`pima` 同一约定，crop 文件名 `doc-id-fN-conf.png`）；`homr-kotlin --dump-fingerings`
   增加 `U` 行（candidate/match，末列 note_id）。

**验证**：

- `:core:omr:jvmTest` **203→213** 全绿：新增 `OmrUncircledFingerTest` 9 例（0–4 顺序检出、
  5–9 拒绝、圈内数字不在未圈通道重复、字母 p 拒绝、带点 1 按 i 拒绝、右下句点按反复记号拒绝、
  贴邻字形整组拒绝、挂接最近音符、超距不挂接）；`HomrFingeringCandidatesTest` 新增 1 例验证
  斜页（1.5°）去倾斜后检出数字并映射回原图。`:ios:app:jvmTest` **100→102** 全绿：
  `HomrOmrAdapterTest` 验证未圈数字透传/警告/带 note_id/不写入事件；`ProofreadingFlowTest`
  验证 1–4 采用为 left_finger（来源 ORIGINAL_PRINT、导出 `<fingering>1</fingering>` 往返、
  其余事件不变、不引入 ERROR），0 不可写入、休止符拒绝。`:tools:omr-corpus:test` 18 全绿。
  iOS/Android 编译通过。
- **138 页真实出版谱抽样**（与第 25/28 批同一批 `/tmp/fingering-survey/pages`，23 本 × 6 页）：
  **2858 个候选 / 109 页**（0:333、1:1007、2:439、3:332、4:747），逐页计数 1–114 个，检测
  约 120–140 ms/页（含整页空洞扫描与连通域）。doc12 p0030 66 个（该页两个真实指法组
  `0 1 3 4`、`1 2 4 1` 的 8 个数字全部检出且逐张目视正确，另有开头 2 等）；doc15 p0006
  114 个（已核对 4、1、2 等）；doc16 p0008 83 个、doc21 p0021 87 个目视与真实指法一致；
  低候选页抽查：doc04 p0009、doc08 p0034、doc19 p0018、doc19 p0031、doc20 p0042 的候选为真；
  doc01 p0084 8 个（放大核对其中 5 个）均为真实未圈指法。
  **已知误报/误判**：和弦名文字（doc03 p0031 的 `C9/ad`，9 的笔画被判 0）、页面小竖块
  （doc11 p0002）、粗体数字「28」中的 2（doc02 p0005）、方框内的反复/结尾数字
  （doc14 p0012，边框未纳入间距判断）、粗体实心字体的 4 被判 1（doc17 p0003）、印刷体 3 被判 4（doc06 p0042）、粗体 8 被判 4
  （doc20 p0010）；这些多在低候选页且可在校对页人工忽略。高候选页（有大量真实指法）未见成片误报。
- **真实 6 模型端到端**（CPU，`homr-kotlin --guitar-8vb --dump-fingerings`）：doc12 p0030
  U 候选 66 / 挂接 61（note_id 全部在重建的 246 个 note_id 内；L 14/8、R 17/17、S 3/3 与第 28
  批不变）；doc01 p0084 U 8/7（290 个 note_id 内）；doc16 p0001 U 37/37（333 个 note_id 内）；
  三页耗时 9.8 / 9.7 / 11.2 s。挂接失败的 5 个在 doc12 p0030、1 个在 doc01 p0084，均为横向
  距离超过 2.5×线距或没有音符 token 的位置。
- **限制**：只识别谱表外的未圈数字（两线之间不识别）；贴着符梁/符干/加线的数字未做擦除分离；
  手写体未覆盖；0 只作提示不写值；低候选页的误报见上；本批 UI 未在模拟器里逐屏运行（junit
  只覆盖数据层/导出）；真机耗时仍缺。**T-0507 仍 doing**。

### 6.14 GAPS 20 页真值评估与生成侧 note_id 错位修复（第 31 批）

**背景**：第 30 批留下了 GAPS 20 页的印刷指法真值（1–4 共 1924 个、0 共 253 个）。
本批给 `omr-corpus truth` 的 TSV 末尾加 `left_finger / right_finger / string_id` 三列
（真值与 OMR 结果同一口径），并新增 `tools/omr-corpus/gaps_fingering.py`：逐页重新导出真值
→ `homr-kotlin --guitar-8vb --dump-fingerings` → 把 OMR 输出的 MusicXML 再交给 `truth`
得到 note_id→(小节, 音高)，按 `compare.py` 的 (小节, 发声音高) 多重集贪心对齐后，
看真值有 1–4 指法的音是否被 U 通道挂上、值是否相等。脚本另统计空弦 0 的真值/候选/挂接
（契约 `left_finger` 只存 1–4，0 不作挂接正确性判定）。

**发现并修复的 bug（note_id 错位）**：第一次跑 g01 时 39 个真值指法只有 1 个挂对、25 个
「误挂」。排查发现 `HomrMusicXml` 生成 `HomrGeneratedNote.note_id` 时按 `m.items` 插入顺序
数 `seq`，而 `writePart` 写出 `<note>` 时按 voice 升序再按时间重排（`rebalance_voices`
把 `upper2` 等第二声部排到 voice 2），`MusicXmlScoreParser` 的 note_id 又是按文档里
`<note>` 出现顺序编号的——复声部小节两边会错位。g01 第 2 小节实测：token `upper2` 的
四分音符 F4 插入在前得 `n1-2-1`，但文档第一个 `<note>` 是 voice 1 的 16 分 F4；
解析后 `n1-2-2` 才是真值里带指法 2 的第一个 A5，而 U 挂接报的是生成侧的 `n1-2-3`。
第 26 批只校验 note_id 存在（两边数量相同，所以都「存在」），没发现指向了别的音。
**修法**：`HomrMusicXmlWriter` 新增 `writtenHomrNotes(measure)`（与写 XML 共用
`voices(measure)` 顺序），`HomrMusicXml` 的生成循环改按这个顺序编号。新单测
`HomrMusicXmlParityTest.generatedNoteIdsFollowWrittenNoteOrderInMultiVoiceMeasures`
（`upper2` 四分 + `upper` 十六分，断言 `n1-0-seq` 指向文档第 seq 个 `<note>` 的音高）。
修复后 g01：U 挂对 **1 → 24 / 39**；`--dump-tokens` 追加 `imageCoordinates` 与 note_id
两列（原 8 列不动），便于排查落点。同一边界还影响 `HomrOmrAdapter` 的音符 bbox 与
L/R/S/U 候选的 note_id：复声部小节此前都会指向同小节另一个音（不报错、只错位），
本批一并修正。

**20 页结果**（`/tmp/omr-gaps-fing/report`，页数据不进仓库）：

| 页 | 真值 1–4 | 真值音被对齐 | U 候选 | U match | 挂接 | 挂对 | 误挂 | 0 真值/候选/挂接 |
|---|---:|---:|---:|---:|---:|---:|---:|---|
| g01 | 39 | 39 | 32 | 27 | 24 | 24 | 3 | 0/0/0 |
| g02 | 85 | 82 | 74 | 70 | 36 | 33 | 20 | 15/10/10 |
| g03 | 36 | 35 | 19 | 19 | 17 | 15 | 0 | 0/0/0 |
| g04 | 74 | 74 | 51 | 50 | 30 | 25 | 13 | 3/3/3 |
| g05 | 46 | 46 | 36 | 34 | 23 | 19 | 7 | 3/3/3 |
| g06 | 98 | 98 | 60 | 58 | 35 | 27 | 7 | 0/0/0 |
| g07 | 207 | 201 | 185 | 167 | 95 | 81 | 37 | 34/30/28 |
| g08 | 151 | 150 | 106 | 105 | 69 | 60 | 23 | 16/9/9 |
| g09 | 48 | 48 | 31 | 31 | 26 | 25 | 3 | 0/0/0 |
| g10 | 320 | 317 | 327 | 315 | 172 | 135 | 105 | 85/76/74 |
| g11 | 65 | 65 | 67 | 62 | 40 | 37 | 19 | 21/19/16 |
| g12 | 110 | 109 | 74 | 72 | 52 | 48 | 7 | 0/0/0 |
| g13 | 106 | 106 | 83 | 79 | 30 | 21 | 30 | 20/16/16 |
| g14 | 68 | 68 | 59 | 57 | 30 | 27 | 23 | 14/12/11 |
| g15 | 136 | 131 | 81 | 80 | 50 | 43 | 14 | 0/0/0 |
| g16 | 55 | 55 | 60 | 57 | 27 | 23 | 26 | 28/21/21 |
| g17 | 71 | 69 | 42 | 40 | 21 | 14 | 9 | 11/7/7 |
| g18 | 103 | 103 | 62 | 61 | 39 | 30 | 5 | 0/0/0 |
| g19 | 27 | 27 | 34 | 30 | 17 | 14 | 11 | 3/3/3 |
| g20 | 79 | 79 | 58 | 56 | 50 | 49 | 1 | 0/0/0 |
| **合计** | **1924** | **1902** | **1541** | **1470** | **883** | **750** | **363** | **253/209/201** |

- **条件召回**（音符对齐且真值有 1–4 指法，U 挂上且值对）：**750/1902 = 39.4%**；
  总体召回 750/1924 = 39.0%。
- **附加精度**（按 U match 计，落在已对齐真值音上的值对率）：799/1463 = **54.6%**
  （值错 301、真值无 1–4 指法 363）。同一音多条挂接的冲突音 261 个（条件召回按该音
  首条 match 判，附加精度按每条 match 判）。
- **候选检出**（候选数 / 真值数）：1–4 为 1332/1924 = **69.2%**；
  0 为 209/253 = 82.6%。分指法：0 209（82.6%）、1 221（40.9%）、2 387（80.3%）、
  3 363（82.1%）、4 361（78.6%）——**数字 1 明显偏低**（大印刷体 1 似窄竖条，被尺寸/字形
  门限或上下文过滤挡掉），是下一步最明确的召回缺口。
- **已知失败模式**：
  1. **和弦里竖排的指法**：OSMD 把和弦各音的指法堆在谱表上方，音符本身 y 不同，
     而候选与音符的挂接按「横向最近、纵向 ≤8×线距」取；同一 x 的多个候选会都挂到
     最靠上的音（如 g10 第 4 小节 C♯5+A5 的 1 与 4 都挂到 A5），误挂 363 与冲突 261
     主要来自这里。需要按和弦分组 + 纵向顺序（音高顺序）分配，而不是各自独立取最近。
  2. **检测缺口**：谱表内/贴符干符梁的未圈数字仍不识别（第 29 批已知），加上数字 1 的
     召回低，候选总数只到真值的 69%。
  3. 0 真值 253 个、契约不能存 0（只提示），U 候选 209 / 挂接 201 仅作信息。
- **限制**：真值是 OSMD 渲染的清晰页（非扫描），指法挂接只按 (小节, 音高) 多重集对齐，
  同音高重复音可能错配；和弦竖排是当前主因需要后续专门处理。**T-0507 仍 doing**。

### 6.15 三处真实缺陷修复与 GAPS 20 页新基线（第 32 批）

第 31 批的基线（候选 1541、挂接 883、挂对 750、条件召回 39.4%）里，误挂与召回缺口大多
不是难点本身，而是三个可以定位到代码的错误；本批逐个修掉并加回归测试（ADR-019）。

**1）首行系统整行丢失（`LayoutDetector.groupLines`）**：g02/g10 等页的乐器名
"Steel Guitar" 正好与谱表中间那条线同一行，该行的暗像素段被文字接长出几百像素；
旧检查用「左右端与组内中位范围之差的绝对值 ≤ extentTolerancePitches×线距」，把这行
当成另一条短横线踢出组，5 条线被拆成 2+1+2 三个碎片（`fragments_dropped`）丢掉。结果
`detectPageLayout` 在 g10 只找到 10/11 个系统、g02 只找到 4/5 个，首行系统的指法候选
（g10 32 个、g02 19 个）整批消失。改为**只挡明显更短的线**（左端不右于中位左端+容差、
右端不左于中位右端−容差），更长照收。新测试
`LayoutDetectorTest.lineExtendedByInstrumentLabelStaysInStaff`。

**2）和弦竖排指法全部挂到最高音（`HomrFingerMatcher`）**：OSMD 把同一时刻（可跨声部）
多个音的指法竖叠在最高音上方，纵向顺序与音符音高一致。旧 U 挂接逐个候选按
「横向最近、再纵向最近」取音符，同一列候选的横向距离几乎相同，于是全部挂到最上面的音。
新增 `HomrGeneratedNote.start`（小节内 divisions），`HomrFingerMatcher` 按
(part, measure, start) 分组，组内候选与音符都按 y 从高到低配对；候选多于音符时多余的
保持未挂接；谱表下方候选退回旧最近规则。新测试 `HomrFingerMatchingTest`（8 例）。
配套地，评测脚本现在也从三个角度校验：g02 m8 四音和弦 2/1/3/4 从「全挂 D5」变为
一一对应；同一音多条挂接的冲突音 261 → 5。

**3）数字 1 召回只有 49%（`OmrUncircledFingerConfig.minHeightPitches`）**：`GAPS`/OSMD
渲染页数字高 20 px、线距 20 px（恰好 1.0 倍线距），旧下限 1.05 把 20 px 高的字形整类
挡掉；「1」恰好 20 px 高。用真实字形探针确认：`OmrCircleDigits.classifyGlyph` 对它给出
`1 = 0.61–0.81`，字母分类 null，笔画深度 1.07–1.28，都通过，只是高度门限误伤。下限改为
**0.9 线距**。新测试 `OmrUncircledFingerTest.acceptsDigitOnlyOnePitchTall`。

**20 页新基线**（`/tmp/omr-gaps-fing/report`；页数据不入库）：

| 指标 | 第 31 批 | 第 32 批 |
|---|---:|---:|
| U 候选 | 1541 | **2135** |
| U match | 1470 | **2017** |
| 挂接 | 883 | **1550** |
| 挂对 | 750 | **1456** |
| 条件召回（1–4 真值、音符对齐、值对） | 39.4% | **76.6%**（1456/1902） |
| 总体召回 | 39.0% | **75.7%**（1456/1924） |
| 附加精度（含空弦 0） | 54.6% | **82.7%**（1658/2006） |
| 1–4 真值音上的附加精度 | — | **93.9%**（1459/1554） |
| 冲突音（同一音多条挂接） | 261 | **5** |
| 首行系统（g02/g10 等） | 缺失 | **完整** |

分指法候选检出率（候选/真值）：0 250/253=**98.8%**、1 521/541=**96.3%**、
2 464/482=**96.3%**、3 454/442=**102.7%**（多检 12）、4 446/459=**97.2%**；
数字 1 不再是瓶颈。挂接率 1550/1902 = **81.5%**。

**评测口径更新（`gaps_fingering.py`）**：新增 `read_xml_fingers()`（按 MusicXmlParser 的
note_id 规则解析真值 XML，包含 0），把 0 空弦的挂接也判对错：真值空弦 0 音上值=0
199 个、值≠0 15 个；「误挂」重新定义为真值该音**没有任何指法**（1–4 或 0）的挂接 238 个；
其余未对齐 OMR 音 11 个。契约仍只存 1–4，0 只作提示不写入。

**已知限制**：漏检部分数字时仍按顶部对齐（本批后已很少）；圈号/弦号（L/S）与右手 pima（R）
仍是旧的逐候选最近规则；真实扫描件与手写体准确率未测。**T-0507 仍 doing**。

### 6.16 倚音小字号指法、全通道和弦顺序挂接与右手 pima 首次评估（第 33 批）

**1）倚音指法跟着小音符缩小到 0.85 倍线距（`minHeightPitches` 0.9 → 0.8）**：GAPS
g15/g17 的倚音（`<grace slash="yes">`）指法跟小音符一起缩小，实测字形 12×17 px、线距
20 px（0.85 倍），旧下限 0.9（18 px）整类挡掉；g15 候选只有 107/136。下限改为 **0.8**：
g15 候选 107→118、g17 75→81。副作用：g08/g18/g12 等页 17 px 的**小节号**（带角括号、
在系统左端）也被收进来（候选 +11 个），它们多数挂不到音符（20 页 U 误挂 238→243、
冲突音 5→10）。真实出版谱指法 1.3–1.5 倍、拍号/谱号数字更大，0.8 仍高于小符头/休止符
碎片（约 0.7 倍）。
**已知限制**：g15 还有 18 个数字被 `neighborMaxGapPitches`（1.2 倍线距）的相邻字形过滤
拒掉——密集 16 分音符的指法横向间隔只有约 1 倍线距。临时关掉相邻过滤 g15 能到 133/136，
但 20 页多出约 300 个速度记号/小节号/页码候选（多为「1」「0」），故本批不动它；与谱线
粘连的谱表内数字仍需先分离谱线。诊断用 `omr-corpus digits --min-height <倍线距> [--no-neighbor]`。

**2）和弦竖排挂接推广到 L/S/R 三个通道**：`HomrFingerMatcher` 新增通用入口
`match(List<HomrFingerPoint>, notes)`，圈号左手 1–4（L）、圈号弦号 5–6（S）、右手
p/i/m/a（R）与未圈 0–4（U）共用同一套 (part, 小节, start) 分组 + 组内按 y 从上到下配对。
旧的 R 规则「横向最近（dx ≤ 2.5 线距）再纵向最近（dy ≤ 8 线距）」在 g07 的 16 分音符
跑动里整列漏挂：右手字母排在指法/符梁上方 8–12 倍线距，旧纵向门限只给 8 倍；通用入口
的堆叠门限是 13 倍线距。同一和弦多个字母/圈号也按纵向顺序一一配对。L/S 在 GAPS 没有
真值（`<string>` 只在 P2 TAB 声部、左手指法渲染成未圈数字），本批只验证候选与测试不回归；
真实出版谱的圈号/弦号挂接数未逐页复核。

**3）右手 p/i/m/a 通道首次纳入真值评估**（`gaps_fingering.py` 新增
`pima_words_by_note_id`、`parse_pima_dump`、`evaluate_pima`）：GAPS 页面上可见的右手
字母是 `<words>p/i/m/a</words>`（`<pluck>` 页面不渲染、不计），按 direction 在
measure 内的拍位归属该时刻最高音（旋律音）；`<words>` 单字母 `p` 与力度记号在 MusicXML
文本里无法区分，本语料的 79 个单字母经拍位/音符对齐后全部是 pima（无需额外消歧）。
限制：同一时刻多个 direction 叠排、`<offset>`、跨声部归属未建模（20 页实测都是每拍一个
单字母）；R 的 31 个误挂里 16 个来自 g06/g11/g12/g13/g19 这些无 pima 页面上的字母误检
（文字/力度/标题），属于检测器误报而不是挂接规则。

| 指标（GAPS 20 页） | 第 32 批 | 第 33 批 |
|---|---:|---:|
| U 候选 / U match | 2135 / 2017 | **2164 / 2042** |
| U 挂接 / 挂对 | 1550 / 1456 | **1564 / 1465** |
| U 条件召回（1456……/1902） | 76.6% | **77.0%**（1465/1902） |
| U 总体召回 / 1924 | 75.7% | **76.1%**（1465/1924） |
| U 附加精度（含空弦 0） | 82.7%（1658/2006） | 82.3%（1671/2030） |
| 1–4 真值音上的附加精度 | 93.9%（1459/1554） | 93.6%（1473/1573） |
| 冲突音（同音多条挂接） | 5 | 10 |
| U 候选按值 | {0:250,1:521,2:464,3:454,4:446} | {0:250,1:531,2:472,3:459,4:452} |
| R 候选 / R match | 86 / 73 | 86 / **81** |
| R 挂接 / 挂对 | 42 / 39 | **50 / 45** |
| R 条件召回（/78） | 50.0% | **57.7%**（45/78） |
| R 总体召回（/79） | 49.4% | **57.0%**（45/79） |
| R 附加精度（/68、/81） | 55.9%（38/68） | 55.6%（45/81） |

真值按值（0–4）：253 / 541 / 482 / 442 / 459（1–4 共 1924）。逐页变化最大的是 g15
（候选 107→118、挂对 80→88、挂接 84→93），g06 挂对 85→86、g17 挂对 54→55、g08 挂对
114→113。R 的旧值用同一真值、旧规则重算；g07 挂对由 31 提到 39（60 个可见字母里，
仍有一部分是 OMR 音符 token 的 x 偏移 2.5 线距以上、不在匹配横向门限内）。

**测试**：`:core:omr:jvmTest` 224→**225**（新增
`HomrFingerMatchingTest.genericPointsMatchRightHandLettersFarAboveTheChord`）；
`:tools:omr-corpus:test` 19、`:ios:app:jvmTest` 102 全绿；`:core:omr:compileKotlinIosArm64`
通过。**T-0507 仍 doing**：g15 密集指法的相邻字形过滤、谱表内/贴谱线数字、R 的字母
误检（文字/力度）与手写体、真机耗时未解决/未测。

### 6.17 相邻字形过滤的上下文：密集指法按音符列放行、右手文字按同排字形拒绝（第 34 批）

第 33 批留下的两个上下文缺口都在「字形本身没错、错在邻字」：

1. 未圈数字 U 的相邻字形过滤（`neighborMaxGapPitches` 1.2 倍线距）本意是拒绝多位小节号、
   罗马数字与页码，但 GAPS g15 的密集十六分音符指法横向间隔只有 0.3–1 倍线距，被整组拒掉
   （g15 真值 136、候选 118）。直接关掉过滤会多出约 300 个速度/小节号候选，所以必须按
   位置区分：**真指法直接排在音符列上方**，小节号在系统/小节线左侧、速度与表情文字虽然
   横跨音符列上方，但相邻字形不是数字。
2. 右手字母 R 把速度/表情文字里的 a/i/m/p 当成指法（g06「Andante mosso / con expresion /
   Brillante」5 个、g11 3 个、g12 2 个、g13 2 个、g19 4 个，共 16 个误挂 = R 误挂的 31 个中
   的 16 个）。真指法字母要么单独一个，要么与和弦多个字母竖排；词语里的字母是同一排紧挨
   着的，横向间隙通常 <0.4 倍线距。

**U 放行规则**（`OmrUncircledFingerConfig` 新增 4 项 + `OmrUncircledFingerDetector.detect`
新增可选参数 `noteColumns: List<OmrFingerNoteColumn>`，默认空即保持第 33 批行为）：

- 新增 `OmrFingerNoteColumn(x, y)`；`HomrPipeline` 先用识别出的音符 token 中心（原图坐标）
  构造音符列，`OmrUncircledFingerDetector.detectForReading` 直接用 notehead 中心；去倾斜页在
  `detectFingeringCandidates` 里用 `DeskewMapping.toDetection` 把音符列转到检测图坐标。
- 一个紧邻字形组只在同时满足以下条件时按真指法放行，否则仍整组拒绝：
  1. 相邻字形**全都能**按 5×7 多字体数字模板分成 0–4（`isDigitLike`，置信度 ≥
     `minDigitConfidence` 0.45）——速度/表情文字里的字母大多分类不成数字；
  2. 候选自身数字置信度 ≥ `neighborNoteColumnMinDigitConfidence`（**0.60**；文字误分类多为
     0.47–0.55，真密集指法实测 ≥0.60）；
  3. 存在一个音符列：横向偏差 ≤ `neighborNoteColumnMaxOffsetPitches`（**0.8** 线距），纵向
     偏差在 `neighborNoteColumnMinVerticalPitches`（**2.0** 线距）到
     `neighborNoteColumnMaxVerticalPitches`（**14** 线距）之间——小节号印在小节线正上方、
     与首个音符近乎同高（GAPS 实测 0.85–1.9 倍线距），会被纵向下限挡住。
- `neighborMaxGapPitches` 仍为 1.2；`neighborNoteColumnMaxOffsetPitches ≤ 0` 可完全关闭例外。

**R 过滤**（`OmrRightHandFingeringConfig` 新增 `rejectAdjacentGlyphs=true`、
`neighborMaxGapPitches=0.8`、`neighborMinHeightRatio=0.55`、`neighborMaxHeightRatio=1.8`、
`neighborMinVerticalOverlap=0.5`）：在字形分类前，若同排另一个字号相近（高度比 0.55–1.8）、
纵向重叠 ≥ 较矮者一半的字形与它水平间隙 ≤ 0.8 倍线距，就按词语字母拒绝。竖排的右手字母
纵向不重叠，不会误伤。圈内字母（`circled=true`）走单独的空洞通道，不受此过滤影响。

**GAPS 20 页结果**（工作目录 `/tmp/omr-gaps-fing-b34c`，页数据不入库；U 与 R 同一次运行）：

| 指标 | 第 33 批 | 第 34 批 |
|---|---:|---:|
| U 候选 / U match | 2164 / 2042 | **2192 / 2066** |
| U 挂接 / 挂对 | 1564 / 1465 | **1581 / 1477** |
| U 条件召回（/1902） | 77.0% | **77.7%**（1477/1902） |
| U 总体召回（/1924） | 76.1% | **76.8%**（1477/1924） |
| U 附加精度（含空弦 0，/2030 → /2054） | 82.3% | 81.9%（1683/2054） |
| 1–4 真值音上的附加精度 | 93.6%（1473/1573） | 93.4%（1485/1590） |
| 误挂 / 值错 / 冲突音 | 243 / 100 / 10 | 250 / 105 / 10 |
| R 候选 / R match | 86 / 81 | **63 / 60** |
| R 挂接 / 挂对 / 值错 | 50 / 45 / 5 | 50 / 45 / 5 |
| R 误挂 | 31 | **10** |
| R 附加精度（/81 → /60） | 55.6% | **75.0%**（45/60） |
| R 条件召回（/78） | 57.7% | 57.7%（未变） |

- **U 逐页**：g15 挂对 88→**94**（候选 118→128、挂接 93→102）；g04 42→45；g08 113→115；
  g20 65→66；其余页不变（g06 经两轮收紧后回到 86）。误挂 +7、值错 +5 主要来自新增真指法
  挂到**错误的和弦音**（同一时刻某层数字缺失时，竖排配对整体上移；这是第 32 批已记录的配对
  局限，不是新回归）。剩余仍被过滤的密集指法在 g15 等页约 8–18 个。
- **R 逐页**：移除的 23 个候选里 21 个是误挂（g06 5、g11 3、g12 2、g13 2、g19 4、g07 7、g01 1），
  另 2 个是未挂接文字候选；45 个挂对与 5 个值错一个没少，召回不变、误挂只剩 10 个（g07 7、
  g09 2、g01 1，多为力度/孤立字母而非词语）。**右手字母召回仍是短板**（g07 60 个真值字母
  只有 31 个挂对），下一步需查加线/符梁旁漏检与字母顺序。
- **已知限制**：U 的例外仍可能让个别高置信度的小节号（如小节线右侧两位数字、恰好与音符列
  对齐）通过；`neighborNoteColumnMinVerticalPitches` 2.0 倍线距按 GAPS/OSMD 标定，真实出版谱
  的指法位置若更贴近符头需复核；谱表内/贴谱线数字、手写体、真机耗时仍未解决/未测；
  力度 p 与右手 p 仍无法区分（R 的 10 个残留误挂）。**T-0507 仍 doing**。

**测试**：`:core:omr:jvmTest` 225→**228**（新增
`OmrUncircledFingerTest.keepsAdjacentDigitsDirectlyAboveNoteColumns`、
`rejectsDigitNextToANonDigitGlyphEvenAboveNoteColumn` 与
`OmrRightHandFingeringTest.rejectsLettersThatArePartOfAnAdjacentWord`）；
`:tools:omr-corpus:test` 19、`:ios:app:jvmTest` 102 全绿；`:core:omr:compileKotlinIosArm64`
通过。

### 6.18 音符 token 位置用检测到的符头中心校正；版面切分两处修复（第 35 批）

第 34 批结尾的两个短板（U 密集指法、R 召回）本批都从上源头查：
**音符 token 的 x/y 来自解码器 attention，个别 token 会偏几十像素**；homr 参考实现也一样
（它的 MusicXML 不写这些坐标，所以没人受影响）。本项目的指法挂接、邻字过滤（音符列）
都依赖它们，偏差会让指法挂到相邻音甚至相邻小节：GAPS g07 第 2 小节末的右手 i 被挂到
第 3 小节首音；42 个音符里 8 个 x 偏 45–145 px（约 2–7 倍线距）。

**音符位置校正**（`core/omr/homr/HomrNoteheadAlignment.kt`，新字段
`HomrEncodedSymbol.noteheadCenter`，不修改 `coordinates`/`imageCoordinates` 与 MusicXML 的
`imgpos` 注释）：

- 符头检测（`HomrNoteDetection.addNotesToStaffs`）已给出每个符头中心与线间位置
  `HomrNote.position`。同一五线谱上 `position` 与音名全音阶步数 `d` 之差是常数（由谱号决定：
  G2 为 `position = d - 29`，其他谱号在 `CLEF_OFFSETS` 里按同法列出；八度后缀不影响）。
- `parseStaffImage` 在识别完音符后按 token 顺序走：沿 `clef_*` token 维护当前谱号（本谱表
  没有谱号时用上一谱表继承的，`parseStaffs` 按 voice 记录），对每个音符 token 取同
  `position` 的未用符头里 x 最近的；优先只用 x 不小于「上一个已配符头」的候选（同和弦/
  同音的多个符头 x 相同），多声部错位时退回不限 x；配不上的保持原坐标。
- **两声部同度共用一个符头**（GAPS g01 实测：两个 E3 token 只有 1 个符头）：同 position、
  同 x（1.0 倍线距内）的已用符头由第二个 token **复用**，不再消耗下一个同音高符头
  （否则第二个 token 会拿走下一小节的同名音，整串 note_id 错位）。两个同度音 y/x 完全
  相同时，`HomrFingerMatcher` 组内按 y、x 后再按 note_id 序号升序配对（与写入顺序一致），
  否则候选会落到低音声部（g01 有 18 个这样的候选）。
- `HomrPipeline` 的 `fingerNotes`（U/R/L/S 共用）与 U 的音符列上下文都改用
  `noteheadCenter ?: imageCoordinates`。`--dump-tokens` 末尾新增两列符头中心供排查。

**版面切分两处修复**（GAPS g07/g11/g19 有整行谱表被判成 UNKNOWN，整行指法/字母都跳过）：

1. `extentMaxLengthRatio=2.0`（新）：谱表上方符梁的某些行也是候选线（宽 15%–23% 页宽），
   单线条组 `pitch=gap` 让全宽顶线（2122 px）并进 334 px 宽的符梁组，符梁组被丢、顶线被
   带走，5 线谱剩 4 线。新线比组内中位宽度长超过 2 倍即另起一组（乐器名接长约 1.2 倍
   不受影响）。
2. `maxGroupingLines=12`（新）：分组阶段先多收几行，再按 `splitOutlierGaps` 拆离群线；
   旧的 6 行截断会让先混进来的符梁行把真正的第 5 条谱线挤到下一组（g19：符梁 + 5 线凑满
   6 条，底线丢失）。

GAPS 20 页版面：`UNKNOWN` 系统 3→0（g07/g11/g19 全恢复 5 线 NOTATION）。138 页真实出版谱
抽样（`/tmp/fingering-survey/pages`，去倾斜后）基线→本批：无 UNKNOWN 页 81→93、UNKNOWN
系统 54→52；逐系统 NOTATION 净增：TAB→NOTATION 25、UNKNOWN→NOTATION 18（+43），
NOTATION→UNKNOWN 15、NOTATION→TAB 6（−21）。后两项是已知代价（个别页面分组边界变化），
下一批若继续动版面要逐页核对；指法检测只取 NOTATION 系统。

**GAPS 20 页结果**（`/tmp/omr-gaps-fing-b35f`）：

| 指标 | 第 34 批 | 第 35 批 |
|---|---:|---:|
| U 候选 / match | 2192 / 2066 | **2208 / 2113** |
| U 挂接 / 挂对 | 1581 / 1477 | **1611 / 1525** |
| U 条件召回（/1902） | 77.7% | **80.2%**（1525/1902） |
| U 总体召回（/1924） | 76.8% | **79.3%** |
| U 附加精度（含 0，/2054→/1835） | 81.9% | **95.2%**（1747/1835） |
| 1–4 音上精度 | 93.4% | **94.6%**（1529/1616） |
| 误挂 / 值错 / 冲突音 | 250 / 105 / 10 | **266 / 87 / 6** |
| 空弦 0 挂对 / 错 | 198 / 16 | **218 / 1** |
| R 候选 / match / 挂接 | 63 / 60 / 50 | **75 / 72 / 68** |
| R 挂对 / 值错 / 误挂 | 45 / 5 / 10 | **66 / 2 / 3** |
| R 条件召回（/78） | 57.7% | **84.6%**（66/78） |
| R 总体召回（/79） | 57.0% | **83.5%** |
| R 附加精度（/81→/68） | 75.0% | **97.1%** |

- **R 是本批最大收益**：g07 31→51（候选 45→57，恢复对 UNKNOWN 系统的检测）、g09 11→12，
  误挂 10→3（g07 7→2、g09 2→0、g01 1→1）。剩余 2 个值错 i↔m、3 个误挂是 g07 的力度/孤立字母。
- **U 逐页**：g10 228→287、g07 136→157、g14 52→63、g16 41→51、g13 78→86、g09 40→48、
  g02 67→72、g11 59→60、g01 37→38；下降：g06 86→66、g20 66→52、g18 89→79、g12 92→84、
  g03 33→25、g04 45→40、g19 24→19、g05 40→36、g15 94→91。净 +48。
- **残留下降的原因（已知）**：符头的 `position` 是像素按 0.5 线距取整，个别符头跨过半步
  边界会差 1（g06 实测 E3 符头 `position=-7`、按谱号应为 -6；本批曾放宽 ±1 但会让 attention
  x 偏 6 倍线距的正位符头被相邻音抢走，净收益为负，已撤回）。下一步可在 `HomrNote` 里保存
  连续 position 值，只对「跨半步边界」的符头放宽 ±1；另有多声部 x 交错时 token 顺序非
  单调的长串错位。U 误挂 250→266、精度 1–4 93.4%→94.6%（值错 105→87、空弦 0 错 16→1）。
- 测试：`:core:omr:jvmTest` 228→**238**（新增 `HomrNoteheadAlignmentTest` 8 个、
  `HomrFingerMatchingTest.identicalUnisonNotesBreakTieByWrittenNoteOrder`、
  `LayoutDetectorTest.shortBeamAboveStaffDoesNotStealTheTopStaffLine`）；
  `:tools:omr-corpus:test` 19、`:ios:app:jvmTest` 102、`:core:omr:compileKotlinIosArm64` 全绿；
  4 个 ONNX 对照测试的模型选择排除 `_fp16.onnx`（homr 包同时含 fp16/fp32，`listFiles()` 顺序
  不保证命中 fp32）。
- 限制：本批未动 U 的相邻字形阈值与 L/S 通道；低音/多声部音符的 `noteheadCenter` 仍可能
  配错；真实扫描/拍照页、手写体、真机耗时未测；真实 138 页只验了版面，未重跑指法全量。
  **T-0507 仍 doing**。见 ADR-022。

### 6.19 版面候选线重复行合并、组内短符梁剔除与连续符头位置实验（第 36 批）

**先试后撤：符头连续 position 只对跨半步边界的符头放宽 ±1。**

- 实现：`HomrNote` 增加 `continuousPosition`（`HomrStaffPoint.findContinuousPositionInUnitSizes`
  不取整），`HomrNoteheadAlignment` 在精确位置没有可用符头时才接受
  `|continuousPosition - target| <= 1.0` 的符头（边界候选取前缀位置偏差罚分、x 次之；
  精确位置仍先试，顺序与同度复用保持）。`HomrNote` 的现有字段与输出不变。
- 结果（GAPS 20 页，`/tmp/omr-gaps-fing-b36a-full`）：U match 2113→2106、挂接 1611→1605、
  挂对 1525→**1516**（条件召回 80.2%→79.7%、总体 79.3%→78.8%），附加精度（含 0）
  83.2%→83.0%（1–4 音上 94.6%→94.4%）、值错 87→90、误挂 266 不变、空弦 0 挂对 218→217。
  ±1.5 对 7 个受影响页复测与 ±1.0 基本相同（g06 66 不变、g10 287→277、g16 51→49），
  没有回收价值。**全部撤回**（`HomrNote` 未新增字段，`HomrNoteheadAlignment` 保持第 35 批
  的精确 position 匹配）。
- 结论：第 35 批逐页下降的根因不是「符头取整跨半步」，而是版面把个别系统拆坏后
  音符列/候选位置整体错位；继续放宽会把真正属于相邻音级的符头抢给错 token。

**版面三处修改**（`LayoutDetector` / `LayoutConfig`）：

1. **重复行合并**（`mergeDuplicateLines`，分组前）：一条谱线被行扫描拆成上下两行时
   （如全宽 y=469 与 3 px 下方的右侧短行 y=472），两行都过候选线阈值却不连续。相邻候选线
   间距 ≤ 前后相邻间距较小者 × 0.35 时视为同一谱线的重复行：**保留较宽那条**的 y 与左右
   范围、厚度相加。`ref` 取前后两侧间距的较小值，避免组末尾两线后面是系统间大空白时被
   误并（合成页 5 线谱曾被并成 4 线）。
2. **组内剔短符梁**（`dropGrosslyShortLines`，分组与 `splitOutlierGaps` 之后）：宽度小于
   组内中位宽度 × `minLineWidthRatio`（默认 0.5）的线去掉。符梁与谱线贴得近
   （间距 ≤ 1.5 倍线距）时离群间隔拆不开它，组内会多出第 6 条线、5 线谱被判成 TAB。
3. 保留第 35 批的 `extentMaxLengthRatio=2.0` 与 `maxGroupingLines=12`（试过删掉宽度比：
   138 页 NOTATION 763 比本方案 761 多 2，但 doc10-p0067 由 7 系统掉到 4、doc12-p0003 由 6
   掉到 5，不稳定）。

**验证**（同一脚本重测第 35 批与第 36 批，138 页真实出版谱去倾斜抽样
`/tmp/fingering-survey/pages`，`omr-corpus layout`；第 35 批基线在本批重测为
「无 UNKNOWN 页 99、UNKNOWN 系统 52」，与 §6.18 当时记录的 81→93 口径不同，以本批
可复现的重测值为准）：

| 指标 | 第 35 批（本批统一重测） | 第 36 批 |
|---|---:|---:|
| NOTATION 系统 | 735 | **761**（+26） |
| TAB 系统 | 35 | **33** |
| UNKNOWN 系统 | 52 | **43**（−9） |
| 无 UNKNOWN 系统的页 | 99 | **103** |
| 系统总数 | 822 | 837 |

- **没有任何一页的 NOTATION 系统数下降。** 净增页示例：doc02-p0030 4→6（UNKNOWN 4→2）、
  doc07-p0097 4→6（UNKNOWN 1→0）、doc16-p0015 6→8（UNKNOWN 1→0）、doc22-p0031 6→8
  （UNKNOWN 1→0）、doc04-p0009 3→5、doc06-p0011 1→2、doc16-p0035 7→9、doc17-p0010 4→5。
- **仍变差的页（如实保留）**：doc03-p0001 TAB 4→5；doc04-p0004 UNKNOWN 1→2；
  doc04-p0009 3/0/0 → 5/0/1（NOTATION +2 但 UNKNOWN +1）；doc06-p0158 TAB 1→0、UNKNOWN 0→1；
  doc17-p0040 UNKNOWN 0→2；doc20-p0074 UNKNOWN 0→1。
- GAPS 20 页版面：110 个 NOTATION、0 TAB、0 UNKNOWN，与基线相同；`HomrPipeline` 的
  `skipTabSystems` 默认 false，音符识别不走 `LayoutDetector`，指法检测的版面依赖此批重评。
- U/R 指法通道（`gaps_fingering.py`，新代码重跑）：与第 35 批完全一致——U 候选 2208、match 2113、挂接 1611、挂对 1525（条件召回 80.2%），R 挂对 66（条件召回 84.6%），版面改动未影响 GAPS 指法通道。
- 测试：`:core:omr:jvmTest` 238→**239**（新增 `LayoutDetectorTest.splitTopStaffLineRowIsMergedBeforeGrouping`）、
  `:tools:omr-corpus:test` 19、`:ios:app:jvmTest` 102、`:core:omr:compileKotlinIosArm64` 全绿。
- 新调试入口：`omr-corpus layout --page <png> --dump-lines` 打印未分组的候选线
  `y thickness left right`（`LayoutDetector.dumpDetectedLines`，只读诊断）。
- 限制：138 页只验版面统计、未重跑整页识别；UNKNOWN 减少对音符准确率的实际影响未测；
  真实扫描页指法未重跑；谱表内数字、手写体、真机耗时仍未测。**T-0507 仍 doing**。见 ADR-023。

### 6.20 onset 组内按符头 x 拆音符列（第 39 批，2026-12-15）

第 37 批（多声部同度保留，`omr-unison.md`）与第 38 批（真实老扫描真值页边界审计，
`omr-public-real.md`）没有改指法挂接。本批先把评测基线用当前代码重跑，再改
`HomrFingerMatcher` 的分组。

**问题：解码器标错 onset 时，孤立音抢走整列数字。** GAPS g04 第 1 小节 onset=0 的组里，
除了 x≈1118–1148 的 D6/F#5/B4 三音和弦，还混进一个 x≈964、实际属于前一列的 B5（OMR 把它
标进了下一小节 onset=0）。旧规则按 `(part, 小节, start)` 分组后把四个音按 y 竖排，叠排的
三个数字于是配给了这个孤立音和两个和弦音；同组真正的和弦音和相邻列跟着错位。g15 有更多
同类情况。这不是数字检测漏检（候选 2208 已覆盖真值 1924 的 1–4 标记加 255 个 0），而是
**挂接分组**的问题。

**做法**（`HomrFingerMatcher.match` 新增 `columnTolerancePx`，默认 0 保持旧行为）：

1. 仍先按 `(part, 小节, start)` 组成 onset 组；
2. `columnTolerancePx > 0` 时在**每个 onset 组内**按检测到的符头 x 排序，相邻 x 差超过容差
   就拆成新列（只拆本组，不与其他 onset 组比较）；
3. 候选仍在「组最高音上方」的带内选列，列内按 y 从上到下与音符一一配对；谱表下方的回退
   规则不变；
4. **只拆不并**：不同 onset 组即使 x 很近也不合并；
5. `HomrPipeline` 用整页 `fingeringLayout.systems` 的中位线距 × 0.75 作为容差（系统线距
   缺失时回退 12 px），L/S/R/U 四个通道共用同一分组。

**验证**（`tools/omr-corpus/gaps_fingering.py`，GAPS 20 页，当前代码重跑；
`/tmp/omr-gaps-fing-b39` 为基线、`/tmp/omr-gaps-fing-b39x` 为本批）：

| 指标 | 基线（旧分组） | 本批（拆列） |
|---|---:|---:|
| U 候选 | 2208 | 2208 |
| U match | 2113 | **2071** |
| 挂接（真值有指法的音中至少一条 match） | 1610 | 1602 |
| 挂对（每个真值音只看首条 match） | 1524 | **1536**（+12） |
| 误挂（真值无任何指法的音上的 match） | 267 | **243**（−24） |
| 条件召回（/1907） | 79.9% | **80.5%** |
| 总体召回（/1924） | 79.2% | **79.8%** |
| 附加精度（含空弦 0，按 match 计） | 1746/2101 = 83.1% | **1749/2061 = 84.9%** |
| 1–4 音上附加精度 | 1528/1615 = 94.6% | **1539/1606 = 95.8%** |
| 值错 / 冲突音 | 87 / 6 | **67 / 4** |
| 空弦 0 挂对 / 错 | 218 / 1 | 210 / 2 |

- 逐页挂对（基线→本批）：g04 40→**48**、g15 91→**105**、g17 55→57、g06 66→67、
  g07 157→158、g12 84→85、g20 52→53、g03 25→26；下降：g05 36→33、g10 288→285、
  g13 86→83、g08 116→114、g01 38→37、g02 70→69、g11 60→59、g14 63→62、g16 51→50、
  g18 79→78。净 +12。
- 右手 R 通道：候选 75、match 72 不变，挂接 68→**69**、挂对 66→**67**、误挂 3 不变，
  条件召回 83.5%→**84.8%**。L/S 在 GAPS 没有真值，未评估。
- 阈值对比（同脚本，改变每组的拆列容差，单位线距）：0.25→1533、0.4→1534、0.5→1537、
  0.6→1536、0.75→1536、1.0→1534、1.25→1534（挂对）；0.5–1.0 的挂接总数同为 2070。
  取 0.75：对二度错位符头留余量，结果与 0.5–1.0 持平。
- **不合并不同 onset 组的原因**：整页按 x 聚类（拆+并）为挂对 1532 / 误挂 249 / 挂接 2086，
  只合并为 1526 / 275 / 2130，都不如只拆的 1536 / 243 / 2070；跨 onset、跨声部的音恰好
  x 接近时合并会把候选带到另一声部。
- 测试：`HomrFingerMatchingTest` 新增 3 个用例（孤立音不抢叠排数字；`columnTolerancePx=0`
  保持旧分组；只拆不并），`:core:omr:jvmTest` 241→**244** 全绿，
  `:tools:omr-corpus:test` 19、`:ios:app:jvmTest` 102、`:android:androidApp:assembleDebug`
  通过。
- 工具修复：`gaps_fingering.py` 的 `corpus.g*` glob 原先会收进 `g01_teaser.png` 等预览图，
  再去找不存在的 `normalized/g01_teaser.xml` 而失败；现在只匹配 `g\d{2}`，页面集合不变。
- 限制：拆列依赖检测到的符头 x；符头对齐（第 35 批）本身配错时仍会挂错。只拆不并意味着
  解码器把同一和弦拆成两个 onset 时不会合并到一列。真实出版谱 138 页未重跑指法全量；
  谱表内/贴符干符梁的数字、手写体、真机耗时仍未解决。**T-0507 保持 doing**。见 ADR-026。

### 6.21 符头校正的 attention 偏移上限（第 40 批，2026-12-15）

**问题。** 第 35 批的符头位置校正（`HomrNoteheadAlignment`）用「同 position 的最近未用符头」
替换解码器 attention，但没有距离上限。GAPS 20 页实测（正确挂指的已对齐音，按 `omr-corpus`
`--dump-tokens` 的 `imageCoordinates` 与 `noteheadCenter`）：attention→符头 x 偏移中位 9 px、
p95 139 px（约 7 个线距，线距约 20 px）；但某个音高在本小节只有一个可见符头、另一个 token
已占用时，回退分支会取「下一个同 position 的未用符头」——往往是下一小节甚至下一系统的音符，
偏移 400–1692 px。错误中心又喂给第 39 批的按 x 拆列：同度/和弦被拆错列、指法挂到别的时值，
甚至抢走下一小节的候选（g01 m10 的 B3 抢走 m11 的符头、g02 m1 的八分 F3 跳到下一小节、
g04/g06/g08/g18/g20 的整列错位）。真值 1–4 指法里 305 个未挂接的多数与错误中心同组。

**做法。** `HomrNoteheadAlignment` 新增 `MAX_ATTENTION_OFFSET_PITCHES = 8.0`：两轮候选
（x 单调优先与不限 x 回退）都跳过 |dx|/|dy| 超过 8×线距的符头；找不到就返回无中心，
上游退回解码器的 `imageCoordinates`（指法挂接、去倾斜音符列、bbox 都用它）。
阈值依据：正确挂指的实测 p95≈7 线距，8 线距≈160 px 留余量；用同参数挂接器离线扫描
20 页挂对（`/tmp/b40-match-sim.py`，候选/音符取自同一批 dump/token）：
无上限 1536、20 线距 1592、16 1607、14 1605、12 1603、10 1600、**8 1612**、7.5 1608、
7 1607、6 1596；8.0 最好。离线模拟不含数字检测的上下文列（本批实际还改了候选列，
见下），只用于选阈值。

**验证**（`tools/omr-corpus/gaps_fingering.py`，GAPS 20 页；基线为第 39 批代码提交
`1602e0d` 重跑 `/tmp/omr-gaps-fing-b39x`，本批 `/tmp/omr-gaps-fing-b40`）：

| 指标 | 基线（第 39 批） | 本批（第 40 批） |
|---|---:|---:|
| U 候选 | 2208 | 2209 |
| U match | 2071 | **2140** |
| 挂接（真值有指法的音中至少一条 match） | 1602 | **1692** |
| 挂对（每个真值音只看首条 match） | 1536 | **1650**（+114） |
| 误挂（真值无任何指法的音上的 match） | 243 | **208**（−35） |
| 条件召回（/1907） | 80.5% | **86.5%** |
| 总体召回（/1924） | 79.8% | **85.8%** |
| 附加精度（含空弦 0，按 match 计） | 1749/2061 = 84.9% | **1876/2130 = 88.1%** |
| 1–4 音上附加精度 | 1539/1606 = 95.8% | **1653/1697 = 97.4%** |
| 值错 / 冲突音 | 67 / 4 | **44 / 5** |
| 空弦 0 挂对 / 错 | 210 / 2 | **223 / 2** |

- 逐页挂对（基线→本批）：g02 69→74、g03 26→30、g04 48→62、g05 33→35、g06 67→87、
  g07 158→167、g08 114→121、g12 85→93、g16 50→52、g17 57→60、g18 78→91、g19 19→26、
  g20 53→76；下降：g10 285→284、g14 62→61、g15 105→104；其余 7 页不变。净 +114。
- 右手 R 通道：候选 75、match 72 不变，挂接 69、挂对 67→**68**、误挂 3→**2**、
  值错 2→1（m→i 消失，余 1 个 m→i）。L/S 在 GAPS 无真值，未评估。
- 版面/音符数字：OMR 4810 音、4777 对齐音不变；`counts` 与第 39 批一致。
- 测试：`HomrNoteheadAlignmentTest` 新增
  `noteheadFarBeyondTheAttentionOffsetIsNotStolenFromAnotherMeasure`（9 个用例，原
  `monotonicOrder...` 的 attention 偏移示例从 9.4 线距改为 7.7 线距，落在上限内）；
  `:core:omr:jvmTest` 244→**245**、`:tools:omr-corpus:test` 19、`:ios:app:jvmTest` 103、
  `:android:androidApp:assembleDebug` 全绿。
- 已知限制：8 线距的上限仍是启发式（不同缩放/裁切页线距不同，统一按线距换算）；
  未挂接仍剩 215 个（第 39 批为 305），离线排查（同参数挂接器）显示多数是候选在附近
  但被配到同列的其他音（同音高重复音、漏检数字导致竖排配对错位），其余是附近无候选的
  检测遗漏；值错 44 个主要来自竖排缺层与候选配错。真实出版谱 138 页指法全量未重跑（本批只跑 GAPS 20 页清晰渲染页），
  手写体、真机耗时仍未解决。**T-0507 保持 doing**。见 ADR-027。

### 6.22 真实出版谱 138 页四通道抽样重跑与可复现脚本（第 41 批，2026-12-15）

第 25–40 批改了指法检测与版面（第 25 批贴符干字母、第 28 批圈内弦号 5–6、第 29 批未圈数字
0–4、第 32/33 批数字字号门限 0.9→0.8、第 34 批文字/音符列上下文过滤、第 35/36 批版面
修复），但 138 页真实出版谱的四通道候选计数最后一次完整统计还是第 29 批，而且当时的抽样
只有 /tmp 里的临时 shell 循环，仓库里没有可复现入口。本批做两件事：固化脚本、重跑计数。

**工具**：新增 `tools/omr-corpus/fingering_survey.py`。对每个页面依次跑
`omr-corpus fingering --out --strings-out`、`pima --out`、`digits --out`，把逐页 TSV 存到
`<out>/{circled,strings,pima,digits}/`，并汇总 `all_*.tsv`、`summary.json`、`summary.md`；
支持 `--skip-run`（复用已有 TSV 只重算汇总）与 `--workers N`。检测耗时从 CLI 的
`-> N candidates in T ms` 里解析（**不含** JVM 启动/读图/去倾斜/版面；脚本另记每页墙钟时间），
`strings` 不单独计时（与 `fingering` 同一次检测）。

**语料**：同一批 23 本出版吉他谱、每本 6 个有音符页，共 138 页 / 300 dpi（页面有版权，
只在 `/tmp/fingering-survey/pages`，不进仓库）。基线是第 24/28 批记录的圈号 1–4 268（67 页）
与弦号 5–6 90（37 页）、第 25 批记录的右手 pima 1204→1205（85 页）、第 29 批记录的未圈
0–4 2858（109 页）。

**结果**（`/tmp/fing-survey-b41-r`，`--workers 4` 全量重跑；与串行跑的 `/tmp/fing-survey-b41`
四通道计数一致）：

| 通道 | 第 28/29 批记录 | 本批 | 变化 | 本批取值分布 |
|---|---:|---:|---:|---|
| 圈号 1–4 | 268 / 67 页 | **266 / 66 页** | −2 | 1:25、2:53、3:75、4:113 |
| 圈内弦号 5–6 | 90 / 37 页 | **91 / 38 页** | +1 | 5:53、6:38 |
| 右手 p/i/m/a | 1204（后 1205）/ 85 页 | **797 / 40 页** | −407 | a:174、i:295、m:214、p:114 |
| 未圈 0–4 | 2858 / 109 页 | **3331 / 116 页** | +473 | 0:365、1:1159、2:506、3:363、4:938 |

检测耗时（138 页，检测本身，不含 JVM/读图/去倾斜/版面）：圈号中位 97.5 ms、均值 102.5、
最大 215；右手 pima 中位 312.5、均值 311.3、最大 533；未圈数字中位 197.5、均值 206.6、
最大 463。每页三条命令的墙钟均值分别约 0.65 s（fingering，含 strings）／0.84 s（pima）／
0.75 s（digits）——大头是每次子命令一个 JVM 的启动/读图/版面，不是检测本身。

**变化解释（逐项核对）**：

- **圈号 1–4：−2**。逐页 diff 只有两页：`doc01-p0011` 1→0、`doc07-p0097` 9→8，其余 136 页
  一致。这两页的版面在第 35/36 批后修复了：`doc01-p0011` 旧版面 0 个系统、现在 9 个 NOTATION；
  `doc07-p0097` 旧版面 4 NOTATION + 1 UNKNOWN、现在 6 个 NOTATION。新版面下这两个洞第一次
  落到真实系统上，开始受 `pitchDiameterMax=2.8` 校验：旧候选直径约 58 px / 线距 12.8 = 4.6、
  67 px / 21 = 3.2，均超过 2.8 而被拒绝；旧版系统为 null 时该比例校验被跳过。按尺寸看拒绝
  是合理的（正常圈号约 1.5–2.8 倍线距），但**未逐张目视确认**这两个大圆原本是不是指法。
- **圈内弦号 5–6：+1**。第 28 批的逐页 strings TSV 当时没有保存到可对比的位置，只按总数
  记 +1（38 页中 37 页有 5/6 候选、53×⑤+37×⑥→53×⑤+38×⑥）。
- **右手 p/i/m/a：−407**（1204/1205→797，有候选页 85→40）。这是第 34 批「同排紧邻字形
  过滤」生效后的第一次 138 页重跑：旧计数是过滤前的，GAPS 20 页上该过滤让 R 候选 86→63、
  精度 55.6%→75.0%（挂对 45 不变）。抽了 5 个减少最多的页面（`doc14-p0205` 22→0、
  `doc14-p0128` 20→0、`doc19-p0004` 34→5、`doc05-p0007` 8→0 等）的被删候选坐标放大目视：
  是 `misterioso`、`a tempo`、`Fine`、`(Op. 21`、`pp` 这类文字/力度记号里的字母，不是指法。
  逐页 diff：68 页减少、6 页增加、46 页从有变 0。没有真值，**不能量化这次过滤在 138 页上
  删掉了多少真指法**；但抽样目视的 5 页都是文字，至少不是整类误删。本批给 `pima` 子命令加了
  `--no-neighbor`（与 `digits` 的调试开关对齐）；三页只关该过滤重跑：`doc14-p0205` 0→22、
  `doc19-p0004` 5→34、`doc05-p0007` 0→8，与旧计数逐个相同——−407 全部来自第 34 批的紧邻
  字形过滤，不是其他变化。
- **未圈 0–4：+473**（2858→3331，有候选页 109→116）。主要来自第 33 批 `minHeightPitches`
  0.9→0.8（倚音 0.85 倍线距的指法字进入候选，同时 17 px 小节号也进入候选）以及第 35/36 批
  版面修复。注意：这个子命令走的是 `OmrUncircledFingerDetector.detect(image, layout)`，
  **不含**识别管线里 `detectForReading` 的音符列上下文过滤（第 34 批）；138 页数字是
  「独立检测器」口径，GAPS 20 页的有上下文过滤口径是第 40 批记录的 U 候选 2209。

**本批试过但撤回的两条同度改动**（避免后续重复尝试）：

1. `HomrNoteheadAlignment` 把两声部同度复用符头容差 1.0→1.5 线距，并改成「已用符头只在
   不比未用符头远时才复用」：GAPS 20 页挂对 1650→1649（g01 +1、g04 +1，g07/g10 等 −3）。
   原因是把**相邻不同时刻**的同音高音符（g10 m17 的 8 分 + 16 分 C#4，x 距 1.3 线距）也
   当成同度复用了前一个符头、把指法挤到别的音上。
2. `HomrFingerMatcher` 在拆列时让「同 onset 同音高的两个音」永不拆列（上限 2.5 线距）：
   挂对 1650→1643。g01 m10 的 16 分/二分 B3 修好了，但 g20 每小节的两声部同度里，真值
   指法在 y 更低（排序在后）的声部，合并成列后按 y 配对把数字挂到了没有指法的那个声部
   （g20 单页 −8）。结论：同度声部仅凭几何分不出该挂哪一个，需要更多信息（如音符 x 与
   指法数字 x 的对应或时值），本批不做。

**限制**：四通道都只有候选计数、没有逐页真值；138 页是 23 本书各 6 页的抽样，不是全量；
页面/TSV 不入仓库；`digits` 口径不含音符列上下文；`pima` 过滤的真实召回损失未知。
测试：本批未改 Kotlin 主代码，沿用 `:core:omr:jvmTest` 245、`:tools:omr-corpus:test` 19、
`:ios:app:jvmTest` 103；新脚本在 2 页自测与 138 页全量（`--workers 4`）上跑通。
**T-0507 保持 doing**（剩余外部依赖：真机耗时、单页修正 ≤3 分钟需真人、homr 权重/训练数据
对外分发法务确认）。

### 6.23 符头连续位置：仅取整边界附近的符头接受 ±1 位置（第 42 批，2026-12-15）

**问题**：`HomrNote.position` 由 `2*(y.size - bestIdx) + round(2*distance/averageUnitSize) - 1` 取整得到，
单位是半线距。符头中心恰好落在两个音高位置的中间时（连续的 `2*distance/averageUnitSize` 是 .5），
几像素的检测噪声就能让它取整到相邻位置。第 35 批的 `HomrNoteheadAlignment` 只接受 `position` 完全相等，
这类符头就被判为不存在、退回解码器 `imageCoordinates`；第 36 批试过对**所有**符头放宽 ±1
（GAPS 20 页挂对 1525→1516，已撤回），会把相邻音高的符头错配给别的 token。

**做法**：
- `HomrNote` 新增 `continuousPosition`（未取整，单位同 `position`；缺省等于 `position`，手工构造不做边界判断）；
  `positionAmbiguous = |continuousPosition - position| >= 0.35`，即离取整边界（±0.5）不足 0.15 个半线距。
- `HomrStaffPoint.findContinuousPositionInUnitSizes`（`HomrNoteDetection` 调）与取整版用同一最近谱线与
  `averageUnitSize`，只是不 round。
- `HomrNoteheadAlignment.acceptsPosition`：精确相等照旧；只有 `positionAmbiguous` 的符头才接受 ±1，
  三处候选筛选（同度复用、x 单调、不限 x 回退）统一使用。

**GAPS 20 页**（同一脚本/同一基线第 40 批；U 通道）：候选 2209 不变，挂接 **1692→1707**（+15），
挂对 **1650→1677**（+27），误挂 208→206，条件召回 **86.5%→87.9%**、总体召回 **85.8%→87.2%**。
逐页：上升 8 页（g10 +8、g07 +7、g13 +6、g08 +5、g05 +3、g17 +2、g18 +2、g04 +1），
下降 3 页（g12 −5、g03 −1、g06 −1），持平 9 页；净 +27。
阈值扫描（`POSITION_AMBIGUITY_MARGIN`）：0.25→挂对 1671、0.35→1677、0.45→1671；取 0.35。

**测试**：`HomrNoteheadAlignmentTest` 新增 3 例（4.45→position 4 接受 position 5；5.45→position 5
接受 position 4；4.10 精确匹配，不接受 position 5）；`:core:omr:jvmTest` 245→248、`:ios:app:jvmTest`、
`:tools:omr-corpus:test`、G0 A6 通过。

**限制**：只处理位置取整边界，不解决多声部 x 交错与同度声部归属；真实出版谱指法未重跑。
T-0507 仍 doing。
