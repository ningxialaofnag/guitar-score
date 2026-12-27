# 路线 L-D6m：128 分–1024 分时值（短休止符与五到八层符尾）

> 交接对象：后续排版/渲染（A3）、乐理/导入（A2）、视觉回归（A7）、进度与差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-rests.md`](route-rests.md)（L-D6e 休止符时值）、
> [`route-rhythm.md`](route-rhythm.md)（L-D6b 符干/符尾/符杠）、
> [`route-grace-types.md`](route-grace-types.md)（L-D6l 装饰音 128th–1024th 符尾映射）、
> [`route-diff.md`](route-diff.md)（L-D6/L-D10）。

---

## 0. 一句话结论

L-D6m 把 `NoteValue` 从 64 分扩到 **1024 分**：`HUNDRED_TWENTY_EIGHTH`（5 层符尾）到
`THOUSAND_TWENTY_FOURTH`（8 层符尾），`Rhythm.valueOf` 不再把更短时值封顶成 64 分；
`Smufl.rest` 补上 `U+E4EA..U+E4ED` 四个休止符码位，排版层照常发
`hundred_twenty_eighth` / `two_hundred_fifty_sixth` / `five_hundred_twelfth` /
`thousand_twenty_fourth` 语义 token。**不新增契约/字段**：时值仍从
`Event.duration_tick` 反推；1024 分需要 `ticks_per_quarter` 是 256 的整数倍才能精确
表示（视觉用例用 TPQ 3840）。**L-D6 的「临时记号…休止符」清单至此全部补齐**。

## 1. 为什么现在补

L-D6e（`route-rests.md`）与 L-D6l（`route-grace-types.md`）都把 128 分及更短列为剩余
项：

- 休止符：`Rhythm.restValueOf` 复用 `Rhythm.valueOf`，而 `valueOf` 的兜底是
  `SIXTY_FOURTH`，所以 128 分及更短的休止符都画成 64 分休止符；
- 音符：同一份 `NoteValue` 也决定普通音符的符尾层数，128 分及更短音符同样只画 4 层
  符尾；L-D6l 只为装饰音按 `<type>` 单独映射了 5–8 层符尾，没有改普通时值上限；
- 渲染层 `Smufl.flag` 已有 256th–1024th 的符尾码位（L-D6l 补），缺的只是
  `Smufl.rest` 与排版层的 `NoteValue`；
- MusicXML `<type>` 对普通音符不进契约（`Event` 无 `type`），时值由 `duration_tick`
  决定；因此本批不需要解析/导出或 schema 改动。

## 2. 实现

### 2.1 时值枚举（A3）

- `core/layout/.../RhythmModel.kt`：
  - `NoteValue` 新增 `HUNDRED_TWENTY_EIGHTH(0.03125, 5)`、
    `TWO_HUNDRED_FIFTY_SIXTH(0.015625, 6)`、`FIVE_HUNDRED_TWELFTH(0.0078125, 7)`、
    `THOUSAND_TWENTY_FOURTH(0.00390625, 8)`；
  - `Rhythm.valueOf` 的下限兜底从 `SIXTY_FOURTH` 改为 `THOUSAND_TWENTY_FOURTH`
    （比 1024 分更短的时值按 1024 分处理）；
  - 时值仍按「不大于它的最大基本时值」向下取整（附点/连音时值不改变层数），
    附点由 `Event.dots`/`inferredDots` 单独负责；
  - `NoteValue.wire` 随枚举名生成 `hundred_twenty_eighth` 等 token，与
    `Smufl.flag` 的既有名字一一对应，普通音符的 `flag` 自动得到 5–8 层；
  - 休止符继续走 `Rhythm.restValueOf`：全小节休止判定不变，其余按时值映射；
    128 分及更短休止符的 SMuFL 原点仍在中线（`restOriginAboveMiddleSpaces` 只对
    `WHOLE` 特殊）。
- 没有新增 `LayoutRules` 字段，但布局行为（更短时值的字形集合）变化，按既有口径
  规则 `layout-rules/1.16.0→1.17.0`（演奏预设同步 `1.17.0-space2.88mm`）、
  `ENGINE_VERSION` `layout-engine/0.25.0→0.26.0`；`layout_id` 随引擎版本变化。
  `RenderRules` 不新增字段（仍 `render-rules/1.2.0`）。

### 2.2 渲染（A3）

- `ui/Smufl.kt`：
  - 新增 `REST_HUNDRED_TWENTY_EIGHTH = "\uE4EA"`、
    `REST_TWO_HUNDRED_FIFTY_SIXTH = "\uE4EB"`、
    `REST_FIVE_HUNDRED_TWELFTH = "\uE4EC"`、
    `REST_THOUSAND_TWENTY_FOURTH = "\uE4ED"`；
  - `Smufl.rest(wire)` 增加四个 token 映射；null/未知值仍退回四分（旧数据不变）。
  - 码位与 Bravura 实际 cmap 核对：`U+E4E3..U+E4ED` 从 whole 到 1024th 连续存在。
- `SystemPainter.drawRest` 不需要改动：排版层把字形盒中心放在 SMuFL 原点（短休止符
  在中线），渲染层按原点落笔；更短的休止符只是字体轮廓更高/更密。
- 普通音符的 5–8 层符尾复用 `Smufl.flag` 的既有映射（L-D6l 已补
  `hundred_twenty_eighth`…`thousand_twenty_fourth`，E248–E24F）。

## 3. 验证

| 项 | 结果 |
|---|---|
| 契约/schema | 未改；`_ci/g0.sh` 快照保持通过 |
| 排版测试 | `RestGlyphTest` 新增 1 例（TPQ 3840 下 128/256/512/1024 分休止符 token、原点在中线、无符干符尾）；`RhythmGlyphTest` 新增 2 例（时值枚举 120/60/30/15/1 tick；普通音符 5–8 层符尾 token）；`:core:layout:jvmTest` 254→**257** |
| 渲染测试 | `RestGlyphTest`（ui）断言扩到 11 个 token（含 `E4EA–E4ED` 映射与原点落笔）；`:ui:jvmTest` 保持 **102**（同一批例数内扩展断言） |
| 全仓 `jvmTest` | **1455→1458 例全绿**（layout +3）；musicxml 保持 84 |
| 视觉回归 | 新增第 27 个用例 `27-short-rests`（1 小节 13 事件、64 字形：`flag=5`、`rest=5`、`stem=8`、`notehead=8`、`fret_number=8`、`left_finger=7`、`right_finger=8`、`time_signature=2`；TPQ 3840、4/4 共 15360 tick）；旧 26 张逐文件未变、**27/27 0 px**；基线 26→27 张、504→**526 KB**（单张 ≤200 KB） |
| 平台编译 | `:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64`、`:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 通过 |
| G0 | A3 排版/渲染、A7 视觉、A0 文档各提交门通过（详见 §5） |

`27-short-rests` 的场景：3 个四分 + 3 个十六分 + 一个 32 分 + 一个 64 分音符，以及
128 分、256 分、512 分、两个 1024 分休止符，时值合计正好 15360 tick（4/4 @ TPQ 3840）。
`flag` 字形共 5 个：3 个十六分（每个 3 层）+ 32 分（3 层）+ 64 分（4 层）；视觉上短休止符一列列排开
且从中线起笔，不与长休止符混淆。旧 `15-rhythm-rests` 的 64 分场景未变。

## 4. 限制与下一步

1. **TPQ 精度**：1024 分需要 `ticks_per_quarter` 是 256 的整数倍；TPQ 480 下 1024 分
   无法用整数 tick 精确表示（15 tick 是 128 分，1 tick 约 480 分），更短时值会落到
   相邻基本值；本批不引入分数 tick，也不自动提升 TPQ。
2. **MusicXML `<type>` 对普通音符仍不落库**：契约 `Event` 没有 type 字段，普通音符
   时值只能从 `duration_tick` 反推；`<type>` 在 128 分以下的「同 tick 不同 type」或
   不精确时值仍可能失真（与 L-D6b 相同限制）。装饰音的 `<type>` 已在契约里（L-D6l）。
3. **全小节休止判定沿用 L-D6e**：`<rest measure="yes">` 仍靠 onset=0 且 duration ≥
   小节时长识别；display-step/display-octave 不进契约。
4. **符杠层数**：8 层符杠只做了符尾/字形映射与视觉；带 8 层符杠的混合时值组、符杠
   间距/斜率与 8 层叠放的真实可读性未在出版谱上逐页复核。
5. **无音乐字体降级**：休止符仍退化成同一个小方块，时值区分只在 Bravura 路径生效。
6. **视觉覆盖**：只加了 1 个合并用例（4 种短休止符 + 32/64 分音符）；未为「128 分及
   更短休止符带附点」「短休止符与短音符混排成杠」单独加用例。
7. **真实谱未逐页复核**：本批没有真实出版谱样本；装饰音/休止符/符杠的最终可读性仍
   需演奏者抽查。
8. 后续候选：纯五线谱重排（L-D4，已由 `route-pure-staff.md` 落地）、弧参与纵向测量、
   带符杠的 5–8 层混合时值、真实谱抽查。L-D6 全部项（L-D6a..L-D6m）已对齐。

## 5. 提交记录（L-D6m）

- `feat(layout)`：时值枚举扩到 1024 分 + `Smufl.rest` 新码位 + 规则/引擎版本（T-0301）
- 测试随实现提交：`RestGlyphTest` +1、`RhythmGlyphTest` +2、ui 映射断言扩展（T-0301）
- `test(visual)`：新增 `27-short-rests`（T-0306）
- 后续文档提交：本文件、ADR-065、`route-diff.md`、相关 route 交叉引用、
  `agents/status.yaml`、`docs/PROGRESS.md`
