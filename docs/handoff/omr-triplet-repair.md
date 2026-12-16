# 真实扫描页三连音/幽灵声部修复（T-0507 第 47 批）

> 2026-12-16 · A6 · core/omr。接在[校对页三连音时值](omr-triplet-duration.md)之后。
> 给 homr 的 MusicXML 生成加一个 guitar-score 自己的修复 pass：删掉三连音读法多出的
> 幽灵声部，并把超长的误读声部按三连音重排。不改识别模型，不改参考实现对照的 fixture。

## 1. 问题

`dist/t0507-truth/pages/doc15-p0003.png` 是真实泰雷加扫描页（3/4，16 小节）。上游 homr
1.0.0 的 Python 参考输出与本机 Kotlin 移植结论一致：**16 小节 / 192 音 / 2 错**
（小节 9 长 2400 tick、小节 10 长 2640 tick，拍号要求 1440 tick）。根因分析见
[omr-triplet-duration.md](omr-triplet-duration.md) §3：

- 模型把每个三连音组的顶音**同时**预测成另一个声部（`upper2`）的四分音符，每小节多出
  3 个幽灵音（m1–m7、m9–m15 共 14 小节 × 3 = 42 音，192 里有 42 个是假的；按图清点应为
  14 × 10 + 2 × 5 = **150 音**）；
- m9/m10 的三连音被读成「6 个普通八分 + 1 个四分 + 2 个普通八分」（30/33 divisions，
  应为 18），且第 3 组的四分与幽灵声部的四分重合。

这不是移植缺陷，也不是校对页能自动修的；本批在生成 MusicXML 的 pass 里补上。

## 2. 改动

`core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/homr/HomrMusicXmlPasses.kt`：

- 新增 `repairTripletMisreads(part)`，注册进 `HOMR_XML_PASSES`，位置在
  `rebalanceVoices` 之后、`convertTies` 之前（后面的 `addAccidentals`/`addStems`/
  `convertBeams`/`markTuplets` 照常在修好的时值上跑）。
- 每个小节按当前生效拍号（从 `HomrXmlTime` 取出，`part.divisions` 换算）算名义长度。
  只改两种情形：
  1. **幽灵声部**：同谱表内某声部的全部 `(start, pitch)` 是另一个声部的**严格子集**，
     **且**那个「另一个声部」本身明确是三连音（已含 `timeModification`，或它属于本批第 2
     条要重排的超长声部）。删除幽灵声部的全部音；至少保留一个发声音符。
     - 首版条件较宽（只要小节超长就删），在 GAPS g02 第 2 小节把真实的两声部同度（F3）
       误删了；已收紧为「超集声部必须是三连音声部」，GAPS/公共真实页再跑不再误删。
  2. **超长声部**：声部结束超过名义长度，且没有休止/装饰音/和弦/既有连音、各音起点互不
     相同、每个时值都是最小时值 m 的整数倍、`m % 3 == 0`、音数 N 满足
     `N × (m × 2/3) == 名义长度`、m 对应一个已知基本时值（全到 1/32）。满足则把整声部
     重排为每个音 `m × 2/3`、起点 0、unit、2×unit…、`type`=m 对应的基本时值、
     `timeModification = 3:2`、`dots=0`（`markTuplets` 随后标 `tuplet start/stop`）。
- 只改时值/起点/type/timeModification 与幽灵声部；音高、拍号、歌词、指法挂接字段不动。
- 参考对照：`HomrMusicXmlParityTest` 的 fixture 不触发（`core:omr:jvmTest` 全绿，见 §3）。

## 3. 验证

- 新增 `core/omr/src/commonTest/.../HomrTripletRepairTest.kt` 4 例：
  1. `ghostVoiceIsRemovedAndMisreadTripletsAreRevenedInOverlongMeasure`：3/4、divisions 6，
     voice 1 = 6 八分 + 四分 + 2 八分（30），voice 2 = 与组首音同 pitch/start 的 3 个四分，
     voice 3 = 附点二分低音；修后 voice 2 删除、voice 1 为 9 个 `duration=2`、`start` 0..16、
     `type=eighth`、`timeModification=(3,2)`，小节约 18、`markTuplets` 标出 start/stop。
  2. `consistentMeasureWithLegitimateSecondVoiceIsNotTouched`：正常 3/4 小节的第二个声部
     不被删、不改。
  3. `legitimateUnisonVoiceIsKeptWhenSupersetIsNotATripletVoice`：复刻 GAPS g02 第 2 小节
     的合法两声部同度（voice 3 的 F3 是 voice 2 的子集，但 voice 2 不是三连音声部），
     同度保留。
  4. `overlongVoiceThatDoesNotQuantizeToTripletsIsLeftAlone`：doc08-p0022 第 13 小节式样
     （3/8 里 16 分/四分/八分混合，最小时值 1 division 不满足条件）原样不动。
- 测试：`:core:omr:jvmTest` **260 → 264**（0 失败，含 MusicXML/词表/preprocess 等全部
  homr 参考对照）；全仓 `jvmTest` **1562 → 1566**（0 失败）；
  `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 编译通过。
- `doc15-p0003`（CLI `homr-kotlin --guitar-8vb`）：
  - 修前：16 小节 / 192 音 / 4 休止 / **2 错**（m9 2400、m10 2640）；
  - 修后：16 小节 / **150 音** / 4 休止 / **0 错 0 警**（`score-lint check` 通过）；
    m1–m7、m11–m15 剩 10 音（9 个三连音八分 + 低音），m8/m16 各 5 音，m9 = 9 个三连音八分
    `E5 B4 G4 / G5 B4 G4 / B5 B4 G4` + 低音 E3 附点二分，m10 同理；音数 150 与按图清点
    一致。**这仍不是人工真值**，只是与扫描图逐小节对得上的自动草稿。
- 10 页公共真实老扫描（审计真值；CLI 默认，无 `--guitar-8vb`）：2455 音 / 命中 2447 /
  F1 **0.9978** / 严格小节 149/156 / 命中时值 0.9869——与修前基线（`omr-skip-final`）
  完全一致，无回归。
- GAPS 20 页 + OSMD 10 页：先把同一判定跑在修前基线 MusicXML 上，只有 g18 第 18 小节命中
  （其余 29 页不会触发）；单独用新 CLI 重跑 g18：命中时值 **173 → 176 / 223**
  （F1 0.998、严格小节 19/20 不变），修的是那个声部被读成 3 个错位附点时值的三连音。
- 公共真实 10 页 + collabscore 3 页 + 上述 30 页都做了修前判定扫描，均 0 误触发（收紧后）。

## 4. 仍未做 / 下一批

- **doc15-p0011（泰雷加 Study 7）仍 2 错**：不是时值读错，而是 transformer 在第 3 系统
  x≈797 处多预测了一个 `barline` token（图上该处没有小节线），把印出来的一个小节拦腰
  切开；第 47 批用 Python 手动删掉该 token 后是 11 小节 / 153 音 / 0 错。试过用
  `HomrBarLine` 图像检测去核对 transformer 的 `barline` token，p11 有效但在
  `taint-so-honey-p1`/`Mister Gallagher-p1,p3` 上把真实小节线删掉（图像检测并非每根都
  检到，attention 坐标也偏几十像素），已撤回。下一步应改成在 staff image 上直接查
  token 位置附近有没有贯通谱表的竖直暗线，或用「删掉后的小节时值是否符合拍号」来判定。
- **doc08-p0022（塞戈维亚 Preludio n.7）仍 2 错**（m13/m15 长 960 tick，3/8 要求 720）：
  m13 的 voice 1 是 16 分/四分/八分混合、且最后两个音在另一声部，不满足三连音重排条件；
  本批未再定位，留待下一批。
- 幽灵声部判定是启发式：只在「超集声部有连音 / 被本批重排」时生效；若真实乐曲写法恰好让
  一个声部完全复制另一个三连音声部的音且被分到不同声部，仍可能被删，需要人工真值核对。
