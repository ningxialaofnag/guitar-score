# RFC-2026-028（计划内执行记录）：回退 D-113 方块回填 + 第二声部二分休止符的像素窄门（D-117）

- **日期**：2026-12-27。
- **执行依据**：`AI-CAL-010` 改判（p002-T02 首列 F4 与 A3 之间的扁平方块是第二声部二分休止符，不是符头）；`AI-CAL-011` 事件 truth rev3（p001-s01 65→68 events，新增 3 个 voice2 half rest）；`docs/DEFECTS.md` **D-117**；slice191。
- **核查结论**：**无需改契约**。沿用既有 `events[]` 的 `kind=rest` / `type=half` / `duration=2` / `voice=2` 载体与既有 `r###` id 规则；**不改** schema / IDL / snapshot / truth / 权重 / params / 既有阈值 / 路线。
- **边界**：`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`、`real_ipad_tested=false`；独立 QA 尚未开始；不宣称 D-053/G-A/G-B/真 iPad；未开始 #06。
- **范围**：只回退 slice188（RFC-2026-026）对 `_recover_intermediate_block_chord_members` 的符头回填，并把 p001-s01 m2 列2 / m3 列2 / m4 列1 的 3 个同形方块识别为 `rest_half` voice2。p013-s03/s04/s05、p014-s01/s04 的同类方块不在本条内，**未改**（除回退 D-113 后自然恢复为未计入的原状态）。

## 现象与几何

- `AI-CAL-010` 复核原图与 TAB：该方块坐 C4 加线、与同列 TAB 休止同形同位、与本项目已裁定的 p014-T63 / p010-s04 voice2 二分休止符同形 → 它是第二声部二分休止符，不是符头。`AI-CAL-010` 把 marking truth `p002-T02` 改回 6，`AI-CAL-011` 把事件 truth rev2（65）改为 rev3（68）= 原 65 + 3 voice2 half rest。
- slice188 / D-113 的 `_recover_intermediate_block_chord_members` 在 p001-s01 m4 列1 回填了 `n064`（C4，16th，1/6，voice1，tuplet 3:2），R229 的 p001-s01 因此有 66 事件（64 note + 3 rest 中 1 个是误报 note），与事件 truth 冲突；同时 3 个 voice2 half rest 未被输出。
- **像素只读实测**（归一化图 2380×242，staff_top=72.991、staff_bottom=131.383、spacing=14.598）：3 个方块在 D4 间、坐 C4 加线（行 136–145 / 136–145 / 137–146）。`<200` 行宽 21–22 px 基本恒定；`<128` 强墨核心 15–16 px 基本恒定（不是椭圆符头那样的锥形）；下方 1–2 行是向两侧多出 2 px 以上的 C4 加线。两个（m2/m3 列2）与上方 E4 符头的 raw 框粘连（raw-adaptive 里没有独立行），m4 列1 则被 raw-adaptive 单独检成 `note_16th` conf 0.732（即 D-113 回填的 n064）。
- **全 63 系统只读扫描**（同一套像素条件，以探测用 staff lines 代替 meta 值）：只有 9 个几何合格块 = p001-s01 3 个 + p010-s03 2 个 + p013-s03 2 个 + p013-s04 1 个 + p014-s04 1 个；再加“本行已有 raw-backed voice2 半音符”这一结构条件后只剩 **p001-s01 的 3 个**。p013-s03/s04/s05 等系统没有 voice2 事件（只有 voice1），p014 的方块不满足强墨核心恒定（8 行/6 行、核宽变化）。→ 不改它们，且不按 page/system id 或固定坐标特判。

## 识别规则（`tools/local-pitch-detector/semantic_producer.py`）

### 1) 回退 D-113（RFC-2026-026）

删除 slice188 新增的 `INTERMEDIATE_BLOCK_CHORD_MEMBER_WARNING`、`_staff_position_token_pitch`、`_diatonic_rank`、`_key_signature_alter_for`、`_intermediate_block_pixel_evidence`、`_recover_intermediate_block_chord_members`、对它的调用、`raw_hi_rows` 参数/读取（`enrich_from_detector_files` 不再读 `raw-hi`）；保留本轮新窄门复用的 `_event_pixel_box`。→ p001-s01 m4 列1 不再有 n064，三连音 4 组第一组回到 6 成员（n040 F4 + n041 A3 + n042..n045 等既有事件不动）。

### 2) 新窄门 `_recover_voice2_ledger_half_rests`

只在 `project_semantics` 末尾（`measures_out` 构建与既有标注之后）运行；全部条件同时成立才输出 1 个 rest，任何歧义/缺失/重复 fail-closed：

1. **像素几何**（归一化图像，横 2380）：在底线 `staff_bottom` 下方至第一加线附近的带内，`gray<200` 的连续行 run 构成的行组件：
   - 行数 ≥ `max(8, round(0.5*spacing))`；
   - 最后 6 行的浅墨宽度极差 ≤ 2 px，且平均值 ∈ `[1.25*spacing, 1.70*spacing]`（约 20–24 px）；
   - 最后 6 行的强墨（`gray<128`）核心是重叠的最大 run，宽度极差 ≤ 1 px，均值 ∈ `[0.80*spacing, 1.30*spacing]`；
   - 块下方 1–3 行内存在一条加强线：`gray<128` 的连续 run 宽度 ≥ 核心宽 + 8 px，且左右各超出核心 ≥ 2 px。
2. **列/结构**：
   - 块中心 x 落在某个既有和弦列（至少 2 个同 onset 的 note 事件，按事件 bbox 中心与块中心 ≤ 0.25 spacing 判同列）——同列有上下文，不发明孤立列；
   - 所在 measure **没有任何** voice2 事件；整个 line 已有至少一个已有的、raw-backed 的 voice2 半音符（`kind=note`、`type=half`、`duration=2`、`onset=0`、非 grace）作为第二声部层存在的独立证据（否则不发明新声部）；
   - 同一 measure 只能有 1 个几何合格块；与既有 rest 事件或 raw rest 行 bbox 相交则跳过；
   - 不做 page/system id、truth、固定坐标判断，不读权重；不改 v12 阈值。
3. **事件**：用 `_rest_event` 建既有冻结 shape：`kind=rest`、`type=half`、`duration="2"`、`dots=0`、`onset="0"`、`voice="2"`、`grace=false`、`tuplet=null`、step/alter/octave=null、rest=true、confidence=0.90（像素几何分数，非校准概率）、bbox=块像素框归一化；id 取线内既有 `r###` 最大值顺延（p001-s01：r004/r005/r006）；`measure.warnings` 追加 `voice2_half_rest_projected_from_pixel_verified_flat_ledger_block`；按既有 `(onset, grace, y, id)` 排序插入。
4. 不增 schema 字段、不写 uncertainty、不改其他事件/字段；重复调用幂等（第二遍因 measure 已有 voice2 而跳过）。

## 身份 / 构建 / 测试

- **source `9a26aa3219833c967914312fa41a149621dd88de77f6a05c90d6c65f7d6bbcdc`**（`worker.py --print-identity`）；`tools/local-pitch-detector/lock.json` 与 `ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt` 的 `sourceSha256` 已同步；`test_lock_identity` **2/2**。weights `0d62838e…22cd`、params `20a813f4…9b55` 未变。
- Python **298/298**（297 中删除 13 个 `IntermediateBlockChordMemberTests` + 新增 14 个 `Voice2LedgerHalfRestTests`）：正例（平块/同列和弦/line 有 voice2 半音符 → `r004` half rest）；反例：无 voice2 半音符先例、先例只是四分、measure 已有 voice2、缺加线、加线延伸不足、锥形符头核、单音列、错位列、与既有 rest 重叠、同 measure 两个块、缺图像/staff、任意 id（无 truth 查询）、幂等；`test_lock_identity` 2/2 含在内。
- JVM 六套 `--rerun-tasks` **1995/1995**（recognition 416 / musicxml 126 / layout 333 / ui 137 / ios_app 954 / cli 29；0 fail/error/skip）；`:tools:recognition-cli:installDist` exit0；`MODE=release bash ios/build_app.sh`（JDK17）exit0；`contracts/validate_schemas.py` 5 OK。

## 固定 63 系统重放 / 审计 / 评分

- `artifacts/after-slice191/replay_d053_slice191_worker.py`（= slice190 脚本复制，仅段名/临时目录前缀）；输入与 slice187–190 相同（`after-slice175/replay-inputs-r215` + context + finger-context + expression-context）；63 份 manifest 原样复制。exit0、63/63 schema。
- 与 R229（`after-slice190/replay63`）逐系统比较：只 `p001-s01` 变化，其余 62 份 response 的 `line_result_json` 逐字节相同（外层 identity 按新 source 写入，既有约定）。p001-s01 内：删除 `n064`（及 D-113 warning），新增 `r004/r005/r006` voice2 half rest 各带 1 条新 warning；其余字段/事件/元数据/uncertainties/observations/hairpins 逐字段一致。总事件 66→68。
- 评分 `audit-live/marking-score-r230.json`：与 `AI-CAL-010` 后的 truth（p002-T02=6，936 条）同口径重评；`tuplet 188/188 full`、`incomplete 0`、总表 `full 932/936（99.5726%）`、`identity 932`、`matched 932`、`missing 4`、`wrong 0`、`extra 0`、`predicted 932`；其余 17 类与 R229 后重评分逐项同。
- 事件级 12 字段自测 `audit-live/event-level-score-slice191.json`：p001-s01 对 `AI-CAL-011` truth rev3 **68/68 full**（12 字段全等，missing 0、extra 0）。

## 下一轮

独立 QA 在 release `4b970a3b…b198`（50,986,976 B）与 source `9a26aa32…bbcdc` 上验证 source/lock/App 一致、Python 298/298、lock 2/2、JVM 六套 1995、独立 63 重放与评分（tuplet 188/188、总分 932/936、identity 932）、事件级 p001-s01 68/68、真实 App 识别→保存→重开与既有载体/显示不回归。D-053 仍唯一 running、未验收。

## 2026-12-27 slice192 / AI-CAL-013 修订（D-118；21 块）

`AI-CAL-013` 统一口径「扁平实心方块（坐 C4 加线）在 21 处（9 系统）都是第二声部二分休止符」，truth 3377。本 RFC 的窄门按此扩展（同一函数 `_recover_voice2_ledger_half_rests`，不改 schema）：

- **放宽像素几何**：行数 `≥ max(7, round(0.45*spacing))`；末 6 行 `gray<200` 浅墨宽度极差 `≤6 px`、均值 `1.10–1.75*spacing`；末 6 行 `gray<128` 强墨核心极差 `≤5 px`、均值 `0.70–1.35*spacing`；每行 `core ≥ 0.5*light`；下方 1–3 行加线仍须 `≥ core+8` 且左右各伸出 `≥2 px`（覆盖「扁块与椭圆相接的 8 行帽」）。
- **列/结构**：块 x 区间与 **≥2 个 `onset="0`** 的 note bbox 相交（不再要求 bbox 中心 ≤0.25·spacing）；**删除**「整行已有 raw-backed voice2 半音符」先例（p013 三系统 R230 voice2 事件=0）。
- **新增同位符头判据**：块中心相对底线 E4 的 diatonic rank（`30 − round((cy−staff_bottom)/(spacing/2))`，实测 29 = D4）；若任意与块 x 相交的 note 记谱 rank 相同 → 该字形就是该和弦的椭圆符头（p001-s03 m1 的 D4、p013-s03 m4 的 n064 D4、p005-s03 m1 的 D4）→ 拒。只接受 **G clef line 2**（否则 fail-closed）。
- **raw rest 行不再否决**：detector 的 `rest_half` 行可能被后续语义门按 ambiguous square notehead 抑制（p013-s03 m3、p014-s04 m2/m3），不能反过来阻塞像素/列证据；已接受的 raw rest 已是既有 rest 事件，仍由「既有 rest 事件 bbox 相交 → 否决」挡住。
- 其余 fail-closed 条件保留：measure 无任何 voice2 事件；**通过全部条件**的块每 measure 恰 1 个；既有 rest 事件交叠否决；输出仍是既有 `_rest_event` 冻结 shape、`confidence=0.90`、bbox=块像素框、`r###` 顺延、`voice2_half_rest_projected_from_pixel_verified_flat_ledger_block` warning；不读 page/system id、坐标常量、truth。
- **63 系统枚举**：66 个放宽几何块 → 37 个 measure 已有 voice2 跳过 → 29 个中 8 个 onset-0 和弦不达标、3 个同位 D4 符头 → **恰 18 个合格**（+slice191 的 p001-s01×3 = 21）。
- **结果**：R231 只 8 系统变化、55 份 line_result_json 逐字节同（含 p001-s01），新增 18 个 voice2 half rest，总事件 3359→3377；事件级 12 字段 3204/3204 full（可见 59 系统；+p000 173），标记级 932/936、tuplet 188/188、incomplete 0。source `ebb9b1c6…91d5`、release `cb048dde…7b51`（50,986,976 B）、Python 302/302、JVM 1995/1995，lock 2/2。证据 `artifacts/after-slice192/`、README §211、DEFECTS D-118；待独立 QA。
