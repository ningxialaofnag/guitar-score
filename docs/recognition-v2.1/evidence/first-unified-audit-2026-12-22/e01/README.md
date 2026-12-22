# 第一次统一审计 · 第 4 段 E-01 识别导入 · 文件（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度记录见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审替代后真实识别入口专项 **E-01**：从曲库「添加」→「识别导入」→「文件」经系统选择器选一张真实谱页，经过质量检查、开始识别、新识别进度、校对、保存和重开。只检查、留证据，不改产品代码、不修缺陷、不重做识别准确率实验。

## 1. 环境与输入

- **被测包**：仍是 M5 封存的同一 `ios/build/GuitarScore-debug.app`（源提交 `a8c42d86`，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`，测后复核仍相同）；只安装，不重新构建。
- **设备**：为隔离上一次 E-03 留下的同一页原谱与缓存，本轮新建专用模拟器 `GuitarScore-FirstAudit-E01`（iPad Pro 13-inch (M5) 16GB / iOS 26.5 (23F77)，UDID `3903E88D-F984-4186-860A-65D87A470EF3`）。新装后 app 容器为空，曲库为空，没有旧原谱、缓存或识别记录；只把输入放进 `Documents/R160-import-fixtures` 供系统 Files 选择器选取，没有直接写 `Originals` 或 `Library`。
- **真实宿主**：同一台已运行的 `http://127.0.0.1:18788`，PID 41473。`/v1/identity` 原文见 [host-identity.json](logs/host-identity.json)：`copisteria/copista-28m+v12-geometry` / `v12`，source SHA-256 `9d63f206…2d243c`、weights `0d62838e…3822cd`、params `20a813f4…b329b55`、CPU。
- **输入**：M5 同款 2380×3368 真实排印页 `docs/handoff/prototype/proofreading-v1/original.png`，109,079 B，SHA-256 `89c942fd03f7ffd3…be2773`。放入模拟器 `Documents/R160-import-fixtures/e01-fullpage.png`；App 里在系统 Files 选择器看到该项 `e01-fullpage, png, 20:45, 109 KB` 并点选（[选择器截图](screens/e01-04-system-file-picker-real-page.png)）。新设备、新文件名、新的生成曲谱 id，没有使用前一段已保存的页或缓存。

## 2. 结果

### 2.1 添加 → 识别导入 → 文件 → 识别前检查

- 新装空曲库截图 [e01-01](screens/e01-01-library-empty.png) 显示空态；右上「添加」打开的四项菜单见 [e01-02](screens/e01-02-add-menu.png)，第一项是「识别导入（文件 / 相册 / 相机）」。点它进入「识别导入」页（[e01-03](screens/e01-03-recognition-import-sources.png)），「文件 / 相册 / 相机」三张来源卡和说明都在，[e01-03](screens/e01-03-recognition-import-sources.png) 是这一页。
- 点「文件」后打开系统 Files 选择器，选中上面的真实页。随后进入「识别前检查」，标题下写 `e01-fullpage.png`，判定 **「这张谱面看起来很清楚」**，并有「返回乐谱 / 开始识别」（[e01-05](screens/e01-05-preflight-real-page.png)）。这一步还没有开始识别或写正式稿。

### 2.2 开始 → 新本地检测器进度 → 校对

- 点「开始识别」后页面先显示「正在识别」，运行中采样到 **`新识别：本地检测器读取第 1/6 行`**，右上「取消」可见（[e01-06](screens/e01-06-running-new-detector.png)）。没有显示「识别失败」或旧识别入口。
- 随后进入「校对乐谱」，标题下写 `e01-fullpage.png · 尚未保存`；顶部提示 **「未发现谱面问题 · 2 个音无指法」**，显示 `0 处需要确认`。五线谱和生成的六线谱都在（[e01-07](screens/e01-07-proofreading-ready.png)）。「2 个音无指法」是既有候选 **D-096** 在本段单页复现；本轮没有需要逐处确认的问题，也没有改谱。因本页问题数为 0，`e01-07` 与 `e01-08` 两张截图逐字节相同（SHA-256 均为 `14ac7809…b8adf`），不是漏拍或错误画面。

### 2.3 保存 → 打开 → 杀进程重开

- 点「保存到乐谱」，顶部按钮变为「打开曲谱」，「尚未保存」消失（[e01-09](screens/e01-09-saved-open-score.png)）。点「打开曲谱」进入真实看谱页，标题 `e01-fullpage`，页码 **`第 1 / 2 页`**，有空缺指法提示「2 个音暂时排不出指法，其余音已生成六线谱」（[e01-10](screens/e01-10-opened-saved-score-after-save.png)）。
- 随后测试进程终止 App；第二个测试只带 `--skip-guide` 普通启动（没有 `--open` 等验收参数）。在曲库搜索 `e01-fullpage`，能看到两张结果：新增的生成指法谱卡 `e01-fullpage, 未知作曲家`，以及保存时一并归档的原谱卡 `e01-fullpage, 1 页`（[e01-11](screens/e01-11-library-saved-score-after-restart.png)）。点生成指法谱卡，仍进入同一份保存稿的第 `1 / 2` 页，五线谱和六线谱都读得出来（[e01-12](screens/e01-12-reopened-saved-score-after-restart.png)）。这是两条不同来源的曲目卡，不是重复识别稿或崩溃；本轮只记事实，不把保存时同时归档原谱记成新问题。
- 宿主 `Documents` 实测（[保存后清单](logs/host-documents-after-save.txt)、[重开后清单](logs/host-documents-after-restart.txt)）：测试前除放置的夹具外 0 个文件；保存后和重开后都恰好 4 个非夹具文件，两份清单 SHA-256 **同为 `1ca5e590…07a747`**，说明重开没有重新识别或覆盖已保存稿。实际写出：

| 宿主路径 | 字节 | SHA-256 | 核对 |
|---|---:|---|---|
| `Documents/Library/mx-b5665cb94bc032b5fd74fb4962bcd716.musicxml` | 34,018 | `410cd57d0b96c36f256c0a372c9090a42d3d4a3e7fed76639102a326ff0770d0` | 1 part / 38 小节 / 150 个有音高音 / 2 个休止占位；与 M5 同一输入单页保存稿的 152 个 note 音高序列相同，归一化文件名标题与生成 id 后 XML 相同 |
| `Documents/Originals/89c942fd03f7ffd3__e01-fullpage.png` | 109,079 | `89c942fd03f7ffd3b0830f42a7821be06722e8174608b98f3007715cebeb2773` | 与输入逐字节相同 |
| `Documents/Originals/.links.tsv` | 52 | `76cd1af92322c4e16ef014bbb915c2950cff7932503912f0089dea21fe8b4121` | 只有 `89c942fd03f7ffd3 → mx-b5665cb94bc032b5fd74fb4962bcd716` 一条链接 |
| `Documents/Library/Cache/mx-b5665cb94bc032b5fd74fb4962bcd716.fingering` | 32,769 | `beb8048973671c2ac7f197532e96cf238bd9b14fc199aadc3d6f25f2dcee2874` | 保存后写入，重开后哈希相同 |

产物副本在 `artifacts/`，汇总在 [summary.json](summary.json)。

## 3. 计数与边界

- **第一个 XCUITest** `R217E01AuditTests.testE01FileRecognitionCheckStartProgressProofreadSaveAndOpen`：**66.204 秒，通过（TEST SUCCEEDED）**，覆盖空库→添加菜单→识别导入三来源→文件选择器→真实页→识别前检查→开始→新检测器进度→校对→保存→立即打开。日志见 [e01-save-pass.log](logs/e01-save-pass.log)。
- **第二个 XCUITest** `R217E01AuditTests.testE01SavedScoreReopensAfterTerminate`：**27.643 秒，通过（TEST SUCCEEDED）**，先终止 App 再普通启动，从曲库重新搜索并打开已保存的生成指法谱，页码仍是 `第 1 / 2 页`。日志见 [e01-restart-reopen-pass.log](logs/e01-restart-reopen-pass.log)。
- 两个测试合计 **93.847 秒，0 失败**；12 张截图、11 个不同 SHA-256（`e01-07` 与 `e01-08` 相同的说明见上）。**新登记产品缺陷 0 条**；既有候选 D-096 单页「2 个音无指法」复现，未修。
- 只走了 E-01 的「文件 → 单张真实图片」正路。没有在这条路径上触发识别失败、取消、相册、相机、多页 PDF、队列或整本分支；D-097 / D-098 也没有用本条路径复测，保持上段登记原状。没有改产品源码、模型、阈值或测试夹具图片内容。

复现工程与源码副本在 `test/`（`project.yml`、`R217E01AuditTests.swift`，临时工程 `/private/tmp/ipad-uitest-e01`）。两条命令的形状：

```bash
xcodebuild test -project /private/tmp/ipad-uitest-e01/IPadUITestE01.xcodeproj \
  -scheme E01UITests -destination "id=3903E88D-F984-4186-860A-65D87A470EF3" \
  -derivedDataPath /private/tmp/gs-first-audit-e01-derived \
  -only-testing:E01UITests/R217E01AuditTests/testE01FileRecognitionCheckStartProgressProofreadSaveAndOpen \
  CODE_SIGNING_ALLOWED=NO
# 第二次只把 -only-testing 的方法名换成 testE01SavedScoreReopensAfterTerminate
```

## 4. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；替代后真实识别入口专项 E-01。
- **完成项**：在 M5 同一个最终包、新专用模拟器上实走「添加→识别导入→文件（系统选择器选一张真实页）→识别前检查→开始→新本地检测器进度→校对→保存→打开→终止重开」；两段 XCUITest 均通过；核对宿主写出乐谱/原谱/链接/缓存及重开后的同一性。只检查、只留证，产品源码未改。
- **新登记的问题**：0 条。D-096 在本段单页再次观察到（2 个音无指法）；D-097、D-098 保持未修。
- **下一轮计划项**：继续第一次统一审计，审替代后真实识别入口专项 **E-02（识别导入 · 相册 / 相机）**；仍按同一最终包留证据，审计阶段不修任何已登记缺陷。
