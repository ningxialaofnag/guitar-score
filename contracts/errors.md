# 错误模型（errors）

> 契约版本 `1.0.0` · Kotlin 声明见 [`idl/Errors.kt`](idl/Errors.kt)
>
> 原则：**能用回退/数据表达的，不要抛异常。** 异常只保留给“确实无法产出结果”或“调用方缺陷”。

## 1. 分类

| 类别 | 处理方式 | 是否抛 | 例子 |
|---|---|---|---|
| 配置错误 | 回退内置默认，标记 `is_fallback` | **不抛** | 版本未知、YAML 语法错、schema 校验失败、权重为负 |
| 可恢复解析问题 | 进 `Score.unparsed_nodes` / `unparsed_symbols` | **不抛** | 未知 `<direction-type>`、模型表达不了的节点 |
| 物理无解 | `FingeringResult.unsolvable` 非空 | **不抛** | 某音在指板上无弦品组合 |
| 内容错误（乐理） | `Semantics.validate` 返回 `Issue` | **不抛** | 小节时值不符、延音两端音高不同 |
| 确实无法产出结果 | 抛 `ParseException` / `ExpandLoopException` | 抛 | 文件截断、无乐谱内容、跳转死循环 |
| 超硬预算 | 抛 `BudgetExceededException` | 抛 | solve >400 ms、build >200 ms、recognize >15 s |
| 调用方取消 | 抛 `ContractCancelledException` | 抛 | 用户切走界面、会话结束 |
| 调用方缺陷 | 抛 `ContractPreconditionException` / `IllegalArgumentException` / `IndexOutOfBoundsException` | 抛 | 弦号 0、线性序号越界、过期 revision |

## 2. 异常表

| 异常 | 字段 | 谁抛 | 消费方应做什么 |
|---|---|---|---|
| `ParseException` | `code: ParseErrorCode`, `offset: Long?` | `ScoreParser`、`OmrEngine` | 按 `code` 分支提示；可恢复问题不应走到这里 |
| `ExpandLoopException` | `limit: Int`, `observed: Int`, `last_measure_index: Int?` | `Semantics.expand` | 拒绝该谱，提示检查跳转记号；不得重试到挂死 |
| `BudgetExceededException` | `contract: String`, `budget_ms: Int`, `elapsed_ms: Long?` | `solve/build/recognize/finish` | 降级或分段；不得把半成品当结果 |
| `ContractCancelledException` | `contract: String` | 所有可取消接口 | 静默丢弃结果；不弹错误 |
| `ContractPreconditionException` | `contract: String`, `message: String` | 所有接口 | 调用方 bug；日志 + 修复调用方，不重试 |
| `UnsolvableScoreException` | `first_note_id`, `reason` | 可选（推荐用 `unsolvable` 字段） | 展示哪一段不可弹，允许换把/手工改 |
| `IllegalArgumentException` | 标准 | `fretPitch` 越界等 | 调用方 bug |
| `IndexOutOfBoundsException` | 标准 | `LayoutResult.system/eventX` | 调用方 bug |

## 3. `ParseErrorCode`

| code | 含义 | 消费方行为 |
|---|---|---|
| `invalid_format` | 字节不是声明的格式 | 让用户重选格式 |
| `truncated` | 文件被截断 | 提示重传/重新下载 |
| `unsupported_version` | 格式版本不支持 | 提示升级或换文件 |
| `encoding` | 文本编码无法解码 | 提示转码 |
| `no_score` | 结构合法但没有可用乐谱内容 | 提示空白/无谱 |
| `too_large` | 超过硬上限 | 拒绝，不尝试 OOM |

## 4. 禁止事项

1. 用异常做正常控制流（“没找到就用 `throw` 让上层 catch”）。
2. 把配置错误抛到 UI（H1 直接违反）。
3. 把可恢复解析问题抛成 `ParseException`（H2 直接违反；会丢节点）。
4. 超预算返回部分结果（契约要求失败，不是“差不多”）。
5. 吞掉 `CancelledException` 后继续算（用户切走后还在烧 CPU）。
6. 用 `message` 文本做分支；只认 `code` / 类型。

## 5. 与门禁的关系

- G0 第 3 条 / G1 第 5 条：错误路径必须有用例（空、非法、超限输入不崩）。
- 配置写坏仍能启动：H1 + `load` 回退。
- 可取消：50 ms 内响应；`CancelledException` 必须在预算内到达。
