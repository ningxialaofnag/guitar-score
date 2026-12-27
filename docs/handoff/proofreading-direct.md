# 校对页直接操作重做（T-0507 第 48 批）

> 第二轮 5 条定稿与自动修复可见见 [proofreading-direct-2.md](proofreading-direct-2.md)（第 49 批）。

> 2026-12-16 · A4/A6 · ios/app commonMain（iPad / Android 共用）
> 静态原型：[proofreading-redesign-v1-main.png](assets/proofreading-redesign-v1-main.png)、
> [proofreading-redesign-v1-interactions.png](assets/proofreading-redesign-v1-interactions.png)；
> 模拟器实拍：[ios-proofreading-direct-clean-2026-12-16.png](assets/ios-proofreading-direct-clean-2026-12-16.png)、
> [ios-proofreading-direct-error-2026-12-16.png](assets/ios-proofreading-direct-error-2026-12-16.png)

## 1. 为什么重做

旧校对页把识别结果拆成右侧一堆面板：音符清单（`n1-0-1 E5…`）、符头/弦号/左手/右手候选、
调号与拍号候选表、置信度数字、小节导航、连音线/延音线按钮、试听、删除/拆分/合并……。
目标用户只有作者本人，这些调试信息既看不懂也占空间。按 2026-12-16 的设计要求改成
**在谱面上直接拖/点**，右侧只留一行错误导航；旧面板与候选表全部移除。

## 2. 新界面

```
[原谱（可收起）]   [识别谱：五线谱 + 六线谱，主视图]        [错 N 处 · 上一处 / 下一处]
```

- **主视图**（`ProofreadingDirectScreen.kt`）：把 `model.score` 走产品同一条渲染链：
  `ScoreSemantics.expand → FingeringSolverImpl → ScoreLayoutEngine(LayoutRules.PAGE,
  AnnotationLevel.FULL) → ScoreRenderer`。每个编辑改 `score_revision` 后由后台线程重建；
  重建期间保留旧排版，红标立即跟随校验。
- **六线谱指法来源**：先按每页 400 ms 预算预演页数，再以 `2000 ms × 页数` 求指法
  （400 ms 在 `doc15-p0003` 两遍展开 300 个线性事件上会抛 BudgetExceeded）；求解结果
  按 `note_id` 合入用户写进事件的左手/右手（弦号、品位始终用求解器的）。求解失败时
  退化为空指法（只画弦线、无品位数字），不会阻塞校对。
- **红色是唯一错误提示**：
  - `IssueSeverity.ERROR` 且 `note_id` 在谱内：该音的符头（红色椭圆环 + 淡红填充）、
    六线谱品位数字与左右手指法字形（红色圆角框）标红；
  - 只有 `measure_index`：用**红色圆角框框住整个小节**，不再逐音涂红（否则一个时值错的
    小节会满屏红圈，实测 p11 的两处时值错很吵）；
  - 当前「上一处/下一处」指向的错处边框加粗。警告/提示不再显示，旧置信度/候选数全部删除。
- **侧栏一行**：`错 N 处 · 上一处 / 下一处`。N = 去重后的错处（音符级按 note 合并、
  小节级按 measure 合并）；点了选该处锚点音符、滚到谱面、原图定位。保存仍要求
  0 条 ERROR（顶部「保存到曲库（待处理 N）」），N 为校验错误数。
- **自动校验**：所有编辑走既有 `OmrUiState.Ready.withEditedScore`（重新跑
  `ScoreSemantics.validate`），改对了红标自己消失；没有「校验」按钮。
- **顶部**：撤销/重做（↶/↷，栈空置灰）、多页时上一页/下一页、返回曲库、保存/打开曲谱。

## 3. 手势与语义

| 手势 | 行为 | 编辑函数 |
|---|---|---|
| 按住音符上下拖 | 每过半个线距（`LayoutRules.PAGE.space_px / 2`）移动一个自然音级；拖动中音符上方实时显示音名，松手写入 | `ProofreadingEdits.diatonicTarget` / `shiftDiatonic` |
| 轻点音符（没有拖动） | 弹出时值选项，当前时值高亮；选完即改 | `ProofreadingEdits.durationBaseChoices` / `dottedDuration` / `tripletDurationOf` + 既有 `setNoteDuration` |
| 按住音符左右拖 | 吸附到拍点；显示「第 N 拍」浮层与竖直参考线，松手改 onset | `ProofreadingEdits.moveNoteOnset` |
| 六线谱上点品位/左手指/右手字 | 弹出 `①②③④` 与 `p i m a`；当前值高亮；选完保留弦号/品位 | 既有 `applyManualFingering`（只写左右手，弦/品传回原值） |
| 点谱首（或小节中途）的调号/拍号字形 | 就地弹出 15 个调号 / 10 个拍号；选完自动重算校验 | 既有 `setKeySignature` / `setTimeSignature` |
| 点在弹层外 | 关闭弹层；弹层打开时有透明遮罩挡住底层谱面 | — |

### 3.1 音高

- 目标音名按自然音级循环（C D E F G A B），跨 B/C 自动改变八度。
- 目标升降号取**目标小节生效调号**在该音名上的默认变化，不继承原音临时升降号：
  C 大调的 C♯4 向上拖一格得 D4；G 大调的 E4 向上拖一格得 F♯4。
- 延音链整条一起改（与 `setNotePitch` 同口径）；音高变化后清空该音 `string_id/fret`
  （旧弦品对新音无效，下一步由求解器重新给），保留左右手字段；受影响小节重算临时记号。
- 目标超出 MIDI 0..127 时拖动自动回退到最近合法步数。

### 3.2 时值

- 弹层底值：全音符 / 二分 / 四分 / 八分 / 十六分；`附点` 与 `三连音` 是当前底值上的
  切换按钮（再点一次还原）。当前时值由 `durationEditState` 反推底值 + 修饰。
- 选中音上方显示当前时值标签（如「四分」「附点四分」「三连音八分」），点它也能打开弹层。
- 应用仍是既有 `setNoteDuration` 语义：和弦同步、同声部后续事件按时值差顺延、
  小节长度取内容结束并顺延后续小节起点。缩短音符可能让小节长度小于拍号要求并产生
  新的 MEASURE_DURATION_MISMATCH 红标——这是旧链路的既有语义，本批不改。

### 3.3 位置

- 目标 onset = 原 onset + 逻辑像素位移 /（小节内容宽度 / 小节 `duration_ticks`），
  四舍五入到最近拍点，夹在 `[0, 小节长度 − 本音时值]`。
- 拍点间隔：6/8、9/8、12/8 等以八分为分母且拍数能被 3 整除的复拍子取附点四分音符；
  其余取 `ticks_per_quarter × 4 / beat_type`（3/4、4/4 为四分音符，2/2 为二分，3/8 为八分）。
- 同一和弦（同 `chord_id`、同起点）整体移动；只移动所选事件组，不移动同声部其它音，
  也不改小节长度；重叠/溢出交给校验标红。装饰音不移动。

### 3.4 指法

- 六线谱点一下（品位数字、左手指圈、右手 pima 均可）弹出面板；左手 `①②③④`、右手
  `p i m a`，选中项高亮。
- 选完通过 `applyManualFingering` 写回该音（`fingering_source = USER`），弦号/品位
  传当前事件值，不会被清空；五线谱上不标指法（`AnnotationLevel.FULL` 的指法字形都在
  六线谱区）。显示时再把事件里的人工左右手合进求解器结果。

### 3.5 调号 / 拍号

- 可点的是布局已画出的 `key_signature` / `time_signature` 字形；行首与行中小节中途变化
  都支持。拍号只在曲首与变化处出现（现代制谱惯例），没有画出的位置无字形可点。
- 字形到小节的映射：在该 system 内数 x 在字形左侧的小节线个数（行首为 0），
  `measure = measure_span.from + 个数`。
- 选完调用既有 `setKeySignature` / `setTimeSignature`；调号重读受影响区间的音高，
  拍号只改声明（校验随之变化）。

## 4. 原谱面板

- 左侧（窄屏为上方）白色卡片，可点「收起 ›」切出；收起后主视图左侧出现「原谱 ›」可再打开。
- 宽屏按高度铺满 + 横向滚动，窄屏按宽度铺满 + 纵向滚动，保证页面可读；焦点音对应的
  `recognized_notes.bbox` 画琥珀色框，并自动滚到视野中间。焦点音是插入音（无 bbox）时，
  用焦点小节内所有识别框的并集。
- 面板标题旁显示「已定位 · 第 N 小节」；没有焦点时显示「整页」。
- 点识别谱上的音符/六线谱指法（即设置焦点）触发原图定位；「上一处/下一处」和起始默认
  焦点同样触发。

## 5. 删除与保留

- `ProofreadingScreen.kt` 从 2524 行删到 480 行：删掉 `ReadyPanel`、`MeasureNavigator`、
  `KeySignatureEditor`、`TimeSignatureEditor`、`SlurControls`、`TieControls`、
  `NoteEditControls`、`ProofreadingPlaybackRow`、`ManualFingeringControls`、`IssueCard`、
  `PageOverlay`、`SmallButton`。识别前检查/运行中/失败面板与离开确认保留。
- 旧面板里的音符增删、小节增删/拆分/合并、首音/整小节休止、休止换音/音换休止、
  同奏音、等音拼写、连音线/延音线增删与类型、试听等**界面入口不再存在**；对应的纯函数
  `ProofreadingEdits.*` 与 `ProofreadingFlowTest` 仍保留，后续要用可改回手势入口。
- 新界面没有音符清单、符头候选、候选调号表、候选拍号表、分母行、置信度数字。

## 6. 布局

- `BoxWithConstraints`：宽 ≥ 700.dp 用「原谱 | 识别谱 | 错处一行」三栏；
  窄屏用上下布局（错处一行置顶、原谱在上、识别谱占余下高度）。
- 识别谱按宽度铺满并纵向滚动；谱面高度 = 宽度 × 原页面宽高比。焦点切换时（上一处/
  下一处或默认焦点）把焦点音滚到视野中间；点音符本身不滚动。

## 7. 验证

- 新增 `ios/app/src/commonTest/.../ProofreadingDirectEditsTest.kt` 13 例：
  自然音级上下拖、调号默认升降（G 大调 E→F♯）、C♯ 上拖变 D、跨八度 B4→C5、
  休止不可移调、`diatonicTarget` 发声音高、左右拖只动该音且小节长度不变、
  和弦组整体移动、越界/负值拒绝、时值状态拆分与附点/三连音切换标签、
  `buildDirectRender` 真实五线谱+六线谱+调号/拍号字形、带反复乐谱只印一遍且指法不丢。
- `:ios:app:jvmTest` **268 → 281**、全仓 `jvmTest` **1579** 全绿；
  `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 编译通过。
- iPad Pro 13 模拟器 debug，`--omr-demo`（工程模拟器无触摸注入，只验证启动/识别/渲染）：
  - `doc15-p0003`（修复后的 0 错页）：150 音；六线谱品位数字/圈号/pima 正常出现
    （400 ms 预算曾失败，已提高）；默认聚焦第 1 小节首音并显示「三连音八分」时值标签，
    原图自动定位到对应音符；截图 `ios-proofreading-direct-clean-2026-12-16.png`。
  - `doc15-p0011`（2 处时值错）：侧栏「错 2 处」，两小节红色圆角框（当前错处加粗），
    原图定位到第 6 小节；保存按钮显示「待处理 2」并置灰；
    截图 `ios-proofreading-direct-error-2026-12-16.png`。
- **G0**：代码提交 `76fa23a` 除「改动规模（8 文件 / 4433 行，超 800 行阈值）」外其余通过——
  本批是整页校对 UI 重写 + 删除旧面板，单提交天然很大（`ProofreadingDirectScreen.kt`
  1749 行、`ProofreadingScreen.kt` 删 2089 行）；文档/证据提交 `213c717` 以 A0 通过
  （`VISUAL_SKIP=1`）。后续新增改动已按文件/角色拆开提交。
- 许可/外部（用户 2026-12-16 决定）：About 页给 homr 仓库与 AGPL-3.0 全文加了可点链接
  与「homr 许可原文」卡；`ios/stage_resources.sh` 与 Android `SyncAndroidAssets` 把
  `LICENSE-HOMR.md`、`LICENSE-AGPL-3.0.txt` 随包放 `Licenses/`；README、许可核查、
  外部验收单删去「法务确认待外部」；T-0601 从 blocked 改 doing（Android/HarmonyOS 真机
  不再作为阻塞）。

## 8. 还没验证 / 已知限制

- **手势未在真机/模拟器点击验证**：`simctl` 不能注入触摸，拖/点交互只由纯函数单测与编译
  保证；需用户在 iPad 上逐项试一次，特别是手势阈值、拍点吸附手感、弹层位置。
- **调号只能点已画出的字形**：C 大调没有调号字形，无法从空白处加调号；拍号只能在画了
  符号的位置（曲首/变化处）点，无法修改没有画符号的小节。
- 位置拖动仅同小节内的音符/休止/和弦，跨小节移动未做；拍点网格按拍号估算（不含附点/
  自定义分组）；横向拖动使用小节内容宽度比例换算，非严格排版坐标反推。
- 时值沿用 `setNoteDuration` 的顺延语义，可能引入/消除小节长度错；没有独立改小节长度
  或插入休止的入口（旧面板入口已移除）。
- 六线谱求解失败时无提示，只显示为空弦线；求解预算 2000 ms × 页数是为真实扫描页的
  反复展开临时提高，长曲可能等待较久；每次编辑都会重新求解与重排（旧排版保留到新排版
  就绪，底部显示「正在更新谱面…」）。
- 音符增删、小节增删/拆分/合并、延音/连音编辑、试听等旧功能在新界面没有入口；纯函数
  与测试仍在，若还要这些能力需另设计手势入口（例如长按菜单）。
- 只用 iPad 竖屏模拟器实拍；横屏/iPhone 窄屏未目视走查（响应式布局只经过编译与逻辑推演）。
- 默认初始聚焦：有错误时聚焦第一处错误锚点，无错误时聚焦第一个有音高音符；改对错误后
  焦点不会自动跳到下一处，需要点「下一处」。
- 屏幕缩放/分数密度不同的设备未测；谱面页内部留白较多（沿用 1032×1376 整页版式）。
