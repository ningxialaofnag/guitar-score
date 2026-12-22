# 第一次统一审计 · 第 5 段 E-02 识别导入 · 相册 / 相机（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度记录见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审替代后真实识别入口专项 **E-02**：从曲库「添加」→「识别导入」→「相册」，经系统照片选择器选一张真实谱页，进入同一条质量检查、开始识别、新本地检测器、校对、保存、重开路径；另实点相机入口、权限提示和错误提示。只检查、留证据，不改产品代码、不修缺陷、不重做识别准确率实验。

## 1. 环境与输入

- **被测包**：仍是 M5 封存的同一 `ios/build/GuitarScore-debug.app`（源提交 `a8c42d86`，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`，测后复核仍相同）；只安装，不重新构建。
- **设备**：新建专用模拟器 `GuitarScore-FirstAudit-E02`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `7176E23A-DFF3-45BF-B775-F89161B82E4E`）。装包后 `Documents` 为 0 个文件；相机两项测试只弹出权限提示/打开系统相机并关闭，相册测试前再次核对 `Documents` 仍为 0 个文件，曲库为空。
- **真实宿主**：同一台已运行的 `http://127.0.0.1:18788`，PID 41473；[`/v1/identity` 原文](logs/host-identity.json) 为 `copisteria/copista-28m+v12-geometry` / `v12`，source SHA-256 `9d63f206…2d243c`、weights `0d62838e…3822cd`、params `20a813f4…b329b55`、CPU。
- **相册输入**：M5 同款 2380×3368 真实排印页 `docs/handoff/prototype/proofreading-v1/original.png`，109,079 B，SHA-256 `89c942fd03f7ffd3b0830f42a7821be06722e8174608b98f3007715cebeb2773`。宿主只在启动前用 `xcrun simctl addmedia` 把这张图放进系统模拟器的照片库；没有直接写 App 的 `Originals` 或 `Library`。App 里打开的是真实系统照片选择器（[e02-04](screens/e02-04-system-photo-picker-real-page.png)），左上第一格缩略图就是这张真实谱页；点该格后由 App 的 `PHPickerViewController` 回调读入并显示为「相册照片」。保存后落盘原谱和输入逐字节相同。
- **相机权限**：正式相机测试前，宿主用 `xcrun simctl privacy <UDID> reset all com.guitarscore.app` 把 App 权限还原成未决定，系统权限弹窗由测试真实点按。相机授权测试前再次执行同一还原。

## 2. 结果

### 2.1 系统相册选真实页 → 识别前检查

- 新装空库截图 [e02-01](screens/e02-01-library-empty.png) 后点「添加」→「识别导入（文件 / 相册 / 相机）」，进入「识别导入」来源页（[e02-03](screens/e02-03-recognition-import-sources.png)）。文件 / 相册 / 相机三张来源卡和「多页 PDF」都在，相册卡写「从相册选一张拍摄好的谱面照片」。
- 点相册打开系统照片选择器（[e02-04](screens/e02-04-system-photo-picker-real-page.png)），有系统「私密访问照片」提示、左侧相簿栏和输入图在第一格的真实谱页缩略图。单张限制下点一次即自动关闭选择器。
- 随后进入 **「识别前检查」**，副标题为 **`相册照片`**，判定 **「这张谱面看起来很清楚」**，说明「可以开始识别。识别完成后可以逐音检查和修改。」并有「返回乐谱 / 开始识别」（[e02-05](screens/e02-05-preflight-album-photo.png)）。此时尚未开始识别，也没有在宿主写入任何稿。

### 2.2 开始 → 新本地检测器 → 校对 → 保存 → 立即打开

- 点「开始识别」后顶部为「正在识别」，运行中抓到 **`新识别：本地检测器读取第 1/6 行`**，右上「取消」可见（[e02-06](screens/e02-06-running-new-detector.png)）。没有旧识别入口或失败提示。
- 随后到 **「校对乐谱」**，副标题 **`相册照片 · 尚未保存`**；顶部提示 **「未发现谱面问题 · 2 个音无指法」**，`0 处需要确认`，五线谱和生成的六线谱都在（[e02-07](screens/e02-07-proofreading-ready.png)）。本页问题数为 0，没有需要逐处确认或改谱的项；「2 个音无指法」是既有候选 **D-096** 在本段单页再次复现，未修。
- 点「保存到乐谱」后按钮变「打开曲谱」，`尚未保存` 消失（[e02-09](screens/e02-09-saved-open-score.png)）。点「打开曲谱」进入真实看谱页：标题 **`识别乐谱`**、页码 **`第 1 / 2 页`**，仍有「2 个音暂时排不出指法，其余音已生成六线谱」提示（[e02-10](screens/e02-10-opened-saved-score-after-save.png)）。

### 2.3 终止重开、宿主产物与同一性

- 第二个相册测试先终止 App，再只带 `--skip-guide` 普通启动。曲库搜索 **`识别乐谱`** 命中一张生成指法谱卡 **`识别乐谱, 未知作曲家`**（[e02-11](screens/e02-11-library-saved-score-after-restart.png)）；点开后仍为 **`第 1 / 2 页`**（[e02-12](screens/e02-12-reopened-saved-score-after-restart.png)）。重开后这张截图与刚保存打开时那张（[e02-10](screens/e02-10-opened-saved-score-after-save.png)）逐字节相同，SHA-256 同为 `e5b11a9a…52b4982`。
- 宿主 `Documents` 实测（[相册前清单](logs/host-documents-before-album.txt)、[保存后清单](logs/host-documents-after-save.txt)、[重开后清单](logs/host-documents-after-restart.txt)）：相册测试前 0 个文件；保存后和重开后都恰好 4 个文件，两份清单 SHA-256 **同为 `91bdf139…556e2d8`**，说明重开没有重写已保存稿。实际写出：

| 宿主路径 | 字节 | SHA-256 | 核对 |
|---|---:|---|---|
| `Documents/Library/mx-a3e770579afad607b40ac01e0f840d55.musicxml` | 34,025 | `af7cc7f44d25b0d328d53326b335bce374bcc56d1d9ee594df7f1286319309df` | 1 part / 38 小节 / 152 个 note（150 个有音高音、2 个休止）/ 0 个 chord；只把 `movement-title` 与 `score_id` 归一化后，XML 与 E-01 保存稿规范等价 |
| `Documents/Originals/89c942fd03f7ffd3__photo-1797944268670.png` | 109,079 | `89c942fd03f7ffd3b0830f42a7821be06722e8174608b98f3007715cebeb2773` | 与输入真实页逐字节相同；文件名是 App 从相册照片生成的 `photo-<毫秒>.png` |
| `Documents/Originals/.links.tsv` | 52 | `57e47d776badc87a31dbf17fd89ee874aa2a8aef0f5ce077ea75c3e527b825b0` | 仅 `89c942fd03f7ffd3 → mx-a3e770579afad607b40ac01e0f840d55` 一条链接 |
| `Documents/Library/Cache/mx-a3e770579afad607b40ac01e0f840d55.fingering` | 32,769 | `70ec02810dd56c19f6321652837a09e79f6c448b7648bee7acc9f4679d23a9cb` | 保存后写入，重开后哈希相同 |

产物副本在 `artifacts/`，汇总在 [summary.json](summary.json)。

### 2.4 相机入口、权限与错误提示

- **权限用途提示**：首次点「识别导入 → 相机」弹出系统弹窗，原文为 **`“吉他谱务”想访问相机。`** 与 **`用于拍摄谱面页并识别成乐谱。照片只在本机处理，不上传。`**，按钮为「不允许 / 允许」（[e02-camera-01](screens/e02-camera-01-permission-usage-prompt.png)）——用途文案可读，不露内部权限名。
- **不允许分支**：点「不允许」后仍留在「识别导入」来源页，红字白话：**`相机不可用：相机权限被拒绝：到「设置 → 隐私与安全性 → 相机」允许「吉他谱务」后再拍，或改用相册/文件导入`**（[e02-camera-02](screens/e02-camera-02-denied-plain-recovery.png)）。再次点相机不重复弹系统弹窗，同一回退提示仍在（[e02-camera-03](screens/e02-camera-03-second-tap-still-denied-no-prompt.png)，与上一张逐字节相同）。
- **允许分支与模拟器边界**：把权限重置后，点相机→系统弹窗→点「允许」，打开系统相机页面，有取景区域、变焦/闪光等控件、快门与关闭（[e02-camera-04](screens/e02-camera-04-authorized-system-camera-no-feed.png)）。模拟器没有摄像头画面，是均匀灰屏；按「拍照」后仍是同一系统相机界面（[e02-camera-05](screens/e02-camera-05-after-shutter-no-photo.png)，按快门前后 PNG 字节相同），没有产生照片、没有进「识别前检查」或写库。点「关闭」回到「识别导入」来源页且没有预制稿/错误（[e02-camera-06](screens/e02-camera-06-closed-back-at-sources.png)），再返回曲库。**只证相机入口、授权弹窗、拒绝回退和允许后能打开系统相机；真实摄像头取景并拍到可识别谱面不在这台模拟器能力内，仍是平台边界，不记通过。**

## 3. 计数与边界

| XCUITest | 结果 | 实测秒 | 覆盖 |
|---|---|---:|---|
| `R218E02AuditTests.testE02CameraDeniedShowsPlainMessage` | 通过 | 26.202 | 系统相机用途弹窗 → 不允许 → 白话回退；重点不重复弹窗 |
| `R218E02AuditTests.testE02CameraGrantedOpensSystemCameraAndCloseReturns` | 通过 | 34.727 | 重置后允许 → 系统相机灰色无取景 → 按快门不产图 → 关闭回来源页 |
| `R218E02AuditTests.testE02AlbumRecognitionCheckStartProgressProofreadSaveAndOpen` | 通过 | 50.666 | 空库→添加→识别导入→相册→系统选择器点真实页→识别前检查→开始→新检测器进度→校对→保存→打开 |
| `R218E02AuditTests.testE02SavedAlbumScoreReopensAfterTerminate` | 通过 | 27.619 | 终止后只带 `--skip-guide` 重开→搜索生成的 `识别乐谱`→仍第 1 / 2 页 |

- **4 个 XCUITest 全部通过（0 失败），合计 139.214 秒**；18 张截图 / **14 个不同 SHA-256**（完全相同的 4 组：`camera-02`＝`camera-03`、`camera-04`＝`camera-05`、`camera-06`＝`e02-03`、`e02-10`＝`e02-12`，说明见上）。**新登记产品缺陷 0 条**；既有候选 D-096 在本段单页再次观察到「2 个音无指法」，保持未修；D-097 / D-098 没有用本条路径复测，保持登记原状。
- 只走了 E-02 的「相册正路」和「相机权限提示 / 拒绝 / 允许后无取景」；没有在相册选择器点取消、造读取失败、拍照成功、相册多选或整本队列，也不重做识别准确率。没有改产品源码、模型、阈值或测试输入。
- 正式四次运行之外有探针/脚本试跑：首次探针枚举系统照片选择器动态元素时 XCTest 快照报错；相机探针留下的权限提示被 XCTest 自动处理为允许。这些都不是产品失败；正式相机用例先还原权限再重跑，正式照片用例用稳定坐标点选真实谱页并只按界面可见结果断言。试跑日志不计入上表。

复现工程与源码副本在 `test/`（`project.yml`、`R218E02AuditTests.swift`，临时工程 `/private/tmp/ipad-uitest-e02`）。命令形态：

```bash
UDID=7176E23A-DFF3-45BF-B775-F89161B82E4E
# 相机拒绝前先还原权限；相册用例前也保持无相机授权、未决定或其他均不影响相册
xcrun simctl privacy "$UDID" reset all com.guitarscore.app
xcodebuild test -project /private/tmp/ipad-uitest-e02/IPadUITestE02.xcodeproj \
  -scheme E02UITests -destination "id=$UDID" \
  -derivedDataPath /private/tmp/gs-first-audit-e02-derived \
  -only-testing:E02UITests/R218E02AuditTests/testE02CameraDeniedShowsPlainMessage \
  CODE_SIGNING_ALLOWED=NO
# 相机允许前再次 reset all，再跑 testE02CameraGrantedOpensSystemCameraAndCloseReturns
# 相册主路只跑 testE02AlbumRecognitionCheckStartProgressProofreadSaveAndOpen
# 重开只跑 testE02SavedAlbumScoreReopensAfterTerminate
```

## 4. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；替代后真实识别入口专项 E-02。
- **完成项**：在 M5 同一最终包、全新专用模拟器上实走「添加→识别导入→相册→系统照片选择器选真实页→识别前检查→开始→新本地检测器第 1/6 行→校对→保存→立即打开→终止重开」；另实点相机权限用途弹窗、不允许回退、允许后进入系统相机、模拟器无取景和关闭回来源页。4 个 XCUITest 通过、0 失败、139.214 秒；核对宿主落盘乐谱、原谱、链接、指法缓存和重开未改写。只检查、只留证，产品源码未改。
- **新登记的问题**：0 条。D-096 在本段单页再次观察到（2 个音无指法）；D-097 / D-098 保持未修；拍照成片是模拟器无摄像头取景的平台边界，不记产品缺陷。
- **下一轮计划项**：继续第一次统一审计，审替代后真实识别入口专项 **E-04（识别队列 · 整本）**；仍按同一最终包只检查、留证据，审计阶段不修任何已登记缺陷。
