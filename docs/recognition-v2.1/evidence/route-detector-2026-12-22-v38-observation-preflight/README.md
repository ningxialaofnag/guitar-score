# v38 Q-01 观察项预演：草案类型能承载部分值，当前 0/8 类有完整可诚实填充对象

> **v39/D-086 更正**：`accidental.observed_truth` 中 inline 71（含 flat15）应改为 **56（sharp41/natural8/double_sharp7/flat0）**；`missed_true_inline` 由 21 改 **6**，raw 召回改 **89.2857%**。15 个 `å` 是 v25 已证的 grace 短符干顶端 aring 装饰，不是 flat。**0/8 类可独立诚实填充的结论不变**（56 个真变音号仍全部缺 `event_ids`）；本目录原报告不改，见 [v39 纠正审计](../route-detector-2026-12-22-v39-aring-flat-correction/README.md)。

2026-12-22。计划出处：`ROUTE-v2.3` §43 下一步（Q-01 未批前只读复核）、`V21-203`、`V21-ROUTE-DECISION-BRIEF.md` Q-01。只读消费 v37 非权威草案及 v16/v20/v24/v25/v26/v31/v33/v34 已入库证据；没有改契约、KMP、产品、阈值、模型或桥接，没有写 `LineResult`、Score、MusicXML、`AcceptedPage`、`RecognitionEvidence`。

## 1. 交付物与运行

- `build_observation_preflight_v38.py`：标准库脚本，读取实际 v37 草案的 `$defs`，断言八类观察项的 required 字段与 v37 schema 精确一致，再逐类核对现有审计中的真实对象/raw 字段/缺项。
- `observations-preflight-v38.json`：机器报告（一行 JSON）。脚本两次运行及复制到异路径运行，报告逐字节相同。报告 SHA-256 `f4a13c24b5f7432b38d8a83a8edfce1de546b8627ec1029959c487af3a6f5382`，脚本 SHA-256 `8b39bfd38affb6cf09c858f89413a09671c595e45e1b25d293ae4b030a3ec173`，v37 草案 schema SHA-256 仍为 `b3a65065e0a91f9839c05474f4f769373a50a532ac67575129a7f4f4f8fe1720`（未改）。

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v38-observation-preflight/build_observation_preflight_v38.py
```

## 2. 逐类结果

**0/8 类**能从现有 raw 输出 + 已独立核验的证据组成一个字段全部诚实的 `LineResult 1.1` 观察项；`total_complete_objects_claimable=0`。这不否定 v37 的 schema 可行性：多数**标量值**在草案允许域内，但对象级字段仍有下列缺项，不能把缺项凑成 `0`/`1.0`/占位 event id。

| kind | 已独立核验可见对象（Sor 六页已见集） | 现有 raw / 缺口 |
|---|---|---|
| `accidental` | 71 个 inline 字形：sharp 41、natural 8、flat 15、x 形 double_sharp 7；草案 glyph 枚举都能映射 | raw 65 行中 50 行命中真实字形（15 假、漏 21）；50 行有真实同类 `raw_conf`/框，但 v34 只做字形锚点，**没有 event 关联**；`event_ids`（必填≥1）缺 |
| `stem` | 1088 个单时值位置、2 个叠印位置各 up+down（4 个 stem 上下文）、17 个 grace 短符干；方向值 up/down 在枚举内 | raw 没有 stem 类/框；`stem_dir` 只是 note 行属性。1088 单值中 637 有正确方向、451 缺（另有 6 个无位置 raw 行有方向）；2 个 `both` 不能填单个 direction，需拆两项；无 stem 自己的 bbox/置信分/已接受 event id |
| `finger_left` | 118 个印刷数字 1、23 个圈数字（2×2、3×13、4×6、5×2） | raw 无 fingering 类；v33 未证手别、弦号或指向 event。`value`（1..4）不能凭字形猜；圈 5 不在 1..4；`confidence`/`event_ids` 也缺 |
| `finger_right` | 同为 118 数字 1、23 圈数字；无 p/i/m/a 语义标注 | 同上，未证右手字母、值、置信分或 event id |
| `barre` | 24 条真实柱标跨度、21 条带局部罗马数字、13 个右钩；11/24 真 bbox 高度为 0（线）；from/to string 全未证 | raw 无 barre 类；23 条 `octave_8a` 框实际配到柱标但类错，1 条真柱标无 raw 框；`raw_conf` 是错类分数，不能当 barre 的置信分；from/to 可空但无可信生产者 |
| `volta` | 2 个括号、2 个 `1.`/`2.` 结束标签、4 个括号竖钩端 | raw 有 2 条 `ending_1/2` 标签框（全在文字 bbox 内），但只是 label 框而非整括号；4 个 span 端混在 23 个钩端里且 raw 无父关联/attrs；label 分不等于括号对象分；整括号 bbox 与 confidence 缺 |
| `tuplet_group` | 20 个印刷数字 3 / 20 个组候选（17 仅梁、3 括号+内梁）、60 个成员位置、含 3 个十六分休止字形 | raw `tupletNum` 25 行只命中 18 个真数字、漏 2；`tuplet_3` 8 行与组范围 0 交集。草案要求 `actual` 与 `normal`，但 `normal`/比例未独立证明；整组 bbox、组置信分、成员 event_ids 缺（3 个成员是休止） |
| `octave_shift` | 六页没有真实八度位移对象（`8va` 等文字 span=0） | raw `octave_8a` 23 行全是柱标（错类）；无法用真实正例验证 direction/octaves。需先有独立真值，不能据候选类名补 |

方向/位置细节见报告 `kinds[*]`；每类 `complete_objects_from_existing_evidence` 均为 0 且列有 `blocking_fields`。

## 3. 供 Q-01 审阅的四个补充点（不改草案、不冒充批准）

- **O-01 置信分来源**：草案 `confidence` 必填 0..1，v37 说它不是校准概率。现有正确类分数只在 accidental 的 50 个匹配行与 volta 的 2 个标签行上；wrong-class 的 `octave_8a` 分、单数字 `tupletNum` 分、note 行的分都不是对应观察对象的置信分；v16 还实测 7/9 个音高失配 det_conf≥0.95。建议明确为“同一 kind/对象的检测分；没有则不输出该观察”，不得复用别类分或拿几何真值写 1.0。
- **O-02 span 对象的 bbox / 空 event_ids**：barre 真框有的是零高直线、有的带钩区，volta 有整括号框与标签框，tuplet 有组范围框与数字框。草案需说清 bbox 指完整观测对象，不能拿邻近数字/标签框代替；`barre/volta.event_ids` 可空时应解释为“尚未关联”，不是“对这些 event 不起作用”。
- **O-03 tuplet 的 normal**：草案同时必填 `actual` 和 `normal`。证据只有印刷数字 3 与组范围，`3:2` 的 `normal=2` 是记谱推断而非已证字形；建议二选一：在比例被独立证明前不产出 tuplet 观察，或把印刷数字与比例分开且允许比例未知。需要 Q-01 明示，v38 不替选。
- **O-04 八类并非全谱观察全集**：118 个数字 1、23 个圈数字、12 个重音等不在八类中，且手别/弦号/指法语义未定。没有对应观察项不能解读为原谱没有标记；本 RFC 不新增 string_number/指法语义，仍可走既有 `unknown_symbols` 但不得冒充已证 typed fact。

## 4. 边界与收尾

- 本轮为 **Q-01 决策前只读预演**：报告字段完整性是 schema/证据映射检查，不是新识别成绩、K1–K6、整本盲测或修复效果；六页是已见 Sor 集。v37 草案、冻结 1.0 schema、`.snapshot`、KMP/S3/S4/S5、产品开关均未改。
- D-044/D-046–D-084 保持原状、未修；v38 未新增识别/工程缺陷编号，四项 O 是未批准草案的审阅点，不是产品 bug。
- **计划出处**：`ROUTE-v2.3` §43 下一步；`V21-203`；`V21-ROUTE-DECISION-BRIEF.md` Q-01。
- **完成项**：八类 × 现有 raw/独立证据的字段预演；0/8 完整对象、四项决策前注意点；确定性报告两次/异路径逐字节相同。
- **新登记的问题**：无新 D；O-01–O-04 为 Q-01 草案待明示事项。
- **下一轮计划项**：Q-01 未批前只做只读复核（不再生成正式观察项）；Q-01/Q-02 的真实实施仍需用户明确批准，之后按 v37 §4 顺序开契约/解析器与页级边界。S5、证据包继续不实现。

## 5. G0 实跑

提交 `2ba6acf7` 后执行 `JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home ROLE=A0 VISUAL_SKIP=1 bash _ci/g0.sh`：KMP jvm/iosArm64 编译、A0 写权边界、依赖方向/platform、core 无平台依赖、契约快照未变、提交格式、改动规模（**6 文件 / 492 行**；报告为单行 JSON）均通过；视觉按 `VISUAL_SKIP=1` 跳过。**总门禁未过**仅因提交信息未带 `T-XXXX`（沿用 V21 文档/证据提交惯例，未伪造卡号）；D-085 的 DATA_GLOB 数据文件计数缺陷仍未修，本轮因单行 JSON 未触发规模失败。G0 不改变上述预演事实，未修门禁或任何既有缺陷。
