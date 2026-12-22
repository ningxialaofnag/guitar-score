# 第一次统一审计 · 第 13 段 A-P10 整本合成 → 打开 → 再校对（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审主路径 **A-P10**：同一原谱的多页稿合成同一份整本、页未齐时只算本页已保存、整本打开、从缓存读回再校对并保存仍更新同一整本对象；并验证整本文件缺失时是白话加载失败卡且有「重试 / 返回曲库」。只检查、留证据，登记既有缺陷，不改产品源码、不评分识别准确率。

## 1. 环境与输入

- **被测包**：仍是 M5 封存的同一 `ios/build/GuitarScore-debug.app`（0.2.0 (20261219)，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；未重构建、未改产品源码。
- **设备**：全新专用模拟器 `GuitarScore-FirstAudit-AP10`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `5F55FD50-4D15-4ED8-A8F5-76169CDAD10B`，竖屏浅色）；身份见 [device-and-app.txt](logs/device-and-app.txt)。
- **识别宿主**：`127.0.0.1:18788`，[identity](logs/host-identity.json) 为 `copisteria/copista-28m+v12-geometry` / `v12` / CPU。
- **输入**：M5/E-04 同一份 3 页可识别 PDF（`AP10-three-pages.pdf`，1,185,621 B，SHA-256 `5ad764182df7319724df1be8348b0ca0bdbae4142227e9e8247b45cbc528ed0e`；3 页均为同一真实排印页，仅用于整本链路，不评分）。只把原字节放入 `Documents/AP10-fixtures/`，经真实系统 Files 选择器点选，没有直接写 `Originals` / `Library`。

## 2. 结果

### 2.1 页未齐：只保存第 1/3 页，只说「本页已保存」

- 空库经「添加→导入原谱」选三页 PDF，搜索并打开原谱查看器；点中间唤出控件后顶栏有 `识别`，读到此页是 `第 1 / 3 页`（[原谱查看器](screens/ap10-01-original-viewer-three-pages.png)）。点识别 → 识别前检查（[第 1/3 页预检](screens/ap10-02-preflight-page1-of3.png)）→ 开始 → 新本地检测器 → 校对乐谱 `第 1/3 页`（[校对初始](screens/ap10-03-proofreading-page1-before-partial-save.png)），初始 `未发现谱面问题 · 2 个音无指法`（既有 D-096）。
- 只对这一页点 `保存到乐谱`：顶部保存按钮变成 **`本页已保存` 且禁用**，页内没有 `打开曲谱`（[页未齐只能本页已保存](screens/ap10-04-partial-page-saved-no-book.png)）；不宣布整本完成。
- 宿主在该时刻（`PARTIAL_SAVED`，23:12:22）核对：`Library` 755，**1 个 `rqp-5ad764182df73197-0.musicxml`、0 个 `mx-book-*.musicxml`、0 个普通 `mx-*` 卡、无 `.links.tsv`**；只有 `rqp-0` / 原谱 / 夹具。详见 [三个里程碑的宿主快照](logs/host-watch-main-milestones.txt)。

### 2.2 三页整本队列完成：三页稿、一个整本、三条链接同指

- 随后经「添加→识别导入→按页识别整本 PDF」对同一份三页 PDF 入队（同一真实系统选择器）。队列一度可读 `已完成 3 页`，三行均 `已生成指法谱`，第三行写 **`这本 3 页已合成一份整本指法谱，可在曲库中打开。`**，有 `打开指法谱`（[三页完成并合并](screens/ap10-05-queue-three-pages-merged.png)）；回执写 **`整本识别完成：AP10-three-pages.pdf 已生成一份 3 页指法谱。`**。
- 宿主 `QUEUE_COMPLETE`（23:13:02）：`rqp=3, book=1, score=0`。三份页稿为 `rqp-…-0/1/2`（`5f8ba4d9…` / `af674196…` / `e7a366c1…`），唯一整本 **`Library/mx-book-5ad764182df73197.musicxml`**（`9b59289f…`）；`Originals/.links.tsv` 三条 **`5ad764182df73197`、`#1`、`#2` 全部指向 `mx-book-5ad764182df73197`**。没有独立 `mx-` 分页卡（[里程碑快照](logs/host-watch-main-milestones.txt)）。
- 点 `打开指法谱` 进入真实看谱：标题 `AP10-three-pages`、**`第 1 / 6 页`**（[合并后打开](screens/ap10-06-merged-book-opened-reader.png)）；这是同一整本的打开正路。

### 2.3 再校对：从缓存读回、改第一音、保存仍写同一整本 id

- 回曲库，搜索并长按 `AP10-three-pages, 3 页` 原谱 → `识别`：不再走识别门禁/新检测器，直接回到缓存校对 **`第 1/3 页`**，已有 `打开曲谱`、无 `尚未保存`（[缓存读回再校对](screens/ap10-07-reproofread-page1-from-saved-whole.png)）。
- 点第 1 系统第一音 → `时值 · 点选即改` → `全音符`：`打开曲谱` 被替换为 `保存到乐谱（还有 1 处）`，问题卡 `1 处需要确认`；点 `确认保留` 后 rail 为 `1 处已确认`，`保存到乐谱` 可用（[改谱后待保存](screens/ap10-08-reproofread-edit-ready-to-save.png)）。点 `保存到乐谱` → 回到 `打开曲谱`，`尚未保存` 消失（[再保存成功](screens/ap10-09-resaved-same-book-open.png)）。
- `打开曲谱` 仍是 **`第 1 / 6 页`**（[再保存后打开](screens/ap10-10-resaved-book-opened-reader.png)）。回曲库同搜索下只有 **1 张生成谱卡 `AP10-three-pages, 未知作曲家` + 1 张原谱卡 `AP10-three-pages, 3 页`**（[曲库一张生成卡](screens/ap10-11-library-single-generated-book-after-resave.png)），没有拆新卡/多出另一份整本。
- 宿主 `AFTER_RESAVE`（23:13:51）：`rqp=3, book=1, score=0`。`.links.tsv` 与上一步**逐字节同 SHA-256 `2dd261b1…`**，仍是三条同指 `mx-book-5ad764182df73197`。只 `rqp-…-0` 与整本重写：rqp-0 `5f8ba4d9…→ecaf26ad…`、mx-book `9b59289f…→1bc2cdba…`，而 `rqp-…-1` / `-2` 哈希不变；整本 id 未变。产物 [artifacts/](artifacts)（[页 0](artifacts/rqp-5ad764182df73197-0.musicxml)、[页 1](artifacts/rqp-5ad764182df73197-1.musicxml)、[页 2](artifacts/rqp-5ad764182df73197-2.musicxml)、[整本](artifacts/mx-book-5ad764182df73197.musicxml)、[三条链接](artifacts/original-links.tsv)）。
- XML 对账（[edit-and-book-verification.txt](logs/edit-and-book-verification.txt)）：整本 114 小节、页 0 38 小节；两者第 1 小节首音均为 **`E5 / duration 1920 / whole`**，其余三音仍 `480/quarter`；页 1/2 首音仍是 `480/quarter`。改谱写进了当前页并同步到同一整本，不是只改提示。

### 2.4 整本文件缺失的加载失败卡与恢复后重试

- 宿主在曲库生成谱卡已显示后（`REMOVE_BOOK`，23:15:13）把 `Library/mx-book-5ad764182df73197.musicxml` 移到备份位置（[宿主观测](logs/host-watch-fault.txt)：`book_exists=no backup_exists=yes`）；点仍显示的卡，出现 **`这首谱暂时打不开`** + 白话原因 **`加载失败：这份曲谱的文件已不在曲库里，可能已被移动或删除。请返回曲库，重新导入原文件。`**，有 **`重试`** / **`返回曲库`**（[缺失整本的失败卡](screens/ap10-12-missing-book-load-failure-card.png)），无内部异常类名/traceback。
- 宿主恢复原文件（`RESTORE_BOOK`，23:15:18，SHA-256 回到 `1bc2cdba…`）后点 `重试`：直接回到可读看谱 **`第 1 / 6 页`**（[恢复后重试可读](screens/ap10-13-missing-book-retry-reader.png)）；没有把用户困在错误页。

## 3. 计数、试跑与边界

| XCUITest（AP10UITests/R226AP10AuditTests） | 结果 | 实测秒 | 覆盖 |
|---|---|---:|---|
| `testAP10PartialSaveThenWholeBookMergeOpenAndReSaveSameBook` | 通过 | 186.829 | 原谱查看器第 1/3 页单页识别保存→只有本页已保存；整本 PDF 入队 3 页完成并合并→打开第 1/6 页；缓存读回第 1/3 页改第一音→确认保存→同一 mx-book、同三条 link、一个生成卡 |
| `testAP10MissingWholeBookLoadFailureRetryAndBack` | 通过 | 38.428 | 卡已显示后移走整本文件→白话加载失败卡（重试/返回曲库）→恢复文件后点重试→第 1/6 页可读 |

- **2 个 XCUITest 全部通过：186.829 + 38.428 = 225.257 秒，0 失败**。日志：[A 主链](logs/ap10-A-partial-merge-open-resave.log)、[B 缺失整本](logs/ap10-B-missing-book-load-failure-retry.log)，均 `** TEST SUCCEEDED **`。
- **截图 13 张、13 个不同 SHA-256**，均 2064×2752；见 [screens/](screens) 与 [SHA256SUMS](SHA256SUMS)。
- **试跑与脚本修正（不是产品缺陷）**：第一次运行在点击原谱卡后直接查 `第 1 / 3 页` 静态文本失败，因为原谱查看器默认隐去控件（页面大图无顶栏页码）；按既有交互点中间唤出控件后，`第 1 / 3 页` 在 `any` 语义树中存在（`labels()` 打出该值），遂把断言改用实际语义类型，重置同一起点后正式运行通过。未改产品源码/验收口径。
- **边界**：只审浅色竖屏；三页 PDF 每页是同一真实排印页，只验整本链路，不评分准确率。失败分支由宿主临时移走整本文件触发并已恢复（文件 SHA-256 回原），未注入损坏 XML / 磁盘写满；`返回曲库` 按钮可见但本次恢复后点的是 `重试`，未点返回（原生 A-P05 已测同类返回）。未验重命名/删整本等管理操作（归 A-P20）。D-096「2 个音无指法」页 0 再现，未修。

## 4. 复现

- 临时工程 `/private/tmp/ipad-uitest-ap10`（源码/配置副本 [test/](test/)，不入产品包），XcodeGen 生成后：
  ```bash
  UDID=5F55FD50-4D15-4ED8-A8F5-76169CDAD10B
  xcodebuild test -project /private/tmp/ipad-uitest-ap10/IPadUITestAP10.xcodeproj \
    -scheme AP10UITests -destination "id=$UDID" \
    -derivedDataPath /tmp/gs-first-audit-ap10-derived \
    -only-testing:AP10UITests/R226AP10AuditTests/testAP10PartialSaveThenWholeBookMergeOpenAndReSaveSameBook \
    CODE_SIGNING_ALLOWED=NO
  ```
  起点：全新 AP10 模拟器 + 仅 `Documents/AP10-fixtures/AP10-three-pages.pdf`；先跑 A（原地完成单页→队列合并→打开→再校对保存；宿主按 stdout marker 在三个里程碑抓快照）→ 不卸载再跑 B（宿主读到 `REMOVE_BOOK` 移走整本、`RESTORE_BOOK` 放回；独立 DerivedData）。输入选择全部经 App/系统 Files 选择器，未直接写 `Originals`/`Library`（B 的临时移走/恢复除外）。
- 证据哈希清单：[SHA256SUMS](SHA256SUMS)；机器摘要：[summary.json](summary.json)；宿主核对：[milestone-host-summary.txt](logs/milestone-host-summary.txt)。

## 5. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 **A-P10「整本合成 → 打开 → 再校对」**。
- **完成项**：M5 同一最终包、全新 AP10 专用模拟器：三页 PDF 仅第 1 页保存时只有 `本页已保存` 且宿主 `rqp=1/book=0/links无`；整本队列 3 页完成→`rqp=3/book=1/三条 links 同指 mx-book-5ad764182df73197`，打开第 1/6 页；从缓存读回第 1/3 页改第一音全音符并确认保存→同一整本 id、links 同哈希、曲库只有 1 张生成谱卡，XML 页 0 与整本首音 `E5 1920 whole`；另移走整本触发白话加载失败卡（重试/返回曲库），恢复后重试回到第 1/6 页。**2 个 XCUITest 通过 / 225.257 秒 / 0 失败**，13 张截图，宿主快照与产物逐项对账。只检查留证，产品源码、模型、阈值未改。
- **新登记的问题**：**0 条**。既有 D-096 在单页校对页可见，未修；D-097–D-100 未在本段重验、保持未修。
- **下一轮计划项**：继续第一次统一审计，按主路径表审 **A-P11「看谱翻页、缩放、显示选项」**；仍只检查、留证据、登记缺陷，不修已登记缺陷。
