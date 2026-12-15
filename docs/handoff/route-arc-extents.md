# 路线 L-D6c 补记：延音线 / 连音线弧参与纵向实测

> 交接对象：后续排版/渲染（A3）、客户端（A4）、视觉回归（A7）、进度与差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-arcs.md`](route-arcs.md)（弧的几何/编码）、
> [`route-vertical-extents.md`](route-vertical-extents.md)（逐行纵向实测）、
> [`route-diff.md`](route-diff.md)（L-D6）。

---

## 0. 一句话结论

L-D6c 当时把弧排在「全部 system 生成之后追加」，因此弧不参与 L-D6h 的逐行纵向实测：
高音上的弧可能探出 system 上留白，低音上的弧可能探进 ABOVE_TAB 的圈号带。本批让
`ScoreLayoutEngine` 在 3a 测量阶段先以 `staff_top = 0` 预生成**同一套**延音线/连音线
弧，再把弧字形交给 `SystemVerticalExtents.measure`：弧盒越界进入上/下留白，向下的弧
像符杠一样按横向覆盖归列、撑大 `staff_to_tab_gap_spaces`，只增不减并参与分页。
最终 3b 仍按真实 `yTop` 重新生成弧；弧的几何规则、渲染、契约、schema、MusicXML 与
`RenderRules` 一律未改，只有 `ENGINE_VERSION` 0.27.0→0.28.0，规则版本不变。
`:core:layout:jvmTest` 261→**265**，全仓 `jvmTest` 1462→**1466** 全绿；视觉 3 张按新
几何重出、28/28 0 px。

## 1. 为什么现在补

- `ScoreLayoutEngine` 的 3a 只用 `GlyphFactory` 的字形量行高，3b 才生成最终字形，
  `appendArcGlyphs` 又要等所有 system 的锚点齐了才追加；顺序上弧晚于测量。
- 旧限制在 `route-arcs.md` §4.1、`route-vertical-extents.md` §4.1 反复出现：
  「弧不参与纵向避让/分页」。极端高音的向下符干 + 上拱连音线会越过
  `system_padding_top_spaces = 3.0`；低音（如 C3）的向上符干 + 下拱延音线会让弧底
  低于五线谱末线超过 4.0 space 的默认 gap，压到 ABOVE_TAB 的圈号。
- 3b 的弧锚点已经与 L-D10b 二度符头错位、L-D12 同向声部右移、L-D11 本声部符干方向
  同步；测量阶段必须用同一张表，否则量到的不是最终画出的弧。

## 2. 实现

### 2.1 引擎：3a 预生成弧，再量行高（A3）

`ScoreLayoutEngine.build`：

1. 3a 照旧逐行算 `xs`、`baseRules`（L-D8 的 gap 下限）、把位号与签名字形，用测量
   标注层级生成测量字形；同时按 3b 的同一套规则收集弧锚点：
   - `x = 列 x + (SecondNoteheadDisplacement + stemGroup.xOffsetSpaces) × space`；
   - `centerY = VerticalMapper(baseRules, staff_top = 0).staffY(event)`；
   - `direction = stemGroup.direction ?: rhythmPlan.columnInfo[column].direction`；
   - 系统几何 `staffTop = 0`、左右边界按 justified / 末尾谱线收尾规则算。
2. 用这些锚点调用既有 `appendArcGlyphs`，得到带弧的测量字形；没有弧时
   `appendArcGlyphs` 原样返回。
3. 把带弧的测量字形交给 `SystemVerticalExtents.measure`，再用量出的上/下留白与 gap
   分页（与 L-D6h 完全相同的分页顺序）。
4. 3b 不改：仍用最终 `yTop` 与真实标注层级重生成字形，并在所有 system 后追加最终弧。

**快速路径**：先调一次 `arcLinks(columns, score)`；谱面没有可成弧的延音/连音时，
不收集弧锚点、不搭建临时 `SystemLayout`、不复制字形表。基准谱面（800 事件，无弧）
保持原路径的耗时量级。

弧的 y 相对所属谱表是「锚点 y + 端点偏移 + 拱高」的函数；system 整体下移 `yTop`
不改变弧盒相对谱表顶的位置，所以 3a 在 `staff_top = 0` 量到的越界与 3b 最终弧一致。
跨行弧使用相同的相对高度线性过渡，不依赖分页。

### 2.2 测量：弧进 STAFF_SIDE_KINDS，按覆盖归列（A3）

`SystemVerticalExtents.measure`：

- `STAFF_SIDE_KINDS` 增加 `"tie"` / `"slur"`；上/下越界本来就按所有字形盒的
  `minY/maxY` 计，因此弧自然撑高 `system_padding_top_spaces` /
  `system_padding_bottom_spaces`。
- 向下的弧（符干向上或默认方向使弧在下）与符杠同走「按横向覆盖归列」：
  列中心落在 `[弧.x − 容差, 弧.x + 弧.width + 容差]` 内的每一列都记录弧底的越界量；
  弧容差 = 符头半宽 + 0.05 space（弧起点在符头右缘、终点在符头左缘，必须把两个
  端点的列中心也包进来）。取所有列的最大越界，再与 L-D8 的圈号堆叠逐列配对求 gap。
- 中间行弧的 `event_linear_index` 是 null；按几何覆盖归列后不再被跳过。
- **只增不减**：弧只会把留白/gap 撑大，不压缩任何既有间距；无弧或弧在谱表内的行与
  旧几何逐位一致。

### 2.3 版本与影响面

- `ENGINE_VERSION` `layout-engine/0.27.0`→**`layout-engine/0.28.0`**（弧改分页，
  `layout_id` 需要区分新旧结果）。
- `LayoutRules`、`DEFAULT_RULES_VERSION`（1.17.0）、`RenderRules`、契约/schema/
  MusicXML 全部未改；没有新增字段、没有改 `event_x`、断行或横向间距。
- 弧仍不参与 `VerticalAvoidance` 的避让搜索（不会移动 pima/圈号/把位号），也不会
  做多弧错层；本批只是让**行高与 gap 预先留够**。

## 3. 验证

| 项 | 结果 |
|---|---|
| 排版测试 | 新增 `ArcExtentsTest` 4 例：① C3 下拱延音弧撑大 gap（gap 由符头越界的 5.365 space 增至弧底的 6.47 space）；② E6 上拱延音弧撑高上留白（3.0→4.58 space，弧顶贴页边距）；③ 跨 3 行连音线的起点/中间/终点弧都按行实测（中间行 `event_linear_index = null`）；④ NONE 下 C3 下拱延音弧撑大下留白（pitch 9.0→13.08 space），内容高仍只有 4 space。`:core:layout:jvmTest` 261→**265** |
| 回归 | `ArcGlyphTest`、`VerticalExtentsTest`、`LayoutContractEdgeTest`（版本断言 0.28.0）等既有测试全过；全仓 `jvmTest` 1462→**1466** 全绿（ui 102、ios:app 179、musicxml 84 等模块数未变） |
| 视觉回归 | `07-cross-bar-tie`、`08-slurs`、`13-slur-across-systems` 三张按新几何重出；其余 **25 张逐文件未变**；**28/28 0 px**；基线字节合计 629449→629466（约 614 KB，单张仍 ≤200 KB，`manifest.txt` 未变） |
| 平台编译 | 本轮改动后 `:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64`、`:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 通过 |
| 排版性能 | `LayoutPerformanceTest` 通过，仍远低于 200 ms 预算（无弧基准走 `hasArcLinks` 快速路径；有弧谱面多一次弧预生成，未单独打表） |
| G0 | A3（实现/测试）、A7（三张视觉基线 + 视觉 README）、A0（文档：本文件、ADR-067、route-* 补记、status）分别通过；A0 首个文档提交因同批包含 A7 写权的 `core-test/visual/README.md` 被门禁标出越界，该文件已由后续 A7 提交（`cbf13ff`）接管；已推送历史未改写，详见 §5 |

`07` 的延音弧、`08` 的三条连音弧、`13` 的跨行半弧均逐张看过新基线：弧没有压到
TAB 圈号/品位数字，行间距按实测撑开；旧 25 张（无弧）没有变化，证明只影响有弧谱面。

## 4. 限制与下一步

1. **弧盒是保守包围盒**：`arcSpec` 的盒顶/盒底含二次曲线的控制点，实际贝塞尔在
   t=0.5 处的视觉极值比盒边外缩一个拱高（tie 0.60 / slur 0.85 space）；因此本批
   留白偏保守，不是按曲线面积精确收紧。弧笔宽 0.10 space（半宽 0.05）完全在盒内。
2. **按整段水平范围归列**：一条向下弧跨过的所有列都按它的弧底越界计入 gap，而不是
   按贝塞尔在不同 x 的实际高度逐列计算；长连音线中段列可能被多留了 gap，属保守。
3. **行内碰撞仍不做**：多弧错层已由 L-D6c 补记二（ADR-068，
   [`route-arc-stack.md`](route-arc-stack.md)）落地——同 system 同侧相交的弧会增大
   拱高错开；但弧仍不避开把位号（都在谱表上方时仍可能相撞）、不移动 pima/圈号/
   品位数字；本批只保证行高/gap 不在页与 system 之间截断或压进 ABOVE_TAB 带。
4. **跨行中间弧**仍按两端相对高度线性过渡，不保证跨 system 视觉连续（L-D6c 原限制）；
   弧方向仍整条按起点符干，不按连音种类/端点改变。
5. **真实出版谱未逐页复核**：目前只有合成视觉用例与 4 个单元场景（多弧错层又加了
   1 个视觉用例与 4 个单元场景）；出版谱上长连音线、极端音区、多弧叠置的可读性
   仍需演奏者抽查。
6. **纯五线谱**：NONE 下弧仍绘制并参与下留白（本批测试覆盖），但与其余三档之间的
   分页差异保留（L-D4 的行为）。
7. 后续候选：真实谱抽查、弧与把位号/力度的行内避让、跨列统一 voice lane、路线
   §4.4 的弹性空隙显式压缩/字号下限缩小/编辑态横向滚动（需设备侧确认）。

## 5. 提交记录

- 本批实现与测试：`feat(layout)`（`b811d10`，ScoreLayoutEngine 预生成弧参与实测 +
  SystemVerticalExtents 弧归列 + ArcExtentsTest + 版本断言）、`test(visual)`（`822db2d`，3 张
  基线重出）、`docs(handoff)`（`ea994cf`，本文件、ADR-067、route-arcs/
  route-vertical-extents/route-diff 补记、status/PROGRESS 刷新）、接管的 A7 提交
  `cbf13ff`（视觉 README 的三角色回归点标注）以及收尾 `docs(handoff)` 提交（本段 G0 记录）。
  G0：A3（实现/测试）与 A7（视觉基线、README）通过；A0 的 `ea994cf` 因同时改动了
  A7 写权的 `core-test/visual/README.md` 被边界门禁挡下 `1 处`，已由 `cbf13ff` 接管该文件
  并在本收尾提交只改 `docs/`；已推送历史未改写（远端是自动备份，改写会破坏镜像）。
