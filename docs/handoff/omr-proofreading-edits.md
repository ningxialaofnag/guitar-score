# 校对页逐音修正（音高 / 时值）

2026-12-15 · T-0507 P3 补全

## 背景

iOS P3 校对页落地时只能把 `SLUR_PITCH_SAME` 转成延音线、对其余问题「确认保留」。
真实页识别结果里存在音高错、时值错以及由此导致的小节长度不符
（`MEASURE_DURATION_MISMATCH`），没有逐音修正就只能确认错误或放弃这份结果。
本轮补上音高与时值的逐音编辑，把「识别 → 校验 → 修正 → 再校验 → 保存」接成闭环。

不在本轮：调号/连线的逐音编辑、小节增删与拆分、跨小节延音的批量修正
（拍号已由 [`omr-time-signature.md`](omr-time-signature.md) 补上，调号已由
[`omr-key-signature.md`](omr-key-signature.md) 补上）。

## 交互

- 点原图音符框或右侧音符列表选中一个音；下方出现编辑条。
- **音高**：`−8度 / −半音 / ＋半音 / ＋8度`。休止符与装饰音禁用；越界（MIDI 0..127）禁用。
- **时值**：`− / ＋` 在标准时值间切换（1/32 到全音符及附点，按谱面
  `ticks_per_quarter` 取整；不能整除的附点跳过）。休止符可改时值；装饰音固定 0，禁用。
- 每次修改立即用 `ScoreSemantics.validate` 重算问题、禁用/恢复保存按钮；任何修改都会
  清掉此前的 `savedScoreId`，避免界面显示「已保存」但实际已改。
- 选中音按页图像身份记住，修改导致的 `model` 替换不会把选中项重置。
- 列表与选中行同时显示**记谱音名**和**实音名**（吉他 8vb 谱号下二者差一个八度）。

## 规则

### 音高（`ProofreadingEdits.transposeNote`）

- 同时改 `pitch_midi`（实音）与 `step/alter/octave/pitch_name`（记谱拼写）。
- 由原事件自身的「记谱音高 − 实音」差保留谱号八度位移：书写值随实音同向平移。
  例如 8vb 谱号下书写 C4 / 实音 C3，升半音后为书写 C#4 / 实音 C#3。
- 升号/降号拼写按当前生效调号（`key_signatures` 五度圈）选择；本轮不改变调号。
  只换等音写法、不升降音高的「拼写」行已由 [omr-enharmonic-spelling.md](omr-enharmonic-spelling.md) 补上。
- **小节内临时记号归一化**：改写一个音后，用 `ScoreSemantics.resolveAccidentals`
  反复检查该小节，直到每个音的 `resolved_alter` 等于其书写 `alter`：
  - 没有记号但会被调号/前文带成别的 alter → 补显式记号（如 ♯、♮、♭）；
  - 记号已等于作用域原值 → 去掉，避免凭空制造 `ACCIDENTAL_REDUNDANT` 警告。
  只动目标小节，不改其他小节。这是对既有变音作用域口径的复用，不另写一套判定。
- 延音线不自动联动：若只改链条一端导致 `TIE_PITCH_MISMATCH`，校验会报错并阻断保存，
  由用户继续改另一端，或转为连线/确认保留。

### 时值（`ProofreadingEdits.setNoteDuration`）

- 目标和弦成员一起改（同一 `chord_id`、同一 onset 的所有音必须同时值）。
- 同声部后续事件按差值平移，保持原有相对节奏；若平移后会落到目标音之前则拒绝。
- 小节 `duration_ticks` 取各声部 `onset + duration` 最大值（与解析器口径一致），
  后续小节 `start_tick` 顺次重算。于是缩短过长音符后，小节长度可以回到拍号要求，
  `MEASURE_DURATION_MISMATCH` 随之消失；改长则报错并阻止保存。
- `duration_tick <= 0` 或装饰音拒绝；休止符允许。

## 测试与验证

`ProofreadingFlowTest` 新增 5 个测试（共 8 个）：

1. 8vb 下 C4→C#4：实音 48→49、书写仍高八度、显式 sharp、导出再导入一致；越界/休止/未知 id 拒绝。
2. 降号调写 Db4；时值候选含附点且按 tick 严格递增；相邻时值切换正确。
3. 首音 1/4→1/2：同声部后续 onset 平移、小节长度 1920→2400、报出
   `MEASURE_DURATION_MISMATCH`；改回 1/4 后长度回到 1920、错误清零；两小节场景下第二小节
   `start_tick` 顺延；导出再导入保留 onset/duration。
4. 和弦成员同改时值。
5. C♯→C（降半音）后，同小节后面的还原号变成多余记号并被移除，全部音 resolved alter 正确。

```bash
./gradlew :ios:app:jvmTest   # ProofreadingFlowTest 8/8
./gradlew jvmTest test :ios:app:compileKotlinIosArm64  # 132 个测试套件 979 测试全过，iOS 编译通过
./gradlew :android:androidApp:assembleDebug
```

### Pixel Tablet（Android 16 模拟器）实测

用随包外的清晰渲染页 `render-page-1.png` 识别：64 音、0 错，14437 ms。

| 操作 | 观察 |
|---|---|
| 选 `n1-0-1`（C4）→ 点「＋半音」 | 列表与选中行变为 C#4，选中不丢；校验仍 0 错 |
| 点「保存到曲库」 | 生成 `mx-a71a92a8b953b90104b55808698b868c.musicxml`；首音 `<step>C</step><alter>1</alter><octave>4</octave>` + `<accidental>sharp</accidental>` |
| 点「打开曲谱」 | 打开并渲染该曲，16 小节 2 行 |
| 时值 1/4 → 附点1/4 | 立刻出现 `MEASURE_DURATION_MISMATCH`（小节 0 长度 2160，4/4 要求 1920），保存按钮变为「待处理 1」且禁用 |
| 点「−」退回 1/4 | 错误清零、保存按钮恢复；音高 C#4 与选中项保留 |

> 历史记录：上表的「小节 0」是当时校验消息的 0 起始结构下标；消息编号已在
> [`omr-issue-measure-numbers.md`](omr-issue-measure-numbers.md) 统一为 1 起始（现在同一操作显示
> 「小节 1」），校验与编辑行为不变。截图 `android-omr-edit-duration-error.png` 也保留当时的文案。

![校对页逐音编辑](assets/android-omr-edit-note.png)
![时值改长触发小节长度校验](assets/android-omr-edit-duration-error.png)
![保存后打开曲谱](assets/android-omr-edit-open.png)

## 仍缺

- 连线、小节级增删/拆分没有界面；删音已由
  [`omr-delete-note.md`](omr-delete-note.md) 补上，缺音插入已由
  [`omr-insert-note.md`](omr-insert-note.md) 补上，拍号已由
  [`omr-time-signature.md`](omr-time-signature.md) 补上，调号已由
  [`omr-key-signature.md`](omr-key-signature.md) 补上。
- 撤销/重做已由 [`omr-undo.md`](omr-undo.md) 补上（当前页 32 步）；跨页/跨会话仍不保留。
- 跨小节延音的音高联动已由 [omr-tie-transpose.md](omr-tie-transpose.md) 补上
  （选任一音移调整条链一起改）；时值仍不自动联动。
- 真机与外部依赖项不变，见 `android-shell.md` / `omr-homr-plan.md`。
