# 播放与光标跟随（T-0401）

> 交接对象：**A4**（外壳继续接踏板/演奏模式）、后续实时校准（T-0504/T-0505）、做真机验收的 A0。
> 落盘：2026-12-14。数字全是本机实测（命令在 §7）；「未做」的地方写「未做」。

## 0. 一句话结论

播放器 + 光标已经是一条**真能响、光标跟着声音走**的链路：

- `PlaybackPlanBuilder` 把 `Score + LinearTimeline` 变成按演奏时间排好的事件表（含反复的每一遍、`tempo_map` 速度积分）；
- `PlaybackAudioSynth` 把事件表合成成 16-bit 单声道 WAV（Karplus–Strong 拨弦占位音源，无采样文件、无第三方许可）；
- `PlaybackPlayer` 的**光时刻永远从音频时钟读**（AVAudioPlayer.currentTime），不按帧数累加，所以暂停/降速/循环都不会越走越偏；
- iPad 外壳曲库页 → 看谱页新增「播放/暂停、速度、循环」三个按钮，谱面上画一条红色光标线；
- 模拟器实测：`--autoplay` 启动后 3 s 与 8 s 两张截图光标从第 4 音推进到第 3 小节；CoreAudio 日志确认 22.05 kHz / 单声道 / Int16 的 AudioQueue 正在播放；
- `:ios:app:jvmTest` **31 tests / 0 failures**（新增 17 条：计划 7、播放器 6、音源 3、autoplay 参数 1）。

![播放中 3s](assets/ios-playback-start.png)
![播放中 8s](assets/ios-playback-cursor.png)

> 两张图是同一页在播放后第 3 秒与第 8 秒的截屏（指令 §5）；光标红线只改了位置，谱面坐标没有第二套。

## 1. 做了什么、对应哪条约束

| 约束 / 需求 | 落点 |
|---|---|
| 光标横向位置只能来自 `LayoutResult.eventX`（F-04 / H5） | 光标层 `x = layout.eventX(linearIndex) * scale`；没有任何按时间比例算 x 的代码 |
| 光标 y 落在该行 | 线性序号 → 行号在装载时建表（`cursorSystems`），取该行 `y_top..y_bottom` |
| 反复曲目顺序正确 | `PlaybackPlanBuilder` 用展开后的 `LinearTimeline`（每遍一条事件）；`onset_tick - source_event.onset_tick` 还原每一遍小节的起点，反复段每遍都按原谱的速度重新计时 |
| 光标与音频时钟 ≤16 ms | 光标在 **Canvas 的 draw 回调里**直接读 `PlaybackPlayer.cursorLinearIndex()` → `AVAudioPlayer.currentTime`；不是按帧计数推算，帧丢失/卡顿不会累积误差 |
| 暂停/降速不脱节 | 时钟来自音频位置本身；半速 1 s 音频只走 0.5 s 原速时间，光标自然变慢 |
| 速度与循环、逐步提速 | `PlaybackPlayer.setRate`（0.25–2×）+ `setLoop(loop, speedUpStep, speedUpMaxRate)`；每绕回起点一次速率 +0.05×，封顶 1.0× |
| 不把 `LayoutResult` 当权威、不落盘 | 播放计划是派生物，每次打开重算（ADR-006）；`ScoreDocument` 仍不持有 `Score`/`LinearTimeline` |
| 不在主线程算 | 时间表构建在 `ScoreDocumentBuilder.build`（后台）；WAV 合成在 `Dispatchers.Default`；主线程只装播放器、读时钟 |

## 2. 模块结构（只动 `ios/app/` 与 `docs/handoff/`）

```
ios/app/src/commonMain/kotlin/com/guitarscore/app/
  playback/PlaybackPlan.kt       事件表 + 时间换算 + cursorLinearIndexAt（纯函数，可测）
  playback/PlaybackAudioSynth.kt  Karplus–Strong 合成 → WAV 字节（纯 Kotlin common）
  playback/PlaybackPlayer.kt      状态机 + 音频时钟驱动光标 + 循环/提速（无平台依赖）
  ScoreDocument.kt               新增 playback / cursorPages / cursorSystems（派生，不存 Score）
  App.kt                          ReaderScreen 播放控件、光标 Canvas、--autoplay 调试开关、每帧刷新
ios/app/src/iosMain/.../playback/PlaybackAudio.ios.kt   AVAudioPlayer + AVAudioSession 实际发声
ios/app/src/jvmMain/.../playback/PlaybackAudio.jvm.kt   仅测试用的静默实现（jvm 目标不产出安装包）
```

没有新增第三方依赖：AVAudioPlayer 来自 Kotlin/Native 自带的 `platform.AVFAudio`；合成与 WAV 封装纯 Kotlin。

### 2.1 时间模型

1. `MusicXmlScoreParser` → `Score`，`ScoreSemantics.expand` → `LinearTimeline`（每遍一条事件，`onset_tick` 是展开后的绝对 tick）；
2. 按 `onset_tick - source_event.onset_tick` 还原「这一遍奏的是原谱哪个小节、起点在哪」；
3. 速度积分复用 `:ui` 的 `ScoreTempoRowTiming.secondsAt(scoreTick)`（同一套 `tempo_map` 积分，默认 120 BPM）；
4. 每遍小节的时长 = `max(小节时值, 内容结束点)` 在该小节原谱位置的秒数，逐遍累加；
5. 事件起点 = 该遍小节起点秒数 + 小节内局部 tick 的秒数；`totalSeconds = max(逐遍累计, 最后事件结束)`。

验证：黄金集 Sor Op.60 No.1（4/4、76 BPM、16 小节）总时长应为 `64×60/76 = 50.526 s`，测试断言误差 <0.2 s；两小节 60 BPM 反复一次的小样本断言事件 4 条、起点 `[0, 4, 8, 12]`、总时长 16 s、`passNumber = [1,1,2,2]`。

### 2.2 光标位置映射

`ScoreDocumentBuilder.build` 在排版后建两张大表（长度 = 时间轴事件数）：

- `cursorPages[linearIndex]` / `cursorSystems[linearIndex]`：按事件带来的原谱小节号，找到 `measure_span` 覆盖它的排版行；反复的多遍指向同一个印出来的位置；
- 绘制时 `x = layout.eventX(linearIndex)`（取不到时只画 x 会抛越界，但映射表保证 0..event_count-1 全覆盖）。

测试 `cursor_page_and_system_point_at_the_printed_position_for_every_event` 对 Sor 整首逐事件断言：行的小节跨度包含事件原谱小节、页号等于行的 `page_index`、`eventX` 确实落在该行印出的 `event_x` 里。

### 2.3 光标的 16 ms 同步

- `PlaybackPlayer.cursorLinearIndex()` 每次调用都读 `audio.positionSeconds` → `plan.cursorLinearIndexAt(...)`；
- Compose 侧每帧递增 `frameTick`，`Canvas` 的 **draw lambda** 里读它来触发重绘，并**在 draw 时重新读音频时钟**。因此光标显示的误差 = 这次读取到上屏的延迟（一帧内），不是帧数 × 帧间隔的累计误差；
- `PlaybackPlayer.update()` 只在帧循环里做两件不在 draw 关键路径的事：循环绕回/曲末停止判定、自动翻页；
- 测试 `ten_minutes_of_frame_callbacks_do_not_accumulate_cursor_drift` 用 600×60 次 16.67 ms 回调模拟 10 分钟，光标始终等于 `cursorAt(audio.positionSeconds)`，没有漂移；`cursor_change_is_observed_within_sixteen_ms_of_onset` 在 16 ms 帧网格下断言事件起点后 8 ms 内光标已切换。

**诚实边界**：上述是「时钟读取在 draw 时」的结构性保证 + 桌面模拟测试；**真机上「音频输出到像素显示」的端到端延迟没有用仪器测**（无真机与屏幕录制权限），列入 §6 缺口，16 ms 预算的真机复核属 A0/后续验收。

### 2.4 音源（占位）

- Karplus–Strong 逐音合成：确定性噪声激励 + 延迟线低通衰减，听感接近拨弦；
- 22 050 Hz、单声道、16-bit PCM WAV；Sor 16 小节合成 **18.5 ms**（桌面 jvm），WAV 2 228 256 B；
- 未实现：力度/声部音量、真实吉他音色、MIDI 合成、流式合成（长曲整首在内存：约 44 KB/秒）。要换音源只需替换 `PlaybackAudioSynth`，播放器只认 WAV 字节；
- 测试断言：WAV 头字段与长度自洽、同一输入逐字节确定、有音符时非零采样、只有休止符时全静音。

## 3. 界面

看谱页底部在原有翻页条上加了三个按钮（不可用时变灰）：

| 按钮 | 行为 |
|---|---|
| 播放 / 暂停 | 音频时钟起播/暂停；曲末结束后再按从 0 重播；音频不可用时显示「音频不可用」 |
| 速度 1.0× | 点击循环 `1.0× → 0.75× → 0.5×`（`PlaybackPlayer.setRate`） |
| 循环关/开 | 开 = 整曲循环 + 每绕一遍 +0.05×，封顶 1.0×；关 = 播到曲末停止 |

调试入口（不是用户功能）：`--open <id> --autoplay` 在音频就绪后自动起播一次，用于无头模拟器验收。

`App.kt` 里踩到并修掉的坑：`DisposableEffect(player) { onDispose { player?.release() } }` 中 `player` 是状态属性，`onDispose` 执行时它已指向新实例，会把刚建好的播放器释放掉——模拟器上表现为 AudioQueue 建好即销毁、按钮停在「播放」。改为 `val current = player` 捕获当前值。

## 4. 测试证据

```bash
cd ~/看谱软件/guitar-score
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew --offline :ios:app:jvmTest
```

结果：**31 tests / 0 failures**（`ios/app/build/test-results/jvmTest/`）。

| 测试类 | 条数 | 关键断言 |
|---|---:|---|
| `PlaybackPlanTest` | 7 | 真实谱事件数与时间轴一致；Sor 总时长≈50.526 s；反复样本 4 条/起点 `[0,4,8,12]`/16 s；和弦取线性序号最大者；空表 -1；16 ms 帧网格内切换；逐事件页/行/eventX 映射；计划构建均值 0.10 ms、整首合成 18.5 ms |
| `PlaybackPlayerTest` | 6 | 未装音频不能播；暂停时音频时钟不动光标不动；结束态再播从 0；seek 对齐；循环绕回与提速封顶；半速 1 s 只走 0.5 s；10 分钟 36000 次回调无漂移 |
| `PlaybackAudioSynthTest` | 3 | 空计划 44 字节合法 WAV；头/长度自洽；音符非零、休止全零、逐字节确定 |
| `LaunchArgumentsTest` | 3 | `--autoplay` 只在出现时生效（含原有 `--open` 两条） |

## 5. 模拟器实跑（证据）

```bash
xcrun simctl terminate booted com.guitarscore.app 2>/dev/null
xcrun simctl install booted ios/build/GuitarScore-debug.app
xcrun simctl launch booted com.guitarscore.app --open sor-op60-no1-c-major --autoplay
sleep 3; xcrun simctl io booted screenshot /tmp/playout/ap3.png
sleep 5; xcrun simctl io booted screenshot /tmp/playout/ap8.png
```

- 3 s 截图：底部显示「暂停」，红线在第 4 音附近（`assets/ios-playback-start.png`）；
- 8 s 截图：红线推进到第 3 小节（`assets/ios-playback-cursor.png`）；
- CoreAudio 日志（`xcrun simctl spawn booted log show --last 2m --predicate 'process == "GuitarScore"'`）确认：
  `AudioQueueObject: New output; format 1 ch, 22050 Hz, Int16`、`AQME ... client starting ... play ... running count now 2`，且播放期间没有被销毁。
- 没有在无头模拟器里点击按钮；按钮逻辑由 `PlaybackPlayerTest` 覆盖。

## 6. 已知缺口（别当成已解决）

1. **真机端到端延迟未测**：不知道 iPad 上「AVAudioPlayer 输出 → 屏幕像素」的延迟；≤16 ms 需要真机+仪器复核。
2. **音源是占位**：Karplus–Strong 合成不是真实吉他音色，没有力度、声部音量、换把/滑音音效；长曲整首合成占用内存（约 44 KB/秒）。
3. **循环区间只有整曲**：`PlaybackPlayer` 支持任意 `[start,end]`，但界面只暴露整曲循环；没有 A-B 区间选择。
4. **演奏模式尚未接播放**：T-0304 的 `PerformanceScoreView` 没挂播放器与光标；本卡的播放只在整页看谱页。
5. **没有踏板/蓝牙按键触发播放**（属 T-0402）；没有后台播放、音频焦点/中断处理（来电/切后台）。
6. **自动翻页**只由光标页号驱动；页面不随行滚动（整页可见）。
7. 实机/模拟器交互按钮未真实点击过（无头拿不到点击注入）。

## 7. 怎么复核

```bash
cd ~/看谱软件/guitar-score
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew --offline :ios:app:jvmTest        # 31 个测试
bash ios/build_app.sh                        # 出 ios/build/GuitarScore-debug.app
xcrun simctl install booted ios/build/GuitarScore-debug.app
xcrun simctl launch booted com.guitarscore.app --open sor-op60-no1-c-major --autoplay
```

代码入口：`ios/app/src/commonMain/kotlin/com/guitarscore/app/playback/`、`App.kt` 的 `ReaderScreen` / `PagePane`。
