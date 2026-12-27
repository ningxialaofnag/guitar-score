# RFC-2026-008（草案）：LineResult 1.1 印刷观察证据

> **状态：草案，未生效，未改动 `contracts/`。** 本稿只把 Q-01 的待决内容写成可审阅的最小方案，供用户/A0 决定；在明确批准前不得据此改 schema、KMP DTO、解析器、S3/S4 或产品。
>
> 关联：V21-203、Q-01、D-044（R-03/R-04/R-05/R-08 字段缺口）、D-051（占位字段规则空转）、D-058/D-075（三连音组无范围）、D-073–D-075（柱标/跨度/括号无结构字段）。草案 schema 在 [`line-result-1.1.proposal.schema.json`](line-result-1.1.proposal.schema.json)，不是冻结契约。

## 1. 要解决的问题

现有 `recognition.line_result/1.0` 只能表达最终语义（事件音高、最终 `alter`、单个 `finger_left/right` 字符串、每事件 `tuplet(actual,normal)`、小节 `barline_end` 等），不能表达**印在谱上的独立证据**：

- R-04 需要知道“本小节是否实际印了升/降/还原号及其框”，`alter` 是最终值，推断值不是印刷证据；
- R-05 需要符干方向；共享符干、双符干和同位置叠印不能强行合并成一个事件字段；
- R-08 需要独立指法标记的 ID、框和指向的事件，不能用原 `finger_left/right` 字符串代替；
- 柱标跨多个音、有位置/弦范围但当前无字段；三连音要组内成员但 `event.tuplet` 只逐事件；volta 需要结尾编号/范围但 `barline_end` 枚举不含；八度位移线是跨度而不是 `event.octave`；
- 把上述内容塞进 `tech`（自由字符串）、`texts`（只存字面字符串）或 `unknown_symbols`（通用框）都不能被 S3/S5 可靠消费，也会混淆语义。

v29/v32/v36 已逐项审计并确认：现有冻结 `LineResult` **没有可合法承载这些证据的字段**；v36 的 40/40 raw 类核验和 v32 的 0 类“raw 可直接写 LineResult”结论不变。这是契约容量问题，不是调阈值能解决。

## 2. 建议的最小变更

新增**独立于语义事件**的 `observations` 根数组。语义字段仍是权威（`event.alter` = 最终变化、`event.step/octave` = 音高）；observations 只陈述可见印刷证据及其指向，不另造一套音高/时值含义。

- 新版本：`recognition.line_result/1.1`；另加 `line-result-1.1.schema.json`，**不改写** 1.0 schema 文件。
- 1.1 文档中 `observations` 必填、可为空数组；1.0 文档保持原样，仍按 1.0 schema 校验。
- 实现时解析器同时接受 1.0 与 1.1 两个显式版本，未知版本继续拒绝；不是在本轮做。
- `observations` 是严格 `oneOf` 的判别联合，不允许任意 map/额外字段。未建模的可见符号仍走现有 `unknown_symbols`，不得伪装成已识别观察。

| `kind` | 观测对象 | 类型专属字段（全部必需、可空者须写 null） | 指向 |
|---|---|---|---|
| `accidental` | 单个行内变音号字形 | `glyph`: `sharp/flat/natural/double_sharp/double_flat` | `event_ids` 至少 1 个 |
| `stem` | 一根实体符干（共享/双符干可有多个） | `direction`: `up/down` | `event_ids` 至少 1 个 |
| `finger_left` | 一个左手独立指法标记 | `value`: `"1".."4"` | `event_ids` 至少 1 个 |
| `finger_right` | 一个右手独立指法标记 | `value`: `"p/i/m/a"` | `event_ids` 至少 1 个 |
| `barre` | 一段横按柱标 | `fret`: 0..20/null；`from_string`/`to_string`: 1..6/null；`position_label`: 字符串/null（原样字面） | `event_ids` 可空 |
| `volta` | 一个结尾括号/编号 | `ending_number`: 1..64 | `event_ids` 可空 |
| `tuplet_group` | 一个连续连音组的成员与比例 | `actual`/`normal`: 1..64 | `event_ids` 至少 1 个 |
| `octave_shift` | 一段八度位移线 | `direction`: `up/down`；`octaves`: 1..2 | `event_ids` 至少 1 个 |

所有观察项共有必填字段：`id`（非空串）、`kind`、`bbox`（复用 `line_crop_normalized` 的 `[x0,y0,x1,y1]`）、`confidence`（0..1）、`event_ids`（字符串数组，按上表约束）。`id` 必须行内唯一；引用必须能在本行事件中找到。JSON Schema 只能验证前者结构，引用完整性和唯一性由严格解析器/S3 程序再验。ID 仍只在行内命名，S5 生成全局 ID 时必须同步重写引用（D-053，未在本草案实施）。

**为什么选这一形状**：与原事件同级的独立数组不改变现有字段含义；`event_ids` 让多对多关系（一个柱标跨多个音、一根共享符干指向多个头、两个符干指向同一叠印位置）可表达；`oneOf` 可让每种符号有严格类型。备选“给 `RecognitionEvent` 逐项加字段”无法表达多根符干/多标记/跨度，且会让事件 DTO 继续膨胀；备选“只加 `observations: object` 任意 JSON”会失去契约约束，不推荐。

## 3. 兼容性、门禁和影响面

- **兼容等级**：新增根字段 + 独立版本，是 additive schema evolution；按本仓库契约规则以 RFC-2/消费方签署流程确认（不是本轮可单方提交的 PATCH）。`Score`、既有 `contracts/schema/*`、所有 1.0 `LineResult` 字节与既有模型/流程不变。
- **旧数据**：验证脚本已用冻结 1.0 schema 实际校验库内 102 份既有 1.0 结果（98 份不同字节）**102/102 通过**；未修改的 1.0 结果用 1.1 草案校验 0 份通过（版本不同，预期）；加入 observations 但版本仍写 1.0 会被旧 schema 拒绝（`additionalProperties:false`）。
- **受影响消费方**（若批准）：`core/recognition` KMP DTO/严格解析器（版本分派）、S3 规则新增读取 observations 的 R-04/R-05/R-08 用例、S4 保留/校验观察项、S5 后续消费组/跨度、CLI/证据夹具、契约 README/快照。未批准前全部不改。
- **置信度边界**：`confidence` 只存原检测器/后续标定模型给出的分数；它**不是已校准概率**（v16：7/9 错配 det_conf≥0.95，review 漏 4/9）。不得借新字段把不确定结果写成确定或声称人工只需处理某数量。
- **不得越界**：不自定义模型输出协议、不改 S2 现行 prompt、不改旧 OMR、不切产品开关、不造 Score/RecognitionEvidence、不把研究样张当盲测/K1–K6。

## 4. 批准后的实施顺序（建议）

1. 用户/A0 对 Q-01 给结论；若同意，A0 走契约变更（新增 1.1 schema，保持 1.0 不动）、更新 `RecognitionContracts.kt`/`LineResultParser` 双版本解析并重盖章。
2. 添加严格解析测试：1.0 旧文档继续过；1.1 空 observations 过；每类合法/非法枚举、范围、缺失字段、额外字段、重复 ID、悬空 `event_ids` 有正反例。
3. 才在 V21-203 的后续实现中把**已独立核验的可见事实**投影为观察项；未独立验证或不确定的保持空/uncertain，不补造；D-055–D-083 仍只登记不修，不调阈值。
4. 后续再实现 S3 对 observations 的使用规则；S5 的装配/证据（Q-02）另案，不在本 RFC 范围。

## 5. 已准备的非权威校验

`evidence/route-detector-2026-12-22-v37-contract-decision-prep/build_and_validate_v37.py` 从冻结 1.0 schema 生成草案并做 Draft 2020-12 校验：草案 schema 合法；含八种观察项的**测试夹具**通过 1.1 草案；十项负例全部拒绝；悬空 `event_ids` 的引用检查单独验证。夹具只用于 schema 单元校验，不是识别结果。机器报告：`contract-proposal-validation-v37.json`。冻结 `line-result.schema.json` SHA-256 仍为 `cb807454…b1101`，未改动。

## 6. 明确待用户决定（Q-01）

- **Q-01a**：是否批准按本草案方向新增 `LineResult 1.1` 的 `observations`（strict typed union）？本稿是草案，未改契约，未使用任何现有用户授权去改冻结契约。
- 若需要改名/删 spec/加其他符号，请直接回复变更点；若不批准，V21-203 只能保留已完成的 40 类审计和字段缺口台账，不能把显式变音、符干、独立指法或跨度符号合法写进 1.0 `LineResult`。
- `Q-02` 另见 [`Q-02-S5-BOUNDARY-PROPOSAL.md`](Q-02-S5-BOUNDARY-PROPOSAL.md)，与 Q-01 独立，不互相冒充批准。
