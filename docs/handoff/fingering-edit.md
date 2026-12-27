# 指法编辑与锁定（T-0305）——交接说明

> 本文只写**事实与约定**，不写计划。数字全部来自本机一次真实运行（2026-12-14，
> JDK 21.0.2 / macOS arm64 / Kotlin 2.4.10），不是估算。

## 1. 这张卡到底交付了什么

| 层 | 位置 | 内容 |
|---|---|---|
| 锁定与重算语义 | `core/fingering/FingeringEditSession.kt` | 校验一次编辑 → 写回并标 `user_modified` → 以该音为 dirty 调 `resolveLocal` → 复核冻结段 |
| 生产用知识库句柄 | `core/fingering/FingeringKnowledgeBase.kt` | 契约 `KbHandle` 的生产实现（补掉 `tools/score-lint` 里那份临时实现留下的欠账） |
| 面板 | `ui/src/commonMain/.../edit/FingeringEditPanel.kt` | 纯 Compose 组件：只画 + 上报点击，不碰数据 |
| 只读投影 | `ui/src/commonMain/.../edit/FingeringEditRows.kt` | `FingeringResult` → 行/选项视图；含「上一个/下一个」的边界逻辑 |
| 宿主与验收 | `ui/preview/.../EditPanel.kt` | 把两者接起来；在真实乐谱上跑剧本、出面板图 |

面板图：[assets/edit-panel.png](assets/edit-panel.png)。**这是代码画出来的**（Compose
离屏渲染 `ImageComposeScene`），不是设计稿。

## 2. 「重算不覆盖」是怎么保证的

一句话：**编辑必须同时写进 `prev` 并打上 `user_modified`**，否则下一次局部重算就会把它冲掉。

四种状态与结果：

| 状态 | 重算时 | 解除方式 |
|---|---|---|
| 显式锁定 `locked_note_ids` | 逐字段不变 | `unlock()` |
| 用户改过 `user_modified` | 逐字段不变 | `unlock()`（同时清标记） |
| 含锁定音的和弦里的**其它**音 | 也被冻结（引擎比契约更保守） | 先解除该和弦的锁 |
| 其余音 | 按窗口重解 | — |

「整和弦冻结」是引擎的既定策略（`FingeringSolverImpl.resolveLocal` 的 KDoc §锁定与冻结）：
同一和弦共享一只手，单独改同和弦其它音的手指很可能连带改掉锁定音的 `position`。
只有整和弦冻结才能无条件保证「逐字段不变」。

## 3. 实跑证据

### 3.1 真实乐谱上的剧本（`sor-op60-no1-c-major.musicxml`，64 个可编辑音）

```
指法编辑：64 个可编辑音，已锁 0 个
剧本音 n1-0-1（C3）：5弦3品⓷ → 6弦8品⓵（邻音重算=true）；整段重算后 6弦8品⓵ → 逐字段不变 ✓
```

`邻音重算=true` 是关键：说明这次重算**确实动了别的音**，而用户改的那个音没被带走。
如果重算本来什么都不动，「不变」就什么都没证明。

### 3.2 单元测试

| 测试 | 数量 | 覆盖 |
|---|---|---|
| `core/fingering/FingeringEditSessionTest` | 10 | 编辑生效、邻音重算不覆盖、整段重算不覆盖、显式锁、**解锁后必须被改回来**（非空洞证据）、五类拒绝 |
| `ui/.../FingeringEditRowsTest` | 6 | 行按时间轴排序（不是 assignment 顺序）、手指符号、两种锁都要显示、缺 assignment 跳过、上下跳边界 |

`:core:fingering` 全量 **207 个测试全绿**（本次运行），`:ui` 全绿。

### 3.3 性能（本机，非目标机）

| 场景 | 实测 | 预算 |
|---|---|---|
| 整页 352 事件、窗口 5 小节重算 | 中位 **6 ms**（最好 6 / 最差 17） | 120 ms（N-08） |
| 带 12 个锁定的整页求解 | **107 ms** | 400 ms（N-07） |

一次编辑只重算 ±2 小节窗口，所以是毫秒级，不是秒级。

## 4. 五类拒绝（`EditRejection`）

| 码 | 什么时候 |
|---|---|
| `UNKNOWN_NOTE` | `note_id` 不在时间轴里 |
| `NOTE_IS_REST` | 目标是休止符 |
| `OPEN_STRING_FINGER` | 空弦给了手指 / 按弦没给手指 |
| `UNPLAYABLE_POSITION` | 该弦该品超出可发声音域 |
| `WRONG_PITCH` | 该弦该品发的不是这个音高（**改了就是弹错音**） |
| `SHAPE_CONFLICT` | 与同和弦其它音物理冲突（同弦两落位 / 一手指两品 / 手指与品位不同序 / 把位越界） |
| `OUT_OF_RANGE` | 弦号/品位越界（调用方缺陷） |

`SHAPE_CONFLICT` 的判定**复用 `HandShape` 的构造器不变式**，不另写一套规则：求解器内部
用的是同一个构造器，所以不会出现「界面说能改、求解器说不可行」。

## 5. 已知缺口（别当成已解决）

1. **代价字段会过期。** 被编辑的音冻结后，它的 `cost_breakdown` / `total_cost` 仍是
   改动前那套数字：一次编辑只重算了邻音的转移代价，不重算「锁定和弦自身的形状代价与
   进入它的换把代价」。**编辑后的结果只能用来显示指法，不能拿去给黄金集打分**；
   要打分必须从 `solve` 重新开始。界面若显示代价，请同时显示「已手动编辑」。
2. **候选列表按「位置 × 手指」展开**，同一弦品会出现 4 行（每个手指一行）。物理上都成立，
   但用起来偏长。要不要按「手型自然度」再滤一层，需要有人拍板——滤错会挡掉高手的选择。
3. **面板没有撤销。** 改错了只能再改回去，没有 undo 栈。
4. **只做了单品编辑**（一个音一次）。批量选择、按和弦整体换把位、按候选整体切换都没做。
5. **没有在真机上点过。** 面板只在桌面离屏渲染里跑过；iPad/安卓的触摸目标尺寸、滚动手感
   都未验证（属 T-0303/T-0601 的范围）。
6. **右手沿用旧值。** 改弦之后右手手指仍是原来的（契约 H4 要求锁定音右手逐字段不变）。
   这可能出现「新弦配旧手指」的不自然分配；要重分配得先解锁。

## 6. 顺手补掉的一个欠账

`tools/score-lint` 里有一个 `TheoryKbHandle`，注释写着「正式实现应落在…届时本类删除」。
现在契约 `KbHandle` 的生产实现落在 `core/fingering/FingeringKnowledgeBase.kt`：

- 为什么不在 `core:theory`：它要 `SoftCostRules`（本模块的东西），放 theory 会反向依赖；
- 工具的临时实现已删除，工具与预览程序共用同一份；
- **没有伪造任何数值**：定弦/指板来自 `StandardGuitarKnowledgeBase`，权重来自
  `SoftCostRules.builtInDefault()`（与 `rules/v1.0.0/fingering-weights.yaml` 逐字段一致）。
- 版本化配置加载仍未实现：`requested_version` 恒为空、`is_fallback` 如实为 true。

删除前后跑黄金集**逐字段一致**（71.3% / 99.7% / 87.8% / 78.0% / 硬违反 0 / 连音 4），
所以这次重构没有动任何标定。

## 7. 怎么跑

```bash
# 面板图 + 真实乐谱剧本（不开窗口）
./gradlew :ui:preview:run --args="--edit --no-window --out /tmp/editout"

# 带窗口：左边看谱、右边改指法（本机可用，截图不可用——无屏幕录制权限）
./gradlew :ui:preview:run --args="--edit"

# 只跑相关测试
./gradlew :core:fingering:jvmTest --tests '*FingeringEditSessionTest*'
./gradlew :ui:jvmTest
```
