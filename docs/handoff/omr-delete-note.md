# 校对页删音（删除识别多出来的音/休止）

2026-12-16 · T-0507 P3 校对补齐

## 背景

真实老扫描 10 页审计后的剩余误差里，有 **8 个多出来的音**（Mister Gallagher p2 4 个、p3 2 个，
C010、C141 各 1 个，见 [`omr-public-real.md`](omr-public-real.md) §8.2）。校对页此前只能改音高、
时值、延音线、指法、拍号、调号，无法删掉多出来的音，遇到这类错误只能「确认保留」或放弃。

本轮补上逐音删除：选中音或休止符后点「删除此音 / 删除休止」，立即重算校验，可撤销，再保存。
本轮只做删除；**缺音新增、小节增删/拆分仍无界面**。

## 交互

- 选中原图音符框或右栏列表中的任意一行（本轮起列表包含休止符），下方编辑条出现
  「删除此音」（休止显示「删除休止」）。
- 删除后：该行从右栏列表消失、原图框不再绘制、「谱面音符 N 个 · 休止 M 个」计数更新、
  选中状态清空、副标题保持「尚未保存」；校验立即重算（例如删掉造成多出小节的音后
  错误消失，或小节变短后出现 `MEASURE_DURATION_MISMATCH` 提示继续修）。
- 删除进入现有撤销栈（最近 32 步）；点「撤销」可恢复该音及其选中状态，再「重做」再次删除。
- 不弹二次确认：删除可撤销，避免打断校对节奏。保存前未处理的 ERROR 仍照常禁用保存。

## 规则（`ProofreadingEdits.deleteNote`）

- 找不到 `noteId` 返回 `null`；其余（音、休止符、装饰音、和弦成员）删除均返回 `score_revision + 1`
  的新 `Score`。
- 只删事件，不移动其他事件的 `onset_tick`；按解析器的同一口径重算所在小节
  `duration_ticks = 各声部 max(onset + duration)`，声部全空时退回生效拍号的名义长度（无拍号按 4/4）；
  后续小节 `start_tick` 顺次重算。导出再导入得到同一拍内位置。
- **延音线**：被删音所在延音链的其余成员清空 `tie`，不留下无起点的终点或无终点的起点。
- **连音线**：以被删音为任一端点的连音线整条从 `score.slurs` 移除；所有事件 `slur_ids` 中
  对它的引用同步去掉，避免 `SLUR_NOTE_NOT_FOUND` / `SLUR_NOT_DECLARED`。
- **和弦**：删的是非和弦头时，头和 `chord_id` 不动；删的是和弦头时，把 `chord_id` 重锚到
  剩余成员里导出顺序最靠前的一个（同 `n{part}-{measure}-{seq}` 形式按源 seq，其余按 `note_id`），
  保证导出仍有一个非 `<chord/>` 的头。只剩一个成员时 `chord_id` 清成 `null`（与解析器单音口径一致）。
- 只改 `measure.duration_ticks`、后续 `start_tick`、`slurs` 与必要的事件字段，不改调号/拍号/
  其他音符的 onset 与音高，也不改 `measure.number`。

## 界面数据来源

- 右栏列表改由**当前 `Score` 的事件**驱动（小节→声部→事件顺序），不再直接遍历
  `HomrProofreadingPage.recognized_notes`。这样删除后列表计数、选中行、原图框立即一致；
  撤销恢复事件后行也回来。原图框仍取 `recognized_notes`，没有 bbox 的事件（休止符、
  以后新增的手工音）显示「无原图框」。
- 标题由「识别音符 N 个」改为「谱面音符 N 个」，有休止时追加「· 休止 M 个」；N 仍只数发声音符，
  M 为休止符事件数。原图上的休止框（`unparsed_symbols` 中 `rest-<noteId>`）在删除休止后同步隐藏。

## 测试与验证

`ProofreadingFlowTest` 新增 3 个测试（20→23）：

1. `deleteNoteShrinksMeasureAndShiftsLaterStarts`：删掉第 1 小节末尾二分音符后，
   小节长度 1920→960 tick、第 2 小节 `start_tick` 960；导出再导入保留删后音符与起点；
   未知 id 返回 null。
2. `deleteNoteReanchorsRemainingChordMembers`：删 C4/E4/G4 和弦头后，余下 E4/G4 仍共享
   `chord_id` 且新头是现存成员；导出再导入仍是同一时刻的两个音；再删新头后最后一个音
   `chord_id = null`。
3. `deleteNoteClearsTieChainAndSlurReferences`：跨小节延音链删掉起点后终点 `tie` 清空且
   无 `TIE_*` 错误；同音连音线删掉端点后整条消音、无 `SLUR_*` 错误。

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew --offline jvmTest :ios:app:compileKotlinIosArm64 :android:androidApp:assembleDebug
```

- 全仓 `jvmTest` **1487** 个测试全绿（原 1484；`ProofreadingFlowTest` 23 个）；
  `:ios:app:jvmTest` 195 个（原 192）；`compileKotlinIosArm64` 与 Android Debug APK 构建通过。

### Android Pixel Tablet API 36 模拟器实测

Debug 包、`n24-app-p01.png`（清晰页，识别 9461 ms、64 音、0 错 0 警 0 提）：

| 操作 | 观察 |
|---|---|
| 选 `n1-0-1`（C4） | 编辑条出现音高/时值按钮与「删除此音」 |
| 点「删除此音」 | 标题仍为「尚未保存」；校验仍 0 错；`谱面音符 64 个` → `63 个`；`n1-0-1` 行消失、原图框不再绘制、选中清空 |
| 点「撤销」 | 回到 64 个，`n1-0-1` 恢复且重新显示「已选：n1-0-1」 |
| 点「重做」 | 回到 63 个 |
| 点「保存到曲库」 | 保存为 `mx-cd91957e7a20891a60383eb86ce38526`；按钮变为「打开曲谱」 |
| 取回保存的 MusicXML | 63 个发声音符（原 64），第 1 小节 4 个音减为 3 个（C4 被删，G4/C5/E5 保留）；`score-lint check`：事件 63，问题 0 条，通过 |

截图：

![选中音后可删除](assets/android-omr-delete-selected-2026-12-16.png)
![删后 63 音、0 错、尚未保存](assets/android-omr-delete-after-2026-12-16.png)
![保存后](assets/android-omr-delete-saved-2026-12-16.png)

## 限制

- 删音只支持删除；新增缺音已由 [`omr-insert-note.md`](omr-insert-note.md) 补上，
  小节增删/拆分仍无界面（见 [`omr-proofreading-edits.md`](omr-proofreading-edits.md)）。
- 真机（iPad）本轮未点验：设备仍锁屏，Android 已在模拟器真实点击验证，未在 Android 真机验证。
- 用删音修真实老扫描页的那 8 个多出音尚未逐页走界面；本轮只验证了清晰页删音链路与保存/导出。
- 删除后若小节长度暂时与拍号不符，需要继续用时值（或拍号）修正，或「确认保留」该错误；本轮不自动改拍号。
- 只清理被删音的延音/连音线，不清理其他与本音无关的既有错误；延音链中间成员被删后余下链成员全部解除延音，
  不尝试跨过缺口重连两段。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`（`ProofreadingEdits.deleteNote`）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
- 代码提交 `57aca54`（A4；G0 通过，视觉回归 29/29 0 px）
