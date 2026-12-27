# V21-203 / S5 · V21-501：v57 三十条测试的冻结 Schema 可表达性审计（v58，只读）

日期：2026-12-22。计划出处：[v57 提案 §8](V21-203-S5-EXPLICIT-CONTEXT-PROPOSAL.md) / [ROUTE-v2.3 §63](ROUTE-v2.3-SYMBOL-DETECTOR.md) 的下一项：只读分辨 30 条待实现测试中，哪些由冻结 `score.schema.json` 本身拒绝，哪些必须由将来 S5 的语义/上下文/运行时校验拒绝，哪些当前没有合法上游。

> **范围**：使用测试专用 `jsonschema 4.26.0`（Draft 2020-12）对**内存中的最小合成探针**做 85 次冻结 schema 校验。探针只在脚本里存在，不是可接受 Score、不是 S5 实现/测试通过、不写产品/库、不调用模型。未改任何 KMP/CLI/契约/规则/producer/产品；本轮不跑 Gradle。G1/G2 仍待用户裁定批准，D-046–D-091 不变。

## 1. 结果先看

证据报告：`evidence/route-detector-2026-12-22-v58-s5-schema-expressivity/schema-expressivity-v58.json`，SHA-256 `537c38bb64c5a8c1090a2f1502e8960c9cceb4c75b58fcba9e43a2bec6d06b91`。两次（仓库、`/tmp`）重跑逐字节一致；30 条 v57 测试逐条对账，85 个探针全部命中事先断言：

| 分类 | 条数 | 含义 |
|---|---:|---|
| `MIXED_SCHEMA_AND_SEMANTIC` | 16 | schema 能拦一部分类型/范围/必填，但另有同样重要的语义/来源问题会放行，须 S5/宿主 |
| `SEMANTIC_REQUIRED` | 9 | 代表性非法状态已被冻结 schema 接受，只能由将来 S5 代码（或已批上下文政策）拒绝 |
| `SEMANTIC_OR_RUNTIME_REQUIRED` | 1 | 未决状态保留/阻止同时涉及 Score 之外的草稿/证据，须 S5 运行时 |
| `NON_SCHEMA_CONTEXT_OR_RUNTIME` | 2 | 缺上下文不出结果、确定性/不改输入等行为，单份 Score 的 schema 无法观察 |
| `POSITIVE_SHAPE_ONLY` | 2 | 仅合成最小形状被 schema 接受/额外顶层字段被拒；**不是** S5 正例或真实上游可用证明 |

**端到端 S5 测试被冻结 schema 单独满足：0/30。** 本轮执行的 S5 测试 0、KMP/CLI 新测试 0；已执行的是 85 个 schema 探针：**41 个应拒且实际拒**（`schema_guard`）、**32 个 schema 接受但提案要求将来 S5 再拒/限定**（`schema_blind_spot`）、**12 个形状有效**（`valid_shape`，含待批边界，不是验收）。不能把 41 个 schema 拒绝写成 41 个 S5 测试通过。

## 2. 逐条分工

`探针`为只读 schema 探针个数；完整 `test_assessments` + `schema_probe_results` 在报告。

| v57 测试 | 分类 | 探针 | 结论 |
|---|---|---:|---|
| S5CTX-01 | 仅正形状 | 1 | 最小合成对象过 schema；缺上下文/真实上游，不能当 S5 正例通过 |
| S5CTX-02 | 非 schema 行为 | 0 | 「无上下文就不产 Score」是控制流/接口，schema 看不到 |
| S5CTX-03 | 混合 | 4 | 缺 `capo` 被 schema 拒；全 null meta、空 harmonies 可接受；显式值与缺省来源仍需上下文 |
| S5CTX-04 | 语义必需 | 2 | semver 形状可拒 `1.4`，但 `9.9.9` 被接受；必须 S5 调常量政策 |
| S5CTX-05 | 混合 | 3 | 缺/空 `score_id` 被拒；`"p000"` 也合法，无法识别从页号自造 |
| S5CTX-06 | 混合 | 4 | 缺/0/小数被拒；`99` 配空历史仍过，禁自增和修订关联须 S5/宿主 |
| S5CTX-07 | 混合 | 3 | 缺 meta 被拒；全 null、任意 OCR 文本都过；来源真实性须 S5 |
| S5CTX-08 | 混合 | 4 | provenance 非法值、坏哈希被拒；`import` 在本 OMR 提案路径不允许却合法，假形状的 64 位哈希也过 |
| S5CTX-09 | 混合 | 4 | 缺 tuning、五弦被拒；未知 tuning_id、重复 string_id 都过，禁回退/唯一性须 S5 |
| S5CTX-10 | 混合 | 4 | 缺 capo、−1、25 被拒；0 合法；输入「没给」不能当 0 须上下文 |
| S5CTX-11 | 混合 | 4 | 缺 TPQ、23、3841 被拒；481 合法；不自动选 480/960 是行为政策 |
| S5CTX-12 | 混合 | 4 | 缺/空 parts 被拒；重复 part_id、voice 指向不存在 part 都过，须 S5 |
| S5CTX-13 | 语义必需 | 4 | MIDI 128/非休止空音被拒；书写 C4 却 `pitch_midi=72`、`pitch_name=D4` 与 step C 不一致都过 |
| S5CTX-14 | 混合 | 5 | 负值/480.5/装饰音非零被拒；`duration_tick=69` 这个看似取整的整数也合法，精确换算/不四舍五入须 S5 |
| S5CTX-15 | 语义必需 | 3 | 首小节 `start_tick=999`、零时长都被接受；小节连续、弱起和时长来源不能靠 schema |
| S5CTX-16 | 混合 | 4 | 缺 timestamp 被拒，带合法形状的条目被接受；**本机缺可选日期格式检查器，坏时间戳 `not-a-date` 也过**；空历史合法，真实时间/初始政策须宿主/S5 |
| S5CTX-17 | 混合 | 4 | duration/onset/voice 为 null 被拒；把它们都填 0 的占位形照样过，禁默认填充须 S5 |
| S5CTX-18 | 语义必需 | 2 | 缺 playback_map 被拒；显式空数组合法，无法区分「已证无反复」与「终止线 unknown 未识别」 |
| S5CTX-19 | 混合 | 2 | repeat `times=1` 被拒；`to_measure_index=99`（只有小节0）仍过，跨引用/房组正确性须 S5 |
| S5CTX-20 | 语义必需 | 4 | 重复 slur_ids 被拒；悬空 from_note_id、事件引用不存在 slur、hammer_on 同音且右手指仍非空都过 |
| S5CTX-21 | 混合 | 4 | beat_type=3、fifths=8 被拒；拍号指向不存在小节99、无来源的 4/4 占位都过 |
| S5CTX-22 | 混合 | 4 | tempo=0、空 rehearsal 文本被拒；tempo 指向小节99 仍过；所有集合为空不能区分已证没有 |
| S5CTX-23 | 混合 | 3 | 缺 raw_fragment 被拒；`raw_fragment=""` 被接受，内容真实性/是否漏节点只能靠无损账本与 S5 |
| S5CTX-24 | 语义必需 | 1 | 同 note_id 的事件重复出现仍通过，唯一性/引用重写须 S5 |
| S5CTX-25 | 语义或运行时必需 | 2 | `review_status=pending` 的 Score 一样通过；想塞 `pending_items` 顶层字段会被拒；未决项须 Score 外保留并由 S5 阻止，不能靠 schema |
| S5CTX-26 | 语义必需 | 1 | 小节索引从0跳到2、缺1仍通过；顺序/连续/重复须 S5（页/系统顺序根本不在 Score 中） |
| S5CTX-27 | 语义必需 | 2 | 非法显示号枚举被拒；alter=0 同时写 `accidental_display=sharp` 仍通过；观察适用/最终值一致性须 S5 |
| S5CTX-28 | 语义必需 | 1 | 可选 articulations 存在时形状被接受，省略也接受；是否静默丢失上游内容在结果 schema 不可见 |
| S5CTX-29 | 非 schema 行为 | 0 | 确定性、不改输入/证据、保持 pending/evidence 顺序是运行行为，不能由单实例 schema 表达 |
| S5CTX-30 | 仅正形状 | 2 | 最小形状过冻结 schema，额外顶层字段被拒；不等于未来实际输出已验证或契约永久不改 |

## 3. 对下一步的直接影响

1. **schema 只能当第一道形检，不能当 S5 验收。** 必填/枚举/局部数值边界/若干 null 与 allOf 约束已由冻结契约承担；S5 不应重写一套字段类型校验，但必须做 schema 看不到的语义、来源与关系校验。
2. **将来批准的上下文 DTO 与 S5 校验至少要新增这些语义门：** 版本常量、输入出现/显式空/已证空的来源凭据、定弦 id 唯一且自洽/不回退、parts 重复与引用、书写↔发声音高一致性、tick 精确有理数换算、小节累计时序、历史时钟/修订关系、跨对象引用与唯一 ID、跨页关系、调号/拍号/标记的作用域与引用、未知内容无损账本、未决项/观察不能被自动应用。
3. **证据/上游不可证的事项单靠改 Score schema 解决不了。** 例如「真实哈希」「不是从 OCR 标题抄入」「没把未识别当没有」在单份最终 Score 上不可见。若将来要严格验收，须按 v57 提案保留显式来源凭据/宿主导入账本/上游无损账本；不能靠给 schema 多加字段偷偷实现（冻结契约不改）。
4. **时间戳格式在本机只是一条注释性 format。** 当前测试环境无 `rfc3339` 可选检查器，validator 不检查 date-time。将来 S5 如接收 `revision_history`，必须自行做严格的 UTC 时间解析；这不作为产品缺陷新登记（是测试依赖/格式断言边界），也不据此改冻结 schema。

## 4. 边界、复现与下一轮

- 报告包含：validator 身份（jsonschema 4.26.0、Draft 2020-12、注册冻结 Score/Event 两 schema、date-time 检查器不可用）、三份输入哈希、30 条逐项结论、85 条每个探针的 `expected/observed schema-valid` 与错误路径/关键字。报告单行正规 JSON，SHA 如上。
- 复现（`/tmp/gs-jsonschema` 是只作测试用的外部校验包，不进产品依赖）：

```bash
PYTHONPATH=/tmp/gs-jsonschema python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v58-s5-schema-expressivity/audit_schema_expressivity_v58.py
```

- 未改 KMP/CLI/契约/规则/producer/模型/产品；未写真实/可接受 Score、MusicXML、AcceptedPage、证据包；未处理 D-090 native 测试阻塞。本轮不声称 172/172、26/26 或三端测试重跑；这些是既有结果，本轮不重跑也不拿它们充当新验证。
- **新登记的问题：** 无新产品缺陷，D-046–D-091 不变；G1/G2 待批。schema 的 32 个盲点探针是设计要求证据，不是已经存在的 S5 实现 bug；S5 仍是 fail-closed。
- **下一轮计划项（仍在 V21-501，批准前只读）：** 对照仓库已有的 `core/semantic` 校验器/契约工具，只读核对上述 32 个盲点中哪些已有可复用的通用不变量（如事件排序、小节连续性、tie/slur 约束），哪些必须新增 S5 专属语义；只出设计映射，不改/不接代码、不产 Score。
