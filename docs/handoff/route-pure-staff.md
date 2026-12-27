# 路线 L-D4：纯五线谱重排（NONE 不再占六线谱竖向空间）

> 交接对象：后续排版/渲染（A3）、客户端（A4）、视觉回归（A7）、进度与差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-annotation.md`](route-annotation.md)（L-D5 四档标注）、
> [`route-tab-zones.md`](route-tab-zones.md)（L-D8 纵向三区）、
> [`route-vertical-extents.md`](route-vertical-extents.md)（L-D6h 逐行纵向实测）、
> [`route-diff.md`](route-diff.md)（L-D4）。

---

## 0. 一句话结论

`AnnotationLevel.NONE`（纯谱）从本批起**真正重排竖向**：system 内容高不再包含
`staff_to_tab_gap_spaces` 与六线谱的 10 space 空白，只按五线谱的 4 space 计，
分页按纯谱 pitch 重新装填，每页能装更多行、页数更少；横向断行、system 数、
`event_x` 与 FULL 逐位一致。测量阶段改用 NONE 字形（只量五线谱侧），力度在纯谱下
改排在五线谱下方（仍不进避让），下符干/加线/力度越出五线谱末线时按实测撑高行距。
FULL / PERFORMANCE / MINIMAL 三档的分页、行高与字形**逐位未变**（L-D5 稳定性），
旧 27 张视觉基线逐文件未变。无契约 / schema / MusicXML / RenderRules 改动。

## 1. 为什么现在补

L-D5 当时为了让四档切换不改变分页，测量固定用 FULL，NONE 虽隐藏了六线谱字形，
仍占着六线谱的 10 space + gap 4 space；`route-annotation.md`、`route-tab-zones.md`、
`route-diff.md` 都把它列为「纯五线谱重排（L-D4）未做」。这带来两个问题：

- 纯谱页面 23 space 的行 pitch 只比双谱表少一个字形集合，一页仍只放 7 行左右，
  留出大块空白；「纯五线谱」只是把 TAB 画成空白，不是真的重排；
- 力度在 NONE 下仍锚在六线谱下方（`tab_bottom` 下的一行 pima 位置），纯谱中就在
  页面里悬空一大截。

路线 §4.4 的溢出顺序（减小弹性空隙 → 换行 → 缩小字号 → 允许横向滚动）与
§7.2 的 NONE 纯谱是两件事。本批只做 **NONE 的纯五线谱重排**（各交接单里反复
点名的 L-D4 剩余项）；溢出顺序的其余步骤见 §4 未做项。

## 2. 实现

### 2.1 规则侧：按标注层级取内容高（A3）

- `core/layout/.../LayoutRules.kt` 新增两个 `internal` 函数：
  - `contentHeightSpaces(annotation)`：`annotation.showsTab` 为真取
    `content_height_spaces`（18 space），NONE 取 `staff_height_spaces`（4 space）；
  - `contentHeightPx(annotation)`：上一函数 × `space_px`。
  没有新增 `LayoutRules` 字段，算法里不写魔数；规则版本**不升**（`1.17.0` 不变，
  NONE 的语义变化由引擎版本号进缓存键）。

### 2.2 引擎：两阶段测量与分页对 NONE 走纯谱（A3）

`ScoreLayoutEngine`：

- 新增 `pureStaff = !annotation.showsTab` 与 `measureAnnotation = if (pureStaff) NONE else FULL`；
- 3a 测量：NONE 用 `AnnotationLevel.NONE` 生成本行字形（只含五线谱侧与力度），
  其余三档仍用 FULL；`SystemVerticalExtents.measure` 新增 `contentHeightPx` 参数
  （默认 `rules.content_height_px`，现有调用不变），NONE 传五线谱高——于是「下越界」
  按五线谱末线量，下符干/加线/力度会把 `system_padding_bottom_spaces` 按实测撑高；
- NONE 不参与 L-D8 的 `VerticalSpacing.requiredStaffToTabGapSpaces`（无六线谱标记，
  gap 不参与几何，保留规则原值）；`sliceRules.staff_to_tab_gap_spaces` 不取实测 gap；
- `pitchPx = sliceRules.contentHeightPx(annotation) + topPadding + bottomPadding`，
  `yBottom = yTop + sliceRules.contentHeightPx(annotation)`；
- 横向：`breakSystems` 与 `positionColumns` 一字未改，system 数 / `measure_span` /
  `event_x` 在四档之间仍完全一致（L-D4 只重排竖向）；
- `ENGINE_VERSION layout-engine/0.26.0→0.27.0`；`layout_id` 已含 `annotation.wire` 与
  `system.y_top/y_bottom`，纯谱与双谱表不会撞缓存键。

### 2.3 字形：纯谱的力度锚点（A3）

`GlyphFactory`：

- 力度顶边 `dynamicTopPx`：`showsTab` 仍为 `tab_bottom + 标记间隙 + 字高 + 0.5 space`；
  NONE 改为 `staff_bottom + dynamic_gap_below_markers_spaces`（直接贴五线谱末线之下）；
- 落位后取 `markerBottom`：`showsTab` 仍是整行最低 pima 的底边；NONE 改取本行最低的
  五线谱侧字形（符干/加线/谱线/小节线等）底边，力度整体排在其下 0.5 space；
- 其余字形（谱线/符头/符干/符尾/符杠/加线/休止/调号拍号/临时记号/附点/弧）沿用各
  自标注层级规则；NONE 隐藏 `string_line`/`fret_number`/`left_finger`/`right_finger`/
  `position`，小节线仍只画到五线谱末线（L-D5 已落）。

## 3. 验证

| 项 | 结果 |
|---|---|
| 契约/schema | 未改；快照与 `_ci/g0.sh` 通过 |
| 排版测试 | 新增 `PureStaffReflowTest` 4 例（NONE 行高只有 4 space / 横向断行与 `event_x` 不变 / 分页更少；纯谱力度在五线谱之下且不撞下一行；下符干撑高行距、字形不越页；纯谱只画五线谱记号）；更新 `AnnotationLevelTest`、`VerticalExtentsTest`、`PositionLabelTest`、`LayoutContractEdgeTest`；`:core:layout:jvmTest` 257→**261** |
| 应用测试 | `ScoreAnnotationPreferenceTest` 拆成「FULL/PERFORMANCE/MINIMAL 分页行高全不变」与「NONE 只重排竖向」；`:ios:app:jvmTest` 保持 **179** |
| 全仓 `jvmTest` | **1458→1462 例全绿**（layout +4；ui 102、app 179、musicxml 84 等未变） |
| 视觉回归 | 新增第 28 个用例 `28-pure-staff`（20 小节 × 8 个八分音符、7 行、544 字形、`notehead=160`，NONE）；旧 27 张逐文件未变、**28/28 0 px**；基线 27→28 张、526→**614 KB**（单张 ≤200 KB） |
| 平台编译 | `:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64`、`:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 通过 |
| G0 | A3 排版/渲染、A7 视觉、A0 文档各提交门通过（详见 §5） |

`28-pure-staff` 的场景：20 个小节 × 8 个八分音符（单声部、无调号/拍号变化），
NONE 下 7 行全部落在 800×1000 视口内（双谱表同谱面约 5 行/页）；图里只有谱号、
4/4 拍号、五条谱线、符头/符干/符尾与小节线，没有任何弦线、品位数字、圈号、pima
或把位号。`PureStaffReflowTest` 另用 80 小节固定夹具钉住「行数不变、`event_x`
逐列不变、页数严格减少、每页行数严格增加」。

## 4. 限制与下一步

1. **路线 §4.4 其余溢出步骤未做**：本次只做 NONE 的纯五线谱竖向重排；「减小弹性
   空隙 → 换行」的显式压缩、缩小字号（不低于下限）与仅编辑态横向滚动仍未实现。
   当前断行仍保留「不拆延音链 / 不拆小节、宁可超宽」的保守口径（`route-diff.md`
   L-D4 已记录的设计差异）；缩小字号会破坏四档统一的字形尺寸口径（ADR-046 的决定），
   横向滚动需要设备侧编辑态开关，均未在本批动。
2. **NONE 与其余三档不再有逐位相同的分页**：这是有意的（NONE 的页数通常更少）。
   从 NONE 切回 FULL/PERFORMANCE/MINIMAL 时页码按新分页重算，App 的 `pageCount`
   随之更新；`event_x` 与 system 归属不变，批注锚点（按 system/列/符头）仍可定位，
   但页码可能变化，阅读进度需按 system/事件定位而不是旧页码。
3. **NONE 下把位号与全部指法提示隐藏**：`position` 也隐藏（L-D5 表），纯谱不提供
   换把提示；`MINIMAL` 仍带把位号与六线谱。
4. **NONE 的力度位置**：改为五线谱下方、按本行最低五线谱侧字形避让；`cresc./dim.`
   发夹线、速度文字仍未做；力度不参与横向间距。
5. **NONE 的系统上/下留白仍按实测**：普通行保持 `system_padding_top_spaces=3`、
   `system_padding_bottom_spaces=2` 下限；只有符干/加线/力度越界时才撑高。
6. **真实谱未逐页复核**：纯谱模式只在一个合成视觉用例与 80 小节夹具上验证；真实
   出版谱的纯五线谱分页与可读性仍需演奏者抽查。
7. 后续候选：L-D4 剩余的弹性空隙压缩 / 字号下限缩小 / 编辑态横向滚动（需设备侧
   确认）、弧参与纵向测量、跨列 voice lane、真实谱抽查。

## 5. 提交记录（L-D4 纯五线谱重排）

- `feat(layout)`：NONE 纯五线谱内容高与分页、`SystemVerticalExtents` 内容高参数、
  力度纯谱锚点、引擎 0.27.0（T-0301）
- 测试随实现提交：`PureStaffReflowTest` 4 例与既有测试更新（T-0301/T-0304）
- `test(visual)`：新增 `28-pure-staff`（T-0306）
- 后续文档提交：本文件、ADR-066、`route-diff.md`、相关 route 交叉引用、
  `agents/status.yaml`、`docs/PROGRESS.md`
