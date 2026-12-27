# 下一本谱接入模板（一页照抄）

> 适用于训练数据线 v2（2026-12-27）。**不改** `HELDOUT-LOCK-D053.json` 的 10 个 held-out，不改 `d053/` 旧 split。
> 新谱另起独立目录 `<slug>`（例如 `classical-guitar-2`）。本页是清单，不是新的 truth/契约。

## 0. 先拍板

- `<slug>`：小写短横线，如 `score2`；新谱 id 前缀 `q` / `p` 等**不要与现有 `pNNN-sNN` 冲突**。
- 新谱锁定人、日期、truth 来源 PDF 的 sha256；写入新 lock 文件后才开始训练。
- 若只是往 D-053 这本书补页/补系统：**先经用户批准新建 lock v2**（旧 lock 留档），不要直接改现有 lock 或 held-out 名单。

## 1. 原图放哪（不进 git）

```text
docs/recognition-v2.1/training-data/archive/<slug>/pages/p001.png ... pNNN.png   # 原字节复制，2380×3368 同 D-053
docs/recognition-v2.1/training-data/<slug>/page-manifest.json                   # 进 git：path/sha256/width/height/page number
```
- 每张图 sha256 写进 manifest；不要重编码（保持原字节）。大图/裁片/事件小图全部放 `archive/<slug>/`。
- 若新谱渲染不是 2380×3368：在 manifest 记录实际宽高，且**所有 bbox 与 page 坐标都以同一张图为坐标系**；不要混用。
- `.gitignore` 保持忽略 `archive/`。

## 2. 标注格式（沿用现有 schema 2.0）

逐系统事件真值文件（建议沿用 D-053 的 evidence 布局，只读交付给导出脚本）：
`truth-<system_id>-visible-full.json`，每个系统一个：
- 必填 header：`system_id, page_number, truth_event_total, events`；
- `events[]` 每事件至少 12 字段：`measure_ordinal, kind(note|rest), type, duration, dots, onset, voice, grace,
  tuplet, step, alter, octave`；`duration/onset` 用字符串有理数（四分音符拍、小节局部起算）；
  `step/alter/octave` 在 rest 上为 null；`tuplet` 为 null 或 `{actual,normal}`；
- 有 `x_pixel/y_pixel` 就原样记（逐系统裁图坐标）；没有就缺省，**不要补 0/不要造坐标/不要造 bbox**；
- 其余真值字段（pitch、column_ordinal、shared_notehead、tie 等）有就保留；未裁定字段在
  `not_adjudicated_fields` 明示。

逐页标记真值：`truth-pNNN-marking.json`，每页一个：
- 必填 header：`page_number, app_page_id, app_system_ids[], items[], counts_by_category`（`app_system_ids` 与页内系统顺序一一对应）；
- `items[]` 每条必须有：`id, category, printed_text, page_bbox_px [x0,y0,x1,y1]（与整页同一坐标系）, system（页内 1-based）,
  measure, measure_end, detail, uncertainty, provenance`；
- 未决/排除项放 `unresolved` / `excluded_observations`，**不要放进 labels**；
- 类别取值沿用现有 18 类（全小写）：`barline, tuplet, dynamic, fingering_right, clef, slur, ornament, other_mark,
  articulation, expression_text, tie, tempo, hairpin, accent, section_mark, fingering_left, time_signature, technique_text`。
- **最少要标哪些类别**：该页实际出现的上述 18 类**全部**要标（缺席类别不用造样例）；若某一类不做，在页面 header
  写 `not_annotated_categories`，下游把它当**未标注**，绝不能当负样本/不参与检测。事件字段与标记项两套口径不要混读。

## 3. 并入同级目录

```text
docs/recognition-v2.1/training-data/<slug>/
├── train/<system_id>.json
├── heldout/<system_id>.json
├── summary.json
├── HELDOUT-LOCK-<slug>.json          # 新 lock（LOCKED，先写定再训练）
└── export_<slug>_training.py         # 由本目录 export_d053_training.py 复制，只改常量：
                                      #   EVIDENCE / SOURCE_PAGE_MANIFEST / R203_CAPTURE / OUT_ROOT /
                                      #   ARCHIVE_ROOT / CASES_PATH / LOCK_PATH 与 schema 保持 v2
```
- 新谱不要覆盖 `training-data/d053/` 或 `d053/summary.json`；在 README 的“数据集索引”表新增一行即可。
- 若采用独立锁：建议写到 `training-data/<slug>/HELDOUT-LOCK-<slug>.json`，并在 README 记 sha256；
  `d053/HELDOUT-LOCK-D053.json` 不动。
- 案例：新谱的错题/规则放 `training-data/<slug>/cases/<slug>-cases.jsonl`，字段沿用 `d053.regression-case/1.0`；
  若来自 held-out 系统，**必须** `split=heldout, train_eligible=false, heldout_policy=HELDOUT-ONLY-NO-TRAIN`。

## 4. 考卷怎么划（10%–20%，先锁再练）

- **优先沿用编号哈希规则**：对每个 `app_system_id` 计算
  `sha256('<新 seed>|<system_id>')`，升序取前 `max(1, round(0.10*N)..round(0.20*N))` 个（N=系统数；例如
  N=63 时取 10 个 = 15.9%）。规则、seed、日期写进新 lock，状态 `LOCKED`；之后不可改。
- 或人工分层抽 10%–20%（按页/系统难度分布，先写名单再标注/训练），同样写 lock 并先锁定。
- **lock 前必须先定 seed/名单**；held-out 只能最终考试单独报数、不驱动修改；发现缺陷只登记，不据其调参。
  已知历史污染（如 D-053 之前用过全量 truth）要如实写进 lock 的 caveat。
- 禁止把新谱 held-out 并进 train；禁止改现有 D-053 held-out 的 10 个名单。

## 5. 合并后重跑汇总（照抄顺序）

```bash
cd /Users/kevin/看谱软件/guitar-score
# 1) 新谱导出（复制模板脚本改常量后）
/Users/kevin/zcore-tools/venv/bin/python3 docs/recognition-v2.1/training-data/<slug>/export_<slug>_training.py
# 2) 只检查不写（必须 exit 0，所有文件逐字节一致）
/Users/kevin/zcore-tools/venv/bin/python3 docs/recognition-v2.1/training-data/<slug>/export_<slug>_training.py --check
# 3) 如合并进 D-053 同书：先有获批的新 lock v2，再重跑 d053 exporter + --check
/Users/kevin/zcore-tools/venv/bin/python3 docs/recognition-v2.1/training-data/export_d053_training.py
/Users/kevin/zcore-tools/venv/bin/python3 docs/recognition-v2.1/training-data/export_d053_training.py --check
```
- 新 `summary.json` 必须包含：总数/分 split、每文件 sha256、源文件 sha256、覆盖率
  （标记配图率、事件 `page_x/page_y/page_bbox` 覆盖率）、`known_gaps`、`cases` sha。
- 导出脚本必须只读 truth；每段收尾/truth 更新后先重跑写入再 `--check`；archive 不进 git，引用必带
  相对路径 + sha256。
- 训练前过滤：只取 `train/` 且 `train_eligible!=false`；`heldout/` 和 held-out 案例只考不训。

## 6. 一页小 checklist

- [ ] 新谱原图复制到 `archive/<slug>/pages/`（原字节）并写 `page-manifest.json` sha/宽高
- [ ] 逐系统事件 truth 12 字段齐全；无坐标处 null/缺省 + 原因，不造框
- [ ] 逐页标记 truth 18 类实际出现项全标；`page_bbox_px` 与整页同坐标；未决/排除不进 labels
- [ ] 写新 lock（seed/规则或人工名单，10%–20%，status=LOCKED，caveat 如实）
- [ ] 复制 exporter 到 `<slug>/export_<slug>_training.py`，保持 v2 schema 与 archive 约定
- [ ] 写 `<slug>/cases/`（沿用 case schema；held-out 案例标 train_eligible=false）
- [ ] 重跑写入 → `--check` exit 0 → 全文件 sha 一致；README 数据集索引加一行
- [ ] 不改 `HELDOUT-LOCK-D053.json`、不改 `d053/` 的 split/truth、不把大图/裁片放进 git
