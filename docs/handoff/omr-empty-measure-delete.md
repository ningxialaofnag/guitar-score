# 校对页删除空小节（T-0507）

2026-12-16。上一批加入按小节选择后，空小节可以定位、改调号/拍号、加首音，但还不能
直接删除。本批在右栏「空小节」区补上删除入口，把这条缺口补平。

## 这次做了什么

- 「空小节 N 个」下面每个空小节卡片现在分两行：
  - 第一行仍是 `第 N 小节 · 显示号 X · 长度 T tick`；
  - 第二行是 `加第一个音` 和 `删除空小节`。
- 点 `删除空小节` 后，同一张卡内出现红色提示「将删除该空小节，可在右栏撤销」以及
  `确认删除` / `取消` 两个按钮；点 `确认删除` 才真正调用既有的
  `ProofreadingEdits.deleteMeasure`。
- 至少保留一个小节：整谱只有 1 个小节时 `删除空小节` 置灰，并显示「至少保留一个小节」。
- 删除后如果当前定位的正是这个小节：
  - 它不是最后一小节 → 定位到原来紧随其后的那一小节；
  - 它是最后一小节 → 定位到前一小节；
  - 位置按原索引直接落到新乐谱上，不额外替用户选中一个音。
- 如果当前定位的小节在删除的空小节之后，导航位置随前移一格；在当前之前则不动。
  已经选中某个音时，显示的小节仍由该事件的 `measure_index` 决定，不受导航位置影响。
- 这些「当前定位」只存在页面内；确认状态随每次乐谱变化重置，删除动作本身进入既有的
  撤销/重做栈。

## 数据规则

没有新增数据修改函数，直接复用整小节删除：

- 小节数组移除目标小节，剩余 `measure_index` 从 0 重编，印刷 `number` 保留；
- 剩余事件 `note_id` 不变、`measure_index` 修正，`start_tick` 重算；
- 被删事件相关的延音/连音清理、调号/拍号声明、反复/二房/跳转、速度/排练记号、
  `unparsed_nodes` 的 `measure[n]` 路径都沿用 `deleteMeasure` 的既有规则；
- 删除空小节不会删除任何事件；本批只改变用户能从哪里发起删除、删除后停在哪里。

## 验证

`ProofreadingFlowTest` 新增 1 个测试（42→43）：

- `deletingAnEmptyMeasureRestoresTheRemainingMeasureChoices`：在 3 小节页第 2 小节后
  插入空小节 → 删除它，断言小节回到 1/2/3、事件数 4/4/4、首事件为
  `n1-0-1 / n1-1-1 / n1-2-1`、事件 id 顺序不变、无空小节，且导出再导入后仍是 3 小节
  1/2/3。

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew --offline jvmTest :ios:app:jvmTest \
  :tools:omr-corpus:test :tools:omr-onnx:test :tools:score-lint:test --rerun-tasks
./gradlew --offline :ios:app:compileKotlinIosArm64 :android:androidApp:assembleDebug
```

- 全仓 `jvmTest` **1507** 个全绿（原 1506）；`:ios:app:jvmTest` **215** 个（原 214），
  其中 `ProofreadingFlowTest` **43**；三个工具模块共 35 个测试全绿。
- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 通过。
- 代码提交 `183b0d7` 的 G0 A4 通过（视觉回归 **29/29 0 px**）；测试提交 `a2ee476`
  的 G0 A4 通过（`VISUAL_SKIP=1`，仅测试）。
- 说明：全量首跑时 `core:fingering` 的 400 ms 墙钟性能用例
  `BeamFingeringPerformanceTest.lockedSolveStaysWithinBudget` 在模拟器和编译负载下
  实测 482 ms 失败；负载降下来后单独重跑通过，随后全量重跑全部通过。本批没有改动
  finger/求解器代码，用例本身也没有放宽阈值。

### Android Pixel Tablet API 36 模拟器实测

Debug 包（本批新装），真实 `adb input tap`：

| 操作 | 观察 |
|---|---|
| 导入 `n24-app-p01.png` | 识别校对页 64 音、**0 错 0 警 0 提** |
| 点小节号 `2`，再点「在后方插入空小节」 | 16→17 小节；小节条出现 `2a·空`；右栏「空小节」卡显示 `加第一个音` 和 `删除空小节` |
| 点 `2a·空` | 导航行 `第 3/17 小节 · 显示号 2a · 事件 0 · 空小节`；没有选中事件；空小节卡仍是 `删除空小节` |
| 点 `删除空小节` | 卡内出现「将删除该空小节，可在右栏撤销」和 `确认删除` / `取消` |
| 点 `确认删除` | 17→16 小节、64 音不变、校验仍 **0 错 0 警 0 提**；`2a·空` 芯片和空小节区一起消失；导航行 `第 3/16 小节 · 显示号 3 · 事件 4` |
| 保存到曲库并取回 | `mx-cd91957e7a20891a60383eb86ce38526`；MusicXML **14989** 字节、**16** 小节、**64** 个发声音符、小节号 `1/2/3/4/…/16`（没有 `2a`） |
| `score-lint check` | 16 小节 / 事件 64（发声 64）/ 问题 0 条，退出 0 |
| 点「撤销」 | 恢复 17 小节，`2a·空 ✓` 重新出现，导航行回到 `第 3/17 小节 · 显示号 2a · 事件 0 · 空小节`，64 音 |
| 点「重做」 | 回到 16 小节，`2a` 消失，导航行 `第 3/16 小节 · 显示号 3 · 事件 4` |

![插入空小节后，空小节卡上有删除入口](assets/android-omr-empty-measure-delete-inserted-2026-12-16.png)
![删除前的两步确认](assets/android-omr-empty-measure-delete-confirm-2026-12-16.png)
![删除后 16 小节，导航定位到显示号 3](assets/android-omr-empty-measure-delete-done-2026-12-16.png)
![撤销后恢复 2a 空小节及定位](assets/android-omr-empty-measure-delete-undone-2026-12-16.png)

## 限制

- 删除入口只在右栏「空小节」区；小节导航条和左栏编辑条没有为「无事件的小节」增加直接
  删除按钮。空小节要先在导航里点中，或就在空小节区找到它。
- 删除空小节后，如果定位到的是下一小节，只定位、不自动选中该小节第一个音；要继续编辑
  仍需点该小节号或音符。
- 空小节仍不能拆分或与下一小节合并；本批只做删除。
- 首音仍只写第一个声部/part；多声部、多谱表不能选目标声部。
- 删除按钮在只有 1 个小节时置灰，但没有自动把该小节变成不可删的额外确认。
- 手机窄屏未走查；iPad 本轮未重装点验；真实老扫描未逐页核对。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`
- `docs/handoff/assets/android-omr-empty-measure-delete-inserted-2026-12-16.png`
- `docs/handoff/assets/android-omr-empty-measure-delete-confirm-2026-12-16.png`
- `docs/handoff/assets/android-omr-empty-measure-delete-done-2026-12-16.png`
- `docs/handoff/assets/android-omr-empty-measure-delete-undone-2026-12-16.png`
