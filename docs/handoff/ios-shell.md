# iPad 客户端外壳（T-0303）—— 交接说明

> 角色 A4。落盘时间：2026-12-14。所有结论都在本机 iPad Pro 13-inch (M5) 模拟器上跑过，
> 不是效果图。

## 0. 一句话结论

iPad 外壳已经能在模拟器里**从曲库点进一首曲子并整页看谱**：

```
GuitarScore-debug.app（2064×2752 设备像素）
曲库 5 首内置公有领域示范曲 → 选曲 → MusicXML 解析 → 展开 → 求解指法 → 排版 → ScorePageView
```

两张界面图（都是模拟器截屏，`xcrun simctl io booted screenshot`）：

[![曲库](assets/ios-library.png)](assets/ios-library.png)
*曲库：五首内置曲目，带作曲家与调性/拍号/小节数*

[![整页看谱](assets/ios-reader.png)](assets/ios-reader.png)
*看谱：Adelita（Máyurca），第 1/1 页 · 2 行 · 16 小节，底部翻页条*

## 1. 交付了什么

| 层 | 位置 | 内容 |
|---|---|---|
| 应用装配 | `ios/app/.../ScoreDocument.kt` | `MusicXml → Score → Timeline → FingeringSolverImpl → ScoreLayoutEngine`，参数取契约默认（束宽 64 / 3 候选 / 400 ms / 48 手型） |
| 曲库 | `ios/app/.../Library.kt` | 五首内置条目（标题/作曲家/说明）＋ `readBundledAsset` 平台缝 |
| 界面 | `ios/app/.../App.kt` | 曲库列表、整页看谱、翻页条；只调 `:ui` 的 `ScorePageView`，不算任何坐标 |
| iOS 入口 | `ios/app/.../MainViewController.kt` | `ComposeUIViewController { GuitarScoreApp() }`；读启动参数 `--open <id>` |
| Swift 宿主 | `ios/host/main.swift` | 只做「把控制器放进 UIWindow」；不建 Xcode 工程 |
| 组装脚本 | `ios/build_app.sh` | `./gradlew :ios:app:linkDebugFrameworkIosSimulatorArm64` → `swiftc` 链接静态 framework → 组装 `.app` → ad-hoc 签名 |
| 单元测试 | `ios/app/src/commonTest/.../AppShellTest.kt` | 6 个（见 §3） |

不新建业务模块依赖：`:ios:app` 是**装配层**（与 `:ui:preview`、`:tools:score-lint` 同性质），
`:ui` 的依赖表没动（仍然看不见 `:core:semantic` / `:core:musicxml`，F-04 仍在类型上成立）。

## 2. 为什么这样切

```
:ios:app → :ui（ScorePageView / 渲染）
         → :core:musicxml → :core:semantic → :core:fingering → :core:layout → :contracts
         → :core:theory（KbHandle 的指板表）
         ✗ 不依赖 :ui:preview（那是桌面预览程序）
```

- 曲库元数据**写死在 `LibraryEntry` 列表**，不解析 README：`.md` 不进应用包，且标题/作曲家
  必须与曲谱文件一起版本化。
- 五首曲谱就是 `core-test/golden/scores/*.musicxml`，由 `build_app.sh` 拷进 `.app/Scores/`；
  jvm 测试目标由 `jvmProcessResources` 以同样路径挂进 classpath，两个目标走同一份 `readBundledAsset`。
- 求解在 `withContext(Dispatchers.Default)` 里跑，**不在主线程调 solve**（A4 角色禁令）。

## 3. 实测证据

### 3.1 单元测试（jvm 目标，桌面跑）

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew --offline :ios:app:jvmTest
```

| 测试 | 断言 |
|---|---|
| `entries_have_unique_ids_and_bundled_assets` | 5 个 id 唯一；每首 `Scores/<id>.musicxml` 能读到且非空 |
| `unknown_id_and_missing_asset_are_null_not_crash` | 未知 id / 缺资源返回 null |
| `every_bundled_score_builds_a_nonempty_layout` | **五首全部**能装出 ≥1 页、≥1 行、非空字形、时间轴非空、16 小节、候选数 1..3 |
| `malformed_musicxml_fails_loudly_instead_of_returning_an_empty_score` | 坏输入抛 `ParseException`，不返回空谱 |
| `parses_open_flag_with_score_id` / `no_flag_or_missing_value_returns_null` | `--open` 解析 |

结果：**6 tests / 0 failures**（含五首全量求解，整个用例 0.4 s）。

### 3.2 模拟器实跑

```bash
bash ios/build_app.sh
xcrun simctl install booted ios/build/GuitarScore-debug.app
xcrun simctl launch booted com.guitarscore.app                 # 曲库屏
xcrun simctl launch booted com.guitarscore.app --open tarrega-adelita-e-minor  # 直接进看谱屏
xcrun simctl io booted screenshot /tmp/iosapp/reader2.png
```

- 设备：iPad Pro 13-inch (M5) 模拟器，iOS 26.5，截屏 2064×2752；
- 曲库屏 5 条目全显示，最长标题正常截断；
- 看谱屏：Sor Op.60 与 Adelita 都能排出整页（五线谱 + 六线谱 + 品位数字/圈号/pima）；
  底部显示「第 1 / 1 页 · 2 行 · 16 小节」，翻页按钮在单页时置灰。

### 3.3 踩到的坑

1. **安全区**：`ComposeUIViewController` 的内容默认铺满整屏，不退让会和状态栏时间叠字
   （实测第一版标题与「17:03」重叠）。修法：两个屏根 Column 都 `.windowInsetsPadding(WindowInsets.safeDrawing)`。
2. **iOS 必须把资源拷进 `.app`**：`Bravura.otf` 与 `Scores/` 由 `build_app.sh` 拷贝；
   `commonMain/resources` 不会自动进包（与 `renderer.md` §2.3 的结论一致）。
3. **`Info.plist` 必须有 `CADisableMinimumFrameDurationOnPhone`**（CMP iOS 启动校验，缺了崩；
   同时是 120 Hz 开关）。
4. **Kotlin 顶层函数导出到 Swift**：文件名决定 ObjC 类名。`MainViewController.kt` → `MainViewControllerKt.MainViewController()`。
5. **KDoc 里写 `scores/*.musicxml` 会打断注释**：Kotlin 块注释可嵌套，`/*` 在 KDoc 里会开一个新注释。

## 4. 怎么跑 / 怎么复核

```bash
cd ~/看谱软件/guitar-score
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew --offline :ios:app:jvmTest        # 6 个测试
bash ios/build_app.sh                        # 出 ios/build/GuitarScore-debug.app
xcrun simctl install booted ios/build/GuitarScore-debug.app
xcrun simctl launch booted com.guitarscore.app
```

`ios/build/` 是构建产物（已在 .gitignore 外——**没有提交**，每台机器自己生成）。

## 5. 已知缺口（别当成已解决）

1. **只有 iPad 模拟器包**：安卓外壳、鸿蒙外壳没做；真机 `.app` 需要 Apple 开发者签名（属 T-0603）。
2. **曲库是只读的内置曲目**：没有用户导入（文件选择器 / iCloud / Files），也没有持久化的
   用户曲库目录与 ADR-006 的单曲存储格式。
3. **交互没有点过**：模拟器在无头模式下拿不到点击注入，验收用 `--open <id>` 直达看谱页；
   `clickable` 的点击导航只在桌面同款 Compose 组件上验证过。
4. **只有整页看谱**：演奏模式（T-0304）与指法编辑面板（T-0305）的组件已经在 `:ui`，
   但外壳里还没有入口把它们挂上去。
5. **横屏 / 双页 / 深色** 都没做；`UISupportedInterfaceOrientations~ipad` 已声明横屏但未验证。
6. 性能数字只到「桌面 jvm 测试一次五首合计 0.4 s」和模拟器肉眼流畅，没有真机帧时间。
