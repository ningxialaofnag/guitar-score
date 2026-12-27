# 路线 L-D8：六线谱纵向三区与按行自适应谱表间距

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、进度与差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-diff.md`](route-diff.md)（L-D8 / L-D10）、
> [`route-position.md`](route-position.md)（L-D9 把位号，本批未动）、
> [`route-annotation.md`](route-annotation.md)（L-D5 四档，本批未改层级表）、
> [`visual-regression.md`](visual-regression.md)。

---

## 0. 一句话结论

路线 §7.4 的 `ABOVE_TAB` / `TAB` / `BELOW_TAB` 三区已落到图标字形层：
左手圈号统一在六线谱上方、品位数字居中在弦线上、右手 pima 统一在六线谱下方；
同一列同一位手指号只画一个圈号。低音区的符头/加线占住上方时，按路线「拉开两谱表之间的
距离」**按行**加高 staff↔tab gap，分页按实际行高顺序装填。视觉回归十张基线已重出并逐张
看过；`core:layout:jvmTest` 94→102 全绿，全仓 `jvmTest` 全绿。**L-D8 已对齐**；剩余的是
`BELOW_TAB` 只放一行 pima 的初始区高与上方标记统一避让（L-D6）；纯五线谱重排（L-D4）
已由 `route-pure-staff.md` 落地（NONE 跳过本表的 gap 自适应）。

## 1. 背景与规格

《双谱表排版技术路线》§7.4 的三区表（初始工程值）：

| 区 | 纵向位置 | 放什么 | 区高 |
|---|---|---|---|
| `ABOVE_TAB` | 六线谱之上 | 左手圈号 ①②③④ | 1.2 倍字号 |
| `TAB` | 六条弦线之间 | 品位数字（若显示）+ 符干 | 6 条弦线的总高 |
| `BELOW_TAB` | 六线谱之下 | 右手 pima | 1.0 倍字号 |

同节还要求：圈号与第 1 条弦线的间距 ≥0.3 倍字号、pima 与第 6 条弦线 ≥0.3 倍字号；
空间不足时优先级为「保证不重叠 → 拉开两谱表之间的距离 → 缩小字号但不低于下限 →
减少本行小节数（重新断行）」。L-12（圈号/pima 纵向间距 ≥0.3 倍字号）与 L-13（三区不
重叠）是验收条。

旧实现（T-0301）把圈号放在「自己那根弦线上方 1.25 space」、pima 放在「自己那根弦线
下方 1.25 space」，`VerticalAvoidance` 只在整段带内逐列错开。问题：

1. 1–6 弦混排时圈号落在弦间，不满足「统一在 TAB 上方/下方」；
2. `staff_to_tab_gap_spaces = 4.0` 只够低音区 C4/A3/G3 的符头加线（T-0303），再放一个
   1.3 space 的圈号需要约 4.665 space（G3）到 5.165 space（F3），4.0 放不下；
3. 如果只把锚点挪到上方而不处理碰撞，常见低音和弦会丢掉全部圈号（视觉用例 03/05
   在中间试跑时圈号数为 0，被结构自检拦下）。

## 2. 实现

### 2.1 分区几何：`VerticalZones.kt`（新）

- `TabZone`：`ABOVE_TAB` / `TAB` / `BELOW_TAB`；`TabZone.of(kind)`：
  `left_finger → ABOVE_TAB`、`right_finger → BELOW_TAB`、其余 → `TAB`。
- `TabVerticalZones(bandTop, bandBottom, tabTop, tabBottom, markerGapPx)`：
  - `aboveZoneBottom = tabTop − markerGapPx`；
  - `belowZoneTop = tabBottom + markerGapPx`；
  - `boxBounds(kind, height)`：圈号盒顶 ≥ `bandTop` 且盒底 ≤ `aboveZoneBottom`；pima 盒顶
    ≥ `belowZoneTop` 且盒底 ≤ `bandBottom`；品位数字的盒心必须落在首线与末线之间；
  - 三区在几何上互不侵占：`aboveZoneBottom` 在首线之上、`belowZoneTop` 在末线之下。
- `markerGapPx = tab_marker_gap_font_heights × 文字字号`（默认 0.3 × 1.3 space = 0.39 space），
  即 0.3 倍字号；`LayoutRules` 构造期要求 ≥0.3，小于此值直接拒绝（`route_gap_is_a_rule_with_a_hard_floor`）。

### 2.2 发射与去重：`GlyphFactory.kt`

- 左手圈号：锚点盒顶 = 首线 − 本列保留 − 字号，保留 =
  `max(0.3 倍字号, 首弦有品位数字时 0.5 倍字号)`（`VerticalSpacing.leftMarkerReservePx`）。
  首弦品位数字盒（1.3 space）向上越出弦线 0.65 space，0.5 倍字号 = 0.65 space，所以圈号
  整体排在数字盒之上，不会压数字。
- **同一列同一指号只发一个圈号**：1–4 一只手各只有一个，同列多个音写同一个指号只可能是
  同一根手指按多弦（横按/全横按）。`seenLeftFingers` 在列内去重；全横按六个 ① 只画一个，
  避免六个 ① 把 gap 拉到 14 space 的荒谬版面。指号不同的和弦（如指 1、2）仍各画一个。
- 右手 pima：锚点盒顶 = 末线 + gap；BELOW_TAB 的默认下留白 2 space 只放得下一行。
- 品位数字仍居中在弦线上（`lineY − 字号/2`），TAB 区锚点未改；同列重复数字仍按优先级
  在区内错开。
- `event_x`、字形中心与列内发射顺序均未改（F-04）。

### 2.3 避让：`VerticalAvoidance.kt`

- `resolve(..., zones)` 给每个可移动标记取本区 `BoxBounds`；候选位置既要避开已放标记与
  第 1 级障碍（符头/休止/加线），又必须完全落在本区盒范围内。
- `yieldThreshold` 从「整列一个」改为**按区各一个**：L-D8 起 ABOVE_TAB 丢圈号不再连带
  BELOW_TAB 丢 pima；同一区内仍是「低了就整类让路」的不变式，测试按区断言。
- 丢弃原因不变：`BAND_EXHAUSTED` / `DISPLACEMENT_LIMIT` / `PRIORITY_YIELD`；记账进
  `AvoidanceReport`。正常数据的圈号（最多 4 个不同指号，最大叠放位移 3.9 space ≤ 4.0）
  不会再因默认上限丢；pima 超出一行时记 `BAND_EXHAUSTED`。
- 结构线（谱线/弦线/小节线/谱号）仍不是障碍：品位数字必须居中在弦线上。

### 2.4 按行自适应 gap 与顺序分页：`VerticalSpacing.kt`（新）+ `ScoreLayoutEngine.kt`

`VerticalSpacing.requiredStaffToTabGapSpaces(rules, columns, firstColumn, columnCount)`：

```
对每一列（只在有左手圈号时）：
  lowest  = 本列所有非休止符头盒底超出五线谱末线的最大距离（不小于 0）
  count   = 本列不同左手指号数（与 GlyphFactory 去重一致）
  reserve = max(0.3 倍字号, 首弦有 fret 时 0.5 倍字号)
  need    = lowest + count × 字号 + reserve
本行所需 gap = max(默认 staff_to_tab_gap_spaces, 所有列 need)
```

- 只增不减；没有圈号的列不要求额外高度（低音符头可以照旧靠近六线谱）。
- 只算符头不算加线：谱表下方加线总在符头盒之上（`VerticalMapper.ledgerLineSteps`），
  符头盒底已是最低点。
- gap 计算**不读标注层级**（用完整指法数据），所以 FULL/PERFORMANCE/MINIMAL 的列、断行、
  分页、`y_top/y_bottom` 仍一致；NONE 仍保留 TAB 区（L-D4 未做）。
- `ScoreLayoutEngine` 为每个 system 构造 `sliceRules = rules.copy(staff_to_tab_gap_spaces = gap)`，
  用该规则算 `content_height_px` / `system_pitch_px` 和字形（`GlyphFactory(sliceRules, annotation)`）。
- **分页改为顺序装填**：`pageUsedPx + pitchPx > pageHeight − 2×topMargin` 就翻页；
  `PERFORMANCE` 仍一行一页。默认 gap 的谱面结果与旧的 `index / capacity` 逐位相同。
  测试 `adaptive_gap_repaginates_by_actual_system_height`（640 高视口）：普通版 3 行/页、
  自适应版 2 行/页，且逐行 `y_top` 等于按上一行实际 pitch 累加，不越页面下边距。

### 2.5 版本、规则与缓存键

- `LayoutRules` 新增 `tab_marker_gap_font_heights = 0.30`，构造期校验：
  ≥0.3 倍字号；默认 gap 与下留白减去 gap 后仍放得下一个字形。
- `DEFAULT_RULES_VERSION` `layout-rules/1.3.0` → `1.4.0`，`PERFORMANCE` 预设同步
  `layout-rules/1.4.0-space2.88mm`；`ENGINE_VERSION` `layout-engine/0.6.0` → `0.7.0`。
- `layout_id` 哈希加入 `tab_marker_gap_font_heights` 与每个 system 的 `y_top/y_bottom`
  （自适应高度是缓存键的一部分）。`contracts/` 未改、契约快照未变。

## 3. 测试与验证

### 3.1 单元测试

- `VerticalZonesTest`（新，8 例）：
  1. 单音列的圈号/品位数字/pima 位置：圈号盒底 = 首线 − 0.3 倍字号、pima 盒顶 = 末线
     + 0.3 倍字号、品位数字居中，0 丢弃。
  2. 5、6 弦两个音带不同左手指号：圈号都叠在 ABOVE_TAB（不再贴各自弦线），pima 只留
     第一个在 BELOW_TAB。
  3. 1 弦与 6 弦同时响：三区边界、标记互不相交、不压符头/加线。
  4. 低音 G3 + 两个不同圈号：gap 自动加高、两个圈号都在、只丢第 2 个 pima（BELOW_TAB
     容量独立）。
  5. 四音和弦（写谱开放弦 1–4，指 1/2/3/4，p/i/m/a）：4 个圈号、4 个品位数字、1 个
     pima；丢 3 个 pima。
  6. 同列三个音都写指 1：只画 1 个圈号、3 个品位数字照常。
  7. 64 小节两版对照：普通版 3 行/页、低音+圈号版 2 行/页；逐页逐行 `y_top` 顺序装填、
     行间距 = 实际 pitch、不越页面下边距。
  8. `tab_marker_gap_font_heights` 默认 0.3、0.29 被拒绝；下留白 1.5（放不下一个 pima）
     被拒绝。
- `LayoutAvoidanceTest`：
  - `markers_in_one_crowded_column_do_not_overlap`：3/4 弦两个音 → 5 个标记留下
    （2 品位数字 + 2 圈号 + 1 pima），只丢第 2 个 pima（BELOW_TAB 一行），无重叠。
  - `fret_numbers_keep_their_anchor_while_fingers_are_pushed_away`：品位数字逐位不动；两个
    圈号上下叠一个字高；pima 贴末线 + gap；最大位移 = 一个字形高。
  - `displacement_cap_turns_overflow_into_drops_under_the_report`：0.5 space 上限下 4 个
    留下、2 个丢（圈号 `DISPLACEMENT_LIMIT`、pima `BAND_EXHAUSTED`）。
  - `extreme_crowding_drops_lowest_priority_and_records_it`：六弦全响 + 圈号/pima →
    去重后 16 个标记，6 品位数字 + 4 圈号 + 1 pima = 11 留下、5 pima 丢弃；按区断言
    「同区 kept.max(rank) ≤ dropped.min(rank)」。
  - `normal_music_never_triggers_a_drop` 仍 0 丢弃。
- `LayoutLedgerLineTest`：
  - 低音 G3（两条加线）+ 1 弦 C5 的两个圈号都在、0 丢弃、gap 比默认 4 space 大；
  - 单音 G3 的品位数字仍居中，圈号也在（gap 自动加高，0 丢弃）。
- `LayoutContractEdgeTest`：`built_from.engine_version` 断言更新为 `0.7.0`。
- 测试计数：`:core:layout:jvmTest` **94 → 102**；全仓 `./gradlew jvmTest` 全绿；
  `:ui:jvmTest` 79、`:ios:app:jvmTest` 179 未改（App 未改布局 API）。

### 3.2 编译与门禁

- `:core:layout:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 通过
  （`ANDROID_HOME=$HOME/Library/Android/sdk`）。
- 视觉回归 `_ci/visual-check.sh`：十张基线重出并逐张看过，复跑 **10/10 全 0 px**。
- G0：
  - A3 `bc0e49c`（实现，6 文件 / 481 行）通过；
  - A3 `4912ed8`（测试，4 文件 / 506 行）通过；
  - A7 `6e5f57f`（视觉基线 + README/注释，13 文件 / 49 行）通过。
- **模拟器实测**（iPad Pro 13-inch (M5) / iPadOS 26.5，release 包
  `ios/build/GuitarScore-release.app`，先装后用 `simctl launch ... --open`）：
  Sor Op.60 默认 `PERFORMANCE`：左手圈号全部在六线谱上方（换把号 `I` 在谱表之上），
  右手 pima 在六线谱下方，品位数字按 `needsFretLabel` 只标例外处；两行 16 小节渲染正常，
  没有圈号落进弦间。截图 `assets/ios-tab-zones-sor-2026-12-16.png`（见 §4.2）。

## 4. 视觉基线变化（A7 重出）

`VISUAL_UPDATE=1 bash _ci/visual-check.sh` 重出十张 800×1000 基线，再跑普通检查 10/10
0 px。逐张看过的主要变化：

| 用例 | 旧（L-D8 前） | 新（L-D8） |
|---|---|---|
| 01-open-string | 圈号贴各自弦线 | 4 个圈号在 TAB 上方同一锚点，4 个 pima 在 TAB 下方 |
| 02-high-position | 圈号贴各弦 | 3 个圈号在 TAB 上方，pima 在下 |
| 03-full-barre | 6 个 ① 挤在弦间，只留部分 | 同一指号去重 → **1 个圈号 + 1 个 pima**；低音区自动加高 gap |
| 04-partial-barre | 3 个 ① 挤在弦间 | 去重 → 1 个圈号 + 1 个 pima |
| 05-chord | 圈号贴弦，只留 1 个 | 指 1、2 各一个 → **2 个圈号 + 1 个 pima**；低音区自动加高 gap |
| 06-ledger-lines | 圈号贴弦 | 2 个圈号在 TAB 上方（A3/G3 低音区把 gap 顶高），3 个 pima 在下 |
| 07/08/09/10 | — | 圈号/ pima 位置改到三区；行数、x、延音/连音/反复的既有断言不变 |

旧的 2026-12-14 基线记录已在该 README 标注为旧行为；新记录见
`core-test/visual/README.md`「基线检查记录（2026-12-16，L-D8 纵向三区）」。

### 4.1 未做的视觉项

- 未新增第 11 个含 `position` 把位号叠加的视觉用例（视觉 harness 写死 10 个；L-D9 的
  把位号已由 `PositionLabelTest` 与模拟器截图覆盖）。这是 L-D8/L-D9 的共同后续。
- 未改 `core-test/visual/src/.../VisualMain.kt` 的十例输入数据（含八度与弦品不一定按
  写谱八度一致的既有夹具），只更新注释说明 L-D8 行为。

### 4.2 模拟器实测

- 环境：iPad Pro 13-inch (M5) 模拟器（`FD76F0B0-8C0B-4995-956B-07FE0215752A`，已启动）、
  iPadOS 26.5、`MODE=release bash ios/build_app.sh` 重新打包、
  `xcrun simctl install booted ios/build/GuitarScore-release.app`、
  `xcrun simctl launch booted com.guitarscore.app --open sor-op60-no1-c-major`。
- 画面：Sor Op.60 No.1（默认 `PERFORMANCE`）两行 16 小节；第一行谱表上方见换把号 `I`，
  左手圈号（① ② ③ ④）全部在六线谱首线之上，右手 pima 字母全部在末线之下；品位数字
  只在 `needsFretLabel` 的例外处出现（如第二行的 `1/2/3`）。没有圈号落进弦间、没有
  pima 跑到 TAB 内、没有崩溃。
- 截图：`docs/handoff/assets/ios-tab-zones-sor-2026-12-16.png`。
- 未验：真实曲目全部逐页目视、Android 模拟器点开（本批只编译 assembleDebug）、
  `FULL`/`MINIMAL` 四档的模拟器切换（视觉 ten 例与 jvmTest 已覆盖，但本批未重新点 App
  工具栏）、极低音 + 多指号真实曲目的目视。

## 5. 限制与后续

1. **BELOW_TAB 只放一行 pima**：默认下留白 2 space（路线初始 1.0 倍字号区高），和弦里
   第 2 个及以后的 pima 每个都记 `BAND_EXHAUSTED` 丢弃。若要显示全部 pima，需要加大
   `system_padding_bottom_spaces` 或做按行动态下间距（会影响页高/分页），另开批次。
2. **同指号去重**：全横按只画一个圈号；圈号挂在同列第一个发射事件的 `event_linear_index`，
   逐音高亮/编辑面板可能只认其中一个音。横按括号/更多指法语义是另一张设计题。
3. **按行自适应 gap 会改分页**：低音区 + 圈号的行更高，可能让每页行数少于默认 7；本批
   测试固定一个 640 高视口的 3→2 变化。默认 1032×1376 的 `LayoutPageTest` 仍以普通行为
   7 行/页（未被本批改动）。
4. `NONE`（纯五线谱）当时仍保留 TAB 区的垂直空间与自适应 gap；已由 L-D4 纯五线谱重排
   关闭（`route-pure-staff.md`、ADR-066）：NONE 只按五线谱 4 space 计高、不再做本表的 gap 自适应。
5. `position` 把位号与上方高音/加线的避让仍是 ADR-045 的限制；本批未动 L-D6 的临时记号/
   符干/连音线字形。
6. 未在真实演奏者/专家样本上验证三区可读性；水平 x 仍是唯一时间轴（F-04），本批只改 y。
7. 真实曲库复核：bundled 五首的 App 层测试未因本批改坐标断言而失败（`jvmTest` 全绿），
   但尚未逐页目视复核所有真实曲目；建议在下一批用 release 模拟器过一遍 Sor/Lagrima。

**补记（2026-12-16，L-D6h）**：本文件的 `VerticalSpacing` 公式仍是 staff↔tab gap 的
**下限**。`ScoreLayoutEngine` 现在逐行按实际字形实测，再把符合本文件——「低音 + 圈号按列
配对、只增不减」——的 gap 与符干/符杠/加线的下探合并取 max；上/下留白同样实测，分页按
实际行高装填。普通行几何不变（视觉 16/16 0 px）。把位号也纳入上留白实测，因此本文件
限制 5 的「把位号进入上一行留白」关闭。详见 [route-vertical-extents.md](route-vertical-extents.md)、
ADR-055。

## 6. 提交与 G0

- `bc0e49c feat(layout): L-D8 三区纵向分区与自适应谱表间距（T-0301）`（A3）
- `4912ed8 test(layout): L-D8 三区、手指去重与自适应分页回归（T-0301）`（A3）
- `6e5f57f test(visual): L-D8 三区纵向基线重出与说明（T-0306）`（A7）
- 本交接单、ADR-046、`route-diff.md`、`agents/status.yaml`、`docs/PROGRESS.md` 的
  A0 docs 提交（hash 以提交后为准）。
- 提交后由 `bin/sync.sh`（post-commit hook）后台推 Gitee；GitHub 由既有 5 分钟镜像同步。
- **推送竞态说明**：首次未拆分前提交的 `5316b70`（实现+测试合计 987 行）已被 post-commit
  钩子自动推到 Gitee 并镜像到 GitHub；随后为通过 G0 的 800 行上限把它拆成
  `bc0e49c`（实现 481 行）与 `4912ed8`（测试 506 行）。因为 GitHub 镜像脚本**不 force**，
  不能强推重写远端；最终用 `e181da9`（`-s ours` 合并，tree 与 `31548a3` 完全相同）把
  `5316b70` 合入第二父，第一父链保留 `bc0e49c → 4912ed8 → 6e5f57f → 31548a3 → e181da9`。
  `5316b70` 是等价的合并提交，审计时按本节说明视为已拆分的中间态。

## 7. 证据位置

- 实现：`core/layout/src/commonMain/kotlin/com/guitarscore/core/layout/VerticalZones.kt`（新）、
  `VerticalSpacing.kt`（新）、`VerticalAvoidance.kt`、`GlyphFactory.kt`、
  `ScoreLayoutEngine.kt`、`LayoutRules.kt`。
- 测试：`core/layout/src/commonTest/kotlin/com/guitarscore/core/layout/VerticalZonesTest.kt`（新）、
  `LayoutAvoidanceTest.kt`、`LayoutLedgerLineTest.kt`、`LayoutContractEdgeTest.kt`。
- 视觉：`core-test/visual/baseline/`（10 张新基线 + `manifest.txt`）、
  `core-test/visual/README.md`、`core-test/visual/src/com/guitarscore/visual/VisualMain.kt`。
- 决策：`docs/adr/README.md` ADR-046（并见 ADR-044/045）。
- 差异表：`docs/handoff/route-diff.md` 的 L-D8/L-D10/下一步。
