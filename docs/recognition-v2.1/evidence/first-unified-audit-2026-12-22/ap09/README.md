# 第一次统一审计 · 第 12 段 A-P09 校对改谱 → 问题确认 → 保存（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审主路径 **A-P09**：从真实原谱识别完成进入「校对乐谱」，实际改谱并触发问题卡，验证逐处确认/撤销后旧确认失效、保存前门禁与返回提醒、保存失败回执与重试、真改谱写盘和重开；另以现成三页可识别 PDF 验证多页「下一页」未保存确认的「继续校对 / 放弃并换页」。只检查、留证据，不改产品源码、不修缺陷、不评识别准确率。

## 1. 环境与输入

- **被测包**：仍是 M5 封存的同一 `ios/build/GuitarScore-debug.app`（0.2.0 (20261219)，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；未重构建、未改产品源码。
- **设备**：全新专用模拟器 `GuitarScore-FirstAudit-AP09`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `D2C7F540-7FA4-4D40-8FB5-62DB7D60E1B6`，竖屏浅色）。设备、包与容器身份见 [device-and-app.txt](logs/device-and-app.txt)。
- **识别宿主**：本机 `127.0.0.1:18788`，[identity](logs/host-identity.json) 为 `copisteria/copista-28m+v12-geometry` / `v12`，CPU。
- **主输入**：M5 同款 2380×3368 真实排印页 `docs/handoff/prototype/proofreading-v1/original.png`，109,079 B，SHA-256 `89c942fd03f7ffd3b0830f42a7821be06722e8174608b98f3007715cebeb2773`。只把原字节副本放入 App 的 `Documents/AP09-fixtures/AP09-fullpage.png`，再由系统 Files 选择器经「添加→导入原谱」真实点选；没有直接写 `Originals` 或 `Library`。哈希见 [fixture-sha256.txt](logs/fixture-sha256.txt)。
- **多页输入**：M5/E-04 同一份可识别的三页 PDF（`three-pages-omr-page.pdf`，1,185,621 B，SHA-256 `5ad76418…ed0e`，每页同一真实排印页），经「添加→识别导入→按页识别整本 PDF」由系统 Files 真实点选入队；只用于多页校对切页确认，不评分。

## 2. 结果

### 2.1 从原谱识别进入校对：初始无问题，实际改第一音时值

- 曲库搜索并长按 `AP09-fullpage, 1 页` 原谱卡 →「识别」→「识别前检查」写明 `AP09-fullpage.png`、开始识别 → 新识别进度 →「校对乐谱」。初始副标题 `AP09-fullpage.png · 尚未保存`，问题 rail 为 **`未发现谱面问题 · 2 个音无指法`**，`保存到乐谱` 可点（[校对就绪](screens/ap09-03-proofreading-ready.png)）。`2 个音无指法` 是既有 D-096 单页复现，未修、未另编号。
- 在整页模式（基线 156%）点击第 1 系统第一音，打开 **`时值 · 点选即改`** 弹层（[弹层](screens/ap09-04-duration-popup.png)），点 `全音符`，把第一音由四分音符实际改成全音符。乐谱重排后问题 rail 为 **`1 处需要确认`**，问题卡给定位 **`问题 · 第 1 小节 · 整小节`**、原因 **`实际 7 拍，4/4 要求 4 拍，多了 3 拍。`**、怎么改 **`多拍：点小节首红线改拍号，或删音 / 缩小时值。`**；顶部保存按钮如实写 **`保存到乐谱（还有 1 处）`** 且禁用（[改谱产生1处问题/保存被门禁](screens/ap09-05-edit-one-issue-save-gated.png)）。
- 点 `确认保留` 后 rail 变 **`1 处已确认`**（卡片文案「已确认：这处不改，保存时按现在的谱面保留」），保存按钮变 **`保存到乐谱`** 且启用（[确认后保存可用](screens/ap09-06-issue-acknowledged-save-enabled.png)）。

### 2.2 撤销 / 重做与旧确认失效

- 在已确认状态点 `↶`：乐谱回到改前（第一音恢复四分），rail 回 **`未发现谱面问题 · 2 个音无指法`**（[撤销后](screens/ap09-07-after-undo-clean.png)）。点 `↷` 重做：rail 为 **`1 处需要确认`** 而不是 `1 处已确认`（[重做后须重新确认](screens/ap09-08-after-redo-reconfirm-required.png)），证明旧确认已失效。重新 `确认保留` 后才回到 `1 处已确认` 且可保存（[重新确认](screens/ap09-09-reconfirmed-save-enabled.png)）。
- 点顶栏 `返回乐谱`：出现 **`本页还没保存`** 对话框，正文说明「返回乐谱会丢掉这一页的识别结果和未保存的修改。若要保留，请先点『继续校对』，再保存到乐谱。」，有 **`继续校对`** / **`放弃并离开`** 两个按钮（[未保存离开提醒](screens/ap09-10-unsaved-leave-dialog.png)）。点 `继续校对` 留在校对页，改稿和 `1 处已确认` 均保留。

### 2.3 保存失败回执、恢复后重试、真实写盘与重开

- 宿主看到测试 stdout 的 `R225_MARKER_LOCK_LIBRARY` 后把 `Documents/Library` 设为 `chmod 555`（[宿主权限观察](logs/host-watch-Library-permission.txt)：22:59:50 锁定 `dr-xr-xr-x`），App 内点 `保存到乐谱`：显示红底 **`保存失败`**，原因 **`无法保存这一页的校对结果`**、**`你的修改还在，请重试保存。`**，并给 **`重试保存`**；仍是「校对乐谱」、副标题仍有 `尚未保存`、没有 `打开曲谱`，问题 rail 仍是 `1 处已确认`（[保存失败不关闭](screens/ap09-11-save-failure-stays-open.png)）。宿主看到 `R225_MARKER_RESTORE_LIBRARY` 后把目录恢复 755（22:59:56）；再点 `重试保存` 成功，按钮变 `打开曲谱`、`尚未保存` 消失（[重试保存成功](screens/ap09-12-retry-save-succeeded.png)），宿主目录最终模式 755。
- 点 `打开曲谱` 进真实看谱 `第 1 / 2 页`、标题 `AP09-fullpage`，第一小节第一音显示为全音符（[保存后打开](screens/ap09-13-opened-saved-edited-score.png)）。终止 App 后只传 `--skip-guide` 普通重开，搜索并从曲库点 `AP09-fullpage, 未知作曲家` 生成谱卡，仍进 `第 1 / 2 页`（[重开曲库](screens/ap09-14-library-after-restart.png)、[重开后看谱](screens/ap09-15-reopened-after-restart.png)）。两处重开截图逐字节同哈希 `d597fd22…38c9`。
- **宿主实际落盘**（[清单](logs/documents-after-B-sha256.txt)）：`Library/rqp-89c942fd03f7ffd3-0.musicxml` 34,005 B / `2b9b7ec9…7408f9`；`Library/mx-book-89c942fd03f7ffd3.musicxml` 34,007 B / `3ccb6aa8…48f22b`；`Originals/.links.tsv` 一行 `89c942fd03f7ffd3 → mx-book-89c942fd03f7ffd3`；`Originals/89c942fd03f7ffd3__AP09-fullpage.png` 与输入夹具逐字节同哈希；另有 32,769 B 的 `Library/Cache/mx-book-89c942fd03f7ffd3.fingering`。产物副本在 [artifacts/](artifacts)（含 [rqp](artifacts/rqp-89c942fd03f7ffd3-0.musicxml)、[整本](artifacts/mx-book-89c942fd03f7ffd3.musicxml)、[链接](artifacts/original-links.tsv)）。
- **真改谱写盘对账**（[edit-verification.txt](logs/edit-verification.txt)）：同一输入在同段 E-01 的保存稿第 1 小节首音是 `E5 / duration 480 / quarter`；本段 `rqp-` 与 `mx-book-` 的第 1 小节首音均为 `E5 / duration 1920 / whole`，其余三音仍 `480 / quarter`；两份均为 38 小节。说明改的是当前页缓存并同步进整本，不是只改成功提示或内存。

### 2.4 多页切页未保存确认：继续校对 / 放弃并换页

- 同一新模拟器另经真实三页 PDF 入队并等待 **`已完成 3 页`**、`打开指法谱` 可用（[队列三页完成](screens/ap09-16-queue-three-pages-complete.png)）；从 `three-pages-omr-page, 3 页` 原谱长按识别读回已缓存校对页 `第 1/3 页`（[第1/3页](screens/ap09-17-multipage-proofreading-page1.png)）。
- 同样将第一音点成 `全音符`，rail 为 `1 处需要确认`，顶部按钮 `保存到乐谱（还有 1 处）` 禁用。点顶栏 `下一页`：出现 **`第 1 页还没保存`** / **`换到第 2 页会丢掉当前页的识别结果和修改。若要保留，请先点『继续校对』并保存。`** / **`继续校对`** / **`放弃并换页`**（[切页未保存确认](screens/ap09-18-page-switch-unsaved-confirm.png)）。
- 先点 `继续校对`：仍在第 1/3 页、`1 处需要确认` 还在；再点下一页并选 `放弃并换页`：进入 **`three-pages-omr-page.pdf · 第 2/3 页`** 校对页（[放弃并换页后第2/3页](screens/ap09-19-page2-after-discard-switch.png)）。
- 测后宿主三页的 `rqp-…-{0,1,2}` 与整本哈希均与 A-P08 同一已保存基线一致（`6c6b529c…` / `770f11df…` / `2bde790b…` / `fa93fd13…`，[multipage-discard-verification.txt](logs/multipage-discard-verification.txt)）；单页 AP09 已保存的 rqp 仍 `2b9b7ec9…`。被放弃的未确认改稿未写入任何页稿/整本。

## 3. 计数、试跑与边界

| XCUITest（AP09UITests/R225AP09AuditTests） | 结果 | 实测秒 | 覆盖 |
|---|---|---:|---|
| `testAP09OriginalEditIssueConfirmUndoRedoLeaveGuardAndSave` | 通过 | 117.192 | 长按识别→预检→校对；四分→全音符改第一音；位置/原因/怎么改；`还有1处` 门禁；确认→撤销→重做旧确认失效→再确认；未保存返回继续校对；`Library` 555 保存失败留稿/白话回执→恢复后重试成功；打开看谱 |
| `testAP09EditedScoreReopensAfterTerminate` | 通过 | 27.884 | 终止后只 `--skip-guide` 普通启动，搜索打开保存稿仍 `第 1 / 2 页` |
| `testAP09MultiPageSwitchGuardAndDiscard` | 通过 | 79.993 | 三页 PDF 入队完成→读回第 1/3 页→改谱→下一页未保存提醒→继续校对留原页→放弃换页到第 2/3 页；宿主页稿/整本哈希未变 |

- **3 个 XCUITest 全部通过：117.192 + 27.884 + 79.993 = 225.069 秒，0 失败**。日志：[A](logs/ap09-A-edit-issue-confirm-save.log)、[B](logs/ap09-B-relaunch-reopen.log)、[C](logs/ap09-C-multipage-switch-guard.log)，均以 `** TEST SUCCEEDED **` 结束。
- **截图 19 张、16 个不同 SHA-256**，均 2064×2752，见 [screens/](screens) 与 [SHA256SUMS](SHA256SUMS)。同哈希组为预期同状态：`06=09`（两次确认后）、`05=08`（初始改谱和重做后都要确认）、`13=15`（保存后打开与杀进程重开）、`16` 等其余不同。
- **试跑**：先前探索运行因点击坐标落在第一音外未触发；改点在整页模式校准后的第一音中心后成功。首次正式 A 运行因副标题是合并标签 `AP09-fullpage.png · 尚未保存`，测试用精确 `any("尚未保存")` 误报，改成包含匹配后通过；均为测试脚本定位修正，不改产品源码/验收目标。新增多页测试首次因 Xcode 增量测试守护只发现旧方法（`Executed 0 tests`），使用独立 DerivedData 重新生成后正常 1 个、79.993 秒通过。
- **边界**：只审浅色竖屏；主输入是单个真实排印页，三页 PDF 只用于多页切页确认，不评分识别准确率。未验「放弃并离开」点击（单页对话框已显示该按钮但本次选择继续；相同机制的多页「放弃并换页」已验）；未验保存失败时杀进程（保存失败保持位于本页，重试成功已验证）；D-100 的补页迁移/重建仍独立未修。`上一处/下一处` 问题导航按钮可见但本页只有一个问题组，未形成多问题循环的独立取证。

## 4. 复现

- 临时 UI 测试工程 `/private/tmp/ipad-uitest-ap09`（源码/配置副本在 [test/](test/)，不入产品包）。XcodeGen 生成后：
  ```bash
  UDID=D2C7F540-7FA4-4D40-8FB5-62DB7D60E1B6
  xcodebuild test -project /private/tmp/ipad-uitest-ap09/IPadUITestAP09.xcodeproj \
    -scheme AP09UITests -destination "id=$UDID" \
    -derivedDataPath /private/tmp/gs-first-audit-ap09-derived \
    -only-testing:AP09UITests/R225AP09AuditTests/testAP09OriginalEditIssueConfirmUndoRedoLeaveGuardAndSave \
    CODE_SIGNING_ALLOWED=NO
  ```
  顺序：空容器 + `Documents/AP09-fixtures/AP09-fullpage.png` 跑 A（宿主按 stdout marker 将 `Documents/Library` 在 555/755 间切换并记录，最终 755）→ 不卸载只跑 B；随后只加 `three-pages-omr-page.pdf` 到同一 fixtures，跑 C（用独立 DerivedData 确保发现新测试）。A 中所有原谱导入与路径点击都经真实 App/系统 Files 选择器，未直接写 `Originals`/`Library`；只对 `Library` 目录权限做过一次由宿主发起且已恢复的失败注入。
- 证据哈希清单：[SHA256SUMS](SHA256SUMS)；机器摘要：[summary.json](summary.json)。

## 5. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 **A-P09「校对改谱 → 问题确认 → 保存」**。
- **完成项**：M5 同一最终包、全新 AP09 专用模拟器：长按真实原谱识别→校对页，第一音实际四分改全音符→`1 处需要确认`（定位/原因/怎么改、`保存到乐谱（还有 1 处）` 禁用）→确认→撤销→重做旧确认失效→再确认→未保存返回继续校对→`Library` 555 保存失败留白误/重试→恢复 755 重试保存→`rqp-`/`mx-book-` 第 1 小节首音确为 `E5 1920 whole`→打开看谱→杀进程普通重开仍第 1/2 页。另验三页 PDF 入队后第 1/3 页校对，下一页提醒的继续校对/放弃并换页分支，放弃未写盘。**3 个 XCUITest 全部通过 / 225.069 秒 / 0 失败**，19 张截图，宿主 XML/链接/权限/哈希逐项对账。只检查留证，产品源码、模型、阈值未改。
- **新登记的问题**：**0 条**。既有 **D-096**（「2 个音无指法」）单页再次可见，保持未修；D-097–D-100 未在本段重验、保持未修。
- **下一轮计划项**：继续第一次统一审计，按主路径表审 **A-P10「整本合成 → 打开 → 再校对」**；仍只检查、留证据、登记缺陷，不修已登记缺陷。
