# 校对页插入休止符（T-0507）

2026-12-16。上一批补了「音换休止」，但当时明确还缺「补漏识别的休止」：如果 OMR 整拍漏掉
一条休止符，用户只能删音后改拍号，没有别的位置可加。本轮补上**插入休止符**：在所选事件
前或后插入一个同时值的休止符，小节时值随内容变化。

## 这次做了什么

- 选中任意事件（音或休止符）后，编辑条新增「缺休止」行与 **前插休止** / **后插休止** 按钮。
  装饰音与时值为 0 的事件不能当锚点：按钮置灰，提示「装饰音没有时值，不能作插入锚点」。
- 点按钮后在所选事件前或后插入一条休止符，自动选中它（`已选：n1-0-5 · 休止 · 无原图框`），
  右栏列表在正确时间位置显示「休止」，标题变成「谱面音符 64 个 · 休止 1 个」。
- 新休止符复制锚点的时值与附点个数。锚点可以是音，也可以是已有休止符，因此也能在一条
  已有休止前/后再补一条。
- 与新音一样走既有 `withEditedScore`：进入撤销/重做栈、清掉「已保存」、立即重算乐理校验；
  未处理的 ERROR 照旧禁用保存。
- 插入后小节会变长；本批**不自动改拍号**，超出拍号预算会如实报 `MEASURE_DURATION_MISMATCH`，
  由用户接着改拍号、时值或删别的内容（这一点与插入音一致）。

## 数据规则

`ProofreadingEdits.insertRest(score, anchorNoteId, before): InsertedNote?`
（返回 `score` 与 `noteId`，新乐谱 `score_revision + 1`；未知 id、装饰音或时值 ≤ 0 作锚点
返回 `null`）。

- **原位/前后插入**：`before` 落在锚点 `onset_tick`，`after` 落在
  `onset_tick + duration_tick`；只在锚点所在小节、所在声部顺延 `onset >= 插入位置` 的事件，
  其他声部不动。和弦成员同 onset，会整体一起顺延，不会拆散和弦。
- **新休止符**：`note_id` 沿用 `n{part}-{小节}-{序号}` 约定（同 part 同小节最大序号 + 1，
  并避开全曲已有 id）；`is_rest = true`，复制锚点 `duration_tick` 与 `dots`，清空音高、
  拼写、临时记号、和弦/延音/连音引用、指法、技法、装饰音字段、力度、符干、符尾分组，
  与解析器生成的休止符一致。
- **小节长度**：按内容 `max(onset + duration)` 重算所在小节 `duration_ticks`（没有内容时退回
  生效拍号名义长度），后续 `start_tick` 顺次重算。
- 不修改其他音的音高/onset/拼写，不改拍号/调号声明，不重新归一化临时记号，不重写小节显示号。
- **导出顺序**：新休止符的序号是同小节最大 + 1，而 `MusicXmlWriter` 对带源序号的事件按源文档
  顺序输出（`orderEvents`），所以新休止符在 MusicXML 文档里写在小节最后，用 `<forward>` /
  `<backup>` 摆回它的 onset；再导入时按 onset 落位，`note_id` 不变。Android 保存取回的
  MusicXML 实测第 1 小节为 `C4@0 → forward → G4@960 → C5@1440 → E5@1920 → backup → 休止@480`，
  解析后事件顺序是 `C4 / 休止 / G4 / C5 / E5`。

## 验证

`ProofreadingFlowTest` 新增 5 个测试（46→51）：

1. `insertRestAfterNoteExtendsMeasureAndRoundTrips`：在二分音符后插休止，新 `n1-0-4`
   原位 `onsets 0/480/960/1920`、时值 960、小节 2880、下一小节 `start_tick` 顺延；
   导出再导入保持 `note_id`、休止符身份与时值。
2. `insertRestBeforeExistingRestShiftsItAndKeepsOtherVoicesAlone`：休止符可作锚点；
   原休止顺延一个时值、新休止落在原位、新 id 为 `n1-0-6`、导出往返成立。
3. `insertRestBeforeChordHeadShiftsWholeChordAndDoesNotSplitIt`：和弦头前插休止时三个和弦音
   同 onset 一起顺延、仍共享和弦标识；新休止是独立事件；小节 2400。
4. `insertRestCopiesDottedDuration`：附点四分音符（`divisions=2`、时值 720、`dots=1`）后插
   休止复制时值与附点；小节 2640；导出再导入仍是带附点的休止。
5. `insertRestRejectsGraceZeroDurationAndUnknownId`：未知 id、装饰音、零时值都返回 `null`。

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew --offline jvmTest :ios:app:jvmTest \
  :tools:omr-corpus:test :tools:omr-onnx:test :tools:score-lint:test
./gradlew --offline :ios:app:compileKotlinIosArm64 :android:androidApp:assembleDebug
```

- 全仓 `jvmTest` **1510→1515** 全绿；`:ios:app:jvmTest` **218→223**（其中
  `ProofreadingFlowTest` **51**）；三个工具模块共 35 个测试全绿。
- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 通过。
- 说明：首次 `--rerun-tasks` 全量时 `core:layout` 的 `AccidentalGlyphTest.chord_accidentals_keep_the_same_x_and_follow_their_own_noteheads`
  因布局 `time_budget_ms` 在编译负载下抛 `BudgetExceededException` 失败；负载降下来后单独重跑
  通过，随后全量重跑全部通过。本批没有改 `core/` 代码，阈值也没有放宽。

### Android Pixel Tablet API 36 模拟器实测

Debug 包，真实 `adb input tap`（`n24-app-p01.png`）：

| 操作 | 观察 |
|---|---|
| 导入 `n24-app-p01.png` | 识别校对页 64 音、0 休止、**0 错 0 警 0 提**，elapsedMs 9905 |
| 选中 `n1-0-1`（记谱 C4 / 实音 C3） | 编辑条出现「缺休止」行：「前插休止」「后插休止」可点 |
| 点「后插休止」 | 新选中 `n1-0-5 · 休止 · 无原图框`；标题「谱面音符 64 个 · 休止 1 个」；校验 **1 错**「小节 1 长度 2400 tick，与拍号 4/4 要求的 1920 tick 不符」，保存按钮变「保存到曲库（待处理 1）」 |
| 选中第 1 小节（新增休止所在）点「5/4」 | 校验 15 错（第 2–16 小节继承 5/4，每小节少 480） |
| 点第 2 小节点「4/4」 | 校验回到 **0 错 0 警 0 提**，保存按钮恢复可用 |
| 保存并取回 | `mx-cd91957e7a20891a60383eb86ce38526`，MusicXML **15350** 字节、**16** 小节、64 发声音符 + **1** 休止；第 1 小节拍号 `5/4`、`divisions=480`，休止时值 480；按 onset 排第 1 小节为 `C4@0 / 休止@480 / G4@960 / C5@1440 / E5@1920` |
| `score-lint check` | 16 小节 / 事件 65（发声 64、休止 1、纯延音终点 0）/ 问题 0 条，退出 0 |
| 点「撤销」×3 | ①回 15 错（第 2 小节 4/4 撤销，休止仍在）；②回 1 错（第 1 小节 5/4 撤销，休止仍在）；③回 0 错、64 音、0 休止 |

![选中音后出现缺休止行](assets/android-omr-insert-rest-selected-2026-12-16.png)
![后插休止后 1 错，保存禁用](assets/android-omr-insert-rest-after-2026-12-16.png)
![改 5/4 与第 2 小节回 4/4 后保存](assets/android-omr-insert-rest-saved-2026-12-16.png)

## 限制

- 只能以**选中的事件**作锚点前插/后插，不能在任意 tick/拍位插入；空小节（没有音也没有休止）
  仍只有「加第一个音」，不能直接放整小节休止符。
- 新休止符只复制锚点时值/附点，不能在插入时直接选别的时值；插入后可在编辑条「时值」改。
- 只顺延同小节同声部；多声部页里插入的休止会留在所选声部，可能与其它声部的拍位错开。
- 插入不自动改拍号：变长的小节要接着改拍号、时值或删内容，否则保存按钮按既有校验禁用。
- 新休止没有原图框，也不重绘画在原图上（原图是识别用的静态页面图）；只能从右侧列表与校验看
  到它。
- 真实老扫描 10 页审计口径中的 8 个多出音还没逐页用界面走；iPad 仍锁屏未点验；手机窄屏
  布局未走查（新增「缺休止」行的标签按 40 dp 宽，平板正常，窄屏未验）。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`（`insertRest`）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
