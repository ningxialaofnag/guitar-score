# RFC-2026-021（计划内执行记录）：印刷段落/排练标记 `【一】`…`【九】`

- **日期**：2026-12-27。
- **计划出处**：精修 #05 D-053 `marking-repair-checklist.json` **rank 14 `section_mark`**（9 条），RFC 计划内后续项；slice182 accent 经三轮独立 QA 已 PASS。
- **完成项**：识别 → 传输 → 保存 → 回读 → 显示整条链路。
- **不变**：不改 truth（9 条不动）、不改权重/阈值（`weights_sha256` / `params_hash` 不变）、不改路线、不开始 rank15；S5 候选装配路径不扩展（真实 App 走 `NewRecognitionAdapter`）；不宣称 D-053 关闭/G-A/G-B/真 iPad。

## 1. 契约（line-result 1.1 加法，schema 1.1.0 字节变更 + 重盖 snapshot）

- `measures[].texts[].kind` 枚举**新增** `"section_mark"`（与既有 `instruction` 并列）。其余字段不变：`id / kind / text / bbox / confidence`；`text` 保存印刷全文（含括号）如 `"【一】"`。**无新字段、无 Score 字段变更**（复用冻结 `Score.rehearsal_marks` + `RehearsalMark.text: String` + `measure_index`）。
- `contracts/recognition/README.md` 增加本节摘要；`contracts/.snapshot` 重盖；`validate_schemas.py` 5 schemas OK。
- Kotlin 严格解析白名单 `LineResultParser` 的 text-kind 集合加入 `"section_mark"`；`RecognitionEvent`/`RecognitionText` 结构不变。

## 2. 识别（新 producer `tools/local-pitch-detector/section_mark_producer.py`，纳入 worker source identity）

- 复用既有 `expression_context_png`（S1 crop 上方 16×line-spacing 带）与 `expression_text_producer._candidates` 的候选框、同一 RapidOCR `_engine()`、同一 padding/×1.5 预处理；**无 truth/页码/系统 id/固定坐标**。
- 对每个候选框 OCR，取 `_flatten_tokens` 的字符 token，**按 x 排序**（RapidOCR 的 word groups 可能把 `【` 排在后面）；匹配 token 序列 `【` + 1 个 token + `】`：
  - 内层 token ∈ `一二三四五六七八九` → 数字；
  - 内层 token ∈ `- — – − _` → 仅此括号内语境下归一为 `一`（OCR 在 p1 会把横写 `一` 读成 `-`）；
  - 三个 token 的最小置信度 ≥ 0.80；其他（非数字/多个 token/低置信）忽略。
- 输出 `text = "【" + 数字 + "】"`（truth printed_text），confidence = 三个 token 平均置信度；bbox 归一化 = 候选框（与 expression_text 同口径，`norm_y = (y - band_top)/crop_h`）；measure 归属沿用 expression_text 的 `_measure_for_x`（按事件 x 跨度最近/重叠，中心 x 定小节）；id `section-NNN`（与 `expr-NNN` 不冲突）。
- 与 expression_text 互不干扰：既有 `expression_text_producer._clean_segment` 明确剥离 `【[^】]{0,12}】` 并排除纯数字，所以同一行 `【一】自由地慢起渐快` 仍只产出 `instruction=自由地慢起渐快`；本 producer 只追加 `section_mark=【一】`。
- 失败开放：无 OCR runtime/models、无 band、非 2D/尺寸不匹配、任意异常 → 原样返回 line_result。
- **source identity**：`worker.py` import + identity 条目加入 `section_mark_producer.py` → source 变化（lock/`LocalRecognitionHost` 同步）；weights/params 不变。
- **S5**：`S5UpstreamProjection` 只处理 `instruction`，本轮不扩展（真实 App 走 adapter）；已知边界。

## 3. 保存 / 回读 / 合并

- `NewRecognitionAdapter`：`text.kind == "section_mark"` 且非空 → 写 `<direction placement="above"><direction-type><rehearsal>【一】</rehearsal></direction-type></direction>`；`instruction` 路径不变；其他 kind 不写。
- `MusicXmlParser` 既有 `<rehearsal>` 路径读回 `Score.rehearsal_marks`（`RehearsalMark(measureIndex, text)`）；`MusicXmlExporter` 既有 `writeRehearsals` 写回；`OmrBookMerger` 既有 rehearsal_marks 合并 + 页偏移。无新映射。

## 4. 显示

- `GlyphFactory.build` 新增 `rehearsalMarks: List<RehearsalMark> = emptyList()` 参数（`ScoreLayoutEngine` 两处调用传 `score.rehearsal_marks`）。
- 新 kind `rehearsal_mark`（`REHEARSAL_MARK_KIND`）：在 expression_text 之后插入（`insertRehearsalMarks`），锚该小节第一列 x；y 用同一 obstacle ceiling（`ceiling - chord_symbol_gap - text_font_height`）——与 expression_text/tempo 同一条上方避让车道，不与它们重叠；宽 = `text.length * chord_symbol_char_width_spaces * space`（与 expression_text 同口径），高 = `text_font_height_spaces * space`，`event_linear_index=null`。
- `SystemVerticalExtents.STAFF_SIDE_KINDS` 加 `rehearsal_mark`；`SystemPainter` 新 `KIND_REHEARSAL_MARK` → 复用 `drawChordSymbol` 的左对齐文本框（CJK + 全角括号已有 expression_text 的 FallbackMusicFont 文本路径）。
- 未改其它 kind 的绘制/计数；`SystemPainter` 未知 kind 仍 skipped。

## 5. 测试

- Python：新增 `test_section_mark_producer.py`（7 例）——标准 `【二】`、OCR 把 `一` 读成 `-`、RapidOCR 乱序按 x 排序、非数字/十/多 token 拒绝、低置信拒绝、无 band fail-open；`unittest discover` 计数 243→**250**。
- Kotlin：新增 `RehearsalMarkGlyphTest`（3 例：上方左对齐 glyph、无 mark 不发、与同锚点 expression_text 不重叠）；`NewRecognitionAdapterTest.printedSectionMarkIsSavedAsRehearsalDirectionAndReadBackIntoScore`（写 `<rehearsal>`、读回 rehearsal_marks、不变成 expression_text、other 不写入、无 unparsed）；total 1974 → **1978？**（待汇总）。
- 固定 63 重放（同 slice182 输入）：验收 9 条 section_mark；其它类别/字段不得回归（去掉新增 section_mark text 后应与 slice182 逐字节相同，除 source/identity 字段）。

## 6. 边界

- 不改 `expression_text` 现有 21 条输出；section_mark 与 instruction 可同测共存。
- 不改其它类别；只做 rank 14。
- Python 系统 `python3` 3.15 崩问题仍用 venv Python 按同算法重盖 snapshot。
