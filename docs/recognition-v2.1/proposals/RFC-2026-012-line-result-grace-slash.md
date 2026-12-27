# RFC-2026-012（计划内执行记录）：LineResult 1.1 `event.grace_slash`

- **日期**：2026-12-26。
- **执行依据**：D-053 `marking-repair-checklist.json` rank 5 明确要求装饰音“补斜线字段（32条斜线、3条非斜线），核对保存层 slash 属性”，`model_change_needed=true`；用户 2026-12-26 指示继续既定计划、不要停等确认。本记录是该项实现前的契约变更记录，不新增功能范围。
- **变更级别**：MINOR，纯加法可选字段：仅 `event` 对象新增可选 `grace_slash`（布尔或 null；装饰音 true=印刷斜线 / false=无斜线 / null=未知或非适用）。`recognition.line_result/1.1` wire 版本、1.0 schema 与所有既有字段、语义均不改。
- **兼容性**：旧 1.1 载荷没有 `grace_slash` 时严格解析为 null；带 `grace_slash` 时只接受布尔值或 null，其它类型、未知字段仍拒绝；**非装饰音若携带非 null 的 `grace_slash` 严格拒绝**（只能是 null/省略）。新 producer 对每个已投影的 grace 事件输出 true/false，对无法从像素证据确定的事件保留 null，不猜。非 grace 事件不输出该键。
- **消费方**：`core/recognition` 的 `RecognitionEvent` DTO、严格 `LineResultParser`、规范 `PageResultJson` 与 `RecognitionCache` 指纹均保留该字段；`S5UpstreamProjection` 在 `grace_slash` 存在时投影为 `Present(true/false)`，缺失时仍保留 `missing_grace_slash` gap。保存层由 `NewRecognitionAdapter` 在 MusicXML 写出 `<grace slash="yes|no"/>`；`grace_slash=null` 保持 `<grace/>` 以兼容旧数据；非 grace 不写属性。MusicXML parser/exporter 既有 `grace_slash` 承载不改。
- **验收边界**：本轮只补 D-053 rank 5 的斜线承载；不改冻结 truth、权重、检测阈值、路线；不宣称 D-053/G-A/G-B。
