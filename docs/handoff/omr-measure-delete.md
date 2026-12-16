# 校对页整小节删除

2026-12-16 · T-0507 P3 校对补齐

## 背景

校对页已经能逐音改音高/时值、删音、补缺音、增删连音线，也能改调号与拍号。
当 OMR 把一根多余的纵线识别成小节线、把一个印刷小节拆成两个时，用户仍只能逐音删除，
不能一次删掉整小节。本轮补上**整小节删除**，这是结构编辑的第一项；插入空小节、
拆分与合并小节仍未做。

## 交互

- 选中某小节里的任意一个音符或休止符后，编辑条下方出现「小节」行，按钮为
  「删除第 N 小节」（N 是当前 1 起的小节下标，不是印刷的 `measure.number`）。
- 第一次点击进入两步确认：显示「将删除第 N 小节（M 个事件），可在右栏撤销」，
  并出现「确认删除」与「取消」；确认前不改乐谱。
- 至少保留一个小节：只剩 1 小节时按钮置灰并提示「至少保留一个小节」。
- 删除后当前选中音随事件消失，界面落到未选中状态；走既有撤销/重做栈
  （最近 32 步），撤销后音符、调号/拍号声明与播放结构一起恢复。
- 删除会清空该小节在原图上的音符框：`PageOverlay` 按当前 Score 事件过滤
  `recognized_notes`，列表、标题计数与原图标注同步。

![确认删除第 1 小节](assets/android-omr-delete-measure-confirm-2026-12-16.png)
![删除后 60 音](assets/android-omr-delete-measure-deleted-2026-12-16.png)

## 数据规则（`ProofreadingEdits.deleteMeasure`）

- 删除目标小节的**全部**事件（音符、休止、和弦成员、装饰音），保留其余事件的原
  `note_id`；其余事件的 `measure_index` 与小节的 `measure_index` 从 0 重新连续编号。
- 小节 `number`（印刷/显示号）原样保留，不由结构编辑重编；所以删掉第 1 小节后
  导出 MusicXML 的 `measure number` 从 `2` 开始。`start_tick` 按剩余小节从 0 重新累加，
  各小节 `duration_ticks` 不变。
- 延音链：被删事件所属的延音组，在其余事件上的 `tie` 全部清空，避免留下单端延音。
- 连音线：任一端点落在被删事件上的 `slur` 整条移除，并从所有事件的 `slur_ids`
  去掉引用；其余连音线不变。
- 调号/拍号：先记录每个保留小节原来**生效**的调号与拍号，删除并平移声明后，
  如果某小节继承到的值与原来不同，就在该小节新位置补一条声明。这样删掉带声明的
  小节不会把后续音乐错误地继承成前一个调/拍号；不删除、不合并其他声明。
- 播放结构：
  - 反复与二房的起止下标随删除平移。端点正好是被删小节时，起点顺延到下一小节、
    终点收回到上一小节；收拢为空区间或越界时整条移除。
  - 跳转（`DC/DS/FINE/TO_CODA/CODA`）的发出小节、目标、Fine 或 Coda 只要指向被删
    小节，就整条移除；其余跳转下标平移。
  - 速度记号与排练记号落在被删小节时移除，其余下标平移。
- `unparsed_nodes`：父路径里的 `measure[n]`（1 起）同步重映射；被删小节的片段丢弃。
  否则导出时它们会被写进错位的小节。
- `score_revision + 1`；未知/越界下标、或只剩 1 个小节时返回 `null`。

## 测试与验证

`ProofreadingFlowTest` 新增 3 个测试（31→34）：

1. `deleteMeasureDropsEventsCleansTiesSlursAndRemapsUnparsedNodes`：三小节页
   （第 1 小节 C4 延音起点、D4 连音起点；第 2 小节 C4 终点；第 3 小节 G4）删第 2 小节后
   只剩 2 小节、事件下标连续、印刷号保留 `1/3`；C4 的 `tie` 清空、D4 的 `slur_ids`
   清空、`slurs` 为空、G4 下标变 1；`unparsed_nodes` 的保留/丢弃/前移符合预期；
   导出再解析无延音/连音残留；只剩一小节后不能再删；单小节与越界下标返回 `null`。
2. `deleteMeasurePreservesEffectiveKeyAndTimeSignatures`：4/4 C → 3/4 G → 无声明（继承 3/4 G）
   → 4/4 C 的四小节页删第 2 小节，新第 2 小节仍为 3/4 G（补写声明），新第 3 小节仍为 4/4 C；
   导出再解析保持；另验证删除首小节后补写被删除的声明。
3. `deleteMeasureRemapsPlaybackAndDropsDanglingJumps`：反复 0–3 与 1–2、二房 0–2、
   D.C. 0→3、D.S. 1→0、To Coda 0→1，删第 2 小节（下标 1）后
   反复变 0–2 与 1–1、二房变 0–1、D.C. 目标变 2，两个锚在被删小节上的跳转被移除，
   且所有反复/二房下标都在新范围内。

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew --offline jvmTest :ios:app:compileKotlinIosArm64 :android:androidApp:assembleDebug
```

- 全仓 `jvmTest` **1498** 个全绿（原 1495）；`ProofreadingFlowTest` **34** 个（原 31）；
  `:ios:app:jvmTest` **206** 个（原 203）。
- `:ios:app:compileKotlinIosArm64` 与 `:android:androidApp:assembleDebug` 通过。

### Android Pixel Tablet API 36 模拟器实测

Debug 包，`n24-app-p01.png`（清晰页，64 音、16 小节）：

| 操作 | 观察 |
|---|---|
| 识别完成 | `校验 0 错 · 0 警 · 0 提`，`谱面音符 64 个` |
| 选 `n1-0-1` | 出现「删除第 1 小节」与确认前的注释；原图框定位到该音 |
| 点「删除第 1 小节」 | 红字「将删除第 1 小节（4 个事件），可在右栏撤销」，出现「确认删除」「取消」 |
| 点「确认删除」 | 标题变 `谱面音符 60 个`，校验仍 `0 错 0 警 0 提`；列表首音变 `n1-1-1` G3 |
| 点「撤销」 | 回到 64 音、0 错 0 警 0 提 |
| 点「重做」 | 回到 60 音、0 错 0 警 0 提 |
| 保存到曲库 | `mx-cd91957e7a20891a60383eb86ce38526`；取回 MusicXML **14041** 字节、**15 小节**、60 个发声音符、`measure number` 前四个为 `2/3/4/5`、无 `<tie>`/`<slur>` |
| `score-lint check` | 15 小节 / 事件 60（发声 60、休止 0）/ 问题 0 条，退出 0 |

![撤销恢复](assets/android-omr-delete-measure-undo-2026-12-16.png)

（本页从 16 小节删 1 小节后为 15 小节。）

## 限制

- 本轮只有**删除**；插入空小节、拆分与合并小节没有界面。
- 只能通过选中一个事件来确定要删的小节，没有「仅按小节号选择」的入口。
- 印刷小节号原样保留；删除后可能出现 1、3、4 这样的号段，这是有意的保真行为，
  但当前 UI 的「第 N 小节」仍按下标重新数，两者可能不一致。
- 反复/二房碰到被删小节的端点按「起点后移、终点前移」收拢；跳转只要有一个锚点
  落在被删小节就整条移除；这些结构改动没有逐条弹出确认，只能整体撤销。
- 不调整 `recognized_notes` 里的原图框数据，只用当前事件集合过滤显示；被删小节的
  图像内容仍在原图上。
- 真实老扫描页里的多余小节尚未逐页用界面删除核对；iPad 仍锁屏，未真机点验。
- 本轮未做插入/拆分，也不改变 `measure.number` 或 `unparsed_nodes` 的节点标识。

## 文件

- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/OmrProofreading.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/ProofreadingScreen.kt`
- `ios/app/src/commonMain/kotlin/com/guitarscore/app/App.kt`
- `ios/app/src/commonTest/kotlin/com/guitarscore/app/omr/ProofreadingFlowTest.kt`

- 代码提交 `9883edc`（A4；G0 通过，视觉回归 29/29 0 px）。
