# 第一次统一审计 · 第 19 段 A-P16 节拍器 / 调音器（2026-12-23）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审主路径 **A-P16「节拍器 / 调音器」**：曲库与看谱工具入口、运行态找回、停止、开调音器停节拍器；节拍器 BPM ±1 / Tap / 每小节 / 细分 / 首拍重音、按曲与全局记忆、重开保留；调音器麦克风权限允许/拒绝/重试、无输入诚实状态、六弦与定弦跟随、锁弦和 A4 参考音高跨重启。只检查、留证据、登记缺陷，不改产品源码，不评分识别准确率。

## 1. 环境与输入

- **被测包**：M5 封存同一 `ios/build/GuitarScore-debug.app`（版本 `0.2.0 (20261219)`，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；未重构建、未改产品源码、模型或阈值。
- **设备**：新建专用模拟器 `GuitarScore-FirstAudit-AP16`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `6DF2C6C8-88B0-4D77-A52D-F9BB4B6CBDDD`，竖屏浅色）。见 [device-and-app.txt](artifacts/device-and-app.txt)。
- **起点**：每例前从只读 51 本真实基线 `/private/tmp/r202-start` 逐例整份恢复 Documents 与本机偏好。基线 `Documents` 364 文件 = 51 原谱 PDF、51 本整本稿、219 份校对页、219 条链接；偏好 plist 21 项键的 SHA-256 `31aca3f7…c7e1e49`。相关初值：`metronome.spec=GS-METRO-v1;bpm=96;beats=3;subdivision=1;accent=1`、本曲 `mx-book-cae87de2864ec2ba` 同值、`tuner.preferences=GS-TUNER-v1;a4=440;lock=0`。A、B 用例前额外 `simctl privacy reset microphone`。见 [baseline-and-seed.txt](artifacts/baseline-and-seed.txt)、[preferences-before.txt](artifacts/preferences-before.txt)。
- **方式**：4 个 XCUITest，全部从 App 真实界面进入和点按；各例前 `reset_seed.sh` 硬恢复并确认输出 364/51/219；只传 `--skip-guide`。测试工程及只读测试代码见 `test/`（不入产品包）。

## 2. 结果

### 2.1 A · 调音器：拒绝权限 → 原因/出路 → 重试不重复弹 → 两入口均诚实降级（63.725 秒，5 张）

- 曲库顶栏 `调音器` 按钮打开系统权限弹窗，用途文案实测 `用于实时听音校准：听你弹到哪里、哪个音不准。录音只在本机处理，不上传。`，按钮 `不允许 / 允许`（[弹窗](screens/ap16-a01-mic-permission-alert.png)）。
- 点 `不允许`：面板标题状态 `麦克风不可用`；正文 `麦克风权限被拒绝；到「设置 → 吉他谱务 → 麦克风」打开` + `重试`；六弦、五线谱参照和参考音高 440 控件仍在，无 `正在听`（[拒绝态](screens/ap16-a02-denied-state.png)）。
- 点 `重试`：app/springboard `alerts=0`，不再弹权限窗；原因变为 `无法打开麦克风；检查系统输入设备与权限` 仍带重试（[重试后](screens/ap16-a03-after-retry.png)）。关闭再从曲库重开：仍 `alerts=0`、同一白话原因，不假装开始收音（[重开](screens/ap16-a04-reopen-denied.png)）。
- 打开《爱的罗曼史》看谱 → `工具` → 工具根页 `调音器`：实读 `本曲定弦 标准：6=E 5=A 4=D 3=G 2=B 1=E · 已跟随本曲`，仍 `麦克风不可用` + `无法打开麦克风；检查系统输入设备与权限` + `重试`，`alerts=0`，显示 `麦克风权限被拒绝` 式白话原因、无内部异常（[看谱入口](screens/ap16-a05-reader-denied.png)）。全部检查中无 `Traceback` / `INFERENCE_FAILED` / `Exception`。

### 2.2 B · 调音器：允许后如实报无输入；六弦/跟随本曲；锁弦与 A4 跨重启（74.255 秒，6 张）

- 重置权限后点 `允许`：模拟器没有可用麦克风输入，实测 `麦克风不可用` + `没有可用的麦克风输入。请检查系统的麦克风权限和音频输入后重试。` + `重试`；`正在听` 不存在、`正在听你弹…` 不存在，不冒充收音（[允许但无输入](screens/ap16-b01-allowed-state.png)）。
- 六弦常驻一条都不少：`第 1 弦 E4 / 第 2 弦 B3 / 第 3 弦 G3 / 第 4 弦 D3 / 第 5 弦 A2 / 第 6 弦 E2`；定弦四档 `标准 / Drop D / DADGAD / 降半音` 可选，`自动选弦` 选中；参考音高默认 `440 Hz` 及 415/432/440/442/444/466 快捷值（[六弦440](screens/ap16-b02-six-strings-440.png)）。
- 点第 3 弦格：`已锁定 3 弦 · 点其他弦可切换`、`第 3 弦 · G3`（[锁3弦](screens/ap16-b03-locked-third-string.png)）。点 `参考音高提高 1 Hz`：440→441，锁3弦保持（[441](screens/ap16-b04-reference-441-lock3.png)）。
- 关闭→杀进程→普通重开→再进曲库调音器：不弹权限窗；实读 `441 Hz`、`已锁定 3 弦`，说明参考音高与锁弦均落本机偏好（[重开仍441/锁3](screens/ap16-b05-relaunch-reference-441-lock3.png)）。点 `恢复参考音高 440 Hz` 与 `自动选弦`，恢复 `440 Hz`、自动选弦，最终画面与初始 440 状态逐像素同哈希（[恢复](screens/ap16-b06-restored-440-auto.png)）。

### 2.3 C · 节拍器：BPM ±1、Tap、每小节/细分/重音与跨重启保存（107.390 秒，10 张）

- 看谱第 5/11 页 `工具 → 节拍器`：本曲基线实读 `96`、3 拍选中、`《爱的罗曼史》· 节拍器设置单独保存`、`曲谱标注：3/4`、`已采用`、`未开始`（[初始96/3](screens/ap16-c01-initial-96-3.png)）。
- 点 `+` 96→97（[97](screens/ap16-c02-bpm-plus-97.png)），点 `−` 97→96。连点 `Tap 测速` 3 下后实读大号 BPM `55`（由测试事件实际间隔计算，范围 20–300 内，确已改变，证明旧版单调时钟 bug 未回归；[Tap后55](screens/ap16-c03-tap-tempo-updated.png)）。
- 恢复 96 后改为 `84 / 每小节 3 / 细分 八分 / 首拍重音关`，选中态可读、三个拍点仍在（[自定义四项](screens/ap16-c04-custom-84-3-eighth-no-accent.png)）。`开始` 后浮层收起，曲库看谱工具栏顶栏节拍器图标变绿且无障碍名 `节拍器，正在响`（[起播](screens/ap16-c05-running-from-reader.png)）。点绿色图标重开：`运行中`、`停止`、仍 84 / 3 拍选中（[运行中面板](screens/ap16-c06-running-panel-84.png)）。
- 运行态点 `+`：84→85，面板仍 `运行中`、仍是 `停止`（[运行中改85](screens/ap16-c07-running-changed-to-85.png)）→ 点 `停止` 回 `开始`（[停止](screens/ap16-c08-stopped.png)）。
- 关闭→杀进程→普通重开→同一本再开：实读 `85`、3 拍选中、`八分` 选中、`首拍重音关`，四项都跨重启保留在《爱的罗曼史》名下（[重开仍85/3/八分/重音关](screens/ap16-c09-relaunch-85-3-eighth-noaccent.png)）。还原 `96 / 3 / 四分 / 首拍重音开`，实读已采用 3/4、`未开始`（[还原基线](screens/ap16-c10-restored-baseline.png)）。

### 2.4 D · 曲库起播跨看谱不停；停止清标记；开调音器停表；按曲与全局独立且持久（248.038 秒，19 张）

- 本曲工具基线 `96 / 3`，`曲谱标注：3/4 / 已采用`（[S03基线](screens/ap16-d01-s03-own-96-3.png)）。返回曲库顶栏开节拍器（无曲谱上下文）：`72 / 4` 可选、3 拍对应 4 拍点（[曲库72/4](screens/ap16-d02-library-72-4.png)）。`开始` 后曲库入口变 `节拍器，正在响`、绿色（[曲库运行](screens/ap16-d03-library-running.png)）。
- 不停止直接打开本曲看谱：工具根页 `节拍器 … 正在响`，顶栏图标仍绿（[工具根页正在响](screens/ap16-d04-reader-tools-running.png)）；点该行重开面板 `运行中`、仍 72/4、按钮 `停止`（[运行中面板72/4](screens/ap16-d05-reader-running-panel-72-4.png)）。不停止返回曲库仍 `节拍器，正在响`（[返回曲库仍高亮](screens/ap16-d06-library-return-still-running.png)）。
- 再进本曲工具 → 面板点 `停止`：回 `开始`（[停止](screens/ap16-d07-stopped-in-reader.png)）；关闭后工具根页该行 `正在响` 消失（[停止后清标记](screens/ap16-d08-reader-tools-after-stop.png)）。
- 停止后从本曲入口重开：载入本曲自己的 `96 / 3`（不是全局 72/4；[本曲96/3](screens/ap16-d09-s03-own-96-3-again.png)）。从本曲起播（绿色图标，[本曲起播](screens/ap16-d10-s03-own-running-before-tuner.png)）→打开工具→点 `调音器`：调音器真实打开，实读 `本曲定弦 标准… 已跟随本曲`（[开调音器](screens/ap16-d11-tuner-opened.png)）→关闭调音器，工具根页无 `正在响`、顶栏节拍器不再绿，确认开调音器会先停节拍器（[无正在响](screens/ap16-d12-after-tuner-no-running.png)）。
- 本曲节拍器改 `84`（[本曲84](screens/ap16-d13-s03-changed-84.png)）→杀进程重开→曲库顶栏最近一次读 `84`（[曲库84](screens/ap16-d14-library-last-used-84.png)）→改全局 `120 / 2`（[全局120/2](screens/ap16-d15-library-global-120-2.png)）→进本曲工具仍 `84 / 3`、`曲谱标注：3/4`，不被全局覆盖（[本曲84独立](screens/ap16-d16-s03-own-84-while-global-120.png)）。打开本曲记最近一次 84（设计）→杀进程重开曲库最近 84、`未开始`（[重开曲库84](screens/ap16-d17-library-most-recent-84-persisted.png)）→本曲仍 84/3（[重开本曲84/3](screens/ap16-d18-s03-own-84-persisted.png)）。
- 还原本曲 `96 / 3`（[还原](screens/ap16-d19-s03-restored-96-3.png)）。宿主读盘与测前基线 plist 逐字节同 SHA-256：`metronome.scores` 仍只本曲一行 `bpm=96;beats=3;subdivision=1;accent=1`，全局 `metronome.spec` 96/3、`tuner.preferences` 为 `a4=440;lock=0`；`Documents` 364/51/219 未变。见 [preferences-after.txt](artifacts/preferences-after.txt)。

## 3. 计数、试跑与边界

| XCUITest | 结果 | 实测秒 | 截图 | 覆盖 |
|---|---|---:|---:|---|
| `R231AP16AuditTests/testAP16A_TunerDeniedThenRetryCloseReaderEntry` | 通过 | 63.725 | 5 | 权限用途、不允许、原因+设置指引+重试、不重复弹、重开/看谱工具入口均诚实状态、无内部异常 |
| `R231AP16AuditTests/testAP16B_TunerAllowedHonestStateSixStringsLockAndReferencePersists` | 通过 | 74.255 | 6 | 允许后无输入报错不冒充收音、六弦/四定弦/参考档位、锁3弦、440→441跨重启、还原440/自动选弦 |
| `R231AP16AuditTests/testAP16C_MetronomeControlsTapTempoAndRelaunchPersistence` | 通过 | 107.390 | 10 | 96→97→96、Tap(55)、84/3/八分/重音关、起播、运行中改85、停止、重开四项保留、还原96/3/四分/重音开 |
| `R231AP16AuditTests/testAP16D_MetronomeLibraryStartReaderStopTunerStopsAndPerScoreMemory` | 通过 | 248.038 | 19 | 曲库72/4起播跨看谱响、停后清标记、开调音器先停表、本曲96/3独立于全局120/2、按曲84跨重启与全局最近84、还原 |

- **4 个 XCUITest 全部通过：493.408 秒、0 失败、40 张截图、34 个不同 SHA-256，全部 2064×2752。** 原始日志 [A](logs/ap16-A.log) / [B](logs/ap16-B.log) / [C](logs/ap16-C.log) / [D](logs/ap16-D.log)；逐项值 [observed-values.txt](logs/observed-values.txt)、逐例结果 [test-results.txt](logs/test-results.txt)；散列 [SHA256SUMS](SHA256SUMS)。6 组同哈希均为等价状态：A重试后/重开拒绝、B初始440/还原440自动、C停止85/重开85、D曲库起播/返回仍响、D停止后/开调音器后、D曲库84/重开曲库84。
- **试跑与脚本修正（都不是产品失败，最终不计失败）：**
  1. B 首跑用完整无障碍文本 `第 1 弦 E4` 精确匹配失败；实测按钮组合标签为 `第 1 弦 E4, 1 弦, E4`，改为真实前缀匹配后通过；未改产品。
  2. D 首跑在返回曲库后第二次用占位 StaticText 聚焦失败（无键盘焦点）；测试改为真实 `TextView` 搜索框并确认键盘焦点后通过。第二处脚本修正是本曲起播后浮层收起，补一步真实点 `工具` 后再进调音器；均只是测试驱动适配。
- **边界**：
  - 只在浅色竖屏 iPad Pro 13-inch (M5) 模拟器上审；未在真机测麦克风权限系统设置跳转、真实声源/调音准确度、触感或录声。模拟器无可用麦克风输入，所以允许权限后只验证了 `麦克风不可用` 的白话原因，不把调音器「正在听」说成已验。
  - 节拍器只以界面状态（`未开始/运行中/停止/正在响`、选中态、BPM、重开值）为可观察量；未录声、未判断节拍声是否可闻或节拍精度，也未在真机验证锁屏/后台走拍。BPM+/-、Tap、细分、重音在界面与偏好均有实读；全局 4 拍与每曲 3 拍互相独立已实点。
  - **新登记缺陷 0 条**；既有 **D-096** 在 A/B/C/D 多张看谱截图仍见《爱的罗曼史》第 5 页 `9 个音暂时排不出指法，其余音已生成六线谱`，不阻断 A-P16、不另编号、未修；D-097–D-101 本段不重验、保持未修。
  - 识别准确率 >99% 与单页识别 ≤10 秒两条硬指标不在本段宣称达标；审计尚未结束，仍不修。

## 4. 复现

- 测试工程与只读审计代码：`/private/tmp/ipad-uitest-ap16`（`Tests/R231AP16AuditTests.swift`、`Host/HostApp.swift`、`project.yml`、`reset_seed.sh` 的副本见 [test/](test/)；不入产品包）。XcodeGen 后逐例 `/private/tmp/ipad-uitest-ap16/reset_seed.sh` 再单跑 `-only-testing:AP16UITests/R231AP16AuditTests/<方法名>`；A/B 首加 `RESET_MIC=1`。
- `xcodebuild test-without-building -project /private/tmp/ipad-uitest-ap16/IPadUITestAP16.xcodeproj -scheme AP16UITests -destination "id=6DF2C6C8-88B0-4D77-A52D-F9BB4B6CBDDD" -derivedDataPath /tmp/gs-first-audit-ap16-derived -resultBundlePath <result.xcresult> -only-testing:AP16UITests/R231AP16AuditTests/<方法> CODE_SIGNING_ALLOWED=NO`
- 机器摘要：[summary.json](summary.json)；哈希清单：[SHA256SUMS](SHA256SUMS)；偏好快照在 [artifacts/](artifacts)。

## 5. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 **A-P16「节拍器 / 调音器」**。
- **完成项**：M5 同一最终包、全新 AP16 专用模拟器、51 本真实基线。4 个 XCUITest **493.408 秒、0 失败、40 张截图（34 个 SHA-256）**。调音器拒绝/允许两路都留证：拒绝有原因、设置出路、重试不重复弹、重开和看谱工具入口都诚实报错且无内部异常；允许后无输入如实告知、不假装正在听；六弦四定弦、锁 3 弦、A4 440→441→重开 441→还原 440/自动选弦。节拍器 96→97→96、Tap 实测 96→55；改 84/3/八分/重音关后起播变绿，运行中可找回并改到 85，停止清标记，重开四项仍在；曲库 72/4 起播跨看谱继续、返回仍高亮；打开调音器自动停表；本曲 84/3 不被全局 120/2 覆盖，重开按曲 84 和全局最近 84 都保留并还原 96/3/四分/重音开；宿主 plist 与 Documents 回基线同哈希。
- **新登记的问题**：**0 条**。既有 D-096 再现未修；D-097–D-101 未重验、保持未修。
- **下一轮计划项**：继续第一次统一审计，按主路径表进入 **A-P17「演奏模式 / 实时校准 / 转谱」**；仍只检查、留证据、登记缺陷，不修已登记缺陷。
