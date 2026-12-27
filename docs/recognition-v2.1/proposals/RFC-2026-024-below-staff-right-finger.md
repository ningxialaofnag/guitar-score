# RFC-2026-024（计划内执行记录）：below-staff 斜体右手指法 i/m 的识别、力度判别与既有 `finger_right` 承载

- **日期**：2026-12-27。
- **执行依据**：D-053 AI-CAL-003 裁定（source p004 / app p003 系统 2–4 的 68 个斜体 `i m` 是右手指法，不是力度）；`docs/DEFECTS.md` **D-112**（fingering_right 漏 68 + dynamic 多 30 extra）；slice186。
- **核查结论**：**无需改契约**。`LineResult 1.1` 的 `event.finger_right`（`i/m` 字符串）与 `Score` 的右手指法承载早已存在（rank7 已建立、slice184 已用同一字段装 `finger_left` 的对称类）；`dynamic` 也是既有字段。本轮只改 producer 的像素判据与 worker source identity，不改 schema / IDL / snapshot / truth / 权重 / 阈值 / params / 路线。
- **边界**：`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`、`real_ipad_tested=false`；独立 QA 尚未开始；不宣称 D-053/G-A/G-B/真 iPad；未开始 #06。

## 现象与几何（只读实测，先于实现）

- truth `truth-p004-marking.json`：`fingering_right` 68 条 = **i 34 + m 34**，全部在 **app p003 系统 2–4**（31 / 28 / 9；绝对小节 44–48），目标均是 **voice 1** 的音符头。
- 这些 `i m` 行在 **staff↔TAB 间隙（below-staff）**，跨 **crop 底边 + context 前 21 行**；单独看 crop 或单独看 context 都看不到整字。既有 `finger_right` 只读 **top finger context band（谱表上方）**，因此漏检。
- 用 180 墨迹阈值的行内连通域实测（sp = 线距）：`i` 宽 0.801..1.202 sp、`m` 宽 1.669..2.204 sp、高 1.469..1.603 sp、紧邻 `i→m` 的 gap 0.00..0.33 sp。同一页真力度 `f`（约 0.82–1.40 sp 宽）与 `i`、`fff`（≥1.85 sp 宽）与 `m` 宽高重叠：**单看形状分不开**；判别只能靠印刷邻接关系（同一行上 ≥2 对紧邻的 `i→m` 成对排版）。
- 既有 dynamic producer 在 combined（crop + context 归一化）图上把 `i` 读成 `f`、`i+m` 读成 `fff`：R225 **dynamic 161 predicted / 131 truth、extra 30**（p003-s03 23 + p003-s04 7）；p003-s02 的 i/m 行此前被既有 `band_cover > 0.30` 拒绝（0 extra）。真 dynamic 131 条（含 p003 系统1 的 m42 `mf` / m43 `f`）必须全部保持。

## 识别规则（无 truth / 页码 / 系统 id / 固定坐标硬编码，确定性）

改动在 `tools/local-pitch-detector/semantic_producer.py`：

1. **共享 below-staff 首过** `_dynamic_below_staff_components(pixels, width, height, staff_bottom, spacing)`：灰度 < **180** 的 8-连通域；先按行删除长度 ≥ `max(24, 2×sp)` 的长横线（pedal / P.M. / 符杠 / 小节线残段），再保留高度 ≥ 0.55 sp、面积 ≥ 12、宽 ≥ 2 的连通域。dynamic 与 finger 两个 reader 共用它，阈值一致。
2. **字符合并** `_below_staff_finger_row_glyphs`：同一行内水平重叠且 y 重叠 > 0.5 sp 的连通域并成同一字形；按字宽相对 sp 分类（高必须 1.15..1.95 sp）：
   - 窄 `i`：宽 **0.60..1.35 sp**；
   - 宽 `m`：宽 **1.50..2.45 sp**；
   - 其它形状一律不接收（不发出候选、不记 uncertainty）。
   - 180 阈值让浅水印（灰 210 左右）不会把 `m` 的框撑大（回归用例 `test_watermark_touched_m_is_recovered_by_row_limited_180_threshold`）。
3. **行确认** `_below_staff_finger_rows`：连通域按 y 中心聚行（±0.55 sp）；一行内数 **相邻的 `i→m` 对**（`left.symbol == "i"`、`right.symbol == "m"`、gap = `right.x0 − left.x1` 在 **−0.35..0.35 sp**）。**仅当 pair 数 ≥ 2** 才把这一行确认为印刷右手指法行。单对、或真力度 `f` 与 `fff` 的宽间距（约 2.3 sp）都不确认、维持 dynamic。
4. **dynamic 让位**：`_annotate_dynamic_fields` 对每个 dynamic 候选框，若与任一已确认 finger row 的 y 区间重叠 > 该候选框高度的 50%，就丢弃这一候选（不输出 `dynamic`）。未命中行确认的候选路径与旧逻辑逐字相同（宽/高、mf 重叠、fill、band_cover、绑定/uncertainty 全部保留）。
5. **finger_right 读取**：`_annotate_finger_right_fields` 新增可选 `dynamic_image_path`（worker 传入它已有的归一化 **combined** 图，与 dynamic 同一个：crop + 既有 `context_png`，宽 2380）。从确认行的 glyph 生成候选，沿用既有 `_bind_right_finger_glyphs` 的绑定规则：**只绑 voice 1**、最近音符头 ≤ 0.69 sp 且与次近差 ≥ 0.30 sp；歧义/冲突留空并记 uncertainty。`i` 的 glyph 中心近正对音符头、`m` 偏左约 0.5 sp，两者都落在既有规则内。
6. **worker**：`enrich_from_detector_files` / `project_semantics` 已在 `slice180` 起传入 `dynamic_image_path`；本轮只让 `_annotate_finger_right_fields` 接同一路径，**不新增请求字段、不改 crop/检测输入**、不改权重/阈值/params。
7. 不改 `worker.py` 逻辑；`source_sha256` 因 `semantic_producer.py` 内容变化而更新（见下）。

已知取舍：确认依赖 “≥2 对紧邻 i→m” 的印刷排版事实。单个 i/m 或与力度混排的孤立字形不会被当成指法；真实力度行（`f` / `fff` 间距大）不受影响。若某真实右手指法行只印 1 对，不会恢复 —— 本 63 系统真值中没有这种形态。

## 承载（既有字段，无契约变更）

- `LineResult 1.1`：`measures[].events[].finger_right`（既有 `string | null`）填 `i` / `m`；`dynamic` 在确认的行上回 `null`。
- `Score`：右手指法既有承载不变；**未改** `contracts/schema/*.json`、`contracts/idl/Model.kt`、`contracts/recognition/schema/line-result-1.1.schema.json`；`contracts/.snapshot` 仍 `f3019b9298060006c789bf7cf7520c7d02055902f3d1569ca2e0107671dbf9da`；`validate_schemas` 5 OK。
- SQLite / MusicXML 保存、回读、显示路径沿用既有 `finger_right` 链（本轮未改任何 Kotlin 业务逻辑）。

## 身份 / 构建 / 测试

- **source `0dc95fd67ac4c3f1fadc75cc97ee32dde628c50d21f12bbd514a8c67d0ad50fc`**（`worker.py --print-identity`）；`lock.json` 与 `ios/.../LocalRecognitionHost.kt` 的 `VERIFIED_LOCAL_DETECTOR_IDENTITY.sourceSha256` 已同步；`test_lock_identity` **2/2**。weights `0d62838e…22cd`、params `20a813f4…9b55` 未变。
- Python **270/270**（= slice185 的 265 + 5 个 `BelowStaffFingerRowTests`：单对拒绝；真 f/fff 保持 dynamic；两对确认并绑 i/m + 消掉该行 dynamic；水印 180 阈值；s02 式密行 band_cover 状态不变）。
- JVM 六套 `--rerun-tasks` **1995/1995**（recognition 416 / musicxml 126 / layout 333 / ui 137 / ios_app 954 / cli 29；0 fail/error/skip）；`:tools:recognition-cli:installDist` exit0；`MODE=release bash ios/build_app.sh` exit0 → **release `01833d5442ed7aaddb90cb109135d5cbd2e9cef5088eb61ffc19f0708bd5f432`（50,986,976 B）**；`contracts/validate_schemas.py` 5 OK。

## 固定 63 系统重放 / 审计 / 评分

- 重放脚本 `artifacts/after-slice186/replay_d053_slice186_worker.py`，与 slice185 同样的 63 个固定输入（`replay-inputs-r215` + context + finger-context + expression-context），真实 `DetectorWorker` 顺序执行，exit0、63/63 schema pass。
- **审计**（`audit_d053_slice186_below_staff_fingers.py` → `audit-below-staff-fingers-slice186.json`）：
  - 与 R225 重放相比，**只**改 `event.finger_right` 与 `event.dynamic`；把这两个字段都归零后 **63/63 与 slice185 重放逐字段完全相等**（`old_fields_zero_regression=true`）。
  - `finger_right` **null → i/m 68 条**（**i 34 + m 34**），全部在 `p003-s02`（31：i15/m16）、`p003-s03`（28：i14/m14）、`p003-s04`（9：i5/m4）；`dynamic` **f/fff → null 30 条**（s03 23 + s04 7）；其余 60 份整份字节相同。
  - 既有真 dynamic 131 条全部保留：**dynamic 131/131 full**；**fingering_right 89/89 full**（原 21 条 + 新 68 条）。
- **评分**（`audit-live/score_d053_slice186_below_staff_fingers.py` → `marking-score-r226.json`，truth 936 未改）：
  - **fingering_right 89/89 full（identity 89、matched 89、missing/incomplete/wrong/extra 0）**；
  - **dynamic 131/131 full（extra 0）**；
  - 总表 **full 856 → 924/936（98.7179%）**、**identity 859 → 927/936（99.0385%）**、matched 863 → **931**、missing 73 → **5**（accent 1 + other_mark 4）、incomplete 4（tuplet）、wrong 3（ornament slash）、extra 31 → **1**（hairpin，D-111）。
  - 其余 16 类与 R225 逐项相同（`other_categories_equal_r225=true`）；`technique_text` 2/2 full 保持。

## 下一轮

独立 QA 在 release `01833d54…f432` 上验证：source/identity/lock、63 重放与评分、finger_right 89/89 / dynamic 131/131 的回归与全表、真实 App 15 页识别→保存→重开与既有 fingerprint/dynamic XML/显示不回归。之后按台账继续 D-111 / D-113 / D-114 / D-115，再全量复评。
