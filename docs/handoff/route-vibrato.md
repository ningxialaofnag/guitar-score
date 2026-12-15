# H-15：需要揉弦的音不得为空弦

> 日期：2026-12-16。依据路线《五线谱转六线谱技术路线 v1.0》H-15 与
> [route-diff.md](route-diff.md) 的差异表。对应任务卡 T-0203（指法求解）与
> T-0103（MusicXML 往返）。本批包含**引擎硬约束**与 **MusicXML 的 wavy-line 入口**；
> 两条实现分别见 §2、§3；取舍见 ADR-038。

## 1. 路线要求

H-15：需要揉弦（vibrato）的音**不得为空弦**。空弦没有左手按弦点，揉弦无法改变
有效弦长，属于物理不可行，不是偏好或代价问题；因此不能靠软代价「尽量不选空弦」。

## 2. 引擎硬约束

- `FingeringNote` 新增 `vibrato: Boolean = false`。默认 false，直接构造问题的
  旧调用与全部既有用例逐位不变。
- `FingeringSolverImpl` 把 `LinearEvent.source_event.techniques.vibrato != null`
  带入 `FingeringNote.vibrato`；`solve` 与 `resolveLocal` 共用这条转换。
- `BeamFingeringSolver.candidatesFor`：`vibrato=true` 的音先过滤掉品位 0 的候选，
  再应用用户锁定（`forcedPlacements`）。过滤后没有候选的事件走现有物理无解
  路径（`unsolvable`），不会退回空弦。
- `MelodyLinePlanner.candidatesFor` 同样过滤，保证 F-02 的旋律「首选档」也不把
  空弦当作可行位置；否则首选档会是引擎永远选不到的空弦，并产生错误的旋律破坏分。
- 纯延音终点不进入 `chords`，但揉弦标记可以记在延音终点上：配对成功时把终点的
  `vibrato` 回填给被延音的源音，源音候选随之过滤（幂等）。否则「前音空弦、延音
  终点揉弦」会绕过 H-15。
- 契约未改：`FingeringNote` 是引擎内部问题结构，`FingeringResult` 不带此旗标；
  诊断结构也未新增字段。

## 3. MusicXML 入口

`MusicXmlImporter` 现在把 `<ornaments>` 里的 `<wavy-line>` 转成
`Event.techniques.vibrato`：

- `type="start"` 开始一段，`type="stop"` 结束；`continue` 不改变跨度。跨度按
  `(part, voice, staff, number)` 保存，可跨小节。
- **只有 wavy-line、没有 `trill-mark` 才是 vibrato**。同一音符同时有
  `<trill-mark/>` 与 `wavy-line type="start"` 时，整段按颤音处理，不写 vibrato。
  这与 MusicXML 4.0 的例子一致（vibrato 例只有 start/stop，颤音另有 trill-mark）。
- vibrato 跨度内的主音符都带 `techniques.vibrato`；纯延音终点同样带旗标，供
  §2 回填源音。休止符与倚音不标。
- 和弦只标承载 wavy-line 的音符；跨度内的和弦后续 `<chord/>` 成员不重复标，
  避免把伴奏空弦也当成必须揉弦的音。若 span 落在和弦上，主音符仍按跨度延续。
- `depth` / `rate` 是契约必填数值，但 MusicXML 的 wavy-line 不携带这两项：
  导入写 `VibratoTechnique(depth = 0.0, rate = 0.0)`，表示「未指定」。H-15 只看
  `vibrato != null`，不受 0 值影响。
- 已转成 vibrato 的 `wavy-line` 不再留在 `Event.ornaments` 里，其他装饰音保留。

`MusicXmlWriter` 负责对偶输出：

- 按 `(part, voice)` 找 vibrato 连续段，在首音写
  `<wavy-line type="start"/>`、末音写 `<wavy-line type="stop"/>`，每段各一次；
  连续段可跨小节。非 vibrato 的和弦伴奏成员不切断连续段。
- 有 vibrato 的音不再把 `ornaments` 里旧的 `wavy-line` 原样写出，避免重复。
- 本轮不改变 trill 的导出：trill 仍按既有做法把 `ornaments` 里的名称原样写出
  （见 §5）。

## 4. 验证

- 引擎：`VibratoConstraintTest` 4 例（E4 空弦改 2 弦 5 品且旋律代价 0、E2 仅空弦
  判无解、契约入口接线、纯延音终点揉弦回填源音）；`:core:fingering:jvmTest`
  **269 → 273** 全绿，本批未改该模块。
- MusicXML：新增 `MusicXmlVibratoTest` 7 例：
  1. wavy-line 跨三音：三音都带 vibrato、其他装饰音保留、`wavy-line` 不进 ornaments；
  2. `trill-mark` + wavy-line：不产生 vibrato，ornaments 保留两者；
  3. 和弦上的 vibrato 只标承载音符，两个和弦成员不标；
  4. 单音 vibrato：导出 start/stop，往返逐字段相等；
  5. 跨小节 vibrato：导出各一次 start/stop，往返相等；
  6. 和弦跨度不被和弦成员切断：导出仍各一次 start/stop，往返相等；
  7. `continue` 归一到 start..stop：三音都带 vibrato，往返相等。
- `:core:musicxml:jvmTest` **60 → 67** 全绿；全仓 `jvmTest` **1186** 全绿。
- 五首 / 十段 route-metrics 在代码层未改指法；语料中没有 vibrato 事件，指标仍为
  五首 72.4/99.7/96.7/0.49、十段 68.0/91.8/95.1/0.46，硬约束 0/0。

## 5. 限制与未交付

- MusicXML 没有揉弦深度/速度字段：外部乐谱导入一律得到 `depth=0.0, rate=0.0`；
  手工构造的非零 depth/rate 经 MusicXML 往返会回到 0.0。H-15 不受影响。
- trill 与 vibrato 的区分只依赖同一音符上的 `trill-mark`；`<barline>` 下的
  wavy-line、跨谱表的复杂重叠、四分之一音等没有处理。trill 的 wavy-line 导出
  仍不带 `type`（本批前的既有行为，Score 往返仍一致）。
- 引擎不做「揉弦深度/速度」的可行性判断，只按 `vibrato != null` 判定；人工泛音
  （H-16）、揉弦期间相邻音换把的时间窗不在本批范围。
- 路线 §6.4 的空弦按乐句/时值分别加权、可正可负，仍未重标；本批只落 H-15 与其
  MusicXML 入口。

## 6. 证据位置

- 引擎：`FingeringProblem.kt`、`FingeringSolverImpl.kt`、
  `BeamFingeringSolver.kt`（`candidatesFor`）、`MelodyLine.kt`（`candidatesFor`）。
- MusicXML：`MusicXmlParser.kt`（`WavyLineKey` / `applyWavyLineState`）、
  `MusicXmlExporter.kt`（`computeVibratoBoundaries`）。
- 测试：`VibratoConstraintTest.kt`、`MusicXmlVibratoTest.kt`、
  `ContractTimelineFixture.kt`（新增 `techniques` 参数）。
- 实跑：`route-metrics` 默认与 `--dir core-test/route-segments/scores`；
  `./gradlew jvmTest`。
