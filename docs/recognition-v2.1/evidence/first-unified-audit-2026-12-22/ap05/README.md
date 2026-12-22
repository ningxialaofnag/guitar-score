# 第一次统一审计 · 第 8 段 A-P05 原谱查看、缩放、页内位置、失败提示（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度记录见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审主路径 **A-P05「原谱查看、缩放、页内位置、失败提示」**：从原谱卡进查看器，走默认隐藏控件、中间唤出、翻页、缩放、页内拖动、按页书签、按原谱记倍率、返回/杀进程重开，以及原文件缺失和坏字节两种失败提示。只检查、留证据，不改产品源码、不修缺陷、不进入识别流程。

## 1. 环境与输入

- **被测包**：仍是 M5 封存的同一 `ios/build/GuitarScore-debug.app`（可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；未重构建、未改产品源码。审计时 Git HEAD `d2cd3d83` 仅含上一段审计文档提交。
- **设备**：新建专用模拟器 `GuitarScore-FirstAudit-AP05`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `72DAF5F4-EB89-4ACD-96FB-115F227B596E`，竖屏浅色）。安装后是新数据容器、空曲库；没有动其他模拟器的数据。设备与包身份见 [device-and-app.txt](logs/device-and-app.txt)。
- **输入**（均先放在 `Documents/AP05-fixtures/`，再由系统 Files 选择器真实点选「添加 → 导入原谱」，不直接写 `Originals`，都通过产品界面导入；库开始时无任何卡片）：
  - `ap05-three-pages.pdf`：531,524 B，SHA-256 `3d8509a5767f5d70a8aab83ac82c06e965116421d9412f3e267f00efff59b8ef`，3 页，是 AP04 已由产品保存的扫描夹具 `scanned-original.pdf` 的逐字节副本。页面文案自带「R161 scan fixture · not a real score page」，本段只用它检查原谱查看器，**不是真实乐谱或准确率样本**，不使用「识别」。
  - `ap05-failure.pdf`：441,615 B，SHA-256 `ecb663a88b1ba20ade7077174093d4ff791a7561951d3b801163f66bb4545442`，2 页，是 E-04 的 `r160-lagrima.pdf` 的逐字节副本，仅用于原文件缺失和非 PDF 字节的失败提示分支，不点识别。
  - 导入后 `Documents/Originals/` 两份文件与输入逐字节相同，见 [inputs-and-imported-sha256.txt](logs/inputs-and-imported-sha256.txt)、[fixtures/](fixtures/)。

## 2. 结果

### 2.1 查看器打开、默认隐藏、控件与翻页

- 导入 `ap05-three-pages.pdf` 后曲库出现 `ap05-three-pages, 3 页` 卡（[卡](screens/ap05-02-imported-three-page-card.png)）。点卡进查看器，打开时只显示原谱页，**顶栏「返回」、底栏「＋」、页码按钮都不可点也不在树里**（[默认隐藏控件](screens/ap05-03-open-controls-hidden.png)）。
- 轻点页面中间显示顶栏与底栏：`返回`、`给本页加书签`、`批注`、`识别`、`更多`、`第 1 / 3 页`、`适应`、`−`、`＋`、`100%` 都在，标题是 `ap05-three-pages.pdf`（[第 1 页控件](screens/ap05-04-chrome-page1-100.png)）；未点「识别」。
- 点 `下一页 ›` 到 `第 2 / 3 页`（[第 2 页](screens/ap05-05-page2.png)）；右 1/3 轻点到 `第 3 / 3 页`；左 1/3 轻点回 `第 2 / 3 页`；再点右 1/3 回 `第 3 / 3 页`（[第 3 页](screens/ap05-06-page3-before-zoom.png)）。左右 1/3 的翻页分区实际生效。

### 2.2 缩放与页内位置

- 第 3 页从 `100%`：`＋`→`125%`，`−`→`100%`；连续 `＋` 三次→`125%`、`156%`、`195%`（[195%](screens/ap05-07-zoom-195.png)）；`适应`→`100%`；再连续 `＋` 三次回 `195%`（[回 195%](screens/ap05-08-zoom-195-centered.png)）。缩放读数与按钮可用。
- `195%` 下上拖（0.55,0.76 → 0.55,0.31）后再左拖（0.82,0.48 → 0.18,0.48）：两次都仍停 `第 3 / 3 页`，截图像素分别改变，说明是页内滚动而不是翻页（[竖向拖动后](screens/ap05-09-after-vertical-pan.png)、[横向拖动后](screens/ap05-10-after-horizontal-pan.png)）。截图字节摘要：缩放后 `84950fdb…`、竖拖后 `894f3c77…`、横拖后 `dbb662ed…`，三张不同。
- 在页 3 点 `给本页加书签`，立刻出现 `已加入书签：第 3 页`，按钮变成 `取消本页书签`（[第 3 页书签](screens/ap05-11-page3-bookmarked.png)）。去第 2 页：仍是 `195%`，书签按钮为 `给本页加书签`（[第 2 页未继承书签](screens/ap05-12-page2-not-bookmarked.png)）；回第 3 页：恢复 `取消本页书签`，**画面与加书签后像素相同**（[翻页回来](screens/ap05-13-page3-restored-after-roundtrip.png)）。
- 返回曲库（[返回曲库](screens/ap05-14-back-to-library.png)）再开：控件默认隐藏，点中间后仍 `第 3 / 3 页`、`195%`、`取消本页书签`，整屏 PNG 与离开前逐字节相同（[返回重开](screens/ap05-15-reopen-page3-zoom195-viewport.png)）。杀进程后只带 `--skip-guide` 普通重开、搜索打开同一原谱：仍 `第 3 / 3 页`、`195%`、`取消本页书签`，整屏 PNG 仍逐字节相同（[冷重开](screens/ap05-16-relaunch-page3-zoom195-viewport.png)）。
- 盘上持久值也一致（见 [preferences-after.txt](logs/preferences-after.txt)）：`com.guitarscore.original.page.3d8509a5767f5d70 = 2`（0 起）；倍率 `3d8509a5767f5d70 1.953125`；滚动 `page=2 x=1211 y=2206`；书签 `original:3d8509a5767f5d70 page=2`。`ap05-11 / 13 / 15 / 16` 的 SHA-256 都是 `c045e033…1354f356`，同时证明页面、倍率、书签、页内位置都回来。
- 另一份原谱 `ap05-failure` 导入后打开是 `第 1 / 2 页`、`100%`、`给本页加书签`（[另一本默认值](screens/ap05-18-other-original-defaults-100-page1.png)），没有继承上一本的倍率 / 页码 / 书签。倍率按原谱记、书签与页内位置按页记的行为成立。

### 2.3 原文件缺失与坏字节的提示

- `ap05-failure` 开始可读：第 1 / 2 页、100%（[基线](screens/ap05-19-failure-fixture-readable-baseline.png)）。宿主把其 `Originals/ecb663a88b1ba20a__ap05-failure.pdf` 移走后，从仍存在的原谱卡点开：正文显示 **`原乐谱读取失败：找不到原乐谱文件`** 和 **`‹ 返回乐谱`**，没有 traceback；点返回回曲库、卡仍在（[缺失提示](screens/ap05-20-missing-original-error.png)、[返回后](screens/ap05-21-back-after-missing.png)）。宿主放回逐字节相同的 441,615 B 文件后重新打开：恢复 `第 1 / 2 页`、`100%`、无错误（[恢复](screens/ap05-22-restored-after-missing.png)）。
- 宿主再把同一路径写成 39 B 非 PDF 字节后打开：显示白话卡 **`原谱页面无法显示`**、**`原谱文件可能已损坏，这一页暂时无法显示。可以先点「重试」；仍不行就返回曲库，重新导入一份完好的原谱。`**，带 `重试` / `返回曲库` 两个按钮（[渲染失败卡](screens/ap05-23-render-failure-card.png)）。可访问树中 `NullPointerException` / `Traceback` 命中 0；`返回` 顶栏按钮不存在，两个失败卡按钮可点。坏字节仍在时点 `重试` 仍回同一失败卡（[坏字节下重试](screens/ap05-24-retry-while-corrupt-still-fails.png)），未崩。
- **D-099（新登记，未修）**：宿主把原文件恢复成逐字节相同的 441,615 B 好 PDF（SHA-256 `ecb663a88b1ba20ade7077174093d4ff791a7561951d3b801163f66bb4545442`）后，在同一失败页点 `重试`，4 秒后仍留在同一张失败卡（[恢复原文件后重试仍失败](screens/ap05-25-after-restore-retry-still-failure.png)，与 `ap05-23/24` 的 PNG 哈希相同 `e313d9d8…`）；第一次验证运行还等了 15 秒仍未恢复（[首次观察日志](logs/ap05-failure-first-observation.txt) 的 `XCTAssertFalse failed`）。随后点卡上的 `返回曲库` 可回曲库（[返回曲库](screens/ap05-26-back-to-library-from-render-failure.png)）；**立刻重新点同一张卡**就恢复 `第 1 / 2 页`、`100%`、无失败卡（[重开恢复](screens/ap05-27-reopen-with-restored-file-readable.png)，哈希 `dfee3c4d…` 与基线相同）。因此文件已恢复完好，当前失败页的「重试」只重渲染打开时读入的字节、不重新从盘读取；`返回曲库` 重开可恢复。证据与复现进 [DEFECTS.md](../../../../DEFECTS.md) 的 D-099。

## 3. 计数、试跑说明与边界

| XCUITest | 结果 | 实测秒 | 覆盖 |
|---|---|---:|---|
| `R221AP05AuditTests.testAP05OriginalViewerZoomScrollBookmarkPersistAndPerOriginalDefaults` | 通过 | 200.937 | 系统 Files 导入 3 页原谱→默认隐藏控件→中间显示→翻页→按钮缩放/适应→195% 竖横拖动→第 3 页书签→翻页/返回/杀进程重开逐像素恢复→第二本 100%/第 1 页 |
| `R221AP05AuditTests.testAP05MissingCorruptRenderFailureRetryAndBack` | 通过（按现状记录 D-099，不作为修复验收） | 79.673 | 正常基线→移走文件白话失败/可返回/放回可读→换坏字节白话失败卡/可重试/可返回曲库→放回好文件后同页重试仍失败（D-099）→返回重开恢复 |

- **最终两条 XCUITest 通过（0 失败），合计 280.610 秒；27 张 2064×2752 截图，15 个不同 SHA-256。** 最终日志：[主链](logs/ap05-main-pass.txt)、[失败分支](logs/ap05-failure-pass.txt)。机器可读结果和每张图哈希见 [summary.json](summary.json)。
- **试跑 1（测试导航，不计产品问题）**：首次主链在系统 Files 选择器里只点了 App 文件夹，没有点进去的 `AP05-fixtures` 子目录；旧测试导航没点该子目录导致找不到 `ap05-three-pages`。只在临时测试工程补点 `AP05-fixtures` 后，同一产品包、同一组断言重跑通过。首次不列入验收结果、不登记产品缺陷；复测源码见 [test/](test/)。
- **试跑 2（D-099 的确认）**：失败分支第一次把期望写成「放回好字节后点重试应清除失败卡」，XCTest 以该断言失败退出（exit 65），日志保留在 [首次观察](logs/ap05-failure-first-observation.txt)。人工复核文件哈希已回原值、同页 4 秒仍失败、返回重开立刻可读；确认是 D-099 而非脚本。随后把该测试改为如实断言现状（不把缺陷算作通过），同一套步骤完整重跑通过，用于保存其余通过证据和 D-099 证据；**D-099 未修，不能据这条通过宣称「重试恢复」通过**。
- **未覆盖 / 边界**：本段只实点底栏 `＋/−/适应` 缩放，没有独立验双指捏合；只审浅色竖屏；失败状态由宿主在 App 外移动 / 替换同一原文件触发，未验权限或 iOS 文件提供方错误；未进入识别。两本输入都是夹具，不是准确率样本。这些边界不冒充通过，也不当作新缺陷（D-099 除外）。

## 4. 复现

- 临时测试工程 `/private/tmp/ipad-uitest-ap05`（源码副本在 [test/](test/)，不入产品包）。命令形态：
  ```bash
  UDID=72DAF5F4-EB89-4ACD-96FB-115F227B596E
  xcodebuild test-without-building -project /private/tmp/ipad-uitest-ap05/IPadUITestAP05.xcodeproj \
    -scheme AP05UITests -destination "id=$UDID" \
    -derivedDataPath /private/tmp/gs-first-audit-ap05-derived \
    -only-testing:AP05UITests/R221AP05AuditTests/testAP05OriginalViewerZoomScrollBookmarkPersistAndPerOriginalDefaults \
    CODE_SIGNING_ALLOWED=NO
  ```
- 失败分支另由宿主在读 stdout 的 `R221_AP05_READY_REMOVE_FILE` 后把原文件移到 `/tmp`、`R221_AP05_RESTORE_FILE` 后放回；`R221_AP05_READY_CORRUPT_FILE` 后写 39 B 非 PDF 字节；`R221_AP05_RESTORE_FOR_RETRY` 后用 441,615 B 好字节覆盖。完整时间与 SHA-256 见 [host-file-mutations.txt](logs/host-file-mutations.txt)。
- 设备/初始输入、最终容器文件和偏好见 [device-and-app.txt](logs/device-and-app.txt)、[container-after.txt](logs/container-after.txt)、[preferences-after.txt](logs/preferences-after.txt)；原始偏好副本 [app-preferences.plist](logs/app-preferences.plist)。

## 5. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 A-P05「原谱查看、缩放、页内位置、失败提示」。
- **完成项**：在 M5 同一最终包、新建专用模拟器 `GuitarScore-FirstAudit-AP05` 上，经系统 Files 真实导入两本原谱，实走查看器默认隐藏/中间唤出/翻页、底栏缩放与 195% 页内横竖拖、按页书签与按原谱倍率、返回与杀进程重开（整屏 PNG 与盘上偏好一致）、另一原谱默认 100%，以及原文件缺失和坏字节失败提示；最终 2 个 XCUITest 通过、0 失败、280.610 秒，27 张截图（15 个不同哈希）。产品源码、模型、阈值未改，未修任何缺陷。
- **新登记的问题**：**D-099 1 条**：原文件已恢复成完好字节后，失败页的「重试」不重新读取原文件，仍停渲染失败卡；`返回曲库` 重开才恢复。D-096–D-098 保持既有状态，本轮未重验、未修。
- **下一轮计划项**：继续第一次统一审计，按主路径表审 **A-P06 原谱整理（调序 / 转正 / 移除 / 补页）**；仍只检查、留证据，审计阶段不修缺陷。
