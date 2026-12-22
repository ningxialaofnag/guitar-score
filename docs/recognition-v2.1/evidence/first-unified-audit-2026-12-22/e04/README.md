# 第一次统一审计 · 第 6 段 E-04 识别队列 · 整本（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度记录见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审替代后真实识别入口专项 **E-04**：在真实界面从「添加 → 识别导入 → 按页识别整本 PDF…」走系统 Files 选择器入队三页真实 PDF，核对逐页新识别进度、取消、重试、硬终止后普通重开续跑、整本合并与打开；另用已登记的真实失败两页 PDF 走失败、重试、运行中取消和移除。只检查、留证据，不改产品源码、不修缺陷、不重做识别准确率实验。

## 1. 环境与输入

- **被测包**：仍是 M5 封存的同一 `ios/build/GuitarScore-debug.app`（源提交 `a8c42d86`，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）。整本流和失败流安装后都重新核过该可执行文件哈希仍相同；未重构建、未改产品源码。
- **设备**：本段新建专用模拟器 `GuitarScore-FirstAudit-E04`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `D1E9BB64-A6F9-42BD-A817-0C1FBD8B0C26`，竖屏浅色）；没有动个人模拟器或前几段模拟器的数据。
- **两次清装起点的应用容器**：整本流先清装再只 `Documents/E04-queue-fixtures/` 放夹具（开始前 `Documents` 只有两份夹具、`Library` 不存在）；整本流跑完后再次清装，失败流容器只放一份失败样本。夹具都只通过真实系统 Files 选择器点选，未直接写 `Originals` 或 `Library`。
- **真实宿主**：本机冻结的 `recognition-cli local-host`，`local-recognition-host/1.0`，`http://127.0.0.1:18788`，`copisteria/copista-28m+v12-geometry` / `v12`，source `9d63f206…2d243c`、weights `0d62838e…3822cd`、params `20a813f4…b329b55`、CPU（[主链身份](logs/host-identity.json)、[失败流身份](logs/host-identity-failure-flow.json)）。正式跑前为清除宿主进程内页缓存重新启动过宿主（同一冻结 CLI、同一身份哈希；[启动记录](logs/host-run-info.txt)）：主链+续跑流 PID 44713，失败流 PID 48966；stderr 均为 0 B（[主链](logs/host-stderr.log)、[失败流](logs/host-stderr-failure-flow.log)）。
- **整本输入**：M5 同款 3 页 PDF `three-pages-omr-page.pdf`，1,185,621 B，SHA-256 `5ad764182df7319724df1be8348b0ca0bdbae4142227e9e8247b45cbc528ed0e`（[副本](fixtures/three-pages-omr-page.pdf)）。内部 3 页均为同一张真实排印页 `original.png`（2380×3368，SHA-256 `89c942fd…be2773`）；这是接线/持久化样本，不是三张不同谱页或准确率样本。
- **失败流输入**：A-P03/E-03 已用过的真实 2 页《泪》`r160-lagrima.pdf`，441,615 B，SHA-256 `ecb663a88b1ba20a…4545442`（[副本](fixtures/r160-lagrima.pdf)）。该输入的新识别两页失败已登记 D-098；本条只借它审队列的失败、重试、取消与移除交互，不重新判识别准确率。

## 2. 结果

### 2.1 三页 PDF 真入口入队 → 逐页新识别进度 → 取消排队页

- 空库经真实界面「添加」→「识别导入（文件 / 相册 / 相机）」→「按页识别整本 PDF…」打开系统 Files 选择器，点选 `three-pages-omr-page.pdf`。回曲库后出现 **`已加入后台识别队列：three-pages-omr-page.pdf 3 页，原乐谱已归档。`**（[入队通知](screens/e04-04-whole-pdf-enqueued-notice.png)）；曲库顶部队列条为 **`识别中 1/3 页 · 12%, 查看队列 ›`**（[曲库队列条](screens/e04-03-library-queue-bar.png)）。
- 点队列条进入「识别队列」：初始摘要 **`等待 2 页 · 识别中 1 页`**，三行分别是 `three-pages-omr-page.pdf · 第 1/3 页`「识别中」、第 2/3 页与第 3/3 页「排队中」；运行中抓到 **`新识别：本地检测器读取第 1/6 行 · 31%`**（[第 1 页新识别运行](screens/e04-05-page1-new-detector-running.png)）。没有旧识别进度或旧入口。
- 第 1 页完成后队列为 **`等待 1 页 · 识别中 1 页 · 已完成 1 页`**，第 1 页标「已识别」并写「已识别第 1/3 页；这本书全部页完成后合并为一份指法谱。」，第 2 页识别中，第 3 页继续排队（[第 1 页完成、第 2 页运行](screens/e04-06-page1-done-page2-running.png)）。
- 此时第 2/3 页（运行）和第 3/3 页（排队）各有「取消」。点第 3/3 页的**取消**后摘要变 **`识别中 1 页 · 已完成 1 页 · 已取消 1 页`**：第 2 页仍在识别，第 3/3 页标「已取消」并出现「重试 / 移除」，不影响正在跑的第 2 页（[排队第 3 页已取消](screens/e04-07-queued-page3-cancelled-page2-running.png)）。
- 第 2 页完成后摘要 **`已完成 2 页 · 已取消 1 页`**：前两页均「已识别」，第 3/3 页仍「已取消」，未出现 `已生成指法谱` 或「打开指法谱」——取消的页不会被跳过合并，也不会伪造整本（[两页已识别一页已取消、无整本](screens/e04-08-two-pages-done-one-cancelled-no-book.png)）。

### 2.2 重试被取消页 → 运行中硬终止 → 普通重开只恢复缺失页 → 合并与打开

- 对唯一已取消的第 3/3 页点「重试」：摘要变 **`识别中 1 页 · 已完成 2 页`**，第 3/3 页重新出现 **`新识别：本地检测器读取第 1/6 行 · 31%`**（[第 3 页重试走新识别](screens/e04-09-page3-retried-new-detector-running.png)）。确认运行态后再等 1.5 秒，让待续队列状态落盘，随后 `app.terminate()` **硬终止 App**（[终止前一刻](screens/e04-10-before-hard-terminate-page3-running.png)）。
- 终止时宿主观测（[host-state-at-kill.txt](logs/host-state-at-kill.txt)、[preferences-at-kill.plist.txt](logs/preferences-at-kill.plist.txt)、[library-state-at-kill.txt](logs/library-state-at-kill.txt)）：`Documents/Library` 只有 `rqp-5ad764182df73197-0.musicxml`（原始字节 SHA-256 `6c6b529c…141728e4`）和 `rqp-5ad764182df73197-1.musicxml`（`770f11df…21672b134`）两份页缓存，**没有 `mx-book-*`、没有 `.links.tsv`**；偏好里的待续队列为 `GSQ1 /5ad764182df73197 three-pages-omr-page.pdf 2 3 R -`，只含第 3/3 页（0 起索引 2）且状态为 R（运行中）。
- 随后只带 `--skip-guide` 普通启动同一 App，不传识别/保存/队列隐藏参数，也不在启动时点任何识别按钮。曲库自动出现队列条 **`识别中 1/1 页 · 43%, 查看队列 ›`**（[普通重开后的队列条](screens/e04-11-ordinary-relaunch-restored-queue-bar.png)）；打开队列，摘要 **`识别中 1 页`**，**恢复的队列只有 `第 3/3 页`** 一行（`新识别：本地检测器读取第 2/6 行 · 43%`），第 1/3、第 2/3 页都不在；已在磁盘的前两页没有被重新识别（[重开后只恢复第 3/3 页](screens/e04-12-restored-queue-only-page3.png)）。
- 第 3 页续跑完成：摘要 **`已完成 1 页`**，该行标 **「已生成指法谱」**，提示 **`这本 3 页已合成一份整本指法谱，可在曲库中打开。`**，并出现「校对 / 打开指法谱 / 移除」（[续跑完成并合并](screens/e04-13-resumed-page-completes-whole-book-merged.png)）。点「打开指法谱」进入真实看谱页：标题 `three-pages-omr-page`、页码 `第 1 / 6 页`，五线谱和生成六线谱可读，顶部队列条为 `识别完成 1 页, 已完成 1, 查看队列 ›`（[合并整本打开](screens/e04-14-whole-book-merged-open-reader.png)）。打开时仍显示既有候选 **D-096** 的整本提示 `6 个音暂时排不出指法，其余音已生成六线谱`，本轮不修。

### 2.3 续跑后的宿主产物（与 M5 封存物同一份结构）

- [宿主最终清单](logs/host-state-after-merge-open.txt)、[偏好](logs/preferences-after-merge-open.plist.txt) 与归档产物显示：`Documents/Library` 共 4 个识别产物（三份页缓存 + 整本），`Originals` 是输入原 PDF 的逐字节副本和三条页链接；没有残留待续队列。


| 产物 | 字节 | SHA-256 | 结构 / 核对 |
|---|---:|---|---|
| [page-caches/…-0.musicxml](artifacts/page-caches/rqp-5ad764182df73197-0.musicxml) | 34,013 | `6c6b529ca18e8e11e9a71891619b6f9b913db3caf3cd2f000211dac4141728e4` | 38 小节、150 个有音高音、2 个休止占位、152 个 note |
| [page-caches/…-1.musicxml](artifacts/page-caches/rqp-5ad764182df73197-1.musicxml) | 34,013 | `770f11df4da17751c45479f6948000acf2c992d34db94ef36b8e2bf21672b134` | 同上；从第 1 轮识别起一直存在，重启未重跑 |
| [page-caches/…-2.musicxml](artifacts/page-caches/rqp-5ad764182df73197-2.musicxml) | 34,013 | `2bde790bdb27431e2edd7e5e291ede92234544a8af6396139e361990f2977a9f` | 同上；硬终止后重开续跑写成 |
| [after-merge/merged-book.musicxml](artifacts/after-merge/merged-book.musicxml) | 100,730 | `fa93fd13b869204b48bfcc991e2e4855e8f7619b4d165092184dd4e6a67fdf9f` | **114 小节、450 个有音高音、6 个休止占位、456 个 note、2 处 `new-page`**；与 M5 整本改前同一哈希 |
| [after-merge/original-links.tsv](artifacts/after-merge/original-links.tsv) | 129 | `2dd261b144e50f804f1d56a5cba5eac1d9082a29d3395151cddb588d5f75a45e` | `5ad764182df73197`、`…#1`、`…#2` 三条均指向 `mx-book-5ad764182df73197` |
| [after-merge/saved-original.pdf](artifacts/after-merge/saved-original.pdf) | 1,185,621 | `5ad764182df7319724df1be8348b0ca0bdbae4142227e9e8247b45cbc528ed0e` | 与输入 PDF 逐字节相同 |

前三份页缓存、整本与链接的哈希都与 M5 封存的三页整本改前产物逐项相同；文件落盘时序也吻合：页 0 为 21:10:31、页 1 为 21:11:07，硬终止重开续跑后页 2 与整本同在 21:11:58 写出（[文件明细](logs/host-file-details-after-merge-open.txt)）。

### 2.4 失败样本：两页失败 → 失败重试再次新识别 → 运行中取消 → 移除与无残留

- 换到同一最终包、同一模拟器的新清装失败流（容器只有 `r160-lagrima.pdf`），同样经「添加 → 识别导入 → 按页识别整本 PDF…」从系统 Files 选择器入队；回曲库通知为 `已加入后台识别队列：r160-lagrima.pdf 2 页，原乐谱已归档。`（[入队](screens/e04-21-failing-pdf-enqueued-notice.png)）。打开队列先见 `识别中 1/2 页 · 12%` 的队列条（[失败流队列条](screens/e04-failure-03-library-queue-bar.png)）；两页很快都到终态，摘要 **`失败 2 页`**，两行各有「重试 / 移除」（[两页失败](screens/e04-22-both-pages-failed-retry-remove.png)）。
- 两行的失败原因都以新识别开头，分别是 **`新识别在 p000-s01 行失败`**、**`新识别在 p001-s01 行失败`**，同一内容与 E-03 一致（`HTTP 422 / INFERENCE_FAILED / ValueError: cannot find five regularly spaced staff lines…`，末尾「旧识别不会兜底」）。失败行仍把 `detector subprocess failed (exit 1): Traceback (most recent call last)`、`detector subprocess failed` 和本机绝对路径 `/Users/kevin/看谱软件/guitar-score/docs/.../run_s1_local_adapter.py` 的 Python 调用栈完整显示给用户（截图中可见）；这是 **D-097** 的同一用户面缺陷在队列路径的复现。两页仍失败则是 **D-098** 同一真实样本在队列入口的复现；不另开编号、不重复计数。
- **失败重试**：点第 1/2 页的「重试」后摘要变 **`识别中 1 页 · 失败 1 页`**：第 1/2 页回到「识别中」（截图在 `解码页面 · 3%`），第 2/2 页仍是失败终态（[重试进入运行](screens/e04-23-failed-row-retried-running.png)）。约 4.5 秒后同一行再次走到失败，摘要回到 **`失败 2 页`**，仍显示 `新识别在 p000-s01 行失败`、无任何旧识别产物或回退（[重试后再次失败](screens/e04-24-retry-failed-again.png)）。这里的失败是输入仍触发已登记 D-098 的同一识别拒绝；队列确实重新执行了同一条新识别、没有偷偷改用旧识别，也没有误标成功。
- **运行中取消**：再点第 1/2 页「重试」，摘要再次变 `识别中 1 页 · 失败 1 页`，此时只有 1 个可点的「取消」（失败行无取消）。点它后摘要变 **`失败 1 页 · 已取消 1 页`**：第 1/2 页行标「已取消」并给「重试 / 移除」，第 2/2 页仍「失败」，可继续重试或移除（[运行中取消后](screens/e04-26-running-row-cancelled-and-other-failed.png)）。
- **移除及无残留**：先移除已取消的第 1/2 页，摘要只剩 `失败 1 页`；再移除剩下的失败行，队列显示 **`还没有识别任务`** 与空态说明（[移除后空队列](screens/e04-27-queue-empty-after-removing-failed-rows.png)）。点「返回」回曲库，没有「查看队列」条（[曲库无队列残留](screens/e04-28-library-no-queue-ghost.png)）；普通重开仍无队列条（[重开无残留](screens/e04-29-relaunch-after-cleanup-no-ghost.png)）。宿主观测最终 `Documents` 只有夹具副本和被归档的原 PDF（哈希与输入相同）、`Library` 为空、偏好为空，没有伪造的页稿或整本（[最终宿主清单](logs/host-state-after-failure-cleanup.txt)、[最终偏好](logs/preferences-after-failure-cleanup.plist.txt)）。

## 3. 计数、试跑说明与边界

| XCUITest | 结果 | 实测秒 | 覆盖 |
|---|---|---:|---|
| `R219E04AuditTests.testE04WholePDFQueuesNewDetectorCancelsQueuedPageAndKillsDuringRetry` | 通过 | 121.745 | 清装→真实 Files 选 3 页 PDF→入队→逐页新识别进度→取消排队第 3 页→两页已识别无整本→重试取消页→运行中硬终止 |
| `R219E04AuditTests.testE04OrdinaryRelaunchResumesOnlyMissingPageMergesAndOpens` | 通过 | 54.346 | 只 `--skip-guide` 普通重开→自动恢复队列仅有第 3/3 页→续跑完成→3 页合 114 小节/450 音整本→打开真实看谱第 1/6 页 |
| `R219E04AuditTests.testE04FailureRetryRunningCancelThenRemove` | 通过 | 71.689 | 两页失败→失败重试再次运行后失败→再次重试后运行中取消→移除取消/失败行→空队列→返回与重开无残留 |

- **3 个 XCUITest 全部通过（0 失败），合计 247.780 秒。27 张截图，24 个不同 SHA-256**；完全相同的 3 组：`e04-09`＝`e04-10`（硬终止前后同刻界面）、`e04-21`＝`e04-failure-03`（失败流通知与队列条同屏）、`e04-22`＝`e04-24`（重试前后相同的失败终态截图）。所有截图均 2064×2752。机器可读记录见 [summary.json](summary.json)。
- **新登记产品缺陷 0 条**；本段复现的既有问题：D-096（整本打开 `6 个音暂时排不出指法`）、D-097（队列失败文案露内部 traceback/本机路径）、D-098（真实 2 页失败样本在新识别队列两页仍失败），均保持未修。没有新的编号。
- 本段只走 E-04 的整本队列行为与一个真实失败样本分支；没有重开 A-P01–A-P03、E-01–E-03 的其它断言，不重做识别准确率，也不以队列行为通过来宣称 D-098 的失败样本识别通过。删除/再识别只在队列内「移除」与重启无残留范围核过，未审原谱管理里的其它清理路径。
- **试跑/夹具说明（均不计为产品缺陷）**：主链第一次试跑因临时测试把摘要 `已完成 2 页 · 已取消 1 页` 写成整串精确匹配而误报，改为包含匹配后通过；在重复调试中曾复用宿主同进程导致前两页走了宿主内存缓存、初始 `等待 2 页` 窗口变短，正式跑改为**重启宿主 + 全新清装应用容器**并一次通过。失败流首版脚本在另一失败行仍在时错误地停止等待新识别进度，随后修正脚本只观察当前运行态；正式流程通过。以上只是临时测试脚本/环境适配，未改产品源码或断言口径。
- 复现工程与源码副本在 `test/`（`project.yml`、`R219E04AuditTests.swift`，临时工程 `/private/tmp/ipad-uitest-e04`）。命令形态：
  ```bash
  UDID=D1E9BB64-A6F9-42BD-A817-0C1FBD8B0C26
  # 整本流（A→B）：先清装 App、仅 Documents/E04-queue-fixtures/ 放夹具，宿主已重启
  xcodebuild test-without-building -project /private/tmp/ipad-uitest-e04/IPadUITestE04.xcodeproj \
    -scheme E04UITests -destination "id=$UDID" \
    -derivedDataPath /private/tmp/gs-first-audit-e04-derived \
    -only-testing:E04UITests/R219E04AuditTests/testE04WholePDFQueuesNewDetectorCancelsQueuedPageAndKillsDuringRetry \
    CODE_SIGNING_ALLOWED=NO
  # 紧接上一个用例普通重开、续跑、合并与打开：
  xcodebuild test-without-building ... -only-testing:E04UITests/R219E04AuditTests/testE04OrdinaryRelaunchResumesOnlyMissingPageMergesAndOpens ...
  # 失败流（C）：再次清装 App，容器只放 r160-lagrima.pdf，宿主重新启动：
  xcodebuild test-without-building ... -only-testing:E04UITests/R219E04AuditTests/testE04FailureRetryRunningCancelThenRemove ...
  ```
  日志：[主链 A](logs/e04-A-pass.log)、[续跑 B](logs/e04-B-pass.log)、[失败流 C](logs/e04-C-pass.log)，三条都含 `** TEST EXECUTE SUCCEEDED **` 且 0 失败。

## 4. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；替代后真实识别入口专项 E-04。
- **完成项**：在 M5 同一最终包、全新专用模拟器和真实系统 Files 选择器上走通「三页 PDF 整本入队→逐页新识别进度→取消排队页但不合并→重试取消页→硬终止→只普通重开→仅缺失第 3 页续跑→合并 114 小节/450 音整本→打开真实看谱」；另走通真实 2 页失败样本的「两页失败→失败重试再次新识别并失败→再重试后运行中取消→移除取消/失败行→空队列→返回和重开无残留」。3 个 XCUITest 通过、0 失败、247.780 秒、27 张截图（24 个不同哈希）；核对终止时只有两份页缓存、无整本、待续只含第 3 页，重开后整本/页缓存/链接哈希与 M5 改前产物相同。只检查、留证据，产品源码未改。
- **新登记的问题**：0 条。D-096 在整本打开复现（6 个音无指法），D-097、D-098 在队列失败路径复现，均保持未修；未新增编号。
- **下一轮计划项**：继续第一次统一审计，按主路径表审 **A-P04 扫描原谱（相册主链 / 相机边界）**；仍只检查、留证据，审计阶段不修 D-096–D-098。
