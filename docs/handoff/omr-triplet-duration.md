# 校对页三连音时值（T-0507）

> 2026-12-16 · A4 · 接在[从选中音试听](omr-proofreading-playback.md)之后。
> 给校对页加 3:2 三连音时值选项，并查清真实扫描页三连音被读错的原因；
> 识别、校验、保存与导出契约都不变。

## 1. 为什么

真实吉他扫描页（`dist/t0507-truth` 预选三页）的 OMR 草稿各有 2 处
`MEASURE_DURATION_MISMATCH`，都是小节超长。三连音在印刷谱里常省略“3”或只印一次，
上游 homr 模型把它读成普通八分/十六分，小节因此超长。校对页原来的「时值」行只按
1/32…全音符与附点步进：

- 改不出三连音时值（1/8 三连音 = 160 tick，普通 1/8 = 240 tick）；
- OMR 已经读对的三连音（如 doc15-p0003 前 8 小节）在界面只显示「160 tick」。

本批把三连音时值补上，并顺手修掉设备包残留测试页的问题。

## 2. 做了什么

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`：
  - 新增 `ProofreadingEdits.tripletDurationChoices(ticksPerQuarter)`：把 1/32…1/2
    基本时值按 3:2 缩短（`base * 2 / 3`），标签「三连音1/32」「三连音1/16」
    「三连音1/8」「三连音1/4」「三连音1/2」；每拍 tick 不能被 3 整除时返回空表。
  - `durationLabel` 先查标准+附点，再查三连音，所以 160 tick 显示「三连音1/8」
    而不是「160 tick」。`durationChoices` 与 `adjacentDuration`（−/＋ 步进）未改。
  - 只列 3:2；附点三连音时值等于普通音符、仅凭 tick 无法区分，不单列。
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`：
  - `NoteEditControls` 的「时值」行下新增「三连音」行：五个横向滚动按钮，
    当前时值带 ✓ 且置灰；装饰音不显示该行（时值恒 0）。
  - 点击走既有 `onSetNoteDuration` → `setNoteDuration`：同一和弦成员同步新时值，
    同声部后续事件按差值顺延，小节长度与后续 `start_tick` 重算；撤销/重做、
    「尚未保存」提示不变。
  - 提示文字写明「后续音按新时值顺延，一组三连音请按顺序逐音点」。
- `ios/stage_resources.sh`：未设置 `OMR_TEST_PAGE` 时删除产物目录里上一次留下的
  `TestPages/omr-page.png`，避免「常规包」悄悄带上验收测试页（真机重装时实测到）。

## 3. 真实扫描页三连音为什么读错（根因）

结论：**上游 homr 模型的读法，不是 Kotlin 移植的 bug，也不是校对页能自动修好的**。
本批只做了根因分析，没有改识别链。

- 用 homr 1.0.0 Python 参考实现（`~/.cache/homr-venv/bin/homr`）在
  `dist/t0507-truth/pages/doc15-p0003.png` 上复跑，`score-lint check` 结果与本机
  Kotlin 链一致：16 小节 / 192 音 / 2 错（小节 9 长度 2400 tick、小节 10 长度
  2640 tick，拍号 3/4 要求 1440 tick）。两份 MusicXML 逐元素对比只差 `imgpos`
  注释里的 1 px 取整和 Kotlin 侧的 `clef-octave-change -1`（吉他 8vb 标记），
  排版与识别结论一致。
- 上游 transformer 在该页把每个三连音组的顶音同时预测成另一声部 `upper2` 的四分
  音符（m1–m16 多处），`rebalance_voices` 把它们排进 voice 2/3；而 m9/m10 又把前
  两组三连音读成普通八分、第三组读成「四分 + 两个八分」。
- 上游 `triplet_restoration.restore_unmarked_triplets`（我们已移植到
  `HomrSymbolCleanup.kt`）只对连续三个同基本时值的普通音生效，且同一页同笔记值
  必须找到至少 3 处（连续的三连音合并算 1 处）。m9/m10 只挑出 2 个 6 音组合
  （2 < 3），第三组是混合时值不在候选里，所以不触发；即使触发，m9 仍是 24
  divisions 而不是 18。要自动纠正需要模型级处理或更强的启发式，本批未做。
- 另两页（doc08-p0022 小节 13/15、doc15-p0011 小节 6/7）也各有 2 处小节时值错，
  本批没有逐页做符号级定位；同一根因的分析路径可复用。
- 人工修正路径：真值核对者可在 MuseScore 等制谱软件里改；App 校对页现在可以
  选中音点「三连音1/8/1/16/…」改时值（还要配合删除多声部多出来的音、改时值或
  拆并小节），校验与导出随之重算。

## 4. 验证

- `ProofreadingFlowTest` 新增 1 例
  `tripletDurationChoicesEditNineEighthsIntoTripletsAndRoundTrip`：
  - 3/4 小节 9 个普通八分（2160 tick）先报 `MEASURE_DURATION_MISMATCH`；
  - 候选为 40/80/160/320/640 tick、标签「三连音1/32…三连音1/2」；
    `tripletDurationChoices(500)` 为空；`durationLabel(160, 480)` 为
    「三连音1/8」、`(240, 480)` 仍「1/8」、`(160, 500)` 仍「160 tick」；
    `adjacentDuration(480, 480, ±1)` 仍 360/720；
  - 按顺序把 9 个音设为 160 tick 后：onset 0/160/…/1280、时值均 160、
    小节长度 1440 tick、校验无时值错；
  - `MusicXmlWriter.write` 含 `<time-modification>` 3:2，导出再解析仍 9 个 160 tick
    音、1440 tick、无时值错。
- 测试：`:ios:app:jvmTest` **267 → 268**、全仓 `jvmTest` **1561 → 1562**（0 失败）；
  `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug`
  （`ANDROID_HOME` 指向本机 SDK）编译通过。
- Android 模拟器（`sdk_gphone64_arm64`，API 36，2560×1600）真实点击：把
  `dist/t0507-truth/pages/doc15-p0003.png` 推成 Downloads 的 `p3triplet.png` →
  识别导入 → 文件 → 选它 → 识别前检查（线距 20.0 px / 倾斜 0.0° / 锐度 1359 /
  双峰缺失 2% / 谱线断裂 0% / 五线谱 6 组，无警告）→ 开始识别 → 校对页
  **26362 ms / 2 错 / 0 警**，错误卡「小节 9 长度 2400 tick，与拍号 3/4 要求的
  1440 tick 不符」；点小节号「9」选中 `n1-8-1`（记谱 E5 · 实音 E4 · 原图框
  15%,58%），左栏出现「三连音」行与提示；点「三连音1/8」→ 时值行变
  「三连音1/8」、按钮带 ✓ 并置灰、撤销可用、标题仍是「尚未保存」；点撤销回
  「1/8」。截图：
  `assets/android-omr-triplet-realpage-2026-12-16.png`、
  `assets/android-omr-triplet-row-2026-12-16.png`、
  `assets/android-omr-triplet-set-2026-12-16.png`。
  局限：只在模拟器上验证了按钮改时值与撤销；没有在界面里改完整小节再保存。
- iPad 真机（看谱PAD，iPad Pro 12.9" 第 5 代）在用户解锁并关闭自动锁屏后：
  - `OMR_TEST_PAGE=docs/handoff/assets/render-page-1.png bash ios/sign_and_install.sh`
    → `--omr-demo`：校对页 **64 音 / 0 错 / 0 警 / 6361 ms**，试听与「从选中音试听」
    行可见（截图 `assets/device-ipad-omr-proofreading-2026-12-16.png`）。
  - `OMR_TEST_PAGE=dist/t0507-truth/pages/doc15-p0003.png` 重建 → `--omr-demo`：
    校对页 **192 音 / 4 休止 / 2 错 / 0 警 / 10803 ms**，错误卡「小节 9 长度 2400
    tick」「小节 10 长度 2640 tick」并可点「点此定位」（截图
    `assets/device-ipad-omr-triplet-realpage-2026-12-16.png`）。
  - 第一次未带 `OMR_TEST_PAGE` 的包启动 `--omr-demo` 显示「演示页缺失：
    TestPages/omr-page.png」（曲库页仍在）；带上后正常。最后已重装不带测试页的常规包
    并确认 `TestPages/` 为空（`stage_resources.sh` 已修）。
  - 局限：真机没有点击注入，三连音行与试听按钮只截到布局，未在真机上点击。

## 5. 限制

- 三连音行只提供 3:2、1/32…1/2；不含 5:4/7:4 等连音，不含附点三连音单列。
- 一次只改所选音（和弦成员同步）；后续同声部事件顺延，一组三连音要按顺序逐音点。
- 导出只新增 `<time-modification>` 3:2，不新增 `<notations><tuplet>` 括号；
  其它制谱软件里的括号显示未验证。OMR 原文带的 tuplet 括号片段按原样保留。
- 没有自动修复 OMR 的三连音/多声部误读；三页真实扫描草稿仍各有 2 小节时值错，
  需人工校对。
- 本次真机点验了识别与页面显示；真机上的三连音按钮点击、试听播放仍未点验。
