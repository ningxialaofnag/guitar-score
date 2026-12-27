# 校验问题的小节号统一为 1 起

2026-12-16 · T-0507（校对页可读性）

## 问题

Android 模拟器实测时发现同一张校对页出现两种小节号：

- 页面上方「拍号（第 2 小节生效）」和问题卡片位置行「小节 2 · 无定位」都按 1 起始；
- 但 `ScoreValidator` 的 `message` 仍是「小节 1 长度 1920 tick…」，用的是 0 起始的
  `measure_index`。

`score-lint check` 的问题表「小节」列也直接打印 `measure_index`（0 起始）。校对页上同一张卡片
因此同时出现「小节 1」和「小节 2」，用户会误以为改错了小节。

## 规则

- `Issue.measure_index` 仍是 0 起始结构下标，用于排序与定位；**没有改契约、schema 或
  `Issue` 字段**。
- `ScoreValidator` 面向人的消息统一改为 1 起始：
  - 「小节 N」「第 N 小节」中的 N 都加 1；
  - 消息里明确写出的 `measure_index=...` 仍保留 0 起始原值；
  - 覆盖小节结构/事件外层小节、内容越界、非法拍号、拍号长度、反复区间、二房区间、跳转目标、
    Fine/Coda/To Coda、调号越界/重复/无序、同弦不同品冲突。
- `score-lint check` 问题表「小节」列显示 `measure_index + 1`，无小节号仍显示 `-`；问题仍按
  `measure_index` 升序。
- 音符 ID（如 `n1-1-1`）保持原格式不变。

## 验证

- 新增/加强 `ScoreValidatorTest`：
  - `measure_index=0` → 「小节 1 长度 2400 tick…」，`measure_index=1` → 「小节 2 长度 2400 tick…」；
  - 反复「1–10 超出小节范围 1..4」、反复起点「4 在终点 2 之后」；
  - D.C./D.S. 的目标「100 不存在」；
  - 上述用例同时断言 `Issue.measure_index` 仍是 0/1/2。
- `:core:semantic:jvmTest` 84 用例、`:ios:app:jvmTest` 192 用例、`:tools:score-lint:test` 13 用例
  全绿；全仓 `./gradlew jvmTest` **1484** 全绿（0 失败）；`:ios:app:compileKotlinIosArm64`、
  `:android:androidApp:assembleDebug` 通过（2026-12-16）。
- Android Pixel Tablet API 36 模拟器重装修复后的 debug 包：用 `n24-p01.png` 识别，选第 2 小节
  音符 `n1-1-1` 后点 `9/8`，上方显示「第 2 小节生效」，问题卡片显示「小节 2 长度 1920 tick，
  与拍号 9/8 要求的 2160 tick 不符」和「小节 2 · 无定位」，15 条 `MEASURE_DURATION_MISMATCH`，
  保存按钮「保存到曲库（待处理 15）」禁用；点撤销恢复 4/4、0 错。截图
  `docs/handoff/assets/android-omr-issue-measure-2026-12-16.png`。
- 修复前 `omr-key-test.png` 上观测到的「页面第 2 小节 / 问题卡片小节 1」不一致已由本次修复；
  修复前截图 `docs/handoff/assets/android-omr-time-signature-2026-12-16.png` 保留作问题证据，
  修复后截图是 `docs/handoff/assets/android-omr-issue-measure-2026-12-16.png`。
- G0：语义提交以 A2、score-lint 提交以 A8、文档/状态提交以 A0 通过（`VISUAL_SKIP=1`，仅文档改动）。

## 限制

- 只统一了 `ScoreValidator` 的消息（校对页与 `score-lint check` 读取的那组）。指法验证器、
  OMR 语料报告等其他诊断仍可能使用 0 起始的结构下标。
- 音符 ID 里的段号/小节段仍是 0 起始的内部编号，不与本次界面文案统一。
- 历史交接文档（如 `omr-proofreading-edits.md`、`omr-time-signature.md` 的修复前记录）中的
  「小节 0」是当时的实际输出；已在相应位置注明。

## 文件

- `core/semantic/src/commonMain/kotlin/com/guitarscore/core/semantic/ScoreValidator.kt`
- `core/semantic/src/commonTest/kotlin/com/guitarscore/core/semantic/ScoreValidatorTest.kt`
- `tools/score-lint/src/main/kotlin/com/guitarscore/tools/scorelint/CheckCommand.kt`
- 代码提交 `769915f`（A2）、`8423525`（A8）
- `docs/handoff/assets/android-omr-issue-measure-2026-12-16.png`
