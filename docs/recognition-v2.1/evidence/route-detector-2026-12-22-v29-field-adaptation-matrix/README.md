# v29 V21-203 字段适配矩阵：现有冻结 LineResult 能承载哪些候选事实，哪些仍被真值或契约阻断

2026-12-22。计划出处：`ROUTE-v2.3` §34 下一步；V21-203。只读综合 v19–v28 已入库审计、当前冻结 `RecognitionContracts.kt` 和 `V21-ROUTE-DECISION-BRIEF.md`，没有重跑 PDF 提取/检测器/桥接/模型，没有改契约、桥接、规则、阈值、产品代码或开关，没有写 `LineResult`、`Score`、`MusicXML`、`AcceptedPage` 或识别证据包。矩阵 **19 行**，只给证据边界和字段适配判断；不是新功能、不是实现计划变更、不是 S5 完成。

## 1. 三问的当前答案

1. **能否用现有冻结 `RecognitionEvent` 承载一些已独立验证的可见事实？** 可以承载**候选事实**的行有 6 组：音高/顺序身份、物理小节边界、时值/类型、附点、休止、grace。但每行都写明残留缺陷，**不是“已可装配”**：例如时值仍有 D-055/D-063/D-064、tick 全空；休止/附点也有 D-056/D-057/D-065。
2. **还缺什么真值？** `voice`、`onset/tick` 没有独立真值（v25 全 629 列 `voice_identity=null`、151/151 小节 numeric tick=`null`）；tie/slur 只有弧几何没有语义；tuplet 只有 20 个组范围候选，无比例/起始/声部真值。
3. **哪些是契约或能力阻断，必须留用户决定？** 符干方向、显式印刷临时/还原号独立证据、独立指法标记 ID/框触及 **Q-01/D-044**；`AcceptedPage` 所需的 `RecognitionEvidence` 生产/持久化与 S5 契约入口触及 **Q-02/D-053**。文字没有 raw 检测类，属能力缺口。矩阵不提出私改冻结契约。

## 2. 19 行状态版

| 字段组 | 现有冻结承载 | 状态 / 主要阻断 |
|---|---|---|
| 音高/顺序身份 | `RecognitionEvent.id/step/alter/octave/bbox/confidence`、`LineResult.systemId/cropSha256` | 现有字段候选但有缺口：v26 raw 一一覆盖1095/1107、12位置无raw/10raw无位置（D-063）；v12严格桥接只是音高子集；ID仍需系统命名空间 |
| 物理小节边界 | `RecognitionMeasure.number/barlineEnd/attributes` | 现有字段候选但有缺口：v21 真159边界和假3边界（D-054）、151个局部小节；边界不等于已装配，印刷小节号/反复/弱起未完成 |
| 时值/类型 | `RecognitionEvent.duration/type` | 现有字段候选但有缺口：1088单值位置中1071类同/5错/12无行；D-055/D-063/D-064；tick/onset/时值总和未证；17 grace分开 |
| 附点 | `RecognitionEvent.dots`（Int） | 现有字段候选但有缺口：v25 167个附点头；raw note自带只覆盖114、漏53（D-056）；`dots_1` 170/170要另做几何绑定；不给tick |
| 休止 | `RecognitionEvent.kind='rest'/rest/duration` | 现有字段候选但有缺口：85可见字形；11 raw无字形（D-057）、4 mRest误名（D-065）；块状休止不判时值，不写tick/声部 |
| grace | `RecognitionEvent.grace`（Boolean） | 现有字段候选但有缺口：17位置、raw grace属性对，但raw普通类不能当拍值；表演时值/偷时/tick未证 |
| 声部 | `RecognitionEvent.voice`（必填 String） | **无独立真值**：v25全null，raw `voice_slot`非真值；两处叠印slot1不能代表两声部（D-064/Q-02） |
| onset/tick | `RecognitionEvent.onset`（可空） | **无独立真值**：151/151小节numeric tick=null；声部/拍组/速度/比例不明，保持null |
| tie/slur | `RecognitionEvent.tie/slur`（可空对象） | **语义未决**：75弧、150尖端只有几何/投影，没有tie/slur独立语义标签或声部关联 |
| 三连音 | `RecognitionEvent.tuplet(actual,normal)` | **语义未决**：20数字/20组候选；raw `tupletNum`18/20、`tuplet_3`不命中范围；比例/范围/起始/声部未证 |
| 符干方向 | 无独立字段 | **Q-01/D-044阻断**：v25方向证据有，但冻结`RecognitionEvent`无`stem_dir`，不私改契约 |
| 印刷临时/还原号独立证据 | `alter`仅最终半音值 | **Q-01/D-044阻断**：无可承载的印刷字形证据字段；最终值与字形证据不同，不能硬塞 |
| 指法 | `fingerLeft/fingerRight`字符串 | **Q-01+能力缺口**：无独立指法标记ID/框，v20无独立fingering类；不能把误标类当指法 |
| 文字 | `RecognitionMeasure.texts` | **缺检测能力**：v20 40类无text/lyric/dynamic/tempo；没有独立文字真值路径；不能因类表缺席断言原谱无字 |
| 拍号/time | `LineResult.time`/`LineAttributes.time`必填 | **局部真值+语义未决**：仅2对印刷3/8，2/151小节自身正前有字对，149小节/33系统需继承；D-068/D-069；不补拍号/拍组/tick |
| 谱号/调号属性 | `LineResult.clef/key`、`LineAttributes` | **本轮未验证**：v20有35条clef_G2/38条keySig类候选，但无独立字形/一一对应真值；不能直接填LineAttributes |
| 符梁/符尾中间证据 | `RecognitionEvent`无直接字段 | **只能中间证据**：206梁组件全覆盖但raw多13残片（D-067）；17真符尾命中但raw多18（D-066，12条≥.9）；层数/方向回PDF几何 |
| 事件ID命名空间 | `RecognitionEvent.id`/`Uncertainty.eventId` | **需S5命名空间化**：v19的4448事件ID跨系统冲突，V21-501实现=0；不改旧证据，不在此写Score |
| AcceptedPage/证据树 | `LineResult`外另行生产`RecognitionEvidence` | **Q-02/D-053阻断**：无可构造AcceptedPage的契约shape证据包；不得伪造证据、空calls或假哈希 |

## 3. 数量边界与用户待决

- **19 行状态计数**：现有字段候选但有缺口 6；无独立真值 2（`voice`、`onset`）；语义未决 2（`tie/slur`、`tuplet`）；Q-01契约阻断 2 + 同时缺检测能力 1（符干方向、印刷临时记号证据、指法）；缺检测能力1（文字）；拍号局部真值/语义未决1；调号谱号未验证1；梁/符尾仅中间1；事件ID需命名空间1；Q-02证据/装配1。
- **Q-01/Q-02 不阻塞本轮继续做的部分**：矩阵和此前的只读证据已落；未做的只读项（如调号/谱号独立字形真值）可继续。需要改冻结 `LineResult` 字段语义/新增字段、开 S5 或生产证据包，仍等用户在 Q-01/Q-02 裁定，不拿占位或假数据代替。
- 旧 Q-03/Q-04/Q-05 及 D-046–D-069 未变；本轮没有新增缺陷编号（只是综合旧账并明确当前适配状态）。没有写 `LineResult`/Score/MusicXML/AcceptedPage/证据包；没有把六页已见证据写成整本、盲测、K1–K6 或产品准确率。

## 4. 复现与哈希

```bash
D=docs/recognition-v2.1/evidence/route-detector-2026-12-22-v29-field-adaptation-matrix
python3 "$D/build_field_matrix_v29.py" --out "$D/field-adaptation-matrix-v29.json"
```

仓库输出及两个异路径输出 `cmp` 逐字节相同；脚本校验了引用的 v19–v28 关键计数并记录输入 SHA-256。当前 SHA-256：

- `build_field_matrix_v29.py`：`ad3027c8fbdb2177690552b6f26196fd57d1d4a169ff374544c95ade08da2efe`
- `field-adaptation-matrix-v29.json`：`e4e1a41501ff1ac040dc4e9e30fd2d83d2dc2b23d4c53a08522d20a69bbdf7ba`

## 5. 收尾

- **计划出处**：`ROUTE-v2.3` §34 下一步；V21-203。
- **完成项**：生成 v29 19 行只读字段适配矩阵，逐组列出现有冻结承载、已核验候选事实、缺口和 Q-01/Q-02 阻断；记录输入哈希与复现。
- **新登记问题**：无新增缺陷编号；确认旧 D-044/D-053/D-055–D-069 等仍为研究阶段阻断/缺口，不修。
- **下一轮计划项**：仍在 V21-203，对 v20 raw `keySig_*` 38 条与 `clef_G2` 35 条候选做只读独立 PDF 字形/几何对账，核对是否有重复、多框、错类及每系统实际谱号/调号数量，供 `LineAttributes` 的真实候选清单；只登记，不改契约/阈值/桥接/Score，不跳 V21-501。
