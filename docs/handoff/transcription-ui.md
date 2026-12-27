# 转谱出口接入 App（T-0506 / T-0508 装配，2026-12-15）

> 把 T-0506 已经做完的「演奏 → 单声部 MusicXML」接到实时校准的练习报告页上：
> 一次练习结束后，可以把这次听到的音导出成可编辑谱面并存入用户曲库。

## 1. 改了什么

- `PracticeController`（`ios/app/.../practice/PracticeController.kt`）：采集线程的起音/音高回调里
  同时记录 `OnsetEvent` / `PitchResult`（不可变列表整体替换，`@Volatile`）；每次 `start()` 清空。
  收尾后通过 `recordedOnsetEvents()` / `recordedPitchResults()` 读取；`heardNotes()` 走核心
  `ScoreTranscriber.pairDetections` 做配对。
- 新增 `ios/app/.../practice/PracticeTranscription.kt`：
  - `transcribe(onsets, pitches, title)`：只把「起音 + 已检出音高」配对，配对不上的起音不猜成音符；
    没有可用音时抛原因。
  - `exportToLibrary(onsets, pitches, title, library)`：转谱 → `MusicXmlWriter` → 用户曲库。
  - **score_id 改为检测结果的内容哈希**（`mx-` + sha256(起音/音高/标题) 前 32 位）。核心转谱默认
    `scoreId = "transcription"`，直接入库会把每段录音写成同一首；内容哈希让重复导出同一段幂等、
    不同演奏各成一条。
- `App.kt` 练习报告页（`PracticeSidePanel` 的 `PracticeReportView` 下方）新增**「转谱出口（单声部）」**：
  「导出转谱到曲库」按钮 → 后台转谱并入库 → 显示「已保存到曲库：标题（N 小节 / N 个音）」；
  `needsReview` 时把原因逐条列出（拍速是估的、有音没落在网格上、有和弦/复音、有音被丢弃），
  失败显示红色原因。新增曲目通过 `onScoreSaved` 回调立刻刷新曲库列表。
- 不改契约、不改 core 转谱算法（沿用 T-0506 的既有测试）。

## 2. 行为与边界

| 项 | 行为 |
|---|---|
| 输入 | 本次练习（`start()` 到 `finish()`）的起音 + 已检出音高；配对容差 0.25 s |
| 输出 | 单声部 `Score` → MusicXML，`review_status=pending`，C 大调 + 升号拼写，无指法 |
| 保存 | 进用户曲库（`Documents/Library/<score_id>.musicxml`），曲库列表即时刷新 |
| 降级明示 | `TranscriptionReport.needsReview/reviewReasons` 原文显示；不静默降级 |
| 无音 | 「转谱失败：这段练习没有可用的起音 + 音高，无法转谱」，不写空谱 |
| 断音/休止 | 不检测（T-0506 已知限制：时值取到下一个起音） |
| 复调 | 同一时刻多音写成和弦，提示「需要人工校对」，不区分声部 |

## 3. 验证

| 项 | 结果 |
|---|---|
| `PracticeTranscriptionTest`（新增 3 个） | ① 4 个起音+音高 → 导出 → 入库 id 为 `mx-` 内容哈希、标题正确、写出的 MusicXML 重新解析后非休止音符数 = `writtenEvents`；② 全部音高未检出 → 抛「无法转谱」；③ 起音与音高窗相差 1 s（>0.25 s）→ 抛「无法转谱」，不猜音 |
| `:ios:app:jvmTest` | **108 tests / 0 failed**（105 → 108） |
| `:ios:app:compileKotlinIosArm64` / `:android:androidApp:assembleDebug` | 通过 |
| 模拟器 | `--open sor-op60-no1-c-major --practice` 打开校准侧栏正常（`assets/ios-practice-panel-2026-12-15.png`）；模拟器无实时麦克风，无法产出报告，转谱按钮只在报告出现后显示，故未在模拟器点击 |

## 4. 仍缺（不粉饰）

- 转谱草稿进入曲库后只能看谱/改指法，不能在 App 里逐音改音高/时值；需要等「校对」入口覆盖曲库曲目。
- 不检测休止/断音、不判调号、不写指法、复调不真解析（都是 T-0506 的既有边界）。
- 没有本地录音落盘（`audio_ref` 仍为 null），转谱只在本次会话内进行；重启 App 不能重导上一次练习。
- 真实麦克风下的转谱质量待真实录音验收（T-0508/T-0007 的同一批真机缺口）。
