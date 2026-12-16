# 校对页调号修正（小节级，按谱面重读音高）

2026-12-16 · T-0507（P3 校对补全）

## 背景

校对页此前可以逐音改音高/时值、改拍号、撤销/重做，但没有调号入口。识别把调号读错时，
每个受调号决定的音都跟着错，逐个改几十个音既不现实也容易漏。本轮补上小节级调号修正：
改调号声明，并**按谱面重新读取由调号决定的音高**，让「调号错 → 音高错」可以一次修正。

不在本轮：调号之外的大/小调模式切换、任意升降号输入（15 个五度圈位置已全覆盖）、
小节增删/拆分、其他连线的编辑。

## 规则（`ProofreadingEdits`，`ios/app/commonMain`）

- `keySignatureChoices()`：15 个调号（fifths `-7..7`），按钮标签同时写出关系大/小调，
  例如 `C/Am`、`G/Em`、`F/Dm`、`C♯/A♯m`、`C♭/A♭m`。
- `effectiveKeySignature(score, measureIndex)`：取 `measure_index <= 目标小节` 的最后一个
  调号声明，与 `ScoreValidator` 的生效口径一致；没有声明时由调用方显示「按 C 大调」。
- `keySignatureLabel(fifths, mode)`：显示「G 大调」「e 小调」这类中文名。
- `setKeySignature(score, measureIndex, fifths)`：
  - 目标小节没有调号时插入，有则替换（同一小节只留一条），按 `measure_index` 排序；
  - **大/小调模式沿用目标小节当前生效的调号**（没有原调号时按大调），本操作只改
    五度圈位置，不改 `mode`；
  - 该小节生效的调号已经是目标 fifths 时不产生改动，返回原 `Score`、不升修订号；
  - 受影响区间是目标小节到下一个调号声明之前（没有下一个声明就直到曲末）；
  - 区间内旧 `resolved` 来源为 `KEY_SIGNATURE` 的音按新调号**重读**：书写音名/八度不变，
    `alter` 改为新调号在该音名的升降，`pitch_midi` 同步移动半音数，`pitch_name` 重写；
  - 有显式临时记号、同小节继承或跨小节延音线携带的音保持原音高（这些是绝对音高）；
  - 如果一条延音链的**链首**在受影响区间且由调号决定，整条链一起移动，避免起止两端音高
    不一致；链首在区间外的延音链保持原样；
  - 改动后对该区间及被移动的延音链落到的其他小节重新跑 `normalizeAccidentals`：
    补出/去掉因调号变化而需要/多余的临时记号，口径与 `transposeNote` 共用；
  - 小节下标越界、fifths 不在 `-7..7`、重读后 `pitch_midi` 超出 `0..127` 时返回 null。
  - 返回的新 `Score` 修订号 +1；调用方沿用既有 `withEditedScore`，重算 issues、清已保存
    状态、进入撤销栈。
- 导出一致性：`MusicXmlWriter` 本来就写出 `Score.key_signatures` 与每个音的
  `alter`/`accidental`；改动后「写 MusicXML → 重新解析」保留新调号、移调后的音高、
  临时记号，并且不再有 `ACCIDENTAL_REQUIRED` / `ACCIDENTAL_REDUNDANT`。

## 校对页入口（`ProofreadingScreen`）

- 右栏「撤销/重做」下方新增调号行：
  `调号（第 N 小节生效）：<中文名> · 选中哪个小节的音符就改该小节起的调号`。
- 下方 15 个预设按钮横向滚动；当前生效调号带 ✓ 且禁用。点击即调用
  `ProofreadingEdits.setKeySignature`，走 `withEditedScore` 更新模型。
- 目标小节 = 选中音符的 `measure_index`；未选音符时取第 1 小节；选中另一小节后可改该小节
  起的调号，原有后续调号声明不会被删。
- 行下提示写明语义：「按谱面重读：受调号决定的音跟随新调号（音高改变）；有临时记号、
  同小节继承或延音线的音保持原音高；改后重算校验」。

![iOS 模拟器：校对页调号行（C 大调，初始）](assets/ios-omr-key-signature-2026-12-16.png)
![Android 模拟器：点 G/Em 后调号变为 G 大调，F3 变 F♯3](assets/android-omr-key-signature-g-2026-12-16.png)

## 测试与验证

- `ProofreadingFlowTest` 新增 4 例（16→**20**）：
  1. `keySignatureEditRereadsKeyDerivedNotesAndKeepsExplicitAccidentals`：
     两小节 C 大调，每小节 F（无记号）、F♯（显式升号）、F（显式还原号）、G。
     改 G 大调后：无记号 F 的 `alter=1`、`pitch_midi+1`、`pitch_name` 为 F♯；
     显式升号音保持音高，但升号因被调号包含而被删；显式还原号音保持音高并保留还原号；
     无 `ACCIDENTAL_REQUIRED` / `ACCIDENTAL_REDUNDANT` / `ACCIDENTAL_ALTER_MISMATCH`；
     MusicXML 写出 `<fifths>1</fifths>`，重新解析后音高、拼写、记号逐项一致。
  2. `keySignatureEditStartsAtChosenMeasureAndStopsBeforeNextDeclaration`：
     三小节 C 大调、第 3 小节显式再声明 C；只在第 2 小节改 G 大调，第 1/3 小节 F 不变、
     第 2 小节 F→F♯；调号序列为 `(0,C)(1,G)(2,C)`；重复设当前值返回原对象；
     越界小节与 fifths ±8 返回 null。
  3. `keySignatureEditMovesTiedChainTogether`：C 大调两小节同音延音，链首由调号决定、
     终点 `TIE_CARRIED`；改 G 大调后两端一起变成 F♯、音高都 +1、延音组不变、校验无错。
  4. `keySignatureEditPreservesModeAndRejectsInvalidInput`：d 小调（fifths=-1, mode=minor）
     改 fifths=2 后 mode 仍是 MINOR、中文名为「b 小调」；15 个候选无重复、覆盖 `-7..7`。
- 全仓 `./gradlew jvmTest` 1479→**1483** 全绿（0 失败/0 跳过）；`:ios:app:jvmTest` 188→**192**。
- `:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 通过。
- **Android Pixel Tablet（API 36）模拟器实测（debug 包，真实 adb 点击）**：
  识别随包清晰页（64 音、0 错 0 警、15276 ms）→ 校对页显示调号行与 15 个按钮，
  初始 `C/Am ✓`；点 `G/Em` 后显示「调号（第 1 小节生效）：G 大调」、`G/Em ✓`、
  音符列表 `n1-1-1` 从 F3 变 **F♯3**、校验仍 0 错 0 警、撤销可用；
  点「撤销」恢复 C 大调、F3、重做可用；再点 `G/Em` 并「保存到曲库」，
  得到 `mx-eef1bc870660e40920830100d7ec2b66`；用 `run-as` 读回保存的 MusicXML，
  含 `<fifths>1</fifths><mode>major</mode>`，首个受影响音写作 `F3 + <alter>1</alter>`。
- 已用 `ios/sign_and_install.sh` 重装 iPad 真机包（`App installed`）；设备仍锁屏，`devicectl` 启动被系统拒绝（`Locked`），未在真机上点验新调号行；解锁后直接打开即可看到本版。
- **iPad Pro 13（M5）模拟器 Release**：`--omr-demo` 清晰页 0 错 0 警，调号行与横向滚动
  按钮可见（截图 `ios-omr-key-signature-2026-12-16.png`）。未做模拟器触摸点击；真机仍锁屏。
  `--omr-demo` 需要构建时设置 `OMR_TEST_PAGE=docs/handoff/assets/render-page-1.png`，
  否则 `stage_resources.sh` 不会把演示页放进 `TestPages/`（会显示「演示页缺失」）。
- G0：代码提交 `8b2c66b` 以 A4 跑完整 G0（含视觉回归 29/29 0 px）；文档/状态提交以 A0
  通过（`VISUAL_SKIP=1`）。

## 限制

- 只支持 15 个五度圈位置；不能输入带特殊调号的非标准写法。大小调模式自 2026-12-16 起可在右栏「调式」行切换，见 [omr-signature-edit.md](omr-signature-edit.md)。
- 会改变由调号决定的音的发声音高；带显式临时记号、同小节继承、延音线的音保持原音高，
  因此改调号后原谱中「本来靠调号升/降、但音高被逐音改过」的音可能与新调号不一致，需再逐音复核。
- 只重读受影响区间；区间外（下一个调号声明之后）不动。延音链跨出区间的部分会随链首移动，
  并在落到的小节里重新归一化记号；不自动改连音线、时值、拍号或小节结构。
- 重新归一化会删去受影响区间/被移动延音链所在小节里变成多余的提醒性临时记号；
  这是与现有多音编辑共用的口径，但可能丢失作者原本的 courtesy 记号。
- 目标小节只能靠选中音符选择；没有按小节号输入或问题列表跳转。
- 尚未在真实吉他扫描页上做调号逐页验收；外部队列（N-24 计时、扫描真值、法务、鸿蒙）
  不变，见 `t0507-external-acceptance.md`。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
- `docs/handoff/assets/ios-omr-key-signature-2026-12-16.png`
- `docs/handoff/assets/android-omr-key-signature-g-2026-12-16.png`
