# 第一次统一审计 · 第 10 段 A-P07 识别前检查 → 开始 / 取消 / 重试（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度记录见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审主路径 **A-P07「识别前检查 → 开始识别 / 取消 / 重试」**：原谱长按与查看器入口、识别导入入口、开始前换页/返回、开始后运行中取消、质量警告仍开始、自然失败与重试、整本入队后硬终止的本机待续记录。只检查、留证据，不改产品源码、不修缺陷、不重做识别准确率验证。

## 1. 环境与输入

- **被测包**：仍是 M5 封存的同一 `ios/build/GuitarScore-debug.app`（0.2.0 (20261219)，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；未重构建、未改产品源码。审证开始时 Git HEAD `d527f44a` 只含上一轮进度同步。
- **设备**：全新专用模拟器 `GuitarScore-FirstAudit-AP07`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `E6B174DF-0650-443F-8A83-EE5BA9BC84B5`，竖屏浅色）；安装后为空库，没有动其他模拟器的数据。设备/包身份见 [device-and-app.txt](logs/device-and-app.txt)。
- **输入**：全部只在模拟器 `Documents/AP07-fixtures/`，由系统 Files 选择器真实点选（[fixture 哈希](logs/fixtures-sha256.txt)、`fixtures/`）：
  - `r160-lagrima.pdf`：A-P03/E-03/E-04 用过的真实 2 页《泪》原谱（441,615 B，SHA-256 `ecb663a8…4545442`）。本轮只用于开始前检查、换页和返回，不从它启动识别（其新识别失败已由 E-03 登记 D-097/D-098）。
  - `ap06-proof-pdf.pdf`：由真实排印页 `original.png` 生成并已在 E-01/A-P06 成功识别的单页 PDF（395,478 B，SHA-256 `9b595584…dadc873f`），用于查看器 → 开始 → 运行中取消。
  - `r191-no-staff.png`：1200×1600 纯文字无谱线页（75,976 B，SHA-256 `1b17862a…6b0bdca4`），用于触发质量警告并走自然失败/重试。
  - `three-pages-omr-page.pdf`：E-04 用过的 M5 可识别三页 PDF（每页为同一真实排印页，1,185,621 B，SHA-256 `5ad76418…c528ed0e`），用于按页识别整本入队；只检查入队与待续记录，不重复完成/合并验收。

## 2. 结果

### 2.1 长按原谱 → 识别前检查 1/2 → 换页 2/2 → 返回（不写稿）

- 先用系统 Files 选择器经「添加 → 导入原谱」导入 `r160-lagrima.pdf` 与 `ap06-proof-pdf.pdf`，曲库出现两本原谱卡（[两本原谱](screens/ap07-03-two-imported-originals.png)）。
- 长按 `r160-lagrima` 出现含「识别」「导出」的菜单（[长按菜单](screens/ap07-04-longpress-original-menu.png)）。点「识别」进入顶部精确标题 **「识别前检查」**、副标题 `r160-lagrima.pdf · 第 1/2 页`，右卡「这张谱面看起来很清楚 / 可以开始识别。识别完成后可以逐音检查和修改。」（[第 1/2 页](screens/ap07-05-longpress-preflight-page1.png)）；页面没有「校对乐谱」。
- 点「下一页」载入 `第 2/2 页` 后顶部仍是 **「识别前检查」**、仍可「开始识别」（[换到第 2/2 页](screens/ap07-06-preflight-page2-after-switch.png)）。点「返回乐谱」回曲库，未进入识别中/失败/校对（[返回曲库](screens/ap07-07-after-return-from-preflight.png)）。
- 宿主对账：返回前后 `Documents` 的非夹具文件哈希清单逐字节相同（[seed](logs/documents-after-seed.sha256)、[after A](logs/documents-after-A.sha256)），只有两本已导入原谱；没有 `Library/rqp-*`、`mx-book-*`、`.links.tsv` 或 `recognition.pending`。

### 2.2 查看器「识别」→ 开始识别 → 运行中取消

- 打开 `ap06-proof-pdf` 原谱查看器，顶栏「识别」（[查看器](screens/ap07-08-original-viewer-with-recognize.png)）进入「识别前检查」：单页检查页只显示文件名 `ap06-proof-pdf.pdf`（不显示“第 1/1 页”），右侧仍为「这张谱面看起来很清楚 / 可以开始识别…」（[检查](screens/ap07-09-viewer-preflight.png)）。
- 点「开始识别」后顶部精确标题 **「正在识别」**，正文「正在识别…」、当前进度「新识别：校正、裁切、分行」，有可点的「取消」（[运行中](screens/ap07-10-recognition-running-top-title.png)）；「校对乐谱」为空。
- 点「取消」立即回曲库，没有「识别失败」或「校对乐谱」残屏（[取消回曲库](screens/ap07-11-after-cancel-library.png)）。宿主 `Documents` 与 seed 逐字节相同（[after B](logs/documents-after-B.sha256)）；偏好只有 `GSR1 original:9b595584d4560e93` 的浏览最近记录（[preferences-after-B](logs/preferences-after-B.txt)），**无 `recognition.pending`、无正式稿/整本/链接**。

### 2.3 质量警告仍开始 → 自然失败 → 重试 → 再失败 → 返回

- 「添加 → 识别导入 → 文件」经系统 Files 选 `r191-no-staff.png`，进入「识别前检查」：右侧「这张照片可能不够清楚」、`· 没有找到五线谱：可能是封面、文字页或全是六线谱。`、「仍然可以开始识别；如果结果错得多，返回重拍更省事。」；「开始识别」可点（[质量警告](screens/ap07-12-no-staff-quality-warning.png)），没有「校对乐谱」。
- 点「开始识别」后顶部先显示 **「正在识别」**，正文「正在识别…」和「新识别：校正、裁切、分行」，有「取消」（[警告页启动后运行中](screens/ap07-13-warning-start-running.png)）；新本地检测器很快自然结束。
- 失败页顶部和中央各有一个 **「识别失败」**；原因原文为 **「新识别：页面没有可识别的五线谱系统」**（白话、无 `Traceback`/`HTTP 422`/`INFERENCE_FAILED`/`/Users/`/`p000-s`/`worker`/`Exception` 命中，测试逐项扫描可见文案 markers=[]），有「重试」「返回乐谱」（[失败](screens/ap07-14-recognition-failed.png)）；没有「校对乐谱」。
- 点「重试」后顶部再次观察为 **「正在识别」**、正文进度重现（[重试运行中](screens/ap07-15-retry-running.png)），随后再次自然失败，仍是同样两个「识别失败」和白话原因、同样两个动作（[重试失败](screens/ap07-16-retry-failed.png)）。点「返回乐谱」回曲库，无失败残屏（[返回曲库](screens/ap07-17-after-failure-back-library.png)）。
- 宿主 `Documents` 与 seed 逐字节相同（[after C](logs/documents-after-C.sha256)）；没有 `Library/rqp-*`、`mx-book-*`、`.links.tsv`、`recognition.pending`。`preferences` 与 B 相同（只有最近打开原谱）。

### 2.4 整本 PDF → 入队 → 硬终止 → `GSQP1` 待续记录

- 「添加 → 识别导入 → 按页识别整本 PDF…」经系统 Files 选 `three-pages-omr-page.pdf`，回曲库通知原文 **「已加入后台识别队列：three-pages-omr-page.pdf 3 页，原乐谱已归档。」**（[入队回执](screens/ap07-18-whole-pdf-queued.png)）；点「查看队列」进入「识别队列」。
- 截图时摘要 **`等待 1 页 · 识别中 1 页 · 已完成 1 页`**：第 1/3 页已识别、第 2/3 页「识别中」显示「新识别：校正、裁切、分行 · 12%」、第 3/3 页「排队中」并显示「等待前一页完成」，两行有「取消」（[队列](screens/ap07-19-queue-screen-just-after-start.png)）。这是正常推进后的状态，不是等待固定的“2 页等待”；随后立即 `app.terminate()` 硬终止，宿主观测进程不再运行。
- 终止后宿主（[完整对账](logs/host-state-after-D.txt)）：`Documents/Library` 只有第 1 页缓存 `rqp-5ad764182df73197-0.musicxml`（34,013 B，SHA-256 `6c6b529ca18e8e11e9a71891619b6f9b913db3caf3cd2f000211dac4141728e4`）；`Originals/5ad764182df73197__three-pages-omr-page.pdf` 与夹具同 SHA-256 `5ad76418…`；**无 `mx-book-*`、无 `.links.tsv`**。
- 偏好 `com.guitarscore.recognition.pending`（[preferences-after-D](logs/preferences-after-D.txt)）原文为 `GSQP1` 两行，解码 **`5ad764182df73197 three-pages-omr-page.pdf 1 3 R -`**、**`5ad764182df73197 three-pages-omr-page.pdf 2 3 Q -`**：第 2/3 页运行中、第 3/3 页排队；第 1/3 页已完成不在待续清单中。偏好文件 SHA-256 `036aa4ff…c5e53ba18`，除最近浏览记录外只多该 pending 队列。`Documents` 相对 [reset](logs/documents-after-reset.sha256) 仅新增上述归档原 PDF 与一页缓存（[after D](logs/documents-after-D.sha256)）。

## 3. 计数、试跑与边界

| XCUITest（AP07UITests/R223AP07AuditTests） | 结果 | 实测秒 | 覆盖 |
|---|---|---:|---|
| `test00SeedOriginals`（准备） | 通过 | 59.829 | 系统 Files 导入两本真实原谱；空库与两张卡截图；不计入 A-P07 验收结果 |
| `testAP07LongPressPreflightPageSwitchReturnNoWrite` | 通过 | 30.790 | 长按入口、检查页 1/2→2/2、返回不写稿 |
| `testAP07ViewerStartThenCancelDuringRecognition` | 通过 | 30.234 | 查看器入口、开始后顶部「正在识别」与取消、取消不写稿/无 pending |
| `testAP07WarningStartFailureRetryAndBack` | 通过 | 36.434 | 识别导入、质量警告仍开始、自然失败白话、重试再运行再失败、返回 |
| `testAP07WholePDFStartsQueueAndPersistsPending` | 通过 | 49.327 | 真实整本 PDF 入队、逐页进度、硬终止、宿主 `GSQP1` R/Q 两行 |

- **最终 4 个验收 XCUITest 全部通过：`30.790 + 30.234 + 36.434 + 49.327 = 146.785 秒，0 失败`**；另准备 1 个测试 `59.829 秒`，总计 5 个执行 206.614 秒。最终通过日志：[准备](logs/ap07-seed-pass.log)、[A](logs/ap07-A-longpress-preflight.log)、[B](logs/ap07-B-viewer-start-cancel.log)、[C](logs/ap07-C-warning-failure-retry.log)、[D](logs/ap07-D-whole-pdf-queue.log)；均可看到 `** TEST EXECUTE SUCCEEDED **`。
- **截图 19 张、17 个不同 SHA-256**，均 2064×2752，`ap07-01`–`ap07-19`；重复哈希为两对预期同状态：`13=15`（两次运行中）、`14=16`（两次同一自然失败）。每张哈希见 [summary.json](summary.json) 和 [SHA256SUMS](SHA256SUMS)。
- **试跑与脚本修正（不是产品缺陷）**：测试脚本初跑时 Files 表格的 label 不带 `.pdf/.png` 后缀，已按屏幕显示清掉后缀；单页检查页确实不显示“第 1/1 页”，已改查文件名；新本地检测器对无谱线页会很快失败，已把运行态观察窗口缩短到 1 秒并接受快速失败；D 初跑误用旧真实 PDF `r191-romance.pdf`，它在新识别中快速失败，宿主待续记录出现 D-097 式内部 traceback；该次不作为本段最终通过数据，也未另编号，随后改用 E-04 已验证可识别的 `three-pages-omr-page.pdf` 并重置到相同 seeded 起点复跑；另一次等待“初始等待 2 页”时页 1 已完成，已改为接受实际推进状态并立即终止。最终结果只取上述 5 个通过运行，不改产品代码/阈值/断言目标。
- **本轮边界**：只审浅色竖屏；不重新验识别准确率或完成整本合并。A-P07 的“开始后进队列与待续记录”在整本 PDF 路径用 host 真读 `GSQP1` 和 `rqp-0` 证明；查看器/识别导入单页的运行中取消只验不写正式稿和 pending。`r160-lagrima.pdf` 的识别启动失败/内部回执仍是 E-03 的 D-097/D-098，不在本段重做或重编号。D-096 的“无指法”和 D-099/D-100 均保持未修。

## 4. 复现

- 临时 UI 测试工程 `/private/tmp/ipad-uitest-ap07`（源码副本在 [test/](test/)，不入产品包）。XcodeGen 生成/编译后，每条 `test-without-building` 命令形态：
  ```bash
  UDID=E6B174DF-0650-443F-8A83-EE5BA9BC84B5
  xcodebuild test-without-building -project /private/tmp/ipad-uitest-ap07/IPadUITestAP07.xcodeproj \
    -scheme AP07UITests -destination "id=$UDID" \
    -derivedDataPath /private/tmp/gs-first-audit-ap07-derived \
    -only-testing:AP07UITests/R223AP07AuditTests/testAP07LongPressPreflightPageSwitchReturnNoWrite \
    CODE_SIGNING_ALLOWED=NO
  ```
  顺序：准备 test00 → A → B → C；D 前从两只已导入原谱的 seeded 状态重新清装（最终复跑：宿主先恢复到 `Documents` 两本原谱 / 无 Library / 偏好仅 recent 的状态，再跑 D 并 `app.terminate()`）。测试夹具只经系统 Files 选择器点选，未直接写 `Originals`/`Library`。

## 5. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 **A-P07「识别前检查 → 开始 / 取消 / 重试」**。
- **完成项**：在 M5 同一最终包、全新 AP07 专用模拟器上走通长按/查看器的识别前检查、1/2→2/2 换页与返回、开始后运行中取消、质量警告仍开始、自然失败、重试再运行再失败、返回、整本入队到队列运行与硬终止；4 个验收 XCUITest **全部通过 / 146.785 秒 / 0 失败**，19 张截图（17 个哈希），宿主文件/偏好/`GSQP1` 逐项对账。只检查留证，产品源码、模型、阈值未改。
- **新登记的问题**：**0 条**。D-097/D-098 在试跑误用失败样本时仍是既有症状，未另编号；D-096、D-097、D-098、D-099、D-100 均保持未修。A-P07 本轮**通过**。
- **下一轮计划项**：继续第一次统一审计，按主路径表审 **A-P08 识别队列、中断续跑、失败重试**；仍只检查、留证据、登记缺陷，不修已登记缺陷。
