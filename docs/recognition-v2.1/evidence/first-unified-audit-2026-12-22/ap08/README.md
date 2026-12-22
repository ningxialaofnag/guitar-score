# 第一次统一审计 · 第 11 段 A-P08 识别队列、中断续跑、失败重试（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度记录见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审主路径 **A-P08「识别队列、中断续跑、失败重试」**：整本 PDF 入队与逐页进度、取消/重试、运行中硬终止后本机待续、普通重开只恢复缺失页并合并/打开、终端行移除与清理无残留。只检查、留证据，不改产品源码、不修缺陷、不重做识别准确率验证。

## 1. 环境与输入

- **被测包**：仍是 M5 封存的同一 `ios/build/GuitarScore-debug.app`（0.2.0 (20261219)，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；未重构建、未改产品源码。审证开始 Git HEAD `91dd536d` 仅含 A-P07 证据提交。
- **设备**：全新专用模拟器 `GuitarScore-FirstAudit-AP08`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `4BC5104F-9F50-4BA8-BF64-E736723771A7`，竖屏浅色）；没有动其他模拟器的数据。设备/包身份见 [device-and-app.txt](logs/device-and-app.txt)。
- **输入**：只在模拟器 `Documents/AP08-queue-fixtures/`，由系统 Files 选择器真实点选（[fixture 哈希](logs/fixtures-sha256.txt)、`fixtures/`）：
  - `three-pages-omr-page.pdf`：M5/E-04 同一份可识别三页 PDF（每页为同一真实排印页，1,185,621 B，SHA-256 `5ad764182df7319724df1be8348b0ca0bdbae4142227e9e8247b45cbc528ed0e`），用于整本入队/取消/重试/硬终止/续跑/合并；只验队列行为，不评分。
  - `r160-lagrima.pdf`：E-03/E-04 已用真实 2 页《泪》原谱（441,615 B，SHA-256 `ecb663a88b1ba20ade7077174093d4ff791a7561951d3b801163f66bb4545442`）。其新识别两页都失败（D-098），失败长文案还露出内部 traceback（D-097）；本段用它复验失败行的重试、运行中取消、移除和无残留，不重复将其算新缺陷。

## 2. 结果

### 2.1 三页 PDF 入队 → 第 3 页取消 → 第 3 页重试 → 运行中硬终止

- 空库经「添加 → 识别导入 → 按页识别整本 PDF…」由系统 Files 点选 `three-pages-omr-page.pdf`；回曲库回执原文 **「已加入后台识别队列：three-pages-omr-page.pdf 3 页，原乐谱已归档。」**，队列条显示 `识别中 1/3 页 · 12%, 查看队列 ›`（[入队回执](screens/ap08-04-whole-pdf-enqueued-notice.png)、[队列条](screens/ap08-03-library-queue-bar.png)）。
- 点「查看队列」进入「识别队列」；因新宿主已预热且 XCUITest 进入需要时间，首次可读状态已是 **`等待 1 页 · 识别中 1 页 · 已完成 1 页`**，三行都在；第 3/3 页仍在运行的进度读到 **`新识别：本地检测器读取第 2/6 行 · 43%`**（[首次队列](screens/ap08-05-first-queue-page-running.png)、[新检测器进度](screens/ap08-05b-first-observed-new-detector-running.png)）。
- 第 3/3 页对应的「取消」可点（当时页 2、页 3 各有一个取消；按行位置取最下方即第 3 页），点击后摘要 **`已完成 2 页 · 已取消 1 页`**：第 1/2 页「已识别」，第 3/3 页「已取消」并有「重试」「移除」；没有 `打开指法谱`、没有 `已生成指法谱`，未假装已合并（[取消第 3 页后](screens/ap08-06-page3-cancelled-other-pages-still-running-or-done.png)、[两页完成一页取消](screens/ap08-07-two-pages-done-one-cancelled-no-book.png)）。
- 点第 3/3 页「重试」，摘要变 **`识别中 1 页 · 已完成 2 页`**；测试确认运行中后立刻 `app.terminate()` 硬终止（不再等截图/空闲，避免分钟级快速识别提前结束）。宿主随后观测到进程不在（[A 日志](logs/ap08-A-queue-cancel-kill.log) 的 `TERMINATE_WHILE_RETRY_RUNNING` / `TERMINATED`）。
- **硬终止后的宿主对账**（[documents-at-kill.sha256](logs/documents-at-kill.sha256)）：`Documents/Library` 恰好两份页缓存 `rqp-5ad764182df73197-0.musicxml`（SHA-256 `6c6b529c…1728e4`）、`rqp-…-1.musicxml`（`770f11df…327134`），**没有** `rqp-…-2.musicxml`、`mx-book-*`、`Library/Cache/` 或 `Originals/.links.tsv`；`Originals` 中原 PDF 与夹具同 SHA-256。偏好 `com.guitarscore.recognition.pending`（[原文](logs/preferences-at-kill.txt)）原文为 `GSQ1` 一行，解码 **`5ad764182df73197 three-pages-omr-page.pdf 2 3 R -`**：只列第 3/3 页（0 起索引 2）且状态 R，未保留已完成的前两页。

### 2.2 普通启动自动续跑 → 只恢复第 3 页 → 合并 → 打开

- 不卸载、不改数据，仅传 `--skip-guide` 普通启动。新本地识别自动恢复缺失页并很快完成；恢复后的队列条显示 `识别完成 1 页, 已完成 1, 查看队列 ›`（[普通启动后的队列条](screens/ap08-11-ordinary-relaunch-restored-queue-bar.png)）。打开队列只一行 **`three-pages-omr-page.pdf · 第 3/3 页`**，状态 **`已生成指法谱`**，没有第 1/3、2/3 行（[恢复后只剩第 3 页且已完成](screens/ap08-12-restored-queue-only-page3.png)）——说明只补第 3 页，已缓存的前两页没有重排。
- 行内文案 **「这本 3 页已合成一份整本指法谱，可在曲库中打开。」** 和「整本识别完成：…」；点「打开指法谱」进入真实看谱 **第 1 / 6 页**，顶栏仍有「查看队列 ›」条（[整本完成](screens/ap08-13-resumed-page-completes-whole-book-merged.png)、[打开读谱](screens/ap08-14-whole-book-merged-open-reader.png)）。全程只看成功/失败/进度，不评音符准确率。
- 宿主完成后 [documents-after-B.sha256](logs/documents-after-B.sha256)：三份 34,013 B 页稿 `rqp-…-0/1/2`（`6c6b529c…`、`770f11df…`、`2bde790bdb27431e2edd7e5e291ede92234544a8af6396139e361990f2977a9f`），整本 `Library/mx-book-5ad764182df73197.musicxml` **100,730 B / `fa93fd13…6fdf9f`**，`Originals/.links.tsv` 3 行均指 `mx-book-5ad764182df73197`；`Library/Cache/…fingering` 存在。宿主 mtime：`rqp-0` 22:43:53、`rqp-1` 22:43:57 在 A 终止前，`rqp-2` 与整本在 B 启动后的 22:44:18 才写出；`rqp-0/1` 字节哈希与 A 终止时相同。B 结束后偏好不再有 `recognition.pending`；只看谱最近打开/页码偏好。

### 2.3 真实失败两页：失败、重试、运行中取消、移除与清理无残留

- 重新卸载/安装最终包，新容器 `Documents/AP08-queue-fixtures` 只放 `r160-lagrima.pdf`。经同一系统 File 入口整本入队，回执 `已加入后台识别队列：r160-lagrima.pdf 2 页，原乐谱已归档。`；队列最终 **`失败 2 页`**，两行均有「重试 / 移除」（[两页失败](screens/ap08-22-both-pages-failed-retry-remove.png)）。
- 两行原因均从 **`新识别在 p000-s01 行失败:` / `新识别在 p001-s01 行失败:`** 开头，但后面原样显示 `HTTP 422 / INFERENCE_FAILED / detector subprocess failed (exit 1): Traceback …` 以及本机绝对路径 `/Users/kevin/看谱软件/guitar-score/docs/recognition-v2.1/evidence/route-detector-2026-12-22-v13-s1-adapter/run_s1_local_adapter.py` 的 Python 调用栈（[失败截图](screens/ap08-22-both-pages-failed-retry-remove.png)；日志 `FAILED_TRACEBACK_VISIBLE=true`）。这是既有 **D-097** 的队列路径再现；两页在新识别失败是既有 **D-098** 的再现，均未修、未另编号。
- 点第 1/2 页「重试」→ 摘要 **`识别中 1 页 · 失败 1 页`**（[失败行重试运行](screens/ap08-23-failed-row-retried-running.png)），约 **4.553 秒**后再次到 **`失败 2 页`**，两行重试/移除仍可用（[重试再失败](screens/ap08-24-retry-failed-again.png)）。
- 再点第 1/2 页「重试」→ 摘要 **`识别中 1 页 · 失败 1 页`**，此时只有一个「取消」；点它后摘要 **`失败 1 页 · 已取消 1 页`**，被取消行有「重试 / 移除」（[运行中取消](screens/ap08-26-running-row-cancelled-and-other-failed.png)）。先移除取消行摘要 **`失败 1 页`**，再移除最后失败行显示 **`还没有识别任务`** 空态（[空队列](screens/ap08-27-queue-empty-after-removing-failed-rows.png)）。
- 点「返回」回曲库无「查看队列」条（[无队列条](screens/ap08-28-library-no-queue-ghost.png)）；仅 `--skip-guide` 重开仍无队列幽灵（[重开无残留](screens/ap08-29-relaunch-after-cleanup-no-ghost.png)）。宿主最终 [documents-after-C.sha256](logs/documents-after-C.sha256) 只有夹具副本与归档原 PDF（同哈希）两份，`Library` **0 文件**，无 `.links.tsv` / `mx-book` / `rqp`；偏好 plist 为空 `{}`（[preferences-after-C.txt](logs/preferences-after-C.txt)）。

## 3. 计数、试跑与边界

| XCUITest（AP08UITests/R224AP08AuditTests） | 结果 | 实测秒 | 覆盖 |
|---|---|---:|---|
| `testAP08WholePDFQueuesNewDetectorCancelsQueuedPageAndKillsDuringRetry` | 通过 | 55.388 | 三页 PDF 入队、逐页进度、取消第 3 页/重试、运行中硬终止、宿主 GSQ1 只第 3 页 R |
| `testAP08OrdinaryRelaunchResumesOnlyMissingPageMergesAndOpens` | 通过 | 30.991 | 普通启动自动续跑、只列第 3 页、合并整本、真实打开看谱第 1/6 页 |
| `testAP08FailureRetryRunningCancelThenRemove` | 通过 | 71.340 | 两页失败 → 重试再失败 4.553 s → 再重试运行中取消 → 移除、空态、返回、重开无幽灵 |

- **最终 3 个 XCUITest 全部通过：`55.388 + 30.991 + 71.340 = 157.719 秒，0 失败`**。最终日志：[A](logs/ap08-A-queue-cancel-kill.log)、[B](logs/ap08-B-relaunch-resume-merge-open.log)、[C](logs/ap08-C-failure-retry-cancel-remove.log)，均有 `** TEST EXECUTE SUCCEEDED **`。
- **截图 25 张、19 个不同 SHA-256**，均 2064×2752；`screens/`。同哈希组：`ap08-02`=`ap08-failure-02`（同一系统文件选择器）、`ap08-03`=`ap08-21`=`ap08-failure-03`（同库队列表述）、`ap08-06`=`ap08-07`（取消后已完成 2 页/已取消 1 页同状态）、`ap08-12`=`ap08-13`（普通重开恢复时第 3 页已快速完成，同状态）、`ap08-22`=`ap08-24`（同一两页失败画面）；其余不同。每张哈希见 [summary.json](summary.json) 和 [SHA256SUMS](SHA256SUMS)。
- **试跑与脚本修正（不是产品缺陷）**：临时工程由 E-04 的 XCUITest 机械改名而来；本轮新宿主预热后识别更快，第一次按旧 E-04 的固定初始摘要等待会看到「已完成 2 页/识别中 1 页」而失败，已改为从实际状态取第 3/3 页最下方的取消；第一次在重试后截图/等 idle 会让第 3 页提前完成而看不到待续（宿主已写完整本），已改为确认运行后立刻 `app.terminate()`，并重新清装复跑，最终 kill 快照如 2.1/2.2；C 首次用谓词查瞬时「本地检测器」文本时快照无匹配抛测试错误，已改为静态文本列表内过滤，重置后复跑通过。最终只取上述三次通过运行，不改产品源码/阈值/验收期望。
- **边界**：只审浅色竖屏；只验队列行为/文件状态/打开成功，不评准确率；不重复测 E-04 的详情，只对 A-P08 主路径补自己的独立设备/证据。重开恢复很快，B 的可读队列快照直接是“第3页已生成指法谱”，未截到恢复瞬间的“识别中”，但宿主终止前 `GSQP1` 的 R 记录、启动后仅第3页完成及第3页缓存晚于启动写出可相互对照。D-096、D-097、D-098、D-099、D-100 均保持未修。

## 4. 复现

- 临时 UI 测试工程 `/private/tmp/ipad-uitest-ap08`（源码副本在 [test/](test/)，不入产品包）。XcodeGen 生成后：
  ```bash
  UDID=4BC5104F-9F50-4BA8-BF64-E736723771A7
  xcodebuild test-without-building -project /private/tmp/ipad-uitest-ap08/IPadUITestAP08.xcodeproj \
    -scheme AP08UITests -destination "id=$UDID" \
    -derivedDataPath /private/tmp/gs-first-audit-ap08-derived \
    -only-testing:AP08UITests/R224AP08AuditTests/testAP08WholePDFQueuesNewDetectorCancelsQueuedPageAndKillsDuringRetry \
    CODE_SIGNING_ALLOWED=NO
  ```
  顺序：空容器 + 两个夹具（无 Library）跑 A → 不卸载直接普通启动跑 B；然后卸载重装、仅放 `r160-lagrima.pdf` 跑 C。所有夹具均经系统 Files 选择器真实点选，未直接写 `Originals` / `Library`。

## 5. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 **A-P08「识别队列、中断续跑、失败重试」**。
- **完成项**：M5 同一最终包、全新 AP08 专用模拟器：真实三页 PDF 入队 → 取消/重试 → 运行中硬终止 → 宿主 GSQ1 只第 3 页 R、两页缓存 → 普通启动只补第 3 页、自动合并整本并打开 `第 1 / 6 页`；另真实失败两页完成失败→重试再失败→运行中取消→移除→空态→返回/重开无残留。**3 个 XCUITest 均通过 / 157.719 秒 / 0 失败**，25 张截图（19 个哈希），宿主逐项对账。只检查留证，产品源码、模型、阈值未改。
- **新登记的问题**：**0 条**。队列失败路径再现既有 **D-097 / D-098**（未修、未另编号）；D-096、D-099、D-100 保持未修。A-P08 的队列行为本轮**通过**。
- **下一轮计划项**：继续第一次统一审计，按主路径表审 **A-P09「校对改谱 → 问题确认 → 保存」**；仍只检查、留证据、登记缺陷，不修已登记缺陷。
