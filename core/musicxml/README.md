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
| [`AccidentalInference.kt`](src/commonMain/kotlin/com/guitarscore/core/musicxml/AccidentalInference.kt) | 补出记谱者省略的 `<accidental>`：调号/临时记号/延音线同口径换算（见 §4） |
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
| `note/pitch(step,alter,octave)` | `Event.step/alter/octave/pitch_name`（书写）+ `pitch_midi`（发声） | 发声 = 书写 + 12 × 谱号八度位移；`pitch_name` 属书写侧（书写 C5 → "C5"，不是 "C4"） |
| `note/rest`、`unpitched` | `Event.is_rest` | `unpitched` 按休止处理并保留原文 |
| `note/accidental` | `Event.accidental_display` | 可选元素；源文件没写时按 §4 的规则**补出**，写了则原样保留 |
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

## 4. 补出记谱者省略的 `<accidental>`（lead 裁决）

MusicXML 的 `<accidental>` 是**可选**元素：`<pitch><alter>` 已经给出绝对音高，记号只是
排版信息。不少生成器只写 `alter`、不写 `<accidental>`——那是**记谱者的省略**，不是错误。
但 `core/semantic` 的 `validate` 要求「`alter` ≠ 当前作用域值时必须显式写记号」
（否则无法区分“忘了写”和“确实要奏这个音”），这类文件会被报一排 `ACCIDENTAL_REQUIRED`。

裁决：**导入层按「调号 + alter」补出 `accidental_display`，`validate` 保持严格判定不变。**
实现在 [`AccidentalInference.kt`](src/commonMain/kotlin/com/guitarscore/core/musicxml/AccidentalInference.kt)，
在 `buildParts` 之后、`assembleMeasures` 之前跑一遍（此时延音链已解析，事件还没 build）。

**判定**（逐条固定，`AccidentalInferenceTest` 全部覆盖）：

| 源文件 | `alter` vs 作用域值 | 结果 |
|---|---|---|
| 没写 `<accidental>` | 不同 | **补**对应记号（♯/♭/𝄪/𝄫/♮） |
| 没写 `<accidental>` | 相同 | **不补**（本来就不需要） |
| 写了 `<accidental>` | 相同 | **原样保留**（提醒性/courtesy 记号） |
| 写了 `<accidental>` | 不同 | **原样保留**（源数据自相矛盾，交给 `validate` 报，导入层不改写源数据） |

**作用域口径**与 `core/semantic` 的 `AccidentalResolver` 完全一致：调号定基线（R1）、
同小节同音名同八度继承（R2/R3）、过小节线清空、临时记号是绝对 alter（R4）、跨小节
延音线在链首所在小节种入（R5）、多声部共享状态（契约 §5 的状态键没有声部维度）、
装饰音参与状态机、休止符不参与。解析顺序 `onset → 装饰音优先 → 声部 → note_id`。
注意两份实现有各自一份（依赖方向不允许 musicxml → semantic），**改一处的 R1–R5
必须同时改另一处**。

**补出来的记号与写出来的记号在 `Score` 里无法区分**：`Event` 没有“记号来源”字段，
这一版也不允许为导入加契约字段。约定是「补出来的与写出来的一样处理」：

- 导出器把它当普通记号写回 `<accidental>`，所以往返仍然字段相等、导出的 XML 再导出幂等；
- 因此它**不进** `unparsed_nodes`——那不是“未解析节点”，而是导入层补全的记谱信息，
  放进去会在往返时因“第二次解析时记号已存在”而消失，破坏 `unparsed_nodes` 的字段相等；
- 需要回溯来源时只能看本节的说明，没有逐音符的标记。

一个已知的副作用：源文件里**保留**的提醒性记号仍会触发 `core/semantic` 的
`ACCIDENTAL_REDUNDANT`（**WARN**，不是 ERROR），这是 A2 那边既有的“提醒性记号合法但
值得提示”的判定，不是导入层的问题。

## 5. 往返白名单（显式、只有一项）

| 字段 | 允许的差异 | 原因 |
|---|---|---|
| `source.musicxml_version` | `null → "4.0"`（仅此方向） | 源根元素没写 `version`；导出必须写合法 MusicXML，只能补默认值 |

其他任何差异都算失败。分页、`print`、`bar-style`、属性级排版（`default-x` 等）
不进模型，因此不出现在 `Score` 差异里；其中**元素**形态都进 `unparsed_nodes`。

## 6. 已知限制（故意没做或做不到）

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
13. 补出来的 `<accidental>` 与源文件写的记号在 `Score` 里**无法区分**：`Event` 没有
    “记号来源”字段（契约不允许为导入加字段），详见 §4。

## 7. 性能基线

`MusicXmlPerformanceTest`（jvmTest，`./gradlew :core:musicxml:jvmTest --tests '*MusicXmlPerformanceTest*' -i`）：

| 场景 | 规模 | 结果（本机，2026-12-14） |
|---|---|---|
| 解析 | 200 小节 / 2 声部 / 1600 事件 / 330 KB | min 7 ms，**median 7 ms**，max 7 ms |
| 导出 | 同上 → 340 KB XML | 18 ms |
| 导出后再解析 | 同上 | 17 ms |

（补 `/accidental` 的那一遍在 1600 事件上约 +1 ms，已含在上表内。）

契约目标「单首 MusicXML < 300 ms」有约 50 倍余量。测试阈值故意放宽到 3000 ms，
避免慢机器抖动变红；真正的回归看打印出来的数字。

## 8. 测试与样本

- `src/commonTest/`：49 个行为用例（错误码、H2、延音/连音分离、三声部、反复一二房、
  跳转、连音时值、和弦、装饰音、多声部、补 `/accidental` 的判定与作用域、往返白名单…）。
- `src/jvmTest/`：4 个真实 `.musicxml` 样本的往返 + 补记号的样本用例 + 性能基线，
  共 9 个用例；JVM 全量 58 个用例（2026-12-14）。
- 样本在 [`src/commonTest/resources/samples/`](src/commonTest/resources/samples)，
  **全部是本项目原创手写**（无第三方版权内容），随仓库以 Apache-2.0 发布，
  文件头写明来源与覆盖点：
  - `simple_monophonic.musicxml`：单声部 + 8vb 谱号 + 跨小节延音 + hammer-on + 附点；
  - `three_voices.musicxml`：三声部 backup + 和弦 + 三连音 + forward + 符尾 + 装饰音；
  - `repeats_voltas_ds_al_coda.musicxml`：反复 + 一二房 + Segno/To Coda/D.S. al Coda；
  - `omitted_accidentals.musicxml`：**省略 `<accidental>`** 的谱面（补升号/还原号/双升号，
    调号基线、同小节继承、跨小节延音线、提醒性记号全在一个文件里）。
