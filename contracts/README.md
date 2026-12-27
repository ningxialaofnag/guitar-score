# 契约区（contracts/）

> 契约版本 `1.4.0` · 任务卡 T-0001 · 唯一写权：A0
>
> **五分钟读法**：
> 1. 先看本页「九个接口」与「五个 schema」两张表，找到你要用的那个文件；
> 2. 打开对应的 `.kt`（签名）与 `.md`（行为契约），**不要只读签名**；
> 3. 要改字段/语义，直接看「契约变更分级」，按级别走流程；不要“先改着，回头统一”。

---

## 1. 目录

```
contracts/
├── .snapshot                  # 哈希锁：改了契约必须 bash _ci/g0.sh --seal
├── README.md                  # 本页
├── build.gradle.kts           # :contracts KMP 模块：把 idl/ 与 test/ 直接编成源码
├── errors.md                  # 错误模型：什么该抛、什么必须回退/进未解析节点
├── validate_schemas.py        # 机器校验（stdlib only）：JSON/draft/$ref/F-03/F-04
├── bridge/                    # 契约 DTO ↔ core/model 值对象映射（T-0004，见 §7.1）
│   └── TuningBridge.kt
├── idl/                       # 九个接口 + 共享类型 + 行为契约
│   ├── README.md
│   ├── Model.kt               # 数据类/枚举（字段名与 schema 逐字一致）
│   ├── Errors.kt              # 异常与错误码
│   ├── KnowledgeBase.kt/.md
│   ├── ScoreParser.kt/.md
│   ├── Semantics.kt/.md
│   ├── FingeringSolver.kt/.md
│   ├── LayoutEngine.kt/.md
│   ├── Renderer.kt/.md
│   ├── AudioAnalyzer.kt/.md
│   ├── Calibrator.kt/.md
│   └── OmrEngine.kt/.md
├── schema/                    # 五个 JSON Schema（draft 2020-12）
│   ├── README.md
│   ├── score.schema.json
│   ├── event.schema.json
│   ├── layout-result.schema.json
│   ├── fingering-result.schema.json
│   └── practice-report.schema.json
└── test/                      # 九个符合性测试骨架 + 断言助手
    ├── README.md
    └── *ConformanceTest.kt
```

---

## 2. 九个接口

| # | 接口 | 关键方法 | IDL | 行为契约 | 符合性测试 | 隐性条款 |
|---|---|---|---|---|---|---|
| 1 | `KnowledgeBase` | `load/tuning/fretPitch/weights` | [kt](idl/KnowledgeBase.kt) | [md](idl/KnowledgeBase.md) | [kt](test/KnowledgeBaseConformanceTest.kt) | **H1** load 回退 |
| 2 | `ScoreParser` | `parse(bytes, format)` | [kt](idl/ScoreParser.kt) | [md](idl/ScoreParser.md) | [kt](test/ScoreParserConformanceTest.kt) | **H2** 不丢节点 |
| 3 | `Semantics` | `expand/validate` | [kt](idl/Semantics.kt) | [md](idl/Semantics.md) | [kt](test/SemanticsConformanceTest.kt) | **H3** 4× 防护 |
| 4 | `FingeringSolver` | `solve/resolveLocal` | [kt](idl/FingeringSolver.kt) | [md](idl/FingeringSolver.md) | [kt](test/FingeringSolverConformanceTest.kt) | **H4** 锁定 |
| 5 | `LayoutEngine` | `build` → `LayoutResult{system/eventX/invalidate}` | [kt](idl/LayoutEngine.kt) | [md](idl/LayoutEngine.md) | [kt](test/LayoutEngineConformanceTest.kt) | **H5** eventX 唯一 |
| 6 | `Renderer` | `draw(sys, xform)` | [kt](idl/Renderer.kt) | [md](idl/Renderer.md) | [kt](test/RendererConformanceTest.kt) | **H5** 只画不算 |
| 7 | `AudioAnalyzer` | `onset/pitch` | [kt](idl/AudioAnalyzer.kt) | [md](idl/AudioAnalyzer.md) | [kt](test/AudioAnalyzerConformanceTest.kt) | 置信度必填 |
| 8 | `Calibrator` | `begin/feed/finish` | [kt](idl/Calibrator.kt) | [md](idl/Calibrator.md) | [kt](test/CalibratorConformanceTest.kt) | 增量/不跨小节 |
| 9 | `OmrEngine` | `recognize(page)` | [kt](idl/OmrEngine.kt) | [md](idl/OmrEngine.md) | [kt](test/OmrEngineConformanceTest.kt) | bbox/置信度/来源 |

**语言**：Kotlin Multiplatform `commonMain`，零平台依赖；一套代码编到 `jvm` / `iosArm64` / `ohosArm64`（ADR-009、F-13）。接口方法用 camelCase，数据类字段用 snake_case（与 JSON 一致，不做命名转换）。

**编译**：`contracts/idl` 与 `contracts/test` 由 `:contracts` 模块直接作为源集编译，不复制、不搬文件；入口是 `settings.gradle.kts` 的 `include(":contracts")`。`core/*` 通过 `api(project(":contracts"))` 使用契约类型（`core:model` 例外，见 §7.1）。

---

## 3. 五个 schema

| Schema | 覆盖 | 关键约束 | 根对象 `version` |
|---|---|---|---|
| [`score.schema.json`](schema/score.schema.json) | 谱面：声部、小节、事件、跳转/反复结构、未解析节点 | 小节 0 起连续；定弦恰好 6 根（F-06） | 必填 |
| [`event.schema.json`](schema/event.schema.json) | 音符/休止、时值、音高、**tie 与 slur_ids 分开**、技法、已选指法 | 休止时 pitch/step 全 null；装饰音 duration=0（F-03） | 契约文件级 |
| [`layout-result.schema.json`](schema/layout-result.schema.json) | system 划分、`event_x`、glyph、分页、失效原因 | `event_x` 与 span 一一对应；失效原因是集合 | 必填 |
| [`fingering-result.schema.json`](schema/fingering-result.schema.json) | 候选、逐音 assignment、七项代价、锁定 | 候选 ≤3；代价七键固定；硬约束违反必须空 | 必填 |
| [`practice-report.schema.json`](schema/practice-report.schema.json) | 逐音对错、置信度、三档、错误分级、汇总 | 低置信不计入正确率；`accuracy` 口径写死 | 必填 |

**每个 schema 文件顶层都有 `version: "1.4.0"`**（契约文档版本）；根数据对象另有实例级 `version`（数据模型版本）。两者都改才叫版本升级。

---

## 4. 五处隐性条款（必须遵守的“签名看不出来”）

这五条是并行开发里最容易“签名对了、行为错了”的地方；每一条都有专门的行为契约与测试。

| 编号 | 条款 | 落点 | 怎么验（红绿） |
|---|---|---|---|
| **H1** | `load` 失败必须回退默认值，不许抛到上层 | [KnowledgeBase.md §3](idl/KnowledgeBase.md) | 非法版本/坏配置：不抛、`is_fallback=true`、仍能 `fretPitch` |
| **H2** | `parse` 不许丢弃无法映射的节点（进 `unparsed_nodes` / 任务卡 `unparsedNodes`） | [ScoreParser.md §3](idl/ScoreParser.md) | 未知节点保留 `raw_fragment/parent_path/order_index`；往返数量不变 |
| **H3** | `expand` 必须有死循环防护，上限 = 谱面事件数 × 4 | [Semantics.md §3](idl/Semantics.md) | `D.S.` 自指样本 2 s 内抛 `ExpandLoopException`，不挂死 |
| **H4** | `resolveLocal` 必须尊重锁定，重算不覆盖用户修改 | [FingeringSolver.md §3](idl/FingeringSolver.md) | 锁定音 / `user_modified` 逐字段不变；窗口外不变 |
| **H5** | `eventX` 只有一个来源，渲染层不许自算横向坐标 | [LayoutEngine.md §4](idl/LayoutEngine.md) · [Renderer.md §3](idl/Renderer.md) | 五线/六线 x 差 <0.5 px；假画布捕获值 == `event_x` |

另有四条所有接口共用的隐性条款（手册 §3.4）：**后台线程、可取消（50 ms）、幂等（含随机种子）、硬耗时预算（超预算即失败）**。见 [idl/README.md](idl/README.md#线程--取消--预算隐性条款所有接口共用)。

---

## 5. 契约变更分级

> 一句话：**新增可选字段 = MINOR；改语义/删字段/改必填 = MAJOR。** 任何改动都必须同步 schema + IDL + 行为契约 + 符合性测试 + `.snapshot`，缺一不可。

| 级别 | 允许的改动 | 谁批 | 兼容窗口 | 同步物 |
|---|---|---|---|---|
| **PATCH** | 注释、文档、测试补充；不改任何 wire 字段/签名 | A0 单人 | 无 | `.md` / 测试；`.snapshot` 重盖章 |
| **MINOR** | 新增**可选**字段；新增接口方法（带默认实现/默认参数）；新增枚举值（消费方需容忍 unknown） | A0 | 一个波次（约 5 周），双向兼容 | schema + `Model.kt` + `.md` + 测试 + `.snapshot`；通知全部消费方 |
| **MAJOR** | 改字段含义/单位/默认值；删字段；改类型；改必填性；改 `event_x` 语义；拆结构 | A0 + 集成负责人 + 全部消费方；走 **RFC-2 双签** | 两个波次，必须有迁移脚本 | 全部 + `docs/` 方案同步修订 + 下游 24 h 内同步 |

**操作步骤（MINOR/MAJOR）**：

1. 提 RFC（编号写进提交信息），说明：改哪个字段、为什么、影响哪些模块、怎么迁移。
2. 改 `contracts/schema/*.json`（`version` 升位）→ `contracts/idl/*.kt` → `.md` → `test/`。
3. 跑 `bash _ci/g0.sh --seal` 重盖 `.snapshot`。
4. 通知消费方；MAJOR 需等全部签完再合。
5. 合并顺序：契约 PR 先合 → 被依赖者（model → semantic → fingering → layout → client）再合。

**不许做的事**：在实现 PR 里“顺手”改契约；为了过测试改期望值；改了契约不盖章；用可空字段绕过语义变更（一次两次可以，三次就是 MAJOR 欠账）。

---

## 6. 谁读谁写（跨模块关系）

### 6.1 接口

| 接口 | 写实现（唯一） | 读/调用方 | 不可改的语义 |
|---|---|---|---|
| `KnowledgeBase` | A2 `core/theory` | A1、A5、平台配置加载 | `load` 不抛；定弦恒 6 根 |
| `ScoreParser` | A2 `core/musicxml` | A1、A3、A4、A6 | `unparsed_nodes` 三要素；`note_id` 稳定 |
| `Semantics` | A2 `core/semantic` | A1、A3、A4、A5 | `linear_index` 连续；4× 上限 |
| `FingeringSolver` | A1 `core/fingering` | A3、A4、A5 | 硬约束 0；锁定不变；候选 ≤3 |
| `LayoutEngine` | A3 `core/layout` | A4、A5、A6 | `eventX` 唯一；子集相对坐标不变 |
| `Renderer` | A3/A4 平台层 | A4 | 只画不算 x；Transform 回传 |
| `AudioAnalyzer` | A5 `core/audio` | A5、A4 | 置信度必填；静音无起音 |
| `Calibrator` | A5 `core/audio` | A4、A5 | 8 ms/音与曲长无关；<0.6 不计正确率 |
| `OmrEngine` | A6 `core/omr` | A2、A4 | bbox/置信度/来源；手写不写入 |

### 6.2 数据结构（schema）

| 结构 | 写入方 | 读取方 | 不可变字段（谁都不许改语义） |
|---|---|---|---|
| `Score` / `Event` | A2（解析/导入）、A6（识别） | A1、A3、A4、A5 | `note_id`、`onset_tick`、`duration_tick`、`pitch_midi`、`voice_index`、`staff_index` |
| `LinearTimeline` | A2（展开） | A1、A4、A5 | `linear_index`、`score_measure_index`、`pass_number`、`jump_reason` |
| `FingeringResult` | A1（求解） | A3、A4、A5 | `note_id`、`linear_index`、`cost_breakdown` 键名、`locked_note_ids` |
| `LayoutResult` | A3（排版） | A4、A5、A6 | `event_x`、`system` 边界、`mode`、`score_revision` |
| `PracticeReport` | A5（校准） | A4、A7 | 错误分类标签集、置信度门限口径、`accuracy_denominator` |

### 6.3 冻结项对照

| 冻结项 | 在本契约的落点 |
|---|---|
| F-01 字段集 | `schema/score|event|fingering-result` + `Model.kt` |
| F-02 线性序号 | `LinearEvent.linear_index`、`PlaybackMapEntry.linear_index` |
| F-03 延音/连音分离 | `Event.tie`（对象）与 `Event.slur_ids`（数组）；`Slur` 独立 |
| F-04 eventX 唯一 | `LayoutResult.eventX`、`SystemLayout.event_x`、Renderer KDoc |
| F-06 六线恒 6 线 | `Tuning.strings` 固定 6 项；`StaffLayout` 不建七线 |
| F-09 束宽 64 | `SolveOptions.beam_width = 64` |
| F-10 置信度门限 | `ConfidenceThresholds(0.85, 0.60)`、`ConfidenceTier` |

---

## 7. 共享类型与错误

- [`idl/Model.kt`](idl/Model.kt)：全部数据类、枚举、typealias（`Px/Tick/LinearIndex/MidiPitch`）。
- [`idl/Errors.kt`](idl/Errors.kt)：`BudgetExceededException`、`ContractCancelledException`、`ParseException`、`ExpandLoopException`、`ContractPreconditionException`。
- [`errors.md`](errors.md)：错误分类、`ParseErrorCode`、每个接口该抛什么/不该抛什么。
- 原则：**能回退的配置错误不抛**（H1）；**能进 `unparsed_nodes` 的解析问题不抛**（H2）；**物理无解不是异常**（`FingeringResult.unsolvable`）；只有“确实无法产出结果”才抛。

### 7.1 两套 `Tuning`：契约 DTO 与运行期值对象

T-0004 把 `contracts/` 接成 `:contracts` Gradle 模块后，两套 `Tuning` 不再是“同名巧合”，而是有明确分工的两种类型：

| | 契约 `com.guitarscore.contract.Tuning` | 模型 `com.guitarscore.core.model.Tuning` |
|---|---|---|
| 角色 | wire / 序列化 **DTO** | 运行期 **值对象** |
| 字段 | `version / tuning_id / name / strings`（与 `score.schema.json` 逐字一致） | 恰好 6 个 `Pitch`，按 6→1 弦（低→高） |
| 行为 | 无；只承载快照 | `pitchOfString`、`stringCount` 等不变量与换算 |
| 版本 | 带数据模型版本，可离线复现 | 不带版本；由所在乐谱的 `Score.version` 代表 |
| 来源 | `contracts/idl/Model.kt`（A0 定稿） | `core/model/Tuning.kt`（运行期模型） |
| 什么时候用 | 解析/导入/导出、跨进程或落盘、schema 校验 | 指法求解、指板表、乐理计算等纯内存逻辑 |

为什么保留两个而不是合并：

- 契约必须与 JSON Schema 字段逐字一致（`tuning_id`、`strings[].open_pitch_name` 等），且要带 `version` 做离线复现；这些字段对运行期算法是噪音。
- 模型必须轻、可比较、带行为（严格低→高、`pitchOfString`），不应被 wire 版本/显示名绑架。
- 合并会让 `core:model` 反向依赖 `:contracts`（`core:model` 是底座，必须保持零 core 依赖），或把 wire 适配塞进 `core/theory` 等业务模块；前者成环，后者让契约与实现互相锁死。

两套类型的唯一适配点是 [`bridge/TuningBridge.kt`](bridge/TuningBridge.kt)（包 `com.guitarscore.contract.bridge`）：

| 方向 | API | 校验/语义 |
|---|---|---|
| DTO → 值对象 | `ContractTuning.toModelTuning()` | 6 根、`string_id` 唯一且为 1..6、`open_pitch_midi ∈ 0..127`、按 6→1 严格低→高；不合法抛 `IllegalArgumentException` |
| DTO → 值对象（不抛） | `ContractTuning.toModelTuningOrNull()` | 同上，失败返回 `null`；H1 式“坏配置回退”用它 |
| 值对象 → DTO | `ModelTuning.toContractTuning(tuningId, name, version)` | 按 1..6 展开；`open_pitch_midi` 取权威 MIDI，`open_pitch_name` / `open_string_label` 由模型规范拼写生成 |

**依赖方向**：底座是 `core:model`（零 core 依赖）→ `:contracts`（只有 bridge 需要 `core:model` 的类型）→ 其余八个 core 模块；`core:model` **不**依赖 `:contracts`，否则成环。根任务 `checkCoreDependencies` 已按此收紧：`core:model → contracts` 会直接红。

**保真度**：DTO 的 `open_pitch_name` / `open_string_label` 是显示提示，可能用降号或任意文案；经运行期值对象回写时按模型规范（升号、`fullName`）重算，不保证逐字相等。以 `open_pitch_midi` 为权威；需要逐字保留原始显示文本的路径，直接在 DTO 层保存。

---

## 8. 校验与盖章

```bash
# 0) 一条命令：JSON 解析 + draft 2020-12 + $ref + F-03/F-04 哨兵
python3 contracts/validate_schemas.py

# 1) schema 能解析（最小检查）
python3 - <<'PY'
import json, pathlib
for p in sorted(pathlib.Path("contracts/schema").glob("*.json")):
    json.loads(p.read_text())
    print("OK", p)
PY

# 2) 合法 JSON Schema（可选，临时装到 /tmp，不进仓库）
python3 -m pip install --target /tmp/gs-jsonschema jsonschema
PYTHONPATH=/tmp/gs-jsonschema python3 - <<'PY'
import json, pathlib
from jsonschema import Draft202012Validator
for p in sorted(pathlib.Path("contracts/schema").glob("*.json")):
    Draft202012Validator.check_schema(json.loads(p.read_text()))
    print("SCHEMA OK", p)
PY

# 3) 契约哈希盖章（A0 在契约变更后执行）
bash _ci/g0.sh --seal
```

`.snapshot` 是哈希锁：改了 `contracts/` 却不重盖章，G0 第 4 条直接红。**盖章不是审批，只是让变更可见。**

---

## 9. 当前状态与待确认项

### 已完成

- [x] 9 个接口 Kotlin 声明 + 行为契约（`.kt` + `.md`）
- [x] 5 个 JSON Schema，draft 2020-12，全部通过 meta-schema 校验与样例实例校验
- [x] 9 个符合性测试骨架（每个接口 ≥4 个用例），五个隐性条款各有专门断言
- [x] 变更分级、读写关系、冻结项对照
- [x] `contracts/` 接入 `:contracts` Gradle 模块（T-0004）：`idl/` 与 `test/` 直接编译，`bridge/` 提供两套 `Tuning` 的双向映射
- [ ] `contracts/.snapshot` 待 A0 在 T-0004 审核后重盖章（本次新增 `build.gradle.kts`、`bridge/`，并修改本页）

### 拿不准、需要后续确认（如实列出）

| # | 问题 | 本契约的临时决定 | 找谁确认 | 影响 |
|---|---|---|---|---|
| Q1 | 方案 5.1 的 `Score.playback_map` 是“作者结构”还是“展开后的映射”？ | `Score` 存作者结构；展开条目 `PlaybackMapEntry[]` 放 `LinearTimeline` | A2 | 解析器/展开器字段对接 |
| Q2 | 事件是扁平 `Score.events[]` 还是嵌套 `measures[].voices[].events[]`？ | 嵌套；`note_id` 全曲唯一 | A2/A0 | 导入导出、索引性能 |
| Q3 | `Score.tuning` 是内嵌快照还是仅 `tuning_id`？ | 内嵌快照（离线可复现） | A2 | 文件体积、知识库依赖 |
| Q4 | `score_revision` 方案 5.1 未列，但 5.8 需要它做缓存键 | 新增在 `Score` 根上 | A0（契约 MINOR） | 缓存失效、协作编辑 |
| Q5 | `PlaybackStructure` 的 `Repeat/Volta/Jump` 具体形状方案未给 | 按语义拟了 5 个字段 | A2 | 展开器实现 |
| Q6 | `FingeringResult` 的候选是“每条候选一份 assignments”还是“每音多候选”？ | 每条候选一份 assignments；`candidate_rank` 在 assignment 上冗余记录 | A1 | 求解器输出、UI 切换 |
| Q7 | `total_cost` 是单音累计还是整条候选总代价？ | 方案 5.6 放在 assignment 上，暂按“该音在该候选下的累计代价”；排序用 `FingeringSolution.total_cost` | A1 | 代价函数对账 |
| Q8 | `Techniques` 与 `slur_ids` 对滑音/击勾弦有表达重叠 | `Slur` 为语义权威；`Techniques` 不重复放 slide/slur | A1/A2 | 技法往返保真 |
| Q9 | `PracticeReport` 方案未给字段表，本契约按 11.6/11.8 语义新拟 | 见 `practice-report.schema.json` | A5 | 报告 UI、统计口径 |
| Q10 | `OmrOptions.quality_floor` 默认 0.5、`time_budget_ms` 15 s 是工程初值 | 可配置 | A6 | 识别通过率/耗时 |
| Q11 | `KbHandle` 与 `KnowledgeBase` 的方法重复（方案 3.3 同时给了两者） | `KnowledgeBase` 是服务入口；`KbHandle` 是不可变快照，二者结果必须一致 | A2 | 求解器注入方式 |
| Q12 | 图片通道的 `ScoreParser.parse(IMAGE)` 与 `OmrEngine.recognize` 边界 | 解析器可内部委托；`RasterPage` 由平台侧解码 | A6/A4 | 通道接线 |
| Q13 | 方案 5.1 要求“来源标记（导入/识别/手录）”，但只给了 `source.type`（格式） | 新增 `source.provenance = import/omr/manual`，与格式正交 | A2 | 导入/识别/手录的统计与文案 |

> 这些不是“待定项进入阶段 1”的借口；它们是**契约已给出可执行默认值、但需要领域 owner 签字确认**的点。确认后走 MINOR（新增/改形状）或 MAJOR（改语义）。

---

## 10. 相关文档

- [技术架构](../docs/architecture.md) —— 七层、数据流、性能预算、契约表
- [协作与门禁](../docs/process.md) —— 冻结项、权限矩阵、变更分级、G0/G1
- [ADR](../docs/adr/README.md) —— KMP、Apache-2.0、oemer、鸿蒙原生、CMP
- [开发手册 v1.2](../docs/spec/) —— §3 契约、§5 分工、§8 门禁（原文权威）

## 11. 已知限制（第一版接受，不是缺陷遗漏）

这些是 T-0103 实现时确认的边界，写在这里避免下一个人以为是 bug：

| 限制 | 影响 | 何时能解 |
|---|---|---|
| `Score` 没有谱号集合 | 只支持小节**开头**的谱号与八度位移；小节中途换谱号保留原文进 `unparsed_nodes`，不参与音高换算 | 需要真实曲目证明这是常见写法时再加字段 |
| `KeySignature` / `TimeSignature` 没有 `part_id` | 多声部异调号/异拍号时，冲突的那一份语义丢失（原文进 unparsed） | 同上的触发条件 |
| `UnparsedNode` 没有绝对兄弟位置 | H2 的「按路径放回原位」只能做到「父元素 + 同父顺序」，不能插回已知兄弟之间 | 校对界面需要精确回填时再加 |
| `ScoreParser` 没有导出方法 | 往返测试用的 `MusicXmlWriter` 是 `core/musicxml` 的模块本地 API | 若别的格式也要导出，再提为契约 |
| `Score` 没有歌词字段 | `lyric` 只做识别 + 保留原文 | 歌词功能立项时 |
| `Event` 没有显式 `type/dot/tuplet` | 由 `duration_tick` 与拍号反推；极端跨小节连音可能推不准 | 排版需要精确音符类型时 |

**新增 `ParseErrorCode.UNSUPPORTED_FORMAT`**（2026-12-14）：把「格式本身不支持」（`.mxl`、MIDI）与「版本不对」（`UNSUPPORTED_VERSION`）分开，导入层报错文案才能准确。
