# 门 A · 断点表

日期：2026-12-20（R138）。只收「走不下去 / 数据丢失 / 用户自己补救不了」的阻断。
非阻断的文案、准确率、性能观察另记门 D 草稿，不占阻断编号。

| ID | 断在哪（入口 → 实际） | 是否阻断 | 根因（代码事实） | 补在哪轮 |
|---|---|---|---|---|
| **A-B01** | 曲库 -> 《八首小品合集.叶进材》 -> 等 74 个跳过提示 -> 工具 -> 指法编辑：`toggleEditMode()` 把 `editMode=true`；因 `canEdit=false` 没有 `FingeringEditBar`，也没有可见返回，用户到不了改指法。 | **是，唯一已确认阻断** | `ScoreDocumentBuilder.buildEditHost` 把 `FingeringEditSession` 建在「`skippedLinearIndices.isEmpty()`」前提上（R113 安全口径）；`ScoreDocument.partialFingeringNoteCount=74` 时 `canEdit=false`。根因不是 74 这数字本身，而是：**一个局部残缺就让全本编辑入口整块关闭，且入口没有给出路**。74 = 55 个 `NO_STRING_FRET_COMBINATION`（39/38 低于产品音域、同音重复、同发声音域跨度不可达）+ 19 个后续 `NO_FEASIBLE_TRANSITION`。 | **R138 已修，同路径模拟器复验通过；R139 在 A-S01 的 35 个跳过音上继续复验通过**；只动这一条。 |
| A-B01-注 | 非阻断但同一问题里要保留的已实现行为 | — | `Reader` 顶部横幅「74 个音暂时排不出指法，其余音已生成六线谱」必须有；其余 4,323 个 assignment 不能伪造。 | 随 A-B01 同一轮复核 |

## R138 · A-B01 修复结果

- `FingeringEditSession.isPartial`：起始结果缺 assignment 时不再把整本编辑关闭。缺音的 74 个 event 没有 assignment，不进可编辑行；其余 4,323 音可进编辑。
- 缺音会话**不走** `resolveLocal`（核心契约要求完整 prev）：`apply` 先按同一 onset 的**所有声部**验证完整 `HandShape`，通过后只把选中音的弦/品/左手指/手型元数据替换并加入锁定；邻音逐字段不动，`neighborsRecomputed=false` 如实回传。不会补造任何 skipped 弦品，也不冒充做过局部重算。
- 进入编辑时底栏明说「还有 74 个音暂时没有指法；这些音要先到「校对」里处理，其余音现在仍可改。」（截图 01）。
- 同路径复验：`--open mx-book-06bd949bb4a15de7` → 等 74 音横幅 → 工具 → 指法编辑 → 底栏出现；右侧「右手 p」→「i」→「保存指法」→ 完成 → 杀进程重开 → 仍是 **5 弦 0 品 · 空弦 · 第 0 把位 · 右手 i** 且「已保存 1 处修改」（截图 02/03）。`--edit-demo` 确定性改弦品后也显示「已换成这个按法。」（截图 04；该调试入口不落盘，持久化由右手实际保存那一条证明）。
- 单测：`FingeringFallbackTest` **8/0**（旧 `canEdit=false` 断言改为 `true`；新增 `skippedBookEditsOnlyAssignedNotesAndUndoRestoresThePartialResult`：1,136 assignment、9 跳过、合法替代按法成功、assignment 数不变、撤销回原值）；`FingeringEditSessionTest` **12/0**；全仓 JVM **261 套件 / 2,201 条 / 0 失败 / 0 错误 / 0 跳过**。
- 复现材料来自 `ios/app/src/jvmTest/resources/r113/hard.musicxml`（R113 真实 OMR 落盘的那份 14 页/335 小节/4,804 事件整本，不是编造音符），当前轮**没有**再跑 14 页 OMR；A-B01 是编辑入口/结果处理缺陷，输入与事件数都和 R114 一致。
- 截图：`assets/ios-r138-01-partial-editor-74-skipped.png`、`assets/ios-r138-02-partial-edit-saved-right-hand-i.png`、`assets/ios-r138-03-partial-edit-persists-right-hand-i.png`、`assets/ios-r138-04-partial-edit-stringfret-demo.png`。
- **仍待本项复验**：在真实 iPad 手势上做一次「拖动弦品→保存→重开」（本轮 `apply` 由 JVM 新测 + `--edit-demo` 调用链证明，真实点击链只走了右手弹框/保存）。这不影响已修的阻断，但门 A 不把它写成全通过。

## 门 A 复验时发现但不算阻断（留门 D）

| 观察 | 证据 | 暂记 |
|---|---|---|
| OMR 把《拉格里马》3/4 拍识别成 9/8，第一页 16 段、第二页 8 段都报时值不齐；逐处确认可保存，用户可完成主路径 | R138 第 1、2 页校对截图，文字「实际 3.33 拍，9/8 要求 3 拍，多了 0.33 拍」；逐处「确认保留」后保存成功 | **质量，不阻断**；门 D 才看识别/拍号 |
| 整本保存后点「打开曲谱」5 秒内没有可读标签，稍后能打开 | R138 XCUITest：点后在 5 秒时 `app.debugDescription` 仅有应用外壳；稍后 simctl 实拍显示整本第 1 页 | 可能是首次排版/加载的长等待；不作门 A 阻断，门 D 记性能与加载反馈 |
| 51 本真实原谱未发现“输入自带 TAB”的页 | 219 页 OCR 无「TAB / 六线谱」命中；51 张首页缩略图均为五线谱 + 和弦图；详见 A-acceptance | 验收样本口径，不是 app 缺陷；见 A-acceptance 的替代建议 |


## R139 · A-S01 复验结果

- **无新增阻断**。A-S01 的六页手动路走完：识别前检查 → 6 页识别 / 共 15 处确认 → 逐页保存 →
  同一 `mx-book-7896a6e0117db0a5`（19 页整本）→ 看谱 / 翻页 → 右手 p→i 保存 → 杀进程重启仍在。
- A-B01 的修复在新书上也成立：《巴赫 鲁特琴组曲四 BWV 1006a》整本有 **35 个音暂时排不出指法**，
  仍能进入「指法编辑」、改其余音、保存并在重开后保持；缺音没有被伪造。
- 计入出门 D 草稿（不是门 A 阻断）：S01 六页的 OMR 需确认数是 5 / 0 / 3 / 0 / 4 / 3（共 15 处，
  多为小节实际拍子与识别拍号差半拍到一拍）；均按「确认保留」后可保存；35 个无指法音仍需
  在门 D 看覆盖率。第一次 XCUITest 默认 `app.swipeLeft()` 未翻页、同一状态用显式横拖成功，
  原因未定位；作为验收器材备注，不写成产品缺陷。
