# 校对页延音线增删

2026-12-16 · T-0507 P3 校对补齐

## 背景

古典吉他谱里同音延长常用延音线（tie，F-03）。此前校对页只有问题卡片上的「转为延音线」
（把同音高的连音线改读成延音线）这一条路径：OMR 漏掉的延音线没有入口补，误识别出的
延音线也只能通过删掉其中一个音来消除。本批补手工新建、延长与整条删除延音线。

## 交互

选中一个音后，编辑条的「连音线」行下方新增 **延音线** 行：

- `设为同音起点` → 再选它后面的同音 → `连到起点`；起点/终点不合法时按钮置灰，
  旁边显示原因；成功后自动清掉起点，并显示 `延音 n1-0-2 → n1-0-3`（整条链按乐谱顺序）。
- 选中带延音线的音时显示该链全部成员与 `删除整条链`（原名「删除此延音线」；逐段断开见
  [`omr-tie-split.md`](omr-tie-split.md)）。
- 全部走既有 `withEditedScore`：撤销/重做、未保存提示、保存校验一致。

![新建延音线](assets/android-omr-tie-created-2026-12-16.png)
![删除延音线后](assets/android-omr-tie-deleted-2026-12-16.png)
![撤销恢复](assets/android-omr-tie-undo-2026-12-16.png)

## 数据规则

### `addTieBlockReason(score, fromNoteId, toNoteId)` → `String?`

返回 null 表示可以连；否则返回面向校对页的中文原因（也是 `addTie` 唯一的前置校验）：

- 两端必须存在、不同 id、非休止符、非装饰音，发声音高 `pitch_midi` 相同，且
  **书写音高**（step/alter/octave）也相同；异名同音（如 C♯ 与 D♭）拒绝，提示用连音线。
- 两端必须在同一 part、同一声部（voice_index）、同一谱表（staff_index），且不能是同一时刻。
- 终点必须在乐谱顺序上晚于起点；起点与终点之间不能再有同音高的音（延音线必须连到该
  声部的下一个同音），中间夹不同音高的音可以。
- 起点已有 tie 时只允许「仅终点」（stop 且非 start，即链尾），此时允许延长该链；
  起点已连出（start）拒绝。终点已有任意 tie 拒绝。

### `addTie(score, fromNoteId, toNoteId)` → `Score?`

- 两端都没有 tie：新建 `tie-{from}-{to}`（与现有 group 冲突时追加 `#2`、`#3`…），
  from 写 `is_tie_start`，to 写 `is_tie_stop`，共享同一 `tie_group_id`。
- from 是链尾：沿用原 group，把 from 改成 `stop+start`、to 写成新终点，形成三音以上的链
  （可跨小节）。
- 终点作为延音终点按 F-03 右手必须为空，因此清空 to 的 `right_finger`；不改它的
  `fingering_source`、其它指法字段或音高/时值。
- 只改 `score_revision`（+1）与两端的 `tie`（及终点 `right_finger`）；不改小节、连音线、
  `playback_map`、`unparsed_nodes`。
- 不满足上面规则时返回 null（不产生半截修改）。

### `deleteTie(score, tieGroupId)` → `Score?`

- 按整条延音链删除：把所有 `tie.tie_group_id == tieGroupId` 的事件的 `tie` 清空，
  避免三音以上的链只删一段留下悬挂引用（与连音线按声明删除不同，tie 没有 `Score`
  级声明）。
- 不改音高/时值/指法；未知或空白 group 返回 null。

## 验证

- `ProofreadingFlowTest` 52→55，新增 3 例：
  - `addTieConnectsAdjacentSamePitchClearsStopRightFingerAndRoundTrips`：
    n1-0-1→n1-0-2 新建 tie、起点 start、终点 stop、共享 group；先把终点写 `right_finger=i`
    再连，连上后终点右手为 null；中间隔着另一个同音 C4 跳连第三个音被拒；反序被拒；
    `ScoreSemantics.validate` 无 ERROR；导出再导入仍是 2 个 tie 半，group 一致、第三个音 tie 为空。
  - `addTieExtendsChainAcrossMeasuresAndDeleteTieClearsWholeChain`：
    n1-0-1→n1-0-2→n1-0-3→下一小节整小节 C4 延长成 4 音链（中间成员 stop+start、共享 group），
    校验无 ERROR；已连出的起点和已属于链的终点再连被拒；`deleteTie` 清空整条链后无 tie、
    无 ERROR、再删同 group 返回 null。
  - `addTieRefusesRestsWrongOrderDifferentPitchSpellingAndVoices`：
    同 id、反序、休止符、跳同音、不同发声音高、同音不同书写音高、装饰音、跨声部逐一
    被 `addTieBlockReason` 拒绝且 `addTie` 返回 null。
- `:ios:app:jvmTest` **224→227**、全仓 `jvmTest` **1516→1519**、三个工具模块 35 个全绿。
- `:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 编译通过。

### Android Pixel Tablet API 36 模拟器实测

Debug 包，真实 `adb input tap`（`n24-app-p01.png`）：

| 操作 | 观察 |
|---|---|
| 导入 `n24-app-p01.png` | 64 音、0 休止、**0 错 0 警 0 提**，识别 9298 ms |
| 选中 `n1-0-2`（G4） | 「已选：n1-0-2 · 记谱 G4 · 实音 G3」；延音线行出现「设为同音起点」 |
| 点 `＋半音` ×5 | `n1-0-2` 变为 C5，与 `n1-0-3`（C5）同音；校验仍 0 错 |
| 点「设为同音起点」 | 提示「同音起点已设为当前音；再选它后面的同音」 |
| 选中 `n1-0-3` | 提示「从 n1-0-2 连到 n1-0-3（延音线）」 |
| 点「连到起点」 | 显示 `延音 n1-0-2 → n1-0-3` 与「删除此延音线」；**0 错 0 警 0 提** |
| 保存并取回 | `mx-cd91957e7a20891a60383eb86ce38526`，MusicXML **15044** 字节；第 1 小节第 2 个 C5 写 `<tie type="start"/>`、第 3 个 C5 写 `<tie type="stop"/>`，终点无 `<pluck>` |
| `score-lint check` | 16 小节 / 事件 64（**发声 63**、休止 0、**纯延音终点 1**）/ 问题 0 条，退出 0 |
| 点「删除此延音线」 | 延音行消失、提示回到「设为同音起点」，校验仍 0 错；标题变「尚未保存」 |
| 点「撤销」 | `延音 n1-0-2 → n1-0-3` 与「删除此延音线」恢复；校验 0 错 |

截图：`assets/android-omr-tie-created-2026-12-16.png`、`android-omr-tie-deleted-2026-12-16.png`、
`android-omr-tie-undo-2026-12-16.png`。

## 限制

- 只能连同一 part、同一声部、同一谱表的音；只认同音高且同书写音高的音，异名同音要用连音线。
- 只能连到该声部的下一个同音；想跳过中间同音不行。
- 起点只能延长链尾；已有「起点」或「中间」tie 的音不能分叉；终点已属于任何 tie 时不能连。
- 删除按整条链删除；本批验收时还不能只删链中间一段，后来由
  [`omr-tie-split.md`](omr-tie-split.md) 补上逐段断开。删除不会恢复连上终点时清掉的
  `right_finger`。
- 不重绘原图延音弧，也不改 OMR 自动识别结果；只能通过选中音触发，没有全谱延音线列表。
- 延音链音高已由 [omr-tie-transpose.md](omr-tie-transpose.md) 补上整体移调；
  时值仍按既有规则逐个修改。
- 真实老扫描审计口径中的 8 个多出音未逐页走界面；iPad 仍锁屏未点验；手机窄屏未走查。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
  （`addTieBlockReason`、`addTie`、`deleteTie`）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`（`TieControls`）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
