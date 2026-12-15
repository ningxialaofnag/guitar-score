# H-32：反复两遍必须用同一套指法（T-0203，2026-12-16）

> 路线 v1.0 §5.4 结构约束 H-32：「反复展开后的同一小节在两遍中的指法必须一致；
> 用户不应看到同一段音乐有两套指法。」本批把它从「未见」推到**引擎硬约束**：
> 同一 `note_id` 在展开后的时间轴里出现多次时，后续出现的（弦、品、左手手指）
> 必须与首次出现一致，否则剪枝；同时把 `FingeringSolverImpl` 里按 `note_id`
> 找延音/连音端点的写法改成按 `linear_index`，让带反复的谱真正能求解。

## 0. 一句话结论

`BeamFingeringSolver` 现在把 H-32 作为搜索时的硬约束执行：首次出现自由选，
后续出现只接受与首次相同的（弦、品、手指）；两个目标的连音把同一个音分别逼到
1 弦与 5 弦时直接判无解（有反向对照证明那段音乐本身不是无解）。
`:core:fingering:jvmTest` 290→294，全仓 `jvmTest` 1211→1215；黄金集五首与
十段回归的 route-metrics 逐项不变（语料里没有反复）。

## 1. 口径

- **反复展开后同一 `note_id` 出现多次**：`PlaybackExpander` 保证每个线性事件有
  自己的 `linear_index`，同一 `note_id` 每遍出现一次。因此「同一小节两遍一致」
  在引擎里的可判定形式是「同一 `note_id` 的各次出现指法一致」。
- **一致的字段**：弦号、品位、左手手指。右手是左手的后置 pass 且按 `note_id`
  取指法（`RightHandPass.buildPlan` 用 `byNote[event.note_id]`，`fingerByNoteId`
  也是 `note_id → 手指`），所以左手一致后两遍右手也一致；测试同时断言了右手。
- **硬约束还是软代价**：硬约束（路线「必须」）。束搜索在扩展每个目标手型时直接
  拒绝不一致的落位，失败路径照常走 `NO_FEASIBLE_TRANSITION` 的无解报告，不返回
  违反解。
- **只对后续出现设限**：首次出现仍按代价自由选；后续出现沿着当前路径的祖先找到
  首次出现的手型，逐个音比对。这样不会为了「两遍一致」把首次出现钉死在某个固定点。
- **不改契约、不改软代价、不升 `ALGO_VERSION`**：沿用 H-11/H-15/H-16/H-23 约束类
  改动的口径（`BeamFingeringSolver.ALGO_VERSION` 保持 `fingering-beam/1.6.0`）。
  没有反复的输入逐位不变（黄金集与十段全部如此）。

## 2. 实现

### 2.1 `BeamFingeringSolver`

- `buildRepeatNeeds()` 扫描整份 `FingeringProblem`：同一 `note_id` 第一次出现记
  `(step, noteIndex)`，之后每次出现生成一条 `RepeatNeed(currentNoteIndex, firstStep,
  firstNoteIndex)`，按当前事件下标归档。
- 扩展某事件时，对束里每个 `Node` 先算 `repeatRequirementsFor(stepIndex, node)`：
  沿 `parent` 链找到 `firstStep` 的节点，取其 `shape.placementFor(firstNoteIndex)`，
  得到必需的 `(string, fret, finger)`。若链上没有那个事件（`solveRange` 的局部重算
  窗口跨过了反复），该要求跳过（见 §5）。
- 目标手型（含延音 `augment` 之后）不满足任一要求就直接 `continue`，发生在代价计算
  与转移缓存之前；缓存只存「转移可否」与代价，不存反复约束，所以约束不会被缓存短路。
- `HandShape` 的横按/把位由落位派生：同一 `(string, fret, finger)` 自然得到同一
  横按与把位，不需要额外比较 `barre_group_id`。

### 2.2 `FingeringSolverImpl.prepare`：按 `linear_index` 定位

反复会让同一 `note_id` 对应多个线性事件，原先的 `noteKey: note_id → (step, noteIndex)`
会被后一遍覆盖，导致：

- **延音**：前一遍的延音起点被指到后一遍的事件下标，`FingeringTie.fromChordIndex`
  错位；实测两遍相同延音会在 `FingeringProblem` 初始化时因
  `endMs > chord.onsetMs` 不成立而抛异常。
- **连音**：`slur_id` 在时间轴上出现「起点、终点、起点、终点」，旧的「相邻出现
  两两配对」会产出重复的 `FingeringSlur` 并撞上 `FingeringProblem` 的重复连音
  校验；跨遍乱配还可能把前一遍终点配给后一遍起点。

改法：

- 建 `noteIndexOfLinear: IntArray`，与既有 `stepOfLinear` 一起按 `linear_index`
  查到事件与音下标；延音栈、连音端点都用它。
- 连音配对优先「**起点 → 它的下一个出现**」：契约保证只有起点事件的
  `slur_kinds` 含该 `slur_id`，所以起点可识别；起点识别不出来（老时间轴，
  `slur_kinds` 全空）才退回旧的相邻配对。这样 `[起1, 止1, 起2, 止2]` 配成
  `起1→止1`、`起2→止2`，不再多出一条跨遍连音。
- 反复时候选里的同一 `note_id` 各有自己的 `linear_index`，`toContractAssignment`
  与 `moveCount`/`maxSpan` 都按 `linear_index` 走，投影不受影响。

## 3. 测试

新增 `core/fingering/src/commonTest/.../RepeatConsistencyTest.kt` 4 例：

1. `repeatedNoteIdWithConflictingSlursIsUnsolvable`：`X(E4) → Y(G#5) → X(E4) → Z(A2)`，
   两条连音分别要求同一弦；Y 只能上 1 弦 16 品、Z 只能上 5/6 弦，于是第一遍 X
   必须上 1 弦、第二遍 X 必须上 5 弦。共享 `note_id` 时 H-32 令其无解并报
   `unsolvable`；负向对照把两遍改成不同 `note_id` 后有解且两遍 X 落在不同弦。
2. `repeatedPassesShareOneFingeringForEachNote`：契约入口，反复时间轴上每个音
   两遍的（弦、品、左手指、右手指）完全一致；候选允许 1..3 条但每条内部一致。
3. `repeatedSlurIdsArePairedWithinEachPass`：反复里的连音按起点配对，两遍各自
   同弦；旧实现会因重复连音或跨遍错配失败。
4. `repeatedTieStopsPairWithTheirOwnPass`：两遍的延音起点各有一条 assignment、
   指法一致且 `is_hold`；纯延音终点不产生 assignment；旧实现会因 `note_id`
   覆盖而抛异常。

**先失败后通过**：把两个生产文件暂存、只留测试跑，4 例里 3 例失败（第 2 例不依赖
H-32 也能过）；恢复实现后 4/4 通过。`:core:fingering:jvmTest` 290→294，全仓
`jvmTest` 1211→1215。

## 4. 验证

- `:core:fingering:jvmTest` 全绿（294）；`./gradlew jvmTest` 全绿（1215）。
- route-metrics 五首：top-1 72.4%、弦品 99.7%、前三 96.7%、换把 0.49、
  硬约束 0/0；十段：68.0% / 91.8% / 95.1% / 0.46、硬约束 0/0；逐项与
  `route-metrics.md` §7.11 相同（语料无反复）。
- iOS arm64 与 Android 编译、G0 A0/A1 与视觉回归见 §6 的提交记录。

## 5. 限制

- **局部重算/编辑仍按 `note_id`**：`FingeringSolverImpl.resolveLocal` 明确拒绝
  `prev` 里出现重复 `note_id`（`"prev 里出现重复 note_id"`），`FingeringEditSession`
  的 `eventsByNoteId`/`assignments` 也按 `note_id` 建表。带反复的谱可以整段求解
  并展示，但**进入指法编辑会退回无会话**（App 里 `runCatching { FingeringEditSession(...) }.getOrNull()`）。
  要把编辑也支持反复，需要把编辑/局部重算的公开入口从 `noteId` 改到
  `linear_index` 或 `(noteId, pass)`，不在本批范围。

  **2026-12-16 后续批已解决**：`resolveLocal` 与 `FingeringEditSession` 改为按 `linear_index` 存取、编辑一个反复音会更新它的所有出现、跨段反复音钉在 `prev`；见 [route-repeat-editing.md](route-repeat-editing.md)、ADR-042。本文件其余限制（跨反复边界连音、工具侧计数、§6.4）仍有效。
- **局部窗口跨反复**：`solveRange` 的祖先链从窗口前一个事件开始，首次出现若在
  更早的遍外，H-32 的要求在本窗口内无法比对，因此跳过；边界仍由整段求解保证。
- **连音跨反复边界**：若一条连音在反复区间内起、到区间外才结束，起点在每一遍
  都会出现，按「起点 → 下一个出现」只能把前一遍的起点配给后一遍的起点；这种
  跨反复边界的连音仍是近似口径（未按 `pass_number` 分组）。反复区间内的连音
  已按遍正确配对。
- **全空弦/静默握把**：比较只看发声落位；握把里静默多按的弦不影响 H-32 判定
  （它们不属于 `note` 的 assignment）。同一 `(弦, 品, 手指)` 相同即视为同一指法。
- **无独立工具侧计数**：`route-metrics` 的硬约束列仍只复检 H1–H5 / H10–H11；
  H-32 的自动证据是引擎测试、测试内的逐音一致性断言与反向对照。与 H-15/H-16/H-23
  一样，未进入工具列。
- 路线 §6.4 的空弦按乐句/时值加权未变；反复谱在真实扫描语料中的占比与编辑体验
  仍需真实谱验证。

## 6. 提交与 G0

- `6cfb643 docs(adr): ADR-041 H-32 反复两遍指法一致口径（T-0203）` — A0 G0 通过
  （KMP jvm+iosArm64、视觉回归 10/10、写权 6 文件全在 A0 范围、契约快照未变；
  规模 6 文件 / 234 行）。
- `7360af1 feat(fingering): H-32 反复两遍指法一致硬约束（T-0203）` — A1 G0 通过
  （KMP jvm+iosArm64、视觉回归 10/10、写权 3 文件全在 A1 范围、契约快照未变；
  规模 3 文件 / 382 行）。
- 本小节 `docs(handoff)` 提交只补 G0 结果（A0 范围）。

## 7. 证据位置

- 引擎：`core/fingering/BeamFingeringSolver.kt`（`buildRepeatNeeds`、
  `repeatRequirementsFor`、`satisfiesRepeat`）；
- 契约入口：`core/fingering/FingeringSolverImpl.kt`（`noteIndexOfLinear`、
  起点配对的连音、按 `linear_index` 的延音栈）；
- 测试：`core/fingering/src/commonTest/.../RepeatConsistencyTest.kt`；
- ADR：`docs/adr/README.md` 的 ADR-041；
- 状态：`agents/status.yaml` T-0203 note。
