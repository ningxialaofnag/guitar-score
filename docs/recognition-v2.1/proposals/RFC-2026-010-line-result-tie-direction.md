# RFC-2026-010（计划内执行记录）：LineResult 1.1 `tie.direction`

- **日期**：2026-12-26。
- **执行依据**：D-053 `marking-repair-checklist.json` rank 3 明确要求延音线“承载上下方向与保存层 tied 记号”，`model_change_needed=true`；用户 2026-12-26 指示继续既定计划、不要停等确认。本记录是该项实现前的契约变更记录，不新增功能范围。
- **变更级别**：MINOR，纯加法可变字段：仅 `tie` 对象新增可选 `direction`，值域为 `"above"` / `"below"`。`start` / `stop` 必填语义、`recognition.line_result/1.1` wire 版本、1.0 schema 与所有既有字段字节均不改。
- **兼容性**：旧 1.1 载荷没有 `direction` 时严格解析为 null；带 `direction` 时只接受上述两值，其它类型/值/未知字段仍拒绝。新 producer 从实际墨迹测量的每个 tie 端点输出 direction；无墨迹证据的旧外部载荷不伪造。
- **消费方**：`core/recognition` 的 `Tie` DTO、严格 `LineResultParser`、规范 `PageResultJson` 与 `RecognitionCache` 指纹均保留该字段；不改变旧 `Score`、MusicXML 或识别模型权重/参数。
- **验收边界**：该字段只补 D-053 评分要求的识别层方向。保存层另补 `<tied>` 记号承载；MusicXML `orientation`/显示方向仍是否存在缺口需由实际保存 XML 审计说明，不能把本字段当作视觉 placement 已闭环。
