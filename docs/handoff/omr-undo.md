# 校对页撤销/重做

2026-12-16 · T-0507（P3 校对补全）

## 背景

校对页已经有逐音音高/时值、指法采用、同音连线、拍号等修改，但改错后没有回退入口。
时值修改会连带平移同声部后续音符并重算后面小节的 `start_tick`，用反方向按钮「改回去」
并不总能精确恢复；用户希望有一个可预期的撤销/重做。

## 规则

- `ProofreadingHistory`（`ios/app/commonMain`）是一份纯数据栈：
  - `undoStack` 存每次修改前的乐谱快照，`redoStack` 存被撤销的乐谱；
  - `record(previous)` 记录新修改前的状态，清空重做栈，最多保留 `MAX_PROOFREADING_UNDO = 32` 步；
  - `undo(current)` / `redo(current)` 无对应步骤时返回 `null`，否则返回「新历史 + 应恢复/重应用的乐谱」。
- `OmrUiState.Ready` 新增 `history`（默认空）与三个方法：
  - `withEditedScore(newScore)`：乐谱没有变化时原样返回（不产生历史，例如把拍号设成已生效的值）；
    有变化时把修改前的乐谱入撤销栈、清空重做栈、清 `savedScoreId/saveError`，再用
    `ProofreadingModel.withScore` 重算校验问题；
  - `undoEdit()` / `redoEdit()`：从栈里取回乐谱，同样重算校验并清已保存状态。
- `App.kt` 的七个修改入口（同音连线、音高、时值、右手字母、圈内弦号、左手圈号、拍号）
  统一改走 `withEditedScore`；新增 `onUndo` / `onRedo` 回调。
- 校对页右栏校验计数下方新增「撤销 / 重做」按钮，栈空时置灰；旁边显示「保留最近 32 步；
  换页会重新识别」。换页走重新识别流程，旧历史与旧模型一起丢弃。

## 测试与验证

- `ProofreadingFlowTest` 新增 2 例（13→**15**）：
  1. `editHistoryUndoesRedoesAndNewEditClearsRedo`：改音高入栈 → 撤销恢复旧谱与旧修订号 →
     重做恢复修改后乐谱；撤销后再改拍号（新修改）清空重做栈，重做返回 `null`；
  2. `editHistoryKeepsOnlyTheMostRecentUndoSteps`：连续 37 次记录只保留最近 32 步，
     最早的保留项是第 6 次。
- `:ios:app:jvmTest` 185→**187**，全仓 `./gradlew jvmTest` 1476→**1478** 全绿；
  `:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 编译通过。
- iPad Pro 13 模拟器 Release 包 `--omr-demo`（清晰页 64 音、0 错 0 警、5153 ms）：
  右栏可见「撤销」「重做」两个按钮且初始置灰，拍号行仍正常（截图
  `docs/handoff/assets/ios-omr-undo-2026-12-16.png`）。本机无 idb/cliclick，未自动化点击按钮，
  按钮状态变化与恢复结果由上面的测试覆盖；Android 未点验。
- 2026-12-16 Android 模拟器补验（Pixel Tablet API 36，Release 调试包，adb `input tap`）：
  校对页 `omr-key-test.png` 改 G 大调并保存后，点「撤销」→ C 大调、F♯3 回读为 F3、
  标题「尚未保存」、校验 0 错 0 警、撤销置灰、重做可用；点「重做」→ G 大调/F♯3 恢复。
  编辑后无重做步骤时「重做」置灰。截图 `android-omr-undo-2026-12-16.png`。
  Android 补验为模拟器交互，不替代 iPad 真机走查。

## 限制

- 历史只在当前校对页的 `OmrUiState.Ready` 中，换页重新识别、返回曲库或 App 重启都会丢失；
  保存到曲库后不进历史，也不支持跨会话撤销。
- 只记录乐谱修改；问题列表的「已确认保留」不随撤销回滚，保存状态标记会因撤销而清掉。
- 撤销恢复到已保存内容后仍需重新点保存；已保存的曲谱文件本身不会被删除或改写。
- 上限 32 步；没有键盘快捷键，也没有合并连续同类编辑。
- iPad 真机尚未做交互点验；Android 只在模拟器点验，未在 Android 真机点验。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
- `docs/handoff/assets/ios-omr-undo-2026-12-16.png`
