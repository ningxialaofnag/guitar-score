# H-23：单次换把不得超过 7 品，超过必须拆两次且中间有可落脚事件簇

> 日期：2026-12-16。依据《五线谱转六线谱技术路线 v1.0》§5.3 H-23 与
> [route-diff.md](route-diff.md) 的差异表。对应任务卡 T-0203（指法求解）。
> 取舍见 ADR-040。

## 1. 路线要求与旧实现

路线 H-23 原文：「同一次换把不得跨越超过 7 个品；超过必须拆成两次，且中间要有可落脚
的事件簇。」

旧实现（`HardConstraints.kt`）的 `HardConstraintConfig.largeJumpFrets = 7` 只生成
`ShiftAssessment.isLargeJump`（`>= 7` 品）和软代价 `large_jump_extra`；硬可行性只看
换把时间比值 `required / available <= 1.4`。注释明确写「大跳不是硬违反」：慢速长音上
10 品也来得及，固定品数禁令会误杀。route-diff 的 H-23 行因此记为 **未对齐**，任务卡
曾问「7 品大跳标为硬性不可行还是高代价」。

本批按路线（算法语义以路线为准）改为硬约束，但先要处理一个实测反例：

```
tarrega-lagrima-e: 出现 unsolvable [UnsolvableNote(linearIndex=4,
    noteId=n1-1-1, reason=NO_FEASIBLE_TRANSITION)]
```

对应 Lágrima 第 1 小节末（1 弦 12 品 E5）→ 第 2 小节首（6 弦空弦 E2）：
`position` 12 → 0（有效品位按 `max(1, position)` 归一为 1），有效品距 11 > 7，
而两事件簇之间没有任何事件。这是吉他上极其常规的「松开左手弹空弦低音」写法；
全空弦手型没有按弦音，左手不固定在琴颈上，把它当作有把位锚点的换把是错的。

## 2. 裁决：何时适用 H-23

见 ADR-040。本批口径：

- **适用范围**：相邻两个事件簇之间的单次换把，且源、目标手型**都有按弦音**
  （`HandShape.stops` 非空）——左手才有「把手锚点」，才谈得上「一次换把」。
- **阈值**：有效品距（`max(1, position)` 之差）**超过** `largeJumpFrets`（默认 7）
  → 硬违反。恰好 7 品合法；`isLargeJump` 仍标记 `>= 7` 并交给软代价加价。
  「超过 7 个品」按字面取 8 品起。
- **中间事件簇**：有中间事件簇时，求解器逐事件簇推进，相邻两段转移各受检查，
  等价于「拆成两次」，中间落脚点就是真实的事件簇；不生成虚拟手位。
- **全空弦豁免**：源或目标手型全是空弦（`stops` 为空）时 H-23 不适用；
  时间模型与其余硬约束照旧。反例正是靠这条恢复可解。

## 3. 引擎实现

- `ShiftAssessment` 新增：
  - `exceedsMaxJump`：`handAnchored && fretDistance > largeJumpFrets`；
  - `handAnchored`：`from.shape.stops.isNotEmpty() && to.shape.stops.isNotEmpty()`；
  - `isFeasible = ratio <= maxAllowedRatio && !exceedsMaxJump`。
  - 时间公式 `requiredMs = (shiftBaseMs + shiftPerFretMs × 距离) × 横按系数` 未变；
    **没有**把拆段虚拟计入时间（ADR-040 否决 C）。
- `HardConstraintKind` 新增 `LARGE_JUMP_NOT_SPLIT("HARD_LARGE_JUMP_NOT_SPLIT")`；
  `checkTransition` 在 H-23 违反时返回它，消息含「H-23」「单次换把上限 7 品」
  「中间没有可落脚的事件簇，必须拆成两次换把」。此时不再同时报时间违反
  （结构上已不可能走这条转移）。
- `BeamFingeringSolver` 原本就用 `checkTransition` 做转移剪枝/预检，规则生效后
  >7 品且两端有锚点的转移自然被剪掉；所有候选路径都失败时该事件报
  `NO_FEASIBLE_TRANSITION`，不返回违反解。
- 契约、`SoftCostModel`、`large_jump_extra` 与 `ALGO_VERSION` 均未改。

## 4. 独立复检

黄金集的 `HardConstraintRecheck`（jvmTest，与引擎分开的第二套事实）新增 H23：

- 取相邻的发声事件簇（按 `absOnsetTicks` 排序，与求解器的事件簇一致）；
- 两端都含按弦音（`fret > 0`）时，`max(1, position)` 之差不得超过 7 品；
- 全空弦事件簇不参与（与 ADR-040 口径一致）；
- `HardConstraintRecheckTest` 新增 `recheckCatchesAnOverLongSingleShift`：
  把中间一个按弦事件簇的把位抬 9 品后，复检必须报 H23。

## 5. 验证

- `HardConstraintFilterTest` 的 H-23 用例改写为 4 例：
  1. 7 品（1→8）：单次换把合法、`exceedsMaxJump=false`、`requiredMs=244`、无违反；
  2. 8 品（1→9）：即使 1000 ms/60000 ms 也判 `LARGE_JUMP_NOT_SPLIT`；反向 11→1 同理；
  3. 阈值可配：`largeJumpFrets=9` 时 8 品交给时间模型（200 ms 可行、180 ms 报
     `SHIFT_NOT_ENOUGH_TIME`）；
  4. 全空弦无锚点：空弦 → 1 弦 12 品（11 品）不违反 H-23；两端有按弦音的
     4→12 品（8 品）仍硬违反。
- `HardConstraintRecheckTest` +1；`:core:fingering:jvmTest` 286→**290**；
  全仓 `jvmTest` 1207→**1211** 全绿。
- `HardConstraintPerformanceTest` 的 1000 条合成序列每 10 条留一条全空弦尾段：
  H-23 后随机大跳几乎每条序列都违反，否则「批次里既有可行也有不可行」的前提会测不到；
  批次规模与性能断言不变。
- 黄金集五首 `GoldenSetReportTest` 全部求解成功且独立硬约束复检 0；
  `route-metrics` 五首 72.4/99.7/96.7/0.49、十段 68.0/91.8/95.1/0.46、
  硬约束列 0/0 与 H1–H11 违反 0 逐项不变（语料没有超过 7 品且两端有锚点的
  相邻换把；Lágrima 的反例由全空弦豁免覆盖）。
- iOS arm64 与 Android `assembleDebug` 编译通过。

### 5.1 G0 与提交

- `3d6daf1 docs(adr): ADR-040 H-23 大跳硬违反与全空弦豁免（T-0203）` — A0 G0 通过
  （KMP jvm+iosArm64、视觉回归 10/10、写权 6 文件全在范围内、契约快照未变；
  规模 6 文件 / 199 行）。
- `1aaddb4 feat(fingering): H-23 单次换把超 7 品硬违反与全空弦豁免（T-0203）` —
  A1 G0 通过（KMP jvm+iosArm64、视觉回归 10/10、写权 6 文件全在 A1 范围内、
  契约快照未变；规模 6 文件 / 267 行）。
- 本笔 `docs(handoff)` 只补本小节；G0 结果写在这里（A1 范围）。

## 6. 限制与未交付

- **不是所有 >7 品换把都能自动救**：如果一段音乐确实要求相邻事件簇之间跨越 8 品以上
  且中间没有可落脚事件簇，求解器会如实报无解（`NO_FEASIBLE_TRANSITION`），不会
  发明虚拟落脚点。现有五首与十段语料均未触发；真实扫描谱上仍需观察。
- 全空弦豁免是本 ADR 的口径：路线原文未写，但字面执行会误杀 Lágrima 的常规写法。
  若作者认为全空弦后的超高把位也应受限，可改成只在「源手型全空弦且音在空弦」时豁免，
  并同时修订路线 H-23 的说明。
- 恰好 7 品仍合法并计入 `isLargeJump` 软代价（`large_jump_extra`）；本批没有把
  「7 品」升级为硬违反。
- `route-metrics` 的硬约束列仍只统计 H1–H5 / H10–H11；`HardConstraintVerifier` 未加入
  H-23。H-23 的自动证据是引擎测试、黄金集独立复检与无解回归。工具侧计数留后续批次。
- H-08（滑音种类消费）在本批顺手更新了 route-diff 的陈旧状态；H-32（反复两遍
  同一 `note_id` 指法一致）已于 2026-12-16 落引擎侧（见
  [route-repeat-consistency.md](route-repeat-consistency.md)）；§6.4 空弦按乐句/
  时值加权仍是后续项。

## 7. 证据位置

- 规则与裁决：`core/fingering/HardConstraints.kt`（`ShiftAssessment`、
  `HardConstraintKind.LARGE_JUMP_NOT_SPLIT`）、`docs/adr/README.md` 的 ADR-040；
- 引擎接线：`BeamFingeringSolver` 的 `checkTransition` 调用；
- 测试：`core/fingering/src/commonTest/.../HardConstraintFilterTest.kt`、
  `src/jvmTest/.../HardConstraintRecheck.kt` 与 `HardConstraintRecheckTest.kt`、
  `GoldenSetReportTest`；
- 度量：`docs/handoff/route-metrics.md` 的边界说明；
- 测试数：`:core:fingering:jvmTest` 290、全仓 `jvmTest` 1211。
