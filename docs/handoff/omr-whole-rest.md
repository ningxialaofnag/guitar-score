# 校对页整小节休止符

2026-12-16 · T-0507 P3 校对补齐

## 背景

上一批补了「插入休止符」，但只能以已有事件为锚点；空小节仍然只能先「加第一个音」再改成休止符。
OMR 整小节漏识别、或用户插入空小节后，真实谱面往往就是一条整小节休止。本批在空小节上补
「放整小节休止」，让空小节可以一步填成合法的整小节休止，不先造一个音再转换。

## 交互

- 右栏「空小节 N 个」区每行在「加第一个音」旁新增 **放整小节休止**。
- 右栏小节导航行在选中的小节为空时，也出现 **放整小节休止**（与「加第一个音」并排）。
- 点击后在第一个声部/part 的 tick 0 放入一条占满整个小节时值的休止符，并自动选中它
  （右栏列表显示 `n1-2-5 · 休止 · 无原图框`），空小节卡随之消失。
- 走既有 `withEditedScore`，与撤销/重做、未保存提示、保存校验一致；新休止可继续用
  「休止换音」「删除休止」「前插休止/后插休止」「音换休止」等既有编辑。

![空小节卡出现放整小节休止按钮](assets/android-omr-whole-rest-empty-2026-12-16.png)
![放整小节休止后自动选中新休止](assets/android-omr-whole-rest-selected-2026-12-16.png)
![保存后曲谱](assets/android-omr-whole-rest-saved-2026-12-16.png)

## 数据规则

### `addWholeMeasureRestToEmptyMeasure(score, measureIndex)` → `InsertedNote?`

- 只接受**完全没有事件**的小节（没有任何音也没有任何休止）；有事件、下标越界返回 null。
- 声部取该小节已有的第一个声部；没有声部时沿用 `score.parts.first().part_id` 建 voice 0。
- 休止符时值 = 小节当前 `duration_ticks`（大于 0 时），否则按当时生效拍号的名义长度
  （`nominalMeasureTicks`，无拍号按 4/4）；新休止符 `onset_tick = 0`。
- 小节长度与后续小节 `start_tick` **不变**：整小节休止正好占满当前小节，不需要像
  `insertRest` 那样顺延事件或重算后续起点，也不改拍号。
- 新 `note_id` 沿用 `n{part}-{measure}-{seq}`（`newNoteId`，取同 part 同小节序号最大值 + 1，
  且避开全曲已有 id）；在插过空小节、后续小节事件仍带着旧小节序号的 id 时，新 id 可能像
  `n1-2-5` 这样跳过，导出再导入会按文档顺序重新编号。
- 不写音高、临时记号、指法、延音线/连音线、力度、技法、附点（`dots=null`）；不改
  `score_revision` 以外的结构、`playback_map`、`unparsed_nodes`。

## 验证

- `ProofreadingFlowTest` 51→52，新增
  `addWholeMeasureRestToEmptyMeasureFillsMeterAndRoundTrips`：
  - 有事件的小节、越界返回 null；
  - 4/4 插空小节后放整小节休止：单条休止、onset 0、时值 1920 等于小节长度、新 id 不冲突、
    小节长度与后续 `start_tick` 不变、再放返回 null、`ScoreSemantics.validate` 无 ERROR；
  - 导出再导入：4 小节、空小节处 1920 时长单条休止、`start_tick` 仍 `0/1920/3840/5760`；
  - 3/4 末小节改拍号并删掉一个四分音后在末尾插空小节，放整小节休止时值 1440、
    无乐理错误、导出再导入仍 1440。
- `:ios:app:jvmTest` **223→224**、全仓 `jvmTest` **1515→1516** 全绿；三个工具模块 35 个全绿。
- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 编译通过。

### Android Pixel Tablet API 36 模拟器实测

Debug 包，真实 `adb input tap`（`n24-app-p01.png`）：

| 操作 | 观察 |
|---|---|
| 导入 `n24-app-p01.png` | 64 音、0 休止、**0 错 0 警 0 提** |
| 小节选择点 `2` | 选中 `n1-1-1`（记谱 G3 / 实音 G2），第 2/16 小节 |
| 点「在后方插入空小节」 | 小节号 `2a`，空小节卡显示「第 3 小节 · 显示号 2a · 长度 1920 tick」，校验仍 0 错 |
| 点空小节卡「放整小节休止」 | 「谱面音符 64 个 · 休止 1 个」，`已选：n1-2-5 · 休止 · 无原图框`，校验 **0 错**；空小节卡消失 |
| 保存并取回 | `mx-cd91957e7a20891a60383eb86ce38526`，MusicXML **15159** 字节、**17** 小节、64 发声音符 + **1** 休止，小节号 `1/2/2a/3/…/16`，第 3 小节（2a）单条休止 `duration=1920` |
| `score-lint check` | 17 小节 / 事件 65（发声 64、休止 1、纯延音终点 0）/ 问题 0 条，退出 0 |
| 点「撤销」×2 | ①回 0 错、64 音、0 休止且 2a 空小节卡恢复；②再撤销插入空小节，回到 **16** 小节、64 音、0 休止、0 错 |

## 限制

- 只能给**完全没有事件**的小节放；已有休止的小节要改时值/增删，不能一键换整小节休止。
- 只写第一个声部/part；多声部或多谱表的其余声部不补休止。
- 时值取 `measure.duration_ticks`（当前小节长度），不是强制当时拍号的名义长度；若小节长度本身
  已与拍号不符，整小节休止会复制这个长度，仍需另改时值/拍号/小节长度。
- 新休止没有原图框，也不重绘在原图上；只能从右侧列表/小节导航/校验看到。
- 只能通过选中事件或小节选择定位空小节；加入整小节休止后该小节恢复为有事件小节。
- 真实老扫描 10 页审计口径中的 8 个多出音未逐页走界面；iPad 仍锁屏未点验；手机窄屏未走查。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`（`addWholeMeasureRestToEmptyMeasure`）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
