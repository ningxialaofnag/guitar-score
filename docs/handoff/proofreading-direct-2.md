# 校对页直接操作第二轮：5 项定稿 + 自动修复可见（T-0507 第 49 批）

> 2026-12-16 · A4/A6 · 承接 [proofreading-direct.md](proofreading-direct.md)（第 48 批）
> 模拟器实拍：
> [ios-proofreading-direct2-repair-banner-2026-12-16.png](assets/ios-proofreading-direct2-repair-banner-2026-12-16.png)、
> [ios-proofreading-direct2-measure-markers-2026-12-16.png](assets/ios-proofreading-direct2-measure-markers-2026-12-16.png)

本批按用户 2026-12-16 的第二轮 5 条决定改，并补上「上一轮自动修复（删幽灵声部、三连音重排）
在校对页标出已自动修复，可查看、可撤销、可关」。**看谱/演奏模式的竖屏默认没有改。**

## 1. 时值标签只在选中/点到的音上

- 删掉第 48 批「初始自动聚焦第一个有音高音（或第一处错误）」的 `LaunchedEffect`。
- 打开校对页后默认没有任何音符被选中：原谱标「整页」，谱面没有时值标签；只有点音符、
  点指法、上一处/下一处把焦点落到某个音时，才显示该音的时值并在上方给出可点的标签。
- 侧栏/原图焦点仍随上一处/下一处与点击音符走。

## 2. 位置拖动吸附基础网格

`ProofreadingEdits` 新增：

- `onsetSnapGrid(score, measureIndex)`：
  - 普通小节 = 十六分音符 `ticks_per_quarter / 4`；
  - 小节内只要存在 3:2 三连音事件（按 `durationEditState(...).triplet` 判定，含休止），
    取这些事件时值的最小值作为三连音网格（3/4 的九个三连音八分 = 160 tick）。
- `snapOnsetToGrid(score, measureIndex, rawTick, maxOnsetTick)`：四舍五入到网格并夹在
  `[0, 小节长度 − 本音时值]`。
- 左右拖动不再按整拍吸附；浮层仍显示第 N 拍，竖线显示吸附后的位置。
- **跨小节移动第一版不做**（仍只在小节内）。

## 3. 拖音高只重解本簇 + 相邻簇，锁定指法不动

### 3.1 改动类型判定（`classifyDirectEdit`）

把 `Score` 做结构投影（去掉音高/拼写/临时记号与全部指法字段）比较：

- 结构相同且只有 `pitch_midi` 改变 → `PitchOnly(noteIds)` → 局部重解；
- 结构相同、没有 `pitch_midi` 改变（只改指法/拼写）→ `FingerOnly` → 复用原求解结果，
  只重新合入人工字段（**不重解**）；
- 其余（时值/位置/拍号/调号/小节结构……）→ `Structural` → 整曲求解。

### 3.2 局部重解（`reSolvePitchClusters`）

- 事件簇与求解器同口径：同一 `onset_tick` 的发声事件；休止与纯延音终点不产生手型。
- 目标 = 被拖音所在簇 + 前后各一个簇；其余簇全部临时写入 `locked_note_ids`，
  引擎窗口（dirty 小节 ±2）内也不会重排远处指法。
- 被拖音在 `shiftDiatonic` 里解除人工锁、清空弦/品/左手并保留右手 p/i/m/a；
  目标簇内其它人工指法在求解器原始结果中允许随新音高重解，但显示时
  `withManualFingering` 仍以事件人工字段覆盖，用户看到的锁定值不变。
- 目标簇之外的锁定指法逐字段保留（临时锁冻结）。
- 局部重解返回的 `locked_note_ids` 去掉临时锁；未合入人工显示的原始结果存到
  `DirectRender.solverFingering`，供下一次复用。
- 失败（无候选/目标簇找不到/引擎异常）回退整曲求解，不把页面打崩。
- 半音/等音拼写（`pitch_midi` 不变）按 `FingerOnly` 处理，不触发重解。

## 4. 六线谱品位数字可点开改：弦、品、①②③④、pima

- `DirectRender` 保存实际用于排版的指法结果 `fingering`（人工字段已合入）。
- 指法弹层新增「弦」1..6 与「品」0..19（横向滚动）两行，共四行：
  弦 / 品 / 左手 ①②③④ / 右手 p i m a。
- 当前值取 `directAssignmentsByNote(render.fingering)`；任意一项改动都把**当前四项**
  一起传给既有 `applyManualFingering`，避免改弦时把其它通道清空。
- `fingering_source == USER` 且弦品都有值时，显示四通道全部以事件为准（人工指法=锁定）；
  只有左右手、弦品为空的旧数据仍按旧口径「弦品取求解器、左右手取事件」。
- 品位 0（空弦）时左手 ①②③④ 置灰并提示「空弦没有左手手指」。
- 仍不校验「弦/品是否与音高一致」；只做人工覆盖（既有 `applyManualFingering` 口径）。

## 5. 小节级错误只标小节线/小节首；点它给「时值不足/超出」选项

- 红色整小节方框删除；改为在错误小节的**首小节线**画红色竖线 + 顶端红点 + 短横标记，
  不再把整小节或每个音涂红。
- 点击红线附近（`measureErrorHit`，按竖线左右 `0.75 × 触摸半径`）打开弹层：
  - 标题 `小节 N · 时值不足` / `时值超出`（也可显示「小节错误」）；
  - 当前 tick 与拍号要求 tick；
  - 时值不足时「补休止符到拍号」：`fillMeasureGapWithRest` 在内容结束处补一条能记成
    单个标准/附点/三连音时值的休止符，把小节长度改成拍号名义长度并重算后续 `start_tick`；
    缺口不能写成单个时值时按钮禁用并说明（可改用「改拍号」或逐音调整）；
  - 两行都给出当前拍号可选项（10 个预设），应用后自动重算校验；
  - 时值超出目前只提供改拍号，没有自动删除多出的音。
- 弹层会清除当前选中的音（不显示时值标签）；关闭弹层/点其它音会关闭它。
- **只有 `MEASURE_DURATION_MISMATCH` 这种 measure 级 spot 会标红线**；其它无 note 的
  measure 级错误也会用同一入口打开（标题显示「小节错误」）。

## 6. 自动修复：已自动修复 · 可查看 / 可撤销 / 可关

### 6.1 核心（`core/omr`）

- 新增 `HomrAutoRepairKind` / `HomrAutoRepairItem` / `HomrAutoRepairOptions`：
  - `GHOST_VOICE`：删除幽灵声部（voice、noteCount）；
  - `TRIPLET_REARRANGE`：三连音重排（voice、noteCount、unit）。
  - `deleteGhostVoices` / `rearrangeTriplets` 默认均为 true，与第 47 批 XML 输出逐字节一致。
- `repairTripletMisreads` 支持 partIndex/options/report；`HOMR_XML_PASSES` 改为带
  `HomrPassContext` 的 pass；`HomrMusicXmlDocument.autoRepairs` 返回修复记录。
- `HomrPipeline` 在发生修复时再生成一份**关闭自动修复**的 MusicXML，并随结果返回：
  - `HomrRecognitionResult.autoRepairs`
  - `musicXmlBeforeAutoRepair`
  - `generatedNotesBeforeAutoRepair`
- 没有修复时不重复生成原始 XML。

### 6.2 App

- `HomrOmrAdapter` 可接收替代 XML 与配套 `generatedNotes`（默认仍用修复后的）。
- `ProofreadingModel` 增加 `autoRepair: OmrAutoRepairInfo?`（记录 + 当前是否 applied +
  另一版本 proof）；`toggleAutoRepair()` 在修复前/后两份校对页之间互换并互换备选。
- `OmrUiState.Ready.toggleAutoRepair()`：**只有撤销/重做栈都为空时才允许切换**，避免把
  用户已有编辑静默丢掉；切换后清 `savedScoreId/saveError`。
- 校对页顶部出现横幅：`已自动修复 N 处`（撤销后为「已撤销自动修复」）：
  - `查看` 展开清单：`第 N 小节 · 删除幽灵声部 voice X…` 等；
  - `撤销` / `恢复自动修复` 切换两版；有手动修改时按钮置灰并说明原因；
  - `关闭` 只隐藏这条横幅（本页），不改乐谱，也没有全局「以后都不自动修复」开关。
- 原始识别页用原始 XML 的 bbox 映射；手写指法候选仍来自当前识别结果（幽灵删除后
  候选 note_id 可能对不上原始页，仅作候选，见限制）。

## 7. 验证

- 新增/加强测试：
  - `ProofreadingDirectEditsTest` 17 例（+4）：十六分/三连音吸附；人工弦/品/四通道覆盖
    `DirectRender.fingering`；拖音高只局部重解且保留邻/远簇锁定指法；第二个小节补休止。
  - `HomrTripletRepairTest`：修复报告内容（kind/part/measure/count）；关闭选项不改 XML。
- `:ios:app:jvmTest` **281→285**；`:core:omr:jvmTest` **264→265**；
  全仓 `jvmTest` **1584 项，0 失败**（本轮合并后清点）。
- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 编译通过。
- iPad Pro 13 模拟器 debug `--omr-demo`：
  - `doc15-p0003`：顶部「已自动修复 16 处」（查看/撤销/关闭）；初始「整页」无时值标签；
    六线谱品位/指法完整；截图 `ios-proofreading-direct2-repair-banner-2026-12-16.png`。
  - `doc15-p0011`：2 处时值错改为红色小节首竖线（两条），无整小节方框、无默认时值标签；
    保存按钮「待处理 2」置灰；截图 `ios-proofreading-direct2-measure-markers-2026-12-16.png`。
- G0：5 个代码提交（A4 ×3、A6 ×1、A4 ×1）逐笔通过；本批未再出现改动规模超限。

## 8. 限制与未验

- **手势仍未真机点击验证**：模拟器只能启动/渲染/截图，拖、点弹层、弦品按钮、自动修复
  横幅的查看/撤销/关闭都未自动点击；需用户在 iPad 上试。
- 自动修复的撤销/恢复只在**尚无手动修改**时可用（有修改后置灰）；`关闭` 只隐藏横幅，
  不是持久关闭自动修复功能（如需要可另加开关）。没有点击清单项跳转小节。
- 局部重解按「事件簇」= 同 onset 发声组；目标簇内的锁定音在求解器原始结果中可能被重解、
  显示值仍以人工字段为准；重复谱跨多遍的同一 note_id 可能让「相邻簇」范围扩大。
- 位置拖动吸三连音格取该小节内最小三连音事件时值；混合三连音/十六分的小节只按其中一种
  网格吸附。跨小节移动不做。
- 弦/品编辑不校验音高与指法匹配（沿用旧口径）；空弦禁用左手选择。
- 「时值超出」没有自动删音；补休止只在缺口是单个可记时值时提供；不处理多声部各自缺口。
- 自动修复后切到原始识别页时，手写指法候选的 note_id 映射可能偏；候选仍只是候选。
- 看谱/演奏模式的竖屏默认未改动，也未在本批重新走查。
