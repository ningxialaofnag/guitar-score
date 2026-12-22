# v32 符号事实对冻结 LineResult 的字段适配：属性值只有形状，柱标/结括号/括号组没有现有结构化字段

2026-12-22。计划出处：`ROUTE-v2.3` §37 下一步；V21-203。只读综合 v29 矩阵、v30 调号/谱号审计、v31 剩余符号审计和当前冻结 `RecognitionContracts.kt` / `line-result.schema.json`。没有运行 detector/模型/PDF，没有改契约、桥接、阈值、规则/引擎或产品，没有写 `LineResult`、`Score`、`MusicXML`、`AcceptedPage` 或证据包。

## 1. 结论

**本轮 7 组事实，0 组现在可仅凭 raw 直接写冻结 `LineResult`。** 两类 `clef`/`key` 只有最终属性对象的字段形状，且各有未决/未证；`barre`、三连音括号组、`volta` 结尾没有现有结构化承载；`event.tech`、`RecognitionMeasure.texts[]`、`unknownSymbols[]` 都不能冒充这些结构。`octave_8a` 在 v31 已证 23/23 是柱标误报，没有有效八度线可写，`clef.octave_change` 与 `RecognitionEvent.octave` 也都不承载八度线跨度。

**待用户的契约决定（仍归既有 Q-01，不新增编号）**：若要把横按柱标（位置/连续范围/续行）、三连音括号组、反复结尾 volta、未来真实八度线写进 `LineResult`，需要由 A0 在 Q-01 下提 RFC 新增结构化字段/语义；本轮不私改。S5 的 `ScoreAssembler`、`AcceptedPage`、`RecognitionEvidence` 持久化仍归 Q-02，不在此轮做也不造假数据。Q-03–Q-05 不变。

## 2. 冻结契约实际读回

`build_symbol_field_fit_v32.py` 直接读当前 schema 并断言下列字段/枚举存在、断言没有以 `barre`/`volta`/`ottava`/`octave_line`/`octave_shift`/`ending`/`span_end`/`tuplet_group`/`barre_position` 命名的字段（失败即停，避免契约变动后沿用旧结论）：

| 现有字段 | 冻结 schema 能存什么 | 不能存什么 |
|---|---|---|
| `LineResult.clef` / `RecognitionMeasure.attributes.clef` | `sign` G/F/C、`line` 1..5、`octave_change` -2..2（必填整数） | 逐谱号字形 bbox/conf；独立八度变化的可见证据；35个候选字形清单 |
| `LineResult.key` / `attributes.key` | `fifths` -7..7、`mode` major/minor/null | 38组调号的证据清单、组bbox、placement/courtesy、多组调号作用域；无mode真值时不能填major/minor |
| `RecognitionEvent.tuplet` | 单事件的 `{actual,normal}` 整数对 | 括号组id/范围/bbox、包含哪些事件、括号-数字父关联、组内 onset/duration/voice/tick |
| `RecognitionMeasure.barline_end` | `single/double/final/repeat_forward/repeat_backward/none/unknown` | 第1/第2结尾编号、括号起止/覆盖范围、反复次数/D.C./Fine路线 |
| `RecognitionEvent.tech` | `string|null` 单事件自由字符串 | 跨多音/多小节的柱标跨度、位置/线端、父子/括号关系；不能把错类 `octave_8a` 改名塞入 |
| `RecognitionMeasure.texts[]` | `id/kind/text/bbox/confidence`；kind 含 `instruction`、`other` | 文字所指的柱标/括号语义和范围；raw没有text类、没有可用模型置信、没有 normalized bbox；把 `1.`/`2.` 放进去只保留字面字 |
| `RecognitionMeasure.unknownSymbols[]` | `id/bbox/description/confidence` | 结构化类型/父关联/范围；`description`只是自由文本，不能作为契约化柱标/volta字段 |
| `RecognitionEvent.octave` | 最终音高八度 0..9 或 null | 八度位移线起止/方向/跨度；不能因 raw 误报改事件八度 |

## 3. 七组事实逐项适配

| 事实（来源） | 独立可见数量 | 现有字段承载判断 | 当前可写/登记 |
|---|---:|---|---|
| 谱号字形（v30） | 35 个 Type3 `&`；35个系统每系统1个；raw `clef_G2` 35/35命中、IoU .7735–.9268 | **形状部分够**：可形成 `sign=G,line=2` 属性候选；`octave_change` 必填但 v30 只证 `&` 字形，未独立赋其八度变化；对象不留每框证据 | raw不能直接写完整 `Clef`；不改契约 |
| 调号组（v30） | 38组=35系统首+3末尾预告；102个`#`+1个`n`；35个系统首 raw类计数35/35正确；整体37/38 | **形状部分够**：35个系统首的有效 `#` 数1/2/3/4可作正 `fifths` 数值候选，`mode` 可空；3个末尾预告不能当新系统首调号，raw框不完整/一个`##n`数错；没有38组证据清单/放置字段 | D-070–D-072，raw不能直接写入 `key`；不改契约 |
| 横按柱标（v31） | 24条虚线柱标=21带局部罗马数字+3本系统无局部标签；13个右钩；raw `octave_8a` 23条其实是柱标，0条有效八度；p005-s05的`II`柱标无任何raw框 | **无现有结构化字段**：`tech`是单事件自由文本，无多音跨度/品数/左右端；`texts`至多放罗马数字字面字但无柱标父/范围，且无raw文字类；`unknownSymbols`只是通用框；`clef.octave_change`不可挪用 | D-073/D-074/D-075；待 Q-01 RFC（若要写入） |
| 三连音短括号（v31；v23/29） | 3个括号、6个端，p001-s04；每括号内一个印刷数字3（20个数字总数中3个在短括号内）；raw `spanEnd_*` 6/6命中这6端但混三类父 | **逐事件够、组结构不够**：`event.tuplet(actual,normal)` 只能逐事件；无 group id/bbox/包含事件/括号父；normal与整组比例未证，组内 onset/duration/tick未证；6端点无父id不能直接分配给事件 | D-058/D-075；语义未证；待 Q-01/RFC（若要组字段） |
| volta结尾括号与数字（v31） | 2个括号、4个端、2个印刷 `1.`/`2.`，p004-s02；raw `spanEnd_*` 4/4命中括号端但无父id；raw ending 2/2命中数字且无父字段 | **无现有结构化字段**：`barline_end`只有基本反复线枚举，没有 ending编号/括号范围/播放路线；`texts`可放字面`1.`/`2.`但无括号父/语义，且raw无text类/无normalized bbox/无模型conf；`unknownSymbols`只是框 | D-075，反复次数/路线未证；待 Q-01 RFC（若要写入） |
| 八度位移 8va（v31） | 0条有效raw `octave_8a`；23/23是柱标；六页非音乐文字 `8va/8vb/8a/8b/ottava/loco` token=0 | **没有有效事实**；`RecognitionEvent.octave` 是最终音高整数，不是线；`clef.octave_change` 是谱号属性，不是中途8va/8vb跨度；schema无 `octave_line`/位移字段 | 不写；若未来有真8va且要结构化，走既有Q-01/RFC |
| 印刷符号字面文字（v31/v20） | 21个罗马数字（V9/II4/X3/IX2/IV2/VII1）+2个`1.`/`2.`；raw无text类；v31只有PDF页点框 | `texts[]` 形状能存 `kind=instruction/other` 的字符串/框/confidence，是**字面文本容器**，不是barre/volta语义；缺raw文字检测、缺 `line_crop_normalized` 框转换、缺可报告置信 | 可留适配结论，不能从现有raw写出这23个文字 |

矩阵汇总：**7行**；仅属性对象形状但不完整 **2**（clef/key）；需新结构化契约字段才可表达的事实 **4**（barre/tuplet bracket/volta/octave line）；字面文字容器专项 **1**。`现有字段直接可写raw→LineResult 的可写行=0`。这是字段适配结论，不是产品失败率或新数值准确率。

## 4. 对 v29 矩阵的只读覆盖

- v29 的 `clef_key_attributes=unverified`：v30 已补到可见字形/组级，但 D-070–D-072 及 mode/作用域/放置问题未消，仍不能直接入 `LineAttributes`。
- v29 的 `tuplets=unresolved_semantics`：v31 增加 3 个短括号/6端几何；逐事件 ratio/组范围/onset/tick 未变，不能写 `event.tuplet`。
- v29 的 `texts=blocked_missing_detector`：v31 找到21罗马数字+2结尾数字的PDF可见字面值，raw仍无text类、无可用normalized bbox/conf，仍不能直接写。
- v29 明列的非阻塞后续两项（clef/key 独立字形；其余 octave_8a/spanEnd/ending 已查）均已由 v30/v31 完成；没有因 v32 自动开 S5 或改契约。其他未独立审计的 raw 类不属于 v29 那两项清单，不在此矩阵冒充已核验。

## 5. 复现与哈希

```bash
D=docs/recognition-v2.1/evidence/route-detector-2026-12-22-v32-symbol-field-fit
python3 "$D/build_symbol_field_fit_v32.py" --out "$D/symbol-field-fit-v32.json"
```

脚本在两个异路径输出各跑一次，与仓库 JSON `cmp` 逐字节相同，两次之间也相同。SHA-256：

- `build_symbol_field_fit_v32.py`：`eb34bbc25bf3a72df399fad392315c6ccbb24776dd908db74d2affa282032a49`
- `symbol-field-fit-v32.json`：`a0e4105ffb5424ff119eaa6e751c7bfb9d56e4370e2969663b3f9581ae579929`

## 6. 收尾

- **计划出处**：`ROUTE-v2.3` §37 下一步；V21-203。
- **完成项**：按当前冻结 schema 读回 `LineResult` 字段，对 v30/v31 的 clef/key、柱标、三连音短括号、volta结尾、八度线、印刷字面文字做 7 行只读适配；明确现有属性字段仅能承载部分最终属性值、字面文本不等于语义、所有结构化新符号事实缺字段，raw→LineResult 可写行0；对 v29 矩阵只读覆盖；脚本/JSON异路径复现。
- **新登记的问题**：本轮无新增缺陷编号（不新增实现/契约问题；引用既有 D-070–D-075 及 Q-01/Q-02）。新暴露的待用户事项：是否/何时由 A0 在既有 Q-01 下 RFC 新增 barre/volta/三连音组（及未来八度线）结构化字段；未决定前只留证据，不私改契约。
- **下一轮计划项**：仍在 V21-203，对 v20 raw 尚未独立审计的演奏法/装饰记号类做只读 PDF 字形/几何清点，优先 `artic_acc`12、`artic_stacciss`4、`artic_ten`1、`fermata`1（共18行）；随后再处理 `accid_*`65行候选；只登记、不改阈值/契约/桥接/Score，不跳 V21-501。
