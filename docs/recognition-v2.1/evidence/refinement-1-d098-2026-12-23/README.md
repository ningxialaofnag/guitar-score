# 精修 #01 · D-098 验收记录（2026-12-23）

> 计划出处：[识别精修计划](../../REFINEMENT-PLAN.md) §1 第 4 步 + [公开队列](../../REFINEMENT-REGISTRY.md) 第 1 条。
> 范围：**只修 D-098**。没有修 D-050、D-097、D-100 等其它条目，没有新增功能；通过后下一轮才启动 #02 D-100。

## 1. 结论

**D-098 已按原复现路径真实入口验收通过（模拟器阶段）。** 同一真实两页 `r160-lagrima.pdf`（SHA-256 `ecb663a88b1ba20a…4545442`）在新的候选包内，从原谱查看器「识别」：

- 第 2 页 → 质量门禁 → 「新识别：本地检测器读取第 1/4 行」→ 可操作「校对乐谱」（未发现问题）→ 「保存到乐谱」→「本页已保存」；退出后重开第 2 页仍从原谱查看器「识别」直接读回已保存稿；
- 第 1 页 → 同样的新识别 → 4/4 行读完 → 可操作「校对乐谱」（未发现问题）→ 「保存到乐谱」→ 生成并「打开曲谱」；
- 整本合并后真实阅读器为 **第 1 / 2 页**，可翻到 **第 2 / 2 页**（起始第 1 小节，第二页从第 19 小节开始）；终止 App 普通重开后从曲库生成谱卡再次打开，仍可翻到这两页；
- 宿主实际落盘 `rqp-ecb663…-0.musicxml`（18 小节 / 72 音）、`rqp-ecb663…-1.musicxml`（19 小节 / 75 音 + 1 休止）、`mx-book-ecb663….musicxml`（37 小节 / 147 个有音高音 + 1 休止；页缓存与合并本音数相加一致），`.links.tsv` 含 `ecb663…` 与 `ecb663…#1` 指向整本；
- 新构建可执行文件 SHA-256 `b1af3b0d2be5f1b12713177026ed8bb96aa3de535eb0de5ffc5c5459e9b3201a`，安装到模拟器后的可执行文件哈希同值（[构建与身份](artifacts/build-and-identity.json)）。

**边界：这是 iPad 模拟器，不是 iPad 真机；只证明本条的保存 / 重开路径，不代表 G-A、G-B 达标。** 未改真值、期望、样本、识别模型权重、检测器后处理阈值/协议、未见/全字段契约，未绕开真实入口。

## 2. 失败基线（修复前）

原始产品复现见 [E-03 证据](../first-unified-audit-2026-12-22/e03/README.md)：M5 封存包（源 `a8c42d86`，可执行文件 `789b37bb…40668f`）两页均在首系统报 `ValueError: cannot find five regularly spaced staff lines; hint=20.999893, long-dark-row centers=[129.5]`。

本轮的精确基线与产品路径对齐：

- 用真实 PDF 两页经 macOS PDFKit 以 App 相同 2380×3368 渲染；再由**未改的**产品 S1 `S1PagePreprocessor` 输出 `rqp` 前阶段：p000、p001 各 **4 个系统**（共 8 个裁图，每张 2163 px 宽），`lineSpacingPx≈21`。这是只读探针；探针测试文件已删除，没有进入产品源码。
- 同 8 个真实 S1 裁图喂给修复前适配器（`git show HEAD:…` 的旧函数，SHA-256 `b13b5032…78edf6f`）：**8/8 失败、0 成功**，信息与产品完全一致。见 [before-reproduction.txt](logs/before-reproduction.txt)、[host-identity-before.json](logs/host-identity-before.json)。
- 旧宿主身份 `source_sha256=9d63f206…2d243c`；修复后因**适配器源码字节合法变更**更新为 `0f6342cd…466d69fb7`，权重哈希、params 哈希、模型 / 版本 / 协议均未变（[new-identity-worker.json](logs/new-identity-worker.json)）。

## 3. 根因与改动

### 根因

旧适配器的 `find_five_staff_lines` 只接受「一行里 `<160` 的像素占**整个裁图宽度 >95%**」的连续行带。PDF 在 App 里按 2380 px 宽栅格后，S1 裁图宽 2163 px；其中还有页左谱行缩进和左右 padding（例如真实 p000-s01 的谱线约从 x=97 到 x=2134）。所以真实五条谱线整行覆盖率只有约 **94.36%–95.33%**（三/四条可过，最外线与中间线不齐），旧规则只剩中间一条带 `129.5`，无法凑出 5 行。视觉上 5 条线完整，谱线检测不是「没有谱」，而是覆盖率覆盖了整个带宽的固定比例，误把页边距/谱号缩进当缺口。D-050 是不同的真实扫描裁图（最大覆盖率约 93.2% 且结构不同）；本轮不修它。

### 改动（只 D-098 所需）

1. `run_s1_local_adapter.py::find_five_staff_lines`
   - 仍**先**用旧严格 `>95%` 全宽规则；成功结果与旧实现一致。
   - 只有严格规则**没有**得到五行候选组合，且最强行仍覆盖裁图 ≥90% 时，才在该最强行附近（≥ `strongest×0.965`，且不低于 90%）取行带，再用**原封不动的** `lineSpacingPx` 间距约束、逐间隙 ≤7 px、评分 ≤24 守卫选出五条线。
   - 少于 90% 的弱行不提升；不规则行列仍拒绝。未放宽线距、拟合或最终检测器/模型参数。
2. 新源身份同步：`LocalRecognitionHost.kt` 的 `VERIFIED_LOCAL_DETECTOR_IDENTITY.sourceSha256` 与 `tools/local-pitch-detector/lock.json` 的 `source_sha256` 从 `9d63f206…` 更新为计算出的 `0f6342cd…466d69fb7`。这是源码改动后的身份锁，不是绕过身份校验；权重与参数哈希不变。
3. 回归测试：`tools/local-pitch-detector/test_s1_staff_lines.py`（5 条）+ `testdata/d098-p000-s01.png`（真实 p000-s01 S1 裁图，SHA-256 `70af16ee…d5619c`）。

未改：PDF 重渲染尺寸（沿用真实入口 2380 px）、原始 PDF/页图像素、S1 阈值/契约、检测器权重与后处理、真值、验收脚本期望、产品入口。

## 4. 验证

| 验证 | 结果 | 证据 |
|---|---|---|
| 新 Python 单测 | **18/18 OK**（其中新增 staff-line 5 条；真实 D-098 裁图 87.5→171.5，全宽/弱行/不规则反例均覆盖） | [unit-tests.log](logs/unit-tests.log)、[test_s1_staff_lines.py](../../../../tools/local-pitch-detector/test_s1_staff_lines.py) |
| 旧真实裁图回归 | 彝族 63 + Sor 500dpi 诊断 35 = **98/98** 通过；新旧五线网格坐标 **98/98 完全相同、0 变化** | [regression-existing-98.json](artifacts/regression-existing-98.json) |
| D-098 适配器全跑 | 两页 8/8 系统走完整 S1→2380→v12→LineResult：**8 份 LineResult，147 个有音高事件，0 review uncertainty**，11.303 秒（研究宿主端到端批跑，不是 G-B 页时延） | [adapter-after-run.log](logs/adapter-after-run.log)、[summary.json](artifacts/summary.json)、[timing.json](artifacts/timing.json)、[8 份结果](artifacts/line-results/) |
| 真实本机宿主 HTTP（与 App 同一入口） | 8/8 HTTP 200，逐系统结果哈希均核对通过，共 147 事件；单系统调用 3.181–4.555 秒（**仅宿主单行，不是用户开始到校对首屏的 G-B**） | [host-http-summary.json](artifacts/host-http-summary.json)、[host-responses](artifacts/host-responses/)、[宿主新身份](logs/host-identity-after.json) |
| 工程测试 | `:ios:app:jvmTest` **882/882 通过**（0 失败/错误/跳过）；`:tools:recognition-cli:test --rerun-tasks` **28/28 通过** | [app-jvmTest.log](logs/app-jvmTest.log)、[cli-test.log](logs/cli-test.log)、[构建与身份](artifacts/build-and-identity.json) |
| **真实 App 入口验收** | **1 个 XCUITest 通过，0 失败，207.701 秒**；同一新包安装到 `GuitarScore-FirstAudit`（iPad Pro 13-inch M5 模拟器 iOS 26.5） | [UI 日志](logs/ui-acceptance-xcodebuild.log)、[xcresult 概要](logs/xcresult-summary.json)、[测试源码](test/D098RefinementTests.swift) |

### 真实入口时间线（XCUITest 打印，不是估算）

`R098 …` 标记在 [UI 完整日志](logs/ui-acceptance-xcodebuild.log) 中：

1. `R098 card=r160-lagrima, 2 页` → 查看器第 2 / 2 页；`DETECTOR_PROGRESS page2=新识别：本地检测器读取第 1/4 行`；`initialIssues=0`；`saveLabel=保存到乐谱`；`saved open=false cached=true`（[第2页可操作校对页](screens/d098-page2-04-proofreading-ready.png)、[本页已保存](screens/d098-page2-07-saved.png)）。
2. `card=r160-lagrima, 2 页` → 第 1 / 2 页；`DETECTOR_PROGRESS page1=新识别：本地检测器读取第 1/4 行`；`initialIssues=0`；`saveLabel=保存到乐谱`；`saved open=true`；打开后 `WHOLE_BOOK_READER_PAGE=第 1 / 2 页`（[第1页可操作校对页](screens/d098-page1-04-proofreading-ready.png)、[保存后打开整本](screens/d098-page1-09-opened-whole-book.png)）。
3. 终止并普通重开：`REOPEN generated=r160-lagrima, 未知作曲家`；`turn 0 … 第 2 / 2 页`、`turn 1 … 第 1 / 2 页`、`turn 2 … 第 2 / 2 页`（[重开后整本第一页](screens/d098-reopen-02-reader.png)、[重开后整本第二页](screens/d098-reopen-03-second-page.png)）。
4. 重开后再次从原谱查看器两页「识别」：均直接读回 `校对乐谱`，页面有 `打开曲谱`、无 `尚未保存`、无质量门禁、无新检测器进度（[第1页缓存读回](screens/d098-page1-cached-proofreading.png)、[第2页缓存读回](screens/d098-page2-cached-proofreading.png)）。
5. 落盘三份 MusicXML 的逐项计数与哈希见 [saved-musicxml-summary.json](artifacts/saved-musicxml-summary.json)，原始文件见 [saved-musicxml](artifacts/saved-musicxml/)；前后模拟器文件清单见 [保存前](logs/simulator-files-before.sha256)、[保存后](logs/simulator-files-after.sha256)。三份时间次序一致，原始 PDF 哈希仍为 `ecb663a8…4545442`。

**成功截图**：本目录 `screens/` 共 **21 张**（来自该次 xcodebuild 的 XCUITest 附件，原始 `xcresult` 未放进仓库；日志验证其全部非失败附件）。

## 5. 边界 / 未在此条内做的事

- 这是**精修 #01 的 D-098 通过**，不是整个识别目标完成：当前适配器仍是 `milestone_pitch_only`，D-053（完整时值/小节/声部等）未修；D-050 依旧按原样失败，未冒充通过；D-097 失败回执、D-100 补页重建等保持未修。
- **没有声称 G-A/G-B 达标**：G-A 需要固定独立人工真值逐音（含完整记谱字段）在同一最终包实测 >99%；G-B 需从用户点「开始识别」到校对首屏可操作的全链路墙钟，最终以 iPad 真机为准。本轮 UI 验收 207.7 秒包含两次识别、保存、重启与读回，更不是单页速度；宿主单行 3.181–4.555 秒也只用于确认路径能跑通。
- 本轮新增产品源码改动只覆盖 D-098 根因；未新增产品缺陷。后续仍需按公开队列 #2 起逐条修；全部清完才全量复查、同包实测、iPad 真机。

## 6. 复跑入口

```bash
# 1) 适配器 staff-line 单测（用含 cv2 的检测器 Python）
/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python \
  -m unittest discover -s tools/local-pitch-detector -p 'test_*.py' -v

# 2) App / CLI JVM 回归
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
./gradlew --console=plain :ios:app:jvmTest
./gradlew --console=plain :tools:recognition-cli:test --rerun-tasks

# 3) 重新构建并装到验证模拟器（本轮实际构建；旧包已被替换为新候选）
bash ios/build_app.sh
xcrun simctl install 3836F8CB-1FF4-4816-8686-8AD425552C56 ios/build/GuitarScore-debug.app
```

真实入口 UI 测试源码见 [test/D098RefinementTests.swift](test/D098RefinementTests.swift)，本轮复跑的 Xcode 日志和结果概要见上表。测试前模拟器已有 A-P03 导入的原谱卡和原始 PDF；没有直接写 `Originals` 或页缓存来“造通过”，只由 App 真实界面识别、保存、重开。
