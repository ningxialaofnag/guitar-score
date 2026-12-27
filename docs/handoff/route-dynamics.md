# 路线 L-D6i：力度记号字形（六线谱下方）

> 交接对象：后续排版/渲染（A3）、视觉回归（A7）、App 验收（A4）、差异表维护（A0）。
> 落盘：2026-12-16。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`route-diff.md`](route-diff.md)（L-D6）、[`route-vertical-extents.md`](route-vertical-extents.md)、
> [`route-grace-chord-beams.md`](route-grace-chord-beams.md)（上一批）。

---

## 0. 一句话结论

本批补 L-D6 的「力度」项：`Event.dynamics`（契约已有字段）非空时，在六线谱下方发射
开放 kind 的 `dynamic` 字形，文本保留契约原值（`p`/`mf`/`ff`…），渲染层映射 SMuFL
Dynamics 区（U+E520–U+E53D），未知自由文本退回正文字体。力度排在**整行已落位 pima
的最低点之下**，再由 L-D6h 的实测下留白撑高本行，不会压到 pima 或下一行；`event_x`
与其它字形逐字段不变。

新增视觉 `23-dynamics`（2 小节 9 事件、57 字形、4 个力度）；普通视觉 **23/23 全 0 px**，
旧 22 张逐文件未变。新增 12 例单元测试：`:core:layout:jvmTest` **218→226**、
`:ui:jvmTest` **90→94**、全仓 `jvmTest` **1402→1414** 全绿。引擎
`layout-engine/0.21.0→0.22.0`，规则 `layout-rules/1.12.0→1.13.0`；契约/schema/
MusicXML/`RenderRules` 均未改。

## 1. 设计

### 1.1 字形与规则

- 新增三个 `LayoutRules` 字段（改任一值必须升 `rules_version`，并进入 `layout_id` 哈希）：
  - `dynamic_height_spaces = 2.4`：字形盒高。Bravura 在 4-space em 下 `f`/`ff` 墨迹高
    约 2.38 space；与 `accidental_height_spaces` 同量级。
  - `dynamic_width_per_char_spaces = 1.4`：**仅用于盒宽的估算**（排版层不知道 SMuFL
    实际 advance）。不参与 `event_x`/最小宽度。
  - `dynamic_gap_below_markers_spaces = 0.5`：与下方 pima 行的间隙。
- `GlyphFactory` 在 `build()` 的三阶段中，等所有列块经 `VerticalAvoidance` 落位后，
  取本行 `right_finger` 字形的最低 `y + height`，力度盒顶 =
  `max(tab_bottom + pima行保留 + gap, 最低pima底 + gap)`。
  - 无 pima 时，仍保留「pima 行」的高度（0.39 + 1.30 space），位置确定、不随有无
    指法跳动。
  - 有 pima（尤其同列多指号被叠成多行）时，力度整体下移，**整行统一**，不只让
    本列——避免长力度文本横向压到邻列 pima。
  - 力度**不进** `VerticalAvoidance`（不属于 TAB 三区、不参与丢弃），也不改变
    `event_x`/断行/分页；下留白由 `SystemVerticalExtents.measure` 按实际字形底边
    撑高（只增不减），因此行距变大、下一行让开。
- `dynamic` 是开放 kind，不进契约/schema。四档标注层级（含 `NONE`）都发射：力度是
  表情记号，不是指法提示。`MINIMAL`/`NONE` 隐藏 pima 时，力度落在保留的 pima 行
  位置（会比 FULL/PERFORMANCE 时高），但行高仍按 FULL 测量，分页不变。

### 1.2 去重与锚点

- 同一列里相同 `dynamics` 文本只发一个字形（MusicXML 解析器把同 onset 的和弦音、
  多声部都写上同一力度）；同列不同值各发一个，均以该列 `event_x` 为盒中心。
- `Glyph.event_linear_index` 取该列中第一个携带该力度值的事件（最早线性序号），
  供高亮/定位使用；`dynamic` 字形排在 `drafts` 末尾，旧字形 `glyph_id` 不变。

### 1.3 渲染

- `ui/Smufl.kt` 新增 `dynamic(wire)`：把 `p`/`pp`/…/`ffffff`、`mp/mf/pf/ff`、`fp/fz`、
  `sf/sfp/sfpp/sfz/sfzp/sffz`、`rf/rfz` 以及单字母 `m/r/s/z/n` 映射到 SMuFL
  Dynamics 区（以 SMuFL 表为准）；未知值/自由文本返回 `null`。
- `ui/SystemPainter` 新增 `KIND_DYNAMIC → drawDynamic`：
  - 已知 token 且有音乐字体：按 `rules.music_em_spaces * space`（1 em = 4 space）画
    SMuFL 字形，墨迹中心对齐字形盒中心；
  - 未知文本或无音乐字体：按 `rules.text_em_spaces * space` 用正文字体居中绘制，
    不丢内容；
  - `text` 为空/null 时跳过并记入 `RenderStats.skipped_by_kind["dynamic"]`。
- `Smufl.dynamic` 的码位表由本机 `Bravura.otf` 与 SMuFL Dynamics 表双向核对（`p`=U+E520、
  `pp`=U+E52B、`mp`=U+E52C、`mf`=U+E52D、`ff`=U+E52F、`sfz`=U+E539 等）。

### 1.4 版本与不变式

引擎 `layout-engine/0.22.0`；默认规则 `layout-rules/1.13.0`（演奏预设同步为
`layout-rules/1.13.0-space2.88mm`）；`layout_id` 哈希追加三个力度字段。契约、
`schema`、MusicXML、`RenderRules` 均未改。`event_x` 仍只来自列，力度只是字形。

## 2. 验证

### 2.1 单元测试

`core/layout` 新增 `DynamicsGlyphTest` **8 例**：

1. 同列同值只发一次（双音和弦都写 `p` → 1 个字形）；
2. 同列不同值各发一次（两个声部 `p`/`mf` → 2 个，盒中心都等于 `event_x`）；
3. 盒顶紧跟 pima 行之下（`pima.y + pima.height + gap` 精确相等），盒高/盒宽用规则；
4. 加力度不改 `event_x`，其它字形逐字段（含 `glyph_id`）不变；
5. 窄视口 4 小节：力度不改断行条数；带力度行下留白撑高，下一行 `y_top` 不压力度
   （`next.y_top >= dynamic bottom`），行距明显大于无力度版本；
6. `AnnotationLevel.NONE` 仍发射力度；
7. 宽度估算随 token 字符数线性；
8. 三个新规则字段的构造校验（`height > 0`、`width > 0`、`gap >= 0`）。

`ui` 新增 `DynamicGlyphTest` **4 例**：SMuFL 映射（含大小写/空白归一、未知返回 null）；
已知 token 用音乐字体、墨迹中心 = 盒中心、em = 4 space；未知 `cresc.` 退回正文字体；
无音乐字体时 `pp` 仍按正文字体画出。

结果：`:core:layout:jvmTest` 218→**226**；`:ui:jvmTest` 90→**94**；全仓 `jvmTest`
1402→**1414 全绿**（core:audio 111、fingering 303、layout 226、model 10、musicxml 79、
omr 258、righthand 39、semantic 83、theory 32、ios:app 179、ui 94）。
`LayoutContractEdgeTest` 的引擎版本断言更新为 `layout-engine/0.22.0`。

### 2.2 视觉

新增 `23-dynamics`：m0 为 4 个四分音符（第 1 拍 `p`、第 3 拍 `mf`）；m1 首拍 `f`、
第 2 拍双音和弦（两音都写 `mp`，同列去重）、第 3 拍普通音、第 4 拍休止。共 9 事件、
57 字形，其中 `dynamic=4`、`right_finger=8`（和弦同列两枚不同 pima 叠成两行）。

- 4 个力度均为 Bravura SMuFL 字形，位置在整行 pima 最低点之下；
- 旧 22 张基线逐文件未变；普通检查 **23/23 全 0 px**；
- 基线 22→23 张、体积 397→414 KB（新图 17,943 字节）；`manifest.txt` 追加一行；
- `core-test/visual/README.md` 与 `_ci/visual-check.sh` 的用例数同步到 23。

### 2.3 平台编译

`:core:layout:compileKotlinIosArm64`、`:ui:compileKotlinIosArm64` 与
`:android:androidApp:assembleDebug` 通过（Android 构建显式设置 `ANDROID_HOME`）。

### 2.4 G0

`ROLE=A3`（实现 + 测试提交）、`ROLE=A7`（视觉提交）、`ROLE=A0`（ADR/差异表/进度）
分别通过写权边界检查；整批运行 `_ci/g0.sh` 通过（KMP 目标编译、视觉回归、提交规模等）。

## 3. 限制（如实列出）

1. **不做横向避让**：力度盒宽是字符数估算，不参与 `event_x`/最小宽度；相邻列的长
   力度文本（如 `pppp` 与下一列力度）可能横向压到邻列。竖向上已保证整行力度在
   pima 之下。
2. **只画 `Event.dynamics` 的单个值**：MusicXML `<dynamics>` 只取第一个子元素（解析器
   既有行为）；`crescendo`/`diminuendo` 发夹线、文字速度记号等未画（未知自由文本会
   按正文字体画成普通文字）。
3. **SMuFL 映射范围**：覆盖 SMuFL Dynamics 表的常用 30 个值；其它拼写走正文字体兜底。
4. **层级相关位置**：`MINIMAL`/`NONE` 隐藏 pima 时力度上移到保留的 pima 行；行高/
   分页不变（L-D5 稳定）。
5. **不进避让/不参与宽度模型**：力度不是障碍物，不推挤其它字形；同列多枚不同力度
   各占一行盒宽但纵向同 y（不叠层处理）。
6. **UI/编辑**：没有力度编辑入口；导入/导出按现有 MusicXML 路径不变。
7. **真实谱未逐页复核**：力度在真实出版谱里的分布、与其它记号（速度/表情/和弦）的
   共存未做样本抽查。

## 4. 下一步

1. **调号/拍号**（L-D6 剩余的谱表级字形，需占首列前的横向空间并重复到各行）；
2. 装饰音类型/符尾（L-D6 剩余；符杠缺口已由 L-D6k 补，见 [route-beam-gap.md](route-beam-gap.md)）；
3. 力度与速度/表情的横向分区、发夹线、UI 编辑入口（另开批次）；
4. 同向声部跨列统一 voice lane、TAB 是否跟随的裁决；
5. 弧参与 `SystemVerticalExtents`、真实出版谱逐页视觉抽查。
