# 真机签名与安装路径（T-0303 / T-0007 / T-0603）

> 状态（2026-12-15 21:55）：签名与安装路径已打通（§7），iPadOS 27 启动闪退已修（§9），
> 采集已从 tap 换成 `AVAudioSinkNode` 并真机实测 **每块 256 帧 / 采集→回调 7.8 ms**（§10）；
> 声学回环（扬声器→麦克风）真机实测 **两轮均 5/5 次检出，调用 play()→麦克风捕获中位
> 32.9 ms / 29.7 ms**（§11）。蓝牙路由与真实琴弦复验仍未测（需外部设备/用户拨弦）。
> §1–§6 是等待期记录，最新结论以 §7–§11 为准。

## 1. 已完成（真机连上之前）

### 1.1 Xcode 工程（只做「签名壳」）

- 新增 `ios/xcode/project.yml`（由 XcodeGen 2.46.0 生成并入库 `GuitarScore.xcodeproj`），
  目标 `GuitarScore`：`ios/host/main.swift` 作为入口，链接 Kotlin 静态 framework
  `GuitarScoreApp`（按 Debug/Release 取 `debugFramework` / `releaseFramework`）与
  `onnxruntime`（静态）。
- 两个 Run Script 阶段：
  1. `Build Kotlin framework`：按配置调用 `:ios:app:link{Debug,Release}FrameworkIosArm64`；
  2. `Stage app resources`：调用 `ios/stage_resources.sh`，与 `build_app.sh` 共用同一份资源清单
     （Bravura、五首 Golden 曲库、许可、6 个 homr ONNX 模型、可选 `OMR_TEST_PAGE`）。
- 界面与识别仍全部在共享 Kotlin 层；Xcode 工程只负责真机签名与安装。
- 验证：`xcodebuild ... -destination 'generic/platform=iOS' CODE_SIGNING_ALLOWED=NO` 构建成功；
  产物 `GuitarScore.app` 为 arm64、`DTPlatformName=iphoneos`、含 6 个模型与全部资源。

### 1.2 共用资源脚本与模型通配修复

- 从 `ios/build_app.sh` 抽出 `ios/stage_resources.sh`，两套构建不再各抄一份清单。
- 修复 `segnet_308-*.onnx` 通配同时命中 `_fp16.onnx` 与 fp32 两份导致 `cp` 失败：
  新增 `copy_one_model`，跳过 `*_fp16.onnx` 并要求恰好命中 1 个源文件。
  （这是本轮第一次跑真机构建时实际踩到的失败；之前环境里只有一个文件时不会暴露。）
- `ios/host/Info.plist` 去掉平台相关键（`CFBundleSupportedPlatforms` / `DTPlatformName` /
  `MinimumOSVersion`）：
  - `build_app.sh` 按模拟器/真机注入对应平台字段；
  - Xcode 工程由 Xcode 的 Info.plist 处理自动写入（已验证产物是 `iphoneos`）。

### 1.3 真机签名/安装脚本

`ios/sign_and_install.sh`：

- Team ID 取 `TEAM_ID` → `~/.config/guitar-score/team_id` → 本机唯一「Apple Development」证书；
- 设备从 `devicectl` JSON 里筛真机（排除 `reality=simulated`、要求 `paired`），
  只有一台时自动选，`bash ios/sign_and_install.sh <UDID>` 可显式指定；
- 调 `xcodebuild -allowProvisioningUpdates -allowProvisioningDeviceRegistration` 自动签名，
  再 `xcrun devicectl device install app` 安装并启动；
- `BUNDLE_ID` 可覆盖（免费 Team 若提示 `com.guitarscore.app` 不可用，换一个唯一标识即可）。

## 2. iPad 连上后用户要做的（一次性）

1. USB 数据线直连 Mac（避免集线器），**解锁 iPad**，弹「信任此电脑」点信任并输密码。
2. **Xcode → Settings → Accounts → "+" → Apple ID 登录**。
   免费 Apple ID 生成 Personal Team，签名 7 天有效；付费账号 1 年。
   密码只在 Xcode 里输入，不经过本会话。
3. 若 iPad 出现「开发者模式」开关：**设置 → 隐私与安全性 → 开发者模式 → 打开 → 重启**。
4. 完成后告诉 DSH，然后运行：

   ```bash
   bash ios/sign_and_install.sh
   ```

   装好后从外部验收也可以先看设备列表：

   ```bash
   xcrun devicectl list devices
   ```

## 3. T-0007 测量埋点（本轮新增）

- `PlatformAudioCapture` 新增 `measuredCaptureLatency`（默认 null）；`CaptureSnapshot` 新增
  `measuredLatency`。
- iOS 在输入 tap 回调入口读取 AVFAudio 的 `when.hostTime`（该块首样本进入系统的时刻），
  与 `clock_gettime_nsec_np(CLOCK_UPTIME_RAW)`（与 `mach_absolute_time` 同时基）相减，
  得到**实测的采集→回调延迟**；累计 last/avg/min/max 与块数。
- 「听音自检」页新增一行「实测采集→回调」；模拟器无输入时显示
  `—（真机采集中自动测量）`。结构估计行保留，两者不混淆。
- 单元测试：`AudioCaptureSessionTest` 新增 `measured capture latency is copied into the snapshot`；
  `:ios:app:jvmTest` 与 `:ios:app:linkDebugFrameworkIosArm64` 通过；模拟器 `--audio-check` 截图确认新行存在。

![听音自检：新增实测采集→回调行](assets/audio-check-measured-row.png)
*模拟器无麦克风时该行显示「—（真机采集中自动测量）」；真机采集开始后显示平均/最小/最大与块数*

### 还没做的

- **真机数字未测**：需要 iPad 装上签名包后进入「听音自检」采集并记录数据。
- **声学回环（扬声器 → 麦克风）**：本轮没做；当前只测「输入时间戳 → 回调」，
  这是 N-14 采集 20 ms 预算的口径；回放/蓝牙延迟如需要另测。
- 安卓/鸿蒙的实测埋点未接（它们返回 null）。

## 4. 测量步骤（iPad 就绪后）

1. 启动 App →「听音自检」→「开始采集」→ 允许麦克风；
2. 保持安静 5 秒，再拨几次吉他弦/拍手，让输入电平有变化；
3. 记录「实测采集→回调」的平均/最小/最大与块数，以及采样率、分块、IO 缓冲；
4. 用同一台 Mac 上的 `xcrun devicectl device process launch` 也可带 `--audio-check-start` 直达；
5. 数据填入后续的 T-0007 数据表并决定 ADR-005 是否转「已接受」。

## 5. 验证记录与限制

- `xcodebuild ... build`（未签名）：**成功**（2026-12-15 晚）。
- `ios/build_app.sh` 模拟器 debug：成功；`--audio-check` 截图确认新增「实测采集→回调」行。
- `ios/build_app.sh` 真机 release 未签名包：成功（修模型通配后）。
- 本机签名身份仍为 0、Xcode 账号仍未登录，**签名构建与安装本身尚未在本机跑过**。
- 2026-12-15 晚确认：Xcode 有 `My Mac (Designed for iPad)` 目标；未签名构建成功，但 macOS 拒绝未签名/ad-hoc 包（`incorrect executable format` / `-10673`），详见 §6。

## 6. Apple 芯片 Mac 上运行同一个 iPad 应用（"Designed for iPad"）

用户 2026-12-15 晚提示本机是 Apple 芯片 MacBook，可按「Designed for iPad」运行 iPad 应用；
此路径与真机共用同一套 Xcode 签名，**可以直接看效果并抓图**，但**仍是 Mac 的音频栈**，
T-0007 的正式目标机型数据必须来自 iPad；Mac 数据只能作为旁证。

### 6.1 已确认的事实（2026-12-15 实测）

- 本机 Xcode 27.2 的 `-showdestinations` 列出了
  `{ platform:macOS, arch:arm64, variant:Designed for [iPad,iPhone], name:My Mac }`，
  说明工程可直接选「My Mac (Designed for iPad)」运行，不需要改工程为 Mac Catalyst。
- 用 `-destination 'platform=macOS,arch=arm64,variant=Designed for iPad'` 加
  `CODE_SIGNING_ALLOWED=NO` **能构建成功**，产物仍是 `Debug-iphoneos/GuitarScore.app`
  （arm64、`DTPlatformName=iphoneos`）。
- 但 macOS **不会**运行未签名或 ad-hoc 签名的 iphoneos 包：
  - 直接 `open .../GuitarScore.app` → `The application cannot be opened because it has an
    incorrect executable format.`
  - 按系统结构包成 `GuitarScore.app/Wrapper/GuitarScore.app` + `WrappedBundle` 软链，
    ad-hoc 签名后 `open` → `_LSOpenURLsWithCompletionHandler() failed with error -10673.`
  - 本机 `security find-identity -v -p codesigning` 仍是 **0 valid identities**，
    Xcode 尚未登录 Apple ID；这就是当前唯一阻塞。未签名包**不能**当作本路径已验证。
  -（参考：真正安装的 iPad 应用如 `/Applications/MuseScore.app` 是
   `Wrapper/MuseScore.app` + `WrappedBundle` 结构，且有 Apple 团队签名与 App Store 元数据；
   Xcode 的「My Mac (Designed for iPad)」运行也要求 Team 描述文件包含这台 Mac。）

### 6.2 登录 Apple ID 后的用法

```bash
# 与 iPad 共用同一个 Team；脚本会调用 xcodebuild 自动签名并包装成系统结构
bash ios/run_on_mac.sh
# 已有多个签名身份时显式指定
TEAM_ID=XXXXXXXXXX bash ios/run_on_mac.sh
```

脚本 `ios/run_on_mac.sh`：
- 构建目标 `platform=macOS,arch=arm64,variant=Designed for iPad`，Debug 配置；
- `-allowProvisioningUpdates -allowProvisioningDeviceRegistration` 自动注册本机 Mac 到 Team；
- 把产物包装到 `ios/build/macos-ipad/GuitarScore.app`（`Wrapper/` + `WrappedBundle`）并 `open`；
- 没有签名身份时在构建前退出并提示登录 Xcode，不浪费编译时间。

**状态：脚本已写好但成功路径尚未验证**（本机没有签名身份）；首次登录后需要实跑一次，
确认 macOS 是否接受这个由 xcodebuild 签名、但没有 App Store `BundleMetadata.plist` 的外层包装。
若系统仍拒绝，备选是直接在 Xcode GUI 选「My Mac (Designed for iPad)」点 Run，或使用真机 iPad。

### 6.3 模拟器（已经能看效果）

`xcrun simctl` 的 iPad 模拟器一直在跑同一份 commonMain 界面，之前所有 iOS 截图都来自它；
本机 Xcode 安装没有 `Simulator.app`（`Contents/Developer/Applications` 不存在），所以只能无头
`simctl` 启动/截图，模拟器没有可用的麦克风输入（`--audio-check-start` 明确报
「iOS 模拟器没有可用的实时麦克风输入」）。因此：

| 路径 | 能看界面/抓图 | 能测真实麦克风采集→回调 |
|---|---|---|
| iPad 模拟器 | 能（已用） | 不能（无音频输入） |
| Mac 原生 Designed for iPad | 签名后能 | 能（Mac 麦克风，**旁证**） |
| iPad 真机 | 能 | 能（**T-0007 正式口径**） |

## 7. iPad 首次签名安装结果（2026-12-15 晚，自动）

- **Team ID 来源**：`defaults read com.apple.dt.Xcode` 的 `IDEProvisioningTeamByIdentifier`
  里有 `H2W6D9SVD3 = "kevin fang (Personal Team)"`（用户已登录的 Apple ID 个人团队）。
  已写入 `~/.config/guitar-score/team_id`，之后 `bash ios/sign_and_install.sh` 直接取用。
- **签名证书自动生成**：`xcodebuild -allowProvisioningUpdates -allowProvisioningDeviceRegistration`
  首次运行即创建了 `Apple Development: pcmsc@qq.com (HV72AWSHHK)`（证书 OU = H2W6D9SVD3），
  本机从 0 个签名身份变为 1 个；描述文件 `iOS Team Provisioning Profile: com.guitarscore.app`
  的 `TeamIdentifier` 为 H2W6D9SVD3，`ProvisionedDevices` 含 iPad
  `00008103-001C38AA2223001E`（devicectl UDID `2A9CF620-B744-51CE-B6E8-9AC5F1700109`）。
- **Release 真机构建 + 安装成功**：`ios/sign_and_install.sh`（`TEAM_ID=H2W6D9SVD3`）
  走完 `xcodebuild ... build` → `devicectl device install app`，日志 `App installed:`。
- **首次启动被系统拦截**：`devicectl device process launch` 返回
  `The operation couldn't be completed. Unable to launch com.guitarscore.app because it has an
  invalid code signature, inadequate entitlements or its profile has not been explicitly trusted
  by the user. (FBSOpenApplicationErrorDomain error 3)`。这是免费开发证书的首次安装信任流程，
  Mac 侧无法代劳。**请在 iPad 上**：设置 → 通用 → VPN 与设备管理 →
  `Apple Development: pcmsc@qq.com` → 信任，然后回到主屏幕打开 GuitarScore。
  信任后即可进入「听音自检」做 §4 的测量。
- **脚本修正**：
  - `echo "Bundle ID：$BUNDLE_ID（…"` 在中文括号前被 bash 当成变量名的一部分
    （`BUNDLE_ID�: unbound variable`），改为 `${BUNDLE_ID}`；
  - 启动失败不再 `|| true` 吞掉：识别「profile has not been explicitly trusted」时给出iPad
    信任操作指引，其他错误打印日志并退出 1。
- **待办**：用户在 iPad 上点信任后，`xcrun devicectl device process launch --device "$UDID"
  com.guitarscore.app` 重试启动，再按 §4 采集「实测采集→回调」数据，填 T-0007 数据表。
  T-0007 仍是「待真机数据」。

## 8. My Mac (Designed for iPad) 签名路径结果（2026-12-15 晚）

- 拿到 Team H2W6D9SVD3 与 Apple Development 证书后，`TEAM_ID=H2W6D9SVD3 bash ios/run_on_mac.sh`
  跑通：`xcodebuild -destination 'platform=macOS,arch=arm64,variant=Designed for iPad'
  -allowProvisioningUpdates -allowProvisioningDeviceRegistration` 构建成功、包装成
  `Wrapper/GuitarScore.app` 并 `open`，脚本退出 0。
- 但 macOS Gatekeeper 弹出系统提示：
  「“GuitarScore”供“kevin fang”用于个人测试目的。此 App 仅供个人测试使用。如果想要启用此 App，
  请打开“隐私与安全”设置。」（进程 `CoreServicesUIAgent` 的窗口；点「好」后调起的 GuitarScore
  进程随即退出）。
- 这是 macOS 对个人团队签名 App 的首次放行流程，**需要用户在 Mac 上手动操作**：
  系统设置 → 隐私与安全性 → 向下到「安全性」→ 对 GuitarScore 点「仍要打开」（可能需要密码/触屏 ID），
  然后重新 `open ios/build/macos-ipad/GuitarScore.app`。本会话没有代点该确认。
- 结论：Mac 路径的构建、包装、签名、自动注册已通，**只剩 Gatekeeper 首次放行（用户）**；
  即便放行，T-0007 正式数据仍以 iPad 为准（Mac 是另一套音频栈，只能作旁证）。

## 9. iPad 真机启动闪退根因与修复（2026-12-15 19:33–19:37）

用户已在 iPad 上完成证书信任（设置→通用→VPN 与设备管理）；再次点图标仍然立刻闪退。
这次不是签名问题，是**启动代码在 iPadOS 27 上被系统运行时断言打断**。

### 9.1 设备控制台崩溃日志（xcrun devicectl 直接取真机）

```bash
xcrun devicectl device info files --device 00008103-001C38AA2223001E --domain-type systemCrashLogs
# GuitarScore-2026-12-15-193319/193339/193356/193415/193430.ips（每次启动一份）
xcrun devicectl device copy from --device 00008103-001C38AA2223001E \
  --domain-type systemCrashLogs --source GuitarScore-2026-12-15-193430.ips --destination /tmp/ipad-crash.ips
```

日志字段（完整文件 `assets/ipad-crash-2026-12-15-193430.ips`，摘要
`assets/ipad-crash-2026-12-15-excerpt.txt`）：

| 项 | 值 | 结论 |
|---|---|---|
| codeSigningID / Team | `com.guitarscore.app` / `H2W6D9SVD3` | 签名与描述文件正常 |
| developerMode | 1 | 开发者模式已开 |
| codeSigningTrustLevel | 4 | 证书已被系统信任 |
| exception | `EXC_BREAKPOINT`（SIGTRAP） | 代码 assert，不是 `SIGKILL`/签名校验 |
| 栈顶 | `___UIApplicationEvaluateRuntimeIssueForNoSceneLifecycleAdoption_block_invoke` | App 未采用 UIScene 生命周期 |

区分依据：签名/描述文件/信任问题一般报 `FBSOpenApplicationErrorDomain error 3`、`invalid code
signature`、`profile has not been explicitly trusted`，且进程根本没起来；这次是进程已启动、在
`UIApplication workspace:didCreateScene:` 里被 UIKit 的运行时问题断言打断——**启动代码崩溃**。

### 9.2 修复

- 根因：`ios/host/main.swift` 只有 `UIApplicationDelegate` 自己建 `UIWindow`，`Info.plist` 没有
  `UIApplicationSceneManifest`。iPadOS 27.2.1 把「未采用 UIScene 生命周期」升级为致命问题。
- `ios/host/main.swift`：`AppDelegate` 不再建窗口；新增
  `@objc(SceneDelegate) class SceneDelegate: UIResponder, UIWindowSceneDelegate`，
  在 `scene(_:willConnectTo:options:)` 里用 `UIWindow(windowScene:)` 装 `PedalHostViewController`。
  `@objc(SceneDelegate)` 让 plist 里的类名不带模块前缀（swiftc 直编没有 Xcode 的
  `PRODUCT_MODULE_NAME`）。
- `ios/host/Info.plist`：新增 `UIApplicationSceneManifest`（单场景、`UIWindowSceneSessionRoleApplication`
  → `SceneDelegate`）。Xcode 工程与 `ios/build_app.sh` 共用这份 plist，两处路径都自动生效。

### 9.3 验证（同一台真机，不是模拟器）

- **Xcode 目标确认**：`xcodebuild -project ios/xcode/GuitarScore.xcodeproj -scheme GuitarScore -showdestinations`
  列出 `{ platform:iOS, arch:arm64, id:00008103-001C38AA2223001E, name:看谱PAD }`；
  `ios/build/sign-and-install.sh` 日志第一行是
  `-destination platform=iOS,id=2A9CF620-B744-51CE-B6E8-9AC5F1700109`，产物
  `Release-iphoneos/GuitarScore.app`，随后 `devicectl device install app` 安装到这台 iPad。
  所有真机构建都是 `platform:iOS`（arm64），没有落到模拟器。
- **模拟器回归**：`ios/build_app.sh` 重新构建并在 iPad Pro 13" 模拟器启动，曲库正常显示。
- **真机启动**：`xcrun devicectl device process launch --device 00008103-001C38AA2223001E
  --terminate-existing com.guitarscore.app` 后 5 秒 `devicectl device info processes` 仍能看到
  `GuitarScore.app/GuitarScore` 进程；`devicectl device capture screenshot` 显示曲库页
  （`assets/device-ipad-library-2026-12-15.png`）。再次列 `systemCrashLogs`，最新一份仍是
  19:34:30，**修复后没有新的 GuitarScore 崩溃日志**。

### 9.4 T-0007 真机实测数据（同一台 iPad，2026-12-15 19:37）

`devicectl device process launch ... -- --audio-check-start` 自动进入「听音自检」并开始采集。
麦克风权限此前已授予，本次未再弹窗。iPadOS 27.2.1 / iPad Pro 12.9"（第 5 代）。UI 截图
`assets/device-ipad-audio-check-2026-12-15.png`，实测当时有琴声输入（E2 81.14 Hz、-26.9 音分）。

| 指标 | 实测值 |
|---|---|
| 采样率 | 48000 Hz |
| 请求分块 | 512 帧（`installTapOnBus(bufferSize: 512)`） |
| 实际每回调块 | **4800 帧 = 100 ms**（243 块 / 24.3 s，1166400 样本） |
| 实测采集→回调 | **平均 104.6 ms**（最小 102.5 / 最大 106.8，243 块） |
| 结构估计 | 7.3 ms（IOBufferDuration 约 5 ms + presentationLatency + 2 ms） |
| DSP 平均 / 峰值 | 0.46 / 0.65 ms 每块 |
| 起音 / 音高（同一段） | 起音 54 个；E2 81.14 Hz、-26.9 音分、置信 0.88；音高 6.12 ms/窗 |

**结论与缺口**：采集链路已端到端可用（真机琴声 → Float PCM → 降噪 → 起音 → 音高），但
`AVAudioEngine.installTapOnBus` 请求的 512 帧在真机上没有生效，实际按 100 ms 块交付，所以
「实测采集→回调」104.6 ms、远超 N-14 的 20 ms 预算；结构估计 7.3 ms 不代表 tap 的交付节拍。
DSP 本身 0.46 ms/块不是瓶颈。下一步要换成 `AVAudioSinkNode` 或 `AudioUnit` RemoteIO 拿真正的
小缓冲（目标 512 帧 ≈ 10.7 ms 或 240 帧 ≈ 5 ms）；改完前 T-0007 的延迟项**不达标**、ADR-005
仍是提议。当前 UI 的「分块 512 帧/块」显示的是配置值，不是实测值，修完一并改为显示实测每块帧数。

### 9.5 证据文件

- `assets/ipad-crash-2026-12-15-193430.ips`、`assets/ipad-crash-2026-12-15-excerpt.txt`
- `assets/device-ipad-library-2026-12-15.png`（修复后真机曲库）
- `assets/device-ipad-audio-check-2026-12-15.png`（真机自检：100 ms 块 / 104.6 ms 实测）

## 10. T-0007 真机复测：tap 换 AVAudioSinkNode（2026-12-15 19:44–19:46）

### 10.1 根因与换法

§9.4 的 4800 帧不是我们的配置写错：`AVAudioNode.installTapOnBus(...bufferSize:)` 的
bufferSize 只是建议值，文档写明的支持范围是 **[100, 400] ms**，512 帧（≈10.7 ms）的请求会被
系统抬到 100 ms；tap 本身是「旁路观察者」，不参与音频管线。同类报告与 SinkNode 方案见
[Apple: AVAudioSinkNodeReceiverBlock](https://developer.apple.com/documentation/avfaudio/avaudiosinknodereceiverblock)、
[SO 79720776](https://stackoverflow.com/questions/79720776/how-can-i-set-my-ios-avaudiosession-to-return-input-buffers-of-0-1-s)、
[SO 78974699](https://stackoverflow.com/questions/78974699/what-is-avaudioengines-max-microphone-tap-speed)。

改法（`ios/app/src/iosMain/.../audio/AudioCapture.ios.kt`）：

- `AVAudioEngine` 仍负责会话/路由/格式；删除 `inputNode.installTapOnBus`，改为
  `inputNode → AVAudioSinkNode`（`attachNode` + `connect(input, to = sink, format = inputFormat)`）。
- 接收块签名 `(AudioTimeStamp*, AVAudioFrameCount, AudioBufferList*) -> OSStatus`；直接从
  `AudioBufferList` 按 `format.interleaved` 读交错/非交错 Float32（不调用 `AudioUnitRender`），
  每块拷贝成交错 Float 后交公共管线。
- 延迟口径不变：`AudioTimeStamp.mHostTime` → 回调内 `CLOCK_UPTIME_RAW`，与 §9.4 同一把尺。
- 接口名改为 `AVAudioEngine + AVAudioSinkNode (iOS)`；模拟器仍显式拒绝实时采集。
- `CaptureSnapshot` 新增 `lastBlockFrames / minBlockFrames / maxBlockFrames`（平台每次回调
  **实际**交付的帧数）；自检页「分块」改为「内部重分块」，新增「平台回调块（实测）」一行，
  不再拿配置值 512 当实测节拍。
- 测试：`AudioCaptureSessionTest` 新增「actual platform block frames are reported separately…」
  （`ios/app` jvmTest 103→104 全绿）；`:ios:app:compileKotlinIosArm64` 通过。
- `bash ios/sign_and_install.sh` 重新构建 Release 真机包并安装（Team H2W6D9SVD3，UDID
  2A9CF620-B744-51CE-B6E8-9AC5F1700109）；`xcrun devicectl device process launch ... -- --audio-check-start`
  进入自检页。

### 10.2 真机结果（iPadOS 27.2.1 / iPad Pro 12.9" 第 5 代，同一台）

截图 `assets/device-ipad-audio-sink-2026-12-15.png`（采集约 36 s 时）：

| 指标 | 实测值 | 对照 §9.4（tap） |
|---|---|---|
| 采样率 | 48000 Hz | 48000 Hz |
| 平台回调块（实测） | **256 帧**（最小 256 / 最大 256，6817 块） | 4800 帧 |
| 实测采集→回调 | **平均 7.8 ms**（最小 7.7 / 最大 7.9，6817 块） | 104.6 ms |
| 内部重分块 | 512 帧 / 块 | 512 帧 / 块 |
| 样本数 / 丢样本 | 1745408 / 0 | 1166400 / 0 |
| DSP 平均 / 峰值 | 0.02 / 0.16 ms 每块 | 0.46 / 0.65 ms 每块 |
| 结构延迟估计 | 7.3 ms（IO 缓冲 + 引擎报告，仅旁证） | 7.3 ms |
| 起音数 | 37（当时没人拨弦） | 54（有琴声） |
| 音高 | 未检出（环境安静，输入 −72.2 dBFS / 峰值 −63.0 dB） | E2 81.14 Hz、−26.9 音分、置信 0.88 |

**结论**：

- 每块 256 帧 @48 kHz = 5.33 ms；延迟 7.7–7.9 ms 稳定。按「输入时间戳 → 回调」口径，
  **N-14 的采集 20 ms 预算达标**（7.8 ms < 20 ms），是这块 iPad 上实测值，不是结构估计。
- 进程在采集 30 s 后仍存活（pid 657）；`systemCrashLogs` 最新一份仍是修复前的
  19:34:30，本轮无新崩溃。
- 本轮采集时没有琴声（−72 dBFS 量级只有环境噪声），**新 sink 路径尚未在真实琴声上复验
  起音/音高**；§9.4 的 E2 检出来自旧 tap 路径。音高链路此前已有 JVM 与旧路径真机证据，
  但换采集路径后应再测一次。

### 10.3 仍未完成（T-0007 仍 doing，ADR-005 仍提议）

- 需要用户在 iPad 上拨几次弦，确认 sink 路径下「起音 / 音高 / 延迟」同时有真实琴声数字。
- 声学回环（扬声器 → 麦克风）、回放、蓝牙延迟未测；本表只覆盖采集→回调。
- 接收块里仍每块分配 `FloatArray`（与旧 tap 路径相同）；若真机出现 GC 抖动，
  下一步改预分配/环形缓冲。
- 安卓/鸿蒙没有对应的实测采集延迟口径。


## 11. T-0007 声学回环自检（扬声器 → 麦克风）真机实测（2026-12-15 21:55）

### 11.1 为什么加这个自检

§10 只测了「输入块时间戳 → 回调」；没有任何仪器量过扬声器回放、空气传播与麦克风
输入的整条物理链。App 的「听音自检」页最下方（以及 `--loopback-check` 启动参数）新增
声学回环自检：

- 同一个 `AVAudioEngine` 上挂 `AVAudioPlayerNode` 与 `AVAudioSinkNode`，`playAndRecord` +
  `measurement` + `defaultToSpeaker`（强制外放，避免被耳机/蓝牙路由带走）。
- 播放 40 ms / 1.8 kHz 点击（1 ms 线性起音）；播放前先收音 250 ms，按环境峰值定自适应
  阈值（`max(0.025, ambientPeak×3+0.01)`，上限 0.2），避免环境噪声或音量过低时误判。
- 连测 5 次，每次间隔 300 ms；在输入 sink 回调里找第一个超过阈值的样本。
- 两个口径分开记：
  - **回环（节点时间基准）** = 由 `AVAudioPlayerNode.lastRenderTime` +
    `playerTimeForNodeTime` 把 player 样本 0 换算出的 hostTime，到麦克风捕获到起音样本的
    hostTime（块 timestamp + 样本内偏移）。不含 App 调度；
  - **触发（`play()`）** = 调用 `play()` 前的 hostTime 到同一捕获点。含播放节点启动/调度，
    是应用层的上界。
- 结果落到真机 `Documents/loopback-check.txt`（`devicectl device copy from` 取回，不依赖
  截图上小字的 OCR）；界面测完自动滚到结果卡片。
- 仅在真机可用：iOS 模拟器没有实时音频输入（会 abort，见 §10 与 `AudioCapture.ios.kt`）；
  Android/JVM 明确返回「不可用」，不假装测过。

### 11.2 真机结果（iPadOS 27.2.1 / iPad Pro 12.9" 第 5 代 / M1，扬声器外放、未戴耳机）

两轮真机测量，均为 `xcrun devicectl device process launch --device 2A9CF620-… --terminate-existing
com.guitarscore.app -- --loopback-check`，8 s 后截图并取回 `Documents/loopback-check.txt`。
第一轮（21:55）用初版；第二轮（22:0x）是加了引擎报告延迟诊断的第二版，并补测
`outputNode.presentationLatency`：

| 指标 | 第一轮（21:55） | 第二轮（第二版诊断） |
|---|---|---|
| 尝试 / 检出 | 5 / 5 | 5 / 5 |
| 声学回环（节点时间基准 → 麦克风捕获） | **中位 7.0 ms**（逐次 7.02 ms） | **中位 6.98 ms**（5 次 6.98–7.00 ms） |
| 触发（调用 `play()` → 麦克风捕获） | **中位 32.9 ms**（30.7–34.1 ms） | **中位 29.7 ms**（29.6–34.3 ms） |
| 自适应阈值 | 7.1% 满幅 | 5.7% 满幅 |
| 引擎报告：输出呈现延迟 / 输入呈现延迟 | —（初版无此字段） | 3.3 ms / 0.0 ms |
| 引擎报告：调用 `play()` → 渲染起点 | 未单独显示 | 中位 22.7 ms（调度，不计入回环） |
| 对照 §10：采集→回调 | 7.8 ms（输入时间戳 → 回调） | 同左 |
| 对照 §10：平台回调块 | 256 帧 @ 48 kHz（5.33 ms） | 同左 |

证据文件：第一轮 `assets/device-ipad-loopback-2026-12-15.png` /
`device-ipad-loopback-2026-12-15.txt`；第二轮
`assets/device-ipad-loopback-2026-12-15-run2.png` / `-run2.txt`。
第一轮 `Documents/loopback-check.txt`：`roundTripMillis=7.0208,7.0210,7.0210,7.0210,7.0210`；
`triggerMillis=32.8694,33.4611,34.1483,31.5823,30.7027`。
第二轮：`roundTripMillis=7.0000,6.9793,7.0002,6.9793,6.9793`；
`triggerMillis=32.7886,29.6650,29.6053,34.2995,29.6922`。

**解读（避免把 7.0 ms 当成完整播放延迟）**：`play()` → 捕获的 30–33 ms 才是用户层面
「App 要求发声 → 麦克风听到」的整条声学往返上界。第二轮把差拆开了：其中
**22.7 ms 是 `play()` 到播放节点开始渲染的调度**（每次试验都 `stop→schedule→play`，节点
重新启动的等待），不计入回环；从渲染起点到麦克风捕获是 **6.98 ms**，而引擎报告的输出
呈现延迟是 3.3 ms，所以回环里剩下的约 3.7 ms 是空气传播 + 输入设备/驱动。两轮都远低于
150 ms 的跟随延迟预算（约 4.5–5× 余量），但**这不是练习跟随全链路**（从真实琴声到光标
还含起音/音高/对齐处理，见 T-0502–T-0505 与 T-0508）。

**仍未测（不阻塞本表，但别当成已解决）**：
- 蓝牙耳机/音箱路由延迟（需外部蓝牙设备）；
- 真实琴弦的 sink 路径复验（需用户在 iPad 上拨几次弦；§10 的 E2 是旧 tap 路径的数据）；
- 安卓/鸿蒙对应口径。

**代码**：`ios/app/src/commonMain/.../audio/AcousticLoopback.kt`（结果与接口）、
`ios/app/src/iosMain/.../audio/AcousticLoopback.ios.kt`（AVAudioEngine 回环）、
`jvmMain`/`androidMain` 不可用实现；`App.kt` 听音自检页结果卡片与 `--loopback-check`；
`AcousticLoopbackTest` 4 例（中位数、空列表、不可用说明、JVM 明确不可用）。
`:ios:app:jvmTest` 156→160 全绿，`:ios:app:compileKotlinIosSimulatorArm64`、
`:android:androidApp:assembleDebug` 通过。

**第二轮诊断的意义**：把引擎报告的 `outputNode.presentationLatency`（3.3 ms）与
`inputNode.presentationLatency`（0.0 ms）写入结果和 `loopback-check.txt`，并在消息里显示
`play()`→渲染起点之差，用来区分输出呈现延迟与节点启动调度。它排除了「7 ms 漏算了输出
延迟」的疑问：输出延迟由引擎报告为 3.3 ms，节点启动的 22.7 ms 是另一段调度等待，不计入
回环窄口径，但计入 `play()`→捕获的用户口径。
