# 校对页：点校验问题卡片定位到小节

2026-12-16 · T-0507 校对页

## 背景

校对页右侧的校验问题有两种形态：

- 点名了音符的问题（`TIE_PITCH_MISMATCH`、`SLUR_PITCH_SAME` 等）带 `note_id`；
- 只点名小节的问题（`MEASURE_DURATION_MISMATCH` 全是这种）没有 `note_id`，只有 `measure_index`。

此前点问题卡片只处理 `note_id`，所以真实扫描页上最常见的「小节长度与拍号不符」点了没反应，
卡片下方还显示「小节 N · 无定位」。真人修正时要自己滚小节导航去找那一小节，直接影响
N-24 的单页 3 分钟目标。

## 行为

- 新增 `IssueTarget(noteId, measureIndex)` 与
  `issueTarget(issue, eventIds, measureCount)`（`ios/app/.../omr/OmrProofreading.kt`）：
  - `issue.note_id` 仍在当前乐谱事件里 → 选中该音符；
  - 否则 `issue.measure_index` 合法 → 定位到该小节；
  - 两者都不命中 → `null`，点击无动作。
- 问题卡片（`IssueCard`）：
  - 带 `note_id` 的仍显示 `小节 N · <note_id>`，点击选中音符；
  - 只有小节号的显示 `小节 N · 点此定位`，点击走已有的「按小节选择」：选该小节最早 onset /
    最小声部的首事件，空小节只定位不选事件；选中后左侧编辑区、右栏调号/拍号都以该小节为目标；
  - 两者都没有的仍显示 `小节 N · 无定位`（原来就没有定位）。
- 没有新增按钮、入口或旧行为变化；`issueTarget` 是纯函数，界面只按它返回的目标调用
  `selectedNoteId = ...` 或 `selectMeasure(...)`。

## 验证

- `ProofreadingFlowTest` 新增 `issueTargetPrefersNoteThenFallsBackToMeasure`
  （72→73 例）：点名音符（带/不带小节号、小节号越界）、只有小节号、`note_id` 已不在当前乐谱、
  两者都没有、小节号越界且无音符，共 7 组断言；
- `:ios:app:jvmTest` 257→258，全仓 `jvmTest` 全绿；`:ios:app:compileKotlinIosArm64` 与
  `:android:androidApp:assembleDebug` 编译通过；
- Android 模拟器（sdk_gphone64_arm64 / API 36 / 2560×1600）真实点击 `C141_0-p1.jpg`
  （CollabScore 19 世纪扫描页，App 识别 25544 ms，校验 5 错 · 0 警 · 0 提，27 小节）：
  - 点之前：小节选择停在第 1/27 小节，没有「已选」行；
  - 点第一张问题卡片「小节 15 · 点此定位」→ 小节选择变为第 **15**/27 小节，出现
    `已选：n1-14-1 · 记谱 B4 · 实音 B3 · 原图框 66%,53%`，左侧编辑区随之显示该音；
  - 向下滚动问题列表，点「小节 17 · 点此定位」→ 第 **17**/27 小节，选中 `n1-16-1`（B3/B2）；
  - 截图：`assets/android-omr-issue-nav-before-2026-12-16.png`（点之前）、
    `assets/android-omr-issue-nav-measure-15-2026-12-16.png`（点之后）。

![点问题卡片前：第 1/27 小节、无选中](assets/android-omr-issue-nav-before-2026-12-16.png)
![点「小节 15 · 点此定位」后：第 15/27 小节、选中 n1-14-1](assets/android-omr-issue-nav-measure-15-2026-12-16.png)

## 顺带发现（不在本批范围）

`C141_0-p1.jpg` 是声乐 + 钢琴的两声部页（不是吉他单谱表），App 与 CLI 默认路径识别结果不同：

| 路径 | 小节 | 事件结构 | 时值错 |
|---|---|---|---|
| CLI `homr-kotlin --guitar-8vb`（`skipTabSystems=false`） | 15 小节 | `Voice` 15 小节 + `Piano` 15 小节（两声部共 210 音） | 2 条（小节 11、13） |
| App（`skipTabSystems=true` + `assumeGuitarOctaveClef=true`） | 27 小节 | 单个 `Piano` 声部 186 音（保存的 MusicXML） | 5 条（小节 15–19） |

用 JVM `HomrPipeline` 对同一张图复跑：`skipTabSystems=true` 得到 1 个声部、27 小节、186 音
（与 App 保存的文件一致），`skipTabSystems=false` 得到两个声部各 15 小节、210 音。也就是说差异来自
App 现有的 P3「跳过 TAB 系统」策略，不是本批改动，也不是 App 与 core 的版本差异。该策略对
多声部非吉他页面会丢掉一个声部并改变小节划分；吉他的单声部页不受这一例影响，但
T-0008/T-0507 里按 CLI 口径算的真实老扫描数字是否适用于 App 口径，需要下一批用
`skipTabSystems=true` 重跑 10 页真实老扫描后判断。

> 已在下一批（第 46 批）修复并验证：`skipTabSystems` 只涂 TAB、UNKNOWN 保留，并加六线组
> 符干判据。10 页真实老扫描 App 路径从 F1 0.751 回到 0.9978，C141 在 Android 模拟器
> 识别为 15 小节 / 210 音。见 `docs/handoff/omr-tab-skip.md`、ADR-074。

## 限制

- 只有带合法 `measure_index` 的问题能回退到小节定位；两者都没有的问题仍无法定位；
- 定位到小节后选中的是该小节首事件，不一定是最相关的那个音；时值/音符仍需在编辑区手工改；
- 没有「上一条/下一条问题」按钮，问题列表仍需滚动；
- iPad 真机仍锁屏未点验；iOS 模拟器未做自动化点击；手机窄屏未走查。
