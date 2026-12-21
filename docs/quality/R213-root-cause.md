# R213 · 41 个阻塞项根因排查报告

日期：2026-12-21。来源：用户「先查根因，暂不启动改版」指令。本轮**只做排查和最小离线回放**：没有改生产代码、没有修阻塞项、没有改校验规则/门槛、没有改真值，也没有启动《开发手册》《实施计划》。

结论先说：**41 项里，9 个显示出来的 `VOICE_SHORT` 全部是程序把系统起点的变拍属性丢了造成的误报；另有 7 个同类 `VOICE_SHORT` 被页面去重吞掉（真实校验器原为 16 条）。32 个 `UNCERTAIN` 都是模型原话，其中 28 项所在位置确有模型识错，3 项候选其实已读对，1 项只是印刷小节号说明。** 低分主要不是这 41 项造成：156 个不完全正确的发声音符里，只有 40 个落在 32 条不确定项的同一个 `(小节,声部,onset)` 锚点；其余 116 个（74.4%）根本没有被标为不确定。把变拍 bug 用模型原已返回的值回放后，阻塞条数由 48→32、拍号错 9→0，但逐音严格正确仍是 **87/243 = 35.80%**。

逐项完整原文、候选/真值、调用编号与中间值在 [blocker-41 附录](evidence/R213/diagnostics/root-cause-41/blocker-41-appendix.md)。机器可读同一份矩阵在 [blocker-41.json](evidence/R213/diagnostics/root-cause-41/blocker-41.json) / [blocker-41.tsv](evidence/R213/diagnostics/root-cause-41/blocker-41.tsv)。

## 0. 排查口径与最小验证

- 调用编号用 `calls.json` 的 0-based `call_index`（0–36）；文中 `calls[35]` 即第 36 次调用。完整调用原文：[calls.json](evidence/R213/runs/p01/calls.json)。
- 最终稿：[final-draft.json](evidence/R213/runs/p01/final-draft.json)、[blocked-draft/p01.musicxml](evidence/R213/runs/p01/blocked-draft/p01.musicxml)、[validation.txt](evidence/R213/runs/p01/validation.txt)。
- 诊断脚本全部只读；重跑见 [root-cause-41/README.md](evidence/R213/diagnostics/root-cause-41/README.md)。
- 用**真正的 Kotlin `DraftJson` + `ScoreValidator`**离线重放原稿，而不是只做文字推断：[validate_replay.out](evidence/R213/diagnostics/root-cause-41/validate_replay.out)。
  - 原稿：真实 `ScoreValidator` 返回 **48 条**（`VOICE_SHORT=16, UNCERTAIN=32`）；`validatePage` 的 `distinctBy { Triple(code, measure, message) }` 吞掉 7 个声部后，才变成归档里的 **41 条**（9+32）。
  - 仅把 `initial` 调用里模型**已经原样返回**的 `start_attributes`（call3 的 3/4、call4 的 6/8）放回 m17、m21 起点后，真实校验器变成 **32 条，全部是原 UNCERTAIN**，无 `VOICE_SHORT/OVERFLOW`。
- 用同一 strict 对照器重评该“只放回模型已说过的变拍、不动任何音符”的诊断派生 XML：[strict-counterfactual/strict-report.json](evidence/R213/diagnostics/root-cause-41/strict-counterfactual/strict-report.json)。拍号错 9→0；`87/243`、140 错/16 漏/3 多、strict all 95/253、strict full 78/253 全部不动。
- 该派生稿名为 [counterfactual-with-initial-start-attributes.musicxml](evidence/R213/diagnostics/root-cause-41/counterfactual-with-initial-start-attributes.musicxml)，只作归因反事实，**不是候选交付，也不是修复后重跑结果**。

## 1. 真正的程序侧根因

### P1｜系统起点的变拍 `start_attributes` 被合并和继承链丢掉 → 16 条 VOICE_SHORT 的全部原因

**模型实际先说对了。**

- call3（initial 系统4，m17–20）原样返回 `start_attributes.time = {"beats":3,"beat_type":4}`；
- call4（initial 系统5，m21–23）原样返回 `6/8`；
- call5（initial 系统6，m24–25）原样返回继承的 `6/8`；
- 后续 calibrate/终审/复核中，模型也多次再次给出正确值：call14/19/25/31 给系统4 的 3/4，call20/28/34 给系统5 的 6/8。系统6 在 call23/27/32 因候选被错填 2/2，改口为长度同样为 3 个四分音符的 3/4；这些顶层值同样没被接收。

**程序中间值：**

- `DraftJson.parseSystem()` 把 `start_attributes`读进 `SystemDraft.startAttributes`（见 [ModelTypes.kt:272](../../core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/ModelTypes.kt#L272)）。但 `mergeInitial()` 只用 `flatMap { it.measures }`（见 [LlmRecognitionEngine.kt:462](../../core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/LlmRecognitionEngine.kt#L462)），**没有把系统的起始变拍挂到首小节或维护独立属性状态**。
- `mergeReviewMeasures()` 只合并 `measures`，**不动返回的 `startAttributes`**（[LlmRecognitionEngine.kt:374–410](../../core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/LlmRecognitionEngine.kt#L374-L410)）。
- `startAttributesBySystem()` 只从 `m.attributes` 取状态（[LlmRecognitionEngine.kt:479–487](../../core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/LlmRecognitionEngine.kt#L479-L487)）。最终稿所有 `measures[].attributes` 都是 `null`（包括 m17、m21），所以终审/复核时程序反过来把页首 `2/2` 填进候选 JSON，模型从 call19/20/23 起一直看到错误的 `start_attributes=2/2`。我们逐调用核过：call19、20、23、25、27、28、31、32、34 的 `request_user` 候选 JSON 均为 2/2。
- `validatePage()` 将 `pageInitialAttributes`（2/2）作为整页起始属性（[LlmRecognitionEngine.kt:464–467](../../core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/LlmRecognitionEngine.kt#L464-L467)），因而所有 m17–25 都按一节约 4 个四分音符校验；候选这些声部的实际最后终点是 **3**，于是报出 16 条 VOICE_SHORT。
- 另外，`validatePage` 按 `(code, measure, message)` 去重（同一处 line 466），但 `message` 是“声部结束 3 小于小节长度 4（……）”，**不含 voice**。同一小节 v1/v2/v3 文案相同就被折叠，只保留事件数组里最先出现的声部。16 条变 9 条：m17–23 留到 v1，m24–25 留到 v2；被吞的 7 条是 **m20 v2、m21 v2、m22 v2、m23 v2/v3、m24 v1、m25 v1**。这 7 条见 [diagnose_validation.json](evidence/R213/diagnostics/root-cause-41/diagnose_validation.json) 的 `hidden_by_distinctBy`。

**最小验证的结果**：原稿真实校验器 48 条；只放回模型原已返回的 m17=3/4、m21=6/8，真实校验器只剩 32 条 UNCERTAIN；strict 的拍号错 9→0，而逐音严格正确仍是 87/243。也就是说，P1 **100% 解释了 VOICE_SHORT 和拍号错，却解释不了任何 1 个错误音高**。

### P2｜任务 ID 去重漏掉 voice（报告数字少 7 条）

见上。这是报告/计数的程序问题，不是被拦原因（就算显示 48 条仍然 BLOCKED），但它导致此前“41 项=9+32”的清单本身不完整。全部 16 条原始声部结局见诊断 JSON。

### P3｜`UNCERTAIN` 只有一种阻塞级别，且复核会继承上一轮文本

- `DraftUncertainty` 只有 `measure/voice/onset/detail`，**没有 kind（音符/节奏/读数/版式说明）也没有 severity（blocking/info）**（[ModelTypes.kt:234–248](../../core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/ModelTypes.kt#L234-L248)）。
- 校验器对列表中每一条都无条件发 `UNCERTAIN blocking=true`（[Validator.kt:137–138](../../core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/Validator.kt#L137-L138)）；引擎只有 `!changed && validation.passed && uncertainties.isEmpty()` 才 ACCEPTED（[LlmRecognitionEngine.kt:220](../../core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/LlmRecognitionEngine.kt#L220)）。
- `audit` 把上一轮不确定项原文列为“尚未解决的不确定”，并要求仍不能确认就继续写 `uncertainties`（[Prompts.kt:110–119](../../core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/Prompts.kt#L110-L119)）。**32 条最终项中 29 条在 verify_1 已经存在、verify_2 再次返回；U02 在 blind 首报后中途消失、verify_2 复现；U07/U09 是 verify_2 才新增。** 30/32 在最后一轮前就出现过。模型没有撤回，程序也无“证据补齐后判为已解决”的机制。  
  这是“为什么这些已经标了不确定的项一直卡到最终轮”的直接机制；它是程序规则和模型复述共同作用，不等于说阻塞规则本身错——用户明确要求“不确定不能冒充通过”。
- U16 是纯版式说明（“本行仅印出小节号6，7/8未另印”），不是看不清音符；却因只有一种 `uncertainty` 通道而被当成 blocking。这条既不是模型音高识别错，也不是图像问题，是提示/字段结构与校验器共同造成。
- 3 条候选与真值严格一致却仍报不确定（U04、U13、U30）。这 3 条是模型过保守（复核带原句），不是识别错；它们被挡不是程序读错，而是程序按规定把所有不确定都挡住。
- 反过来，另外 28 条不确定所在位置确实有错音/漏音/多音；**不确定文本并不是可靠定位器**：不少“两可”的两个候选音都不含真值。例：U06 候选 E5、说可能 D5，真值 G5；U09 候选 E5、说可能 G5，真值 C6；U10 候选 G5、说可能 F#5，真值 B5；U11 候选 B5、说可能 C6，真值 E6。这些项背后是模型读谱错，而不是程序裁图或字段丢了信息。

### P4｜图像和解析：没有证据表明是这 41 项的起点

- 本地发送的是实际图像字节：每条 initial 都附 3 张（`sNN-full` 4100×系统高、`sNN-left/right` 2378×系统高），保存的 full 图 SHA-256 与 `preprocess.json` 的 `jpeg_sha256` 全部一致；JPEG 编码参数 0.95，没有本地缩小参数（见 [ImagesJvm.kt:55–81](../../tools/llm-omr/src/main/kotlin/com/guitarscore/tools/llmomr/ImagesJvm.kt#L55-L81)、[Main.kt:140–149](../../tools/llm-omr/src/main/kotlin/com/guitarscore/tools/llmomr/Main.kt#L140-L149)、[image-delivery.json](evidence/R213/diagnostics/root-cause-41/image-delivery.json)）。模型详情里反复说的“压缩图”不能当作已证实的本地缩图。
- 服务端是否做二次缩放，归档只记录 usage，无法从输出直接证明；本轮不把它写成已证实根因。32 条 UNCERTAIN 在模型输出中全都成功解析；最终 `parsed=false` 的只有 call18，经重试 call19 成功，与本 41 项无关。
- 裁块确有可疑处：25 张 `sNN-mN.jpg` 由**模型自己返回的近似 bbox**直接切出、仅加 12px padding（[ImagesJvm.kt:87–103](../../tools/llm-omr/src/main/kotlin/com/guitarscore/tools/llmomr/ImagesJvm.kt#L87-L103)），个别裁块左缘切到谱符（如 s02-m07、s02-m11）。但每次调用同时给了整行 full/left/right；且 24/32 条在 initial/blind（尚无裁块阶段）就已出现，裁块切边最多是后续复核的削弱因素，不能解释这 41 项的起始，且未被本轮单独证实为任一最终项的必要因。

### P5｜真值

本轮没有发现新的真值争议。所有“候选/真值”对照用的是 R213 已仲裁的印刷字面真值，未改动。p01 的 D-024/D-025 已在 R213 阶段仲裁并订正；U31/U32 所涉 m23 正是已仲裁项之一。不能把模型读错或候选自认不确定反过来当成真值错。

## 2. 显示的 9 个 VOICE_SHORT 逐项

| 编号 | 系统 / 小节 / 声部 | 具体阻塞 | 模型已说过的正确起点 | 程序采用的起点/结束 | 结论 |
|---|---|---|---|---|---|
| V01 | S4 / m17 / v1 | 结束3<小节长4 | call3 起多次；start.time 3/4 | 候选 attributes=null；整页2/2；终点3 | P1 程序丢变拍 |
| V02 | S4 / m18 / v1 | 结束3<小节长4 | 同上 | 同上 | P1 |
| V03 | S4 / m19 / v1 | 结束3<小节长4 | 同上 | 同上 | P1 |
| V04 | S4 / m20 / v1 | 结束3<小节长4 | 同上 | 同上 | P1 |
| V05 | S5 / m21 / v1 | 结束3<小节长4 | call4 起多次；start.time 6/8 | 候选 attributes=null；整页2/2；终点3 | P1 |
| V06 | S5 / m22 / v1 | 结束3<小节长4 | 同上 | 同上 | P1 |
| V07 | S5 / m23 / v1 | 结束3<小节长4 | 同上 | 同上 | P1 |
| V08 | S6 / m24 / v2 | 结束3<小节长4 | call5 给6/8；call23/27/32因错误候选改3/4 | 候选 attributes=null；整页2/2；终点3 | P1 |
| V09 | S6 / m25 / v2 | 结束3<小节长4 | 同上 | 同上 | P1 |

各条原始终结点均为 3；没有 VOICE_OVERFLOW。其余被隐藏的同类 7 条见 P1 和附录。**这 9 条不是真少拍、不需要补休止、也不是真值错；它们全部是 P1 的同一后果。**

## 3. 32 个 UNCERTAIN 逐项（简表）

`首现`括号为 calls 下标。完整原话/原输出/候选与真值逐项在附录。`锚点严格`列：错=该小节、声部、onset 的真值音符严格主分有错或漏；多=候选多；空=候选与真值一致。

| 编号 | 系统/m/v/@onset | 首现 | 锚点严格 | 候选与真值的关键差（只列硬事实） | 分类 |
|---|---|---|---|---:|---|
| U01 | S1/m1/v1/0 | 0 initial | 错 | 候选 C5+G5；真值 D4+B4+G5；D4 还错到 v2 | 模型识别错 |
| U02 | S1/m1/v2/0 | 9 blind | 多 | v2 多 D3；D4 应 v1，v2 只有 G3 | 模型识别错 |
| U03 | S1/m1/v1/3 | 0 initial | 错 | 候选 D5+G4；真值 D4+B4+G5 | 模型识别错 |
| U04 | S1/m2/v1/2 | 9 blind | 一致 | C6 与真值一致；仍说 D6 两可 | 模型过度保守 |
| U05 | S1/m2/v2/0 | 0 initial | 错 | 候选 C5+G3+E3；真值 C5+D4+A3 | 模型识别错 |
| U06 | S1/m3/v1/1 | 0 initial | 错 | 候选 E5（说 D5 两可）；真值 G5 | 模型识别错 |
| U07 | S1/m3/v1/3 | 35 verify2 | 错 | 候选 B5；真值 D6 | 模型识别错 |
| U08 | S1/m3/v2/0 | 0 initial | 错 | 候选 C5+G3+E3；真值 D5+G4+B3 | 模型识别错 |
| U09 | S1/m4/v1/1 | 35 verify2 | 错 | 候选 E5；真值 C6 | 模型识别错 |
| U10 | S1/m4/v1/2 | 21 final | 错 | 候选 G5；真值 B5 | 模型识别错 |
| U11 | S1/m4/v1/7/2 | 0 initial | 错 | 候选 B5；真值 E6 | 模型识别错 |
| U12 | S2/m6/v1/0 | 1 initial | 错 | 候选 B4+D5+G#5；真值 C5+F#5+A#5 | 模型识别错 |
| U13 | S2/m6/v2/0 | 8 blind | 一致 | 四分休止与真值一致；仍报形态/归属模糊 | 模型过度保守 |
| U14 | S2/m6/v2/1 | 1 initial | 错 | 候选 A4；真值 D5 | 模型识别错 |
| U15 | S2/m7/v1/0 | 1 initial | 错+漏 | 候选 A4+D5+G5；真值 G4+D5+G5+B5（A4错、B5漏） | 模型识别错 |
| U16 | S2/m7/v1/0 | 1 initial | 同 U15 | 仅“印刷谱未另印7/8号”的版式说明，非音符歧义 | 字段/提示把说明当阻塞 |
| U17 | S2/m8/v1/0 | 1 initial | 错 | B3+F#4+D#5 对；候选 A5，真值 B5 | 模型识别错 |
| U18 | S2/m9/v1/0 | 1 initial | 错 | 候选 D5+F#5+A5 和弦；真值只有 B5；内声被错塞 v1 | 模型识别错 |
| U19 | S2/m9/v1/1 | 17 calibrate | 错 | 候选 C6；真值 B5 | 模型识别错 |
| U20 | S2/m9/v1/2 | 8 blind | 错 | 倚音候选 C6/真值 D6；主音候选 D6/真值 E6 | 模型识别错 |
| U21 | S2/m9/v2/0 | 1 initial | 错+多 | 候选 v2 全休止；真值 E5+G5 两个二分（漏和弦、多休止） | 模型识别错 |
| U22 | S2/m10/v1/0 | 1 initial | 错 | 候选 B4+D5+G5；真值只有 D6 | 模型识别错 |
| U23 | S2/m10/v1/1 | 17 calibrate | 错 | 候选 A5；真值 D6 | 模型识别错 |
| U24 | S2/m10/v1/2 | 8 blind | 错 | 候选 G4+B4+D5；真值 B5 | 模型识别错 |
| U25 | S2/m10/v2/0 | 1 initial | 错+多 | 候选 v2 全休止；真值 F#5+B5 两个二分 | 模型识别错 |
| U26 | S2/m11/v1/0 | 1 initial | 错 | 候选 D5+F#5+A5；真值 G5 | 模型识别错 |
| U27 | S2/m11/v1/1 | 22 final | 错 | 锚点候选 C6；真值 G5（该条原话还提到 D6/grace） | 模型识别错 |
| U28 | S2/m11/v2/0 | 1 initial | 错+多 | 候选 v2 全休止；真值 B4+E5 两个二分 | 模型识别错 |
| U29 | S3/m14/v1/3 | 2 initial | 错 | 候选 B5+D5+F#5；真值 C6+E5+C5 | 模型识别错 |
| U30 | S3/m16/v2/2 | 16 calibrate | 一致 | v2 二分休止与真值一致；仍疑排印/声部 | 模型过度保守 |
| U31 | S5/m23/v1/0 | 4 initial | 错 | 候选 A4；真值 G3 | 模型识别错 |
| U32 | S5/m23/v2/0 | 20 final | 错 | 候选 A4、八分；真值 G3、附点二分；共用符头误读 | 模型识别错 |

分类合计：**模型识别错 28；模型过度保守但候选正确 3；字段/提示把非音乐版式说明当阻塞 1**。没有一条可归为解析失败、真值错误或本地漏图。

不确定性首次出现阶段合计：initial 19、blind 5、calibrate 3、final_audit 3、verify_2 2。也就是 **24/32 在还没给候选、也没有裁块时已经出现**，不能把大部分归因于“复核提示把答案带偏”。但复核继承确使多数保留到最终：29 条在 verify_1 也有。

## 4. 能解释多少 87/243 的低识别率

### 4.1 156 个未严格正确的真值发声音符，另有 3 个候选多音

最终 strict：243 发声音符，严格正确 87，错 140，漏 16（合计 156 个真值音符不完全正确），另候选多 3。按“是否落在 32 条 UNCERTAIN 的同一个 `(小节,声部,onset)` 锚点”统计：

| 范围 | 真值发声音符 | 严格正确 | 不确定锚点上的错/漏 | **锚点之外的错/漏** |
|---|---:|---:|---:|---:|
| m1–4 | 31 | 12 | 13 | 6 |
| m6–11 | 42 | 12 | 22 | 8 |
| m12–16 | 42 | 9 | 3 | 30 |
| m17–20 | 20 | **19** | 0 | 1 |
| m21–25 | 108 | 35 | 2 | **71** |
| **合计** | **243** | **87** | **40** | **116** |

- 32 条 UNCERTAIN 去重后有 **31 个锚点**（U15/U16 共用 m7 v1 onset0）。这些锚点共覆盖 **51 个真值发声音符**：11 个严格正确，**40 个不正确**（39 错/1 漏；另有 4 个候选多余事件，其中1个有音高、3个是休止）。所以它们与 **40/156=25.64%** 的不严格真值音同位置；**116/156=74.36% 不严格真值音完全不在任何不确定锚点**。覆盖只是相关，不是说“是不确定造成了错音”。
- 就算把这 40 个锚点上的音符全部读对、其余不变，上界也只是 **(87+40)/243=127/243=52.26%**，离 90% 很远；而且 116 个锚点外错漏、3 个多音仍在。
- 程序 P1（变拍丢失）只影响结构校验/拍号字段：修 P1 的诊断反事实使 VOICE_SHORT 16→0、拍号错 9→0，但严格正确数仍是 **87**、错140/漏16/多3不变。**它对 87/243 这个逐音成绩的贡献是 0 个百分点。**
- 仅“把 32 个 uncertainty 去掉/清除”不会增加哪怕一个正确音；那只是让校验器不再显示这 32 个红点，属于降低门槛，不能做。反过来说，即使正确读谱、把它们全部用证据解决，也只是把已经写对的候选放行，分不会自己上涨。

### 4.2 不在这 41 项里的 116 个错漏：低分的主要来源

1. **m12–16（30 个锚点外错/漏，42 个真值音只对 9 个）**：这 5 小节最终只剩 m14/m16 两条 uncertain，却有 33 个真值音不严格正确。大量错是整组和弦的音高/声部误读，例如 m12 候选把 C6+二分双音/低声部读成不同音组；m13 几乎整小节错；m14 候选在 on3 把真值 C6+E5+C5 读成 B5+F#5+D5。没有任何 anchor 与大多数错同位置。
2. **m21–25（71 个锚点外错/漏，108 个真值音只对 35 个）**：只有 m23 两条 uncertain。尤其：
   - m21/m22 各 9 个真值音，候选把上方旋律与内声部混成不同音组，且漏了多个内声部音；
   - m24、m25 各 30 个真值音，严格只对 15 和 2 个，**每小节还有独立 voice3 的内声半音**；候选 m24/25 只有 v1/v2，漏掉整个独立内声部，并把若干组首低音读成连续 E6 重复。这里没有一条 UNCERTAIN 把这些错标出来。
   - m23 本身 30 音（候选31音）只对18；另有 U31/U32 两条，但绝大多数错在别的节奏/音高/声部位置。
3. 其余 m1–4 的 6 个、m6–11 的 8 个、m17–20 的 1 个错漏也在锚点外；`voice` 字段有21处不同、`chord_group` 148 次不严格（前者/后者不全计入主 strict_note），说明**声部/和弦归属系统性错**是主分之外的额外低质量来源。 
4. 全轮初识=终审=最终都是 87/243，自动校准接受了62条变更，但没有净增严格正确数；所以“多轮复核”当前只让草稿更一致，并没有把模型读谱错误修到门槛。这个也不是 41 条不确定本身能解释的。

## 5. 分类回答（哪些是程序问题 / 模型问题）

| 类别 | 涉及项 | 结论 |
|---|---|---|
| 程序属性继承/合并且去重 | 16 条原始 VOICE_SHORT（显示9，被吞7）+ strict 的9个拍号错 | 已用真实校验器回放验证；是确定的程序 bug；误报，不是少拍；**解释不了逐音低分** |
| 程序不确定性结构 | U16 被当阻塞；32条全一档 blocking，复核继承29条 | 结构上没有 kind/severity/证据收口；但“有不确定不得绿”是用户要求且本轮不改。U16是纯版式说明误用此字段 |
| 模型识别错 | 28条 UNCERTAIN 所在锚点（40个真值音不严格+候选多音）+ 锚点外116个错漏 | **低分主要原因**。模型对高把位加线、和弦/声部、快速重复音和声部层普遍读错；还把很多错读成自信结果，未列不确定 |
| 模型过度保守 | U04、U13、U30（候选与真值一致） | 不是错音，也不是程序 bug；是模型不敢确认 + 全 blocking 规则 |
| 图像/输入交付 | 无 | 本地 full/left/right 高宽/哈希与声明一致，无本地 resize/漏图；裁块切边是可疑次要因素，不能解释24条早期出现的项；服务端缩放未证实 |
| 解析 | 无 | 32条JSON均可解析；唯一 schema 失败 call18 已重试成功，不在这41项 |
| 真值 | 无 | 未改真值；没有发现新的真值争议 |

## 6. 本轮完成 / 新登记 / 下一步

- **计划出处**：用户 2026-12-21 的 R213 根因排查新指令；不是《开发手册》《实施计划》中的阶段项，本轮也没有启动它们。
- **完成项**：41 项逐项对账（附录+JSON/TSV）；16条原始+7隐藏 VOICE_SHORT 的实机校验器回放；32条 uncertain 的来源/阶段/真假/严格对照；低分覆盖量化；图像交付核对。报告与所有最小诊断产物在 [root-cause-41](evidence/R213/diagnostics/root-cause-41/)。
- **新登记**：P1（系统起点属性丢+去重吞声部）、P3（不确定一档无类型与继承收口）按台账登记 D-028、D-029、D-030；**仅登记，未修**。
- **未做**：未改生产代码/校验器/门槛/真值；未修任何阻塞；未启动改版、开发手册、实施计划；未扩测 p02/p03。
- **下一步**：等用户看完本报告后明确通知。当前根因已足以判断：**先修程序丢变拍与去重、再单独处理不确定性结构和模型读谱质量，不能把它们混成一个“放宽校验”的动作；在模型读谱正确率没上来之前，不能进入手册/计划或把 35.80% 当成可交付。**
