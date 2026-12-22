# 第一次统一审计 · 第 16 段 A-P13 改指法（拖动 / 左右手 / 撤销 / 固定 / 保存）（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审主路径 **A-P13「改指法（拖 / 左右手弹框 / 撤销 / 固定 / 重置 / 保存）」**：看谱 `工具 → 指法编辑`，谱面真按住拖动换弦品、同拍冲突与没有别的弦品位置的白话拒绝、左右手弹框、撤销/重做、固定/取消固定、未保存的完成/返回分支、恢复自动指法、保存到 `GSF1` 并杀进程重开。只检查、留证据、登记既有现象，不改产品源码，不评分识别准确率。

## 1. 环境与输入

- **被测包**：仍是 M5 封存的同一 `ios/build/GuitarScore-debug.app`（版本 0.2.0 (20261219)，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；未重构建、未改产品源码。
- **设备**：新建专用模拟器 `GuitarScore-FirstAudit-AP13`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `1FBCE752-44B5-4E6C-8358-FFEAA7B66596`，竖屏浅色）。身份、包和容器见 [device-and-app.txt](logs/device-and-app.txt)。
- **夹具与隔离**：沿用 AP12 的原创整本种子，逐字节复制到全新专用模拟器；共 15 个 Documents 文件。目标是《爱的罗曼史》11 个阅读页整本 `mx-book-cae87de2864ec2ba`（281,519 B，SHA-256 `655ff85a…ef6fe3`），偏好 `GSP1` 索引 4（第 5 / 11 页），基线 `GSF1` 为 `R bjEtMjYtMQ== i`（解码 `n1-26-1`，一条右手修改）。**每例跑前**在模拟器关机时写回同一份 Documents 与偏好，六例互不污染；种子、哈希、只读缓存中的 9 个跳过线性序号见 [fixture-and-seed.txt](logs/fixture-and-seed.txt)、[seed-preferences.plist](artifacts/seed-preferences.plist)。只传 `--skip-guide`；所有进入、选音、拖动、点按、返回、保存与杀进程重开均经 App 界面。本段把两份预置整本当审计夹具，不当作本轮重新识别或准确率样本。

## 2. 结果

### 2.1 拖动换弦品 → 撤销 / 重做 → 保存 → 杀进程重开（96.996 秒，7 张）

- `工具 → 指法编辑` 进入后有 `改指法`；每次进入都实测到提示 `还有 9 个音暂时没有指法；这些音要先到「校对」里处理，其余音现在仍可改。`。基线顶部 `已保存 2 处修改`，`保存指法` 禁用（[编辑器基线](screens/ap13-a01-editor-baseline.png)）。
- 点第 51 小节第 349 个音 F#4：`3 弦 11 品 · 左手 ⓸ · 第 8 把位 · 右手 p`（[选中3弦11品](screens/ap13-a02-selected-3x11.png)）。**真按住符头上拖 32 pt 一格** → `1 弦 2 品 · 左手 ⓵ · 第 2 把位 · 右手 p`，回执 `已换成这个按法。`、红字 `有未保存的指法修改`，`保存指法` 变可点（[上拖到1弦2品](screens/ap13-a03-dragged-to-1x2.png)）。
- `撤销` → 回执 `已撤销上一次改动`、回 `3 弦 11 品 · 左手 ⓸ · 第 8 把位 · 右手 p`、`重做` 可点（[撤销回3弦11品](screens/ap13-a04-undo-back-3x11.png)）；`重做` → 回执 `已重做上一次改动`、回 `1 弦 2 品 · 左手 ⓵ · 第 2 把位 · 右手 p`（[重做回1弦2品](screens/ap13-a05-redone-to-1x2.png)）。
- `保存指法` → `已保存：重开这首谱仍会用你的指法`、`已保存 4 处修改`、保存按钮禁用（[已保存](screens/ap13-a06-saved.png)）；`完成` 直接回读谱。杀进程重开同一本 → `工具 → 指法编辑` → 点同一音仍 `1 弦 2 品 · 左手 ⓵ · 第 2 把位 · 右手 p`（[重开仍1弦2品](screens/ap13-a07-relaunched-1x2-persisted.png)）。
- 宿主实读 `GSF1` 追加 `A bjEtNTAtNg== 1 2 1`（解码 `n1-50-6`，同音两次出现按界面计 4 处修改；基线界面“2 处”与一行 `R` 的差异沿用 R141/R197 已记计数口径，实际保存/重放正确，不改期望、不另登记缺陷）：见 [preferences-after-A.txt](logs/preferences-after-A.txt)。

### 2.2 固定 / 取消固定、撤销 / 重做、未保存的完成和返回（190.167 秒，11 张）

- 同一 `3 弦 11 品 · 左手 ⓸` 音点 `固定这个音` → `已固定：之后再改别的音，这一处不变`、按钮 `已固定`、标未保存（[已固定未保存](screens/ap13-b01-locked-dirty.png)）。`撤销` 只撤固定（[撤销只撤固定](screens/ap13-b02-undo-fixed-state.png)，仍 `3 弦 11 品 · 左手 ⓸ · 第 8 把位 · 右手 p`），`重做` 回已固定（[重做固定](screens/ap13-b03-redo-locked.png)）。
- `完成` 弹 `指法修改还没保存`：只有 `继续编辑` / `保存并完成`，**没有**丢弃（[完成对话](screens/ap13-b04-finish-dialog.png)）。`继续编辑` 留在编辑，保留 `已固定` 与未保存状态；再 `完成` → `保存并完成` → 回看谱；杀进程重开 → 同一音仍 `已固定`、没有改弦品（[重开仍固定](screens/ap13-b05-relaunch-locked-persisted.png)）。
- 点 `已固定` 取消 → `已取消固定：之后再改别的音，这一处可能跟着变`、按钮 `固定这个音`（[解锁未保存](screens/ap13-b06-unlocked-dirty.png)）。`返回` 弹三选 `继续编辑 / 不保存并返回 / 保存并返回`（[返回对话](screens/ap13-b07-back-dialog.png)）；`继续编辑` 保留解锁（[继续编辑](screens/ap13-b08-continue-keeps-unlock.png)）。
- 再 `返回` → `不保存并返回` 回曲库；重开仍是上次保存的 `已固定`（[丢弃仍保留已存固定](screens/ap13-b09-discard-kept-saved-lock.png)）。再解锁 → `返回` → `保存并返回` 回曲库；重开同音 `固定这个音`、无 `已固定`（[保存的解锁](screens/ap13-b10-saved-unlock-persisted.png)）；无未保存时 `完成` 直接回读谱（[完成回读谱](screens/ap13-b11-finished-unlocked-reader.png)）。
- 最终宿主 `GSF1` 依次保留基线 `R`、`L bjEtNTAtNg==`、`U bjEtNTAtNg==`；不保存的解锁没有进偏好（[preferences-after-B.txt](logs/preferences-after-B.txt)）。

### 2.3 恢复自动指法：取消不动、确认后清空（91.556 秒，3 张）

- `恢复自动指法…` → `恢复自动指法？`，正文 `会清掉这首谱保存的 2 处指法修改，恢复成软件自动选出的按法。之后仍可以重新改。`（[重置确认](screens/ap13-c01-reset-dialog.png)）。`取消` 后 `已保存 2 处修改` 与 `3 弦 11 品 · 左手 ⓸ · 第 8 把位 · 右手 p` 不变。
- 再确认 → `已恢复自动指法，重开这首谱仍会用软件选的按法`；已保存计数/恢复入口消失，`保存指法`/`撤销`/`重做` 全禁用，仍可选中正常音（[确认后自动](screens/ap13-c02-reset-confirmed-auto.png)）。`完成` 直接回读谱；杀进程重开进编辑器 → 无已保存计数、保存禁用、重置入口消失、`固定这个音` 仍在；第 349 音仍是自动 `3 弦 11 品 · 左手 ⓸ · 第 8 把位 · 右手 p`（[重开自动](screens/ap13-c03-relaunch-auto-persisted.png)）。
- 宿主实读 `com.guitarscore.fingering.edit.mx-book-cae87de2864ec2ba` **键已不存在**；`GSP1` 仍索引 4（[preferences-after-C.txt](logs/preferences-after-C.txt)）。

### 2.4 白话冲突拒绝、左手弹框与无别的按法位置（92.278 + 39.250 秒，4 + 1 张）

- 默认选中的第 51 小节首音 `2 弦 7 品 · 左手 ⓵ · 第 7 把位 · 右手 m` 上拖一格 → 红字 `这个按法和同一拍的其他音冲突，换一个试试。`，原弦品左手不变、标仍是保存禁用（[同拍冲突](screens/ap13-d01-conflict-message.png)）。
- 点同和弦上方 A4（第 51 小节第 350 个音）→ `2 弦 10 品 · 左手 ⓷ · 第 8 把位 · 右手 i`；点 `左手 ⓷` → 小弹框标题 `这个位置的左手手指`，只列 **⓵ / ⓶ / ⓷** 三钮与说明（[左手弹框](screens/ap13-d02-left-finger-popup.png)）。选 `⓶` → `2 弦 10 品 · 左手 ⓶ · 第 9 把位 · 右手 i`，回执 `已换成这个按法。`、未保存（[左手⓶已应用](screens/ap13-d03-left-finger-2-applied.png)）；保存后杀进程重开仍左手⓶（[重开仍左手⓶](screens/ap13-d04-relaunch-left-finger-2-persisted.png)）。宿主 `GSF1` 追加 `A bjEtNTAtNw== 2 10 2`（[preferences-after-D.txt](logs/preferences-after-D.txt)）。
- 同拍 D#4（第 51 小节第 345 音）`3 弦 8 品 · 左手 ⓶ · 第 7 把位 · 右手 i` 没有别的弦品位置：显示 `这个音没有别的按法位置；选别的音再拖`，不再提示按住可拖；同位置 `左手 ⓶` 仍在、`保存指法` 仍禁用（[无别的按法位置](screens/ap13-e01-no-other-position-message.png)）；宿主 `GSF1` 与种子基线相同（[preferences-after-E.txt](logs/preferences-after-E.txt)）。

### 2.5 右手弹框 → 撤销 / 重做 → 保存 → 杀进程重开（90.220 秒，7 张）

- 默认第 51 小节首音 `2 弦 7 品 · 左手 ⓵ · 第 7 把位 · 右手 m`，点 `右手 m` → 小弹框标题 `这个音的右手手指`，**p / i / m / a** 四钮全列 + `p 拇指 · i 食指 · m 中指 · a 无名指`（[右手四选](screens/ap13-f02-right-hand-four-choices.png)）。
- 选 `a` → `2 弦 7 品 · 左手 ⓵ · 第 7 把位 · 右手 a`，只换右手、弦品左手不变、标未保存（[右手a](screens/ap13-f03-right-hand-a.png)）；`撤销` 回 m（[撤销回m](screens/ap13-f04-undo-right-m.png)），`重做` 回 a（[重做回a](screens/ap13-f05-redo-right-a.png)）。保存 → `已保存 4 处修改`（[保存右手a](screens/ap13-f06-right-hand-saved.png)），`完成` 回读谱；杀进程重开进编辑器仍 `右手 a`、按钮 `右手 a`（[重开仍右手a](screens/ap13-f07-relaunch-right-hand-a.png)）。
- 宿主 `GSF1` 追加 `R bjEtNTAtMQ== a`（[preferences-after-F.txt](logs/preferences-after-F.txt)）。

## 3. 计数、试跑与边界

| XCUITest | 结果 | 实测秒 | 截图 | 覆盖 |
|---|---|---:|---:|---|
| `R229AP13AuditTests/testAP13A_DragUndoRedoSaveRelaunch` | 通过 | 96.996 | 7 | 第349音F#4上拖换位；撤销/重做；保存回读、杀进程重开；GSF1 `A n1-50-6 1 2 1` |
| `R229AP13AuditTests/testAP13B_LockUndoLeavesAndSaveBranches` | 通过 | 190.167 | 11 | 固定/解锁、撤销/重做；完成只两选；继续/不保存返回/保存返回；重开持久化；GSF1 R/L/U |
| `R229AP13AuditTests/testAP13C_ResetToAutoCancelThenConfirm` | 通过 | 91.556 | 3 | 重置确认、取消不动、确认清空；历史禁用；键删除；重开仍自动可再改 |
| `R229AP13AuditTests/testAP13D_ConflictMessageAndLeftFingerPopup` | 通过 | 92.278 | 4 | 同拍冲突白话且不改谱不脏；左手弹框只同位置⓵/⓶/⓷→⓶；保存重开；GSF1 `A n1-50-7 2 10 2` |
| `R229AP13AuditTests/testAP13E_NoOtherPositionMessage` | 通过 | 39.250 | 1 | D#4无其他弦品位白话；同位置左手仍可选；不脏、GSF1 未变 |
| `R229AP13RightHandTests/testAP13F_RightHandPopupUndoRedoRelaunch` | 通过 | 90.220 | 7 | 右手 m→a 四选；撤销/重做；保存重开；GSF1 `R n1-50-1 a` |

- **6 个 XCUITest 全部通过：96.996 + 190.167 + 91.556 + 92.278 + 39.250 + 90.220 = 600.467 秒，0 失败。** 完整原始日志 [A](logs/ap13-A.log)、[B](logs/ap13-B.log)、[C](logs/ap13-C.log)、[D](logs/ap13-D.log)、[E](logs/ap13-E.log)、[F](logs/ap13-F.log)；逐项观察 [observed-values.txt](logs/observed-values.txt)、逐例结果 [test-results.txt](logs/test-results.txt)，以及 A–F 六份实际偏好读取 [A](logs/preferences-after-A.txt) / [B](logs/preferences-after-B.txt) / [C](logs/preferences-after-C.txt) / [D](logs/preferences-after-D.txt) / [E](logs/preferences-after-E.txt) / [F](logs/preferences-after-F.txt)。
- **截图 33 张、33 个不同 SHA-256，全部 2064×2752**；见 [screens/](screens) 与 [SHA256SUMS](SHA256SUMS)。
- **边界**：
  - 只在浅色竖屏 iPad Pro 13-inch (M5) 模拟器上审，不重验真机触感/性能，也不重验横屏；不评分识别准确率。
  - **跳过音**：六个测试每次进编辑器都真实看到并断言「还有 9 个音暂时没有指法；这些音要先到『校对』里处理，其余音现在仍可改」；可编辑集合静态只读口径只收存在 assignment 的音（`EditHost.editableNoteIdAtLinearIndex` / `fingeringEditRows`）。**没有逐个在谱面点满 9 个跳过字形**，不把界面告知冒充逐点实测；其余正常音、冲突、无其他位置的实测如上。
  - 既有 **D-096** 在本段同种子再现（9 个音暂时排不出指法），未修、不另编号；D-097–D-100 本段未重验、保持未修。**新登记 0 条**。
  - 基线 UI「已保存 2 处修改」而 `GSF1` 只有一行 `R`，沿用 R141/R197 的计数口径观察（同一音按展开出现计）；不阻断保存/重开，不当作新缺陷，也不改期望。
  - 维持设计不提供 `完成` 丢弃选项，`返回` 才有 `不保存并返回`；这是已有交互契约的实测结果。

## 4. 复现

- 测试工程与只读审计代码：`/private/tmp/ipad-uitest-ap13`（`Tests/R229AP13AuditTests.swift`、`Tests/R229AP13RightHandTests.swift`、`project.yml`、`reset_seed.sh` 的副本见 [test/](test/)；不入产品包）。XcodeGen 后，每例先 `reset_seed.sh`：
  ```bash
  UDID=1FBCE752-44B5-4E6C-8358-FFEAA7B66596
  /private/tmp/ipad-uitest-ap13/reset_seed.sh
  xcodebuild test -project /private/tmp/ipad-uitest-ap13/IPadUITestAP13.xcodeproj \
    -scheme AP13UITests -destination "id=$UDID" \
    -derivedDataPath /tmp/gs-first-audit-ap13-derived \
    -resultBundlePath /private/tmp/ipad-uitest-ap13/result-A.xcresult \
    -only-testing:AP13UITests/R229AP13AuditTests/testAP13A_DragUndoRedoSaveRelaunch \
    CODE_SIGNING_ALLOWED=NO
  ```
  其余五例替换 `-only-testing` 与结果名：`R229AP13AuditTests/testAP13B_LockUndoLeavesAndSaveBranches` → `result-B`、`testAP13C_ResetToAutoCancelThenConfirm` → `result-C`、`testAP13D_ConflictMessageAndLeftFingerPopup` → `result-D`、`testAP13E_NoOtherPositionMessage` → `result-E`、`R229AP13RightHandTests/testAP13F_RightHandPopupUndoRedoRelaunch` → `result-F`。每例运行前必须重置专用模拟器种子；不要把种子写入个人模拟器。
- 机器摘要：[summary.json](summary.json)；哈希清单：[SHA256SUMS](SHA256SUMS)；六份实际偏好 plist 在 [artifacts/](artifacts)。

## 5. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 **A-P13「改指法（拖动 / 左右手 / 撤销 / 固定 / 保存）」**。
- **完成项**：M5 同一最终包、全新 AP13 专用模拟器。6 个 XCUITest **600.467 秒、0 失败、33 张截图**。进编辑器与缺 9 个指法的界面告知；第51小节第349音真按住上拖换弦品、撤销/重做、保存与杀进程重开；固定/解锁、固定撤销/重做、完成两选/返回三选、继续编辑保留未保存、不保存保留旧已存、保存并返回/完成与重开；恢复自动指法取消/确认/键清空/历史禁用/重开自动且可再改；同拍冲突白话不改谱、D#4无其他弦品位置白话、左手⓵/⓶/⓷同位置弹框、右手p/i/m/a弹框、保存重开；`GSF1` 实读 `A n1-50-6 1 2 1` / `L,U` / 键删 / `A n1-50-7 2 10 2` / 未变 / `R n1-50-1 a`。只检查留证，产品源码、模型、阈值、验收期望未改。
- **新登记的问题**：**0 条**。既有 D-096 再现未修；D-097–D-100 保持未修。
- **下一轮计划项**：继续第一次统一审计，按主路径表审 **A-P14「批注」**；仍只检查、留证据、登记缺陷，不修已登记缺陷。
