# T-0507 外联包（2026-12-16）

> 四项外部验收（N-24 真人计时、Android 真机耗时、真实吉他扫描真值、法务确认）的邀请文案和可发送文件。
> 对应执行单：`docs/handoff/t0507-external-acceptance.md`。本文件只解决「怎么开口、发什么、收回来交什么」，
> 不改变任何判据。

## 一、现成文件

`dist/t0507-outreach/`（本机生成，不入 git）：

| 文件 | 给谁 | 说明 |
|---|---|---|
| `GuitarScore-N24-测试者包.zip` | 3 位能读五线谱的测试者 | 10 张样本 PNG + 测试者说明（**不含真值和判据**）；组织者另保留 `dist/n24/` 里的真值与记录表 |
| `N-24-测试者说明.pdf` | 测试者 | 一页操作说明，可直接打印或微信发送 |
| `GuitarScore-真值核对包.zip` | 一位古典吉他演奏者/老师 | 3 页扫描图 + 3 份 OMR 草稿 + 核对说明；`corrected/` 留空 |
| `吉他真值核对说明.pdf` | 古典吉他演奏者/老师 | 与真值包相同的核对说明，可单发 |
| `Android真机测试说明.pdf` | 有 Android 平板的人 | 装 APK、两页各跑冷/热各一次的记录方法 |
| `T-0507-法务问询.pdf` | 法务/律师 | 两个问题、事实、许可摘录、训练数据清单 |
| `邀请文案.md` | 你 | 四类人的微信/邮件短文案，直接复制 |

对应的仓库文档：

- `docs/handoff/t0507-tester-instructions.md`：N-24 测试者说明（不含判据）。
- `docs/handoff/t0507-android-tester-instructions.md`：Android 真机耗时测试说明（给测试者）。
- `docs/handoff/t0507-legal-inquiry.md`：法务问询说明的源文件。
- `docs/handoff/t0507-invite-messages.md`：四类对象的微信/邮件短文案。
- `docs/handoff/t0507-external-acceptance.md`：判据、流程、记录表与回填位置。
- `dist/t0507-truth/README.md`：吉他真值的核对与交付说明。

## 二、N-24（3 位读谱者）

**发什么**：`GuitarScore-N24-测试者包.zip` 或只发 `N-24-测试者说明.pdf`；样本已在 iPad 的
「文件 → 我的 iPad → 吉他谱务 → n24-pages」。**不要**把 `dist/n24/truth/` 或执行单发给测试者。

**谁来**：3 位能熟练读高音谱表（吉他高八度记谱）的人；不需要会弹吉他。测试者不要提前看识别结果。
**注意**：按执行单 §1.3，三人使用同一台 iPad；组织者准备另一台设备计时，先做一次不计时预热。
**开始前先解锁 iPad**，确认 App 能启动、n24-pages 在「文件」中可见，再约人。

**回来后**：把每人每页的秒数按 `dist/n24/n24-record.csv` 记录，运行
`python3 tools/omr-corpus/n24_timing.py --csv dist/n24/n24-record.csv --mode formal`，
把结果填进执行单 §1.7。

## 三、真实吉他扫描真值（一位古典吉他演奏者/老师）

**发什么**：`GuitarScore-真值核对包.zip`（3 页候选，任选 2 页，多做的页也算）。
**收什么**：`corrected/<页ID>-corrected.musicxml`（或 MuseScore 可导出的同内容 MusicXML）+
核对者署名、日期、是否允许留存作测试集；只抽查的请注明范围。
**注意**：草稿不是真值，不能拿 OMR 自证；核对者只负责音高、时值、小节结构，指法不是 compare.py 口径。

## 四、Android 真机平板

**发什么**：当前 debug APK `android/app/build/outputs/apk/debug/androidApp-debug.apk`（约 279 MB，
含 6 个模型与四 ABI 的 ONNX Runtime），以及测试页 `dist/n24/pages/p01.png`、`p02.png`。
**需要**：Android 8+ 平板，开 USB 调试，装 APK 后按执行单 §2 每页跑冷/热各一次。
**记录**：设备型号、Android 版本、RAM、APK 大小、每页 elapsedMs、是否 60 s 超时/崩溃。
**说明**：当前只有 debug APK；这不影响真机耗时验收，但记录里要写明构建类型。

## 五、法务

**发什么**：`T-0507-法务问询.pdf`，邮件正文可用 `邀请文案.md` 第四节。
**重点**：问 1 是训练数据（ImageNet 骨干、DeepScoresV2、GrandStaff 等）对分发权重的影响；
问 2 是 App Store/TestFlight（及 Android 商店）下 AGPL 源码提供义务，以及商店条款/DRM 与
AGPL、CC BY-SA 的兼容性。**在拿到书面结论前，不对外商用/正式分发**（工程侧口径）。
**收什么**：对两个问题的明确结论（邮件即可），填进执行单 §4.1。

## 六、六件事之后由 DSH 做

收到任一结果后，把原始记录/文件/结论放回项目：N-24 汇总填执行单 §1.7；真值用
`omr-corpus truth` + `homr-kotlin` 跑 compare.py 填 §3.4；Android 填 §2.4；法务填 §4.1。
然后更新 `agents/status.yaml` T-0507 并跑 `python3 bin/progress.py`；四项齐了才评估 T-0507 是否能关。
