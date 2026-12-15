# 路线 L-D6f：斜符杠

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、进度与差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-rhythm.md`](route-rhythm.md)（L-D6b 符干/符尾/符杠）、
> [`route-rests.md`](route-rests.md)（L-D6e 休止符时值）、
> [`route-diff.md`](route-diff.md)（L-D6/L-D10）。

---

## 0. 一句话结论

L-D6f 把 L-D6b 遗留的「符杠只画水平矩形」补成**按首末音符符干端点倾斜**：
每组符杠的外缘从首列的 `音符 ± 3.5 space` 连到末列的同一口径，斜率限制在
`LayoutRules.beam_slope_limit_spaces_per_space`（默认 0.5）内；若中间音更高/更低，
整条斜线平移，保证组内每根符干的长度都不短于旧的水平口径。主符杠、次层符杠、
符干端点都从同一条斜线派生。斜符杠仍只用开放 `Glyph.kind="beam"`，`text` 记录
`s:<千分比>`（每逻辑 px 横向的纵向位移，正值向下），不新增契约字段。
**水平符杠（text=null）几何与 L-D6b 逐位一致**；斜符杠的渲染用一条粗线（butt 端帽）
得到实心四边形，避免新增跨平台三角形图元。
**符杠缺口、装饰音符干、128 分及更短休止当时仍未做**（装饰音小符头/符干/斜杠后续已由
L-D6g 补上，见 [`route-grace.md`](route-grace.md)）。

## 1. 为什么先做斜符杠

L-D6b 的符杠高度是组内最高音（上符干）或最低音（下符干）再伸一个标准符干长度，
整条符杠水平。这样几类常见吉他音型会失真：

- 上行十六分 `E4–G4–B4–D5`：水平符杠被迫抬到最高音的符干端点，低音列的符干
  明显比标准长，看起来像「整组吊在一根横梁上」；
- 下行 `G5–C5`：水平符杠贴在最低音以下，高音列的符干被拉长；
- 中间高音（如 `C4–C6–D4`）：只按首末音取斜度会让中间音符干变短，必须由整组约束
  修正，否则符杠会穿过/切掉中间音的符干。

没有符杠斜度时，符干长度、符杠端点与音符距离会随音高剧烈变化；补上斜度是让节奏
字形「照着谱面读」而不是「只要连起来」的下一步。

## 2. 决定（ADR-053）

1. **只扩展开放字形，不改契约。** `Glyph.kind` 仍为 `"beam"`；现有的 `x/y/width/height`
   继续表示左端外缘、符杠粗等几何，`text = "s:<千分比>"` 记录斜率；`text=null`
   表示水平符杠，保持旧布局/旧缓存数据可读。正负号按 canvas y 方向（正值 = 向下）。
2. **斜率来源是首末列的符干外缘期望值。** 上符干取列内最高符头中心减
   `stem_length_spaces`；下符干取列内最低符头中心加同一长度。两期望值之差除以
   首末符干 x 差得到原始斜率，再夹到 ±`beam_slope_limit_spaces_per_space`。
3. **整组约束修正。** 按首列为基准得到斜线后：
   - 上符干：任何列若斜线低于该列期望外缘（符干会短于标准），整条线向上平移；
   - 下符干：任何列若斜线高于该列期望外缘，整条线向下平移。
   平移不改变斜率，只改变截距；由最高的中间音决定时，它正好以标准长度接到符杠，
   其余列相应变长。
4. **符干、主/次符杠共用同一条线。** 上符干从符头中心到「外缘 + 符杠粗」的下缘；
   下符干到「外缘 − 符杠粗」的上缘。次层按 `beam_thickness + beam_gap` 垂直偏移，
   单列短桩的 x 规则不变。
5. **渲染用粗线，不引入新的填充图元。** `SystemPainter.drawBeam` 对 `s:` token
   解析斜率，沿盒中心画一条线（宽度 = 符杠粗）；Skia/Compose 的默认 butt 端帽使
   两端垂直于斜带，得到实心四边形。水平符杠继续 `fillRect`。渲染层仍只读字形盒和
   `text`，不按音符/时间轴重算。
6. **规则/版本。** 新增 `beam_slope_limit_spaces_per_space = 0.5`（范围 0..2）；
   `LayoutRules.DEFAULT_RULES_VERSION` 1.10.0→**1.11.0**（演奏预设同步
   `1.11.0-space2.88mm`）；`ENGINE_VERSION` 0.13.0→**0.14.0**；`layout_id` 加入该
   字段。`RenderRules` 不变（斜线宽度复用 `glyph.height`）。

## 3. 几何

以 `space` 为单位记，外缘是符杠**远离音符**的那一边：

- 上符干（符杠在音符上方）：
  - 列期望外缘 `U_i = topCenter_i − 3.5`；
  - 原始斜率 `s = (U_last − U_first) / (x_last − x_first)`；
  - 夹到 `[−maxSlope, +maxSlope]`；用首列 `U_first` 作基准；
  - 约束 `line(x_i) ≤ U_i`，若要往上移，则 `line ← line − max_i(line(x_i) − U_i)`；
  - 符干顶 = `line(x_i) + beamThickness`（接主符杠下缘），符干底 = 符头中心。
- 下符干（符杠在音符下方）：
  - 列期望外缘 `D_i = bottomCenter_i + 3.5`；
  - 原始斜率同式；约束 `line(x_i) ≥ D_i`，若要往下移，则
    `line ← line + max_i(D_i − line(x_i))`；
  - 符干底 = `line(x_i) − beamThickness`（接主符杠上缘），符干顶 = 符头中心。
- 符杠字形盒：上符干 `y = line(x0)`，下符干 `y = line(x0) − beamThickness`；所有层都
  以这个左上端为基准，再按层做垂直偏移。水平时 `s=0`，`y / width / height` 与
  L-D6b 相同。

斜率以千分比写入 token（`round(slope × 1000)`）；按字形宽度 100 px 计，量化误差
不超过 0.05 px。令牌只影响渲染的斜带，不改变 x 或分页。

## 4. 验证

- `RhythmGlyphTest`（core/layout）新增 5 例：
  1. 两音 `C4–E4` 的上符杠斜向首末符干端点，符干端点贴在斜符杠下缘；
  2. `C4–C6` 的超限斜率被夹到规则上限；
  3. `beam_slope_limit_spaces_per_space=0` 时退回 `text=null` 的水平符杠，几何与旧
     实现逐位一致；
  4. 中间 `C6` 高于两端时整条斜线被抬起，中间音刚好以标准长度接到符杠，所有符干
     不短于标准；
  5. 下符干 `G5–C5` 向右下倾斜，符干底贴符杠上缘。
  原有「两八分一主杠」用例改用同音高，专门保住水平符杠的旧断言。
  `:core:layout:jvmTest` 170→**175**。
- `RendererContractTest`（ui）新增 1 例：`s:-250` + 宽 40 px 的斜符杠画成粗线
  （宽 = 符杠粗），左右端中心 y 为 82/72，且不再出现对应的水平矩形。
  `:ui:jvmTest` 88→**89**。
- 全仓 `./gradlew jvmTest`：**1358 例全绿**（1352→1358，新增 6 例）。
- 视觉：第 12 个用例 `12-rhythm` 的十六分/八分符杠、第 14 个 `14-dots` 的附点
  八分+十六分符杠按新斜度重出，其余 13 张逐文件未变；普通检查 **15/15 0 px**。
  `12-rhythm` 的十六分 E4–D5 因斜率上限 0.5 上升到谱表上方约 2.4 space，仍在当前
  系统上留白内；`14-dots` 的 E4–F4 只产生很浅的斜度。
- 平台：`:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64`、
  `:android:androidApp:assembleDebug` 通过。
- 无契约/schema/MusicXML 改动；`:core:musicxml:jvmTest` 保持 79。

## 5. 限制与下一步

1. **符杠缺口（beam gap）**：本批（L-D6f）只做倾斜；次层短桩与相邻符干之间的缺口已由
   2026-12-16 L-D6k 补上（[route-beam-gap.md](route-beam-gap.md)、ADR-063）。
2. **量化**：斜率只做千分比 token 量化，符杠端点没有吸附到半 space/整 space 的
   制谱网格；真实出版谱的斜度标定未做。
3. **系统留白（L-D6h 已补上）**：斜符杠可能比旧水平符杠更靠近系统上/下边界；
   L-D6h 起 `system_padding_*` 与 staff↔tab gap 按本行实际字形实测、只增不减，极端
   高音/低音的斜符杠不再进入相邻 system 留白（[route-vertical-extents.md](route-vertical-extents.md)、
   ADR-055）；`12-rhythm` 的约 2.4 space 上冲仍在默认 3.0 space 上留白内，视觉不变。
4. **符头碰撞**：斜符杠不避让相邻符头/加线；后续应在 `VerticalAvoidance` 或专门
   的 beam collision pass 里统一处理。
5. **装饰音符干**：L-D6g 已补独立列、小符头、缩小的符干与斜杠；装饰音类型/符尾仍未进契约，0 tick 不猜时值。
6. **128 分及更短休止**（随后由 L-D6m 补上，见 [`route-short-rests.md`](route-short-rests.md)）、休止符 `display-step/display-octave` 仍按 L-D6e 限制。
7. **真实导入谱**：MusicXML 的 `beam_group_id` 完整度取决于上游；本批没有在真实
   曲目页上逐页目视复核斜符杠。
8. **下一步**：符杠缺口与短桩已由 L-D6k 补上（[route-beam-gap.md](route-beam-gap.md)）；
   L-D10 高把位密集 16 分整页场景；装饰音类型需
   契约 PATCH/RFC。系统上/下留白按符干/符杠重算已由 L-D6h 补上
   （[route-vertical-extents.md](route-vertical-extents.md)）。
