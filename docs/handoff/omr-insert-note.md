# 校对页补缺音（在所选音前/后插入同音）

2026-12-16 · T-0507 P3 校对补齐

## 背景

真实老扫描 10 页审计后还剩 **3 个缺音/错音**（见 [`omr-public-real.md`](omr-public-real.md) §8.2），
删音只能修「多出来的音」，不能补「少掉的音」。本轮补上逐音插入：以所选音为锚点，
在它前面或后面插入一个同音高、同时值的新音，再继续改音高/时值或删掉别的音，
使小节长度回到拍号要求。新音加入现有撤销/重做栈。

## 交互

- 选中一个普通发声音符后，编辑条下方出现「缺音」一行：`前插一个音` / `后插一个音`。
- 两个按钮都以选中音为模板：复制**音高拼写**与**时值**；不复制和弦、延音线、
  连音线、指法、力度、技法、符尾分组或原图框。
- 插入成功后新音自动选中；因没有识别框，状态显示「无原图框」，右栏列表可继续定位。
  新音可立即用既有按钮改音高/时值；任何修改都走 `withEditedScore`，会清掉已保存状态。
- 新音起初没有原图框，所以不会在原图上高亮；它只出现在当前乐谱与右栏列表里。
- 插入前后都参与现有撤销栈（最近 32 步）；删除/撤销/重做的状态与提示不变。

## 位置规则（`ProofreadingEdits.insertNote`）

`insertNote(score, anchorNoteId, before)` 返回 `InsertedNote(score, noteId)`；
找不到锚点、锚点是休止符/装饰音、音高为空或时值 `<= 0` 时返回 `null`。

- **前插**（`before = true`）：新音落在锚点 onset；该声部从锚点起的所有事件
  （含同 onset 的和弦成员）后移一个锚点时值。
- **后插**（`before = false`）：新音落在锚点 `onset + duration`；该声部从该位置起
  的所有事件后移一个锚点时值；锚点所在和弦的其他成员不后移，新音是独立音。
- 只移动**同一小节、同一 `voice_index`** 的事件；其他声部不动。
- 所在小节 `duration_ticks` 按各声部内容结束最大值重算；后续小节 `start_tick` 顺次重算。
- 新音清空 `chord_id`、`tie`、`slur_ids`、指法、力度、技法、`beam_group_id`、
  `review_status` 等音外状态，避免把锚点的和弦/延音关系错误复制到新音。
- 新音沿用锚点的 `step/alter/octave/pitch_name/pitch_midi`，标记为 `is_rest = false`、
  `is_grace = false`；插入后调用现有 `normalizeAccidentals`，按当前调号与同小节前文
  给新音补必要临时记号（例如在 C 大调里前插 C♯ 时补 `sharp`）。
- 新 `note_id` 为 `n{part}-{measure}-{seq}`，seq 取同小节同声部现有最大序号 + 1。
  MusicXML 导出按 seq 排文档顺序，新音会出现在小节末尾；导出器用 `<forward>/<backup>`
  把游标摆回它的 onset，因此再导入时位置与 `note_id` 都应保持。

## 测试与验证

`ProofreadingFlowTest` 新增 4 个测试（23→27）：

1. `insertNoteAfterShiftsLaterEventsAndRoundTripsNewId`：D4 后插一个四分音，
   C4/D4/D4/E4 的 onset 为 0/480/960/1440，小节 2400 tick、第 2 小节 `start_tick`
   2400；导出再导入位置、音名与 `n1-0-4` 标识都保留。
2. `insertNoteBeforeAnchorAndAddsNeededSharp`：前插到临时记号音前，新音获显式升号，
   其余事件顺移；导出再导入 C♯4/C♯4/C4+休止 的位置与升降号正确。
3. `insertNoteAfterChordHeadKeepsChordIntactAndAddsStandaloneNote`：和弦头后插不拆和弦、
   新音 `chord_id = null`、原和弦后的 D4 顺延；导出再导入仍是一个三音和弦加一个独立音。
4. `insertNoteRejectsRestGraceUnknownAndZeroDuration`：休止符、装饰音、未知 id、
   零时值锚点返回 `null`。

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew --offline jvmTest :ios:app:compileKotlinIosArm64 :android:androidApp:assembleDebug
```

- 全仓 `jvmTest` **1491** 个全绿（原 1487）；`ProofreadingFlowTest` **27** 个；
  `:ios:app:jvmTest` **199** 个（原 195）。
- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 通过。

### Android Pixel Tablet API 36 模拟器实测

Debug 包、`n24-app-p01.png`（清晰页，识别 9697 ms、64 音、0 错 0 警 0 提）：

| 操作 | 观察 |
|---|---|
| 选 `n1-0-1`（C4） | 编辑条出现「缺音」行、「前插一个音」「后插一个音」 |
| 点「后插一个音」 | 自动选中 `n1-0-5`（C4），列表在 `n1-0-1` 与 `n1-0-2` 之间多出一行，状态显示「无原图框」；音数 64→65；校验出现 1 错：`MEASURE_DURATION_MISMATCH`「小节 1 长度 2400 tick，与拍号 4/4 要求的 1920 tick 不符」；保存按钮变为「待处理 1」并禁用 |
| 对 `n1-0-5` 点「＋半音」 | 变为 `C#4`（记谱 C#4 / 实音 C#3），仍选中，仍 1 错 |
| 选 `n1-0-4`（E5）并点「删除此音」 | 该页原本 4/4 已满；为验证保存/导出，删 E5 恢复小节长度。音数回到 64、0 错、保存按钮恢复 |
| 保存 | 保存为 `mx-cd91957e7a20891a60383eb86ce38526`；取回 MusicXML 64 音、16 小节，第 1 小节文档顺序为 C4/G4/C5/C#4，`<forward>480</forward>` 与 `<backup>1440</backup>` 使 C#4 落在 480 tick；`score-lint check`：事件 64，问题 0 条，通过 |

截图：

![选中音后出现缺音按钮](assets/android-omr-insert-selected-2026-12-16.png)
![后插后 65 音、自动选中新音、1 个时值错误](assets/android-omr-insert-after-2026-12-16.png)
![删 E5 恢复 4/4 后保存](assets/android-omr-insert-saved-2026-12-16.png)

## 限制

- 只能以普通发声音符作锚点；休止符、装饰音、零时值不能作为锚点，空小节或纯休止小节
  目前无法插入第一个音。
- 只能复制锚点音高与时值，不能在插入时直接输入音高；先插入再用既有音高按钮修改。
  不能直接指定任意 onset，只能选「锚点前/后」。
- 插入会先增加小节内容：小节本来已满时必然出现 `MEASURE_DURATION_MISMATCH`，
  需要继续改插入音/其他音时值、删一个音或改拍号；不会自动重分配时值。
- 不创建和弦、连音线、延音线或指法；多声部只移动所选声部，其他声部的时间不变。
- 新音没有原图 bbox，也不参与识别候选挂接；保存后重新打开时才会按导出再导入的序号
  得到它的标识。
- 真实老扫描的 3 个缺音尚未逐页在界面上补齐；iPad 仍锁屏，未真机点验。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`（`InsertedNote`、`ProofreadingEdits.insertNote`）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
- 代码提交 `d33af09`（A4；G0 通过，视觉回归 29/29 0 px）
