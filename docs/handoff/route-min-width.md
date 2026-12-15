# 路线 L-D2：双谱表横向最小宽度

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、进度与差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-diff.md`](route-diff.md)（L-D2/L-D3/L-D10）、
> [`route-tab-zones.md`](route-tab-zones.md)（L-D8 三区，本批的宽度口径依赖它）、
> [`route-annotation.md`](route-annotation.md)（L-D5 四档，本批保持其坐标不变式）。

---

## 0. 一句话结论

《双谱表排版技术路线》§4.2–4.3 的 `minWidth = max(width5, widthT, MIN_EVENT_WIDTH)`
与「相邻中心距 ≥ `(minWidth[i] + minWidth[i+1]) / 2`」已落到 `SpacingModel`：
新增 `MinWidthModel` 按当前字形目录计算 width5/widthT，间距取
`max(时间弹性间距, 半宽和)`。默认 2.0 space 的时间间距仍主导**无临时记号**的谱面，
所以视觉基线 10/10 为 0 px、无需重出；相邻两列都带临时记号等更宽字形时，宽度下限
自动接管。`core:layout:jvmTest` 102→113（+11），全仓 `jvmTest` 全绿，iOS arm64 与
Android debug 编译通过。**L-D2 记为已对齐（引擎侧）**。2026-12-16 L-D6a 已补上临时
记号真实字形与左右不对称包络（见 `route-accidental.md`、ADR-048）；2026-12-16 L-D6b 又补上
逐音符尾宽度（`width5 += flag_width`、右包络按符干右缘 + flag_width；成杠音符不逐音
符尾也不预留；见 `route-rhythm.md`、ADR-049）。剩余宽度项（附点、装饰音、斜符杠）
随后续契约 PATCH 等一起补。

## 1. 路线规格

《双谱表排版技术路线》§4.2–4.3、§11.1：

- 每个事件的横向最小宽度：`width5 = 符头宽 + 左侧临时记号宽（若有）+ 右侧附点宽（若有）`；
  `widthT = 品位数字宽（按显示层级决定是否为 0）+ 圈号宽 + pima 宽`；
  `minWidth = max(width5, widthT, MIN_EVENT_WIDTH)`。
- 相邻事件：`actualX[i] = max(理想位置[i], actualX[i-1] + (minWidth[i-1] + minWidth[i]) / 2)`。
- 两端对齐只放大空隙，不得破坏最小间距（L-02：任意相邻事件的字形包围盒不相交）。
- 高把位 10–19 的两位数品位必须按两位算宽（§4.2「最容易漏的一点」）。

原实现（L-D2 之前）：`SpacingModel.gapBetween` 只算
`minimum_note_spacing_spaces(2.0) + quarter_note_extra_spacing_spaces × sqrt(Δ四分音符)`；
`GlyphFactory` 发出的品位数字宽度、圈号字高、pima 宽、加线宽都没有进入 `gaps`。
2.0 space 在默认字形下碰巧够用，但没有按路线公式证明，也没有两位数的专项测试。

## 2. 裁决（ADR-047）

### 2.1 widthT 取 max，不取路线的字面求和

路线字面是 `widthT = 品位数字宽 + 圈号宽 + pima 宽`。L-D8 已把三者放到
`ABOVE_TAB` / `TAB` / `BELOW_TAB` 三区，共用同一个 `event_x`，**横向完全重叠**。
这时需要的包络宽度是 `max(品位数字, 圈号, pima)`；求和会把每个带圈号和 pima 的列
撑到 3.5 space 以上，与三区设计自相矛盾，也会让默认谱面大范围重排。
`width5` 的临时记号/附点与符头是**横向相邻**的，所以仍是相加（见 §2.3）。

### 2.2 宽度不随标注层级变化

路线说 widthT 的品位数字宽「按显示层级决定是否为 0」。但 ADR-044/L-D5 已把
「切换 `FULL`/`PERFORMANCE`/`MINIMAL`/`NONE` 不改变 `event_x`、断行、分页与
system 高」作为产品不变式；若宽度随层级变化，切换层级会重排整页。本实现按**全标
（FULL）最坏情况**计算：品位数字总是计入，事件上有圈号/pima 就计入，层级只过滤
发射的字形。`MinWidthTest.width_model_ignores_annotation_level_and_keeps_event_x`
在窄间距下专门验证四档 `event_x` 逐位相同。

### 2.3 参与宽度的项目（当前字形目录）

| 项目 | 宽度（space） | 说明 |
|---|---|---|
| 符头/休止符 | `notehead_width_spaces = 1.18` | 所有音符与休止符 |
| 临时记号 | `accidental_width_spaces = 1.0` | 按 `Event.accidental_display` 预留；L-D6a 已发射同宽字形 |
| 谱表外加线 | 与 `ledger_line_width_spaces = 1.7` 取大 | 有加线的音；加线宽于符头 |
| 品位数字 | `位数 × text_char_width_spaces = 0.62` | 10–19 按两位；按 FULL 口径总是计入 |
| 左手指号圈号 | `text_font_height_spaces = 1.3` | 字高即宽（圆） |
| 右手 pima | `text_font_height_spaces × pima_width_font_heights = 1.3 × 0.8` | 新增规则字段；`GlyphFactory` 与宽度模型共用 |
| 下限 | `minimum_event_width_spaces = 1.5` | 新增规则字段；大于当前最宽单个标记 1.3 |

一个列可以是和弦/多声部同时发声的多事件：`MinWidthModel.minWidthSpaces` 对每侧取
**最宽的事件**（列内所有事件共用一个 `event_x`，不是把它们宽度相加）。

未计入（当时做不到或尚未有字形）：

- **附点**：`contracts/idl/Model.kt` 的 `Event` 没有附点字段，做不了「若有」的判定；
  需要契约 PATCH 后补。
- **符干/符尾/符杠/装饰音**：`GlyphFactory` 尚未发射（L-D6）。
- **临时记号的左右不对称**：L-D2 当时按路线公式对半分；L-D6a 已补上
  `MinWidthModel.extentsSpaces` 与 `rightExtent[i] + leftExtent[i+1]` 间距下限
  （`route-accidental.md`、ADR-048），无临时记号时几何不变。

## 3. 实现

### 3.1 新文件 `MinWidthModel.kt`

- `MinWidthModel(rules).minWidthSpaces(column)`：逐事件算 `width5` 与 `widthT`，
  返回 `max(width5, widthT, rules.minimum_event_width_spaces)`。
- `width5`：休止符取符头宽；音符 = 符头宽 +（有 `accidental_display` 时）临时记号宽，
  若 `VerticalMapper.staffSteps` 产生加线则再与 `ledger_line_width_spaces` 取大。
- `widthT`：与 `GlyphFactory` 的发射条件一致——必须 `string_id` 合法才计入；品位数字按
  `fret.toString().length`，圈号与 pima 按事件上是否有左手/右手标记。
- 不读 `AnnotationLevel`（见 §2.2）。
- 纵向仅用 `VerticalMapper(rules, staff_top = 0.0)` 判「要不要加线」，不参与任何 y。

### 3.2 `SpacingModel`（`LayoutModel.kt`）

`gaps(columns)` 先算每列 `minWidths`，相邻间距改为：

```
gap(i) = max(最小间距 + 0.0/1.6 × sqrt(Δ四分音符), (minWidth[i] + minWidth[i+1]) / 2) × space_px
```

最后一项仍是 `minimum_note_spacing_spaces × space_px` 的占位（最后一个列没有「下一个」）。
`maximum_note_spacing_spaces` 只封顶时间弹性项，不封顶宽度下限（否则宽字形会被截回去）。
`positionColumns` 的两端对齐只把 gap 按比例放大、不缩小，因此宽度下限在断行与对齐后仍然成立。

### 3.3 `GlyphFactory`

pima 宽度从写死的 `textHeight * 0.8` 改为 `textHeight * rules.pima_width_font_heights`，
使「算的宽度」与「画的字形」共用同一个规则值，避免未来漂移。

### 3.4 规则、版本与缓存键

- `LayoutRules` 新增三个字段：`minimum_event_width_spaces = 1.5`、
  `accidental_width_spaces = 1.0`、`pima_width_font_heights = 0.8`；构造期校验
  `minimum_event_width_spaces > 0`、`accidental_width_spaces ≥ 0`、`pima_width_font_heights > 0`。
- `DEFAULT_RULES_VERSION` `layout-rules/1.4.0` → `1.5.0`，演奏预设同步
  `layout-rules/1.5.0-space2.88mm`；`ENGINE_VERSION` `layout-engine/0.7.0` → `0.8.0`。
- `layout_id` 追加最小间距/弹性/上限、`minimum_event_width_spaces`、
  `accidental_width_spaces`、`pima_width_font_heights`、符头/文字高度与字符宽：
  这些字段现在直接影响 geometry，换规则版本但局部改字段时也不能撞缓存。
- `contracts/` 未改，契约快照未变。

### 3.5 默认几何是否变化

- 无临时记号、无加线的常规列：`width5 = 1.18`，`widthT = max(1.24, 1.30, 1.04) = 1.30`，
  半宽和最大 1.30 space < 默认 2.0 space，**间距不变**，所以默认谱面与视觉基线逐像素相同。
- 相邻两列都带临时记号：`width5 = 1.18 + 1.0 = 2.18`，半宽和 2.18 > 2.0，间距自动加到
  2.18 space；只有这类列会移动。测试 `accidental_columns_widen_gap_beyond_default_minimum`
  用把弹性系数置 0 的规则验证。
- 把 `minimum_note_spacing_spaces` 调小（如 0.5/1.0）或关闭弹性（0.0）时，宽度下限接管；
  单元测试都用这类窄间距规则，让宽度项单独可见。

## 4. 测试与验证

新增 `MinWidthTest` 11 例：

1. `two_digit_fret_is_wider_than_one_digit`（9 品 1.18 / 12 品 1.24，两位数按两位）；
2. `width_t_is_max_of_vertically_stacked_tab_markers`（品位 1.24 / 圈号 1.30 / pima 1.04 → 1.30）；
3. `chord_column_takes_the_widest_event_not_the_sum`（和弦列取最宽事件）；
4. `accidental_reserves_left_width_even_before_the_glyph_exists`（1.18 + 1.0 = 2.18）；
5. `ledger_line_width_participates_in_width5`（E6/A3 加线 1.7；E4 仍 1.18）；
6. `minimum_event_width_is_the_floor`（1.5 下限；2.18 仍可超过下限）；
7. `adjacent_columns_use_half_width_sum_as_gap_floor`（gap = 1.24 space，最后一项仍 0.5）；
8. `default_spacing_still_dominates_narrow_glyphs`（默认 2.0 space 主导）；
9. `accidental_columns_widen_gap_beyond_default_minimum`（2.18 > 默认 2.0）；
10. `width_model_ignores_annotation_level_and_keeps_event_x`（窄间距下四档 `event_x` 相同）；
11. `invalid_width_rules_are_rejected`（三个新规则字段的构造期校验）。

另有 `LayoutContractEdgeTest` 的引擎版本断言更新到 `layout-engine/0.8.0`。

实测：

| 项目 | 结果 |
|---|---|
| `:core:layout:jvmTest` | 113 例全绿（原 102，+11） |
| 全仓 `./gradlew jvmTest` | 通过（含 iOS app、ui、core 各模块） |
| 视觉回归 `bash _ci/visual-check.sh` | 10/10，全部 0 px；基线未重出（137 KB） |
| `:ios:app:compileKotlinIosArm64` | 通过 |
| `:android:androidApp:assembleDebug` | 通过（需 `ANDROID_HOME=$HOME/Library/Android/sdk`） |
| G0（实现） | A3 通过；`89d5571`，6 文件 / 165 行 |
| G0（测试） | A3 通过；`16a7aeb`，1 文件 / 208 行 |

提交：

- `89d5571 feat(layout): L-D2 最小横向宽度模型与间距下限（T-0301）`
- `16a7aeb test(layout): L-D2 最小宽度、两位数品位与标注层级不变性回归（T-0301）`
- 文档提交见 `git log`（本文件、ADR-047、route-diff、status）。

## 5. 限制与下一步

1. **L-D6 仍是主要的后续**：临时记号字形已由 L-D6a 补上；L-D6b 已补上符干/符尾/
   符杠与空心符头（逐音符尾宽进 `width5`/右包络；成杠不预留符尾宽；符干在符头半宽内
   不单列；见 `route-rhythm.md`）；L-D6d 已补上附点（契约 1.1.0 `Event.dots`，
   `dotAdvance` 进 `width5`/右包络；见 `route-dots.md`）。仍要补的宽度项：
   - 装饰音、斜符杠/符杠缺口（系统上留白按符干重算已由 L-D6h 补上）；
   - 把位号与上方标记的统一避让（ADR-045 的极端高音限制）仍在。
2. **不对称包络**：已由 L-D6a 落地（实际左右包络进间距下限；窄间距 L-02 碰撞断言在
   `AccidentalGlyphTest`）。通用「任意两个字形包围盒不相交」的整 system 断言仍未加。
3. **L-D10 场景**：本批补的是宽度模型的单元测试与标注层级不变性；「高把位密集 16 分」
   的整页/视觉场景（两位数品位连续列 + 真实视口）仍未加，下一步可加入视觉用例。
4. **真实乐谱复核**：L-D2 时五首黄金集没有 `accidental_display` 字形（无 `<accidental>`
   且补记规则未触发相邻记号）；L-D6a 已加第 11 个构造谱视觉用例，真实导入谱的临时
   记号逐页复核仍未做。
5. `NONE` 的纯五线谱重排（L-D4）与字号缩小/横向滚动仍未做；`NONE` 仍占 TAB 竖向空间。
   L-D4 属于溢出处理，与本批的「最小宽度 / 间距下限」是两件事。

## 6. 文件清单

- 新增：`core/layout/.../MinWidthModel.kt`、`MinWidthTest.kt`、本文件、ADR-047。
- 修改：`LayoutModel.kt`（`SpacingModel`）、`LayoutRules.kt`（3 个字段/校验/版本）、
  `GlyphFactory.kt`（pima 宽）、`ScoreLayoutEngine.kt`（`ENGINE_VERSION` 与 `layout_id`）、
  `LayoutContractEdgeTest.kt`（版本断言）、`docs/handoff/route-diff.md`（L-D2/L-D10/下一步）、
  `agents/status.yaml`（T-0301/T-0306）。
