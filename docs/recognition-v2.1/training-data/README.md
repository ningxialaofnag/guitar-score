# D-053 训练数据 v2（配图 + 坐标/框 + 错题本 + 防漂移 + 新谱模板）

> **计划出处**：用户 2026-12-27 新指示（训练数据线、唯一 running 缺陷 D-053）。边界不变：只写
> `docs/recognition-v2.1/training-data/**`；truth、识别代码、阈值/权重、契约、留出集名单只读；不训练模型。
> **当前判断**：本数据 v2 可用于**标记裁图分类/检测（936 个有框样本）**、**事件字段分类**与**部分音符点定位**
> （page_x 85.11%、page_y 30.12%），**还不是完整微调集**：事件级真值框为 0、503 个事件无坐标、只有 15 页/63 系统
> 一本谱。详见 §8；不要据此写“已可用于微调”。

## 0. 一眼看数（验收锚点）

| 项目 | 数值 |
|---|---:|
| 系统样本 | 63（train 53 / heldout 10） |
| 事件真值 | 3377（train 2884 / heldout 493） |
| 标记真值 | 936（train 811 / heldout 125） |
| 标记配图率（整页可定位 / archive 裁片 / page_bbox） | **936/936 = 100%** |
| 标记 archive 小图 | 936 个（`page_bbox_px` 外扩 8 px 上下文窗口） |
| 音符横坐标 `page_x` | **2874/3377 = 85.11%**（2695 `x_pixel` + 179 `x_center_a/b` 均值） |
| 音符纵坐标 `page_y` | **1017/3377 = 30.12%** |
| 音符同时有 `page_x`+`page_y` | **1017/3377 = 30.12%** |
| 音符真值**方框** `page_bbox_px` | **0/3377 = 0.00%**（truth 无事件框；不造框） |
| 音符上下文小图（非 bbox） | 1017 个（64×64 窗口，居中于 `page_x/page_y`，radius 32 px） |
| 完全无像素坐标的事件 | 503/3377 = 14.89% |
| 错题本条目 | **20**（fixed-verified 19 / registered 1 / pending 0；其中 1 条属 held-out，`train_eligible=false`） |
| 整页原图归档 | 15 页（2380×3368，sha256 逐张核对） |
| archive 文件数 / 大小 | 1994 个（15 页 + 936 标记裁片 + 1017 事件上下文小图 + 26 案例裁片），约 39 MB，**git 忽略** |
| 生成文件（--check 检查） | 2059（63 样本 + summary + cases + 1994 archive） |

数据目录总文件（含脚本/README/模板/.gitignore）2063 个，其中 git 跟踪的仅是 JSON、README 与脚本。

## 1. 产物与命令

```
docs/recognition-v2.1/training-data/
├── README.md                        # 本文件
├── NEXT-SCORE-TEMPLATE.md           # 下一本谱一页照抄清单
├── export_d053_training.py          # 确定性导出 + --check（只检查不写）
├── .gitignore                       # archive/ 不进 git
├── cases/
│   └── d053-cases.jsonl             # 20 条错题本/活跃规则（1 条 held-out，见 §4）
├── d053/
│   ├── summary.json                 # 总数、覆盖率、校验、文件 sha256、267 个源 sha256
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
checked_files=2059: system_samples=63 (train=53, heldout=10), cases=20, summary=1, archive pages=15, marking_crops=936, event_context_patches=1017, case_crops=26
summary_sha256=2cf26f018e2737cd753bc8dde04f48e1be0cee03a7c0c6c621c9cd317e4a8292
```

- 写入后再 `--check` 已通过；README 编辑不影响受管文件（受管 2059 个文件不含 README/脚本/模板）。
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
  - `page_x`=2874/3377（2695 个 `x_pixel` + 179 个 `x_center_*` 均值），`page_y`=1017/3377；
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
| 事件 `page_x` | 2874/3377 | 85.11% | 2695 `x_pixel` + 179 读者 x 中心 |
| 事件 `page_y` | 1017/3377 | 30.12% | 原 truth 只有 1017 个带 `y_pixel` |
| 事件 `page_x`+`page_y` | 1017/3377 | 30.12% | 均有 64×64 上下文小图 |
| 事件 `page_bbox_px` | 0/3377 | 0.00% | truth 没有事件框；拒绝捏造 |
| 事件上下文小图 | 1017/3377 | 30.12% | 窗口不是 bbox |
| 事件完全无像素坐标 | 503/3377 | 14.89% | null + reason |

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

- 20 行 JSONL（每行一个 `d053.regression-case/1.0` 对象）；生成文件 sha256 见 §5。
- 每条字段：`case_id, title, case_type(corpus_case|active_rule), defect_ids, related_slices, rfc, category,
  status, status_detail, qa_status, generality(A/B/C), generality_reason, printed_fact, standard_answer
  {summary, truth_items}, model_error, fix_one_line, system_ids, page_numbers, marking_ids, related_marking_ids,
  measures, split, train_eligible, heldout_policy, evidence_crops[{path,sha256,size_px,source_path,source_sha256}],
  evidence_crop_paths, truth_refs, report_refs`。
- 案例裁片：26 个原 AI-CAL / after-slice191/slice192/slice193 证据裁片复制到 `archive/d053/cases/`（sha256 入库），案例内保留原 evidence 路径+sha。
- **状态如实**（依据 `docs/DEFECTS.md`、`README §190.3`、`§193`、`§194`、`§196`、`§198`、`§200`、`§201`、`§203`、`§204`、`§206`、`§208`、`§210`、`§211`、`§212`、`§213`、`§214`、`§215`、`§216`、`§217`、`§218`、
  `after-slice186/DEV-REPORT.md`、`after-slice187`/`after-slice188`/`after-slice189`/`after-slice190`/`after-slice191`/`after-slice192`/`after-slice193`/`after-slice194` QA 报告、
  AI-CAL-009 / AI-CAL-010 / AI-CAL-011 / AI-CAL-012 / AI-CAL-013 裁定与 amendment、`RFC-2026-015`、`RFC-2026-024`..`RFC-2026-028`；
  `PROGRESS-PLAN.md` 顶部与 `PROGRESS-HISTORY.md` 滚动归档已含 D-111..D-120 的历史条目，最新事实仍以本 README、`DEFECTS.md` 与 QA 报告为准）：
  - **D-111（slice187）**：`status=fixed-verified`，`qa_status=pass` —— slice187 dev 已交付 + **独立 QA PASS，
    open P0/P1/P2=0**（source `e6769030…334e`、release `b5905a8a…5282b`、RFC-2026-025；accent 10/10 full、
    hairpin 12/12 full、extra 0、full 925/936（98.8248%）、identity 928、missing 4、incomplete 4、wrong 3、
    predicted 932；Python 278/278、JVM 1995/1995；证据 README §196、
    `artifacts/after-slice187/audit-qa/QA-REPORT-slice187.md`、`DEFECTS.md` D-111 验收行）。
  - **D-112（slice186）**：`status=fixed-verified`，`qa_status=pass` —— slice186 dev 已交付 + **独立 QA PASS，open P0/P1/P2=0**（source `0dc95fd6…50fc`、release `01833d54…f432`；证据 README §194、`artifacts/after-slice186/audit-qa/QA-REPORT-slice186.md`、`DEFECTS.md` D-112 验收行）。
  - **D-113（slice188 被 AI-CAL-010 推翻，保持 `registered`，`superseded_by=AI-CAL-010`）**：`status=registered`，`qa_status=null` —— AI-CAL-010 推翻 AI-CAL-004：p002-T02 truth 为 **6 个符头**，F4 与 A3 之间的方块是第二声部二分休止符（坐 C4 加线、与同列 TAB 方块休止符同形），不是符头；D-113 回填 `n064` 是误报；**slice191 已回退并由 D-117 闭环（D-117 独立 QA PASS，见 D053-CASE-017）**。案例 `note` 写明上述来龙去脉；slice188 QA PASS（基于旧 truth 7）已失效。证据 README §204/§206、`artifacts/after-slice191/AI-CAL-010-ADJUDICATION.md`、`AI-CAL-010-p002-t02-truth-amendment.json`、`DEFECTS.md` D-113/D-117。
  - **D-117（slice191）**：`status=fixed-verified`，`qa_status=pass` —— slice191 独立 QA PASS，open P0/P1/P2=0（4 个信息项 lead 裁定非产品缺陷）；release `4b970a3b…b198`、source `9a26aa32…bbcdc`、truth 936（p002-T02=6、p001-s01 rev3 68 events、全系统事件 3359）；marking 932/936、tuplet 188/188 full、incomplete 0；事件级 p001-s01 68/68 full；63 重放 13/13 只 p001-s01 变（删 n064、加 r004/r005/r006，66→68）；真 App 15/15 READY/SAVED、63/63 HTTP200；Python 298/298、JVM 1995/1995；证据 README §206、`artifacts/after-slice191/audit-qa/QA-REPORT-slice191.md`、`DEFECTS.md` D-117 验收行、RFC-2026-028。
  - **D-114（slice189 / AI-CAL-009）**：`status=fixed-verified`，`qa_status=pass` —— **AI-CAL-009 裁定为非产品缺陷（marking truth 漏计 shared A3，计数 6→7）；非产品代码修复**；slice189 独立 QA PASS 52/52，open P0/P1/P2=0；full 929/936（99.2521%）、tuplet 188/188 full、incomplete 0（R228 预测与锁前 visible-full 事件真值 p002-s03 100/100、p004-s02 99/99 全等）；证据 README §200/§201、`artifacts/after-slice189/AI-CAL-009-ADJUDICATION.md`、`AI-CAL-009-d114-truth-amendment.json`、`artifacts/after-slice189/audit-qa/QA-REPORT-slice189.md`、`DEFECTS.md` D-114 验收行。**不是产品代码修复**。
  - **D-115（slice190）**：`status=fixed-verified`，`qa_status=pass` —— slice190 dev 已交付 + **独立 QA PASS，open P0/P1/P2=0**（QA190-INFO-01 为候选切换流程信息项、非产品缺陷；release `f8eb8d06…50cd`、source `3491ad7d…6748`、truth 936 未变、RFC-2026-027；ornament 35/35 full（wrong 0）、full 932/936（99.5726%）、identity 932、matched 932、missing 4（other_mark）、incomplete 0、wrong 0、extra 0、predicted 932；63 重放仅 p001-s02 n012 / p011-s05 n039 / p013-s05 n001 各 1 字段 grace_slash false→true；Python 297/297、JVM 1995/1995；证据 README §203、`artifacts/after-slice190/audit-qa/QA-REPORT-slice190.md`、`DEFECTS.md` D-115 验收行）。
  - **D-118（slice192）**：`status=fixed-verified`，`qa_status=pass` —— slice192 独立 QA PASS，open P0/P1/P2=0（4 个信息项 lead 裁定非产品缺陷）；release `cb048dde…7b51`、source `ebb9b1c6…91d5`、truth 3377 events（visible-full 3204 + p000 173）、marking 936；事件级 3377/3377 full（missing/extra/mismatch 0）、标记级 932/936（99.5726%）、tuplet 188/188 full、incomplete 0、missing 4（other_mark）、wrong 0、extra 0；63 重放只 8 系统变、55 份逐字节同，+18 voice2 half rest（AI-CAL-012/013，21 个全认）；真 App D053-QA192 15/15 READY/SAVED、63/63 HTTP200；Python 302/302、JVM 1995/1995；证据 README §212、`artifacts/after-slice192/audit-qa/QA-REPORT-slice192.md`、`DEFECTS.md` D-118 验收行、RFC-2026-028。
  - **D-119（slice193）**：`status=fixed-verified`，`qa_status=pass` —— slice193 独立 QA PASS，open P0/P1/P2=0（6 个信息项 lead 裁定非产品缺陷）；release `101bbdda…2e6f`、source `ba164cdc…8afd`（50,986,976 B）、truth 3377 events / marking 936；事件级 3377/3377 full（missing/extra/mismatch 0）、标记级 **936/936（100.0000%）**、identity 936、missing/incomplete/wrong/extra 0、other_mark 32/32（28→32：p005-T55、p006-T04、p015-T09、p015-T29）、tuplet 188/188 full、ornament 35/35、barline 210/210、slur 62/62、tie 18/18；63 重放只 4 系统（p004-s04、p005-s01、p014-s01、p014-s03）各 +1 glissando complete、59 份逐字节同、events 不变 3377；真 App D053-QA193 15/15 READY/SAVED、63/63 HTTP200、live=重放；Python 304/304、LOCK 2/2、JVM 1995/1995；证据 README §215、`artifacts/after-slice193/audit-qa/QA-REPORT-slice193.md`、`DEFECTS.md` D-119 验收行、RFC-2026-015。（**D-120** 已在 slice194 修复并 QA PASS，见下。）
  - **D-120（slice194）**：`status=fixed-verified`，`qa_status=pass` —— slice194 独立 QA PASS，open P0/P1/P2=0（6 个信息项 lead 裁定非产品缺陷；既有 QA194-INFO-06 → lead 新登记 **D-121**）；dev 交付 commit `102c0e78c`、QA PASS 记账 `fcde8d1ac`（HEAD）；source `919c31e7…8f1b`、release `d7e6cb64…7ba7`（50,986,976 B）；只改 `observation_producer.detect_glissando_observations`：事件字形 bbox 先于规则去除（防字形桥接）；新增 `_flat_horizontal_rule`、`_long_rule_mask` 返回真 bool 掩码（竖向 `rect(1, round(2.2·sp))` open 全保留；横向 `rect(round(1.3·sp),1)` open 仅保留整段上下墨边界极差 ≤1px、中位厚度 ≤max(3,0.30·sp)、open 块高 ≤max(2,round(0.25·sp)) 的连通块再各扩 1px）；调用处 `mask[rule_pixels]=0` 真 bool 索引；纯像素几何、无 page/system/truth 硬编码；+2 单测；D-120 真实修复对照：旧 `mask[ext]=0` uint8 no-op 只清第 0/1 行（3,712px）→ 新 bool 去除 **247,346px**（竖 193,417 63/63 + 扁平细横 53,929 51/63），33 条既有 glissando bbox 被删 ink 0；**R234 与 R233 63/63 line_result_json 逐字节相同**（changed_systems=[]）、glissando 33（complete 31 + open 2）、accidental 12、uncertainties 307、events 3377；事件级 3377/3377 full、标记级 936/936 full（100.0000%；other_mark 32/32、tuplet 188/188、ornament 35/35、barline 210/210、slur 62/62、tie 18/18）、held-out 493/493 + 125/125、train 2884/2884 + 811/811（truth 不变）；Python 306/306、LOCK 2/2、JVM 1995/1995；真 App D053-QA194 15/15 READY/SAVED、63/63 HTTP200、live=重放=slice193 QA live 逐字节、保存 XML 16/16=slice193 QA、重开 1/28 页；清理 success；冻结 144/144；证据 README §218、`artifacts/after-slice194/audit-qa/QA-REPORT-slice194.md`、`DEFECTS.md` D-120 验收行、RFC-2026-015。**D-121**（既有 reader 几何，未修）只登记、无案例。
  - `pending=0`；slice186 仍生效的 5 条规则与 D-120 的像素规则以 `case_type=active_rule` 收录，同样标 `fixed-verified` + `qa_status=pass`（QA PASS 依据同上）。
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
| D053-CASE-010 | D-113 | tuplet（AI-CAL-010 truth 6；slice188 被推翻） | registered | C | 1（p002-T02） |
| D053-CASE-011 | D-114 | tuplet（AI-CAL-009 truth 7） | fixed-verified | A | 1（p003-T25） |
| D053-CASE-012 | D-114 | tuplet（AI-CAL-009 truth 7） | fixed-verified | A | 1（p003-T34） |
| **D053-CASE-013** | **D-114** | tuplet（AI-CAL-009 truth 7） | fixed-verified | A | 1（p005-T09）— **held-out p004-s02** |
| D053-CASE-014 | D-115 | ornament slash | fixed-verified | B | 1（p002-T32） |
| D053-CASE-015 | D-115 | ornament slash | fixed-verified | B | 1（p012-T50） |
| D053-CASE-016 | D-115 | ornament slash | fixed-verified | B | 1（p014-T85） |
| D053-CASE-017 | D-117 | rest_half / tuplet（AI-CAL-010/011） | fixed-verified | C | 1（p002-T02） |
| D053-CASE-018 | D-118 | rest_half / voice2 half rest（AI-CAL-012/013，21 处） | fixed-verified | C | —（事件级 21 rests；marking truth 不变） |
| D053-CASE-019 | D-119 | other_mark / glissando（slice193） | fixed-verified | A | 4（p005-T55、p006-T04、p015-T09、p015-T29） |
| D053-CASE-020 | D-120 | other_mark / glissando（slice194 规则去除真生效；输出不变） | fixed-verified | A | —（active_rule；split=generic，无 truth 标签增量） |

- 通用性：A=8、B=9、C=3。C 是 D-113/D-117/D-118 的“扁平方块是 voice2 二分休止符而非符头”（本谱特有排印/同形 TAB 陷阱）；D-114 的 A 是“共享符头在 tuplet 计数中按声部事件分别计入”的通用 truth 标注口径（不是产品规则）；D-119 的 A 是中心弦像素几何回退（通用判据，无 page/system/truth 特判）；D-120 的 A 是字形先遮 + 真 bool 掩码 + 扁平细横线判据（纯像素几何、无 page/system/truth 硬编码，R234=R233 输出不变）；其余理由逐条写在各条
  `generality_reason`。
- **Held-out 警告**：`D053-CASE-013` 的 `system_id=p004-s02` 属 lock 的 held-out；该条
  `split=heldout, train_eligible=false, heldout_policy=HELDOUT-ONLY-NO-TRAIN`。训练前必须过滤
  `train_eligible=true`（19 条）；**不得拿该案例训练/调参/当“改到通过为止”的尺子**。
  `summary.json.cases.heldout_case_ids=["D053-CASE-013"]`。`D053-CASE-020` 是 `active_rule` 且 `split=generic`（无系统、无 truth 标签增量，不属 held-out；`train_eligible=true`）。
- `standard_answer.truth_items` 直接取自冻结 marking truth（不重写历史结论；单条案例带完整 truth item，
  D-112 三案带全部 68 条 truth items）。

## 5. 真值核对与 sha256 溯源

- 63 系统事件真值：51 个 `truth-*-visible-full.json` + 4 个 p000 `truth-p000-fields.json` +
  `truth-p000-s<NN>-rhythm.json` 合并 + 8 个 R203 后合并的 `truth-*-visible-full.json`；**当前 3377 events**
  （AI-CAL-011 p001-s01 65→68；AI-CAL-012 p013-s03 81→84、p013-s04 71→75、p013-s05 68→69；AI-CAL-013 p001-s02 71→74、p001-s03 73→74、p001-s04 59→61、p014-s01 54→56、p014-s04 31→33；共 +21 voice2 half rests）。
  R203/R204 aggregate 是锁定时快照（63 id、3356 events、12 字段核对）；与当前 truth 的逐系统差异是 **9 个系统**
  （p001-s01 +3、p001-s02 +3、p001-s03 +1、p001-s04 +2、p013-s03 +3、p013-s04 +4、p013-s05 +1、p014-s01 +2、p014-s04 +2；合计 +21，全部在 train）；
  `summary.validation.current_event_total=3377`、`lock_recorded_event_total=3356`、
  `event_counts_match_lock_recorded=false`、`per_system_event_count_mismatches` 如实列出这 9 个系统并如实留档。
  lock hash 规则重算一致（10 held-out / 53 train）。
- 标记真值：15 页 936 条；按 `app_system_ids[item.system-1]` 路由，逐系统条数 = lock（811/125/936）。
  未导出的候选：unresolved 2 + excluded 19（936+2+19=957），未当标签。AI-CAL-010 只改 p002-T02 的计数
  （7→6）与 `count_note`，条目数仍 936；p002 marking truth 当前 sha `6ee246764f7b675a391a3a0465e75bb61cf2a56eeb51840b3dfb2009b22de1d3`。
- **2026-12-27 AI-CAL-009（slice189）truth 校准**：p003-T25 / p003-T34 / p005-T09 的 `group_noteheads` 6→7、
  `noteheads_per_event` [2,2,2]→[3,2,2]、`total_noteheads` 6→7（首列 shared A3 符头）；p003 marking truth
  sha `d1d10bc8…8371`→`5e03a8f581669f6c12b301eba219a6d48a21d404de763e2ee62f4760cf7da122`，p005 marking truth
  sha `75809b08…30b9`→`35516fca87d1f105f24b9cddeb15f2f002713be5b8c0fbcbe162d3b4a84a39fe`，all-pages summary
  sha `6c350e93…4305`→`7bb2ced2474bfd65a5a98016165c123d7f2a784a887a6ad235ed7981e433ba5e`。
- **2026-12-27 AI-CAL-010（slice191）truth 改判**：p002-T02 首列 F4/A3 之间扁平方块改为第二声部二分休止符
  （坐 C4 加线、TAB 同形）；`group_noteheads` 7→6、`noteheads_per_event` [3,2,2]→[2,2,2]、`total_noteheads` 7→6；
  p002 marking truth sha `ea61b127…fbcb`→`6ee246764f7b675a391a3a0465e75bb61cf2a56eeb51840b3dfb2009b22de1d3`，
  all-pages summary sha `7bb2ced2…ba5e`→`59ab1f1c2d9a66b51b48e1599eaf4b9380deefd636faea0020dd941df4b459b2`。
  AI-CAL-004 被推翻；D-113 产品回填 n064 变误报；新登记 **D-117**。事件 truth 在该 commit 未改。
- **2026-12-27 AI-CAL-011（slice191）事件 truth rev3**：`truth-p001-s01-visible-full.json` sha
  `47c62698…9850`→`2e0fc6d5d70cef1884e89dadb07d92897ba1cc013d7a3c17b04df2c6cb21ccbe`；补 3 个 voice2 half rest
  （m2 列2 / m3 列2 / m4 列1，onset 0、duration 2），65→68 events、visible_rests 3→6；事件分母 3356→3359（后经 AI-CAL-012/013 累计到 3377）。
  `truth-p001-s01-visible-full.json` 的 `event_truth` 记录 `lock_recorded_events=65`、`current_truth_events=68`、
  `matches_lock_recorded_events=false` 与 post-lock 说明；新 3 个 rest 带 `x_pixel`；21 个 post-lock rest 均带 x_pixel，当前 page_x 2874/3377=85.11%。
- **2026-12-27 AI-CAL-012（slice192）事件 truth**：p013-s03 81→84（+3，sha `294b91cf…b3ef`→`7f47e3bb…43e5`）、p013-s04 71→75（+4，`faeb85c4…0589`→`fd00b7c0…f5ac`）、p013-s05 68→69（+1，`b45e8992…5df7`→`f8d2ee17…a2fb`）；各补 voice2 half rest（onset 0、duration 2）；visible-full 3186→3194、总 3359→3367；marking truth 不变（936）。
- **2026-12-27 AI-CAL-013（slice192）事件 truth**：p001-s02 71→74（+3）、p001-s03 73→74（+1）、p001-s04 59→61（+2）、p014-s01 54→56（+2）、p014-s04 31→33（+2）；总 3367→3377；至此 9 系统 21 个方块全判 voice2 half rest（p001-s01 3 个为 AI-CAL-011）；marking truth 仍 936；D-118 由 slice192 修复并经独立 QA PASS（release `cb048dde…7b51`、source `ebb9b1c6…91d5`）。
- **lock 未改**（`62ac6e01…2299b`）：`sources.marking_truth_summary_sha256` 仍是锁定时 `6c350e93…4305`；
  `summary.validation.marking_summary_sha256` 记当前 `59ab1f1c…b459`、
  `marking_summary_matches_lock_recorded_sha=false`，同时 `event_counts_match_lock_recorded=false` 如实记录
  post-lock truth 更新；导出读当前 truth。AI-CAL-009/010/011/012/013 是 truth 校准；slice192 另交付 D-118 产品修复。阈值/权重、契约、held-out 名单未改。
- **关键文件 sha256（当前）**：

| 文件 | sha256 |
|---|---|
| `HELDOUT-LOCK-D053.json` | `62ac6e010c55a239636ef868cdb180a48f0b65a4c01338c9a3305fa16a62299b` |
| aggregate r203 | `3701f480cc6ff4891ae85397886bc4f1f85dfca8257256d3e21bc1bf90fb2292` |
| aggregate r204 | `b13e4d6c10c897eebd4bbfbf9f188329645252b50ec2ca5b4da1ff0d964bbd60` |
| marking summary | `59ab1f1c2d9a66b51b48e1599eaf4b9380deefd636faea0020dd941df4b459b2` |
| `truth-p001-s01-visible-full.json`（rev3, 68 events） | `2e0fc6d5d70cef1884e89dadb07d92897ba1cc013d7a3c17b04df2c6cb21ccbe` |
| `truth-p002-marking.json`（AI-CAL-010） | `6ee246764f7b675a391a3a0465e75bb61cf2a56eeb51840b3dfb2009b22de1d3` |
| source-page-manifest | `ea612776723c38361547a628e5ef3ffadf70d1cb4538e01aa74a82c1902c9ede` |
| `export_d053_training.py` | `041acc15437c8035eecb39b7f89595ea0378e8f941d539d949335294b1632f93` |
| `d053/summary.json` | `2cf26f018e2737cd753bc8dde04f48e1be0cee03a7c0c6c621c9cd317e4a8292` |
| `cases/d053-cases.jsonl` | `8a98a0e87614fa04febc86681dea6a0b2cb4dc10a1b0ee7bd0d73c43cb982d43` |

- `summary.json.sources` 共 **267** 条 `{path,sha256,role}`（lock、2 aggregate、marking summary、15 标记真值、
  p000 音高/节奏、59 visible-full、16 合并 constituent、15 整页原图、source-page-manifest、63 R203 manifest、
  63 R203 crop、26 案例证据裁片），`files.train/heldout` 记录 63 个样本的 path+sha；`cases.sha256` 记录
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

1. **事件级没有真值框**（0/3377）；只有点坐标（page_x 85.11%、page_y 30.12%），`page_bbox_px` 全 null。
   1017 个 context patch 是 64×64 上下文窗，不是框；**不能拿它当检测框训练事件检测**。
2. **503/3377 事件完全无坐标**（包括 p000 四系统 173 + 六个 merged 系统 330）；p013 的 179 个只有读者 x 中心
   （`page_x` 取两读者均值，无 y）。无坐标者全部 null + reason。
3. **图/框现状**：标记级 936/936 有整页图 + 真值框 + 裁片（18 类）；事件级 1017 有 x+y 上下文小图，
   无事件框。若要做事件框检测，需要主线在 truth 侧另行产出事件 bbox（数据线不补造，见 README §2.2）。
4. **只有一本谱**：15 页 / 63 系统 / 3377 事件 / 936 标记；不是多本泛化集。下一本需走 §6 模板，现有
   held-out 10 系统不可改，也不可拿这 10 个当训练/调参。
5. **不是整行转写微调集**：事件 12 字段虽有 3377 条，但无事件框、无多本谱、无完整符号级全图标注（TAB 侧排除）；
   可用于**标记分类/检测（936 框）**与**事件字段分类/部分点定位**，不能声称“已可用于微调”或“直接训练
   端到端整行转写”。
6. **案卷状态**：20 条案例中 fixed-verified 19（D-111 slice187、D-112 slice186、D-114 AI-CAL-009 非产品缺陷 truth 校准 + slice189 QA PASS 52/52、D-115 slice190 QA PASS、D-117 slice191 QA PASS 13/13、D-118 slice192 QA PASS 21 个 voice2 half rest、D-119 slice193 QA PASS 4 条 other_mark glissando、other_mark 32/32、标记 936/936、D-120 slice194 QA PASS 长竖/横线去除真生效且输出不变），**registered 1**（D-113 被 AI-CAL-010 推翻，`superseded_by=AI-CAL-010`；slice191 回退 n064 并由 D-117 闭环）；D-121（既有 reader FULL 模式 page-8 left_finger 框右缘超出页面，QA194-INFO-06，未修）只登记、无案例；D-113 的 slice188 QA PASS 基于旧 truth 7 已失效；本数据不改
   任何识别链路或 truth，不能把错题本当成修复验收。
7. **PROGRESS-PLAN / PROGRESS-HISTORY**：`PROGRESS-PLAN.md` 顶部只保留最近三段，`PROGRESS-HISTORY.md` 滚动归档已含 §192 起的历史摘要（D-111..D-120 涉及条目）；D-111 依据 `DEFECTS.md`/README §196/QA-REPORT-slice187/RFC-2026-025，D-112 依据 `DEFECTS.md`/README §193/§194/DEV-REPORT/QA-REPORT-slice186/RFC-2026-024，D-113 依据 `DEFECTS.md`/README §204/§206/AI-CAL-010（slice188 §198 已被推翻），D-114 依据 `DEFECTS.md`/README §200/§201/AI-CAL-009-ADJUDICATION/AI-CAL-009-d114-truth-amendment/QA-REPORT-slice189，D-115 依据 `DEFECTS.md`/README §203/QA-REPORT-slice190/RFC-2026-027，D-117 依据 `DEFECTS.md`/README §206/QA-REPORT-slice191/RFC-2026-028/AI-CAL-010+011 amendment，D-118 依据 `DEFECTS.md`/README §208/§210/§211/§212/AI-CAL-012+013 amendment/QA-REPORT-slice192/RFC-2026-028，D-119 依据 `DEFECTS.md`/README §213/§214/§215/QA-REPORT-slice193/RFC-2026-015，D-120 依据 `DEFECTS.md`/README §216/§217/§218/QA-REPORT-slice194/RFC-2026-015。
8. R203 aggregate 仍把 8 系统写为 `rhythm_voice_only`；R204 及当前 truth 已给其 12 字段独立真值；
   样本内并列 `aggregate_r203_truth_class` / `aggregate_r204_truth_class`，不删历史差异。

## 9. 本轮记录（2026-12-27 v2）

- **计划出处**：用户 2026-12-27 新指示（训练数据线 v2：配图+补框 / 错题本 / 自动重跑防漂移 / 下一本谱接入模板）。
- **完成项**：`export_d053_training.py` v2（图/框/坐标/`--check`/cases 生成）；63 样本重导出（schema 2.0）；
  `cases/d053-cases.jsonl` 18 条；`d053/summary.json`（coverage/geometry_validation/cases/archive/sources）；
  `archive/d053` 1985 文件（git 忽略）；`.gitignore`；`NEXT-SCORE-TEMPLATE.md`；本 README。
- **新登记的问题**：无（数据缺口写在本 README 与 summary.known_gaps；未改 `DEFECTS.md`）。
- **2026-12-27 QA 状态追补（D-112）**：slice186 / D-112 独立 QA **PASS（open P0/P1/P2=0）**（README §194、`after-slice186/audit-qa/QA-REPORT-slice186.md`、DEFECTS D-112 验收行）；D-112 的 8 条案例（002–009）status 改为 `fixed-verified`、qa_status=`pass` 并加两条 QA 证据引用；当时 D-111/113/114/115 仍 `registered`，held-out 标记（D053-CASE-013）未动。
- **2026-12-27 QA 状态追补（D-111）**：slice187 / D-111 独立 QA **PASS（open P0/P1/P2=0）**（README §196、`after-slice187/audit-qa/QA-REPORT-slice187.md`、DEFECTS D-111 验收行、RFC-2026-025；release `b5905a8a…5282b`、source `e6769030…334e`；accent 10/10、hairpin 12/12、extra 0、full 925/936=98.8248%、identity 928、missing 4、incomplete 4、wrong 3、predicted 932；Python 278/278、JVM 1995/1995；63 重放仅 p001-s03 变化）；D053-CASE-001 status 改为 `fixed-verified`、qa_status=`pass`，并新增 README §196 / QA-REPORT-slice187.md / RFC-2026-025 引用；D-113/114/115 当时仍 `registered`，held-out 标记（D053-CASE-013）未动。
- **2026-12-27 QA 状态追补（D-113）**：slice188 / D-113 独立 QA **PASS（open P0/P1/P2=0）**（README §198、`after-slice188/audit-qa/QA-REPORT-slice188.md`、DEFECTS D-113 验收行、RFC-2026-026；release `da961af8…0a0c`、source `b09f198c…eed50`；tuplet full 184→185、incomplete 4→3（余 p003-T25/T34、p005-T09）、full 926/936=98.9316%、identity 929、matched 932、missing 4（other_mark）、wrong 3、extra 0、predicted 932；63 重放仅 p001-s01 变化，新增 n064 C4、measure warning +1；Python 291/291、JVM 1995/1995）；D053-CASE-010 status 改为 `fixed-verified`、qa_status=`pass`，并新增 README §198 / QA-REPORT-slice188.md / RFC-2026-026 引用；D-114/115 当时仍 `registered`，held-out 标记（D053-CASE-013）未动。
- **2026-12-27 AI-CAL-009 truth 校准 + slice189 QA（D-114）**：AI-CAL-009 裁定 **D-114 为非产品缺陷**（marking truth 漏计 shared A3，group_noteheads 6→7、noteheads_per_event [3,2,2]、total 7；p003/p005 truth 与 all-pages summary 更新，lock 不改）；slice189 独立 **QA PASS 52/52（open P0/P1/P2=0）**（README §200/§201、`after-slice189/AI-CAL-009-ADJUDICATION.md`、`AI-CAL-009-d114-truth-amendment.json`、`after-slice189/audit-qa/QA-REPORT-slice189.md`、DEFECTS D-114 验收行）；重评分 full 929/936（99.2521%）、tuplet 188/188、incomplete 0、identity 932、matched 932、missing 4（other_mark）、wrong 3（ornament slash）、extra 0、predicted 932；R228 预测与锁前 visible-full 事件真值全等（p002-s03 100/100、p004-s02 99/99）。D053-CASE-011/012/013 改为 `fixed-verified`、qa_status=`pass`，纠正 printed_fact/fix/model_error/generality 并加 §200/§201、AI-CAL-009、QA-REPORT-slice189 引用；D-115 当时仍 `registered`，held-out 标记（D053-CASE-013）未动。
- **2026-12-27 QA 状态追补（D-115）**：slice190 / D-115 独立 QA **PASS（open P0/P1/P2=0；QA190-INFO-01 候选切换流程信息项、非产品缺陷）**（README §203、`after-slice190/audit-qa/QA-REPORT-slice190.md`、DEFECTS D-115 验收行、RFC-2026-027；release `f8eb8d06…50cd`、source `3491ad7d…6748`、truth 936 未变；ornament 35/35 full、wrong 0、full 932/936=99.5726%、identity 932、matched 932、missing 4（other_mark）、incomplete 0、wrong 0、extra 0、predicted 932；63 重放仅 3 个目标系统各 1 字段 grace_slash false→true；Python 297/297、JVM 1995/1995）；D053-CASE-014/015/016 改为 `fixed-verified`、qa_status=`pass`，并新增 README §203 / QA-REPORT-slice190.md / RFC-2026-027 引用；当时 16/16 案例固定验收，held-out 标记（D053-CASE-013）未动。
- **2026-12-27 AI-CAL-010/011 truth 校准（slice191）**：AI-CAL-010 改判 p002-T02 中间方块为 voice2 二分休止符（marking truth group_noteheads 7→6、noteheads_per_event [2,2,2]；p002 truth sha `6ee24676…e1d3`、marking summary sha `59ab1f1c…b459`）；AI-CAL-011 修订 `truth-p001-s01-visible-full.json` rev3（+3 voice2 half rest，65→68 events；sha `2e0fc6d5…ccbe`），事件总数 3356→3359；D-113 的 n064 回填是误报，D-113 案例回退为 `registered`/`qa_status=null` 并改写印刷事实/标准答案/模型错误/修法；新增 `D053-CASE-017`（D-117，当时 registered，marking_ids=[p002-T02]，5 张 after-slice191 证据裁片；随后 slice191 QA PASS 见下）；当时 cases 17 条，`cases.by_status` fixed-verified 15 / registered 2；lock 不改（recorded summary sha 6c35…、recorded 3356 events；validation 的 `marking_summary_matches_lock_recorded_sha`/`event_counts_match_lock_recorded` 均为 false 如实留档）。63 个样本全部因新增 `event_truth.lock_recorded_events/current_truth_events/matches_lock_recorded_events` 字段重导；受 truth 内容变更影响的是 p001-s01 事件 65→68，以及 p002-page marking truth sha（p001-s01..s04）。
- **下一轮**：每次 truth 更新/每段收尾先跑写入再跑 `--check`；若主线补事件 bbox 或接第二本谱，按
  `NEXT-SCORE-TEMPLATE.md` 接入并重算覆盖与 summary。
- **2026-12-27 slice191 / D-117 独立 QA PASS 状态追补**：D-117 案例 `D053-CASE-017` 改为 `fixed-verified` / `qa_status=pass`，`status_detail` 写入 slice191 独立 QA PASS（open P0/P1/P2=0；4 信息项 lead 裁定非缺陷）、release `4b970a3b…b198`、source `9a26aa32…bbcdc`、marking 932/936、tuplet 188/188、事件级 p001-s01 68/68、63 重放 13/13 只 p001-s01 变、真 App 15/15 READY/SAVED 63/63 HTTP200、Python 298/298、JVM 1995/1995；`related_slices` 加 slice191 dev / QA PASS，`rfc` 设 RFC-2026-028，`report_refs` 加 README §206、QA-REPORT-slice191、RFC-2026-028；`D053-CASE-010` 保持 `registered`、`qa_status=null`，新增 `superseded_by=AI-CAL-010` 与 `note`（slice191 已回退 n064 并由 D-117 闭环）；cases `by_status` = fixed-verified 16 / registered 1。
- **2026-12-27 slice192 / D-118 + AI-CAL-012/013（3377）**：AI-CAL-012 给 p013-s03/s04/s05 补 8 个 voice2 half rest（3359→3367）；AI-CAL-013 给 p001-s02/s03/s04、p014-s01/s04 补 10 个（3367→3377），21 个方块全认；D-118 案例 `D053-CASE-018`（fixed-verified / qa_status=pass，无 marking_ids，9 个 train 系统）；release `cb048dde…7b51`、source `ebb9b1c6…91d5`、slice192 QA PASS（open 0，4 信息项）；案例 18 条（fixed-verified 17 / registered 1；train_eligible 17 / heldout 1）；63 样本重导出（仅 9 个 truth 变化系统的样本变），`--check` exit 0（checked_files=2051，summary sha `6c1fc25f…15b`、cases sha `a092c263…41b7`）。
- **2026-12-27 slice193 / D-119（other_mark 936/936）+ D-120 登记**：slice193 独立 QA **PASS**（open P0/P1/P2=0；6 信息项 lead 裁定非产品缺陷）；`detect_glissando_observations` 新增 `_centre_chord_support` 中心弦像素回退，补回 4 条 other_mark glissando（p005-T55、p006-T04、p015-T09、p015-T29；28→32/32），R233 标记级 **936/936 full（100.0000%）**、事件级 **3377/3377 full**（truth 不变）；63 重放只 4 系统（p004-s04、p005-s01、p014-s01、p014-s03）各 +1 glissando complete、59 份逐字节同、events 不变 3377；release `101bbdda…2e6f`、source `ba164cdc…8afd`（50,986,976 B）、HEAD `118a3b9ec`；真 App D053-QA193 15/15 READY/SAVED、63/63 HTTP200、live=重放；Python 304/304、LOCK 2/2、JVM 1995/1995；证据 README §213/§214/§215、`artifacts/after-slice193/audit-qa/QA-REPORT-slice193.md`、RFC-2026-015。新增案例 `D053-CASE-019`（fixed-verified / qa_status=pass，marking_ids 4 条，4 个 train 系统，8 张 after-slice193 probe 证据裁片），案例 19 条（fixed-verified 18 / registered 1；train_eligible 18 / heldout 1）；**D-120**（`mask[ext]=0` uint8 no-op，未修）只登记、无案例。重导出后 `--check` exit 0：checked_files=2059、cases=19、case_crops=26、summary sha `52864e90…cc13c`、cases sha `d02484fd…3853`。
- **2026-12-27 slice194 / D-120（长竖/横线去除真生效；R234=R233 输出不变）**：slice194 独立 QA **PASS**（open P0/P1/P2=0；6 信息项 lead 裁定非产品缺陷，含既有 QA194-INFO-06 → lead 新登记 **D-121**）；只改 `observation_producer.detect_glissando_observations`（事件字形 bbox 先于规则去除；新增 `_flat_horizontal_rule`、`_long_rule_mask`；调用处 `mask[rule_pixels]=0` 真 bool 索引），纯像素几何、无 page/system/truth 硬编码；+2 单测；旧 `mask[ext]=0` uint8 no-op 3,712px → 新 bool 去除 **247,346px**（竖 193,417 63/63 + 扁平细横 53,929 51/63），33 条 glissando bbox 被删 ink 0；**R234 与 R233 63/63 line_result_json 逐字节相同**（changed_systems=[]）、glissando 33（31 complete + 2 open）、accidental 12、uncertainties 307、events 3377；事件级 3377/3377 full、标记级 936/936 full（other_mark 32/32、tuplet 188/188、ornament 35/35、barline 210/210、slur 62/62、tie 18/18）、held-out 493/493 + 125/125、train 2884/2884 + 811/811（truth 不变）；dev 交付 commit `102c0e78c`、QA PASS 记账 `fcde8d1ac`（HEAD）、source `919c31e7…8f1b`、release `d7e6cb64…7ba7`（50,986,976 B）；Python 306/306、LOCK 2/2、JVM 1995/1995；真 App D053-QA194 15/15 READY/SAVED、63/63 HTTP200、live=重放=slice193 QA live 逐字节、保存 XML 16/16=slice193 QA、重开 1/28 页；清理 success；冻结 144/144；证据 README §217/§218、`artifacts/after-slice194/audit-qa/QA-REPORT-slice194.md`、RFC-2026-015。新增案例 `D053-CASE-020`（active_rule / fixed-verified / qa_status=pass，split=generic，无 marking_ids、无 truth 标签增量、无案例裁片），案例 20 条（fixed-verified 19 / registered 1；train_eligible 19 / heldout 1；A=8/B=9/C=3）；**D-121**（既有 reader 几何，未修）只登记、无案例。重导出后 `--check` exit 0：checked_files=2059、cases=20、case_crops=26、summary sha `2cf26f01…8292`、cases sha `8a98a0e8…2d43`；63 个系统样本逐字节未变，archive 1994 文件未变（26 案例裁片）。
- **复验（slice194 后）**：写入后重跑一次，`training-data` 下 2063 个文件逐文件 shasum 前后完全一致（确定性）；随后 `--check` exit 0（checked_files=2059、cases=20、case_crops=26，输出见 §1）。
- **复验（slice193 后）**：写入后重跑一次，`training-data` 下 2063 个文件逐文件 shasum 前后完全一致（确定性）；随后 `--check` exit 0（checked_files=2059、cases=19、case_crops=26，输出见 §1）。
- **边界**：只写 `docs/recognition-v2.1/training-data/**`；未改 truth、识别代码、阈值/权重、契约、lock
  名单；未训练模型；未 git commit。
