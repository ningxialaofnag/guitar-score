# RFC-2026-014（计划内执行记录）：印刷右手指法的纯事实承载与 Score.right_finger

- **日期**：2026-12-26。
- **执行依据**：D-053 `marking-repair-checklist.json` rank 7 明确要求右手指法“建立五线谱识别、传输、保存与显示承载”，`model_change_needed=true`；用户 2026-12-26 指示按既定计划继续 rank7，一次只做当前项，不改 truth/权重/阈值/路线，也不为 p004 已知真值冲突把力度字母当指法。
- **变更级别**：LineResult 无 schema 变更。既有的 `recognition.line_result/1.1` `event.finger_right`（p/i/m/a 或 null）直接使用，严格解析、规范 JSON、响应哈希和缓存 key 均按原字段处理。S5 内部 working type 纯加法新增可选 `S5EventPropertyEvidence.printedRightFinger: S5PrintedFact<String>?`；旧构造点省略/为 null 时语义不变。
- **S5→Score 口径（MINOR 语义澄清）**：`S5CandidateScoreAssembler` 仅在宿主明确给 `fingering=NotAssigned` 且 `printedRightFinger=Present(i|m|a|p)` 时，把印刷字母写入 `Event.right_finger`，并置 `fingering_source=original_print`；`string_id/fret/left_finger/fingering_confidence` 保持 null，不伪造弦/品/求解分配。若 `fingering=Assigned`，其 `right_finger` 必须与该印刷事实一致（已分配却声明 null 也视为冲突），否则拒绝候选并要求修订；延音终点、hammer/pull 目标等 F-03 约束仍对任何来源的 `right_finger` 检查。既有未带 `printedRightFinger` 的证据和测试完全不变。`event.finger_left` 不在本轮新增纯事实承载，仍由原 fingering 证据表达。
- **消费者**：`S5UpstreamProjection` 把非 null `finger_right` 投影为 `S5PrintedFact.Present(symbol)`，null 保持 `missing_printed_right_finger` gap；`S5UpstreamSupplements` 合并宿主/来源同名字段并在冲突处留 gap；Score/布局既有的 `Event.right_finger` 与 layout `right_finger` glyph 不改。App 的真实保存链路（LineResult→NewRecognitionAdapter→MusicXML `<notations><technical><pluck>`→`MusicXmlParser`→`Event.right_finger`→layout）原已存在，不改契约。
- **识别与上下文边界**：原 S1 crop/检测器模型输入保持逐字节不变；另在内存/传输中附加原裁图上方 5 个线距的独立灰度带（`finger_context_png_base64`/`finger_context_png`，可选且与旧请求兼容，不进检测器）。语义层只用该带原生像素的线距比例字形几何识别 p/i/m/a，按字形 x 绑定唯一 voice-1 音符头；不读 truth、页码或固定系统坐标。无唯一目标/冲突保持 null 并写 uncertainty。
- **验收边界**：本轮只补 D-053 rank 7 的印刷右手指法识别→传输→保存→显示承载；不改冻结 truth、权重、检测阈值/params/路线，不处理 p004 的 68 条 f/fff 真值冲突（待用户裁定），不开始 #06，不宣称 D-053/G-A/G-B。
