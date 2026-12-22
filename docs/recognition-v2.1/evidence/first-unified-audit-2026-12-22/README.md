# 第一次统一审计 · 第 1 段（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../REPLACEMENT-CLOSURE-PLAN.md) 的后续步骤「第一次统一审计并集中列缺陷台账」；M5 已于本轮前封存。审计记录页见 [FIRST-UNIFIED-AUDIT.md](../../FIRST-UNIFIED-AUDIT.md)。

本轮只开始统一审计的**前两条主路径 A-P01、A-P02**：在 M4 最终构建包上从全新安装起走真实界面，只检查、留证据，不改产品代码、不修任何既登记缺陷。其余主路径与替代后的真实入口专项尚未审计，不能把本轮当成整体审计完成。

## 1. 审计环境与最终包

- **设备**：新建专用模拟器 `GuitarScore-FirstAudit`，iPad Pro 13-inch (M5) 16GB / iPadOS 26.5（23F77），UDID `3836F8CB-1FF4-4816-8686-8AD425552C56`，竖屏浅色。没有用旧 R205 的 51 本基线，也没有动个人模拟器的数据。
- **被测包**：M4 最终包 `ios/build/GuitarScore-debug.app`，源提交 `a8c42d86`；核对包内可执行文件 122,925,664 字节、SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`，与 M5 封存物相同。
- **清装起点**：先安装最终包，空容器起 A-P01（不带 `--skip-guide`）。A-P01 结束后才在 `Documents/R158-import-fixtures/` 放 A-P02 三份夹具（valid 17,805 B / broken 29 B / truncated 320 B），三份均通过系统 Files 选择器真实点选。夹具在子目录，不会启动自动导入。
- **真实宿主**：本轮同时启动冻结的 `recognition-cli local-host`（`local-recognition-host/1.0`，`http://127.0.0.1:18788`，`copisteria/copista-28m+v12-geometry / v12`），供后续替代入口专项使用；A-P01/A-P02 不调用识别。

## 2. 结果

| 主路径 | XCUITest（原测试名前缀 R158） | 结果 | 实测秒 |
|---|---|---|---:|
| A-P01 首次启动、上手速览、空曲库 | `R158UnifiedAP01Tests.testR158AP01FirstRunStartAddMenuHelpAndPersistence` | 通过 | 40.283 |
| A-P02 导入 MusicXML | `R158UnifiedAP02Tests.testR158AP02ImportMusicXMLCancelThenValidReaderBackAndRelaunch` | 通过 | 75.386 |
| A-P02 导入 MusicXML | `R158UnifiedAP02Tests.testR158AP02MalformedAndTruncatedErrorsThenRetryCancelKeepLibrary` | 通过 | 41.698 |

**3 个 XCUITest，3 通过 / 0 失败，157.367 秒；17 张截图（15 个不同 SHA-256）。新登记产品缺陷 0 条。**

### 2.1 A-P01 首次启动

- 全新安装、不带跳过参数启动先出现「上手速览」：看谱手势、哪里找功能、开始使用、跳过均在，没有测试曲；「开始使用」进入空曲库，有「添加」和「还没有指法谱…」空态说明。
- 空曲库点「添加」四项都在：识别导入、导入 MusicXML、导入原谱、扫描原谱；点取消仍回空库。
- 杀进程普通重启不再弹上手速览，仍为空库；设置 → 操作说明可回看（非首启只有返回），返回回到设置。
- 截图：[首启上手速览](screens/ap01-01-first-run-welcome.png)、[空曲库](screens/ap01-02-empty-library.png)、[添加菜单](screens/ap01-03-add-menu.png)、[重开空库](screens/ap01-04-relaunch-empty.png)。

### 2.2 A-P02 MusicXML 导入

- 系统 Files 选择器点取消后仍空库、无新卡；再选 `valid.musicxml` 后直接打开读谱 `Lágrima (Preludio) — 教学改编`，看到第 `1 / 1` 页，返回曲库出现新卡；杀进程重开卡仍在，打开仍第 `1 / 1` 页。
- 选 29 B 非 MusicXML 文本：出现白话标题「这不是可读取的 MusicXML」及下一步说明，没有任何半成品；「重新选择」回系统选择器，取消后原卡数仍 1。
- 选 320 B 截断文件：出现白话标题「文件不完整」，无内部错误码，没有新增卡；关闭回曲库仍 1 张卡。
- 截图：[取消后的空库](screens/ap02-02-after-cancel.png)、[有效导入读谱](screens/ap02-03-valid-opens-reader.png)、[新卡](screens/ap02-04-library-new-card.png)、[重开读谱](screens/ap02-06-relaunch-reader.png)、[格式损坏](screens/ap02-07-malformed-error.png)、[截断](screens/ap02-09-truncated-error.png)、[失败后库不变](screens/ap02-10-library-unchanged-after-failures.png)。

### 2.3 测试夹具导航说明（不是产品缺陷）

第一次跑 A-P02 时，全新模拟器的系统 Files 打开在空的「最近项目」页，R158 旧测试的查找只试了「吉他谱务」文件夹，没有点侧栏「我的 iPad」，所以找不到夹具。这只是旧测试在全新模拟器上的导航兼容问题；在临时测试工程里补点侧栏「我的 iPad」后，**同一产品包、同一组断言**即通过。首次失败日志不列入产品结果，不登记 D 编号，也不作为产品回归证据。

## 3. 证据与复现

- [summary.json](summary.json)：设备、包哈希、3 个项目结果、截图与日志哈希、夹具说明。
- `logs/ap01-pass.log`、`logs/ap02a-pass.log`、`logs/ap02b-pass.log`：xcodebuild 完整输出，均可看到 `** TEST SUCCEEDED **` 与 0 失败。
- `screens/`：17 张 2064×2752 截图，命名与测试附件一致。
- 测试工程为 `/private/tmp/ipad-uitest-r138`（临时验证脚本，不入库）；仅对 R158 夹具选择补了点「我的 iPad」的导航，没有改产品包或断言。
- 复现命令形态（UDID 为本轮专用模拟器）：

```bash
xcodebuild test -project /private/tmp/ipad-uitest-r138/IPadUITestR138.xcodeproj \
  -scheme R138UITests -destination "id=3836F8CB-1FF4-4816-8686-8AD425552C56" \
  -derivedDataPath /tmp/gs-first-audit-derived \
  -only-testing:R138UITests/R158UnifiedAP02Tests/testR158AP02ImportMusicXMLCancelThenValidReaderBackAndRelaunch \
  CODE_SIGNING_ALLOWED=NO
```

## 4. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」。
- **完成项**：建立第一次统一审计记录；在最终包/全新专用模拟器实走 A-P01、A-P02，3 个 XCUITest 通过、0 失败、17 张截图；未改产品源码。
- **新登记的问题**：0 条。D-096 仍是既有候选，本轮未审、未修。
- **下一轮计划项**：继续第一次统一审计，先补 A-P03 原谱导入及替代后真实识别入口专项；本轮不开始修缺陷。

## 5. 后续审计段

- **第 2 段（A-P03 导入原谱 PDF / 图片）**：在同一个 M4 最终包、同一台专用模拟器上实走取消、2 页 PDF、1 页 PNG、查看器翻页/返回、杀进程重开、只读目录写失败及恢复后同文件重试；3 个 XCUITest 通过 / 0 失败，203.014 秒，19 张截图，落盘三份原谱与输入逐字节相同，新登记缺陷 0 条。见 [第 2 段证据](ap03/README.md)。
- **第 3 段（E-03 原谱查看器 / 曲库长按识别）**：高分辨率真实页经长按走新本地检测器→校对→保存通过，查看器与长按两个入口都能直接读回已保存稿；但查看器对 A-P03 已导入的 `r160-lagrima.pdf` 两页均失败，并在失败页露出内部 traceback/本机路径，新登记 **D-097 / D-098**（均未修），E-03 只能记部分通过。见 [第 3 段证据](e03/README.md)。
- **第 4 段（E-01 识别导入 · 文件）**：在新建的专用模拟器 `GuitarScore-FirstAudit-E01` 上装 M5 同一最终包，从空曲库实走添加→识别导入（文件/相册/相机三来源均可见）→系统 Files 选择器选真实 2380×3368 页→检查「这张谱面看起来很清楚」→开始→「新识别：本地检测器读取第 1/6 行」→校对→保存→打开；终止后仅 `--skip-guide` 重开仍能在曲库选到并打开第 1 / 2 页。2 个 XCUITest 通过 / 0 失败，93.847 秒，12 张截图（11 个不同哈希），新登记缺陷 0 条；D-096「2 个音无指法」单页复现。见 [第 4 段证据](e01/README.md)。
- **第 5 段（E-02 识别导入 · 相册 / 相机）**：在新建的专用模拟器 `GuitarScore-FirstAudit-E02` 上装 M5 同一最终包，真实系统相册（PHPicker）选一张 2380×3368 真实排印页→「识别前检查」判「这张谱面看起来很清楚」→开始→「新识别：本地检测器读取第 1/6 行」→校对→保存→打开；终止后仅 `--skip-guide` 重开仍可从曲库打开第 1 / 2 页，宿主 4 个产物清单保存后与重开后相同。另实点相机系统用途弹窗、不允许白话回退、允许后进入系统相机（模拟器无取景，按快门前后同图、不产图、关闭回来源页）。4 个 XCUITest 通过 / 0 失败，139.214 秒，18 张截图（14 个不同哈希），新登记缺陷 0 条；D-096「2 个音无指法」单页复现。见 [第 5 段证据](e02/README.md)。
- **第 6 段（E-04 识别队列 · 整本）**：在新建的专用模拟器 `GuitarScore-FirstAudit-E04` 上装 M5 同一最终包，真实系统 Files 选择器选 3 页 PDF→入队 3 页→新识别本地检测器第 1/6 行→取消排队第 3 页→前两页已识别但未合并→重试第 3 页→运行中硬终止（只留两份页缓存、待续队列只含第 3/3 页）→仅 `--skip-guide` 普通重开只恢复第 3/3 页→续跑合并 114 小节 / 450 音 →从队列打开真实看谱第 1/6 页；整本产物哈希与 M5 改前一致。另用真实 2 页失败 PDF 走通两页失败→失败重试再次新识别并失败→再次重试后运行中取消→移除取消/失败行→空队列→重开无残留。3 个 XCUITest 通过 / 0 失败，247.780 秒，27 张截图（24 个不同哈希），新登记缺陷 0 条；D-096 整本「6 个音无指法」及 D-097 / D-098 在队列路径复现、均未修。见 [第 6 段证据](e04/README.md)。
- **第 7 段（A-P04 扫描原谱 · 拍照 / 相册）**：在新建的专用模拟器 `GuitarScore-FirstAudit-AP04` 上装 M5 同一最终包，相册按 A→C→B→D 选四张→确认页 B 前移、C 右转、D 移除 / 撤销 / 再移除→保存 3 页原谱→查看 1/3、2/3、3/3（A/B/C，C 已正向）→返回曲库 3 页卡→杀进程重开仍停第 3/3 页；另走通相册不选取消、确认页取消、单张仍可移除→0 张不能保存→撤销恢复，以及相机用途提示→不允许白话回退→再次点不重复弹窗→授权后系统相机无取景、快门不产图、关闭无草稿。保存 PDF 3 页 / 595×842 pt，嵌入图 1173×1534；OCR 页序 A→B→C；输入外框深色 100%→输出边缘 0%。3 个 XCUITest 通过 / 0 失败，218.880 秒，32 张截图（26 个不同哈希），新登记缺陷 0 条；真实拍照与相册故障注入为边界，未冒充通过。见 [第 7 段证据](ap04/README.md)。
- **第 8 段（A-P05 原谱查看、缩放、页内位置、失败提示）**：在新建的专用模拟器 `GuitarScore-FirstAudit-AP05` 上装 M5 同一最终包，经系统 Files 真实导入 3 页与 2 页两本原谱；走通默认隐藏控件→中间唤出→翻页→`＋/−/适应` 到 195%→195% 竖横拖动只滚页→第 3 页书签→翻页/返回重开/杀进程重开都恢复 `第 3 / 3 页 / 195% / 滚动 / 书签`（整屏 PNG 同哈希；盘上页=2、倍率 1.953125、滚动 x=1211 y=2206、书签 page=2）→另一本仍 `100% / 第 1 / 2 页` 无继承书签；缺原文件或坏字节时有白话提示、可返回，放回好文件后重开恢复。**新登记 D-099**：源文件已换回好字节后，同一失败页的「重试」4 秒仍失败（首次 15 秒也失败），返回曲库重开才恢复；未修。2 个 XCUITest 通过 / 0 失败，280.610 秒，27 张截图（15 个不同哈希）；D-096–D-098 保持未修。见 [第 8 段证据](ap05/README.md)。
