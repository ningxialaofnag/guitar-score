# 第一次统一审计 · 第 9 段 A-P06 原谱整理（调序 / 转正 / 移除 / 补页）（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度记录见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审主路径 **A-P06「原谱整理（调序 / 转正 / 移除 / 补页）」**：原谱查看器 →「更多」→「整理页面…」的初始/草稿状态、取消与杀进程丢弃、调序/左右转/移除/撤销/保存、补页、保存失败提示，以及已有校对稿/整本指法谱时的迁移与延后声明。只检查、留证据，不改产品源码、不修缺陷、不重做识别准确率验证。

## 1. 环境与输入

- **被测包**：仍是 M5 封存的同一 `ios/build/GuitarScore-debug.app`（可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；未重构建、未改产品源码。审计开始时 Git HEAD `3dc204ab` 仅含上一段审计文档提交。设备/包身份见 [device-and-app.txt](logs/device-and-app.txt)。
- **设备**：重新清空后新建专用模拟器 `GuitarScore-FirstAudit-AP06`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `2B1C6A68-8194-44FD-8B74-B61AA1C68164`，竖屏浅色）。安装后是新数据容器、空曲库；没有动其他模拟器的数据。
- **输入**：全部只在模拟器 `Documents/AP06-fixtures/`，由系统 Files 选择器或系统 Photos 选择器真实点选（见 [fixtures-sha256.txt](logs/fixtures-sha256.txt)、[fixtures/](fixtures/)）：
  - `ap06-three-pages.pdf`：A/B/C 三页的测试夹具（531,524 B，SHA-256 `3d8509a5…`；页面自带「R161 scan fixture · not a real score page」，**不是真实乐谱或准确率样本**）。它用于整理页的调序/转正/移除/撤销/保存验收，不点识别。
  - `R161-C-CHARLIE.jpg`：1900×1500 横向侧躺的照片夹具（`8b01e92e…`），已用 `simctl addmedia` 放进模拟器相册；补页时选它、第 3 页右转、前移到第 2 页，再保存。
  - `ap06-proof-pdf.pdf`：由 M5/E-01 的真实排印页 `original.png` 生成的单页 PDF 包装（395,478 B，SHA-256 `9b595584…`，MediaBox 571.2×808.32 pt，300 dpi），用于在同一最终包上经真实界面得到「1 页校对稿 + 链接整本」的既有状态，再验证整理/补页对它们的迁移与延后处理；原始 `original.png` 109,079 B，SHA-256 `89c942fd…`，2380×3368。`original.png` 也加入相册，作为后续补入的真实照片页。
  - 以上 PDF 包装、照片、字体夹具只作审计输入，不是模型训练样本；没有重做准确率或速度评估。

## 2. 结果

### 2.1 入口、初始禁用与取消/杀进程丢弃草稿

- 全新安装后走「添加 → 导入原谱 → 系统 Files 选择 `ap06-three-pages.pdf`」，曲库有 `ap06-three-pages, 3 页` 卡；点开进原谱查看器（[导入后卡](screens/ap06-02-imported-three-page-card.png)）。在原查看器第 3 页加书签并 `＋` 到 `125%`，用于后续迁移检查（[第 3 页已加书签 125%](screens/ap06-03-viewer-seeded-page3-bookmarked-zoom125.png)）。
- 「更多 → 整理页面…」显示标题 **「整理原谱页面」**、三页预览、每页 `左转/右转`、`前移/后移/移除`、底部 `撤销移除/取消/保存修改` 和「将按以上 3 页顺序更新原谱」（[初始整理页](screens/ap06-04-organizer-initial-three-clean.png)）。未修改时 `保存整理后的原谱`、`撤销刚才的移除` 都不可用；第 1 页前移、第 3 页后移不可用，其余在边界内可用。
- 做一串未保存草稿：第 3 页前移两次得到 `[旧3,旧1,旧2]`，新第 2 页右转 90°，移除新第 1 页 → 底部变「将按以上 2 页顺序更新原谱」，移除可撤销、保存可用（[脏草稿](screens/ap06-05-organizer-dirty-reordered-rotated-removed.png)）。点 `取消整理页面` 回查看器：仍是 `第 3 / 3 页`、`125%`、`取消本页书签`（[取消后查看器仍三页](screens/ap06-06-after-organizer-cancel-original-still-three.png)）。重新进整理页：`保存修改` 和 `撤销移除` 都禁用、没有旋转标记、第 1 页前移禁用、仍是三页（[取消后重新整理为干净状态](screens/ap06-07-organizer-fresh-after-cancel.png)）。
- 再前移一页形成脏草稿后**杀进程**、只带 `--skip-guide` 普通重开，搜索并重开同一卡：查看器仍 `第 3 / 3 页`、`125%`、已加书签；整理页再次是干净三页（[杀前草稿](screens/ap06-08-organizer-dirty-before-kill.png)、[杀后查看器](screens/ap06-09-after-kill-original-viewer-still-three.png)、[杀后整理页干净](screens/ap06-10-organizer-fresh-after-kill.png)）。此时宿主 `Originals` 中原文件仍与输入逐字节同 SHA-256 `3d8509a5…`，未发生保存。

### 2.2 调序、左右转、移除 / 撤销 / 再移除与保存

- 第 2 个 XCUITest 从刚才书签+125% 的原查看器开始（[基线与书签/缩放](screens/ap06-11-reorder-baseline-page3-bookmarked-zoom125.png)）。整理页把旧第 3 页(C)前移两次成第 1、旧 A 到第 2、旧 B 到第 3；把新第 1 页(C)右转 90°、新第 2 页(A)左转 90°；移除新第 3 页(B)得到 2 页（[移除后两页](screens/ap06-12-organizer-two-pages-before-undo.png)）；撤销移除恢复为三页、撤销钮随之禁用（[撤销后三页](screens/ap06-13-organizer-three-pages-after-undo.png)）；再次移除 B，最终为 `[旧C 右转, 旧A 左转]` 2 页（[最终保存前](screens/ap06-14-organizer-final-c-rotated-a-rotated-remove-b.png)）。
- 点 `保存整理后的原谱`，回执原文可见 **`原谱页面, 页面已更新：现在共 2 页`**（[保存回执](screens/ap06-15-save1-receipt-two-pages.png)）。保存后打开新的 2 页查看器：第 `1 / 2` 页是新第 1 页（旧 C）；`取消本页书签` 在、`125%` 在（[保存后第1页，书签+125%随旧C走](screens/ap06-16-save1-opened-new-page1-c-bookmark-zoom125.png)）；下一页 `第 2 / 2` 页是新第 2 页（旧 A 左转），`给本页加书签` 在、没有继承 C 的书签（[保存后第2页](screens/ap06-17-save1-page2-a-left-rotated.png)）。
- 停在第二页杀进程、只带 `--skip-guide` 普通重开并搜索打开：仍 `第 2 / 2 页`、无书签（[杀后重新打开第2页](screens/ap06-18-after-save1-kill-relaunch-page2.png)）；点 `上一页` 回 `第 1 / 2` 页：仍有书签、仍 `125%`（[杀后回第1页](screens/ap06-19-after-save1-kill-back-to-page1-bookmark-zoom.png)）。
- 宿主读回最终保存文件：2→3 次保存累积后的 `cdffdf42faed0f42__ap06-three-pages.pdf` 为 595,165 B / 3 页，页序及 `/Rotate` 为 **`[(旧C, 90), (新补R161-C, 90), (旧A, 270)]`**，旧 B 不在。最终 3 页文件的 `Im1.png`/`Im3.png` 经 OCR 依序读回 `R161·C / SIDEWAYS…`、`R161·A / FIRST UPRIGHT…`；pypdf 结构、逐页图像尺寸和显示方向核对见 [host-verification.txt](logs/host-verification.txt)。

### 2.3 相册补页 → 右转 → 前移 → 保存 → 重开；写失败

- 2 页原谱经 `整理页面 → 从相册补页…` 打开真实系统 Photos 选择器（[选择器](screens/ap06-21-add-system-photo-picker.png)）；点选 R161-C 侧躺页，选中 1 张（[已选 R161-C](screens/ap06-22-add-photo-selected.png)），完成返回整理页出现第 3 页预览。确认页由 2 页变 `将按以上 3 页顺序更新原谱`（[补页后第3页](screens/ap06-23-organizer-photo-appended-page3.png)）。
- 对新第 3 页点 `向右转`：标题旁出现 `已右转 90°`，侧躺页在预览中转正（[第3页右转后](screens/ap06-24-organizer-new-page3-rotated-right.png)）；点 `第 3 页，前移` 把它移到第 2 页（[新照片移到第2页后的保存前状态](screens/ap06-25-organizer-new-photo-now-page2-before-save.png)）。保存，回执 **`页面已更新：现在共 3 页`**（[第二段保存回执](screens/ap06-26-save2-receipt-three-pages-with-new-photo.png)）。
- 保存后查看器仍从第 `1 / 3` 页开始，第 1 页旧 C 的书签和 `125%` 保留（[保存后1/3](screens/ap06-27-save2-viewer-page1-of3.png)）；下一页到新第 2 页：新补的 R161-C 已转正且是整页白纸（[新照片成第2页](screens/ap06-28-save2-viewer-page2-new-photo-upright.png)）；再下一页到第 3 页旧 A（左转后的横向页）（[第3页旧A](screens/ap06-29-save2-viewer-page3-of3.png)）。停在第三页杀进程、普通重开：仍 `第 3 / 3` 页（[杀后仍在第3页](screens/ap06-30-after-save2-kill-relaunch-page3.png)）；回两次上一页到第 1 页，书签与 `125%` 仍在（[杀后回第1页](screens/ap06-31-after-save2-kill-back-page1-bookmark-zoom.png)）。
- 宿主 `Originals` 最终为 `cdffdf42faed0f42__ap06-three-pages.pdf`（595,165 B，SHA-256 `cdffdf42…`）：3 页 `/Rotate [90, 90, 270]`，第 2 页嵌入图为 1534×1173 的已裁边、转正 R161-C。测后把该文件副本留作 [artifacts/ap06-three-pages-after-save2.pdf](artifacts/ap06-three-pages-after-save2.pdf)。
- 保存失败分支：宿主把 `Originals` 设 `chmod 555`（只读），打开同一 3 页原谱、在整理页前移一页并点保存。整理页保持打开，出现白话红字 **`无法写入调整后的原谱，原文件没有改动。`**，保存仍可用、草稿仍是三页（[失败提示](screens/ap06-34-readonly-save-failed-plain-error.png)、[草稿保留](screens/ap06-35-readonly-save-failed-draft-retained.png)）；取消回查看器仍 `第 1 / 3` 页、书签和 `125%` 不变（[取消后原谱状态](screens/ap06-36-after-readonly-failed-save-cancel-original-intact.png)）。宿主验证原 PDF SHA-256 在只读保存前后都为 `cdffdf42…`，恢复 `Originals` 为 755；只有本轮测试的该目录被临时 chmod。

### 2.4 校对稿 / 链接整本时的延后迁移与回执

- 为得到「已有校对稿和整本指法谱」的状态，本轮在同一专用模拟器的真实 UI 上先导入 `ap06-proof-pdf.pdf`（单页 571.2×808.32 pt 的真实页包装）→「识别」→「这张谱面看起来很清楚」→「开始识别」→ `新识别：本地检测器读取第 1/6 行` → 校对乐谱（0 处需确认、`2 个音无指法` 既有 D-096）→「保存到乐谱」→「打开曲谱」可用（[真实页已保存](screens/ap06-43-proof-saved-open-score.png)）；返回曲库后同时看到原谱 `ap06-proof-pdf, 1 页` 和生成谱 `ap06-proof-pdf, 未知作曲家`（[两张卡](screens/ap06-44-proof-library-original-and-linked-score.png)）。这一步只是为 A-P06 准备既有校对稿/整本，不是重新评准确率；宿主确认保存后出现 `Library/rqp-9b595584…-0.musicxml`、`Library/mx-book-9b595584….musicxml` 和 `Originals/.links.tsv` 的链接，与 [host-verification.txt](logs/host-verification.txt) 第 3 节一致。
- 给该单页原谱加书签并调到 `125%`（[延后迁移前基线](screens/ap06-45-proof-deferred-baseline-bookmark-zoom125.png)）；进入整理页 → 从相册补页选入 `original.png`（相册第 2 格，与 R161-C 区分，[选择器中选中真实页](screens/ap06-47-defer-real-photo-selected.png)）→ 新照片接在第 2 页（[补入后](screens/ap06-48-defer-photo-appended-page2.png)）→ 前移到第 1 页，使原来的校对页成为第 2 页（[保存前两页](screens/ap06-49-defer-photo-first-proof-second-before-save.png)）。
- 点 `保存整理后的原谱`，回执原文：
  **「原谱页面, 页面已更新：现在共 2 页；已保留 1 页校对稿；书签、阅读位置、滚动位置、半页分隔和指法修改将在整本指法谱生成后随页序同步」**（[回执](screens/ap06-50-defer-save-receipt-retained-proof-waits-for-book.png)）。回执没有写「整本指法谱已随页面更新」，而是明确说等整本重新生成后再同步；本段没有把它当作已完成整本迁移。
- 新原谱打开为 `第 2 / 2` 页（原来的已识别页），书签与 `125%` 跟着它到第 2 页（[旧校对页仍是第2页且书签+125%](screens/ap06-51-defer-viewer-page2-old-proof-bookmark-zoom125.png)）；上一页是新补的照片页（第 1 / 2 页），无旧书签（[新照片页](screens/ap06-52-defer-viewer-page1-new-photo-not-bookmarked.png)），与回执「保留 1 页校对稿、其他随整本」一致。宿主读回：新原谱 `a6e7cf60…__ap06-proof-pdf.pdf` 2 页；迁移后的校对稿为 `Library/rqp-a6e7cf60…-1.musicxml`；**旧整本 `mx-book-9b595584….musicxml` 原样保留**；`Library/Pending/mx-book-9b595584….migration` 45,392 B 仍在；`.links.tsv` 仍把原第 1 页映射到旧整本 id。证据详见 [host-verification.txt](logs/host-verification.txt) 第 4 节及 [最终文档副本](artifacts/final-documents/)。

### 2.5 新补页重新识别触发整本重建时失败（D-100，新登记，未修）

- 按回执指向的后续路径：在 2 页新原谱第 1 页（新补的 `original.png`，校对稿尚未生成）点查看器「识别」，进入「识别前检查」；页面写 **「这张谱面看起来很清楚 / 可以开始识别」**（[预检称很清楚](screens/ap06-54-rebuild-new-photo-preflight.png)）。点 `开始识别` 后确实走新路径并显示「正在识别」/本地检测器进度（[运行截图](screens/ap06-55-rebuild-second-page-new-detector.png)）。
- 随后在 **`p000-s03`** 失败，页面正文直接显示内部 HTTP 422 / `INFERENCE_FAILED` / worker Python traceback / 本机绝对路径，末行是
  `ValueError: cannot find five regularly spaced staff lines; hint=18.374968, long-dark-row centers=[131.0, 149.0, 168.0, 186.0]`，
  仍有 `重试 / 返回乐谱`（[失败整页](screens/ap06-56-rebuild-recognition-failed.png)）。这不是 D-098 的原 `r160-lagrima.pdf`：新页是 M5 自己从相册补入并保存出的 P06 页面；失败前预检称很清楚，失败后没有生成新 `rqp-a6e7cf60…-0`，旧的待迁移 `Pending` 仍在，整本重建及其书签/位置迁移没有完成。上述失败发生在本来要验证的 A-P06 补页重识别收尾步骤，`testAP06RecognizeAddedPhotoPageFinishesBookMigration` 的「校对乐谱」断言失败（exit 65），不是断言写错或夹具不存在的空指针；**记为 D-100，不能把本段记成「通过」**。
- 宿主复核（只记事实，不猜根因）：该补入页的 **嵌入图像字节与 `original.png` 完全相同**（解出 `Im1.png` SHA-256 `89c942fd…`，2380×3368）；同一真实页在本段以 571.2×808.32 pt 的单页 PDF 包装先经「识别」成功得到校对稿，在此前 E-01/E-03 也以图片原文件识别成功。A-P06 保存后的 PDF 第 1 页是 595×842 pt；PDFKit 按识别所需宽度重渲染得到 2380×3368 的像素与原始 PNG 不同（平均每通道绝对差 14.80，783,594 个像素有变化），而旧的 571.2×808.32 pt 包装渲染为 2380×3367。这里仅说明输入路径/页面尺寸/重渲染的差异，**未把根因定死、未改检测器/阈值/PDF 重写**，留待审计结束后的台账统一归并 D-097/D-098/D-050 等识别失败问题。

## 3. 计数、试跑与边界

| XCUITest（AP06UITests/R222AP06AuditTests） | 结果 | 实测秒 | 覆盖 |
|---|---|---:|---|
| `testAP06CancelReopenKillDiscardDraft` | 通过 | 147.533 | 空库导入 3 页；种子原谱第3页书签+125%；初始禁用；脏草稿取消、重进洁净、再脏草稿杀进程重开仍丢弃；原文件同哈希 |
| `testAP06ReorderRotateRemoveSaveAndMigrateReaderState` | 通过 | 95.880 | `[旧3,旧1,旧2]`、C 右转、A 左转、移除/撤销/再移除 B、保存 2 页；书签+125%跟 C 到新1页；杀进程重开后从2页回1页仍保持 |
| `testAP06AddPhotoRotateMoveSaveAndRelaunch` | 通过 | 100.643 | 真实相册补 R161-C、新页3右转、前移成第2页、保存3页；视图/方向与暂存；杀进程重开后3页与第1页书签/125% |
| `testAP06SaveFailureKeepsDraftAndOriginalUnchanged` | 通过 | 48.585 | `Originals` 555 只读导致保存失败：白话错误、草稿保留、取消后查看器原书签/125%不变；宿主PDF前后同哈希 |
| `testAP06PrepareRecognizedProofAndWholeBook` | 通过 | 53.252 | 真实页单页PDF经替换后的本地检测器→校对→保存→打开曲谱；准备既有校对稿+链接整本 |
| `testAP06UnrecognizedAddedPageDefersProofAndBookMigration` | 通过 | 70.183 | 有校对稿+整本时相册补真实图、新页前移、保存；回执如实写保留1页校对稿与延后同步；书签/125%随旧校对页到新2页；宿主核对旧整本未动、Pending 写出 |
| `testAP06RecognizeAddedPhotoPageFinishesBookMigration` | **失败（按预期应完成的校对页未出现；D-100）** | 39.264 | 对新补的第1页识别前检查称很清楚→本地检测器进度→`p000-s03` 失败并显示内部traceback；宿主的Pending仍在、没有新页稿。保留失败输出，不改断言/不改产品来让它变绿 |

- **最终 7 个 XCUITest：6 通过 / 1 失败**；通过项合计 **516.076 秒**，含失败共执行 **555.340 秒**。最终全套日志：[取消/杀进程](logs/ap06-cancel-pass.log)、[调序转正移除保存](logs/ap06-save1-pass.log)、[补页保存](logs/ap06-save2-pass.log)、[只读保存失败](logs/ap06-readonly-pass.log)、[校对稿/整本准备](logs/ap06-proof-setup-pass.log)、[延后迁移](logs/ap06-defer-pass.log)、[重识别失败](logs/ap06-rebuild-fail.log)。
- **截图 56 张，46 个不同 SHA-256**，均 2064×2752；命名 `ap06-01`–`ap06-56`。相同哈希对应预期同状态：`04=07`（取消后整理页恢复初始）、`03=06`（取消后查看器不变）、`14=12`（撤销/再移除去重）、`19=20`（重开杀进程再进整理页之前的同基线）、`31=32=36`（保存后重开回第1页、整理页基线、只读取消后）、`29=30`（第三次重开仍同一页）、`34=35`（只读错误与保留草稿同屏）、`41=42`（无需要确认项）、`52=53`（延后保存后的新照片第1页与重开基线）。其余不同。每张哈希见 `summary.json` 和 `SHA256SUMS`。
- **试跑（测试脚本导航，不计产品问题）**：开发测试脚本时，早先一次把「从相册补页…」按整屏合并语义的按钮命中，改取实际 48 pt 控件；另一次在 iOS 26.5 相册有 Apple 样例照片的网格里按旧坐标选中了样例花照（4 个 XCTest 的其它状态也做参数调整）。两次都只改临时测试脚本并重新从干净空曲库/安装开始，最后所有状态/数字以上述**重置后的最终运行**为准；没有将这两次脚本问题记成产品缺陷，也未带入产品包。
- **未覆盖 / 边界**：只审浅色竖屏；未独立重复双指捏合，只走 `左转/右转/前移/后移/移除/撤销` 按钮；未单独注入相册故障/补页写盘失败；未给原谱加墨迹批注/未设置页内滚动、半页分隔或 GSF1，故本段只验了原谱书签与缩放的实际迁移，未把其他随页状态宣称为已验；已有整本的实际书签/续读迁移被 D-100 阻断在「延后」状态，未验到完成。「去掉最后一页」本段只测到 3→2 和 2→3，未测整理页移除到 1/0 张是否被禁（属额外边界，不作为缺陷）。真实照片识别准确性不在本段范围，D-100 只是最终包真实入口的行为记录。

## 4. 复现

- 临时 UI 测试工程 `/private/tmp/ipad-uitest-ap06`（源码副本在 [test/](test/)，不入产品包）。Xcode 生成/编译后，每条 `test-without-building` 命令形态：
  ```bash
  UDID=2B1C6A68-8194-44FD-8B74-B61AA1C68164
  xcodebuild test-without-building -project /private/tmp/ipad-uitest-ap06/IPadUITestAP06.xcodeproj \
    -scheme AP06UITests -destination "id=$UDID" \
    -derivedDataPath /private/tmp/gs-first-audit-ap06-derived \
    -only-testing:AP06UITests/R222AP06AuditTests/testAP06CancelReopenKillDiscardDraft \
    CODE_SIGNING_ALLOWED=NO
  ```
  执行顺序：上表第 1→2→3→4（只读分支需宿主临时 `chmod 555` 后恢复 755）→5（准备既有校对稿/整本）→6→7。第 7 条预期按当前产品应**失败**（D-100）；它不是门禁测试的通过证据。`Device-and-app.txt` 记录最终容器与包身份；测后只复制证据到本目录，产品源码未改。
- 模拟器首次安装后，先把 `fixtures/` 四个文件放 `Documents/AP06-fixtures/`（仅作系统 Files/Photos 选择器输入），并把 R161-C、original.png 通过 `simctl addmedia` 加入相册。不直接写 `Originals/Library`。

## 5. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 **A-P06「原谱整理（调序 / 转正 / 移除 / 补页）」**。
- **完成项**：在同一最终包、重置后的专用模拟器上，实走取消/重进/杀进程丢弃草稿、调序+左右转+移除/撤销/再移除+保存、相册补页+右转+前移+保存+重开、只读保存失败提示、以及既有校对稿/整本时的延后回执与文件保留；7 个 XCUITest 6 通过 1 失败，555.340 秒，56 张截图（46 不同哈希）。确认最终原谱 PDF 3 页`/Rotate [90,90,270]`、书签和125%随页迁移、补页照片同哈希进入第2页，旧整本未提前改写且 Pending 写出。仅检查、留证，产品源码/模型/阈值未改。
- **新登记的问题**：**D-100 1 条**：有校对稿的 1 页 PDF 经相册补入 `original.png` 并移前保存后，对新补页点识别，预检称「看起来很清」、本地检测器运行后在 `p000-s03` 失败；新 PDF 嵌入图与原始 PNG 逐字节相同，保存后的 A4 PDFKit 重渲染像素与原始 PNG 不同，失败页再次直接显示 D-097 式内部 traceback/本机路径，整本重建/Pending 迁移未完成。未修。D-096–D-099 保持原态；D-097 式回执在本段再次出现，不再另编号。A-P06 本轮记 **部分通过**（D-100 阻断收尾；整本书签/续读完成态未验），不宣布整体可交付。
- **下一轮计划项**：继续第一次统一审计，按主路径表审 **A-P07 识别前检查 → 开始 / 取消 / 重试**；仍只检查、留证据、登记缺陷，不修已登记缺陷。
