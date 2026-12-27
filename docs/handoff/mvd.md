> **范围更新（2026-12-14，ADR-012）**：识别范围只有五线谱，TAB 系统只涂白跳过、不识别不采用；T-0507B 已删除。下文有关「TAB 走独立管线」的描述为历史记录。

# MVD 集成与性能打表（T-0404）

> 角色 A8（集成与发布）。落盘时间：2026-12-14。
> 本报告只写**实际跑过**的数字；未测、未达标、口径不一致的都单列，不粉饰。
> 目标机（iPad 真机 / 中端安卓平板）没有，所有耗时都是本机 macOS arm64 + JDK 21 或
> iPad Pro 13-inch (M5) 模拟器（iOS 26.5）的数字。

## 0. 一句话结论

MVD 包**打出来了**：模拟器 release `.app` + zip + manifest，含曲库、MusicXML 导入、
整页看谱、**指法编辑与锁定**、播放/光标、演奏模式、手写批注，安装启动与各模式截图都过。

但**不能宣称「第 14 章性能全部达标」**。23 项预算里：

- 本机达标 **6 项**（N-07/08/09/10/12/19）；
- 部分达标 **5 项**（N-13/18/21/28/29，缺横屏双页、真机、峰值或专家复核）；
- 未达标 **2 项**（N-11 品位数字 16 磅、N-20 前三覆盖 78% < 80%）；
- 未测/未开工 **10 项**（N-14…N-17 实时链路，N-22…N-27 用户研究/识别/校准）。

另外，`T-0305` 的指法编辑之前只落在 `:ui:preview`，iPad 外壳里没有入口；这次由 A4
补齐并合入（commit `f47c815`），MVD 包才真正有「制谱/编辑」这一块。这是 T-0404 集成
时发现的缺口，不是新增需求。

## 1. MVD 包

### 1.1 产物与复现

```bash
# 干净树（MVD 包必须能追到某个提交）
bash _ci/mvd_package.sh
```

脚本做的事：`MODE=release bash ios/build_app.sh` → 校验 `.app` 内容 → 打包 zip →
算 sha256 → 写 manifest。产物在 `dist/mvd/`（`.gitignore` 已忽略，不入库）。

| 项 | 值 |
|---|---|
| 应用 | `ios/build/GuitarScore-release.app`（35,160,826 B / 9 个文件） |
| 压缩包 | `dist/mvd/GuitarScore-0.1.0-mvd-179bd5a.zip`（**11,391,345 B ≈ 11.4 MB**） |
| sha256 | `2544b61a4fcfc223b99c78bb8625af8441b46a0f3cdd2747cb3244b3c46af77a` |
| manifest | `dist/mvd/manifest.json`（提交、体积、sha256、曲目、功能、限制） |
| 平台 | `ios-simulator-arm64 (iPad)`，release，`com.guitarscore.app` 0.1.0 |
| 预算检查 | 安装包 ≤120 MB ✅；单曲 ≤2 MB ✅；超预算脚本直接失败 |

安装与启动（需要一台已 booted 的 iPad 模拟器）：

```bash
xcrun simctl install booted ios/build/GuitarScore-release.app
xcrun simctl launch booted com.guitarscore.app --open sor-op60-no1-c-major
# 直达各功能的调试参数（无头模拟器验收用）：
#   --autoplay                播放 + 光标
#   --performance             演奏模式（--performance-locked 启动即锁定）
#   --annotation --annotation-demo   批注模式 + 演示笔画
#   --edit / --edit-demo      指法编辑 / 编辑演示（C3: 5弦3品⓷ → 6弦8品⓵）
```

### 1.2 MVD 功能矩阵

| 能力 | 状态 | 证据 |
|---|---|---|
| 曲库与内置五首 | ✅ | `ios-library.png`；release 包启动截图 `mvd-release-reader.png` |
| 用户 MusicXML 导入/删除 | ✅ | `UserLibraryTest`；`ios-library-user-import.png` |
| 整页看谱 | ✅ | `mvd-release-reader.png`；`AppShellTest` 五首均能装出非空排版 |
| 指法编辑与锁定 | ✅（本次接入） | `mvd-edit-demo.png`：64 个音，C3 改成 `6弦8品⓵`，提示「已改指法（邻音重算=true）」；`EditIntegrationTest` 6 条 |
| 播放与光标 | ✅（模拟器） | `ios-playback-cursor.png`；`PlaybackPlanTest` / `PlaybackAudioSynthTest` |
| 演奏模式 | ✅（模拟器） | `ios-performance-mode.png`；线距 2.88 mm、自动推进 |
| 手写批注 | ✅（模拟器） | `ios-annotation-demo.png`；锚点 + `MSA1` 持久化 |

![MVD release 包：整页看谱](assets/mvd-release-reader.png)
*release 包 `--open sor-op60-no1-c-major`：第 1/1 页、2 行、16 小节，底部播放控制*

![MVD release 包：指法编辑](assets/mvd-edit-demo.png)
*`--edit-demo`：右侧 64 个可编辑音，C3 已从 5弦3品⓷ 改为 6弦8品⓵ 并锁定；
绿色提示写明邻音重算发生过，页面已按新指法重排*

### 1.3 MVD 门（阶段 3 出口）材料

| 判据 | 现状 | 证据 / 缺口 |
|---|---|---|
| 含反复曲目播放顺序正确 | 🟡 计划层断言通过 | `PlaybackPlanTest` 的反复多遍独立 onset/起点用例；**没有真机听感/录屏** |
| 光标与音频时钟误差 ≤16 ms | 🟡 结构 + 模拟通过 | 光标在 draw 时直接读音频时钟；600×60 次 16.67 ms 回调模拟 10 分钟无漂移；**真机端到端未用仪器测** |
| 踏板按键生效 | 🟡 映射单测通过 | `PerformanceControlsTest`（PageDown/↑/→/空格/回车…）；**没有真实蓝牙/USB 踏板** |
| 批注延迟 ≤50 ms | 🟡 计算路径通过 | jvm 管线 0.0036 ms/点、覆盖层 1.3 ms/帧；**不含触摸采样与上屏，真实 Apple Pencil 未测** |

这四条都属于「不宣称未验证的东西」：结构上成立、模拟器里可见，但真机仪器数据缺失。

## 2. 性能打表（N-07…N-29）

口径：本机 macOS arm64 / JDK 21；渲染与交互数字来自 iPad Pro 13-inch (M5) 模拟器；
「目标机待复核」对所有耗时项都成立。可复跑：`python3 _ci/perf_table.py`
（结果同时写 `build/reports/perf-table.md`）。

| 编号 | 指标 | 预算 / 门槛 | 本机实测 | 状态 | 证据与说明 |
|---|---|---|---|---|---|
| N-07 | 单页指法求解（束宽 64） | ≤400 ms | 98 ms 中位（带锁 182 ms） | ✅ | 352 事件 / 528 音；`BeamFingeringPerformanceTest` |
| N-08 | 整曲求解（200 小节） | ≤8 s | 337.9 ms（解析 10.5 + 展开 0.6） | ✅ | `score-lint bench`；200 小节 = 16 小节重复拼接样本（只测耗时，不进黄金集） |
| N-09 | 单音修改局部重算 | ≤120 ms | 12 ms 中位 | ✅ | 352 事件整页，窗口 5 小节 |
| N-10 | 五线/六线同事件 x 差 | <0.5 px | 0.0 px（断言） | ✅ | `LayoutEventXTest` |
| N-11 | 品位数字最小字号 | ≥16 磅（竖屏） | 文字盒高 10.14 pt（墨迹约 1.92 mm） | ❌ | 见 §3.1：口径不一致，且没有字号断言；按 16 磅字面值未达标 |
| N-12 | 演奏模式谱线间距 | ≥2.5 mm | 2.88 mm（断言） | ✅ | `PerformanceLayoutTest` / `PerformanceViewportTest` |
| N-13 | 整页模式线距 | 竖屏 1.50 mm / 横屏双页 1.08 mm | 竖屏 1.50 mm；横屏双页未实现 | 🟡 | 线距断言通过；外壳没有横屏双页 |
| N-14 | 实时链路（采集/起音/音高/光标/对错） | 20/60/120/150/250 ms | — | ⬜ | 阶段 4（W5）未开工 |
| N-15 | 逐音报告生成 | ≤2 s | — | ⬜ | 阶段 4 未开工 |
| N-16 | 单次增量对齐 | ≤8 ms | — | ⬜ | 阶段 4 未开工 |
| N-17 | 连续跟随 10 分钟脱轨 | 0 | — | ⬜ | 阶段 4 未开工 |
| N-18 | 播放光标与音频时钟 | ≤16 ms | 结构 + 模拟通过；真机未测 | 🟡 | 见 §1.3；没有真机仪器 |
| N-19 | 指法硬约束违反数 | = 0 | 0（369 音，独立复检） | ✅ | `GoldenSetReportTest` |
| N-20 | 前三候选覆盖率 | ≥80%（内测）/≥85%（正式） | **96.7%**（357/369），逐曲 0/5 | ✅ | 2026-12-16 握把状态手型模型后达标（原 78%）；剩余 12 音见 route-metrics.md §7.4 |
| N-21 | 与专家首选一致率 | ≥60%（首版）/≥65% | 72.0%（266/369，对黄金集标注） | 🟡 | 黄金集五首全部 `pending_expert_review`，不能对外称「与专家一致率」 |
| N-22 | 人工修改率 | 正式版 <25% | — | ⬜ | 需要用户试用，当前没有数据 |
| N-23 | 识别音符级准确率 | 公测 ≥88% / 正式 ≥92% | — | ⬜ | T-0008 只验证「能出 MusicXML」，没做 20 页准确率；且 125 s/页、权重非商用 |
| N-24 | 单页人工修正耗时 | ≤6 / ≤3 分钟 | — | ⬜ | 依赖识别通道与用户研究 |
| N-25 | 校准检出率 | ≥75% / ≥80% | — | ⬜ | 阶段 4 未开工 |
| N-26 | 校准误报率 | ≤20% / ≤15% | — | ⬜ | 阶段 4 未开工 |
| N-27 | 置信度门限 | 0.85 / 0.6 | — | ⬜ | 求解器不产出逐音置信度；识别通道才有 |
| N-28 | 启动/翻页/缩放重排 | 1.5 s / 1.2 s / ≥50 fps / ≤200 ms | 缩放重排 2.39–3.21 ms；滚动 59.7 fps（spike） | 🟡 | 重排达标；翻页 fps 来自渲染 spike 不是应用内测量；冷启动与打开四页没有首屏打点 |
| N-29 | 内存/包体/单曲 | ≤400 MB / ≤120 MB / ≤2 MB | 包 35.2 MB；单曲最大 22.2 KB；模拟器常驻 143–192 MB | 🟡 | 包体/单曲达标；常驻只是 idle RSS，长谱+播放+录音峰值未测，真机未测 |

**计数**：✅ 6 · 🟡 5 · ❌ 2 · ⬜ 10 = 23 项。

### 2.1 已达标项的复跑方式

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
python3 _ci/perf_table.py          # N-07/08/09/10/12/13/18/19/20/21/28/29 的本机数字
./gradlew --offline :core:fingering:jvmTest --tests '*BeamFingeringPerformanceTest*'
./gradlew --offline :core:layout:jvmTest --tests '*LayoutPerformanceTest*'
./gradlew --offline :ios:app:jvmTest
```

`_ci/perf_table.py` 解析不到的数字标「未测」，不会用旧报告或估计值补位；
有性能项超预算时脚本退出码 1（供 CI 报警，不改变现有 G0 门）。

## 3. 未达标与口径问题（必须由人裁决）

### 3.1 N-11「品位数字 ≥16 磅」与实现相差约 1.6–3 倍

- 布局规则：`text_font_height_spaces = 1.30`，1 space = 1.50 mm 线距 = 7.8 layout px；
  iPad 上 1 layout px = 1 pt，所以文字盒高 **10.14 pt**，墨迹高约 1.92 mm。
- 「16 磅」若按 iOS point 算是 16 pt（差 1.6 倍）；按印刷 point 算，1.92 mm ≈ 5.5 pt（差约 3 倍）。
  无论哪种口径，都**没有达到 16 磅**。
- 现有视觉回归十张图只证明「与基线一致、不重叠」，**没有字号断言**；`T-0306` 也没有
  覆盖这个指标。这是阶段 2 遗留、T-0404 打表才暴露出来的问题。
- 处置建议：A0 先裁决「磅」的口径（16 磅相对 1.5 mm 线距接近整个谱表高度，怀疑是
  16 px 或纸面字号）；若确为 16 磅，需 A3 重排版面并重出视觉基线，不能只改断言。

### 3.2 N-20 前三候选 96.7%（原记录 78.0%，已被 2026-12-16 握把模型更新）

- **更新（2026-12-16）**：已落「握把（grip）状态手型模型」（`GripShapeBuilder` +
  `CLASSIC_POSITIONS` 的握把未命中数），黄金集五首前三（音）96.7%、十段集 95.1%，
  N-20 门槛（逐音 ≥85%）达标；剩余 12 音见 route-metrics.md §7.4（跨指形状 3、高把位
  握把窗口 4、标注口径差异 5）。下面是 2026-12-14 的原始记录，保留作历史。
- （原始记录）黄金集 369 个音，前三候选逐音覆盖 288/369 = 78%；门槛是内测 80%、正式 85%。
- 弦品一致 99.7%，差的主要是「手指号」；根因是模型表示不出「不发声音的手指仍按在
  弦上」的握把状态。现有 42 张卡里没有扩手型模型的卡，需要 A0 决定补卡还是接受门槛调整。
- 这条在 T-0203 交接里已记录，T-0404 只是用统一口径再确认：**未达标，不是新问题**。

### 3.3 其他真机/后续阶段缺口

- 所有耗时都是本机数字；目标机（iPad 真机、中端安卓平板）没有复核。
- MVD 包是模拟器包，真机安装需要签名（T-0603）；安卓/鸿蒙外壳未接（T-0601）。
- 指法编辑是当前会话内存状态，未落盘；没有撤销栈、不能直接点谱面选音（T-0305 已知限制）。
- 真实 Apple Pencil、蓝牙踏板、音频输出到上屏的端到端延迟都没有仪器数据。
- 识别通道（N-23/N-24）与实时校准（N-25/N-26）未开工，不能按「第 14 章全部达标」对外。

## 4. 本次集成验证

```bash
# A4 的编辑集成（f47c815）：59 个 app 测试
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew --offline :ios:app:jvmTest

# 模拟器实测（release 包）
xcrun simctl install booted ios/build/GuitarScore-release.app
xcrun simctl launch booted com.guitarscore.app --open sor-op60-no1-c-major --edit-demo
xcrun simctl io booted screenshot /tmp/mvd-edit-demo.png

# 打表 + 打包
python3 _ci/perf_table.py
bash _ci/mvd_package.sh
```

- `:ios:app:jvmTest`：**59 tests / 0 failures**（新增 `EditIntegrationTest` 6 条）。
- 全量 JVM 测试（各模块 `jvmTest --rerun-tasks`）：**631 tests / 0 failures / 0 skipped**
  （fingering 207、semantic 83、ui 77、musicxml 60、layout 64、righthand 39、theory 32、model 10、app 59）。
- 编辑演示：64 个音可编辑，C3 `5弦3品⓷ → 6弦8品⓵`，邻音重算 true，整段重排后
  修改值保持；页面新品位/手指已更新（截图 `assets/mvd-edit-demo.png`）。
- 包体：release `.app` 35.2 MB，zip 11.4 MB，均低于 120 MB；五首单曲 15–22 KB。
- 本次包由干净树 `179bd5a` 打出；详细 manifest 见 `dist/mvd/manifest.json`（构建机本地，不入库）。

## 5. 文件与探针

- `_ci/mvd_package.sh`：MVD 包（release 模拟器包 + zip + sha256 + manifest + N-29 检查）。
- `_ci/perf_table.py`：性能打表（跑测试、生成 200 小节基准、解析实测、写 Markdown）。
- `docs/handoff/mvd.md`：本报告。
- `docs/handoff/assets/mvd-release-reader.png`、`assets/mvd-edit-demo.png`：本次 release 包截图。
- 相关既有交接：`fingering-edit.md`（T-0305）、`playback.md`（T-0401）、
  `performance-shell.md`（T-0402）、`annotation.md`（T-0403）、`render-spike.md`（T-0005）。
