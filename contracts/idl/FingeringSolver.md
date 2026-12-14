# FingeringSolver 行为契约

> 契约版本 `1.0.0` · 对应 IDL [`FingeringSolver.kt`](FingeringSolver.kt) · 数据 schema：[`fingering-result.schema.json`](../schema/fingering-result.schema.json)

## 1. 职责边界

| 做 | 不做 |
|---|---|
| 候选枚举、手型模型、硬约束、代价、束搜索、右手 pima | 不改乐谱数据、不改时间轴 |
| 输出 1–3 条候选 + 可解释代价明细 | 不把算法结果包装成唯一标准答案 |
| 局部重算只碰 dirty ±2 小节 | 不覆盖用户修改、不覆盖锁定音 |
| 同输入同输出、超预算即失败 | 不做单音贪心冒充整句最优（A1 禁止） |

## 2. 方法契约

### `solve(timeline, kb, opts): FingeringResult`

| 项 | 规定 |
|---|---|
| 前置 | `timeline.events[i].linear_index == i`；`score_revision` 与 Score 一致；`opts.beam_width > 0`、`max_candidates >= 1` |
| 后置 1 | 每条候选为每个“需要发声”的事件给出恰好 1 条 assignment；休止与纯延音终点不产生新 assignment |
| 后置 2 | 硬约束违反 = 0；`rule_violations` 不得有 `severity=ERROR` |
| 后置 3 | `candidates.size == candidate_count`，1..`opts.max_candidates`；`candidate_rank` 1 起唯一 |
| 后置 4 | `selected_candidate_rank` 指向存在的候选；默认 = 1（最省力）；无解/无候选时为 0 |
| 后置 5 | 每条 assignment 的 `cost_breakdown` 七项齐全、非负；`algo_version` 回填 |
| 后置 6 | 锁定音（`opts.locked_note_ids`）在所有候选中保持不变 |
| 异常 | 物理无解 → `unsolvable` 非空（不是异常）；超预算 → `BudgetExceededException`；取消 → `ContractCancelledException` |
| 幂等 | 同 timeline/kb/opts（含 `random_seed`）→ 逐字段相等；候选按 rank 升序 |
| 性能 | 单页 ≤400 ms（束宽 64）；整曲分段、每段可取消 |

### `resolveLocal(timeline, prev, dirty): FingeringResult`

| 项 | 规定 |
|---|---|
| 前置 | `prev.timeline_revision == timeline.score_revision`；`dirty` 去重、下标合法 |
| 后置 1 | 锁定音逐字段不变：`prev.locked_note_ids` ∪ `{user_modified==true}` |
| 后置 2 | 重算窗口 = dirty 最小/最大事件所在**谱面小节** ±2 小节；窗口外 assignment 逐字段不变 |
| 后置 3 | 输出的 `locked_note_ids` 至少包含 `prev` 的锁与所有 `user_modified` 的 note_id |
| 空输入 | `dirty` 为空 → 返回与 `prev` 等值的结果（可同实例），不重算 |
| 异常 | 超 120 ms → `BudgetExceededException`；取消 → `ContractCancelledException` |

## 3. 隐性条款 H4：尊重锁定，重算不覆盖用户修改

**文字**：用户改过的音，重算不许覆盖（方案 21.2）。这是用户信任的底线。

**锁定定义（实现必须同时检查两类）**：

1. 显式锁：`FingeringResult.locked_note_ids` / `SolveOptions.locked_note_ids`。
2. 隐式锁：`FingeringAssignment.user_modified == true` 的音。

**“不变”的严格含义**：`string_id/fret/left_finger/right_finger/position/is_hold/is_slide` 逐字段相等；不是“听起来一样”。

**怎么验**：

1. 锁一个音，改它的弦/品，调 `resolveLocal`：该 assignment 逐字段不变。
2. 把一个 assignment 标 `user_modified=true`，不加入 `locked_note_ids`：同样不变。
3. 锁定的音落在 dirty 窗口内：跳过它，只重算窗口内其他音。
4. 锁定音在整曲 `solve` 中：每条候选都保持；无法保持时整体失败，不做“悄悄解掉锁”。

## 4. 候选与代价

- 默认输出 1 条 + 最多保留 3 条候选：最省力（总代价最低）、最少换把、最经典把位。
- 每条候选显示：总代价、换把次数、最大伸展、横按数量、保留音破坏次数、与用户手动指法的差异。
- 七项代价键名固定：`move/stretch/hold/melody/righthand/barre/position`；`details` 至少记录换把起止把位与移动时间窗口。
- 权重不得硬编码在函数里；版本记录在 `algo_version`，问题可复现。
- 硬约束违反 = 0；软约束违反只能 `warn`。

## 5. 性能与确定性

| 项 | 规定 |
|---|---|
| 单页 | ≤400 ms @ beamWidth=64 |
| 整曲 | ≤8 s，有进度可取消 |
| 局部 | ≤120 ms |
| 取消响应 | ≤50 ms |
| 随机 | 只能用 `random_seed` 驱动的确定性 PRNG；禁止 `System.currentTimeMillis()`/平台时间 |
| 网络 | 禁止（无服务端） |

## 6. 符合性测试

见 [`../test/FingeringSolverConformanceTest.kt`](../test/FingeringSolverConformanceTest.kt)。至少覆盖：硬约束 0、锁定不变、user_modified 不变、幂等、候选数/顺序、代价七项、超预算、resolveLocal 窗口。
