# 试用包、签名与回滚（T-0603）

> 状态：**本机没有 Apple 开发者证书**，所以真机 IPA 只做到「正确组装、平台校验通过、**未签名**」。
> 签名那一步需要作者的 Apple 开发者账号；本仓不伪造证书、也不绕过签名。
> 模拟器包可以直接安装，回滚演练已经真实跑过（见 §5）。

## 1. 产物与命令

```bash
# 打试用包（要求工作区干净；会重建模拟器 release 与真机 arm64 release 两个 .app）
bash _ci/trial_package.sh

# 复用已建好的 release .app 重打包（调试时）
SKIP_BUILD=1 ALLOW_DIRTY=1 bash _ci/trial_package.sh

# 安装 → 升级 → 回滚 演练（需要一台已启动的 iPad 模拟器）
SKIP_BUILD=1 bash _ci/rollback_drill.sh
```

产物都在 `dist/trial/`（二进制目录被 `.gitignore` 忽略）：

| 文件 | 用途 | 说明 |
|---|---|---|
| `GuitarScore-<版本>-trial-<短提交>-simulator.zip` | 模拟器试用 | ad-hoc 签名；解压后 `xcrun simctl install booted .../GuitarScore-release.app` |
| `GuitarScore-<版本>-trial-<短提交>-device-unsigned.ipa` | 真机试用 | `Payload/GuitarScore.app`，arm64，iOS 17+，**未签名**，必须先重签（§3） |
| `GuitarScore-<版本>-trial-<短提交>.manifest.json` | 机读清单 | 提交、dirty、版本、双包 sha256、静态检查结果 |
| `LATEST.json` / `PREVIOUS.json` | 回滚指针 | 每次打包前自动保存上一份 manifest 为 `PREVIOUS.json` |
| `*.sha256` | 校验 | `shasum -a 256 -c <file>.sha256` |

打包脚本会拒绝以下情况：工作区不干净（除非 `ALLOW_DIRTY=1`）、包体超过 120 MB（N-29）、真机二进制不是 arm64、真机 plist 平台不是 `iPhoneOS/iphoneos`、引用了非系统动态库、真机包意外带了签名。真机 `.app` 由 `MODE=release DEVICE=1 bash ios/build_app.sh` 生成（`ios/build/GuitarScore-release-device.app`），只把 Info.plist 的平台字段改成真机取值，其余键与模拟器同源。

## 2. 当前包（构建时点）

提交 `6a70277`，工作区干净（dirty=false）：

- 模拟器包 `GuitarScore-0.1.0-trial-6a70277-simulator.zip` 11.7 MB，sha256 `430e862d84f4e42634e8b641966b09b5dfb52fb54b82acdd0eeffd53668cd00d`
- 真机未签名 IPA `GuitarScore-0.1.0-trial-6a70277-device-unsigned.ipa` 11.7 MB，sha256 `2ae77e50b24001d7e75f4c97bca5da120d4ac8b799c414e6248619bafd133356`
- 检查：架构 `arm64`、平台 `iPhoneOS`、非系统动态库 0、`codesign` 返回非 0（未签名）。

重新打包后以 `dist/trial/LATEST.json` 指向的 manifest 为准；`PREVIOUS.json` 自动保留上一份。

## 3. 真机安装与签名的现实路径

> 2026-12-15 晚更新：已补最小 Xcode 工程 `ios/xcode/GuitarScore.xcodeproj`
> （`ios/xcode/project.yml` 生成，只做签名/安装壳，界面和资源仍与 `build_app.sh` 共用）。
> 用户有 iPad 后，在 Xcode 登录 Apple ID，运行 `bash ios/sign_and_install.sh` 即可自动
> 申请免费 Team 描述文件、签名、安装并启动；iPad 就绪前的准备与 T-0007 测量埋点见
> `docs/handoff/device-signing.md`。下面 1–3 条为原有备选路径，保留作参考。

先说明现状：仓库是 `swiftc` 直接链接 KMP 静态 framework 的组装方式，**没有 `.xcodeproj`**。所以：

1. **没有 Apple 开发者账号（免费 Apple ID）**：用 [Sideloadly](https://sideloadly.io/) 或 AltStore 在本机对 `device-unsigned.ipa` 重签并装到 iPad。免费账号的个人 Team 签名 **7 天过期**，到期需重签；最多同时 3 个自签 App。装之前要在 iPad「设置 → 隐私与安全性 → 开发者模式」打开，并在「VPN与设备管理」信任开发者。
2. **有付费 Apple Developer Program 账号**：推荐先补一个最小 Xcode 工程（壳 + 引用 `GuitarScoreApp.framework`）再用 Xcode Archive → TestFlight / Ad-Hoc。TestFlight 内测 90 天、最多 100 名外部测试者，是「试用组织」最省事的路；Ad-Hoc 需要收集设备 UDID（每账号每年 100 台）。**本仓目前缺 `.xcodeproj`，这一步未做**，是后续卡。
3. **命令行手工重签**（知道自己在做什么时）：需要 `.mobileprovision` + 对应证书，`codesign -f -s "Apple Development: ..." --entitlements ... GuitarScore.app` 并嵌入描述文件；没有证书时这一步无法在本机完成。

合规边界：`com.guitarscore.app` 是当前 bundle id，正式上架前需要作者的开发者账号里注册；麦克风用途描述已写在 Info.plist（实时校准用），隐私边界见 §6。

## 4. 试用组织（谁、测什么、怎么收反馈）

**建议对象**：3–5 位会弹古典吉他的琴友，其中至少 1 位用较老款 iPad（非 M 系列）以覆盖性能下限。

**试用前**：把试用包 + sha256 + 本文 §3 的安装方式发给试用者；提醒首次打开「文件」App 往「吉他谱务」拷一份 MusicXML（或从邮件/网盘保存到文件再分享到 App）。

**试用清单**（每项记通过/失败/说明）：

| # | 场景 | 期望 | 已知边界 |
|---|---|---|---|
| 1 | 曲库列出内置 5 首并打开 | 整页六线谱渲染出来 | 首次进入需 1 秒内 |
| 2 | 从「文件」导入自己的 MusicXML | 自动入库并能打开 | 只认 `.musicxml`/`.xml` |
| 3 | 指法编辑、锁定一个音后重算 | 锁定音不变、其余更新 | — |
| 4 | 播放/速度/循环 | 光标跟随、音频出声 | 无 |
| 5 | 校准模式（需麦克风权限） | 显示实时判定与结束报告 | 真机延迟未标定（T-0007），门限可能偏松/偏紧 |
| 6 | 手写批注与演奏模式 | 可写可擦、翻页 | — |
| 7 | 设置页匿名统计开关（原曲库底部，2026-12-15 移入设置） | 可关，关后事件文件清空 | **尚无网络上传**，事件只落本机 `Documents/Telemetry/events.jsonl` |
| 8 | 导入五线谱扫描页 | — | **未提供界面/识别通道未接外壳**，属 T-0507/T-0008 范围 |
| 9 | 安卓/鸿蒙设备 | — | 尚无外壳（T-0601） |

**反馈**：让试用者回传（i）上表结果、（ii）iOS/设备型号、（iii）截图/录屏、（iv）出错时的本机 `Documents/Telemetry/events.jsonl`（共享「文件」或回传，不含谱面内容与录音）。不要收集 Apple ID 密码、证书或描述文件。首批 10–20 人的正式试用是 M4 的事，这里只做 3–5 人小范围试用组织方案与物料。

## 5. 回滚演练记录（真实执行）

命令：`SKIP_BUILD=1 bash _ci/rollback_drill.sh`；设备 iPad Pro 13-inch (M5) 模拟器（iOS 26.5）；证据在 [`trial-rollback.json`](trial-rollback.json)、截图 [`trial-candidate.png`](assets/trial-candidate.png) 与 [`trial-rollback.png`](assets/trial-rollback.png)。

流程与结果（2026-12-14，干净树候选 `6a70277`，dirty=false）：

| 步骤 | 包 | 安装后二进制 sha256 与预期一致 | 启动后 3 秒进程存活 | 版本 |
|---|---|---|---|---|
| 基线（MVD `179bd5a`） | `dist/mvd/GuitarScore-0.1.0-mvd-179bd5a.zip` | ✓ | ✓ | 0.1.0 |
| 候选（试用包 `6a70277`） | `dist/trial/GuitarScore-0.1.0-trial-6a70277-simulator.zip` | ✓ | ✓ | 0.1.0 |
| 回滚（重装基线） | `dist/mvd/...-179bd5a.zip` | ✓ | ✓ | 0.1.0 |

结论：**PASS**。回滚就是把候选包卸掉、重装上一版基线包，再用「安装容器里的二进制 SHA-256 等于基线 manifest 记录值 + 启动后进程存活」核对。真机上述流程相同，但每一步前都需重新签名；因为签名还在外部证书手里，**真机回滚未实测**。

app 数据不受卸装安装影响（曲库、设置、Telemetry 文件保留在容器数据区；如果苹果改了容器迁移策略，重装后用户导入的谱仍在 `Documents/Library` 的前提是同 bundle id 升级/重装）。

## 6. 隐私与限制摘要

- 试用包不采集谱面内容、文件名、批注、录音、账号/设备标识；遥测只在本机 JSONL，默认开、设置页可关并清空（T-0602；开关 2026-12-15 从曲库底部移到设置页）。
- 真机包未签名：`lipo -archs`=arm64、`otool -L` 无非系统库、`codesign` 拒绝；无法在本机安装验证真机行为。
- 未做：Xcode 工程/TestFlight 归档、免费证书自动重签脚本、真实试用者招募与反馈回收、真机回滚。
- 回滚演练不覆盖 app 内部数据迁移失败（当前版本没有持久化 schema 迁移）。
