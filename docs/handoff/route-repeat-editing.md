# H-32 后续：反复谱的指法编辑与局部重算（T-0203 / T-0205，2026-12-16）

> H-32 已把「反复展开后同一 `note_id` 的每次出现指法一致」落成搜索硬约束（见
> [route-repeat-consistency.md](route-repeat-consistency.md)、ADR-041），但留下一条
> 明确限制：`resolveLocal` 明确拒绝 `prev` 里出现重复 `note_id`，`FingeringEditSession`
> 也按 `note_id` 建表。结果是反复谱可以整段求解与展示，**一进指法编辑就会失效**。
> 本批把编辑/局部重算改成按 `linear_index` 存取，反复谱的「改一个音」这次真的可用。

## 0. 一句话结论

`resolveLocal` 现在接受含重复 `note_id` 的 `prev`（每个 `linear_index` 各一条
`assignment`），`FingeringEditSession` 编辑一个反复音会让**两遍同时改到目标指法**、
各自保留自己的 `linear_index` 与代价字段；窗口被冻结事件切成多段时，跨段的反复音
钉在 `prev` 的值上，保证局部重算后两遍仍然一致。`:core:fingering:jvmTest`
294→297，全仓 `jvmTest` 1215→1218；route-metrics 五首/十段逐项不变（语料没有反复）。

## 1. 口径

- **公开编辑入口仍是 `noteId`（用户改「这个音」），不是「这一遍的 noteId」**。
  路线 H-32 要求同一段音乐不能出现两套指法，所以改一个音 = 它在所有出现位置上
  一起改；再按遍拆 API 只会让用户造出不合法的两套指法。契约不增字段，UI 不变。
- **身份字段按 `linear_index` 各自保留**：`linear_index`、`chord_id`、`is_hold`、
  `is_slide`、累计代价、代价明细、右手等都属于这一次出现；弦号、品位、左手指、
  `position`、`hand_shape_id`、`barre_group_id`、`user_modified` 才是两遍共享的
  编辑结果。`withEditedNote` 逐条 `copy` 只改共享字段。
- **`prev` 的合法性前提**：调用方传入的 `prev` 里同一 `note_id` 的各次出现，其
  `(string_id, fret, left_finger)` 必须一致。不一致说明调用方给了违反 H-32 的结果，
  `resolveLocal` 抛 `ContractPreconditionException`，不猜该以哪一遍为准。
- **跨段反复音钉在 `prev`**：窗口按「脏小节 ±2」取，反复的同一小节两遍都落在
  窗口里；但如果中间隔着冻结事件（含锁定音的和弦、窗口外事件），两遍可能落在
  不同重算段。`solveRange` 的 H-32 只在段内祖先链里找首次出现，跨段时找不到，
  于是段内会把同一个音解成两套。此时把该 `note_id` 并入 `forcedPlacements`
  （钉在 `prev` 的弦/品/手指），两遍都不再自由，结果仍一致。
- **不改契约、不改搜索算法、不升 `ALGO_VERSION`**；右手后置 pass 未改（它按
  `note_id` 写右手，左手一致后两遍右手一致），`windowPins` 改按 `linear_index`
  判断是否本次重算过。没有反复的输入路径逐位不变。

## 2. 实现

### 2.1 `FingeringSolverImpl.resolveLocal`

- 建 `previousByLinear`（`linear_index → assignment`），重复 `linear_index` 才拒绝；
  同时建 `previousByNote`，并在构造时校验同一 `note_id` 的各遍 `(string, fret,
  left_finger)` 一致。
- 所有「按位置取旧值」的地方改用 `previousByLinear`：`buildBoundary` 的
  `startShape`/`endShape`、跨窗口延音 `HeldTie`、跨窗口连音 `PendingSlur`、窗口外
  事件代价沿用、窗口外/冻结事件逐字段沿用、总代价求和。
- 新解按 `linear_index` 存（`recomputed`），合并时每个 `linear_index` 各取各的
  新值或旧值，不再把 `note_id` 的多遍压缩成一条。
- 切分重算段后统计每个 `note_id` 的出现步：若各次出现不在同一个可重算段里
  （`segments.size != 1` 或落在冻结步上），把该 `note_id` 钉进 `forcedPlacements`
  并重新 `prepare`；原锁定音也一并保留在强制表里。
- `windowPins` 改判 `assignment.linear_index in recomputed`。

### 2.2 `FingeringEditSession`

- `apply` 用 `event.linear_index` 在 `prev` 主候选里找被编辑的那条旧
  assignment，不再用 `assignmentFor(noteId)`（后者只会拿到聚合值）。
- 新增 `withEditedNote`：`note_id` 相同的所有出现都改弦/品/左手指/`position`/
  `user_modified`，每条的 `linear_index`、`chord_id`、代价字段各自保留；替换掉
  原来 `withAssignment` 用单条 assignment 对象覆盖全部同名条目的写法。
- `withChordMetadata` 仍按和弦 `note_id` 集合统一 `hand_shape_id`/`position`/
  `barre_group_id`：反复的同一和弦在另一遍也要有同一手型元数据。
- 重算后按 `linear_index` 检查 `kept` 与 `neighborsChanged`；`assignments()` 与
  `eventsByNoteId` 保留按 `note_id` 的代表值，供面板显示（H-32 下各遍相同）。

## 3. 测试

新增 `core/fingering/src/commonTest/.../RepeatEditingTest.kt` 3 例（反复两遍的
`a(C3) → b(G3) → c(C4)`）：

1. `resolveLocalAcceptsRepeatedResultAndKeepsEveryOccurrence`：局部重算接受反复
   结果，每个 `linear_index` 一条且升序，两遍指法一致，`a/b/c` 两遍各一条。
2. `editingARepeatedNoteUpdatesBothPasses`：`optionsFor("a")` 给出另一位置后
   `apply` 被接受，两遍的 `a` 都改到目标位置、`linear_index` 互不相同、都标
   `user_modified`、两遍右手一致，其余音不被连带改。
3. `lockUnlockAndReSolveAllWorkOnRepeatedScore`：锁定后整段重算两遍各一条且
   指法一致（含跨段钉住 b/c）；解锁后再重算仍一致。

**先失败后通过**：把 `FingeringSolverImpl.kt` 与 `FingeringEditSession.kt` 暂存
（只留新测试）跑，3/3 失败；恢复实现后全过。

## 4. 验证

- `:core:fingering:jvmTest` 294→297 全绿；`./gradlew jvmTest` 全仓
  1215→1218 全绿。
- route-metrics 五首：top-1 72.4%、弦品 99.7%、前三 96.7%、换把 0.49、硬约束
  0/0；十段：68.0% / 91.8% / 95.1% / 0.46、硬约束 0/0；逐项不变（两套语料都
  没有反复，本批也没有改求解口径）。
- iOS arm64 与 Android 编译、G0 A0/A1 与视觉回归见 §6。

## 5. 限制

- 跨反复边界的连音仍按「起点 → 下一个出现」近似，未按 `pass_number` 分组
  （H-32 遗留，未在本批动 `prepare` 的连音配对）。
- 编辑入口仍是 per `note_id`：UI 不提供「只改这一遍」的语义（与 H-32 相冲突）；
  `apply` 改一个音会同时更新它的所有出现，包括另一遍上同一和弦的元数据。
- 跨段的反复音被钉在 `prev` 值上：解锁/局部重算不能为它重新选型（但能保证
  两遍一致）；要重新自由求解请走整曲 `solve` 或 `reSolveAll` 且各遍同段时。
- 若两遍在 `prev` 里已经不一致，`resolveLocal` 直接抛前置条件异常；本批不负责
  修复坏的 `prev`。
- 右手后置 pass 仍按 `note_id` 写右手（不是按 `linear_index`）；H-32 要求下两遍
  右手一致，这是期望行为，但也意味着无法表达「同一音两遍用不同右手」。
- `:ui` 的 `fingeringEditRows` 仍按时间轴逐事件出行，反复谱的编辑面板会看到同一
  `note_id` 在两遍各一行（改任一行两遍一起变）；行去重属 A3 的 `:ui` 范围，本批
  未动。
- 未在真实反复扫描谱上验证编辑体验（现有反复语料是合成/夹具时间轴）。

## 6. 提交与 G0

- `d1d9cb8 docs(adr): ADR-042 反复谱的编辑与局部重算按 linear_index（T-0203）`
  — A0 G0 通过（KMP jvm+iosArm64、视觉回归 10/10、写权 6 文件全在 A0 范围、
  契约快照未变；规模 6 文件 / 217 行）。
- `c6c7930 feat(fingering): 反复谱指法编辑与局部重算按 linear_index（T-0203）`
  — A1 G0 通过（KMP jvm+iosArm64、视觉回归 10/10、写权 3 文件全在 A1 范围、
  契约快照未变；规模 3 文件 / 366 行）；另单独验证 `:core:fingering` 的
  jvm + iosArm64 编译与 `:android:androidApp:assembleDebug` 通过（Android 需
  `ANDROID_HOME=~/Library/Android/sdk`）。
- 本小节 `docs(handoff)` 提交只补 G0 结果（A0 范围）。

## 7. 证据位置

- 引擎：`core/fingering/FingeringSolverImpl.kt`（`resolveLocal`、`buildBoundary`、
  `shapeOf`、`windowPins`）；
- 编辑会话：`core/fingering/FingeringEditSession.kt`（`withEditedNote`、
  `apply`、`neighborsChanged`）；
- 测试：`core/fingering/src/commonTest/.../RepeatEditingTest.kt`；
- ADR：`docs/adr/README.md` 的 ADR-042；
- 状态：`agents/status.yaml` T-0203 与 T-0205。
