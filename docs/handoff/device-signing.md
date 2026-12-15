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
