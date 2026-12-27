# 六线谱自身的延音/连音弧与 H/P/sl. 技法字母（L-D15，T-0301）

> 2026-12-16 · A3 / A7 · 承接 L-D14 六线谱自身节奏与中间带指法。
> 主题：六线谱不仅要能读节奏，也要能读延音、连音、击弦/勾弦/滑音；
> 这些标记不能只留在五线谱上。

## 1. 为什么做这一批

L-D14 已把 TAB 的符干/符尾/符杠和左手圈号、右手 pima 分开，但用户给出的参考图里
还包含六线谱自身的弧线与技法字母。对演奏者来说，「换到下一根弦弹」与「同一根弦
击弦/勾弦/滑音」是两件事；只画在五线谱上的弧无法在 TAB 上直接读出来。

本批只处理已有语义数据能表达的部分：

- `Score.slurs` 的 `HAMMER_ON` → `H`、`PULL_OFF` → `P`、`SLIDE` → `sl.`、`LEGATO` 无字母；
- 事件 `tie` 链的逐段延音；
- 不在本批：和弦名/指板图、休止符/装饰音的 TAB 节奏、OMR 自动识别新增技法。

样例（`30-tab-arcs` 视觉基线的上半部）：
![TAB 弧与技法字母](assets/tab-arcs-2026-12-16.png)

## 2. 排版：六线谱上方的专用弧带

### 2.1 为什么不能复用五线谱弧的位置

L-D14 后，左手圈号与右手 pima 占满五线谱与六线谱之间的中间带。如果 TAB 弧沿着
六线谱弦位起伏，会穿过品位数字、圈号或 pima；如果直接复用五线谱弧，则会画在
符头旁，不落在 TAB 数字上。因此本批在六线谱首线之上单独开一条**弧带**：

```
五线谱末线
  … 指法（左手/右手）…
  ── 弧带：tab_tie / tab_slur（向上拱）──
  ── 六线谱首线 ──
```

弧带高度 = `2 × 本行最大拱高 + arc_endpoint_offset_spaces`；延音行用
`tie_arc_bulge_spaces`，连音行用 `slur_arc_bulge_spaces`，两者同时出现取大值。
默认最大拱高 0.85、端点偏移 0.38 → 约 **2.08 space**。

### 2.2 三处同一份预算

弧带只在「本行确有可画的 TAB 弧」时预留，判断口径是三处共用的
`tabArcLaneSpacesBySystem`：

1. `VerticalSpacing.requiredStaffToTabGapSpaces`：把 `arcLaneSpaces` 加进需要的
   `staff↔tab gap`；
2. `SystemVerticalExtents.measure`：按本行弧带高度再次计入实测 gap；
3. `GlyphFactory`：左右手指法的锚点整体上移同一段高度，并让 `TabVerticalZones`
   的 `aboveZoneBottom` 同步上移。

这样 `gap` 变高时，左右手标记相对五线谱的位置不变，多出来的空间正好落在六线谱首线
与标记之间。没有 TAB 弧的行（绝大多数）几何与 L-D14 逐位一致；没有左/右手标记的行
也会为弧带预留，以免低音声部压进弧线。

### 2.3 端点与跨行

- 端点 x 用 `event_x ± 半个品位数字宽度`，不是符头半宽；数字 0–9 按
  `text_char_width_spaces` 计宽，两位数会看到更宽的端点间距。
- 端点 y 固定在本行六线谱首线之上 `tab_marker_gap_font_heights × 字号`；弧统一向上拱，
  不随弦号起伏。弦位由品位数字本身表达，避免弧线穿过其他弦上的数字。
- 跨行连音线复用五线谱弧的跨行逻辑：起点行画到行尾、中间行整行、终点行从行首起；
  经过的每一行都要预留弧带。
- `tab_tie` / `tab_slur` 与五线谱 `tie` / `slur` 是两套 open kind，互不替代。

### 2.4 技法字母

- `tab_technique` 是独立开放 kind，`text` 为 `H` / `P` / `sl.`。
- 字母放在弧顶下方、弧内水平中点；垂直位置 = 弧顶 + 规则间距。它不另占一行，
  也不改变弧带高度。
- 跨行 slur 的字母只画一次（起点行），不会每段重复。
- 五线谱上的弧不带字母，保持既有五线谱外观。

## 3. 渲染

`ui/SystemPainter` 新增：

- `tab_tie` / `tab_slur` → 与 `tie` / `slur` 同一个 `drawArc`（二次贝塞尔，24 段折线）；
- `tab_technique` → 与 `position` 同一个居中文字通路（正文大写高度居中）。

排版层没有给渲染层第二套 x；弧的端点、拱高、方向全部来自字形盒与 `u/d:` 编码。

## 4. 版本与行为变化

- `LayoutRules` 1.19.0 → **1.20.0**；演奏预设同步为 `layout-rules/1.20.0-space2.88mm`。
- `ScoreLayoutEngine.ENGINE_VERSION` 0.30.0 → **0.31.0**。
- 契约、schema、MusicXML、`RenderRules` 未改。
- 有 TAB 弧的行按弧带高度加高 `staff↔tab gap`；页面行数因此可能比 L-D14 少。
- 没有 TAB 弧的行、没有弧的谱面几何不变。

## 5. 验证

- 新增 `TabArcGlyphTest` 6 例：TAB 延音弧端点/弧带位置、H/P/sl. 字母与弧内位置、
  弧带加高后左右手指法不移动、缺弦/缺品不画 TAB 弧、跨行 slur 每行有弧且字母只出一次、
  NONE 隐藏 TAB 弧但保留五线谱弧。
- `ArcExtentsTest` 更新 1 处期望：低音延音弧所在行的 gap 现在还要包含 TAB 弧带。
- `RendererContractTest` 新增 1 例：`tab_tie` / `tab_slur` / `tab_technique` 都走已知绘制
  通路，不落入 `unknown_kinds`。
- `:core:layout:jvmTest` 271 → **277**；`:ui:jvmTest` 102 → **103**；
  `:ios:app:jvmTest` 285 不变；全仓 `jvmTest` **1593 项，0 失败**。
- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 通过。
- 视觉新增 `30-tab-arcs`（2 小节 8 事件、88 字形、3 条 TAB 连音弧、1 条 TAB 延音弧、
  3 个技法字母）；因弧带加高，`07`/`08`/`13`/`20`/`29` 五张旧基线按新几何重出；
  `VISUAL_UPDATE=1` 重出后逐张查看，普通检查 **30/30 0 px**。
- G0：代码提交 `4dd1572`（A3；`VISUAL_SKIP=1`）通过边界/依赖/契约/提交信息等全部检查
  （改动规模 13 文件 / 545 行，低于 800 行阈值）；视觉提交 `d11a941`（A7）带 30/30
  视觉回归通过；文档/状态提交以 A0 通过（`VISUAL_SKIP=1`）。

## 6. 限制

- TAB 弧统一画在六线谱上方的公共弧带，不按弦位逐弦起伏；音高/弦位仍靠品位数字读。
- 同侧多条 TAB 弧不做错层（受弧带高度约束，保留重合）；五线谱侧的多弧错层不变。
- 只有带有效弦号+品位的端点才画 TAB 弧；缺指法的延音/连音只画五线谱侧。
- `PERFORMANCE` / `MINIMAL` 下部分品位数字被隐藏时，TAB 弧仍按完整数据绘制；NONE 全部隐藏。
- 弧带高度按本行最大拱高固定，极端调参（如把拱高改得很大）会同步撑高行距；还没有
  「只在校对页显示 TAB 弧」的开关。
- 本批未在 iPad 真机、Android 模拟器或真实 OMR 页上点验/逐页看图；也没有和弦名/指板图。

## 7. 下一步

1. 和弦名：`Score` 可选和弦标记 + MusicXML `<harmony>` 解析/导出 + 谱行上方渲染；
2. OMR/校对页的手动和弦输入；
3. 和弦指板图（若用户需要六弦网格，而不是只标和弦名）；
4. 休止符/装饰音的 TAB 节奏、TAB 弧错层与按弦位起伏的讨论。
