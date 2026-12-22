# 精修 #02 · D-100 验收记录（2026-12-23）

> 计划出处：[识别精修计划](../../REFINEMENT-PLAN.md) §1 第 4 步 + [公开队列](../../REFINEMENT-REGISTRY.md) 第 2 条。
> 范围：**只修 D-100**。没有修 D-047、D-050、D-053、D-097 等其它条目，没有新增功能；通过后才把队列第 3 条 D-047 标为当前条。

## 1. 结论

**D-100 已按原复现的补页后状态在模拟器真实入口验收通过。** 沿用第一次统一审计在同一 AP06 模拟器留下的真实补页状态（2 页原谱：新补第 1 页 `original.png` 未识别，原校对页移到第 2 页；旧校对稿、旧链接整本、`Pending` 都在），安装本轮新包后：

- 真实 App 从原谱查看器对新第 1 页「识别」，本地检测器读完 6/6 个系统，到可操作的「校对乐谱」（0 待确认，另有既有 D-096 的「2 个音无指法」提示），保存成功；
- 旧校对稿 `rqp-a6e7cf60922a8f95-1.musicxml` **逐字节未变**；新页写出 `rqp-a6e7cf60922a8f95-0.musicxml`；两份校对页都链接到**同一个旧整本 id** `mx-book-9b595584d4560e93`；
- 整本从改页序前的 **38 小节 / 152 个 note（含 2 休止）** 重建为 **76 小节 / 304 个 note（含 4 休止）**，即旧页 38 小节 + 新页 38 小节全部入书；
- 通过真实 UI 在旧整本第 **2 / 2** 页加书签并停在那里，终止重开确认；补全第 1 页并保存后，旧整本 id 不变，书签和续读位置从旧页索引 **1** 迁到新页索引 **3**（App 显示 **第 4 / 4 页**），原谱查看器的书签索引 1 和 125% 缩放也保持；
- 保存后 `Library/Pending` 文件数 **1 → 0**；终止 App、普通重开，从曲库生成谱卡打开落在「第 4 / 4 页」，该页仍显示「取消本页书签」，说明迁移后的续读与书签重开后仍生效。

**边界：这是 iPad 模拟器，不是 iPad 真机；只证明 D-100 这条补页重建路径，不代表 G-A、G-B 达标。** 未改原图、补页 PDF、A4 重渲染像素、模型权重、真值、期望或验收断言；未跳过重渲染。

## 2. 修复前仍失败的精确根因

在 D-098 修复之后，用同一份真实补页后 PDF 的 PDFKit 重渲染图
[`deferred-added-page1-pdfkit-render.png`](../first-unified-audit-2026-12-22/ap06/artifacts/deferred-added-page1-pdfkit-render.png)（2380×3368）走**未改的 S1**，仍得 6 个系统。逐个运行当前适配器：

- `p000-s01/s02/s04/s05/s06` 已可找到谱线；
- `p000-s03` **仍失败**，报错与审计原样一致：`hint=18.374968, long-dark-row centers=[131.0, 149.0, 168.0, 186.0]`。

根因不是几何间距或页边，而是旧定位器只数 `gray < 160` 的暗像素：

- 该真实页经补入 A4 PDF 后再重渲染，最上面一条谱线的笔画被抗锯齿摊到灰度 **160..180**：顶部两行像素中位数分别约 164、161，只有约 11%–12% 的像素低于 160，所以原阈值只能看到下面四条线；
- 顶部线并不断裂：它横向仍覆盖裁图的 **97.2%**；把这一条线纳入 `<180` 的墨迹带后，五条线中心为约 `112.5, 131.0, 149.5, 167.5, 186.0`，总跨距 73.5 px ÷ 4 = **18.375 px**，恰好与 S1 的线距提示 18.374968 一致；
- 同一页其余原图/该页重渲染图没有改。D-050 的真实扫描裁图是不同问题；它在 `<180` 带下仍找不到满足守卫的五行网格，继续保持失败。

## 3. 改动（只 D-100 所需）

1. [`run_s1_local_adapter.py`](../route-detector-2026-12-22-v13-s1-adapter/run_s1_local_adapter.py) 的 `find_five_staff_lines`：
   - 第一轮仍使用原 `gray < 160` 的严格 >95% 全宽规则，再按 D-098 的严格近邻带规则；
   - **只有两轮都得不到五行网格**时，才用一次 `gray < 180` 的抗锯齿墨迹带重跑**同样**的覆盖率、最强近邻、线距均值±2.5 px、逐间隙≤7 px、评分≤24 与最终评分 ≤24 守卫；
   - 不把 >180 的浅灰线纳入，不改变成功路径、不改模型或后处理参数、不改 S1 裁图/重渲染尺寸。修复前后 98 个旧真实裁图、D-098 的 8 个裁图结果均逐项相同；只有 D-100 `p000-s03` 由失败变通过。
2. 因适配器源码字节合法变化，按身份锁规则同步 `tools/local-pitch-detector/lock.json` 与 `LocalRecognitionHost.kt` 的 `sourceSha256`：`0f6342cd…466d69fb7` → **`3ea42f0889a7bff6c5fb3752fd593cfe521b0030a6963a37a62f27b749481118`**；权重哈希、params 哈希、模型/版本/协议均未变。
3. 回归用例：[`test_s1_staff_lines.py`](../../../../tools/local-pitch-detector/test_s1_staff_lines.py) 新增真实 `d100-p000-s03.png` 裁图用例与“灰度 190 的弱行不得提升”的反例；原 5 条保留。真实裁图是证据 `testdata/d100-p000-s03.png`（2002×344，来源为上面的未改真实重渲染页经未改 S1 输出）。

`git diff` 的产品源码改动只涉及上述适配器源码、锁与身份常量及对应测试/测试图；无产品 UI 新功能，无验收阈值放宽。

## 4. 验证

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 定位器/宿主单测 | **20/20 OK**（新增 2 条：真实 D-100 顶线、>180 弱行拒绝） | [unit-tests.log](logs/unit-tests.log) |
| 真实 D-100 六系统定位 | 修复前 5/6 通过、`s03` 失败；修复后 **6/6**，`p000-s03 = (112.5, 186.0)` | [all-six-grids-after.txt](logs/all-six-grids-after.txt) |
| 旧真实裁图回归 | `r5-s1-all` + `r5-s1-sor500` **98/98 通过，98 个结果逐项完全相同、0 变化**；D-098 的 8/8 不变 | [grid-regression.json](artifacts/grid-regression.json) |
| D-050 边界 | 同一真实扫描裁图（hint 38.372625）修复前/后均失败，未被此次放宽误放行 | [grid-regression.json](artifacts/grid-regression.json) `d050` |
| 真实本机宿主单系统 | 未改的 `local-detect` 经更新身份锁和新 worker 对 `p000-s03` 成功：**1/1 系统，25 events，1 measure，2 uncertainties**，严格 LineResult 写出；源身份为 `3ea42f08…` | [host-s03-real-worker.log](logs/host-s03-real-worker.log)、[host-s03-strict-result.json](artifacts/host-s03-strict-result.json) |
| App / CLI JVM 回归 | `:ios:app:jvmTest` **882/882**，`:tools:recognition-cli:test` **28/28**；均 0 失败/错误/跳过 | [jvm-app-cli-tests.log](logs/jvm-app-cli-tests.log) |
| 真实 App 入口 | **3/3 XCUITest 通过，0 失败**（共 150.691 秒）：先经 UI 预置旧整本书签/续读 70.431 秒；真实补页页识别→校对→保存→重建 47.341 秒；杀进程重开迁移后的书 32.919 秒 | 见 §5 及 [三份 UI 日志](logs/) |

新构建的可执行文件 SHA-256：**`fb2337899fa31a059347e1674ee5d706cfe2180a28b5ad98984e8fc976288ec5`**（[构建产物哈希](artifacts/candidate-binary.sha256)）；安装到 AP06 模拟器后执行的三条 XCUITest 均为此包。安装前同一路径哈希为 `b1af3b0d…9b3201a`（D-098 包）。

主机启动时曾出现一次**过期的测试宿主进程**拒绝：新 App 的源码身份已是 `3ea42f08…`，但端口 18788 上仍是 03:33 启动、加载旧锁 `0f6342cd…` 的宿主进程，App 按设计报「检测器身份与已锁定的本地检测器不一致」。结束该旧进程并用当前锁重新启动宿主后 `/v1/identity` 为 `3ea42f08…`，上述真实验收才执行；原拒绝日志保留在 [ui-stale-host-rejected.log](logs/ui-stale-host-rejected.log)，未据此登记产品缺陷或放宽身份校验。

## 5. 真实入口验收时间线与数据

最终证据由保留的 AP06 模拟器（UDID `2B1C6A68-8194-44FD-8B74-B61AA1C68164`，iPad Pro 13-inch M5 / iPadOS 26.5）产生：

1. **旧整本状态预置（只通过真实 UI，70.431 秒）**：在补页后、重建前的原状态，从曲库点开旧整本，起始 `第 1 / 2 页`，右翻到 `第 2 / 2 页`，点「给本页加书签」看到加入回执；终止并重启后从曲库重开同一本，仍为 `第 2 / 2 页` 且按钮为「取消本页书签」。落盘 `GSB1` 中该书书签 `1`，`GSP1` 中该书续读 `1`。见 [种子起点](screens/d100-seed-01-old-book-page1.png)、[旧书加签](screens/d100-seed-02-old-book-later-page-bookmarked.png)、[重启确认](screens/d100-seed-03-old-book-bookmark-position-reopened.png) 和 [第一份 UI 日志](logs/ui-1-seed-old-book-bookmark-position.log)。
2. **真实补页重建（47.341 秒）**：启动 App，打开 `ap06-proof-pdf, 2 页`，停在新补的第 1 页。点「识别」→ 预检「这张谱面看起来很清楚」→「开始识别」→ 本地检测器进度 → 「校对乐谱」，`initialIssues=0`，`acknowledgeAll` 无需点击；点「保存到乐谱」，60 秒内到全部校对已保存（`尚未保存` 消失，显示「打开曲谱」）；点击打开整本，真实阅读器为 **`第 4 / 4 页`**，即旧书签和续读迁到末页。见 [识别前](screens/d100-01-before-unrecognized-page1.png)、[运行中](screens/d100-03-running-new-detector.png)、[可操作校对](screens/d100-04-proofreading-ready.png)、[保存后可打开](screens/d100-06-saved-all-open-score.png)、[重建后阅读器第4页](screens/d100-07-after-save-opened-whole-book.png) 和 [第二份 UI 日志](logs/ui-2-recognize-save-rebuild.log)。
3. **杀进程重开（32.919 秒）**：从曲库同时看到仍为 2 页的原谱与带重建预览的生成谱卡；打开生成谱卡落在 **`第 4 / 4 页`**，该页是「取消本页书签」。见 [曲库重开](screens/d100-reopen-01-library-original-and-rebuilt-book.png)、[第4页书签](screens/d100-reopen-02-rebuilt-book-page4-bookmark.png) 和 [第三份 UI 日志](logs/ui-3-kill-reopen-migrated-book.log)。

落盘前后由只读 [`audit_state.py`](audit_state.py) 核对，完整结果见 [state-audit.json](artifacts/state-audit.json)，原始产物在 [saved-musicxml](artifacts/saved-musicxml/)、[前后链接](artifacts/links-after-rebuild.tsv) 与 [前后偏好](artifacts/preferences-after-rebuild.plist)：

| 项目 | 重建前 | 重建后 |
|---|---|---|
| 原谱 PDF | 2 页 `a6e7cf60…`；新第 1 页为真实重渲染页 | 同一文件、字节未变 |
| 旧校对稿 | `rqp-a6e7cf60…-1`，38 小节、152 note 节点含 2 休止，SHA-256 `f76c1af1…686af03d6` | 同一文件、**逐字节相同** |
| 新第 1 页校对稿 | 不存在 | `rqp-a6e7cf60…-0`，38 小节、152 note 节点含 2 休止，SHA-256 `f652fcdd…0ba66ad7` |
| 整本 | `mx-book-9b595584…`，38 小节 / 152 note 节点 / 2 休止，`03f9ab1d…` | **同一 id**，76 小节 / 304 note 节点 / 4 休止，SHA-256 `78021d97…47fdd356` |
| 链接 | 仅 `a6…#1 → mx-book-9b595584…` | 两行均指向**同一** `mx-book-9b595584…`：`a6…#1` 与 `a6…`（新第 1 页） |
| Pending | `Library/Pending/mx-book-9b595584….migration` 1 个，45392 B，`9b785616…` | 目录中 **0 个**文件 |
| 整本书签 / 续读 | 旧书 UI 种子：书签 `{1}`，续读 `1`（显示 2 / 2） | 同一 score id：书签 `{3}`、续读 `3`（显示 4 / 4）；重开后同页且书签仍激活 |
| 原谱查看器 | 原书签索引 `1`、缩放 125% | 书签索引 `1`、缩放 125% 保留 |

**说明**：38→76 小节和 152→304 note 都按 MusicXML 实际节点计数；“notes”在此包含 `<rest>`，是否休止单列。重建前模拟器快照与偏好来自第一次统一审计最终态；为加强书签/续读验收，本轮恢复该快照后**只经 UI** 给旧整本加了上述书签和续读，未直接编辑偏好或写产物来制造通过，重建及重开后的状态均由 App 实际保存。最终候选源码测试与构建保留在本地，三份 XCUITest 源码副本见 [R222AP06AuditTests.swift](test/R222AP06AuditTests.swift)（新增末尾两个 D-100 方法，原重建方法断言未改；该文件只用于模拟器验收，不进产品包）。

## 6. 边界与下一步

- 本轮只关闭 **D-100**，累计关闭 **21**、剩余公开队列 **52**、归档 33。D-047、D-050、D-053、D-096、D-097 等仍未修；未把 D-050 同类的其它扫描输入冒充通过。
- **未宣称 G-A 严格 >99% 或 G-B 单页 ≤10.0 秒**：尚无同一最终包的双硬指标完整实测；当前适配器仍是仅音高+变音观测的里程碑适配器。真机也未做。
- **下一轮唯一计划项**：按队列 #03 **D-047**（P0，v12 检测器越界崩溃）开始查根因与修复；通过前不进入 #04 D-050。

## 7. 复跑入口

```bash
# Python locator/worker tests
/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python -m unittest discover -s tools/local-pitch-detector -p 'test_*.py' -v
# App / CLI JVM suites
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
./gradlew --console=plain :ios:app:jvmTest :tools:recognition-cli:test --rerun-tasks
# Read-only artifact audit (prints state-audit content)
python3 docs/recognition-v2.1/evidence/refinement-2-d100-2026-12-23/audit_state.py
```

UI 驱动源码在同目录 `test/R222AP06AuditTests.swift`；三份 Xcode 日志的命令使用模拟器 UDID `2B1C6A68-8194-44FD-8B74-B61AA1C68164`、工程 `/private/tmp/ipad-uitest-ap06/IPadUITestAP06.xcodeproj`（临时验收工程，不入仓库）。真实入口只经已安装包和新启动的本机宿主执行；临时验收快照和模拟器数据保留以便复核。
