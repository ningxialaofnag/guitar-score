# v19 S5 接入评审：现有局部检测结果还不能产出合法的 Score / MusicXML / 验收页

2026-12-22。计划出处：`ROUTE-v2.3-SYMBOL-DETECTOR.md` §24 下一步；`IMPLEMENTATION-PLAN.md` 中 V21-501 及 S4-EVIDENCE-CACHE 的「可按计划继续装配/接入调研」。本轮**只读**清点当前 103 份唯一严格 `LineResult` 和既有 S5 接口/冻结 Score 契约，判断 S5「行→系统→页→整本、Score、证据包、pendingList」有什么可以开始、什么会被阻断。

**本轮没有可调用的 S5 实现，因此不制造 Score、不生成假证据包、不把 pitch-only 数据写成已装配。** 没有改 `RecognitionServices.kt` 的 `ScoreAssembler` 接口、`contracts/idl/Model.kt`、冻结 Schema、产品代码、模型或阈值；没有联网。

## 1. 输入与口径

与 v17/v18 同源的 **103 份唯一严格 `LineResult` / 4448 事件 / 167 uncertainties**（v12 Sor 桥35、v13《彝族舞曲》63、v15《Leyenda》4+扫描1；v14 复跑四份逐字节重复不计）。按下表分别统计，**不把不同来源 PDF 里同名的 `p000`、`p003` 混成同一本谱**：

| 数据集 | LineResult | 事件 | 证据的页结构 | PageManifest |
|---|---:|---:|---|---|
| v12 Sor 桥 | 35 | 1108 | 从 system_id 可推断 6 页 | **无**（只有严格结果，无 manifest/原页栅格） |
| v13 《彝族舞曲》 | 63 | 3159 | 15 个 manifest 页，63/63 系统齐全 | 有 15 页 |
| v15 《Leyenda》p1 | 4 | 144 | 1 个 manifest 页声明 5 系统，仅成功 4 系统，缺 p000-s01 | 有 1 页（不完整） |
| v15 真实扫描 p4 | 1 | 37 | manifest 只声明 1 个系统，实际该页肉眼不止一个（D-049） | 有 1 页（仅 manifest 内齐全） |

**manifest 对照**：17 个 manifest 页共声明 69 个系统，有 68 份 `LineResult`。**16/17 页与 manifest 齐**（v13 15 页 + 扫描1页），1 页部分（Leyenda 缺 s01）。页内系统 `order` 均从1连续、无洞；68份已提供系统的 `system_id` 和 `crop_sha256` 与 manifest 逐项相等（68/68）；v12 35份因无 manifest 无法做该绑定。这里的“齐全”只针对 manifest，不代表 S1 找全了真实页（D-049）或整本可接受。

复现（只读、Python 标准库）：

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v19-s5-access-review/audit_s5_access.py
```

两次运行及异路径输出逐字节相同。`s5-access-audit.json` SHA-256：`18b21c9af026f38c5f0ee292f9cd587f61c1e16dac8f946e64afee4d84371fbc`；`audit_s5_access.py` SHA-256：`08c3854b13c6e4ab9508a783bef87dd7d0f528af6ffac9daacffba6f64351260`。JSON 内有所有输入文件/ manifest SHA、每页覆盖明细、每数据集字段计数。

## 2. S5 装配当前缺什么（逐项实测）

### 2.1 没有真实小节、时值、声部、连线、反复结构

| 项目 | 实测（103 份 / 4448 事件） |
|---|---:|
| 每份 `LineResult` 的 `measures` 数 | **1**（103/103） |
| 小节 `number` | **全部 0**（103/103） |
| `barline_end` | **全部 `unknown`**（103/103） |
| `measures[].attributes` 非 null | **0/103** |
| `duration` / `type` / `onset` / `tie` / `slur` / `tuplet` 为 null | **各 4448/4448** |
| `kind` / `rest` / `grace` / `dots` | 全部 `note` / false / false / 0 |
| `voice` / `staff` | 全部 `unspecified` / 1 |
| `texts` / `unknown_symbols` | 各 0 条目 |
| 各份 warnings | 103/103 `milestone_pitch_only`、`treble_only`、`key_time_clef_placeholders_not_claims` |

冻结 `Score` 的 `Measure` 必填 `start_tick`/`duration_ticks`，`Event` 必填 `onset_tick`/`duration_tick`/`pitch_midi`/`pitch_name`/`note_id` 等（`contracts/idl/Model.kt`）。当前数据**没有一个可用的真实小节或节奏事件**：不能从全系统合成桶生成连续 `measure_index`，不能算小节长度/onset，也不能保留反复、一二房、跨行/跨页 tie/slur；`pitch_midi` 还需要未在 `AcceptedPage` 中携带的 tuning/capo 等元信息。把它伪装成整本 Score/MusicXML 将违反“未通过/待人工不能伪装”的契约。

### 2.2 原始事件 ID 只保证系统内唯一，不能直接作为 `Score.Event.note_id`

本地检测器每条系统都从 `n001` 起编号；原始 ID 在本数据集内跨系统大量重复：

| 数据集 | 事件 | 原始唯一 ID | 原始 ID 重复多出的次数 | 按“系统ID + 原始ID”唯一数 | 按“页ID + 原始ID”唯一数 |
|---|---:|---:|---:|---:|---:|
| v12 Sor | 1108 | 48 | 1060 | 1108 | 225 |
| v13 《彝族舞曲》 | 3159 | 102 | 3057 | 3159 | 941 |
| v15 Leyenda | 144 | 36 | 108 | 144 | 36 |
| v15 扫描 | 37 | 37 | 0 | 37 | 37 |

每系统内事件 ID 唯一（系统作用域后 4448/4448 唯一），但**按页或按书直接用原始 ID 会碰撞**（v13 按页仍只有941个不同值）。S5 必须在装配时建立稳定、全局唯一的 `note_id` 命名空间，并同步重写对事件 ID 的 `uncertainties`/pending/纠正记录引用；这只是必要转换规则，不是本轮改数据或修契约。

### 2.3 `AcceptedPage` 需要真实 `RecognitionEvidence`，当前没有

`RecognitionServices.kt` 的 S5 入口是：

```kotlin
interface ScoreAssembler {
    fun assembleScore(pages: List<AcceptedPage>): AssembledDraft
}
data class AcceptedPage(
    val manifest: PageManifest,
    val lines: List<LineResult>,
    val evidence: RecognitionEvidence,
)
```

- 清点 `docs/recognition-v2.1/evidence/` 下所有 JSON：**0 份**具有 `schema_version="recognition.evidence/1.0"` 的契约 `RecognitionEvidence`。17 个 manifest 页里可安全构造的 `AcceptedPage` 数：**0**。
- v18 的 `s4-access-audit.json` 是证据审计摘要，不是 `RecognitionEvidence`；只跑了确定性 `UNCERTAIN` 桩，**没有**真实 calls/corrections/totals 契约对象，也没有保存合同化的 result hash。不能拿它冒充已接受页的证据包。
- S5 需要 `pendingList`、证据包/结果哈希；目前也无 `AssembledDraft` 实例、无真实 `Score`、无由 S5 产出的 MusicXML。若用空 `calls`/假哈希补齐，会使证据失真；本轮不做。

### 2.4 接口存在，实现尚不存在

生产源码 `core/recognition/src/commonMain/kotlin` 中 `ScoreAssembler` 只出现在声明文件 `RecognitionServices.kt`：**0 个生产实现类/对象**。V21-501 仍在计划中「待开」。因此本轮是**入口/数据契约的接入评审**，不是调用真实 `ScoreAssembler` 的运行结果；也没有跑 MusicXML 转换。

### 2.5 页/整本口径也不足

- v12 的 35 系统没有 `PageManifest`，不能接 `AcceptedPage`；从 ID 推断的 6 页不等于合法页证据。
- v15 的《Leyenda》只有第 1 页且 4/5 系统；v15 扫描只有第 4 页的唯一 S1 manifest 系统；两者都不是整本/整页完成输入。
- v13 虽为 15 页完整 manifest 集，但仍是已见《彝族舞曲》单页组合、无 `RecognitionEvidence`、无真实小节/节奏，不能拿它当整本验收或 K1–K6。
- `PageManifest` 的 `page_id`（`p000` 等）是索引/文件内 ID，不是印刷页码；当前没有印刷页码/原谱页→排版页映射的记录。S5 若要“保留原谱页→排版页映射”，需要装配层产生并接受检验；当前没有 `Score`/布局页可核。

## 3. 结论与登记

**S5 当前不能从现有局部检测结果得到合法的 Score / MusicXML / 验收页。** 已有数据足以证明输入是“每系统一个合成小节桶、只有音高子集”，而不是可供装配的全本乐谱。v17 的 S3 占位、v18 的 S4 整行重复裁图已分别登记；S5 入口又发现三个独立硬缺口：原始事件 ID 只系统内唯一且需稳定重编号；`AcceptedPage` 所需 `RecognitionEvidence` 为 0；`ScoreAssembler` 未实现且 `Score` 所需真实小节/时值/元信息不可从当前输入得出。按“发现问题只登记、不修”的规则登记 **D-053（未修）**；D-046–D-052 保持未修。

**不能写成**：不是 S5 完成、不是 MusicXML 转换成功、不是整本装配、不是 K1–K6，不把 16 个“manifest 齐全页”写成16页真实乐谱准确或可接受。

**本轮未做**：未改 `RecognitionServices.kt`、`contracts/idl/Model.kt`、冻结 schema、core/recognition 产品实现、CLI、模型/阈值/产品开关；未造 `Score`/evidence/AcceptedPage；未接真实模型、未联网。

## 4. 下一步与待决

先把 v17–v19 的阻断汇总为施工前决策单：v21-501 S5 需要 (a) 真实小节/节奏/声部/连线/反复与 tuning/meta 由哪一层产出并如何传入 `assembleScore`，(b) `RecognitionEvidence` 的持久化/装配接口由哪张卡负责，(c) 事件 ID 命名空间与引用重写规则，(d) D-046 的 S1 600dpi 阈值处理顺序。用户确认前保持只登记，不擅改冻结契约、规则、引擎或路线；可按计划继续做不越界的接入调研/原型证据，但不宣称 S5 或接通。

## 5. 收尾

- 计划出处：`ROUTE-v2.3-SYMBOL-DETECTOR.md` §24；`IMPLEMENTATION-PLAN.md` S4-EVIDENCE-CACHE 下一轮「可独立推进的装配/接入调研」；V21-501 输入面评估。
- 完成项：`audit_s5_access.py`、`s5-access-audit.json`、本报告；103/4448/167 全量字段/ID/页结构清点与两次逐字节复现。
- 新登记的问题：**D-053（未修）**：S5 前置缺口（真实小节/节奏/元信息、事件 ID 命名空间、`RecognitionEvidence` 缺位、实现未开）。
- 下一轮计划项：汇总阻断决策单，继续不越界的接入/原型调研；在用户决定前不改冻结契约/规则/引擎/阈值，不制造 Score/证据包。
