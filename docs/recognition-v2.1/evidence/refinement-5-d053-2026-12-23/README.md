# 精修 #05 · D-053 实施记录（首段 + 休止符第二段；尚未验收，running）

> 计划出处：[识别精修计划](../../REFINEMENT-PLAN.md) §1 第 4 步 + [公开队列](../../REFINEMENT-REGISTRY.md) §2 第 5 条。
> 范围：只推进当前条 **D-053**，未开始 #06 D-026。本记录是**进行中证据**，不是关闭回执；D-053 仍为 `running`。§1–§6 为首段历史记录；**2026-12-23 休止符第二段见 §7**。

## 1. 本轮做到哪里

修复前，当前真实入口出来的 LineResult 是音高里程碑：每系统只有 `number=0` 的合成小节、全部事件 `duration/type/onset=null`、`voice=unspecified`；App 适配器再把它们强制每 4 音切小节、全部四分音符、余位补四分休止，生成占位 MusicXML。

本轮做了两段、仍然透明的首段实现：

1. **本地检测器 → LineResult 候选字段投影**：新增 `tools/local-pitch-detector/semantic_producer.py`，在 worker 的 accidental observations 之前，把 v12 原始 note 行的类别/附点/声部/小节框、候选 `group`（同 onset 列）投影到严格 LineResult。只复制可附着到最终音高候选的 raw 行；匹配不到时保留 null 并记 `missing_evidence`，不造值。没有观察到拍号/调号/谱号时，仍沿用原行默认值，但**明确写入 warning + missing_evidence uncertainty**，不宣称是已识别。若每小节检测时值合计一致且无印刷拍号，才生成一个带 `time_signature_derived_from_uniform_detected_durations_not_printed` 警告的派生候选。
2. **LineResult → Score/MusicXML 真实字段投影**：改写 `ios/app/.../NewRecognitionAdapter.kt`。不再按 4 音切小节、不再全部四分音符/补休止；只从 LineResult 的 measure/duration/type/dots/voice/onset 等字段生成 MusicXML，支持同 onset 和弦、多声部 backup、换系统属性变化，并传播 LineResult 已给的 tie/slur/tuplet 字段。关键字段缺失直接拒绝，不合成默认占位。当前生产 worker 只已产出时值/类型/小节/声部/onset；tie/slur/tuplet 的 producer 尚未实现。

## 2. 原复现 before / after

固定真实输入：D-050 的 scan72 p3 `p002-s01` 真实扫描裁图（4311×625，manifest `p002`），同一 `recognition-cli local-detect` 命令。

| 项目 | 修复前 baseline | 本轮 after |
|---|---:|---:|
| 退出码 | 0 | 0 |
| LineResult 版本 / 严格 schema | 1.1 / 通过 | 1.1 / 通过 |
| 小节 | 1 个，number=0 合成桶 | **6 个，number=1..6，每小节有真实 raw measure 框归属** |
| 事件 | 42 | 42（ID/音高/bbox/confidence 与 baseline 逐项相同） |
| `duration` / `type` / `onset` | 42/42 null | **42/42 有值**：全部 `1/2` / `eighth` / 真实候选列 onset |
| `voice` | 全部 `unspecified` | **全部 `1`（raw voice_slot）** |
| 拍号 | 4/4 占位 | 3/4，**由统一检测时值合计派生**，不是印刷读取；warning + uncertainty 明示 |
| 调号 | 0 占位 | 仍为 0（raw 未检出），**warning + uncertainty 明示 fallback，不算已识别** |
| 未决 | 0 | 2 条（time derived、key fallback） |

同一实现再跑 `r160-lagrima.pdf` **两页 8 系统**：原 `refinement-1` 的 8 份 LineResult（147 事件）与新 8 份的**事件 ID/音高/bbox/confidence 8/8 逐项不变**；小节由每系统 1 个合成桶变为 **32 个小节**；**147/147 事件 duration/type/onset 全有值，无 unassigned voice**。但属性字段暴露了未验收项：8/8 系统 raw 没有调号，7/8 没有可归一的拍号而沿用行默认，1/8 由统一时值派生成 5/4；全部带透明 warning/uncertainty，**这些仍是占位继承，不是已识别真值**。

机器审计：[audit-slice.json](artifacts/audit-slice.json) `acceptance_claimed=false`；10/10 份 LineResult 1.1 严格 schema 通过（含 baseline 与 after 9 份）。基线与 after 原件：[before](artifacts/baseline/p002-s01.json)、[after](artifacts/after-slice/p002-s01.json)。

## 3. 代码改动

- 新增 `tools/local-pitch-detector/semantic_producer.py`：v12 raw note/measure/barline/meter/key 候选 → LineResult 字段；未匹配不补造；属性 fallback 透明留证；不写内部字段进冻结 LineResult。
- `worker.py`：接入 semantic producer（在 observation producer 之前），并把新源文件纳入身份锁；`lock.json` 与 `LocalRecognitionHost.kt` 的 `source_sha256` 同步为 `fe6b406f…d470897b`。模型、权重、params 哈希、检测阈值未变。
- `ios/app/src/commonMain/.../NewRecognitionAdapter.kt`：改用真实 LineResult 字段生成 MusicXML/Score；缺关键字段拒绝合成占位；保留原页面 bbox/页面绑定。现有真实 D-050、r160 走本适配路径的 JVM 测试均通过。
- 新增/更新：`tools/local-pitch-detector/test_semantic_producer.py`（6 条）、`NewRecognitionAdapterTest`、`NewRecognitionRealInputTest`（新增 r160 两页 8 系统真实输入路径测试）。

## 4. 验证

| 验证 | 结果 | 证据 |
|---|---|---|
| Python local detector 单测 | **33/33 OK**（含新增 6 条语义投影） | [python-unittest.log](artifacts/python-unittest.log) |
| `:ios:app:jvmTest` | **883/883，0 失败/错误/跳过** | [validation-summary.json](artifacts/validation-summary.json)、[gradle 日志](artifacts/gradle-app-cli-tests.log) |
| `:tools:recognition-cli:test` | **28/28，0 失败/错误/跳过** | 同上 |
| `:ios:app:compileKotlinIosSimulatorArm64` | **BUILD SUCCESSFUL**（commonMain 改用 common 排序，不用 JVM-only `toSortedMap`） | [ios-simulator-compile.log](artifacts/ios-simulator-compile.log) |
| 真实 CLI D-050 p002-s01 | 退出 0，6 小节/42 事件全字段有值；2 条透明属性未决 | [run.stdout](artifacts/after-slice/run.stdout)、[after json](artifacts/after-slice/p002-s01.json) |
| 真实 CLI r160 两页 8 系统 | 8/8 退出 0，32 小节/147 事件，音高身份与旧结果 8/8 相同；属性 fallback 已明示 | [r160 目录](artifacts/after-slice-r160)、[audit-slice.json](artifacts/audit-slice.json) |
| App 适配真实 D-050 / r160 | 真实 LineResult 经适配产 Score：D-050 42 音/6 小节；r160 147 音/32 小节且 duration_tick>0 | [NewRecognitionRealInputTest.kt](../../../../ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt)，JVM 883 全绿 |
| 严格 schema | 10/10 有效 | [audit-slice.json](artifacts/audit-slice.json) |

## 5. 首段时为什么还不能关闭 D-053（历史；第二段见 §7）

`acceptance_claimed=false`。以下仍未完成，不能写“完整记谱字段已修好”或 G-A/G-B 达标：

- 真实 r160 8/8 的**调号**从 raw 未观察到（当前是 retained line default + warning/uncertainty，不是真实识别）；拍号 7/8 是 fallback、1/8 是由检测时值合计派生，均不是独立真值。
- 首段时 semantic producer **未加入 raw rest 行**；第二段已补高置信 raw 休止符投影，见 §7。
- tie/slur/tuplet 只在 App XML 投影中能传递已有字段；**worker 还没有 producer**，LineResult 仍为 null。
- 还没有固定独立真值的**时值/小节/声部逐字段评分**；不能用结构计数冒充准确率。
- 没有在最终模拟器/iPad 真机走完整产品入口验收；本轮是研究宿主/CLI + App JVM 适配测试阶段。
- 对本页缺关键时值字段的候选，App 适配器采取 fail-closed；真实更广样本还没有重现评估。

## 6. 下一轮计划项（仍 D-053）

1. 继续补齐真实属性（时间/调号/谱号含跨系统继承上下文）与休止符、tie/slur/tuplet 语义 producer；若必须改冻结契约/新增外部检测能力，按原规则停下登记待决，不私改。
2. 用独立固定真值对时值/小节/声部等逐字段评分；保留原复现 before/after 与 r160 身份不变回归。
3. 真实产品入口（模拟器）验证后，才考虑 D-053 关闭并推进 #06 D-026；通过前保持唯一 running，不开始下一条。

复跑：

```bash
PY=/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python
"$PY" -m unittest discover -s tools/local-pitch-detector -p 'test_*.py' -v
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
./gradlew --console=plain :ios:app:jvmTest :tools:recognition-cli:test
PYTHONPATH=/tmp/gs-jsonschema python3 \
  docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/audit_d053_slice.py
```

## 7. 第二段：raw 休止符投影（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 的休止符缺口，没有开始 #06。**

### 7.1 实现

- `tools/local-pitch-detector/semantic_producer.py` 新增显式 raw rest 行投影：
  - 仅采用 v12 既有 `conf >= 0.50` 门槛（与 v12 记号状态绑定同一门槛）和受支持时值类型（`rest_eighth` 等）的 raw 行，产出 `kind=rest`、`rest=true`、`step/alter/octave=null`、`type/duration/dots/grace/voice/onset/bbox/confidence` 的冻结事件形状。
  - raw 休止符按其几何位置与候选列排序；若与另一声部音符列相距 ≤8 个检测像素，则共用同一 onset 列，避免重复推进时钟；每系统 ID 为 `r001…`（按几何从左到右）。
  - 低置信 raw 休止符不投影为事件，只在 `uncertainties` 留 `sem-rest-low-confidence-*`；高置信但不受支持的 `mRest_measure`/`rest_block` 等保留为 `sem-rest-unsupported-*`，不冒充休止类型；已由 v12 重新分类成音符的低置信 raw rest 不重复报告。
- 未改契约、模型权重/参数、置信度算法；源码身份锁从 `fe6b406f…d470897b` 同步为 **`85eeb3b6…f971607a`**，App 同值。

### 7.2 真实样本结果

- **D-050 scan72 p3 `p002-s01`（真实扫描 4311×625）**：低置信 `rest_eighth`（conf=0.138，低于 v12 0.50 门槛）不被投影，输出仍为 42 音符 / 0 休止 / 6 小节，42/42 有 duration/type/onset；新增一条透明 `sem-rest-low-confidence-001`；音高 ID/bbox/confidence 与原基线逐 ID 相同。结果见 [d050-p002-s01.json](artifacts/after-slice2/d050-p002-s01.json)。
- **r160-lagrima 两页 8/8 系统**：结果与首段 8 份 **逐字节相等**（147 音符 / 32 小节 / 8 份 1.1 schema）；无回归。见 [after-slice2/r160](artifacts/after-slice2/r160/)。
- **Sor 已见六页样本 `r5-s1-all p004-s01`（真实 raw）**：修复前 53 音符、0 休止；本轮 **53 音符 + 1 个真实四分之一休止（raw `rest_quarter`）**：`id=r001`、`type=quarter`、`duration=1`、`voice=2`、`onset=5/4`、`confidence=0.999`。2 小节 / 54 事件全部有 duration/type/onset；音高按 ID 与 v13 基线 53/53 不变。**App JVM 真实输入测试**把这份 LineResult 装配为 Score：53 音符 + 1 休止、休止 `onset_tick=600` / `duration_tick=480`、音高字段为 null；同时仍如实报 1 条 `MEASURE_DURATION_MISMATCH`（第 2 小节因 4/4 仍是未验证 fallback），说明字段已进谱但拍号还没验收。见 [p004-s01.json](artifacts/after-slice2/sor-p004/p004-s01.json) 与 [NewRecognitionRealInputTest.kt](../../../../ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt)。
- **Sor `r5-s1-all p001-s01`（真实多休止样本，未通过完整节奏）**：成功投影 2 个高置信休止（eighth conf .971、16th conf .998）且 65 事件 = 63 音符 + 2 休止；但仍有 1 条音符缺时值、45 条 onset 为 null（unmatched raw note rows 阻断同小节时钟）。这证明休止投影已接上，但 D-053 仍不能关闭。见 [p001-s01.json](artifacts/after-slice2/sor-p001-partial/p001-s01.json)。

### 7.3 验证

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 本地检测器单测 | **38/38 OK**（新增 5 条休止符投影/低置信/多声部同列/不支持 mRest/重分类去重） | [python-unittest.log](artifacts/after-slice2/python-unittest.log) |
| `:ios:app:jvmTest` | **884/884，0 失败/错误/跳过**（新增真实 p004-s01 休止进 Score 用例） | [gradle-final2.log](artifacts/after-slice2/gradle-final2.log) |
| `:tools:recognition-cli:test` | **28/28，0 失败/错误/跳过** | 同上 |
| `:ios:app:compileKotlinIosSimulatorArm64` | **BUILD SUCCESSFUL** | 同上 |
| 严格 LineResult 1.1 schema | **14/14 有效**（D-050 1 + r160 8 + Sor p001 4 + Sor p004 1） | [audit-rest-slice.json](artifacts/audit-rest-slice.json) |
| 真实 CLI 当前身份复跑 | D-050 1/1、r160 两页 8/8、Sor p001 4/4、Sor p004 4/4 全部退出 0，身份 `85eeb3b6…f971607a` | [identity-final.json](artifacts/after-slice2/identity-final.json) 与各 run.stdout |

### 7.4 为什么仍不能关闭 D-053

`acceptance_claimed=false`。休止第二段只补了高置信、有明确时值类别的 raw rest 行；下面仍是验收阻塞项：

- key/time 仍是 fallback 或派生（r160 与 p004 实跑均明确记录）；p004 的 App Score 因此仍有第 2 小节 `MEASURE_DURATION_MISMATCH`。
- `mRest_measure` / 块状休止仍不判语义；tie/slur/tuplet producer 仍缺；真实 `p001-s01` 还有缺时值/onset。
- 尚无固定独立真值逐字段评分；尚无最终模拟器/iPad 产品入口验收；G-A >99% 与 G-B ≤10.0 秒仍无同包实测。

**下一轮仍只继续 D-053**：补真实拍号/调号上下文与 tie/slur/tuplet、未匹配 raw 行的节奏缺口，再做固定真值逐字段评分；通过前不进入 #06 D-026。
