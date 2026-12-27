# 校对页拆分与合并小节

2026-12-16 · T-0507 P3 校对补齐

## 背景

校对页已能逐音改音高/时值、删音、补缺音、增删连音线、改调号拍号、撤销/重做，
以及整小节删除。剩下两类常见的小节结构错误没有界面：

- OMR 把一个真实小节误认成两条小节线，变成两个短小节 → 需要**合并**。
- OMR 漏掉一条小节线，把两个小节并成一个长小节 → 需要**拆分**。

本轮补上 `splitMeasure` / `mergeWithNextMeasure` 及校对页「结构」行。插入空小节
仍未做（它还需要配套的“在空小节里加第一个音”，留到下一轮）。

## 交互

选中某个音符或休止符后，编辑区在「小节」行下方出现「结构」行：

- **从此音拆分**：以所选音的起点为拆分点，把当前小节拆成两个小节。拆分点前
  的内容必须刚好收在拆分点，且没有普通音符/休止符跨过拆分点；否则按钮置灰并
  显示原因（例如「拆分点在小节起点，前面没有可拆的内容」）。
- **与下一小节合并**：把当前小节和下一小节合成一个。最后一小节、下一小节改调号/
  改拍号、或下一小节是反复/二房起点、跳转目标/Coda 起点时按钮置灰并显示原因。
- 两个操作都立即生效，走既有 `withEditedScore` 与 32 步撤销/重做栈；选中音按
  `note_id` 保持，拆分后它会留在新小节。
- 没有二次确认：拆分不删内容，合并只去掉小节边界；都可撤销。删除整小节仍保留
  两步确认。

![合并后出现小节时值错，保存禁用](assets/android-omr-measure-merge-2026-12-16.png)
![在所选音处拆分后校验恢复 0 错](assets/android-omr-measure-split-2026-12-16.png)

## 数据规则（`ProofreadingEdits.splitMeasure`）

- 拆分点 `t` 是所选事件的 `onset_tick`，必须满足 `0 < t < duration_ticks`。
- 起点 `< t` 的事件留在原小节；起点 `>= t` 的事件移入新小节，`onset_tick -= t`。
  前半长度 `= t`，后半长度 `= 原长度 - t`；两半与所有后续小节的 `start_tick`
  从 0 重新累加，事件 `measure_index` 重编。
- 阻断条件（`splitBlockReason`）：小节下标越界、`t` 不在小节内部、有任何非装饰音
  事件满足 `onset < t < onset + duration`（事件不能跨小节）、或拆分点前事件的
  最大结束 tick 不等于 `t`（否则导出后前半小节会被解析成更短的长度，后续音乐
  整体前移）。休止符也参与跨过/收满检查。
- 显示小节号：原小节保留自己的 `number`，新小节用「原号 + a/b/…」并在冲突时继续
  递增；不重编其它小节的号。所以从 `2` 拆出的后半是 `2a`，而不是重新编号。
- 调号/拍号：原小节之后的声明下标 +1；原小节自身的声明不动；两半都沿用原小节
  原来生效的调号/拍号，不新增/删除声明。
- 速度：按小节内 tick 归入两半（`tick >= t` 的移到新小节并减去 `t`）；后面小节
  的速度下标 +1。排练记号没有小节内 tick，留在原小节，后面小节下标 +1。
- 反复/二房：起点在原小节时不动；终点在原小节时延到新小节（保留“到原小节末尾”
  的区间含义）；其余下标 +1。
- 跳转：`from` 与 `fine_measure_index` 是“奏完本小节后”的结束锚点（Fine 记号
  本身同理），落在原小节时映射到新小节；`target_measure_index`、`coda_measure_index`
  与 Coda 定位记号是小节起点锚点，落在原小节时留在原小节。其余下标 +1。
- `unparsed_nodes`：路径里大于原小节号的 `measure[n]`（1 起）+1。原小节内的
  未解析片段留在前半；没有 tick 信息，无法自动按内容分到后半。
- `score_revision + 1`；拆分不删除事件、延音线、连音线、和弦、指法与力度，
  跨拆分的延音/连音保持合法。

## 数据规则（`ProofreadingEdits.mergeWithNextMeasure`）

- 第一小节的显示号、调号/拍号声明与事件保留；第二小节事件整体 `onset_tick +=
  第一小节.duration_ticks`，按 `(part_id, voice_index, staff_index)` 并入相同声部，
  没有对应声部就新建一个 `Voice`。合并后长度 = 两小节长度之和，后续小节下标 -1、
  `start_tick` 重算，事件 `measure_index` 重编。
- 下一小节与第一小节相同的调号/拍号声明被吸收（不重复写），后面声明下标 -1。
- 阻断条件（`mergeBlockReason`）：下一小节改调号、改拍号（合并后会变成小节中途
  换调/换拍，模型无法表达）、下一小节是反复起点、二房起点、跳转目标或 Coda 目标。
  最后小节和越界下标同样拒绝。
- 速度记号保留小节内位置：第二小节的速度 `tick_in_measure + 第一小节长度` 移入
  合并后小节；后面小节下标 -1。
- 排练记号没有小节内 tick：第二小节的排练记号移到合并后小节的起点（后退到第一
  小节开头，属于模型限制）；Coda 定位记号合并时也收到合并小节起点。两者都不参与
  播放跳转，但会改变印刷记号位置。
- 反复/二房的终点、跳转发声处与 Fine 落在第二小节时收拢到合并后小节下标（它们
  都是“到该小节末尾”的结束锚点）；开始/目标类锚点已被上面拒绝。
- `unparsed_nodes`：第二小节的 `measure[n]` 路径并入第一小节路径，后面小节号 -1；
  同一父路径下先排第一小节片段、再排第二小节片段，重新编号 `order_index`。
- `score_revision + 1`；合并本身不丢事件。

## 测试与验证

`ProofreadingFlowTest` 新增 4 个测试（34→38）：

1. `splitMeasureMovesSecondHalfAndRemapsStructure`：八分音符长小节（G 大调、含跨
   拆分的延音线）在所选音起点拆开，检查长度/起点/事件/延音、调号拍号继承、
   速度与排练记号、`unparsed_nodes` 路径、导出再导入；并检查小节起点、拆分点
   越界、音符跨过、缺失首尾等阻断。
2. `splitMeasureRemapsPlaybackAnchorsByStartAndEnd`：反复/二房起点不动、终点延到
   新小节；D.C. 目标、To Coda 目标、Coda 记号留原小节，跳转发声处、Fine 移到
   新小节。
3. `mergeMeasuresRejoinsSpuriousBarlineAndRestoresMeasureLength`：三小节页
   （「2 个四分音符 + 2 个四分音符 + 4 个四分音符」，前两半各 960 tick）合并
   后恢复 4/4 的 1920 tick，事件时值/位置、显示号、调号、速度、未解析片段与
   导出往返一致；阻断最后一小节与越界下标。
4. `mergeBlockReasonsCoverSignaturesAndPlaybackStarts`：允许的结束锚点收拢到
   合并后小节，之后下标 -1；反复起点、二房起点、跳转目标、Coda 目标、下一小节
   改调号、改拍号全部拒绝，且被拒绝时不产生新乐谱。

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew --offline jvmTest :ios:app:compileKotlinIosArm64 :android:androidApp:assembleDebug
```

- 全仓 `jvmTest` **1502** 个全绿（原 1498）；`ProofreadingFlowTest` **38** 个（原 34）；
  `:ios:app:jvmTest` **210** 个（原 206）。
- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 通过。
- 代码提交 G0 A4 通过：写权边界、依赖方向、契约快照、格式/卡号/规模均过，视觉
  回归 **29/29 0 px**；测试提交 G0 A4 通过（`VISUAL_SKIP=1`，仅测试）。

### Android Pixel Tablet API 36 模拟器实测

Debug 包，`n24-app-p01.png`（清晰页，原 64 音、16 小节、0 错），用一次性脚本经
adb `input tap` 真实点击：

| 操作 | 观察 |
|---|---|
| 识别完成 | `校验 0 错 · 0 警 · 0 提`，`谱面音符 64 个` |
| 选 `n1-1-1`（第 2 小节首音） | 「结构」行出现；「从此音拆分」置灰并提示「拆分点在小节起点，前面没有可拆的内容」；「与下一小节合并」可点 |
| 点「与下一小节合并」 | 选中保持；删除行显示「删除第 2 小节」「整小节 8 个事件一起移除」；校验 1 错 `MEASURE_DURATION_MISMATCH`：小节 2 长度 3840 tick，与拍号 4/4 要求的 1920 tick 不符；顶栏「保存到曲库（待处理 1）」禁用 |
| 滚到 `n1-2-1`（A3）选它 | 「结构」行恢复默认可操作提示；「从此音拆分」和「与下一小节合并」都可用 |
| 点「从此音拆分」 | 校验清零 `0 错 0 警 0 提`，保存按钮恢复；选中仍是 `n1-2-1`，调号/拍号行显示「第 3 小节生效」 |
| 点「撤销」 | 校验回 1 错，保存回「待处理 1」 |
| 点「重做」 | 校验回 0 错，保存恢复 |
| 保存到曲库 | `mx-cd91957e7a20891a60383eb86ce38526`；取回 MusicXML **14990** 字节、**16 小节**、**64** 个发声音符、`measure number` 为 `1/2/2a/4/5/…/16`，第 2、3 小节各 4 个音 |
| `score-lint check` | 16 小节 / 事件 64（发声 64、休止 0）/ 问题 0 条，退出 0 |

这次模拟器操作是先在正常 4/4 谱面上**合并两个满小节**（故意造成 3840 tick 的
时值错，验证错误反馈与保存禁用），再**选第二半首音拆回**并撤销/重做。它验证了
两个按钮、阻断提示、校验、撤销/重做与保存导出；不是“修复某张真实老扫描合并
小节”的证据。OMR 误拆两半的恢复由上面的合成测试 3 覆盖。

## 限制

- 拆分点只能选一个事件的起点，且必须满足“前半收满、无事件跨过”；不是任意
  tick 的剪切。真实乐句中间的任何非小节线拆分都会立刻出现小节时值错（要再改
  拍号或删音），这是如实报告，不会自动补休止或改拍号。
- 小节显示号只在新增小节上追加 `a/b/…`；原印刷号保留，所以可能出现
  `1/2/2a/4` 这种号段，界面「第 N 小节」仍按键的下标数。
- 排练记号与 Coda 定位记号缺少小节内 tick：拆分时只能留前半，合并时收到合并后
  小节起点；真实谱里这些记号若落在小节内部，位置可能在结构编辑后不精确。
- 只能通过选中一个事件来指定小节，没有“按小节号选择”的入口；没有单独的
  “拆分点预览”或二次确认（立即生效，靠撤销回退）。
- `unparsed_nodes` 只做小节路径重映射，不按 tick 把片段分给拆分后的后半。
- 没有插入空小节，也没有真正的“把多拍小节按拍号均分”的快捷操作。
- 本轮只验证了合成谱面与 Android 模拟器；没有逐页用真实老扫描验证拆分点，
  iPad 仍锁屏未点验，手机窄屏布局未走查。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
- `docs/handoff/assets/android-omr-measure-merge-2026-12-16.png`
- `docs/handoff/assets/android-omr-measure-split-2026-12-16.png`

- 代码提交 `7156f6b`（feat，A4；G0 通过，视觉回归 29/29 0 px）
- 测试提交 `2915d92`（test，A4；G0 通过）
