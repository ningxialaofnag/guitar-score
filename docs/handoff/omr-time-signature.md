# 校对页拍号修正（小节级）

2026-12-16 · T-0507（P3 校对补全）

## 背景

真实扫描页（如用户 PDF《吉他练习曲全集 塔雷加》第 9 页）里 9/8 的谱面被识别成 4/4，
每小节读出 2400 tick，于是整页 16 条 `MEASURE_DURATION_MISMATCH`。逐音改时值只能一个音一个音
凑小节长度；拍号本身没有入口，遇到「拍号读错、音符时值基本对」的页没有干净的修法。
本轮补上**小节级拍号修正**：改拍号声明，让既有 `ScoreSemantics.validate` 的拍号长度校验
按新拍号重算，奏效时多条 `MEASURE_DURATION_MISMATCH` 一次消失。

不在本轮：调号、连线、小节增删/拆分（仍无界面）。撤销/重做已由 [`omr-undo.md`](omr-undo.md) 补上。

## 规则（`ProofreadingEdits`，`ios/app/commonMain`）

- `timeSignatureChoices()`：10 个常见拍号预设——2/4、3/4、4/4、6/8、9/8、12/8、2/2、3/8、5/4、7/8。
- `effectiveTimeSignature(score, measureIndex)`：取 `measure_index <= 目标小节` 的最后一个拍号声明
  （与 `ScoreValidator` 的 `lastOrNull { it.measure_index <= ... }` 同口径）。
- `setTimeSignature(score, measureIndex, beats, beatType)`：
  - **只改 `Score.time_signatures`**；音符、声部、`duration_ticks`、`start_tick` 都不动，
    因此不会悄悄截断/移动音乐。
  - 目标小节没有声明时插入一条；已有声明时替换（同一小节只留一条）；保持按 `measure_index` 排序。
  - 目标小节**生效的**拍号已经等于目标值时不产生改动，返回原 `Score` 且不升 `score_revision`
    （在后续小节重复设置已继承的拍号是合法 no-op）。
  - 小节下标越界、`beats !in 1..32`、`beatType !in {1,2,4,8,16,32}`、名义小节长度不是正数时返回 null。
  - 修订号 +1；之后由调用方重跑 `ScoreSemantics.validate`，错误/警告与保存门禁随之更新。
- 导出一致性：`MusicXmlWriter` 本来就把 `Score.time_signatures` 按小节写出；本轮未改导出器。
  「4/4 误读的 9/8 谱 → 改成 9/8 → 写 MusicXML → 重新解析」仍读到 9/8，且无小节长度错误。

## 校对页入口（`ProofreadingScreen`）

- 右栏校验计数下方新增「拍号」行：`拍号（第 N 小节生效）：b/d · 选中哪个小节的音符就改该小节起的拍号`。
- 下面是一排可横向滚动的预设按钮；当前生效拍号带 ✓ 且禁用。点击即调用
  `ProofreadingEdits.setTimeSignature`，沿用既有回调路径换 `model`（重算 issues、清已保存状态/保存错误）。
- 目标小节 = 当前选中音符的 `measure_index`；**未选音符时取第 1 小节**（第 0 小节）。
  选中不同小节的音符，就能在曲中某小节起插入/替换拍号。
- 例子：9/8 被读成 4/4 的页，未选中音符时点 `9/8`，从第 1 小节起的长度校验全部改按 9/8；
  若某处原本就有 4/4 变化，则需选中该小节后的音（或先点问题列表定位）再改。

## 测试与验证

- `ProofreadingFlowTest` 新增 2 例（共 11→**13**）：
  1. `timeSignatureEditFixesNineEightMisreadWithoutTouchingNotes`：两个 9/8 小节（各 9 个八分音符）
     写成 4/4 → 校验 2 条 `MEASURE_DURATION_MISMATCH`；第 1 小节改 9/8 后两条错误消失，
     音符列表、`start_tick`、`duration_ticks` 逐项不变，修订号 +1；重复设为 9/8 为 no-op；
     写 MusicXML→重新解析保留 `9/8`、小节数与校验结果不变。
  2. `timeSignatureEditStartsAtChosenMeasureAndRejectsInvalidInput`：只改第 2 小节时第 1 小节仍报错；
     同一小节替换不追加；预设表无重复；越界小节、0/33 拍、分母 3/64 均返回 null。
- 全仓 `./gradlew jvmTest` 1470→**1472** 全绿（0 跳过）；`:ios:app:jvmTest` 179→**181**。
- `:ios:app:compileKotlinIosArm64`、`:ios:app:linkReleaseFrameworkIosSimulatorArm64`、
  `:android:androidApp:assembleDebug` 编译通过（Android 需设 `ANDROID_HOME`）。
- iPad Pro 13 模拟器 Release 包 `--omr-demo`（清晰页 64 音）：0 错 0 警，5577 ms；
  右栏可见拍号行与预设，当前 `4/4 ✓`（截图
  `docs/handoff/assets/ios-omr-time-signature-2026-12-16.png`）。
  本轮未自动化模拟器点击（本机无 idb/cliclick），点击后的模型替换与校验变化由上面测试覆盖；
  Android 真机未点验。
- 2026-12-16 Android 模拟器补验（Pixel Tablet API 36，adb `input tap`）：
  `omr-key-test.png` 未选音符时点 `2/4` → 16 错、`9/8` → 15 错，保存按钮变
  「保存到曲库（待处理 N）」且禁用；撤销恢复 4/4、0 错。重装修复问题编号的包后，用
  `n24-p01.png` 选中第 2 小节音符 `n1-1-1` 再点 `9/8`：行标题「第 2 小节生效」，问题卡片显示
  「小节 2 长度 1920 tick，与拍号 9/8 要求的 2160 tick 不符」和「小节 2 · 无定位」，
  与页面上方的小节号一致；撤销恢复 4/4、0 错。截图
  `docs/handoff/assets/android-omr-issue-measure-2026-12-16.png`。
  修复前观测到的页面「第 2 小节」/问题卡片「小节 1」不一致见
  [`omr-issue-measure-numbers.md`](omr-issue-measure-numbers.md)。
- G0：代码提交 `0bb8d7c` 以 A4 跑完整 G0（含视觉回归，29/29 0 px）通过；
  文档/状态提交以 A0 通过（`VISUAL_SKIP=1`，仅文档改动）。

## 限制

- 只改拍号声明，不做小节拆分/合并；改完拍号若各小节长度仍不符，仍要逐音改时值或等后续小节编辑。
- 10 个常见预设之外，自 2026-12-16 起可用自定义区设拍数 1–32 与分母 1/2/4/8/16/32（步进 + 按钮，无文本输入），见 [omr-signature-edit.md](omr-signature-edit.md)；不含 C/¢ 等特殊拍号字形（排版侧同样未做）。
- 不会删除后续小节的既有拍号声明；在较早小节改拍号只从该小节起生效，后面有变化的小节保持原声明。
- 目标小节只能通过选中音符选择（问题列表里的无 `note_id` 问题不会移动目标）；默认第 1 小节。
- 未在真实扫描页上逐页复核，也未在真机触摸走查。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
- `docs/handoff/assets/ios-omr-time-signature-2026-12-16.png`
