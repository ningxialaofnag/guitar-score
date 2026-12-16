# 整改 A-2a：六线谱弦名、行首小节号与品位数字描边（2026-12-16）

> 本批是 A-2 的第一片：先把「行首信息」和「数字从弦线浮出来」落到排版/渲染层。
> TAB 节奏开关、纯六线谱视图、三连音 `3`、A-4 推弦/预读、A-5 图例仍在后续切片。
> 规则版本 `layout-rules/1.23.0`、引擎 `layout-engine/0.35.0`、渲染规则
> `render-rules/1.3.0`；`contracts/` 未改。

> **2026-12-16 追加纠正（用户反馈）**：品位数字的方框不要。`fret_digit_outline`
> 默认改为 `false`（不再画四边细边），但 `cut_string_line_under_fret` 保持 `true`：
> 数字背后仍用 paper 色断口把弦线打断。渲染规则升到 `render-rules/1.6.0`。
> 用户的原话是「只能把线打断；打断不了就直接把字写上面」，所以保留断口、去掉方框；
> 需要时可显式 `copy(fret_digit_outline = true)` 打开。

## 落地

### 1. 左侧弦名 `e B G D A E`

- `GlyphFactory` 在六线谱弦线左端之外发射 6 个 `string_name` 字形；弦名右缘 =
  弦线起点 − `tab_string_name_gap_spaces`（默认 0.30 ss），不占 `event_x`，不参与
  横向断行。
- 字高沿用文字 em 1.75 ss；从上到下（第 1 弦到第 6 弦）是 `e B G D A E`。
- 只在 `showsTab` 时发射；纯五线谱（NONE）没有弦名。

### 2. 行首小节号

- 每个 system 在谱号左侧、五线谱首线上方发射 1 个 `measure_number` 字形，文本 =
  `measure_span.from + 1`（1 起）；左对齐的右侧锚点 = 系统左边界 − 0.30 ss，
  盒底 = 五线谱首线 − 0.25 ss。
- NONE（仅五线谱）也保留小节号；`SystemVerticalExtents` 会把它的上越界计入实测。
- 行内和弦名继续由现有 `chord_symbol` 发射，位置在谱表上方；本批没有把和弦名
  复制成「每行独立标题」，避免在没有和弦的地方凭空写和弦。

### 3. 品位数字深色描边

- `RenderRules` 新增 `fret_digit_outline`（默认开）与
  `fret_digit_outline_stroke_spaces`（默认 0.045 ss）；`fret_hole_padding_spaces`
  从 0.10 提到 0.16 ss，白底断口更大。
- 渲染顺序：先画 paper 色断口，再在断口四边画 ink 细边，最后画数字。
  关闭开关时退回原「只断弦线」效果。
- 线宽受现有 `min_stroke_device_px` 约束；1x 预览里会比实际 2x 设备略粗。

## 证据

- 全仓 `jvmTest`：**1623 项 0 失败**（core/layout 291→294、ui 104→106、
  core/musicxml 92、ios/app 287）。
- 新增 `SystemHeaderGlyphTest` 3 例（每行 6 弦名、每行 1 小节号、NONE 隐藏弦名但
  保留小节号）；UI 新增 `a2_string_names_and_measure_numbers_right_align_to_their_glyph_boxes`
  与 `fret_number_outline_is_drawn_around_the_string_cut`。
- 视觉回归：**31/31，0 px**；旧 31 张全部重出（每行都多了小节号；有 TAB 的行多了
  弦名；有品位数字的行多了描边）——基线 828 → 924 KB（单张仍 ≤200 KB）。
- iOS arm64 `compileKotlinIosArm64` 通过；Android debug `assembleDebug` 通过。
- 基线目录：`core-test/visual/baseline/`；本文无独立前后对比图，差异看 `10-performance`
  与 `07-cross-bar-tie`。

## 已知限制 / 下一片

- 小节号是「本行第一个小节」的每行重复，不是每小节都印；1 起，未处理弱起特殊编号。
- 弦名固定标准调弦 `e B G D A E`；特殊调弦不回显实际音名。纯五线谱不显示弦名。
- 品位数字描边已按用户追加反馈默认关闭（只保留弦线断口）；`FULL` 的左手圈号/右手
  pima 仍在，A-5 的图例与开关未做。没有 iPad 截图。
- TAB 节奏开关（默认开）、纯六线谱视图、三连音 `3` 尚未接线；A-4 的 `½↑`/预读数据
  当前 `contracts/` 没有对应字段（`SlurKind` 只有 H/P/slide/legato），后续按
  「不改契约」的口径确认可用数据来源，不凭空生成技法。
- 和弦名仍只在显式 `<harmony>`/人工输入处出现，未做成每行顶部独立标题；
  `ChordFrame` 仍不渲染指板图（按 ADR-081/用户手册 A-3）。
