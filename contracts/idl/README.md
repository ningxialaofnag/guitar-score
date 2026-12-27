# IDL 索引（Kotlin / KMP commonMain）

> 契约版本 `1.4.0`。这九个接口与共享类型是**唯一载体**；`core/` 的实现只能依赖这些声明，不得复制一份“差不多”的接口。1.1.0 新增 `Event.dots`（可选，附点个数），1.2.0 新增 `Event.grace_type`/`Event.grace_slash`（可选，装饰音类型/斜杠），1.3.0 新增 `Score.harmonies`（可选，和弦标记；见 `Model.kt`），1.4.0 为 `HarmonyMark` 新增可选 `frame`（六弦指板网格图；见 `Model.kt`）。

## 文件

| 文件 | 内容 |
|---|---|
| [`KnowledgeBase.kt`](KnowledgeBase.kt) + [`.md`](KnowledgeBase.md) | `load/tuning/fretPitch/weights`，H1 回退 |
| [`ScoreParser.kt`](ScoreParser.kt) + [`.md`](ScoreParser.md) | `parse(bytes, format)`，H2 不丢节点 |
| [`Semantics.kt`](Semantics.kt) + [`.md`](Semantics.md) | `expand/validate`，H3 4× 死循环上限 |
| [`FingeringSolver.kt`](FingeringSolver.kt) + [`.md`](FingeringSolver.md) | `solve/resolveLocal`，H4 锁定 |
| [`LayoutEngine.kt`](LayoutEngine.kt) + [`.md`](LayoutEngine.md) | `build` + `LayoutResult{system/eventX/invalidate}`，H5 |
| [`Renderer.kt`](Renderer.kt) + [`.md`](Renderer.md) | `draw(sys, xform)`，只画不算 |
| [`AudioAnalyzer.kt`](AudioAnalyzer.kt) + [`.md`](AudioAnalyzer.md) | `onset/pitch`，置信度必填 |
| [`Calibrator.kt`](Calibrator.kt) + [`.md`](Calibrator.md) | `begin/feed/finish`，增量对齐 |
| [`OmrEngine.kt`](OmrEngine.kt) + [`.md`](OmrEngine.md) | `recognize(page)`，bbox/置信度/来源 |
| [`Model.kt`](Model.kt) | 共享数据类与枚举；字段名与 JSON Schema 逐字一致 |
| [`Errors.kt`](Errors.kt) | 异常与错误码；可恢复问题不得用异常 |

## 命名约定

1. **数据类字段一律 snake_case**，与 `contracts/schema/*.schema.json` 完全相同。序列化层不得做 camelCase 转换。这样只有一份字段表。
2. **方法名用 camelCase**（Kotlin 惯例）：`fretPitch`、`resolveLocal`、`eventX`、`currentTransform`。
3. **枚举带 `wire` 值**：Kotlin 枚举名不参与 JSON；序列化用 `wire`。例如 `ScoreFormat.MUSICXML.wire == "musicxml"`。
4. **可空性显式**：可空字段用 `T?`，不设默认值来“假装必填”。`null` 与“缺字段”不是一回事。
5. **集合默认空数组**：schema 中 `[]` 与 `null` 不同；无内容用空集合，不用 null（`audio_ref` 等确实可缺的除外）。
6. **零平台依赖**：不得 import `java.*`、`android.*`、`okhttp`、`onnxruntime` 或任何平台 UI。`core/` 三目标（jvm/iosArm64/ohosArm64）必须同时编过（F-05/F-13）。

## 线程 / 取消 / 预算（隐性条款，所有接口共用）

| 条款 | 规定 |
|---|---|
| 线程 | `solve` / `build` / `recognize` 一律后台线程；UI 只收结果回调 |
| 取消 | 三者与 `Calibrator.feed/finish` 必须 50 ms 内响应取消 |
| 幂等 | 同输入同输出（含随机种子）；候选/数组顺序稳定 |
| 预算 | 超预算即失败（`BudgetExceededException`），不是警告 |
| 空值 | 可空字段在 schema 显式标注；上游给 null、下游当对象用 = 缺陷 |
| 顺序 | 数组输出顺序稳定并写入 `.md` 与 schema 描述 |

## 与 `core/` 的关系

- 本目录是**规范**，不是实现。`core/model/` 的类型定义应与 `Model.kt` 对齐；如实现需要平台特定包装，放在各端目录，不得改接口签名。
- `core/` 的模块依赖方向：L1→L2→L3→L4；L5 依赖 L3；L7 依赖 L4。下层不得反向 import 上层（手册 §2.2）。
- 接口签名若与 `core/model` 生成类型冲突，以本目录为准；冲突走 MAJOR 流程，不许多写一份。
