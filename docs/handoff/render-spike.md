# T-0005 渲染方案 spike：CMP 自绘五线谱 + 六线谱

> 结论先说：**这条路成立。** 在 iPad Pro 13" 的**真实设备像素**（2064 × 2752）上，整页 1.50 mm 线距
> 的重绘 p50 = **7.04 ms**，60 秒连续滚动 **59.7 fps / 掉帧 0.5%**，线距 1.50→2.88 mm 重排 + 首帧
> **8.15 ms（预算 200 ms）**。工期代价 **24–30 人周**（中位约 27）；原方案「16–18 周」按 1.5 人
> 折算等于 24–27 人周，量级没错，但它没单列鸿蒙分支与回归测试，补齐后偏乐观约 **20%**。
>
> **所有数字都来自 iOS 模拟器与 Mac，没有真 iPad。** 标了「模拟器」的地方不要当真机用；
> 标了「CPU 光栅」的地方是上界，真机走 Metal。

---

## 0. 一句话回答核心问题

「看得清」和「跟得上」不是二选一：在 1.50 mm 线距下，品位数字墨迹高 1.92 mm、x-height 1.22 mm，
40 cm 观看距离下约 10.5 arcmin，远高于 5 arcmin 的视觉分辨极限 —— **看得清**；
同页重绘 7.04 ms 只占 60 fps 预算（16.67 ms）的 42% —— **跟得上**。
两者同时成立的代价是：渲染层必须做视口裁剪 + 按行缓存，不能天真地每帧重画整本谱。

---

## 1. 实验环境（以及为什么这些数字要打折看）

| 项 | 值 |
|---|---|
| 机器 | macOS 27.0.1，arm64，12 核 |
| Xcode | 27.2，iOS Simulator SDK 27.2，运行时 iOS 26.5 |
| 模拟器 | iPad Pro 13-inch (M5)，窗口 **2064 × 2752 px**（= 真机像素，scale 2.0） |
| JDK | Temurin 17.0.21.1（`/Users/kevin/tools/jdk17`） |
| Gradle / Kotlin / CMP / skiko | 9.7.0 / **2.4.10** / **1.13.0** / 0.156.1 |
| Bravura | 889,228 B，SHA-256 `cdf0f893…9e79f5f3b`，OFL |
| 桌面交叉验证 | 同机 JVM 窗口 2064 × 1642 px（被 Mac 屏幕高度截断） |

**必须打折的三件事：**

1. **没有真 iPad。** 模拟器的 GPU 走宿主 Metal，CPU 与真机不同频；模拟器刷新率锁 60 Hz，
   而 iPad Pro 是 ProMotion **120 Hz**。→ 120 Hz 预算只有 8.33 ms，本报告没有验证 120 Hz。
2. **桌面那轮跑在别的 agent 的 OCR 基准旁边**（load average 9～24 / 12 核）。同一份代码两轮跑出
   **119.6 fps 和 81.0 fps**，而单帧绘制成本几乎不变（0.81 vs 0.92 ms）——说明掉帧是宿主被抢 CPU，
   不是渲染器跟不上。报告里以 iOS 数字为准，桌面只做横向交叉验证。
3. **「CPU 光栅」= 上界。** 基准把整页画进 `ImageBitmap`（Skia raster，纯 CPU）来获得与真机无关的
   可比值；真机 CMP 走 Metal，只会更快。反过来，debug 构架比 release **慢 4.4 倍**（见 §2），
   所以本报告一律用 **release** 数字。

---

## 2. 十项验证

### 2.1 iOS 目标能不能建起来 —— 能，且不需要 Xcode 工程

| 步骤 | 结果 |
|---|---|
| `compileKotlinIosSimulatorArm64` | **通过**（9.4 s 增量） |
| `linkDebugFrameworkIosSimulatorArm64` | **通过，1 分 32 秒**，静态 framework |
| `linkReleaseFrameworkIosSimulatorArm64` | **通过，2 分 10 秒** |
| 模拟器内启动 | **通过**，窗口 2064 × 2752 px，完整跑完 10 项基准 |

没有 Xcode 工程：Kotlin 出静态 framework → `swiftc` 直接链 → 手搓 `Info.plist` 组装 `.app` →
`simctl install / launch`。脚本在 `/tmp/render-spike/ios/build_app.sh`。
产物：debug 可执行文件 **101 MB**，release **32 MB**（未 strip 符号）。

**过程中撞到的 4 个真坑（都会在正式工程里再出现一次）：**

1. **`java` 不在 PATH、`JAVA_HOME` 未设、`/usr/libexec/java_home -V` 直接报错。**
   JDK 是从 Gradle daemon 日志里翻出来的（`javaHome=/Users/kevin/tools/jdk17/Contents/Home`）。
   CI 上必须先固定 JDK。
2. **默认层级模板没有为本项目的目标组合建出 `iosMain`。** `val iosMain by getting` 直接
   `KotlinSourceSet with name 'iosMain' not found`。必须显式
   `creating { dependsOn(skikoMain) }` + `iosSimulatorArm64Main.dependsOn(iosMain)`。
3. **`Canvas.nativeCanvas`（拿底层 Skia canvas 的唯一入口）不在 `compose.ui` 里，
   而在 `org.jetbrains.compose.ui:ui-skiko` 制品里。** 导入包名仍是
   `androidx.compose.ui.graphics.nativeCanvas`，但缺这个依赖就编译不过。
4. **CMP iOS 启动时强制校验 `Info.plist`：缺 `CADisableMinimumFrameDurationOnPhone` 直接抛
   `IllegalStateException` 崩溃。** 这不是警告是硬失败；而它同时就是 120 Hz 的开关。
   绕过方式是 `ComposeUIViewController(configure = { enforceStrictPlistSanityCheck = false })`，
   但**不要绕**——关掉它等于放弃 ProMotion。

另有链接期告警（不影响运行）：framework 内 `libicu` 按 iOS 18.5 编译而 App 按 18.0 链接。

### 2.2 Skia Canvas 画五线谱的性能（iPad 模拟器，release，2064 × 2752）

场景 A/B 是任务书指定的压测场景：**100 行 × 5 条线 = 500 条谱线、300 个符头、300 根符干**
（任务书写 200 根符干，我按「每个音符一根」生成更保守）。场景 C/D 是真实产品负载：
**8 行 ×（5 线五线谱 + 6 线六线谱）= 88 条谱线、480 个音符，每个音符再带 1 个品位数字 +
1 个左手圈号 + 1 个右手字母**，共 1440 个字形。

| 场景 | p50 | p95 | worst |
|---|---|---|---|
| A 100 行 · **不裁剪** · 纯图形 | 1.42 | 1.95 | 2.74 |
| B 100 行 · **视口裁剪** · 纯图形 | 0.93 | 1.31 | 1.37 |
| C 整页 1.50 mm · 纯图形 | 3.42 | 5.37 | 13.89 |
| **D 整页 1.50 mm · 图形 + 文字** | **7.04** | 9.79 | 17.81 |
| D2 演奏模式 2.88 mm · 图形 + 文字 | 5.58 | 7.64 | 8.55 |
| E 单个 system（1 行） | 0.61 | 1.23 | 3.25 |

单位 ms，n = 15～40 次，每轮前 4 次预热。

读法：
* **100 行压测场景比 8 行真实页面还快**，因为 1558 px 高的画布根本装不下 100 行，
  90% 的图元被 `clipRect` 扔掉 —— 这个压测数字**不能**当作「整本书一帧画完」的证据。
  真实成本看 D。
* **文字是图形的 2 倍多**（3.42 → 7.04 ms）。1440 个 `drawString` 单个约 2.5 µs。
  这是整条渲染链上最值得优化的地方（见 §2.6 与 §2.10）。
* 同一份代码在桌面 JVM 上 D = 6.21 ms，与 iOS 的 7.04 ms 只差 13% ——
  Skia 后端在两端确实是同一个东西。

**debug vs release（同一份代码、同一台模拟器）：**

| 指标 | debug | release | 倍数 |
|---|---|---|---|
| 整页图形+文字 D | 13.45 | 7.04 | 1.9× |
| 整页纯图形 C | 4.35 | 3.42 | 1.3× |
| 单帧指令录制 J (p50) | 6.35 | **1.44** | **4.4×** |
| 滚动 fps | 57.8 | **59.7** | — |
| 掉帧比例 | 3.8% | **0.5%** | 7.6× |

→ **渲染性能必须以 release 为准。** 用 debug 会得出「撑不住」的错误结论。

### 2.3 SMuFL / Bravura 字体 —— 能加载、能正确渲染，但缩放有两套尺度

**加载方式（实测可用，桌面与 iOS 同一份代码）：**

```kotlin
// 1) 读字体字节（iOS: NSBundle.pathForResource；桌面: 文件）
val bytes = Platform.loadMusicFontBytes() ?: error("Bravura.otf 缺失")

// 2) 交给 Skia 的 FontMgr，绕过 Compose Text 栈
val typeface = FontMgr.default.makeFromData(Data.makeFromBytes(bytes))
    ?: error("OTF 解析失败")

// 3) 逐码位直接画，位置精确到像素
void canvas.drawString("\uE050", x, baselineY, Font(typeface, size), paint)
```

| 指标 | 值 |
|---|---|
| 字体加载耗时 | 2.6 ms（iOS release）/ 2.1 ms（桌面），889 KB |
| `typeface.familyName` | `Bravura` |
| 抽样 20 个 SMuFL 码位（U+E000 私有区） | **20/20 渲染成功**，`glyphId` 全部非 0、墨迹盒非空 |
| 覆盖到的符号 | G/F 谱号、全/半/黑符头、符尾、四分/八分休止、升降还原、4/4、空弦 0、三连音 3、p/mf、锤勾、延长号、小节线、花括号 |

字形表截图见 `/tmp/render-spike/out-ios-release/smufl-glyphs.png`。

**踩到的坑（这条会直接决定代码结构）：SMuFL 有两套缩放尺度，不能共用一个字号常数。**

| 字形类别 | 实测墨迹 | 正确字号 |
|---|---|---|
| 谱表级（G 谱号 U+E050） | 字号 4×space = 62.36 px 时墨迹高 65 px = **4.17 个线距** | **4 × space**（1 em = 4 staff space，得到验证） |
| 文字级（fingering1 U+E881） | 字号 1.35×space = 21.05 px 时墨迹 10 × 24 px = 0.96 × **2.31 mm**，**1.54 个线距** | **≈1.35 × space** |

我第一版把圈号也按 4×space 画，结果圈号有 3.59 个线距高、压住符头 —— 返工了一轮。
另外注意 **advance 不能用来判字号**：fingering1 在 20 px em 下 advance 只有 7.6 px（0.36 em），
但墨迹高是 1.14 em。按 advance 定字号会画得极小。

### 2.4 缩放与重排 1.50 mm → 2.88 mm —— 8.15 ms，预算 200 ms，余量 24 倍

| 指标 | p50 | p95 | worst | 预算 |
|---|---|---|---|---|
| F 换线距 + 重排 + 首帧绘制 | **8.15** | 15.02 | 31.79 | 200 |
| G 仅重排（不绘制） | **< 0.01** | 0.01 | 0.01 | — |
| H 仅重排（100 行最坏情况） | 0.09 | 0.39 | 1.24 | — |

**这个数字要正确解读。** 我的「重排」是把线距换成 2.88 mm 后重新装配 480 个已定位图元，
水平坐标是等分模拟出来的 —— 也就是说 **F 里的「重排」只涵盖了「渲染层重算垂直几何 + 重建绘制
指令」，没有涵盖上游 `core:layout` 真正的活**（MusicXML → 分系统 → 按拍号/音符时值算 x 位置 →
连桁/符杠分组/临时记号避让）。

**能得出的结论：** 渲染层这一侧的缩放重排是**免费**的（< 0.01 ms，因为横坐标来自数据契约 F-04，
渲染层不自算），所以 200 ms 预算**全部留给上游布局**。这既是好消息（渲染不拖后腿），
也是风险提示（200 ms 能不能守住，取决于 A1 的布局引擎，本 spike 无法证明）。

### 2.5 滚动性能 —— 60 秒 59.7 fps，掉帧 0.5%

直绘模式（每帧重新构建整页绘制指令 + 视口裁剪），60 秒连续滚动：

| 指标 | 值 |
|---|---|
| 帧数 | 3582 帧 / 60 s = **59.7 fps** |
| p50 / p95 / p99 帧间隔 | **16.67 / 16.67 / 16.67 ms**（vsync 锁定，无抖动） |
| 最差帧 | 39.43 ms |
| 超过 16.94 ms（<59 fps）的帧 | **17 个 = 0.5%** |
| 单帧指令录制 | p50 **1.44 ms**、p95 3.22、worst 21.07 |

* 单帧 CPU 侧只花 **1.44 ms = 16.67 ms 预算的 8.6%**，剩下 91% 留给 Metal 合成与系统。
* p50 = p95 = p99 = 16.67 ms 说明帧率被 vsync 精确钳住，不是「勉强跑满」。
* 缓存图层模式（见 §2.6）6 秒内 **359 帧全部 16.67 ms，worst 也是 16.67 —— 零抖动**。

**桌面交叉验证（证明瓶颈不在渲染器）：**

| 运行 | 宿主 load | fps | 单帧绘制 p50 |
|---|---|---|---|
| 第 1 轮 | 9.8 / 12 核 | **119.6** | 0.81 ms |
| 第 2 轮 | 20.9 / 12 核 | 81.0 | 0.92 ms |

绘制成本没变、fps 掉 1.5 倍 —— 掉帧来自别的 agent 在抢 CPU。

**未验证：120 Hz。** iPad Pro 是 ProMotion，预算只有 8.33 ms。桌面那轮 119.6 fps（p50 8.32 ms）
说明 Compose 的帧循环本身能跑 120 Hz，但 **iOS + 120 Hz 的组合没有测过**，这是上真机第一件要验的事。

### 2.6 局部重绘 —— 没有 damage-rect，但可以用 GraphicsLayer 把成本降到 1/72

**CMP 有没有类似 invalidate 区域的机制？** 分层回答：

| 层级 | 有没有 | 说明 |
|---|---|---|
| 公开的 `invalidate(rect)` / damage rect | **没有** | `androidx.compose.ui` 不暴露脏矩形；也没有平台无关的「只提交这一块像素」通路 |
| 组合级失效域 | **有** | 只有读到变更 state 的 composable 才会重组合/重绘。粒度是「哪个 composable」，**不是「哪个像素」** |
| 绘制缓存 | **有** | `GraphicsLayer.record{}` + `drawLayer`、`Modifier.drawWithCache` |
| Skia 的 clip / saveLayer | 有 | 能少干活，但不改变「整屏提交」这个事实 |

**CMP iOS 每帧把整个 surface 交给 CoreAnimation/Metal，没有局部呈现通路。** 所以省不了 GPU 的
整屏合成，能省的只有 CPU 侧「重建绘制指令」。

**实测（iPad 模拟器 release）：**

| 操作 | 耗时 |
|---|---|
| 整页重建绘制指令（J，仅指令不含光栅） | 1.44 ms |
| **重录一个 system 的图层（N）** | **p50 0.51 ms，p95 0.60，worst 0.83** |
| 首次录制 8 个 system 图层（K） | p50 0.43 ms |
| **回放 8 个 system 图层（M）** | **p50 0.02 ms** |
| 单个 system 直接重画（E） | 0.61 ms |
| 整页直接重画（D） | 7.04 ms |

结论：
* 「只重绘一行」= **0.51 ms**，是整页 7.04 ms 的 **7%**，局部重绘是划算的。
* 用 `GraphicsLayer` 缓存后，每帧只剩 0.02 ms 的图层回放 —— 比 1.44 ms 的重建省 **72 倍**。
* **缺 damage-rect 的实际影响**：不能靠「只刷屏幕一块」省 GPU，所以设计上必须假设
  **每帧整屏 compose + present**。在 1.44 ms / 16.67 ms 的实测下单行失效完全够用；
  但如果以后要上「多页连续滚动 + 实时音频光标」，就得靠图层缓存而不是脏矩形。
* 顺带一个平台差异：鸿蒙的**统一渲染**明确写了「OHRender 支持局部录制功能」（见 §2.9），
  也就是鸿蒙那条路反而有局部录制 —— 这是三端渲染行为不一致的一个具体例子。

### 2.7 文字与数字排版 —— 能看清，但有三个必须守住的规矩

**基线对齐：不要用 Compose 的 `Text`。** 用 Skia `Font.metrics` 拿真实度量，逐字符定位。
实测（1.50 mm 线距，字号 24.17 px）：

| 度量 | px | mm |
|---|---|---|
| ascent / descent | 18.61 / 5.56 | — |
| **capHeight** | 17.33 | **1.67** |
| **xHeight** | 12.64 | **1.22** |
| 品位数字墨迹高 | 20.00 | **1.92** |
| 品位数字宽 | 15.00 | 1.44 |
| 相邻音符间距 | 29.17 | 2.81 |

**规矩 1：六线谱的弦距必须是 2 个 staff space，不能是 1 个。**
品位数字墨迹高 **1.92 mm = 1.28 个线距** —— 如果六线谱弦距只有 1.50 mm，数字会压到相邻弦上。
改成 2 个线距（3.0 mm）后净空 1.08 mm，实测无碰撞。代价：整页行数从 10 行降到 **7 行**。

**规矩 2：圈号绝对不能用 Unicode U+2460 那一套。**
硬证据（`Typeface.getUTF32Glyph()` 返回字形号，0 = `.notdef`）：

```
正文字体(Helvetica) U+2460 → glyphId = 0      ← 画出来就是豆腐块 □
音乐字体(Bravura)   U+E880 → glyphId = 1715   （fingering0）
音乐字体(Bravura)   U+E881 → glyphId = 1716   （fingering1）
```

第一版截图里左手圈号全是 □，就是这条。修法：`Smufl.fingering(n) = (0xE880 + n).toChar()`，
字号按 §2.3 的「文字级 1.35×space」，实测墨迹 0.96 × 2.31 mm（1.54 个线距），清楚。

**规矩 3：品位数字压在弦线上，且要把线在数字背后断开。** 制谱惯例。实现是一条
`drawRect(白)` + 基线 = 弦线 y + capHeight/2。看起来是小事，不做的话六线谱会脏得没法读。

**清晰度判断（可算的）：** 40 cm 观看距离，x-height 1.22 mm → 视角
`atan(1.22/400) ≈ 0.175° ≈ 10.5 arcmin`，是 5 arcmin 分辨极限的 2 倍。
**1.50 mm 线距下够看**，不需要再放大。演奏模式 2.88 mm 更不用说。

成品截图：`page-150mm.png`（整页）、`page-288mm.png`（演奏模式）、`smufl-glyphs.png`（字形表）。

### 2.8 与 WebView + VexFlow 对比 —— 实测更快，且不是「快一点」

**我没有估算，我跑了。** 用 Playwright + Chromium（1208）在**同样的 1032 × 1376 CSS px、
DPR 2 → 2064 × 2752 设备像素**下，用 VexFlow 4.2.3 构造**完全同构的场景**
（8 行 × 60 音符 × 五线谱+六线谱 6 弦 + 每音符 2 个 Annotation），跑 5 轮取最好：

| | CMP + Skia（iOS 模拟器 release） | VexFlow SVG | VexFlow Canvas |
|---|---|---|---|
| **整页生成（构建+排版+绘制）** | **7.04 ms** | **22.4 ms** | **15.2 ms** |
| 其中 绘制 | 7.04（含光栅） | 14.5 | 7.7 |
| 其中 对象构建 / 排版 | 0（布局在上游，只做一次） | 3.4 / 4.5 | 3.3 / 4.2 |
| DOM 节点 | 无（Skia display list） | **5448 个 SVG 元素** | 1 个 canvas |
| 滚动（transform 平移静态内容） | 59.7 fps | 119.3 fps / p50 8.3 ms | — |
| 改单个元素属性 | — | mean 0.02 ms（headless 测不到绘制） | — |

**怎么读这张表：**

* **CMP 比 VexFlow Canvas 快 2.2 倍，比 SVG 快 3.2 倍**（同样的内容、同样的像素）。
  而且 CMP 这 7.04 ms 还是**纯 CPU 光栅**的上界，真机 Metal 只会更快；
  VexFlow 的数字是浏览器已经做了 GPU 合成之后的。
* **滚动那一行对 VexFlow 是有利的**（119 fps）—— 但它测的是「静态内容 transform 平移」，
  浏览器把它交给合成器，完全没碰重绘。真实演奏模式要**同时**做：滚 + 光标跟随 + 当前音符高亮 +
  左右手标记闪动。任何一处内容变化，WebKit 就得重新 layout/paint 那棵 5448 节点的 SVG 树。
  CMP 这边是「重录 0.51 ms 的一行图层」。
* **5448 个 DOM 节点/页**。一本 60 页的谱子就是 33 万个节点，内存和 GC 都是问题。
* 一处**对 CMP 不利**的地方要说清：VexFlow 的 15.2 / 22.4 ms 里包含了它自己的排版；
  CMP 的 7.04 ms 不含上游布局（按 F-04 那是 `core:layout` 的活）。真要等价比较，
  CMP 一侧应加上 §2.4 的重排成本 —— 但本 spike 的布局是等分模拟，给不出真实的布局耗时。
  即便把重排的 8.15 ms 全算上，CMP 仍是 15.2 ms，与 VexFlow Canvas 打平、仍快于 SVG。

**判断：不用 WebView + JS 库。但理由不是「性能不够」，而是「换来的是负收益」：**

1. **性能是负的**：整页生成慢 2.2–3.2 倍，而且这 2.2 倍是「已经花掉浏览器所有优化之后」的差距。
2. **拿不到控制权**：F-04 要求五线谱与六线谱共用横坐标，渲染层不许自算。用 VexFlow 就意味着
   把布局契约翻译成 JS 对象再让它自己排版 —— 横坐标是 VexFlow 算的，契约在渲染层被违反。
3. **多一套运行时**：Kotlin 数据模型 → JSON → JS → VexFlow，每次改动要跨语言同步；
   WebView 的启动、内存、滚动惯性、手势都与原生不一致；三端还要各抄一遍桥。
4. **它并没有省工作量**：VexFlow 只解决「画符号」，不解决六线谱指法标记、演奏模式行放大、
   光标跟随、跨页连续滚动。这些在 CMP 里要写，在 WebView 里同样要写，还要写桥。
5. **唯一真正省的地方**是「不用自己实现符头/符杠/连音线的几何」。这部分我估 3–5 人周（见 §2.10）。

> 备注：Chromium ≠ WKWebView（V8 vs JSC，合成器也不同），这组数字是**量级参考**。
> 但结论对引擎不敏感：慢 2–3 倍的量级差，换引擎不会反转。

### 2.9 鸿蒙 CMP 分支现状 —— 不是官方分支，渲染一致性要挑后端

**先纠正一个前提：不存在 JetBrains 官方的 ohos 分支。**
鸿蒙 CMP 是 KMP/CMP SIG + 厂商（CPF-KMP-CMP 社区）做的适配，基于**社区 KMP 2.2.21 / CMP 1.9.2**。
已发布到 Maven 的版本组合：

| 组件 | 版本 |
|---|---|
| kotlin | `2.2.21-0.3.0` |
| compose-multiplatform / -core | `1.9.2-0.3.0` |
| skiko | `0.9.22.2-0.3.0` |
| 工具链 | DevEco Studio 6.0+，HarmonyOS SDK **API17+** |

**渲染上有两条后端，靠 `gradle.properties` 的 `compose.ohos.rendererbackend` 二选一：**

| | `fusion-renderer`（统一渲染，默认） | `skia`（自渲染） |
|---|---|---|
| 管线 | Compose 绘制指令 → **ArkUI RenderNode** 回调 → 系统合成器 | Skia + OpenGL ES，自建 XComponent/EGLSurface |
| 与 Android/iOS 是否一致 | **不保证**：换了合成器，抗锯齿/hinting/图层混合/帧节奏都要重验 | **社区文档明写「与 Android/iOS 表现一致」** |
| 混排 ArkUI 原生组件 | 支持（RenderNode 直接混排） | 三层 RootView 叠加 |
| 产物大小 | 小（不含 Skia） | 大（含 Skia） |

**对本项目的判断：**

* 我们**必须选 `skia` 后端**。理由：渲染层是 Skia 直连（`drawString` 的亚像素位置、`Font.metrics`
  的基线、0.085×space 的谱线粗），换到 RenderNode 回调语义下这些都要重验；而且演奏模式要求
  帧节奏可预测。代价是包体变大。
* **我这份 spike 的绘制代码理论上可以原样搬过去** —— 用的就是 `org.jetbrains.skia.*` 和
  `Canvas.nativeCanvas`，与后端是同一套 API。这是选 CMP 的隐性收益。
* **但版本对不上**：仓库现在钉的是 **Kotlin 2.4.10 / CMP 1.13.0**，鸿蒙线是 **2.2.21 / 1.9.2**。
  差 2 个 Kotlin minor、4 个 CMP minor。要么鸿蒙单独维护一条 2.2.21 分支（编译期不共享），
  要么等社区追上。**这是三端策略里最大的单点风险，比渲染本身风险高。**

**已知限制（社区文档明列的）：**

1. 没有官方迁移文档，需手工适配（华为开发者问答 2025-11 明确回答「目前还不支持，没有相关文档」）。
2. **标准 CMP 不能在 Compose 里嵌原生 ArkUI 组件**（含 WebView）—— 这也反向印证 §2.8：
   走 WebView 路线在鸿蒙上连容器都没有，除非用这个 fork 的 `ArkUIView` 互操作。
3. 第三方库缺 ohos 制品（社区报告：`keight`、`kotlinx-atomicfu`、`androidx.collection` 都没有）。
   → 选型时必须逐个确认 ohos 变体是否存在，`docs/deps.md` 要加一列。
4. 统一渲染的 C-API RenderNode 路径需 **HarmonyOS 6.0.0.45+**（稳定 6.0.0.107+），低版本回退 JS
   RenderNode，性能与行为不同。
5. 切换渲染后端必须 `clean` 全量重编，否则旧缓存会链到错误的 klib。

**只做了调研，没跑鸿蒙。** 本机没有 DevEco Studio / HarmonyOS SDK，上面全部来自社区文档与发布说明。

### 2.10 工期结论 —— 24–30 人周，原方案 16–18 周偏乐观约 20%

先把「要写什么」按工作量拆开（人周，含自测，不含 OMR / 音频）：

| # | 模块 | 人周 | 依据 |
|---|---|---|---|
| 1 | 数据契约落地：图元列表 → 绘制指令，严格不自算横坐标（F-04） | 1–1.5 | spike 里 `Renderer.kt` 约 140 行，但生产版要处理 30+ 图元类型 |
| 2 | 字体层：SMuFL 加载、两套缩放尺度、缺字形检测、字形缓存/图集、多字体回退 | **2–3** | 本 spike 在这块就返工 1 轮（4× 误判 → 圈号大 3 倍；U+2460 豆腐块） |
| 3 | 谱表绘制：5 线 + 6 线、小节线、谱号、调号、拍号、加线、符头/符干/符杠/连桁、连音线、临时记号、力度 | **4–6** | 实测文字占整页成本 50%，符杠/连音线是纯几何难点 |
| 4 | 垂直布局 + 分页 + 视口/缩放（渲染侧） | 2 | 本 spike 实测重排 < 0.01 ms，这层很轻 |
| 5 | 交互：光标跟随、滚动惯性、翻页、点选、缩放动画 | 3–4 | 60 s 滚动 / 图层缓存 / 局部重绘的工程化 |
| 6 | 性能工程：图层缓存策略、图集、按行失效、120 Hz、内存 | 3–4 | 本 spike 只做到「够用」，没做「极致」 |
| 7 | golden-image 回归测试（截图 diff + 度量断言） | 3 | 没有它，任何几何改动都是裸奔 |
| 8 | 平台外壳 ×3（iOS 签名/打包、Android、鸿蒙 skia 后端） | 4–6 | iOS 手工链 + plist 就踩了 4 个坑；鸿蒙要单独一条 2.2.21 分支 |
| 9 | 无障碍 / 深色 / PDF 导出 | 2 | — |
| | **合计** | **24–30** | |

**实测校准：** 这个 spike 本身（10 项基准 + 一个能画 480 音符的粗糙渲染器 + 完整字体管线 +
iOS 手工 .app）从零到跑通约 1.5 小时（有 AI 辅助）。一个熟手人手写同样东西约 **1.5–2.5 人周**。
生产版**核心渲染**（第 1–6 项，不含三端外壳与测试）约为它的 6–8 倍 = **9–20 人周**；
再加外壳 4–6、测试 3、无障碍/导出 2，合计 **18–31 人周**，与上表 24–30 落在同一区间。

**对照原方案：**

* 原方案「阶段 2 从 6 周扩到 16–18 周」——如果这 16–18 是**日历周、1.5 FTE**，等于 **24–27 人周**，
  与我的 24–30 人周**基本吻合**，是合理的量级。
* 但 16–18 周这个数**没有单列两块**：鸿蒙 skia 后端 + 2.2.21 分支维护（3–4 人周）、
  golden-image 回归测试基础设施（3 人周）。加起来 **+6–7 人周**。
* 所以我的判断是：**16–18 周（≈24–27 人周）是「乐观但可信」的下限；补齐遗漏项后应为
  19–23 周（1.5 FTE）= 24–30 人周，2 人做 12–15 周。** 说它「不准」不公平，说它「保守」也不对
  —— 它是最好情况。

**最可能超预算的三件事（按风险排序）：**

1. **鸿蒙版本鸿沟**（2.2.21 vs 2.4.10）。要么长期维护双分支，要么等社区追平 —— 都可能吃掉 3–5 人周。
2. **120 Hz 演奏模式**没验证。如果 120 Hz 下 `1.44 ms` 变成 `>4 ms` 且 Metal 合成占比高，就要上字形图集。
3. **符杠/连音线的几何**。本 spike 完全没做，而它是「看起来像专业乐谱」的门槛，也是最容易低估的。

---

## 3. 最终判断

> **CMP 自绘方案能撑住这个产品。**
> 在 iPad Pro 13" 的真实像素上（模拟器、release）：整页重绘 **7.04 ms**、60 秒滚动 **59.7 fps
> 掉帧 0.5%**、换线距重排 **8.15 ms**（预算 200 ms）、单行局部重绘 **0.51 ms**、
> SMuFL **20/20 码位**正确渲染。任务书的硬指标全部达标，余量分别是：
> 帧预算 **2.4×**（16.67 / 7.04）、重排预算 **24.5×**（200 / 8.15）、
> 局部重绘比整页省 **13.8×**（7.04 / 0.51）。
> WebView + VexFlow 在同场景下慢 **2.2–3.2 倍**、每页 **5448 个 DOM 节点**、且拿不到横坐标控制权 ——
> 不用它的理由不是「跑不动」，是「花了更多力气换到更少控制」。
> **工期代价：24–30 人周**（2 人 12–15 周），原方案 16–18 周偏乐观约 20%，
> 缺口主要在鸿蒙分支与回归测试这两块没单列。

---

## 4. 待真机复核（本报告没有能力回答的）

1. **120 Hz**：iPad Pro 真机 ProMotion 下 8.33 ms 预算是否守得住。
2. **Metal 路径的真实光栅成本**：本报告的 7.04 ms 是 CPU 上界，真机应更低，但没有数字。
3. **大文档内存**：60 页谱子的图层缓存与字形图集占用（模拟器内存行为与真机不同）。
4. **鸿蒙真机**：`rendererBackend=skia` 下的实际帧率与字形一致性。
5. **上游布局耗时**：§2.4 的 200 ms 预算能否守住，取决于 A1 的 `core:layout`，不属本 spike 范围。

---

## 5. 复现方式

```bash
# 工程：/tmp/render-spike（独立 Gradle 工程，不污染主仓）
cd /tmp/render-spike
export JAVA_HOME=/Users/kevin/tools/jdk17/Contents/Home

# 桌面（同 Skia 后端，快速迭代）
~/.gradle/wrapper/dists/gradle-9.7.0-all/*/gradle-9.7.0/bin/gradle :composeApp:run
#   报告 → /tmp/render-spike/out/spike-report.txt 与 3 张 PNG

# iOS 模拟器
gradle :composeApp:linkReleaseFrameworkIosSimulatorArm64
MODE=release bash ios/build_app.sh
xcrun simctl install <UDID> ios/build/RenderSpike-release.app
xcrun simctl launch --console-pty <UDID> com.guitarscore.renderspike
#   报告在 app 容器 Documents/ 下：xcrun simctl get_app_container <UDID> com.guitarscore.renderspike data

# VexFlow 对标（Chromium 1208）
cd /tmp/render-spike/web && CHROME_EXE=<chromium 可执行> node bench.cjs
```

工程结构：

```
/tmp/render-spike/
├── composeApp/src/commonMain/kotlin/spike/   Scene.kt Units.kt Renderer.kt
│                                             TextEngine.kt MicroBench.kt Stats.kt App.kt
├── composeApp/src/skikoMain/kotlin/spike/    TextEngine.skiko.kt（桌面+iOS 共用 Skia 实现）
├── composeApp/src/{desktopMain,iosMain}/     平台缝（字体字节、落盘、入口）
├── ios/                                      main.swift + Info.plist + build_app.sh
├── web/                                      VexFlow 对标页 + Playwright 脚本
└── assets/Bravura.otf                        OFL
```

**许可证**：Bravura（OFL）已确认可用；本 spike 未引入任何 GPL/AGPL 依赖。
Kotlin 2.4.10、Compose Multiplatform 1.13.0、skiko 0.156.1 均为 Apache-2.0。
