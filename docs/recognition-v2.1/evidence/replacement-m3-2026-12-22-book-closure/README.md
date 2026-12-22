# 识别替代 · M3 整本闭环实跑（2026-12-22）

计划出处：[REPLACEMENT-CLOSURE-PLAN.md](../../REPLACEMENT-CLOSURE-PLAN.md) M3「整本闭环」。
本轮只补整本接线并验证 M3 出口；没有开始 M4/M5、统一审计或识别准确率验证。

## 1. 轮内改动

1. **PDF 页按新识别的输入尺度栅格化**。旧 R213 大模型链固定把 PDF 页放大到 4960px 宽；同一张真实排印页经这条旧口径进入已校准的 S1 时，五线谱线距被放大到 `maxLineSpacingPx=40` 之外，页被拒绝为「没有可识别的五线谱系统」。首次 M3 实跑的失败界面保存在 `pdf-width-diagnostic/4960-width-page1-rejected.png`；这是接线问题的诊断证据，不当作识别准确率结论。本轮把 iOS/Android 的规范宽度改成 **2380px**，与 S1 质量门和本地检测器 `detector_width=2380` 的已验证输入一致；没有改 S1、检测器、阈值、权重、模型或真值。图片输入仍保留原尺寸。
2. **新识别阶段接入队列进度条**。原 `recognitionProgressPercent` 只认旧 homr「识别音符 x/y」，新识别「新识别：……」一直只显示兜底 5%。现在按真实阶段显示 3/8/10/12% 与本地检测器逐行 `20 + 70 * done/total`（第 1/6 行 31%、3/6 行 55%、6/6 行 90%），完成/乐理校验 94/98%。只影响进度显示，不参与识别判断。
3. **模拟器无点击注入的验收钩子**（均为隐藏启动参数，默认关闭，产品界面无入口）：
   - `--proofread-page <页码>`：按已保存的页缓存打开校对页，与「上一页/下一页」共用 `openProofreadingPage`；
   - `--omr-edit-auto --omr-save-auto`：对已打开的页面用界面同一个 `ProofreadingEdits.transposeNote` 改一个音，再由原有 `saveCurrentOmr()` 保存；`--omr-save-auto` 仍是 M2 已有的保存钩子；
   - `--queue-cancel-page <页号>`：入队后调用按钮同一个 `cancelQueueJob`；按钮也改为调用该共用入口；
   - `--queue-retry-inactive`：恢复失败/取消页后调用按钮同一个 `retryQueueJob`；按钮也改为调用该共用入口。

## 2. 实跑环境与输入

- 本机 Mac arm64；JDK 21；新的干净模拟器 `GuitarScore-M3-Acceptance`，iPad Pro 13-inch (M5) 16GB，iOS 26.5，UDID `5E8E1E6F-0FD8-446B-A393-E4B669E0AD82`；构建包为 `OMR_TEST_PAGE=… bash ios/build_app.sh` 生成的 `ios/build/GuitarScore-debug.app`。
- 验证用真实排印页：`docs/handoff/prototype/proofreading-v1/original.png`（2380×3368，SHA-256 `89c942fd…be2773`）。把它装入一份 **3 页 PDF** `input/three-pages-omr-page.pdf`（PDF 内 3 页均为同一张真实页；fixture SHA-256 `5ad764182df7319724df1be8348b0ca0bdbae4142227e9e8247b45cbc528ed0e`）。这是 M3 接线样本，**不是三张不同难度/不同曲目的准确率样本**。
- 宿主：`recognition-cli local-host --lock tools/local-pitch-detector/lock.json --worker <copisteria venv python> --worker-arg <仓库绝对路径>/tools/local-pitch-detector/worker.py --port 18788`。身份与 M1/M2 相同：`local-pitch-detector/1.0`、`copisteria/copista-28m+v12-geometry`、`v12`、worker/source/weights/params 哈希见 `full-run/host-identity.json`。启动时 `--worker-arg` 必须给绝对路径；相对路径会落到宿主的临时工作目录而找不到（不影响产品 App）。

## 3. 整本正常路径（`full-run/`）

干净容器先种子放入上述 3 页 PDF（原谱 id `5ad764182df73197`），启动 `com.guitarscore.app --skip-guide --recognize-originals`。App 实际排队 3 项，逐页逐个本地检测器读取：

- `02…1of6` → `03…3of6` → `04…6of6`：第 1 页逐行进到 6/6 行；随后 `05` 显示第 1 页已识别、第 2 页正在识别；`06` 两页已完成、第 3 页正在识别；`07` **已完成 3 页**，三行都显示「已并入整本指法谱」。
- 产物：`full-run/page-caches/rqp-…-{0,1,2}.musicxml`（每页 38 小节、150 有音高音符、2 个占位休止），`full-run/merged-book.musicxml` = **114 小节、450 个有音高音符、6 个占位休止、2 处 `new-page`、100,734 字节**，SHA-256 `9de9810b…20728219`；`full-run/original-links.tsv` 三页的链接全部指向同一份 `mx-book-5ad764182df73197`。
- 终止后重开整本：`08…reopen-merged-book-page2.png` 为 `--open mx-book-5ad764182df73197 --page 1` 的真实看谱页（看谱页索引 1，即第二屏，画面从第 21 小节附近开始），能正常看谱并显示生成六线谱。
- 再校对：`09…reopen-page2-proofreading.png` 用 `--proofread-page 1` 从已存页缓存打开第 2/3 页校对页，标题、页号、原页与六线谱都在。`10-proofreading-edit-saved.png` 为执行一次确定性改音并保存后的校对页：同页第一个有音高音在 MusicXML 由 **E5 → F5**，TAB 品位 12 → 13，该页 `rqp-…-1.musicxml` 与整本 `mx-book-…musicxml` 都换成了新的哈希。对比改前/改后的整本 456 个 note 位置只变了第 152 号（0 起）这一处，没有改其它音或结构。
- 重开验证：`11-reopen-after-edit-page-with-measure39.png` 用新进程 `--open mx-book-5ad764182df73197 --page 2` 打开含已改第 2 页起始小节（整本第 39 小节）的看谱页，首音品位已是 13；`12-reopen-page2-proofreading-after-edit.png` 用 `--proofread-page 1` 在新进程从磁盘读回校对页，仍为改后的 F5/13。产物见 `full-run/before-edit/` 与 `full-run/after-edit/`。

结论：三页逐页完成 → 合成一份整本 → 可打开看谱 → 可再进单页校对并保存 → 终止重开仍保留修改。满足 M3 出口。

## 4. 取消路径（`cancel-run/`）

另一干净容器，宿主正常，启动 `--skip-guide --recognize-originals --queue-cancel-page 1`。隐藏钩子只调用 UI 的同一个 `cancelQueueJob` 取消第 2/3 页：

- `01-cancel-page2-while-page1-running.png`：第 1 页「识别中」、第 2 页「已取消」（有「重试/移除」）、第 3 页「排队中」。
- 等其它页跑完的 `02-other-pages-done-no-merged-book.png`：第 1/3 页已识别并缓存，第 2 页仍已取消；`cancel-run/library-files.txt` 只有 `rqp…-0` 和 `rqp…-2` 两个页缓存，没有 `mx-book-*`、没有链接。取消的页不会被跳过合并，整本也不会被伪造。

## 5. 失败、重试、续跑路径（`resume-run/`）

1. 停掉本机识别宿主；另一干净容器启动 `--skip-guide --recognize-originals`。三页分别因宿主不可达而失败（`00-all-failed-host-unavailable.png`），界面显示失败原因与「重试」按钮；错误文案仍明确「旧识别不会兜底」。
2. 重新启动宿主；对同一模拟器重新启动 `--skip-guide --queue --queue-retry-inactive`，走按钮同一个 `retryQueueJob` 把 3 个失败项重新排队；`01-retry-page1-running.png` 显示第 1 页重新识别中、后两页排队。
3. 第 1 页页缓存写成后，用 `xcrun simctl terminate` 在整本未合并时**硬终止 App**。终止时 `resume-run/preferences-at-kill.txt` 的待续队列只含第 2/3 页（索引 1、2），不含已有缓存的第 1 页；`resume-run/page1-file-at-kill.txt` / `page1-sha256-at-kill.txt` 记下了第 1 页的 mtime/大小/SHA-256。
4. 重开同一 App（`--skip-guide --queue`，不传任何识别源）：`02-relaunch-only-missing-pages.png` 只恢复第 2、3 页，第 2 页从上一轮的识别中状态接着跑、第 3 页排队；第 1 页没被重新识别。`03-resumed-page3-running.png` 到第 3 页 5/6 行，`04-resumed-three-pages-merged.png` 最终显示「这本 3 页已合成一份整本指法谱」。重开后第 1 页页缓存的 mtime/大小/SHA-256 与终止时完全一致；`resume-run/merged-book.musicxml` 的 SHA-256 与正常跑一致（`9de9810b…20728219`）。

这同时验证了失败重试、跨进程待续队列、跳过已完成页、剩余页续跑后合并。`04` 顶部显示「已完成 2 页」是恢复后的队列只保留未完成页（第 2/3 页），第 1 页的已完成缓存不计入本次恢复队列；整本确实是 3 页、114 小节。

## 6. 验证与边界

| 检查 | 结果 |
|---|---|
| `:core:recognition:jvmTest` | 31 套件 / 378 测试 / 0 失败 / 0 error / 0 skipped |
| `:tools:recognition-cli:test` | 8 套件 / 28 测试 / 0 失败 / 0 error / 0 skipped |
| `:ios:app:jvmTest` | 112 套件 / **893** 测试 / 0 失败 / 0 error / 0 skipped（新增队列新识别进度测试 1 条） |
| `:core:recognition` 编译 | `iosArm64`、`iosSimulatorArm64`、`compileAndroidMain` 通过 |
| `:ios:app` 编译 | `iosArm64`、`iosSimulatorArm64`、`compileAndroidMain` 通过 |
| `OMR_TEST_PAGE=… bash ios/build_app.sh` | 通过，安装模拟器并实际运行 |

- **M3 已完成**：PDF 三页逐页本地识别、进度、取消、失败重试、终止续跑、合成整本、打开看谱、再校对保存、重开仍保留，均有代码/测试/界面截图/产物。
- **尚未做**：M4 全部入口替换、M5 整体验收与封存；未开始统一审计，未修 D-096。
- **已有候选 D-096**：本次三页样本重开看谱提示「6 个音暂时排不出指法，其余音已生成六线谱」（每页同一页 2 个），不影响 M3 出口；按计划只记录、未排查未修。
- 证据只证明 M3 接线和持久化行为；**不**宣称三张不同页/整本准确率或识别质量通过。识别方法、模型、阈值、真值未改。

## 7. 证据文件索引

| 路径 | 用途 |
|---|---|
| `input/three-pages-omr-page.pdf`、`input/source-page.sha256` | 3 页真实排印页接线样本及其来源哈希 |
| `full-run/01…07*.png` | 干净启动 → 第 1 页逐行 1/6、3/6、6/6 → 第 1 页完成 → 两页完成 → 合并三页 |
| `full-run/08…12*.png` | 重开整本看谱、打开第 2 页校对、改音保存、重开含第 39 小节看谱页、重开校对页 |
| `full-run/merged-book.musicxml`、`page-caches/`、`original-links.tsv` | 正常整本产物与页/链接绑定 |
| `full-run/before-edit/`、`after-edit/` | 保存前/后页缓存与整本，用于核对只改一个音且已持久化 |
| `full-run/host-identity.json` | 真实本地检测器宿主身份 |
| `pdf-width-diagnostic/4960-width-page1-rejected.png` | 改宽前旧 4960px 口径在真实 PDF 上被 S1 拒收的诊断截图（未作为 M3 成功证据） |
| `cancel-run/01…02*.png`、`library-files.txt` | 取消第 2 页、其余页继续但不合并 |
| `resume-run/00…04*.png`、`preferences-at-kill.txt`、`page1-*`、`merged-book.musicxml` | 宿主不可用失败 → 重试 → 终止 → 只恢复缺失页 → 合并 |
| `run-summary.json` | 输入/产物哈希、结构统计、路径索引与测试计数的机器可读摘要 |
| `SHA256SUMS` | 本目录证据文件 SHA-256 清单（不包含自身） |
