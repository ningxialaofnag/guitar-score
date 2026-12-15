# 视觉回归（T-0306）：十个关键用例、基线、比对与 G0 接入

> 交接对象：后续改渲染层/排版规则的任何角色、维护 CI 的 A8、做验收的 A0。
> 落盘：2026-12-14。所有数字为本机实测；「未做」的地方写「未做」。
> 前置阅读：[`renderer.md`](renderer.md)（渲染层与已知缺口）、
> [`layout-skeleton.md`](layout-skeleton.md)（Glyph 坐标约定）。
>
> 注（2026-12-16）：本文是 T-0306 初版（10 个用例）的记录；用例后来扩到 13 个
> （11 临时记号、12 节奏、13 跨行连音线），当前口径以
> [`core-test/visual/README.md`](../../core-test/visual/README.md) 为准。下文「十个」「10/10」
> 等数字保留当时状态；延音线/连音线弧已由 L-D6c 补上（见
> [`route-arcs.md`](route-arcs.md)）。

---

## 0. 一句话结论

十个「画错了最不容易发现、后果最严重」的用例现在有了固定视口的基线图；
一条命令渲染当前图、逐像素比对、失败时出红色差异图。故意把
`LayoutRules.staff_to_tab_gap_spaces` 从 `4.0` 改成 `3.0`，**10/10 用例全红**
（最大差异 3.04%，最小 0.15%），改回 `4.0` 后**10/10 全绿、0 像素差异**。
G0 已接入，`VISUAL_SKIP=1` 可跳过。

---

## 1. 为什么需要它

契约测试能证明「符头中心 == `event_x`」，证明不了「这张谱能不能看」。自研排版/渲染
（ADR-002）的回归往往是：某个字形挪了 1 px、加线被符头盖住、圈号挤到相邻弦、
两位品位数字按 1 个字符宽居中。单元测试全绿，眼睛一看就错。视觉回归把「眼睛检查」
变成可重复、可定位到用例的机器检查。

**不追求 0 像素**：同一套 Skia/字体/机器上渲染是确定的（实测同输入两次逐像素相同），
但抗锯齿与浮点舍入在换编译器/字体版本时可能抖。所以用「差异率 + 平均差 + 分块差异率」
三条阈值，而不是 `assert pixel == pixel`。

---

## 2. 交付物

| 产物 | 位置 |
|---|---|
| 十个用例 + 渲染 + 比对（单个 Kotlin 入口） | `core-test/visual/src/com/guitarscore/visual/VisualMain.kt` |
| Gradle init script（不改 `build.gradle.kts`/`settings.gradle.kts`） | `core-test/visual/visual.init.gradle` |
| 十张 800×1000 基线 | `core-test/visual/baseline/*.png` |
| 基线清单（尺寸/system 数/字形分布） | `core-test/visual/baseline/manifest.txt` |
| CI 脚本 | `_ci/visual-check.sh` |
| G0 接入（新增 2c 段，未改其他检查项） | `_ci/g0.sh` |
| 用例说明与基线检查记录 | `core-test/visual/README.md` |

基线总大小：**135 KB**（十张，单张 10–26 KB，均 < 200 KB）。

---

## 3. 十个用例选了什么、为什么

输入是**直接构造的 `Score`**（`contracts` 的 DTO），不是 MusicXML。原因：这些用例需要
精确控制 `string_id/fret/left_finger/right_finger/tie/slur_ids/playback_map`；MusicXML 还要
绕开解析器默认值与预览程序 `DemoFingering` 的自动指法（它会覆盖掉空弦 + 圈号、19 品
这些输入）。直接构造走的是排版层公开入口，与真实链路同构。

| # | 用例 | 输入要点 | 拦什么回归 |
|---|---|---|---|
| 01 | 空弦音 | 4 个音：品位 0，左手圈号 1，右手 p/i/m/a | 数字/圈号/pima 三条文字通路的字号与居中 |
| 02 | 高把位 | 品位 19/17，两位数字 | `text_char_width_spaces` 按 1 字符算会偏心 |
| 03 | 全横按 | 六根弦同品 5，同一 `event_x` | 同列六套数字/圈号/pima 的避让与丢弃 |
| 04 | 部分横按 | 三根弦同品 7 | 部分横按的圈号是否压相邻弦 |
| 05 | 和弦 | 4 音、品位 0/1/0/2、低音 1–3 条加线 | 符头/加线/数字/圈号/pima 五类同列 |
| 06 | 谱表外音 | C4（1 条）、A3（2 条）、G3（2 条之间） | 加线宽度：太窄被符头整条盖住（T-0303 的坑） |
| 07 | 延音线跨小节 | 8 小节；m3 末音 → m4 首音，同 `tie_group_id` | 延音链跨断行边界不许断；两端各印一次 |
| 08 | 连音线 | 滑音 s1、击弦 s2、勾弦 s3；目标音 `right_finger=null` | 连音目标不画右手 pima（F-03） |
| 09 | 反复 | 2 小节 `Repeat(times=2)`；时间轴 16 事件 | 排版只印一遍（8 事件），不许按遍数印 |
| 10 | 演奏模式 | `LayoutRules.PERFORMANCE` + `LayoutMode.PERFORMANCE` | 2.88 mm 放大后写死 px 的尺寸 |

渲染统一走 `ScoreRenderer(RenderRules.PRINT, SkiaMusicFont.loadBundled())` +
`SkiaRenderTarget.rasterSurface(800, 1000)`，`Transform(1,1,0,0)`。这与
`:ui:preview --no-window` 的离屏出图是同一后端/同一字体/同一绘制规则。

---

## 4. 比对指标与容差（为什么不是 0）

`VisualMain.compare` 用 `javax.imageio.ImageIO` 读两张 PNG，逐像素取 RGB 最大通道差。

| 指标 | 阈值 | 依据 |
|---|---|---|
| 单像素判「不同」 | 最大通道差 > **16/255** | 吸收极小抗锯齿/浮点抖动 |
| 全图差异率 | ≤ **0.01%**（80 px / 800×1000） | 一个符头 1 px 位移约 100+ 差异像素；纯 0 太脆 |
| 全图平均差 | ≤ **0.08**（0..255） | 80 个全黑像素摊到 80 万像素 ≈ 0.026，留 3 倍余量 |
| 16×16 分块最大差异率 | ≤ **6%**（约 15 px/块） | 抓局部小字形 1 px 位移；全图差异率会把它稀释 |

尺寸不一致、基线缺失直接失败。失败时写
`build/visual/diff/<case>.diff.png`：基线墨迹浅灰、差异像素纯红。差异图只在有差异时写，
正常检查不会产生一堆全白图。

**为什么不选 SSIM**：本仓不允许第三方依赖，自己实现局部 SSIM 的窗口/方差口径会引入
新的“调参正确性”问题；而这三个指标直接对应「多少像素变了、变在多大一块」，更容易
解释和定位。分块上限就是「局部结构」的轻量替代。

---

## 5. 接入 G0 与跳过开关

`_ci/g0.sh` 新增 2c 段（不改其他检查项）：

- 默认执行 `bash _ci/visual-check.sh`；
- `VISUAL_SKIP=1` → 打印「视觉回归：已跳过（VISUAL_SKIP=1）」，G0 记 skip；
- 没有 JDK 17+ / gradlew → 记 skip「未验证，不算通过」；
- 用例超阈值 / 基线缺失 → 记 bad，G0 非零退出。

```bash
# 默认（会跑视觉回归）
ROLE=A7 bash _ci/g0.sh

# 渲染层没改时跳过
VISUAL_SKIP=1 ROLE=A7 bash _ci/g0.sh

# 直接跑
bash _ci/visual-check.sh
```

脚本还会检查基线预算：必须正好 10 张、单张 ≤ 200 KB、合计 ≤ 1.5 MB。

---

## 6. 一次真实回归演示（验收核心）

在 `core/layout/.../LayoutRules.kt` 里把 `staff_to_tab_gap_spaces` 从 `4.0` 临时改成
`3.0`（不动 `rules_version`，只为演示），跑：

```bash
bash _ci/visual-check.sh
```

真实输出（已省略 Gradle 尾部堆栈）：

```text
视觉回归：基线 10 张，合计 135 KB（单张 ≤200 KB）
视觉回归：10 用例，视口 800×1000，字体 Bravura/Helvetica
判据：单通道差 > 16 记为差异；全图差异 ≤ 0.0100%、平均差 ≤ 0.08、16×16 分块差异 ≤ 6%
  ✗ 01-open-string       差异  0.4734%  (3787 px)  平均 0.4374  最大分块  52.3%  字形 32
      全图差异率 0.4734% > 0.0100%  差异图：.../build/visual/diff/01-open-string.diff.png
  ✗ 02-high-position     差异  0.3739%  (2991 px)  平均 0.3462  最大分块  55.9%  字形 25
  ✗ 03-full-barre        差异  0.1543%  (1234 px)  平均 0.1365  最大分块  35.2%  字形 30
      字形分布：barline=1, clef=1, fret_number=6, ledger_line=5, notehead=6, staff_line=5, string_line=6
      结构自检未过：至少应保留 1 个左手圈号
  ✗ 04-partial-barre     差异  0.1745%  (1396 px)  平均 0.1616  最大分块  37.5%  字形 21
  ✗ 05-chord             差异  0.1618%  (1294 px)  平均 0.1474  最大分块  39.8%  字形 25
  ✗ 06-ledger-lines      差异  0.3589%  (2871 px)  平均 0.3308  最大分块  49.6%  字形 29
  ✗ 07-cross-bar-tie     差异  3.0408%  (24326 px)  平均 3.0124  最大分块  72.3%  字形 151
  ✗ 08-slurs             差异  0.4543%  (3634 px)  平均 0.4176  最大分块  52.0%  字形 27
  ✗ 09-repeats           差异  0.8436%  (6749 px)  平均 0.7783  最大分块  48.8%  字形 44
  ✗ 10-performance       差异  1.9169%  (15335 px)  平均 2.7111  最大分块  57.4%  字形 45

视觉回归失败：10/10 用例超出阈值或结构自检未过
差异图目录：build/visual/diff
```

把 `4.0` 改回后重跑：

```text
  ✓ 01-open-string       差异  0.0000%  (0 px)  平均 0.0000  最大分块   0.0%  字形 32
  ...
  ✓ 10-performance       差异  0.0000%  (0 px)  平均 0.0000  最大分块   0.0%  字形 45

视觉回归通过：10/10 用例在阈值内
```

**注意**：3.0 时 `03-full-barre` 连唯一一个左手圈号也被挤掉了，所以除了像素差异，
结构自检也报「至少应保留 1 个左手圈号」。这正好说明两层检查互补：像素比对证明
「图变了」，结构自检证明「变到连最低可读性都不满足了」。

---

## 7. 基线检查记录（必须看，不许糊过去）

十张图逐张放大看过（800×1000 原图 + 内容区裁剪放大）。画得对的部分：谱号/谱线/弦线、
符头高度、加线数量、品位数与两位数宽度、`0`/圈号/pima 的相对位置、反复只印一遍、
演奏模式放大比例。

**必须如实说明的现状**：

1. **纵向避让会丢低优先级标记**（T-0301 设计）。优先级：符头/加线 > 品位数字 >
   左手圈号 > 右手 pima；同列挤不下时低优先级丢弃并记账。实测基线：
   - `03-full-barre`：6 个 `5` 全在，但只剩 **1 个圈号、0 个 pima**；
   - `04-partial-barre`：3 个 `7` 全在，只剩 **2 个圈号、0 个 pima**；
   - `05-chord`：4 个符头/加线全在，只剩 **1 个圈号、0 个 pima**；
   - `07-cross-bar-tie`：32 个音，16 个圈号、31 个 pima（延音终点无 pima）。
   这不是渲染层 bug，是「低优先级让路」的直接后果；但**全横按目前没有横按括号**，
   六根弦的左手信息在图上不完整。以后加括号/改进避让时这些基线会红，应该看图后
   更新，而不是无条件 `VISUAL_UPDATE=1`。
2. **`tie` / `slur` 弧还没画**（`renderer.md` §6.5）。07/08 守的是「延音两端同行、
   各印一次」和「连音目标无右手 pima」；弧实现后基线会变，这是新增能力，不是回归。
3. **单 system 末行不拉满**，所以 800×1000 里内容集中在左上、留白很大。这是
   `positionColumns` 的规则（最后一个 system 允许不两端对齐），不是画错；
   固定视口是为了十张图可比。
4. 6 号用例标题写 C4/A3，图里额外有 G3（两条加线之间），用来覆盖「坐在两线之间」
   这个更容易漏画的情况。

> 结论：基线是「当前产品的真实输出」，不是「理想谱面」。如果理想谱面要求全横按
> 必须显示六个圈号或横按括号，那是排版层的新卡（不是这张卡偷偷改基线能解决的）。

---

## 8. 维护规则

- 改渲染层/`RenderRules`/字体 → 跑 `bash _ci/visual-check.sh`；红了先看 diff 图，
  确认是预期变化还是回归。
- 改 `core/layout/LayoutRules` 任何几何字段 → 必须红（本次演示已证明）；确认新几何
  正确后，人工看图，再 `VISUAL_UPDATE=1 bash _ci/visual-check.sh` 更新基线。
- 新增用例：在 `VisualMain.kt` 的 `cases()` 里加一个 `VisualCase`，生成基线，人工看图；
  同时更新 `core-test/visual/README.md` 的表格。
- 基线改动必须和「为什么变」一起提交；不要只提交 PNG。
- 基线图不允许自动生成后直接提交；`VISUAL_UPDATE=1` 只是工具，不是审批。

---

## 9. 已知边界 / 未做

- 只在 macOS + 本机 Skia/字体上生成与验证；换 OS/字体版本可能产生抗锯齿差异，
  阈值已留余量，但 CI 若跨平台跑建议先用 `VISUAL_SKIP=1` 或另建一套平台基线。
- 不做「墨迹质心/结构相似度」的像素级诊断；当前指标只回答「变了多少、变在哪一块」。
- 不做多页截图；十个用例都保证固定视口下只有一页。以后用例变长需要扩展为
  `case + page` 命名。
- 当时不画 tie/slur 弧（L-D6c 已补，见 `route-arcs.md`）、不画横按括号、不改纵向避让——
  这些是排版/渲染层的活，本卡只钉现状。
- `_ci/` 在 `agents/roster.yaml` 里属于 **A0/A8** 的写权（A0 在列表中更靠前，所以
  `check_boundary.py` 报 A0）；A7 的写权只有 `core-test/`、`docs/handoff/`。本卡按任务书
  新建 `_ci/visual-check.sh` 并在 `_ci/g0.sh` 只加 2c 段。若把 `_ci/` 一起 staged 再以
  `ROLE=A7` 跑 G0，功能检查全绿，但写权边界会判这两个文件越界。处置：A0 先提交 `_ci/`，
  再由 A7 提交 `core-test/visual/` + `docs/handoff/`；或由负责人给本卡例外。
- G0 的「改动规模」按 `main...HEAD` 统计：本卡未提交时是 0 文件/0 行（已通过）。若最终
  一次性提交，源码+文档约 1.2k 行会超过 800 行阈值；需要把 `core-test/visual/` 的基线
  当数据（扩展 `DATA_GLOB`）或拆分提交。这属于 `_ci/` 的改动，不在 A7 写权内。

---

## 10. 复现与排查

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)

# 正常检查（会打印每例差异率、平均差、最大分块差、字形数）
bash _ci/visual-check.sh

# 只看十个用例清单（不渲染）
./gradlew -q -I core-test/visual/visual.init.gradle :ui:preview:visualList

# 重新生成基线（人工看图后）
VISUAL_UPDATE=1 bash _ci/visual-check.sh
```

失败时先看 `build/visual/diff/<case>.diff.png`：

- 红块在六线谱区域 → 多半是 `staff_to_tab_gap_spaces` / `tab_string_spacing_spaces` /
  文字盒高变化；
- 红块在符头/加线 → 查看对应 `LayoutRules` 字段或 `GlyphFactory`；
- 红块在圈号/pima → 看 `VerticalAvoidance` 的优先级/带宽/位移上限；
- 整张尺寸变了 → 用例的 system/page 数变了（`layout.pages.size == 1` 会先报错）。
