# 校对页补同奏音（T-0507）

> 2026-12-16 · A4 · 接在[原图缩放与自动定位](omr-image-zoom.md)之后。
> 只增加一种校对编辑操作；识别、校验、保存与导出格式保持不变。

## 1. 为什么

OMR 漏识别和弦里的一个音时，用户需要把缺的那个音补回谱面。现有的“前插一个音 /
后插一个音”会把后续事件顺延，补出来的音落在另一个时刻，不能恢复同奏关系；
“休止换音”只能原位替换已有休止符，也补不出新音。

本批给校对页增加「加同奏音」：以选中的普通发声音符为锚点，在**同一 onset、同一时值**
叠加一个独立音符。新音先复制锚点音高，随后用既有的「−8度 / −半音 / ＋半音 / ＋8度」
改成目标音高。它不移动任何已有事件、不改变小节长度，也不改原和弦的成员。

## 2. 规则

- 锚点必须是普通发声音符：非休止、非装饰音、有音高、时值 > 0；异常锚点返回 null。
- 新音复制锚点的音高拼写、时值、附点、声部与谱表，位置与锚点完全相同。
- 新音清空和弦、延音、连音线、指法、力度、技法、符干/符尾分组等音外信息。
- 新音是独立事件，**不会加入锚点所在和弦的 `chord_id`**；原和弦成员完全不变。
- 不移动任何已有事件，不改变小节 `duration_ticks` 和后续小节 `start_tick`。
- 新音 `note_id` 沿用 `n{part}-{小节}-{序号}` 约定：同小节最大序号 + 1，避开全曲已有 id；
  导出时因序号最大排在文档末尾，再用 `forward/backup` 回到同一 onset，再导入保持 id。
- 新音按当前调号与临时记号作用域归一化；`score_revision + 1`。
- 校对页选中普通音后出现「同奏」行和「加同奏音」按钮；休止/装饰音/无音高置灰。
  新音自动选中（无原图框），随后可用音高行改音高、用「删除此音」删除，走既有撤销/重做。

## 3. 为什么不并入和弦

MusicXML 的 `<chord/>` 只能挂在同一声部里紧挨着的上一个音上。新音为了让再导入的
`note_id` 保持不变，序号必须取同小节最大值，位于源文档顺序末尾；若把它写进原和弦
`chord_id` 并按序号导出，源文档顺序会把它排在后面，`<chord/>` 会挂到中间隔着的其他音上，
同时把后续音符的文档位置整体挪一位，再导入后 `note_id` 会重排，破坏原图框与识别结果的
对应。因此本批让新音作为独立事件、用 `forward/backup` 摆到同一时刻。它在本仓解析器、
校验器与 `score-lint` 下是合法的同时发声音；跨其他制谱软件时不等同于一个 `<chord/>`
和弦组，这是已知限制。

## 4. 实现

- `ProofreadingEdits.insertSimultaneousNote(score, anchorNoteId): InsertedNote?`：
  查锚点、校验、复用 `newNoteId`、复制并清理字段、按 onset/note_id 排序、重算 revision，
  最后 `normalizeAccidentals`。
- `ProofreadingScreen.NoteEditControls` 新增「同奏」行与「加同奏音」按钮；
  `ReadyPanel` 插入后自动选中新音。
- `App.kt` 的 `onAddSimultaneousNote` 把新乐谱交给 `withEditedScore`，与其他编辑一样
  进入撤销历史、清保存标记并重算校验。

## 5. 验证

- `ProofreadingFlowTest` 新增 3 例（58 → 61）：
  - 同奏音复制锚点 onset/时值/音高、原事件不顺延、小节长度不变、导出再导入保持
    `note_id`，reparse 后校验无错误；
  - 锚点在已有三音和弦时，原和弦仍为 3 个成员且不变，新音独立、同时刻，导出再导入
    原和弦成员与新音都在，校验无错误；
  - 休止、装饰音、零时值、无音高、未知 id 全部拒绝。
- `:ios:app:jvmTest` **235 → 238**；全仓 `jvmTest` 本次汇总 **1597 tests / 0 失败**
  （各模块：`core/omr` 258、`ios/app` 238、`core/audio` 111 等）。
- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 通过。
- Android Pixel Tablet API 36 模拟器（`sdk_gphone64_arm64`，2560×1600，
  `n24-app-p01`）真实点击：
  - 识别完成显示 64 音 / 0 错 / 0 警；选中 `n1-0-1`（C4）→ 点「加同奏音」→ 自动选中
    `n1-0-5`（C4、无原图框），谱面 65 音，小节事件 4 → 5，校验 0 错 0 警，小节长度仍 1920；
  - 点 4 次「＋半音」，`n1-0-5` 记谱 C4 → E4；保存 `mx-cd91957e7a20891a60383eb86ce38526`，
    页面显示「已保存到曲库」，仍 0 错 0 警；
  - 取回 MusicXML：15239 字节、16 小节、65 个发声音符、0 休止；第 1 小节按文档顺序是
    C4 / G4 / C5 / E5，随后 `<backup><duration>1920</duration></backup>`，再写一个 E4 四分音符
    （同一 onset 480 tick）；`score-lint check` 报告 16 小节 / 65 事件（发声 65）/ 0 问题；
  - 连续撤销 5 步回到 64 音、选中状态清空；重做 1 步恢复 65 音并重新选中 `n1-0-5`（C4），
    校验仍 0 错 0 警，标题回到「尚未保存」。
  - 截图：`assets/android-omr-simultaneous-note-2026-12-16.png`（加同奏音后自动选中新音）、
    `assets/android-omr-simultaneous-note-saved-2026-12-16.png`（改成 E4 并保存）。

## 6. 限制

- 新音先复制锚点音高，不能直接选目标音高；需随后用半音/八度按钮调整。
  **2026-12-16 后续批已补「音名直选」**：选中音后可点 C–B 音名 + 升降直接改目标音高，
  见 [omr-pitch-direct.md](omr-pitch-direct.md)。
- 新音是独立事件，不进入原和弦的 `chord_id`，也不是 MusicXML `<chord/>` 成员；
  本仓校验通过，但未在其他 MusicXML 消费软件上验证同刻独立音的显示。
- 新音没有原图框，不在原图叠层上画框；只能通过右栏列表与选中标题查看。
- 新音不复制指法、延音、连音、力度与技法，也不自动创建这些信息。
- 未在 iPhone 窄屏走查；iPad 真机仍锁屏未点验；真实老扫描页上的逐音补全未逐页走查。
- 识别通道、MusicXML 导出器、契约与 `core/` 未改动。

## 7. 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
- `docs/handoff/assets/android-omr-simultaneous-note-2026-12-16.png`（新）
- `docs/handoff/assets/android-omr-simultaneous-note-saved-2026-12-16.png`（新）
