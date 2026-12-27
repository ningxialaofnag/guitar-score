# RFC-2026-011（计划内执行记录）：LineResult 1.1 `tuplet.bracket`

- **日期**：2026-12-26。
- **执行依据**：D-053 `marking-repair-checklist.json` rank 4 明确要求连音组“补全188组括号字段（184有括号/4无括号）”，`model_change_needed=true`；用户 2026-12-26 指示继续既定计划、不要停等确认。本记录是该项实现前的契约变更记录，不新增功能范围。
- **变更级别**：MINOR，纯加法可选字段：仅 `tuplet` 对象新增可选 `bracket`（布尔值，表示该印刷连音组是否有括号/横线）。`actual` / `normal` 必填语义、`recognition.line_result/1.1` wire 版本、1.0 schema 与所有既有字段字节均不改。
- **兼容性**：旧 1.1 载荷没有 `bracket` 时严格解析为 null；带 `bracket` 时只接受布尔值，其它类型、非法值、未知字段仍拒绝。新 producer 对每个已投影的 tuplet 事件输出该字段；旧外部载荷不伪造。
- **消费方**：`core/recognition` 的 `Tuplet` DTO、严格 `LineResultParser`、规范 `PageResultJson` 与 `RecognitionCache` 指纹均保留该字段；不改变识别模型权重/参数。保存层由新识别适配器在 MusicXML `<notations>` 写入 `<tuplet type="start|stop" bracket="yes|no">`，经既有解析/导出原文保留。
- **验收边界**：本轮只补 D-053 rank 4 的括号承载；4 组计数不符已发现与已冻结逐事件真值冲突，不能通过改产品或扫动真值消掉，待用户裁定；不宣称 D-053/G-A/G-B。
