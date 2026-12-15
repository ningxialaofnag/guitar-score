# 真机签名与安装路径（T-0303 / T-0007 / T-0603）

> 状态（2026-12-15 晚）：**本机此前没有 Apple 签名证书，也没有在 Xcode 登录 Apple ID**；
> 用户已确认有 iPad，正在充电，尚未连接。本篇记录等待期间已准备好的签名与测量路径，
> 以及 iPad 连上后要做的事。**真机数字尚未测量，不写伪造值。**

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
