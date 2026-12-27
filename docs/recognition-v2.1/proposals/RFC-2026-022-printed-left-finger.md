# RFC-2026-022（计划内执行记录）：印刷左手指法数字 `1`/`4`

- **日期**：2026-12-27。
- **计划出处**：精修 #05 D-053 `marking-repair-checklist.json` **rank 15 `fingering_left`**（6 条）；slice183 section_mark 已二轮独立 QA PASS（open P0/P1/P2=0）。
- **完成项**：识别→传输→保存→回读→显示全链；**无契约/schema 变更**（LineResult 1.1 `event.finger_left` 字段、Score `Event.left_finger`、adapter `<technical><fingering>`、parser 读回、exporter、layout `left_finger` glyph 全部早已存在——本轮只补像素 producer）。
- **不变**：不改 truth/权重/阈值/params/路线；S5 候选装配不扩展；不开始 rank16；不宣称 D-053 关闭/GA/真 iPad。

## 1. 识别（`semantic_producer`）

- 在既有 top finger-context 带（右手指法/重音/1-4 共用带，`finger_context_png`）新增：
  - `_finger_left_candidates(components, spacing, image_height, ocr_digit=None)`：沿用右手指法的 band 局部性规则（必须距 band 底 ≥2.75×spacing）；几何限定 `h 1.05..1.45×sp, w 0.45..1.20×sp, area 0.30..1.00×sp², fill≥0.45`。
    - **数字 1**：窄高形（`w ≤0.78×sp` 且 `area ≤0.62×sp²`）→ 直接判 1（右手指法 i 更窄 ≤0.45sp 且已由 `_finger_glyph_candidates` 归类，本函数先排除右手指法已用的组件）。
    - **数字 4**：较宽形 → 仅当 OCR（同一 RapidOCR 运行时 `expression_text_producer._engine()`，patch 同 expression 预处理，边距/2×缩放）token == "4" 且 conf≥0.80 才接受；同带 tuplet `3`、CJK 七/八（OCR 丁）、6 等一律拒绝。
  - `_annotate_finger_left_fields(...)`：与 `_annotate_finger_right_fields` 相同的 voice-1 note 目标与绑定口径——最近 notehead ≤0.69×spacing、与第二近者≥0.30×spacing 才唯一绑定；写入 `event["finger_left"]="1"/"4"`；无唯一目标记 `sem-finger-left-unmatched-*`，多候选/已有值记 `sem-finger-left-conflict-*`（不改原值）。无 truth/页码/系统 id/固定坐标。
  - 调用顺序：`_annotate_finger_right_fields` → `_annotate_finger_left_fields` → `_annotate_accent_fields`。
- **source**：`semantic_producer.py` 在 worker identity 清单内 → source 变 `2c8b3d7e…b1df`；`lock.json`/`LocalRecognitionHost.kt` 同步；weights `0d62838e…22cd`、params `20a813f4…9b55` 不变；contracts snapshot `7b764fe6…893d` 不变（无契约改动）。
- **失败开放**：无 band / 无 OCR runtime / 任意异常 → 不产生 finger_left（原 LineResult 不变）。

## 2. 保存 / 回读 / 显示（既有承载，无改动）

- LineResult 1.1 `event.finger_left`（"1"|"2"|"3"|"4"|null，schema 既有）→ `RecognitionEvent.fingerLeft`（LineResultParser 既有）→ `NewRecognitionAdapter` 既有 `<notations><technical><fingering>1</fingering>…` 写出（仅 kind note；与 pluck 并列时 `<fingering>` 先、`<pluck>` 后）→ `MusicXmlParser` 既有 `<fingering>` 读回 `Score.Event.left_finger` → `MusicXmlExporter` 既有 `<fingering>` 写回 → `GlyphFactory` 既有 `left_finger` glyph（`annotation.showsFingering`，六线谱圈号）→ `SystemPainter` 既有绘制。本轮未改这些路径，未新增 glyph kind。
- S5 候选装配未扩展（真实 App 走 adapter）。

## 3. 固定 63 重放 / 审计 / 评分

- 63 重放（同 slice183 输入）：exit0、63/63 strict schema；**把新增 finger_left 复位为 null 后 63/63 与 slice183 旧字段全等**；60 份逐字节同、3 份只新增 finger_left（p006-s01：【1→C6 n026，4→E6 n027】；p007-s03：【1→C6 n007，4→E6 n008】；p009-s04：【1→C6 n020，4→E6 n021】）。
- 6 条 truth：`p007-T19 finger=1 → n026 C6`、`T20 finger=4 → n027 E6`、`p008-T22 1 → n007 C6`、`T23 4 → n008 E6`、`p010-T70 1 → n020 C6`、`T71 4 → n021 E6`；accent/其它 finger_right 等未受影响（同 slice183）。
- 评分 `score_d053_slice184_finger_left.py` → `marking-score-r224.json`：**fingering_left truth 6 / predicted 6 / full 6 / identity 6 / matched 6 / missing 0 / incomplete 0 / wrong 0 / extra 0**；总表 full **850/932（91.2017%）**、identity **853/932（91.5236%）**、matched 857、missing **75**、incomplete 4、wrong 3、extra 35、predicted 892；**其余 19 类与 R223 逐项同**。
- 审计 `audit-finger-left-slice184.json`：schema 63、old_fields 0 回归。

## 4. 测试 / 构建

- Python：`test_finger_left.py` +5（窄高茎→1；宽形仅 OCR 4；OCR 读 3/6/八/七/None 拒绝；贴 band 底拒绝；方块/过宽拒绝）→ **255/255 OK**；lock 2/2。
- JVM 六套 `--rerun-tasks` **1978/1978**（未改 Kotlin；recognition 413、musicxml 119、layout 329、ui 136、ios 952、cli 29）。
- `installDist` exit0；`MODE=release` exit0 → release **`8519f510939aca9953342c041988de1c511460b1202c3063f4c3937bd3af162b`（50,919,600 B）**；validate_schemas 5 OK；snapshot `7b764fe6…893d` 不变。

## 5. 边界 / 下一轮

- 未做 QA/真实 App 15 页/真实保存 XML `<fingering>` 回读/reader `left_finger` glyph 核验/真 iPad。
- 仅 rank15；`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`、`real_ipad_tested=false`；D-053 仍唯一 running、未验收；公开队列 50、新独立缺陷 0。
- **下一轮**：独立 QA 在 release `8519f510…162b` 上：全新空模拟器 App 15/15 READY/SAVED、63/63 HTTP200、live=独立重放；真实保存 XML `<fingering>1/4` 6 条且 parser 回读 `Score.Event.left_finger`、旧载体（pluck/fingering）不变；默认 reader `left_finger` 6 glyph 在既有的六线谱位置 + 无新增重叠/越界 + 分页回归；PASS 后按 checklist **rank 16 `technique_text`**（2 条）。
