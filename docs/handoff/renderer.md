# 渲染层（T-0305 / ADR-002 落地）：`:ui` 模块、契约接线、实测数据

> 交接对象：**A4**（`android/`、`ios/`、`ohos/` 外壳接线）、**T-0301**（纵向避让）、
> **T-0306**（视觉回归）。
> 落盘：2026-12-14。所有数字都是本机实测，命令在 §7；「未做」的地方一律写「未做」。
> 前置阅读：[`render-spike.md`](render-spike.md)（为什么自研、Skia 成本模型）、
> [`layout-skeleton.md`](layout-skeleton.md)（`Glyph` 坐标约定：**左上角 + 文本 height = 字号**）。

---

## 0. 一句话结论

渲染层已经是**产品代码**：`contracts.Renderer` 有了真实实现，跑在 Compose Multiplatform
（桌面 + iOS 同一份 Skiko 后端），只读 `SystemLayout`、不算任何横向坐标；
真实乐谱（黄金集 Sor Op.60 No.1）从 **MusicXML → Score → LinearTimeline → Layout → Render**
全链路出一整页，**整页绘制 0.55–0.96 ms / 137 字形**（spike 基线 7.04 ms / 1440 字形，
折合每字形 5.4 µs vs 4.9 µs，**没有退化**）。

**但谱面本身还不好看**，而且发现了一个不属于渲染层的真问题：

| 问题 | 归属 | 状态 |
|---|---|---|
| 音符整体比记谱低一个八度（`clef-octave-change=-1` 的吉他谱） | **A2 解析器 / A3 排版** 交界面 | 未修，证据见 §6.1，本卡不敢越界改 `core/` |
| 六线谱品位数字/圈号与相邻弦线的数字重叠 | T-0301 纵向避让 | 未做（排版层已知缺口） |
| 没有符干/符桁/连音线弧/临时记号/反复记号 | 排版层尚未产出这些 glyph | 未做 |
| Android 目标、iOS 应用外壳 | A4 | 未做（渲染层已留好平台缝，见 §2.3） |

---

## 1. 交付

| 产物 | 位置 |
|---|---|
| `:ui` 模块（Renderer 实现 + 看谱组件 + 字体） | `ui/src/` |
| `:ui:preview` 全链路预览程序（桌面窗口 + 离屏出图 + 实测） | `ui/preview/src/jvmMain/` |
| 契约符合性测试（15 条，jvm 实跑；iOS 同源） | `ui/src/commonTest/kotlin/com/guitarscore/ui/render/RendererContractTest.kt` |
| 整页截图（iPad Pro 13" 设备像素 2064×2752） | [`assets/render-page-1.png`](assets/render-page-1.png) |
| 演奏模式截图（线距 2.88 mm，一行四小节） | [`assets/render-performance-page-1.png`](assets/render-performance-page-1.png) |
| 字形探针（谱号/符头/休止符/圈号/数字/pima 并排） | [`assets/glyph-probe.png`](assets/glyph-probe.png) |
| Bravura.otf（OFL-1.1，872 KB） | `ui/src/commonMain/resources/Bravura.otf` |

截图是**离屏渲染**出的（同一 `SystemRenderer`/`RenderRules`/`SkiaMusicFont`，
只是图元落到 skia 栅格 Canvas 而不是 Compose 画布）。原因见 §6.4：这台机器
`screencapture` 返回全黑（无屏幕录制权限），窗口只能自证「进程起得来、无异常」。

---

## 2. 模块结构

```
ui/                                   ← :ui，KMP + Compose Multiplatform
  build.gradle.kts                    jvm() / iosArm64 / iosSimulatorArm64；ohos 跟随 ohos.enabled
  src/commonMain/kotlin/com/guitarscore/ui/
    render/RenderRules.kt             绘制层全部阈值（线粗、字号尺度、圈号、颜色）
    render/RenderTarget.kt            绘制原语接口 + MusicFont 度量接口 + 降级度量
    render/Smufl.kt                   SMuFL 码位与语义→字形映射
    render/SystemGeometry.kt          从字形反推 space/谱线位置（不写死 1.50 mm）
    render/SystemPainter.kt           逐字形落笔（唯一读 Glyph 的地方）
    render/ScoreRenderer.kt           Renderer 契约实现（withTarget 帧作用域 + currentTransform）
    render/MusicFontBytes.kt          平台缝：读随包 Bravura
  src/skikoMain/kotlin/com/guitarscore/ui/
    ScorePageView.kt                  @Composable 看谱组件（Canvas 宿主，给出 Transform）
    render/SkiaMusicFont.kt           Skia 直连字体度量 + 文字绘制（逐字形定位）
    render/DrawScopeRenderTarget.kt   窗口内后端（Compose DrawScope）
    render/SkiaRenderTarget.kt        离屏后端（skia 栅格 Canvas，用于出图/导出）
  src/jvmMain/...  MusicFontBytes.jvm.kt     classpath 读 Bravura（-Dguitarscore.bravura 可覆盖）
  src/iosMain/...  MusicFontBytes.ios.kt     NSBundle 读 Bravura.otf
  src/commonTest/  Fakes.kt（记录式后端 + 假字体 + 合成 system）
                   RendererContractTest.kt（15 条断言）

ui/preview/                           ← :ui:preview，开发用可执行程序（不是业务模块）
  build.gradle.kts                    jvm only + compose.desktop.application
  src/jvmMain/.../Main.kt             全链路 + 窗口 + 离屏出图 + 实测 + 字体探针
  src/jvmMain/.../DemoFingering.kt    预览用演示指法（明确标注：不是求解器，见 §6.2）
```

### 2.1 为什么不在 `core/` 里

`core/` 九模块对平台零依赖（F-05 / 三条切线），而 `Renderer` 是九个接口里**唯一**
允许直接调平台绘图 API 的（`contracts/idl/Renderer.md` §1）。渲染放 `core/` 会直接
让 `checkCoreDependencies` 变红（它会拦 `org.jetbrains.compose`/`androidx` 这类组）。
所以渲染放 core 之上的展示层，`core/layout` 继续只产出纯数据。

### 2.2 依赖方向（有意收得很紧）

```
:ui        → :contracts（Renderer / LayoutResult / SystemLayout / Glyph / Transform）
           → :core:layout（LayoutResult 实现、LayoutRules）
           → compose.runtime / foundation / ui（Apache-2.0）+ skiko
           ✗ 不依赖 :core:semantic、:core:musicxml
```

**不给 `:ui` 依赖 `:core:semantic` 不是洁癖，是让 F-04 在类型层面无法违反**：
渲染层拿不到 `LinearTimeline`，就没有「按时间比例算 x」的数据可用。全链路
（MusicXML/时间轴/指法演示）只在 `:ui:preview` 里，那个模块是可执行程序，不进产品包。

> 如果后续要在产品里做「导出 PDF / 缩略图」，把 `:ui:preview` 里的离屏出图搬到
> 一个 `:ui-export` 之类的小模块即可；`:ui` 本身不需要新增依赖。

### 2.3 平台缝（Android / iOS 外壳接线点）

`Renderer` 契约本来就是「唯一允许平台相关」的接口，所以平台缝只有三处：

| 缝 | 现在的实现 | Android / iOS 外壳要做什么 |
|---|---|---|
| `loadMusicFontBytes()` | jvm：classpath `/Bravura.otf`；iOS：`NSBundle` | Android：asset 或 res/raw；iOS：**必须把 Bravura.otf 拷进 `.app`**（KMP 的 `commonMain/resources` 不会自动进 iOS 包） |
| `SkiaMusicFont` | skiko（桌面 + iOS 共用） | Android 的 Compose 后端是 `android.graphics`，不是 skiko：需要补一个 `androidMain` 的 `MusicFont`/`RenderTarget` 实现（工作量和 §4 的绘制规则无关，规则不用改） |
| `DrawScopeRenderTarget` | Compose `DrawScope` | 同上；Compose 的 DrawScope 在 Android 上是另一套原生画布 |

**iOS 硬要求（spike 实测会崩）**：`Info.plist` 必须有

```xml
<key>CADisableMinimumFrameDurationOnPhone</key>
<true/>
```

不加这条，CMP 的 iOS 应用在 iOS 15+ 上会因为帧时长上限直接崩；它同时就是
**120 Hz ProMotion 开关**（spike §3 踩坑记录）。本轮没有 iOS 应用外壳
（仓库里还没有 `ios/` 目录），所以这条只落到文档；A4 建外壳时必须带上。

---

## 3. 怎么接契约

### 3.1 `draw(sys, xform)`：只画不算坐标

`SystemPainter` 是唯一读 `Glyph` 的地方，横向位置**只**来自 `glyph.x / glyph.width`：

| 字形 kind | 横向来源 | 纵向来源 | 落笔规则 |
|---|---|---|---|
| `staff_line` / `string_line` | `glyph.x` .. `x+width` | `glyph.y + height/2` | 线宽 = `max(height×scale, min_stroke)` |
| `barline` | `glyph.x`，宽 = `width` | `glyph.y`，高 = `height` | 填充矩形 |
| `clef` | 墨迹左缘对齐 `glyph.x` | 基线 = 从下往上第 2 条谱线 | SMuFL G 谱号，em = 4 space |
| `notehead` | **墨迹中心 = 字形盒中心** | 同上 | SMuFL `U+E0A4`，em = 4 space |
| `rest` | 墨迹中心 = 盒中心 | 同上 | SMuFL `U+E4E5` |
| `fret_number` | 中心 = 盒中心（按 advance 居中） | 用 capHeight 居中到弦线 | 字号 = `glyph.height`；弦线在数字背后断开 |
| `left_finger` | 中心 = 盒中心 | 同上 | **矢量圆环 + SMuFL fingering 数字**（§4.3） |
| `right_finger` | 中心 = 盒中心 | capHeight 居中 | 正文字体 p/i/m/a，字号 = `glyph.height` |
| 其余 kind | — | — | 跳过并记账（`RenderStats.unknown_kinds`），不猜、不抛 |

「space 是多少」不是写死的常量：`SystemGeometry` 从同一 system 的 `staff_line` /
`string_line` 字形反推（相邻谱线间距 = 1 space；六线谱弦距 = 2 space 折算）。
换线距（1.50 → 2.88 mm）渲染层一行都不用改。

### 3.2 `currentTransform()`：回传给批注层

每次 `draw` 记住 `xform`；没画过返回单位变换 `Transform(1,1,0,0)`。测试
`annotation_anchor_using_current_transform_matches_drawing` 断言：用
`event_x × currentTransform()` 算出的批注锚点与渲染层落笔位置差 `≤1e-9`（契约要求 ≤1 px）。

### 3.3 一个必要的实现选择：`withTarget {}`

契约签名 `draw(sys, xform)` 里没有画布参数（平台无关），所以后端由宿主每帧绑定：

```kotlin
renderer.withTarget(target) { page.systems.forEach { renderer.draw(it, xform) } }
```

没绑定就 `draw` 会**立刻抛异常**（不是静默画空白）。后端只在帧作用域内存在，
不跨帧持有绘制状态。

### 3.4 契约测试（15 条，`commonTest`）

对应 `contracts/test/RendererConformanceTest.kt` 的五条，加本实现特有守护：

| 断言 | 钉住什么 |
|---|---|
| `notehead_centers_are_exactly_system_event_x` | 符头中心逐项 `== event_x`（容差 1e-12） |
| `text_glyph_centers_are_exactly_system_event_x` | 品位数字、圈号中心同样等于 `event_x` |
| `x_is_independent_of_event_indices_and_durations` | 事件序号改成 `[999,3,41]`，所有落笔坐标逐字段不变 → 没有第二套坐标 |
| `five_line_and_tab_paths_share_the_same_x` | 五线谱与六线谱对同一事件同一个 x（差 <0.5 px） |
| `current_transform_is_unit_before_first_draw_and_echoes_after` | 契约 §2 的 `currentTransform` 语义 |
| `annotation_anchor_using_current_transform_matches_drawing` | 批注锚点 ≤1 px |
| `scale_is_applied_to_positions_sizes_and_strokes` | 缩放只经 `Transform`，字号/笔宽同步 |
| `draw_does_not_mutate_system_layout` | 前后逐字段相等，字形对象仍是同一实例 |
| `clef_baseline_sits_on_second_line_from_bottom` | 谱号落在 G 线、em = 4 space |
| `fret_number_uses_glyph_height_as_font_size_and_cuts_the_string_line` | 字号 = `glyph.height`；弦线断口盖住数字 |
| `left_finger_uses_smufl_fingering_not_circled_digits` | 不用 U+2460；圆环半径 = 盒半宽 − 线宽/2 |
| `unknown_glyph_kinds_are_skipped_and_counted_not_thrown` | 未知 kind 不崩 |
| `missing_music_font_degrades_to_geometry_without_tofu` | 字体缺失时符头画椭圆、圈号降级为普通数字、**不往 MUSIC 面塞码位** |
| `empty_system_draws_nothing_and_does_not_crash` | 空 system |
| `draw_outside_with_target_fails_loudly` | 未绑定后端立刻报错 |

**结构面的那条**（「不许 import 布局/时间轴」）不是测试，是构建结构：
`:ui` 的依赖里没有 `:core:semantic`，编译期就拿不到 `LinearTimeline`。

---

## 4. 三个 spike 坑怎么落地的

### 4.1 120 Hz / `CADisableMinimumFrameDurationOnPhone`

见 §2.3。**这条本轮只落文档**：没有 iOS 外壳可改（`ios/` 还不存在）。
spike 的结论不变：不加 → 崩；加了 → ProMotion 120 Hz 才可用。
渲染侧的准备已经做了：`DrawScopeRenderTarget` 每帧零分配，字体对象按 (face, em) 缓存。

### 4.2 SMuFL 两套缩放尺度

实测（`--font-probe`，em = 100 px，像素是真判据，见 §5 表）：

| 字形 | 墨迹/em | 用途 | 采用字号 |
|---|---|---|---|
| G 谱号 `U+E050` | 1.76 em 高 | 谱表级 | **em = 4 × space**（SMuFL 约定） |
| 黑符头 `U+E0A4` | 1.18 × 1.00 **space** | 谱表级 | em = 4 × space |
| 四分休止符 `U+E4E5` | 0.75 em 高 | 谱表级 | em = 4 × space |
| fingering `U+E881` | 0.37 em 高 | 文字级 | em = `Glyph.height`（排版的 1.30 space） |
| 数字 `5`（正文） | 0.71 em 高（cap） | 文字级 | em = `Glyph.height` |
| pima `i`（正文） | 0.72 em 高（cap） | 文字级 | em = `Glyph.height` |

结论和 spike 一致：**谱表级符号 1 em = 4 space，文字级符号的 em 来自排版给的
`glyph.height`**。混用会把圈号画大 3 倍（spike 第一版的锅）。渲染层不另设字号常量：
`RenderRules.music_em_spaces = 4.0` 只对谱表级生效，文字级一律读 `glyph.height`。

### 4.3 「圈号」：U+E881 其实是斜体数字，圈是自己画的

spike 的结论是「用 Bravura `U+E881`，不要 U+2460」。本轮把它验到底，**发现了半句不对**：

![字形探针](assets/glyph-probe.png)

- `U+E881`、`U+E883` 在 Bravura 里是**斜体数字**（上图第 4、5 个），不是圈号；
  墨迹只有 0.37 em 高；
- `U+2460` 那套 Unicode 圈号在 Helvetica 里 `glyphId = 0`（.notdef → 豆腐块），
  **这条 spike 的判断是对的，继续禁用**（测试里有一条专门禁它）；
- SMuFL 没有「圈号数字」块。所以「圈号」只能**合成**：渲染层画一个矢量圆环
  （`RenderTarget.strokeCircle`）+ 圈内数字（SMuFL fingering 码位）。
  好处顺带两个：任何正文字体下都不会退化成豆腐块；圆环粗细/直径是规则字段，可调。

`RenderRules.finger_ring = true`、`finger_ring_stroke_spaces = 0.055`、
`finger_ring_digit_em_ratio = 0.78`（数字比圆环小一圈，数字墨迹中心对齐盒中心）。

### 4.4 顺带修掉的一个「看起来对但其实错」的度量口径

第一版用 `Font.measureText` 做居中，实测 G 谱号在该口径下是 **1.86 em** 高、
符头盒比真实墨迹大 30%；按它居中会把符头整体挪 1.5 逻辑 px。改成
`Font.getPath(glyphId).bounds`（轮廓紧包围盒）后与像素扫描一致（§5 表：
`inkBounds` 与像素差 1–2 px，全是抗锯齿）。多字符（"10" 这种两位品位）按
逐字符 advance 累加取并集。

---

## 5. 实测：一帧耗时与字体度量

环境：macOS 27.0.1 / arm64 / OpenJDK 21.0.2，**离屏栅格 2064×2752 设备像素（2× 逻辑）**，
线距 1.50 mm，预热 3 次后 30 次取中位数（只计 `draw`，不含 PNG 编码）：

| 场景 | 实测 | 备注 |
|---|---|---|
| **整页（2 行 / 137 字形 / 32 音）** | **0.55–0.96 ms**（中位 0.57） | 黄金集 Sor Op.60 No.1，16 小节 |
| **单行**（契约预算 ≤4 ms） | **0.20–0.52 ms** | 2 行页里最慢一行 |
| 演奏模式一页（1 行 / 75 字形，2.88 mm） | 0.83 ms | 线距 ×1.92，字形更大但笔画数不变 |
| 链路：解析 → 展开 → 排版 | 43–54 ms → 3 ms → 8–9 ms | 解析是 MusicXML 冷启动，与渲染无关 |

**和 spike 基线比（不同负载，按每字形归一）**：

| | spike T-0005 | 本卡（真实数据） |
|---|---|---|
| 单页耗时 | 7.04 ms | 0.57 ms |
| 音符 / 字形 | 480 / 1440 | 32 / 137 |
| **每字形** | **4.9 µs** | **5.4 µs**（+10%） |
| 文字字形占比 | 50% | 62%（含 21 个圈号圆环） |

结论：**没有退化**。每字形贵 10% 的原因是可解释的——文字类字形占比更高，而且
左手标记现在多了一个圆环图元（每个 1 次描边调用）。spike 结论「文字占整页成本约一半」
在真实数据上仍然成立，也仍然是第一优化点。

字体度量（`--font-probe`，em = 100 px；「像素墨迹」是画到白底后扫描非白像素得到的，
与 `inkBounds()` 相差 1–2 px，全是抗锯齿）：

| 字形 | 像素墨迹 | `inkBounds` | 基线以上 | 基线以下 |
|---|---|---|---|---|
| G 谱号 | 69 × 177 | 67.1 × 175.6 | 111 | 65 |
| 黑符头 | 31 × 27 | 29.5 × 25.0 | 14 | 12 |
| 四分休止符 | 29 × 76 | 26.9 × 74.8 | 38 | 37 |
| fingering 1 | 26 × 38 | 24.6 × 37.2 | 38 | −1 |
| 数字 5 | 50 × 72 | 48.1 × 70.5 | 70 | 1 |
| pima i | 10 × 73 | 8.9 × 71.7 | 73 | −1 |

---

## 6. 已知缺口（以及它会怎么坏）

### 6.1 【重要】整页音符比记谱写低一个八度 —— 不在渲染层

实测证据（`--debug-glyphs`，system 0，单位逻辑 px）：

- 谱线：`y = 70.2 … 101.4`（1 space = 7.8），第一个音 `notehead` 盒中心 = **136.5**
- 136.5 = `staff_bottom + 4.5 space` → 对应 **C3**
- 若按 MusicXML 的书写音高 **C4**（文件里 `<octave>4</octave>`），应当是
  `staff_bottom + 1 space` = **109.2**；差 27.3 px = **3.5 space = 一个八度**

根因链（两个模块各一半）：

1. `core/musicxml/MusicXmlParser.kt:2145`：`pitch_name = midi?.let { PitchCodec.nameOf(it) }`
   —— `pitch_name` 是**发声音高**的名字，不是书写拼写（这份谱的谱号带
   `<clef-octave-change>-1</clef-octave-change>`，发声音高 = 书写 − 12）；
2. `core/layout/GlyphFactory.kt` 的 `VerticalMapper.staffY` 优先用
   `diatonicIndexOf(event.source.pitch_name)` —— 于是按发声音高定位。

渲染层是**忠实**的：画出的 y 就是排版给的 y（`draw_does_not_mutate_system_layout`
与 `event_x` 那组断言都在管这件事）。修法在两处之一，都需要 A0/A2/A3 裁决：

- 解析器：`Event.pitch_name` 填**书写**拼写（发声音高已有 `pitch_midi`）；
- 或排版：`staffY` 用书写的 `step/octave`（若 `Event` 有这两个字段），并把
  `clef-octave-change` 只作用于听音/指法，不作用于谱面位置。

**影响面**：黄金集五首全部用 `clef-octave-change=-1`，所以现在每一页都会低一个八度。
视觉上不是「渲染坏了」，是「音画位置错了」，但看起来一样刺眼。

### 6.2 预览里的品位数字/pima 来自演示指法，不是求解器

`GlyphFactory` 的 `fret_number` / `left_finger` / `right_finger` **只从指法取数据**
（`LayoutEvent.string_id` 优先读 `FingeringAssignment`，回退 `Event` 字段；黄金集
MusicXML 里没有 `<technical><string>/<fret>`，两处都空）。而 A1 的 `FingeringSolver`
实现还没落地（`core/fingering` 目前只有候选枚举、手型、代价这些构件）。

不造一份指法，六线谱就全是空的，「品位数字/圈号/pima 画得对不对」在截图里根本看不见。
所以 `:ui:preview` 里有 `DemoFingering`：从 1 弦往 6 弦找第一个 0..12 品内能按到的弦，
开放把位优先，左手按品位取指、右手 p/i/m/a 轮转。**它只保证字形通路跑满，不保证可弹、
不管换把/横按**。`algo_version = "preview-demo-fingering/1 (NOT the solver)"`。
A1 的求解器接上后，删掉这个文件、把 `DemoFingering.build(timeline)` 换成真实结果即可。

### 6.3 纵向避让没做（T-0301），渲染层能看见

圈号和 pima 的位置完全由排版给的包围盒决定：左手标记在弦线上方 1.25 space、
右手在下方 1.25 space，而弦距只有 2 space → **相邻弦的圈号会和上位弦的品位数字重叠**。
截图里能直接看到几处（演奏模式那张更明显）。这正是 `layout-skeleton.md` §7 第 1 条，
渲染层不修——**y 的分配是排版层的职责**，渲染层去挪就是第二套坐标。

### 6.4 窗口截图拿不到

`:ui:preview:run` 能开窗（进程存活、无异常、`DrawScope` 后端正常出图），但这台机器
`screencapture -x` 返回**全黑**（无屏幕录制权限/无活动显示），所以存证图用离屏渲染。
离屏走 `SkiaRenderTarget`（`org.jetbrains.skia.Surface`），窗口走 `DrawScopeRenderTarget`，
两者实现**同一个 `RenderTarget` 接口**、共用同一套 `SystemPainter`/`RenderRules`/字体，
图元一一对应（`drawLine/drawRect/drawCircle/drawString`）。

顺带一个坑（也是为什么离屏不用 Compose 的 `ImageBitmap`）：纯命令行进程里直接构造
Compose `ImageBitmap(w,h)` 会抛
`No Compose UI graphics implementation is registered` —— `PlatformGraphicsRegistry`
要等 Compose 运行时初始化。离屏出图因此走 skia 栅格 Canvas。

### 6.5 排版层还没产出的字形

符干、符桁、连音线弧、临时记号、调号/拍号宽度、反复记号（`|:` `:|`、一二房）、
双小节线、弱起小节 —— 都还没有对应 `Glyph.kind`。渲染层对未知 kind 的处理是
**跳过并记账**（`RenderStats.unknown_kinds`），所以排版层以后新增 kind 时不会崩，
但也不会自动画出来：新增一种 kind 需要在 `SystemPainter` 里加一个分支 + 一条断言。

反复记号需要新数据（记号在小节里的位置），`LayoutResult` 现在没有；
`layout-skeleton.md` §7 第 3 条已经写明，不要在渲染层临时补算 x。

### 6.6 Android 目标未接

`:ui` 现在是 `jvm()` + 两个 iOS 目标。Android 的 Compose 后端是 `android.graphics`
而不是 skiko，所以需要 `androidMain` 的 `MusicFont` / `RenderTarget` 实现（§2.3）。
**绘制规则（`RenderRules`/`SystemPainter`）一行都不用改**，这正是 `RenderTarget`
抽象要买到的东西。本轮没做，因为仓库里还没有 Android 的 Compose 外壳工程。

---

## 7. 复现

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)

# 编译（验收命令）
./gradlew :ui:compileKotlinJvm
./gradlew :ui:compileKotlinIosArm64
./gradlew :ui:linkDebugFrameworkIosSimulatorArm64

# 契约测试（15 条）
./gradlew :ui:jvmTest

# 全链路预览：出图 + 实测 + 开窗
./gradlew :ui:preview:run
# 只出图（无人值守）
./gradlew :ui:preview:run --args="--no-window"
# 演奏模式（线距 2.88 mm，一行四小节）
./gradlew :ui:preview:run --args="--no-window --performance"
# 字体度量表 + 探针字形图
./gradlew :ui:preview:run --args="--no-window --font-probe"
# 打印前 N 个字形几何（核对「渲染层读到的就是排版给的坐标」）
./gradlew :ui:preview:run --args="--no-window --debug-glyphs 22"
# 换谱 / 换线距 / 换页面尺寸
./gradlew :ui:preview:run --args="--no-window --score core-test/golden/scores/tarrega-lagrima-e.musicxml"
./gradlew :ui:preview:run --args="--no-window --page-width 620"
```

输出落在 `docs/handoff/assets/`：`render-page-N.png`、`render-performance-page-N.png`、
`glyph-probe.png`。

---

## 8. 给下一张卡的接口点

**T-0301 纵向避让（A3 自己）**
- 渲染层不改 y；避让分配器插在 `GlyphFactory` 里（见 `layout-skeleton.md` §11）；
- 圈号现在占的是 `glyph.width × glyph.height` 正方形盒，圆环内切——避让按盒算即可；
- 改完重跑 `:ui:preview:run --args="--no-window"` 看图，不需要改渲染层。

**T-0306 视觉回归（A7）**
- 黄金图直接取 `render-page-N.png`（2064×2752，尺寸固定、渲染确定性）；
- 判据建议：逐像素差 + 允许 ≤2 px 的抗锯齿抖动；字体版本进 `SkiaMusicFont.musicFamily`，
  一并写进报告头；
- `--no-window` 是给 CI 用的：不出窗口、不依赖显示服务。

**A4 外壳接线**
- `CADisableMinimumFrameDurationOnPhone`（§2.3，不加会崩）；
- iOS 必须把 `ui/src/commonMain/resources/Bravura.otf` 拷进 `.app`；
- 看谱组件只有一行：`ScorePageView(layout = layout, modifier = ...)`；
- 缩放/滚动**不要**乘进坐标，交给 `Transform`（`ScorePageView` 已经按宽度算好）。

**A1 求解器接上之后**
- 删 `DemoFingering`，把 `:ui:preview` 的 `fingering = DemoFingering.build(timeline)`
  换成 `solver.solve(timeline, kb, opts)`；渲染层零改动。

**A2/A0 移调裁决（§6.1）**
- 二选一：`pitch_name` 改填书写拼写，或排版改读书写 `step/octave`；
- 改完用 `--debug-glyphs 22` 复核第一个音应当落在 `staff_bottom + 1 space`（109.2）。
