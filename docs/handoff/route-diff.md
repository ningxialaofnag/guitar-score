# 两份新路线与现有实现的差异表

> 日期：2026-12-14。依据：作者《五线谱转六线谱技术路线 v1.0》《双谱表排版技术路线 v1.0》，
> 以及仓库当前 `core/fingering`、`core/layout`、`core/righthand`、`ios/app` 的实现与测试。
> 本表是按两份路线各自“先输出差异表，不直接改代码”的要求做的核对记录（指法路线 §9.4、
> 排版路线 §14），**不是实现完成声明**。核对方法：源码检索 + 现有测试；没有在真机或新语料上重测。

## 0. 裁决口径

按作者文档索引的优先级：**验收断言与契约签名 > 方案正文的技术结论 > 手册作业规则 > 代码注释**。
两份路线自己给的对接规则再收紧一层：

- 数据结构差异：**以现有实现/契约为准**，路线描述改成映射说明（指法 §9.4、排版 §14）；
- 算法语义差异：**以路线为准**，按卡改实现；
- 坐标来源差异：**以排版路线为准**（`eventXs` 唯一来源，不可妥协）；
- 无法判断或撞到冻结项：先记录，走 RFC-2/作者裁决，不偷偷改。

下文状态只分四种：**已对齐** / **部分对齐** / **未对齐** / **待裁决**。

---

## 1. 五线谱转六线谱技术路线 ↔ `core/fingering`

### 1.1 算法语义

| 编号 | 路线要求 | 现有实现（证据） | 状态与影响 | 建议行动 |
|---|---|---|---|---|
| F-01 | §4.1 搜索单位是**乐句**（强制切点、长音后、休止后、织体变化切分；2–8 小节；跨乐句只传终止状态） | 2026-12-16 已落 `PhraseSegmentation.kt`（`PhraseSegmenter`：休止后/长音后/织体变化/8 小节上限，软切点须满 2 小节）+ `BeamFingeringSolver.execute` 逐乐句推进（跨句只传终止束；每步 Viterbi 归并使数值与此前逐事件扫描相同）；`FingeringProblem.quarterMs` 提供拍长。见 `docs/handoff/route-phrases.md` | **部分对齐**。切点规则是本项目对路线 §4.1 的操作化（织体=单音/多音切换、长音≥2拍、休止≥1拍、2–8 小节）；谱面级强制切点（反复/双纵线/延长记号）不在 `FingeringProblem` 里；乐句诊断（F-06）未接 | 等作者确认切点口径；需要时可给配置加显式切点集合；F-06 诊断另开批次 |
| F-02 | §4.2–4.3 三阶段流水线：先独立求旋律线（输出候选弦品**集合**），再以旋律为锚点做和声填充与 4a/4b/4c 冲突裁决 | 2026-12-16 已落：`MelodyLine.kt`（`MelodyLinePlanner`：声部顺序/每事件最高音/退化不确定、按 F-01 乐句做前后向 DP、候选集合 + 首选档、4b 破坏分）+ `BeamFingeringSolver` 把破坏分 × 权重（默认 0.005）计入契约 `melody`，和声侧仍自由枚举；`FingeringNote` 带 voice/staff，`FingeringDiagnostics` 输出旋律来源/不确定/放宽步/破坏分、声部角色不再全 unknown；`route-metrics` 新增 `--no-melody-first/--melody-weight/--voice-context`。五首 top-1 72.4%、弦品 99.7%、前三 96.7%、换把 0.49、旋律换弦 8.37/10（基线 72.1/99.5/96.7/0.50/8.41）；十段与基线一致。见 `route-melody.md`、ADR-034 | **部分对齐（初标定）**：阶段 B 与 4b 记录已落；硬「旋律不动、和声让路」与声部语境**默认未启用**（A/B 见 `route-melody.md` §3）；4a 由构造满足、4c 仍走物理无解；阶段 B 权重是初标定 | 待专家标注/双人复核后重标权重；硬优先可另开模式；`useVoiceContext` 待重标后决定默认 |
| F-03 | §4.4 乐句趋势：首末音差定方向、幅度定强弱；上升 ≥7 半音提前换把、下降 ≥7 延迟、环绕型换把惩罚 ×3 | 2026-12-16 已落：`PhraseTrendPlanner`（首末音=首末事件最高音、≥7 半音定方向、幅度定强度、环绕判定）+ `SoftCostModel.trendCost`（加进契约 `move`，明细 `phrase_trend`；环绕 ×3 固定）+ `BeamFingeringSolver` 搜索/明细共用趋势语境；默认强度缩放 0.25（初标定，四档对照见 route-phrases.md §3）；实测五首换把 0.51→0.50、十段 0.50→0.46，top-1/弦品各 −1 音级变化、前三覆盖不变 | **已对齐（初标定）**。旋律代理=每事件最高音，低音-和弦-旋律交替织体下会被纹理切点读成大幅下行（lagrima/adelita），需作者确认切点/旋律口径；强度 0.25 是工程初值 | 标注双人复核/专家样本后重标强度；F-02 旋律优先在乐句框架上继续 |
| F-04 | §6.5 束宽初始值 `beamWidth = 8`，每层保留 8 条；若某乐句全部路径代价高于阈值则自动加倍重跑并记诊断 | 初始值仍为 **64**（F-09）；自动加宽已做成可选机制：`useAdaptiveBeamWidth` 默认关，打开后在 `beamExhausted` 时按 64→128→256 重跑，共享同一 `timeBudgetMs`；诊断新增 `beamWidthInitial`/`beamWidthsTried`；`route-metrics` 新增 `--beam-width`/`--adaptive-beam`/`--adaptive-beam-max`。合成用例证明束宽 1 的假无解可被恢复；`--beam-width 8 --adaptive-beam` 真实语料五首/十段全部加宽，指标逐项不变。见 `docs/handoff/route-beam-widening.md`、ADR-037 | **部分对齐/待作者裁决**：初始 8 仍违反 F-09；自动加宽默认关闭，触发条件是束宽耗尽而非「全部路径代价高于阈值」，真实语料默认 64 无截断，机制的质量收益尚未在真实输入上验证 | 路线 v1.1 需明确初始 64、触发语义与是否允许默认加宽；若作者批准重算 400 ms 预算再考虑默认开启；当前保持 F-09 |
| F-05 | §6.6 至少 3 条候选路径，按总代价升序，每条附代价分解；第一条标推荐而非正确 | 契约 `FingeringResult.candidates` 上限 3；2026-12-16 已落：先保留最省力/最少换把/经典把位三个目标的代表，再从三个目标束的最终叶按总代价升序补不同解，最终按总代价重排 `rank`；`label` 只记录来源目标，rank 1 是推荐（最低总代价）不是正确性；每条 assignment 保留 `cost_breakdown`。候选不足 3 条时如实输出；`ui` 编辑面板显示「只找到 N 条不同候选（最多 3 条）」与「推荐非正确」，`App` 传入 `candidateCount`。见 `docs/handoff/route-candidates.md`、ADR-036 | **已对齐（合同口径）**。物理上只有 1–2 个不同可行解时不会用重复解凑到 3；路线「至少 3 条」按 ADR-036 解释为「有足够不同解时最多 3 条」，字面表述待作者下一版同步。候选池仍只含三个目标保留的束叶（束宽 64） | 后续如要保证枚举全部可行解，需扩大候选池/改写搜索；否则保持并观察真实语料 |
| F-06 | §9.3 必须输出诊断：乐句数、无解簇、硬约束违反、束宽耗尽乐句、声部重建、代价占比、耗时 | 2026-12-16 已落引擎侧 `FingeringDiagnostics`（乐句/趋势/截断、无解簇、束宽耗尽、手型枚举、声部角色覆盖、主候选代价七项、耗时）+ `FingeringSolverImpl.solveWithDiagnostics` + `score-lint route-metrics --diagnostics`（`-v` 逐句）；契约未扩字段，结果与 `solve` 逐字段相同。实测五首 52 句、26 个事件手型被单事件上限截断、声部角色在 F-06 单独落地时 369/369 unknown；F-02 后已由阶段 B 填充（五首 276/50/43/0，见 `route-melody.md` §3）；十段 21 句、0 截断。F-04 起诊断带 `beamWidthInitial`/`beamWidthsTried`，记录可选自动加宽的尝试历史。见 `docs/handoff/fingering-diagnostics.md`、`route-beam-widening.md`、ADR-033 | **部分对齐**。诊断有出口，但：(1) 契约 `FingeringResult` 不带诊断，UI/iPad/Android 拿不到；(2) 声部角色已由 F-02 填充，但只是按音高的重建、不是真正多声部分离；(3) 硬约束违反仍由工具侧复检 H1–H5/H10-H11；(4) 束宽耗尽已可选出自动加倍重跑（F-04 机制，默认关闭，与 F-09 的冲突仍待作者裁决）；(5) `resolveLocal` 不聚合窗口诊断 | 需要界面展示时走契约 PATCH 加可选 `diagnostics`；`resolveLocal` 窗口诊断另开；声部重建已由 F-02 接线，真正的多声部分离仍缺 |
| F-07 | §8.1 固定十段回归集（音阶、分解和弦、密集/开放和弦、旋律+低音、延音跨小节、横按、高把位、滑音装饰音、真实曲目片段），每次全量重跑并记 top-1 与硬违反 | `core-test/golden/scores` 是**五首完整曲目**（Giuliani、Sor×2、Tárrega×2），没有按织体分类的十段回归集；黄金集五首全部 `pending_expert_review`，现有 72.0% 是相对机器标注而非专家确认 | **未对齐** | 新增十段固定乐谱 + 标注；在 T-0003/T-0203 后续批次做，并与现有五首并行保留 |
| F-08 | §8.3 验收：硬违反 0；top-1 单声部 ≥75%、复调 ≥55%；前三覆盖 ≥85%；旋律换弦率 ≤ 每 10 音 3 次；每小节换把 ≤0.6 次；32 小节单声部 <200 ms | 现有证据是黄金集五首：首选一致 72.0%、前三覆盖 78.0%（`docs/handoff/mvd.md`）；MVD 打表记录了换弦/换把/耗时等项，但指标口径与路线不完全一致；没有分单声部/复调 | **部分对齐/未达标**（对路线门槛） | 作为新卡的验收基线；先补指标统计脚本与十段回归集，再谈调权重 |
| F-09 | §6.4 空弦按乐句/时值/音色分别加权，可正可负；§6.1 伸展约束按把位分段查表 | 空弦代价已有 `open_string` 的 `timbre/control/treble/melody_extra` 等软项（`SoftCostRules`）；2026-12-16 已新增 `PositionSpanBand` + `HandShapeConstraints` 默认按把位查表（0–4 极限 4、5–8 极限 5、9–19 极限 6；把位 0 归低把位），统一 `maxStretch` 仅作兼容/A-B 覆盖；`TensionModel` 继续只做软代价；H-15 揉弦不得空弦已落引擎侧，MusicXML 的 `<wavy-line>` 入口也已接（`docs/handoff/route-vibrato.md`）。2026-12-16 又落 §6.4 的乐句语境：新增可选 `open_string` 四键（同弦高把位邻音加分 0.12 / 相邻弦邻音减分 0.06 / 同乐句连续空弦减分 0.25 / 高把位从 5 品起）与 `OpenStringRouteContext`，`SoftCostModel` 空弦分项可正可负、事件合计夹到非负；`useOpenStringContext` 默认开、`--no-open-string-context` 可 A/B；`ALGO_VERSION` soft-cost 1.3.0 / beam 1.7.0。五首/十段指标逐项不变（`route-open-string.md`、ADR-043） | **部分对齐（硬伸展、H-15 与 §6.4 乐句语境已对齐）**。角色/长音类权重（`melodyExtra`/`sustainedExtra`/`bassRelief`）仍只在 `useVoiceContext` 开启时生效（默认关，F-02 标定；默认打开会让十段 top-1 68.0→50.8）；仅保留既有 `bassRelief` 表达「低音空弦加分」，未独立标定 | 硬表、H-15 与乐句三规则保持；若要让角色/长音权重默认生效，需要先解决 F-02 黄金集回退与专家复核；乐句规则权重待真实曲目标定 |
| F-10 | §1.1 右手只做后置分配，不参与搜索、不计主代价 | `core/righthand` 的 `RightHandPass` 在左手束搜索与契约投影之后运行，右手失败不推翻左手（`FingeringSolverImpl.applyRightHand`）；契约七项代价里 `righthand` 权重为 0.0 | **已对齐** | 保持；后续调右手权重需另开卡 |

### 1.2 数据结构 / 来源标记（按路线 §9.4 以现有契约为准）

| 编号 | 路线结构 | 现有结构（证据） | 状态与映射 |
|---|---|---|---|
| F-D1 | `FingeringResult{assignments, clusters, diagnostics, candidates}` | 契约 `FingeringResult{version, timeline_revision, algo_version, locked_note_ids, candidate_count, selected_candidate_rank, candidates, unsolvable}`；`candidates` 是 `FingeringSolution` | **数据结构差异**。`clusters` 不单独输出：`assignments` 按事件簇共享 `hand_shape_id`/`chord_id`，可从 assignment 重建簇；`diagnostics` 无对应字段，见 F-06。契约不改 |
| F-D2 | 每音 `NoteAssignment` 带 `source: ORIGINAL_FINGERING / ALGORITHM / USER_FIXED` 与 `confidence` | 契约 `FingeringAssignment` 有 `string_id/fret/left_finger/right_finger/barre_group_id/hand_shape_id/position/is_hold/is_slide/candidate_rank/total_cost/cost_breakdown/rule_violations/user_modified/algo_version`，**没有 source / confidence**；`FingeringSource` 枚举在 `Event` 上（`AUTO/USER/IMPORTED/ORIGINAL_PRINT`） | **数据结构差异**。现有把“来源”放在 `Event` 而不是 assignment；新路线要的“原谱指法候选”需要从 OMR/导入把来源带到 `Event`。契约若要加每音来源，走 PATCH；在此之前由上层从 `Event.fingering_source` 反推 |
| F-D3 | 每音带 `needsFretLabel: Boolean` | 2026-12-16 已落**排版层推导**：新增 `FretLabelPolicy.needsFretLabel(fret, position, leftFinger)` 与 `LayoutEvent.needs_fret_label`，按 `fret != max(1, position) + left_finger − 1` 判例外（伸展 / 横按特殊指位 / 保留音非同步；空弦恒 false；缺指法或 `position` 保守 true）；2026-12-16 L-D9 批把公式改用**物理把位** `max(1, position)`（ADR-031/045，`position=0` 与 `1` 同属第一把位，显示 `I` 时 raw-0 按弦音补标品位）；契约 `FingeringAssignment` / `Glyph` 仍无该字段，未改契约（ADR-044）。见 `docs/handoff/route-annotation.md`、`route-position.md` | **已对齐（计算结果；实现位置不同）**：路线说「由指法阶段输出」，本项目由排版层从 `(fret, position, left_finger)` 推导（物理把位口径，ADR-045）；指法阶段不感知，也不进 `FingeringResult`。若要反向供编辑/校对使用需另开契约 PATCH |
| F-D4 | `LeftFinger{I,M,R,P}`、`RightFinger{P,I,M,A}` 枚举 | 契约左手是 `Int?` 1..4（空弦 null），右手是 `String?`（"p"/"i"/"m"/"a"），内部引擎有 `LeftFinger` 枚举但投影到契约时转成 Int；`FingeringSource` 契约值为 `ORIGINAL_PRINT` 而路线写 `ORIGINAL_FINGERING` | **数据结构差异**。映射：`I/M/R/P ↔ 1/2/3/4`，空弦 null；`RightFinger` 同名但以 wire 字符串存；`ORIGINAL_PRINT` 等同于路线的“原谱指法”，路线值名改名会造成破坏性变更，不改 |
| F-D5 | `HandShape{fingering: Map<LeftFinger, FretPosition>, barre, position}` | `core/fingering/HandShape.kt` 是 `placements: List<FingerPlacement> + barre: Barre? + position`；`FingerPlacement{noteIndex, candidate: FretCandidate, finger}`；`Barre` 有 `fret/stringRange/stoppedStringCount` | **语义兼容**。路线说“复用，不重构”；`(noteIndex, candidate, finger)` 与路线 `fretPosition` 可一一投影，不需要改造 |
| F-D6 | 每次求解输出 `Diagnostics.costBreakdown` | 每条候选逐音有七项 `CostBreakdown` 与 `CostDetail`，但全曲汇总的 `costBreakdown`/耗时字段没有 | **部分对齐**。可从 assignment 汇总；耗时只在引擎侧测试打印，不在结果里。作为工具侧输出，暂不扩契约 |

### 1.3 硬约束 H-01..H-32 映射

“已有”指代码里有明确实现或不变式；“部分”指只有成本或部分分支；“未见”指当前源码中检索不到实现。
本表按路线 §5 的编号，不按现有 `HardConstraintKind` 编号（现有只列 4 种序列级违反）。

| 规则 | 要求摘要 | 现状 | 差异 |
|---|---|---|---|
| H-01 | 一根手指同一时刻只按一个位置（横按除外） | `HandShape` 构造不变式：同手指只能同一品；同品多弦只由横按分支覆盖 | 已有 |
| H-02 | 同弦同时只能一个品 | `HandShape` 构造要求 `strings.distinct()`；`ChordConstraints.violations` 再查 | 已有 |
| H-03 | 品位 0..19 | `FretCandidateEnumerator` 经指板表取值；`Barre` 要求 1..19 | 已有 |
| H-04 | 音高与弦品对应（特殊调弦/泛音除外） | 候选由 `FretboardTable.position(string,fret)` 反查生成，`FingerPlacement` 直接持有该候选 | 已有（泛音见 H-16） |
| H-05 | 延音目标弦品与前驱一致 | `HardConstraintFilter` 的 `TIE_*` 三类检查 + `BeamFingeringSolver` 的 `activeTies` / `augment` 强制保持 | 已有 |
| H-06 | 连音两端同弦 | `BeamFingeringSolver.slurTargetsSatisfied` 要求 `placement.stringNumber == constraint.sourceString` | 已有 |
| H-07 | 连音目标右手不拨 | `RightHandPass` 将 `slurTargets` 全部跳过；同弦由 H-06 保证 | 已有 |
| H-08 | 滑音起止同弦且品差=音高差 | 2026-12-16 已落：`LinearEvent.slur_kinds` 由 A2 展开带出，`FingeringSolverImpl` 读取连音种类（缺 map 才退回 `LEGATO`），滑音两端 `is_slide=true`；`BeamFingeringSolver.slurTargetsSatisfied` 强制同弦（H-06），同弦下品差等于音高差；五首/十段 H10/H11 4→0、3→0（`route-metrics.md` §7） | **已对齐（引擎侧）** |
| H-10 | 手指编号与品位顺序一致（允许跨品） | `HandShape` 构造按手指号升序检查品非递减 | 已有 |
| H-11 | 伸展跨度按把位分段查表，禁止固定品数 | 2026-12-16 已落：`PositionSpanBand`（路线 §6.1 表）作为默认硬约束；`HandShapeEnumerator` 叶子按实际 position 校验跨度与每指可及，搜索期用全表最宽 6 品安全预剪枝；旧固定 `maxStretch=1` 仅保留为显式覆盖。见 `docs/handoff/route-stretch.md`、ADR-035 | **已对齐**。表值是路线初始工程值，尚未用演奏者样本标定 |
| H-12 | 横按覆盖指定弦范围内的所有弦 | `HandShape`/`Barre` 用 `stringRange` 连续区间，要求 1..6 且覆盖区间等于按响弦最小..最大；区间内空弦报错 | 已有（按“覆盖=弦区间”建模，非按每个不发声弦单独判断） |
| H-13 | 横按时其余手指伸展从横按手指起算 | 食指在最低按弦品，其余手指从把位起算（`HandShape` 强制食指=最低按弦品；`HandShapeEnumerator` 按 `position+finger-1` 检查） | 部分（模型把“横按手指”固定为食指；非食指横按不生成，见枚举器已知限制） |
| H-14 | 空弦不分配左手手指 | `FingerPlacement` 不变式 `candidate.isOpen == (finger == null)` | 已有 |
| H-15 | 需要揉弦（vibrato）的音不得为空弦 | 2026-12-16 已落引擎侧：`FingeringNote.vibrato` 由 `LinearEvent.source_event.techniques.vibrato != null` 带入；`BeamFingeringSolver` 与 `MelodyLinePlanner` 的候选生成都过滤品位 0，过滤后无候选按物理无解报告，纯延音终点上的揉弦旗标回填源音；MusicXML 已把 `<wavy-line>`（无 `trill-mark`）转成 `vibrato`，导出按连续段生成 start/stop；`VibratoConstraintTest` 4 例、`MusicXmlVibratoTest` 7 例，`:core:fingering:jvmTest` 269→273、`:core:musicxml:jvmTest` 60→67；见 `docs/handoff/route-vibrato.md` | **已对齐（引擎侧与 MusicXML 入口）**。MusicXML 无 depth/rate，导入记 0.0/0.0；trill 的 wavy-line 导出仍不带 type | §6.4 空弦软权重继续排在后续 |
| H-16 | 泛音必须落在泛音点，自然/人工泛音分开 | 2026-12-16 已落：`core/model/HarmonicNodes` 节点表 12/7/5/4；`FingeringNote.harmonic` 由 `techniques.harmonic` 带入（缺字段可由源 `fret/string/pitch` 反推，延音终点泛音回填源音）；`HarmonicCandidates` 分别生成自然（品=节点）与人工（品=左手品、节点单记）候选，节点非法/缺失按物理无解；`FretCandidate.soundingMidi/harmonicNode/harmonicKind`，延音/同音检查与编辑界面按实际发声音高；MusicXML 用 `<fret>/<string>` 归一节点并反推人工节点，导出在 `Event.fret` 为空时补 `<fret>`；`HarmonicConstraintTest` 13 例、`MusicXmlHarmonicTest` 8 例，`:core:fingering:jvmTest` 273→286、`:core:musicxml:jvmTest` 67→75；见 `docs/handoff/route-harmonic.md`、ADR-039 | **已对齐（引擎侧与 MusicXML 入口）**。节点 4 按路线加入（详细方案只列 5/7/12）；MusicXML 的 base/touching/sounding-pitch 未换算（书写音高按实际发声音高）；`right_node` 不直接导出、靠再次导入反推；无 `<fret>/<string>` 的人工泛音无解 | 后续：3 品节点、人工泛音是否严格降级、OMR 泛音符号未做；§6.4 空弦软权重仍待做 |
| H-20 | 换把必须在可用时间窗内 | `HardConstraintFilter` 的换把模型：`availableMs = nextOnset - curOnset`，`ratio = required/available`，超阈值拒绝 | 已有（阈值 1.4× 等为初始工程值） |
| H-21 | 时间不够判不可行，不是罚分 | 同上，`checkTransition` 返回不可行，`BeamFingeringSolver` 直接剪枝 | 已有 |
| H-22 | 保留音未释放前手指不得他用 | `BeamFingeringSolver` 在转移时把仍按住音 `augment` 进目标手型；`HardConstraintFilter` 的 tie 检查兜底 | 已有 |
| H-23 | 同一次换把不得跨越超过 7 品，超了必须拆两次并有中间落脚 | 2026-12-16 已落：`ShiftAssessment.exceedsMaxJump` + `HardConstraintKind.LARGE_JUMP_NOT_SPLIT`（`HARD_LARGE_JUMP_NOT_SPLIT`）；相邻两事件簇有效品距 > `largeJumpFrets`（默认 7）且两端手型都有按弦音 → 硬违反，求解器剪枝；中间有事件簇时逐转移检查等价于「拆两次」，不生成虚拟落脚；源/目标全空弦（无按弦锚点）不适用（Lágrima 第 1→2 小节常规写法，反例与裁决见 ADR-040）；恰好 7 品合法，仍计 `isLargeJump` 软代价。`HardConstraintFilterTest` 4 例、`HardConstraintRecheck`/`Test` 新增 H23；`:core:fingering:jvmTest` 286→290、全仓 `jvmTest` 1207→1211；黄金集/十段 route-metrics 逐项不变。见 `route-large-jump.md`、ADR-040 | **已对齐（引擎侧 + 黄金集独立复检）**。`route-metrics` 的 H 列仍只统计 H1–H5/H10–H11；>7 品且谱面没有中间事件簇的转移会判无解 | 后续：工具侧 H-23 计数；H-32 反复一致性与 §6.4 空弦软权重 |
| H-30 | 同一事件簇所有音由同一手型覆盖 | `BeamFingeringSolver` 状态是每个事件一个 `HandShape`，`HandShape` 覆盖该簇全部音 | 已有 |
| H-31 | 每音有且只有一个弦品分配（无解除外） | 事件无合法手型即 `unsolvable`（`FingeringSolverImpl`/`BeamFingeringSolver`），不返回半成品 | 已有 |
| H-32 | 反复展开后同一小节两遍的指法必须一致 | 2026-12-16 已落（引擎侧）：`BeamFingeringSolver` 记录每个 `note_id` 的首次出现，后续出现的 `(弦, 品, 左手手指)` 必须与首次一致，否则在搜索中剪枝（`buildRepeatNeeds`/`repeatRequirementsFor`/`satisfiesRepeat`）；`FingeringSolverImpl.prepare` 改为按 `linear_index` 定位延音/连音端点，连音按「起点 → 下一个出现」配对，修复反复时 `note_id` 覆盖导致延音错位/连音重复；`RepeatConsistencyTest` 4 例（冲突连音无解 + 不同 id 对照、反复逐音一致含右手、反复连音、反复延音），`:core:fingering:jvmTest` 290→294、全仓 `jvmTest` 1211→1215。见 `route-repeat-consistency.md`、ADR-041。2026-12-16 后续批：编辑/局部重算改按 `linear_index` 存取（`resolveLocal` 的旧值/边界手型/代价按位置取；被冻结事件隔开的跨段反复音钉在 `prev`；`FingeringEditSession` 改一个音时更新它的所有出现并保留各遍身份字段），`RepeatEditingTest` 3 例（旧实现 3/3 失败），`:core:fingering:jvmTest` 290→297、全仓 `jvmTest` 1211→1218。见 `route-repeat-editing.md`、ADR-042 | **已对齐（引擎侧 + 编辑/局部重算）**。跨反复边界的连音为近似口径；`prev` 两遍不一致时抛前置条件异常；跨段反复音钉在 `prev`；`route-metrics` 的 H 列仍未纳入 H-32 | 后续：工具侧 H-32 计数；§6.4 空弦按乐句/时值加权；跨反复边界连音按 `pass_number` 分组 |

### 1.4 已确认与路线一致的既有约束

- 右手后置、不参与搜索（F-10）。
- 左手硬约束违反必须为 0：实现以“无可行手型 → 返回 unsolvable”而不是给一个违反解，现有黄金集/引擎测试以此断言。
- 契约 `FingeringAssignment.user_modified` / `locked_note_ids` 对应 `USER_FIXED` 锁定语义；`resolveLocal` 冻结锁定音所在整事件，避免重算改动。
- 空弦软代价与把位分段软张力已有，属于路线说“复用”的部分。

---

## 2. 双谱表排版技术路线 ↔ `core/layout` / `ui` / 批注

### 2.1 算法与坐标

| 编号 | 路线要求 | 现有实现（证据） | 状态与影响 | 建议行动 |
|---|---|---|---|---|
| L-D1 | §3.3 四条硬约束：`eventXs` 唯一横向来源；按 system 取子集；结果是派生物不落库；四类失效条件明确 | 契约 `LayoutResult.eventX` 是唯一入口；内部以 `LayoutColumn` 一列一 x，五线谱与六线谱都从列读（`LayoutModel.kt`）；`LayoutResult.system(index)` 已实现（T-0302），测试 `system_subset_keeps_page_coordinates_and_relative_distances`；`invalidation_reasons` + `invalidate` 四原因已实现；`built_from` 与 `layout_id` 存在 | **已对齐**。注意契约是“每个**印出**事件的 `event_x` 列表 + `eventX(linearIndex)` 映射”，路线写的是“`eventXs` 长度=事件数”。数据结构的表达不同，是契约既有设计（反复只印一遍），按路线 §14 不改 | 保留；文档里补一句“路线 `eventXs` 对应契约 `eventX()` + 每 system `event_x`”的映射 |
| L-D2 | §4.3 最小宽度 `minWidth = max(width5,widthT,MIN_EVENT_WIDTH)`；`widthT` 要算品位位数、圈号、pima、符干；高把位两位数按位置分别算 | 2026-12-16 已落：新增 `MinWidthModel`——`width5 = 符头宽 + 临时记号宽（按契约 `accidental_display` 预留，L-D6 才发射字形）+ 与加线宽 1.7 取大`；`widthT = max(品位数字位数×0.62、圈号字高 1.3、pima 字高×0.8)`（按 L-D8 三区取 max 而非路线字面求和，按 FULL 最坏情况计算以维持 L-D5 的层级不变式）；`minWidth = max(width5,widthT,minimum_event_width_spaces=1.5)`；和弦列对每侧取最宽事件。`SpacingModel.gaps` 改为 `max(最小间距 + 弹性项 × sqrt(Δ四分音符), (minWidth[i]+minWidth[i+1])/2)`，最后一项仍为最小间距；`maximum_note_spacing_spaces` 只封顶弹性项，不封顶宽度下限；两端对齐只放大 gap。`GlyphFactory` 的 pima 宽改用 `pima_width_font_heights=0.8`。`LayoutRules` 1.4.0→1.5.0（新增 3 个字段 + 校验；演奏预设 1.5.0-space2.88mm）、`ENGINE_VERSION` 0.7.0→0.8.0，`layout_id` 追加间距与宽度字段。`MinWidthTest` 11 例（9/12 品宽度、widthT 取 max、和弦取最宽、临时记号预留、加线宽、1.5 下限、半宽和间距、默认间距主导、相邻临时记号加宽、标注层级不变、规则校验）；`:core:layout:jvmTest` 102→113、全仓 `jvmTest` 全绿；视觉回归 10/10 0 px（基线未重出）；iOS arm64 / Android assembleDebug 编译通过；G0 A3 通过（`89d5571` 实现 / `16a7aeb` 测试）；见 `docs/handoff/route-min-width.md`、ADR-047。2026-12-16 L-D6a 补上临时记号真实字形与左右不对称包络：`MinWidthModel.extentsSpaces` + `SpacingModel` 的 `rightExtent[i]+leftExtent[i+1]` 下限（无记号时与对称公式恒等），含临时记号谱面首列统一多让 0.49 space 避开谱号；规则 1.6.0、引擎 0.9.0；`AccidentalGlyphTest` 7 例（含窄间距 L-02 碰撞断言）、视觉 11/11 0 px；见 `docs/handoff/route-accidental.md`、ADR-048 | **已对齐（引擎侧；无临时记号谱面逐像素不变）**：默认 2.0 space 仍大于常规列最大半宽和 1.30 space，品位/圈号/pima 的常规几何不变；把 `minimum_note_spacing_spaces` 调小、或前/后列带临时记号（前一列无记号 + 后一列有记号时实际包络下限 0.59+1.69=2.28）时宽度下限自动接管。2026-12-16 L-D6b 补上符干/符尾宽度：`MinWidthModel` 接收 `ticksPerQuarter` 与有效 `beamedGroups`，逐音符尾时 `width5 += flag_width`、右包络按符干右缘 + flag_width（上符干 1.84、下符干 0.76 space），成杠音符不逐音符尾、不预留符尾宽；符干在符头半宽内、不单列。2026-12-16 L-D6d 补上附点宽度：`Rhythm.dotsOf` 取 `Event.dots`（契约 1.1.0，旧数据 null 按时值保守推断），`dotAdvance = gap + 2×radius + (dots−1)×spacing`，`width5` 相加，右包络取 `max(符头/加线半宽, 符头半宽 + dotAdvance)`；`DotGlyphTest` 断言 1 点 1.86 space、右包络 1.27 space，并验证窄间距下 (1.86+1.18)/2 被包络 1.86 接管。**未做**：装饰音宽度；widthT 的字符宽仍为估算值；通用 L-02 整 system 包围盒断言未加（仅有临时记号列的窄间距断言） | 「高把位密集 16 分」整页/视觉场景未加 |
| L-D3 | §4.3–4.5 时间比例 + 最小间距修正 + 两端对齐；两侧同时落位 | 现有以“列内 onset 差”算间距，`positionColumns` 只按比例拉伸自然间距（不压缩），`breakSystems` 每列一个 x，两侧读同一 `event_x`；`tests/LayoutEventXTest.five_line_and_tab_views_share_the_same_event_x` | **部分对齐**。统一坐标与两端对齐的骨架已有；但理想位置不是严格 `onset/measureDuration × 可用宽`，而是 sqrt 弹性 + 线性拉伸；路线未要求必须时间比例（只说“理想位置”和“按最小间距修正”），需作者确认现有间距模型是否可作为实现 | 保留现有间距模型（已有实测 0.55–0.96 ms 整页与视觉基线）；把“宽度下界”补成显式约束，而不是重写时间比例 |
| L-D4 | §4.4 溢出处理顺序：减小弹性空隙 → 换行 → 缩小字号（不低于下限）→ 允许横向滚动（仅编辑） | `breakSystems` 按 `gaps` 贪心装箱；整小节放不下时**宁可超宽**也不拆小节（延音链优先，`LayoutModel.breakSystems` 注释 2）；没有字号缩小、没有横向滚动、没有编辑模式开关 | **部分对齐**。换行有；“缩小字号/滚动”没有。当前设计把延音链不拆与整小节作为最高优先级，这比路线流程更保守 | 保留“不拆延音/不拆小节”；新增“字号缩小/横向滚动”前需设备侧确认。作为设计差异记录 |
| L-D5 | §6.4 默认不显示品位数字；`FULL`/`PERFORMANCE`/`MINIMAL`/`NONE` 四档标注；`needsFretLabel` 决定例外处标数字 | 2026-12-16 已落**引擎侧**：新增 `AnnotationLevel` 枚举作为 `ScoreLayoutEngine(rules, annotation)` 构造参数（默认 `FULL`，无契约变更），`GlyphFactory` 按档过滤 `string_line`/`fret_number`/`left_finger`/`right_finger`（`NONE` 连小节线也只画到五线谱末线）；四档 `event_x`/断行/分页/system 高不变；`layout_id` 含层级、`ENGINE_VERSION` 0.5.0；见 `docs/handoff/route-annotation.md`、ADR-044；2026-12-16 **平台接入**：`ScoreDocumentBuilder.build/buildEditHost/rebuildDocument` 增 `annotation` 参数、App 产品默认 `PERFORMANCE`（引擎默认仍 `FULL`），`ScoreEditHost.setAnnotationLevel` 用同一份指法重排整页+演奏模式；App 有平台偏好存储、设置页四档、看谱工具栏「标注·X」循环切换、编辑模式强制 `FULL`、启动参数 `--annotation-level`；模拟器四档与设置页截图；见 `route-annotation.md` §7 | **已对齐（引擎侧 + App 入口）**：默认 `PERFORMANCE` 已在 App 生效（视觉回归 10/10 不变，四档截图）；`MINIMAL` 的「只留把位」已由 L-D9 的 `position` 字形补上（`route-position.md`，模拟器 minimal 截图）；`NONE` 保留 TAB 竖向空白、不重排页 | L-D8 纵向分区、L-D4 纯五线谱重排另开批次；点按切换与偏好写入路径未在模拟器点验 |
| L-D6 | §5.3/§6.2 五线谱与六线谱侧的横向需求：临时记号、附点、符干、符尾、小节线、谱号、符头、加线、品位数字、圈号、pima 全部进入字形与宽度 | 现有 `GlyphFactory` 只发射 `staff_line`/`string_line`/`ledger_line`/`barline`/`clef`/`notehead`/`rest`/`fret_number`/`left_finger`/`right_finger`；**没有**临时记号、附点、符干、符尾、符杠、连音线、连音线弧、力度、拍号/调号等字形。`ui/SystemPainter` 的 `when (glyph.kind)` 也只绘制这些类型（2026-12-16 L-D6a 已新增 `accidental`：契约 wire 文本、SMuFL E260–E264、四档层级都发射；其余仍未发射） | **部分对齐（L-D6a..L-D6f 已落）**：2026-12-16 L-D6b 新增 `stem`/`flag`/`beam` 三种开放 kind：`RhythmModel` 由 `duration_tick` 推时值（附点向下取整）、显式/组/默认方向，二分/全音符 `notehead.text="half"/"whole"` 由渲染层画 Bravura 二分空心符头（全音符复用二分符头，无符干）；逐音符尾按杆端对齐、符杠按有效 `beam_group_id` 成组（主杠全组、次层只覆盖需要的连续列、单列短桩），符杠组加入断行禁断；`stem`/`flag`/`beam` 进渲染层 `when`，NONE 层级仍发射；符尾宽进 `MinWidthModel`；规则 1.7.0、引擎 0.10.0（`docs/handoff/route-rhythm.md`、ADR-049）。2026-12-16 L-D6c 补上延音线/连音线弧：引擎全局收集音符锚点后追加 `tie`/`slur`，同 system 连两端符头、跨 system 画行尾/行首半弧与中间行弧；盒 + `text`（`u/d:<左>:<右>`）二次贝塞尔编码，渲染层 24 段折线；规则 1.8.0、引擎 0.11.0（`route-arcs.md`、ADR-050）。2026-12-16 L-D6d 补上附点：契约 1.1.0 新增可选 `Event.dots`（0=无、1..N=印刷附点数、null=旧数据，RFC-2026-004）；`Rhythm.dotsOf` 显式优先、null 按时值保守推断；`GlyphFactory` 在符头/休止符右侧发 `dot`（线上音上移半 space、复点按中心距排开、NONE 仍发）；`MinWidthModel` 把附点计入 width5/右包络、间距下限生效；`SystemPainter` 按字形盒画实心圆；规则 1.9.0、引擎 0.12.0（`route-dots.md`、ADR-051）。2026-12-16 L-D6e 补上休止符时值字形：`Rhythm.restValueOf` 按时值 + 内部小节时长识别全小节休止（2/4、3/4、6/8 也画全休止符），`GlyphFactory` 发 `rest.text=whole/half/quarter/eighth/sixteenth/thirty_second/sixty_fourth`，`SystemPainter.drawRest` 按 SMuFL 原点落笔（全休止符第四线、二分坐中线、短休止符按字体轮廓伸展）；规则 1.10.0、引擎 0.13.0（`route-rests.md`、ADR-052）。2026-12-16 L-D6f 补上斜符杠：`GlyphFactory` 按首末列符干外缘期望值倾斜，斜率夹到规则上限；中间音约束整组平移，符干/主次符杠共线；`beam.text="s:<千分比>"`（null 仍水平），`SystemPainter.drawBeam` 用粗线画斜带；规则 1.11.0、引擎 0.14.0（`route-beam-slope.md`、ADR-053）。2026-12-16 L-D6g 补上装饰音：同一 onset 的装饰音独立成列排在主音前（和弦连续同 `chord_id` 共列），小符头 `notehead.text="grace:<千分比>"`、缩短符干、`grace_slash` 开放 kind；`MinWidthModel` 按小符头/斜杠包络且不套普通最小宽度；`SystemPainter` 按 token 缩放、按盒画斜线；规则 1.12.0、引擎 0.15.0、`RenderRules` 1.2.0（`route-grace.md`、ADR-054）。仍缺：力度、调号/拍号、128 分及更短休止、符杠缺口、装饰音类型/符尾 | 128 分及更短休止、符杠缺口、装饰音类型/符尾；调号/拍号另批；**L-D6 仍部分对齐** |
| L-D7 | §6.4 伸展、横按特殊指位、保留音非递增处必须显示品位数字；空弦不显示 | 2026-12-16 已落：`FretLabelPolicy` 三条例外由同一判定式覆盖（`fret != position + left_finger − 1`），空弦恒 false，`PERFORMANCE` 只在这些音上发 `fret_number`；`FULL` 仍全标（含空弦 `0`，校对模式）；见 `docs/handoff/route-annotation.md`、ADR-044；2026-12-16 App 接入后默认 `PERFORMANCE` 在模拟器默认页验证（自然位置与空弦的品位数字消失、圈号与 pima 保留；`assets/ios-annotation-performance-2026-12-16.png`） | **已对齐**：横按本身（食指在把位品）不标、横按上的伸展音标；保留音按当前把位失配判 true；无指法时保守全标；默认 `PERFORMANCE` 截图已复核（只有圈号+pima、无自然位置数字）；2026-12-16 L-D9 批已补把位号并把公式统一到物理把位（`position=0` 的按弦音改为补标品位，五首共 23 个），演奏视觉截图见 `route-position.md` §5 | 仍有极端高音+把位号的系统间距限制（§4.3）；若指法 `position` 缺失/错误会退化为全标 |
| L-D8 | §6.5 右手 pima 位于六线谱下方（上方被左手圈号占用）；§7.4 纵向三区 `ABOVE_TAB`/`TAB`/`BELOW_TAB` 互不侵占；L-12 标记距最近弦线 ≥0.3 倍字号；L-13 三区不重叠 | 2026-12-16 已落：`VerticalZones.kt`（`TabZone` + `TabVerticalZones` 三区边界；gap = `tab_marker_gap_font_heights` 0.30，构造期校验 ≥0.3 倍字号）；`GlyphFactory` 把左手圈号统一锚在首线之上（保留 = max(0.3 倍字号, 首弦有品位数字时 0.5 倍字号)）、pima 统一锚在末线 + gap 之下、品位数字仍居中；**同列同指号只画一次**（横按去重），不同指号向上叠；`VerticalAvoidance` 按区 `boxBounds` 限制并**按区**维护优先级让路（上方丢圈号不再连带丢下方 pima）；`VerticalSpacing.kt` 按行计算所需 gap = 最低符头盒底 + 不同圈号数×字号 + 首线保留，`ScoreLayoutEngine` 按行使用并按实际 pitch 顺序分页（默认 gap 与原 `index/capacity` 逐位一致）；`LayoutRules` 1.3.0→1.4.0（演奏 1.4.0-space2.88mm）、`ENGINE_VERSION` 0.6.0→0.7.0，`layout_id` 加 gap 字段与 system `y_top/y_bottom`；`VerticalZonesTest` 8 例 + `LayoutAvoidanceTest`/`LayoutLedgerLineTest`/`LayoutContractEdgeTest` 更新，`core:layout:jvmTest` 94→102、全仓 `jvmTest` 全绿；视觉基线十张重出后 10/10 全 0 px；见 `docs/handoff/route-tab-zones.md`、ADR-046 | **已对齐（引擎/渲染层；视觉基线已重出）**：默认 20 字形/列以内圈号全部放得下（低音区 + 圈号按行加高 gap）；BELOW_TAB 下留白固定 2 space 只放一行 pima，和弦里第 2 个及以后 pima 丢弃并记账；同指号去重后圈号只挂该列第一个事件的 `event_linear_index`；自适应高度会改变含低音+圈号行的分页；层级切换不改变 gap/分页 | BELOW_TAB 多行 pima、按行动态下间距、纯五线谱重排（L-D4）另开批次；`position` 与上方高音/加线统一避让（L-D6/L-D9）；真实演奏者可读性复核未做 |
| L-D9 | §7.3 把位号只在换把处标注，大写罗马数字，标在第一个事件簇正上方（五线谱之上） | 2026-12-16 已落：`PositionLabelPolicy`/`PositionLabelPlanner`（物理把位 `max(1,position)` 判换把；0↔1 同属第一把位；全空弦列不是把位；曲首/换把/跨行行首标，同一把位不重复；1..19 大写罗马数字）；`GlyphFactory` 发 `position` 字形（开放 kind，不改契约；x 中心 = `event_x`；y 在五线谱之上并避开重叠符头/加线，`position_label_gap_spaces` 0.40 space）；`ui/SystemPainter` 新增 `drawPosition`；`AnnotationLevel.showsPosition`（FULL/PERFORMANCE/MINIMAL 有、NONE 无）；`FretLabelPolicy` 同步用物理把位；`LayoutRules` 1.3.0、引擎 0.6.0。见 `docs/handoff/route-position.md`、ADR-045 | **已对齐（引擎 + 渲染 + App 显示；默认 `PERFORMANCE` 模拟器截图复核）**：极端高音（记谱 E6）的换把号可能进入上一行 TAB 下方留白（未改系统间距）；把位号宽度按字符估算、不推挤相邻列；曲首标初始把位与 `position=0` 按弦音补标品位是 ADR-045 的决定，待演奏者确认 | 后续在 L-D8/L-D6 的纵向分区与上方标记避让里统一处理极端高音；真实乐谱密度复核 |
| L-D10 | §11.3 测试场景：高把位密集 16 分、四音和弦全标注、带临时记号和弦、三声部交织、部分横按+伸展、四种标注层级、竖屏↔演奏模式来回 | 2026-12-16 补了四种标注层级（`AnnotationLevelTest` 9 例）、`needsFretLabel`（`FretLabelPolicyTest` 6 例）、把位号（`PositionLabelTest` 14 例）与 L-D8 三区（`VerticalZonesTest` 8 例：单列三区、5/6 弦统一上方、三区边界、低音 G3 自适应 gap、四音和弦全标注、同指号去重、64 小节自适应分页、规则下限）与 L-D2 最小宽度（`MinWidthTest` 11 例：9/12 品宽度、widthT 取 max、和弦取最宽、临时记号与加线宽、1.5 下限、半宽和间距、默认间距主导、相邻临时记号加宽、标注层级不变、规则校验）；原有覆盖：五线谱/TAB 共 x、system 子集、PAGE/PERFORMANCE/SPREAD 断行与坐标、16 个视觉用例（L-D6a `11-accidentals`、L-D6b `12-rhythm`、L-D6c `13-slur-across-systems`、L-D6d `14-dots`、L-D6e `15-rhythm-rests`、L-D6g `16-grace-notes`）、避让、加线、多声部列共享、反复只印一遍；新增 `RhythmGlyphTest` 26 例（时值/方向/空心符头/符尾/符杠/无效组回退/断行禁断/宽度包络/斜符杠）、`GraceGlyphTest` 9 例（装饰音独立列/小符头/符干/斜杠/间距/和弦）、`ArcGlyphTest` 10 例、`DotGlyphTest` 8 例与 `RendererContractTest` 的符尾杆端对齐/弧重建/附点圆心/斜符杠，以及 `RestGlyphTest` 10 例（休止符时值 token、全/二分原点、全小节休止、规则字段）；缺：两位数品位密集 16 分的整页/视觉场景（宽度模型与符杠已有单元测试）、三声部交织、临时记号相邻二度的横向错开、带临时记号和弦的视觉场景、部分横按+伸展、模式切换的可逆坐标、装饰音类型/符杠缺口/系统上留白 | **部分对齐** | 按场景表逐项补测试；L-D2 最小宽度已落（宽度模型 + 11 例，`route-min-width.md`）；L-D6a 临时记号已落（`route-accidental.md`）；L-D6b 符干/符尾/符杠已落（`route-rhythm.md`，第 12 个视觉用例）；L-D6c 延音线/连音线弧已落（`route-arcs.md`，第 13 个视觉用例）；L-D6d 附点已落（`route-dots.md`，第 14 个视觉用例）；L-D6e 休止符时值已落（`route-rests.md`，第 15 个视觉用例）；L-D6f 斜符杠已落（`route-beam-slope.md`，`RhythmGlyphTest` +5 与 `RendererContractTest` +1，`12-rhythm`/`14-dots` 基线重出）；L-D6g 装饰音小符头/符干/斜杠已落（`route-grace.md`，`GraceGlyphTest` 9 例与 `RendererContractTest` +1，新增 `16-grace-notes`）；再补装饰音类型、高把位密集 16 分整页场景、三声部交织与四音和弦加临时记号 |

### 2.2 与交互的坐标同步

| 编号 | 路线要求 | 现状 | 状态 |
|---|---|---|---|
| L-I1 | 游标位置直接取 `eventXs[eventIndex]`，不自行计算 | `App.kt` 光标读取 `document.layout.eventX(linearIndex) * scale`；`ScoreDocument` 与 `ui` 注释明确横向只走 `eventX`。测试/文档见 `docs/handoff/annotation.md`、`LayoutEventXTest` | **已对齐** |
| L-I2 | 批注存“归属元素标识 + 相对偏移”，不存屏幕坐标；缩放/滚动/翻页/切模式偏差 <1 逻辑像素；锚点消失降级到小节 | iOS `AnnotationModel` 以 `glyphId + glyphKind + glyphEventIndex` 为锚点、偏移为逻辑像素；`AnnotationCodec` 的 `MSA1` 没有屏幕绝对坐标；`AnnotationStore` 持久化；14 条 `AnnotationTest` 覆盖锚点/缩放/变换/锚点失效；`docs/handoff/annotation.md` 记录截屏 | **部分对齐（平台范围）**。核心逻辑在 `ios/app` 公共代码，但 Android/鸿蒙外壳没有对应批注层；`AnnotationModel.resolve` 失锚时返回 null，现有 `AnnotationAnchors` 只统计 lost、不画，**没有**“降级到小节并提示”的路径（现有测试只覆盖失锚计数/不猜测）。iOS 覆盖见文档，真机/Apple Pencil 未测 |
| L-I3 | 编辑后局部重排，受影响范围最小化；拖动锁定保护；16 ms 内反馈 | 契约 `resolveLocal` 按 dirty 窗口 ±2 谱面小节重算；锁定音整事件冻结；`FingeringSolverImpl` 说明“找不到可行解则回退 prev”，因为契约无无解出口。16 ms 级拖动反馈未在 UI 真机测 | **部分对齐**。局部重算有；实时拖动反馈与冲突高亮没有证据 |

### 2.3 契约 / 冻结项冲突（不直接改）

| 编号 | 发现 | 影响 | 处理 |
|---|---|---|---|
| C-1 | 契约 `OmrOptions.detect_tab: Boolean = true` 仍存在，且 `contracts/idl/OmrEngine.md` 仍写着“五线谱与 TAB 独立识别、交叉校验”“不丢 TAB” | 与详细方案 v1.3 §6.3.1、ADR-012（TAB 不识别）**语义冲突**；任何按契约默认值实现的调用方都会误以为要检测 TAB。当前 `core/omr` 已移除 TAB 识别，只保留涂白跳过 | **待 RFC/契约 PATCH**：把 `detect_tab` 标废弃或改默认 false，并同步契约说明与符合性测试。本次不动契约；已在 `docs/handoff/route-alignment.md` 记录 |
| C-2 | `OmrEngine.md` 手写指法条款要求 `is_handwritten_fingering == true` 不得写入 Score 指法 | 新路线明确不通过原图 TAB 取指法、仅从五线谱取原谱指法（§6.3.2），且 `FingeringSource` 用三值；契约的 `ORIGINAL_PRINT/IMPORTED/AUTO/USER` 与“手写不写入”条款需要重新对齐 | 待作者/A0 确认是否保留“手写指法不写入”；当前 OMR 尚未接 `Score` 写入路径，不影响现有测试 |
| C-3 | 排版路线 `AnnotationLevel`、`needsFretLabel`、`DisplayMode`(PAGE/PERFORMANCE/SPREAD)、`GlyphOwner`、`layer` 在契约中没有对应字段；现有契约用 `LayoutMode`、`event_x` 列表、`Glyph.kind` 字符串 | 2026-12-16 已裁决（ADR-044）：`AnnotationLevel` 做成 `core/layout` 的排版构造参数（**不扩契约**）；`needsFretLabel` 由 `FretLabelPolicy` 从 `(fret, position, left_finger)` 推导（F-D3）；`DisplayMode` 继续映射到现有 `LayoutMode`；`GlyphOwner`/`layer` 暂不引入，靠 `Glyph.kind` 与字形顺序 | **已裁决（不需要契约 PATCH）**：功能由排版层提供；`contracts/` 未动、快照未变、`LayoutOptions` 不加字段。代价是上游（指法/OMR）拿不到该布尔值、界面切换层级需重排。把位号（L-D9）继续走开放 `Glyph.kind = "position"` + `Glyph.text`，不扩契约 |
| C-4 | `FingeringSource` 契约值 `ORIGINAL_PRINT` 与路线 `ORIGINAL_FINGERING` 名称不同；契约另有 `AUTO/USER/IMPORTED` 四值，路线只有三值 | 枚举值不等价映射会产生歧义（尤其 `IMPORTED` 对应路线哪一类） | 契约不改；在适配层定义：`ORIGINAL_PRINT → 原谱指法`、`AUTO → ALGORITHM`、`USER → USER_FIXED`、`IMPORTED → ALGORITHM`（导入文件指法按“非识别”处理），并由作者确认 |

---

## 3. 结论与接下来的实现顺序（建议）

**能直接判定、不需要再问的：**

1. 数据结构差异全部按既有契约走映射（F-D1..F-D6、L-D2/L-D3 的契约表达、C-4 映射），不改 `contracts/`；
2. 坐标唯一来源、游标、批注锚点已对齐，保持；
3. 右手后置、空弦软代价、`TensionModel` 分段软代价保留；
4. 束宽维持 64（F-09 优先于路线 §6.5 的初始值 8），但记录作者需改路线文本或解除 F-09；
5. 明确未对齐且以路线为准的算法项：乐句切分、旋律优先、趋势、10 段回归集；排版侧：`minWidth` 宽度约束、pima/圈号纵向分区、把位号、附点、符杠缺口、装饰音类型与系统上留白。按把位分段的硬伸展已于 2026-12-16 落地（F-09/H-11，`route-stretch.md`）；§6.4 空弦乐句语境同日落地（`route-open-string.md`、ADR-043）；H-08 滑音种类消费与 H-23 大跳硬违反同日落地（`route-large-jump.md`、ADR-040）；标注四档与 `needsFretLabel` 已落排版引擎侧并接入 App（默认 `PERFORMANCE`，`route-annotation.md` §7、ADR-044 补记）。

**需要作者/A0 裁决（现有冻结项或契约冲突）：**

- F-04 束宽 8 vs F-09 64；
- F-02 三阶段 vs 详细方案 §7 的整体手型束搜索（新路线说以本路线为准，但会改变已标定的黄金集基线）；
- C-1 `OmrOptions.detect_tab` 与 TAB 识别条款的契约清理；
- ~~C-3 `AnnotationLevel`/`needsFretLabel` 是加契约还是排版推导~~ → 已裁决：排版选项 + 排版层推导（ADR-044，2026-12-16）。

**下一步（按依赖排序）：**

1. 先在 `docs/handoff/route-diff.md` 的基础上补十段回归集与指标脚本（F-07/F-08），否则改动算法无法判断回归；指标脚本已落 `score-lint route-metrics`，十段回归集已建在 `core-test/route-segments/`；实测与边界见 [route-metrics.md](route-metrics.md)；
2. 排版侧：`needsFretLabel` 推导与 `AnnotationLevel` 已落引擎侧（`route-annotation.md`）并接入 App 层级切换；把位号（L-D9）已落（`route-position.md`）；L-D8 纵向三区 + 按行自适应 gap 已落（`route-tab-zones.md`）；L-D2 最小宽度已落（`route-min-width.md`：`MinWidthModel` + `SpacingModel` 间距下限；视觉 10/10 0 px）；基础字形 L-D6a 临时记号已落（`route-accidental.md`）；L-D6b 符干/符尾/符杠与空心符头已落（`route-rhythm.md`；视觉 12/12 0 px，旧 11 张按新规则重出）；L-D6c 延音线/连音线弧已落（`route-arcs.md`；视觉 13/13 0 px）；L-D6d 附点已落（`route-dots.md`；视觉 14/14 0 px，旧 13 张未变）；L-D6e 休止符时值已落（`route-rests.md`；视觉 15/15 0 px，旧 14 张未变）；L-D6f 斜符杠已落（`route-beam-slope.md`；视觉 15/15 0 px，旧 13 张未变）；L-D6g 装饰音小符头/符干/斜杠已落（`route-grace.md`；视觉 16/16 0 px，旧 15 张未变）；下一步纯五线谱重排（L-D4）；
3. 指法侧先做乐句切分 + 趋势（F-01/F-03，不改变手型搜索核心），再做旋律优先（F-02）——F-01/F-03 已于 2026-12-16 落地初版（部分/已对齐，见 §1.1 与 `route-phrases.md`）；F-06 诊断同日落引擎侧/工具侧（`fingering-diagnostics.md`）；F-02 阶段 B/阶段 C 软锚点同日落地初版（部分对齐，`route-melody.md`），声部角色已填上（黄金集 276/50/43/0）；
4. 契约清理（C-1/C-2/C-3）走 A0 的 PATCH/RFC，不与算法改动混在一个提交里。
