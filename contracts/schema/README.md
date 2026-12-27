# 数据 Schema 索引（JSON Schema draft 2020-12）

> 契约版本 `1.4.0`。每个文件都是合法 JSON Schema；每个文件顶层带 `version`（契约文档版本），根数据对象另带实例级 `version`（数据模型版本）。`event.schema.json` 的 `dots` 为 1.1.0 新增可选字段（附点个数），`grace_type`/`grace_slash` 为 1.2.0 新增可选字段（装饰音类型/斜杠），`Score.harmonies` 为 1.3.0 新增可选字段（和弦标记），`HarmonyMark.frame` 为 1.4.0 新增可选字段（指板网格图；见 `score.schema.json` 的 `chord_frame` 定义）。

## 五个 schema

| 文件 | 覆盖 | 关键约束 |
|---|---|---|
| [`score.schema.json`](score.schema.json) | 谱面级：meta/source/tuning/parts/measures/voices/events/playback_map/slurs/.../unparsed_nodes | 小节 0 起连续；定弦恰好 6 根（F-06）；未解析节点三要素齐全 |
| [`event.schema.json`](event.schema.json) | 音符/休止、时值、音高、拼写、tie、slur_ids、技法、已选指法 | **tie 与 slur_ids 是两个字段**（F-03）；休止时 pitch/step 全为 null；装饰音 duration=0 |
| [`layout-result.schema.json`](layout-result.schema.json) | system 划分、event_x、glyph、分页、失效原因 | `event_x` 与 `linear_index_span` 一一对应；失效原因是枚举集合 |
| [`fingering-result.schema.json`](fingering-result.schema.json) | 1–3 条候选、逐音 assignment、七项代价、锁定标记 | `cost_breakdown` 七键固定；`rule_violations` 硬约束必须空；候选 ≤3 |
| [`practice-report.schema.json`](practice-report.schema.json) | 逐音判定、置信度、三档、错误类型、汇总 | `accuracy` 口径写死；低置信不计入；`tier` 三档 |

## 字段设计约定

1. **必填 + 可空**：冻结字段全部 `required`；可空字段写成 `["T", "null"]`，不用“缺省”。这样机器能区分“没这个字段”和“这个字段是 null”。
2. **`additionalProperties: false`**：所有对象禁止暗增字段。要加字段走契约变更，不靠“多塞一个键”。
3. **snake_case**：与 Kotlin `Model.kt` 逐字一致；不设命名转换。
4. **枚举用 wire 值**：`"musicxml"`、`"hammer_on"`、`"p"`，与 Kotlin 枚举的 `wire` 相同。
5. **跨文件 `$ref`**：`score.schema.json` 的 `voices[].events[]` 引用 `event.schema.json`；`$id` 是绝对 URI，本地按文件名解析。
6. **不做业务规则断言**：跨字段（如 `confirmed > suspect`、`measure_index == 数组下标`、`event_x` 数量）放在契约测试里；JSON Schema 只做结构与值域。

## F-01 字段说明

`Score` / `Event` / `FingeringAssignment` 的字段名直接取自方案 5.1 / 5.2 / 5.6，是冻结项。**加字段、改字段名、改含义都必须走变更流程**（见 [`../README.md`](../README.md#契约变更分级)）。

已识别的“方案未给形状、由本契约补齐”的结构（需要后续确认）：

| 结构 | 本契约的定义 | 状态 |
|---|---|---|
| `Score.playback_map` | 作者结构 `PlaybackStructure{repeats,voltas,jumps}`；展开输出 `PlaybackMapEntry[]` 在 `LinearTimeline` | **待 A2 确认**（方案 5.1 只给字段名，5.4 给展开条目） |
| `Score.meta/source` 子字段 | 按方案 5.1 逐字展开 | 已定 |
| `Score.source.provenance` | 新增 `import/omr/manual`，与格式 `type` 正交 | **待确认**（方案要求“来源标记”，但 5.1 未单列字段） |
| `Measure/Voice` 容器 | `measures[].voices[].events[]` | 已定（但与“扁平 events”实现二选一，见 README 待确认） |
| `Score.tuning` | 内嵌 `Tuning` 快照，而非仅 id | **待确认**（方案说“指向知识库定义”） |
| `Score.score_revision` | 新增，用于缓存失效 | **待确认**（方案 5.1 未列，但 5.8 需要） |
| `PlaybackStructure` 内部形状 | `Repeat/Volta/Jump` | **待确认**（方案只给语义，未给字段） |
| `Techniques` 子对象 | 按 3.7 技法清单展开；滑音/击勾弦归 `Slur` | **待确认**（与 `slur_ids` 有表达重叠） |
| `PracticeReport` | 按 11.6/11.8 语义设计；方案未给字段表 | **本契约新拟**，需 A5 复核 |

## 验证

```bash
python3 - <<'PY'
import json, pathlib
for p in sorted(pathlib.Path("contracts/schema").glob("*.json")):
    json.loads(p.read_text())
    print("OK", p)
PY
```

更严格（本机临时装 `jsonschema`，不写入仓库）：

```bash
python3 -m pip install --target /tmp/gs-jsonschema jsonschema
PYTHONPATH=/tmp/gs-jsonschema python3 - <<'PY'
import json, pathlib
from jsonschema import Draft202012Validator
for p in sorted(pathlib.Path("contracts/schema").glob("*.json")):
    Draft202012Validator.check_schema(json.loads(p.read_text()))
    print("SCHEMA OK", p)
PY
```
