# RFC-2026-019（计划内执行记录）：印刷渐强/渐弱发夹的纯事实承载、保存与显示

- **日期**：2026-12-27。
- **执行依据**：D-053 `marking-repair-checklist.json` rank 12 `hairpin`（12 条，渐强/渐弱发夹）明确要求“建立识别、传输、保存与显示承载”，`model_change_needed=true`；按既定计划只做当前项，不改冻结 truth/权重/检测阈值/params/路线，不开始 #06。
- **核查结论**：`LineResult 1.1` 没有任何发夹事实，识别器不产出；`Score` 没有发夹字段；MusicXML `<direction-type><wedge>` 在 `MusicXmlParser` 被记为未解析节点，不画也不保存。故本轮：
  1. `LineResult 1.1` 追加**可选**顶层 `hairpins` 数组（不 attach 到某小节，因为跨度跨小节）；
  2. 新增 `hairpin_producer.py`，从 S1 crop + 其下既有的 below-crop context（dynamics 读者同一个带）找细长双边楔形；
  3. `Score` 新增可选 `hairpins: List<Hairpin>`（契约升 1.7.0）；
  4. `NewRecognitionAdapter` 写 MusicXML `<wedge type="crescendo|diminuendo" number="N"/>` 起点与 `<wedge type="stop" number="N"/>` 终点；
  5. `MusicXmlParser` 按 number 配对读回 `Score.hairpins`；`MusicXmlExporter` 写回；`OmrBookMerger` 做小节偏移与 tick 缩放合并；
  6. `GlyphFactory` 发 `hairpin` glyph，`SystemPainter` 画两条细线；`SystemVerticalExtents` 的全局 min/max 自然把下放的发夹计入下留白。
- **边界**：本轮不改 S5 候选装配路径（`S5CandidateScoreAssembler` 的 `hairpins` 仍为空；真实 App 走 `NewRecognitionAdapter`）。不宣称 G-A/G-B、D-053 关闭或真 iPad 验证。

## LineResult 1.1 变更（可选、向后兼容）

`hairpins` 是**顶层可选数组**；缺省/空数组合法（旧 1.1 载荷原样合法），未知键/类型/越界仍严格拒绝。每个对象：

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | 非空 string | 行内唯一（`hairpin-001` …） |
| `kind` | `crescendo` \| `diminuendo` | 开口方向：向右张开 / 向右收拢 |
| `from_measure_index` | int ≥ 0 | 本行 `measures[]` 的 0 起下标 |
| `to_measure_index` | int ≥ `from_measure_index` | 同上；只发**完整**、两端都在本行内的发夹 |
| `from_x` / `to_x` | number 0..1 | `line_crop_normalized` 的印刷起点/终点 x，必须 `from_x < to_x` |
| `bbox` | box | 整个墨迹包络；y 相对 **crop** 归一化并夹到 [0,1]（下方 context 内的发夹会顶到 1.0） |
| `confidence` | number 0..1 | 双线线性拟合的几何置信（`1 - 残差/1.6`），非校准概率 |

- schema：`contracts/recognition/schema/line-result-1.1.schema.json` 加 `properties.hairpins` 与 `$defs.hairpin`；`required` 不变。1.0 schema 与字节不改、1.0 根不接受 `hairpins`。
- Kotlin：`RecognitionHairpin` + `LineResult.hairpins: List<RecognitionHairpin> = emptyList()`；`LineResultParser` 严格解析（id 唯一、kind 枚举、下标合法、to≥from、`from_x<to_x`、bbox 值域、confidence 0..1）。`PageResultJson` 仅非空时规范化写出（字段顺序 `id,kind,from_measure_index,to_measure_index,from_x,to_x,bbox,confidence`）；`RecognitionCache` 指纹只在非空时纳入（旧 1.1 无 hairpins 的指纹保持原值）。

## 识别（无 truth/页码/系统坐标硬编码）

`tools/local-pitch-detector/hairpin_producer.py`，输入为 `crop_png_path` 与 `context_png_path`（下方既有 context；缺失时仅搜 crop）：

1. 灰度 < 200 为墨迹；用 `0.25*宽度` 的水平开启去掉整行水平线（五线谱/TAB 线），不碰倾斜的发夹线。
2. 8-联通域筛选：宽 ≥ 40 px、高 8 px..4×线距、宽高比 ≥ 1.3；逐列检查竖跑长度（≤ max(6, 0.45×线距)）得“细列”，细列覆盖 ≥ 45% 域宽才收。
3. 细列按 gap>5 px 切块；仅 22 列以上块做两轮鲁棒双线拟合（残差 < 2 px；最终残差 ≤ 1.6 px）。宽 `0.75..2.8×线距`，宽度单调变化方向 + 上下边斜率符号判 crescendo/diminuendo。
4. **透镜形**：两端都窄、内部有最大宽且峰值在 12%..88% 之间 → 在最宽平台的中点切开，左半 crescendo、右半 diminuendo，共享该 x（对应印刷“先强后弱”的两个半边）。
5. **边界**：只发完全在 band 内（不触四边）的完整发夹；跨系统/被裁掉的碎片不发。细列会丢掉两端合并成一条粗线的尖端；单楔形用**整连通域的外沿 x** 作印刷两端，y 取细列块的 min/max。
6. x 归属小节：取 `measures[].events[].bbox` 中心 x 最近的事件列，其所在小节下标即 `from_measure_index`/`to_measure_index`；不合法（to<from）则跳过。
7. 输出顶层 `hairpins`；不覆盖输入已有的 `hairpins`；任何像素/依赖异常 fail-open 返回原 LineResult。
8. worker 把 `hairpin_producer.py` 加入 source identity 清单，并在 `tempo_producer` 之后用 `context_png` 调用；不新增请求字段、不改 crop 输入。

已知取舍：短 “>” 在图像上与单个和弦的重音记号同形。当前 producer 没有 accent 承载，所以也会把这类短楔形按“短发夹”发出（63 系统里多 1 条：p001-s03 m21 的 accent 真值 p002-T62 被报成短 diminuendo；truth 不改），作为 hairpin 的 1 条 extra 记录，待后续 accent 类或用户裁定。所有 12 条真发夹的 kind 与起止小节 12/12 全对，两端 x 偏差 ≤ 8 px（13.5 px 内）。

## 传输 / 契约版本

- `contracts/idl/Model.kt`：`CONTRACT_VERSION = "1.7.0"`；新增 `Hairpin(hairpin_id, kind, from_measure_index, from_tick_in_measure, to_measure_index, to_tick_in_measure)`；`Score.hairpins: List<Hairpin> = emptyList()`（旧数据缺省为空）。
- `contracts/schema/score.schema.json`：`version 1.7.0`，`properties.hairpins` + `$defs.hairpin`（kind 枚举、tick/下标 ≥ 0）；不加入 `required`。`contracts/.snapshot` 重盖。

## 保存 / 回读

- **adapter**：`buildPart` 先按 `line.hairpins` 计算每个发夹一个页面内唯一 `number`（1..N）。对每小节，取本行发夹的 `from_*`/`to_*` 端点，在**本小节事件列**上用 `(bbox 中心 x ↔ onset tick)` 分段线性插值把印刷 `from_x`/`to_x` 变成小节内 tick（端点列之外夹到首/末列 tick；线性刻度即 `divisions`）。在写声部前，按 tick 排序：`<forward>` 到 tick → 写 `<direction placement="below"><direction-type><wedge type="crescendo|diminuendo|stop" number="N"/></direction-type></direction>`，最后 `<backup>` 回 0。同 tick 先 stop 后 start。
- **parser**：`handleDirection` 的 `wedge` 不再记 unparsed。`crescendo`/`diminuendo` 以 number（默认 `"1"`）存 pending；`stop` 取配对的 start 且要求 stop 位置不早于 start，生成一个 `Hairpin(kind=start.kind, from=start 的 measure/tick, to=当前 measure/tick)`；无配对 start 的 stop、重复 start、stop 早于 start、`continue` 等保留 `unparsed_nodes`。所有 measure 读完后仍 pending 的 start 也记 unparsed。`assembleHairpins()` 去重后按 `(from_measure,from_tick,to_measure,to_tick,kind)` 排序并编号 `hairpin-1..N`。
- **exporter**：`writeNotes` 为当前小节收集起点/终点 `WedgeMarker`，与 tempo 共用一个按 tick 递增的 `flushMarkers`（用 `<forward>`/`<backup>` 摆位）；每个 `Score.hairpins` 写 start 与 stop 两个 direction。
- **merge**：`OmrBookMerger` 给 `hairpins` 的 measure_index 加 offset、id 加页前缀、`rescaleTicks` 同步缩放 from/to tick。
- **display**：`GlyphFactory.build(..., hairpins=...)`。仅当发夹的 from/to 小节都在本 slice 的 measure 范围内时发一个 `hairpin` glyph：x0/x1 由 `(onset tick ↔ 列 x)` 同法插值（tick→列）；y = 力度行之下一行（`dynamicY + dynamic_height + 0.4×space`），height = 1.5×space，text = `kind`，`event_linear_index=null`。`ScoreLayoutEngine` 两处传 `score.hairpins`。`SystemPainter` 新增 `KIND_HAIRPIN`：crescendo 两条从左边中点分别到右上下角（向右张开），diminuendo 反之；线宽 `arc_stroke_spaces×space`；`drawn_by_kind["hairpin"]` 记账，未知 kind/空盒返回 skipped。`SystemVerticalExtents` 的全局 min/max 会把下方发夹计入本系统 bottomPadding。

已知近似：tick↔x 是事件列锚的线性插值；若发夹起点在首列左侧，起点被夹到首列 x（glyph 视觉左端可能略短于印刷）。同一系统内的完整发夹才有 glyph；跨系统发夹本轮不产出。

## 验收边界 / 评分

- 固定 63 系统重放：source `6f714ae1…3a3a0`；63/63 schema pass；去掉 `hairpins` 后 63/63 与 slice180/R220 逐字段相同，58 份逐字节相同、5 份只新增 hairpins。
- hairpin 评分（`audit-live/score_d053_slice181_hairpin.py` → `marking-score-r221.json`）：truth 12、predicted 13、full 12、identity 12、matched 12、missing/incomplete/wrong 0、extra 1（前述 accent 短楔形）。full 口径：同页/系统/绝对 from-to 小节一对一，kind 相等，且两端印刷 x 各 ≤ 16 px；identity 只要求 kind 相等。总表 full 814→826 / 932（88.6266%），identity 817→829（88.9485%）；其余 17 类与 R220 逐项相同。
- 不宣称 D-053 关闭/G-A/G-B/真 iPad；离线证据之后仍需独立 QA 在 release 上做真实 App 15 页（识别→保存→重开→reader hairpin glyph）验收。
- 既有待用户裁定：p004 68 条 dynamic/fingering_right 冲突、4 组 tuplet 计数冲突、4 个无括号组跨度、ornament 3 FN、barline/slur/tie 保存显示缺口、p015 4 条 tenuto truth 缺口、非零 tick 第三方 `<words>` 导出不保真、以及本轮新增的 accent/短 diminendo 同形 extra。
