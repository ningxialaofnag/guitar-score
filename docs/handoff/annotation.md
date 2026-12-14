# 手写笔批注层与坐标同步（T-0403）

> 角色 A4。落盘时间：2026-12-14。证据来自本机 iPad Pro 13-inch (M5) 模拟器（iOS 26.5）与 jvm 单元测试；
> 没有真机、没有 Apple Pencil，真实笔延迟与手势输入没测过的地方在 §4 明说。

## 0. 一句话结论

看谱页多了一层真正的批注：点「批注」进入批注模式后在谱面上落笔，墨迹以
**「字形锚点 + 逻辑像素相对偏移」**存成 `Documents/Annotations/<score_id>.msa`；
重启应用后墨迹仍在；缩放 100% → 150% 时墨迹仍贴在同一个符头上。

```
看谱页工具条：－ 缩放 100% ＋ | 批注（中）| 撤销 | 清除本页
  └─ 批注模式：覆盖层接收指针 → 逆变换为逻辑坐标 → 锚定最近字形 → 存相对偏移
       └─ 墨迹独立于渲染容器绘制，每帧重新解析锚点；变换只取 renderer.currentTransform()
```

![批注模式 100%](assets/ios-annotation-demo.png)
*100%：批注模式打开，工具条出现「撤销 / 清除本页」；演示笔画锚在第一个音符头的符头上*

![批注 150% 缩放](assets/ios-annotation-zoom150.png)
*150% 缩放：同一笔仍贴在同一个符头上（画面按页面宽度放大、可横向滚动）*

![重启后仍在](assets/ios-annotation-persisted.png)
*不带任何调试参数重启后：墨迹仍在（不再显示「批注中/撤销/清除」，批注关闭时只展示）*

## 1. 做了什么

| 能力 | 落点 | 说明 |
|---|---|---|
| 批注模型 / 锚定 / 变换 | `ios/app/.../annotation/AnnotationModel.kt` | 笔画只存锚点字形标识 + 相对偏移；逻辑↔设备只经 `Transform`；锚点解析与失锚判定；四类同步事件通道；纯函数编辑（加/撤销/清页/全清） |
| 文件格式与编解码 | `ios/app/.../annotation/AnnotationCodec.kt` | `MSA1` 行文本；坏文件/坏版本返回 null，不崩 |
| 持久化 | `annotation/AnnotationStore.kt` + `iosMain`/`jvmMain` actual | iOS `Documents/Annotations/<score_id>.msa` 原子写；jvm 临时目录仅测试 |
| 覆盖层视图 | `annotation/AnnotatedPageView.kt` | 谱面 Canvas（`ScoreRenderer`）+ 独立批注覆盖层 Canvas；指针输入消费、实时墨迹、每帧重锚 |
| 看谱页装配 | `App.kt` | 批注开关、撤销、清除本页、缩放档位（100/125/150/200%）、自动保存；批注模式关闭时仍展示已存墨迹 |
| 调试启动参数 | `App.kt` / `MainViewController.kt` | `--annotation`、`--annotation-demo`、`--zoom 1.5`（无头模拟器验收用） |
| 演示笔画 | `annotation/AnnotationDemo.kt` | 走与真实输入同一条 builder 管线，锚在第一个音符头 |
| 测试 | `commonTest/.../annotation/AnnotationTest.kt` | 新增 14 条 |

### 1.1 层结构：覆盖层不进渲染容器

```
AnnotatedPageView（同一块谱页区域）
└─ Box
   ├─ Canvas ①  谱面：renderer.withTarget { page.systems.forEach { renderer.draw(it, xform) } }
   │              └─ 渲染容器 ScoreRenderer，唯一写 transform 的地方
   └─ Canvas ②  批注覆盖层：读 renderer.currentTransform() 画墨迹
                  └─ pointerInput 只挂在 ② 上（仅批注模式）
```

- `:ui` 的 `ScorePageView` 把 `renderer` 藏在内部，没有把 `currentTransform()` 暴露出来；
  A4 的写权不含 `:ui`，所以在 A4 外壳里直接组合公开的 `ScoreRenderer` +
  `DrawScopeRenderTarget`（两者都是 `:ui` 的公开 API），由**同一个 renderer 实例**
  给 ① 绘制、给 ② 回传变换。没有第二套坐标计算，也没有改 `:ui`。
- `currentTransform()` 在契约里的语义是「最近一次 `draw` 的变换」；② 的每次绘制和
  每个指针事件都重新调用它，不按屏幕宽度/DPR/逻辑尺寸自行推算。
- 「原生覆盖层」在这里的落地是：**独立的 Skia 画布层，位于 `ScoreRenderer` 容器之外**。
  它仍是 Compose Canvas（不是 UIKit 子视图），因为本项目渲染容器本身是自研 Skia 画布、
  不是 WebView；如果将来渲染容器换成外部视图，覆盖层需要改成平台原生视图。

### 1.2 坐标与锚点

| 步骤 | 实现 |
|---|---|
| 指针 → 逻辑 | `AnnotationCoordinates.toLogical(xform, x, y)`：`(device - translate) / scale`，`xform` 只来自 `renderer.currentTransform()` |
| 找锚点 | 点到字形包围盒距离最小；同距时优先级 `notehead` > `rest` > 其它带 `event_linear_index` 的字形 > 谱线/小节线，再按面积小、`glyph_id` 排序 |
| 存什么 | `AnnotationAnchor(pageIndex, systemIndex, glyphId, glyphKind, glyphEventIndex)` + 每个点相对**锚点字形左上角**的 `(dx, dy)` 逻辑像素 + 笔宽（逻辑像素） |
| 重画 | 每帧用当前排版解析锚点，`逻辑点 = 当前 glyph.x/y + 相对偏移`，再经 `xform` 到设备；`glyph_id` 不中时按「同 `event_linear_index` + 同 kind」回退；都不中计入失锚、不猜测位置 |

文件里**没有屏幕坐标字段**，存不下屏幕绝对坐标。实测存盘样例（模拟器生成）：

```
MSA1
score sor-op60-no1-c-major
stroke 1 0 0 s0-g13 notehead 0 4286209086 2.6 4
p 4.602000000000004 3.7049999999999983
...
endstroke
```

（`s0-g13` = 第 0 行第 13 个字形，类型 `notehead`，关联事件 0；偏移量在逻辑像素里。）

### 1.3 四类同步事件

`AnnotationSyncBridge` 是双向通道，覆盖 `ZOOM / SCROLL / PAGE_TURN / MODE_SWITCH`：

| 事件 | 视口层 → 覆盖层 | 覆盖层 → 视口层 |
|---|---|---|
| ZOOM | 缩放按钮/`--zoom` 后触发；覆盖层刷新重绘并读新 transform | 预留（本卡无覆盖层发起的缩放） |
| SCROLL | 纵向/横向滚动值变化时触发；覆盖层只需按同一 transform 重绘 | 预留 |
| PAGE_TURN | `pageIndex` 变化或自动翻页时触发；覆盖层丢弃未抬笔的半截笔画 | 预留 |
| MODE_SWITCH | 批注开关/进出演奏模式时触发；覆盖层取消进行中的笔画 | 覆盖层在落笔/抬笔时发；视口层据此禁用翻页按钮、显示「书写中…」 |

`AnnotationSyncEvent` 四个事件都做了双方向投递单测（见 §2.1）。

### 1.4 输入与保存

- 批注模式下覆盖层 `pointerInput` 消费 down/move/up；父级 `verticalScroll` 收不到拖动，
  画墨迹不会滚动页面；不在 `ScoreRenderer` 的 `draw` 函数里处理任何事件。
- 相邻点逻辑距离 < 0.35 px 的抖动被过滤；只点一下也会成圆点。
- 「撤销」只撤当前页最后一笔；「清除本页」清当前页；全清（接口级）在编辑纯函数里提供。
- 文档变化后异步保存（`Dispatchers.Default`）；全部清空即删除 `.msa` 文件；
  读取失败/坏文件按「没有批注」打开；写失败工具条显示「批注未保存」，不静默吞掉。
- 载入完成前不写盘，避免用空文档覆盖已有批注。

## 2. 验证证据

### 2.1 jvm 单元测试

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew --offline :ios:app:jvmTest
# 53 tests / 0 failures（新增 AnnotationTest 14 条）
```

| 测试 | 断言 |
|---|---|
| `nearest_anchor_resolves_to_itself_and_reproduces_the_logical_point` | 最近锚点解析回同一字形；锚点+偏移还原逻辑点误差 ≤1e-9 |
| `builder_keeps_stroke_scale_invariant_and_anchor_identity_constant_across_zooms` | 5 组 `Transform`（0.75/1.0/1.25/1.5+平移/2.0+平移）下锚点不变、偏移逐项相等、还原逻辑点误差 ≤1 逻辑像素 |
| `stroke_offsets_are_relative_to_the_anchor_not_the_screen` | scale=2 + translate 下存的仍是逻辑偏移（<100 逻辑像素），不是设备坐标 |
| `rebuilding_the_same_score_keeps_the_anchor_and_does_not_drift` | 同一 MusicXML 重新装载后锚点字形 id/x/y 不变、逻辑点不漂 |
| `compound_annotations_are_not_valid_so_they_do_not_overwrite_anything` | 空页无锚点、空构建返回 null、跨页无锚不抛 |
| `codec_round_trips_all_fields_and_rejects_corrupt_files` | 两笔/空文档往返相等；头部/字段/点数/结束标记坏的 6 种输入全返回 null |
| `platform_store_saves_loads_and_clears_a_score` | 真实 jvm actual 存/取/清往返 |
| `safe_annotation_id_strips_path_separators` | `../../etc/passwd` 被净化为单层文件名 |
| `editing_undo_clear_and_ids_are_scoped_per_page` | 撤销/清页只影响当页；下一笔 id 递增；无笔画页撤销幂等 |
| `sync_bridge_delivers_all_four_events_in_both_directions` | 4 事件 × 2 方向全部送达；解绑后不再收 |
| `overlay_paths_use_renderer_transform_and_report_lost_anchors` | 覆盖层折线 = 逻辑点经 `Transform`；失锚计数；其它页跳过 |
| `demo_stroke_is_anchored_and_resolves_on_both_layouts` | 演示笔画锚到 `notehead`（不是更小的加线盒），重载后不漂 |
| `launch_arguments_parse_annotation_flags_and_zoom` | `--annotation` / `--annotation-demo` / `--zoom` 合法/越界解析 |
| `input_to_anchor_pipeline_fits_well_inside_the_50ms_budget` | 真实黄金集排版上的纯计算管线耗时 |

**延迟量级**（jvm，真实黄金集布局，2000 个指针点 / 50 笔）：

```
annotation bench: input=0.0035 ms/point (budget 50 ms), overlay(frame)=0.915 ms for 50 strokes (2000 points)
```

即「设备坐标 → 逻辑坐标 → 找锚点 → 追加偏移 → 成形」约 0.003 ms/点，
覆盖层整页重锚（50 笔 2000 点）约 0.9 ms，远小于一帧（60 Hz 约 16.7 ms）与 50 ms 预算。
**注意**：这里量的是纯计算管线，不含触摸采样、Compose 重组/绘制、屏幕扫描输出。

### 2.2 模拟器实测

```bash
bash ios/build_app.sh
xcrun simctl install booted ios/build/GuitarScore-debug.app
xcrun simctl launch booted com.guitarscore.app --open sor-op60-no1-c-major --annotation --annotation-demo
xcrun simctl io booted screenshot /tmp/anno/anno-100.png
xcrun simctl launch booted com.guitarscore.app --open sor-op60-no1-c-major --annotation --zoom 1.5
xcrun simctl io booted screenshot /tmp/anno/anno-150.png
xcrun simctl launch booted com.guitarscore.app --open sor-op60-no1-c-major
xcrun simctl io booted screenshot /tmp/anno/anno-persist.png
```

- 100%：批注模式工具条出现「批注中 / 撤销 / 清除本页」；演示笔画从第一个符头中心起笔。
- 150%：屏幕「缩放 150%」，同一笔仍贴在同一个符头（与 100% 截图对照）。
- 重启（不带 `--annotation`、`--annotation-demo`、`--zoom`）：墨迹仍在，工具条只留「缩放 / 批注」。
- 应用容器 `Documents/Annotations/sor-op60-no1-c-major.msa` 254 字节，内容见 §1.2，
  锚点是 `notehead`，不是屏幕坐标。

## 3. 边界与取舍

- **锚点选字形而不是页面坐标**：页内任意滚动/缩放只改变 `Transform`，不改变字形在逻辑
  页内的坐标；重新排版（规则/字体版本变化）时靠 `glyph_id + kind` 或事件序号回退匹配。
  都不中时整笔跳过并计入 `lostAnchors`，不强行画在旧位置。
- **变换只从 `currentTransform()` 来**：覆盖层没有 `size.width / viewport.width` 这类
  自算逻辑；缩放档位只改视口层页面宽度，`Transform` 仍由渲染层在 `draw` 时产生并回传。
- **为什么用 `ScoreRenderer` 而不是 `ScorePageView`**：后者不暴露 renderer 实例；
  在 A4 写权内（不改 `:ui`）要满足「变换由渲染层回传」，只能在外壳里同时管
  ① 渲染与 ② 覆盖层。这是外壳层的组合，不新增坐标来源。
- **批注模式接受所有指针类型**（手指也会画）：模拟器没有 Apple Pencil 事件，只允许
  `PointerType.Stylus` 会让模拟器完全无法验收；真机上的手掌拒绝另做（未做）。

## 4. 未达标 / 待真机

- **真实笔输入延迟未测**：无头模拟器不能注入触摸/Apple Pencil（`simctl io` 只有截图/录屏；
  本机没有 `idb`/`cliclick`，Simulator.app GUI 不可用）。`pointerInput` 手势路径只做了编译
  与代码走查；演示笔画走的是同一条 builder 管线，但不是真实指针事件。
  已量的是纯计算（0.0035 ms/点、0.9 ms/帧），**不含触摸采样与上屏**；50 ms 的视觉延迟
  需要在真机 + Apple Pencil 上用仪器测。
- **手势/按钮没在模拟器上点过**：「撤销 / 清除本页」的状态变更由纯函数单测覆盖，
  但按钮点击未在无头模拟器触发；滚动手势与画墨迹的互斥同理（靠消费事件实现，未实点）。
- **缩放/翻页后的锚点保持**：变换单测覆盖 0.75–2.0× 与平移；模拟器演示了 100%↔150%。
  「翻页后锚点保持」由跨页过滤与重建单测覆盖；黄金集当前曲目页数少，未在模拟器演示多页翻页。
- **布局规则升级后的锚点迁移**：实现了按事件序号 + kind 的回退查找，但没有跨规则版本
  实测；`lostAnchors` 目前只在纯函数里统计，界面没有显示失锚提示。
- **批注与演奏模式/导出/同步**：演奏模式不显示批注，导出 PDF/图片不含批注，
  没有多设备同步；没有橡皮擦、重做、笔色/笔宽选择；撤销范围仅当前页最后一笔。
- **手掌防误触不覆盖批注模式**：批注模式接受所有指针（见 §3）；演奏模式的锁定开关
  不作用于看谱页。
- **安卓/鸿蒙**：仍没有外壳；这一层是 `ios/app` 的 commonMain，理论上可复用，但未接。

## 5. 文件清单

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/annotation/AnnotationModel.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/annotation/AnnotationCodec.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/annotation/AnnotationStore.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/annotation/AnnotatedPageView.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/annotation/AnnotationDemo.kt`
- `ios/app/src/iosMain/kotlin/com/guitarscore/app/annotation/AnnotationStore.ios.kt`
- `ios/app/src/jvmMain/kotlin/com/guitarscore/app/annotation/AnnotationStore.jvm.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/annotation/AnnotationTest.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`（工具条、缩放、批注状态与自动保存）
- `ios/app/src/iosMain/kotlin/com/guitarscore/app/MainViewController.kt`（启动参数透传）
- `docs/handoff/assets/ios-annotation-demo.png`
- `docs/handoff/assets/ios-annotation-zoom150.png`
- `docs/handoff/assets/ios-annotation-persisted.png`
