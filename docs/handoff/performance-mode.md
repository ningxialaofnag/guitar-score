# 演奏模式（T-0304）：按行放大、自动推进、滚动动画

> 交接对象：**A4**（接入应用外壳/踏板事件）、后续接 `LinearTimeline` 时间源的卡、
> 做真机验收的 A0。
> 落盘：2026-12-14。数字全部是本机实测（命令在 §10）；「未做」的地方写「未做」。
> 前置阅读：[`renderer.md`](renderer.md)（渲染层与字形约定）、
> [`layout-skeleton.md`](layout-skeleton.md) §5（线距与分页推导）。
>
> **2026-12-18 R65 更新**：§8 第 1 条「反复/跳转没有展开」已在 App 外壳补上
> （`PerformanceRowTiming` 按 `LinearTimeline` 唱出的顺序计每行时间，并以
> `rowSystemIndices` 映射重复行次）；下面保留的是当天缺口记录，具体验证见
> [`docs/redesign/R65.md`](../redesign/R65.md)。

---

## 0. 一句话结论

演奏模式现在是一条**可看、会自己走**的视图：

- 只画当前 system 与上下各 1 行（可配置），当前行**垂直居中 + 暖色高亮带**，上下行淡出；
- 线距实测 **2.88 mm**（`LayoutRules.PERFORMANCE` 真的生效，判据是谱线字形反推，不是信常量）；
- 自动推进读 `Score.tempo_map` 逐行积分，在**行末前 2.00 s**（可配置）平滑滚到下一行；
- 手动推进（踏板/点击）**自动暂停**；暂停后恢复**保留剩余时间**；末行停住不空屏；
- 行切换动画默认 **400 ms**，中间帧两行同时可见、交叉淡出；
- 一帧（3 行 / 187 字形）本机离屏稳态 **3.35 ms**，折合每行约 1.1 ms（单行预算 4 ms）；
- **没有改 `core/layout`**：演奏模式就是「取子集 + 平移行槽位」，`event_x` 逐位不变；
- 视觉回归 **10/10、0 像素差异**（含 `10-performance`），证明没有改到既有绘制路径。

![演奏模式](assets/render-performance-mode.png)

> 这张图是 `:ui:preview --no-window --performance-view` 出的：Sor Op.60 No.1，
> 16 小节 / 6 行，当前第 1 行（0 起）居中，上下行淡出。图里的线距就是 2.88 mm。

---

## 1. 为什么做、做了什么

整页看谱时线距 1.50 mm 是舒适下限，演奏时看不清；演奏模式只留当前行与上下各一行，
线距翻到 2.88 mm，品位数字和圈号一眼可辨。但「按行放大」如果只放大、不自己走，
弹琴的人还是得腾出手点屏幕——所以自动推进是这张卡的验收核心，不是附属开关。

| 能力 | 本卡落点 |
|---|---|
| 当前行 ±N（可配置） | `PerformanceViewport.visibleRows` + `PerformancePainter`，默认 N = 1 |
| 2.88 mm 线距 | `LayoutRules.PERFORMANCE`（排版层已有，本卡只验证并消费） |
| 当前行高亮/居中 | 当前行垂直居中 + 视口中央半透明暖色高亮带 + 阅读窗口边线 |
| 上下行淡出 | 在行内容盒上盖半透明纸色，距离越远越淡（0.45 / 0.63 / …，封顶 0.85） |
| 按时间推进 | `ScoreTempoRowTiming`：`Score.measures` + `Score.tempo_map` 分段积分 |
| 提前量 | `AutoAdvanceRules.lead_seconds` 默认 2.0 s，行末前触发，可配置 |
| 手动推进暂停自动 | `nextManual()` / `onPedalPress()` 默认 `manual_advance_pauses_auto = true` |
| 暂停/继续 | `pause()` / `resume()` / `togglePause()`；恢复保留剩余时间 |
| 平滑滚动 | `Animatable` + `tween(400 ms, FastOutSlowInEasing)`；0 表示瞬切 |
| 越界安全 | 首/末行夹住；空谱所有动作 no-op；空 system 列表不画不崩 |

---

## 2. 模块结构（只动 `ui/`）

```
ui/src/commonMain/kotlin/com/guitarscore/ui/performance/
  PerformanceViewRules.kt     展示层规则：可见行数、行间隙、高亮/淡出/动画时长、点击映射
  RowTiming.kt                RowTiming / RowTimingSource / ScoreTempoRowTiming（tempo_map 积分）
  PerformanceSession.kt       自动推进状态机 + 时钟抽象（测试时钟可注入）
  PerformanceViewport.kt      可见行子集、行槽位、行距、淡出比例、线距实测
  PerformanceViewPainter.kt   取子集 + 平移 + 淡出 + 高亮；只读 SystemLayout
ui/src/skikoMain/kotlin/com/guitarscore/ui/
  PerformanceScoreView.kt     Compose 视图：帧循环、Animatable 滚动、点击=踏板
ui/src/commonTest/kotlin/com/guitarscore/ui/performance/
  PerformanceFixtures.kt      手工 Score/Timeline/LayoutResult 夹具
  PerformanceTimingTest.kt    10 条：tempo 积分、行区间、坏数据
  PerformanceSessionTest.kt   19 条：提前量、暂停/继续、手动、60 Hz 帧循环、补行、越界
  PerformanceViewportTest.kt  13 条：子集、居中、淡出、默认规则、2.88 mm 实测
  PerformancePainterTest.kt    8 条：画哪几行、x 不变、高亮/淡出、缩放
  PerformanceLayoutTest.kt     5 条：一行一页、线距、模式不改横向几何
```

`ui/preview/.../Main.kt` 新增 `--performance-view` / `--performance-row`：
出 `docs/handoff/assets/render-performance-mode.png`，并打印行时间与自动推进模拟。

**没有新增产品依赖**：`Animatable` / `tween` 来自 CMP 已有的 `compose.foundation` →
`compose.animation` 传递依赖；没有引入第三方库。

---

## 3. 视图怎么做的

### 3.1 取子集：只画当前行 ±N

```kotlin
val visible = PerformanceViewport.visibleRows(scroll_row, layout.system_count, rules.neighbor_rows)
// 默认 neighbor_rows = 1 → 当前行、上一行、下一行
```

- 滚动位置是 **Float**：动画中间态 1.5 时 floor/ceil 两行都保留，不会出现中间空一帧；
- 越界一律夹到 `0 until system_count`：第一行只有下行、最后一行只有上行；
- `neighbor_rows = 0` 只画当前行；上限 8（再大就不是「按行放大」而是整页），
  `PerformanceViewRules.init` 会拒绝越界值。

### 3.2 行槽位：只平移 y，不碰 x

每个可见行拿到一个**显示槽位**：

```
行中心 = 视口高 / 2 + (system_index - scroll_row) × row_pitch
行顶   = 行中心 - 本行内容高 / 2
row_pitch = 可见行最大内容高 + row_gap_spaces × space
```

绘制时：

```kotlin
val translated = xform.copy(
    translate_y = xform.translate_y + (slot.top_px - system.y_top) * xform.scale_y,
)
renderer.draw(system, translated)
```

`Glyph.x` / `event_x` 一个都不改；`ScoreRenderer` 的 `Frame` 只把 `translate_y` 加进去。
这就是「演奏模式不用改 `core/layout`」的全部秘密：**取子集 + 平移**。

`row_pitch` 默认 = 18 space（内容）+ 2 space（间隙）= 20 space；2.88 mm 下
`space = 14.976 px` → **299.52 px**（预览报告里的数字）。当前行整数时正好在视口垂直中心。

### 3.3 高亮与淡出：一层半透明纸色，而不是第二套颜色

- 上下行：在整行内容盒上盖 `dim_tint_rgb`（默认白）+ alpha。第 1 个邻居 0.45，
  再往外每行 +0.18，封顶 0.85；滚动中间态按距离线性过渡（0.5 → 0.225）。
- 当前行：视口中央一条**画在内容之上**的暖色高亮带（默认 `#F2C14E`，alpha 0.18），
  上下各一条灰色阅读窗口边线。
- 为什么盖一层而不是把 `RenderRules.ink` 换成灰色：换 ink 要给每个邻居行建一个
  `ScoreRenderer`，而且品位数字背后的「弦线断口」填的是 `paper`（白），淡出层和断口
  会出现补丁式边界。盖一层纸色对纸、墨、断口一视同仁；高亮带画在内容之上，
  也不会出现「断口是白、带是黄」的小方块。
- 代价如实说：当前行墨色被轻微提亮（alpha 0.18），实测不影响识谱；深色背景
  （深色纸）不在本卡范围，`dim_tint_rgb` 需要按主题改。

### 3.4 滚动动画

`PerformanceScoreView` 里：

```kotlin
val scroll = remember(session) { Animatable(session.current_row.toFloat()) }
LaunchedEffect(session, currentRow) {
    scroll.animateTo(target, tween(rules.scroll_duration_millis, easing = FastOutSlowInEasing))
}
```

- 默认 **400 ms**（验收区间 300–500 ms 内），可配置；0 = 立即切。
- 动画被新的一行打断时，`animateTo` 从**当前动画值**继续，不会跳回。
- 动画期间两行同时进入可见子集，靠 `fadeAlpha(distance)` 交叉淡化。

---

## 4. 自动推进：时间从哪来、提前量怎么算

### 4.1 时间源：`Score.tempo_map` + `Score.measures`

`ScoreTempoRowTiming` 不依赖 `LinearTimeline`（`:ui` 按 F-04 拿不到语义层），只做：

1. 每个 `TempoMark` → 绝对 tick：`measure.start_tick + tick_in_measure`
   （`tick_in_measure` 夹进本小节；坏 bpm/不存在的小节跳过）；
2. 按 tick 升序积分：`秒 = Σ Δtick × 60 / (bpm × ticks_per_quarter)`；
   第一个速度记号之前用 `default_bpm`（默认 120）；
3. 每行取 `measure_span.from` 起点到 `measure_span.to` 的书写结束点
   （`start_tick + duration_ticks`，不是下一个小节的起点）。

同 tick 多条记号时列表里**靠后**的生效；非正/NaN bpm、越界小节一律跳过——
时间源是展示辅助，不能因为一条坏速度记号让谱打不开。

### 4.2 提前量

```kotlin
advance_offset = (duration - lead_seconds)
    .coerceIn(min(duration, min_display_seconds), duration)
```

- `duration = 10 s, lead = 2 s` → 行进入后 **8.000 s** 切到下一行；
- `lead = 0` → 正好在行末（10.000 s）切；
- `lead > duration` → 夹到 `min_display_seconds`（默认 **0.5 s**），
  保证这一行至少露一下脸，而不是第一帧就被跳过；
- 默认提前量 2.0 s，大于滚动动画 0.4 s，动画结束时下一行刚好到位。

### 4.3 当前行的判定（边界含等号）

`advanceAtSeconds[i]` 是第 i 行**离开**的时刻。当前行 = 「小于等于演奏位置的切换时刻个数」，
再夹到末行：

```
t < 7.47 s        → 行 0
7.47 ≤ t < 16.95  → 行 1
16.95 ≤ t < 26.42 → 行 2
...
```

边界含等号很重要：8.000 s 整必须已经在下一行，不能差一帧。

### 4.4 实测（Sor Op.60 No.1，76 BPM，2.88 mm，三小节一行）

`./gradlew :ui:preview:run --args="--no-window --performance-view"` 的真实输出：

| 行 | system | 小节 | start(s) | end(s) | duration(s) | advance_at(s) |
|---|---|---|---|---|---|---|
| 0 | 0 | 0..2 | 0.00 | 9.47 | 9.47 | **7.47** |
| 1 | 1 | 3..5 | 9.47 | 18.95 | 9.47 | **16.95** |
| 2 | 2 | 6..8 | 18.95 | 28.42 | 9.47 | **26.42** |
| 3 | 3 | 9..11 | 28.42 | 37.89 | 9.47 | **35.89** |
| 4 | 4 | 12..14 | 37.89 | 47.37 | 9.47 | **45.37** |
| 5 | 5 | 15..15 | 47.37 | 50.53 | 3.16 | 48.53 |

用注入时钟 10 ms 步进跑一遍（同一命令打印）：

```
t=0.000s 行 0；下一行还有 7474 ms
t=7.480s 行 1，状态 PLAYING
t=16.950s 行 2，状态 PLAYING
t=26.430s 行 3，状态 PLAYING
t=35.900s 行 4，状态 PLAYING
t=45.370s 行 5，状态 FINISHED
```

> `7474 ms` / `7.480 s` 而不是 `7470 ms` / `7.470 s`，是 10 ms 模拟步长的量化；
> 状态机内部按毫秒精确比较（测试断言的是 7 999 / 8 000 这两个精确边界）。
> **没有真实音源也能验证**：时间从 `ManualPerformanceClock` 注入，测试不等不睡。

---

## 5. 暂停/继续状态机

### 5.1 三个状态

| 状态 | 含义 | 怎么进入 |
|---|---|---|
| `PLAYING` | 自动推进计时中 | 初始；`resume()`；`setAutoAdvance(true)` |
| `PAUSED` | 时间冻结在当前行；无自动推进 | `pause()`；手动推进；`setAutoAdvance(false)` |
| `FINISHED` | 已在末行（或空谱）；没有下一行 | 当前行 == 末行且自动开着 |

末行**仍然显示内容**，不清屏；只是不再自动推进。

### 5.2 关键动作

| 动作 | 行为 |
|---|---|
| `onFrame()` | 自动开且未暂停时，按演奏位置重算当前行（补行）；否则 no-op |
| `nextManual()` | 前进一步；默认关自动 + 冻结在目标行起点；已在末行 false |
| `previousManual()` | 后退一步；同样暂停；已在首行 false |
| `onPedalPress()` | 踏板：等价 `nextManual()`；末行时若还在 PLAYING 则退化成 `pause()` |
| `pause()` | 冻结演奏位置；已暂停/末行/空谱 false |
| `resume()` | 解冻并保留暂停时的剩余时间；已在播放且未暂停 false |
| `setAutoAdvance(bool)` | 关：冻结；开：解冻并继续 |
| `togglePause()` | PLAYING ↔ PAUSED；FINISHED 返回 false |

### 5.3 时间模型：为什么不是「存一个 deadline」

```
演奏位置 = (now - wall_origin) / 1000
```

- **补行**：应用被挂起 30 s，恢复后一帧直接落到正确的行，不会连翻几行动画；
- **暂停**：把演奏位置冻结；恢复时把 `wall_origin` 往后平移暂停时长，剩余时间不变；
- **手动跳行**：把演奏位置重锚到目标行起点，自动从该行重新计时。

状态用 Compose `mutableStateOf` 保存（视图能重组），但状态机本身不依赖 Compose UI，
单元测试直接用 `ManualPerformanceClock` 拨时间，**不 sleep**。

### 5.4 交互映射

- 视图上**单击 = 踏板按一下**：前进一行并暂停自动（`PerformanceScoreView` 的
  `pointerInput`，可用 `PerformanceViewRules.tap_to_advance = false` 关掉）；
- 应用外壳的脚踩踏板事件直接调 `session.onPedalPress()`；
- 暂停/继续按钮调 `session.togglePause()`（预览窗口右上角各有一个文本按钮）；
- 「用户停手」目前没有传感器/音频输入可检测，**本卡只提供显式 pause**；真正的
  「停手自动暂停」需要听音/摄像头输入，属后续卡（见 §8）。

---

## 6. 线距实测（2.88 mm 真的生效）

判据不是「信 `LayoutRules.PERFORMANCE` 常量」，而是从**谱线字形**反推：

```kotlin
val ys = system.glyphs.filter { it.kind == "staff_line" }.map { it.y + it.height / 2 }.sorted()
val space = ys[1] - ys[0]          // 1 staff space
val mm = space / px_per_mm         // 2.88
```

测试 `PerformanceViewportTest.performance_layout_reports_2_88_mm_staff_space` 断言：

- `LayoutRules.PERFORMANCE.staff_space_mm == 2.88`
- `space_px == 2.88 × 5.20 = 14.976`
- 排版结果反推 `space == 14.976`（容差 1e-9）
- 整页规则 `LayoutRules.PAGE.space_px == 7.8`，比值 **1.92**

同时 `PerformanceLayoutTest` 钉住：

- `LayoutMode.PERFORMANCE` = **一行一页**（`pages.size == system_count`，每页 1 行）；
- 所有 system 的 `y_top/y_bottom` 相同（每行都排在页面同一个槽位）；
- `content_height_spaces == 18`（4 谱表 + 4 间隙 + 10 六线谱）；
- 同一份规则下 `PAGE` 与 `PERFORMANCE` 的 `event_x` **逐位相同** —— 模式只改分页，
  不改断行/对齐。这证明演奏模式没有在排版层偷改几何。

预览报告也打印 `线距实测：2.88 mm（规则 2.88 mm，px/mm 5.2）`。

---

## 7. 与视觉基线的关系（结论：不冲突）

`core-test/visual/baseline/10-performance.png` 是**单个 system 在 PERFORMANCE 规则下**的
渲染基线；本卡没有改 `SystemPainter` / `RenderRules` / 字体 / `LayoutRules`，所以：

```
bash _ci/visual-check.sh
  ✓ ... 10-performance  差异 0.0000% (0 px)  平均 0.0000  最大分块 0.0%  字形 45
视觉回归通过：10/10 用例在阈值内
```

**新图不是把基线覆盖掉**，而是新增的**组合视图**：同一批 `SystemLayout` 做取子集、
行平移、高亮、淡出。两者不是同一张图的「新版本」，所以不能逐像素比较；
能比较的是「单个 system 的画法」——它 0 差异。

新图路径：`docs/handoff/assets/render-performance-mode.png`（2064×2752 设备像素）。
旧的 `render-performance-page-1.png` 未改（`--performance` 仍走原来的整页出图路径）。

---

## 8. 已知缺口（不粉饰）

1. **反复/跳转没有展开**：默认时间源按**记谱顺序**算。一份带 `Repeat` 的曲谱，
   谱面只印一遍，时间也只算一遍；真实演奏第二遍时行会被提前推进。
   修法不是在本卡里重写展开算法（那是 A2 的权威），而是给 `RowTimingSource` 注入
   一个基于 `LinearTimeline.playback_map` 的实现；`PerformanceSession.from` 已经
   为它留好接口。**这是本卡最实质的缺口，带反复的曲目上线前必须接。**
2. **没有真正的音频/人声跟随**：「用户停手自动暂停」需要听音或摄像头，不在本卡。
   当前只有显式暂停 + 踏板/点击手动推进。
3. **没有自由滚动**：视图始终以当前行为中心；没有「手动拖到半页外」的模式。
4. **淡出假设浅色纸**：`dim_tint_rgb` 默认白；深色主题需要换 tint。
5. **没有 Android `RenderTarget`**：与渲染层同一个已知缺口（`renderer.md` §2.3）；
   演奏视图走 `DrawScopeRenderTarget`，Android 外壳接上后自动可用。
6. **没有在真机上验证帧率**：本机 macOS JVM 离屏**稳态 3.35 ms / 帧**
   （3 行 / 187 字形，预热 3 次后 10 次取中位数），折合每行约 1.1 ms（单行预算 4 ms）；
   冷启动首帧 8–11 ms（含首帧字体/缓存）。iOS 只验证编译，真机 120 Hz 需要 A4 外壳验收。
7. **行时间源与 `Score` 分离**：`PerformanceSession` 只认 `List<RowTiming>`；
   默认实现从 `Score` 读，但未来接 Timeline 时不需要改会话/视图。

---

## 9. 测试（`./gradlew :ui:jvmTest`，71 条全绿）

| 测试类 | 条数 | 钉住什么 |
|---|---|---|
| `RendererContractTest`（原有） | 16 | 渲染契约、x 唯一来源、字形分支——**一条没动** |
| `PerformanceTimingTest` | 10 | 默认 120、分段积分、小节内变速度、首记号前兜底、行区间、越界夹取、坏 bpm/NaN 忽略、同 tick 后者生效、真实排版每行一条、空谱 |
| `PerformanceSessionTest` | 19 | 8.000 s 精确切行、lead=0/超长、暂停冻结 + 恢复保留剩余、手动暂停、`manual_advance_pauses_auto=false`、首末行 no-op、initial 夹取、踏板、toggle、自动开关、补行、overdue、空表、偏移夹取 |
| `PerformanceViewportTest` | 13 | 当前 ±1、首末/负/超界、0 邻居、小数滚动双行、空谱、居中 + 行距、scroll 夹取、淡出曲线、最大内容高、默认规则（±1 / 400 ms / 淡出>0）、2.88 mm 实测、1.92 倍 |
| `PerformancePainterTest` | 8 | 只画 0..2、边界只画 0..1 / 1..2、空谱 EMPTY、0 邻居、居中 + 阅读边线、x 原样、缩放只经 Transform、淡出/高亮矩形、真实排版子集字形数 |
| `PerformanceLayoutTest` | 5 | 一行一页、同槽位、2.88 mm/18 space、模式不改 `event_x`、子集越界 |

关键断言（可直接引用）：

```text
7 999 ms 不推进，8 000 ms 推进（lead=2 s，行 10 s）
暂停 100 s 后恢复：仍在 5.0 s，剩余 3 000 ms
手动推进后 auto_advance_enabled = false，状态 PAUSED
末行：nextAutoAdvanceInMillis() = null，再前进返回 false
空谱：所有动作 no-op，不抛
线距反推 = 14.976 px = 2.88 mm（读 LayoutRules.PERFORMANCE）
```

---

## 10. 复现

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)

# 验收：单元测试 + iOS 编译
./gradlew :ui:jvmTest
./gradlew :ui:compileKotlinIosArm64

# 出演奏模式图 + 行时间 + 自动推进模拟（无人值守）
./gradlew :ui:preview:run --args="--no-window --performance-view"

# 指定当前行（0 起；越界自动夹取）
./gradlew :ui:preview:run --args="--no-window --performance-view --performance-row 2"

# 开窗口手动验证点击/暂停（默认鼠标可用）
./gradlew :ui:preview:run --args="--performance-view"

# 视觉回归（应 10/10、0 像素差异）
bash _ci/visual-check.sh
```

产物：`docs/handoff/assets/render-performance-mode.png`。
预览窗口里：点视图 = 前进一行并暂停自动；右上角「暂停/继续」「下一行」
分别调 `session.togglePause()` 与 `session.onPedalPress()`。

---

## 11. 给下一张卡的接口点

**A4 外壳接入**
- 宿主用 `LayoutRules.PERFORMANCE` + `LayoutMode.PERFORMANCE` 构建 `LayoutResult`；
- 时间源：`PerformanceSession.from(layout, ScoreTempoRowTiming(score))`，或自己实现
  `RowTimingSource`（接 `LinearTimeline.playback_map` 解决反复）；
- 视图：`PerformanceScoreView(layout, session, Modifier.fillMaxSize())`；
- 脚踩踏板：`session.onPedalPress()`；暂停键：`session.togglePause()`；
- iOS `Info.plist` 的 `CADisableMinimumFrameDurationOnPhone` 见 `renderer.md` §2.3。

**接 `LinearTimeline` 时间源（反复谱）**
- 实现 `RowTimingSource.rows(layout)`：按演奏顺序给每个 system 的**每一次出现**
  一行时间；行列表必须按演奏顺序、切换时刻非降序；
- 视图侧的 `current_row` 会变成「第几次出现」，如果要让相邻出现共享同一个
  `system_index`，在 `RowTiming.system_index` 里填它；`PerformancePainter` 已经按
  `slot.system_index` 取 `layout.system(...)`；
- 不要改 `PerformanceSession` 的时间模型（演奏位置 + 冻结），它不依赖 Score。

**真机性能**
- 单帧预算：`PerformanceScoreView` 每帧只画 3 个 system（约 100–190 字形）+
  3 个矩形 + 2 条线；`Animatable` 只在切行时跑 400 ms。
- 本机离屏**稳态 3.35 ms / 帧**（3 行 / 187 字形，10 次中位数，已预热），折合每行
  约 1.1 ms（单行预算 4 ms）；冷启动首帧 8–11 ms。A4 上真机时请用
  `System.nanoTime` 包住 `painter.paint` 复测（离屏是 raster，真机走 GPU 路径，
  数字不能直接外推）。
