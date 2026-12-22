# v2.1 接入路线决策单（2026-12-22）

> 本单只列**必须由用户决定**的目标/路线/契约/阶段事项，以及助手可继续做的非越界项。它不代替 G2 阶段门，也不要求每轮都等确认。用户已明确授权继续不越界的 V21-203 候选适配调研；以下未决项不阻止那部分工作。

> **2026-12-22 最新授权**：用户明确批准开始 **A0 契约与双版本解析实施（Q-01）**，并授权助手按既定计划继续、不必逐项再等确认；O-01–O-06 按下方已记录口径由 A0 落地。本单其余未决项仍如实保留，不再把 Q-01 当阻断。

## 1. 已确定的路线与当前事实

- 用户 2026-12-22 明确允许自主换方法和路线，硬指标是音高识别 >95%（最好 >99%）、单页 <60 秒；已转入本地符号检测器 + 谱面几何的有界原型（ROUTE-v2.3）。
- v12 在固定样本/已见 Sor 印刷页的音高符头顺序子集上：Sor 六页 1100/1107 召回、1100/1108 精确率；原 15 页固定试点 3151/3151；均为**研究原型子集**，不是产品 K1–K6。v13 接入 S1 后默认 600dpi 对更紧 Sor 全部拒收（D-046）。
- v14 JVM 研究宿主已能与受管 worker 通话并输出严格 `LineResult`；v15 未用印刷版/扫描复核登记 D-047–D-050，不能宣称通用边界通过。
- v16 confidence/review 审计：det_conf 未标定，7/9 mismatch ≥0.95；review 漏 4/9；这是未来标定问题，未改阈值。
- v17–v19：占位严格 `LineResult` 在 S3 规则大多不实质执行（D-051），S4 红点合并到整系统/每系统同一整行裁图（D-052），S5 不能合法产出 Score/MusicXML（D-053）。
- **v20 新事实**：v12 桥接前的 raw-adaptive 原始行有 40 类/2281 行候选，包括 1105 note 类行（带时值类别、voice_slot、dots、grace、stem_dir）、96 rest 行、4 类 barLine 共171框、151 个 measure 框、拍号/调号候选。桥接后 `null` 很大程度是投影范围造成；但原始字段未校验，且朴素 barLine 分桶遇 17 空段，measure 框对 1108 事件仅 875 唯一覆盖、184 框外、49 多框，不能直接用。

## 2. 必须留用户决定的项（已做完可做部分，非阻塞）

| 编号 | 待决点 | 选项与助手建议 | 不决定的后果 / 可继续做什么 |
|---|---|---|---|
| Q-01 **契约 · 已批准实施** | 若 V21-203 要把**显式临时/还原号独立证据、符干方向、独立指法标记 ID/框、柱标/volta/三连音组/八度位移线**写入识别结果，冻结 `LineResult` 现有字段不足（D-044/D-073–D-075） | **用户已批准 A0 落地 `recognition.line_result/1.1` 与双版本解析**。正式契约新增 `contracts/recognition/schema/line-result-1.1.schema.json`，1.0 schema/字节不改；O-01 同 kind 对象分、O-02 完整对象 bbox/空 event_ids=未关联、O-03 `normal` 未独立证成不发射、O-04 八类非全集、O-05 S4 引用保守拒绝、O-06 note-only/允许 rest 的主体约束均写入契约 README 与实现。当前真实证据仍 0/8 可完整填（v38–v41）；批准只解锁实现，不制造缺失生产证据。 | v21–v36 的 40 类核验继续只读保留；v42 的 5 接缝按 S-01–S-05 落实，S5/Q-02 另案，不猜字段 |
| Q-02 **契约/计划（待裁定；v50 补边界）** | S5 `ScoreAssembler` 已存在但无 context 入口/实现；冻结 `Score` 18 必填，提案 `ScoreAssemblyContext` 7 字段只覆盖 7/18，`parts` 无来源/默认，`version`/`revision_history`/`unparsed_nodes` 政策、`playback_map/tempo_map/rehearsal_marks` 上游来源、书写→发声音高换算也待定；v45 只增加 5 条 accidental observations，266 事件仍合成小节/空节奏，AcceptedPage/真实 evidence/页 finalizer/ScoreAssembler 实现均 0（[v50 报告](V21-203-S5-Q02-READINESS.md)）。 | 保留 v37 [Q-02A 方向](proposals/Q-02-S5-BOUNDARY-PROPOSAL.md)（显式 context + 页级 finalizer/bundle，不改冻结 Score、不猜默认），但需先把 `parts` 等补进显式上下文/政策，真实小节/节奏/声部/元信息缺失则阻塞；页级须定义规范多行 result JSON/页级指纹、每页一份 RecognitionEvidence 聚合与系统/结果哈希验收；仍只写独立证据工作区、先不进 Score 库。上游缺失语义由哪层/哪张卡产、缺失时是否只留 pending，须在实施前写清；未批前不实现/不造 AcceptedPage/Score/Evidence。 | 不批准则 S5 保持未实现；可继续只读准备页级验收/负例矩阵（含新 D-088）和其他不越界项；见 [Q-02 报告](V21-203-S5-Q02-READINESS.md) §5。 |
| Q-03 **计划顺序/范围** | D-046（S1 默认 600dpi 拒收紧版 Sor）怎么处理：可选（A）保持 600dpi/阈值不绕，后续修 S1 对高密度排版的线距上限/配置，（B）把可配置 DPI 作为正式输入面（不能拿 500dpi 诊断路径冒充默认），或（C）明确该版型不在本次阈值内 | 建议 A 为主，先保持不调阈值，不为追 99% 临时改 S1/S2；修缺陷须遵守「全阶段闭环后按台账」或用户单独授权顺序 | 未决期间只用已保存的 600dpi/500dpi 诊断数据做只读/离线研究，不把 500dpi 混入默认产品成绩 |
| Q-04 **缺陷修复顺序** | D-047 检测器整页在 Leyenda s01 的 IndexError；D-048 扫描书 JBIG2 渲染全白；D-049 真实扫描漏切系统仍 pass；D-050 真实扫描裁图找不到谱线；D-051/S3 占位、D-052/S4 证据/红点、D-053/S5 装配缺口 | 建议：D-051–D-053 由 V21-203→V21-501 的接入研发自然消化；D-047–D-050 是既有原型/CLI 缺陷，按规则登记，等全部阶段闭环或用户另定优先修复；不要边调阈值边追分 | 继续做 v20 指出的 V21-203 字段验证；遇到新问题仍只登记，不改无关模块 |
| Q-05 **产品切换/旧 OMR** | V21-503/504 切产品识别和移除旧 OMR 不在当前可开阶段；需 K1–K6、性能成本、回滚和验收后用户确认 | 不在现阶段切按钮、删旧 OMR、改现有产品模型开关；保留实验/研究宿主隔离 | 可继续研究和测试；不宣称上线/验收 |
| Q-06 **S4 策略（待裁定）** | observation 字形与目标音最终 alter 不一致时，现有 S4 的 `RULE_FALSE_POSITIVE` 可把整组 R-04 消音但工作稿/observations 不改（v48 10/10）；没有 observation 修改补丁，改 event 在合并组回滚。见 [v49 守卫/测试矩阵](V21-203-Q06-S4-GUARD-MATRIX.md) | **A** 维持现状（不推荐）；**B** 仅禁含一致性子例的组误报消音，保留普通 event 修正，错在 observation 时 pending；**C** B + 另案评审的最小 observation Replace/Remove 白名单与审计（求自动纠错优先目标）；**D** 该子例暂不自动结案、恒 pending 人工。助手建议立即按 **D** 操作冻结、不接真实模型，待用户裁定；B/C 需先补结构化子例标识并明确是否允许只改 event 结案 | 未裁定前该子例不接真实模型/不自动结案；仍可做 S5/Q-02 只读输入调研及其他不越界项；不擅自加 observation 写权/改 S4 |

## 3. 已做完与当前边界

1. V21-203 内部可做的 raw 候选与独立真值调研 v20–v36 已按计划走完 40/40 类；不能把这些候选写成已验收的完整 `LineResult`。
2. v37（[证据包](evidence/route-detector-2026-12-22-v37-contract-decision-prep/README.md)）只准备了 Q-01 的 RFC 草案和非权威 schema 校验、Q-02 的边界提案；**没有改冻结契约、KMP 代码、产品或证据/Score 数据**。
3. 未获 Q-01/Q-02 批准前，不再实施任何依赖新字段或 S5 接口的改动；D-046–D-086 继续只登记未修。Q-03–Q-05 亦未决。后续若继续，只能做不越界的只读复核/证据整理，并在报告中明确当前阻断点。
4. v38（[预演报告](evidence/route-detector-2026-12-22-v38-observation-preflight/README.md)）对 v37 草案做只读字段填充预演：**0/8 类、0 个完整诚实对象**；标量域多数可承载，但 event 关联、stem 框/本类分、hand 语义、barre/volta 类与整对象分、tuplet 比例/组范围、真实 octave 正例缺。Q-01 审阅补充 O-01–O-04；未改草案/契约/产品，未写正式结果。这支持“先批准再实现”，不把草案当生效契约。
5. v39（[纠正审计](evidence/route-detector-2026-12-22-v39-aring-flat-correction/README.md)）把 v34 的 15 个 `å` 与 v25 的 aring grace 短符干顶端装饰做 15/15 精确双射：六页真 inline 变音号由 71 更正为 **56**（flat0），raw 召回 89.2857%，D-079 的15真flat全漏撤回，新登记 D-086。v38 的 accidental 计数同步更正，但 **0/8 可诚实填满不变**（真字形全缺 event_ids）。仍不改契约/产品、不产正式观察项。
6. v40（[几何关联审计](evidence/route-detector-2026-12-22-v40-accidental-target-association/README.md)）对 56 个真字形各取同谱表同 y 右侧最近音头：**56/56 唯一最近、56 个不同普通音头位置、同小节、无并列**；50 个同时有同 kind raw 分、6 个 dsharp 无 raw 分。**这些是审计坐标候选，不是正式 event_id；可填 event_ids=0，0/8 类完整对象不变**，O-01/O-02 仍需明示。未改契约/产品。
7. v41（[对象字段来源清单](evidence/route-detector-2026-12-22-v41-object-field-source-inventory/README.md)）逐类清点 v37 八类 **53 个必填字段位置**：0/8 类可完整诚实填充；同 kind 整对象分仅 accidental 50/56 字形候选，stem/barre/volta/tuplet 只有错对象或子对象分，finger 无类无分，octave 无正例。barre 24 真跨度中 11 零高、volta 真括号框与标签框不同、tuplet 只有 20 候选 extent，O-02 口径未定；正式 event_id 全类可用 0。Q-01 批准只解锁契约/解析器，不会自动生成缺失分、语义或 ID；未改契约/产品。
8. v42（[接入缝隙审计](evidence/route-detector-2026-12-22-v42-observation-integration-seams/README.md)）只读当前 KMP 得到 5 个接缝：parser 只认 1.0 且 root keys 固定；R-09 只认 1.0、13 规则无 observation 检查；S4 无 observation 补丁且 RemoveEvent 会留悬空引用；S4 缓存/证据指纹 `canonicalLine` 不含 observations；S5 `ScoreAssembler` 无实现。登记 **O-05**（S4 删除被引用事件：拒绝/显式补丁，不能静默级联）与 **O-06**（每 kind `event_ids` 主体约束）。现有 1.0 测试 129/129 仅证旧代码未动；未改代码/契约，Q-01/Q-02 仍未批。
9. v43（[夹具矩阵](evidence/route-detector-2026-12-22-v43-observation-fixture-matrix/README.md)）只用合成 observations 在既有 1.0 底座上跑 v37 草案 schema + 引用检查：15 例中 6 例 schema 通过（3 接受/3 引用拒绝），9 例 schema 拒绝；重复 observation id、悬空 event_ids 与模拟 S4 删除被引用事件均不会由 JSON Schema 拦截。夹具不是识别结果、不改变真实 0/8；未改契约/代码，O-05/O-06 继续待决。
10. **v44（用户批准后）已完成 Q-01 正式落地**：新增 [`line-result-1.1.schema.json`](../../contracts/recognition/schema/line-result-1.1.schema.json)，1.0 不改、`.snapshot` 重盖章；KMP 增加 8 类 `LineObservation` DTO、按版本严格分派的双版本 parser、R-09 observation 引用/主体校验、S4 删除/替换保守守卫、S4 cache/证据指纹包含 observations。验证：`:core:recognition:jvmTest --rerun-tasks` **140/140**、JVM/iOS arm64+sim/Android main 编译与依赖通过。**真实证据仍 0/8 可完整填；本实现不制造 producer 证据**；详见 [实现记录](Q01-LINE-OBSERVATIONS-IMPLEMENTATION.md)。O-01–O-06 已按批准口径落契约/校验，后续 producer、S5/Q-02 边界继续按计划推进。
11. **v45 已落首个真实 observations producer（accidental）**：`observation_producer.py` 接入 local-detector worker，只在同类原始 `accid_*` 分、v12 既有字形门、完整原始字框与已接受 note 几何附着同时具备时发射 accidental；真实 p001 4 系统产出 5 条合法 observations（已见样本、未独立真值复核）、p000-s01 为 1.1/0 观察，全部严格解析/schema 通过；其余 7 类仍无 producer。D-079–D-082 等不修，S3 语义/S4 observation 补丁/S5(Q-02) 不改；见 [实现记录](V21-203-ACCIDENTAL-OBSERVATIONS.md)。下一轮在 V21-203 只读评估 S3 accidental observation 可证语义规则。
12. **v46 已完成 S3 accidental observation 可证语义设计（只读）**：复用现有 KMP parser/validator 实际审 4 份 v45 输出，5 条真实观察均单引用 sharp→目标 alter=1，设计级点对点 5/5 一致；当前既有 R-04 报 14 条，均来自整系统合成小节桶，不能当真实错误，设计不删它们。建议复用 R-04 加单引用 glyph↔alter 点对点子例（不新造 R-14、不改 schema、不看 confidence、不用占位调号猜作用域）；多引用 accidental 记 **O-07**，本轮暂缓。无需新契约/用户裁定即可按 Q-01 既有授权做单引用子例；证据见 [设计记录](V21-203-ACCIDENTAL-S3-DESIGN.md)。未改 KMP/契约/S4/S5/产品，7 类仍缺 producer。
13. **v47 已实现 R-04 accidental observation 一致性子例**：仅 1.1 单引用合法 note 比较 glyph→alter 五枚举与 event.alter，不等发 R-04 error；不看 confidence、不用调号/作用域猜、不改写、不抑制旧规则。新增 6 测试；JVM 146/146、CLI 22/22、三端编译与依赖通过。真实 4 份 v45 输出仍 14 条旧 R-04 作用域假象、新规则 0；临时副本 5 条逐条改目标 alter 1→0，5/5 各新增 1 条新 R-04，原文件不变。无新 D，O-05/O-07 继续待决；见 [实现记录](V21-203-ACCIDENTAL-S3-IMPLEMENTATION.md)。下一轮只读评审 S4 路由/回投与 O-05。
14. **v48/v49 只读 S4 路由与 Q-06 守卫矩阵**：v48 实际路由 10/10 反事实例进既有 R-04 组，误报脚本探针可整组消音但工作稿/observations 不变，新增 Q-06；v49 只读核对 4 类 S4Patch 无 observation 补丁、ReplaceEvent 只拦 kind 变化、RemoveEvent 拦引用、误报无子例守卫、结案按 R-04+measure、trigger 无 details 只能从 message 辨子例，并列 **A/B/C/D 四档 + 16 条待实现测试矩阵**（[v49 报告](V21-203-Q06-S4-GUARD-MATRIX.md)、[v48 报告](V21-203-ACCIDENTAL-S4-ROUTING.md)）。未改 KMP/契约/规则/阈值/producer/模型/产品，无新 D；Q-06 待裁定，建议立即按 D 冻结不接真实模型；下一轮 S5/Q-02 只读输入调研。
15. **v50 S5/Q-02 输入就绪只读审计**：Score 18 必填中 context 覆盖 7、未覆盖 11（`parts` 等 6 无来源/政策、4 待真实乐句结构、version 常量 1）；v45 p001 4 行/266 事件/5 obs 仍全占位，AcceptedPage/真实 evidence/ScoreAssembler/页 finalizer 均 0，单行 bundle 不能当页 bundle；新登记 **D-088（未修）** `RecognitionBookRunner` 未校验 evidence pageId/source/preprocess/result hash；Q-02-G1–G4 待用户决定，见 [v50 报告](V21-203-S5-Q02-READINESS.md)。

**Q-01 已获用户批准并由 A0 落地（v44）；首个真实 accidental producer 已接入（v45），其 S3 单引用一致性规则已实现（v47）。** 其它路线、计划或阶段门若出现新冲突仍如实报告；Q-02/S5、Q-06/S4 策略、准确率/性能目标和产品验收仍按各自边界推进，不把批准当达标；D-046–D-088 只登记未修。
