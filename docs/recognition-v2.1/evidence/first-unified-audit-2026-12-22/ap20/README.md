# 第一次统一审计 · 第 23 段 A-P20 曲库管理、导出、备份恢复、删除（2026-12-23）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。本段只审主路径 **A-P20「曲库管理、导出、备份恢复、删除」**：搜索 / 三筛选 / 三排序 / 网格与列表 / 最近打开、两类名称信息与恢复、MusicXML 与原谱 PDF 的导出取消/保存/同名替换、两种删除说明及真删清理、书签+批注种子后整库备份的取消/保存、清装后有效/坏/部分坏/合并恢复。**只检查、留证据、登记缺陷，未改产品源码、模型、阈值或旧期望。**

**结论：除冷启动库读取的短暂空态外，导出、删除、备份恢复、部分坏项、合并恢复和全部宿主对账均通过；但本轮新登记 D-104（中，未修）：同一最终包、51 本真实基线的曲库冷启动先显示「还没有指法谱」空态，实测前台后 5.775 秒仍空、6.313 秒才自动出现谱卡，并导致原样 A/B 两条 XCUITest 三次失败。故本段记「部分通过」，不把其余路径通过当作整段通过。**

## 1. 环境、输入与脚本

- **被测包**：M5 封存同一 `ios/build/GuitarScore-debug.app`（`0.2.0 (20261219)`，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）。安装后的可执行文件哈希同；未重构建、未改产品。
- **设备**：新建专用模拟器 `GuitarScore-FirstAudit-AP20`（iPad Pro 13-inch (M5) 16GB / iPadOS 26.5 (23F77)，UDID `8DDAC5D8-91DE-4AB1-9239-31A512450556`，竖屏浅色）。见 [device-and-app.txt](artifacts/device-and-app.txt)。
- **起点**：从只读 51 本真实基线 `/private/tmp/r202-start` 硬恢复。基线 `Documents` **364 文件 = 51 原谱 PDF + 51 整本稿 + 219 校对页 + 219 条链接记录 + 309 Library 文件**；偏好 plist 1,414 B，SHA-256 `31aca3f70e26d94308304e2d0b5ff4d425da91e7e82eae7d2e15f73d8c7e1e49`。见 [baseline-and-seed.txt](artifacts/baseline-and-seed.txt)、[首轮恢复](artifacts/reset-first.txt)。
- **脚本来源与唯一适配**：复用 R204 的三份 A-P20 XCUITest，机械改名 `R204→AP20`、`r204→ap20` 的类名、打印与截图前缀；当前最终包把曲库搜索框暴露为 `textViews`，沿用 AP19 已验证的 `textViews` 聚焦方式，点按后确认键盘出现再输入原搜索文本。该适配在首次运行前完成，不改产品、断言、输入或期望；见 [adaptation-diff.txt](test/adaptation-diff.txt) 与 [三份测试原件](test/)。
- **编排**：a、b 各自从基线开始；c→d→e→f 从同一起点连续走（e→f 是删指法谱后真删原谱）；g→h→i 连续走（真实 UI 种子书签/朱红粗笔后备份、再单独取消）；j 清装空库；k→l→m 清装后恢复有效整库并继续；n 清装后部分坏备份；o 清装→有效恢复→本机加第 6 页书签→再恢复同一备份。源见 [run-main.sh](test/run-main.sh)、[reset_seed.sh](test/reset_seed.sh)。

## 2. 结果总览

- **原样 15 例**：**C–O 共 13 例全部通过（669.096 秒）**；**原样 A、B 失败**。A 第一次 **136.371 秒**失败，重置后再跑 **139.082 秒**同一处失败；B **119.838 秒**失败。三次都在重开后约 3 秒的冷启动空态读不到谱卡（见 §5）。A 在自定义加载状态里留存的重开截图同样拍到「还没有指法谱」。
- **补充取证（不是原样通过）**：D-104 诊断 `testAP20D104_ListColdStartTransientEmpty` **40.502 秒，0 失败**；再把 `relaunch` helper 的 `settle(2)` 后只加一行 `firstTitleCard.waitForExistence(timeout:30)`，其余步骤/断言不变，A **218.792 秒**、B **276.500 秒**，均 0 失败，分别完成 17、20 张截图。补丁见 [supplemental-waited.diff](test/supplemental-waited.diff)，仅证明等待冷启动加载完成后业务链正常。
- **N 的强自证复跑**：首次用既有旧夹具 39.264 秒通过；随后以**本轮 h 导出**的 606 条备份为源克隆 `ap20-partial-from-round.gsbk`，与源只有第 289 行（《爱的罗曼史.pdf》零基第 1 页 = 第 2 页）不同，将该记录载荷换成 `not musicxml`，清装后 **40.734 秒、0 失败**；回执仍 218 页并逐条点名该页与原因，宿主 323 文件 / 51 原谱 / 269 Library / 218 页稿。见 [本轮克隆校验](artifacts/n-round-clone-verification.txt)、[复跑日志](logs/ap20-n-round-clone.log)。旧夹具日志保留为 [ap20-n-r176-fixture.log](logs/ap20-n-r176-fixture.log)。

| 例 | 覆盖 | 原样结果 | 实测秒 |
|---|---|---|---:|
| A | 搜索/清除/无结果、三筛选、三排序、双视图、最近打开 | **失败两次（D-104）**；等待补充复走通过 218.792 秒 | 136.371 / 139.082 |
| B | 指法谱/原谱信息、空名/取消、改名、作曲家重排、恢复、重开 | **失败一次（D-104）**；等待补充复走通过 276.500 秒 | 119.838 |
| C | MusicXML 导出面板取消/保存/同名替换 | 通过 | 53.980 |
| D | 原谱 PDF 导出面板取消/保存/同名替换 | 通过 | 47.536 |
| E | 两种删除说明与取消；真删指法谱并清关联 | 通过 | 54.471 |
| F | 再删原谱、清页稿/链接、重开无幽灵 | 通过 | 45.118 |
| G | 真实 UI 第 5/11 页书签 + 朱红粗一笔 | 通过 | 39.713 |
| H | 整库备份取消 → 保存；新 51 本整库 | 通过 | 56.754 |
| I | 移走后单独取消不产生新文件 | 通过 | 30.631 |
| J | 清装空库：选择器取消、18 B 坏备份拒绝 | 通过 | 41.895 |
| K | 清装空库恢复本轮有效整库，回曲库两卡 | 通过 | 50.387 |
| L | 恢复后读谱第 5/11 页、书签、批注、GSF1 | 通过 | 51.224 |
| M | 恢复后原谱第 1/3 页直接读回 14 处保存稿 | 通过 | 27.935 |
| N | 本轮克隆部分坏备份 → 218 页 + 点名第 2 页 | 通过 | 40.734（旧夹具 39.264） |
| O | 合并恢复保留本机新增第 6 页书签 | 通过 | 130.188 |

- 原样通过 13 例连续执行合计 **669.096 秒**；另有失败三次共 **395.291 秒**、等待补充两例 **495.292 秒**、诊断 **40.502 秒**、N 本轮克隆复跑 **40.734 秒**。全部实际 XCTest 运行合计 **1,640.915 秒**。逐例与截图见 [summary.json](summary.json)。
- **截图**：本轮共留存 **114 张 PNG（105 个不同 SHA-256），全部 2064×2752**：原样 C–O 51、原样 A 失败路径 12、原样 B 失败路径 9、等待补充 37、D-104 诊断 3、手工现场 2。原样 A–B 的 21 张在 `screens/failure-a/`、`screens/failure-b/`，补充在 `screens/supplemental/`；完整散列见 [summary.json](summary.json) 与 [SHA256SUMS](SHA256SUMS)。

## 3. 曲库管理（A/B 及补充）

- **已实际走到的原样片段**：a 初始标题排序/网格/全部已选，搜索 `罗曼` 同时命中两类卡，清空回 51 本；`zzzz` 显示 `没有找到「zzzz」`；原谱/指法谱筛选只留对应类型；排序菜单 `标题/最近打开/作曲家` 三档、选作曲家后杀重开仍作曲家（重开截图见 D-104 空态）；切列表后行宽 960 pt >500，网格卡宽 <500；b 指法谱信息预填 `爱的罗曼史 / 未知作曲家`、取消不改、清空曲名被 `请填写曲名` 拦，改 `爱的罗曼史（改） / 泰雷加` 保存回执并可在新值搜索命中；作曲家排序下改名卡 frame `(28.0, 201.5, 315.0, 483.0)` 在标题首卡 `(359.0, 201.5, 314.5, 482.5)` 前，重开后业务断言在等待补充里通过。截图见 `screens/failure-a/`、`screens/failure-b/`。
- **等待补充复走的其余片段**：A 在重开列表加载完成后回网格并杀重开仍网格；打开《爱的罗曼史》再返回按最近打开，目标卡在标题首卡前，杀重开同序（排序菜单回标题）。B 在作曲家排序跨重开通过后恢复原信息、回执 `已恢复原曲名和作曲家`、旧名消失并重开保持；原谱 `原谱信息…` 空名被拦、改 `我的罗曼史原谱`、重开保留、输入临时后缀后取消不改、改回 `爱的罗曼史` 并重开保持。补充截图 37 张见 [supplemental](screens/supplemental/)。两例原失败基线留不动，补充只作业务剩余路径证据。

## 4. 导出、删除与整库备份（C–O）

### 4.1 导出与删除

- **MusicXML C（53.980 秒）**：指法谱长按有 `导出`；系统保存面板建议名 `爱的罗曼史`；首次取消回库无 `已导出` 回执且删除状态栏后与起点 **0 像素差 / 整屏同字节**；保存回执 `已导出 爱的罗曼史.musicxml；可在「文件」App 里查看。`；第三次同名保存走系统 `替换`，根目录只留一份。宿主实读 [爱的罗曼史.musicxml](artifacts/爱的罗曼史.musicxml) **441,660 B / SHA-256 `f09e83bad87580f2e8813a4ddd65c260711a1bdd19a8f588646012cdcf64eec3`**，`xmllint --noout` 合法：**128 小节、882 个 `<note>`、798 组 `<string>/<fret>`、786 个 `<pluck>`**。
- **PDF D（47.536 秒）**：原谱菜单只有 `原谱信息…` + `导出`；取消无回执且去顶部 80 px 0 像素差；保存回执 `已导出 爱的罗曼史.pdf；可在「文件」App 里查看。`，再保存替换后根目录只留一份。宿主实读 [爱的罗曼史.pdf](artifacts/爱的罗曼史.pdf) **1,577,894 B / SHA-256 `cae87de2864ec2bace1fdb85475dbb27ef35db1d34da4043b6748805c48f1ef3`**，与基线 `Originals/cae87de2864ec2ba__爱的罗曼史.pdf` `cmp` 逐字节同。证据截图：`screens/ap20-p20c-*`、`ap20-p20d-*`。
- **E（54.471 秒）/ F（45.118 秒）**：指法谱确认 `删除这首指法谱？` / `及其批注` / `原谱不受影响`；原谱确认 `删除这份原谱？` / `它与指法谱的链接` / `识别进度与暂存结果也会清除` / `已生成的指法谱保留`；两次取消后 `e-04` 与 `e-01` 整屏同字节。真删指法谱后原谱仍在，杀重开只剩原谱；宿主 **364→361 文件**，恰少 `Library/mx-book-cae87de2864ec2ba.musicxml`、`Library/Cache/mx-book-cae87de2864ec2ba.fingering`、`AudioTracks/bXgtYm9vay1jYWU4N2RlMjg2NGVjMmJh.audio`，`.links.tsv` 相应变化；偏好清 `com.guitarscore.fingering.edit.mx-book-cae87de2864ec2ba`，`reader.positions` / `metronome.scores` / `reader.audioTracks` 清目标，`library.recent` 只留原谱。再删原谱得搜索空态 `没有找到「爱的罗曼史」`，杀重开仍无幽灵、`f-01=f-02` 同字节；宿主 **357 文件 / 50 原谱 / 304 Library**，较基线恰少 **7 文件**（上面 3 个 + 原谱 PDF + 三份 `rqp-cae87de2864ec2ba-{0,1,2}.musicxml`），`.links.tsv` 无目标，`GSR1/GSP1/GSMS1` 空、GSF1 目标键无。差异与偏好见 [删除指法谱后](artifacts/diff-after-delete-score.txt)、[删除原谱后](artifacts/diff-after-delete-original.txt)、`artifacts/preferences-after-{e,f}.plist`。

### 4.2 备份、清装恢复、部分坏项与合并

- **G（39.713 秒）**：从 51 本基线的《爱的罗曼史》第 5 / 11 页起，真实 UI 加书签得 `已加入书签：第 5 页`，批注选 `墨色 朱红` / `笔粗 粗` 真落一笔后完成；`Documents` 365（多 1 个批注库），偏好 `annotation.ink=red`、`annotation.penWidth=bold`、`GSB1` 该整本含页索引 4（第 5 页）。该首屏同时见既有 **D-096** `9 个音暂时排不出指法，其余音已生成六线谱`（[截图](screens/ap20-p20g-01-reader-before-seed.png)），未修、非本轮新号。
- **H（56.754 秒）**：设置 → 导出备份：系统保存面板建议名 `guitar-score-backup`；先取消得 `备份已取消`，再保存回执 `备份已保存：51 首乐谱、51 份原谱、1 段伴奏、1 份指法修改、219 页校对保存稿`。宿主实物 `guitar-score-backup.gsbk` **222,358,259 B / SHA-256 `b391dad0…34c6a2`**，`GSBK1` 后 **606 条记录**（`SCORE 51 / ORIGINAL 51 / PROOFREADPAGE 219 / LINK 219 / POSITION 1 / ORIGPOSITION 51 / PREF 8 / SETTINGS 1 / ANNOTATION 1 / BOOKMARK 1 / FINGERING 1 / METROSCORE 1 / AUDIO 1`）。该种子批注载荷使整库大小/散列与旧 R204 不同，不是复用旧备份。见 [本轮宿主核对](logs/backup-check-after-k.log)。
- **I（30.631 秒）**：移走 h 的备份后，在种子库上只打开导出并取消：面板关闭、得 `备份已取消`，`Documents` 仍 365 / 51 / 309、偏好仍 `6f70d587…91c5`，不产生新文件（`h-04=i-01` 同字节）。
- **J（41.895 秒）**：清装空库 → 恢复选择器取消得 `未选择备份文件`；再选 18 B `ap20-invalid.gsbk` 得白话 `这个文件不是有效的备份。`；回库仍空、普通重开仍空、宿主 0 文件。证据 `screens/ap20-p20j-*`。
- **K（50.387 秒）**：清装空库经系统文件选择器选本轮备份，回执逐项对齐：`已恢复备份：51 首乐谱、51 份原谱、1 份批注、1 个书签、52 个阅读位置、15 项设置、1 份指法修改、1 段伴奏、1 首的节拍器设置、219 页校对保存稿`；回曲库指法谱/原谱两卡齐全。宿主 **324 文件 / 51 原谱 / 270 Library**，立即逐字节对账：`PROOFREADPAGE` **219/219** 与 `Documents/Library/rqp-*.musicxml` 相同（载荷 **21,847,920 B，mismatch 0**），`SCORE` **51/51**、`ORIGINAL` **51/51** 也全部相同；旧 D-009 两页仍 `rqp-b15f712395e99ca5-4.musicxml` 68,908 B `b7610295…ff52f5` 与 `rqp-d21882ef9a71ff81-0.musicxml` 246,023 B `be003851…ed2ce25`。见 [backup-verification](logs/backup-check-after-k.log)。
- **L（51.224 秒）**：恢复后的《爱的罗曼史》直接是 `第 5 / 11 页`；`页码与书签` 有 `移除第 5 页书签`；批注页 `清除本页` 可点（一笔朱红）；工具→指法编辑显示 `已保存 2 处修改`。`l-01` 与种子 `g-04` 去顶部 80 px 后 **0 / 5,515,008 像素差**（仅状态栏时间差）；见 [summary.json](summary.json) 中 `visualDiff` 项。
- **M（27.935 秒）**：恢复后打开原谱 `第 1 / 3 页`，点 `识别` 直接进入已保存第 1 页校对（`14 处需要确认`，无 `识别前检查`，不重跑识别）。证据 `screens/ap20-p20m-*`。
- **N（本轮克隆 40.734 秒）**：清装空库选**本轮导出**的克隆部分坏备份（只改《爱的罗曼史.pdf》第 2 页校对稿为 `not musicxml`）：回执 `已恢复备份：51 首乐谱、51 份原谱、…、218 页校对保存稿；有 1 项内容未能恢复：● 原谱「爱的罗曼史.pdf」第 2 页的校对保存稿未能恢复：格式损坏或写入失败`。宿主 **323 文件 / 51 原谱 / 269 Library / 218 页稿**。见 [复跑日志](logs/ap20-n-round-clone.log)、[宿主核对](artifacts/n-round-clone-verification.txt)、[截图](screens/ap20-p20n-01-partial-restore-receipt.png)。
- **O（130.188 秒）**：清装→有效恢复→读谱到第 6 / 11 页加第 6 页书签→再恢复同一份只带第 5 页书签的备份；回第 5 / 11 页，页码与书签面板同时可移除第 5、6 页书签。宿主 `GSB1` 该整本为 `4,5`、`GSP1` 为 `4`，本机新增第 6 页未被旧备份删；见 `screens/ap20-p20o-*`、[偏好](artifacts/preferences-after-o.plist)。

## 5. 新登记 D-104（中，未修）：曲库冷启动先显示误导性空态约 6 秒

- **原样失败**：A `testAP20P20a_SearchFilterSortViewRecent` 在切到列表、杀进程重开并等 `显示方式（当前：列表）` 与 settle(2) 后，首次读首卡 frame 失败；**第一次 136.371 秒、重置后第二次 139.082 秒，同一处**。B `testAP20P20b_ScoreInfoRenameComposerSortResetAndOriginalRename` 在改名并切作曲家排序、杀进程重开后，等排序按钮与 settle(2) 后读改名卡 frame 失败，**119.838 秒**。失败现场无障碍层级（[A 第 2 次](artifacts/d104/fail2-empty-state-hierarchy.txt)、[B](artifacts/d104/fail-b-empty-state-hierarchy.txt)）都只有顶栏/筛选/排序/显示方式，正文为 `StaticText '还没有指法谱。点右上角「＋ 添加」扫描或导入一份乐谱。'`，无任何谱卡。原 A 第 1 次重开保存的 [网格截图](screens/ap20-d104-after-relaunch-empty-state-grid.png) 同样拍到空态；失败后稍晚手工 [截图](screens/ap20-d104-after-failure-late-loaded.png) 已自动成为完整列表。见 [观察记录](artifacts/d104/d104-observation.txt)。
- **补充测量**：专用诊断在 51 本基线、view=list 下切列表后杀重开。`app.launch()` 到 runningForeground **1.814 秒**；从 foreground 起每约 0.22 秒读无障碍树：**0.000–5.775 秒** 均 `card=0, empty_hint=1`（[空态截图](screens/ap20-d104-02-cold-start-empty-visible.png)）；**6.002 秒** `empty_hint=0`；**6.313 秒** `card=1`（[列表自动出现](screens/ap20-d104-03-list-loaded-after-wait.png)）。本次从 launch 到首卡存在 **8.127 秒**；期间无人操作，`Documents` 仍 364 文件，偏好 `view=list`。诊断 40.502 秒、0 失败，日志 [ap20-diag.log](logs/ap20-diag.log)。
- **影响**：用户冷启动曲库（网格或列表都见）先看到“没有曲谱，请添加”的错误空态约 6 秒，容易误以为数据丢失；随后自动加载，无数据丢失。A/B 原样断言不通过；仅把重开后的等待延长到 30 秒，A/B 分别 218.792 / 276.500 秒完成全部业务断言，说明业务动作本身正常。**新登记 D-104（中，未修）**，未改任何代码。
- **只读代码定位**：`App.kt:635-636` 将 `userEntries`/`originalEntries` 初始化为 `emptyList()`；`App.kt:1710` 起 `LaunchedEffect(Unit)` 异步 `library.entries()` 后 `originalLibrary.entries()`；`LibraryHome.kt:372-380` 在 `visibleEntries` 为空时直接显示 `还没有指法谱…`，没有“正在加载”态。这里是只读取证，不在此阶段定根因或修。

## 6. 最终恢复与边界

- 最终再次硬恢复后：`Documents` 对 `/private/tmp/r202-start` `diff -qr` **0 行**，**364 文件 / 51 原谱 / 219 页稿 / 51 整本 / 309 Library**；偏好 SHA-256 回 `31aca3f7…e1e49`；目录权限 755；App 可执行文件仍 `789b37bb…40668f`；Files 提供者根与 `.Trash` 均 0 残留。见 [final-verification.log](logs/final-verification.log)、[reset-final.txt](artifacts/reset-final.txt)。
- **边界**：只在浅色竖屏 iPad Pro 13-inch (M5) 模拟器、同一 M5 debug 包、51 本真实基线上审；未在真机验证。本段不验证识别准确率/速度、不宣称两大硬指标。D-096 在 G 读谱再现未修；D-097–D-103 本段未重测，保持未修。未改产品源码、模型、阈值或旧期望，未新增功能。

## 7. 复现

- 临时工程 `/private/tmp/ipad-uitest-ap20`（源已归档到 [test/](test/)），设备 `/private/tmp/ap20-udid`、容器 `/private/tmp/ap20-container.txt`、基线 `/private/tmp/r202-start`、Files 路径 `/private/tmp/ap20-provider.txt`。
- 建包：`xcodegen generate`；`xcodebuild build-for-testing -project IPadUITestAP20.xcodeproj -scheme AP20UITests -destination "id=8DDAC5D8-91DE-4AB1-9239-31A512450556" -derivedDataPath /private/tmp/gs-first-audit-ap20-derived CODE_SIGNING_ALLOWED=NO`；测试 `xcodebuild test-without-building … -only-testing:AP20UITests/…`；结果导出 `xcrun xcresulttool export attachments --path result-ap20-<tag>.xcresult --output-path attachments-<tag>`。
- 原样主脚本见 [run-main.sh](test/run-main.sh)，补充等待与诊断脚本见 [run-supplement.sh](test/run-supplement.sh)，宿主对账脚本 [check-backup.py](test/check-backup.py) 与 [clean-files.py](test/clean-files.py)。

## 8. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；主路径 **A-P20「曲库管理、导出、备份恢复、删除」**。
- **完成项**：M5 同一最终包、全新 AP20 模拟器、51 本基线。原样 15 例中 **C–O 13 例通过**；新登记 D-104 导致 A/B 原样三次失败。导出 MusicXML/PDF、两种真删及 7 文件清理、整库备份 606 条、有效恢复 219/219 页稿与 51+51 逐字节对账、合并书签 `GSB1 4,5` 均实测通过。D-104 诊断、等待复走与 N 本轮克隆复跑完成。最终基线全恢复、产品源码 0 改动。
- **新登记的问题**：**D-104（中，未修）**：曲库冷启动约 6 秒先显示“还没有指法谱”错误空态，实测前台后 5.775 秒仍空、6.313 秒首卡出现；原样 A 136.371/139.082 秒、B 119.838 秒失败。既有 D-096 在 G 读谱画面再现，未修；D-097–D-103 未重测保持未修。
- **下一轮计划项**：继续第一次统一审计最后一项 **E-05「替换干净」**（生产入口只走新运行时、无旧识别调用/配置入口/兜底、源码/包内可见提示，必要时用本轮真实入口观察），仍只检查、留证据、登记缺陷，不修已登记缺陷。
