# 第一次统一审计 · 第 3 段 E-03 原谱查看器 / 曲库长按识别（2026-12-22）

计划出处：[识别替代 · 产品闭环计划](../../../REPLACEMENT-CLOSURE-PLAN.md) M5 封存后的「第一次统一审计并集中列缺陷台账」。进度记录见 [FIRST-UNIFIED-AUDIT.md](../../../FIRST-UNIFIED-AUDIT.md)。本段只审替代后真实识别入口专项 **E-03**：已导入原谱的查看器「识别」和曲库长按「识别」，是否走新本地检测器，已有缓存页是否只读回已保存稿。只检查、留证据，不改产品代码、不修缺陷、不重做准确率实验。

## 1. 环境与输入

- **被测包**：仍是 M5 封存的同一 `ios/build/GuitarScore-debug.app`（源提交 `a8c42d86`，可执行文件 122,925,664 B，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`）；同一台专用模拟器 `GuitarScore-FirstAudit`（iPad Pro 13-inch (M5) 16GB / iOS 26.5，UDID `3836F8CB-1FF4-4816-8686-8AD425552C56`）。
- **真实宿主**：本机已在跑的 `http://127.0.0.1:18788`，PID 41473；[`/v1/identity` 原文](logs/host-identity.json) 为 `copisteria/copista-28m+v12-geometry` / `v12`，source SHA-256 `9d63f206…2d243c`、weights `0d62838e…3822cd`、params `20a813f4…b329b55`、CPU。运行主链时宿主侧 `lsof` 抓到 App 进程到 `127.0.0.1:18788` 的 ESTABLISHED 连接（[记录](logs/host-tcp-established.txt)）。
- **正路输入**：M5 同款 2380×3368 真实排印页 `docs/handoff/prototype/proofreading-v1/original.png`，109,079 B，SHA-256 `89c942fd03f7ffd3…be2773`。先复制为 `Documents/R160-import-fixtures/e03-fullpage.png`，再在 App 里经系统 Files 选择器真实导入；没有直接写 `Originals`。保存后宿主原谱为 `Originals/89c942fd03f7ffd3__e03-fullpage.png`，哈希与输入逐字节相同。
- **失败分支输入**：A-P03 已真实导入的 2 页 `r160-lagrima.pdf`（441,615 B，SHA-256 `ecb663a88b1ba20a…4545442`），在曲库仍是同一张原谱，未做任何替换。

## 2. 结果

### 2.1 主链：长按未缓存页 → 新本地检测器 → 保存

- 曲库搜索并长按 `e03-fullpage` 原谱卡（`e03-fullpage, 1 页`），长按菜单有「识别 / 导出」；点「识别」进入「识别前检查」，页面判为「这张谱面看起来很清楚」，有「开始识别」。
- 点「开始识别」后顶部是「正在识别」；运行中采样到 **`新识别：本地检测器读取第 1/6 行`**，截图见 [长按未缓存页运行中](screens/e03-04-longpress-running-new-detector.png)。没有出现旧识别或失败，最终进入「校对乐谱」，左上提示「未发现谱面问题 · 2 个音无指法」。其中 **2 个音无指法** 是既有候选 D-096 的单页复现（[校对页](screens/e03-05-longpress-proofreading-ready.png)），本轮不修。
- 本页 `0 处需要确认`，所以无需逐处确认，直接看到「保存到乐谱」；点后变为「打开曲谱」，`尚未保存` 消失（[保存后](screens/e03-07-saved-open-score.png)）。宿主实际写出：
  - `Documents/Library/rqp-89c942fd03f7ffd3-0.musicxml`，34,005 B，SHA-256 `b7f6b843…d70519ec`，38 小节 / 150 个有音高音 / 1 part；
  - `Documents/Library/mx-book-89c942fd03f7ffd3.musicxml`，34,007 B，SHA-256 `b2ac0c8a…428dac7`，同 38 小节 / 150 个音；
  - `Documents/Originals/.links.tsv` 新增 `89c942fd03f7ffd3 → mx-book-89c942fd03f7ffd3`，另有 `Library/Cache/mx-book-89c942fd03f7ffd3.fingering`。
- **结果**：曲库长按未缓存真实页确实经新本地检测器走到可校对、可保存、可打开。

### 2.2 两个入口都从缓存读回已保存稿

- 保存后回曲库，点同一张原谱卡进查看器，点顶栏「识别」：没有「识别前检查」「开始识别」「正在识别」或本地检测器进度，直接进入已保存的「校对乐谱」，标题副行是 `e03-fullpage.png`（不再有「尚未保存」），按钮为「打开曲谱」。见 [查看器读回](screens/e03-08-viewer-cached-saved-proofreading.png)。
- 返回曲库，再长按同一张原谱卡点「识别」：同样不经门禁/不显示本地检测器进度，直接进入同一已保存校对页。见 [长按读回](screens/e03-09-longpress-cached-saved-proofreading.png)。
- 保存后、查看器读回后、长按读回后三张截图 **逐字节相同**，SHA-256 均为 `6069d2f60cd907dffb158c9a4598eeb0cc1ec946a2639e9f6ce24b7872e0696f`。
- 宿主 `Documents` 文件清单及逐个 SHA-256：保存后为 16 个文件（清单体 SHA-256 `6ff4f164…e8c7e4`），查看器读回后仍 16 个且清单体哈希相同，长按读回后也相同；最终仍相同。没有把已保存的 `rqp-` / 整本覆盖重写。清单见 [保存后](logs/host-state-after-save.txt)、[查看器读回后](logs/host-state-after-viewer-cached.txt)、[长按读回后](logs/host-state-after-longpress-cached.txt)。
- **结果**：原谱查看器和曲库长按两个真实入口，对已有缓存的同一页都直接读回已保存稿，不重走质量门禁或新检测器，也不改保存文件。

### 2.3 未缓存真实 2 页 PDF 从查看器进入：两页都在首系统失败（新登记 D-098 / D-097）

- 搜索 `r160-lagrima` 并打开同一张 A-P03 已导入的 `r160-lagrima, 2 页` 原谱卡；查看器先停在上次的第 2 / 2 页。顶栏点「识别」→「识别前检查」称 **「这张谱面看起来很清楚 / 可以开始识别」**（[第 2 页预检](screens/e03-11-viewer-preflight.png)）。
- 点「开始识别」→ 顶部「正在识别 · r160-lagrima.pdf · 第 2/2 页」，采样到 **`新识别：本地检测器读取第 1/4 行`**（[运行中](screens/e03-12-viewer-running-new-detector.png)）；随后变成「识别失败」。文字直接显示 `新识别在 p001-s01 行失败: 新识别：本机识别宿主返回失败（HTTP 422，INFERENCE_FAILED：检测器拒绝请求 [INFERENCE_FAILED]: detector subprocess failed (exit 1): Traceback (most recent call last): …)`，并整段显示 worker 的 Python 调用栈和本机绝对路径 `.../run_s1_local_adapter.py` 的 File/line，最后是 `ValueError: cannot find five regularly spaced staff lines; hint=20.999893, long-dark-row centers=[129.5]）。旧识别不会兜底`。见 [第 2 页失败整页](screens/e03-13-lagrima-page2-failure.png)。
- 为确认不是只坏一页，另起只读探针：重新打开该原谱，查看器点「上一页」确认到 `第 1 / 2 页`（[第 1 页原谱](screens/e03-16-lagrima-page1-viewer.png)），再走同样入口。预检同样称「这张谱面看起来很清楚」（[第 1 页预检](screens/e03-17-lagrima-page1-preflight.png)），运行中同样显示 `新识别：本地检测器读取第 1/4 行`（[第 1 页运行中](screens/e03-18-lagrima-page1-running-new-detector.png)），随后也在首系统失败：`p000-s01`，同样的 `HTTP 422 / INFERENCE_FAILED / ValueError` 和整段 traceback/本机路径（[第 1 页失败](screens/e03-19-lagrima-page1-terminal-failure.png)）。
- 失败后宿主 `Documents` 仍是 16 个文件，没有该 PDF id `ecb663a88b1ba20a` 的 `rqp-` 或 `mx-book` 文件；页面「重试 / 返回乐谱」可用，探针返回曲库无未保存稿。**这不是旧识别兜底，也不是识别成功**：新路径被真实调用，但该既有真实 2 页样本两页均出不了校对页。
- 两页失败时都把内部错误栈直接显示给用户，是本段另一个产品缺陷。预检显示「很清楚」但实际两页在首系统失败，也记录在同一条功能缺陷 D-098 内，不另拆第三条。

### 2.4 试跑与脚本适配（不计为产品缺陷）

- 最初用 A-P03 栅格出的 595×842、154,170 B `r160-notenbild.png` 走长按识别：预检就明确警告「这张照片可能不够清楚 / 没有找到五线谱」，选择仍开始后新识别以「页面像素过低，无法按 600dpi 等价尺度切行」结束。预检已提示低分辨风险，这是夹具分辨率边界，不作为产品缺陷；随后改用 M5 同款 2380×3368 高分辨率真实页。上面的主链通过及 D-097/D-098 均来自改用高分辨率页后的运行。
- 试跑中保存后搜索 `e03-fullpage` 会同时列出「e03-fullpage, 未知作曲家」的生成指谱卡和「e03-fullpage, 1 页」的原谱卡；临时测试首版点了前者导致找不到「原谱页面」，改为只选带页数的原谱卡后缓存路径通过。这是临时测试定位器修正，不是产品缺陷；产品断言未改，产品源码未改。

## 3. 计数与边界

- **主链脚本** `R216E03AuditTests.testE03ViewerAndLongPressUseNewDetectorAndReadBackSavedDraft`：xcodebuild 在 **99.123 秒**后以测试失败退出；失败点是产品 E-03 的未缓存 `r160-lagrima` 页 2 识别失败，不是脚本卡住。前 3 个里程碑（长按未缓存 → 检测 → 保存、查看器读缓存、长按读缓存）都已完成并留下标记。
- **第 1 页只读探针** `testE03ProbeLagrimaPage1Outcome`：**39.640 秒**，探针本身只断言页面到终态并记录终态，xcodebuild `TEST SUCCEEDED`；记录的**产品结果**是 `failure`（第 1 页亦失败）。不能把探针通过说成识别通过。
- 17 张截图、14 个不同 SHA-256。新登记产品缺陷 **2 条**：D-097（失败页露出内部异常栈/本机绝对路径）、D-098（真实 2 页 `r160-lagrima.pdf` 新识别两页均失败，与历史 D-050 同类）。既有 D-096 单页「2 个音无指法」复现，不新增编号。
- 完整机器记录见 [summary.json](summary.json)；主链日志 [e03-main-attempt.log](logs/e03-main-attempt.log)、第 1 页探针日志 [e03-page1-probe.log](logs/e03-page1-probe.log)；宿主观测见 `logs/host-state-*.txt` 与 `logs/host-tcp-established.txt`。

复现命令形态（临时工程 `/private/tmp/ipad-uitest-e03`，不在仓库）：

```bash
xcodebuild test -project /private/tmp/ipad-uitest-e03/IPadUITestE03.xcodeproj \
  -scheme E03UITests -destination "id=3836F8CB-1FF4-4816-8686-8AD425552C56" \
  -derivedDataPath /private/tmp/gs-first-audit-e03-derived \
  -only-testing:E03UITests/R216E03AuditTests/testE03ViewerAndLongPressUseNewDetectorAndReadBackSavedDraft \
  CODE_SIGNING_ALLOWED=NO
```

第 1 页探针把方法换为 `testE03ProbeLagrimaPage1Outcome`。脚本只用 `--skip-guide` 正常启动；没有传任何识别/保存专用参数，没有改产品代码或修复缺陷。

## 4. 本轮收尾

- **计划出处**：`REPLACEMENT-CLOSURE-PLAN.md` 的「第一次统一审计并集中列缺陷台账」；替代后真实识别入口专项 E-03。
- **完成项**：实走曲库长按未缓存真实页 → 新本地检测器（界面显示、宿主连接、落盘产物）→ 校对 → 保存；实走查看器/长按两个入口对缓存页直接读回且文件与截图均不变；实走查看器未缓存 `r160-lagrima.pdf` 两页并取证失败与错误文案。只检查、只登记，产品源码未改；原有 D-096 单页复现保留，新登记 D-097、D-098。
- **新登记的问题**：2 条：D-097、D-098。
- **下一轮计划项**：继续第一次统一审计，审替代后真实识别入口专项 E-01（从添加 → 识别导入 → 文件选一张真实页 → 检查 → 开始 → 进度 → 校对 → 保存 → 重开），按同一最终包留证据；审计阶段不修 D-097 / D-098。
