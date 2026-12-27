# 六线谱自身节奏与中间带左右手指法（L-D14，T-0301）

> 2026-12-16 · A3 / A7 · 承接用户 2026-12-16 给出的两张吉他 TAB 参考图。
> 主题：六线谱不能只有品位数字；节奏、符尾/符杠要能在六线谱自己身上读出来，左右手指法
> 放在五线谱与六线谱之间的空白带，下面是第一批落地的排版改动。

## 1. 用户参考里抓到的点

用户发来的参考图是 TAB 风格：品位数字下面（或旁边）自带符干/符尾/符杠，连音/延音有
弧线，左手/右手手指与品位数字在垂直方向分开；和弦名在谱行上方。用户特别指出：

- 六线谱自身要能读节奏（「音符的实质的节奏」）；
- 连音、延音要能看出来；
- 五线谱在上、TAB 在下，中间留白正好可以放左手指与右手指；
- 和弦名有时要标在上方。

本次先实现**前两项里的节奏部分 + 左右手中间带**；弧线/技法字母与和弦名见第 6 节。

## 2. 已实现

### 2.1 右手 pima 移到中间带

- `TabZone.of("right_finger")` 从 `BELOW_TAB` 改为 `ABOVE_TAB`。
- 左手圈号仍在六线谱首线之上、优先占最靠近首线的一行；右手 pima 用同一个锚点，按优先级
  叠在圈号上方。样例见
  ![中间带指法](assets/tab-middle-band-fingers-2026-12-16.png)
- `VerticalSpacing` 的 gap 需求改为「左手不同指号 + 右手 pima」两部分的实际发射数；
  `SystemVerticalExtents` 同步按这个数量算 staff↔tab gap，避免新的 pima 行压到圈号/音符头。
- `VerticalAvoidance` 对 `ABOVE_TAB` 不再套用 `marker_max_displacement_spaces` 的 4 space
  上限，改用该区自身高度（由 `VerticalSpacing` 预先按实际堆叠数算出）；TAB 区品位数字
  仍保留原上限。这样同列多个 pima 不会被旧的「只放得下一行」口径丢弃，同时不会无限上漂。
- 力度 `dynamic` 不再以 pima 行作为下界，改排在本行最低的 TAB 节奏字形之下；没有 TAB
  节奏时贴六线谱下沿。`SystemVerticalExtents` 继续用实测下越界撑高下留白。

### 2.2 六线谱自身的节奏

- 新增开放 `Glyph.kind`：
  - `tab_stem`：从六线谱末弦数字盒下方垂直向下；
  - `tab_flag`：`*_down` token，在 TAB 符干末端；
  - `tab_beam`：水平符杠，放在符干末端，次层符杠向上叠。
- 节奏组直接复用五线谱的 `RhythmPlan.columnStemGroups` / `beamGroups`：同一份声部、
  时值、符杠组和短桩规则；不缺一套六线谱专用节奏解析。
- 符干横向中心固定为 `event_x + group.xOffsetSpaces`（仍是列坐标来源，不另算第二套 x）。
  TAB 符干一律向下；起点的纵向位置让过末弦数字盒（`+ max(markerGap, textHeight/2)`），
  符干长度取 `max(stem_length, flag_height + 0.5 space)`，保证向下符尾的向上包络不回到
  数字上。
- `BELOW_TAB` 从「避让区」变成「TAB 节奏区」；节奏字形由 `GlyphFactory` 直接定位，不进入
  `VerticalAvoidance`。`SystemVerticalExtents` 把它们计入实际底边，撑高 system 下留白。
- `AnnotationLevel`：FULL / PERFORMANCE / MINIMAL 都保留 TAB 节奏，NONE 隐藏。

样例：
![TAB 自身节奏](assets/tab-rhythm-2026-12-16.png)

### 2.3 渲染层

`ui/SystemPainter` 识别 `tab_stem` / `tab_flag` / `tab_beam`，分别走与五线谱相同的
`drawStem` / `drawFlag` / `drawBeam`。新 kind 只拼在开放字符串上，无需改契约/schema。
旧的 `stem`/`flag`/`beam` 仍只表示五线谱侧；`SystemVerticalExtents.STAFF_SIDE_KINDS` 不把
TAB 节奏算成五线谱越界。

### 2.4 版本

- `LayoutRules` 默认规则版本 `layout-rules/1.19.0`，演奏预设同步为
  `layout-rules/1.19.0-space2.88mm`。
- `ScoreLayoutEngine.ENGINE_VERSION` `layout-engine/0.30.0`。
- 契约、schema、MusicXML、`RenderRules` 未改；没有契约快照变化。

## 3. 行为变化

- 默认竖屏每页从 7 行变为 6 行（六线谱节奏实测撑高下留白约 +5.05 space）；1 space 弦距
  的反事实配置从 9 行变为 7 行。`LayoutPageTest`、`VerticalZonesTest` 的页数与 pitch
  断言按新几何更新。
- pima 不再出现在六线谱下方；`right_finger` 在中间带，且都在 `left_finger` 上方。
- 每页/每行高按实测下留白增加，视觉基线 27/29 重出（15、28 不变）；29/29 0 px。

## 4. 验证

- `:core:layout:jvmTest` **269 → 271**（新增 `TabRhythmGlyphTest` 2 例）；
  `:ui:jvmTest` 102 不变，`:ios:app:jvmTest` 285 不变；全仓 `jvmTest` **1586 项，0 失败**。
- `:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64`、
  `:ios:app:compileKotlinIosArm64` 通过；`:android:androidApp:assembleDebug` 通过。
- 视觉回归 29 张逐张查看后重出；`29/29 0 px`，基线 631→649 KB。
- G0：代码提交 `0fd5696`（A3，17 文件 / 783 行，`VISUAL_SKIP=1` 等视觉基线）通过；
  视觉提交 `c50724b`（A7，28 文件 / 54 行，含视觉回归 29/29 0 px）通过。
- 注：代码提交未带视觉基线，视觉提交随后单独过门；文档/状态提交见 `git log`。

## 5. 限制与未验

- **只有节奏骨架，还没有弧线**：TAB 侧不画延音线/连音线，也还没有 `sl.`/`H`/`P` 等技法
  字母；这些仍只在五线谱侧或尚缺。
- **休止符未画在 TAB 侧**：`RhythmPlan.columnStemGroups` 不含休止符，纯休止列仍没有
  TAB 节奏字形；多声部中某声部休止也不补。
- **装饰音不画 TAB 节奏**：装饰音列沿用旧逻辑（五线谱侧小符头/符干/斜杠）；TAB 侧跳过。
- **多声部 TAB 符干**复用五线谱的声部偏移，方向相反的声部在 TAB 侧可能共用同一个 x，
  视觉上会加粗/重叠；尚未做「一个列只画一套 TAB 节奏」或 TAB 声部层。
- **pima 未去重**：同一列多个音即使标同一个 pima 字母也会各发射一次；左手圈号按指号去重
  的规则没有套到 pima。密集和弦可能把中间带拉得很高；`crowdedPairScore` 一例即因此少画
  一个 pima（被上方音符头挡住），但默认 6 弦墙用例 16 个标记全部保留。
- 没有 `LayoutRules` 字段改 `pima_width`/stem 长度等；目前是几何派生值。tab 符干/符尾
  位置没有独立的 golden 视觉 case，现有 29 张里 12/17/18/25 等提供覆盖。
- 只在 `:core:layout`、`:ui`、`:ios:app` JVM 测试和 arm64/Android 编译上验证；没有在
  iPad 真机/模拟器重新点校对页/看谱页，也没有在真实 OMR 输出上逐页走查。
- 六线谱节奏会撑高 system，是否接受默认每页 6 行（以及是否要提供「仅校对页显示 TAB 节奏」
  开关）需用户拍板；本批没有加开关。
- 没有实现和弦名/和弦指法图、谱行上方和弦标记与 MusicXML `<harmony>` 解析。

## 6. 下一步（用户参考图里还没落地的部分）

1. TAB 侧延音/连音弧：复用 `ArcModel` 端点，新的 `tab_tie`/`tab_slur` 或共用弧，但需要
   解决与中间带指法/节奏区的纵向冲突。
2. 技法字母：`sl.`/`H`/`P` 等标在对应音列；现有 `SlurKind`/`techniques` 可作数据源。
3. 和弦名：`Score` 加可选和弦标记，MusicXML `<harmony>` 解析/导出，谱行上方渲染；
   校对页手动输入/修改；OMR 自动识别和弦文字另行评估。
4. 和弦指板图（若用户要的是六弦小网格而不是只标和弦名）。

用户提到的「和弦指位图/指法图」如果实际指**指板和弦图**而不是 pima 字母，也需要在
第 3 项里一并排期；参考图里没有画网格。
