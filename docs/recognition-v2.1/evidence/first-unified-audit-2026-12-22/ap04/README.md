# 第一次统一审计 · 第 7 段 A-P04 扫描原谱（拍照 / 相册）（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度记录见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审主路径 **A-P04「扫描原谱（拍照 / 相册）」**：从曲库「添加 → 扫描原谱…」进入相册 / 相机，走相册多选后的确认、调序、转正、移除、撤销、保存、查看与杀进程重开，并实点相机权限、拒绝回退、授权后系统相机和关闭。只检查、留证据，不改产品源码、不修缺陷、不重做识别准确率实验。

## 1. 环境与输入

- **被测包**：仍是 M5 封存的同一 `ios/build/GuitarScore-debug.app`（可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；未重构建、未改产品源码。审计时 Git HEAD `dec899c7` 仅含上一段审计文档提交。
- **设备**：新建专用模拟器 `GuitarScore-FirstAudit-AP04`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `0171A64E-72D3-43BB-BE55-3D6514E64EB4`，竖屏浅色），没有动其他模拟器数据。安装后 `Documents` 为 0 个文件（[设备与包身份](logs/device-and-app.txt)）。
- **相册输入**：四张历史扫描夹具 `R161-A-ALPHA.jpg`、`R161-B-BRAVO.jpg`、`R161-C-CHARLIE.jpg`、`R161-D-DELTA.jpg`，A / B / D 为 1500×1900、C 为 1900×1500 且纸面侧躺；每张都有深色桌面外框，供验证自动裁边、按点选顺序、转向与移除。它们是带印字的**测试夹具，不是真实乐谱页或准确率样本**。宿主只在启动前用 `xcrun simctl addmedia` 把四张图放进模拟器相册，没有写 App 的 `Originals`。文件、哈希与尺寸见[输入字节与边缘统计](logs/input-summary.json)和 [fixtures/](fixtures/)。
- **权限起点**：新装 App 的相机权限未决定。先实点权限用途提示和「不允许」；随后宿主只用 `xcrun simctl privacy … grant camera com.guitarscore.app` 授予权限，再单独验授权后的系统相机入口。

## 2. 结果

### 2.1 相册入口、取消与无内容路径

- 空库点「添加 → 扫描原谱…」，来源层标题 **「扫描原谱」**，副标题 **`选一种照片来源。会裁掉纸外背景并存为原谱，不会生成指法谱。`**，两项为 **「拍照」**（`当场拍一张谱面照片，自动裁掉纸外背景。`）和 **「从相册选照片」**（`一次可选 20 张以内，按点选顺序合成一份原谱；每张自动裁掉纸外背景。`），还有「取消」。见[扫描来源](screens/ap04-02-scan-sources.png)。
- 点「从相册选照片」打开真实系统照片选择器，顶部写最多 20 张（[选择器](screens/ap04-07-photo-picker-before-cancel.png)）。不选任何照片点「取消」即回空曲库；此时截图与起点空曲库逐字节相同（SHA-256 均 `595015c0…a974`），没有确认草稿，也没有原谱或查看器，见[取消后](screens/ap04-08-after-picker-cancel.png)。
- 再从相册按 A → D 选两张，真实选择器显示 `2张照片…`，点「完成」后进入 **「确认扫描页序」**，写「共 2 张」、第 1 / 2 页缩略图、每页「左转 / 右转 / 前移 / 后移 / 移除」以及底部「将按以上 2 页顺序保存为一份原谱」。见[两张确认页](screens/ap04-10-review-two-photos.png)。
- 点第 2 页「移除」后剩 **1 张**，第 1 页的「移除」仍可点、撤销可点（[单张仍可移除](screens/ap04-11-single-page-remove-enabled.png)）。把这最后一张也移除后显示 **「已移除全部照片」**、**`没有待保存的照片，不会生成原谱。`**、「保存为原谱」禁用；「撤销刚才的移除」「继续添加照片」「取消」仍可用（[空态](screens/ap04-12-empty-review-no-save.png)）。点「撤销刚才的移除」恢复同一张的预览（[撤销后](screens/ap04-13-undo-restores-last-photo.png)）。
- 恢复后在确认页点「取消」回曲库；搜索「扫描原谱」没有新卡，没有草稿或查看器（[取消后无扫描卡](screens/ap04-14-after-review-cancel-no-original.png)）。此时宿主观测 `Documents` **0 个文件**，没有半成品或空原谱落盘。这一组也再次实点通过历史 D-002 对应回归行为（最后一张仍可移除 → 空态不能保存 → 撤销恢复）。

### 2.2 相机权限与系统相机边界

- 来源层点「拍照」，第一次弹系统权限用途：**`“吉他谱务”想访问相机。`** / **`用于拍摄谱面页并识别成乐谱。照片只在本机处理，不上传。`**，按钮「不允许 / 允许」（[系统权限提示](screens/ap04-03-camera-permission-prompt.png)）。
- 点「不允许」后回曲库，红字白话 **`扫描不可用：没有可用的相机。请改用「从相册选照片」。`**；没有确认草稿或扫描卡（[拒绝后的回退](screens/ap04-04-camera-denied-plain-recovery.png)）。再打开来源层点「拍照」不重复弹权限框，同一回退提示仍在，截图与第一次拒绝回退后逐字节相同（[再次点仍拒绝](screens/ap04-06-second-camera-tap-still-denied.png)）。
- 宿主授予相机权限后重新启动，点「拍照」不再弹权限框，进入系统相机 UI：可见系统快门、关闭、切换与「照片」入口，但模拟器取景为均匀灰色（[授权后的系统相机](screens/ap04-15-authorized-system-camera-no-feed.png)）。按快门后仍留在相机 UI、未出现确认页 / 查看器 / 扫描稿，按快门前后截图逐字节相同（[快门后无照片](screens/ap04-16-camera-after-shutter-no-photo.png)）。点系统「关闭」回曲库，没有草稿（[关闭回曲库](screens/ap04-17-after-closing-camera-library.png)）。
- **平台边界**：iPad 模拟器没有真实相机取景，快门不产出照片；本段只验证权限用途、拒绝回退、授权后的系统相机入口、快门不产图和关闭不留草稿，**不声称真机拍照成谱通过**。该边界与 R205 / E-02 一致，不计作产品缺陷。

### 2.3 相册主链：调序 → 转正 → 移除 / 撤销 → 保存 → 查看 → 重开

- 真实系统相册按 **A → C → B → D** 点选四张，选择器显示 4 张及蓝色序号（[四张已选](screens/ap04-22-picker-four-selected-order-acbd.png)）。点「完成」到确认页，初始顺序正是 **A / C / B / D**，其中 C 明显侧躺（[初始四张 A C B D](screens/ap04-23-review-four-acbd.png)）。
- 点 **`第 3 页，前移`**（把 B 移到 C 前），页序实际变为 **A / B / C / D**（[B 前移后](screens/ap04-24-after-moving-B-to-page2.png)）。
- 点 **`第 3 页，向右转`** 把 C 转正：页 3 标题旁出现 **「已右转 90°」**，无障碍预览为 **`第 3 页照片预览，已右转 90°`**，缩略图中的 R161·C 文字和五线谱变为正向（[C 右转后](screens/ap04-25-after-rotating-C-on-page3.png)）。
- 移除第 4 页 D 后显示「共 3 张」且撤销可点（[移除 D 后三张](screens/ap04-26-after-removing-D-three-pages.png)）；点「撤销刚才的移除」D 恢复为第 4 页（[撤销后恢复四张](screens/ap04-27-after-undo-remove-four-pages-again.png)）；再次移除 D，最终确认页为 **A / B / C 三张、C 已右转 90°**，底部写 **`将按以上 3 页顺序保存为一份原谱`**（[保存前最终三张](screens/ap04-28-review-ready-to-save-three-pages.png)）。
- 点「保存为原谱」后直接进入原谱查看器，标题 **「扫描原谱 1.pdf」**：第 **1 / 3 页**是 A（[保存后第 1 页](screens/ap04-29-saved-opened-page1-A.png)），点「下一页」第 **2 / 3 页**是 B（[第 2 页](screens/ap04-30-saved-page2-B.png)），再下一页第 **3 / 3 页**是已转正的 C，纸外深色桌面背景已不可见（[第 3 页 C](screens/ap04-31-saved-page3-C-rotated-upright.png)）。
- 返回曲库搜索「扫描原谱」得到 **`扫描原谱 1, 3 页`** 卡（[曲库扫描原谱卡](screens/ap04-32-library-scanned-original-card.png)）。杀进程后只带 `--skip-guide` 普通重开，卡仍在（[重开曲库卡](screens/ap04-33-relaunch-library-card.png)）；打开仍回 **第 3 / 3 页 C**，且重开后这张截图与终止前第 3 页截图逐字节相同，SHA-256 均 `fa4fb5a6…98988`（[重开后第 3 页](screens/ap04-34-relaunch-opened-page3-C.png)）。

### 2.4 落盘原谱、裁边与 PDF 字节核对

- 三个测试全部结束后，宿主 App 容器 `Documents` **恰好 1 个文件**：

| 文件 | 字节 | SHA-256 |
|---|---:|---|
| `Documents/Originals/3d8509a5767f5d70__扫描原谱 1.pdf`（[副本](artifacts/scanned-original.pdf)） | 531,524 | `3d8509a5767f5d70a8aab83ac82c06e965116421d9412f3e267f00efff59b8ef` |

  `Documents/Library` 为 0 个识别稿 / 整本文件（仅目录存在），没有因扫描而生成指法谱；相册取消、空确认页和相机关闭都没有留下第二个文件（[最终容器清单](logs/container-after-main.txt)）。
- 用 `pypdf` 从刚保存的 PDF 读回：**3 页，每页 595×842 pt，页面 `/Rotate` 均为 0**，每页 1 张 **1173×1534 RGB** 嵌入图。三页嵌入图与其 SHA-256：

| 页 | 嵌入图 | 字节 | SHA-256 |
|---:|---|---:|---|
| 1 | [page-1-A.png](artifacts/pdf-pages/page-1-A.png) | 142,938 | `1d94c62671f39f947e37308b262357d4ad4153b093e445f4ef487544720c1b60` |
| 2 | [page-2-B.png](artifacts/pdf-pages/page-2-B.png) | 147,301 | `490050e20cab4b48e1f42e5c7295b12873dc8d998a34b9d8354013de92eecb44` |
| 3 | [page-3-C.png](artifacts/pdf-pages/page-3-C.png) | 160,481 | `c3e2a4f05dc41cfb813ca3dd6c0ad56a647de39906aa54bc8d0eb3a0838022c9` |

- **页序 / 转向证据**：`swift + Vision` 逐页 OCR 保存 PDF 的三张嵌入图，分别为 `R161 · A / FIRST · UPRIGHT`、`R161 · B / SECOND · UPRIGHT`、`R161 · C`（其后带夹具印字 `SIDEWAYS · ROTATE ME`，是夹具文字，不代表输出侧躺；嵌入图与查看器截图的 C 标题和五线谱均正向）。完整输出见 [PDF 三页 OCR](logs/pdf-pages-ocr.txt)，机器可读尺寸与哈希见 [pdf-summary.json](logs/pdf-summary.json)。
- **裁边证据**：四张输入图的最外 5 px 全是深色桌面，灰度最小 37、灰度 <60 占 **100%**；三张输出嵌入图的最外 5 px 灰度最小 / 百分比分别为 **108 / 0%**、**108 / 0%**、**106 / 0%**，深色桌面外框已裁掉，没有把外框带进保存页（[输入边缘统计](logs/input-summary.json)、[PDF 边缘统计](logs/pdf-summary.json)）。
- **重开状态**：宿主偏好 `com.guitarscore.original.page.3d8509a5767f5d70 = 2`（0 起页号，即第 3 页）、`com.guitarscore.library.recent` 含 `original:3d8509a5767f5d70`（[偏好文本](logs/preferences-after-main.plist.txt)、[原始 plist 副本](artifacts/app-preferences.plist)）；与重开后查看器停在第 3 / 3 页一致。

## 3. 计数、试跑说明与边界

| XCUITest | 结果 | 实测秒 | 覆盖 |
|---|---|---:|---|
| `R220AP04AuditTests.testAP04CameraDeniedThenAlbumPickerAndReviewCancelLeaveNoOriginal` | 通过 | 88.911 | 相机权限用途→不允许→白话回退→再次点不重复弹；相册不选取消；选 A、D→移除到单张→最后一张仍可移除→空态不能保存→撤销→取消，回曲库无扫描卡 |
| `R220AP04AuditTests.testAP04CameraGrantedOpensSystemCameraCloseLeavesNoDraft` | 通过 | 25.940 | 宿主授权后直接进系统相机→模拟器无取景、快门不产图、前后同帧→关闭回曲库无草稿 |
| `R220AP04AuditTests.testAP04PhotoLibraryScanReorderRotateRemoveSaveAndRelaunch` | 通过 | 104.029 | 相册 A→C→B→D→确认页 B 前移→C 右转→D 移除 / 撤销 / 再移除→保存 3 页→查看 1/3、2/3、3/3→返回曲库卡→杀进程重开仍能打开并记住第 3 页 |

- **3 个 XCUITest 全部通过（0 失败），合计 218.880 秒。32 张截图，全部 2064×2752，26 个不同 SHA-256**。6 组同字节分别是：空库＝相册选择器取消后、相机拒绝回退＝再次点相机仍拒绝、授权相机按快门前后、转动 C 后＝撤销 D 恢复后（仍是 A/B/C/D 且 C 已转）、移除 D 后＝最终保存前三张（同一状态）、保存后第 3 页＝杀进程重开后第 3 页（同一画面）。机器可读记录见 [summary.json](summary.json)。
- **新登记产品缺陷 0 条**。本段没有修改产品源码、模型、阈值或测试输入，也没有进入识别流程；因此不复述或重判 D-096–D-098，不改旧台账。
- **未覆盖 / 模拟器边界**：真机拍照成谱（模拟器无真实取景，快门不产图）；相册「打不开」或选图后解码失败的异常注入（正常系统相册路径无此故障条件，未人为破坏系统照片库）；确认页「继续添加照片」、超过 20 张的拒绝分支本段未实点（本次只确认选择器写明 20 张上限，以及已有单张 / 空态 / 撤销 / 取消）。这些边界不冒充通过，也不当作新缺陷。
- **试跑说明（均不计为产品缺陷）**：新测试工程首次 `build-for-testing` 时源文件尚未写入工程导致测试包为空，重新 `xcodegen generate` 并构建后完整重跑；正式 3 条日志均含 `** TEST EXECUTE SUCCEEDED **` 与 0 失败。未改任何产品源码或验收断言。
- 复现工程与源码副本在 [test/](test/)（临时工程 `/private/tmp/ipad-uitest-ap04`）。命令形态：
  ```bash
  UDID=0171A64E-72D3-43BB-BE55-3D6514E64EB4
  # 新模拟器安装 M5 同包并用 simctl addmedia 放四张夹具后：
  xcodebuild test-without-building -project /private/tmp/ipad-uitest-ap04/IPadUITestAP04.xcodeproj \
    -scheme AP04UITests -destination "id=$UDID" \
    -derivedDataPath /private/tmp/gs-first-audit-ap04-derived \
    -only-testing:AP04UITests/R220AP04AuditTests/testAP04CameraDeniedThenAlbumPickerAndReviewCancelLeaveNoOriginal \
    CODE_SIGNING_ALLOWED=NO
  # 宿主 simctl privacy "$UDID" grant camera com.guitarscore.app 后：
  xcodebuild test-without-building ... \
    -only-testing:AP04UITests/R220AP04AuditTests/testAP04CameraGrantedOpensSystemCameraCloseLeavesNoDraft ...
  # 相册主链与重开：
  xcodebuild test-without-building ... \
    -only-testing:AP04UITests/R220AP04AuditTests/testAP04PhotoLibraryScanReorderRotateRemoveSaveAndRelaunch ...
  ```
  日志：[A 取消 / 权限](logs/ap04-A-pass.log)、[B 授权相机](logs/ap04-B-pass.log)、[C 相册主链](logs/ap04-C-pass.log)。

## 4. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 A-P04「扫描原谱（拍照 / 相册）」。
- **完成项**：在 M5 同一最终包、新建专用模拟器上实走「扫描原谱来源→相机权限用途 / 不允许白话回退 / 授权后系统相机无取景与关闭无草稿」以及「真实系统相册多选→确认页 B 前移、C 右转、D 移除 / 撤销 / 再移除→保存 3 页原谱→查看 1/3、2/3、3/3→回曲库 3 页卡→杀进程重开仍回第 3 页」；另走通相册 / 相机 / 确认页取消、最后一张仍可移除、0 张不能保存、撤销恢复。保存 PDF 3 页 / 595×842 pt / 嵌入图 1173×1534；OCR 页序 A→B→C；输入外框深色 100%→输出边缘 0%，砍掉桌面。3 个 XCUITest 通过、0 失败、218.880 秒；32 张截图（26 个不同哈希）。只检查、留证据，产品源码未改。
- **新登记的问题**：0 条。已登记 D-096–D-098 保持未修；旧 D-002 对应行为本轮回归通过，不重开。
- **下一轮计划项**：继续第一次统一审计，按主路径表审 **A-P05 原谱查看、缩放、页内位置、失败提示**；仍只检查、留证据，审计阶段不修缺陷。
