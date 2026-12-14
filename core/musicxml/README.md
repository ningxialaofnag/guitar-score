# core/musicxml —— MusicXML 导入 / 导出

> 任务卡 T-0103（A2 乐理语义）· 契约 [`ScoreParser`](../../../contracts/idl/ScoreParser.kt)
>
> 一句话：`MusicXmlScoreParser` 把 `.musicxml` 解析成契约 `Score`，`MusicXmlWriter`
> 把它写回 MusicXML；**模型装不下的元素一律进 `unparsed_nodes` 并原样放回**。
> 零平台依赖（F-05），只用 Kotlin 标准库；XML 解析器是自己写的极简 DOM（`XmlLite`）。

## 1. 入口

```kotlin
val score = MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML) // 契约 ScoreParser
val xml: String = MusicXmlWriter.write(score)                        // 非契约 API（契约没有导出方法）
```

| 文件 | 职责 |
|---|---|
| [`XmlLite.kt`](src/commonMain/kotlin/com/guitarscore/core/musicxml/XmlLite.kt) | 严格 UTF-8 解码 + 极简 DOM；每个元素保留源文本区间（`raw_fragment` 的来源） |
| [`MusicXmlParser.kt`](src/commonMain/kotlin/com/guitarscore/core/musicxml/MusicXmlParser.kt) | 契约 `ScoreParser` 实现：元素 → `Score`，其余 → `unparsed_nodes` |
| [`MusicXmlExporter.kt`](src/commonMain/kotlin/com/guitarscore/core/musicxml/MusicXmlExporter.kt) | `Score` → MusicXML，按 `parent_path` 把未解析片段放回父元素 |
| [`PitchCodec.kt`](src/commonMain/kotlin/com/guitarscore/core/musicxml/PitchCodec.kt) | 书写拼写 ↔ MIDI、临时记号、XML 转义 |
| [`Sha256.kt`](src/commonMain/kotlin/com/guitarscore/core/musicxml/Sha256.kt) | 纯 Kotlin SHA-256，只用于 `score_id` 的内容哈希 |

## 2. 字段映射（第一版）

| MusicXML | Score 落点 | 说明 |
|---|---|---|
| `score-partwise/@version` | `source.musicxml_version` | |
| `work/work-title`、`movement-title` | `meta.title` | `movement-title` 优先 |
| `identification/creator[@type]` | `meta.composer` / `meta.arranger` | 其他 creator 进 unparsed |
| `identification/rights` | `meta.copyright` | |
| `encoding/software` | `meta.source_note` | |
| `part-list/score-part` | `Part` | `part-name` → `name`，`score-instrument/instrument-name` → `instrument` |
| `measure/@number` | `Measure.number` | |
| `attributes/divisions` | `Score.ticks_per_quarter` | 取所有 divisions 的公倍数，落在 480..3840；`duration × tpq / divisions` 恒为整数 |
| `attributes/key` | `KeySignature` | 同小节多声部相同声明去重；不同声明进 unparsed |
| `attributes/time` | `TimeSignature` | 复合拍号合并为总拍数并记录未解析（分组没有字段） |
| `attributes/staves` | `Part.staff_count` | >2 时按 2 处理并保留原文 |
| `attributes/clef` | **无字段** → unparsed | 但 `clef-octave-change` 参与音高换算（见下） |
| `attributes/staff-details/staff-tuning` | `Score.tuning` | 与标准定弦一致时归一为 `standard` |
| `note/pitch(step,alter,octave)` | `Event.step/alter/octave`（书写）+ `pitch_midi/pitch_name`（发声） | 发声 = 书写 + 12 × 谱号八度位移 |
| `note/rest`、`unpitched` | `Event.is_rest` | `unpitched` 按休止处理并保留原文 |
| `note/chord` | `Event.chord_id` | 同组共享；单音为 null |
| `note/grace` | `is_grace`、`grace_steal_time` | `steal-time-previous` |
| `note/duration`、`type/dot/time-modification` | `Event.duration_tick` | 缺 `duration` 时按 type/dot/连音推算；与 duration 矛盾时以 duration 为准并保留原文 |
| `note/voice`、`note/staff` | `Voice.voice_index`、`staff_index` | voice_index 按首次出现顺序编号 |
| `note/tie`、`notations/tied` | `Event.tie` | 延音线**只**在这里；`tie_group_id` 由链首 `note_id` 决定 |
| `note/notations/slur` | `Score.slurs` + `Event.slur_ids` | 连音线**只**在这里（F-03） |
| `technical/(string,fret,finger,fingering,pluck)` | `string_id/fret/left_finger/right_finger` | |
| `technical/(hammer-on,pull-off,slide)` | `Slur(kind=…)` | 与同跨度 `<slur>` 合并，technical 优先 |
| `technical/harmonic` | `techniques.harmonic` | 只区分 natural/artificial；节点/品位未换算 |
| `notations/articulations`、`ornaments`、`fermata` | `Event.articulations`、`ornaments` | 子元素名即字符串 |
| `direction/dynamics` | `Event.dynamics` | 作用于该位置之后第一个 onset 组的同谱表事件 |
| `direction/rehearsal` | `RehearsalMark` | 多声部去重 |
| `direction/metronome` + `words` | `TempoMark(bpm,text)` | bpm 统一为每分钟四分音符数 |
| `sound/@tempo` | `TempoMark` | 保留 `tick_in_measure` |
| `sound/@dacapo,@dalsegno,@tocoda,@fine,@segno,@coda` | `PlaybackStructure.jumps` | id 引用先按 id 匹配，再按最近位置回退 |
| `barline/repeat` | `Repeat` | `location="left/right"` 决定区间端点；多声部分栈配对后按区间去重 |
| `barline/ending` | `Volta` | `number="1,2"`/`"1-3"` 展开成多个 pass；一房二房按所属反复共享 `volta_group_id` |
| `barline/(segno,coda)`、`direction-type/(segno,coda)` | 跳转定位标记 | |
| `backup` / `forward` | 绝对 `onset_tick` | |

## 3. `unparsed_nodes`（H2）

每条记录 `parent_path` + `order_index` + `raw_fragment` + `reason`：

- `parent_path` 是 XPath 风格、1 起下标，例如
  `/score-partwise/part[1]/measure[1]/note[1]`；
- 容器本身没有模型字段时，用**容器名**而不是丢弃：`…/direction/direction-type`、
  `…/barline`、`…/measure[1]/attributes/staff-details`、
  `…/note[1]/notations`、`…/note[1]/notations/technical`、`…/note[1]/rest`；
  导出时按路径重建一个只装片段的最小容器，再解析时路径与 `reason` 完全一致；
- `order_index` = 同一父节点下**未解析片段**的原始顺序（0 起）；
- 原始片段是源文本的 substring，不转义、不摘要；
- `unparsed_nodes` 按 `(parent_path, order_index)` 排序，保证两次解析可直接逐字段比较；
- 导出时按 `parent_path` 放回父元素；路径对不上的片段（例如被跳过的音符）兜底写在
  `</score-partwise>` 之前，**宁可不完美也不丢**。

## 4. 往返白名单（显式、只有一项）

| 字段 | 允许的差异 | 原因 |
|---|---|---|
| `source.musicxml_version` | `null → "4.0"`（仅此方向） | 源根元素没写 `version`；导出必须写合法 MusicXML，只能补默认值 |

其他任何差异都算失败。分页、`print`、`bar-style`、属性级排版（`default-x` 等）
不进模型，因此不出现在 `Score` 差异里；其中**元素**形态都进 `unparsed_nodes`。

## 5. 已知限制（故意没做或做不到）

1. **谱号位置**：`Score` 没有 clef 集合（契约缺口）。小节开头的 `<clef>` 的
   `clef-octave-change` 参与音高换算；**小节中途换谱号**只保留原文，不改变该小节
   前半段的音高解释（导出会把片段放回 attributes，位置信息没有字段可存）。
2. `<transpose>` 不参与音高换算（保留原文）；吉他不是移调乐器。
3. `velocity`、`sound/@dynamics`、`sound/@damp` 等播放参数不映射。
4. 同一音符上多条并行延音链：`Event.tie` 只有一个 `TieState`，取合并后的状态。
5. `beam` 只映射 number=1 的主符尾组；更高层级按时值推导；单音/钩形组进 unparsed。
6. `<type>/<dot>/<time-modification>` 不存储，导出按时值重建；与 `duration` 矛盾时保留原文。
7. `lyric` 没有字段（F-01 不含歌词），只做「识别 + 保留原文」。
8. `cue` 提示音按普通音解析并保留 `<cue/>`；`unpitched` 落成休止。
9. TAB 谱（`staff-lines=6`）、`harmony`、`figured-bass`、`tuplet` 括号位置等只保留原文。
10. 多声部**每声部不同调号/拍号**：模型没有 `part_id`，冲突的那一份进 unparsed。
11. `.mxl`（ZIP）与 MIDI 明确拒绝：`ParseException(invalid_format)`，消息里写「不支持」
    （契约 `ParseErrorCode` 没有独立的 UNSUPPORTED 码）。
12. `unparsed_nodes` 只恢复「父元素 + 同父顺序」，不恢复片段在已知兄弟之间的绝对位置
    （模型没有位置字段；H2 的断言是父路径 + 同父顺序 + 数量）。

## 6. 性能基线

`MusicXmlPerformanceTest`（jvmTest，`./gradlew :core:musicxml:jvmTest --tests '*MusicXmlPerformanceTest*' -i`）：

| 场景 | 规模 | 结果（本机，2026-12-14） |
|---|---|---|
| 解析 | 200 小节 / 2 声部 / 1600 事件 / 330 KB | min 6 ms，**median 6 ms**，max 6 ms |
| 导出 | 同上 → 340 KB XML | 18 ms |
| 导出后再解析 | 同上 | 15 ms |

契约目标「单首 MusicXML < 300 ms」有约 50 倍余量。测试阈值故意放宽到 3000 ms，
避免慢机器抖动变红；真正的回归看打印出来的数字。

## 7. 测试与样本

- `src/commonTest/`：35 个行为用例（错误码、H2、延音/连音分离、三声部、反复一二房、
  跳转、连音时值、和弦、装饰音、多声部、往返白名单…）。
- `src/jvmTest/`：3 个真实 `.musicxml` 样本的往返 + 性能基线，共 41 个用例。
- 样本在 [`src/commonTest/resources/samples/`](src/commonTest/resources/samples)，
  **全部是本项目原创手写**（无第三方版权内容），随仓库以 Apache-2.0 发布，
  文件头写明来源与覆盖点：
  - `simple_monophonic.musicxml`：单声部 + 8vb 谱号 + 跨小节延音 + hammer-on + 附点；
  - `three_voices.musicxml`：三声部 backup + 和弦 + 三连音 + forward + 符尾 + 装饰音；
  - `repeats_voltas_ds_al_coda.musicxml`：反复 + 一二房 + Segno/To Coda/D.S. al Coda。
