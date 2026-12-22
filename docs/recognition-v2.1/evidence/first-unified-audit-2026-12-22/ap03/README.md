# 第一次统一审计 · 第 2 段 A-P03 导入原谱 PDF / 图片（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度记录见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审 **A-P03 导入原谱 PDF / 图片**：在最终构建包与全新专用模拟器上走真实界面，只检查、留证据，不改产品代码、不修缺陷、不重做识别或准确率验证。

## 1. 审计环境与起点

- **设备**：继续使用第 1 段新建的专用模拟器 `GuitarScore-FirstAudit`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `3836F8CB-1FF4-4816-8686-8AD425552C56`），竖屏浅色；没有动个人模拟器的数据。
- **被测包**：M4 最终包 `ios/build/GuitarScore-debug.app`，源提交 `a8c42d86`；再次核对包内及已安装可执行文件均为 122,925,664 字节、SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`，与 M5 封存物同一份；没有重构建、没有改产品源码。
- **起点**：接第 1 段，曲库有 1 张已导入的 MusicXML 指法谱，尚无任何 r160 原谱。只在 `Documents/R160-import-fixtures/` 放 3 份夹具，**全部经系统 Files 选择器真实点选**，不直接写 `Originals`：

| 夹具 | 字节 | SHA-256 | 来源 |
|---|---:|---|---|
| `r160-lagrima.pdf` | 441,615 | `ecb663a88b1ba20a…4545442` | 真实 2 页《泪》；取自 `样本-吉他/lagrima.pdf` |
| `r160-notenbild.png` | 154,170 | `61e5ad5d757dafec…6fcf44` | 用 `sips` 把 `lagrima.pdf` 第 1 页栅格成的 1 张静态图；图内印的「1 / 2」是原 PDF 内容，不是 App 页数 |
| `r160-willfail.pdf` | 664,824 | `f7380f736831540e…1fdadf` | 真实 3 页《爱的罗曼史》；只用于只读目录下的写失败与同文件重试 |

- 本机冻结的新识别宿主仍在 `127.0.0.1:18788` 运行；A-P03 不调用识别，只验证原谱入口。

## 2. 本轮结果

| 用例（`R160UnifiedAP03Tests`） | 结果 | 实测秒 | 截图 | 日志 |
|---|---|---:|---:|---|
| `testR160AP03CancelPickerLeavesLibraryAndFilesUnchanged` | 通过 | 19.116 | 3 | [取消](logs/ap03-cancel-pass.log) |
| `testR160AP03ImportPDFAndImageThenViewerBackRelaunch` | 通过 | 129.434 | 12 | [PDF/图片/重开](logs/ap03-main-pass.log) |
| `testR160AP03WriteFailureShowsErrorThenRetrySucceeds` | 通过 | 54.464 | 4 | [写失败与重试](logs/ap03-failure-retry-pass.log) |

**3 个 XCUITest，3 通过 / 0 失败，203.014 秒；19 张截图，17 个不同 SHA-256；新登记产品缺陷 0 条。** 机器可读记录见 [summary.json](summary.json)。

### 2.1 系统选择器取消

- 曲库起点仅有 1 张 MusicXML 指法谱，无 `r160-*` 原谱。点「添加 → 导入原谱（PDF / 图片）…」打开系统 Files 选择器，点取消后回曲库。
- 没有新增 `r160-lagrima` / `r160-notenbild` 卡，没有「导入原乐谱失败」提示；取消前后曲库截图**逐字节相同**（同一 SHA-256 `982c01e70fa9…`）。
- 截图：[取消前曲库](screens/r160-ap03-01-library-before-cancel.png)、[系统选择器](screens/r160-ap03-02-picker-before-cancel.png)、[取消后曲库](screens/r160-ap03-03-after-cancel-library-unchanged.png)。

### 2.2 PDF、图片与普通重开

- 系统 Files 选择器实点 `r160-lagrima.pdf`：曲库出现 `r160-lagrima` 原谱卡，显示「2 页」及真实缩略图，无错误横幅；点卡进「原谱页面」，顶栏标题 `r160-lagrima.pdf`、底部 `第 1 / 2 页` / `100%`，点「下一页 ›」到 `第 2 / 2 页`，返回曲库仍是该卡。
- 同一入口再实点 `r160-notenbild.png`：曲库出现 `r160-notenbild` 原谱卡，显示「1 页」；查看器标题 `r160-notenbild.png`、`第 1 / 1 页`、`100%`，整页谱面可见，返回曲库。
- 杀进程普通重启后两张原谱卡都在：PDF 仍可打开并回到上次的 `第 2 / 2 页`，PNG 仍打开 `第 1 / 1 页`。
- 宿主核对 `Documents/Originals/` 只有两份对应文件，文件名、字节、SHA-256 与输入夹具逐字节相同：
  - `ecb663a88b1ba20a__r160-lagrima.pdf`，441,615 B；
  - `61e5ad5d757dafec__r160-notenbild.png`，154,170 B。
- 截图：[PDF 导入后的卡](screens/r160-ap03-05-pdf-imported-card.png)、[PDF 查看器第 1 页](screens/r160-ap03-06-pdf-opened-viewer.png)、[PDF 第 2 页](screens/r160-ap03-07-pdf-page2.png)、[PNG 查看器](screens/r160-ap03-11-image-opened-viewer.png)、[重开后 PDF 第 2 页](screens/r160-ap03-13-relaunch-pdf-open.png)、[重开后 PNG](screens/r160-ap03-15-relaunch-image-open.png)。

### 2.3 写盘失败、不回半成品、恢复后重试

- 测试打出 `R160_MARKER_LOCK_ORIGINALS` 后，宿主把 `Documents/Originals` 设为 `chmod 555`，记下锁定时目录模式 `555`、文件总数 2、`willfail` 匹配 0。真实 Files 选择器选 3 页 `r160-willfail.pdf`。
- 界面出现白话红字 **「导入原乐谱失败：无法写入原乐谱：r160-willfail.pdf」**，未露内部异常类名；没有 `r160-willfail` 卡。失败时宿主核对目录仍 `555`、总数仍 2、`willfail` 匹配仍 0，未留半成品。
- 看到 `R160_MARKER_UNLOCK_ORIGINALS` 后宿主恢复 `755`；再从「添加 → 导入原谱」实点同一份 `r160-willfail.pdf`：失败横幅消失，出现 `r160-willfail` 卡并显示「3 页」，点开是 `第 1 / 3 页`、`100%`。
- 宿主核对 `Originals` 新增第三个文件 `f7380f736831540e__r160-willfail.pdf`，664,824 B，SHA-256 与 `romance.pdf` 输入相同；最终目录模式 `755`。见 [宿主观测](logs/ap03-write-failure-host.txt) 与 [最终落盘清单](logs/ap03-host-final-state.txt)。
- 截图：[系统选择器选 willfail](screens/r160-ap03-16-picker-willfail.png)、[写失败提示且无新卡](screens/r160-ap03-17-import-failure-write-denied.png)、[恢复权限后重试成功卡](screens/r160-ap03-18-retry-imported-card.png)、[重试后查看器 1 / 3](screens/r160-ap03-19-retry-opened-viewer.png)。

### 2.4 测试夹具导航说明（不是产品缺陷）

第一次重跑 PDF/图片主路时，旧 R160 选择器导航只点了侧栏 Cell，系统 Files 仍停在之前 R158 夹具目录，找不到 `r160-lagrima`。这是旧测试在全新模拟器「上次目录」状态下的导航兼容问题；临时测试工程仅把定位改为点可见文字「我的iPad」，**同一产品包、同一组断言**随后通过。首次失败不计入上面的通过结果、不登记 D 编号、不改产品源码或测试断言。取消用例一次通过。

## 3. 证据与复现

- [summary.json](summary.json)：设备/包哈希、夹具、3 个通过结果、截图与日志逐文件 SHA-256、宿主观测（另有根目录 [SHA256SUMS](SHA256SUMS) 覆盖本段全部文件）。
- `logs/ap03-cancel-pass.log`、`logs/ap03-main-pass.log`、`logs/ap03-failure-retry-pass.log`：xcodebuild 完整输出，均含 `** TEST SUCCEEDED **`；单测分别 `passed (19.116 seconds)`、`passed (129.434 seconds)`、`passed (54.464 seconds)`。
- `screens/`：19 张 2064×2752 截图，按测试附件名归档；其中取消前/后同哈希、导入返回后再截同哈希，因此 17 个不同 SHA-256。
- 临时验证工程仍在 `/private/tmp/ipad-uitest-r138`（不入库）；相对原 R160 只改了 `selectFixture` 在全新系统 Files 上次目录状态下的侧栏定位，未改任何产品断言。复现命令形态：

```bash
xcodebuild test -project /private/tmp/ipad-uitest-r138/IPadUITestR138.xcodeproj \
  -scheme R138UITests -destination "id=3836F8CB-1FF4-4816-8686-8AD425552C56" \
  -derivedDataPath /tmp/gs-first-audit-derived \
  -only-testing:R138UITests/R160UnifiedAP03Tests/testR160AP03ImportPDFAndImageThenViewerBackRelaunch \
  CODE_SIGNING_ALLOWED=NO
```

写失败用例由宿主在 xcodebuild stdout 看到 `R160_MARKER_LOCK_ORIGINALS` 后对 `Documents/Originals` 执行 `chmod 555`，看到 `R160_MARKER_FAILURE_OBSERVED` 记录文件数，看到 `R160_MARKER_UNLOCK_ORIGINALS` 后恢复 `chmod 755`；完整宿主观测见日志。

## 4. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径清单 A-P03。
- **完成项**：在 M4 最终包/专用模拟器上实走 A-P03 的取消、2 页 PDF、1 页 PNG、查看器翻页/返回、杀进程重开、只读目录写失败与恢复后同文件重试；3 个 XCUITest 通过、0 失败、203.014 秒、19 张截图；落盘三份原谱均与输入逐字节相同；未改产品源码。
- **新登记的问题**：0 条。D-096 仍是既有候选，本轮无关、未审、未修。
- **下一轮计划项**：继续第一次统一审计，审替代后真实识别入口专项，先走 E-03（已导入原谱查看器「识别」/ 曲库长按识别，走新本地检测器并核对产物）；仍不开始修缺陷。
