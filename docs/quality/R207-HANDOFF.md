# R207 交接（上下文过大的主会话中断处）

> 当前主会话 `session-a6b0eab9-d43e-4156-a194-68748f7df6ae` 太大（379 MB 压缩 / 1.26 GB 解压，51.7 万行），
> 不要继续在它里面工作。在**同一工作区**新建会话，先读本文件、`docs/process.md`、`docs/quality/PLAN.md`，
> 检查 `git status`，然后从第三步收尾。新会话没有本对话的上下文，所有事实以文件和实测 JSON 为准，不要凭记忆补数。

## 1. 现在做到哪里

- 用户 2026-12-21 五步令：① 官方 homr 原版同图测准 → ② App 真实入口同图测准 → ③ 找差距根因 →
  ④ 原版等价模式 1:1 追平并验收 → ⑤ 追平后才优化。**前两步已完成；第三步已取证，尚未写正式报告/提交；第四步未动代码。**
- 最后已提交：`f6a37da9`（R206 真值与基线）。R207 的 evidence、临时 UITest、诊断测试都还未提交。
- 用户一度要求暂停，随后问长会话加载慢；现已把交接单独保存。没有活跃的 goal（旧 goal 是已完成的产品重做目标）。
- 继续期间遵守：不改真值、不换口径、不把「界面走通」当质量；第四步没通过不得调参优化、不得报完成。

## 2. 已完成的同图实测（第一、二步，数字以此为准）

设备：iPad Pro 13-inch (M5) 模拟器 iPadOS 26.5。主集：`Un Sueño en la Floresta` 10 页，
`/tmp/gs-quality/sueno/pages/p01.png`…`p10.png`，2481×3509，SHA-256 见
`docs/quality/evidence/R207/manifest.json` / `official/input-sha256.txt`。真值与口径：
`docs/quality/truth/un-sueno-en-la-floresta/truth.musicxml`、`page-map.json`（R206，未改）。

### 第一步：官方 homr 1.0.0 默认（无任何额外参数）

- 全新 venv `/tmp/r207-official/venv`：PyPI `homr==1.0.0`、`onnxruntime==1.32.0`；源码 clone
  GitHub tag `v1.0.0` 在 `/tmp/r207-official/homr-src`（commit `a48efead7d740e536288f41edeeaaa7280d42273`）。
  官方权重从 release `onnx_checkpoints` 取，zip SHA-256 与 API digest 一致（`model-install.log`、
  `release.json`；另下载了默认 Apple CoreML 会用的 segnet fp16）。
- 命令：`/tmp/r207-official/venv/bin/homr /tmp/r207-official/input`（目录模式，不加 `--no-title`/`--gpu no`）；
  输入目录只放 p01..p10 这十张图。exit 0，10 页都产出 MusicXML；原始输出在
  `docs/quality/evidence/R207/official/omr/`，日志 `official/run-default.log`，严格报告
  `official/strict-report.{md,json}`。
- **结果：严格正确 0 / 1644 = 0.00%**；错识 1498、漏 146、多 1603；节奏全字段正确 273/1644
  （16.61%）；拍号错 87 小节；调号错 5；小节数 150/146；谱表 60/60（每页 6 个 staff）。
  逐页严格正确全为 0；全对 0/10。
- 原因：官方 `README.md:61` 和 `IDEAS_FOR_CONTRIBUTORS.md:92` 明写 **octave clefs 不支持、today the
  notes come out an octave off**。官方输出 p01 起 `<clef><sign>G</sign><line>2</line></clef>` 无
  `clef-octave-change`，真值有一个 `<clef-octave-change>-1</clef-octave-change>`；145/150 共同小节
  clef 不一致、pitch 字段错 1436。**0% 不是排版不存在，而是原版不认 8vb 谱号——这是后续归因关键。**

### 第二步：App 0.2.0 (20261219) 真实入口（同一批 10 张 PNG）

- 用 XCUITest 在 M5 模拟器真实点：添加 → 识别导入 → `按页识别整本 PDF…` → 系统 Files 选图；每页
  单图作为一个 1 页队列任务（app 的队列会自动保存，无需逐音确认）。9 页一轮成功，p10 因 Files 列表
  只渲染到 p09，在文件区滚一下后单独补跑成功。证据：
  `docs/quality/evidence/R207/app/logs/p01-p09-run.log`、`app/logs/p10-run.log`，
  `app/input-sha256.txt`、`app/omr-files.sha256`、`docs/quality/harness/R207SameImagesTests.swift`。
- 结果：`docs/quality/evidence/R207/app/omr/p01..p10.musicxml`（来自容器
  `Documents/Library/rqp-<输入png sha256前16位>-0.musicxml`），`app/strict-report.{md,json}`。
- **结果：严格正确 190 / 1644 = 11.5572%**；错识 1228、漏 226、多 1409；节奏全字段正确 260/1644
  （15.82%）；拍号错 86；调号错 5；小节数 150/145；谱表 59/60（仅 p02 5 个，其余 6）；全对 0/10。
  逐页正确率：59.62, 0, 1.39, 27.38, 2.15, 6.94, 0.69, 0.69, 0, 0 %（p01→p10）。
- 同构建 CLI `--guitar-8vb --skip-tab-systems --threads 4` 对同一批 PNG 得**相同严格指标**（190）
  与相同 staff 数（见 `app/cli-staff-audit.log`），可作 App 逐层探针的代理；App 原图不是 PDFKit
  2400 宽，而是这 10 张 2481 宽 PNG，与第一步逐字节同输入。

## 3. 第三步已取到的根因证据（把结论写成正式 `R207.md`）

### 3.1 表面「差 11.56 个点」的来源不是模型谁更强，而是 App 的吉他八度加料

- App 入口 `guitar-score/ios/app/src/iosMain/kotlin/com/guitarscore/app/omr/PageRecognition.ios.kt:499-500`
  写死 `skipTabSystems = true`, `assumeGuitarOctaveClef = true`。`HomrPipeline.kt:190-206` 在
  `normalizeClefOctaves && assumeGuitarOctaveClef && signAndLine=="G2" && octaves==0` 时给普通
  G2 补 `clef-octave-change=-1`（`HomrMusicXmlBuilder.kt`）。官方完全没有这一步。
- **诊断（不是第一步正式分数）**：把官方默认输出的 plain G2 只加 `<clef-octave-change>-1`，不改别的，
  严格结果 0 → **190 / 1644 = 11.5572%**，逐页 [123,0,4,46,4,11,1,1,0,0]，错1313漏141多1598，
  节奏 260、拍号错 87、小节数 146。（`/tmp/r207-official-guitar/strict-report`）
- 因此 App 的 11.56% 全部来自这条自加规则；**对原版默认**我们并没有「识别更准」。但这个规则也不是
  原版；原版明确不支持 octave clef。这里应认定为「原版模型/算法能力限制 + 我们的用法加料」，不是
  「Kotlin 把原版 port 错」。
- 补上同一吉他八度后，**总数同为 190**，但逐页并不完全等于原版：App 相对官方默认+八度：
  p01 +1、p03 −2、p06 +1；错误结构 extra −189、miss +85、wrong −85、小节 145 vs146、拍号错 86 vs87。
  所以第四步仍不能通过。

### 3.2 我们自己加的改动（每项已做单变量 A/B；见 `/tmp/r207-analysis/attribution.json`）

| 改动 | 位置 | 实测效果（严格正确 / 结构） |
|---|---|---|
| `skipTabSystems=true`（App 实开，CLI `--skip-tab-systems`） | `HomrPipeline.kt:153,198`；`core/omr/.../PageLayoutOps.kt:31` | **p02 误把真实六线(?)系统判成 TAB**：在 1920×2716 rawGray 上 `detectPageLayout` 得 notation=2/tab=1/unknown=3；系统 2 `TAB lines=6 band=1202..1348` 被涂白。于是 p02 staff 6→5、小节 12→10。`guitar-only` p02 12 小节/1 正确，vs App p02 10 小节/0 正确（skip 开启后 p02：wrong −41, miss +42, extra −30）。**这是一个由我们自加版面预筛导致的错误，不能推给原版模型。** |
| `autoRepair`（默认全开，显式不在官方 1.0.0） | `HomrMusicXmlPasses.kt:431-432`、`614`，`HomrMusicXml.kt` 默认 `HomrAutoRepairOptions()` | 10 页共触发 **47 个 GHOST_VOICE 删除**（p01..p10=3,5,8,6,3,6,1,4,7,4；无 triplet 重排）。同配置前后：strict 192→191（p01 123→124 +1，p03 4→2 −2），miss 140→185，extra 1618→1408。**改了原版后处理，不是纯原版等价；当前净效果还降了 1 个正确音。** |
| `keepDuplicatePitchNotes=true`（Kotlin 默认；官方 `remove_duplicated_symbols`） | `HomrPipeline.kt:176`；`HomrStaffParser.kt` | 同 skip/guitar 下 `--drop-duplicate-pitches` vs 不离：strict 都 190；wrong 1227→1228、miss 227→226、extra 1394→1409（+15 多音）。没有带来正确音，只改变了多余音。**Kotlin 偏离官方。** |
| `normalizeClefOctaves=true`（pipeline 写死，原版 raw 的 8vb 会折进 pitch 再留 clef） | `HomrPipeline.kt:292`、`HomrMusicXmlBuilder.kt:378` | 只在有显式 8vb 时有语义影响；本谱原版未识别 octave clef，所以不造成 0→190；但做纯原版等价模式时必须可关。 |

### 3.3 纯移植本身的残余数值差异（是真问题，不是「模型上限」）

- 之前 P2 文档 `docs/handoff/omr-homr-p2.md` 已承认「doc01 p0033，Python 372 vs Kotlin 374 token，
  LCS 98.66%」；同 staff 图像喂 Python 得同 token → 上游图像数值/几何差异导致。
- 这次逐层实测（官方 **CPU** 参考；官方默认 CoreML 见第一步）：

  - **输入/裁边/缩放**：10 页 crop offset 全 (0,0)，尺寸同；resize 全 1920×2716 **逐字节相同**。
  - **CLAHE**：与官方 CPU 差 1 灰阶的像素 p01..p10 = 2,25,8,9,3,6,26,16,16,14 / 5,214,720；
    max diff 1。**但这 1 级差不是 p02 token 差的原因**：把 Kotlin CLAHE 的 p02 精确喂进官方 Python，
    仍是 424 tokens；Kotlin 是 433 tokens。官方 ORT 降 1.20.0 后 427，仍不等于 433。
  - **segnet mask**：相对官方 1.32 CPU，10 页差 bit 数 0,1,1,0,0,0,0,1,0,2 / 5,214,720。
  - **staff 检测几何**：两边 6 staff 数量相同；但网格点数/坐标不同。例：p01 staff0 169 vs170；
    p02 staff4 161 vs167；p03 staff0 159 vs162；grid 最大 y 差 ~5.83 px、角度最大差 9°（p08/p10）。
  - **最终 token 流（Kotlin 原版开关 `--drop-duplicate-pitches`，无吉他、无 skip，对官方 CPU）**：
    只有 p01 完全一致（375/375）；LCS / maxlen = p01 1.0000, p02 .8891, p03 .9659, p04 .9809,
    p05 .9942, p06 .9773, p07 .9475, p08 .7799, p09 .9289, p10 .9313。token 数
    官方 [375,424,436,470,342,394,400,427,446,392]；Kotlin [375,433,440,467,342,396,393,425,450,393]。
  - 纯原版等价模式（无唱片吉他、无 skip、drop duplicate、**无 autoRepair**、`guitar` 只作为独立诊断另行加）
    的分数：官方 CPU+吉他=190 [123,0,4,46,4,11,1,1,0,0]；Kotlin+吉他=192
    [123,1,4,46,4,12,1,1,0,0]；**不是「一模一样」**，且 wrong/miss/extra 逐项不同
    （Kotlin 1312/140/1618 vs 官方 1311/143/1610）。仍需第四步修到严格可比。
  - 官方自己 CPU vs CoreML 默认也不同：p02 pred 341 vs333、p08 343 vs341、p10 309?（检查 strict JSON；
    `official_default` pred 3101，`official_cpu` 约 3141）。所以第四步必须**固定一个参考运行环境**
    （建议官方 `--gpu no` ORT1.32 CPU + App CPU；且记录它的 token 级 reference）。

### 3.4 第四步要做什么（尚未开始）

1. 把「纯原版等价模式」开关化，独立于吉他/去重/autoRepair/版面过滤：
   `HomrPipeline` 当前把 `normalizeClefOctaves=true` 写死（292、299），无 `autoRepair` 入参，
   `keepDuplicatePitchNotes` 默认 true；需增加显式参考模式（只在测试/对照默认）并给 CLI 一个开关。
   绝不能把这些优化混进原版对照模式的数字。
2. 修 3.3 的数值不齐：比 staff detection/dewarp 的几何（P2 文档已列 minAreaRect float32、HAL resize、
   Bowyer-Watson vs Subdiv2D 等）；考虑对齐 ORT 版本（App 1.20.0 vs 官方 1.32.0，Gradle
   `gradle/libs.versions.toml:14` / `ios/fetch_onnxruntime.sh` 与 JVM 依赖）。先以官方 CPU reference 做
   staff 图像级比较（是否「同一 staff 图 → token 一致」）。
3. 验收只在同图、同参考设置、逐页/整曲与正确/错/漏/多/时值/拍号/小节数逐项一致或超过时通过。
   **当前不通过**：总 strict 可同 (190)，但逐页 p03−2、p01/p06+1，extra/miss 也不同。
4. 步骤④没通过前，不调参数，不开始第五步「从 98→99→100」；实际当前原始识别离 98 很远，不能编造。

## 4. 可复用的文件与命令

- 主证据：`docs/quality/evidence/R207/official/{omr,run-default.log,strict-report.*,versions.txt}`；
  `app/{omr,strict-report.*,cli-staff-audit.log,cli-staff-audit/,logs/*}`；`manifest.json`。
- 诊断（**不在仓，重启后先 `ls` 确认还在**；不在就按上面命令复现）：
  - `/tmp/r207-official/venv`：官方干净环境；`/tmp/r207-official/homr-src`：官方 tag v1.0.0 源码；
    `/tmp/r207-official-cpu/`：官方 `--gpu no` 10 页 + `tokens/`；`/tmp/r207-official-cpu-guitar`：
    仅给官方输出加八度谱号的诊断；`/tmp/r207-official-guitar`：默认 CoreML 同诊断。
  - `/tmp/r207-analysis/`: `attribution.json`（所有变体分数）、`kotlin-origflags-probe/`（before/final XML）、
    `kotlin-original-tokens/`、`official-staffs/`、`kotlin-staff-info/`、`guitar-only/`、
    `guitar-skip-drop/`、`kotlin-officialflags(-guitar)/`、各类日志。
  - `/tmp/r207-official-venv...`（ort120 诊断）、`/tmp/r207-pipeline-ref/`（官方预处理参考，5 百万像素级）。
- 已加未提交诊断测试：`guitar-score/tools/omr-corpus/src/test/kotlin/.../R207HomrParityDiagTest.kt`
  （`R207_PIPELINE_REF_ROOT`/`R207_PARITY_OUT`/`R207_AUTOREPAIR_OUT` 环境变量控制，不在环境时不跑；
  含 `compareTenPagesWithOfficialPythonReferences` 与 `dumpAutoRepairResults`）。它只是诊断，不能冒充验收。
- 已加未提交 UITest：`docs/quality/harness/R207SameImagesTests.swift`。
- git 状态（新会话先看）：未跟踪 `docs/quality/evidence/R207/`、`docs/quality/harness/R207SameImagesTests.swift`、
  `tools/omr-corpus/.../R207HomrParityDiagTest.kt`、`docs/quality/R207-HANDOFF.md`。没有 R207 正式报告提交。
- 重跑严格评估（必须用同一个 `strict_compare.py`）：
  `/usr/bin/python3 tools/omr-corpus/strict_compare.py --truth docs/quality/truth/un-sueno-en-la-floresta/truth.musicxml --truth-page-map docs/quality/truth/un-sueno-en-la-floresta/page-map.json --omr-dir <10页目录> --out <报告目录>`

## 5. 新会话开场建议

“读 `guitar-score/docs/quality/R207-HANDOFF.md`、`docs/process.md`、`docs/quality/PLAN.md`，核对 git 状态。
从第三步收尾：写 R207 报告并提交，然后按交接里的 3.4 做第四步；不要重跑已完成的官方默认和 App 10 页，
不要进入第五步调参。”

（主会话的日志太大，不要把这个会话重新附上一堆长输出；需要新证据就落盘写文件，只在会话里写结论和路径。）
