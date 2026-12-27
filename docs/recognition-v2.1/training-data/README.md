# D-053 训练数据 v2（配图 + 坐标/框 + 错题本 + 防漂移 + 新谱模板）

> **计划出处**：用户 2026-12-27 新指示（训练数据线、唯一 running 缺陷 D-053）。边界不变：只写
> `docs/recognition-v2.1/training-data/**`；truth、识别代码、阈值/权重、契约、留出集名单只读；不训练模型。
> **当前判断**：本数据 v2 可用于**标记裁图分类/检测（936 个有框样本）**、**事件字段分类**与**部分音符点定位**
> （page_x 85.01%、page_y 30.30%），**还不是完整微调集**：事件级真值框为 0、503 个事件无坐标、只有 15 页/63 系统
> 一本谱。详见 §8；不要据此写“已可用于微调”。

## 0. 一眼看数（验收锚点）

| 项目 | 数值 |
|---|---:|
| 系统样本 | 63（train 53 / heldout 10） |
| 事件真值 | 3356（train 2863 / heldout 493） |
| 标记真值 | 936（train 811 / heldout 125） |
| 标记配图率（整页可定位 / archive 裁片 / page_bbox） | **936/936 = 100%** |
| 标记 archive 小图 | 936 个（`page_bbox_px` 外扩 8 px 上下文窗口） |
| 音符横坐标 `page_x` | **2853/3356 = 85.01%**（2674 `x_pixel` + 179 `x_center_a/b` 均值） |
| 音符纵坐标 `page_y` | **1017/3356 = 30.30%** |
| 音符同时有 `page_x`+`page_y` | **1017/3356 = 30.30%** |
| 音符真值**方框** `page_bbox_px` | **0/3356 = 0.00%**（truth 无事件框；不造框） |
| 音符上下文小图（非 bbox） | 1017 个（64×64 窗口，居中于 `page_x/page_y`，radius 32 px） |
| 完全无像素坐标的事件 | 503/3356 = 14.99% |
| 错题本条目 | **16**（fixed-verified 13 / registered 3 / pending 0；其中 1 条属 held-out，`train_eligible=false`） |
| 整页原图归档 | 15 页（2380×3368，sha256 逐张核对） |
| archive 文件数 / 大小 | 1980 个（15 页 + 936 标记裁片 + 1017 事件上下文小图 + 12 案例裁片），约 39 MB，**git 忽略** |
| 生成文件（--check 检查） | 2045（63 样本 + summary + cases + 1980 archive） |

数据目录总文件（含脚本/README/模板/.gitignore）2049 个，其中 git 跟踪的仅是 JSON、README 与脚本。

## 1. 产物与命令

```
docs/recognition-v2.1/training-data/
├── README.md                        # 本文件
├── NEXT-SCORE-TEMPLATE.md           # 下一本谱一页照抄清单
├── export_d053_training.py          # 确定性导出 + --check（只检查不写）
├── .gitignore                       # archive/ 不进 git
├── cases/
│   └── d053-cases.jsonl             # 16 条错题本/活跃规则（1 条 held-out，见 §4）
├── d053/
│   ├── summary.json                 # 总数、覆盖率、校验、文件 sha256、253 个源 sha256
│   ├── train/<system_id>.json       # 53 系统（v2 schema）
│   └── heldout/<system_id>.json     # 10 系统，HELDOUT-ONLY-NO-TRAIN
└── archive/d053/                    # 不存在于 git；本机归档
    ├── pages/p001..p015.png
    ├── marking/<system_id>/<marking_id>.png
    ├── events/<system_id>/<event_index 3位>.png
    └── cases/<evidence-file>.png
```

### 重跑

依赖 Pillow（本机用 `zcore-tools/venv`，Python 3.12 / Pillow 12.3；脚本只用标准库 + Pillow）：

```bash
cd /Users/kevin/看谱软件/guitar-score
/Users/kevin/zcore-tools/venv/bin/python3 docs/recognition-v2.1/training-data/export_d053_training.py
/Users/kevin/zcore-tools/venv/bin/python3 docs/recognition-v2.1/training-data/export_d053_training.py --check
```

- 写入模式：重新计算全部样本、cases、summary 和 archive，只删除本脚本管理的陈旧文件；**不写 truth**。
- `--check`：全部在内存重算，**不写任何文件**；逐文件对比磁盘字节（不是只比 mtime），不一致打印哪个文件、
  哪个 JSON 路径 `expected … got …`、或 sha256 差异，退出码 1。通过则退出码 0。
- **`--check` 实际输出（2026-12-27 实测，exit=0）**：

```
CHECK OK: recomputed v2 export matches disk byte-for-byte (no files written).
checked_files=2045: system_samples=63 (train=53, heldout=10), cases=16, summary=1, archive pages=15, marking_crops=936, event_context_patches=1017, case_crops=12
summary_sha256=dcf4181b92974a71f968799099b6ddf214359ef683b534965574861f2a668036
```

- 写入后再 `--check` 已通过；README 编辑不影响受管文件（受管 2045 个文件不含 README/脚本/模板）。
- **逐字节确定性**：同一份输入连续运行两次，`training-data` 下全部文件（含 README/模板/脚本）的 sha256 一致（见 §9 复验记录）。
- 防漂移时机：**truth 更新后 / 每段收尾 / 每次训练或考试前 / 改导出脚本后**，先跑写入，再跑 `--check`。
  可选只读定时任务（只报告、不改文件；本任务未安装）：
  ```cron
  */30 * * * * cd /Users/kevin/看谱软件/guitar-score && /Users/kevin/zcore-tools/venv/bin/python3 docs/recognition-v2.1/training-data/export_d053_training.py --check >> /tmp/d053-training-check.log 2>&1
  ```

## 2. 配图 + 补框（v2 核心）

### 2.1 整页图与标记小图

- 15 页原图：`evidence/refinement-5-d053-2026-12-23/artifacts/after-slice153/source-pages/pNNN.png`
  （每页 2380×3368）。sha256 以 `source-page-manifest.json` 为准；导出时逐张校验后**原字节复制**到
  `archive/d053/pages/pNNN.png`，两处 sha256 相同。
- 每个系统样本新增 `page_image`：`source_path`/`source_sha256`、`archive_path`/`archive_sha256`、`width_px`/`height_px`。
- 每个标记 `marking_items[i]` 新增 `archive_crop`：
  - 小图路径 `archive/d053/marking/<system_id>/<marking_id>.png`、sha256、`size_px`；
  - `window_px = page_bbox_px 向四周扩 8 px 后按整页裁切`（`padding_px=8`，`coordinate_space=page_px`）；
  - **真值框仍是 `page_bbox_px`**；`window_px` 只是上下文裁图窗，**不是新的标签框**；
  - 936/936 标记均成功裁出小图（100%），页面/框/小图三层对应可审计。

### 2.2 音符坐标：换算关系与校验

- 事实：真值事件 `x_pixel/y_pixel` 是**逐系统裁图坐标**（来源：兼容旧 truth `source_image` 裁图；几何与 R203 捕获一致），
  不是整页坐标。整页像素坐标从 R203 的 manifest 读取（63 系统全覆盖）：
  ```
  page_x = offset_x + scale_x * crop_x
  page_y = offset_y + scale_y * crop_y
  全部 63 个系统：offset_x = 16.0, scale_x = scale_y = 1.0, rotation_deg = 0.0, perspective = null
  offset_y 逐系统不同；crop 宽 2364，16 + 2364 = 2380（整页宽）
  ```
- 51 个 `visible-full` 原始系统：其 truth `source_image` 相邻 manifest 的 transform 与 R203 **逐值一致**
  （脚本断言 51/51）；p013-s01/p013-s02 的读者 `x_center_a/x_center_b` 本来就在 R203 裁图上（neutral
  `source_crop` sha 已核对），故 `page_x` 取两个映射值的均值，并同时保留 `page_x_center_a/page_x_center_b`。
- 每个事件新增 `events[i].page_geometry`：
  - `page_x` / `page_y` / `page_x_source` / `page_y_source`；无坐标写 **null** 并写
    `page_x_missing_reason` / `page_y_missing_reason`；
  - `page_bbox_px` 始终为 **null**，`page_bbox_missing_reason`：“truth has no event-level bbox/width/height;
    point coordinates only, no box inferred”。**没有从点推框、没有从识别输出借框**；
  - `page_x`=2853/3356（2674 个 `x_pixel` + 179 个 `x_center_*` 均值），`page_y`=1017/3356；
  - 同时有 x+y 的 1017 个事件有 `context_patch`：以 `round(page_x/page_y)` 为中心、radius 32 px 的整页裁图
    （64×64 或贴边裁切），存 `archive/d053/events/<system_id>/<index>.png`，记 path/sha256/window。
    **这不是事件框**，只是可直接喂分类器的上下文小图。
  - 503 个事件完全无像素坐标：p000 四系统 173 个 + p003-s01 51、p004-s02 99、p004-s03 55、p010-s03 27、
    p011-s04 57、p012-s01 41。它们的 `page_x/page_y/page_bbox_px/context_patch` 都是 null，原因在事件内。
- **换算校验（实际跑，不止写公式）**：
  1. **63/63** 系统 R203 裁图 vs 整页图按 manifest offset 取出的同尺寸区域：平均绝对差最大
     **0.3797/255**，单通道最大差 3；即像素级对齐，无几何偏移（残差仅 RGB/PNG 取整）。
  2. 拿已知标记框验证：936 个标记中 **607** 个落在系统裁图内；把 `page_bbox_px` 按逆变换映射回裁图，
     同位置像素与整页框像素平均绝对差最大 **0.7627/255**（无几何偏移）；其余 **329** 个标记在
     系统裁图外（谱表上下文字/力度/指法/发夹等），但整页框仍有效、仍从整页裁小图，所以不影响 936/936 覆盖。
  3. 51 份 truth 源裁图 manifest transform = R203（逐值断言）；15 张整页图 sha256 与 manifest 一致。
- 校验数字保存在 `d053/summary.json` 的 `geometry_validation`，每系统 `crop_vs_page_validation` 在样本的
  `page_coordinate_transform` 内。

### 2.3 覆盖率一览

| 指标 | 分子/分母 | 比例 | 说明 |
|---|---:|---:|---|
| 标记有整页图 | 936/936 | 100% | 15 页全部归档，sha 校验 |
| 标记有 `page_bbox_px` | 936/936 | 100% | truth 原框 |
| 标记有 archive 裁片 | 936/936 | 100% | 外扩 8 px 上下文 |
| 事件 `page_x` | 2853/3356 | 85.01% | 2674 `x_pixel` + 179 读者 x 中心 |
| 事件 `page_y` | 1017/3356 | 30.30% | 原 truth 只有 1017 个带 `y_pixel` |
| 事件 `page_x`+`page_y` | 1017/3356 | 30.30% | 均有 64×64 上下文小图 |
| 事件 `page_bbox_px` | 0/3356 | 0.00% | truth 没有事件框；拒绝捏造 |
| 事件上下文小图 | 1017/3356 | 30.30% | 窗口不是 bbox |
| 事件完全无像素坐标 | 503/3356 | 14.99% | null + reason |

## 3. 样本 schema v2

`schema` 升为 `d053.system-training-sample/2.0`，新增 `dataset_version="v2"`；**v1 字段全保留**。每系统文件：
`system_id, split, heldout_only_no_train, heldout_policy, page_number, app_page_id, order_on_page, counts,
page_image, page_coordinate_transform, event_truth, marking_truth, events, marking_items`。

- `counts`：原 v1 计数（events、marking_items、x_pixel/y_pixel/x_center、无坐标等）+ 新增
  `events_with_page_x/page_y/page_x_and_y/page_bbox/context_patch`、`marking_items_with_archive_crop`。
- `page_image`：整页图源路径/归档路径/sha/宽高。
- `page_coordinate_transform`：公式、R203 manifest 与裁图 path+sha、offset/scale/rotation/perspective、
  `system_page_bbox_px`、逐系统 pixel 校验。
- `events[]`：**原 truth 字段逐字段保留**（canonical 12 字段 + 原 truth 其余字段），只加 `page_geometry`；
  `page_geometry` 形状见 §2.2。p000 派生字段规则与 v1 相同。
- `marking_items[]`：原 truth 字段逐字段保留（含 `page_bbox_px`），只加 `system_id/page_number/app_page_id`
  路由字段（v1 已有）与 v2 `archive_crop`。
- `event_truth` / `marking_truth`：真值来源 path+sha256（与 v1 相同；p000 合并 note 保留）。
- 坐标/框缺省一律 null + reason（机器可读），没有填 0 或猜值。
- 归档路径约定（相对 `guitar-score`）：
  - pages `docs/recognition-v2.1/training-data/archive/d053/pages/pNNN.png`
  - marking `…/archive/d053/marking/<system_id>/<marking_id>.png`
  - event patches `…/archive/d053/events/<system_id>/<event_index 3位>.png`
  - cases `…/archive/d053/cases/<原证据文件名>`

## 4. 错题本 `cases/d053-cases.jsonl`

- 16 行 JSONL（每行一个 `d053.regression-case/1.0` 对象）；生成文件 sha256 见 §5。
- 每条字段：`case_id, title, case_type(corpus_case|active_rule), defect_ids, related_slices, rfc, category,
  status, status_detail, qa_status, generality(A/B/C), generality_reason, printed_fact, standard_answer
  {summary, truth_items}, model_error, fix_one_line, system_ids, page_numbers, marking_ids, related_marking_ids,
  measures, split, train_eligible, heldout_policy, evidence_crops[{path,sha256,size_px,source_path,source_sha256}],
  evidence_crop_paths, truth_refs, report_refs`。
- 案例裁片：12 个原 AI-CAL 证据裁片复制到 `archive/d053/cases/`（sha256 入库），案例内保留原 evidence 路径+sha。
- **状态如实**（依据 `docs/DEFECTS.md`、`README §190.3`、`§193`、`§194`、`§196`、`§198`、`§200`、`§201`、
  `after-slice186/DEV-REPORT.md`、`after-slice187`/`after-slice188`/`after-slice189` QA 报告、AI-CAL-009 裁定与 amendment、
  `RFC-2026-024`/`RFC-2026-025`/`RFC-2026-026`；`PROGRESS-HISTORY.md` 目前止于 §151，未含 D-111/D-112/D-113/D-114 条目，故未作为新结论来源）：
  - **D-111（slice187）**：`status=fixed-verified`，`qa_status=pass` —— slice187 dev 已交付 + **独立 QA PASS，
    open P0/P1/P2=0**（source `e6769030…334e`、release `b5905a8a…5282b`、RFC-2026-025；accent 10/10 full、
    hairpin 12/12 full、extra 0、full 925/936（98.8248%）、identity 928、missing 4、incomplete 4、wrong 3、
    predicted 932；Python 278/278、JVM 1995/1995；证据 README §196、
    `artifacts/after-slice187/audit-qa/QA-REPORT-slice187.md`、`DEFECTS.md` D-111 验收行）。
  - **D-112（slice186）**：`status=fixed-verified`，`qa_status=pass` —— slice186 dev 已交付 + **独立 QA PASS，open P0/P1/P2=0**（source `0dc95fd6…50fc`、release `01833d54…f432`；证据 README §194、`artifacts/after-slice186/audit-qa/QA-REPORT-slice186.md`、`DEFECTS.md` D-112 验收行）。
  - **D-113（slice188）**：`status=fixed-verified`，`qa_status=pass` —— slice188 dev 已交付 + **独立 QA PASS，open P0/P1/P2=0**（source `b09f198c…eed50`、release `da961af8…0a0c`、RFC-2026-026；tuplet full 184→185、incomplete 4→3（余 p003-T25/T34、p005-T09）、full 926/936（98.9316%）、identity 929、matched 932、missing 4（other_mark）、wrong 3、extra 0、predicted 932；63 重放仅 p001-s01 变化（新增 n064 C4、measure warning +1）；Python 291/291、JVM 1995/1995；证据 README §198、`artifacts/after-slice188/audit-qa/QA-REPORT-slice188.md`、`DEFECTS.md` D-113 验收行）。
  - **D-114（slice189 / AI-CAL-009）**：`status=fixed-verified`，`qa_status=pass` —— **AI-CAL-009 裁定为非产品缺陷（marking truth 漏计 shared A3，计数 6→7）；非产品代码修复**；slice189 独立 QA PASS 52/52，open P0/P1/P2=0；full 929/936（99.2521%）、tuplet 188/188 full、incomplete 0（R228 预测与锁前 visible-full 事件真值 p002-s03 100/100、p004-s02 99/99 全等）；证据 README §200/§201、`artifacts/after-slice189/AI-CAL-009-ADJUDICATION.md`、`AI-CAL-009-d114-truth-amendment.json`、`artifacts/after-slice189/audit-qa/QA-REPORT-slice189.md`、`DEFECTS.md` D-114 验收行。**不是产品代码修复**。
  - **D-115**：`status=registered` —— 已登记未修（D053-CASE-014/015/016）；没有任何一条写成已修。
  - `pending=0`；slice186 仍生效的 5 条规则以 `case_type=active_rule` 收录，同样标 `fixed-verified` + `qa_status=pass`（QA PASS 依据同上）。
- **具体列表**：

| case_id | 关联 | 类别 | status | 通用性 | 标记数 |
|---|---|---|---|---:|---:|
| D053-CASE-001 | D-111 | accent | fixed-verified | A | 1（p002-T62；关联 p002-T59） |
| D053-CASE-002 | D-112 / p003-s02 | fingering_right | fixed-verified | B | 31（i15/m16） |
| D053-CASE-003 | D-112 / p003-s03 | fingering_right | fixed-verified | B | 28（i14/m14） |
| D053-CASE-004 | D-112 / p003-s04 | fingering_right | fixed-verified | B | 9（i5/m4） |
| D053-CASE-005 | slice186 规则 1/5 | below-staff 首过 | fixed-verified | B | — |
| D053-CASE-006 | slice186 规则 2/5 | 并字/宽高分类 i,m | fixed-verified | B | — |
| D053-CASE-007 | slice186 规则 3/5 | ≥2 对 i→m 才确认 | fixed-verified | B | — |
| D053-CASE-008 | slice186 规则 4/5 | dynamic 让位 + 绑定 voice1 | fixed-verified | A | — |
| D053-CASE-009 | slice186 规则 5/5 | 无硬编码/无契约新增 | fixed-verified | A | — |
| D053-CASE-010 | D-113 | tuplet（truth 7） | fixed-verified | C | 1（p002-T02） |
| D053-CASE-011 | D-114 | tuplet（AI-CAL-009 truth 7） | fixed-verified | A | 1（p003-T25） |
| D053-CASE-012 | D-114 | tuplet（AI-CAL-009 truth 7） | fixed-verified | A | 1（p003-T34） |
| **D053-CASE-013** | **D-114** | tuplet（AI-CAL-009 truth 7） | fixed-verified | A | 1（p005-T09）— **held-out p004-s02** |
| D053-CASE-014 | D-115 | ornament slash | registered | B | 1（p002-T32） |
| D053-CASE-015 | D-115 | ornament slash | registered | B | 1（p012-T50） |
| D053-CASE-016 | D-115 | ornament slash | registered | B | 1（p014-T85） |

- 通用性：A=6、B=9、C=1。C 是 D-113 中间小方块形符头（本谱特有排印字形）；D-114 的 A 是“共享符头在 tuplet 计数中按声部事件分别计入”的通用 truth 标注口径（不是产品规则）；其余理由逐条写在各条
  `generality_reason`。
- **Held-out 警告**：`D053-CASE-013` 的 `system_id=p004-s02` 属 lock 的 held-out；该条
  `split=heldout, train_eligible=false, heldout_policy=HELDOUT-ONLY-NO-TRAIN`。训练前必须过滤
  `train_eligible=true`（15 条）；**不得拿该案例训练/调参/当“改到通过为止”的尺子**。
  `summary.json.cases.heldout_case_ids=["D053-CASE-013"]`。
- `standard_answer.truth_items` 直接取自冻结 marking truth（不重写历史结论；单条案例带完整 truth item，
  D-112 三案带全部 68 条 truth items）。

## 5. 真值核对与 sha256 溯源

- 63 系统事件真值：51 个 `truth-*-visible-full.json` + 4 个 p000 `truth-p000-fields.json` +
  `truth-p000-s<NN>-rhythm.json` 合并 + 8 个 R203 后合并的 `truth-*-visible-full.json`（共 3356）；
  R203 aggregate 的 63 个 id、逐系统条数和总数 **3356** 全部一致；R204 aggregate 显示 63/63 系统 12 字段
  全等（3356/3356）。lock hash 规则重算一致（10 held-out / 53 train）。
- 标记真值：15 页 936 条；按 `app_system_ids[item.system-1]` 路由，逐系统条数 = lock（811/125/936）。
  未导出的候选：unresolved 2 + excluded 19（936+2+19=957），未当标签。
- **2026-12-27 AI-CAL-009（slice189）truth 校准**：p003-T25 / p003-T34 / p005-T09 的 `group_noteheads` 6→7、
  `noteheads_per_event` [2,2,2]→[3,2,2]、`total_noteheads` 6→7（首列 shared A3 符头）；p003 marking truth
  sha `d1d10bc8…8371`→`5e03a8f581669f6c12b301eba219a6d48a21d404de763e2ee62f4760cf7da122`，p005 marking truth
  sha `75809b08…30b9`→`35516fca87d1f105f24b9cddeb15f2f002713be5b8c0fbcbe162d3b4a84a39fe`，all-pages summary
  sha `6c350e93…4305`→`7bb2ced2474bfd65a5a98016165c123d7f2a784a887a6ad235ed7981e433ba5e`。**lock 未改**，其
  `sources.marking_truth_summary_sha256` 仍是锁定时 `6c350e93…4305`；`summary.validation.marking_summary_sha256`
  记当前值、`marking_summary_matches_lock_recorded_sha=false` 如实记录这一 post-lock truth 更新；导出读当前 truth。
  事件级 truth、产品代码、阈值/权重、契约、held-out 名单均未改。
- **关键文件 sha256（当前）**：

| 文件 | sha256 |
|---|---|
| `HELDOUT-LOCK-D053.json` | `62ac6e010c55a239636ef868cdb180a48f0b65a4c01338c9a3305fa16a62299b` |
| aggregate r203 | `3701f480cc6ff4891ae85397886bc4f1f85dfca8257256d3e21bc1bf90fb2292` |
| aggregate r204 | `b13e4d6c10c897eebd4bbfbf9f188329645252b50ec2ca5b4da1ff0d964bbd60` |
| marking summary | `7bb2ced2474bfd65a5a98016165c123d7f2a784a887a6ad235ed7981e433ba5e` |
| source-page-manifest | `ea612776723c38361547a628e5ef3ffadf70d1cb4538e01aa74a82c1902c9ede` |
| `export_d053_training.py` | `40023167de1727e85b0d7e269d83c225a5132b248bbdb649238bbf037f1dc747` |
| `d053/summary.json` | `dcf4181b92974a71f968799099b6ddf214359ef683b534965574861f2a668036` |
| `cases/d053-cases.jsonl` | `583034fd095fab0c86174fd7dcd3d457b07c29d59ef32ad3804ebb8c2b97e2ac` |

- `summary.json.sources` 共 **253** 条 `{path,sha256,role}`（lock、2 aggregate、marking summary、15 标记真值、
  p000 音高/节奏、59 visible-full、16 合并 constituent、15 整页原图、source-page-manifest、63 R203 manifest、
  63 R203 crop、12 案例证据裁片），`files.train/heldout` 记录 63 个样本的 path+sha；`cases.sha256` 记录
  cases 文件；每个 archive 引用都在样本/案例里带 path+sha256。

## 6. 下一本谱接入

见 [`NEXT-SCORE-TEMPLATE.md`](NEXT-SCORE-TEMPLATE.md)：原图放哪、最小标注字段/类别、同目录并入方式、
考卷 10%–20% 划分（编号哈希或人工分层，先锁 LOCKED 再训练）、重跑与 `--check` 清单一页可照抄。
**不得改现有 `HELDOUT-LOCK-D053.json` 的 10 个名单。** 新谱另起独立目录与独立 lock（例如
`training-data/<new-score-slug>/` 与 `archive/<new-score-slug>/`），不要覆盖 `d053/`。

## 7. Held-out 政策（不可改）

10 个 held-out：`p000-s03, p002-s04, p004-s02, p005-s02, p006-s03, p007-s02, p007-s04, p008-s04, p010-s05, p011-s03`。
`d053/heldout/` 的样本全部 `heldout_only_no_train=true`、`HELDOUT-ONLY-NO-TRAIN`；`D053-CASE-013` 也已标
`train_eligible=false`。**永不训练、永不调参；只作最终考试读数，且不驱动修改。** lock 自 2026-12-27 生效，
此前至 slice186 的精修已看过全量 truth，因此不是无偏泛化估计；诚实声明随 lock。D-053 仍 running 未验收；
本数据不宣称 D-053/G-A/G-B/真 iPad 通过，`acceptance_claimed=false`。

## 8. 已知缺口（决定“能训练什么”）

1. **事件级没有真值框**（0/3356）；只有点坐标（page_x 85.01%、page_y 30.30%），`page_bbox_px` 全 null。
   1017 个 context patch 是 64×64 上下文窗，不是框；**不能拿它当检测框训练事件检测**。
2. **503/3356 事件完全无坐标**（包括 p000 四系统 173 + 六个 merged 系统 330）；p013 的 179 个只有读者 x 中心
   （`page_x` 取两读者均值，无 y）。无坐标者全部 null + reason。
3. **图/框现状**：标记级 936/936 有整页图 + 真值框 + 裁片（18 类）；事件级 1017 有 x+y 上下文小图，
   无事件框。若要做事件框检测，需要主线在 truth 侧另行产出事件 bbox（数据线不补造，见 README §2.2）。
4. **只有一本谱**：15 页 / 63 系统 / 3356 事件 / 936 标记；不是多本泛化集。下一本需走 §6 模板，现有
   held-out 10 系统不可改，也不可拿这 10 个当训练/调参。
5. **不是整行转写微调集**：事件 12 字段虽有 3356 条，但无事件框、无多本谱、无完整符号级全图标注（TAB 侧排除）；
   可用于**标记分类/检测（936 框）**与**事件字段分类/部分点定位**，不能声称“已可用于微调”或“直接训练
   端到端整行转写”。
6. **案卷状态**：D-111（slice187）、D-112（slice186）、D-113（slice188）为 fixed-verified，D-114 为 fixed-verified（AI-CAL-009 非产品缺陷 truth 校准；slice189 QA PASS 52/52），D-115 仍 registered；本数据不改
   任何识别链路或 truth，不能把错题本当成修复验收。
7. **PROGRESS-HISTORY** 当前止于 §151，无 D-111/D-112/D-113/D-114 条目；D-111 状态依据 `DEFECTS.md`/README §196/`after-slice187/audit-qa/QA-REPORT-slice187.md`/RFC-2026-025，D-112 依据 `DEFECTS.md`/README §193/§194/DEV-REPORT/QA-REPORT-slice186/RFC-2026-024，D-113 依据 `DEFECTS.md`/README §190.3/§198/`after-slice188/audit-qa/QA-REPORT-slice188.md`/RFC-2026-026，D-114 依据 `DEFECTS.md`/README §200/§201/`after-slice189/AI-CAL-009-ADJUDICATION.md`/`AI-CAL-009-d114-truth-amendment.json`/`after-slice189/audit-qa/QA-REPORT-slice189.md`。
8. R203 aggregate 仍把 8 系统写为 `rhythm_voice_only`；R204 及当前 truth 已给其 12 字段独立真值；
   样本内并列 `aggregate_r203_truth_class` / `aggregate_r204_truth_class`，不删历史差异。

## 9. 本轮记录（2026-12-27 v2）

- **计划出处**：用户 2026-12-27 新指示（训练数据线 v2：配图+补框 / 错题本 / 自动重跑防漂移 / 下一本谱接入模板）。
- **完成项**：`export_d053_training.py` v2（图/框/坐标/`--check`/cases 生成）；63 样本重导出（schema 2.0）；
  `cases/d053-cases.jsonl` 16 条；`d053/summary.json`（coverage/geometry_validation/cases/archive/sources）；
  `archive/d053` 1980 文件（git 忽略）；`.gitignore`；`NEXT-SCORE-TEMPLATE.md`；本 README。
- **新登记的问题**：无（数据缺口写在本 README 与 summary.known_gaps；未改 `DEFECTS.md`）。
- **2026-12-27 QA 状态追补（D-112）**：slice186 / D-112 独立 QA **PASS（open P0/P1/P2=0）**（README §194、`after-slice186/audit-qa/QA-REPORT-slice186.md`、DEFECTS D-112 验收行）；D-112 的 8 条案例（002–009）status 改为 `fixed-verified`、qa_status=`pass` 并加两条 QA 证据引用；当时 D-111/113/114/115 仍 `registered`，held-out 标记（D053-CASE-013）未动。
- **2026-12-27 QA 状态追补（D-111）**：slice187 / D-111 独立 QA **PASS（open P0/P1/P2=0）**（README §196、`after-slice187/audit-qa/QA-REPORT-slice187.md`、DEFECTS D-111 验收行、RFC-2026-025；release `b5905a8a…5282b`、source `e6769030…334e`；accent 10/10、hairpin 12/12、extra 0、full 925/936=98.8248%、identity 928、missing 4、incomplete 4、wrong 3、predicted 932；Python 278/278、JVM 1995/1995；63 重放仅 p001-s03 变化）；D053-CASE-001 status 改为 `fixed-verified`、qa_status=`pass`，并新增 README §196 / QA-REPORT-slice187.md / RFC-2026-025 引用；D-113/114/115 当时仍 `registered`，held-out 标记（D053-CASE-013）未动。
- **2026-12-27 QA 状态追补（D-113）**：slice188 / D-113 独立 QA **PASS（open P0/P1/P2=0）**（README §198、`after-slice188/audit-qa/QA-REPORT-slice188.md`、DEFECTS D-113 验收行、RFC-2026-026；release `da961af8…0a0c`、source `b09f198c…eed50`；tuplet full 184→185、incomplete 4→3（余 p003-T25/T34、p005-T09）、full 926/936=98.9316%、identity 929、matched 932、missing 4（other_mark）、wrong 3、extra 0、predicted 932；63 重放仅 p001-s01 变化，新增 n064 C4、measure warning +1；Python 291/291、JVM 1995/1995）；D053-CASE-010 status 改为 `fixed-verified`、qa_status=`pass`，并新增 README §198 / QA-REPORT-slice188.md / RFC-2026-026 引用；D-114/115 当时仍 `registered`，held-out 标记（D053-CASE-013）未动。
- **2026-12-27 AI-CAL-009 truth 校准 + slice189 QA（D-114）**：AI-CAL-009 裁定 **D-114 为非产品缺陷**（marking truth 漏计 shared A3，group_noteheads 6→7、noteheads_per_event [3,2,2]、total 7；p003/p005 truth 与 all-pages summary 更新，lock 不改）；slice189 独立 **QA PASS 52/52（open P0/P1/P2=0）**（README §200/§201、`after-slice189/AI-CAL-009-ADJUDICATION.md`、`AI-CAL-009-d114-truth-amendment.json`、`after-slice189/audit-qa/QA-REPORT-slice189.md`、DEFECTS D-114 验收行）；重评分 full 929/936（99.2521%）、tuplet 188/188、incomplete 0、identity 932、matched 932、missing 4（other_mark）、wrong 3（ornament slash）、extra 0、predicted 932；R228 预测与锁前 visible-full 事件真值全等（p002-s03 100/100、p004-s02 99/99）。D053-CASE-011/012/013 改为 `fixed-verified`、qa_status=`pass`，纠正 printed_fact/fix/model_error/generality 并加 §200/§201、AI-CAL-009、QA-REPORT-slice189 引用；D-115 仍 `registered`，held-out 标记（D053-CASE-013）未动。
- **下一轮**：每次 truth 更新/每段收尾先跑写入再跑 `--check`；若主线补事件 bbox 或接第二本谱，按
  `NEXT-SCORE-TEMPLATE.md` 接入并重算覆盖与 summary。
- **复验**：写入后重跑一次，`training-data` 下 2049 个文件逐文件 shasum 前后完全一致；随后 `--check` exit 0（输出见 §1）。
- **边界**：只写 `docs/recognition-v2.1/training-data/**`；未改 truth、识别代码、阈值/权重、契约、lock
  名单；未训练模型；未 git commit。
