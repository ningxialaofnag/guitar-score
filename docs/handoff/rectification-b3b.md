# 整改 B-3b：看谱页缩放 + 双指（2026-12-16）

> 范围：看谱页 `App.kt` 的 `PagePane`/`ReaderToolsBar`，新增 `ReaderZoom.kt`。
> 本批补完 B-1 的看谱页部分，并把 B-3a 校对页的双指缩放/双指平移补做了机器验证。

![iPad 模拟器 release：按宽 196%（整页/按宽/100%/−/＋）](assets/rectification-b3b-ipad-reader.png)

![Android 模拟器：双指从 86% 缩到 151%](assets/rectification-b3b-android-pinch.png)

## 改动

- 看谱页工具条新增 **整页 / 按宽 / 100% / − / ＋**，右侧显示当前百分比。
  - **按宽**：`zoom = 1.0`，每页铺满所在页槽宽度。
  - **整页**：在按宽基础上取 `min(1, 视口高度/页面高度 ÷ 按宽缩放)`；竖屏视口比页面更“瘦长”时按宽已经能放下整页，整页就是 1.0。
  - **100%**：1 个排版像素对 1 个物理像素；高密度屏上会比按宽小。
  - **−/＋**：每次 ×/÷ 1.25；缩放范围 0.25–4 倍按宽。
  - 读数按物理像素/排版像素计算，与校对页 100% 口径一致；因此同一台设备上“按宽”可能显示 121%（Android 2560 宽）或 196%（iPad 模拟器），不再是以前的相对 100%。
  - 原来的 `1.0/1.25/1.5/2.0` 离散档位与 `nearestZoomIndex` 移除；`--zoom` 启动参数仍按“按宽倍数”解释。
- 页面槽宽度由 `onSizeChanged` 实测：单页、双页左右槽、练习/编辑侧栏旁的单页槽各自上报，
  整页/按宽/100% 用真实可用宽度计算，不再用整屏宽度估算。
- `PagePane` 加入双指手势：
  - 两指距离增量修改 `zoom`（通过 `onZoomChange` 回写 `readerZoom`，并照旧发
    `AnnotationSyncEvent.ZOOM`）；
  - 两指质心增量滚动水平/垂直视口（`scrollTo`），实现双指平移；
  - 单指不消费，滚动手势/笔迹处理保持原样；进入双指后消费两指事件，抬手不产生误触。
- 批注层不直接使用 `zoom`：仍由 `AnnotatedPageView` 的绘制 `Transform` 和
  `AnnotationSyncBridge` 重锚；缩放事件与原按钮路径一致。

## 验证

- 新增 `ReaderZoomTest` **6 例**：整页在宽视口按高度贴紧、瘦高视口保持按宽、0.25 下限、
  100% = 1 排版 px/物理 px、双页 100% 翻倍、实际百分比、步进夹取。
  `:ios:app:jvmTest` **295→301**；全仓 `./gradlew jvmTest` **1715 项 0 失败**。
- 视觉回归 **33/33、0 px**；iOS arm64 / Android debug 编译通过。
- iPad Pro 13 英寸模拟器（iOS 26.5，release）：
  `simctl launch … --open sor-op60-no1-c-major` 加载成功，工具条显示
  `整页 | 按宽(高亮) | 100% | − 196% ＋`，页面按宽铺满（截图）。
- Android Pixel Tablet API 36（2560×1600，debug）真实输入：
  - 系统负载降到约 4 后打开 `sor-op60-no1-c-major` 成功，工具条按宽 121%；
    点整页 → 86%，点 100% → 100%，点按宽 → 121%；
  - 用 `sendevent /dev/input/event1` 注入两指（先做单指点“整页”确认坐标映射）：
    86%→151%（两指距离 400→700 px，比例 1.75，显示 86×1.75≈151%），
    两指整体左移 300 px 后谱面横向滚动、倍率保持 151%；
  - 同样在**校对页**注入两指：130%→260%（距离比例 2.0），两指整体左移 300 px 后
    谱面横移、倍率保持 260%（截图）；
  - 全程单指轻点音符/品位弹层仍正常（B-3a 回归）。
- 证据图：`rectification-b3b-android-whole.png`、`rectification-b3b-android-100.png`、
  `rectification-b3b-android-pinch.png`、`rectification-b3b-android-pan.png`、
  `rectification-b3b-proof-pinch.png`、`rectification-b3b-proof-pan.png`。

## 已知限制

- **400 ms 求解硬预算受系统负载影响**：本次在系统 load 8–15 时，Android debug 与
  iPad 模拟器 debug 打开任何内置曲目都报
  `加载失败：solve exceeded its hard budget of 400ms (elapsed 401ms)`；
  load 降到约 4 后 Android debug 成功、iPad release 成功。这是既有性能/预算问题，
  不是 B-3b 引入；后续需要处理（例如在可接受范围内放宽或按实测页数/设备给预算）。
- 看谱页的批注墨迹在**双指**缩放下未单独做视觉回归；已有 `AnnotationSyncBridge`
  的变换不变性测试与按钮缩放证据，但本批没有在模拟器上落笔再捏合比对墨迹。
- 双页模式下单页屏仍占左页槽、右页留白（既有行为）；“整页”只放进该页槽，不会
  把单页居中到整屏。
- 100% 现在按物理像素/排版像素计算，可能明显小于“按宽”；旧文档/截图中“缩放 150%”
  的读数口径与现在不同（行为：按宽倍数不变，读数换成实际比例）。
- 未在 iPad 真机点验；iPad 模拟器只能截图，双指与按钮点击由 Android 真输入/注入验证。
