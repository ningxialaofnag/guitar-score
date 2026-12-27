# RFC-2026-025（计划内执行记录）：below-staff 印刷短重音 `>` 的识别、同字形短 hairpin 抑制与既有 `articulations` 承载

- **日期**：2026-12-27。
- **执行依据**：D-053 AI-CAL-002 裁定（source p002 / app p001 系统3 m21 首和弦正下方的 55×22 `>` 是贴在单和弦上的 accent；其右 x≈240 起才是独立长 crescendo）；`docs/DEFECTS.md` **D-111**（accent missing 1 + hairpin extra 1）；slice187。
- **核查结论**：**无需改契约**。`LineResult 1.1` 的 `event.articulations`（既有 string 列表，token `"accent"` 已被 RFC-2026-020 使用）与 `LineResult.hairpins` 都是既有承载；本轮只改 producer 的像素判别、绑定与 hairpin 抑制，不改 schema / IDL / snapshot / truth / 权重 / 既有阈值 / params / 路线。
- **边界**：`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`、`real_ipad_tested=false`；独立 QA 尚未开始；不宣称 D-053/G-A/G-B/真 iPad；未开始 #06。

## 现象与几何（只读实测，先于实现）

- R226 p001-s03（app 系统3 = truth page 2 system 3，train）：首和弦正下方的 `>` 宽 55px、开口约 21px（truth p002-T62 accent，target=该和弦最低符头 x≈202.5）；右侧 x≈240 起另有一条独立长 crescendo（truth p002-T59）。当前输出 accent missing 1；`hairpins` 多条 `hairpin-001` diminuendo（即该 `>`）→ hairpin 12 truth / 13 predicted（extra 1）。
- combined（crop + context，宽 2380）实测该 `>` 连通域 ≈57×23px：宽 3.90 sp、高 1.58 sp、fill 0.23、左半平均墨迹跨高 17.6 > 右半 8.4（开左收右，diminuendo 形）；紧邻 14px（0.96 sp）的独立长连通域 773×24px：宽 52.9 sp、高 1.64 sp、左 8.3 < 右 19.3（开右长 crescendo）。
- **宽度/形状不能单独判别**：训练集里有宽 57–58px 的真实短发夹——p000-s02 独立短 diminuendo（T31，左 17.7 > 右 8.0，**没有**紧邻长 crescendo）与 p001-s02 短 crescendo（T40，开口朝右）。因此只在 **组合印刷语境**下认领：字形居中于唯一事件列 **且** 紧邻恰一个独立长 crescendo，其余保持 hairpin（fail-closed）。
- 既有 top-band `_annotate_accent_fields`（RFC-2026-020）只绑 `finger_right == "i"` 的 voice-1 音符，不适用于这个和弦下方的大 `>`；保持原路径与阈值不变，两条路径互不覆盖。

## 识别规则（无 truth / 页码 / 系统 id / 固定坐标硬编码，确定性）

改动在 `tools/local-pitch-detector/semantic_producer.py`：

1. **谱表下方楔形连通域** `_below_staff_wedge_components(pixels,width,height,staff_bottom)`：灰度 < **200** 的 8-连通域（与 hairpin producer 同一墨迹阈值，使细斜线保持连通）；只取 `staff_bottom` 以下；记录 bbox/面积/逐列墨迹跨高。不读任何 truth/页码/系统号。
2. **短 accent 候选** `_below_staff_accent_glyphs`：完整（不触带边）短开左楔形——宽 **2.5..4.5 sp**、高 **1.05..2.10 sp**、fill **0.10..0.42**、宽/高 ≥ **1.7**、左半平均跨高 > 右半 + **1.5**；必须与**恰一个**独立完整长开右楔形（宽 ≥ **6.0 sp**、高 **1.0..2.5 sp**、同 fill、宽/高 ≥4.0、右半跨高 > 左半 + 1.5）配对：水平间隔 **0..2.5 sp**、垂直重叠 > 两者高度较小者的 **50%**。不满足 partner 的独立短 `>`（如 T31）不认领、不记 uncertainty。
3. **事件列绑定** `_annotate_below_staff_accent_fields`：用 worker 已验证存在的 combined 图（`dynamic_image_path` / `dynamic_height`，宽 2380）；字形水平中心到事件列中心 ≤ **0.75 sp** 且恰有一个事件列（列内聚合同既有 dynamic，±0.2 sp）；列内必须**单一 voice**、无既有 accent；歧义/冲突写 `sem-below-accent-*` uncertainty（kind=ambiguous）且不写任何事件；绑定目标是该列 **bbox 底边最低（最低符头）** 的事件，把 `accent` 追加进既有 `articulations`（保留既有 tenuto）。
4. **hairpin 抑制** `hairpin_producer._is_printed_below_staff_accent`：仅当候选 kind=`diminuendo`、宽 **2.4..4.8 sp**、中心在 0.75 sp 内**唯一**命中带 `accent` 且 `finger_right != "i"` 的事件（排除 top-band RFC-2026-020 accent）时，不把它发成 hairpin。编号在排序后保留原 ordinal（只丢这一条，其余 id/from_x/to_x/bbox/confidence 不变）。crescendo、长 hairpin 与无 accent 证据的短 diminuendo 路径完全不变。
5. **worker**：不改 `worker.py` 逻辑、不新增请求字段/LineResult 字段、不改 crop/检测输入、不改权重/阈值/params；`project_semantics` 把已有 `dynamic_image_path`/`dynamic_height` 传给新函数。`source_sha256` 因 `semantic_producer.py`、`hairpin_producer.py` 内容变化更新。

已知取舍：本窄门依赖印刷语境（短 `>` 居中于唯一单声部事件列 + 紧邻独立长 crescendo）。单个孤立大 `>` 仍可能两解，按 fail-closed 留给 hairpin，不硬认领；若真 accent 后面没有长 crescendo 不会恢复（63 系统真值只有 p002-T62 一个此类形态）。歧义时不认领并记 uncertainty。

## 承载（既有字段，无契约变更）

- `LineResult 1.1`：`measures[].events[].articulations` 追加既有 token `"accent"`；`hairpins` 去掉被认领的短 `>` 条目（其余条目原样）。
- `Score`：既有 articulation 承载不变；**未改** `contracts/schema/*.json`、`contracts/idl/Model.kt`、`contracts/recognition/schema/line-result-1.1.schema.json`；`contracts/.snapshot` 仍 `f3019b9298060006c789bf7cf7520c7d02055902f3d1569ca2e0107671dbf9da`；`validate_schemas` 5 OK。Kotlin 业务逻辑未改（只改 App 的 `VERIFIED_LOCAL_DETECTOR_IDENTITY.sourceSha256`）。

## 身份 / 构建 / 测试

- **source `e6769030c77a42011a1c3f800a650157b7d2be40238112d7e854f8701c8c334e`**（`worker.py --print-identity`）；`lock.json` 与 `ios/.../LocalRecognitionHost.kt` 的 `VERIFIED_LOCAL_DETECTOR_IDENTITY.sourceSha256` 已同步；`test_lock_identity` **2/2**。weights `0d62838e…22cd`、params `20a813f4…9b55` 未变。
- Python **278/278**（= slice186 的 270 + 8 新测试：`BelowStaffAccentTests` 5 + `BelowStaffAccentSuppressionTests` 3；含正例、真实短发夹保留、无字形不认领、单音无 accent、两列/多声部歧义 fail-closed + uncertainty、top-band accent 不压制）。
- JVM 六套 `--rerun-tasks` **1995/1995**（recognition 416 / musicxml 126 / layout 333 / ui 137 / ios_app 954 / cli 29；0 fail/error/skip）；`:tools:recognition-cli:installDist` exit0；`MODE=release bash ios/build_app.sh`（JDK17）exit0 → **release `b5905a8a1716f46832da11fa5221c929cbe7ce7d2f78d9d1809bf81e0065282b`（50,986,976 B）**；`contracts/validate_schemas.py` 5 OK。

## 固定 63 系统重放 / 审计 / 评分

- 重放脚本 `artifacts/after-slice187/replay_d053_slice187_worker.py`，与 slice186 同样的 63 个固定输入（`replay-inputs-r215` + context + finger-context + expression-context），真实 `DetectorWorker` 顺序执行，exit0、63/63 schema pass。
- **审计**（`audit_d053_slice187_below_staff_accent.py` → `audit-below-staff-accent-slice187.json`）：
  - 与 R226 逐系统比较，**只 p001-s03 变化**；其余 **62 份 response 逐字节相同**；p001-s03 只有 `n002` 新增 accent（`["tenuto"]` → `["accent","tenuto"]`，tenuto 保留）与 `hairpins` 去掉 `hairpin-001`（002/003/004 及所有其他字段/uncertainties 逐字段一致）；把这两项还原后与 R226 逐字段相等（`old_fields_zero_regression=true`）。
- **评分**（`audit-live/score_d053_slice187_below_staff_accent.py` → `marking-score-r227.json`，truth 936 未改）：
  - **accent 10/10 full**（p002-T62 missing→full），**hairpin 12/12 full（extra 0）**；
  - 总表 **full 924→925/936（98.8248%）**、**identity 927→928（99.1453%）**、matched **931→932**、missing **5→4**（other_mark 4）、incomplete 4、wrong 3、extra **1→0**；predicted **932→932**（任务书预期 931，实际核对：accent predicted +1 与 hairpin predicted −1 净额 0，其余口径未改，如实记录 932）。
  - 其余 16 类与 R226 逐项相同（`other_categories_equal_r226=true`）。

## 下一轮

独立 QA 在 release `b5905a8a…282b`（source `e6769030…f334e`）上验证 source/identity/lock、63 重放与评分（accent 10/10、hairpin 12/12、全表 925/936、extra 0）、真实 App 15 页识别→保存→重开与既有 hairpin/articulation 载体/显示不回归。之后按台账继续 D-113 / D-114 / D-115，再全量复评。
