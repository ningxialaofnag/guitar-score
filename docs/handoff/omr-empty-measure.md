# 校对页插入空小节与首音

2026-12-16 · T-0507 P3 校对补齐

## 背景

上一批补了删除、拆分、合并小节。OMR 漏掉整条小节线时，用户还需要：

- 在指定小节后面**插入一个空小节**；以及
- 在这个空小节、或一整小节都被识别成休止时，**放下第一个音**。

本轮在 `ProofreadingEdits` 增加 `insertEmptyMeasure`、`addFirstNoteToEmptyMeasure`、
`replaceRestWithFirstNote`，校对页新增对应入口。

## 交互

- 选中任意音符或休止符后，编辑区的「新小节」行出现 **在后方插入空小节**。新小节插入在
  当前选中事件所在小节之后，不改变当前选中项；右栏最上方出现「空小节 N 个（没有音符也没有
  休止）」区，每行显示「第 N 小节 · 显示号 · 长度」与 **加第一个音** 按钮。
- 点「加第一个音」：在空小节的 tick 0 生成一个占满整个小节时值的音，自动选中新音（无原图框），
  供继续改音高/时值或用「缺音·前插/后插」补后续音。
- 选中休止符时，「缺音」行新增的 **休止换音** 可点；把该休止原位换成同时值、同 onset、
  同 `note_id` 的音。换完按钮置灰（不再是休止），选中项不跳。
- 三处入口都走既有 `withEditedScore`，与撤销/重做栈、未保存提示、保存校验一致。

![插入空小节后右栏出现空小节区](assets/android-omr-empty-measure-inserted-2026-12-16.png)
![空小节加第一个音后自动选中新音](assets/android-omr-empty-measure-first-note-2026-12-16.png)
![休止原位换成 G5](assets/android-omr-rest-to-note-2026-12-16.png)

## 数据规则

### `insertEmptyMeasure(score, afterMeasureIndex)` → `Score?`

- 新小节插在 `afterMeasureIndex + 1`；越界返回 null。声部/谱表结构沿用前一小节（事件清空）；
  前一小节没有声部时按 `score.parts` 建空声部，再没有就建一个 `P1` 的声部 0。
- 新小节长度取前一小节处**当时生效拍号**的名义长度（`nominalMeasureTicks`，无拍号按 4/4）。
  新小节不新增调号/拍号声明；插入点之后已有的声明下标 +1，所以新小节与前一小节沿用同一套
  生效调号/拍号。
- 显示号用「前一小节号 + a/b/…」，冲突时按 `uniqueMeasureNumber` 继续递增；不重编其它小节号，
  与拆分小节口径一致。例如在显示号 `2` 后插入得到 `2a`，原 `3` 仍是 `3`。
- 插入点及之后的小节 `measure_index` 与事件 `measure_index` 全部 +1；`start_tick` 从 0 重新累加。
- 播放结构按插入点平移：反复/二房的起止下标 ≥ 插入点时 +1（区间把插入点包在内部时新小节算
  在区间内，插入点恰在区间起点时新小节在区间之前）；跳转的 `from`/`target`/`fine`/`coda`
  不低于插入点时 +1，Coda 定位记号同起点锚点。
- 速度、排练记号、调号、拍号的下标 ≥ 插入点时 +1；`unparsed_nodes` 里旧 1 起
  `measure[n]`（n ≥ 插入点 + 1）改为 `measure[n+1]`，新空小节没有片段。
- `score_revision + 1`；不删除任何事件/连线，事件 id 不变。

### `addFirstNoteToEmptyMeasure(score, measureIndex)` → `InsertedNote?`

- 仅接受**所有声部都没有事件**的小节；有事件或下标越界返回 null。
- 目标写入第一个声部（若小节没有声部则新建一个）；onset=0，时值先取 `measure.duration_ticks`
  （非法时退回拍号名义长度），所以默认先得到一个占满小节、校验不报时值错的音。
- 默认音高：同 part 中、目标位置之前最近的普通发声音符，复制其 `pitch_midi/pitch_name/
  step/alter/octave`；若前面没有音，则取同 part 第一个有音高音的谱号八度位移，配书写 E4；
  若全谱一个音高都没有，才从 `unparsed_nodes` 中保留的 `<clef>` 原文读该 part 的
  `clef-octave-change`。都没有时按书写 E4、发声音高 E4。
- 新音 id 沿用 `n{part}-{measure}-{seq}`，seq 取目标小节已有最大序号 +1 并避开全曲已有 id
  （插入空小节会让后面的旧小节下移，它们的 id 里的旧小节号不重写，因此必须查重）。
- 小节长度与后续 `start_tick` 不变；按当前调号对所在小节重算临时记号。

### `replaceRestWithFirstNote(score, restNoteId)` → `Score?`

- 只接受休止符且 `duration_tick > 0`，否则返回 null。
- 原位替换：保留 `note_id`、onset、时值、声部/谱表；音高规则同上（同 part 在它之前最近的
  有音高音，否则 E4 + 谱号位移；`dots` 与 `dynamics` 从原休止保留）。
- 新音清空和弦/延音线/指法/技法/装饰音等音外信息；还原为一个普通发声音符。如果这个休止
  被连音线引用，整条连音线移除，并从其它事件的 `slur_ids` 清理引用。
- 时值不变，所以小节长度、后续 `start_tick` 不变；重算临时记号。
- 不能把普通音换成休止，也不能保留休止的同时在它上面叠一个音；本轮只做原位换音。

## 验证

`ProofreadingFlowTest` 新增 3 个测试（38→41）：

1. `insertEmptyMeasureShiftsMeasuresAndPlaybackAnchors`：三小节 4/4 在第二小节后插入空小节，
   检查显示号 `1/2/2a/3`、长度/起点、事件小节下标、反复/二房/跳转端点、速度/排练记号、
   调号/拍号声明、`unparsed_nodes` 路径和导出再导入；越界拒绝。
2. `addFirstNoteToEmptyMeasureUsesPreviousPitchAndKeepsMeter`：空小节加首音复制前一个音的音高
   与拼写、占满小节时值、长度/起点不变、校验无错误、导出再导入一致；有事件的小节、越界及
   重复调用返回 null。
3. `replaceRestWithFirstNotePreservesTimingAndRoundTrips`：休止换音保持 id/onset/时值/声部，
   复制前音高，校验与导出再导入一致；另用全休止（吉他 8vb 谱号）验证无音高参考时 E4 写成
   发声音高 E3（52）；非休止与未知 id 返回 null。

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew --offline jvmTest :ios:app:compileKotlinIosArm64 :android:androidApp:assembleDebug
```

- 全仓 `jvmTest` **1505** 个全绿（原 1502）；`ProofreadingFlowTest` **41** 个（原 38）；
  `:ios:app:jvmTest` **213** 个（原 210）。
- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 通过。
- 代码提交 `c4b8113` 的 G0 A4 通过：写权、依赖、契约、格式、规模均过；视觉回归
  **29/29 0 px**。测试提交 `214aa68` 的 G0 A4 通过（`VISUAL_SKIP=1`，仅测试）。

### Android Pixel Tablet API 36 模拟器实测

Debug 包，真实 `adb input tap/swipe`：

| 操作 | 观察 |
|---|---|
| 导入 `n24-app-p01.png` | 识别校对页 64 音、**0 错 0 警 0 提**，显示 9593 ms（截图） |
| 选 `n1-1-1`，点「在后方插入空小节」 | 谱面音符仍 64；右栏出现「空小节 1 个（没有音符也没有休止）」、第 3 小节·显示号 2a·长度 1920 tick、按钮「加第一个音」 |
| 点「加第一个音」 | 自动选中 `n1-2-5`（记谱 F5 / 实音 F4 / 无原图框），谱面音符 **65**、校验仍 **0 错**；时值行显示「全」 |
| 保存到曲库并取回 | `mx-cd91957e7a20891a60383eb86ce38526`；MusicXML **15230** 字节、**17** 小节、**65** 个发声音符、小节号 `1/2/2a/3/4/…/16`；第 3 小节（2a）恰好 1 个 F5，与第 2 小节末音同高 |
| `score-lint check`（空小节文件） | 17 小节 / 事件 65（发声 65、休止 0）/ 问题 0 条，退出 0 |
| 导入 `n24-app-p04.png` | 89 音 + 1 休止、0 错；右栏滚到第 15 小节第 7 个事件「休止」，选中它，编辑条出现「休止换音」 |
| 点「休止换音」 | 休止数变 0、校验仍 0 错，按钮置灰；选中保持 `n1-14-7`（记谱 G5 / 实音 G4） |
| 保存到曲库并取回 | `mx-0bc4c3904d218bc87c740afbaf72de34`；MusicXML **21882** 字节、**16** 小节、**90** 个 `<pitch>` 音、**0** 个休止；第 15 小节 7 个事件为 `F3 F5 C5 A4 F5 G5 G5`，休止位置已换成 G5 |
| `score-lint check`（换休止文件） | 16 小节 / 事件 90（发声 89、纯延音终点 1、休止 0）/ 问题 0 条，退出 0 |

说明：换休止文件中的「纯延音终点 1」是 `n24-app-p04` 原来就有的延音线终点，本轮只把休止换成
等时值音符，没有新增或删除延音线；`n24-app-p04` 的第 15 小节原始休止为四分休止，其前一音也是
G5，所以换音后第 7 个事件为 G5/G5。

## 限制

- 插入空小节的显示号是「前一小节号 + a/b/…」；没有按小节号选择的入口：只能选中一个事件或在
  右栏空小节区操作，空小节本身在左栏没有可点对象。空小节加音固定写入第一个声部/part，多声部、
  多谱表的其它声部/谱表暂不能选。
- 首音先占满整个小节时值（界面显示「全」）；若是普通 4/4 页，之后应改短时值再前插/后插后续音。
  如果直接把它当全音符保存，拍号要求与实际内容可能不符（会由校验如实拦截）。
- 默认音高复制同 part 前一个普通发声音符；前面没有时按 E4 书写音（并尽量沿用同 part 的谱号
  八度位移），全谱无音时从 `unparsed_nodes` 的谱号原文推断；这不是“用户想加哪个音”的推断，
  仍需人工改音高。多 part 的首音也按各 part 查询，但只写第一个声部。
- 休止换音只做原位同值替换，不能保留休止再插一个音，不支持跨小节、不能把音换回休止。
- 新音/空小节不画在原图 bbox 上（没有原图框）；插入空小节、加首音、休止换音的撤销/重做
  走既有 `withEditedScore`，本轮没有在模拟器上单独点按撤销/重做按钮。
- 真实老扫描未逐页核对这些按钮；iPad 仍处于锁屏状态未真机点验；手机窄屏布局未走查。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
- `docs/handoff/assets/android-omr-empty-measure-inserted-2026-12-16.png`
- `docs/handoff/assets/android-omr-empty-measure-first-note-2026-12-16.png`
- `docs/handoff/assets/android-omr-rest-to-note-2026-12-16.png`

- 代码提交 `c4b8113`（feat，A4；G0 通过，视觉回归 29/29 0 px）
- 测试提交 `214aa68`（test，A4；G0 通过）
- 文档提交见本轮 git log（`docs(handoff)`）
