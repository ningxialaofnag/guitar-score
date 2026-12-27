# RFC-2026-009（计划内执行记录）：LineResult 1.1 `slur.direction`

- **日期**：2026-12-26。
- **执行依据**：D-053 `marking-repair-checklist.json` rank 2 明确要求圆滑线“并承载上下方向”，`model_change_needed=true`；用户 2026-12-26 指示继续既定计划、不要停等确认。本 RFC 是该项实现前的契约变更记录，不新增功能范围。
- **变更级别**：MINOR，纯加法可变字段：仅 `slur` 对象新增可选 `direction`，值域为 `"above"` / `"below"`。`start` / `stop` / `kind` 必填语义、`recognition.line_result/1.1` wire 版本、1.0 schema 与所有既有字段字节均不改。
- **兼容性**：旧 1.1 载荷没有 `direction` 时严格解析为 null；带 `direction` 时只接受上述两值，其它类型/值/未知字段仍拒绝。新 producer 凡从实际墨迹判定的 slur 都输出 direction；ties 与无承载的旧外部载荷不伪造。
- **消费方**：`core/recognition` 的 `Slur` DTO、严格 `LineResultParser`、规范 `PageResultJson` 与 `RecognitionCache` 指纹均保留该字段；不改变旧 `Score`、MusicXML 或识别模型权重/参数。
- **验收边界**：该字段只补 D-053 评分要求的识别层方向；不宣称保存/显示的 MusicXML placement 已承载（清单中仍为独立缺口）。
