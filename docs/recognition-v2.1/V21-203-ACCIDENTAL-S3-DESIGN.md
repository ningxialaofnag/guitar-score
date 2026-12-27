# V21-203 · S3 对 accidental observation 的可证规则设计（v46，只读）

日期：2026-12-22。计划出处：`ROUTE-v2.3` §50 的下一项 / [v45 记录](V21-203-ACCIDENTAL-OBSERVATIONS.md) §5 / `IMPLEMENTATION-PLAN` V21-203。本轮交付**设计结论与只读审计**，不改 KMP、契约、规则编号、阈值、模型、桥接、S4/S5 或产品。

## 1. 先给结论

1. 现在可以无新契约地定义一个**点对点**检查：一个 `accidental` observation 指向的最终音符，其 `alter` 必须等于该 glyph 表示的绝对变化量。五枚举映射：`sharp→1`、`flat→-1`、`natural→0`、`double_sharp→2`、`double_flat→-2`。
2. **不新增规则编号**。冻结 `violation.schema.json` 的 `code` 枚举只有 R-01…R-13；Q-01 已把后续 observation 读取列在 R-04/R-05/R-08。该检查应作为 **R-04 的一个新子例**（同为 error，只路由），不新造 R-14，也不改 `Violation` schema。
3. **不使用调号/作用域来猜 alter**。点对点映射不需要 key；它也不从调号推断后续未标音的音高。当前真实输出只有 `number=0` 合成小节、measure attributes=null、顶层 key 为占位 0，不能拿它当真实调号或真实小节做作用域检查。
4. **只做有引用语义支撑的最小分支**：本轮建议先只检查 `event_ids.size == 1` 的 accidental。合同允许 `>=1`，但没有明确“一个字形直接附着多个音”还是“候选音集合”的语义；先记 **O-07**，多引用不判定、不假装通过。真实 v45 的 5 条全部是单引用。
5. 该检查**只证明观察项与最终事件的字段一致性**。如果 event alter 本身由同一个检测字形投影而来，5/5 通过不独立证明谱面或识别正确；不报准确率/人工修复量/K1–K6。

## 2. 真实只读审计

证据：[v46 README 与审计 JSON](evidence/route-detector-2026-12-22-v46-accidental-observation-semantic-design/README.md)。脚本先比对 v45 `real-run-summary.json` 的四个 `result_sha256`，再调用现有 `LineResultParser` / `RecognitionRuleValidator`（复用 v17 的只读 Java harness，未改 KMP）：

| system | 事件 | observations | 现有 validator（self0final，合成桶） | 设计级点对点谓词 |
|---|---:|---:|---|---|
| p001-s01 | 63 | 2 | 3 条 R-04 | 2/2 consistent（sharp→alter 1） |
| p001-s02 | 71 | 2 | 7 条 R-04 | 2/2 consistent |
| p001-s03 | 72 | 1 | 4 条 R-04 | 1/1 consistent |
| p001-s04 | 60 | 0 | 0 | 无项 |
| **合计** | **266** | **5** | **14 条 R-04** | **5/5 consistent** |

- 当前 14 条 R-04 是**整系统一个合成小节桶**造成的作用域假象（v17 已评测同一机制），不是 14 个真实记谱错误；本轮设计**不删除/不屏蔽**它们，原验证器在四份真实 1.1 行上仍运行。
- 5 条均 `glyph=sharp`、目标 note `alter=1`、event_ids 长度 1、引用存在；没有一条落进 mismatch，因为这是首个真实 producer 的极窄子集。5 条 confidence 仅 0.984–0.999 的原检测分，不是校准概率，**规则不看 confidence 阈值**。
- 最小设计级反事实矩阵（16 个纯合成示意，非 KMP 测试）含五种 glyph 正配、五种错配、低 confidence 错配仍检查、两个冲突 observation 各自检查、多引用暂缓、rest/悬空留给 R-09、以及 G 大调 F♯ 的 cautionary sharp 一致。示意结果在审计 JSON，不当作产品验证。
- 审计两次及不同输出路径逐字节相同；JSON SHA-256 `f5a025ded3c40bd65402d7464c1c17fdf211b99990403e8d6510a9276a501317`。4/4 文件哈希与 v45 摘要一致。

## 3. 建议精确规则（待实现，不在本轮代码里）

**归属**：`RecognitionRuleValidator.checkR04AccidentalScope`，仅在 `schemaVersion == recognition.line_result/1.1` 时追加一个 variant；1.0 行为与字节不变，1.1 空 observations 也不变，现有“同小节同 (step,octave) alter 改变”逻辑与输出不删除。

对 `result.observations` 中每个 `AccidentalObservation`，按列表确定顺序：

1. 只接受 `event_ids.size == 1`；其余数量记 O-07，不产出新规则判定。
2. 取该唯一 event_id 的事件。若不存在/非 note/缺 step/alter/octave，交给 R-09 的结构与引用检查，不在 R-04 重复报；若不存在或字段缺失则跳过避免级联。
3. 若 glyph 不在五枚举（解析器已挡；直接 DTO 仍有可能），不在这里猜映射，由 R-09/解析负责；跳过。
4. `expected = GLYPH_ALTER[glyph]`（上述绝对变化量），比较 `event.alter`。**只在不等时**发 `code="R-04"`、`severity="error"`：
   - message：白话指出“印刷 accidental glyph 与所指向 note 的最终 alter 不一致”，含 glyph、event id、step/octave、expected/actual，不声称哪边对。
   - measure：目标事件所在 measure 的 `number`；`bbox_in_page` 继续 null（无 transform 不伪造页面坐标）。
   - evidence.expected = expected alter 的字符串；actual = 实际 alter 的字符串；details 稳定含 `rule=accidental_observation_consistency; observation=<id>; glyph=<glyph>; target_event=<id>; observation_bbox=[...]; target_bbox=[...]`；`localBbox` 取 target event 的 bbox（另由现有 emitter 追加 `line_bbox=...`），observation 的原字框只放在 details，便于回投时定位到所指向的音符。
5. 同一目标被多条 observation 引用时逐条独立检查；相同 glyph 的两条都一致不算矛盾，冲突 glyph 至少有一条 mismatch 被报；不合并/suppress。若两个都 mismatch 就各报一条。
6. 不做：调号/continuation scope、后续未标音隐式 inherit、缺失观察=无变音、用 confidence 门限、自动改/删、新 patch、Score/S5。这些要么需真实小节边界/调号，要么超出当前授权。

实现时的最小回归应从现有 `RecognitionRuleValidatorTest` 扩：五种 glyph 正配和错配；1.0/1.1 空观察原结果不变；低 confidence mismatch 仍报；两冲突独立；多引用 O-07 暂缓；rest/dangling/missing field 只由 R-09；确定性顺序与只读性。此轮**没有**改验证器或新增测试，16 项仅是设计谓词示意。

## 4. 为何不“用调号/作用域”做更多

- glyph→alter 是绝对变化（临时记号不是相对调号的增量），所以点对点比较无需 key；调号只影响未印临时记号时的默认音高、cautionary mark 是否冗余、以及临时记号对同小节后续同音名/八度的持续作用。冗余的 cautionary sharp 可以合法地与调号一致，不能判错。
- 当前真实桥接的 4 行只有 1 个 `number=0` 合成小节、attributes=null、key.fifths=0 占位（v17/v19/v20 已记 D-051–D-053）；一个系统不是一个小节，若按桶做“同小节持续”会产生/消除假红点。D-054 的低置信 barLine 边界也已登记，不能在本设计里偷偷调阈值或引入它。
- 因此本设计只测**该 glyph 直接指向的最终事件**，不声称其余受影响音、还原/升号作用域、小节内持续、跨小节 reset 已被验证。

## 5. 是否要用户裁定

- **不需要**启用新规则编号或改契约：沿用已批准 Q-01 的 1.1 observation 与既有 R-04 路由；不碰 `violation.schema.json` 枚举。本轮只读，按计划下一轮即可把上述单引用点对点分支作为 R-04 子例落代码与测试。
- **需要后续明确但不是当前阻断**：O-07 多引用 accidental 的语义（当前 producer 全单引用，先暂缓）；S4 对错误 observation 的撤销/修改能力（O-05 目前无私改，不在本轮设计）。若要把本分支扩到多引用或作用域/调号，需先有真实小节/调号与规则语义决定，不能拿占位字段猜。
- **不宣称**：S3 规则已实现、真实识别正确、准确率/K1–K6、人工修复量、产品就绪；S4/S5/Q-02 继续原边界。旧 D-046–D-087 只登记未修；本轮无新 D。
