# 第一次统一审计 · 第 17 段 A-P14 批注（笔 / 橡皮 / 墨色 / 笔粗 / 撤销 / 清页）（2026-12-23）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审主路径 **A-P14「批注（笔 / 橡皮 / 墨色 / 笔粗 / 撤销 / 清页）」**：看谱顶栏「批注」与隐藏控件后长按谱面两个入口，四档墨色、三档笔粗、落笔、切换笔/橡皮、撤销/重做、清本页确认、完成、翻页清本次历史、按谱页 `.msa` 存储、杀进程重开读回与写盘失败。只检查、留证据、登记既有现象，不改产品源码，不评分识别准确率。

## 1. 环境与输入

- **被测包**：仍是 M5 封存的同一 `ios/build/GuitarScore-debug.app`（版本 0.2.0 (20261219)，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；未重构建、未改产品源码。
- **设备**：新建专用模拟器 `GuitarScore-FirstAudit-AP14`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `8A126029-CCD5-45C1-9A5A-88CDE032CFFC`，竖屏浅色）。身份、包和容器见 [device-and-app.txt](logs/device-and-app.txt)。
- **夹具与隔离**：逐字节复制 AP13 的 AP12 原创整本种子到全新专用模拟器；15 个 Documents 文件、`Documents/Annotations` 为空目录。目标是《爱的罗曼史》11 个阅读页整本 `mx-book-cae87de2864ec2ba`（281,519 B，SHA-256 `655ff85a…ef6fe3`），偏好 `GSP1` 索引 4（第 5 / 11 页），基线 `GSF1` 为 `R bjEtMjYtMQ== i`（解码 `n1-26-1`），批注墨色深棕、笔粗中。**每例跑前**在模拟器关机时写回同一份 Documents 与偏好，三例互不污染；种子、哈希与偏好见 [fixture-and-seed.txt](logs/fixture-and-seed.txt)、[seed-preferences.plist](artifacts/seed-preferences.plist)。只传 `--skip-guide`；所有入口、选笔、绘画、橡皮、撤销/重做、清页、翻页、完成与杀进程重开都经 App 真实界面。本段把预置整本当审计夹具，不当作本轮重新识别或准确率样本。
- **写盘失败注入（只在 C 例）**：重置种子后由宿主把 `Documents/Annotations` 空目录替换为同名的 73 B 普通文本文件，从而让 App 的真实落盘失败；不涉及产品源码。注入前后文件哈希见 [observed-values.txt](logs/observed-values.txt)。

## 2. 结果

### 2.1 顶栏入口 · 四色三档 · 两笔撤销/重做 · 橡皮 · 清本页确认 · 保存与重开（100.140 秒，18 张）

- 曲库搜索「爱的罗曼史」进入同一 11 页整本，停在第 5 / 11 页（[读者起点](screens/ap14-a01-reader-baseline.png)）。点顶栏 `批注` 出现完整批注栏：`笔 / 橡皮 / 撤销 / 重做 / 清除本页 / 完成`，墨色四档 **深棕 / 墨黑 / 靛蓝 / 朱红** 与笔粗三档 **细 / 中 / 粗** 全部可点；空页 `撤销 / 重做 / 清除本页` 全禁用；种子选中的 `墨色 深棕`、`笔粗 中`、`笔` 为已选，`重做` 未启用，无「批注未保存」([空批注栏](screens/ap14-a02-annotation-empty.png))。
- 选 `墨色 朱红` + `笔粗 粗`，在谱面真实拖一笔：`撤销` 与 `清除本页` 可点、`重做` 禁用（[第一笔朱红粗](screens/ap14-a03-first-red-bold.png)）。再选 `墨色 靛蓝` + `笔粗 细` 落第二笔，`清除本页`/`撤销` 均可点（[两笔：朱红粗 + 靛蓝细](screens/ap14-a04-two-strokes-red-bold-blue-fine.png)）。
- 随后仅把**后续新笔**的选择切回 `深棕 / 中`，画面仍为原来的红粗+蓝细两笔（[换新笔选择不动旧笔](screens/ap14-a05-selection-changed-old-strokes-unchanged.png)）；之后重做回两笔时画面 SHA-256 与这张相同（`a891101e…`，见 [SHA256SUMS](SHA256SUMS)）。
- 先后点 `撤销` 两次：第一次只退蓝细，朱红粗仍在、`重做` 可点（[撤第二笔](screens/ap14-a06-undo-second-stroke.png)）；第二次 `清除本页` 置灰、`重做` 仍可点（[撤完两笔为空](screens/ap14-a07-undo-both-empty.png)）。随后点 `重做` 两次：第一笔朱红粗先回、`清除本页` 可点（[重做第一笔](screens/ap14-a08-redo-first-stroke.png)）；再点一次两笔都回、`重做` 置灰（[重做两笔](screens/ap14-a09-redo-both-strokes.png)）。回执实测分别出现「已撤销」「已重做」。
- 点 `橡皮`：选中态与说明「橡皮：点一笔擦掉；擦错了可以点「撤销」恢复。」都出现（[橡皮模式](screens/ap14-a10-eraser-mode.png)）；点第一笔路径只擦掉这一笔，回执「已擦掉 1 笔，可点『撤销』恢复」，`清除本页` 仍可点（另一笔还在）、`撤销` 可点（[擦掉第一笔](screens/ap14-a11-erased-first-stroke.png)）；`撤销` 恢复该笔（[撤销擦除](screens/ap14-a12-undo-erasure-restored.png)）。
- `清除本页` 先出确认框，标题 `清除本页批注？`，正文实测 `将清除本页 2 条笔迹，清除后无法撤销。`（[清页确认2条且写明不可撤销](screens/ap14-a13-clear-confirm-two.png)）。`取消` 后两笔仍在、撤销历史未清（[取消保留](screens/ap14-a14-clear-cancelled.png)）；再次 `清除本页` → `清除` 后三键（撤销/重做/清除）全禁用（[确认清空](screens/ap14-a15-cleared-empty.png)）。
- 清空后重新选 `笔`、`朱红`、`粗` 与 `靛蓝`、`细` 再落两笔，最后把后续笔选回 `朱红 / 粗`（[保存的两笔，最后选择朱红粗](screens/ap14-a16-two-saved-strokes-last-choice-red-bold.png)），`批注未保存` 未出现。点 `完成` 回读谱（[完成回看谱](screens/ap14-a17-reader-after-finish.png)）。杀进程重开同一本，正常经 `批注` 再进：加载到已存笔迹（`清除本页` 可点），`撤销/重做` 是新会话禁用，`墨色 朱红`、`笔粗 粗`、`笔` 仍选中（[重开加载且朱红粗仍选中](screens/ap14-a18-relaunch-strokes-and-selected-red-bold.png)）。
- 宿主实读落盘 `Documents/Annotations/mx-book-cae87de2864ec2ba.msa`（6,928 B / 180 行）：`stroke 1` 在 `pageIndex=4`（显示第 5 页）、`ARGB=#FFB3261E`（朱红）、`widthLogical=4.2`、74 点；`stroke 2` 同在 `pageIndex=4`、`ARGB=#FF1D5FA8`（靛蓝）、`widthLogical=1.8`、100 点；分别以 `string_line` 与 `notehead` 字形为锚（记 `event=-1` 与 `event=591`）。偏好实读 `annotation.ink=red`、`annotation.penWidth=bold`，`GSP1` 仍索引 4、`GSF1` 仍与基线相同。见 [ap14-A.msa](artifacts/ap14-A.msa)、[preferences-after-A.txt](logs/preferences-after-A.txt)。

### 2.2 长按入口 · 翻页清本次历史 · 按页持久化 · 重开再长按加载（92.718 秒，11 张）

- 第 5 / 11 页（[长按前读谱](screens/ap14-b01-reader-page5-before-longpress.png)），轻点中间隐藏顶/底控件（[控件隐藏](screens/ap14-b02-chrome-hidden.png)）；在谱面按住 0.9 秒直接进批注：`完成`、`橡皮`、顶栏 `工具` 都回来，仍 `第 5 / 11 页`，`撤销/重做/清除本页` 全禁用、无「批注未保存」（[长按进空批注](screens/ap14-b03-longpress-blank-page5.png)）。
- 第 5 页落一笔（[第5页一笔](screens/ap14-b04-page5-stroke.png)），再点 `橡皮` 见选中（[切橡皮](screens/ap14-b05-page5-eraser-selected.png)）。经真实顶栏 `页码与书签，第 5 / 11 页` → 页格 `跳到第 6 页`：页变 `第 6 / 11 页`，批注栏仍在；历史实测 `撤销/重做/清除全禁用`，输入从橡皮切回 `笔`（[翻到第6页历史清空且切回笔](screens/ap14-b06-page6-history-cleared-pen-reset.png)）。
- 第 6 页落一笔（[第6页一笔](screens/ap14-b07-page6-stroke.png)），再经页码清单跳回第 5 页：`撤销/重做` 仍禁用，但 `清除本页` 可点，说明上一页已存笔迹还在（[回第5页原笔仍在、历史空](screens/ap14-b08-page5-stroke-retained-history-empty.png)）。`完成` 回看谱（[完成后读谱](screens/ap14-b09-reader-after-finish.png)）。
- 杀进程重开回第 5 / 11 页，再轻点中间隐藏控件、同位置长按 0.9 秒：`清除本页` 可点、`撤销/重做` 禁用，已存第 5 页笔迹加载成功（[重开长按加载第5页笔迹](screens/ap14-b10-relaunch-longpress-loads-page5-stroke.png)）；再用同一页码清单翻到第 6 页，第 6 页笔迹也已存（[重开仍加载第6页笔迹](screens/ap14-b11-relaunch-page6-stroke-persisted.png)）。
- 宿主实读最终 `.msa`（6,989 B / 185 行）恰为两条：`stroke 1` `pageIndex=4`（显示第 5 页）、深棕 `ARGB=#FF7A5C3E`、宽 `2.6`、79 点；`stroke 2` `pageIndex=5`（显示第 6 页）、同深棕、宽 `2.6`、100 点。两条以各自页的字形 `s15-g12` / `s18-g12` 锚定，证明确为按页存储而非共用页。偏好实读 `annotation.ink=brown`、`annotation.penWidth=medium`；`GSP1` 索引 5（第 6 页），`GSF1` 仍与基线相同。见 [ap14-B.msa](artifacts/ap14-B.msa)、[preferences-after-B.txt](logs/preferences-after-B.txt)。

### 2.3 真实写盘失败 · 「批注未保存」 · 内存稿不丢 · 重开不伪报（70.679 秒，5 张）

- C 例前置：宿主将 `Documents/Annotations` 同名替换成 73 B 普通文本文件。正常进入第 5 / 11 页、顶栏 `批注` 打开，空白时无错误（[写盘失败前](screens/ap14-c01-annotation-before-failure.png)）。
- 朱红着色前先落一笔：批注栏实际出现红字 `批注未保存`，`撤销`、`清除本页` 仍可点（[写盘失败红字](screens/ap14-c02-write-failed-banner.png)）。等 2 秒、再点 `墨色 朱红`，红字仍在，撤销/清除仍可用（[等待并换色后红字仍在](screens/ap14-c03-write-failed-after-wait-and-ink.png)）。
- 点 `完成` 回读谱，再点 `批注` 回来：`清除本页` 仍可点（会话里的未保存稿没有丢），红字 `批注未保存` 仍在；重进批注后本次历史重置（`撤销` 禁用）([重进仍是未保存内存稿](screens/ap14-c04-reenter-unsaved-in-memory.png))。
- 再 `完成` 并杀进程重开：同第 5 / 11 页进批注，`清除本页`/`撤销`/`重做` 全禁用，无 `批注未保存`，未把失败稿当已落盘显示（[重开为空、不伪报已保存](screens/ap14-c05-relaunch-empty-not-false-persisted.png)）。
- 测后宿主核对：`Documents/Annotations` 仍为同名普通文件、73 B，SHA-256 与注入时逐字节相同（`b2a3dc90…34ba02`），未生成任何 `.msa`。见 [preferences-after-C.txt](logs/preferences-after-C.txt) 与 [observed-values.txt](logs/observed-values.txt)。

## 3. 计数、试跑与边界

| XCUITest | 结果 | 实测秒 | 截图 | 覆盖 |
|---|---|---:|---:|---|
| `R230AP14AuditTests/testAP14A_TopBarInkWidthUndoEraserClearPersist` | 通过 | 100.140 | 18 | 顶栏入口；空态三键禁；四色三档；朱红粗+靛蓝细两笔；切回不动旧笔；两次撤销/两次重做；橡皮一笔并撤销恢复；清页确认写明2条不可撤销、取消/确认；重画两笔、完成、杀进程重开加载且朱红粗仍选；.msa/偏好回读 |
| `R230AP14AuditTests/testAP14B_LongPressPageTurnHistoryAndPerPagePersist` | 通过 | 92.718 | 11 | 收控件后长按0.9秒进批注不翻页；第5页一笔、切橡皮；真实页码清单翻第6页后历史清空、工具切回笔；第6页一笔、回第5页笔迹仍在；完成、杀进程重开再长按加载；.msa 两页隔离 |
| `R230AP14FailureTests/testAP14C_WriteFailureHonestInMemoryAndRelaunch` | 通过 | 70.679 | 5 | 宿主把Annotations目录换成73B普通文件；真实落笔红字批注未保存、等2秒/换色仍在、撤销/清除可用；完成再进内存稿与红字仍在；杀进程重开为空且不伪报；注入文件字节/SHA未变 |

- **3 个 XCUITest 全部通过：100.140 + 92.718 + 70.679 = 263.536 秒，0 失败。** 原始日志 [A](logs/ap14-A.log)、[B](logs/ap14-B.log)、[C](logs/ap14-C.log)；逐项观察 [observed-values.txt](logs/observed-values.txt)、逐例结果 [test-results.txt](logs/test-results.txt)；A–C 三份实际偏好读取 [A](logs/preferences-after-A.txt) / [B](logs/preferences-after-B.txt) / [C](logs/preferences-after-C.txt)；落盘原文 [ap14-A.msa](artifacts/ap14-A.msa) / [ap14-B.msa](artifacts/ap14-B.msa)。
- **截图 34 张、33 个不同 SHA-256，全部 2064×2752**；见 [screens/](screens) 与 [SHA256SUMS](SHA256SUMS)（只有 a05 与 a09 同哈希：均为「两笔正确 + 选深棕中」的同一画面）。
- **边界**：
  - 只在浅色竖屏 iPad Pro 13-inch (M5) 模拟器上审，不重验真机触感/性能，也不重验横屏；不评分识别准确率。
  - 本路径按主路径表审的是看谱/指法谱的手写批注：顶栏与长按入口、`.msa`、四色三档、橡皮、撤销/重做、清本页、写盘失败。**未改原谱查看器**，也不把原谱的 `.goi` 批注当成本段通过项。
  - 写盘失败时红字在批注栏及重进批注时可见；本段没有声称「完成后收栏期间另有常驻提示」，也没有把失败稿当作已落盘。
  - 既有 **D-096** 在本段 A/B/C 多张截图又一次出现（《爱的罗曼史》第 5/6 页「9 个音暂时排不出指法，其余音已生成六线谱」），未修、不另编号；D-097–D-100 本段未重验、保持未修。**新登记 0 条**。
  - 写盘失败由宿主制造，只验证失败时的真实提示与重开诚实性；不把恢复可写后的再次保存当本段额外验收项。

## 4. 复现

- 测试工程与只读审计代码：`/private/tmp/ipad-uitest-ap14`（`Tests/R230AP14AuditTests.swift`、`Tests/R230AP14FailureTests.swift`、`project.yml`、`reset_seed.sh` 的副本见 [test/](test/)；不入产品包）。XcodeGen 后，每例先 `reset_seed.sh`：
  ```bash
  UDID=8A126029-CCD5-45C1-9A5A-88CDE032CFFC
  /private/tmp/ipad-uitest-ap14/reset_seed.sh
  xcodebuild test -project /private/tmp/ipad-uitest-ap14/IPadUITestAP14.xcodeproj \
    -scheme AP14UITests -destination "id=$UDID" \
    -derivedDataPath /tmp/gs-first-audit-ap14-derived \
    -resultBundlePath /private/tmp/ipad-uitest-ap14/result-A.xcresult \
    -only-testing:AP14UITests/R230AP14AuditTests/testAP14A_TopBarInkWidthUndoEraserClearPersist \
    CODE_SIGNING_ALLOWED=NO
  ```
  其余两例替换 `-only-testing` 与结果名：`R230AP14AuditTests/testAP14B_LongPressPageTurnHistoryAndPerPagePersist` → `result-B`、`R230AP14FailureTests/testAP14C_WriteFailureHonestInMemoryAndRelaunch` → `result-C`。C 例在 `reset_seed.sh` 后先执行宿主操作：终止 App、将 `$(xcrun simctl get_app_container "$UDID" com.guitarscore.app data)/Documents/Annotations` 空目录 `rm -rf` 后写入 73 B 文本文件，再运行测试。每例运行前必须重置专用模拟器种子；不要把种子写入个人模拟器。
- 机器摘要：[summary.json](summary.json)；哈希清单：[SHA256SUMS](SHA256SUMS)；三份实际偏好 plist 和两份 `.msa` 原文在 [artifacts/](artifacts)。

## 5. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 **A-P14「批注（笔 / 橡皮 / 墨色 / 笔粗 / 撤销 / 清页）」**。
- **完成项**：M5 同一最终包、全新 AP14 专用模拟器。3 个 XCUITest **263.536 秒、0 失败、34 张截图（33 个 SHA-256）**。顶栏与长按入口；四档墨色三档笔粗；朱红粗+靛蓝细两笔、切换不动旧笔；两次撤销/重做成对；橡皮只擦一笔并撤销恢复；清本页先确认且写明条数与不可撤销，取消保留/确认清空；再画两笔完成、杀进程重开加载且朱红粗仍选中、新会话历史禁用；翻页清空本次撤销/重做并切回笔、原页笔迹仍保留，第 5/6 页分别按页落 `.msa`；`.msa` 逐笔 ARGB/宽度/页索引/锚点与偏好实读一致；宿主制造真实写盘失败时显示「批注未保存」、会话内不丢内存稿、重开为空且不伪报、注入文件未改。只检查留证，产品源码、模型、阈值、验收期望未改。
- **新登记的问题**：**0 条**。既有 D-096 再现未修；D-097–D-100 保持未修。
- **下一轮计划项**：继续第一次统一审计，按主路径表审 **A-P15「播放、速度、循环、伴奏、自动翻页」**；仍只检查、留证据、登记缺陷，不修已登记缺陷。
