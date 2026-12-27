# RFC-2026-023（计划内执行记录）：印刷吉他技法文字（P.M.）的纯事实承载、保存与显示

- **日期**：2026-12-27。
- **执行依据**：D-053 `marking-repair-checklist.json` rank 16 `technique_text`（2 条，印刷 `P.M.` 手掌闷音文字 + 水平虚线 + 右端端杆）明确要求“建立识别、传输、保存与显示承载”，`model_change_needed=true`；按既定计划只做当前项，不改冻结 truth/权重/检测阈值/params/路线，不开始 #06。
- **核查结论**：`LineResult 1.1` 没有任何技法文字事实，`Score` 没有对应字段，MusicXML `<dashes>` 在 `MusicXmlParser` 被记为未解析节点，不保存也不显示。故本轮：
  1. `LineResult 1.1` 追加**可选顶层** `technique_texts` 数组（跨度跨小节，不 attach 到某一小节）；
  2. 新增 `technique_text_producer.py`，只用 S1 crop + 其下既有 below-crop context（dynamics/hairpin 同一个带）找“P.M. 文字 + 短虚线链 + 右端竖端杆”；
  3. `Score` 新增可选 `technique_texts: List<TechniqueText>`（契约升 **1.8.0**）；
  4. `NewRecognitionAdapter` 写 MusicXML `<words>P.M.</words><dashes type="start" number="N"/>` 与同 number 的 `<dashes type="stop" number="N"/>` 起点/终点；
  5. `MusicXmlParser` 按 number 配对读回 `Score.technique_texts`（带 `<dashes>` 的 `<words>` 不再当作 `ExpressionText`）；
  6. `MusicXmlExporter` 写回；`OmrBookMerger` 做小节偏移、id 前缀与 tick 缩放合并；
  7. `GlyphFactory` 发 `technique_text` glyph（文字 + 虚线 + 右端端杆同一盒），`SystemPainter` 绘制，`SystemVerticalExtents` 把它计入 staff↔tab gap。
- **边界**：本轮不改 S5 候选装配路径（`S5CandidateScoreAssembly` 的 `techniqueTexts` 仍为空；真实 App 走 `NewRecognitionAdapter`）。不宣称 G-A/G-B、D-053 关闭或真 iPad 验证。

## LineResult 1.1 变更（可选、向后兼容）

`technique_texts` 是**顶层可选数组**；缺省/空数组合法（旧 1.1 载荷原样合法），未知键/类型/越界仍严格拒绝。每个对象：

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | 非空 string | 行内唯一（`technique-001` …） |
| `text` | 非空 string | 照录的印刷 token（本轮只发 `P.M.`） |
| `from_measure_index` | int ≥ 0 | 本行 `measures[]` 的 0 起下标 |
| `to_measure_index` | int ≥ `from_measure_index` | 同上 |
| `from_x` / `to_x` | number 0..1 | `line_crop_normalized` 印刷起点/终点 x：文字左缘 → 端杆右缘，必须 `from_x < to_x` |
| `bbox` | box | 整个墨迹包络；y 相对 **crop** 归一化并夹到 [0,1]（下方 context 内的文字/虚线会顶到 1.0） |
| `confidence` | number 0..1 | OCR 平均字符置信度，非校准概率 |

- schema：`contracts/recognition/schema/line-result-1.1.schema.json` 加 `properties.technique_texts` 与 `$defs.technique_text`；`required` 不变。1.0 schema 与字节不改、1.0 根不接受 `technique_texts`。
- Kotlin：`RecognitionTechniqueText` + `LineResult.techniqueTexts: List<RecognitionTechniqueText> = emptyList()`；`LineResultParser` 严格解析（id 唯一、text 非空、下标合法、to≥from、`from_x<to_x`、bbox 值域、confidence 0..1）。`PageResultJson` 仅非空时规范化写出（字段顺序 `id,text,from_measure_index,to_measure_index,from_x,to_x,bbox,confidence`，位于 hairpins 之后）；`RecognitionCache` 指纹只在非空时纳入（旧 1.1 无 technique_texts 的指纹保持原值）。

## 识别（无 truth/页码/系统坐标硬编码）

`tools/local-pitch-detector/technique_text_producer.py`，输入为 `crop_png_path`、既有 `context_png_path`（below-crop，staff↔TAB 间隙；**不新增请求字段**）与 `line_spacing_px`：

1. 灰度 < 200 为墨迹，8-联通域；丢弃触到 band 上/下/左/右边缘的连通域（小节线/裁切残片）。
2. 虚线链：高度 ≤ 0.5×线距、宽 0.35..1.0×线距的短横连通域按 y 行分组；同一行按横向 gap ≤ 0.95×线距串起来，要求 ≥ 8 段且链跨度 ≥ 5×线距。
3. 端杆：链最右一段右侧 1.8×线距内的短竖连通域，高 0.6..1.8×线距、宽 ≤ 1.0×线距、y 中心与虚线行一致。
4. 文字：链左侧 10×线距内、与虚线行 y 中心差 ≤ 1.8×线距的连通域并成一行；宽 1.2..9.0×线距、高 0.9..2.4×线距，且其右缘到虚线段首 gap ≤ 1.6×线距。
5. 把文字框扩白、1.5× 放大后再扩白交固定 RapidOCR（`expression_text_producer._engine()`；模型 SHA 固定、依赖缺失 fail-open）；拼出的 OCR 文本去掉空白后必须**恰为 `P.M.`**，平均字符置信度 ≥ 0.80；其它 token 一律拒绝。
6. x 归属小节：`from_x` 用文字左缘、`to_x` 用端杆右缘，分别取 `measures[].events[].bbox` 中心 x 最近的事件列，其所在小节下标即 `from_measure_index`/`to_measure_index`；不合法（to<from）则跳过。
7. 输出顶层 `technique_texts`；不覆盖输入已有的 `technique_texts`；任何像素/依赖异常 fail-open 返回原 LineResult。
8. worker 把 `technique_text_producer.py` 加入 source identity 清单，并在 `hairpin_producer` 之后用 `context_png` 调用；不新增请求字段、不改 crop 输入。

已知取舍：本 producer 是 P.M. 专用严格模板（虚线链 + 端杆 + 精确 OCR 文本）。其它技法文字（H、let ring、整段 `P.M.` 之外的变体）不在本轮白名单；63 系统里 0 extra、0 wrong。

## 传输 / 契约版本

- `contracts/idl/Model.kt`：`CONTRACT_VERSION = "1.8.0"`；新增 `TechniqueText(technique_text_id, text, from_measure_index, from_tick_in_measure, to_measure_index, to_tick_in_measure)`；`Score.technique_texts: List<TechniqueText> = emptyList()`（旧数据缺省为空）。
- `contracts/schema/score.schema.json`：`version 1.8.0`，`properties.technique_texts` + `$defs.technique_text`（text 非空、measure/tick ≥ 0）；不加入 `required`。`contracts/recognition/README.md` 同步；`contracts/.snapshot` 重盖。
- `contracts/recognition/schema/line-result-1.1.schema.json` 如上。

## 保存 / 回读

- **adapter**：`buildPart` 先按 `line.techniqueTexts` 计算每个技法文字一个页面内唯一 `number`（1..N）。对每小节，取本行技法文字的 `from_*`/`to_*` 端点，用与本轮发夹相同的 `hairpinTickForX`（本小节事件列 `(bbox 中心 x ↔ onset tick)` 分段线性插值）把印刷 `from_x`/`to_x` 变成小节内 tick（端点列之外夹到首/末列 tick）。在写声部前（`<forward>`/`<backup>` 摆位）写：起点 `<direction placement="below"><direction-type><words>P.M.</words><dashes type="start" number="N"/></direction-type></direction>`，终点 `<direction placement="below"><direction-type><dashes type="stop" number="N"/></direction-type></direction>`；同 tick 先 stop 后 start。
- **parser**：`handleDirection` 不再把 `<dashes>` 记 unparsed。`<dashes type="start">` 需要同一 direction 的非空 `<words>`（缺失/空 → unparsed）；`stop` 取配对的 start 且要求 stop 位置不早于 start，生成一个 `TechniqueText(text=start.text, from=start 的 measure/tick, to=当前 measure/tick)`；无配对 start 的 stop、重复 start、stop 早于 start、`continue` 等保留 `unparsed_nodes`。含 `<dashes>` 的 `<words>` 不再加入 `expression_texts`（独立 `<words>` 语义不变）。所有 measure 读完后仍 pending 的 start 也记 unparsed。`assembleTechniqueTexts()` 去重后按 `(from_measure,from_tick,to_measure,to_tick,text)` 排序并编号 `technique-text-1..N`。
- **exporter**：`writeNotes` 为当前小节收集起点/终点 `TechniqueMarker`，用 `<forward>`/`<backup>` 摆位写同一对 direction（排在 tempo/wedge 时间线之前的独立时间线）。
- **merge**：`OmrBookMerger` 给 `technique_texts` 的 measure_index 加 offset、id 加页前缀、`rescaleTicks` 同步缩放 from/to tick。

## 显示

- `GlyphFactory.build(..., techniqueTexts = score.technique_texts)`。仅当五线谱与 TAB 同时显示（FULL/PERFORMANCE/MINIMAL）时发射 `technique_text` glyph：
  - x 起点/终点由 `(onset tick ↔ 列 x)` 同法插值；跨 layout system 时按 slice 裁剪成片段（起点片段写 `text`；续接片段 `text=""` 只画虚线+端杆）；只在起点行写文字。
  - y 位于所有 staff 侧字形（`SystemVerticalExtents.STAFF_SIDE_KINDS`）之下、`staff_bottom + maxStaffExtent + 0.15×space`；高 `text_font_height_spaces × space`；一盒包含文字+虚线+端杆。
- `ScoreLayoutEngine` 两处传 `score.technique_texts`。`SystemVerticalExtents.STAFF_SIDE_KINDS` 加入 `technique_text`，并按几何覆盖（同 beam/tie/slur）把其底部计入逐列 gap 需求 → 只增不减地把 staff↔tab gap 撑到足够，避免与谱表侧/ABOVE_TAB 标记重叠。
- `SystemPainter` 新增 `KIND_TECHNIQUE_TEXT`：左对齐文字（字形盒左缘、`FontFace.TEXT`、em=字形高），随后在盒内画虚线（dash 0.55×space / gap 0.45×space）并在盒右缘画端杆竖线；`drawn_by_kind["technique_text"]` 记账，未知 kind 行为不变。渲染层不计算第二套坐标。

## 验收边界 / 评分

- 固定 63 系统重放：source `581f823b…f4d`；63/63 schema pass；去掉 `technique_texts` 后 **63/63 逐字节**与 slice184 重放全同（61 份整份字节同、2 份只新增 technique_texts：p010-s02 / p010-s03）。
- 2 条 truth（p011-T08/T16）：`text` 精确 `P.M.`，from/to 绝对小节 124→128、129→131 全对，`from_x`/`to_x` 与 truth 印刷 x **各差 1 px**（容差 16 px）。
- 评分（`audit-live/score_d053_slice185_technique_text.py` → `marking-score-r225.json`）：**technique_text truth 2 / predicted 2 / full 2 / identity 2 / matched 2 / missing 0 / incomplete 0 / wrong 0 / extra 0**；总表 full 854→**856/936（91.4530%）**、identity 857→**859/936（91.7735%）**、matched 861→863、missing 75→**73**、incomplete 4、wrong 3、extra 31、predicted 892→894；其余 18 类与 R224 逐项相同（AI-CAL-001 truth=936 基线）。
- dev 侧 JVM reader 几何模拟（把两条 P.M. 注入 QA slice184 实存整本 XML，用生产 parser→ScoreDocumentBuilder→renderer 走查）：28 页/97 系统不变，`technique_text` glyph 3 段（跨 layout 边界裁剪），PERFORMANCE/FULL 既有关注框重叠数保持 7/12、ink 重叠 0、页内外越界 0。**这只是 dev 自测，不是独立 QA、不是真 App。**
- 不宣称 D-053 关闭/G-A/G-B/真 iPad；离线证据之后仍需独立 QA 在 release 上做真实 App 15 页（识别→保存→重开→reader technique_text glyph）验收。
- 既有待用户裁定（truth 未改）：p004 68 条 dynamic/fingering_right 冲突、4 组 tuplet 计数冲突、4 个无括号组跨度、ornament 3 FN、barline/slur/tie 保存显示缺口、非零 tick 第三方 `<words>` 导出不保真、accent/短 diminuendo 同形 extra 等原样保留。
