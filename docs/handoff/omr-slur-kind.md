# 校对页切换连音线类型（连音/击弦/勾弦/滑音）

2026-12-16 · T-0507

## 背景

OMR 识别出的连音线一律写成 `LEGATO`（连音/连奏），真实吉他谱里大量连线其实是击弦
（hammer-on）、勾弦（pull-off）或滑音（slide）。F-03 把这三类技法放在 `Score.slurs` 的
`kind` 上，而不是 `Techniques`；指法求解器通过 `LinearEvent.slur_kinds` 读取它们（H10/H11）。
之前校对页只能新建或删除 `LEGATO` 连音线，用户无法把 OMR 误判的连奏改成击弦/勾弦/滑音，
保存后再求解会把技法丢掉。

## 规则

`ProofreadingEdits` 新增：

- `slurKindChoices()`：连音、击弦、勾弦、滑音四个选项。
- `changeSlurKindBlockReason(score, slurId, kind)`：返回阻断原因，null 表示可改。
  - 连音线、端点缺失、端点休止/无音高、两端同音高：拒绝。
  - 击弦/勾弦：两端**已知**弦号不同则拒绝；两端**已知**品位时，击弦要求目标品
    高于源音品、勾弦要求目标品低于源音品，同品或反向拒绝。
  - 滑音：两端已知弦号不同拒绝；两端已知品位相同拒绝。
  - 弦号或品位为 null 时放行，由后续求解按 H10/H11 判定可行落位；同类型视为可改
    （`changeSlurKind` 会按 no-op 返回 null）。
- `changeSlurKind(score, slurId, kind)`：
  - 未知连音线、同类型、有阻断原因时返回 null，不升 `score_revision`。
  - 改成击弦/勾弦时按 F-03 清空**目标音**的 `right_finger`；目标音若只剩右手字母
    （没有 `left_finger`、没有 `string_id`），连 `fingering_source` 和
    `fingering_confidence` 也一并清空。源音、左手指、弦号、品位不动。
  - 改回连音**不会**自动恢复被清掉的右手字母；需要时用撤销或手工指法恢复。
  - 端点 `slur_ids`、音高、时值、onset、延音、小节结构不变；只改 `Score.slurs`
    中该条的 `kind`，`score_revision` +1。保存后可以经 `MusicXmlWriter` 写成
    `<hammer-on>` / `<pull-off>` / `<slide>` 的 start/stop，再被解析器读回同类型。

## 界面

- 选中连音线端点后，每条关联连音线显示当前类型与端点，下面一排四个按钮
  「连音 / 击弦 / 勾弦 / 滑音」；当前类型带 ✓ 并置灰，被阻断的类型置灰并显示
  原因（如「击弦目标品 5 不高于源音品 5」或「击弦/勾弦两端必须同弦」）。
- 提示写明「改成击弦/勾弦会清空目标音右手字母（F-03）」。
- 仍复用既有撤销/重做：改一次类型是一步；撤销同时恢复类型与被清掉的右手字母。
- 顺带修正编辑区布局：选中音符后，左栏原图与编辑区各保留一半高度，编辑区可
  纵向滚动。此前选中音符后编辑控件会把 `weight(1f)` 的原图挤到 0 高度，校对时
  看不到原谱；现在滚动编辑区时原图仍在上半区可见（截图为滚到人工指法/连音线时的状态）。

## 测试与验证

`ProofreadingFlowTest` 67→70，新增 3 例：

1. `changeSlurKindToHammerClearsTargetRightHandAndRoundTrips`：C4→E4 连音改为击弦，
   目标音右手 `m` 被清空、弦号 3/品位 9 保留；同类型 no-op 返回 null；导出含
   `<hammer-on>`，再导入仍是 `HAMMER_ON` 且目标右手为空；改回 `LEGATO` 不恢复右手。
2. `changeSlurKindToPullOffAndSlideRoundTrips`：E4→D4 改勾弦，目标右手被清空并往返；
   C4→D4 改滑音，目标右手 `i` 保留，导出含 `<slide>` 并往返。
3. `changeSlurKindBlocksWrongDirectionAndStringMismatch`：上升 C4→E4 不能改勾弦
   （「不低于」），下降 E4→D4 不能改击弦（「不高于」）；C4→F4 跨弦不能改击弦/滑音
   （「同弦」）；同类型可改（no-op）；未知 id 返回「找不到这条连音线」。

全仓 `jvmTest` 1536→1539，0 失败 0 错误 0 跳过；`ProofreadingFlowTest` 70 测试全绿；
`:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 编译通过。

### Android 模拟器实测

Debug 包，真实 `adb input tap`（Android 模拟器 sdk_gphone64_arm64 / API 36 /
2560×1600，`n24-app-p01.png`，64 音，识别 9377 ms）：

| 操作 | 观察 |
|---|---|
| 选 `n1-0-1`（C4）→「设为起点」→ 选 `n1-0-2`（G4）→「连到起点」 | 出现 `连音 n1-0-1 → n1-0-2`，0 错 0 警 0 提；原图与编辑区各占一半高度 |
| 目标音 `n1-0-2` 打开「改指法」→ 点右手 `i` | `人工指法（当前来源：人工）`、`i ✓` |
| 点类型按钮「击弦」 | 行首变为 `击弦 n1-0-1 → n1-0-2`、`击弦 ✓`；来源变「无」、`i` 不再勾选；校验仍 0 错 |
| 保存到曲库 | `mx-cd91957e7a20891a60383eb86ce38526`，MusicXML 15341 字节 |
| 取回 MusicXML | 第 1 小节 C4→G4 的 `slur` 与 `technical` 均成对为 `hammer-on`；目标音无 `<pluck>` |
| `score-lint check` | 16 小节 / 64 事件（发声 64、休止 0、纯延音终点 0）/ 0 问题 / 退出 0 |
| 撤销 | 回到 `连音 n1-0-1 → n1-0-2`、`连音 ✓`、来源「人工」、`i ✓`；0 错 |
| 重做 | 回到 `击弦 n1-0-1 → n1-0-2`、`击弦 ✓`、来源「无」；0 错 |

截图：`assets/android-omr-slur-kind-2026-12-16.png`（击弦已生效、目标右手已清空、
编辑区仍可看到上半区原谱）。

## 限制

- 只能改**已有**连音线的类型；新建线仍只创建 `LEGATO`，没有「选两音直接新建击弦/勾弦/滑音」。
- 击弦/勾弦/滑音的阻断检查只能使用谱面已写入的弦号/品位；当前界面只能改弦号，
  没有修改品位的入口，所以通常只能检查同弦、无法检查品位方向，最终由求解器判可行落位。
- 清除目标右手字母是单向的；改回连音不自动恢复，需撤销或重新设置。只清右手，
  不会修改目标的左手指/弦号/品位与源音的任何字段。
- `ScoreValidator` 的击弦/勾弦检查只看目标右手与两端弦号；品位方向由本函数的阻断
  和求解器 H10 负责，保存后 `score-lint check` 不一定能替代求解验证。
- 没有全谱连音线列表；只有选中其端点时能看到关联线。真实老扫描页逐页走界面、
  iPad 真机、手机窄屏未验证；编辑区布局修正也只在本机 Android 模拟器确认。

## 复现

```bash
./gradlew --offline :ios:app:jvmTest --tests "com.guitarscore.app.omr.ProofreadingFlowTest"
./gradlew --offline jvmTest :ios:app:compileKotlinIosArm64 :android:androidApp:assembleDebug
```

相关文件：

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
- [`omr-slur.md`](omr-slur.md)
