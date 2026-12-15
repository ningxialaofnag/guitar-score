# 路线 L-D6g：装饰音独立列、小符头与斜杠

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、进度与差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-rhythm.md`](route-rhythm.md)（L-D6b 符干/符尾/符杠）、
> [`route-beam-slope.md`](route-beam-slope.md)（L-D6f 斜符杠）、
> [`route-diff.md`](route-diff.md)（L-D6/L-D10）。
>
> 后续（2026-12-16）：本文 §5 第 1 项「装饰音类型丢失」与 §6 第 4 项已由 L-D6l 补上
> （[`route-grace-types.md`](route-grace-types.md)、ADR-064）：契约 1.2.0 新增
> `Event.grace_type`/`grace_slash`，按 MusicXML `<type>` 画缩放的 1–8 层符尾、
> `grace_slash=false` 不画斜杠、装饰音附点按 0.75 缩放；符杠缺口由 L-D6k 补上
> （[`route-beam-gap.md`](route-beam-gap.md)）。斜杠几何仍穿过小符头，装饰音仍不连杠。

---

## 0. 一句话结论

L-D6g 补上 L-D6b 留下的「装饰音 0 tick 什么都不画」：同一 onset 的装饰音按书写顺序
拆成**主音之前的独立列**，装饰音和弦（连续且 `chord_id` 相同）共用一列；每个装饰音
现在画**缩小到 75% 的黑符头**、一根**同步缩短/缩细的符干**和一条穿过符头的**斜杠**。
斜杠用新的开放 kind `grace_slash`（从盒左下画到右上），小符头用
`notehead.text="grace:<千分比>"` 把缩放比例交给渲染层；二者都不新增契约字段。
装饰音不占记谱时间，同 onset 的装饰音列之间、最后一个装饰音到主音之间改用固定小间距，
且**不套普通音符的 1.5 space 最小宽度**，多个装饰音因此不会被撑成普通列宽。

（L-D6g 当时状态）**契约不保存 MusicXML 的 `<type>`，所以本批不猜装饰音时值：不画符尾、不画符杠、
不画附点**；`is_grace` 的符头/符干/斜杠是确定能力，装饰音类型当时是缺口——L-D6l 已补
`grace_type`/`grace_slash` 与符尾/附点（见文首注与 `route-grace-types.md`）。
装饰音临时记号仍按普通大小；系统上下留白与 staff↔tab gap 已由 L-D6h 按本行实际字形重算（含装饰音小符头/斜杠，见 [route-vertical-extents.md](route-vertical-extents.md)）。**L-D6 仍部分对齐**。

## 1. 为什么先做装饰音

L-D6b 把 `duration_tick=0` 的装饰音明确排除在节奏推导之外，L-D6e/L-D6f 也没有碰它。
结果是 `is_grace=true` 的事件在五线谱上完全消失，只有 TAB 的品位数字还留着——对
古典吉他谱里常见的倚音、回音前导音来说，五线谱读不出装饰音，是比「符杠缺口」更
直接的语义缺失。

另外，装饰音和的普通音符**共享 onset**。如果把两者留在同一列：

- 它们会共用一根符干、一个事件 x，主音 x 无法表示「装饰音在它前面」；
- 0 tick 会让时间弹性间距失效，但普通最小宽度又会让装饰音显得和主音一样大；
- 装饰音的高/低符干方向会被主音的和弦方向吞掉。

因此这一步不是只加一个字形，而是先修列模型，再补小符头和斜杠。

## 2. 决定（ADR-054）

1. **装饰音独立成列，但仍在同一小节。** `LayoutModel.buildColumns` 在每个 onset
   组内先取 `is_grace` 的事件，按书写顺序逐列展开（连续的相同非空 `chord_id` 合成
   一列），再放主音列。小节首列如果是装饰音，`is_measure_start` 落在装饰音列；
   主音列不再是断点，所以断行只可能发生在小节线上。`LayoutColumn.is_grace` 是本列
   全为装饰音的判断。
2. **不猜时值。** 装饰音没有 `duration_tick` ⇒ 不用 `Rhythm.valueOf` 推导；本批只
   发小符头、符干、斜杠，不发 `flag`/`beam`，不推断附点。需要按八分/十六分装饰音
   画不同符尾/符杠时，先让契约保存 MusicXML `<type>`（后续 RFC），而不是从 0 tick
   或 `ornaments` 字符串猜。
3. **缩放口径。** 新增 `LayoutRules.grace_note_scale=0.75`（0.4..1.0）：
   符头宽/高、符干长/粗都按它缩放；斜杠盒宽 = 普通符头宽 × 1.10、高 = 普通符头高
   × 0.75，中心在符头纵向中点，左边界相对列中心为 −0.65 space。斜杠穿过符头与
   符干，上下符干的 x 都在该宽度内。
4. **横向独立。** 同一 onset 的装饰音之间、装饰音到主音之间用
   `grace_note_spacing_spaces=1.2` 的固定下限（实际仍取
   `max(固定间距, 宽度包络下限)`）；装饰音列的最小宽度
   `max(width5, widthT)`，**不套普通 1.5 space**。`width5` 取小符头+斜杠（及临时
   记号/TAB 数字宽度），`extents` 按实际左右包络算；这样 3 个装饰音是紧凑三小列，
   不是三根普通列。`SpacingModel.gapBetween` 在 `delta <= 0` 且任一端是装饰音时
   直接返回 `max(grace_note_spacing_spaces, widthFloor)`，不再退回主音长时值。
5. **渲染只读 token/盒。** `SystemPainter.drawNotehead` 把 `grace:<千分比>` 解析成
   比例，按 `music_em_spaces × space × 比例` 画 `NOTEHEAD_BLACK`；`drawGraceSlash`
   从字形盒左下画到右上，线宽由 `RenderRules.grace_slash_stroke_spaces=0.09` 决定。
   排版层不持有字体，渲染层不改 x/方向/长度。
6. **版本。** 规则 1.11.0→**1.12.0**（演奏预设同步）、`ENGINE_VERSION`
   0.14.0→**0.15.0**、`RenderRules` 1.1.0→**1.2.0**；`layout_id` 加
   `grace_note_scale` 与 `grace_note_spacing_spaces`。
7. **视觉门禁。** 新增第 16 个 800×1000 用例 `16-grace-notes`；旧 15 张逐文件
   未变，普通检查 16/16 0 px。

## 3. 几何（space 为单位）

- 普通列 x 仍由 `positionColumns` 决定，一个列只有一个 x；装饰音的
  `event_x` 就是它自己那一列的 x，不是主音的 x（F-04 仍成立）。
- 小符头：宽 `1.18 × 0.75 = 0.885`、高 `0.95 × 0.75 = 0.7125`，中心 y 仍按
  `VerticalMapper.staffY` 落在线上/间里；`text` 为 `grace:750`（缩放千分比）。
- 符干：长 `3.5 × 0.75 = 2.625`、粗 `0.10 × 0.75 = 0.075`；向上贴小符头右缘，
  向下贴左缘；从本列最高/最低符头中心延伸，同列装饰音和弦共用一根。
- 斜杠：盒宽 `1.18 × 1.10 = 1.298`、高 `0.95 × 0.75 = 0.7125`；中心 y 取本列
  符头纵向中点；渲染线从 `(x, y+height)` 到 `(x+width, y)`。
- 缩放的只有符头/符干/斜杠：**符干仍和符头一起使用同一比例**；装饰音临时记号、
  加线和 TAB 数字仍是普通尺寸（限制见 §5）。
- 同 onset 的列序列示例：`g1 | g2 | g3 | main`（三个独立装饰音），
  `grace-chord(E4+G4) | main`（一个装饰音和弦）。每个 `g` 是独立列，间距按上文
  `grace_note_spacing_spaces`；主音与前一个装饰音之间也用同一固定间距。

## 4. 验证

| 项 | 结果 |
|---|---|
| `:core:layout:jvmTest` | 175→**184**（新增 `GraceGlyphTest` 9 例：独立列/event_x、小符头/符干/斜杠、向下符干、多个装饰音紧凑间距、装饰音和弦共用符干、不破坏相邻符杠组、主音八分符尾保留、小节首列归属、规则字段校验） |
| `:ui:jvmTest` | 89→**90**（`RendererContractTest`：`grace:750` 小符头字号/中心与 `grace_slash` 盒对角线） |
| 全仓 `jvmTest` | **1358→1368 例全绿**（0 失败/0 错误/0 跳过） |
| 视觉回归 | 新增 `16-grace-notes`（3 小节、8 装饰音/20 事件）；**旧 15 张逐文件未变**、**16/16 0 px**；基线 15→16 张、237→258 KB；新用例 manifest：`glyphs=125`、`notehead=20`、`stem=20`、`grace_slash=8`、`ledger_line=3` |
| 平台编译 | `:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 通过（Android 需 `ANDROID_HOME`） |
| 契约/MusicXML | 未改契约、schema、MusicXML 解析/导出；MusicXML 已有 `<grace>` 映射保持原样 |
| G0 | 本批 A3/A7/A0 提交门通过（见提交记录） |

视觉用例为什么 8 个 `grace_slash`：m0 有 4 个单装饰音，m1 有两个连续装饰音各占一列，
m2 有高/低两个装饰音。`16-grace-notes` 的 20 个事件中 8 个是装饰音、12 个是主音；
没有装饰音和弦的视觉用例——和弦共用符干由 `GraceGlyphTest` 的单元测试覆盖，避免
视觉图里主线被一个不常见的和弦场景挤满。

## 5. 已知限制

1. **装饰音类型（L-D6g 最大缺口，已由 L-D6l 补）。** 契约 1.2.0 起有
   `grace_type`/`grace_slash`：按 `<type>` 画 1–8 层缩放符尾（eighth–1024th），
   `grace_slash=false` 不画斜杠，装饰音 `dots` 按 0.75 缩放；仍不连杠、quarter 及
   更长 type 仍画小黑符头+符干，斜杠仍穿过小符头。见
   [`route-grace-types.md`](route-grace-types.md)、ADR-064。
2. **多声部装饰音顺序是全局的。** 同一 onset 的装饰音会被统一排到所有主音前，
   不按声部各自维护「装饰音→主音」关系；同列多声部在 L-D13 起按声部拆符干/斜杠
   （仅共享同一装饰音列时；不同 `chord_id` 的独立装饰音仍各占一列），见
   [`route-grace-chord-beams.md`](route-grace-chord-beams.md) 与
   [`route-multivoice.md`](route-multivoice.md)。
3. **临时记号/加线不缩放。** 装饰音上的升/降号和谱表外加线仍是普通尺寸；视觉上
   会显得偏大，宽度模型已按普通临时记号/加线留白，但没有按 0.75 缩放。
4. **装饰音已纳入系统高度实测（L-D6h）。** 小符头、斜杠与缩短符干按实际字形参与本行上/下留白与 gap 的测量（只增不减，分页按实际行高；见 [route-vertical-extents.md](route-vertical-extents.md)）；装饰音临时记号/加线仍按普通大小（见上一条）。
5. **符杠缺口（已由 L-D6k 补）。** 次层短桩自由端与相邻符干留 0.50 space 缺口
   （[`route-beam-gap.md`](route-beam-gap.md)、ADR-063）；高把位密集 16 分整页场景、
   三声部交织、四音和弦+临时记号已由 L-D10 系列补视觉用例。
6. **把位号/纵向避让：** 装饰音仍可触发把位号规划，临时记号/符头也在避让障碍中；
   目前没有专门验证「装饰音列带指法/临时记号」的视觉用例。
7. **真实导入谱：** MusicXML `<grace>` 能保留 `is_grace` 与 `grace_steal_time`，
   导入后的装饰音现在会出现；尚未在真实扫描/出版谱上逐页目视复核。

## 6. 下一步

1. 符杠缺口与短桩（L-D6h 候选）；
2. 系统上/下留白按符干/符杠/小符头重算 —— **L-D6h 已落**（[route-vertical-extents.md](route-vertical-extents.md)、ADR-055）；
3. L-D10 高把位密集 16 分整页视觉场景、三声部交织、四音和弦+临时记号；
4. ~~若要画装饰音类型（八分/十六分符尾、可选斜杠），先立契约 PATCH/RFC~~ —— **L-D6l 已落**
   （契约 1.2.0 `grace_type`/`grace_slash`；[`route-grace-types.md`](route-grace-types.md)、
   ADR-064）。剩余：128 分及更短休止（随后由 L-D6m 补上，见 [`route-short-rests.md`](route-short-rests.md)）、装饰音连杠、斜杠穿符干、quarter+ 空心符头。
