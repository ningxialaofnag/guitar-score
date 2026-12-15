# ScoreParser 行为契约

> 契约版本 `1.2.0` · 对应 IDL [`ScoreParser.kt`](ScoreParser.kt) · 数据 schema：[`score.schema.json`](../schema/score.schema.json) + [`event.schema.json`](../schema/event.schema.json)

## 1. 职责边界

| 做 | 不做 |
|---|---|
| MusicXML / MIDI / 图片 / 手录 → 统一 `Score` | 不做指法、不排版、不展开演奏顺序 |
| 把无法映射的节点原样收进 `unparsed_nodes` | 不丢节点、不“先丢掉以后再说” |
| 保持小节/声部/事件顺序 | 不把线性序号当小节号（F-02） |
| 图片通道可委托 `OmrEngine` | 不在解析器里直接调相机/相册 |

## 2. 方法契约

| 项 | 规定 |
|---|---|
| 签名 | `parse(bytes: ByteArray, format: ScoreFormat): Score` |
| 前置 | `bytes` 非空；`format` 是真实格式 |
| 后置 1 | `measures[i].measure_index == i`，0 起连续无洞 |
| 后置 2 | `Event.measure_index == 外层 Voice/Measure`；`Voice.voice_index` 在 measure 内唯一 |
| 后置 3 | `source.type` 与 `format` 对应；`source.provenance` 与通道一致（IMPORT/MANUAL/OMR）；`source.raw_assets` 为空时是 `[]`，不是 null |
| 后置 4 | 所有无法映射的节点在 `unparsed_nodes`，顺序稳定 |
| 异常 | 只有完全无法产出 `Score` 才抛 `ParseException`（`invalid_format` / `truncated` / `unsupported_version` / `encoding` / `no_score` / `too_large`） |
| 可空 | 模型可空字段用 `null`；禁止 `-1`、`""`、`"N/A"` 哨兵 |
| 幂等 | 同字节 + 同 format + 同版本 → 逐字段相等（含 `unparsed_nodes` 顺序） |
| 平台 | 零平台依赖；图片解码在平台侧或由实现内部纯逻辑完成 |

## 3. 隐性条款 H2：不许丢弃无法映射的节点

**文字**：`Score.unparsed_nodes`（任务卡所称 `unparsedNodes`）必须保留原始片段、父节点路径、顺序索引，导出时按路径放回原位（方案 5.7）。

**为什么签名里看不出来**：`parse(): Score` 看起来“总能成功”，实现很容易把不认识的记号跳过、只留一条日志。丢了就再也补不回来。

**每个 `UnparsedNode` 必填**：

| 字段 | 含义 | 断言 |
|---|---|---|
| `node_id` | 稳定标识 | 同一输入重复解析，id 与位置一致 |
| `parent_path` | 父节点路径（JSON Pointer/XPath） | 能唯一定位到源文档节点 |
| `order_index` | 同父下原始顺序，0 起 | 往返导出顺序不变 |
| `source_format` | 来源格式 | 与 `format.wire` 一致 |
| `raw_fragment` | 原始片段 | 字节级可还原，不是摘要 |
| `reason` | 无法映射的原因 | 非空，供校对界面显示 |

**怎么验**：

1. 构造含 `<print-object>` 或未知 `<direction-type>` 的 MusicXML：`unparsed_nodes.size >= 1`，且 `parent_path/order_index/raw_fragment` 与源一致。
2. 导入→导出→再导入：未解析节点数量与顺序不变。
3. 解析一份“全是不认识节点”的文件：要么抛 `ParseException(no_score)`，要么返回空谱 + 全部未解析节点；**不得返回空谱且 `unparsed_nodes == []`**。

## 4. 保真与往返

- 不承诺 MusicXML 无损；承诺“已知不丢失项清单”可查。
- 往返差异必须落在白名单内：分页信息、记号位置、表情文字定位、播放参数、装饰音细节（方案 5.7）。
- 往返测试比较规范化后的 XML，白名单之外的差异即失败。
- 纯导入（只读）场景可放宽为“导入即固化”；一旦有编辑器，往返保真就是硬需求。

## 5. 三声部 / 延音 / 连音样本

必须能解析并保持：

- 三声部同时进行，`voice_index` 不串；
- 延音线：`tie.is_tie_start/is_stop/tie_group_id` 两端一致；
- 连音线：`slurs[]` 的 `from_note_id/to_note_id/kind` 可解析，事件上的 `slur_ids` 能反查；
- 反复与一二房：`playback_map` 结构完整（展开是 `Semantics` 的事，解析器只保留记号）。

## 6. 符合性测试

见 [`../test/ScoreParserConformanceTest.kt`](../test/ScoreParserConformanceTest.kt)。至少覆盖：未解析节点保留、往返白名单、空字节、截断文件、三声部/延音/连音、幂等。
