# 延音链整体移调（校对页）

2026-12-16 · T-0507

## 背景

延音线两端是同一个持续音，MusicXML 要求两端音高、拼写完全一致。之前的音高编辑只改
所选事件，选中一条跨小节延音链的任意一端点 `＋半音` 后，另一端仍是旧音高，校验立刻
报 `TIE_PITCH_MISMATCH`，用户必须再选另一端重复一次同样的操作。延音链越长，重复越多，
中间还容易点错音；一旦漏改一端，保存会被阻断。

本轮把音高编辑改成「选中链上任意一音，整条延音链一起移动到目标音高」，一次修改、
一次撤销即可保持延音状态合法。

## 规则

- `ProofreadingEdits.transposeNote(score, noteId, semitones)` 签名不变，仍是单音修改入口。
- 按 `tie.tie_group_id` 找整条链（含跨小节成员）。链内所有成员统一写成同一个新发声音高
  和同一个新书写拼写；延音线的 `is_tie_start` / `is_tie_stop` / `tie_group_id`、音符
  `note_id`、时值、onset、声部、和弦关系、连音线、指法、力度与技法字段全部保持不变。
- 目标发声音高 = 所选音旧发声音高 + `semitones`；书写音高仍保留所选音的谱号八度位移
  （即吉他 8vb 下实音与记谱仍差一个八度）。越界（MIDI 0..127）、休止符、装饰音返回 null。
- 新拼写按链首所在小节的生效调号选择升/降号体系；链跨调号变化时沿用链首调号，避免同一
  持续音在不同小节被写成不同的等音。所有受影响小节都调用既有 `normalizeAccidentals`
  重算临时记号，其他小节不动。
- 非延音音仍只改自己；同小节中同音高但不在同一条延音链上的音也不会被连带修改。
- 如果一条链本身已不一致（例如旧校验报 `TIE_PITCH_MISMATCH`），选中任一链内音移调会把
  全链统一到该目标，从而一并修复两端音高差异。
- 链内有休止符、装饰音或缺音高时视为数据不完整，只按旧行为改所选音，不把不可发声的
  事件写成音高。

## 界面

选中带延音线的音时，音高按钮下方会显示：

> 所选音在延音链中：改音高会同步整条链（一次撤销全部恢复）

底部延音线区仍照旧列出整条链和每段断开入口；一处修改只入撤销栈一步。保存、未保存状态、
问题计数和导出一致性仍复用既有校对页流程。

## 测试与验证

`ProofreadingFlowTest` 64→67，新增 3 例：

1. `transposingTiedNoteMovesWholeChainAcrossMeasures`：跨两小节的四音链，选第二小节链尾
   `＋半音`，四音都变为 C♯4（实音 49、书写 C♯4），延音起止与组号不变、校验无错误；
   导出再导入仍保留四个同拼写音与延音。
2. `transposingTiedNoteLeavesUntiedSamePitchNotesAlone`：只连前两音时，后两个同音高音保持
   C4 不变。
3. `transposingMalformedTieChainUnifiesEveryMember`：手工构造同组不同音高的坏延音链，
   确认原校验报 `TIE_PITCH_MISMATCH`；移调后整链统一且该错误消失。

全仓 `jvmTest` 1533→1536，全部通过；`:ios:app:compileKotlinIosArm64` 与
`:android:androidApp:assembleDebug` 编译通过。

### Android Pixel Tablet API 36 模拟器实测

Debug 包，真实 `adb input tap`（`n24-app-p01.png`，64 音，识别 9036 ms）：

| 操作 | 观察 |
|---|---|
| 第 7 小节选中 `n1-6-3`（C5）→ `＋半音` ×4 | `n1-6-2` 同为 E5，右侧两行都为 E5 |
| `n1-6-2` 设为同音起点 → 选 `n1-6-3` → 连到起点 | 出现 `延音 n1-6-2 → n1-6-3`，选中音下方出现延音链提示；0 错 0 警 0 提 |
| 在链端 `n1-6-3` 点 `＋半音` | 选中行、列表两行同时变为 F5；延音仍为同一条；**0 错 0 警 0 提** |
| 点「撤销」 | 两行同时回到 E5；延音仍在；0 错 |
| 点「重做」后保存 | 已保存到曲库 `mx-cd91957e7a20891a60383eb86ce38526`，MusicXML 15044 字节 |

保存文件第 7 小节为 C4、F5（`<tie type="start"/>`）、F5（`<tie type="stop"/>`）、G4；
`score-lint check`：16 小节 / 64 事件（发声 63、纯延音终点 1）/ 0 问题 / 退出 0。

截图：
`assets/android-omr-tie-sync-2026-12-16.png`（刚连成 E5 链、提示可见）、
`assets/android-omr-tie-sync-f5-2026-12-16.png`（链端 +半音后两行同时 F5）。

## 限制

- 只联动音高；延音链各音符时值仍沿既有规则单独修改，不会整链同步。
- 链按 `tie_group_id` 识别；没有全谱延音链总表，也没有跨页/多选联动。
- 链内存在休止符、装饰音或缺音高时退回只改所选音；这种损坏链需要先手工修正。
- 跨调号变化的延音链用链首调号选拼写；极端多调号切换场景尚未单独扫检。
- 不重绘原图延音弧；真实老扫描逐页走界面、iPad 真机、手机窄屏仍未验证。

## 复现

```bash
./gradlew :ios:app:jvmTest --tests "com.guitarscore.app.omr.ProofreadingFlowTest"
./gradlew jvmTest :ios:app:compileKotlinIosArm64 :android:androidApp:assembleDebug
```

相关文件：

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
- [`omr-tie.md`](omr-tie.md) / [`omr-enharmonic-spelling.md`](omr-enharmonic-spelling.md)
