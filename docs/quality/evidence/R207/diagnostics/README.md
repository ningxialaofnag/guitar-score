# R207 诊断证据（第三步归因）

本目录是 [R207.md](../../../R207.md) §四的原始诊断产物副本（主会话的 `/tmp/r207-*` 会随重启消失，
可核查的部分已复制入仓）。所有图像输入与 R207 正式运行相同：
`/tmp/gs-quality/sueno/pages/p01..p10.png`（2481×3509，SHA-256 见 [../manifest.json](../manifest.json)）。
真值与严格口径同 R206，未改。

## 文件

| 路径 | 是什么 | 怎么产生 |
|---|---|---|
| `attribution/attribution.json` | 全部变体的严格指标汇总（含 per-page 数组） | 对每个变体的 10 页 MusicXML 用 `tools/omr-corpus/strict_compare.py` 重评后汇总 |
| `attribution/token_lcs.py`、`attribution/token-lcs.tsv` | 官方 CPU vs Kotlin 原版开关的 token 级 LCS | 读 `tokens-official-cpu/` 与 `tokens-kotlin-reference/`，前 6 列（rhythm,pitch,lift,articulation,slur,position）逐行比较 |
| `attribution/staff_geometry_compare.py`、`attribution/staff-geometry.tsv` | 两边 staff 检测网格点/角度差 | 读 `staff-dumps/official/` 与 `staff-dumps/kotlin/` |
| `attribution/dump_official_tokens.py` | 官方 token dump 脚本 | 官方 1.0.0 venv，`ProcessingConfig(...)` + `detect_staffs_in_image` + `repair_systems` + `parse_staffs`，`use_gpu_inference=False` |
| `attribution/gen_official_pipeline_ref.py` | 官方预处理参考 dump 脚本 | 同一官方 venv 的 load/preprocess（生成 `/tmp/r207-pipeline-ref`，未入仓） |
| `tokens-official-cpu/pXX.tsv` | 官方 CPU token（6 列） | 上面的 `dump_official_tokens.py`（`--gpu no` 同款 CPU 路径，ORT 1.32.0） |
| `tokens-kotlin-reference/pXX.tokens.tsv` | Kotlin 原版开关 token | `omr-corpus homr-kotlin --page … --out … --drop-duplicate-pitches --threads 4 --dump-tokens …`（**无** `--guitar-8vb`、**无** `--skip-tab-systems`；自动修复不改 token 流） |
| `strict-official-cpu/` | 官方 1.0.0 `--gpu no`（ORT 1.32 CPU）严格报告 | 官方 venv 跑 10 页后 strict_compare；**第四步固定参考** |
| `strict-official-cpu-guitar/`、`strict-official-default-guitar/` | 官方 CPU / 默认 CoreML 输出只加 `<clef-octave-change>-1</clef-octave-change>` 的严格诊断 | 单变量：只给 plain G2 加八度变更，其他字节不动；**不是第一步正式分数** |
| `strict-kotlin-guitar-only/` | Kotlin `--guitar-8vb`（无 skip、保留重复音、autoRepair 默认开） | CLI 10 页 |
| `strict-kotlin-guitar-skip-drop/` | Kotlin `--guitar-8vb --skip-tab-systems --drop-duplicate-pitches`（autoRepair 默认开） | CLI 10 页 |
| `strict-kotlin-officialflags/`、`-guitar/` | Kotlin 原版开关（`--drop-duplicate-pitches`，无 skip/吉他）+ autoRepair 开（另一个变体加吉他八度） | CLI 10 页（或 dumpAutoRepairResults 的 final XML） |
| `strict-kotlin-before-auto/`、`-guitar/` | 同上去掉 autoRepair 的「修复前 XML」（`musicXmlBeforeAutoRepair`） | R207 `dumpAutoRepairResults` 变体；`-guitar` 是加了八度诊断 |
| `strict-kotlin-app-equivalent/` | CLI 与 App 真实入口同指标（`app/cli-staff-audit` 输出的严格报告） | 对仓内 `../app/cli-staff-audit/` 复评；与 `../app/strict-report.json` 逐项同值 |
| `parity-lines.txt` | 10 页 autocrop/resize/CLAHE/segnet mask 对照行 | `R207HomrParityDiagTest.compareTenPagesWithOfficialPythonReferences`（`R207_PIPELINE_REF_ROOT=/tmp/r207-pipeline-ref`） |
| `autorepair-lines.txt` | 10 页 autoRepair 触发项 | `R207HomrParityDiagTest.dumpAutoRepairResults` |
| `variant-runs.log` | Kotlin 变体跑批日志 | 逐页 `homr-kotlin` |
| `layout-p02/layout-p02-resized.log` | p02 在 1920×2716 rawGray 上的版面检测 | `omr-corpus layout --page /tmp/r207-analysis/resized-p02.png --no-deskew`（该 resized 图即 `HomrResize.resizeToTargetWidth` 输出） |
| `layout-p02/p02-band-system2*.png` | system 2 裁图（整条与左半） | 从上面的 resized p02 裁出 y=1140..1410，供核对「真实五线谱 vs 6 线 TAB」 |
| `staff-dumps/official/pXX.txt` | 官方 staff 检测网格 dump | 官方 `detect_staffs_in_image` 的 `debug.staffs`（[官方格式由 `/tmp/r207-analysis/dump_official_staffs.py` 导出](attribution/)） |
| `staff-dumps/kotlin/pXX.txt` | Kotlin staff 检测网格 dump | `omr-corpus homr-kotlin … --dump-staff-info …`（原版开关，同 `tokens-kotlin-reference`） |

## 复核要点（与 [R207.md](../../../R207.md) 一致）

- 官方第一步正式结果在 `../official/strict-report.{md,json}`：严格 0/1644，不要拿诊断的 190 冒充官方分数。
- 官方 CPU 参考与官方默认 CoreML 自己不同（pred_pitched 3111 vs 3101），第四步固定官方 CPU（ORT 1.32）。
- p02 system 2 是**真实五线谱**（5 条谱线 + 左侧高音谱号），检测多出的第 6 条是密集 32 分音符的符梁：
  `layout-p02-resized.log` 的 6 条线中，1238.5 那条暗像素占比 0.756、最长连续暗段 28 px；1253.0–1311.5
  五条为 0.993、约 1530 px。`--skip-tab-systems` 把它涂白后 p02 staff 6→5、小节 12→10。
- `keepDuplicatePitchNotes` 的 A/B 用 `strict-kotlin-guitar-skip-drop`（drop）对
  `strict-kotlin-app-equivalent`（keep，默认），其余 CLI 设置相同（skip+guitar+autoRepair 默认开）。
