# Semantics 行为契约

> 契约版本 `1.1.0` · 对应 IDL [`Semantics.kt`](Semantics.kt) · 数据 schema：[`score.schema.json`](../schema/score.schema.json)

## 1. 职责边界

| 做 | 不做 |
|---|---|
| 反复/一二房/D.C./D.S./Coda/Fine → 唯一线性序列 | 不改谱面（不重排、不打乱小节） |
| 输出线性序号，作为全系统唯一时间坐标（F-02） | 不把线性序号当小节号给界面（界面只用 `score_measure_index`） |
| 乐理校验（时值、延音/连音、同弦冲突、变音作用域） | 不修数据、不自动“修正”用户谱面 |
| 死循环防护 | 不挂死、不静默截断 |

## 2. 方法契约

### `expand(score): LinearTimeline`

| 项 | 规定 |
|---|---|
| 前置 | `measure_index` 连续；事件内 `measure_index` 与外层一致 |
| 后置 1 | `events[i].linear_index == i`，0 起连续 |
| 后置 2 | 按绝对 `onset_tick` 非降序；同一 tick 顺序稳定（构建方定义并写死） |
| 后置 3 | `playback_map` 与 `events` 一一对应、同序 |
| 后置 4 | `pass_number >= 1`；`jump_reason` 只能是 `normal/repeat_start/repeat_end/volta/dc/ds/coda/fine` |
| 后置 5 | `total_ticks >= 最后事件 onset + duration` |
| 后置 6 | 不修改入参 Score |
| 异常 | 超 4× 上限 → `ExpandLoopException`；前置不满足 → `ContractPreconditionException` |
| 幂等 | 同 Score → 逐字段相等 |

### `validate(score): List<Issue>`

| 项 | 规定 |
|---|---|
| 返回 | 顺序稳定：`measure_index → note_id → code`；便于快照测试 |
| 不抛 | 内容错误是数据，不是程序错误；空输入返回 `[]` |
| severity | `error` 必修；`warn` 可疑；`info` 提示 |
| 至少检查 | 小节时值与拍号；延音两端同音高；连音两端不同音高；延音终点右手为空；hammer/pull 目标右手为空且同弦；同弦不同品冲突；变音作用域 R1–R7；指法字段范围 |

## 3. 隐性条款 H3：死循环防护上限 = 谱面长度 4 倍

**文字**：`expand` 必须设置上限 `4 × score 中 Event 总数`；超过即抛 `ExpandLoopException`，不得挂死、不得静默截断（方案 5.4）。

**口径必须写死**：

- “谱面长度” = `Score.measures[].voices[].events[]` 的元素总数（含休止与装饰音）。
- 不是小节数、不是声部数、不是展开后事件数。
- 上限是**硬编码契约**，不是 `SolveOptions` 那种可调参数。要改必须走契约变更。
- 触发时不要返回部分 `LinearTimeline`；异常里带 `limit/observed/last_measure_index`。

**为什么容易错**：`D.S. al Coda` 指向自己、`Repeat` 的 `from > to`、二房缺终止条件，都能让展开器死循环。如果只在开发机上“看起来能跑”，上线遇到一份坏谱就挂死。

**怎么验**：

1. 构造 `Repeat(from=0,to=0,times=2)` + `Jump(D.S.)` 指向自身：断言抛 `ExpandLoopException`，不是超时/挂死。
2. 构造正常 4 声部谱：`limit == 4 * 事件总数`，展开数远小于上限，不误报。
3. 构造刚好等于上限的谱：允许通过；超过 1 个事件即抛。
4. 在协程/线程外测：`withTimeout(2s)` 内必须返回。

## 4. 展开规则表（必须逐条测）

| 记号 | 处理 |
|---|---|
| 简单反复 | 区间内重复，默认 2 遍，可配置 |
| 多遍反复 | 按标注遍数 |
| 一房/二房 | 第 n 遍只走第 n 房，跳过其他房 |
| D.C. al Fine | 回到开头，到 Fine 停止 |
| D.C. al Coda | 回到开头，到 To Coda 跳入 Coda |
| D.S. al Fine / al Coda | 回到 Segno |
| Fine | 终止点 |
| 嵌套反复 | 内层先展开 |

## 5. 变音作用域（validate 的第二道闸）

R1 调号生效到下一调号；R2 临时记号只在本小节、同音名、同八度；R3 不影响其他八度；R4 临时记号优先于调号且可被覆盖；R5 tie 跨小节延续状态（R2 的唯一例外）；R6 谱号变化重置谱面映射但不清临时记号；R7 8va/8vb 只影响显示与换算。实现为纯函数，状态按 `(小节, 八度, 音名)` 索引。

## 6. 符合性测试

见 [`../test/SemanticsConformanceTest.kt`](../test/SemanticsConformanceTest.kt)。至少覆盖：展开事件数与人工一致、线性序号连续、pass_number、jump_reason、死循环抛错、validate 不抛、变音用例。
