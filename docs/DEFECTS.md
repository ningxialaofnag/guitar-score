# 缺陷台账（执行期只登记，不修）

规则见 [process.md](process.md) 的「推进铁律」与「五条铁律」。

在所有阶段和全部既定功能闭环以前，发现任何 bug、缺陷、体验或性能问题：**只在这里追加一条，不改相关代码，不打断本轮计划。**

## 登记格式

| 编号 | 日期 | 来源轮次 | 所属功能 / 位置 | 现象与复现 | 证据 | 状态 |
|---|---|---|---|---|---|---|

- 编号从 `D-001` 起顺序追加，不改号、不删号。
- 状态先写 `已登记（待全部阶段闭环后统一梳理）`。
- 不在这里写修复动作，不把修复项混进当前阶段。
- R138–R155 的旧「门 D 草稿 / 观察」先分布在各自的 R*.md 与 gates/A-blockers.md；等进入集中修复阶段再统一归并，本阶段不回头重抄、不借机修。

## 已登记

| 编号 | 日期 | 来源轮次 | 所属功能 / 位置 | 现象与复现 | 证据 | 状态 |
|---|---|---|---|---|---|---|
| D-001 | 2026-12-20 | R159 | F-07 原谱阅读 · 原谱页渲染失败提示 | 把《英雄大奏鸣曲.pdf》原谱文件的内容换成非 PDF 字节（文件名、页数不变），在曲库点开该原谱：查看器白屏只显红字「原乐谱页面渲染失败：NullPointerException」，其余空白；直接把内部异常类名给用户看，没有白话原因或下一步。轻点中间可唤出顶栏「返回」回曲库；把原文件放回后再开可恢复可读。 | [R159.md](redesign/R159.md)；[截图](redesign/assets/ios-r159-13-render-failed-nullpointer.png)；`/tmp/ipad-uitest-r138/r159-c.log` 的 `R159 AP05 render-error-texts` | 已登记（待全部阶段闭环后统一梳理） |
| D-002 | 2026-12-20 | R161 | F-06 原谱管理 · 扫描确认页「移除」 | A-P04 表头写有 `单张后仍可移除`。从相册选 A、D 两张进「确认扫描页序」（共 2 张），点「第 2 页，移除」后剩 1 张：第 1 页的「移除」置灰不可点（XCUITest `isEnabled == false`），无法把最后一张也移走，只能「撤销移除」或「取消」整批。R83/R84 的既有说明为有意「至少保留一页」；与该验点不符。 | [R161.md](redesign/R161.md)；[截图](redesign/assets/ios-r161-ap04-10-single-page-remove-disabled.png)；`/tmp/ipad-uitest-r138/r161-cancel.log` | 已登记（待全部阶段闭环后统一梳理） |
| D-003 | 2026-12-20 | R162 | F-06 原谱管理 · 调序后整本书签 / 续读页迁移（`bookPageReaderMapAfterOriginalPageEdit`） | 《爱的罗曼史》三页真实原谱先经 UI 在整本第 5 / 11 页（小节 51）和第 6 / 11 页（小节 63）加书签、续读第 6 页；整理页把旧第 3 页前移两次 `[3,1,2]` 并保存。回执写「书签、阅读位置已随页序更新」，宿主却是 `GSB1` 旧 `4,5`→新 `0,7`、`GSP1` 旧 `5`→新 `0`；换序会重排小节号，不能直接比 51/63 与 86/1；用实际 11 页阅读布局与旧/新 `bookPageStartMeasures`（旧 [0,26,69]、新 [0,59,85]）按相对小节算，旧第 5 / 6 页（旧小节索引 50 / 62）应去新第 9 / 10 页（目标新小节 110 / 122），实际却落新第 8 / 1 页（画面顶部新小节 86 / 1，即旧小节 27 / 70）。迁移用的 `pageMappingLayout` 得 old/new 都是 9 页、`retained[4]=7`/`[5]=0`；实际阅读 `buildEditHost` 是 11 / 11 页。 | [R162.md](redesign/R162.md)；截图 [旧第5页](redesign/assets/ios-r162-ap06-08-book-before-seed.png)、[新第8页](redesign/assets/ios-r162-ap06-22-book-page8-content-from-migrated-bookmark.png)、[旧第6页](redesign/assets/ios-r162-ap06-10-book-second-bookmark-added.png)、[新第1页](redesign/assets/ios-r162-ap06-20-relaunch-book-migrated-position.png)、[书签板](redesign/assets/ios-r162-ap06-21-relaunch-book-bookmarks-pages1-8.png)；`/tmp/r162-map-probe.txt` | 已登记（待全部阶段闭环后统一梳理） |
| D-004 | 2026-12-20 | R162 | F-06 原谱管理 · 调序后 GSF1 指法日志迁移 | 同一份 128 小节真实三页谱调序保存后，`com.guitarscore.fingering.edit.mx-book-cae87de2864ec2ba` 仍是 `GSF1 / R n1-26-1 i`，回执只有「书签、阅读位置已随页序更新」。Score 实读：旧 `n1-26-1` 是 m27/v0 MIDI71/dur160；新同 id 已是 m27/v0 MIDI57/dur480，右手 i 的修改落到另一个音。探针 `noteIdsComplete=false`：882 音只映出 868 个，14 处为同一 onset 内和弦事件按 note_id 重排的次序交换（如 `n1-3-10` 与 `n1-3-9`），`mapBookNoteIds` 整份不采用，日志不动且回执不提醒。 | [R162.md](redesign/R162.md)；保存回执 [截图](redesign/assets/ios-r162-ap06-15-after-reorder-save-receipt.png)；`/tmp/r162-map-probe.txt` | 已登记（待全部阶段闭环后统一梳理） |
| D-005 | 2026-12-20 | R163 | F-08 识别导入 · 识别中 / 失败页顶部大标题（体验，低） | 从原谱查看器「识别」进「识别前检查」后点「开始识别」，正文写「正在识别…」而顶部大标题变成「校对乐谱」；用无谱线图片识别失败后仍是顶部「校对乐谱」+ 中央「识别失败」，重试中也一样。只有 `state is OmrUiState.QualityGate` 时标题才写「识别前检查」，其余状态一律「校对乐谱」（`ProofreadingScreen.kt:163`）；与状态不符，但不阻断识别 / 取消 / 重试。 | [R163.md](redesign/R163.md)；[运行中](redesign/assets/ios-r163-ap07-08-recognition-running-with-cancel.png)、[识别失败](redesign/assets/ios-r163-ap07-13-recognition-failed-plain-message.png)、[重试运行中](redesign/assets/ios-r163-ap07-14-retry-running-again.png) | 已登记（待全部阶段闭环后统一梳理） |
| D-006 | 2026-12-20 | R165 | F-09 校对与整本保存 · 保存失败回执 | A-P09 第 1/3 页改第 8 小节时值并逐处确认到 `14 处已确认` 后，宿主把 `Documents/Library` 设 `chmod 555`，点 `保存到乐谱` 等待 5 秒：仍在 `校对乐谱`，`尚未保存` 和 `14 处已确认` 仍在，`保存到乐谱` 仍可点、无 `保存中…`，全页没有任何 `保存失败` / `无法保存` / `重试` 字样；磁盘 `rqp-1537af91b0ff9d1b-0.musicxml`（`6d871a3d…`, 75,771 B）与整本（`3a499d07…`, 281,522 B）hash 未变。`OmrUiState.Ready.saveError` 有赋值但界面无任何引用，用户点保存像没反应、也无「可重试」回执；不关闭且状态未丢。 | [R165.md](redesign/R165.md)；[保存前](redesign/assets/ios-r165-ap09-20-before-failed-save.png)、[点保存 5 秒后无回执](redesign/assets/ios-r165-ap09-21-after-failed-save.png)；`/tmp/ipad-uitest-r138/r165-failure.log` 的 `R165F OBSERVED_VISIBLE_FAILURE_FEEDBACK=false` | 已登记（待全部阶段闭环后统一梳理） |
| D-007 | 2026-12-20 | R166 | F-09 整本合成与打开 · 加载失败原因（体验，低） | A-P10 失败分支把 `mx-book-1537af91b0ff9d1b.musicxml` 临时换成 37 B 非 MusicXML 后点 `打开曲谱`：失败卡与 `重试 / 返回曲库` 都在，但原因行直接显示 `加载失败：parse failed [invalid_format] at ?: 根元素之前出现文本`，把内部解析英文码 `parse failed` / `[invalid_format]` / `at ?:` 给用户看；恢复原字节后重试可读回 1/11，`返回曲库` 也可用。D-001 同类的用户面文案问题，不同路径。 | [R166.md](redesign/R166.md)；[失败卡](redesign/assets/ios-r166-ap10-21-book-load-failure-card.png)；`/tmp/ipad-uitest-r138/r166-failure.log` 的 `R166 FAILCARD 21 TEXT=` | 已登记（待全部阶段闭环后统一梳理） |
| D-008 | 2026-12-20 | R171 | F-01 标准乐谱底座 / F-03 整本曲目打开 · 同一 onset >6 个音 | R171 为 A-P15 的无事件页做只读 JVM 扫描，51 份 `mx-book-*.musicxml` 中 46 份可构建，另 **5 份 `buildEditHost` 抛 `IllegalArgumentException`「一个 onset 最多 6 个音（六根弦），实际 N」**：`mx-book-09569c0221dc681e`《大霍塔舞曲》实际 7、`mx-book-5be7fb80263326d2`《樱花变奏曲》12、`mx-book-aaf86b82db82efa2`《彝族舞曲》7、`mx-book-d21882ef9a71ff81`《西班牙舞曲NO5》188、`mx-book-f6e91ff66952f219`《少女的祈祷加两把吉他》7。模拟器实点《大霍塔舞曲》的指法谱卡（另有 10 页原谱卡），点开后 8 秒、28 秒都停在 `这首谱暂时打不开` / `加载失败：一个 onset 最多 6 个音（六根弦），实际 7` / `重试` / `返回曲库`，没有进读谱；其余 4 本仅来自同一只读扫描，未逐本实点。与 R112 的 7 音同时发声裁切冲突，当前真实 51 本库里仍出现。 | [R171.md](redesign/R171.md)；[点卡前](redesign/assets/ios-r171-high-before-tap.png)、[8 秒失败卡](redesign/assets/ios-r171-high-after-8s.png)、[28 秒仍失败](redesign/assets/ios-r171-high-after-28s.png)；`/tmp/ipad-uitest-r138/r171-l.log`；`/tmp/r171-blank-probe.log` | 已登记（待全部阶段闭环后统一梳理） |
