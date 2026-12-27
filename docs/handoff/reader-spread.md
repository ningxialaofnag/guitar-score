# 看谱双页（左右对开）与长曲求解预算（T-0303）

> 2026-12-15 第 2 批（T-0303 客户端外壳）：产品 A 级「双页」落地到看谱屏；顺带修了长曲
> （≥32 小节）打开时因求解预算 400 ms 被整曲拒收的问题（ADR-029）。

## 1. 双页要做什么

产品「看谱 A 级」列的是「矢量缩放、**双页**、翻页踏板、常亮防误触、批注、光标跟随」。
看谱屏此前只有竖屏单页，`.kt` 里没有双页的任何代码；`core/layout` 虽有 `LayoutMode.SPREAD`
的几何与分页（`LayoutModel.kt` 的 `PageGeometry`），但 UI 从未用过。本批按**低耦合的
第一版**做：

- 竖屏默认单页（产品默认），**横屏自动双页**；工具栏「双页」按钮可显式切换，整个会话保持；
- 指法编辑与实时校准有右侧栏，谱面区强制单页（双页按钮置灰），退出后回到双页；
- 页对成对：(0,1)、(2,3)…（0 起页号），「上一屏/下一屏」一次跨两页；最后一屏只剩一页时
  右页留白（不把最后一页放大成整宽）；
- 播放/自动翻页时：光标落在右页仍停在当前对开，落进下一对才翻屏；
- 批注「撤销」「清除本页」按**当前可见页**算：双页时撤销的是最近画的那一笔（左右页都算），
  不再只认左页。

### 代码落点

| 位置 | 内容 |
|---|---|
| `ios/app/.../ReaderSpread.kt`（新） | 纯函数：`pairStart` / `visiblePages` / `alignToVisible` / `previousStart` / `nextStart` / `pageLabel` |
| `ios/app/.../annotation/AnnotationModel.kt` | `AnnotationEditing.undoOnPages` / `clearPages`（可见页集合） |
| `ios/app/.../App.kt` | `ReaderScreen`：`spreadOverride`（null=跟随方向）、`isLandscape`（根容器 `onSizeChanged`）、工具栏「双页」、页面对开 `Row`、`PagerBar` 文案与翻屏、播放帧循环按对开对齐页号、`LaunchedEffect(spreadActive)` 归一页号 |
| `ios/app/.../App.kt` | 调试参数：`--spread` 强制双页、`--single-page` 强制单页、`--page <0起页号>` 直接停在某页 |
| `ios/app/.../ScoreDocument.kt` | 长曲求解预算：`solveBudgetMs` = 预演排版页数 × 400 ms（见 §2） |
| `ios/app/src/iosMain/.../MainViewController.kt` | 三个调试参数接线 |

### 为什么不直接用 `LayoutMode.SPREAD` 重排

`core/layout` 的 SPREAD 模式以「半宽页」重新断行，是更正统的做法，但它要按实际屏幕尺寸
重跑 `ScoreLayoutEngine`；而外壳现在把所有派生数据（`layout`/`performance`/光标表/批注锚点）
都挂在固定的 1032×1376 排版上，按屏重排要把装载、编辑重建、演奏模式、批注锚定全部改成
可重排（还要把 `PageGeometry` 的每页宽高暴露给渲染层——`PageLayout` 不带页宽）。这是一次
更大的重构，列为后续。当前双页 = 既有的 1032×1376 整页按半宽缩放显示：iPad 13" 横屏时每页
约 0.64 倍，线距约 0.96 mm（竖屏单页仍是 1.50 mm），放大档可补。第一版先保证「页对、翻屏、
批注、光标、最后一页留白」这些交互正确。

## 2. 长曲求解预算（ADR-029）

做双页验证时用了「16 小节 Sor Op.60 No.1 ×2/×3/×4/×8」复制成的长曲当样本，结果
**32 小节以上直接打不开**：`加载失败：solve exceeded its hard budget of 400ms (elapsed 401ms)`。

- 契约 `SolveOptions.time_budget_ms` 的注释是「**单页**硬预算，超时抛
  `BudgetExceededException`」，默认 400 ms；外壳（及 `tools/score-lint` 默认）是**整曲一次
  `solve`**，长曲必然撞预算。
- JVM `bench --budget-ms 60000` 实测（同一台 Mac，预热后）：16 小节 13.17 ms、32 小节
  30.83 ms、48 小节 36.15 ms、64 小节 51.37 ms、128 小节 120.11 ms，硬违反 0。也就是说
  JVM 上 128 小节都远低于 400 ms，问题不是算法慢，而是**预算口径**（整曲 vs 单页）。
- 修改前 release 模拟器：32 小节（2×）400 ms 超时；修改后：64 小节（4×）预演 2 页 → 800 ms
  预算、通过；128 小节（8×）预演 3 页 → 1200 ms 预算、通过。
- 做法（`ScoreDocumentBuilder.solveBudgetMs`）：先用**不含指法的空 `FingeringResult`**
  跑一次排版数出页数，再 `time_budget_ms = 400 × 页数`，仍整曲一次求解——不切断跨页把位
  连续性（分页独立求解会改变整曲结果，且要合并候选，本批不做）。预演页数与最终排版一致
  （64 小节→2 页、128 小节→3 页，实机截图证实）。
- 单页曲目预算不变（400 ms），T-0203 的 ≤400 ms 口径不受影响。
- `tools/score-lint` 的 `bench` 一直有 `--budget-ms` 可调，默认仍是 400；其余子命令对长曲的
  预算问题**未改**，记为后续（要同样按页数放大或按页切分）。

### 调试构建的注意

Kotlin/Native **debug** 构建上求解比 Release 慢一个数量级以上：修改前 debug 模拟器 32 小节
（仅 1 页）400 ms 超时；修改后 debug 64 小节（2 页、800 ms 预算）仍 801 ms 超时。所以
debug 包打开长曲会失败，**这不是产品构建的表现**；模拟器验证请用 `MODE=release bash
ios/build_app.sh` 出的包（本批截图全部是 release 模拟器）。后续可把 `BudgetExceededException`
翻成更友好的中文提示（现在直接显示异常英文）。

## 3. 测试

- 新增 `ReaderSpreadTest`（`ios/app/src/commonTest/.../ReaderSpreadTest.kt`）9 个用例 →
  加 `--page` 解析后 10 个：对开页号取整、最后一页单页、单页/双页翻屏边界、光标右页不换屏、
  页码文案（`第 1–2 / 5 页`、`第 5 / 5 页`）、`--spread`/`--single-page` 优先级、`--page`
  解析、可见页集合上的撤销/清除（跨页最近一笔、空集合幂等）。
- `:ios:app:jvmTest`：108 → **118** 通过（ReaderSpreadTest 10 个；原有 AnnotationTest 仍绿）。
- `:android:androidApp:assembleDebug` 通过（共享 commonMain）。
- `ROLE=A4 bash _ci/g0.sh` 通过。

## 4. 模拟器实测（release，iPad Pro 13-inch (M5) 模拟器，iOS 26.5，竖屏 2064×2752）

测试曲：`core-test/golden/scores/sor-op60-no1-c-major.musicxml` 的 4×/8× 复制（改标题、重编号
小节、内容哈希入库为 `mx-99b4ecf4…` / `mx-983f4642…`），只用于本机验证，未进仓库。

| 场景 | 命令 | 结果 |
|---|---|---|
| 64 小节 2 页双页 | `--open mx-99b4… --spread` | 「第 1–2 / 2 页 · 8 行 · 64 小节」；左页 7 行 + 右页 1 行；「上一屏/下一屏」置灰；两页并排 |
| 128 小节 3 页双页 | `--open mx-983f… --spread` | 「第 1–2 / 3 页 · 16 行 · 128 小节」；左页 7 行 + 右页 7 行；「下一屏」可点 |
| 最后一屏单页 | `--spread --page 2` | 「第 3 / 3 页」；只有左页（2 行），右页留白；「上一屏」可点、「下一屏」置灰 |
| 单页模式 | `--single-page --page 1` | 「第 2 / 3 页」；整页宽；「上一页/下一页」按 1 页翻 |
| 竖屏默认 | 不给 `--spread` | 「第 1 / 2 页」单页（自动跟随方向） |

截图（`docs/handoff/assets/`）：

- `ios-reader-spread-64m-2026-12-15.png`（64 小节，2 页，1–2/2）
- `ios-reader-spread-pages1-2-2026-12-15.png`（128 小节，3 页，1–2/3）
- `ios-reader-spread-last-page-2026-12-15.png`（第 3/3 页，右页留白）
- `ios-reader-single-page-2026-12-15.png`（单页第 2/3 页）

**未验证**：横屏自动双页的实测截图（本机环境没有 Simulator.app 窗口，`osascript` 旋转不可用，
`xcrun simctl` 不支持旋转；方向判断是根容器 `onSizeChanged` 的 `width > height`，渲染路径与
`--spread` 相同）；双页下批注逐笔 UI 操作（纯逻辑测试已覆盖撤销/清除）；双页播放/校准的
自动翻屏未实拍（单元测试覆盖 `alignToVisible`）；安卓端未在模拟器上再走一遍（只编译通过）。

## 5. 与规格/契约的关系

- 产品 A 级「双页」：**交互已可用**，但双页用的是「整页缩放并排」而非按屏重排（§1 末）；
  真正的 `LayoutMode.SPREAD` 重排与安卓/鸿蒙端验证列后续。
- 契约 `SolveOptions.time_budget_ms` 语义是单页硬预算；外壳按「页数 × 400 ms」整曲求解
  是对该口径的装配层适配，不改契约；已记 ADR-029。
- 无新依赖、无契约改动、无新平台 API。
