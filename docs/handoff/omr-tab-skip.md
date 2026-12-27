# 真实页的 TAB 跳过：UNKNOWN 不能涂白，六线谱要认符干

2026-12-16 · T-0507（homr P3 版面/预处理）

## 背景

App 的识别入口（`PageRecognition.ios.kt` / `PageRecognition.android.kt`）一直开着
`skipTabSystems = true`：进 CLAHE/segnet 之前用 `LayoutDetector` 找版面，把「不是
五线谱」的系统带涂白，守住「TAB 不识别、TAB 只由算法生成」的红线。原实现调用
`notationOnlyPage`，把 `TAB` 和 `UNKNOWN` 一起涂白。

上一批（`omr-issue-measure-navigation.md`）在真实页 `C141_0-p1.jpg` 上发现 App 与
CLI 默认路径的识别结果差很多：App 得 1 声部 27 小节 186 音，CLI 得 2 声部各 15 小节
共 210 音。本批给 `omr-corpus homr-kotlin` 加了 `--skip-tab-systems` 复现 App 路径，
并把这套策略放到 10 页真实老扫描和 138 页真实出版吉他谱上复核。

## 发现

### 1. UNKNOWN 涂白会整段丢音

10 页真实老扫描里有 4 页的版面检测把真正的五线谱判成 `UNKNOWN`（4–6 线组，线没检全）。
App 路径把这 4–6 线系统带涂白，识别结果随之崩掉：

| 页 | 默认（不涂） | 旧 App 路径（TAB+UNKNOWN 涂白） |
|---|---|---|
| Mister Gallagher p1 | 336 音，F1 1.000，22/22 小节 | 275 音，F1 0.340，6/22 小节 |
| Taint So Honey p1 | 273 音，F1 1.000，18/18 | 203 音，F1 0.853，14/18 |
| Taint So Honey p4 | 291 音，F1 1.000，18/18 | 269 音，F1 0.207，18 个对 0 |
| C141_0-p1 | 210 音，F1 0.995，14/15 | 186 音，F1 0.414，3/15 |

10 页合计（审计真值）：旧 App 路径真值 2450 / OMR 2263 / 命中 1770 / F1 **0.751** /
对齐 F1 0.915 / 严格小节 0.622 / 命中时值 0.959；默认与修复后均为 OMR 2455 /
命中 2447 / F1 **0.9978** / 对齐 F1 0.9978 / 严格小节 149/156 / 命中时值 0.9869。

UNKNOWN 组里不只有真谱表（也可能是纯 TAB 页里的低线组），但 homr 自己有能力忽略
它们；一律涂白代价太大。UNKNOWN 不是「一定不是五线谱」，只是「版面检测没把握」。

### 2. 六线组不一定是 TAB

`LayoutDetector` 按线数分类：5 线 NOTATION、6 线 TAB。密集吉他记谱（连续 32 分音符）
里的**符梁**在逐行扫描里也是一条几乎通栏的横线，与 5 条谱线等距，合成 6 线组 ——
不少其实一张 TAB 都没有的纯五线谱页被判成 TAB。

真实出版谱 138 页（`/tmp/fingering-survey/pages`，300 dpi）版面抽样里含 TAB 的 10 页
有 4 页其实是纯五线谱：

| 页 | 本批前（NOTATION / TAB / UNKNOWN） | 实际内容 |
|---|---|---|
| doc13-p0008 | 0 / 4 / 2 | 纯五线谱，6 个系统都是 32 分音符练习 |
| doc13-p0015 | 4 / 1 / 1 | 纯五线谱 |
| doc12-p0010 | 6 / 1 / 1 | 纯五线谱（《Recuerdos de la Alhambra》） |
| doc00-p0061 | 6 / 1 / 1 | 纯五线谱（另有一个 pitch=7 的鬼影 6 线组，输出无影响） |

doc13-p0008 用旧 App 路径（TAB+UNKNOWN 涂白）整页 6 个系统全被涂白；只改「UNKNOWN
不涂」后仍涂掉 4 个真谱表，识别从 6 谱表 351 音掉到 2 谱表 112 音。所以 UNKNOWN 修复
之外还要防止 6 线组误判。

## 修复

1. `core/omr/PageLayoutOps.kt` 新增 `tabOnlyPage(image, layout)`：只涂白 `StaffKind.TAB`，
   `NOTATION` 与 `UNKNOWN` 原样保留。`HomrPipeline` 的 `skipTabSystems` 默认改用它；
   `notationOnlyPage` 保持原语义（oemer 老管线与测试不变）。
2. `LayoutDetector` 分类 6 线组时加「符干列」判据：在谱线上下各一线距内，逐列取最长
   连续暗像素，长度落在 `[2.2, 3.8] × 线距` 的列数。真 TAB 只有数字（≤1.5 倍）和通高
   小节线（≥4 倍），实测最多 27 列；被符梁误判成 6 线的五线谱有大量符干，实测 49 列起。
   超过 `LayoutConfig.tabMaxStemColumns = 40` 判 NOTATION，否则 TAB。
3. `HomrPipeline` 新增 `skipUnknownSystems` 开关（默认 false，仅诊断旧 App 行为）；
   `omr-corpus homr-kotlin` 新增 `--skip-tab-systems`（App 路径）与
   `--skip-unknown-systems`（旧行为；需配合前者）。

## 验证

### 10 页真实老扫描（审计真值，`--skip-tab-systems`）

| 口径 | OMR 音符 | 命中 | F1 | 对齐 F1 | 严格小节 | 命中时值 |
|---|---:|---:|---:|---:|---:|---:|
| CLI 默认（同基线 `omr-b37`） | 2455 | 2447 | 0.9978 | 0.9978 | 149/156 | 0.9869 |
| 旧 App 路径（TAB+UNKNOWN 涂白） | 2263 | 1770 | 0.751 | 0.915 | 0.622 | 0.959 |
| 修复后 App 路径（只涂 TAB） | 2455 | 2447 | 0.9978 | 0.9978 | 149/156 | 0.9869 |

修复后逐页与基线 `report-audited` 完全一致。该 10 页没有吉他页，CLI 复跑未开
`--guitar-8vb`（App 的 8vb 是吉他省写规则，对声乐/钢琴页不适用）。复核脚本：
`tools/omr-corpus/compare.py --corpus /tmp/omr-public-real/corpus --truth /tmp/omr-public-real/truth-audited --omr <out> --out <report>`。

### 138 页真实出版谱版面抽样（同一批页面、同一命令）

| 时点 | NOTATION | TAB | UNKNOWN | 含 TAB 的页 |
|---|---:|---:|---:|---:|
| 本批前 | 761 | 33 | 43 | 10 |
| 本批后 | 767 | 27 | 43 | 7 |

6 个被误判的六线系统（doc13-p0008 ×4、doc13-p0015 ×1、doc12-p0010 ×1）回到 NOTATION；
27 个真 TAB 系统（doc03 的 6 页 + doc00 的鬼影组）仍判 TAB。含 UNKNOWN 的 35 页不变——
新策略下这些系统不再被涂白，但 138 页没有逐音真值，本批只证明「不再整段涂白」，
不声称逐页识别变好多少。

### 真实页识别抽查（`homr-kotlin --guitar-8vb --skip-tab-systems`）

| 页 | 版面后 | 默认不涂 | 修复后 App 路径 |
|---|---|---|---|
| doc13-p0008 | 4 NOTATION / 2 UNKNOWN | 6 谱表 351 音 | 6 谱表 351 音（一致） |
| doc13-p0015 | 5 NOTATION / 1 UNKNOWN | 6 谱表 319 音 | 6 谱表 319 音（一致） |
| doc12-p0010 | 7 NOTATION / 1 UNKNOWN | 7 谱表 420 音 | 7 谱表 420 音（一致） |
| doc00-p0061 | 6 NOTATION / 1 TAB(鬼影) / 1 UNKNOWN | 7 谱表 410 音 | 7 谱表 410 音（一致） |
| doc03-p0024（真五线谱+TAB） | 5 NOTATION / 5 TAB | 8 谱表 183 音（含 3 个空 TAB 谱表） | 5 谱表 183 音（TAB 被涂白，音符数不变） |
| doc03-p0001（真五线谱+TAB） | 2 NOTATION / 5 TAB / 1 UNKNOWN | 8 谱表 199 音（2 声部，含 TAB 多读的 28 音与 4 个多出谱表） | 4 谱表 171 音（真五线谱，TAB 假音被去掉） |

doc03 两页是真实「五线谱在上、TAB 在下」的对照页（900×1272），开 `--guitar-8vb`；
不涂 TAB 时 homr 会把 TAB 当成额外谱表并读出假音（doc03-p0001 多 4 个谱表 28 音），
说明跳过 TAB 仍有必要，只是不能把所有 6 线组都当 TAB。

### App（Android 模拟器）

`sdk_gphone64_arm64 / API 36 / 2560×1600`，装新 debug 包，文件选择 `C141_0-p1.jpg`
（上一批 App 识别为 27 小节 / 186 音 / 5 错）：

- 本次「识别前检查 → 开始识别」后，校对页显示 **第 1/15 小节**、**谱面音符 210 个 ·
  休止 17 个**、**校验 1 错**（小节 11 长度 1560 tick，与 6/8 要求的 1440 不符），
  识别耗时 29949 ms；与 CLI 默认路径的 15 小节 / 210 音结构一致，上一批的单声部 27 小节
  不再出现。
- 与 CLI 的一个小差异：同一页 CLI 输出经 `score-lint check` 是 2 条时值错（小节 11、13），
  App 校验显示 1 条（小节 11）。用 `--skip-tab-systems --guitar-8vb` 完全复现 App 的参数组合
  后仍是 2 条，说明差异不在 8vb 开关；更可能是 App（BitmapFactory）与 CLI（ImageIO）
  对同一 JPEG 的解码像素差。本批未定位，留待下一批查。
- 截图：`assets/android-omr-tab-skip-c141-2026-12-16.png`（页面为公版 CollabScore 扫描）。

### 测试

- `PageLayoutOpsTest` 新增 2 例（258→260）：
  `tabOnlyPageWhitensTabButKeepsNotationAndUnknown`（TAB 涂白、NOTATION 与 UNKNOWN 保留）、
  `sixLinesWithStemsAreNotationNotTab`（6 线+密集符干判 NOTATION，TAB-only 视图不涂白）。
- `:core:omr:jvmTest` 260、`:tools:omr-corpus:test` 19、`:ios:app:jvmTest` 258、
  全仓 `jvmTest` 1552 项 0 失败；`:ios:app:compileKotlinIosArm64` 与
  `:android:androidApp:assembleDebug` 编译通过。
- G0：见 `agents/status.yaml` 的本批提交号。

## 限制

- 符干列阈值是启发式的：判据只看 6 线组，10 页老扫描 + 6 页真实吉他页标定，
  真 TAB 的最高值 27 与误判页的最低值 49 之间取了 40；换分辨率/印刷风格可能漂移。
- **带印刷符干（节奏符干）的 TAB** 也会出现大量符干列，可能被判成 NOTATION 而不跳过；
  本机样本里没有这种 TAB 页，未验证。
- 保留 UNKNOWN 意味着纯 TAB 页里被版面判成 UNKNOWN 的低线组会进 homr。homr 通常读不出
  这些组（doc00-p0061 的鬼影组无影响），但没有逐页真值证明不会产生杂音。
- 138 页只有版面统计，没有逐音真值；本批评的是「别再误涂真五线谱」，不是准确率。
- iPad 真机/模拟器与手机窄屏本批未走查；仅 Android 模拟器 + JVM 验证。
- App 与 CLI 的 C141 校验条数差异（1 vs 2）未定位。

## 关联

- ADR-074（homr 跳过 TAB 只涂 TAB、六线组先认符干）
- `docs/handoff/omr-layout.md`（版面检测规则与 138 页抽样）
- `docs/handoff/omr-homr-p3.md` §1.5（skipTabSystems 原始设计）
- `docs/handoff/omr-public-real.md` §8（10 页真实老扫描审计口径）
- `docs/handoff/omr-issue-measure-navigation.md`（发现问题的上一批）
