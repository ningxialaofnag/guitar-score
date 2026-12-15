# L-D9：换把处把位号（`position` 字形）与物理把位口径

> 依据：《双谱表排版技术路线》§6.4、§7.2、§7.3；差异表 [route-diff.md](route-diff.md)
> 的 L-D5/L-D7/L-D9/L-D10；ADR-031（物理把位）、ADR-044（标注四档）、ADR-045（本批）。
> 日期：2026-12-16。任务卡 T-0301。

## 1. 结论

- `GlyphFactory` 现在在**换把处**发射 `position` 字形（`Glyph.kind` 开放字符串，
  不改契约）：大写罗马数字，水平中心 = 该列 `event_x`，纵向在五线谱之上。
  `ui/SystemPainter` 新增该 kind 的绘制（正文字体、字号 = `glyph.height`、按大写高度居中）。
- **只在换把处标**：把位检测跨 system 连续；曲首第一个有按弦音的事件簇标一次，
  之后物理把位变化才标（含换回第一把位的 `I`）；同一把位不重复标。
  全空弦列**不是把位**，跳过且不改变状态（Lágrima 的高音与空弦低音交替不会在空弦列
  上冒出一个 `I`）。
- **物理把位口径（ADR-031）落地到两处**：
  1. 换把检测与 `position` 文本用 `max(1, position)`，`position=0`（开放把位）与 `1`
     同属第一把位 `I`，0↔1 不算换把；
  2. `FretLabelPolicy` 的公式也改用物理把位：`fret != max(1, position) + finger − 1`。
     这样 `PERFORMANCE` 下显示 `I` 时，原始 `position=0`、⓶ 按 1 品一类音的品位数字
     会被补标出来，不会出现「把位号说 I、圈号说 2 品、实际是 1 品」的矛盾
     （见 §3，ADR-045）。
- 四档行为：`FULL`/`PERFORMANCE`/`MINIMAL` 都标 `position`；`NONE` 不标
  （`AnnotationLevel.showsPosition`）。`MINIMAL` 因此是「弦线 + 换把处把位号」，
  不再是空标注。
- 默认值不变：引擎默认 `FULL`、App 产品默认 `PERFORMANCE` 都不动；`event_x`、断行、
  分页、`system.y_top/y_bottom` 不变；`contracts/` 未改。
- 版本：`ENGINE_VERSION` `layout-engine/0.5.0` → `0.6.0`；`LayoutRules` 新增
  `position_label_gap_spaces = 0.40` 并把 `DEFAULT_RULES_VERSION` 从 `layout-rules/1.2.0`
  升到 `layout-rules/1.3.0`（演奏预设 `layout-rules/1.3.0-space2.88mm`）；
  `layout_id` 哈希加入该规则字段。

## 2. 规则与判定

### 2.1 罗马数字

`PositionLabelPolicy.roman(position)`：`1..19` → `I, II, III, IV, V, VI, VII, VIII, IX, X,
XI, XII, XIII, XIV, XV, XVI, XVII, XVIII, XIX`；其余（`null`/0/20+）返回 null。
只发大写；契约 `position` 的取值上限是 19。文本宽度按
`字符数 × text_char_width_spaces`（与品位数字同一估算口径）用于几何。

### 2.2 一个列的「把位」

`PositionLabelPolicy.columnPosition(column)` 取该列**第一个有按弦音（`fret > 0`）且
带指法结果**的事件的 `position`，归一成物理把位 `max(1, position)`。
全空弦列、休止列、没有指法结果的列返回 null。同一列多个事件若 `position` 不同
（同一手型本应共享，理论上不出现），取第一个符合条件的，保证确定可复现。

### 2.3 换把检测

`PositionLabelPlanner`（一次 `build` 一个，按 system 顺序调用）保存
`lastPosition` 与 `sawFrettedColumn`：

| 情形 | 是否发把位号 |
|---|---|
| 曲首第一个有按弦音的列（任意物理把位，含 `I`） | 发 |
| 之后物理把位与上一次不同 | 发（包括换回第一把位的 `I`） |
| 之后物理把位相同（含 0↔1） | 不发 |
| 全空弦列 / 休止列（物理上无把位） | 不发、不改状态 |
| 该行第一个有按弦音的音与上一行末把位不同 | 发（跨 system 同一条规则） |
| 该行第一个有按弦音的音与上一行末把位相同 | 不发（不重复标） |
| 没有指法结果 | 不发 |
| 物理把位 > 19 | 不发（契约上限 19） |

路线 §7.3 的「标注时机 1/2/3」即由前四行覆盖。**曲首标初始把位**是本批对路线
「只在换把处标」的补充解读：路线的品位推导式 `品位 = 把位号 + (手指号 − 1)` 需要
读者先知道当前把位；没有初始把位号，第一把位的读者无从推出任何音（而 `I` 本身
也应显示，因为它是 `position` 0/1 两种写法的统一出口）。ADR-045 记录此决定。
「全空弦列不算把位」与 ADR-031 的度量口径（只统计含按弦音的组）一致。

### 2.4 跨 system 边界

每个 system 内依次扫描列；`PositionLabelPlanner` 的状态跨 system 保留，因此
「把位变化」与「行首与上一行末不同」是同一判据的两种落点。`layout_id` 已把每个
system 的 `glyphs.size` 哈希进去，字形集合随把位号变化；本批未改哈希口径。

## 3. 物理把位与 `needsFretLabel` 的修订

### 3.1 为什么改

ADR-031 已确定：契约 `position=0`（开放把位）与 `position=1` **是同一个物理手位**；
求解器的 `position` 由手型手指推导，食指不参与时会写成 0（如 ⓶ 按 1 品、⓷ 按 2 品），
同一首曲子在 0/1 间大量摆动。对 bundled 五首求解器输出的探针（`ScoreEditHost.rows()`）：

| 曲子 | 带按弦音（`fret>0`）的音数 | 这些音的 raw `position` 分布 | 整曲按记谱顺序的 raw 位置变化次数（含全空弦列） | 物理把位集合 |
|---|---|---|---|---|
| sor-op60-no1-c-major | 40 | `{0:8, 1:32}` | 45 | `{1}` |
| giuliani-op1-no1-c-major | 36 | `{0:3, 1:33}` | 41 | `{1}` |
| tarrega-lagrima-e | 22 | `{0:1,1:7,2:1,4:6,5:2,6:1,7:1,8:1,9:2}` | 25 | `{1,2,4,5,6,7,8,9}` |
| tarrega-adelita-e-minor | 51 | `{0:11,1:26,2:11,4:3}` | 33 | `{1,2,4}` |
| sor-b-minor-study | 67 | `{0:1,1:14,2:48,4:4}` | 28 | `{1,2,4}` |

（raw 变化次数包含全空弦列造成的 0 切换；即使只看含按弦音的列，0↔1 仍会反复。）

如果按 raw `position` 判换把：Sor Op.60 / Giuliani 会在一行里出现四十多个「I」
（每次空弦/手指变化都会标），完全违背路线「不是每小节标」的目的。
按物理把位：这两首只有开头一个 `I`。因此换把检测用物理把位是必须的。

但只改把位号不改 `FretLabelPolicy` 会留下错误推导：物理把位显示 `I` 时，
`position=0` 的按弦音（⓶ 按 1 品等）按旧公式 `0 + 2 − 1 = 1` 被判为自然落点、
省掉品位数字；读者按路线公式从 `I + ②` 推出 2 品，实际是 1 品。物理把位下这些音
必须补标品位：bundled 五首里 raw 0 的按弦音共 `8+3+1+11 = 23` 个
（Sor Op.60 8、Giuliani 3、Lágrima 1、Adelita 11），都会被补出品位数字。
这是 `PERFORMANCE` 里可见的新增标注，属于正确性修复，不是噪声。

### 3.2 实现

- 新增 `core/layout/.../PositionLabelPolicy.kt`：`physicalPosition(position)`（`<=1 → 1`）、
  `PositionLabelPolicy`（罗马数字 + 列把位）、`PositionLabelPlanner`。
- `FretLabelPolicy.needsFretLabel` 用 `physicalPosition(position) + leftFinger − 1`；
  KDoc 与 `FretLabelPolicyTest` 更新（原 `fret=1, position=0, finger=2` 的 false
  改为 true，并新增 0/1 同判定用例）。
- `AnnotationLevel` 增加 `showsPosition`；KDoc 更新（`MINIMAL` 不再等于空标注）。
- `GlyphFactory`：`VerticalMapper.staff_top` 可见；新增把位号草稿/插入逻辑；
  `position` 的 `event_linear_index` 锚在该列第一个非休止事件（全休止列取第一个事件），
  便于批注/高亮按同一事件定位。

## 4. 几何

### 4.1 位置

- **x**：`x = 该列 event_x`，字形左右各半宽，中心 = `event_x`（与其余事件字形同一来源，
  F-04）。
- **y**：`底边 = min(五线谱首线, 与该标签水平重叠的所有符头/休止/加线的顶) − gap`，
  `顶边 = 底边 − text_font_height`；`gap = position_label_gap_spaces`（默认 0.40 space）。
  「重叠」按 `x` 区间严格相交判断，**包括相邻列**（罗马数字可宽于列间距）。
  已放下的把位号同样作为障碍：相邻的宽标签向上再错一个字高（见
  `PositionLabelTest.two_wide_adjacent_labels_are_stacked_instead_of_overlapping`）。
- 不参与 TAB 区的 `VerticalAvoidance`：把位号永远在五线谱之上，与品位数字/圈号/pima
  不在同一带；`PositionLabelTest.position_label_sits_above_the_staff_and_above_high_notes_in_own_column`
  断言高音（记谱 E6）在谱表上方 3 space 时标签被整体抬到符头之上。

### 4.2 字形与渲染

- 契约快照未变：`Glyph.kind` 是开放字符串，`"position"` 只是新取值；`Glyph.text` 是
  罗马数字，`height` 是字号（契约文本字形约定）。
- `ui/SystemPainter` 的 `when` 新增 `KIND_POSITION` → `drawPosition`：
  正文字体、`em = emFor(glyph)`（= `glyph.height`）、`penX = centerX − advance/2`、
  `baselineY = centerY + capHeight/2`；不画圈、不断弦线。
- `RenderStats.drawn_by_kind["position"]` 会记账；未改 `unknown_kinds` 语义。

### 4.3 已知限制（本批未做）

- **高音 + 宽标签可能超出本行顶部留白**：系统间距没有为「谱表上方的高音符头/加线 +
  再叠一个字高的把位号」预留空间。记谱 E6 已在谱表上方 3 space，其换把号会进入上一行
  TAB 下方留白（`system_padding_bottom_spaces` 区域），可能与上一行最低的 pima/第 6 弦线
  在极端情况下相交。**L-D6h 已按实际字形逐行实测并撑开上留白**（只增不减、按实际
  pitch 分页，见 [route-vertical-extents.md](route-vertical-extents.md)、ADR-055），
  本条限制关闭；把位号的横向宽度仍是字符估算。
- **横向宽度是字符估算**（`text_char_width_spaces × 字符数`），与品位数字同口径；
  没有按字体实测 advance。两个把位号只在真实触碰时纵向错开，允许高度继续上移。
- **把位号不参与 `event_x` 计算**：它不改变列宽/最小间距/断行，只作为独立字形；
  因此它不会把相邻列推开（与「宽度约束 L-D2」是两件事）。
- **不保证标签与速度/力度等其他谱表上方标记**：这些字形尚未实现（L-D6）。
- 一列多事件 `position` 不同时的代表口径见 §2.2；目前求解器输出同一手型共享把位。
- 按本批探针，`position=0` 的按弦音在 `PERFORMANCE` 下都会补标品位数字（23 个/五首）；
  这是 ADR-045 的有意结果，需要用户/作者确认是否接受这种「第一把位仍补标」的视觉密度。
- 没有用真实演奏者/专家样本验证「把位号 + 圈号 + 弦线能否推出品位」的可读性；
  标注协议仍 `pending_expert_review`。

## 5. 测试与验证

- 新增 `PositionLabelTest` 14 例：
  - 罗马数字 1..19 大写且无 0/null/20 映射；`physicalPosition`；
  - 曲首与换把处标（I、III），中心 = event_x，事件锚点正确；
  - 0↔1 同物理把位只标一次 I，且 `PERFORMANCE` 下 raw-0 按弦音补标品位；
  - 全空弦列不是把位、不打断状态（V → 空弦 → III）；
  - 无指法不标；
  - 跨 system：换把在下一行首列标、同行不重复；同一把位下一行不重复；
  - `FULL`/`PERFORMANCE`/`MINIMAL` 有、`NONE` 无，且坐标/分页不变；
  - 高音符头上方定位、普通列「首线 − gap − 字高」定位、宽标签相邻纵向错开；
  - 负 gap 规则拒绝；`layout_id` 随字形集合变化。
- `FretLabelPolicyTest`：`6 → 7` 例（原「开放把位中指 1 品不标」改为按物理把位标，
  新增 0/1 同判定、第一把位自然落点不标）。
- `:core:layout:jvmTest` **79 → 94 全绿**；`:ui:jvmTest` **78 → 79 全绿**；
  `:ios:app:jvmTest` **179 全绿**（App 未改，仍覆盖既有四档/宿主/偏好测试）。
- `:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64`、
  `:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 通过。
- 视觉回归 `_ci/visual-check.sh`：**10/10 用例 0 px**。原因：视觉十例都用
  `emptyFingering`（无指法 → 无 `position`），本批只在有指法结果时新增字形；默认
  `LayoutRules` 的其它几何不变。
- 模拟器实测（iPad Pro 13-inch (M5) / iPadOS 26.5，release 包
  `ios/build/GuitarScore-release.app`，先装后用 `simctl launch ... --open <id>`）：
  - Sor Op.60 默认（`PERFORMANCE`）：谱表首线上方出现 `I`，其后无重复；raw-0 的按弦音
    行上出现补标的品位数字（截图 `assets/ios-position-sor-2026-12-16.png`）。
  - Lágrima 默认：谱表上方依换把出现 `IX、VIII、VI、IV、II、I、IX、VII`，
    空弦低音列没有把位号（`assets/ios-position-lagrima-2026-12-16.png`）；
    `--performance` 放大一行同样显示（`assets/ios-position-lagrima-performance-2026-12-16.png`）。
  - Lágrima `--annotation-level minimal`：只留弦线与把位号，圈号/pima/品位数字全部消失
    （`assets/ios-position-lagrima-minimal-2026-12-16.png`）。
- `position` 字形绘制由 `RendererContractTest.position_glyph_is_drawn_as_centred_text_with_height_as_font_size`
  钉住（字号 = height、中心 = 盒中心、正文字体、按 capHeight 居中）。

## 6. 提交与 G0

- `0c932a3 feat(layout): 换把处把位号与物理把位口径（T-0301）` —— A3 G0 通过：
  KMP jvm+iosArm64、视觉回归 10/10 全 0 px、依赖方向与平台库、契约快照未变；
  写权 11 个文件全在 A3 范围（core/layout + ui），规模 11 文件 / 795 行。
- ADR-045、本交接单、route-diff/route-annotation 更新、`agents/status.yaml` 与
  进度页、四张模拟器截图走 A0 的 docs 提交与 A0 G0。

## 7. 下一步

1. **L-D8**：左手圈号统一在 TAB 上方、右手 pima 统一在 TAB 下方（`ABOVE_TAB`/`TAB`/
   `BELOW_TAB` 三区），替代现在的「按弦就近 + 逐列避让」；会改字形 y 与视觉基线，
   需重出十张基线并设计新视觉用例（含把位号叠加）。
2. **L-D4 / L-D6**：纯五线谱重排（`NONE` 不再占 TAB 高度）已由 `route-pure-staff.md`
   落地；符干/符梁/临时记号/连音线等字形已进入字形工厂与碰撞系统；把位号与这些上方
   标记的统一避让仍未做。
3. 用真实乐谱（五首之外）复核把位号密度与极端高音情况；需要作者/演奏者确认
   「曲首标 I」与「第一把位补标 23 个音」的口径。
4. 契约侧：把位号仍未进入 `Glyph` 的语义枚举/批注层白名单；当前靠开放 `kind` 字符串
   与 `text` 承载，若需要专门样式/交互再走 RFC。

## 8. 证据位置

- 代码：`core/layout/.../PositionLabelPolicy.kt`（新）、`FretLabelPolicy.kt`、
  `AnnotationLevel.kt`、`LayoutRules.kt`、`GlyphFactory.kt`、`ScoreLayoutEngine.kt`、
  `ui/.../SystemPainter.kt`；
- 测试：`core/layout/src/commonTest/.../PositionLabelTest.kt`（新）、
  `FretLabelPolicyTest.kt`、`LayoutContractEdgeTest.kt`（引擎版本 0.6.0）、
  `ui/src/commonTest/.../RendererContractTest.kt`；
- 截图：`docs/handoff/assets/ios-position-{sor,lagrima,lagrima-minimal,lagrima-performance}-2026-12-16.png`；
- 决策：`docs/adr/README.md` ADR-045（并见 ADR-031、ADR-044）；差异表
  `route-diff.md` 的 F-D3/L-D5/L-D7/L-D9/L-D10；进度 `agents/status.yaml` 的 T-0301。
