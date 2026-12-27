# 路线 L-D6l：装饰音类型、符尾、斜杠语义与缩放附点

> 交接对象：后续排版/渲染（A3）、乐理/导入（A2）、视觉回归（A7）、进度与差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-grace.md`](route-grace.md)（L-D6g 装饰音独立列/小符头/斜杠）、
> [`route-grace-chord-beams.md`](route-grace-chord-beams.md)（L-D13 多声部）、
> [`route-rhythm.md`](route-rhythm.md)（符干/符尾/符杠）、
> [`route-dots.md`](route-dots.md)（附点）、
> [`route-diff.md`](route-diff.md)（L-D6/L-D10）。

---

## 0. 一句话结论

L-D6l 补上 L-D6g 留下的「装饰音类型丢失」：契约 1.2.0（RFC-2026-005）给 `Event`
新增可选 `grace_type`（MusicXML `<type>` 原值）与 `grace_slash`（`<grace slash>`）；
MusicXML 解析/导出原样保留二者。排版层按 `grace_type` 给装饰音画 **1–8 层符尾**
（eighth=1 … 1024th=8，quarter 及更长无符尾），符尾按 `grace_note_scale=0.75` 缩放、
与杆端对齐；`grace_slash=false` 时**不画斜杠**（true/null 仍画，旧数据保持 L-D6g
行为）；装饰音上的 `Event.dots` 也按同一比例缩小并从缩小后的符头右缘起算，宽度模型
同步计入符尾/斜杠/附点。**L-D6 当时仍剩「128 分及更短休止」一项**（后续由 L-D6m 补上，
见 [`route-short-rests.md`](route-short-rests.md)；其余「装饰音类型/符尾」缺口关闭）。

## 1. 为什么需要契约 MINOR

L-D6g 只存了 `is_grace` 与 `grace_steal_time`。装饰音 `duration_tick=0`，无法从时值
反推基本时值：同一个 0 tick 既可能是八分倚音、十六分装饰音，也可能是带斜杠的短倚音。
MusicXML 的 `<type>` 与 `<grace slash>` 能区分这些印刷事实，但契约没有对应字段，
解析器此前把它们静默丢弃（`<type>` 在 `handled` 集合里、`<grace>` 属性未读）。
按 `contracts/README.md` 的分级，新增可选字段属于 **MINOR**：

- `Event.grace_type: String? = null`：MusicXML note type 小写取值
  `1024th/512th/256th/128th/64th/32nd/16th/eighth/quarter/half/whole/breve/long/maxima`；
  只对 `is_grace=true` 有值；`null` = 未携带/未知，排版不猜。
- `Event.grace_slash: Boolean? = null`：`true` 画斜杠、`false` 明确不画（MusicXML
  未写 `slash` 属性时按规范即 `no`，解析写 `false`）、`null` = 旧数据/未携带
  （排版保留 L-D6g「所有装饰音画斜杠」的兼容行为）。
- 契约 1.1.0→**1.2.0**（RFC-2026-005）；新增字段可选，1.1.0 数据仍可读；
  `MODEL_VERSION` 随 `CONTRACT_VERSION` 升到 1.2.0。

## 2. 实现

### 2.1 契约与 MusicXML（A0/A2）

- `contracts/idl/Model.kt`：`Event` 末尾新增 `grace_type`、`grace_slash`；
  `CONTRACT_VERSION`/`MODEL_VERSION` 1.1.0→1.2.0。
- `contracts/schema/event.schema.json`：新增可选属性（`grace_type` 带 14 个标准值
  的 enum + null；`grace_slash` boolean/null）；`is_grace=false` 的 `then` 追加
  `grace_type`/`grace_slash` 必须为 null；五个 schema 与所有契约文档头同步 1.2.0，
  `.snapshot` 用 `_ci/g0.sh --seal` 重盖章。
- `MusicXmlParser`：
  - 装饰音读取 `<type>`，转小写后在 14 值白名单内才写入 `grace_type`；未知值进
    `unparsed_nodes`（保留原文，类型缺失），不猜。
  - 读取 `<grace slash="yes|no">`：`yes`→true、`no`→false、**属性缺省→false**
    （MusicXML 规范默认 no）；非法取值进 `unparsed_nodes`，`grace_slash=null`。
  - 非装饰音的这两个字段恒为 null；`<dot>` 计数对装饰音照常写入 `Event.dots`。
- `MusicXmlExporter`：
  - `<grace>` 写回 `slash="yes|no"`（null 不写属性）与 `steal-time-previous`；
    若解析残留无法表达的 `<grace>` 片段则不再生成第二个 `<grace>`（片段原样写回）。
  - 装饰音写回 `<type>{grace_type}</type>`（`<type>` 已是未解析片段时不重复写）；
    `Event.dots > 0` 时写回对应数量的 `<dot/>`；非装饰音路径不变。
- 新增 `MusicXmlGraceTest` 5 例：type/slash/steal/dots 往返、缺省属性记 false、
  14 种 type 全记录、非法 type/slash 进 unparsed 且往返不重复 grace、旧数据 null
  导出不写属性；`:core:musicxml:jvmTest` 79→**84**。

### 2.2 排版与宽度（A3）

- `RhythmModel.kt`：新增 `GraceNoteShape(flags, wire)`、`Rhythm.graceShapeOf(String?)`
  ／`graceShapeOf(List<LayoutEvent>)`（取组内符尾最多者）、`Rhythm.drawsGraceSlash(events)`
  （`false` 不画；true/null 画）；`Rhythm.dotAdvanceSpaces(rules, dots, scale=1.0)`
  增加缩放参数（默认 1.0 与旧公式逐位一致）。
- `GlyphFactory.emitGraceRhythmGlyphs`：
  - 符尾：按组内 `grace_type` 发一个 `flag` 字形，`text="grace:750:<wire>_<dir>"`；
    宽/高用 `flag_width_spaces`/`flag_height_spaces` × grace_note_scale；上符干从
    `stemTop`、下符干从 `stemBottom−flagHeight` 起画（与普通符尾同一杆端口径）。
  - 斜杠：`Rhythm.drawsGraceSlash` 为 false 时不发 `grace_slash`；其余几何与 L-D6g
    逐位一致。
  - 附点：`emitEventGlyphs` 对装饰音也调用 `emitAugmentationDots`，传缩小后的
    符头宽与 `scale=grace_note_scale`；半径/间隙/中心距等比缩小，点从缩小后的符头
    右缘起算，线上/间里的纵向规则不变。
- `MinWidthModel` 装饰音分支：组级判定与 `GlyphFactory` 同源——`grace_slash=false`
  不再计斜杠宽（quarter 装饰音列宽 1.298→0.885 space、包络 0.649→0.4425）；
  `grace_type` 有符尾时 `width5 += flag_width×scale`、右包络加上符干/下符干的符尾右缘；
  `dots` 计入 `width5` 与右包络；仍不套普通列 1.5 space 下限。
- 版本：`LayoutRules` 无新增字段但布局行为变化，规则
  `layout-rules/1.15.0→1.16.0`（演奏预设同步 `1.16.0-space2.88mm`）；
  `ENGINE_VERSION` `layout-engine/0.24.0→0.25.0`；`layout_id` 因引擎版本变化而变；
  `RenderRules` 不新增字段（仍 1.2.0）。

### 2.3 渲染（A3）

- `ui/Smufl.flag` 追加 256th/512th/1024th 的 SMuFL 符尾码位（E24A/E24C/E24E，奇偶
  为 up/down）；128th E248/E249 此前已有映射。
- `ui/SystemPainter.drawFlag` 识别 `"grace:<千分比>:"` 前缀：剥掉前缀再查 SMuFL，
  以 `music_em_spaces × space × 千分比` 画符尾；杆端对齐规则（上符干墨迹顶=杆端、
  下符干墨迹底=杆端、左缘贴符干右缘）与普通符尾相同；无音乐字体降级线也按比例缩小。
  `drawNotehead`/`drawGraceSlash` 逻辑不变。

## 3. 验证

| 项 | 结果 |
|---|---|
| 契约 | `python3 contracts/validate_schemas.py` 通过；`_ci/g0.sh --seal` 重盖章 |
| MusicXML | `MusicXmlGraceTest` 5 例；`:core:musicxml:jvmTest` 79→**84** |
| 排版测试 | 新增 `GraceTypeGlyphTest` 12 例（旧数据无符尾/八分符尾几何/下符干/8 种带符尾 type 的 token/6 种无符尾 type/未知 type 不猜/slash false·true·null/斜杠宽度包络/符尾与附点宽度/缩放附点几何/和弦取最短 type/纯函数映射）；`:core:layout:jvmTest` 242→**254** |
| 渲染测试 | `RendererContractTest` 扩展 SMuFL 256th–1024th 断言 + 新增装饰音符尾缩放/杆端对齐 1 例；`:ui:jvmTest` 101→**102** |
| 全仓 `jvmTest` | **1437→1455 例全绿**（musicxml +5、layout +12、ui +1） |
| 视觉回归 | 新增 `26-grace-types`（3 小节、22 事件、141 字形、`flag=10`、`grace_slash=6`、`dot=2`）；旧 25 张逐文件未变、**26/26 0 px**；基线 25→26 张、476→504 KB（单张 ≤200 KB） |
| 平台编译 | `:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64`、`:ios:app:compileKotlinIosArm64`、`:android:androidApp:assembleDebug` 通过 |
| G0 | A0 契约、A2 MusicXML（含清理提交）、A3 排版渲染、A7 视觉、A0 文档各提交门通过 |

`26-grace-types` 的场景：m0 三个 slash=true 的三连装饰音（eighth/16th/32nd，1/2/3 层
符尾）+ 一个 64th（4 层）与主音；m1 slash=false 的 eighth/16th/64th（均不画斜杠，64th
带 1 个附点）；m2 的 128th（5 层）与 1024th（8 层）符尾及带附点的无斜杠 eighth。
旧 `16-grace-notes` 的 `grace_slash=null` 仍画斜杠、0 px，确认兼容口径。

## 4. 限制与下一步

1. **斜杠仍穿过小符头**（L-D6g 几何），没有改成穿过符干/符尾的制谱惯例画法；
   改变了 `slash=false` 是否绘制的语义，但几何本身未动。
2. **quarter 及更长的装饰音类型**仍画小黑符头 + 缩小符干，不改成空心符头、也不因
   whole/breve 等类型去掉符干；只保证无符尾。
3. **装饰音不参与符杠**：`validBeamGroupIds` 仍要求组内每个事件有 `duration_tick`；
   即使 parser 给装饰音写入了 `beam_group_id`，该组也不会连杠。装饰音附点已能画，
   但装饰音的连音记号/`time-modification` 仍不进契约。
4. **解析缺省语义**：`<grace/>` 缺省 `slash` 按规范记 false，因此新导入的无属性
   装饰音**不再画斜杠**；手工构造/旧数据 `grace_slash=null` 仍画斜杠（兼容）。这是
   有意行为差异，不是渲染随机。
5. **真实谱未逐页复核**：14 种 `<type>` 的解析/往返已有单测，符尾 1–8 层有布局 +
   渲染 + 视觉证明；真实出版谱装饰音分布、临时记号与加线未逐页目视。
6. 装饰音临时记号/加线仍未按 0.75 缩放（沿用 L-D6g）；装饰音上的附点纵/横向只按
   小符头等比处理，二度附点错位规则对装饰音列仍不适用。
7. **L-D6 剩余**：本批时 `NoteValue` 仍封顶 64 分（装饰音 128th–1024th 符尾只单列映射）；
   后续 L-D6m 已把普通音符/休止符扩到 1024 分（`route-short-rests.md`）。
8. 后续候选：装饰音连杠/连音记号、quarter 及更长类型的空心符头、斜杠改穿符干、
   真实谱抽查。

## 5. 提交记录（L-D6l）

- `2aebb79` feat(contracts)：契约 1.2.0 + schema + 快照（T-0301）
- `b296500` feat(musicxml)：解析/导出 `<type>` 与 `<slash>` + 5 例测试（T-0301）
- `1139ba0` feat(layout)：符尾/斜杠语义/缩放附点 + 布局 12 例 + 渲染 1 例（T-0301）
- `62a5ef3` test(visual)：新增 `26-grace-types`（T-0306）
- `4ef79c8` fix(musicxml)：清理两处多余可空操作（T-0301）
- 后续文档提交：本文件、ADR-064、`route-diff.md`、`agents/status.yaml`、`docs/PROGRESS.md`
