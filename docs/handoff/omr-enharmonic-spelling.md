# 校对页等音拼写切换（T-0507）

> 2026-12-16 · A4 · 接在[校对页补同奏音](omr-simultaneous-note.md)之后。
> 只增加一种记谱拼写改写，不改识别、校验、保存格式与发声音高。

## 1. 为什么

校对页的「＋半音 / −半音」会按当前调号自动选择升号或降号写法。真实谱面里，
同一个发声音高有时必须写成另一种拼写：C 大调里需要 D♭4 而不是 C♯4，带重升号的音
要还原成自然音，或者 OMR 把 C♭4 读成了 B3。此前没有界面能只改拼写而不改音高。

本批给校对页增加「拼写」行：选中有升降号的音后，出现一个「改为 …」按钮，点击即可在
等音的两种常用写法间切换。自然音（C、D、E、F、G、A、B）不提供切换，避免把 C 改成 B♯。

## 2. 规则

- 只改 `step / alter / octave / pitch_name`，**不改 `pitch_midi`、时值、onset、声部、指法、
  连音线引用与力度**；`score_revision + 1`。
- 只有带升降号的音可切换；当前 `alter == 0` 的自然音、休止符、装饰音都返回 null。
  这避免给正确的自然音制造 B♯、C♭、E♯、F♭ 等罕见写法。
- 候选只取「自然音 + 单个升/降号」的常用拼写（`alter` 在 −1..1）；重升/重降音会先回到
  常用拼写（如 C𝄪4 → D4）。例如 C♯4 ↔ D♭4、E♯4 → F4、C♭4 → B3、B♯3 → C4。
  候选按音名字母序取第一个与当前不同的写法，所以同一按钮可反复点；
  极端重升/重降可能需要点两次才能到另一个升/降写法。
- **同一延音链整条一起改**：MusicXML 的 tie 两端必须使用同一拼写，不能让一端 C♯、
  另一端 D♭。链内每个音都必须与所选音有相同的书写音高和发声音高，否则拒绝。
- 改写后只对受影响小节调用既有 `normalizeAccidentals` 重算临时记号显示；
  其他小节不动。导出的 MusicXML 再导入保留新拼写。
- 不联动改调号、不改和弦其他成员、不重新求指法。

## 3. 交互

- 选中一个带升降号的音后，编辑条音高行下方出现「拼写」行：
  按钮文字是「改为 D♭4」之类的目标写法；说明文字提示「只改记谱拼写，不改变发声音高；
  同一延音链一起改」。
- 选中自然音或休止符时按钮显示「等音改写」并置灰，说明「自然音与休止符没有可切换的
  常用等音写法」。
- 点击走既有 `withEditedScore`：进入撤销/重做历史、清除已保存标记、重算校验。

## 4. 实现

- `ProofreadingEdits.enharmonicSpelling(score, noteId): NoteSpelling?`：返回所选音的
  另一个常用拼写；自然音/休止符/装饰音/未知 id 返回 null。
- `ProofreadingEdits.toggleNoteSpelling(score, noteId): Score?`：校验延音链一致性，
  整链改写，调用 `normalizeAccidentals`，返回新乐谱或 null。
- 新增 `NoteSpelling(step, alter, octave, name)` 数据类，供界面显示目标写法。
- `ProofreadingScreen.NoteEditControls` 新增「拼写」行；`App.kt` 的
  `onToggleNoteSpelling` 把结果交给 `withEditedScore`。
- 无 ADR：沿用既有音高拼写与临时记号归一化口径，只在同一实音内换写法，不构成技术分叉。

## 5. 验证

- `ProofreadingFlowTest` 61 → 64，新增 3 例：
  - C♯4 ↔ D♭4：发声音高始终 49、拼写/临时记号正确、按钮可往返、导出再导入保留 D♭4，
    休止符与未知 id 拒绝，自然音不提供切换；
  - C♭4 → B3：跨八度回到自然音，发声音高 47 不变、C 大调下不写多余临时记号；
  - C♯4 延音链跨两小节：改写其中一端后另一端同步变 D♭4，导出再导入 tie 仍为
    start/stop，链内两个音拼写一致。
- `:ios:app:jvmTest` **238 → 241**；全仓 `jvmTest` 1533 项、0 失败；三工具模块 35 项
  与 `:contracts:jvmTest` 任务通过。
- `:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 编译通过。
- Android Pixel Tablet API 36 模拟器（`sdk_gphone64_arm64`，2560×1600，
  `n24-app-p01.png`，新装 debug 包）真实点击：
  - 识别 64 音 / 0 错 / 0 警；选 `n1-0-1`（C4），「等音改写」按钮置灰；
  - 点「＋半音」→ 选中行「记谱 C#4 · 实音 C#3」，拼写行出现「改为 Db4」；
  - 点「改为 Db4」→「记谱 Db4 · 实音 C#3」，谱面仍 64 音、校验 0 错 0 警；
  - 保存 `mx-cd91957e7a20891a60383eb86ce38526`：15055 字节、16 小节；
    取回首音 `<step>D</step><alter>-1</alter><octave>4</octave>`；
    `score-lint check`：16 小节 / 64 事件（发声 64）/ 0 问题；
  - 撤销回到「记谱 C#4」、重做回到「记谱 Db4」，均 0 错 0 警。
  - 截图：`assets/android-omr-spelling-sharp-2026-12-16.png`（改平前选中 C#4）、
    `assets/android-omr-spelling-flat-2026-12-16.png`（已改成 D♭4）、
    `assets/android-omr-spelling-saved-2026-12-16.png`（保存后）。

## 6. 限制

- 自然音不提供等音写法（不能把 C4 改成 B♯3）；重升降号音需要点两次才能到另一个
  升/降写法。
- 一次只能改一个音或一条延音链；不改和弦其他成员，也不联动改调号或指法。
- 只在本仓解析器、校验器与 `score-lint` 验证；未在其他 MusicXML 消费软件核对两种
  写法下的显示与回放。
- 本轮没有重跑 iOS 模拟器/真机点验（iPad 真机仍锁屏），只做 iOS arm64 编译与
  commonTest；手机窄屏布局未走查。
  iPad 真机点验与真实老扫描逐页走查仍未完成。
