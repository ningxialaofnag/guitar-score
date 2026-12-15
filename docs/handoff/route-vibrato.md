# H-15：需要揉弦的音不得为空弦

> 日期：2026-12-16。依据路线《五线谱转六线谱技术路线 v1.0》H-15 与
> [route-diff.md](route-diff.md) 的差异表。对应任务卡 T-0203（指法求解）。
> 本批只做**引擎侧**硬约束；MusicXML 的揉弦入口仍未接（见 §4）。

## 1. 路线要求

H-15：需要揉弦（vibrato）的音**不得为空弦**。空弦没有左手按弦点，揉弦无法改变
有效弦长，属于物理不可行，不是偏好或代价问题；因此不能靠软代价「尽量不选空弦」。

## 2. 实现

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

## 3. 验证

- 新增 `VibratoConstraintTest` 4 例：
  1. E4 无揉弦时选 1 弦空弦；`vibrato=true` 时改选 2 弦 5 品，且旋律代价为 0
     （证明旋律首选档也遵守 H-15）。
  2. E2 在标准定弦上只有 6 弦空弦；`vibrato=true` 时没有候选并报 1 条
     `unsolvable`，不造空弦退路。
  3. 通过 `FingeringSolverImpl.solve(LinearTimeline, …)` 走契约入口，源事件
     `techniques.vibrato` 非空时输出 2 弦 5 品（证明转换接线）。
  4. 源音是空弦 E4、纯延音终点带揉弦：源音仍改为 2 弦 5 品，且只有 1 条
     assignment（纯终点不产生新 assignment）；终点不带揉弦时保持 1 弦空弦。
- `:core:fingering:jvmTest` **269 → 273** 全绿。
- 五首 / 十段 route-metrics 逐项不变（五首 72.4/99.7/96.7/0.49、十段
  68.0/91.8/95.1/0.46，硬约束 0/0）：现有语料没有 vibrato 事件，本批只改变
  带揉弦音符的可行域。

## 4. 限制与未交付

- **MusicXML 入口未接**：`MusicXmlParser` 目前只把 `<harmonic>` 写入
  `Techniques`，`vibrato` 恒为 null；`MusicXmlExporter` 也只导出泛音。真实导入
  的乐谱暂时不会触发 H-15，需要 A2 单独处理 `<ornaments><wavy-line>` 与
  `trill-mark` 的区分（wavy-line 也用于颤音，不能一律当揉弦），并补往返测试。
- 引擎不做「揉弦深度/速度」的可行性判断，只按契约的 `vibrato != null` 判定；
  人工泛音（H-16）、揉弦期间相邻音换把的时间窗也不在 H-15 范围内。
- 路线 §6.4 的空弦按乐句/时值分别加权、可正可负，仍未重标；这次只落 H-15。

## 5. 证据位置

- 代码：`FingeringProblem.kt`、`FingeringSolverImpl.kt`、
  `BeamFingeringSolver.kt`（`candidatesFor`）、`MelodyLine.kt`（`candidatesFor`）。
- 测试：`VibratoConstraintTest.kt`、`ContractTimelineFixture.kt`（新增
  `techniques` 参数）。
- 实跑：`route-metrics` 默认与 `--dir core-test/route-segments/scores`。
