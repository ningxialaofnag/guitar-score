# LayoutEngine / LayoutResult 行为契约

> 契约版本 `1.2.0` · 对应 IDL [`LayoutEngine.kt`](LayoutEngine.kt) · 数据 schema：[`layout-result.schema.json`](../schema/layout-result.schema.json)

## 1. 职责边界

| 做 | 不做 |
|---|---|
| 断行、两端对齐、纵向分层、分页 | 不画像素、不碰字体文件/平台文本 API |
| 输出一次横向坐标，五线谱/六线谱共用（F-04） | 不提供“只有整页坐标”的结果 |
| 支持按 system 取子集，子集相对坐标不变 | 不把排版结果当权威数据入库 |
| 失效标记 | 不在 `invalidate` 里重建、不访问平台 |

## 2. `build` 契约

| 项 | 规定 |
|---|---|
| 签名 | `build(score, timeline, fingering, vp, mode, opts = LayoutOptions()): LayoutResult` |
> **排版按记谱顺序，不按演奏顺序**（2026-12-14 定，RFC-2026-003）：反复段落靠反复记号表示，**绝不把同一段音乐印两遍**。`timeline` 只用于建立「线性序号 → 谱面位置」的映射，不得改变印出来的内容或列数。按遍数排版会让一首 32 小节、反复 5 次的曲子印成 160 小节，产品不可用。
>
> **`timeline` 是必需的**（2026-12-14 补，RFC-2026-002）：线性序号一律取 `timeline.events[i].linear_index`。有反复的谱面里，(measure_index, onset) 编号与线性序号不同，排版层自行编号会让光标与高亮错位。`timeline.score_revision` 与 `score.score_revision` 不一致时返回过期错误。

| 前置 | `score.score_revision == fingering.timeline_revision`；视口宽高 > 0 |
| 覆盖 | **排版按记谱顺序，每个小节恰好出现一次**；`measure_span` 按记谱顺序推进，单 system 内 `from <= to`；`linear_index_span` 允许因反复非连续；同一 `note_id` 的多遍共享同一个 `event_x` |
| 对齐 | `event_x` 按**本行印出顺序**排列（同一时刻和弦共享一项）；`eventX(li)` 返回该线性事件对应谱面位置的 x；**只有无反复谱面**才等于 `event_x[li - span.from]`；行内非降序 |
| 共用 | 同一线性事件在五线谱与六线谱上 `eventX` 完全相同（断言 <0.5 px） |
| 记录 | `built_from` 记 engine/font/rules 版本 |
| 派生物 | 不写回 Score、不入库；只可缓存，随时可重建 |
| 缺指法 | 指法未就绪时用空指法也要出谱骨架（“先看到谱”），不得拒绝 |
| mode | `page` 整页 / `spread` 双页 / `performance` 按行裁切，后者仍须支持 `system()` |
| 异常 | 前置不满足 → `ContractPreconditionException`；超 200 ms → `BudgetExceededException`；取消 → `ContractCancelledException` |
| 幂等 | 同输入同规则版本 → 逐字段相等（浮点精确位） |

## 3. `LayoutResult` 契约

| 成员 | 规定 |
|---|---|
| `system(index)` | `0 until system_count`；越界 `IndexOutOfBoundsException`；返回子集内相对坐标与整页一致 |
| `eventX(linearIndex)` | 全系统唯一横向来源；`0 until event_count`；返回该线性事件**对应的谱面位置**的 x（多遍共享同一 x）；无反复时等于 `event_x[li - span.from]` |
| `invalidate(reason)` | 只置标记；幂等；不同原因累加；不重建、不抛异常 |
| `is_valid` | `invalidation_reasons.isEmpty()` |
| 失效后 | 旧坐标可读用于收尾，但不得用于新帧；调用方必须重建 |
| 不可变 | `system/pages/event_x` 对外只读；`invalidate` 是唯一的可变状态 |

## 4. 隐性条款 H5：eventX 只有一个来源

**文字**：横向坐标只有一个来源，渲染层不许自算（F-04）。任何模块自行计算横向位置都算缺陷。

**谁必须从这里取**：

| 消费方 | 取法 |
|---|---|
| 五线谱渲染 | `sys.event_x` / `glyph.x` |
| 六线谱渲染 | 同一个 `sys.event_x`，不得按弦品重算 |
| 播放光标 | `layout.eventX(linearIndex)` |
| 错误高亮 | `layout.eventX(linearIndex)` |
| 手写笔批注锚点 | `event_x` + 渲染层回传的 `Transform` |
| 演奏模式按行放大 | `system(index)` 子集 + 统一缩放，不改 x |

**禁止**：按时间比例、按音符序号、按文本 advance、按六线谱自己内容反推 x。第二套坐标一旦存在必然漂移。

**怎么验**：

1. 同一事件分别读五线谱/六线谱绘制路径，断言 x 差 <0.5 px。
2. 取 `system(k)`，对其中每个事件断言 `eventX(li)` 落在该 system 内，且**无反复谱面**上等于 `system(k).event_x[li - span.from]`；有反复谱面上断言同一 `note_id` 的多遍 `eventX` 相等。
3. 用 `PERFORMANCE` 模式取单 system，缩放后断言相对坐标（相邻事件 x 差）不变。
4. 静态检查：渲染模块不得出现“时间比例/总宽”一类 x 计算（评审 + grep）。

## 5. 子集不变式

`system(k)` 返回的 `event_x` 是**页面逻辑坐标**，不是重新从 0 开始。演奏模式只做统一缩放与平移，因此：

- 对任意同一 system 内的事件 `a, b`：`event_x[b] - event_x[a]` 在整页与子集结果中相等。
- 分页/断行改变时 `layout_id` 必须变化，旧 `LayoutResult` 必须被 `invalidate(RULES/VIEWPORT)`。
- 缓存键至少包含 `score_revision + viewport(宽高/朝向/scale) + mode + rules_version`。

## 6. 失效原因

| reason | 触发 |
|---|---|
| `edit` | 乐谱/指法修改（`score_revision` 变化） |
| `viewport` | 窗口尺寸或朝向变化 |
| `zoom` | 缩放跨断点 |
| `rules` | 排版规则/字体版本变化 |

四者任一发生即失效重建（方案 5.8）。`invalidate` 本身不重建。

## 7. 符合性测试

见 [`../test/LayoutEngineConformanceTest.kt`](../test/LayoutEngineConformanceTest.kt)。至少覆盖：覆盖完整、x 唯一、五线六线差 <0.5 px、子集不变、失效标记、幂等、过期输入拒绝、缺指法出骨架。
