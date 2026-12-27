# RFC-2026-020（计划内执行记录）：印刷重音重音号（`>`）的纯事实承载、保存与显示

- **日期**：2026-12-27。
- **执行依据**：D-053 `marking-repair-checklist.json` rank 13 `accent`（10 条，重音 `>`）明确要求“建立识别、传输、保存与显示承载”；按既定计划只做当前项，不改冻结 truth/权重/检测阈值/params/路线，不开始 #06。
- **核查结论**：`LineResult 1.1` 的 `event.articulations` 已允许 `"accent"`（RFC-2026-016 既有白名单）、`Score.Event.articulations`、MusicXML `<notations><articulations><accent/>` 的解析/导出、`NewRecognitionAdapter` 的 `musicXmlArticulationSymbols` 白名单均已存在——**不需要 schema/契约变更，也不需要新 Score 字段**；但像素 producer 只发 `["tenuto"]`，没有任何 accent 证据产出。故本轮只做识别：新增 `semantic_producer._accent_glyph_candidates` + `_annotate_accent_fields`，从既有的 top finger-context 带（右手指法同一带）读出小 `>`，追加到相邻右手指法 `i` 所指向事件的 `articulations`。
- **不改契约**：LineResult 1.1 与 Score 1.7.0 schema 字节不变；`contracts/.snapshot` 仅在 README/Kotlin 注释加说明后重盖。
- **边界**：10 条 truth 里 9 条是“紧邻右手指法 i”的小 `>`（11–16×12–14 px ≈ 0.75–1.25×0.65–1.05 线距），1 条 `p002-T62` 是 55×22 px 的大 `>`，与短 diminuendo 发夹几何同形（truth 依“居中于单个和弦 + 右侧另起长渐强发夹”的上下文仲裁为 accent）。本轮只实现前者；`p002-T62` 仍由 hairpin producer 作为短 diminuendo 发出（hairpin extra 1），accent 记 missing 1；truth 不改，待用户/后续裁定。
- **不宣称** D-053 关闭/G-A/G-B/真 iPad；离线/真实 App 证据待 QA。

## 识别（无 truth/页码/系统坐标硬编码）

`tools/local-pitch-detector/semantic_producer.py` 在 `_annotate_finger_right_fields` 之后调用 `_annotate_accent_fields`（输入 `finger_context_image_path`、`width=DETECTOR_WIDTH`、`height=detector 系统高`、`staff_top/staff_bottom`，与右手指法完全同一带与同一像素坐标域）：

1. `_finger_ink_components`（阈值 220、8 连通）给墨迹组件（与指法检测共用，不新增输入）。
2. `_accent_glyph_candidates` 纯几何过滤：宽 0.75..1.25 线距、高 0.65..1.05 线距、面积 0.35..0.80 线距²、填充率≥0.45；逐列竖向墨迹跨度「左半均值 > 右半均值 + 1.0」即向右收尖；不触 band 四边（裁切片段不是记号）。
3. 绑定：只找 `kind=note`、`voice=="1"`、且已经由 `_annotate_finger_right_fields` 标出 `finger_right=="i"` 的事件；取 bbox 中心 x 最近者，须 ≤1.25 线距且与第二近者相隔 ≥0.30 线距。无唯一目标的候选记 `sem-accent-unmatched-*`（ambiguous）不确定项；多个候选/已有 accent 记 `sem-accent-conflict-*`，不动原值。
4. 成功：`event.articulations = 原有列表 + "accent"`（不覆盖已有 `tenuto`；不重复）。
5. 整个 `enrich_from_detector_files` 与其它 producer 一样是在 semantic 阶段读 `line_result` 的副本；记录进 source identity（`semantic_producer.py` 本来就在清单里）→ source 变化；weights/params 不变。

## 传输 / 保存 / 显示（全部复用既有承载）

- `RecognitionEvent.articulations` 的 schema 枚举已含 `accent`（LineResult 严格解析、`PageResultJson` 规范写出、`RecognitionCache` 指纹已纳）。`RecognitionContracts.kt` 注释更正“pixel producer 只发 tenuto”为“tenuto 与 accent”。
- `NewRecognitionAdapter` 的 `musicXmlArticulationSymbols` 已 allow `accent`，逐音写 `<notations><articulations>…<accent/></articulations></notations>`；`MusicXmlParser` 既有 `articulations` 路径读回 `Event.articulations`；`MusicXmlExporter` 既有写回；`OmrBookMerger` 既有按小节的 Event 合并保留。**无新增 Score 字段/映射。**
- 显示：`GlyphFactory` 既有 `articulation` glyph 对 `tenuto` 画短横；本轮需让 `accent` 也被 `GlyphFactory` 发射并让 `SystemPainter` 画 `>` 形状（见下）。
- 评分：`audit-live/score_d053_slice182_accent.py` 的 accent 类沿用 articulation 的同一口径（同 page/system/绝对 measure，目标 (x,y) 距离 ≤20 px，kind 必须等值，一对一）。

## 显示（本轮增量）

- `GlyphFactory` 的 articulation 发射只看 `event.articulations` 是否含 `"tenuto"` 的分支；本轮把 `"accent"` 也发射为同 kind `articulation` glyph，`text="accent"`，放在谱表上方（与 tenuto 同一避让/高度规则，或按既有 articulation 位置）。`SystemPainter.drawArticulation` 原来只接受 `tenuto`；本轮增加 `accent`：在字形盒内画一个小的 `>`（两条细线从左上下向右中）。`tenuto` 画法不变；`drawn_by_kind["articulation"]` 记账。

## 32 位 truth / 9 条命中（离线固定重放）

- 固定 63 重放：`after-slice182/replay63`（同 slice181 输入：63 S1 crop + context + finger-context + 63 张 expression-context-live）。
- 去掉新增 `accent` token 后 **63/63 与 slice181 旧字段全等**，**59 份逐字节同、4 份只新增 accent**（`p006-s01` 3、`p007-s02` 2、`p007-s03` 1、`p009-s04` 3）。
- 9 条都落在 `finger_right=="i"` 的 voice-1 E5 事件上（与 truth target 误差 ≤3 px）：p007-T08/T14/T18、p008-T11/T16/T21、p010-T60/T65/T69。
- 评分：accent **truth 10 / predicted 9 / full 9 / identity 9 / matched 9 / missing 1 / incomplete 0 / wrong 0 / extra 0**；missing 1 = `p002-T62`（大 `>`，仍只由 hairpin producer 发短 diminuendo，见上）。全表 full 826→**835/932（89.5923%）**、identity 829→**838/932（89.9142%）**、missing 99→90、其余（incomplete 4/wrong 3/extra 35）不变；**其余 18 类与 R221 逐项相同**。
- 结论：只完成 9/10 独立真值；`p002-T62` 的“accent vs 短 hairpin”是同类不同 truth 的上下文裁定，不能靠形状区分，留作待用户裁定，不偷改 truth。
