# 视觉回归（T-0306）：十个关键用例

这里放的不是「坐标断言」，而是**画出来以后长什么样**。排版/渲染是自研的（ADR-002），
一次阈值改动就可能把某个字形挪 1 px 或画丢；坐标全对、图不对，单元测试拦不住。

- 固定视口：**800 × 1000 逻辑 px，scale = 1.0**，白底；十张图逐像素可比。
- 渲染路径与产品同一条：`ScoreLayoutEngine` → `ScoreRenderer` → `SkiaRenderTarget`，
  字体是随包的 Bravura，规则是默认 `LayoutRules`（10 号用例显式用 `PERFORMANCE`）。
- 输入是**直接构造的 `Score`**，不是 MusicXML：空弦 0 + 左手圈号、19 品两位数、
  六弦同品横按这些输入需要精确控制；MusicXML 还要绕开解析器与预览程序的
  `DemoFingering` 自动指法，不可控。

## 十个用例

| # | 用例 | 场景 | 最怕画错成什么 |
|---|---|---|---|
| 01 | `01-open-string` | 空弦音：品位 `0` + 左手圈号 + 右手 pima | 三条文字通路字号/居中错位，指法不可读 |
| 02 | `02-high-position` | 高把位：两位品位 `19` / `17` | 按 1 字符算宽度，数字偏心/相邻列挤 |
| 03 | `03-full-barre` | 全横按：同一品 5 品、六根弦 | 六根弦同列；L-D8 后同指号只画一个圈号、圈号在 TAB 上方 |
| 04 | `04-partial-barre` | 部分横按：3 根弦同品 7 品 | 部分横按的圈号是否守住 ABOVE_TAB |
| 05 | `05-chord` | 和弦：4 根弦、品位 0/1/0/2 | 符头/加线/数字/圈号/pima 同列，三区互不侵占 |
| 06 | `06-ledger-lines` | 谱表外音：C4 一条、A3 两条加线 | 加线太窄被符头盖住，或宽到相邻列 |
| 07 | `07-cross-bar-tie` | 延音线跨小节：m3 末音 → m4 首音 | 延音链两端被断到两行，时值读成两个音 |
| 08 | `08-slurs` | 连音线：滑音/击弦/勾弦 | 连音目标音画了右手 pima（F-03） |
| 09 | `09-repeats` | 反复：2 小节演奏两遍 | 按遍数印成 4 小节（应只印一遍） |
| 10 | `10-performance` | 演奏模式：线距 2.88 mm，一行放大 | 放大后写死 px 的字号/留白错位 |

## 怎么跑

```bash
bash _ci/visual-check.sh                  # 正常检查；超阈值非零退出
VISUAL_SKIP=1 bash _ci/visual-check.sh    # 跳过（渲染没改时）
VISUAL_UPDATE=1 bash _ci/visual-check.sh  # 重新生成基线（先看图，再提交！）
```

直接跑 Gradle 任务（不经过 `_ci` 脚本）：

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew -I core-test/visual/visual.init.gradle :ui:preview:visualCheck
./gradlew -I core-test/visual/visual.init.gradle :ui:preview:visualBaseline
```

产物：

- 当前图：`build/visual/actual/<case>.png`
- 差异图：`build/visual/diff/<case>.diff.png`（基线墨迹浅灰、差异像素红色）
- 基线：`core-test/visual/baseline/<case>.png` + `manifest.txt`

## 比对指标与容差

`VisualMain.kt` 用 `javax.imageio.ImageIO` 自己逐像素比，不引第三方依赖。

| 指标 | 阈值 | 为什么 |
|---|---|---|
| 单像素「不同」 | 单通道差 > 16/255 | 吸收极小浮点/抗锯齿抖动，不把噪声当回归 |
| 全图差异率 | ≤ **0.01%**（800×1000 = 80 px） | 一个符头 1 px 位移约 100+ 差异像素，会红；纯 0 太脆 |
| 全图平均差 | ≤ **0.08**（0..255） | 80 个全黑差异像素摊到 80 万像素约 0.026，留 3 倍余量 |
| 16×16 分块最大差异率 | ≤ **6%**（约 15 px） | 抓「局部小字形挪 1 px」：全图差异可能只有 0.006%，但那一块很显眼 |

选这三条而不是单一「差异率 < 1%」：1% 允许 8000 个像素漂移，符头/加线/圈号都能整体
挪一位还绿；单看全图又会稀释一个小字形的局部错位，所以加一条分块上限。

尺寸不一致、基线缺失直接判失败。**基线不是自动更新的**：`VISUAL_UPDATE=1` 只应由人工
看过十张图后执行。

## 基线检查记录（2026-12-14，L-D8 之前的旧基线）

> 2026-12-16 的 L-D8 批次已重出并逐张检查十张基线（见下一节）；本节保留为旧行为记录。

十张图逐张看过。以下几点必须说清楚，避免以后把「现状」误当成「正确」：

1. **03/04/05/06/07 有标记被纵向避让丢弃**。`VerticalAvoidance` 的优先级是
   符头/加线 > 品位数字 > 左手圈号 > 右手 pima；同列挤不下时低优先级按设计丢弃。
   实测：`03-full-barre` 六个 `5` 全在，但只剩 **1 个圈号、0 个 pima**；
   `05-chord` 只剩 **1 个圈号、0 个 pima**。这是 T-0301 的已知行为，不是渲染层 bug，
   但**全横按目前没有横按括号**，六根弦的左手信息在图上是不完整的。
   如果以后加横按括号/改进避让，这几张基线会红——那是预期的，应该看图后更新。
2. **07 延音线、08 连音线没有画弧**。排版/渲染目前不产出 `tie` / `slur` 字形
   （`docs/handoff/renderer.md` §6.5）。07 守的是「延音链两端必须同行、各印一次」，
   08 守的是「连音目标音不画右手 pima」。弧实现后基线会变，属于新增能力，不是回归。
3. **单 system 的末行不拉满**，所以 800×1000 页面里内容集中在左上，留白很大。
   这是排版规则（最后一个 system 允许不两端对齐），不是画错；固定视口是为了十张可比。
4. `06-ledger-lines` 的第三条 G3 是额外的「两条加线、坐在两线之间」样本；标题只写了
   C4/A3，但图里三条音都能看到加线。

## 基线检查记录（2026-12-16，L-D8 纵向三区）

十张图按 L-D8 重新生成并逐张看过（`VISUAL_UPDATE=1 bash _ci/visual-check.sh`），再跑一次
普通 `visual-check.sh` 得到 10/10 全 0 px。新基线的关键变化：

1. **左手圈号统一在六线谱上方（ABOVE_TAB）、右手 pima 统一在六线谱下方（BELOW_TAB）**
   （路线 §7.4，`VerticalZones.kt`）。不再按「哪根弦就近」放置；同一列里同一个指号只画
   一次（横按语义），不同指号依次向上叠。`03-full-barre`、`04-partial-barre` 六个/三个
   音都写指 1，所以各只剩 **1 个圈号**；`05-chord` 的指 1、2 不同，是 **2 个圈号**。
2. **低音区 + 圈号的行自动加高 staff↔tab gap**（`VerticalSpacing`，路线 §7.4 的
   「拉开两谱表之间的距离」）。`06-ledger-lines` 的 A3/G3 低音区把圈号顶上去，基线里
   这一行的 gap 明显比旧版高；分页按每行实际高度顺序装填，不再假设统一 system_pitch。
3. **BELOW_TAB 仍只放得下一行 pima**：`system_padding_bottom_spaces` 默认 2 space，
   路线 §7.4 给的 BELOW_TAB 区高是 1.0 倍字号；多出来的 pima 按区容量丢弃并记账。
   所以 `03/04/05` 各只剩 1 个 pima，`01/02/06` 等单行 pima 的用例不受影响。
   这是初始工程值，后续若要显示全部 pima 需要加大下留白/动态下间距。
4. 其余不变：`07` 不画延音弧、`08` 不画连音弧、单 system 末行不拉满、`09` 反复只印
   一遍；`10` 是 2.88 mm 演奏模式放大。

## 目录

```
core-test/visual/
  README.md                本文件
  visual.init.gradle       把 src 挂进 :ui:preview 的 init script（不改 build.gradle.kts）
  src/com/guitarscore/visual/VisualMain.kt
                           十个用例 + 渲染 + 像素比对 + diff 图
  baseline/                十张 800×1000 基线 + manifest.txt
```
