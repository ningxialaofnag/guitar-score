# 校对页延音线逐段断开

2026-12-16 · T-0507 P3 校对补齐

## 背景

上一批补了延音线的新建、延长与整条链删除（[`omr-tie.md`](omr-tie.md)），但误连的中间一段
只能连整条链一起删，无法只拆开其中一处。本批给出一条链内每一段的「断开此段」，把一条链
拆成两条仍然合法的延音链。

## 交互

选中带延音线的音后，「延音线」区仍显示整条链与 `删除整条链`；当这条链里存在可断开的连接时，
下方出现「逐段断开（只拆成两条链）」，每段一行 `from → to` 和 `断开此段` 按钮：

- 四音链 `n1-0-1 → n1-0-2 → n1-0-3 → n1-0-4` 有三行连接；
- 点中间 `n1-0-2 → n1-0-3` 的「断开此段」后，选中仍停在 `n1-0-2`，显示前缀
  `延音 n1-0-1 → n1-0-2`；再选 `n1-0-3` 看到后缀 `延音 n1-0-3 → n1-0-4`；
- 拆分后前后两条链各自还能继续整条删除或再逐段断开；
- 所有操作仍走既有 `withEditedScore`，撤销/重做、未保存提示与保存校验保持一致。

![四音延音链的三段连接](assets/android-omr-tie-split-chain-2026-12-16.png)
![断开中间段后的前缀链](assets/android-omr-tie-split-prefix-2026-12-16.png)
![断开中间段后的后缀链](assets/android-omr-tie-split-suffix-2026-12-16.png)

## 数据规则

### `TieLink` / `tieLinks(score, tieGroupId)`

- 返回某条延音链里所有可断开的相邻连接；链内成员先按 `(measure_index, onset_tick, voice_index,
  note_id)` 排序（与 `ScoreValidator.checkTies` 的链内顺序相同）；
- 只有「前一个 `is_tie_start`、后一个 `is_tie_stop`」的相邻对才返回一项 `TieLink(fromNoteId,
  toNoteId)`；未知或空白 group 返回空列表。

### `deleteTieLink(score, fromNoteId, toNoteId)` → `Score?`

只断开 `from → to` 这一段，要求两端存在、tie 非空、group 相同且非空白、`from` 是起点、
`to` 是终点、并在 `tieLinks` 里是相邻连接；否则返回 null，不产生半截修改。

- **前缀保留原 group**：`from` 原为「起点」→ tie 清空；原为「终点 + 起点」→ 退成「终点」。
- **后缀另起 group**：`to` 原为「终点 + 起点」→ 退成「起点」；原为链尾「终点」→ tie 清空。
  后缀其余成员跟着换到新 group；新 group 基名 `tie-{toNoteId}-{链尾 note_id}`，与现有 group
  冲突时追加 `#2`、`#3`…。
- 断开中间一段时，前缀和后缀各自重新满足「起点…终点」链结构；`to` 是链尾时后缀只有它自己，
  直接清空，不新建 group。
- 不改音高、时值、小节、连音线、`unparsed_nodes`，也不恢复连到终点时清掉的
  `right_finger`；`score_revision` +1。
- 整条删除仍走 `deleteTie(score, tieGroupId)`，行为不变。

## 验证

- `ProofreadingFlowTest` 55→57，新增 2 例：
  - `deleteTieLinkSplitsMiddleIntoTwoValidChainsAndRoundTrips`：先建「无 tie → 2 音 → 3 音 → 4 音」
    跨小节链并给起点右手 `p`，验证 3 段连接；断开中间 `n1-0-2 → n1-0-3` 后前缀仍是原 group、
    后缀 group 不同且不空白，四音状态依次为「起点 / 终点 / 起点 / 终点」，默认起点右手 `p`、
    时值不变；`ScoreSemantics.validate` 无 ERROR，导出再导入仍无 ERROR；前后缀可断开连接数 1/1。
  - `deleteTieLinkHandlesFirstLastAndRefusesNonAdjacentLinks`：断开最前一段后原起点变普通音、
    后三音另起链且无 ERROR；断开最后一段后终点变普通音、前三音仍是原链且无 ERROR；同一音、
    跳过中间音、反序、未知 id、空白 id 都返回 null。
- `:ios:app:jvmTest` **227→229**、全仓 `jvmTest` **1519→1521**、三个工具模块 35 个全绿。
- `:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 编译通过。

### Android Pixel Tablet API 36 模拟器实测

Debug 包，真实 `adb input tap`（`n24-app-p01.png`）：

| 操作 | 观察 |
|---|---|
| 打开 `n24-app-p01.png` | 64 音、0 错 0 警 0 提 |
| 把第一小节改成四个 C5 | `n1-0-1` ＋8度、`n1-0-2` ＋半音×5、`n1-0-4` −半音×4；选中项显示「记谱 C5」，仍 0 错 |
| 依次连 1→2、2→3、3→4 | 三项连上后显示 `延音 n1-0-1 → n1-0-2 → n1-0-3 → n1-0-4`，3 个 `断开此段`，仍 0 错 |
| 点中间 `n1-0-2 → n1-0-3` 的「断开此段」 | 选中 `n1-0-2` 显示 `延音 n1-0-1 → n1-0-2`、剩余 1 个 `断开此段`；校验 0 错 |
| 再选 `n1-0-3` | 显示 `延音 n1-0-3 → n1-0-4`，1 个 `断开此段` |
| 保存并取回 | `mx-cd91957e7a20891a60383eb86ce38526`，MusicXML **15100** 字节；第一小节四个 C5 的 `<tie>` 依次为 `start / stop / start / stop` |
| `score-lint check` | 16 小节 / 事件 64（**发声 62**、休止 0、**纯延音终点 2**）/ 问题 0 条，退出 0 |
| 撤销 | 恢复一条四音链，3 个 `断开此段` |
| 重做 | 恢复两条链；选后缀时显示 `延音 n1-0-3 → n1-0-4` |
| 再撤销后点 `删除整条链` | 整条链四音 tie 全清、校验 0 错；再撤销恢复四音链 |

截图：`assets/android-omr-tie-split-chain-2026-12-16.png`、
`android-omr-tie-split-prefix-2026-12-16.png`、`android-omr-tie-split-suffix-2026-12-16.png`。

## 限制

- 只断开，不能把两条链重新接起来（新建/延长延音线仍受「只能连到下一个同音、起点只能是链尾」
  等规则限制）。
- 不重绘原图上的延音弧，也不提供全谱延音链总表；只能选中链内某个音后操作该链。
- 断开不会恢复连上终点时清掉的 `right_finger`；链中间成员原先是终点所以右手为空。
- 异常数据下 `tieLinks` 只列出合法相邻连接；`deleteTieLink` 对非相邻/不完整状态一律拒绝。
- 真实老扫描的 8 个多出音未逐页走界面；iPad 仍锁屏未点验；手机窄屏未走查。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
  （`TieLink`、`tieLinks`、`deleteTieLink`、`tieChainMembers`）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`（`TieControls` 逐段断开行）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`（`onDeleteTieLink` 接线）
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
