# 校对页连音线增删

2026-12-16 · T-0507 P3 校对补齐

## 背景

校对页此前只能把「两端同音高的错误连音线」一键改成延音线
（`applySlurAsTie`，F-03），不能删除识别多出来的连音线，也不能补识别漏掉的连音线。
本轮补上连音线的增删，作为「小节增删/拆分」之前的又一项人工校对闭环。
新连音线统一为 `LEGATO`，写进 `Score.slurs` 与两端事件的 `slur_ids`，保存时由
MusicXML 导出器写成 `<notations><slur type="start|stop">`。

## 交互

- 选中一个发声音符后，编辑条下方出现「连音线」行：
  - 当前没有起点时显示「设为起点」；点击后，再选**排在它后面**的音，出现
    「连到起点」，点击即新建一条 `legato` 连音线。
  - 起点选中后显示「取消起点」；「设为起点」不能用于休止符。
  - 两端同音高时按钮不可用，并提示「同音相连属于延音线」，引导走已有的同音连线修正。
  - 同一时刻的两个非装饰音不能新建连音线（避免和弦内音相连）；装饰音到主音可以连。
- 选中已有连音线的任一端点时，列出关联的连音线（类型 + 起点→终点）和「删除」按钮。
  删除后可在右栏「撤销」恢复；界面只列出当前选中音关联的线，没有全谱连音线总表。
- 新建/删除都走既有 `withEditedScore`：清空已保存标记、重算乐理校验、进入既有
  撤销/重做栈（最近 32 步）。

## 数据规则（`ProofreadingEdits.addSlur` / `deleteSlur` / `slurKindLabel`）

- `addSlur(score, fromNoteId, toNoteId): Score?`：
  - 两个事件都必须存在、非休止符、音高非空；`from` 必须在乐谱顺序上早于 `to`。
  - 两端同属一个 part；同音高返回 `null`（F-03：同音相连用延音线）。
  - 同一小节同一 onset 的两个非装饰音返回 `null`；同一 moment 至少一端是装饰音时放行。
  - 同一对端点已有任意连音线时返回 `null`。
  - 新 `slur_id` 沿用解析器约定 `s{fromNoteId}`，从音已有连音线时顺延 `#2`、`#3`…。
  - 两端 `slur_ids` 追加并排序去重，`score_revision + 1`，不改音高/时值/指法。
- `deleteSlur(score, slurId): Score?`：移除声明并从**所有**事件的 `slur_ids` 去掉该 id，
  避免悬挂引用；未知 id 返回 `null`，`score_revision + 1`。
- 已有识别结果里的 `HAMMER_ON` / `PULL_OFF` / `SLIDE` 可以显示与删除；界面新建只
  产生 `LEGATO`（击勾弦/滑音仍需专门的编辑入口与指法条件校验）。

## 测试与验证

`ProofreadingFlowTest` 新增 4 个测试（27→31）：

1. `addSlurLinksTwoDifferentNotesAndRoundTrips`：C♯4→C4 新建连音线，写两端引用、
   类型为 `LEGATO`、无 `SLUR_*` 校验问题；导出含 `type="start"` 与 `type="stop"`，
   再解析回同一起点/终点与连音类型。
2. `addSlurRejectsRestsReverseOrderSelfMissingAndDuplicates`：休止符两端、反序、自连、
   未知 id、重复端点都返回 `null`。
3. `deleteSlurRemovesObjectAndEndpointReferencesAndRejectsSamePitchReAdd`：删除后声明与
   所有引用清空、无 `SLUR_*` 问题、导出再导入无连音线；同音高的两个继音不能重新加
   连音线。
4. `twoSlursFromTheSameNoteGetDistinctIds`：同一个从音连到第二个音与下一小节音，
   id 为 `s{from}` 与 `s{from}#2`，导出再导入保留两条线且终点集合正确。

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew --offline jvmTest :ios:app:compileKotlinIosArm64 :android:androidApp:assembleDebug
```

- 全仓 `jvmTest` **1495** 个全绿（原 1491）；`ProofreadingFlowTest` **31** 个；
  `:ios:app:jvmTest` **203** 个（原 199）。
- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 通过。

### Android Pixel Tablet API 36 模拟器实测

Debug 包，`n24-app-p01.png`（清晰页，识别 9269 ms、64 音、0 错 0 警 0 提）：

| 操作 | 观察 |
|---|---|
| 选 `n1-0-1`（C4）→ 点「设为起点」 | 显示「取消起点」，提示再选后面的音；`连到起点` 尚未出现 |
| 选 `n1-0-2`（G4）→ 点「连到起点」 | 出现行 `连音 n1-0-1 → n1-0-2` 与「删除」；校验仍 `0 错 0 警 0 提` |
| 点「删除」 | 连音线行消失，校验仍 0 错 0 警 0 提 |
| 点「撤销」 | 连音线行恢复，撤销/重做均可用 |
| 保存到曲库 | `mx-cd91957e7a20891a60383eb86ce38526`；取回 MusicXML 15154 字节，64 事件，含一对 `slur start` / `slur stop`；`score-lint check`：事件 64，问题 0 条，通过 |

截图：

![新建连音线后的校对页](assets/android-omr-slur-added-2026-12-16.png)
![删除后撤销恢复](assets/android-omr-slur-undo-2026-12-16.png)
![保存到曲库](assets/android-omr-slur-saved-2026-12-16.png)

## 限制

- 新建连音线只有 `legato`；不能新建击弦/勾弦/滑音（它们有弦号/品位等额外约束）。
- 不改变同音高连音线的 F-03 规则，也不提供「延音线改回连音线」的入口。
- 界面只显示当前选中音关联的连音线；没有全谱列表，不能一次看到所有未被选中的线。
- 新连音线没有原图 bbox，不会在原图上画出弧线；只在编辑条/右侧列表与导出的
  MusicXML 中出现。
- 真实老扫描中漏掉/多余的连音线尚未逐页在界面上核对；iPad 仍锁屏，未真机点验；
  本批未重新评估 138 页真实出版谱的连音线识别召回。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`

- 代码提交 `4e08576`（A4；G0 通过，视觉回归 29/29 0 px）。
