# V21-203 · 首个真实 observations producer：accidental（v45）

日期：2026-12-22。依据：用户批准 Q-01（`LineResult 1.1` 与双版本解析），以及 `ROUTE-v2.3` §50 / `Q01-LINE-OBSERVATIONS-IMPLEMENTATION.md` §4 的下一项「producer / S3 语义 / S5 边界」。本轮只做 **producer**；不改冻结 1.0、不改 Q-01 契约、不改 detector/阈值/模型、不改 S3/S4/S5、不切产品。

## 1. 落盘范围

- 新增 `tools/local-pitch-detector/observation_producer.py`：本机检测器研究宿主的第一个真实 observations producer。
- 修改 `tools/local-pitch-detector/worker.py`：适配器返回的严格 `LineResult 1.0` 经 `observation_producer.enrich_from_detector_files` 升级为 1.1 后再序列化、返回、计算 `line_result_sha256`；worker 的 source 身份清单纳入 `observation_producer.py`。
- `lock.json` 的 `source_sha256` 按真实文件/运行时重新计算为 `9d63f20659d474f8b07bb5254078942a54986904505474e2d8079b857a2d243c`；其余身份字段不变，协议版本仍为 `local-pitch-detector/1.0`。
- 新增 `tools/local-pitch-detector/test_observation_producer.py`（6 条纯 stdlib 单测）及 `test_worker.py` 一条接线/重算哈希测试；Python 共 **13/13**。
- 不改 `contracts/`、`core/recognition/`、`_ci/`、产品 UI/队列/模型网关。

## 2. producer 的口径（严格按 Q-01 O-01–O-06）

**当前只发射 `kind=accidental`，其余 7 类不发射**（缺同 kind/对象分、完整对象或有效生产证据，不能编造）：

- 原料：worker 本次真实适配器运行留下的 `detector-raw/raw-adaptive/page-01-sys{order}.json` 原始检测、`normalized-systems/meta.json` 的 staff 坐标和规范化检测 PNG；不读取真值、不联网。
- 准入沿用 v12 既有 `detect_notation_state`（v7/v9 的同类阈值与字形/高度/范围门），**没有新增/调整阈值或改写检测器**。该门当前接受 `accid_sharp`、`accid_natural`、`accid_flat`；`accid_dsharp` 虽在类映射表中可表示为 `double_sharp`，但 v12 门不接受它，因此本轮实际不会产出 double_sharp/double_flat。缺的类就缺，不以错类分替代。
- `confidence` = 该原始 `accid_*` 行的同类 detector-local 分，不是校准概率；`bbox` = 该原始字形 `xyxy` 经规范化检测尺寸 (w=2380, h=meta.bottom) 归一到 `[0,1]`，不拿邻近音符/数字框顶替。
- 关联：把已接受 `LineResult` 事件的归一化 bbox 回算到检测像素，采用 v12 既有附着几何（字形右侧、到下一小节线前、水平 ≤5 staff spaces、垂直 ≤0.9 staff spaces，先取最早音列再取 y 最近）；只读 `kind=note` 事件。`event_ids` 只列这个直接附着的首个音符事件，不冒称其后同小节所有受影响事件；找不到附着事件就不发射（accidental 不允许空引用）。
- `id` 按几何排序后顺序赋 `obs-accidental-NNN`，重复运行与输入顺序稳定；只新增 `observations` 并把 `schema_version` 改为 `recognition.line_result/1.1`，不修改任何语义事件、时值、音高或 uncertainty。
- 真实适配器没有原始证据文件时（仅限假适配器/单测）保持原 1.0 返回；有证据目录但半缺失则抛 `OUTPUT_INVALID`，不产半成品。

## 3. 真实运行证据

环境：本机 Mac、CPU、现有 v12 权重/运行时、S1 p001 的 4 个真实 system 裁图；经 `:tools:recognition-cli:installDist` 的 `local-detect` 走完整 JVM 严格解析与身份锁。**p001 是此前已见研究样本，不是新盲测，也没有独立人工真值核对这 5 个字形**；本证据只证明真实 producer 能运行并给出契约合法观察，不证明准确率。

| system | events | uncertainties | observations | 观察摘要 |
|---|---:|---:|---:|---|
| p001-s01 | 63 | 6 | 2 | sharp 0.997→`n002`；sharp 0.984→`n020` |
| p001-s02 | 71 | 6 | 2 | sharp 0.997→`n001`；sharp 0.999→`n063` |
| p001-s03 | 72 | 4 | 1 | sharp 0.995→`n021` |
| p001-s04 | 60 | 0 | 0 | 该行无原始 accid 候选 |
| **合计** | **266** | **16** | **5** | 4 份均为 `recognition.line_result/1.1` |

- 4 份 p001 结果均由宿主 `LineResultParser` 严格读入并核对身份；另用 `jsonschema` Draft 2020-12 对 4 份 1.1 结果做 schema 校验全通过（`jsonschema` 仅作独立校验，不进入产品依赖）。
- 同命令重复运行 p001：4 个输出文件逐字节相同；结果 SHA-256：s01 `e946bcfe…`、s02 `57f576b4…`、s03 `e945d7e9…`、s04 `1948d654…`（完整哈希见证据 JSON）。
- 对无原始 accidentals 的 p000-s01 也实跑：1.1、30 个事件、`observations=[]`，宿主严格解析通过。
- 证据：`evidence/route-detector-2026-12-22-v45-accidental-observations-producer/`（README + `real-run-summary.json`）。

## 4. 回归与构建

- Python：`python3 -m unittest discover -s tools/local-pitch-detector -p 'test_*.py'` → **13 tests OK**（worker 7 + producer 6）。
- `core:recognition:jvmTest --rerun-tasks` → **10 套件 / 140 tests / 0 失败**；`tools:recognition-cli:test --rerun-tasks` → **5 套件 / 22 tests / 0 失败**。
- `compileKotlinJvm`、`compileKotlinIosArm64`、`compileKotlinIosSimulatorArm64`、`compileAndroidMain`、`checkCoreDependencies` 全部通过（`ANDROID_HOME=$HOME/Library/Android/sdk`）。
- `python3 contracts/recognition/validate_recognition_schemas.py` → 5 schema OK；真实 1.1 输出 Draft 2020-12 独立校验通过。
- 未改契约，1.0 文件字节、`.snapshot` 未动；`lock.json` 是唯一被刷新的身份锁，原因是 worker 源码变化而非权重/运行时变化。

## 5. 边界、已知问题与下一项

- **已推进**：真实 observations 从 0/8 类可填提升到 **1/8 类（accidental）有可运行 producer，并在真实已见样本产出 5 条合法观察**；这不解锁其余 7 类，不改变先前「0/8 可完整诚实填」在 v38–v41 当时的历史事实（其余 7 类仍缺）。
- **未改**：D-079–D-082 等原始 detector 错类候选未修；producer 只沿用 v12 门，不保证观察都是真字形；D-046–D-086 依旧只登记。原始 5 条未做独立真值确认，不报观察准确率。G0 写权边界因 `tools/local-pitch-detector/` 未被任何角色认领而失败（该目录 v14 既有、本轮新增文件也在其中），登记 **D-087**，未自行改 roster/门禁；其余 G0 检查项通过（视觉回归按 `VISUAL_SKIP=1` 跳过）。
- **未接**：S3 仍只有既有 R-09 版本/引用/主体校验，没有把 observation 当语义事实的新规则；S4 仍只有 O-05 保守守卫，无 observation 修改/删除补丁；S5 `ScoreAssembler` 仍需 Q-02 边界决定，仍不造 Score/AcceptedPage/RecognitionEvidence；产品旧 OMR 未切换。
- **下一轮计划项**：仍在 V21-203，先只读评估/设计 S3 对 accidental observation 的**可证语义一致性规则**（只在有调号/作用域可证时使用观察，不猜、不改阈值），并据实报告是否需要新规则编号或用户裁定；Q-02/S5 与产品验收继续按各自边界停。若决定继续扩展 producer，先补真实同 kind 证据源，不用 0/1.0 或错类分填充其他 7 类。
