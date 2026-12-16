# 整改 B12：用户反馈——六线谱收紧、节奏线缩短、弦名统一、看谱只竖屏（2026-12-16）

> 触发：用户 2026-12-16 深夜在 iPad 上看谱后的四条直接反馈：
> ① 六线谱六条线之间离得太远，要跟五线谱接近；② 六线谱下方节奏线太长；
> ③ 弦名 `e B G D A E` 一小写五大写不统一；④ 看谱只竖屏，横屏只留给设置/操作。
> 本轮只改排版规则与看谱方向策略，不改 `contracts/`、不改识别/导出/备份格式。

## 一、排版（`core/layout`）

| 项 | 整改前（A-1） | 整改后 | 原因 |
|---|---:|---:|---|
| 六线谱弦距 `tab_string_spacing_spaces` | 2.40 | **1.60** | 向五线谱 1.0 space 线距靠拢 |
| 文字 em `text_font_height_spaces` | 1.75 | **1.50** | 文字盒必须装进 1.6 弦距，否则相邻弦品位数字会被避让推开 |
| 文字估宽 `text_char_width_spaces` | 0.84 | **0.72** | 与字号同比 |
| TAB 节奏符干 `TAB_STEM_LENGTH_SPACES` | 4.40（`max(3.5, 3.9+0.5)`） | **2.60** | 用户反馈太长 |
| TAB 符尾缩放 `TAB_FLAG_SCALE` | 1.00 | **0.60** | 缩短符干后仍不压住品位数字 |
| 弦名 | `e B G D A E` | **`E B G D A E`** | 用户要求统一大写（未用单个 `TAB` 方案） |

- 规则版本 `layout-rules/1.23.0` → **1.24.0**，演奏预设同步
  `1.24.0-space2.88mm`；引擎 `layout-engine/0.36.0` → **0.37.0**。
- 200 小节竖屏夹具：每页 systems **5 → 7**；1.0 space 反事实对照 7 → 8。
  `content_height_spaces` 20 → **16**（4 谱表 + 4 间隙 + 8 六线谱），
  实际 pitch 约 28.05 → **22.125 space**。
- TAB 符尾 token 用通用前缀 `scale:600:eighth_down`；`ui/SystemPainter` 支持
  `scale:` 与既有 `grace:` 前缀；排版盒高也按缩放后高度发。
- 旧视觉基线 33 张全部重出；已逐张生成，视觉回归 33/33、0 px。

## 二、看谱只竖屏

- `ReaderScreen` 固定单页：删除 `pageIndex` 双页对开分支、`isLandscape` 自动判定、
  阅读页 `spreadOverride`、工具栏「双页」按钮、显示选项「页面布局」组；
  `--spread` / `--single-page` 调试参数一并移除（纯函数 `ReaderSpread` 及其测试保留）。
- 新增 `ReadingOrientation.kt`（commonMain expect）：
  - iOS：`NSNotificationCenter` 发 `GuitarScoreReadingOrientationChanged`
    （`portrait=true/false`）；Swift 宿主 `SceneDelegate` 注册监听，更新
    `PedalHostViewController.supportedInterfaceOrientations`（读谱时只允许竖屏），
    并在进入读谱时调用 `UIWindowScene.requestGeometryUpdate(.iOS(interfaceOrientations: .portrait))`。
  - Android：`Activity.requestedOrientation` 读谱时 `SCREEN_ORIENTATION_PORTRAIT`，
    离开恢复 `UNSPECIFIED`。
  - jvm：空实现。
- `Info.plist` 增加 `UIRequiresFullScreen = true`：iPad 分屏/侧拉会忽略方向限制，
  必须全屏才能保证看谱锁定竖屏。
- `GuitarScoreApp`：`selected != null`（看谱页）时 `setReadingPortraitLock(true)`，
  离开时解除；曲库、设置、工具等非看谱页可按设备旋转；原乐谱/队列浮层盖在看谱页上时
  仍保持竖屏。

## 三、验证（2026-12-16 23:48–00:05）

- `./gradlew jvmTest`：**1690 项 0 失败**（`core/layout` 302、`ios/app` 342、`ui` 110 等）。
- 三个工具模块：**35 项 0 失败**（19 + 3 + 13）。
- `bash _ci/visual-check.sh`：**33/33、0 px**；33 张基线全部按新规则重出。
- `:ios:app:compileKotlinIosArm64` 通过；`MODE=release bash ios/build_app.sh` 通过
  （模拟器 release 已安装启动，见
  [iPad 模拟器曲库/看谱截图](assets/rectification-b12-ipad-sim-score.png)）。
- `:android:androidApp:assembleDebug` 通过。
- `bash ios/sign_and_install.sh`：**Release 真机包构建成功并安装成功**
  （`App installed: com.guitarscore.app`）；随后 `devicectl process launch` 返回
  `Locked`（设备锁屏），真机启动、方向锁定与点击验收尚未完成。
- G0：A3 `b79df98`（13 文件/171 行，含视觉）、A7 `e6fa965`（33 图/0 行）、
  A4 `ccc4fd8`（10 文件/229 行）均通过。

## 四、已知限制 / 待验

- **iPad 真机待验**：设备在安装后锁屏；需解锁后运行
  `xcrun devicectl device process launch --device 00008103-001C38AA2223001E --terminate-existing com.guitarscore.app -- --open mx-c6e717c66632b24aeba76018421c3b8d`
  看横屏时是否自动转竖屏、弦距/弦名/节奏线的真机观感。模拟器不能注入方向/触摸。
- 方向锁只覆盖看谱页（含演奏/批注/编辑/校准和其上的原乐谱/队列浮层）；
  校对页（OMR）仍保持原方向策略，没有纳入本轮。
- 单页看谱后，双页对开不再是用户可见功能；`ReaderSpread` 双页纯函数与测试仍在
  （历史/排版 `LayoutMode.SPREAD` 仍保留），但 UI 已不再暴露。
- 六线谱弦距由 2.4 收紧到 1.6、文字 em 由 1.75 降到 1.5；若真机仍觉得数字过小或
  弦距想更贴近五线谱，下一批只需调这两个规则并重出视觉基线。
- 用户此前的 AUDIT-2 剩余项（P2-9 多页 SourceLink、P2-12 原乐谱全量解析、
  R-1/R-2/R-5）仍未处理，本轮未顺带修改。
