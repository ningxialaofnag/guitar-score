# 第一次统一审计 · 第 14 段 A-P11 看谱翻页、缩放、显示选项（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审主路径 **A-P11**：看谱控件默认隐藏与点中间开合、页内滚动与重开、边缘 / 左右三分区轻点 / 横滑 / 方向键翻页、退出重开阅读页恢复；按曲缩放与手动档、五档谱面标注及重开、半页翻页开关与两段翻页及重开；以及整本损坏时的白话失败卡、坏文件时重试、恢复后重试和「返回曲库」。只检查、留证据，登记既有 D-096，不改产品源码，不评分识别准确率。

## 1. 环境与输入

- **被测包**：仍是 M5 封存的同一 `ios/build/GuitarScore-debug.app`（版本 0.2.0 (20261219)，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；未重构建、未改产品源码。
- **设备**：新建专用模拟器 `GuitarScore-FirstAudit-AP11`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `BD9CF8E2-6EB5-4F82-A695-6B5E6F9E4A81`，竖屏浅色）。身份、包和容器见 [device-and-app.txt](logs/device-and-app.txt)。
- **开卷夹具**：在没有动个人模拟器的前提下，给全新专用模拟器的 App 文档目录预置两本已存整本，供本轮从真实曲库卡打开（每例重开前从同一 seed 关机写回，避免跨用例污染）：
  1. 《爱的罗曼史》11 个阅读页的整本 `mx-book-cae87de2864ec2ba`（281,519 B，SHA-256 `655ff85a…ef6fe3`），来自保留的真实书基线，偏好 GSP1 第 5 页（索引 4），原谱 3 页 PDF；
  2. M5 本轮 A-P10 真机流程生成并复存的 `AP10-three-pages` 6 个阅读页整本 `mx-book-5ad764182df73197`（100,725 B，SHA-256 `1bc2cdba…f381213d3`），三条原谱链接同指它，原谱 PDF 与 A-P10 夹具同哈希 `5ad76418…ed0e`。
  - seed 的默认偏好为按宽、`halfPageTurns=false`、标注 `performance`、`zoomPreferences="GSZ1\n"`；只放原创文档和既有偏好，打开后所有操作均经 App 界面点按。种子与两份原文件哈希、links 见 [fixture-and-seed.txt](logs/fixture-and-seed.txt)、[seed-preferences.plist](artifacts/seed-preferences.plist)、[seed-provenance.txt](logs/seed-provenance.txt)。这里不把预置夹具当成本轮重新识别/准确率样本。
- **打开方式**：`XCUIApplication(bundleIdentifier: "com.guitarscore.app")` 只带 `--skip-guide` 启动；每例从模拟器曲库搜索对应曲名并点真实的生成谱卡，没有用 `--open`、`--zoom`、`--annotation`、`--page` 等验收捷径。

## 2. 结果

### 2.1 翻页、页内滚动、开合与重开（110.430 秒）

- 打开《爱的罗曼史》后 **工具栏默认隐藏**，轻点中间出现，再点中间隐藏；读谱页显示 `第 5 / 11 页`，随后重复开合仍第 5 页。截图 [默认隐藏第 5 页](screens/ap11-01-open-chrome-hidden-page5.png)、[点中间出现](screens/ap11-04-chrome-shown-page5.png)、[再点隐藏](screens/ap11-05-chrome-hidden-again.png)。
- **页内滚动**：在默认按宽的无控件页从纵向 82% 拖到 24%，谱面向下滚动（[滚动后](screens/ap11-02-page5-scrolled-down.png)）；去顶 120 px 状态栏后 `01→02` 有 **530,031 px（9.7568%）**不同。**杀进程普通重开**并重新打开同卡：滚动屏幕与滚动后截图去顶状态栏 **0 px 差**，仍默认隐藏控件（[重开同滚动位置](screens/ap11-03-relaunch-page5-scroll-restored.png)）。中间开合回到隐藏后与初始隐藏视图去顶也是 0 px（见 [像素差](logs/pixel-differences.txt)）。
- **翻页手势**：右边缘轻点 `5→6`，左边缘轻点 `6→5`；右三分区轻点 `5→6`，左三分区轻点 `6→5`；向左横拖 `5→6`，向右横拖 `6→5`；键盘右方向键 `5→6`，左方向键 `6→5`。每步都读到页码变化（[右边缘到 6](screens/ap11-06-right-edge-page6.png)、[横滑到 6](screens/ap11-07-swipe-next-page6.png)、[右方向键到 6](screens/ap11-08-keyboard-right-arrow-page6.png)）。
- **阅读页恢复**：再右点两次到 `第 7 / 11 页`（[重开前第 7 页](screens/ap11-09-page7-before-relaunch.png)），杀进程普通重开重开同卡 → 仍第 7 页且控件默认隐藏（[重开后第 7 页](screens/ap11-10-relaunch-page7-restored.png)）；去顶 420 px 后与重开前 0 px 差，去顶 120 px 的 49,245 px（0.9065%）差异只来自顶部临时提示带。顶栏 `返回` 回曲库，曲库卡仍在（[返回曲库](screens/ap11-11-reader-back-to-library.png)）。

### 2.2 缩放、按曲隔离、标注、半页与重开（221.179 秒）

- 从《爱的罗曼史》第 5 页打开「工具 → 显示选项」是 **按宽 已选 / 当前缩放 174%**，并写明「只影响看谱，不会改动乐谱。」（[默认选项](screens/ap11-22-display-options-default.png)）。点「100%」立即为 **100% 已选 / 当前缩放 100%**（[100% 已选](screens/ap11-23-zoom-100-selected.png)），关面板仍在第 5 页（[看谱 100%](screens/ap11-24-reader-100.png)）。
- **按曲缩放不串谱**：另开 `AP10-three-pages` 整本，显示选项仍是 **按宽 已选 / 174%**（[另一本按宽](screens/ap11-25-other-book-reader.png)、[另一本选项](screens/ap11-26-other-book-fitwidth.png)）；回《爱的罗曼史》仍 **100% 已选**（[回到目标仍 100%](screens/ap11-27-target-100-still-selected.png)）。点一次「＋」变 **125%**，整页 / 按宽 / 100% 三档均不写已选，提示改为「已用加减号手动缩放；可以选回上面三种模式，或继续微调。」（[自定义 125%](screens/ap11-28-zoom-custom-plus.png)）。
- **谱面标注五档**：点标注摘要进「谱面标注」可见全部标注、演奏默认、极简、仅五线谱、仅六线谱五项（[五档](screens/ap11-29-annotation-five-options.png)）。选「仅六线谱」回显示选项摘要为 `仅六线谱 / 只显示六线谱与品位数字`（[仅六线谱摘要](screens/ap11-30-tab-only-selected.png)），关面板并隐藏控件后谱面只见六线谱、品位数字与把位/技巧标记，五线谱与左右手字母消失（[实际看谱仅六线谱](screens/ap11-31-reader-tab-only.png)）。
- **杀进程重开后**：仍默认隐藏控件，显示选项仍是 **仅六线谱 + 当前缩放 125%**（[重开仍仅六线谱](screens/ap11-32-relaunch-tab-only-hidden.png)、[重开选项](screens/ap11-33-relaunch-tab-only-and-custom.png)）；隐藏谱面图 `31→32` 去顶状态栏 **0 px 差**。随后把标注改回演奏默认。
- **半页翻页**：开关初值 **0**；打开后值 **1**，读屏标签写明「已开…半页时按整页适配，缩放暂不可用」，整页 / 按宽 / 100% 三档均禁用（[半页开且缩放禁用](screens/ap11-34-half-page-on-zoom-disabled.png)）。关面板仍从完整第 5 页起（[半页起始整页 5](screens/ap11-35-half-page-full-start.png)）；隐藏控件后右点一次顶部变 **`第 5–6 / 11 页 · 半页翻页`**，上下拼出第 5 页下半与第 6 页上半并有中缝拖柄（[5–6 半页](screens/ap11-36-half-page-5-6.png)）；再右点一次到完整 **`第 6 / 11 页`**（[完整第 6 页](screens/ap11-37-half-page-page6.png)）；左点两次 `6→5–6→5`。两次切换分别 **386,136 px（7.108%）**和 **335,456 px（6.175%）**不同（见 [像素差](logs/pixel-differences.txt)）。
- **半页重开**：杀进程重开同卡仍回到锚点完整第 5 页，显示选项开关仍 **1**（[重开半页偏好仍开](screens/ap11-38-relaunch-half-page-still-on.png)）；关掉后值 **0**，三档缩放恢复可用（[关闭半页缩放恢复](screens/ap11-39-half-page-off-zoom-reenabled.png)、[最终状态](screens/ap11-40-final-state.png)）。本轮显示测试结束后的偏好复核：`GSP1` 目标页仍索引 4、另一本索引 0；`GSZ1` 只记目标 `custom 0.6373518`（另一本无记录）；`halfPageTurns=false`、`annotation.level=performance`（[偏好摘录](logs/preferences-after-display.txt)）。

### 2.3 加载失败卡、坏文件重试、恢复后重试与返回曲库（61.374 秒）

- 宿主在曲库已显示 `AP10-three-pages, 未知作曲家` 卡后按测试 marker 把整本临时换成 28 B 非 MusicXML（SHA-256 `63fe073b…cce998`），点卡显示 **`这首谱暂时打不开`** + 白话 **`加载失败：这份曲谱的文件内容无法读取，可能已损坏，或不是受支持的 MusicXML 格式。请返回曲库重新导入原文件。`**，有 `重试` / `返回曲库`，没有 `Traceback` 或解析内部码（[损坏失败卡](screens/ap11-51-corrupt-book-failure-card.png)、[完整页文本](logs/observed-values.txt)）。
- 坏文件仍在时点 `重试`，仍回同一张失败卡，两个按钮都在（[仍坏时重试](screens/ap11-52-retry-still-corrupt.png)）。宿主按 marker 放回原字节（100,725 B、SHA-256 `1bc2cdba…f381213d3`）后点 `重试`，直接进入读谱 **`第 1 / 6 页`**（[恢复后重试可读](screens/ap11-53-restored-book-retry-reader.png)）；顶栏 `返回` 回曲库。
- 再点同一卡前宿主第二次换成坏字节，再出现失败卡（[第二次失败](screens/ap11-54-failure-before-return.png)）；点 **`返回曲库`** 回曲库且失败卡消失（[返回曲库](screens/ap11-55-failure-return-to-library.png)）。宿主记录两次换坏、两次按原哈希恢复（`corruptions=2 restores=2 final_sha=1bc2cdba…`，[fault watch](logs/host-fault-watch.log)）。

## 3. 计数、试跑与边界

| XCUITest（AP11UITests/R227AP11AuditTests） | 结果 | 实测秒 | 覆盖 |
|---|---|---:|---|
| `testAP11ReaderTurnScrollAndRestore` | 通过 | 110.430 | 默认隐藏与中间开合、页内滚动与重开 0 px、边缘/三分区/横滑/←→翻页、第7页重开恢复、返回曲库 |
| `testAP11ZoomDisplayAndPerScorePersist` | 通过 | 221.179 | 按宽174→100→另一本仍按宽→回目标100→＋125%重开仍125%；五档→仅六线谱并重开0px；半页开关/两段翻页/重开仍开/关闭后缩放恢复 |
| `testAP11MissingBookLoadFailureRetryAndBack` | 通过 | 61.374 | 宿主换坏整本→白话失败卡；坏时重试仍失败；恢复后重试第1/6页；第二次失败卡返回曲库；原字节恢复 |

- **3 个 XCUITest 全部通过：110.430 + 221.179 + 61.374 = 392.983 秒，0 失败**。日志 [手势](logs/ap11-main-reader-gestures.log)、[显示选项](logs/ap11-display-zoom-annotation-halfpage.log)、[损坏失败卡](logs/ap11-fault-corrupt-book.log)。
- **截图 38 张、35 个不同 SHA-256**，均 2064×2752；见 [screens/](screens) 与 [SHA256SUMS](SHA256SUMS)。同一画面的少量重复来自重开验证。
- **试跑与脚本修正（不是产品缺陷）**：第一次正式跑显示选项前，宿主只覆盖偏好 plist 而没有清掉模拟器的 cfprefsd 缓存，测试读到上一用例留下的第 7 页而期望 seed 第 5 页，该次仅到准备断言就停。改为**先关机写回 seed 偏好再开机**后从 seed 正式重跑，后续三例全过；未改产品源码、验收断言或阈值。把这一试跑修正写明，不把它算成产品失败。
- **边界**：只审浅色竖屏模拟器；两指捏合/缩放上下限、半页中缝拖动、与播放的互斥、横屏双页和真机触感不在本段重验范围。「无可读页」的 0 页夹具本轮未另造；损坏整本会得到上述白话说明而非崩溃/内部码。既有 **D-096** 现象仍可见：打开《爱的罗曼史》时提示「9 个音暂时排不出指法，其余音已生成六线谱」，未修、不另编号。D-097–D-100 未在本段重验/修改。**新登记 0 条。**

## 4. 复现

- 临时工程 `/private/tmp/ipad-uitest-ap11`（源码/配置副本见 [test/](test/)，不入产品包）；XcodeGen 生成后：
  ```bash
  UDID=BD9CF8E2-6EB5-4F82-A695-6B5E6F9E4A81
  xcodebuild test -project /private/tmp/ipad-uitest-ap11/IPadUITestAP11.xcodeproj \
    -scheme AP11UITests -destination "id=$UDID" \
    -derivedDataPath /tmp/gs-first-audit-ap11-derived-main \
    -only-testing:AP11UITests/R227AP11AuditTests/testAP11ReaderTurnScrollAndRestore \
    CODE_SIGNING_ALLOWED=NO
  ```
  另外两例把 `-only-testing` 换成对应方法名、DerivedData 分开；第三例运行时同目录的 `fault_watch.py <xcodebuild stdout log> <App Documents/Library/mx-book-5ad….musicxml> <备份路径>` 监看 marker 换坏/恢复。每例前把 seed 在模拟器关机时写回，再开机；第三例结束核对整本 SHA-256 回到 `1bc2cdba…f381213d3`。
- 机器摘要：[summary.json](summary.json)；逐项观察：[observed-values.txt](logs/observed-values.txt)；像素对账：[pixel-differences.txt](logs/pixel-differences.txt)；哈希清单：[SHA256SUMS](SHA256SUMS)。

## 5. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 **A-P11「看谱翻页、缩放、显示选项」**。
- **完成项**：M5 同一最终包、全新 AP11 专用模拟器。3 个 XCUITest **392.983 秒、0 失败**，38 张截图；读到控件隐藏与开合、滚动 530,031 px 并重开 0 px、各类翻页与恢复第 7 页；按宽 174→100→另一本 174→回目标 100→＋125% 并重开仍 125；标注五档选仅六线谱后重开 0 px；半页开关/5→5–6→6/重开仍开/关闭后缩放恢复；损坏整本白话失败卡、坏时重试、恢复后重试读第 1/6 页和返回曲库。只检查留证，产品源码、模型、阈值未改。
- **新登记的问题**：**0 条**。既有 D-096 在《爱的罗曼史》第 5 页再现（9 个音无指法提示），未修；D-097–D-100 保持未修。
- **下一轮计划项**：继续第一次统一审计，按主路径表审 **A-P12「页码、书签、阅读位置」**；仍只检查、留证据、登记缺陷，不修已登记缺陷。
