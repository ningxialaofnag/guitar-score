# 校对页音换休止（T-0507）

2026-12-16。上一批补了「休止换音」（把误认成休止的位置换回音）。反过来，OMR 把休止符
认成音符时，此前只能删除：删掉后小节会变短，又只能改拍号或「确认保留」。本轮补上
**音换休止**：把所选音原位换成同时值休止符，小节时值不变。

## 这次做了什么

- 选中任意音（非休止）后，编辑条新增「休止」行与 **音换休止** 按钮；不能换时按钮置灰，
  同一行显示原因（`所选是休止符` / `装饰音没有时值，不能换成休止符` / `时值为 0，不能换成休止符`）。
- 点 **音换休止** 后该事件原位变成休止符：`note_id`、onset、时值、声部、谱表都不变；
  右栏列表这一行显示「休止」，标题变成「谱面音符 N 个 · 休止 M 个」，选中项保持，
  编辑条中的音高/时值按钮与非休止专属入口按休止符状态置灰。
- 原图上的识别框仍保留（这是原图上的位置；换休止没有新 bbox）。
- 换休止走既有 `withEditedScore`：进入撤销/重做栈、清掉「已保存」、立即重算乐理校验；
  未处理的 ERROR 照旧禁用保存。
- 从休止换回音仍用既有 **休止换音**（复制前一个音高），两个入口并列在编辑条里。

## 数据规则

`ProofreadingEdits.replaceNoteWithRestBlockReason(score, noteId)` 返回 `null` 或中文原因；
`ProofreadingEdits.replaceNoteWithRest(score, noteId)` 返回新 `Score`（`score_revision + 1`），
阻断或未知 id 返回 `null`。

- **原位替换**：只接受普通发声音符（非休止、非装饰音、`duration_tick > 0`）。保留 `note_id`、
  小节/声部/谱表、`onset_tick`、`duration_tick`、`dots`、`dynamics`；清空音高（`pitch_midi`、
  `pitch_name`、`step`、`alter`、`octave`）、临时记号、和弦标识、延音线、连音线引用、
  指法、技法、装饰音字段、力度速度、符干方向与符尾分组，结果与解析器生成的休止符一致。
- **和弦**：所选音属于和弦时，整组和弦成员一起移除，只在所选音的位置留一条同样时值的
  休止符（保留所选音的 `note_id`，`chord_id` 清空）；不会出现「和弦里夹一条休止符」
  或残留悬空 `chord_id`。
- **延音线**：被换掉的音（含同组和弦成员）所在延音链的其余成员清空 `tie`，
  与 `deleteNote` 同一口径。
- **连音线**：以被换掉的音为任一端点的连音线整条从 `score.slurs` 移除，所有事件
  `slur_ids` 中对这些线的引用同步去掉，不会留下 `SLUR_*` 错误。
- **小节长度**：按剩余内容的 `max(onset + duration)` 重算所在小节 `duration_ticks`
  （没有内容时退回生效拍号的名义长度），后续小节 `start_tick` 顺次重算；正常单音或
  和弦同 onset 同时值时，小节长度与后续起点都不变。不自动改拍号。
- 不修改其他音的 onset/音高，不重写小节显示号，不改调号/拍号声明与其他连线；
  与 `deleteNote` 一样不做整小节临时记号重新归一化（本轮只删除内容，不改变其余音的拼写）。

## 验证

`ProofreadingFlowTest` 新增 3 个测试（43→46）：

1. `replaceNoteWithRestPreservesTimingAndRoundTrips`：把第 1 小节末尾 E4 二分音符换成休止符，
   同 `note_id`、onset 960、时值 960 不变，音高/拼写/临时记号清空，事件数仍 3，小节长度
   1920 与第 2 小节 `start_tick` 不变，无乐理错误，导出再导入仍是休止符；重复/未知 id 被拒。
2. `replaceNoteWithRestCollapsesWholeChord`：C4/E4/G4 和弦中选 E4 换休止，三个成员收成
   一条 onset 0、时值 480 的休止符，保留 `n1-0-2` 作为新休止的 id，`chord_id = null`，
   余下 D4 与末尾二分休止不动；导出再导入没有 `<chord/>` 残留、仍是一条休止符加 D4。
3. `replaceNoteWithRestClearsTieChainAndSlurReferences`：换掉延音起点后另一端 `tie` 清空、
   无 `TIE_*` 错误；换掉连音线端点后 `score.slurs` 清空且没有事件再引用它、无 `SLUR_*` 错误。

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew --offline jvmTest :ios:app:jvmTest \
  :tools:omr-corpus:test :tools:omr-onnx:test :tools:score-lint:test --rerun-tasks
./gradlew --offline :ios:app:compileKotlinIosArm64 :android:androidApp:assembleDebug
```

- 全仓 `jvmTest` **1510** 个全绿（原 1507）；`:ios:app:jvmTest` **218** 个（原 215），
  其中 `ProofreadingFlowTest` **46**；三个工具模块共 35 个测试全绿。
- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 通过。
- 说明：全量首跑时 `core:fingering` 的 400 ms 墙钟性能用例
  `BeamFingeringPerformanceTest.lockedSolveStaysWithinBudget` 在编译负载下实测 452 ms 失败；
  负载降下来后单独重跑通过，随后全量重跑全部通过。本批没有改动 finger/求解器代码，
  用例阈值也没有放宽。
- 代码提交 `07cdb8b`（A4；G0 通过，视觉回归 **29/29 0 px**）；测试提交 `3117520`
  （A4；G0 通过，`VISUAL_SKIP=1` 仅测试）。

### Android Pixel Tablet API 36 模拟器实测

Debug 包，真实 `adb input tap`：

| 操作 | 观察 |
|---|---|
| 导入 `n24-app-p01.png` | 识别校对页 64 音、0 休止、**0 错 0 警 0 提**，elapsedMs 10081 |
| 选中 `n1-0-1`（记谱 C4 / 实音 C3） | 编辑条出现「休止」行：「音换休止」可点；提示「把所选音原位换成同时值休止符；和弦整组换成一条，可在右栏撤销」 |
| 点「音换休止」 | 校验仍 **0 错 0 警 0 提**；标题变「谱面音符 63 个 · 休止 1 个」；列表 `n1-0-1` 行显示「休止」；选中变为「已选：n1-0-1 · 休止 · 原图框 14%,31%」；按钮置灰并提示「所选是休止符」 |
| 保存到曲库并取回 | `mx-cd91957e7a20891a60383eb86ce38526`；MusicXML **14918** 字节、**16** 小节、**63** 个发声音符 + **1** 个休止；第 1 小节依次为 `休止(duration 480) / G4 / C5 / E5` |
| `score-lint check` | 16 小节 / 事件 64（发声 63、休止 1、纯延音终点 0）/ 问题 0 条，退出 0 |
| 点「撤销」 | 回到 64 音、0 休止、0 错；`n1-0-1` 恢复为 C4 |
| 点「重做」 | 回到 63 音、1 休止、0 错 |

![选中音后编辑条出现休止行与音换休止按钮](assets/android-omr-note-to-rest-selected-2026-12-16.png)
![换休止后 63 音 1 休止，按钮置灰并显示所选是休止符](assets/android-omr-note-to-rest-after-2026-12-16.png)
![保存后已保存到曲库](assets/android-omr-note-to-rest-saved-2026-12-16.png)

## 限制

- 只能把已有的音换成休止符；**不能插入缺少的休止符**，也不能在保留原音的同时再叠一条休止符。
  如果 OMR 整拍漏掉一个休止，目前仍需删音后改拍号，或等后续批次补「插入休止符」。
- 和弦只能整组换成一条休止符，不能只把其中一个和弦音换成休止符（避免休止符与和弦音
  叠在同一 onset）；要保留和弦其他音时应先删不需要的音。
- 装饰音（时值 0）与纯休止符不能换；换出来的休止符沿用所选音的 `note_id`，不创建新事件。
- 换休止不自动改拍号，也不重新归一化整小节的临时记号；若同时删掉内容让其他音变短，
  仍会如实报 `MEASURE_DURATION_MISMATCH`，需继续改时值或拍号。
- 真实老扫描 10 页审计口径里的 8 个多出音（p2 4、p3 2、C010 1、C141 1）尚未逐页在界面上
  用换休止走一遍；本轮只验证清晰页与合成和声/连线用例。
- iPad 真机仍锁屏，未点验；手机窄屏布局未走查。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`（`replaceNoteWithRestBlockReason`、`replaceNoteWithRest`）
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
