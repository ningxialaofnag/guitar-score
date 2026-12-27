# 演奏模式外壳：踏板、常亮、防误触（T-0402）

> 角色 A4。落盘时间：2026-12-14。数字/截图来自本机 iPad Pro 13-inch (M5) 模拟器与 jvm 单元测试，
> 未在真机与蓝牙踏板上测过的地方在 §4 明说。

## 0. 一句话结论

iPad 外壳里现在有了真正的「演奏」入口：点看谱页右上角「演奏」进入按行放大的演奏视图，
自动推进、常亮、防误触锁定、蓝牙踏板/外接键盘翻行都接上了。

```
看谱页右上角「演奏」
  → 演奏模式（一行一页整宽，当前行居中高亮，上下行淡出）
  → 自动推进（读 tempo_map，行末前 2 s 滚动）
  → 展开态可：下一行/上一行/暂停自动/锁定防误触
  → 锁定时：触摸不翻行、控制条隐藏，只留「长按解锁」；踏板仍然有效
```

真机/模拟器截屏：

![演奏模式](assets/ios-performance-mode.png)
*演奏模式：第 1 / 6 行，自动推进中；顶部退出/标题/锁定，底部手动推进/暂停与踏板提示*

![锁定防误触](assets/ios-performance-locked.png)
*锁定后隐藏所有控制条与翻页手势，只留右上角长按解锁点*

## 1. 做了什么

| 能力 | 落点 | 说明 |
|---|---|---|
| 演奏模式入口 | `ios/app/.../App.kt` | 看谱页右上角「演奏」；`--performance` 启动参数可直达（无头验收用） |
| 演奏排版 | `ios/app/.../ScoreDocument.kt` | 装载时额外用 `LayoutRules.PERFORMANCE` + `LayoutMode.PERFORMANCE` 排一次；**不改 `core/layout`** |
| 演奏会话 | `ios/app/.../performance/PerformanceDocument.kt` | 持有演奏排版 + `ScoreTempoRowTiming` 行时间；`newSession()` 装配 |
| 演奏视图 | `ios/app/.../PerformanceScreen.kt` | 复用 `:ui` 的 `PerformanceScoreView`，外壳只补常亮/踏板/锁定/控制条 |
| 踏板/键盘映射 | `ios/app/.../performance/PerformanceControls.kt` | USB HID usage → 动作的纯映射表 + 会话动作分发 |
| iOS 按键入口 | `ios/host/main.swift` + `PedalBridge.ios.kt` | Swift 容器控制器重写 `pressesBegan`，把 `UIKey.keyCode.rawValue` 交给 Kotlin |
| 屏幕常亮 | `ScreenAwake.kt` + `iOS/JVM actual` | iOS 设置 `UIApplication.idleTimerDisabled`；进入打开、退出恢复 |
| 防误触 | `PerformanceScreen.kt` | 锁定后 `tap_to_advance=false`、控制条隐藏；只留长按解锁点；踏板不受影响 |
| 测试 | `commonTest/.../performance/` | 6 条控制/踏板测试 + 2 条演奏文档测试 |

### 1.1 踏板/外接键盘的映射

数值是 USB HID Keyboard/Keypad usage（`UIKeyboardHIDUsage` 同一套）：

| 键 | usage | 动作 |
|---|---|---|
| PageDown / ↓ / → / 空格 / 回车 | 0x4E / 0x51 / 0x4F / 0x2C / 0x28 | 下一行（`session.onPedalPress()`，默认暂停自动） |
| PageUp / ↑ / ← | 0x4B / 0x52 / 0x50 | 上一行（`previousManual()`） |
| Esc / P | 0x29 / 0x13 | 暂停/继续自动推进 |

未识别的键返回 `false`，Swift 侧交回系统，不吞事件。选择这些键是因为市面蓝牙翻页踏板
（iRig BlueTurn、AirTurn、Donner 等）默认大多发 PageUp/PageDown 或方向键，部分发空格/回车。

### 1.2 为什么按键入口放在 Swift 宿主

Compose 侧的焦点/按键处理依赖焦点状态，无焦点时按键可能根本到不了组合树；蓝牙踏板
是「外接键盘」，最可靠的接管点是 UIKit responder chain。Swift 宿主包一层
`PedalHostViewController`，重写 `pressesBegan`，把按键交给 Kotlin 导出的
`PedalBridge.shared.handleKey(hidUsage:)`。Kotlin 侧用 `PerformanceKeyHub` 单例把动作
分发给当前演奏会话（`DisposableEffect` 注册/注销）。一行的桥接换来的是不依赖 Compose
焦点、所有现场都能收到踏板。

### 1.3 防误触是怎么定义的

「防误触」在这张卡里落成**显式锁定**，不是识别手掌/边缘的算法：

- 未锁定：点谱面 = 下一行（`:ui` 视图原有行为），控制条可见；
- 点「锁定防误触」后：触摸不再翻行，控制条全部隐藏，只剩右上角「已锁定 · 长按解锁」；
- 必须长按约半秒才解锁，单击无效；踏板/键盘始终有效（锁的是手，不是脚）；
- 设计取舍：没有做边缘触摸拒绝/手掌识别——那需要设备上的真实触摸轨迹数据，本卡没有
  真机，硬写阈值只会假称通过；先给用户一个确定可靠的锁定开关。

## 2. 模拟器实测

```bash
bash ios/build_app.sh
xcrun simctl install booted ios/build/GuitarScore-debug.app
xcrun simctl launch booted com.guitarscore.app --open sor-op60-no1-c-major --performance
sleep 4; xcrun simctl io booted screenshot /tmp/perf1.png
sleep 12; xcrun simctl io booted screenshot /tmp/perf2.png   # 第 1 行 → 第 3 行
xcrun simctl terminate booted com.guitarscore.app
xcrun simctl launch booted com.guitarscore.app --open sor-op60-no1-c-major --performance --performance-locked
sleep 3; xcrun simctl io booted screenshot /tmp/perf-locked.png
```

实测结果：

- 启动即演奏模式，显示「第 1 / 6 行 · 自动推进中」，当前行（第 1 行）在视口中央高亮，
  上下行淡出，线距明显放大；
- 12 秒后截屏显示「第 3 / 6 行 · 自动推进中」，当前行换成第 3 行 → **自动推进在真机壳里
  生效**（不是只在 :ui 预览里）；
- 锁定运行截屏显示控制条隐藏、只留「已锁定 · 长按解锁」；
- 主线程没有因为演奏模式排版/时间源计算卡死（排版与装载仍在 `Dispatchers.Default`）。

## 3. 单元测试（jvm 目标）

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew --offline :ios:app:jvmTest
```

结果：**39 tests / 0 failures**（上一轮 31 条 + 本轮 8 条；引擎：JUnit）。

新增 `PerformanceControlsTest`（6 条）：

| 测试 | 断言 |
|---|---|
| `page_up_down_and_arrows_map_to_row_actions` | 10 个按键的 usage → 动作逐个钉死 |
| `unknown_key_is_not_swallowed` | 未知键映射 null、dispatch false |
| `pedal_next_row_moves_and_pauses_auto` | 踏板 PageDown 前进一行并暂停自动 |
| `pedal_previous_and_toggle_pause_work` | 末行按 PageUp 回上一行；Esc 从暂停恢复自动 |
| `dispatch_without_registered_session_is_unhandled` | 没有会话监听时返回 false |
| `manual_actions_pause_auto_and_auto_still_advances_by_time` | 7999 ms 不切 / 8000 ms 切（注入时钟）；手动推进后暂停自动 |

新增 `PerformanceDocumentTest`（2 条，走五首黄金集真实装载）：

| 测试 | 断言 |
|---|---|
| `every_bundled_score_has_a_usable_performance_document` | 五首全部：演奏排版行数 ≥1、行时间数=system 数、下标对齐、可建会话、线距 2.88 mm（±0.02）、一行一页 |
| `performance_layout_is_independent_of_page_layout` | 整页与演奏是两份不同排版；演奏 system 数 ≥ 整页 system 数 |

## 4. 未做 / 缺口（不要当成已通过）

1. **真机与真实蓝牙踏板没测**。本机没有可用的 Xcode.app 模拟器 GUI，`simctl` 也插不了
   硬件按键，所以 Swift `pressesBegan` → `PedalBridge` → 会话这条链只在编译期与 Kotlin
   分发层单测里验证过，真实 PageDown/PageUp 的 UIKit 投递没跑过。需要一台真机 + 一只
   蓝牙踏板做 T-0402 卡面要求的「设备实测记录」。
2. **屏幕常亮的实际效果没测**。`idleTimerDisabled=true` 的调用路径写了，模拟器不会真的
   自动锁屏，无法在无头环境里观察；真机需放置超过 30 s 看是否不锁屏。
3. **带反复的曲子行时间仍不展开反复**（继承 T-0304 已知缺口）：`ScoreTempoRowTiming`
   按记谱顺序积分，第二遍会提前推进。根治要接 `LinearTimeline` 的时间源；本卡未改。
4. **演奏模式行时间未接播放器音频**：播放与演奏模式是两条独立时间线，进入演奏模式会
   先暂停整页播放，避免两套时钟一起跑；没有做「踏板 → 播放位置跳转」的联动。
5. **防误触是锁定开关，不是手掌/边缘识别**；需要真机触摸数据后再做。
6. **鸿蒙外壳仍缺**（T-0303 遗留），踏板/常亮在鸿蒙上还没有实现。安卓已补：
   `AndroidPedalBridge`（`KeyEvent.keyCode`→USB HID usage，共用 `PerformanceKeyHub`）
   接进 `MainActivity`：根部 `focusable + onPreviewKeyEvent` 先持焦并在预览阶段收键
   （否则触屏后 Compose 会把首个 PageDown 的 DOWN 拿去请求焦点），
   `dispatchKeyEvent` 兜底；只在演奏会话注册时消费，忽略长按重复。Pixel Tablet 模拟器
   实测 PageDown 前进并暂停、触屏后首击与锁定防误触时仍有效（`android-shell.md`）。
   安卓常亮/防误触也已有；**真实蓝牙踏板仍未测**。
7. 界面按钮（演奏入口、锁定、长按解锁）在无头模拟器里没有真实点击；逻辑由测试与启动
   参数（`--performance` / `--performance-locked`）覆盖，未做 UI 自动化。

## 5. 文件清单

```
ios/app/src/commonMain/kotlin/com/guitarscore/app/performance/PerformanceDocument.kt   （新）
ios/app/src/commonMain/kotlin/com/guitarscore/app/performance/PerformanceControls.kt   （新）
ios/app/src/commonMain/kotlin/com/guitarscore/app/PerformanceScreen.kt                 （新）
ios/app/src/commonMain/kotlin/com/guitarscore/app/ScreenAwake.kt                       （新，expect）
ios/app/src/iosMain/kotlin/com/guitarscore/app/ScreenAwake.ios.kt                      （新，actual）
ios/app/src/jvmMain/kotlin/com/guitarscore/app/ScreenAwake.jvm.kt                      （新，actual 空实现）
ios/app/src/iosMain/kotlin/com/guitarscore/app/PedalBridge.ios.kt                      （新）
ios/host/main.swift                                                                   （改：PedalHostViewController）
ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt                              （改：演奏入口/启动参数）
ios/app/src/iosMain/kotlin/com/guitarscore/app/MainViewController.kt                   （改：启动参数）
ios/app/src/commonMain/kotlin/com/guitarscore/app/ScoreDocument.kt                     （改：performance 字段）
ios/app/src/commonTest/kotlin/com/guitarscore/app/performance/*.kt                     （新，测试）
docs/handoff/assets/ios-performance-mode.png / ios-performance-locked.png              （截图）
```
