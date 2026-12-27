# 校对页按小节选择与空小节定位

2026-12-16 · T-0507 P3 校对补齐

## 背景

上一批插入了空小节、首音与休止换音，但还有两个“够不着”的问题：

- 校对页只能点音或滚事件列表找位置，没有按小节直接跳的入口；
- 调号/拍号只能靠“先选中该小节的某个音”来指定目标，空小节没有事件，等于无法操作。

本轮在校对页右栏加上小节导航：可按显示号点小节、上下小节翻页、跳转时自动选中该小节第一个
事件；空小节也能被选中，供调号/拍号定位和直接加第一个音。

![点小节号 2 后选中该小节第一个事件](assets/android-omr-measure-select-chip-2026-12-16.png)
![选中空小节 2a 后可直接加第一个音](assets/android-omr-measure-select-empty-2026-12-16.png)
![在空小节 2a 上改调号到 G 大调，校验仍 0 错](assets/android-omr-measure-select-empty-key-2026-12-16.png)
![从导航行加第一个音后自动选中新音](assets/android-omr-measure-select-first-note-2026-12-16.png)

## 交互

- 右栏「撤销/重做」下方新增小节选择行：
  - `小节选择：第 2/16 小节 · 显示号 2 · 事件 4`，其中“第 N/M 小节”是 1 起的内部小节序号，
    “显示号”是谱面印的号（拆分/插入后的 `2a` 等也在这里）；
  - **上一小节 / 下一小节** 两个按钮；
  - 横向滚动的小节号按钮：当前小节显示 `✓`；空小节显示 `2a·空`；
  - 当前为空小节时，导航行多一个 **加第一个音** 按钮。
- 点有事件的小节号：跳过去并选中该小节最早 onset 的事件；同一 onset 有多个声部时选
  voice_index 最小的声部。空小节没有可选中事件，跳转后不选中任何音，只记住小节位置。
- 调号/拍号编辑器的目标小节就是导航行选中的小节；选中空小节时也能改，改完仍停在该空小节。
- 在空小节点 **加第一个音**：走既有 `addFirstNoteToEmptyMeasure`，新音自动选中，导航行变为
  “事件 1”，`·空` 和空小节区里的行一起消失。
- 从原图/事件列表直接点音时，仍以所点音所在小节为准；单音编辑、删音、拆分、合并也仍以
  选中的事件为入口。
- 小节导航的当前小节不写入 `ProofreadingHistory`；但选中的空小节在改调号、撤销后保持，
  因为它是页面内状态，不随乐谱副本替换丢失。

## 数据规则

`ProofreadingEdits.measureChoices(score)` 为每个 `Measure` 返回一项：

```kotlin
data class ProofreadingMeasureChoice(
    val measureIndex: Int,
    val number: String,
    val eventCount: Int,
    val firstEventId: String?,
)
```

- 项按 `score.measures` 顺序输出，`measureIndex` 就是数组下标；
- `number` 取 `measure.number`，为空/空白时退回 1 起的内部序号字符串；
- `eventCount` 是该小节所有声部的事件总数；
- `firstEventId` 取该小节最早 `onset_tick` 的事件（同 onset 由 voice_index 小的声部先出现），
  空小节为 null；这是跳转时要自动选中的事件。

本轮不修改识别、MusicXML 导出、删除/拆分/合并/插入空小节的数据规则；只新增“如何选到某个
小节”的查询与界面状态。

## 验证

`ProofreadingFlowTest` 新增 1 个测试（41→42）：

- `measureChoicesGiveDisplayNumberAndFirstEventForEmptyMeasures`：三小节页在第 2 小节后插入
  空小节，断言显示号 `1/2/2a/3`、事件数 `4/4/0/4`、首事件 id 分别为
  `n1-0-1 / n1-1-1 / null / n1-2-1`；给空小节加首音后，选择项事件数变 1，首事件等于新
  生成的 note_id。

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew --offline jvmTest :ios:app:jvmTest \
  :tools:omr-corpus:test :tools:omr-onnx:test :tools:score-lint:test --rerun-tasks
./gradlew --offline :ios:app:compileKotlinIosArm64 :android:androidApp:assembleDebug
```

- 全仓 `jvmTest` **1506** 个全绿（原 1505）；`:ios:app:jvmTest` **214** 个（原 213），其中
  `ProofreadingFlowTest` **42**；三个工具模块共 35 个测试也全绿。
- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 通过。
- 代码提交 `d946907` 的 G0 A4 通过：写权、依赖、契约、格式、规模均过；视觉回归
  **29/29 0 px**。测试提交 `c4bcb27` 的 G0 A4 通过（`VISUAL_SKIP=1`，仅测试）。

### Android Pixel Tablet API 36 模拟器实测

Debug 包（本轮新装），真实 `adb input tap/swipe`：

| 操作 | 观察 |
|---|---|
| 导入 `n24-app-p01.png` | 识别校对页 64 音、**0 错 0 警 0 提**；导航行显示 `小节选择：第 1/16 小节 · 显示号 1 · 事件 4` |
| 点小节号 `2` | 自动选中 `n1-1-1`（记谱 G3 / 实音 G2 / 原图框 28%,33%）；导航行变为 `第 2/16 小节 · 显示号 2 · 事件 4` |
| 点「在后方插入空小节」 | 小节数 16→17；当前仍第 2 小节，小节条出现 `2a·空` |
| 点 `2a·空` | 导航行 `第 3/17 小节 · 显示号 2a · 事件 0 · 空小节`；没有选中事件；调号/拍号行分别显示“第 3 小节生效” |
| 空小节上点 `G/Em` | `调号（第 3 小节生效）：G 大调`，校验仍 **0 错 0 警 0 提**；导航行仍停 `2a`、未选事件 |
| 点「撤销」 | 调号回 `C 大调`，0 错；导航行仍为第 3/17 小节、显示号 `2a`、空小节 |
| 点导航行「加第一个音」 | 自动选中 `n1-2-5`（记谱 F5 / 实音 F4 / 无原图框）；谱面音符 **65**、0 错；导航行事件数变 1，不再显示空小节 |
| 保存到曲库并取回 | `mx-cd91957e7a20891a60383eb86ce38526`；MusicXML **15230** 字节、**17** 小节、**65** 个发声音符、小节号 `1/2/2a/3/4/…/16`；调号声明只有 `fifths=0`（G 大调已被撤销） |
| `score-lint check` | 17 小节 / 事件 65（发声 65，休止 0，纯延音终点 0）/ 问题 0 条，退出 0 |

## 限制

- 只能点小节号或上一/下一小节，没有直接输入小节号的输入框；小节条不会自动把当前芯片滚到
  可见位置，远小节需要水平滑动或连续点上一/下一小节。
- 空小节目前能改调号/拍号、加第一个音；整小节删除、拆分、合并仍要求先选中该小节里的事件。
  想删空小节，需先加首音再选它，或撤销插入。
- 空小节上实测了调号改 G 大调、撤销和加首音；拍号与调号共用同一个“选中小节”目标，
  本轮没有在空小节上单独点拍号。
- 首音仍只写第一个声部/part；多声部、多谱表不能选目标声部。
- 调号/拍号与校验问题里的“第 N 小节”继续使用 1 起的内部序号；当存在 `2a` 这类显示号时，
  以导航行同时显示的“显示号”为准。
- 导航行没有在手机窄屏走查；iPad 本轮未重装/未点验；真实老扫描未逐页核对。
- 撤销/重做只恢复乐谱，不恢复“之前选中的小节”历史；实测空小节上的调号撤销后仍留在该空小节。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
- `docs/handoff/assets/android-omr-measure-select-chip-2026-12-16.png`
- `docs/handoff/assets/android-omr-measure-select-empty-2026-12-16.png`
- `docs/handoff/assets/android-omr-measure-select-empty-key-2026-12-16.png`
- `docs/handoff/assets/android-omr-measure-select-first-note-2026-12-16.png`
