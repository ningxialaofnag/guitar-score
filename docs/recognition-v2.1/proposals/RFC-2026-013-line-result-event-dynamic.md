# RFC-2026-013（计划内执行记录）：LineResult 1.1 `event.dynamic`

- **日期**：2026-12-26。
- **执行依据**：D-053 `marking-repair-checklist.json` rank 6 明确要求力度记号“建立五线谱识别、传输、保存与显示承载”，`model_change_needed=true`；用户 2026-12-26 指示继续既定计划、一次只做 rank6 dynamic、不要停等确认。本记录是该项实现前的契约变更记录，不新增功能范围。
- **变更级别**：MINOR，纯加法可选字段：仅 `event` 对象新增可选 `dynamic`（字符串或 null；枚举 p/pp/ppp/mp/mf/f/ff/fff）。`recognition.line_result/1.1` wire 版本、1.0 schema 与所有既有字段、语义均不改。
- **兼容性**：旧 1.1 载荷没有 `dynamic` 时严格解析为 null；带 `dynamic` 时只接受枚举字符串或 null，其它类型与未知字符串、未知字段仍拒绝。新 producer 只为由归一化裁图像素几何证明的力度字形输出白名单符号，并只写在同列首个非休止事件上；同列多源冲突或无唯一事件列时保持 null 并写 uncertainty，不猜。非目标事件不输出该键（等价 null）。
- **消费方**：`core/recognition` 的 `RecognitionEvent` DTO、严格 `LineResultParser`、规范 `PageResultJson` 与 `RecognitionCache` 指纹均保留该字段；`S5UpstreamProjection` 在非 null 时投影为 `Present(symbol)` 并填入 `Event.dynamics`，null 时保留 `missing_dynamics` gap。保存层由 `NewRecognitionAdapter` 在白名单内写 `<direction placement="below"><direction-type><dynamics><symbol/></dynamics></direction-type></direction>`，写在对应列首音符前、每列/onset 仅一次，不重复写和弦成员。核心 `MusicXmlExporter`/`MusicXmlParser` 既有的 `Event.dynamics` 读写与 layout `dynamic` glyph 承载不改。
- **验收边界**：本轮只补 D-053 rank 6 的力度识别→传输→保存→显示承载；不改冻结 truth、权重、检测阈值、路线；不宣称 D-053/G-A/G-B。
