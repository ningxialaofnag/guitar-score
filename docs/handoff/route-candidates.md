# F-05 候选生成、排序与「推荐」语义（路线 §6.6）

> 2026-12-16，A1 执行；对应 `docs/handoff/route-diff.md` 的 F-05。决策见 ADR-036。

## 1. 原来的问题

- 求解器用三个优化目标（最省力 / 最少换把 / 经典把位）各跑一遍束搜索，每个目标
  先取最优叶，逐音 `(弦, 品, 手指)` 相同时再沿束找次优不同路径；因此**能出 3 条时
  通常出 3 条，但不保证**（N-20 之后五首/十段每首已有 3 条）。
- 候选按目标顺序输出（`least_effort`、`fewest_moves`、`classic_positions`），
  并不是严格按总代价升序；也没有界面解释「第 1 条是推荐而不是正确」。
- 路线 §6.6 写「至少 3 条候选路径」，契约 `FingeringResult.candidates` 的
  `maxItems` 是 3。物理上只有一个可行解时不可能给出 3 条不同候选。

## 2. 本批决定

**保留契约（最多 3 条、互不相同），把路线「至少 3 条」解释为「有足够不同解时最多
3 条」**；不足 3 条如实外显，不用重复解凑数（ADR-036）。

### 2.1 候选生成

`BeamFingeringSolver.execute`：

1. 先为每个目标保留一条代表（与 N-20 相同；保证 `classic_positions` 的经典把位
   诊断不会被挤出前三）；
2. 若去重后仍不足 `maxCandidates`，把三个目标束的**最终叶**汇成候选池，按节点累计
   总代价升序补不同路径；
3. 去重分两层：先用「事件 + 手型签名」整条路径做廉价去重，再用
   `assignmentSignature` 去掉静默按弦不同但发声相同的解；
4. 最终候选**按总代价升序**排列并重排 `rank`（1 起连续）。`label` 仍记录路径由
   哪个目标保留，方便解释；标签可能重复，不再要求三条各占一个标签；
5. `rank` 1 是最低总代价的**推荐**解，不是正确性判断；所有候选的每条 assignment
   都带 `cost_breakdown` 明细与累计代价。

候选不足 3 条是事实：候选池按路径去重后只剩 1–2 个不同的完整解。此时不补重复解。

### 2.2 界面提示

`ui/.../edit/FingeringEditRows.kt` 新增 `fingeringCandidateHint(candidateCount)`，
`FingeringEditPanel` 顶部显示：

- 0 条：`当前没有候选指法`
- 1–2 条：`只找到 N 条不同候选（最多 3 条）；第 1 条按总代价推荐，不是正确性判断`
- 3 条：`候选 3 条，按总代价排序；第 1 条为推荐，不是正确性判断`

`App.kt` 的编辑侧栏把 `ScoreDocument.candidateCount` 传入面板；候选数随求解/重排
刷新。`rank` 的标签含义与候选不足的事实分开显示，不让用户产生「界面藏了两条」的误解。

## 3. 验证

- `:core:fingering:jvmTest` 266→**267**：新增
  `BeamFingeringSolverTest.fewerThanThreeDistinctCandidatesAreReportedWithoutPadding`
  （E2 = 6 弦空弦只有一个可行解，断言 1 条、不补重复）；`alternativeDistinct…` 增加
  「所有候选按总代价升序」断言。
- `:ui:jvmTest` 77→**78**：新增 `candidateHintExplainsShortfallAndRecommendation`
  （0/1/2/3 四种文案与「推荐非正确」口径）。
- `route-metrics`：五首与十段的候选集合/顺序在本批真实语料上没有变化，指标逐项
  保持：五首 top-1 72.4%、弦品 99.7%、前三 96.7%、换把 0.49、旋律换弦 8.37/10；
  十段 68.0% / 91.8% / 95.1% / 0.46；硬约束 H1–H5 与 H10/H11 均为 0。
- 算法版本 `fingering-beam/1.4.0`→`1.5.0`（候选去重与排序定义变化）。

## 4. 限制

- 「束里至少 3 个不同完整解」才保证出 3 条；束宽 64 之外的可行解不在候选池里。
- 候选池由三个目标保留的束叶组成，不是全称枚举；更便宜的全局次优解若被束剪掉，
  仍不会出现。
- 物理上只有 1–2 个不同可行解时，界面只显示实际条数；这是契约与可行性下的正确行为，
  不是异常。
- 路线 §6.6「至少 3 条」字面仍需作者在路线下一版改成与契约一致的表述；本仓按 ADR-036
  执行并记录，不等待确认。

## 5. 证据位置

- 代码：`core/fingering/.../BeamFingeringSolver.kt`（候选池、排序、去重）、
  `ui/.../edit/FingeringEditRows.kt`（提示文案）、`ui/.../edit/FingeringEditPanel.kt`、
  `ios/app/.../App.kt`（候选数透传）。
- 测试：`BeamFingeringSolverTest`、`FingeringEditRowsTest`。
- 决策：`docs/adr/README.md` ADR-036。
- 远端同步：Gitee 上由提交流程自动推送的同内容合并提交 `f8e63ae` 已通过
  `a6f2208` 与按角色拆分的提交合并对齐（内容无差异），避免改写远端历史。
