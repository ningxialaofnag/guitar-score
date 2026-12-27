# RFC-2026-027（计划内执行记录）：短/被遮的带斜线小倚音 `grace_slash` 漏报 — 既有掩膜外残余斜线墨迹的像素窄门（D-115）

- **日期**：2026-12-27。
- **执行依据**：D-053 `AI-CAL-007` 裁定（source p002 / p012 / p014 的 3 个带斜线小倚音 10× 放大见斜线穿过符干；truth `slash=true` 正确、不改）；`docs/DEFECTS.md` **D-115**；slice190。
- **核查结论**：**无需改契约**。`LineResult 1.1` 的 `events[].grace_slash`（既有 boolean 载体）已经承载该字段；本轮只加 producer 的像素证据与一个窄恢复门，**不改** schema / IDL / snapshot / truth / 权重 / params / 既有阈值 / 路线。
- **边界**：`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`、`real_ipad_tested=false`；独立 QA 尚未开始；不宣称 D-053/G-A/G-B/真 iPad；未开始 #06。
- **留出集**：三个目标系统 `p001-s02`（truth p002-T32）、`p011-s05`（truth p012-T50）、`p013-s05`（truth p014-T85）**均为 train**（不在 `HELDOUT-LOCK-D053.json` 的 10 个 held-out 系统内）；3 个真阴性 `p012-s01` 的 3 个无斜线 grace 也是 train。未用 held-out 新读数调参。

## 现象与几何（只读实测，先于实现）

- truth 与 R228 的冲突：`p002-T32`、`p012-T50`、`p014-T85`（AI-CAL-007）都是带斜线小倚音。R228 的对应预测事件为 `p001-s02 n012`、`p011-s05 n039`、`p013-s05 n001`，三者 `grace_slash=false` → ornament 32/35 full、`slash_wrong=3`。
- **现有检测是纯像素 + raw 框几何**：`semantic_producer.py::_grace_slash_evidence` 在归一化裁剪图上用 `_grace_staff_spacing` / `_grace_staff_line_rows` / `_grace_stem_axis` 定位谱线间距、谱线行和符干，再用 `_grace_slash_raw_boxes` 缩放 raw 框作为掩膜（notehead bbox、置信度 ≥0.5 的 accidental 框、距 grace ≤4 spacing 的最近 `flag` 框）；逐斜率（0.5..2.55，步 5/100）逐锚点搜索、跳过谱线上下 1 行、屏蔽掩膜内墨迹、并丢弃单行长度 ≥0.75 spacing 的水平黑段；要求最长连续斜向 run 的欧氏长度 ≥ **0.60 staff spacing**（14 px 间距下 8.4 px）。
- **为什么这 3 个判 false**（只读 probe，`probe_grace_slash_evidence.py`，仅保留 worker 临时目录、不改阈值/输入；2380 宽归一化图，间距 14.0 px）：
  - `p001-s02 n012`：符干向上 `sx=403`；斜线在符干左侧、符头 bbox 上缘之外，但其上右半落在 `flag` 框 `[402.8,99.1,414.8,121.5]` 内，下左半跨过谱线行 `106–110 / 120–124`；主搜索在掩膜+谱线后的最长 run 仅 **7**（slope -0.5，7.83 px）< 8.4。
  - `p011-s05 n039`：符干向下 `sx=1984`，同一符头前有置信度 0.998 的 `accid_sharp` 框 `[1968.4,99.2,1981.8,129.2]`；斜线穿过符干并压在 sharp 框/符头 bbox/flag 框与谱线之间，可见 run 也仅 **7**（7.83 px）。
  - `p013-s05 n001`：符干向上 `sx=207`；斜线跨谱线行 114–118，上右半在 `flag` 框 `[205.3,91.9,217.6,115.3]` 内，可见 run 仅 **5**（5.59 px）。
  - 对照：其余 29 个真 slashed 的现有检测 run 为 8–11（≥8.4）；3 个真阴性（`p012-s01 n004/n006/n008`，truth `slash=false`，`p013-T03/T05/T07`）现有也判 **7**（<8.4，正确 false）——**仅下调 0.60 阈值会把真阴性误翻 true**，不可取。
  - 归结：不是 raw 没检出 grace（note/flag/accid 行都在），而是斜线的**可见部分太短/被既有掩膜与谱线遮挡**，达不到原有 0.6 spacing 的 run 门槛。

## 识别规则（改动在 `tools/local-pitch-detector/semantic_producer.py`；无 truth / 页码 / 系统 id / 固定坐标硬编码，确定性）

新增常量与 `_grace_slash_residual_evidence(event, raw_boxes, accid_boxes, pixels, width, height) -> bool`；在 `_annotate_grace_slash_fields` 中**仅在 `_grace_slash_evidence` 返回 `False` 时**调用它。若它找到充分证据则把既有 `grace_slash` 置 true，否则保持原 false；原 `_grace_slash_evidence` 返回 `None`（无符干/无间距）时仍不写字段（fail-closed，语义不变）。

窄门只接受“掩膜外的残余斜线尖”：

1. 复用既有几何：bbox、`_grace_staff_spacing`、`_grace_staff_line_rows`、`_grace_stem_axis`；任一缺失即 False。复用 `_grace_stem_axis` 判出的符干方向与 `sx`。
2. 复用同一批掩膜：notehead bbox ±1 px、置信度 ≥0.5 的 accidental 框 ±1.5 px、距 bbox 中心 ≤4 spacing 的最近 `flag` 框 ±1.5 px（同一计算口径，避免宽限）。
3. **搜索带**（新）：只取符头**向符尾一侧**外侧的窄带——上符干为行 `[bbox_top − 1.6 sp, bbox_top − 0.5 sp]`，下符干为行 `[bbox_bottom + 0.5 sp, bbox_bottom + 1.6 sp]`；列 `x ∈ [sx − 1.0 sp, sx − 3 px]`（在原 2 px 符干带之外、一个谱距之内）。跳过谱线行 ±1 px。只数 `< _GRACE_SLASH_INK_MAX`（210，既有阈值）的墨迹，**不做原主搜索的 0.75 spacing 单行长段过滤**。
4. **接受条件**（新，train 证据见下）：至少 **3** 个残余墨点、至少跨 **2 行**且跨 **2 列**（斜向小尖，而非单行水平残段/单列竖直残段）；且单行墨点数必须 **< 0.75 sp**（排除水平横线/符梁残段）。任一条件不满足、无墨、无间距、无符干、bbox 非法 → 返回 False（fail-closed）。
5. 只改 `grace_slash` 的布尔值；不增删事件/字段、不改 bbox/confidence、不写 warning、无新 uncertainty。

**train 证据**（35 个预测 grace = 32 slashed + 3 真 unslashed；`train-grace-residual-evidence.json`）：
- 32 个真 slashed 中 29 个由原 `_grace_slash_evidence` 已判 true；3 个目标（train）原判 false，新窄门判 **true**。
- 3 个真 unslashed（train，`p012-s01 n004/n006/n008`）原判 false，新窄门均 **False**；它们的残余点数 0/1/2 与行/列跨度都达不到 3 点/2 行/2 列。
- 窄门仅在原判 false 时被调用；29 个已 true 的 slashed 不受影响。对 35 个（32 slashed + 3 unslashed）可重跑 `train-grace-residual-evidence.json` 复核：`primary_true=29, residual_true=3, residual_false=3, residual_not_consulted=29`。

已知取舍：本窄门只覆盖“斜线在符头向符尾一侧、一个谱距内、掩膜外仍留有 ≥3 点/2 行/2 列残余”的形态；没有残余、只有 1 行/1 列、只有噪声、或无符干/无间距时一律 fail-closed，不宣称覆盖 63 系统以外的新印刷形态。

## 承载（既有字段，无契约变更）

- `LineResult 1.1`：`measures[].events[].grace_slash`（既有 boolean；本次仅 3 个事件 false→true）。
- **未改** `contracts/schema/*.json`、`contracts/idl/Model.kt`、`contracts/recognition/schema/line-result-1.1.schema.json`；`contracts/.snapshot` 仍 `f3019b9298060006c789bf7cf7520c7d02055902f3d1569ca2e0107671dbf9da`；`contracts/validate_schemas.py` 5 OK。Kotlin 业务逻辑未改（只改 App `VERIFIED_LOCAL_DETECTOR_IDENTITY.sourceSha256`）。

## 身份 / 构建 / 测试

- **source `3491ad7dfeda8214e2a36268d962147531b454ec168082390a6f426033696748`**（`worker.py --print-identity`）；`tools/local-pitch-detector/lock.json` 与 `ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt` 的 `sourceSha256` 已同步；`test_lock_identity` **2/2**。weights `0d62838e…22cd`、params `20a813f4…9b55` 未变。
- Python **297/297**（291 + **6** 新 `GraceSlashResidualGateTests`：残余尖正例（斜线穿过符干、任意 id）→ true；无残余 → false；水平残段/单列竖直残段 → false；残余在符干带内/超出 1.6 sp 带 → false；无残余点直接调用窄门 → false；主搜索返回 false 之前/为 true 时不再调用窄门（wire 测试）。`test_lock_identity` 2/2 含在 297 内）。
- JVM 六套 `--rerun-tasks` **1995/1995**（recognition 416 / musicxml 126 / layout 333 / ui 137 / ios_app 954 / cli 29；0 fail/error/skip）；`:tools:recognition-cli:installDist` exit0；`MODE=release bash ios/build_app.sh`（JDK17）exit0 → **release `b3b609c63e2558e558e26b1aeeb9ab44d7dbe91d1d82442c9dfdf61b77fd7c36`（50,986,976 B）**；`contracts/validate_schemas.py` 5 OK。

## 固定 63 系统重放 / 审计 / 评分

- 重放脚本 `artifacts/after-slice190/replay_d053_slice190_worker.py`（= slice188 脚本复制、仅段名/路径），与 slice187–189 同样的 63 个固定输入（`after-slice175/replay-inputs-r215` + context + finger-context + expression-context），真实 `DetectorWorker` 顺序执行，exit0、63/63 schema pass；63 份 manifest 从 slice187 replay63 原样复制。
- **审计**（`audit_d053_slice190_residual_slash.py` → `audit-residual-grace-slash-slice190.json`）：
  - 与 R228（`after-slice188/replay63`）逐系统比较，**只 3 个目标系统变化**（`p001-s02`、`p011-s05`、`p013-s05`）；其余 **60 份 response 逐字节相同**；
  - 每个目标系统内**只 1 个事件**变化：`n012` / `n039` / `n001` 的 `grace_slash` **false→true**，其余字段（含 bbox/confidence/type/onset 等）逐字段一致；measure 的事件顺序、warnings、顶层 uncertainties/observations/hairpins 等全部相同；把三处 `grace_slash` 还原为 false 后与 R228 规范化 JSON 逐字节重建（`revert_three_fields_reproduces_r228=true`）；
  - 其它 60 系统未见任何变化（schema/32 等）。
- **评分**（`audit-live/score_d053_slice190_residual_slash.py` → `audit-live/marking-score-r229.json`，读 AI-CAL-009 校正后的 truth；`actual-capture-r228-offline-summary.json` 从 slice188 原样复制；`CAPTURE` 指向 after-slice190/replay63）：
  - **ornament** truth 35 / predicted 35 / full 32→**35** / identity **35** / matched **35** / missing 0 / incomplete 0 / wrong 3→**0** / extra 0；`slash_field_present_events=35`、`slash_wrong=[]`；`truth_slashed=32`、`truth_not_slashed=3` 不变；`note_value_mismatches=[]`；
  - 总表 **full 929→932/936（99.5726%）**、identity **932**、matched **932**、missing **4（other_mark 4）**、incomplete **0**、wrong **0**、extra **0**、predicted **932**；
  - 其余 **17 类与 AI-CAL-009 后重评分逐项相同**（`other_categories_equal=true`）；
  - 未改 truth（936）/评分口径/权重/params/既有阈值/路线。

## 下一轮

独立 QA 在 release `b3b609c63e2558e558e26b1aeeb9ab44d7dbe91d1d82442c9dfdf61b77fd7c36`（source `3491ad7d…6748`）上验证 source/identity/lock、Python 297/297、JVM 六套 1995、独立 63 重放与评分（ornament 35/35 full、total 932/936、identity 932、wrong 0、extra 0、predicted 932）、真实 App 15 页识别→保存→重开与既有 `grace_slash`/显示不回归。D-053 仍唯一 running、未验收。
