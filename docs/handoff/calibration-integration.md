# 校准集成、调延迟与端到端验收（T-0508）

> 角色 A8（集成）+ A5（核心会话）/A4（iPad 装配）。落盘时间：2026-12-14。
> 结论先行：**实时校准已接进 iPad 外壳**（「校准」模式：边弹边听、光标跟随、结束后报告）。
> 合成测试集（含 5 处错音 + 3 处漏音 + 2 处多音）上：**错误检出 10/10 = 100%**、
> **正确音误报 0/12 = 0%**，起音到判定/光标**最大 0.1124 s、均值 0.1064 s**（音频流时间，
> 不含屏幕刷新与真机声学延迟）。
> **不能宣称真机验收完成**：没有 iPad 真机麦克风录音，T-0007 的声学延迟仍未测；10 分钟真实
> 演奏跟随、练习结束页「忽略误报」按钮、转谱导出入口仍未做（见 §5）。

## 0. 一句话结论

`PracticeSession` 把「起音先到、音高晚约 100 ms」的实时流做了有界缓冲与配对，
`PracticeController` 把它接到 `AudioCaptureSession` 与校准器；等待音高是延迟的唯一新增项，
等不到音高就按超时判 UNDETERMINED（不拿节奏正确冒充音高正确）。报告页用
`PracticeDigest` 显示正确率、逐小节色块与建议，谱面上画实时光标与错音/漏音标记。

## 1. 本次交付

| 文件 | 内容 |
|---|---|
| `core/audio/…/PracticeSession.kt` | `PracticeSession` / `PracticeSessionConfig` / `PracticeLiveSnapshot` / `PracticeResult`：起音入队、音高配对、超时补投、收尾生成报告；`ignoreErrors` / `correct` 透传校准器 |
| `ios/app/…/practice/PracticeController.kt` | `PracticeController` + `PracticeUiState`：把采集会话的起音/音高/块时钟接到 `PracticeSession`；开始/结束/严格度切换；采集失败不崩 |
| `ios/app/…/audio/AudioCapture.kt` | 新增 `setOnsetListener` / `setPitchListener`；块回调改到本块起音/音高分析之后（实时补投不能抢在音高到达之前） |
| `ios/app/…/ScoreDocument.kt` | `ScoreDocument.secondsPerTickHint`：谱面速度 → 校准器冷启动的「秒/tick」提示（契约 `LinearTimeline` 不带 tempo） |
| `ios/app/…/EditHost.kt` | `practiceTimeline()`：只把展开时间轴交给控制器，界面仍读不到时间轴（F-04） |
| `ios/app/…/App.kt` | 「校准」工具条按钮；`PracticeSidePanel`（实时计数 / 结束报告）；谱面实时光标与错音/漏音标记；`--practice` 启动参数；进入校准时暂停播放并收起编辑/批注 |
| `ios/app/…/MainViewController.kt` | 解析 `--practice` |
| `ios/app/…/commonTest/…/practice/PracticeEndToEndTest.kt` | 合成测试集端到端（2 条）+ 采集失败/空会话/严格度锁定（3 条） |
| `core/audio/…/commonTest/…/PracticeSessionTest.kt` | 5 条：流式=批处理、音高未到不下结论、超时与迟到音高、收尾幂等、人工纠正进最终报告 |
| `docs/handoff/assets/calibration-mode.png` | 模拟器实测截图：`--open sor-op60-no1-c-major --practice` |

## 2. 实时链路怎么接的

```
麦克风块 → AudioCaptureSession（降噪/分块/T-0502 起音/T-0503 取窗音高）
            ├─ onsetListener  → PracticeSession.onOnset   （先扣住，等音高）
            ├─ pitchListener  → PracticeSession.onPitch   （按时间配对后 feed 校准器）
            └─ chunkListener  → PracticeSession.advanceTo （每块结束推进音频时钟，超时补投）
```

### 2.1 为什么要在 PracticeSession 里缓冲音高

T-0504 的校准器是批处理接口：`feed(onsets, pitches)` 一次要拿到起音**和**它的音高。
实时链路上，`PitchTracker` 在起音后等 30 ms 再取 70 ms 窗，音高结果约在**起音后 100 ms**
才到。直接投起音就会永远缺音高，所有音只能判 UNDETERMINED；而只投起音又会让「节奏对」
被算成「音对」。所以 `PracticeSession`：

1. 起音先入 `pending`（最多 32 条）；对应音高到达立刻 `feed(onset, [pitch])`；
2. 等满 `pitchWaitSeconds`（默认 **0.12 s**，与 `CalibratorConfig.pitchPairingSeconds` 对齐）
   仍没有音高 → 只投起音，校准器判 UNDETERMINED 并排除在正确率之外；
3. `advanceTo` 由**每块结束**的块时钟推进，负责第 2 步；`finish()` 把剩余 pending 全部按
   超时投递再收尾（幂等）；
4. 配对不上的迟到音高直接丢弃，**不会再造第二条判定**；投递顺序严格按起音时间升序
   （校准器要求 `time_seconds` 单调不减、光标不倒退）。

### 2.2 「调延迟」调了什么

| 项 | 值/做法 | 说明 |
|---|---|---|
| 音高等待上限 | `pitchWaitSeconds = 0.12 s` | 正常路径在音高到达时立即投递（实测起音→判定均值 0.1064 s / 最大 0.1124 s）；超时路径才吃满 0.12 s |
| 块回调时机 | 从「本块起音之前」移到「本块起音/音高之后」 | 否则 `advanceTo` 会在音高刚凑满同一块时先补投成 UNDETERMINED，白等 100 ms |
| 采样块 | 512 帧（44.1 kHz ≈ 11.6 ms） | 实测最大延迟里的量化部分 ≈ 1 块 |
| 严格度 | `STRICT/STANDARD/LENIENT` 只影响下次开始的判定容差 | 进行中/等待首块时锁定（同一遍报告不混用两套容差） |
| 声学/显示延迟补偿 | **未做** | 校准器以第一个匹配为锚点，固定声学延迟会被锚点吸收；要验收的是「起音→判定/光标」是否达标。硬件延迟本身属 T-0007，无真机不伪造 |

与 N-14 预算的对照（设计文档 §11.2）：

| 环节 | 预算 | 本次实测 | 结论 |
|---|---|---|---|
| 采集回调 | ≤20 ms | 未测（结构估计：IO 缓冲 5 ms + 引擎报告，自检页显示） | ⬜ 待真机 T-0007 |
| 起音检测 | ≤60 ms | 检测延迟 ≤1 hop（5.8 ms）+ FFT 处理 0.03 ms（T-0502）；本次合成链路端到端已含在 0.1124 s 内 | 🟡 算法段达标，无真机 |
| 音高判定 | ≤120 ms | 窗 30 ms + 70 ms = 0.10 s（T-0503）；起音→判定最大 0.1124 s | 🟡 算法段达标 |
| 光标推进 | ≤150 ms | 在同一时刻判定（音频流时间）统计：最大 0.1124 s；**不含**界面刷新与声学延迟 | 🟡 算法段达标 |
| 即时对错反馈 | ≤250 ms | 同上：最大 0.1124 s（不是另一条链路） | 🟡 算法段达标 |
| 递增对齐耗时 | ≤8 ms/音 | T-0504 实测 0.87–1.40 µs/音 | ✅（jvm） |
| 报告生成 | ≤2 s | `finish()` O(n) 一次汇总；本次 20 音报告即时返回（测试总耗时含音频处理 2 s 内） | ✅（合成） |

## 3. 端到端验收（合成测试集）

**测试集**（照设计文档 §18.4/§21.4 的「合成测试集」做法，可自动重跑）：
20 个四分音符（E 小调片段，MIDI 52–60），120 BPM、4/4、5 小节，每音 0.5 s，
前置 0.15 s 静音，44.1 kHz 单声道 512 帧块，共 **961 块 ≈ 11.16 s** 音频。
拨弦为 4 ms 起振 + 指数衰减（10/s）的合成音。注入：

- **5 处错音**：第 2/6/10/14/18 个音弹高 3 个半音；
- **3 处漏音**：第 4/11/16 个音不弹；
- **2 处多音**：第 7、13 个音之后 0.25 s（半拍内）各多弹一下。

链路：合成 PCM → `PracticeController`（产品默认降噪配置）→ `AudioCaptureSession`（真实
`GuitarAudioAnalyzer` 起音 + `PitchTracker`）→ `PracticeSession` → `CalibratorImpl` → 报告。

### 3.1 结果

| 指标 | STANDARD | STRICT |
|---|---|---|
| 谱面总音数 / 已判定 | 20 / 20 | 20 / 20 |
| 正确 / 错音 / 漏音 / 多音 / 无法判定 | 12 / 5 / 3 / 2 / 0 | 12 / 5 / 3 / 2 / 0 |
| 正确率（`correct/(judged−undetermined)`） | 0.60 | 0.60 |
| 错误检出 | **10/10 = 100%**（错音 5/5、漏音 3/3、多音 2/2） | 同左 |
| 正确音误报 | **0/12 = 0%** | 0/12 |
| 起音→判定/光标延迟（最大 / 均值 / 样本） | **0.1124 s / 0.1064 s / 17** | 0.1124 s / — / — |
| 末光标线性序号 | 19（停在最后一个音） | 19 |

口径：
- **检出率** = （判为 WRONG_PITCH 的错音 + 判为 MISSED 的漏音 + 非 UNDETERMINED 的 extra_notes）/ 10；
- **误报率** = （正确演奏的音被判 WRONG 或 MISSED）/ 12 个正确音；
- **延迟** = 该音判定首次出现在实时快照时的块结束时刻 − 该音的合成起音时刻（含检测、取窗、
  音高分析、按块量化与配对；不含屏幕刷新与声学路径）。

正确率只有 60% 是**按设计注入的错误**（5 错 + 3 漏 / 20 音），不是链路错误：
12 个应当判对的音全判对，5 个错音全判错、3 个漏音全判漏、2 个多音全计入。

### 3.2 测试与复现

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
# 会话缓冲/配对/收尾的 5 条用例
./gradlew --console=plain :core:audio:jvmTest --tests "com.guitarscore.core.audio.PracticeSessionTest"
# 端到端 2 条 + 采集失败/空会话/严格度锁定 3 条
./gradlew --console=plain :ios:app:jvmTest --tests "com.guitarscore.app.practice.*"
# 上面的 println 汇总在 ios/app/build/test-results/jvmTest/TEST-…PracticeEndToEndTest.xml
```

本次测试计数：`core/audio` 104 → **109**（+5）；`:ios:app` 70 → **76**（+6：2 端到端 +
3 控制器失败态 + 1 `--practice` 参数；`ScoreDocumentBuilderTest` 顺带断言每个黄金集的
`secondsPerTickHint` 为合法正值）。模块 jvm 测试全绿。
iOS 模拟器 framework 编译通过（`:ios:app:compileKotlinIosSimulatorArm64`），
`ios/build_app.sh` 出 debug 包并在 iPad Pro 13-inch (M5) 模拟器上启动到校准模式截图。

![校准模式（未开始）](assets/calibration-mode.png)
*`--open sor-op60-no1-c-major --practice`：谱面 + 右侧校准栏（严格度、开始按钮、说明）*

### 3.3 界面状态

- 「校准」工具条按钮进入/退出侧栏；进入时暂停整页播放、退出编辑/批注（三者互斥）；
- 进行中：当前小节、已判定/正确/错/漏/无法判定/等待音高、起音与音高计数、最近一条判定；
  降级（轮指/快速分解）显式提示；谱面画蓝色实时光标与红/橙错音/漏音圆点，光标换页自动翻页；
- 结束后：正确率大数字、计分口径说明、错/漏/多/无法判定计数、逐小节色块（绿=无问题、
  棕=仅证据不足、红=有错漏）与最少 1 条 / 最多 4 条建议；「再练一次」清空报告重新开始；
- 采集错误（权限被拒/无输入）在侧栏显示原因并给「重试」，不崩溃、不阻塞看谱。

## 4. 阶段 4 验收判据对照（§21.4）

| 判据 | 现状 | 证据 / 缺口 |
|---|---|---|
| 连续含反复完整曲目光标不脱轨、不跳回，跟随延迟 ≤150 ms | 🟡 算法段 | 合成 20 音全部按序判定、末光标 19、最大 0.1124 s；未做含反复的整曲实时音频跟随 |
| 弹错不打断：不停光标、不弹窗、不中断采集 | ✅ 设计+测试 | 5 处错音与 3 处漏音后其余 12 音全部继续判对；错误只写入快照 problems 并由谱面标记；无弹窗/提示音路径 |
| 合成测试集 5 错 3 漏 2 多：检出 ≥80%、误报 ≤15% | ✅ | 10/10 = 100%，0/12 = 0%（jvm 合成测试集，非真机） |
| 自由速度 ±30% 正确对齐 | 🟡 | T-0504 合成测试 ±25% 速度波动 1200 音 1.00；本次实时链路未做变速压力测试 |
| 置信度 <0.6 不计入正确率 | ✅（旧用例） | T-0504/T-0505 用例；本次 `missing_pitch_flushes_as_undetermined` 断言无证据时 accuracy=null（分母 0） |
| 用户可忽略误报、忽略后不重复提示 | 🟡 核心已有，界面未接 | 校准器 `ignoreErrors` 与报告 `ignored_error_note_ids` 已测（T-0505）；`PracticeController.ignoreErrors` 已透传，但报告页没有点忽略按钮 |
| 错误定位到小节/音符 | ✅ 数据层，🟡 交互 | `per_note` 带 `measure_index`/`linear_index`，谱面有标记、报告有逐小节行；未做点错误跳到谱面对应音 |
| 转谱出口经手型连续性优化 | 🟡 旧卡已交付 CLI | T-0506 `score-lint transcribe` 已做弦品连续性；App 里的「导出转谱」入口未接 |

## 5. 缺口（不许省略）

1. **真机录音未验收**：iPad Pro 模拟器没有可用麦克风（`--audio-check-start` 显示无输入），
   校准模式截图只到「未开始」；实时 UI 光标/报告的运行态只在 jvm 合成链路验证，没有真机
   录音截图或录屏。
2. **声学延迟未测**：N-14 的采集/回放/蓝牙延迟与 T-0007 仍缺口；0.1124 s 是音频流内部时间，
   不含硬件采集与屏幕刷新；结构估计（~7–12 ms）不是实测。
3. **阈值仍未在真实尼龙弦录音上标定**：起音置信度（重叠拨弦 0.50–0.54 → UNDETERMINED）、
   音高置信度与音分门限都沿契约默认值；T-0502/T-0503/T-0505 文档里的「T-0508 标定」未做。
4. **10 分钟真实音频跟随未跑**：T-0504 的 1200 音、10 分钟、±25% 速度波动是手写事件流上的
   模拟；实时链路的块时钟/缓冲溢出/内存长期稳定性没有实测。
5. **和弦/复调限制同 T-0504**：一次拨弦一个起音、一个音高；和弦里只判听到的那个音，其余
   UNDETERMINED；`chord_missing_note` / `sustain_short` / `slide_ornament_anomaly` 仍未产出。
6. **界面未接的操作**：手工纠正按钮、点击错误定位到谱面；练习记录/录音落盘也未接（契约字段 `audio_ref` 仍为 null）。
   忽略误报已接（实时面板「把最近一条错音记为误报」）；转谱导出已接（报告页「导出转谱到曲库」，2026-12-15，见 `transcription-ui.md`）。
7. **严格度只在开始时生效**：运行中锁定是刻意的（不混用容差），但用户想中途换档需先结束。
8. **鸿蒙外壳没有校准模式**：鸿蒙属 T-0601；安卓外壳已接（Android AudioRecord，Pixel Tablet 模拟器通过，真实平板未验）。

## 6. 下一步接哪里

- 真机（或能用的外接麦克风）跑 `--practice`：记录权限弹窗、真实采样率/块时长、起音与音高
  置信度分布、10 分钟连续跟随与内存；把结构延迟换成实测并决定 ADR-005 是否转「已接受」。
- 用真值录音标定起音/音高门限；在报告页加「忽略此误报」「纠正判定」并回写报告。
- 转谱出口已接进 App（2026-12-15，报告页「导出转谱到曲库」，见 `transcription-ui.md`）；后续补人工修订、本地录音回放转谱。
