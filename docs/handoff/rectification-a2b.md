# 整改 A-2b：仅六线谱视图、三连音 3、TAB 节奏开关与指法图例（2026-12-16）

> 本批是 A-2 的第二片，也是 B2 收尾：补上纯六线谱视图、三连音 `3`、TAB 节奏
> 开关，并把 A-5 的指法图例放进设置页。A-4 的 `½↑` 推弦/预读仍缺 `contracts`
> 字段，本批不改契约、未做。规则 `layout-rules/1.23.0`、引擎 `layout-engine/0.36.0`、
> 渲染规则 `render-rules/1.4.0`；`contracts/` 未改。

## 落地

### 1. 仅六线谱视图（`AnnotationLevel.TAB_ONLY`）

- 新增第 5 个标注/看谱层级 `TAB_ONLY`（wire = `tab_only`，设置页「仅六线谱」，工具栏
  短名「六线」）。它不是标注密度档，而是看谱视图：`showsStaff = false`、`showsTab = true`。
- `GlyphFactory` 在 `TAB_ONLY` 下不发射五线谱线、谱号、调号/拍号、五线谱符头/休止符、
  加线、临时记号、附点、五线谱侧符干/符尾/符杠、五线谱侧弧；保留弦名、小节号、品位
  数字、TAB 自身节奏、TAB 弧、把位号与和弦名。
- `VerticalMapper` 新增 `pureTab`：六线谱直接顶到 system 顶（不再先留五线谱高度与
  gap）；`LayoutRules.contentHeightSpaces(TAB_ONLY)` 只取六线谱高度；`ScoreLayoutEngine`
  在 `TAB_ONLY` 下按 `TAB_ONLY` 字形测量、跳过 staff↔tab gap 自适应，横向断行、
  `event_x` 与列不变。
- 小节线只从六线谱首线画到末线；弦名/小节号仍在左侧；`NONE` 纯五线谱行为不变。

### 2. 三连音 `3`

- 契约 `Event` 没有连音/三连音字段，新增 `TupletModel.kt` 按 `duration_tick` 推断：
  每个音的时值 `d` 满足 `d × 3/2` 是基本时值（四分/八分/十六分…）时判为三连音音符；
  普通三个八分/四分不会误判。
- 按声部、按小节把连续等时值且 `onset` 相差一个时值的音组成 run；run 长度是 3 的
  倍数时每 3 个切一组（6 个八分三连音会切成两组）。成杠组保留 `beamed` 标记。
- 每个三连音组在五线谱侧（组内最高字形之上）和六线谱侧（组内 TAB 节奏字形之下）
  各发一个开放 `kind = "tuplet"`、`text = "3"` 的字形；`SystemPainter` 按盒中心居中
  绘制。三连音记号不参与纵向避让，但会作为把位号/和弦名的障碍参与其叠层。

### 3. TAB 节奏开关

- `RenderRules.show_tab_rhythm`（默认 `true`）控制是否绘制 `tab_stem`/`tab_flag`/
  `tab_beam`；关闭只影响渲染，不改排版、页数、`event_x` 与预留的纵向空间。
- 设置页「六线谱节奏」卡片可切换，iOS 走 `NSUserDefaults`（`com.guitarscore.tab.rhythm`）、
  Android 走 `SharedPreferences`（`score_tab_rhythm`）；`InMemoryScoreAnnotationSettings`
  供测试记住开关。

### 4. A-5 图例

- 设置页新增「指法记号图例」：①食指、②中指、③无名指、④小指；p 拇指、i 食指、
  m 中指、a 无名指。说明正常看谱默认不显示左手圈号、pima 只在难处出现、切到
  「全部标注」才全显示。
- 默认 `PERFORMANCE` 仍按用户口头反馈：不显示左手圈号、pima 只留难处；`FULL`
  仍显示全部圈号/pima。没有为左右手分别增加独立开关（见已知限制）。

## 证据

- 主仓 `jvmTest`：**1633 项 0 失败**（layout 294→301、ui 106→108、ios/app 287→288）；
  三个工具模块 **35 项 0 失败**；两者合计 **1668 项 0 失败**。
- 新增布局测试：`AnnotationLevelTest` 2 例（纯六线谱隐藏五线谱/行高/小节线；横向断行
  与 `event_x` 不变）、`TabRhythmGlyphTest` 4 例（成杠三连音、未成杠三连音、普通四分不
  误标、三连音时值判定）、`TabArcGlyphTest` 1 例（TAB_ONLY 保留 TAB 弧、隐藏五线谱弧）；
  UI 测试 2 例（TAB 节奏开关跳过字形、`3` 居中）。
- 视觉回归：**33/33，0 px**；旧 31 张逐文件未变，新增 `32-tab-only`（8 小节 × 8 个八分、
  3 行、239 字形）与 `33-tab-triplet`（2 小节 13 事件、114 字形、4 个 `tuplet`）。
  基线 31→33 张、873,544→934,876 字节（单张 ≤200 KB）。
- iOS arm64 `compileKotlinIosArm64` 通过；Android debug `assembleDebug` 通过
  （需 `ANDROID_HOME=~/Library/Android/sdk`）。
- G0：A3 `1565c9f`（13 文件/758 行）通过；A7 `cd4d051`（5 文件/147 行）通过；
  A4 `c94ebf0`（6 文件/141 行）通过；A3 版本提交 `af51f00`（2 文件/4 行）通过。

## 已知限制

- A-4 的 `½↑` 推弦、预读：`contracts` 的 `Techniques` 只有 harmonic/tremolo/vibrato/
  barre/rasgueado/percussive/pizzicato，`SlurKind` 只有 H/P/slide/legato；本批不改契约，
  这两种技法仍未渲染。H/P/sl. 仍走既有 TAB 弧。
- 三连音只按 duration 推断，不读 MusicXML `<time-modification>`，不区分三连音与其他
  连音组；D-1 再做规则推断与自动修复。
- `TAB_ONLY` 不画调号/拍号（五线谱侧字形一起隐藏）；小节只在小节线分界处有竖线，
  没有行首时间签名。纯 TAB 下若需时间签名，可后续补一个放在弦名上方的位置。
- TAB 节奏开关只作用于渲染层；关闭后排版仍保留这些字形与留白，页数不变。
- A-5 没有「左手圈号单独开 / pima 单独开」的两个独立开关；「全部标注」会同时打开
  两者；`PERFORMANCE` 保持用户口头反馈的默认策略。
- 本批没有 iPad 实机/模拟器截图；证据是渲染基线、单测与两端编译。

## 下一步

- B3：B-1 双指缩放 + 平移（整页/按宽/100%）、B-2 红标人话解释。
- B4：A/B 完成后第 1 轮全量缺陷审计。
