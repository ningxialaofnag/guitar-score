# 识别替代 · M5 整体验收并封存（2026-12-22）

计划出处：[REPLACEMENT-CLOSURE-PLAN.md](../../REPLACEMENT-CLOSURE-PLAN.md) M5「整体验收并封存」。

本轮只做最终验收与封存：把 M4 已构建好的同一个 `GuitarScore-debug.app` 装进一台全新的专用 iPad 模拟器，用真实排印页重新走通单页和整本，保存输入、界面状态、产物与哈希。没有改产品代码、识别方法、模型、阈值或真值；没有重跑准确率实验，也没有在 M5 关闭前开始统一审计。

## 1. 最终包、环境与输入

- **最终包（本轮不重构建）**：`ios/build/GuitarScore-debug.app`，由 M4 记录 `OMR_TEST_PAGE=<仓库>/docs/handoff/prototype/proofreading-v1/original.png bash ios/build_app.sh` 构建，源提交 `a8c42d86`（完整 `a8c42d864cc60245f646d8a7535b6906df85548b`）。可执行文件 **122,925,664 字节**，SHA-256 `789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f`；单页和整本安装后均重新核过同一可执行文件哈希。
- **设备**：新建专用 `GuitarScore-M5-Acceptance`，iPad Pro 13-inch (M5) 16GB，iOS 26.5（`com.apple.CoreSimulator.SimRuntime.iOS-26-5`），UDID `9E776C2B-D15D-4856-BFC5-7762165D4048`；竖屏浅色。原有个人模拟器及其曲库没有被用于本轮验收。
- **清装**：先装最终包、空容器走单页；随后 `simctl uninstall` 再 `simctl install` 同一个最终包，新容器只放整本输入，不保留单页产物、缓存或偏好。
- **真实宿主**：`tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli local-host --lock tools/local-pitch-detector/lock.json --worker /Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python --worker-arg <仓库>/tools/local-pitch-detector/worker.py --port 18788`。宿主身份 `local-recognition-host/1.0`；检测器 `copisteria/copista-28m+v12-geometry` / `v12`，`source_sha256=9d63f206…2d243c`，`weights_sha256=0d62838e…3822cd`，`params_hash=20a813f4…b329b55`，CPU；原文见 [host/host-identity.json](host/host-identity.json)、[host/host-start.json](host/host-start.json)，stderr 为空。当前系统仍依赖本机 Python/PyTorch/OpenCV 宿主，不是端内自带识别器声明。
- **单页输入**：真实排印页 [original.png](../../../../docs/handoff/prototype/proofreading-v1/original.png)，2380×3368，SHA-256 `89c942fd03f7ffd3b0830f42a7821be06722e8174608b98f3007715cebeb2773`；实测随包 `TestPages/omr-page.png` 与源页逐字节同哈希。本轮走的是 App 的 `--skip-guide --omr-demo --omr-preview --omr-preview-auto --omr-save-auto` 既有验收入口，入口内部调用产品同一条识别/保存路径。
- **整本输入**：与 M3 同一份 **3 页 PDF** [input/three-pages-omr-page.pdf](whole-book/input/three-pages-omr-page.pdf)，1,185,621 字节，SHA-256 `5ad764182df7319724df1be8348b0ca0bdbae4142227e9e8247b45cbc528ed0e`，内部三页均为上面同一张真实印刷页（每页 2380px 口径）。这是多页接线/持久化验收样本，**不是三张不同曲目/难度页，也不是准确率样本**；[input/source-page.sha256](whole-book/input/source-page.sha256) 保留源页哈希。
- 与 M2/M3 相同，模拟器无触摸注入，本轮用仓库已有隐藏验收启动参数，但每个参数都调用产品同一函数或同一入口；产品界面没有新增入口。步骤和原命令见各目录 `launch*.txt`、`reopen-*.txt`、`edit-*.txt`、`fingering-edit-launch.txt`。

## 2. 单页端到端实跑（`single-page/`）

清装后，App 经本地宿主调用已验证本地检测器，自动走完识别并保存；然后终止进程、用新进程重开读谱和指法编辑：

| 顺序 | 界面状态（2064×2752 截图） | 观察 |
|---|---|---|
| 1 | [01-single-local-detector-line1of6.png](single-page/01-single-local-detector-line1of6.png) | 校对前页显示「新识别：本地检测器读取第 1/6 行」，不是旧 LLM 识别。 |
| 2 | [02-single-recognition-finished-6lines-150notes.png](single-page/02-single-recognition-finished-6lines-150notes.png) | 显示「新识别完成：6 行 / 150 个音」，随后进入校对乐谱。 |
| 3 | [03-single-proofreading-saved.png](single-page/03-single-proofreading-saved.png) | 校对页已有五线谱和生成六线谱，顶部按钮为「打开曲谱」，表明已走保存；顶部已有已知候选提示「2 个音无指法」。 |
| 4 | [04-single-reopen-reader.png](single-page/04-single-reopen-reader.png) | 终止后新进程 `--open mx-9d759b74b86111b742a56ade0b2247b0` 重开：曲谱仍在，可看五线谱与生成的六线谱。 |
| 5 | [05-single-reopen-fingering-edit.png](single-page/05-single-reopen-fingering-edit.png) | 新进程 `--open … --edit` 进入指法编辑页，可见左手①②③④、右手 p/i/m/a；底部显示第 1/2 页、第 1 小节、第 1 个音 E5、1 弦 12 品、左手②、第 11 把位、右手 a。 |

从模拟器容器实际取回的产物：

| 产物 | 大小 | SHA-256 / 结构 |
|---|---:|---|
| [single-page/saved-score.musicxml](single-page/saved-score.musicxml) | 34,014 B | `e57af1db664c52238782619f765ef018daa2a45957bdbce1180956062ba251e1`；38 小节、150 个有音高音符、2 个休止占位 |
| [single-page/saved-original.png](single-page/saved-original.png) | 109,079 B | `89c942fd…be2773`，与输入逐字节相同 |
| [single-page/original-links.tsv](single-page/original-links.tsv) | 58 B | `89c942fd03f7ffd3 → mx-9d759b74b86111b742a56ade0b2247b0` |

**单页结论**：最终包上从新识别起，能看到结果、能保存、终止重开后仍在、能进看谱与指法编辑。D-096 的 2 个无指法音仍在提示中（已有候选，不阻断本出口，未修）。

## 3. 整本端到端实跑（`whole-book/`）

清装后新容器只放 3 页 PDF（原谱 id `5ad764182df73197`），启动 `--skip-guide --recognize-originals`，App 实际排入 3 项走新识别队列：

| 顺序 | 界面状态（2064×2752 截图） | 观察 |
|---|---|---|
| 1 | [01-whole-book-queue-page1-first-stage.png](whole-book/01-whole-book-queue-page1-first-stage.png) | 等待 2 页、识别中 1 页；第 1/3 页显示新识别前置阶段，第 2/3 页排队。 |
| 2 | [02-whole-book-page1-done-page2-2of6.png](whole-book/02-whole-book-page1-done-page2-2of6.png) | 第 1 页已识别；第 2/3 页显示「新识别：本地检测器读取第 2/6 行 · 43%」；第 3 页排队。 |
| 3 | [03-whole-book-two-done-page3-5of6.png](whole-book/03-whole-book-two-done-page3-5of6.png) | 第 1、2 页已识别；第 3/3 页显示「新识别：本地检测器读取第 5/6 行 · 78%」。 |
| 4 | [04-whole-book-merged-queue.png](whole-book/04-whole-book-merged-queue.png) | 「已完成 3 页」，三行均「已生成指法谱 / 已并入整本指法谱」，并提示「这本 3 页已合成一份整本指法谱，可在曲库中打开」。 |
| 5 | [05-whole-book-reopen-reader.png](whole-book/05-whole-book-reopen-reader.png) | 终止后新进程 `--open mx-book-5ad764182df73197 --page 1` 打开合成整本的真实看谱页：从第 21 小节起的五线谱与六线谱可读。 |
| 6 | [06-whole-book-reopen-proofreading-page2.png](whole-book/06-whole-book-reopen-proofreading-page2.png) | 新进程 `--proofread-page 1` 从磁盘页缓存读回第 2/3 页校对页，原图对照与六线谱都在。 |
| 7 | [07-whole-book-proofreading-edit-saved.png](whole-book/07-whole-book-proofreading-edit-saved.png) | 从缓存页执行一次确定性改音并走同一保存：顶栏变「打开曲谱」，该页首音品位 12→13、把位 XI→XII。 |
| 8 | [08-whole-book-reopen-after-edit-measure39.png](whole-book/08-whole-book-reopen-after-edit-measure39.png) | 终止并新进程打开含已改整本第 39 小节的看谱页：首音六线谱为 13 品，说明改音已随整本持久化。 |
| 9 | [09-whole-book-reopen-proofreading-after-edit.png](whole-book/09-whole-book-reopen-proofreading-after-edit.png) | 再次新进程 `--proofread-page 1`：从磁盘读回的校对页仍是改后 13 品位、XII 把位。 |
| 10 | [10-whole-book-fingering-edit.png](whole-book/10-whole-book-fingering-edit.png) | 新进程 `--open mx-book-5ad764182df73197 --edit` 进入整本指法编辑：第 3/6 页、第 39 小节、第 149 个音 F5、1 弦 13 品、左手②、第 12 把位、右手 a；可见五线谱上的左右手指法标注。 |

### 3.1 逐页与整本产物

| 产物 | 字节 / SHA-256 | 结构 |
|---|---|---|
| [page-caches/rqp-…-0.musicxml](whole-book/page-caches/rqp-5ad764182df73197-0.musicxml) | 34,013 / `6c6b529ca18e8e11e9a71891619b6f9b913db3caf3cd2f000211dac4141728e4` | 38 小节、150 音、2 休止占位 |
| [page-caches/rqp-…-1.musicxml](whole-book/page-caches/rqp-5ad764182df73197-1.musicxml) | 34,013 / `770f11df4da17751c45479f6948000acf2c992d34db94ef36b8e2bf21672b134` | 38 小节、150 音、2 休止占位（改前） |
| [page-caches/rqp-…-2.musicxml](whole-book/page-caches/rqp-5ad764182df73197-2.musicxml) | 34,013 / `2bde790bdb27431e2edd7e5e291ede92234544a8af6396139e361990f2977a9f` | 38 小节、150 音、2 休止占位 |
| [merged-book.musicxml](whole-book/merged-book.musicxml)（改前，同时存于 `before-edit/book.musicxml`） | 100,730 / `fa93fd13b869204b48bfcc991e2e4855e8f7619b4d165092184dd4e6a67fdf9f` | **114 小节、450 个有音高音符、6 个休止占位、2 处 `new-page`** |
| [original-links.tsv](whole-book/original-links.tsv) | 与 M3 相同 / `2dd261b144e50f804f1d56a5cba5eac1d9082a29d3395151cddb588d5f75a45e` | 三页 `原谱id`、`#1`、`#2` 三条链接全部指向 `mx-book-5ad764182df73197` |

说明：`merged-book.musicxml` 的原始字节哈希与 M3 不同，已核对差异**只在** `<movement-title>`：本轮种子文件名为 `three-pages-omr-page`，M3 当时为「识别替代三页样本」；把标题换成 M5 的标题后，两份整本逐字节相同，小节/音高/指法/小节分页结构一致。没有任何产品代码或识别变更。`before-edit/` 另保存了改前整本与第 2 页缓存，`after-edit/` 保存了改后两份文件。

### 3.2 再校对保存的精确差异

- 触发方式：已在磁盘上的第 2/3 页校对页 `--proofread-page 1 --omr-edit-auto --omr-save-auto`（走产品同一 `ProofreadingEdits.transposeNote` 和同一 `saveCurrentOmr()`）。
- 改前整本 hash `fa93fd13…6a67fdf9f`；改后 [after-edit/book.musicxml](whole-book/after-edit/book.musicxml) hash `cc684336246fed7590a215f1c1523fdc0490f6c9afaadb142e201e448a738003`，仍为 114 小节 / 450 个有音高音 / 6 个休止占位 / 2 处 `new-page`。
- 改前 [before-edit/page2.musicxml](whole-book/before-edit/page2.musicxml) hash `770f11df…672b134`，改后 [after-edit/page2.musicxml](whole-book/after-edit/page2.musicxml) hash `5a185e1268cb0b5d2ede67de68b2b1d1a32290d49322fe282e6657c9f55b16bb`。
- 逐 `<note>` 对比（结果另存 [reproofread-diff.json](whole-book/reproofread-diff.json)）：全部 456 个 note 元素（450 有音高 + 6 休止）中，只有 **0 起序号 152** 一个发生变化：`E5 → F5`（step/octave 变化，其他音高、结构与两处 new-page 都不变）。改后容器内第 1 页、第 3 页缓存 hash 与改前一致，只有第 2 页缓存和整本更新。
- 终止重开后，第 2 页校对 UI 仍显示 13 品位/XII 把位，整本看谱第 39 小节首音六线谱仍 13，整本指法页显示对应 F5/13；新登记 0 条，D-096 已知候选在三页整本中仍显示「6 个音暂时排不出指法」（每页 2 个，均未修）。

最终容器（在退出当前 `--edit` 进程后）`Documents/Library` 仅 4 个文件：改后的整本 + 三份页缓存；`whole-book/library-files.json` / `.tsv` 记录字节与哈希，`preferences-at-end.plist` 中无待续队列键、仅保留最近打开与阅读位置。整本链路完成「逐页识别 → 合并 → 重开看谱 → 再校对保存 → 新进程重开 → 指法编辑」。

## 4. 封存与边界

- **M5 出口已满足**：同一 M4 最终构建包上，单页与整本均从输入走到出谱、校对、保存、重开看谱和指法；输入、界面状态、产物、哈希和宿主身份都在本目录；替代闭环 **完成并冻结**。机器可读摘要见 [run-summary.json](run-summary.json)，封存记录见 [SEAL.json](SEAL.json)，证据清单见 [SHA256SUMS](SHA256SUMS)。
- **没有做**：未重跑识别准确率/速度实验，未调模型/阈值/提示词/真值，未修 D-096 或任何旧缺陷，未在 M5 关闭前做第一次统一审计。D-096 继续是候选未修；M5 只确认它不阻断 M1–M5 接线与持久化出口，不影响替代闭环封存。
- **范围限制**：iPad Pro 13-inch (M5) 模拟器 / iOS 26.5 / 竖屏浅色 / M4 的 debug 包；不等同物理 iPad、Android 或鸿蒙真机；依赖本机外部识别宿主。整本样本是同一真实页重复 3 页的接线样本，不能拿来声称三张不同页或整段谱的识别准确率。本报告只陈述已实测的工程闭环和产物结构。
- **后续**：从下一轮开始第一次统一审计并集中列缺陷台账，按计划再定修复顺序；本轮不提前展开审计。

## 5. 证据索引

| 路径 | 内容 |
|---|---|
| `host/host-start.json`、`host/host-identity.json`、`host/host-stderr.log`、`host/host-command.txt` | 本轮真实宿主启动信息、冻结检测器身份、启动命令与空 stderr |
| `single-page/01…05*.png` | 单页最终包的识别进度、识别完成、校对保存、重开看谱、指法编辑 |
| `single-page/saved-score.musicxml`、`saved-original.png`、`original-links.tsv` | 单页容器实际写出的乐谱、原谱副本与链接 |
| `single-page/frame-timeline.txt`、`*.txt` 启动回执 | 单页实时截帧时间轴和进程启动回执 |
| `whole-book/01…10*.png` | 整本三页新识别队列进度、合并、重开看谱、再校对保存、重开与指法编辑 |
| `whole-book/frame-timeline.tsv` | 整本每秒/每次截帧时 `rqp-` 页数与整本是否出现；合并于 158 秒截帧窗口内出现 |
| `whole-book/input/`、`page-caches/`、`before-edit/`、`after-edit/`、`merged-book.musicxml`、`original-links.tsv`、`reproofread-diff.json` | 整本输入、三页缓存、改动前后整本与第 2 页、链接表、可复算的逐音差异 |
| `whole-book/library-files.json/.tsv`、`preferences-at-end.plist` | 最终清装容器实际文件清单、哈希与偏好（确认无待续队列） |
| `run-summary.json`、`verification.json`、`SEAL.json`、`SHA256SUMS` | 机器可读验收摘要与自动核对结果、封存记录、全目录证据哈希清单 |
