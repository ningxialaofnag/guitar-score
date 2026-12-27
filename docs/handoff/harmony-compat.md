# 鸿蒙兼容层测试（T-0601）——第一轮：Android 10/API 29 代理环境

> 结论先说：**传统的鸿蒙兼容层（HarmonyOS 2–4.x）本质上是 Android 兼容环境，本仓库第一版交付
> Android APK，不交付 HarmonyOS NEXT 原生包**（按《开发手册 v1.2》T-0601 改为「鸿蒙兼容层测试」）。
> 本轮在最低基线 Android 10（API 29）的 AOSP 模拟器上跑通：安装、冷启动、曲库、整页看谱、
> 系统文件选择器、OMR 识别（修复一处 fp16 模型随包缺陷后）全部通过；**真实华为设备仍缺**，
> 不能把模拟器结果当作鸿蒙真机的验收结论，T-0601 暂记阻塞。

## 1. 范围与验收环境

| 系统 | 是否可安装 APK | 本轮处理 |
|---|---|---|
| HarmonyOS 2（兼容层约 Android 10 / API 29） | 可以 | 用 API 29 AOSP 模拟器做最低基线代理 |
| HarmonyOS 3 / 4 / 4.x（兼容层约 Android 12 / API 31） | 可以 | 待真机 |
| HarmonyOS NEXT（5.x 起） | **不可以**，已移除安卓兼容层 | 不在本卡范围；原生适配（CMP ohos / `ohosArm64`）顺延 |

依据：华为开发者问答明确「HarmonyOS 4 及以下版本兼容安卓应用」「HarmonyOS NEXT 不再支持 APK」
（<https://developer.huawei.com/consumer/cn/forum/topic/0209227003236153053>）；
HarmonyOS 2 的 Android API 对应 Android 10/API 29 见公开报道与 AOSP 版本表。实际真机验收时以
`getprop ro.build.version.sdk` 与系统版本为准，并把两条都记进报告。

**T-0601 的正式验收环境**：一台运行 HarmonyOS 2–4.x 的华为手机或平板，开启「USB 调试」，
允许安装外部来源应用；或华为远程真机。本机目前没有这类设备，也没有 DevEco 模拟器
（`~/ohos-sdk`、`/Applications/DevEco-Studio.app` 均不存在）。

## 2. 静态检查（通过）

验过的 APK：`android/app/build/outputs/apk/debug/androidApp-debug.apk`

- 大小 292,641,569 bytes（279 MiB，debug，含 4 ABI 的 ORT 与 6 个模型）
- SHA-256 `3954825e53f6bbd31efc8b547267e1132de8d97980055f5bb3afe8c47e0f9928`
- 包名 `com.guitarscore.app`，versionName `0.1.0`，versionCode 1
- `minSdk=26`（Android 8.0），`targetSdk=36`，`compileSdk=37`
- 权限只有 `RECORD_AUDIO` 与 AndroidX 自动生成的
  `com.guitarscore.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`；**没有 INTERNET**
- ABIs：`arm64-v8a`、`armeabi-v7a`、`x86`、`x86_64`（含 arm64-v8a）
- DEX 未引用 `com.google.android.gms`（传统华为设备无 GMS 也能运行）
- arm64 原生库依赖：`libonnxruntime.so` 只依赖 `libc/libm/libdl/liblog`；`libonnxruntime4j_jni.so`
  依赖 `libonnxruntime.so` 与同样四个系统库；`libandroidx.graphics.path.so` 只依赖 `libc/libm/libdl`
- 入口 Activity：`com.guitarscore.app/.android.MainActivity`

复现命令：

```bash
bash android/compat/harmony_compat_probe.sh static
```

脚本结果通过（exit 0）：`minSdk 26 ≤ 29`、含 arm64-v8a、无 GMS。

## 3. 代理设备实测

### 3.1 环境

| 项 | 值 |
|---|---|
| AVD | `guitar-compat-29`（AOSP `default`、arm64-v8a、Pixel Tablet 外形） |
| 系统 | Android 10（API 29），`sdk_phone64_arm64-userdebug 10 QSR1.211112.002 7910984 test-keys` |
| 分辨率 | 2560×1600 |
| 启动参数 | `-no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot -wipe-data -port 5556` |
| 冷启动 | `am start -W` 约 0.7 s，进程存活，无 `AndroidRuntime:E` |
| 系统选择器 | `ACTION_OPEN_DOCUMENT`（DocumentsUI）可用，能选 `Download/omr-test.png` |

### 3.2 走通的流程

| 步骤 | 结果 |
|---|---|
| 安装 debug APK | `adb install -r` Success |
| 曲库 | 五首内置示范曲正常显示；页脚显示 `ONNX Runtime Android 1.20.0 · 6 个模型齐备` |
| 整页看谱 | 打开 Giuliani《Estudio de arpegios en Do mayor (Op. 1)》，五线谱/六线谱/圈号指法/左右手字母完整渲染，无崩溃 |
| 识别导入（图片） | 通过系统文档选择器选中 2203×949 的 `render-page-1.png`；修复模型问题后两次识别均为 64 个音符、校验 0 错 0 警 0 提，耗时 23.53 s / 26.12 s |
| 保存与再次打开 | 点「保存到曲库」出现「已保存到曲库：mx-bebe668d4176b4da3236f7e39bfb7369」，`files/Library/mx-bebe…musicxml` 落盘（14953 bytes）；点「打开曲谱」后显示《omr-test》，`第 1 / 1 页 · 2 行 · 16 小节`，无崩溃 |
| 日志 | `logcat -s AndroidRuntime:E` 无 FATAL EXCEPTION |

### 3.3 抓到并修掉的一个真实缺陷：fp16 segnet 被装进 APK

第一次识别直接失败：

```
识别失败
segnet input must be float32, model has FLOAT16
```

证据：`docs/handoff/assets/harmony-api29-omr-fp16-failure.png`。

根因：homr 安装目录同时有
`segmentation/segnet_308-*.onnx`（fp32，55 MB）与 `segnet_308-*_fp16.onnx`（27 MB）。
`ios/stage_resources.sh` 明确跳过 `*_fp16.onnx`，但 Android 的 `SyncAndroidAssets` 用
`dir.listFiles { ... }.firstOrNull()` 取第一个 `.onnx`，文件系统返回顺序把 fp16 先选中。
`HomrSegnet` 的输入必须是 `FLOAT32`，所以 APK 能打出来、启动也正常，一进识别就失败。
此前 Android 文档中的 OMR 实测数字是在模型目录还没有 fp16 变体时取的；这属于**回归**，不是 API 29 特有。

修复（`android/app/build.gradle.kts`）：

- `copyMatching` 跳过所有 `*_fp16.onnx`；
- 模型目录存在但某个目标没有恰好 1 个 fp32 源文件时，同步任务直接抛错，避免再次静默装错；
- 重新构建后 `Models/segnet.onnx` 为 55 MB，SHA-256 `1967eb99a49fed4735b4df51c36d78b631cb3f82`，与
  fp32 源文件一致；再次识别得到 64 个音符、23.53 s 的成功结果。

修复后证据：`docs/handoff/assets/harmony-api29-omr-ok.png`、
`harmony-api29-omr-saved-open.png`（对照：`harmony-api29-library.png`、
`harmony-api29-score.png`）。

## 4. 已知未验证 / 风险

以下都必须在**真华为设备**上重新过一遍，代理环境不能替代：

1. **安装策略**：HarmonyOS 可能要求「外部来源应用下载」授权或「纯净模式」白名单；APK 能否装、
   targetSdk 36 是否会触发兼容提示，要在真机看。
2. **系统文件选择器**：传统鸿蒙的文件管理器/DocumentsUI 与 AOSP 10 不同，`ACTION_OPEN_DOCUMENT`
   对 `.musicxml`、PNG、PDF 的 MIME 过滤和返回 URI 可能不同。
3. **识别链路**：ONNX Runtime 原生库在麒麟/骁龙不同芯片、不同大核数上的加载与耗时；
   本机 23.53 s 是四核软件模拟器，不能当性能数据；大页 PDF 的内存与超时也要重测。
4. **权限与音频**：`RECORD_AUDIO` 的系统弹窗、AudioRecord 采集、延时报告，以及权限被拒后的降级。
5. **后台/生命周期**：华为的后台管理、锁屏、分屏/平行视界、返回键行为。
6. **包体**：279 MB debug 包含 4 个 ABI；正式包要按 ABI 拆包、裁剪模型变体、去掉调试符号。
7. **本机没有鸿蒙真机/DevEco 模拟器**，T-0601 的「兼容性报告」尚不能给出真机通过结论。

## 5. 真机到位后的验收流程

1. 在华为设备上打开「开发者选项 → USB 调试」，连接后 `adb devices` 应能看到序列号
   （传统鸿蒙兼容层可用 adb；若 NEXT 则走 hdc，但 NEXT 本就不在兼容层验收范围）。
2. 自动探针：

   ```bash
   bash android/compat/harmony_compat_probe.sh device <serial>
   ```

   会自动安装、冷启动、取 `getprop`（含华为/EMUI 属性）、截图与崩溃日志，输出到
   `build/compat/harmony-<serial>-<时间>/`。探针通过只代表「能安装 + 冷启动」。
3. 人工逐项验收并在报告里记录：
   - 曲库五首内置曲正常列出；打开 Sor 与 Giuliani 两首整页看谱；返回键回曲库。
   - 用系统文件选择器导入一份 `.musicxml`（如 `core-test/golden/scores/sor-op60-no1-c-major.musicxml`），
     确认入库并能再次打开。
   - 识别导入：选一张清晰页 PNG（可用 `docs/handoff/assets/render-page-1.png`），确认校对页
     「识别音符 64 个」、可保存到曲库；再选一份多页 PDF，记录页数、识别耗时与是否 OOM。
   - 「听音自检」：确认 RECORD_AUDIO 弹窗、采集启动/停止；有条件的用真实琴声跑校准模式。
   - 演奏模式：翻页/暂停、踏板与外接键盘（蓝牙踏板未测项保持未测）。
   - 记录 `getprop ro.build.version.release`、`ro.build.version.sdk`、`ro.build.version.emui`、
     `ro.product.model`、实际识别耗时、是否崩溃。
4. 把结果附在本文件下方（日期、机型、系统版本、每项通过/失败/未测），再决定 T-0601 是否关闭。

## 6. 复现代理环境

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
export ANDROID_SDK_ROOT=$HOME/Library/Android/sdk

# 一次性：Android 10 (API 29) AOSP 镜像与 AVD
$ANDROID_SDK_ROOT/cmdline-tools/latest/bin/sdkmanager 'system-images;android-29;default;arm64-v8a'
$ANDROID_SDK_ROOT/cmdline-tools/latest/bin/avdmanager create avd -n guitar-compat-29 \
  -k 'system-images;android-29;default;arm64-v8a' -d pixel_tablet --force

# 启模拟器（后台）
$ANDROID_SDK_ROOT/emulator/emulator -avd guitar-compat-29 -no-window -no-audio \
  -no-boot-anim -gpu swiftshader_indirect -no-snapshot -wipe-data -port 5556

# 等 sys.boot_completed=1 后
bash android/compat/harmony_compat_probe.sh device emulator-5556
```

识别页验证时把 `docs/handoff/assets/render-page-1.png` push 到
`/sdcard/Download/omr-test.png`，在 App「识别导入」里选它即可。`android/compat/harmony_compat_probe.sh`
的静态/设备两种模式都在本机实跑过：静态 exit 0；设备模式在 `emulator-5556` 上输出
`pid=2783`、`screen.png`、无 FATAL EXCEPTION。

## 7. 本轮结论

- **可以下的结论**：Android APK 在 Android 10/API 29（传统鸿蒙最低兼容基线）的 AOSP 环境里能安装、
  启动并走通看谱、文件选择与 OMR；APK 没有 GMS/网络权限依赖；发现并修复了一个会让 Android 识别
  直接失败的 fp16 模型随包回归。
- **不能下的结论**：传统鸿蒙真机兼容性、性能、权限与文件选择器行为。T-0601 仍需一台 HarmonyOS 2–4.x
  设备（或等价的华为验收环境）才能关闭；状态见 `agents/status.yaml`。
