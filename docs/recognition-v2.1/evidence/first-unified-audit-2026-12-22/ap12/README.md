# 第一次统一审计 · 第 15 段 A-P12 页码、书签、阅读位置（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审主路径 **A-P12**：顶栏页码、底部页点/页码 pill、`工具 → 页码与书签` 三个入口；空书签、点页/书签行跳转、加/删书签与回执；`GSB1` 书签、`GSP1` 续读页、`GSRS1` 页内滚动在杀进程重开后恢复；底部页点在 6 页整本上的直接跳页与按曲隔离；删谱后只清该谱的三份阅读状态并保留另一本。只检查、留证据、登记既有现象，不改产品源码，不评分识别准确率。

## 1. 环境与输入

- **被测包**：仍是 M5 封存的同一 `ios/build/GuitarScore-debug.app`（版本 0.2.0 (20261219)，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；未重构建、未改产品源码。
- **设备**：新建专用模拟器 `GuitarScore-FirstAudit-AP12`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `CFCC6670-3A64-4544-B7F2-6730BC6F47B2`，竖屏浅色）。身份、包和容器见 [device-and-app.txt](logs/device-and-app.txt)。
- **开卷夹具**：复用 AP11 的原创种子，给全新专用模拟器的 App 文档目录预置两本已存整本；每例运行前在模拟器关机时写回同一 seed，互不污染：
  1. 《爱的罗曼史》11 个阅读页的整本 `mx-book-cae87de2864ec2ba`（281,519 B，SHA-256 `655ff85a…ef6fe3`），偏好 GSP1 第 5 页（索引 4），已存原谱 3 页 PDF；
  2. M5 的 A-P10 真机流程生成并复存的 `AP10-three-pages` 6 个阅读页整本 `mx-book-5ad764182df73197`（100,725 B，SHA-256 `1bc2cdba…f381213d3`），三条原谱链接同指它，原谱 PDF 哈希 `5ad76418…ed0e`。
- **seed 默认**：`GSB1\n` 空、`GSP1` 只含目标整本索引 4、没有 `GSRS1` 键、按宽、半页关、演奏默认标注。15 个 seed 文件、哈希与来源见 [fixture-and-seed.txt](logs/fixture-and-seed.txt)、[seed-preferences.plist](artifacts/seed-preferences.plist)。打开后所有操作都经 App 界面点按；只传 `--skip-guide`，不用 `--open`/`--page` 等快捷参数。本段把预置整本当审计夹具，不当作本轮重新识别或准确率样本。

## 2. 结果

### 2.1 三入口、空态、增删书签、点页与阅读位置（194.851 秒）

- **入口 1 顶栏页码 / 空态 / 关闭**：打开《爱的罗曼史》是 `第 5 / 11 页`。点顶栏 `页码与书签，第 5 / 11 页` → 同一张面板：标题 `页码与书签`、说明 `点一页跳过去；书签记在这首谱上，下次打开还在。`、`当前第 5 / 11 页`、11 个页格、空态 `还没有书签。在看谱页点右上角的书签，就能把这一页记下来。`（[空面板第 5 页](screens/ap12-02-navigator-empty-page5.png)、[完整文本](logs/observed-values.txt)）。点浮层 `关闭` 回看谱，仍第 5 页且顶栏书签钮为 `给本页加书签`。
- **面板加第 5 页书签**：从面板点 `从书签清单给本页加书签`，即时回执 `已加入书签：第 5 页`，清单出现 `第 5 页 · 当前` 与 `移除第 5 页书签`，页格写明 `当前页，有书签`（[面板加第5页](screens/ap12-03-panel-added-page5-bookmark.png)）。点页格 `跳到第 3 页`，浮层关闭并到 `第 3 / 11 页`，第 5 页书签仍保留（[跳到第3页](screens/ap12-04-jumped-page3.png)）。
- **顶栏加第 3 页书签**：点顶栏 `给本页加书签`，回执 `已加入书签：第 3 页`，书签钮变 `取消本页书签`（[顶栏加第3页](screens/ap12-05-topbar-added-page3-bookmark.png)）。
- **入口 3 `工具 → 页码与书签`**：顶栏 `工具` 面板里有 `页码与书签` 入口（[工具菜单](screens/ap12-06-tools-menu-with-pages-entry.png)）；点入是同一张清单：`当前第 3 / 11 页`，第 3 页 `当前页，有书签`、第 5 页 `有书签`，清单行 `第 3 页 · 当前` / `第 5 页` 各有 `移除`（[工具入口两书签](screens/ap12-07-tools-navigator-two-bookmarks.png)）。
- **点页到第 8 页并编辑多条书签**：面板点 `跳到第 8 页` → `第 8 / 11 页`（[跳到第8页](screens/ap12-08-jumped-page8.png)）；面板加第 8 页书签 → 清单点击 `移除第 3 页书签`，回执 `已移除第 3 页书签`，第 3 页从清单和页格消失（[清单只余第5/8页](screens/ap12-09-listed-bookmarks5-8-no3.png)）。
- **`GSRS1` 页内滚动 + 杀进程普通重开**：关闭浮层后收起控件，在第 8 页由纵向 82% 拖到 24%，截图由 `ap12-10` 变到 `ap12-11`：全屏 **538,052 / 5,680,128 px（9.4725%）** 不同，去顶 120 px 后 **538,052 / 5,432,448 px（9.9044%）** 不同。杀进程普通重开、重开同一曲库卡：工具栏仍默认隐藏，仍到第 8 页；重开截图 `ap12-12` 与滚动后截图 **全屏 0 px 差**（[滚动前](screens/ap12-10-hidden-page8-before-scroll.png)、[滚动后](screens/ap12-11-hidden-page8-after-scroll.png)、[重开同位置](screens/ap12-12-relaunch-page8-scroll-hidden.png)、[带控件第8页](screens/ap12-13-relaunch-page8-restored-chrome.png)）。
- **入口 2 底部页码 pill**：重开后底栏是 `第 8 / 11 页，打开页码与书签`；点它重开同一清单，GSB1 仍是第 5、8 页两行，第 3 页不在（[重开后两书签](screens/ap12-14-relaunch-bookmarks5-8.png)）。宿主实测重开前落盘：`GSB1` 只 `mx-book-cae87de2864ec2ba`，`GSP1` 为索引 4，`GSRS1` 为索引 7（显示第 8 页）`0 61`。
- **移除与书签行跳转**：面板 `移除第 8 页书签` → 回执 `已移除第 8 页书签`，只余第 5 页（[移除8保留5](screens/ap12-15-removed-page8-kept5.png)）；点书签行 `第 5 页，跳转` → `第 5 / 11 页`（[书签行跳第5页](screens/ap12-16-bookmark-row-jump-page5.png)）；再移除第 5 页 → `已移除第 5 页书签`、空态 `还没有书签…`（[移除最后为空](screens/ap12-17-empty-after-remove-last.png)）。顶栏 `返回` 回曲库且目标卡仍在（[回曲库](screens/ap12-18-back-library-target-card.png)）。
- **删除最后一条后再次杀进程重开**：仍 `第 5 / 11 页`，顶栏页码入口可见，面板 `还没有书签…`，无任何移除行（[重开仍第5页空书签](screens/ap12-19-relaunch-page5-empty-bookmarks.png)）。结束时宿主读到 `GSB1` 空表、`GSP1` 该目标索引 4（显示第 5 页）、`GSRS1` 第 8 页 `0 61`；见 [preferences-after-main.txt](logs/preferences-after-main.txt) 与 [prefs-after-main.plist](artifacts/prefs-after-main.plist)。本段没有改期望或阈值。

### 2.2 6 页整本底部页点、直接跳页与按曲隔离（122.549 秒）

- 打开 `AP10-three-pages` 到 `第 1 / 6 页`。底栏只有 6 个页点，没有 `x/y` 页码 pill；当前页点可访问名 `第 1 页，当前页，打开页码与书签`，其它 5 个为 `第 N 页`；找不到 `第 7 页` 越界页点（[六页点](screens/ap12-20-six-page-dots.png)）。
- 点 `第 3 页` 页点直接到 `第 3 / 6 页`（不到面板，工具仍可见，[页点跳第3页](screens/ap12-21-bottom-dot-page3.png)）；点 `第 4 页` 到 `第 4 / 6 页`。顶栏加书签 → 回执 `已加入书签：第 4 页`，当前页点语义变 `第 4 页，当前页，有书签，打开页码与书签`（[书签点4](screens/ap12-22-bookmarked-dot4.png)）。
- 点非当前 `第 2 页` 页点 → `第 2 / 6 页`，第 4 页页点仍标 `有书签`（[第2页保留4书签点](screens/ap12-23-dot2-bookmark-dot4-retained.png)）。点当前 `第 2 页，当前页，打开页码与书签` → 面板 `当前第 2 / 6 页`，只列 `移除第 4 页书签`，没有第 2 页书签（[当前页点开面板](screens/ap12-24-current-dot-empty2-with-bookmark4.png)）。
- 点顶栏页码入口开同一面板，点书签行 `第 4 页，跳转` → `第 4 / 6 页`（[书签行回4](screens/ap12-25-bookmark-row-page4.png)）。`返回` 回曲库，再打开《爱的罗曼史》：仍是自己的 `第 5 / 11 页`，面板 `还没有书签…`、没有第 4 页书签（[另一本不继承](screens/ap12-26-other-book-no-inherited-bookmark4.png)）。
- 再回 `AP10-three-pages`：仍 `第 4 / 6 页`，当前页点仍为 `第 4 页，当前页，有书签，打开页码与书签`（[回六页书状态仍在](screens/ap12-27-return-book-page4-bookmark-retained.png)）。结束时宿主读到 `GSB1` 只有 AP10 索引 3（显示第 4 页），`GSP1` 有 AP10 索引 3 和《爱的罗曼史》索引 4，无 `GSRS1` 键；另外一本没有继承书签。见 [preferences-after-dots.txt](logs/preferences-after-dots.txt) 与 [prefs-after-dots.plist](artifacts/prefs-after-dots.plist)。

### 2.3 删谱清该谱的 GSB1/GSP1/GSRS1，另一本保持（157.848 秒）

- 先在目标 `AP10-three-pages`：顶栏给第 1 页加书签（`已加入书签：第 1 页`），底栏页点到第 3 页，隐藏控件后纵向拖页（`ap12-30`→`ap12-31` 全屏 **785,990 px（13.8375%）** 不同），回曲库。
- 再在另一本《爱的罗曼史》：第 5 页加书签，隐藏控件滚页（`ap12-32`→`ap12-33` 全屏 **540,100 px（9.5086%）** 不同），回曲库。
- 搜索 `AP10-three-pages` 找到生成谱卡（原谱卡在同屏下方，[删除前](screens/ap12-34-target-card-before-delete.png)），长按 → `删除` → 确认框标题 `删除这首指法谱？`、说明 `将删除《AP10-three-pages》及其批注；原谱不受影响。`（[删除确认](screens/ap12-35-delete-confirm.png)）→ 确认。生成谱卡消失，原谱 3 页卡仍在，停止后 [删除后曲库](screens/ap12-36-after-delete-library.png)、[日志文本](logs/observed-values.txt)。杀进程重开仍搜不到该生成谱卡（[重开无幽灵](screens/ap12-37-relaunch-deleted-score-gone.png)）。
- 重开后打开《爱的罗曼史》：工具栏默认隐藏，去顶 120 px 后重开截图与删除目标前滚动后截图 **0 px 差**（[删除目标后另一本滚动恢复](screens/ap12-38-other-scroll-retained-hidden.png)、[pixel-differences.txt](logs/pixel-differences.txt)）；显式唤出控件仍 `第 5 / 11 页`，面板仍有 `移除第 5 页书签`，**没有目标的第 1 页书签**（[另一本书签仍保留](screens/ap12-39-other-bookmark-retained-after-target-delete.png)）。
- 宿主核对删除后落盘：`GSB1` = 只有另一个 `mx-book-cae87de2864ec2ba` 索引 4；`GSP1` = 只有另一个索引 4；`GSRS1` = 只有另一个索引 4 `0 61`；`mx-book-5ad764182df73197` 在三张表里均不存在。App Documents 中目标的 `mx-book-5ad….musicxml` 已删（15→14 个文件），同 id 三份 `rqp-` 页稿和原谱 PDF 按「原谱不受影响」保留，`.links.tsv` 只剩《爱的罗曼史》三条链接；未把保留原谱当缺陷。见 [preferences-after-delete.txt](logs/preferences-after-delete.txt)、[deletion-verification.txt](logs/deletion-verification.txt)、[prefs-after-delete.plist](artifacts/prefs-after-delete.plist)。

## 3. 计数、试跑与边界

| XCUITest（AP12UITests/R228AP12AuditTests） | 结果 | 实测秒 | 覆盖 |
|---|---|---:|---|
| `testAP12NavigatorBookmarksScrollAndRelaunch` | 通过 | 194.851 | 顶栏页码、底部页码 pill、工具第三入口；空态、加/删三条书签、点页和书签行跳转、删最后为空、返回曲库；第8页滚动后杀进程重开 0 px 且 GSB1/GSP1/GSRS1 保留后正确移除 |
| `testAP12BottomPageDotsAndPerScoreIsolation` | 通过 | 122.549 | 6 页书底栏 6 个页点（当前点开面板、非当前点直接跳）、无第7点也无 x/y pill；当前/非当前点的有书签语义；另一本不继承书签与位置；返回仍保留 |
| `testAP12DeleteScoreClearsReaderStateKeepsOther` | 通过 | 157.848 | 两本各造书签/续读/滚动；长按删目标并确认；目标卡重整后无幽灵，另一本滚动去顶 0 px、位置与书签保留；宿主三表只清目标 |

- **3 个 XCUITest 全部通过：194.851 + 122.549 + 157.848 = 475.248 秒，0 失败。** 完整日志见 [主路](logs/ap12-main-navigator-bookmarks-scroll.log)、[页点与隔离](logs/ap12-bottom-dots-isolation.log)、[删谱清理](logs/ap12-delete-cleanup.log)，逐项观察见 [observed-values.txt](logs/observed-values.txt)、[test-results.txt](logs/test-results.txt)。
- **截图 37 张、35 个不同 SHA-256，全部 2064×2752**（主路 19/18、页点 8/8、删除 10/9）；见 [screens/](screens) 与 [SHA256SUMS](SHA256SUMS)。
- **边界**：只审浅色竖屏模拟器和两份已存整本；不重验真机触感、横屏双页、原谱查看器的独立书签链（A-P05 已审）和识别准确率。**未另造 0 页（无总页）整本夹具**，没有把它当成通过；实际 6 页/11 页清单只出现 1..N 页格与页点，6 页书无第 7 页点、面板不会给不存在的页号。既有 **D-096** 仍可见：本段《爱的罗曼史》第 5 页提示 `9 个音暂时排不出指法…`，AP10 第 1 页截图提示 `6 个音暂时排不出指法…`；未修、不另编号。D-097–D-100 在本段未重验/未修，**新登记 0 条**。

## 4. 复现

- 临时工程 `/private/tmp/ipad-uitest-ap12`（测试源码、工程配置与 seed 重置脚本见 [test/](test/)，不入产品包）；XcodeGen 生成后，每例先重置专用模拟器 seed 再跑：
  ```bash
  /private/tmp/ipad-uitest-ap12/reset_seed.sh
  UDID=CFCC6670-3A64-4544-B7F2-6730BC6F47B2
  xcodebuild test -project /private/tmp/ipad-uitest-ap12/IPadUITestAP12.xcodeproj \
    -scheme AP12UITests -destination "id=$UDID" \
    -derivedDataPath /tmp/gs-first-audit-ap12-derived-main \
    -only-testing:AP12UITests/R228AP12AuditTests/testAP12NavigatorBookmarksScrollAndRelaunch \
    CODE_SIGNING_ALLOWED=NO
  ```
  另两例把 `-only-testing` 换成 `testAP12BottomPageDotsAndPerScoreIsolation` / `testAP12DeleteScoreClearsReaderStateKeepsOther`，DerivedData 分别用 `-dots` / `-delete`，且每例前 `reset_seed.sh`。删除例结束后不重置，保留删除后状态供核对。不要把 seed 写入个人模拟器。
- 机器摘要：[summary.json](summary.json)；偏好摘录：[主路](logs/preferences-after-main.txt)、[页点与隔离](logs/preferences-after-dots.txt)、[删除](logs/preferences-after-delete.txt)；三份完整偏好 plist 在 [artifacts/](artifacts)；像素对账：[pixel-differences.txt](logs/pixel-differences.txt)；哈希清单：[SHA256SUMS](SHA256SUMS)。

## 5. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 **A-P12「页码、书签、阅读位置」**。
- **完成项**：M5 同一最终包、全新 AP12 专用模拟器。3 个 XCUITest **475.248 秒、0 失败**，37 张截图。顶栏页码、底部页码 pill、工具第三入口同一面板；空态与 11 页格；加第 5/3/8 页书签、顶栏与面板加、清单移除第 3/8/5 页、页格与书签行跳转、删最后为空；第 8 页滚动 538,052 px 后杀进程重开全屏 0 px，且 `GSRS1`/`GSP1`/`GSB1` 正确落盘；6 页书底栏 6 个页点、点 3/4/2 直接跳、当前 2 点开面板、书签点语义与按曲隔离；删 AP10 后 `GSB1`/`GSP1`/`GSRS1` 的该 id 均清、另一本位置/书签/滚动保留、无越界点。只检查留证，产品源码、模型、阈值、验收期望未改。
- **新登记的问题**：**0 条**。既有 D-096 再现未修；D-097–D-100 保持未修。
- **下一轮计划项**：继续第一次统一审计，按主路径表审 **A-P13「改指法（拖动 / 左右手 / 撤销 / 固定 / 保存）」**；仍只检查、留证据、登记缺陷，不修已登记缺陷。
