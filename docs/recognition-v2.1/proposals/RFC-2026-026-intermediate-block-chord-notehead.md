# RFC-2026-026（计划内执行记录）：v12 intermediate-block 门误删的方块形和弦符头 — 两尺度 raw + 归一化像素 + 既有括号三连音列窄门

- **日期**：2026-12-27。
- **执行依据**：D-053 `AI-CAL-004` 裁定（source p002 系统1 m16 三连音括号下第一列和弦有 3 个印刷符头：上、中间小方块形符头、下；后两列各 2，共 7；truth p002-T02 的 `group_noteheads=7` 正确、不改）；`docs/DEFECTS.md` **D-113**；slice188。
- **核查结论**：**无需改契约**。`LineResult 1.1` 的 `events[].tuplet`（既有 actual/normal/bracket）、`events[].onset/duration/type/step/octave/alter/bbox/confidence` 与 `measure.warnings` 都是既有承载；本轮只改 producer 的像素判别与事件回填，不改 schema / IDL / snapshot / truth / 权重 / 既有阈值 / params / 路线。
- **边界**：`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`、`real_ipad_tested=false`；独立 QA 尚未开始；不宣称 D-053/G-A/G-B/真 iPad；未开始 #06。p001-s01 属 train（不在 `HELDOUT-LOCK-D053.json` 的 10 个 held-out 系统名单内），未用 held-out 新读数调参。

## 现象与几何（只读实测，先于实现）

- truth p002-T02（page 2 / app p001，system 1，measure 16）：`detail.group_noteheads=7`、`noteheads_per_event=[3,2,2]`、`member_x_px=[1742.0,1790.0,1841.8]`、`group_x_span=[1732.5,1851]`、`ratio="3:2"`、`bracket=true`、`events=3`。
- R227 的 p001-s01 第一列只有 `n040` F4 与 `n041` A3；三连音组 n040…n045 assigned 6 / expected 7 → incomplete 1。
- **raw 行里有它**（只读 probe：`after-slice188/probe_p001_s01_evidence.py`，仅保留 worker 临时目录，不改阈值/权重/输入）：
  - raw-adaptive：`note_16th` conf **0.732**，`xyxy` bbox `[1727.1625,137.0197,18.8685,13.0916]`（cx 1736.6，cy 143.6），`staff_position="-6"`（C4），`voice_slot="2"`（attr_p 0.5665）。
  - raw-hi：`note_16th` conf **0.334**，`xyxy` bbox `[1728.6757,137.6583,14.2994,11.1245]`，`staff_position="-7"`。
  - normalized 图里同一块：宽 **18.87 px**、高 **13.10 px**、`<128` 暗像素填充 **0.749**、中心带墨宽/宽 **0.848**、轮廓圆度 **0.686**（cv2 诊断）；正好落入 v12 `intermediate_block_shape` 门（w 16.5..19.5、h ≤14.8、fill ≥0.70、mid/bw ≤0.90、circularity ≤0.80）。
  - v12 在 candidate voting 之前即以该门删除它：probe `drop_and_keep_counts` 记录 `block_intermediate_rejected=1`、`kept_base=62`；v12 candidates 的 group 23 只有 F4（index 39）与 A3（index 40）。**不是置信度拒绝、不是 pitch vote 拒绝、也不是被并进已存在事件。**
- **同形但不属于同类印刷证据的对照**：truth p014-T63（app p013-s03）第 1 列中间有一块外观相近的矩形，truth detail 明说它是第二声部二分休止符、不是第三符头；p013-s03 probe 中该块被 raw-adaptive 读成 `rest_half` conf 0.689（不是 `note_*`，raw-hi 无 note 行）。窄门因此要求 raw-adaptive **和** raw-hi 都是 `note_*` 行，`rest_half`/半休止形态不会认领。

## 识别规则（改动在 `tools/local-pitch-detector/semantic_producer.py`；无 truth / 页码 / 系统 id / 固定坐标硬编码，确定性）

新增 `_recover_intermediate_block_chord_members`，在 `project_semantics` 末尾（既有 tuplet bracket 标注之后）调用。仅当以下全部独立证据一致才认领 **1** 个成员：

1. **既有列条件**：measure 内已有恰好 2 个 note 事件（同 voice、同 onset、同 duration/type，dots=0，tie/slur 均 null），属于 `tuplet={actual:3, normal:2, bracket:true}`，且该 voice 的 onset 分块正好是 3 列；两条 bbox 的 x 中心差 ≤0.25 sp，上/下两框竖直不相交；两兄弟为具体音高（step/octave 合法），diatonic rank 上 > 下。
2. **未认领的 raw 行**：raw-adaptive 的 `note_*` 行（`_raw_duration` 支持类型、dots=0、grace=false）conf ≥ **0.5**；bbox 与该列 x 中心差 ≤0.25 sp、水平重叠 ≥ raw 宽的 50%，中心严格位于两兄弟中心之间，bbox 与两兄弟不重叠且与全 measure 任何既有事件 IoU <0.25。
3. **normalized 像素证据**（`_intermediate_block_pixel_evidence`，纯 Python 读 PIL 灰度字节）：复测 v12 `intermediate_block_shape` 的 compact-rectangle 形状——bbox 宽 **16.5..19.5 px**、高 **≤14.8 px**、`<128` 暗像素填充 **≥0.70**、中心带墨宽/宽 **≤0.90**（同一 normalized 图，同一阈值；circularity 不在 semantic 层重算，作为只读诊断保留在 probe/audit）。
4. **两尺度互证**：raw-hi 必须存在同中心的 `note_*` 行（conf ≥0.25，x/y 中心差 ≤0.3 sp）。
5. **音高物理证据**：raw `staff_position` token（-6 → C4）与印刷谱表网格从 bbox 中心算出的音高必须一致，且音名级数严格位于两兄弟之间（F4 > C4 > A3）；alter 由行 key signature 的 `fifths` 按标准调号映射得出（此处 0），并在存在邻近 accidental glyph 时 fail-closed（不认领）。
6. **唯一性 / fail-closed**：该 measure 内成功候选必须恰好 **1** 个；任一条件缺失、两个 block 行同列竞争、两个候选列、无括号 tuplet、只有 2 个 onset 列等全部不认领（无部分回填、无新增 uncertainty）。
7. **回填**：新事件 id = 全局已有 `n###` numeric id 最大值 +1（不依赖 truth id）；取上兄弟既有 rhythm/tuplet/voice 载体并清 per-note 标记：`id=n064, kind=note, step=C, alter=0, octave=4, onset="0", duration="1/6", type="16th", voice="1", staff=1, tuplet={actual:3,normal:2,bracket:true}`，bbox = raw bbox / (width,height)，`confidence=0.732`（raw 行）；`tie/slur/notehead/finger_left/finger_right/tech` 置 null；不复制 `articulations/dynamic/grace_slash`。measure.warnings 追加 `missing_chord_notehead_recovered_from_pixel_verified_intermediate_block_under_printed_bracketed_triplet_column`。既有事件不动、raw 文件不动、`raw_hi_rows` 仅作为可选入参（`enrich_from_detector_files` 读取 `detector-raw/raw-hi/page-01-sys{order}.json`，缺文件/坏 JSON 均 fail-closed；老 `project_semantics` 调用默认 `None`，行为不变）。

已知取舍：本窄门只覆盖「印刷括号 3:2 tuplet 的一列恰好两个既有音 + 两尺度 raw `note_*` 行 + v12 intermediate-block 形块 + token/网格音高一致」的组合语境；任何别的方块/菱形/休止形态或歧义都不认领。不宣称泛化到 63 系统以外的印刷形态。

## 承载（既有字段，无契约变更）

- `LineResult 1.1`：`measures[].events[]` 新增 1 个 note 事件（既有字段与既有 tuplet 载体）；`measures[].warnings` 追加 1 条既有 string warning。
- `Score`：全部沿用既有事件/时值/连音语义；**未改** `contracts/schema/*.json`、`contracts/idl/Model.kt`、`contracts/recognition/schema/line-result-1.1.schema.json`；`contracts/.snapshot` 仍 `f3019b9298060006c789bf7cf7520c7d02055902f3d1569ca2e0107671dbf9da`；`validate_schemas` 5 OK。Kotlin 业务逻辑未改（只改 App 的 `VERIFIED_LOCAL_DETECTOR_IDENTITY.sourceSha256`）。

## 身份 / 构建 / 测试

- **source `b09f198c478808c2e112e81a29868210abbd608f87cc8f18b24b0f3dca0eed50`**（`worker.py --print-identity`）；`lock.json` 与 `ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt` 的 sourceSha256 已同步；`test_lock_identity` **2/2**。weights `0d62838e…22cd`、params `20a813f4…9b55` 未变。
- Python **291/291**（= slice187 的 278 + **13** 新 `IntermediateBlockChordMemberTests`；正例、普通两符头和弦不变、已有事件 fail-closed、两个 block 行歧义 fail-closed、`rest_half` 不认领、缺 raw-hi 不认领、无括号 tuplet 不认领、只有 2 onset 列不认领、低置信不认领、staff_position/网格不一致不认领、邻近 accidental fail-closed、任意 id/列无 truth 查询仍恢复、幂等）。
- JVM 六套 `--rerun-tasks` **1995/1995**（recognition 416 / musicxml 126 / layout 333 / ui 137 / ios_app 954 / cli 29；0 fail/error/skip）；`:tools:recognition-cli:installDist` exit0；`MODE=release bash ios/build_app.sh`（JDK17）exit0 → **release `da961af881eed7ccdc2902893cd1e76a1b2e218de0b96c465a18c253496f0a0c`（50,986,976 B）**；`contracts/validate_schemas.py` 5 OK。

## 固定 63 系统重放 / 审计 / 评分

- 重放脚本 `artifacts/after-slice188/replay_d053_slice188_worker.py`，与 slice187 同样的 63 个固定输入（`replay-inputs-r215` + context + finger-context + expression-context），真实 `DetectorWorker` 顺序执行，exit0、63/63 schema pass；63 份 manifest 从 slice187 replay63 原样复制。
- **审计**（`audit_d053_slice188_intermediate_block.py` → `audit-intermediate-block-chord-slice188.json`）：
  - 与 R227 逐系统比较，**只 p001-s01 变化**；其余 **62 份 response 逐字节相同**；
  - p001-s01 只：新增 `n064`（C4 / alter0 / octave4；onset 0、duration `1/6`、type `16th`、voice `1`、staff 1、tuplet 3:2 bracket true；bbox `[0.725714,0.566116,0.733613,0.620248]`；confidence 0.732；tie/slur/notehead/finger/tech null、无 articulations/dynamic/grace_slash）+ measure 4 warnings 追加 1 条 D-113 warning；事件顺序 n040、n064、n041…；全部既有事件、顶层 uncertainties/observations/hairpins 等逐字段一致；移除 n064 与 warning 后与 R227 规范化 JSON 逐字节重建。
  - 该三连音首组 assigned ids = `["n040","n064","n041","n042","n043","n044","n045"]`（7 成员）。
- **评分**（`audit-live/score_d053_slice188_intermediate_block.py` → `audit-live/marking-score-r228.json`，truth 936 未改）：
  - **tuplet** truth 188 / predicted 188 / full 184→**185** / identity 184→**185** / incomplete 4→**3** / missing 0 / wrong 0 / extra 0；`predicted_events` 1002→**1003**；`group_count_mismatches` 剩下 `p003-T25 / p003-T34 / p005-T09`（D-114）；`p002-T02` 已不在 incomplete 列表。
  - 总表 **full 925→926/936（98.9316%）**、**identity 928→929/936（99.2521%）**、matched **932→932**、missing 4（other_mark 4）、incomplete **4→3**、wrong 3、extra 0；
  - **predicted 实际仍为 932（非任务书预期 933）**：`predicted_objects_or_inferred_groups` = 非 tuplet 类别 predicted_total + tuplet 推断组数（188）；该 tuplet 真值组早已被推断/匹配，只是从 6 成员变 7 成员，推断组数不变，其他类别也无新增预测对象；可核对的新增是 `tuplet.predicted_events` 1002→1003。未改评分口径/truth，如实记录。
  - 其余 **17 类与 R227 逐项相同**（`other_categories_equal_r227=true`）。

## 下一轮

独立 QA 在 release `da961af8…f0a0c`（source `b09f198c…eed50`）上验证 source/identity/lock、Python 291/291、JVM 六套 1995、独立 63 重放与评分（tuplet full 185/incomplete 3、全表 926/936、identity 929、predicted 932）、真实 App 15 页识别→保存→重开与既有 tuplet 载体/显示不回归。之后按台账继续 D-114 / D-115，再全量复评。
