# 校对页音名直选（T-0507）

> 2026-12-16 · A4 · 接在[补同奏音](omr-simultaneous-note.md)之后。
> 只给校对页加一种**改音高**的方式；识别、校验、保存与导出格式都不变。

## 1. 为什么

校对页的音高原先只能「−8度 / −半音 / ＋半音 / ＋8度」逐级改。真实老扫描的错音也常跨几个
音级（审计里 C010 第 1 小节把 C4 读成 D4、C141 第 7 小节把 G3 读成 F3），补同奏音 / 补缺音
之后也要把新音改成目标音高，只能点半音；[同奏音](omr-simultaneous-note.md) §6 也把它记为
「新音先复制锚点音高，不能直接选目标音高」。

本批新增**音名直选**：选中普通发声音符后，点一行里的 C–B 七个音名之一，保持当前书写
八度，把这个音改成同名音；再点「还原 / 升♯ / 降♭」设升降号。八度仍用现成的 ±8度。

## 2. 规则（`ProofreadingEdits.setNotePitch(score, noteId, step, alter)`）

- **保留谱号八度位移**：吉他 8vb 谱表上书写 C4 实音 C3，点 G 得到书写 G4、实音 G3。
  只改 `pitch_midi` 与 `step/alter/octave/pitch_name`，不动时值、onset、声部、谱表、
  指法、力度、技法、连音线、延音状态；`score_revision + 1`。
- **八度保持当前书写八度**：点 D 不会把 B4 改成 D5 或 D3，就是当前八度的 D；要换八度再点
  「±8度」。目标书写 MIDI 必须在 0..127，否则返回 `null`（例如把高八度的 C 写成 B 超出范围）。
- **升降号**：`alter` 只接受 −2..2；点音名先落到自然音（`alter = 0`），「升♯ / 降♭ / 还原」
  在**当前音名**上设 +1 / −1 / 0。原本有重升 / 重降的音，点同名音先变自然音。
- **延音链**：与 `transposeNote` 同一口径——链内每个成员都完整（非休止、非装饰音、有
  `pitch_midi/step/octave`）时，整条链一起改到同一个目标音高与拼写；链里有不完整事件时
  只改所选音，避免把无法发声的事件写成音高。随后对受影响小节调用 `normalizeAccidentals`
  重算临时记号显示，导出再导入得到同一 alter。
- **原样返回**：目标与现状完全相同（音高、拼写、八度都相同）时返回原乐谱，不升修订号、
  不进撤销栈。
- **拒绝**：休止符、装饰音、缺 `pitch_midi` / 拼写 / 八度、未知 `noteId`、`alter` 超出
  −2..2、目标超出 0..127 都返回 `null`。
- **界面**：音高行下方新增「音名」行（C✓ 标示当前音名）与「升降」行（还原 / 升♯ / 降♭
  当前带 ✓），并显示提示「点音名改成同名音（八度不变），再点升降；八度用上方 ±8度」；
  休止符 / 装饰音 / 缺拼写时置灰并说明原因。所有点击都走 `withEditedScore`，与既有编辑
  共用撤销/重做、未保存标记与校验重算。

## 3. 实现

- `OmrProofreading.kt`：新增 `ProofreadingEdits.setNotePitch`；抽出
  `naturalPitchClass(step)` 并让既有 `writtenMidiOf` 复用（行为不变）。
- `ProofreadingScreen.kt`：`ProofreadingScreen` / `ReadyPanel` 透传 `onSetNotePitch`；
  `NoteEditControls` 新增「音名」「升降」两行与当前拼写提示。
- `App.kt`：`onSetNotePitch` 调用 `ProofreadingEdits.setNotePitch` 后交给
  `OmrUiState.Ready.withEditedScore`。

## 4. 验证

- `ProofreadingFlowTest` 新增 2 例（75 → 77）：
  - `directPitchSelectionKeepsOctaveAnd8vbAndRoundTrips`：8vb 页上 C4 点 G → G4（书写 67、
    实音 55，八度位移仍 12 半音）；G4 点 B → B4；点「降♭」→ B♭4（实音 58、显式降号）；
    重复设置同一目标返回原乐谱且不升修订号；导出再导入仍是 B♭4 / 58 / alter −1；休止符、
    未知 id、alter=3、以及八度 9 时点 B（书写 B9=131 超出 0..127）都被拒绝。
  - `directPitchSelectionMovesWholeTieChainAndLeavesOtherNotesAlone`：跨两小节的四音延音链
    从链尾选 D♯4，四个成员全部变成 D♯4（书写 63、实音 51），tie 组与 start/stop 保留、
    校验无错误、导出再导入仍是四个带 tie 的 D♯4；未连延音线的同音高音不受影响。
- `:ios:app:jvmTest` **260 → 262**；全仓 `jvmTest` **1554 → 1556**，0 失败
  （core/audio 111、core/fingering 303、core/layout 269、core/musicxml 84、core/omr 260、
  core/righthand 39、core/semantic 84、core/theory 32、ui 102、ios/app 262）。
- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 编译通过。
- Android Pixel Tablet API 36 模拟器（`sdk_gphone64_arm64`，2560×1600）真实点击：
  - 「识别导入 → 文件」选 `n24-app-p01.png`：页面质量检查无警告 → 识别完成 64 音 /
    0 错 / 0 警 / 9533 ms；右栏选 `n1-0-1`（记谱 C4 · 实音 C3）出现「音名」与「升降」行。
  - 点 G → 记谱 G4 · 实音 G3、G✓、标题「尚未保存」；点 D → D4；点「升♯」→ D♯4
    （实音 D♯3、升♯✓、拼写行显示「改为 E♭4」）；点「降♭」→ D♭4（实音 C♯3、拼写行
    「改为 C♯4」）；点「还原」→ D4；再点「升♯」→ D♯4；点 C → C4；点「＋8度」→ C5
    （实音 C4）。全程校验 0 错。
  - 撤销两步从 C5 回到 D♯4（重做可用）；重做一步回 C4；再撤销回 D♯4 后保存，页面显示
    「已保存到曲库：mx-cd91957e7a20891a60383eb86ce38526」，仍 0 错。
  - 取回 MusicXML：**15055 字节 / 16 小节 / 64 音**，第 1 小节第 1 音 `step=D`、`alter=1`、
    `octave=4`、`accidental=sharp`；`score-lint check` 报 16 小节 / 64 事件（发声 64）/
    **0 问题**。
  - 截图：`assets/android-omr-pitch-direct-dsharp-2026-12-16.png`（D♯4 选中）、
    `assets/android-omr-pitch-direct-c5-2026-12-16.png`（点 C 后 ＋8度 = C5）、
    `assets/android-omr-pitch-direct-saved-2026-12-16.png`（保存后）。

## 5. 限制

- 音名的八度固定为当前书写八度，跨八度要再点 ±8度一次；没有八度按钮行或文本输入。
- 只改所选音（或它完整的延音链）；不联动同和弦其他成员，不改指法（弦品 / 指号保持原样，
  不做音高与弦品的相容性校验或重解），也不清力度 / 技法。
- 升降只提供 −1 / 0 / +1 三档；原有重升 / 重降只能先点同名音回到自然音再设单升降，没有
  重升 / 重降按钮。
- 不重绘原图，也不在视觉上重排；校对页本来就只改数据（原图框仍对应识别时的位置）。
- 只在 Android 模拟器点验；iPad 真机仍锁屏未点验，iOS 模拟器未做自动化点击，手机窄屏
  未走查；真实老扫描 10 页未逐页走界面；「真实老扫描 8 个多出音」的界面核对仍待外部队列。
- 未做 MIDI 范围之外的音乐合理性校验（例如超出吉他音域）。
- **2026-12-16 后续批已补「校对页试听」**：改完音高可在右栏点「试听」，用看谱页同一音源
  按当前校正后的谱合成播放，见 [omr-proofreading-playback.md](omr-proofreading-playback.md)。
