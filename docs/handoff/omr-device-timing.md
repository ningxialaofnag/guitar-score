# homr OMR 真机耗时实测（T-0507 第 43 批，2026-12-15）

> 本文件补上 T-0507 一直缺的「真机耗时」证据：同一 App 入口（`--omr-demo` → `recognizePickedFile`）
> 在真 iPad 上跑完 homr 管线，结果取 App 校对页右上角的端到端毫秒数。

## 1. 设备与构建

| 项 | 值 |
|---|---|
| 设备 | iPad Pro 12.9″ 第 5 代（iPad13,8，M1，8 核），本机 `看谱PAD`，UDID 2A9CF620-B744-51CE-B6E8-9AC5F1700109 |
| 系统 | iPadOS 27.2.1（连接 Mac 直装） |
| 构建 | `ios/sign_and_install.sh` 的 **Release** 签名包（Team H2W6D9SVD3，`com.guitarscore.app`） |
| 线程 | `activeProcessorCount / 2` 限 1–4 → 8 核取 **4 线程**（`PageRecognition.ios.kt`） |
| 模型 | 随包 6 个 homr fp32 ONNX（segnet / encoder / decoder / staff_relations / staff_pieces / numbers）+ ONNX Runtime 1.20.0 静态链接 |
| 计时口径 | `recognizePickedFile` 从「解码页面」起，到 `recognizePageOnDevice` 返回（含 6 个模型加载、版面、推理、生成 MusicXML），**不含**之后 `HomrOmrAdapter` 的乐理校验；与 App 校对页右上角显示的是同一个 `model.elapsedMs` |

两页用 `OMR_TEST_PAGE=<图片>` 随包放进 `TestPages/omr-page.png`，App 以 `--omr-demo` 启动即识别该页。

## 2. 结果

| 页 | 尺寸 | 真机耗时（iPad M1 Release） | 模拟器对照（iPad Pro 13″ M5 Debug） | 输出 |
|---|---|---|---|---|
| 清晰 OSMD p01（Sor Op.60 No.1 单页） | 2203×949 | **4140 ms** | 6.6 s | 64 音符；校验 **0 错 0 警 0 提**；圈号候选 0、弦号候选 0、右手字母候选 0、未圈左手数字候选 3 |
| 真实扫描页 `real-lagrima-p1` | 2480×3509 | **8097 ms** | 15.6 s | 校验 **16 错**（全是 `MEASURE_DURATION_MISMATCH`，小节 9/8 读成 2400/1920 tick，与模拟器同一页同样 16 错）；无崩溃 |

对照（不同构建/设备，仅作量级参考）：Android 模拟器（Pixel Tablet，Android 16）清晰 PNG 9.256 s、84 页 PDF 第 9 页 19.498 s。

证据截图（`devicectl device capture screenshot`，2048×2732）：

- `assets/device-ipad-omr-clear-p01-2026-12-15.png`：校对页显示 4140 ms、0 错、64 个识别音符。
- `assets/device-ipad-omr-real-scan-2026-12-15.png`：校对页显示 8097 ms、16 个 `MEASURE_DURATION_MISMATCH`、「保存到曲库（待处理 16）」禁用。

## 3. 复现

```bash
cd ~/看谱软件/guitar-score
export JAVA_HOME=$(bash _ci/jdk-home.sh)
OMR_TEST_PAGE=/tmp/homr-bench/real-lagrima-p1.png bash ios/sign_and_install.sh   # 签包 + 安装 + 启动
# 必须先把已在跑的 App 结束，否则 devicectl 只把它带到前台、不会重读启动参数：
xcrun devicectl device process terminate --device 00008103-001C38AA2223001E --pid <pid>
xcrun devicectl device process launch --console --device 00008103-001C38AA2223001E \
  com.guitarscore.app -- --omr-demo
# 等识别完成（清晰页 ~5 s、真实扫描页 ~10 s）后截图看右上角毫秒数：
xcrun devicectl device capture screenshot --device 00008103-001C38AA2223001E --destination /tmp/ipad-omr.png
```

注意：

- `--console` 没有收到 Kotlin `println`（`[homr]`/`[homr-ort]` 调试行）的输出，所以本批数据取自 UI 显示的
  `elapsedMs`；需要分阶段耗时（segnet/encoder/decoder）时仍要用 `HOMR_DEBUG` 或加日志落盘。
- 两台模拟器与模拟器测试不同构建配置（Debug vs Release），上表的对照列只说明量级，不能当作严格比例。
- 测完应把不带 `OMR_TEST_PAGE` 的常规包重新装回设备；带测试页的包只是把一张演示图多放进
  `TestPages/`，不影响其它功能。

## 4. 结论与仍未完成

- **ADR-011 的真机性能关**（iPad M1 及以上单页 ≤120 s，后台导入口径）已由本机 iPad 实测满足：
  清晰页 4.14 s、真实扫描页 8.10 s，分别约为预算的 3.5% / 6.7%；App 的 60 s 识别超时也有约 7× 余量。
- 真机上的**识别质量与模拟器一致**：清晰页 0 错 0 警、64 音；真实扫描页同样 16 个时值错误，说明
  Android 模拟器/iPad 模拟器上看到的错误不是模拟器独有。
- 仍未完成（T-0507 保持 doing）：
  - **单页人工修正 ≤3 分钟**：需要真人三人中位数，不是设备能补的；
  - **真实吉他扫描页的逐音真值**：GAPS 20 页是清晰渲染页、T-0008 的 10 页是真老扫描但非吉他独奏；
  - **Android 真机平板**的对应计时（本机只有 Pixel Tablet 模拟器）；
  - **homr 权重与训练数据对外分发的法务确认**（见 `omr-homr-license.md`）；
  - 指法通道在真实扫描页上的逐页复核、分阶段耗时。
