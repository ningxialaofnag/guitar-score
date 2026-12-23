# 精修 #05 · D-053 实施记录（首段至第四十四段；尚未验收，running）

> 计划出处：[识别精修计划](../../REFINEMENT-PLAN.md) §1 第 4 步 + [公开队列](../../REFINEMENT-REGISTRY.md) §2 第 5 条。
> 范围：只推进当前条 **D-053**，未开始 #06 D-026。本记录是**进行中证据**，不是关闭回执；D-053 仍为 `running`。§1–§6 为首段历史记录；**2026-12-23 休止符第二段见 §7，跨系统属性继承第三段见 §8，小节内换拍第四段见 §9，孤立单符尾时值证据第五段见 §10，继承拍号与完整小节时值冲突留证第六段见 §11，小节内按声部独立 onset 时钟第七段见 §12，休止符小节框纵向归属第八段见 §13，完整三连音时值/连音/声部投影第九段见 §14，并行声部八分三连音投影第十段见 §15，孤立双音曲线到圆滑线投影第十一段见 §16，首页面空调号像素证据与同页继承第十二段见 §17，持久宿主跨页属性第十三段见 §18，孤立同音高双音弧 tie 第十四段见 §19，双符尾16分消解 m3 冲突第十五段见 §20，唯一可见连通弧解决重叠 raw curve 第十六段见 §21，曲线端点同谱带与开口弧留证第十七段见 §22，跨页开口弧成对装配与真实页面缺口第十八段见 §23，真实 p001-s01 补齐记谱字段并通过应用层 Score/跨页 A3 配对第十九段见 §24，跨页持久化第二十段见 §25，高位符梁上方曲线双端点第二十一段见 §26，raw 漏框六条高位短弧的归一化墨迹恢复第二十二段见 §27，固定独立真值的首份真实逐字段评分第二十三段见 §28**。
>
> 后续第二十四至二十七段见 §29–§32：`p000-s01`、`s02`、`s03`、`s04` 的独立图像盲读节奏/声部真值、真实逐字段评分与审计。截至 §32，p000 四系统 173 个有音高音符都有节奏/声部固定真值，**仍只是已裁定字段的部分评分，不是全字段准确率或验收**。
>
> 后续第二十八至三十段见 §33–§35：真实 `p004-s03` 和弦成员 E5 延音线，真实 `p005-s02/s03/s04` 四条相邻小节同音高持续音延音线，及真实 `p005-s04` 一条高位三连梁三音组圆滑线。第三十一段见 §36：真实 `p003-s01`、`p004-s04` 两条高位短弧只附着三列中的前两框。第三十二段见 §37：真实 `p005-s01→s02`、`p005-s03→s04` 两条同页相邻系统低音 A3 延音线成对；累计仍关闭 23、公开队列 50，D-053 仍 running，未验收。
>
> 后续第三十三至三十四段见 §38–§39：真实 `p005-s04→p006-s01` 跨页高位 A5 延音；`p002-s04` 补回被越界单框吞掉的第二小节，右小节四个三列和弦梁与各自印刷3恢复 24 个三连音成员并接上两条 E6/G5 tie，同模式纠正 `p001-s01` m4。第三十五段见 §40：`p002-s04` 左小节 5 个缺 raw 行的 G5 由同列唯一 raw 上成员、八组像素三梁与八个印刷3恢复，整线进入 App 逐谱校对 Score；D-053 仍未验收。
>
> 第三十六段见 §41：真实 `p004-s04` 三个低位 `stem_dir=both` 的 raw `note_32nd`（n013/n024/n036）在右缘列各被恰一高置信上方符梁覆盖，像素恰有两梁而非三梁，按既有双梁窄门投影为 `16th/1/4`，随后四小节统一收于2个四分音符、顶层由4/4 fallback变为带 warning 的2/4派生候选。同门在29系统内共改5系统/8音/82个后续onset；App真实输入回归、Python/CLI/JVM/模拟器编译与独立审计21/21通过；D-053仍未验收。
>
> 第三十八段见 §43：真实 p003-s02 等7个系统的 raw 小节框互相重叠且同时跨过印出的中间小节线；只在两框与三条 raw `barLine_single` 恰形成交叉越界几何时，按实见小节线裁正横向范围。29份真实输出中22份逐字节不变、7份变化：无事件增删，20个事件归回正确小节，89个onset值随之变化，全体1533事件中null onset 189→155；其它事件字段与全部uncertainty不变。D-053仍未验收。
>
> 第三十九段见 §44：真实 p003-s02 m2 的 `n048/n055/n064` 是三个无 raw note 行的 `hi/highres_only` 单候选；各自上符干在归一化灰度中连通四层独立实梁，且各有2–3个 raw-backed 同高度、同具体声部、自身也为四层梁的对齐 `note_64th` 邻居。仅在 provenance、自身四梁、至少两已证邻居与同声部同时成立时投影 `64th/1/16/voice1`，三音onset分别为17/16、13/8、9/4；29份真实输出28份逐字节不变，仅p003-s02改3音type/duration/voice与17个onset，null onset 155→138、null type 16→13；原raw缺行3条仍保留missing_evidence，m1/m2总时值仍不等、time仍fallback。D-053仍未验收。
>
> 第四十段见 §45：四个真实系统中52个 raw `note_32nd/note_16th` 因其自身向上符干连通恰四层厚≥5px实梁（层间净空≥2px，排除3–4px谱线）而投影为 `64th/1/16`；29份输出25份逐字节不变、4系统变，全体仅52音type/duration与217个onset变化，1533事件不增删、null数不变。p003-s02/s03/s04两小节总量由不等变为各2并显式派生2/4，p004-s01仍不等并保留fallback；共用符头的第二声部未另造事件。Python89/89、App JVM908/908、CLI29/29、模拟器目标编译、独立审计286/286通过，D-053仍未验收。
>
> 第四十一段见 §46：真实 p004-s01 的 n018（raw 64分）上符干仅连三层厚实梁，改32分/1/8；n037（raw 32分）的符干在灰度恰210的边界像素处连通四层实梁，改64分/1/16。29份输出28份逐字节不变，仅p004-s01变；全体仅2个type、2个duration、19个onset变化，1533事件与null数不变。p004-s01全部54事件字段齐全，真实LineResult进App为53音+1休止、2小节各960 tick；4/4 fallback改为显式派生2/4（非印刷拍号），调号fallback仍在；voice2只有一条四分休止收于1，仍不完整。此前“47/16、33/16总时值”是全事件duration求和、不是时间线；实际改前两端31/16、33/16，改后各2。源码身份1c4beb8e…→03c1cefb…，锁/App同值、权重/params未变。Python90/90、App JVM909/909、CLI29/29、iOS模拟器目标编译通过；schema29/29、独立审计90/90、acceptance_claimed=false。D-053仍running未验收；关闭23/公开队列50，严格>99%与单页≤10.0秒仍未同包达标。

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
- **`r5-s1-all`（彝族舞曲 15 页）`p004-s01`（真实 raw）**：修复前 53 音符、0 休止；本轮 **53 音符 + 1 个真实四分之一休止（raw `rest_quarter`）**：`id=r001`、`type=quarter`、`duration=1`、`voice=2`、`onset=5/4`、`confidence=0.999`。2 小节 / 54 事件全部有 duration/type/onset；音高按 ID 与 v13 基线 53/53 不变。**App JVM 真实输入测试**把这份 LineResult 装配为 Score：53 音符 + 1 休止、休止 `onset_tick=600` / `duration_tick=480`、音高字段为 null；同时仍如实报 1 条 `MEASURE_DURATION_MISMATCH`（第 2 小节因 4/4 仍是未验证 fallback），说明字段已进谱但拍号还没验收。见 [p004-s01.json](artifacts/after-slice2/sor-p004/p004-s01.json) 与 [NewRecognitionRealInputTest.kt](../../../../ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt)。**样本归属更正**：这里和原目录名沿用的“Sor/sor”是上一段笔误，真实 PDF 是 `r5-s1-all` 的彝族舞曲（SHA-256 `36f29a89…`）；产物本身不受影响。
- **`r5-s1-all`（彝族舞曲）`p001-s01`（真实多休止样本，未通过完整节奏）**：成功投影 2 个高置信休止（eighth conf .971、16th conf .998）且 65 事件 = 63 音符 + 2 休止；但仍有 1 条音符缺时值、45 条 onset 为 null（unmatched raw note rows 阻断同小节时钟）。这证明休止投影已接上，但 D-053 仍不能关闭。见 [p001-s01.json](artifacts/after-slice2/sor-p001-partial/p001-s01.json)。

### 7.3 验证

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 本地检测器单测 | **38/38 OK**（新增 5 条休止符投影/低置信/多声部同列/不支持 mRest/重分类去重） | [python-unittest.log](artifacts/after-slice2/python-unittest.log) |
| `:ios:app:jvmTest` | **884/884，0 失败/错误/跳过**（新增真实 p004-s01 休止进 Score 用例） | [gradle-final2.log](artifacts/after-slice2/gradle-final2.log) |
| `:tools:recognition-cli:test` | **28/28，0 失败/错误/跳过** | 同上 |
| `:ios:app:compileKotlinIosSimulatorArm64` | **BUILD SUCCESSFUL** | 同上 |
| 严格 LineResult 1.1 schema | **14/14 有效**（D-050 1 + r160 8 + 彝族舞曲 p001 4 + 彝族舞曲 p004 1） | [audit-rest-slice.json](artifacts/audit-rest-slice.json) |
| 真实 CLI 当前身份复跑 | D-050 1/1、r160 两页 8/8、彝族舞曲 p001 4/4、彝族舞曲 p004 4/4 全部退出 0，身份 `85eeb3b6…f971607a` | [identity-final.json](artifacts/after-slice2/identity-final.json) 与各 run.stdout |

### 7.4 为什么仍不能关闭 D-053

`acceptance_claimed=false`。休止第二段只补了高置信、有明确时值类别的 raw rest 行；下面仍是验收阻塞项：

- key/time 仍是 fallback 或派生（r160 与 p004 实跑均明确记录）；p004 的 App Score 因此仍有第 2 小节 `MEASURE_DURATION_MISMATCH`。
- `mRest_measure` / 块状休止仍不判语义；tie/slur/tuplet producer 仍缺；真实 `p001-s01` 还有缺时值/onset。
- 尚无固定独立真值逐字段评分；尚无最终模拟器/iPad 产品入口验收；G-A >99% 与 G-B ≤10.0 秒仍无同包实测。

**下一轮仍只继续 D-053**：补真实拍号/调号上下文与 tie/slur/tuplet、未匹配 raw 行的节奏缺口，再做固定真值逐字段评分；通过前不进入 #06 D-026。

## 8. 第三段：跨系统谱号/调号/拍号继承（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 的“缺少真实谱号/调号/拍号”缺口，没有开始 #06。**

### 8.1 实现

- `tools/local-pitch-detector/semantic_producer.py` 支持只从**同一页、紧邻前一个物理系统**已经解析出的谱号/调号/拍号继承：当前系统没观察到新属性时，才用前一个系统已观察（或按同规则已继承）的值；当前 crop 的印刷证据优先。
  - 第一页第一个系统没有前序可继承值时，仍保留原 fallback/derived 行为和透明 warning/uncertainty；**不会把默认 4/4/0 当已观察值向后复制**。
  - `time_signature_derived_from_uniform_detected_durations_not_printed` 的时长派生拍号不向后复制；下一系统只能继承真正检测到（或链式继承）的值。
  - 应用继承后移除该属性的 fallback warning，改加 `time_signature_inherited_from_previous_detected_system` / `key_signature_inherited_from_previous_detected_system` / `clef_inherited_from_previous_detected_system` 明确 warning 与 `sem-time-inherited-001` 等 `missing_evidence`（说明是继承，不是本 crop 重新印刷）。
- `worker.py` 在同一 worker 进程内按 `(page_id, order)` 保存上一物理系统的解析态；只在实际读到了 `raw-adaptive/page-01-sys{order}.json` 时更新，重跑某个系统会清掉该页后续旧状态，要求顺序重建；默认回退态不入 carry。未改模型/权重/阈值/检测算法。
- 检测器源码身份由 `85eeb3b6…f971607a` 同步为 **`3070037481a4b8de6a6473882e847b13de308a6fbcdc9583c09b4c9cf9f0c796`**；`lock.json` 与 App `VERIFIED_LOCAL_DETECTOR_IDENTITY` 同值，权重/params 哈希未变。

### 8.2 真实样本（`r5-s1-all` 彝族舞曲第一页四系统）

- **修复前**：`p000-s02` 的 raw 没有拍到拍号，输出 `time=4/4` 但带 `time_signature_not_observed...` fallback；`p000-s01` 实际检测到印刷 **2/4**。同一 S1/manifest 复跑完整四系统后：
  - `p000-s01`：**time=2/4 本系统观察**（无 time fallback/继承）；key 仍无印刷证据，明确 fallback。
  - `p000-s02`：**time=2/4，来自 s01 继承**；time fallback warning/uncertainty 消失，新增继承 warning 和 `sem-time-inherited-001`。34 事件/3 小节及音高身份（ID/bbox/confidence）与修复前逐项相同；但第 3 小节检测时值合计仍为 **7/4**，对继承的 2/4 不一致，未通过 D-053。
  - `p000-s03`：本系统检测到 **3/4**（无 time fallback/继承），key 仍 fallback；仍存在 8 条缺时值、29 条 onset=null（含 tuplet 等后续缺口），未通过。
  - `p000-s04`：**time=3/4，来自 s03 继承**（前两系统为 2/4、后两系统为 3/4，按原物理行序）；各小节检测时值合计仍有 29/8、19/4、31/8，未通过 D-053。
- **回归**：同一 D-050 单系统 `p002-s01` 结果 JSON 与第二段 **逐项完全相同**（3/4 仍为时长派生、42 事件/6 小节）；r160 两页 **8/8 系统**结果与第二段 **逐字节/JSON 完全相同**（147 事件/32 小节、time 仍 fallback/派生），说明无观察前序时行为未变。

### 8.3 验证与边界

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 本地检测器单测 | **42/42 OK**（新增 4 条继承/印刷优先/派生优先/不复制 fallback） | [python-unittest.log](artifacts/after-slice3/logs/python-unittest.log) |
| App JVM / CLI 单测 | **App 884/884、CLI 28/28**（0 失败/错误/跳过）；`:ios:app:compileKotlinIosSimulatorArm64` BUILD SUCCESSFUL | [gradle-app-cli-ios.log](artifacts/after-slice3/logs/gradle-app-cli-ios.log) |
| 真实 p000 四系统 | 退出 0；s01 2/4 观察、s02 继承 2/4、s03 3/4 观察、s04 继承 3/4 | [p000 目录](artifacts/after-slice3/p000/)、[p000 stdout](artifacts/after-slice3/logs/p000.stdout) |
| 真实 D-050 回归 | 与第二段 JSON 完全相同 | [d050](artifacts/after-slice3/d050/p002-s01.json)、[审计](artifacts/after-slice3/audit-attribute-slice.json) |
| 真实 r160 两页 8 系统回归 | 8/8 与第二段 JSON 完全相同 | [r160](artifacts/after-slice3/r160/)、[审计](artifacts/after-slice3/audit-attribute-slice.json) |
| 严格 LineResult 1.1 schema | **13/13 有效**（p000 4 + D-050 1 + r160 8） | [audit-attribute-slice.json](artifacts/after-slice3/audit-attribute-slice.json) |
| 独立审计 | `acceptance_claimed=false`；身份锁匹配 | [audit-attribute-slice.json](artifacts/after-slice3/audit-attribute-slice.json) |

仍不能关闭 D-053：真实 p000 四系统的 key 仍全部无印刷证据/fallback；p000-s02 第 3 小节节奏、s03 缺时值/onset、s04 小节时值还不对；跨**页**上下文未做（API 逐页），首个系统无印刷属性仍只能 fallback；`tie/slur/tuplet` producer、固定独立真值逐字段评分、最终模拟器/iPad 入口未做；G-A >99% / G-B ≤10.0 秒仍无同一最终包实测。下一轮仍只继续 D-053。

## 9. 第四段：按小节绑定谱内换拍（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 的“同一系统内拍号变化”缺口，没有开始 #06。**

### 9.1 根因与实现

- 真实 `p000-s03` 在原归一化谱图里同时印有 **m2 开头 3/4、m3 开头 2/4**；本系统开头 m1 无新印拍号，应沿用前系统最后的 2/4。旧 `_top_attributes` 只取最左一条 `meterSig`，把 **3/4 套到整行三个小节**，并让 s04 继承这个错误的 3/4。这是“同一系统内换拍被当成整行单一拍号”的归因错误，不是时值应被凑成 2/4。
- `semantic_producer.py` 新增 `_meter_observations`：所有有效 raw `meterSig_N_D` 连同横向位置保留，按已有 raw measure 框归属到各自小节；首小节之前/开头保持首小节规则；后面小节印刷的换拍只从该小节起生效，**不回头补写更早小节**。无前序可继承且首小节无印刷拍号时，后来小节的拍号不再冒充整行顶值。
- 每小节独立解析实际生效拍号：开头来自首小节印刷值，否则前系统真值，否则仍按原 uniform-duration 派生/fallback。第二个及以后小节有印刷换拍时，在该小节 `attributes.time` 写新值；`resolved_attribute_carry` 改为沿小节 `attributes` 取得**行尾实际生效拍号**再向后继承，不再只带行首 `top-level time`。只有对应小节仍是 fallback/派生时才拒绝向后 carry。
- `warnings`/`uncertainties` 也按小节状态生成：继承的 m1 仍明示 `time_signature_inherited_from_previous_detected_system` 与 `sem-time-inherited-001`；本系统拍到换拍的 m2/m3 不再带继承/fallback warning。未改契约、权重、检测阈值、音高、时值、onset；源码身份由 `30700374…cf9f0c796` 同步为 **`22a6edec9e559560bd6c21c51b6e62e3db65be7a00c97cb8583ef507549c62af`**，App 锁同值，权重/params 未变。

### 9.2 真实样本结果

- `r5-s1-all` 彝族舞曲 `p000-s03`：`time` 顶值由 3/4 改为继承 **2/4**；三小节 `attributes.time` 为 **2/4（继承）→ 3/4（本系统观察到，x=653.0–671.5）→ 2/4（本系统观察到，x=1621.6–1640.8）**。m1 保留继承 warning + `sem-time-inherited-001`，m2/m3 无继承/fallback。49 个事件的每个字段与第三段**逐项相同**（本轮只改拍号归属，不改音/时值/onset）。
- `p000-s04`：无新印拍号时现继承 s03 **行尾 2/4**（修复前是错误整行 3/4）；继承 warning + `sem-time-inherited-001` 仍在，61 个事件逐项不变。说明 carry 用的是最终生效拍号而不是行首顶值。
- 回归：`p000-s01`、`p000-s02` 与第三段结果 **JSON 完全相同**；D-050 `p002-s01` 与第三段**完全相同**；r160 两页 **8/8 系统**与第三段**逐字节/JSON 完全相同**。
- 仍未过：`p000-s02` m3 检测时值合计 **7/4** 对 2/4 不合（另注意 m3 两条单符尾音被 raw 标成 32nd，需后续按符尾/符梁证据校正，不能凑拍号）；`p000-s03` 仍有 **8 条缺时值、29 条 onset=null**，真实拍号组包含三连音/声部交错与缺时值；`p000-s04` 三小节合计仍为 29/8、19/4、31/8，且存在双声部/三连音。调号仍全 fallback。

### 9.3 验证与仍不能关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 本地检测器单测 | **45/45 OK**（新增换拍按小节、行尾 carry、后面拍号不补首小节 3 条） | [python-unittest.log](artifacts/after-slice4/logs/python-unittest.log) |
| App JVM / CLI 单测 | **App 884/884、CLI 28/28**（0 失败/错误/跳过）；`:ios:app:compileKotlinIosSimulatorArm64` BUILD SUCCESSFUL | [gradle-app-cli-ios.log](artifacts/after-slice4/logs/gradle-app-cli-ios.log)、[validation-summary.json](artifacts/after-slice4/validation-summary.json) |
| 真实 p000 四系统（新身份） | 4/4 退出 0；s03 `[2/4,3/4,2/4]`，s04 继承行尾 2/4；s01/s02 与第三段完全相同，s03/s04 事件逐项相同 | [p000 目录](artifacts/after-slice4/p000/)、[p000 stdout](artifacts/after-slice4/logs/p000.stdout) |
| 真实 D-050 / r160 回归 | D-050 完全相同；r160 两页 8/8 完全相同 | [审计](artifacts/after-slice4/audit-meter-slice.json) |
| 严格 LineResult 1.1 schema | **13/13 有效**（p000 4 + D-050 1 + r160 8） | [审计](artifacts/after-slice4/audit-meter-slice.json) |
| 独立审计 | 身份锁匹配；`acceptance_claimed=false` | [audit-meter-slice.json](artifacts/after-slice4/audit-meter-slice.json) |

仍不能关闭 D-053：p000-s02 m3 节奏、s03 缺时值/onset 与三连音、s04 多声部/三连音/合计仍不符；调号全 fallback；跨页上下文、tie/slur/tuplet producer、固定独立真值逐字段评分、最终模拟器/iPad 入口均未做；G-A >99% 与 G-B ≤10.0 秒仍无同一最终包实测。下一轮仍只继续 D-053，先处理真实 raw 的**符尾/符梁时值佐证**或**多声部独立时钟 / 三连音**，不越队。

## 10. 第五段：raw 孤立单符尾证据校正短时值类别（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 的真实 raw 时值证据矛盾，没有开始 #06。**

### 10.1 根因、证据与保守规则

- 真实彝族舞曲 `p000-s02` 第3小节 14 个音中，有 12 个确实落在三组三梁符梁内（raw `beam` 共 3 行覆盖），但 `n025`、`n030` 两个**独立向上符干的单符尾八分音符**被 raw 音符行分别报成 `note_32nd`。同一份 raw-adaptive 同时检测到了它们各自的单个 `flag` 对象，且没有任何 `beam` 覆盖这两个音：
  - `n025`：raw note box `[1755.0, 79.2, 1777.5, 94.9]`、conf `0.949`；单符尾 box `[1774.2, 16.1, 1791.8, 61.4]`、conf `0.971`；符尾锚在音符头右缘上方的符干侧，垂直间隙 17.8px；覆盖 beam 0 行。
  - `n030`：raw note box `[2041.5, 79.1, 2063.2, 94.9]`、conf `0.973`；单符尾 box `[2060.9, 15.4, 2077.7, 62.3]`、conf `0.954`；垂直间隙 16.8px；覆盖 beam 0 行。
- `semantic_producer.py` 新增 `_flag_only_eighth_note_ids`：仅当 raw 音符类别为 `32nd/64th`、非 grace、note 与 flag 双方置信度均 ≥0.5、只有一个高置信 `flag` 以严格几何条件（up 符干右缘上方，或 down 符干左缘下方）唯一附着到该音符、且**没有任何 raw beam 横跨该音符**时，才把该事件的 `type/duration` 投影为 `eighth/1/2`。缺 stem、低置信、多 flag、一个 flag 邻接多个音、任何被 beam 覆盖的音、grace 音符、其它 raw 类别都不改。**raw 检测器输出、模型权重、检测阈值、后处理、置信度、真值均未改**；未改冻结契约。该判断只作用于语义投影，仍保留 raw 证据原件供回读。
- 校正事件所在的系统小节写透明 warning `short_note_duration_reconciled_from_isolated_single_flag_raw_evidence`；源文件身份由 `22a6edec…c62af` 同步为 **`aebf9b20caff26fc13ace681c359b8aa5ea41538a9553c108dd1ecbfb7b5b1f1`**，App 锁同值；权重/params 哈希未变。新增 3 条 Python 单测（单符尾校正与有梁不改、向下符干对称、低置信/grace/异类/重复符尾不改）。

### 10.2 真实结果与仍未达标

- `p000-s02` 的 **`n025`、`n030` 均由 `32nd/1/8` 改为 `eighth/1/2`**；事件类型计数由 `30×32nd + 4×eighth` 变为 `28×32nd + 6×eighth`，34 个事件 ID/顺序/音高/bbox/confidence/voice 等其余字段逐项不变。
- 只改这两个音的时值会按原时钟正确推进后续 onset：`n026–n034` 的 onset 逐级后移（如 `n026` `5/8→1`、`n030` `9/8→3/2`、`n034` `13/8→19/8`）；`n025` 自身起点仍是 `1/2`。校正后 m3 的 onset 与校正时值逐项自洽，且该 warning 只在 m3。
- **但 m3 的检测时值合计由 `7/4` 变为 `5/2`（五个四分音符长度），仍不等于继承的 2/4（2 个四分音符）**；m1、m2 仍各为 2。没有为凑 2/4 改拍号、删音或伪造节奏，因此 D-053 仍不通过。需继续核对 m3 的小节边界/拍号证据或实际节拍分组。
- 回归：`p000-s01`、`p000-s03`、`p000-s04` 与第四段结果**JSON 完全相同**；D-050 `p002-s01` 与第四段**完全相同**；r160 两页 **8/8 系统**与第四段**逐项/逐字节相同**（147 事件/32 小节）。严格 LineResult 1.1 schema **13/13**。

### 10.3 验证

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 本地检测器单测 | **48/48 OK**（新增 3 条：单符尾校正/有梁不改、下向符干、低置信/grace/异类/重复不改） | [python-unittest.log](artifacts/after-slice5/logs/python-unittest.log) |
| App JVM / CLI 单测 | **App 884/884、CLI 28/28**（0 失败/错误/跳过）；`:ios:app:compileKotlinIosSimulatorArm64` BUILD SUCCESSFUL | [gradle-app-cli-ios.log](artifacts/after-slice5/logs/gradle-app-cli-ios.log)、[validation-summary.json](artifacts/after-slice5/validation-summary.json) |
| 真实 p000 四系统（新身份） | 4/4 退出 0；s02 n025/n030 更正，s01/s03/s04 与第四段完全相同；s02 其余事件字段、事件顺序不变 | [p000 目录](artifacts/after-slice5/p000/)、[p000 stdout](artifacts/after-slice5/logs/p000.stdout)、[raw-adaptive sys2](artifacts/after-slice5/raw-evidence/page-01-sys2.json)、[归一化谱图](artifacts/after-slice5/raw-evidence/page-01-sys2.png) |
| 真实 D-050 / r160 回归 | D-050 与第四段完全相同；r160 两页 8/8 与第四段逐项/逐字节相同 | [d050](artifacts/after-slice5/d050/p002-s01.json)、[r160 p000](artifacts/after-slice5/r160-p000/)、[r160 p001](artifacts/after-slice5/r160-p001/) |
| 严格 LineResult 1.1 schema | **13/13 有效**（p000 4 + D-050 1 + r160 8） | [audit-flag-slice.json](artifacts/after-slice5/audit-flag-slice.json) |
| 独立审计 | `expectations_pass=true`（12/12）；identity 4/4 匹配锁/权重/params；结果哈希匹配 stdout；`acceptance_claimed=false` | [audit-flag-slice.json](artifacts/after-slice5/audit-flag-slice.json)、[审计脚本](audit_d053_flag_slice.py) |

### 10.4 为什么仍不能关闭 D-053

`acceptance_claimed=false`。本轮只解决了 raw 类别与独立单符尾证据的直接矛盾，不解决 D-053 的全部完整记谱字段/真值验收：

- `p000-s02` m3 校正后合计 **5/2**，仍与继承 2/4 不合；`p000-s03` 仍有 8 条缺时值、29 条 onset=null 与三连音/声部问题；`p000-s04` 多声部/三连音及合计 29/8、19/4、31/8 仍未过。
- p000 调号全为透明 fallback（无印刷 key 检测）；跨页上下文未做；tie/slur/tuplet producer 仍缺；未使用固定独立真值做时值/小节/声部逐字段评分；最终模拟器/iPad 真实入口验收未做；G-A 严格 >99% 与 G-B ≤10.0 秒仍无同一最终包实测。

**下一轮仍只继续 D-053**：先核对真实 `p000-s02` m3 在 2 个单符尾校正后的 5/2 合计，查清小节边界/拍号或实际节拍分组证据；不凑拍号、不越队。

## 11. 第六段：继承拍号与完整小节时值冲突显式留证（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 的 `p000-s02` 第3小节 5/2 对 2/4 冲突，没有开始 #06。**

### 11.1 高分证据与冲突归因

- 从真实原裁图 `p000-s02`（4885×474，SHA-256 `19574e28…0d473`）取第3小节全分辨率 [m3-source-crop.png](artifacts/after-slice6/m3-source-crop.png)：从 m2/m3 小节线到本系统右小节线，整段可见音符是 **3 组四三十二分音符 + 前两组后的各1个八分音符**，即 `12×32nd + 2×eighth = 5/2` 个四分音符（等长于5/8）。中间与末尾均没有休止符、拍号、连音括号或其它被漏读的符号。原裁图、裁切框、哈希见 [裁图元数据](artifacts/after-slice6/m3-source-crop.meta.json)。
- 同系统 m1、m2 各合计 **2** 个四分音符；`p000-s01` 实际印有2/4（raw `meterSig_2_4` conf .996），而 `p000-s02` 原始 raw 的 meter 行数为 **0**。所以 m3 没有本系统新印拍号，只能先沿用继承2/4；但完整可见的记谱时值是5/2。这是**完整小节内容与继承拍号的冲突**，不是缺音、多音或可再靠符尾纠正的事件：34个事件的每个字段与第五段逐项一致，m3仍是14事件。
- 同份 raw 中 m1 frame `conf=.950 [24.6,100.4,849.3,161.0]`、m2 `.983 [840.8,99.6,1518.6,160.8]`、m3 **`.196 [1429.1,98.1,2453.8,161.0]`**；m3 框与 m2 重叠、右缘到2453.8超出2380画宽，且系统外框也不要求它画满。**不能用它反推5/8、抹掉冲突或声称拍号已识别**；低置信小节框归 D-083/D-084，本轮只留证不修检测器。

### 11.2 本轮实现（只加显式诊断，不改任何音符或拍号）

- `tools/local-pitch-detector/semantic_producer.py` 新增 `_inherited_meter_conflict`：仅当某小节的有效拍号状态为 `inherited`，该小节非空、全部是 note/rest、每个事件已有 onset/duration、同一具体 voice、无 grace/tie/slur/tuplet 时，才以 `max(onset+duration)` 与 `beats×4/beat_type` 的**四分音符**口径严格比较；不相等就加一条 warning 和一条 `ambiguous` uncertainty。观察到的拍号（`observed`）、由统一时值派生的拍号、fallback、多声部、缺时值或缺连音语义的小节都不在本轮判定范围，避免误报或越过后续未实现语义。
- 新 warning `inherited_meter_conflicts_with_complete_detected_measure_duration`，只加于真实 m3；新 uncertainty `id=sem-measure-duration-conflict-003`、`measure=3`、`event_id=null`、`bbox=null`、`kind=ambiguous`，reason 明写 `inherited meter implies 2 quarter notes ... complete same-voice detected measure totals 5/2 quarter notes`，并注明未改写拍号与时值。**未把5/8写成已识别拍号、未删/加音符、未改任何 duration/onset/voice、未改模型权重/阈值/置信度/契约。**
- 源码身份由 `aebf9b20…b5b1f1` 同步为 **`373103810ee4588cc84262ee383badc4541999a4d7cd159b3a6ba0bde586aa7d`**；`lock.json` 与 App `VERIFIED_LOCAL_DETECTOR_IDENTITY` 同值，权重/params 哈希未变。新增3条 Python 单测：继承2/4且合计2不报冲突；5个八分合计5/2只报冲突而不改拍号/时值/onset；缺时值/混合声部/tuplet/tie/grace 等证据不全时不报冲突。

### 11.3 真实样本与回归

- `p000-s02` 的34事件逐字段与第五段相同，小节时值仍 `[2, 2, 5/2]`、有效拍号仍继承2/4；仅 m3 新增上述 warning 与 uncertainty，该系统的 uncertainties 从2变3。原先的继承拍号警告/不确定性与 key fallback 仍在，不把冲突说成已解决。
- 同一最终实现跑真实 `p000` 四系统、D-050 `p002-s01`、`r160-lagrima` 两页8系统：退出均0。`p000-s01/s03/s04`、D-050、r160 8/8与第五段**JSON/字节完全相同**；`p000-s02` m1/m2 与其拍号属性也不变。严格 LineResult 1.1 schema **13/13**。

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 本地检测器单测 | **51/51 OK**（新增3条，旧继承用例补验冲突诊断） | [python-unittest.log](artifacts/after-slice6/logs/python-unittest.log) |
| App JVM / CLI 单测 | **App 884/884、CLI 28/28**（0 失败/错误/跳过）；`:ios:app:compileKotlinIosSimulatorArm64` BUILD SUCCESSFUL | [gradle-app-cli-ios.log](artifacts/after-slice6/logs/gradle-app-cli-ios.log)、[validation-summary.json](artifacts/after-slice6/validation-summary.json) |
| 真实 p000 四系统（新身份） | 4/4 退出0；仅 s02 m3 增 warning/uncertainty；s02事件全字段不变、合计仍 `[2,2,5/2]`；其余3系统完全相同 | [p000 目录](artifacts/after-slice6/p000/)、[p000 stdout](artifacts/after-slice6/logs/p000.stdout) |
| 真实 D-050 / r160 回归 | D-050 与第五段完全相同；r160 两页8/8逐字节相同 | [d050](artifacts/after-slice6/d050/p002-s01.json)、[r160 p000](artifacts/after-slice6/r160-p000/)、[r160 p001](artifacts/after-slice6/r160-p001/) |
| 独立审计 | `expectations_pass=true`（17/17）；identity 4/4 匹配锁且结果哈希匹配 stdout；严格 schema 13/13；`acceptance_claimed=false` | [audit-duration-conflict-slice.json](artifacts/after-slice6/audit-duration-conflict-slice.json)、[审计脚本](audit_d053_measure_duration_slice.py) |

### 11.4 为什么仍不能关闭 D-053

`acceptance_claimed=false`。高分裁图和 raw 都支持 m3 的记谱内容确为5/2，但本系统没有新印拍号；把5/8当已识别或用2/4凑时值都会造假。现在至少由机器结果显式报告了该冲突，不再只由下游 App 的校验器间接发现。仍未完成：这个冲突需要的独立谱面/权威真值裁决或产品对不规则小节的合法处理；`p000-s03` 的缺时值/onset 与三连音；`p000-s04` 的合计/多声部/三连音；调号全部 fallback；跨页上下文；tie/slur/tuplet producer；固定独立真值逐字段评分；最终模拟器/iPad 真实入口；G-A 严格 >99% 与 G-B ≤10.0 秒仍无同包实测。

**下一轮仍只继续 D-053**：先处理真实 `p000-s03` 里证据清楚的缺失时值/onset（例如三连音/多声部时钟），把能证明的字段补齐；m3冲突保持显式未决，不凑拍号、不开始 #06。

## 12. 第七段：小节内按声部独立推进 onset 时钟（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 的多声部 onset 错位，没有开始 #06。**

### 12.1 根因与实现

- 真实 `p000-s03` 第3小节（印有继承观察的2/4）同时有：voice 1 的 **16 个32分音符**（各 `1/8` 四分音符）和 voice 2 的 **1 个二分音符**（`2`）。两者在首个候选列同 onset=0。旧实现全小节共用 `cursor`，第一列取跨声部的 `max(duration)`（`max(1/8,2)=2`），于是voice 1第二个音 `n034` 被推到 **2**，整串 vo1 onset 推到 `2…15/4`，vo1 结束到 **31/8**；实际vo2只占0–2，不能把另一个声部的时值加到vo1。这不是音高或时值缺失，纯粹是共用一个时钟造成的错位。
- `semantic_producer.py` 把每小节单一 `cursor` 改为按 `voice` 维护的 `cursors`：每个候选列上，每个具体voice只从自己的cursor取onset；同一声部同列和弦仍取同onset，并按该声部该列最大时值前进一步；grace不推进；某声部在列上缺时值只阻断该声部之后的onset，不阻断独立声部。
- 保守处理未知归属：仍缺raw note行的声部为 `unassigned` 且 `duration=null`；它不是可忽略的独立声部。该事件保持onset=null，并把该小节所有声部此后的onset统一置null，绝不把“未知时值”当作零而悄悄穿过（防止把真实缺音误报成已知onset）。有确定时值但无voice_slot的旧兼容事件仍按其自身`unassigned`时钟处理，单声部既有结果不变。
- **未改**音高、时值、类型、voice、小节/拍号/调号/谱号、置信度、模型权重/阈值、真值或契约；仅onset及按onset排序的同onset次序可变化。源码身份由 `37310381…86aa7d` 同步为 **`84c7ed88c6fdfdfee9ed2c986b84de557779f9b0c134aa6ccd0ab13db64faf72`**，`lock.json` 与 App `VERIFIED_LOCAL_DETECTOR_IDENTITY` 同值；权重/params哈希未变。新增2条Python回归（独立voice时钟；未知voice缺失raw行阻断后续而不静默穿过），并扩充原缺行用例。

### 12.2 真实样本结果

- **`p000-s03`**：正好 **15个事件**变化，全部只在onset，且全部是第3小节voice 1的 `n034–n048`；`n032=0`、voice 2 `n033=half/2/onset0` 未变，16个voice1 onset 由旧 `2,17/8,…,15/4` 变为 **`1/8,1/4,…,15/8`**（整体即 `i/8`，`i=0…15`）。voice1 小节结束由 **31/8** 回到 **2**；voice2仍结束 **2**，两声部各自自洽。声部/时值/音高/bbox/confidence/属性/警告/不确定性逐项不变。第1、2小节与第六段**JSON完全相同**，仍8条缺raw行仍全为 `type/duration/onset=null`，`p000-s03` 全系统 null onset 仍29条，未凑未知时值。
- **`p000-s04`**：**55个事件**仅onset变化（另有m1/m2因onset重排而事件ID顺序变化），其余事件字段/小节属性/warnings/uncertainties逐项不变。按声部独立推进后，每小节每个voice均从0开始连续无空档无重叠：m1 vo1=0–2、vo2=0–15/8；m2 vo1/vo2均0–5/2；m3 vo1/vo2均0–2。旧共用时钟的跨声部最大值被另一声部时值抬到 **29/8、19/4、31/8**，现小节结束为 **2、5/2、2**。这仍不通过D-053：s04继承2/4，m1 vo2还差1/8、m2两声部都到5/2（>2）；三连音未投影，不能把独立时钟自洽冒充节奏真值。
- **无回归**：`p000-s01`、`p000-s02`、D-050 `p002-s01`、`r160-lagrima`两页8/8系统结果与第六段**JSON/逐字节完全相同**；4次真实CLI运行退出0、stderr空、结果SHA与stdout逐个一致，身份/权重/params绑定通过。`p000-s03` 与 `s04` 的原始检测证据保留在 [raw-evidence/page-01-sys3.json](artifacts/after-slice7/raw-evidence/page-01-sys3.json) 与 [归一化原图](artifacts/after-slice7/raw-evidence/page-01-sys3.png)（与第四段保存的原件SHA相同；weights/params未变）。

### 12.3 验证与仍不能关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 本地检测器单测 | **52/52 OK**（新增2条并扩充缺raw行阻断用例） | [python-unittest.log](artifacts/after-slice7/logs/python-unittest.log) |
| App JVM / CLI 单测 | **App 884/884、CLI 28/28**（0失败/错误/跳过）；`:ios:app:compileKotlinIosSimulatorArm64` **BUILD SUCCESSFUL** | [gradle-app-cli-ios.log](artifacts/after-slice7/logs/gradle-app-cli-ios.log)、[validation-summary.json](artifacts/after-slice7/validation-summary.json) |
| 真实 p000 四系统（新身份） | 4/4退出0；s03仅15个onset变化、m3两声部各自结束2；s04 55个onset变化、每声部连续；s01/s02不变 | [p000 目录](artifacts/after-slice7/p000/)、[p000 stdout](artifacts/after-slice7/logs/p000.stdout) |
| 真实 D-050 / r160 回归 | D-050完全相同；r160两页8/8逐字节相同 | [d050](artifacts/after-slice7/d050/p002-s01.json)、[r160 p000](artifacts/after-slice7/r160-p000/)、[r160 p001](artifacts/after-slice7/r160-p001/) |
| 严格 LineResult 1.1 schema | **13/13有效** | [audit-voice-clock-slice.json](artifacts/after-slice7/audit-voice-clock-slice.json) |
| 独立审计 | `expectations_pass=true`（15/15）；identity/weights/params/结果SHA/schema/仅onset变化/逐声部连续全过；`acceptance_claimed=false` | [audit-voice-clock-slice.json](artifacts/after-slice7/audit-voice-clock-slice.json)、[审计脚本](audit_d053_voice_clock_slice.py) |

`acceptance_claimed=false`。仍不能关闭：`p000-s02` m3 5/2对继承2/4的冲突已显式报告但未解决；`p000-s03` m1/m2仍有8条缺时值、29条onset=null及未投影三连音；`p000-s04` m1/m2节奏仍与继承2/4不符（新时钟只消除了跨声部误加）；调号全部fallback；跨页属性、tie/slur/tuplet producer、固定独立真值逐字段评分、最终模拟器/iPad真实入口未做；G-A严格>99%与G-B≤10.0秒无同包实测。下一轮仍只继续 D-053：先处理真实 raw 把音头误标 `tuplet_3` 导致的缺行（本轮实证8个缺行中7个与 `tuplet_3` 框IoU≥0.57，1个与宽框部分重叠；D-058边界只登记/不改raw）或三连音比例，不越队开始#06。

## 13. 第八段：raw 休止符必须在纵向上落入小节框（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 的休止符投影归属，没有开始 #06。**

### 13.1 根因与实现

- 真实 `p000-s03` 第1小节左侧、谱表上方印的是**小节号「7」**，见 [原图局部](artifacts/after-slice8/m1-number7-crop.png)。raw-adaptive 却把它报成 `rest_eighth`，框 `[101.4,110.3,116.0,126.0]`、conf `.556`，高于第二段沿用的 `.50` 门槛；旧 `semantic_producer.py` 只按框中心的 **x** 把 raw rest 附到包含它的小节，于是误投影为 `r001`、voice 1、`eighth/1/2`、onset 0，并把第一个真音 `n001` 的 onset 推到 `1/2`。
- 该小节 raw `measure` 框是 `[37.1,131.5,636.5,191.5]`。小节号框的下缘 `126.0` 在框上缘 `131.5` 之上，**纵向间隙 -5.5px，完全不与任何横向包含它的小节框相交**。这是纵向归属缺失，不是把原始检测器的 `.556` 改成新阈值。
- `semantic_producer.py` 在 x 包含的候选小节中新增必要交集判断：raw rest 的纵向区间必须与小节框有正的重叠（`rest_bottom > frame_top` 且 `rest_top < frame_bottom`）。没有纵向落入任何横向候选小节框的 raw rest 不投影，保留一条透明 `sem-rest-outside-measure-frame-*`（`kind=missing_evidence`），不改 raw 行、不删除原件、不改置信度/模型/阈值/契约。落入框的既有高置信休止与低置信/不支持类别路径不变。
- 源码身份由 `84c7ed88…faf72` 同步为 **`91b94536300e6e0334aae18b117f9703f3261f56f435f1898f39a4a76d6cda6c`**，`lock.json` 与 App `VERIFIED_LOCAL_DETECTOR_IDENTITY` 同值；权重/params 哈希未变。Python 新增1条回归：高置信 raw rest 位于小节框上方时不投影、保持 `n001` onset=0，并留下上述 missing_evidence；总测 **53/53**。

### 13.2 真实样本结果与无回归

- **`p000-s03`**：事件 **49→48**，仅移除误投影的 `r001`，未新增事件；仅 `n001.onset` 由 `1/2→0`；第1小节 warning 去掉 `rest_projected_from_high_confidence_raw_rows`，其他 warnings 不变；新增一条 uncertainty `sem-rest-outside-measure-frame-001`（measure/event_id/bbox=null、missing_evidence），uncertainties **10→11**。其余事件逐字段不变；8条缺 raw 行仍 `type/duration/onset=null`、voice unassigned，未补造时值/onset；全系统已经没有 rest 事件，m1/m2仍因缺行使后续 onset 为 null。
- **无回归**：`p000-s01/s02/s04`、D-050 `p002-s01`、`r160-lagrima` 两页 **8/8** 共12份输出与第七段**逐字节相同**；4次真实 `local-detect` 退出0、stderr空，全部结果 SHA 与 stdout 一致，13/13 严格 LineResult 1.1 schema 有效。

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 本地检测器单测 | **53/53 OK**（新增1条小节框纵向交集回归） | [python-unittest.log](artifacts/after-slice8/logs/python-unittest.log) |
| App JVM / CLI 单测 | **App 884/884、CLI 28/28**（0失败/错误/跳过）；`:ios:app:compileKotlinIosSimulatorArm64` **BUILD SUCCESSFUL** | [gradle日志](artifacts/after-slice8/logs/gradle-app-cli-ios.log)、[validation-summary.json](artifacts/after-slice8/validation-summary.json) |
| 真实 p000 四系统（新身份） | 4/4退出0；s03仅 r001 移除、n001 onset 1/2→0、1条新uncertainty；s01/s02/s04逐字节相同 | [p000目录](artifacts/after-slice8/p000/)、[p000 stdout](artifacts/after-slice8/logs/p000.stdout) |
| 真实 D-050 / r160 回归 | D-050完全相同；r160两页8/8逐字节相同 | [d050](artifacts/after-slice8/d050/p002-s01.json)、[r160 p000](artifacts/after-slice8/r160-p000/)、[r160 p001](artifacts/after-slice8/r160-p001/) |
| 严格 LineResult 1.1 schema | **13/13有效** | [audit-rest-frame-slice.json](artifacts/after-slice8/audit-rest-frame-slice.json) |
| 独立审计 | `expectations_pass=true`（20/20）；身份/权重/params/结果SHA/schema/唯一差异全过；`acceptance_claimed=false` | [audit-rest-frame-slice.json](artifacts/after-slice8/audit-rest-frame-slice.json)、[审计脚本](audit_d053_rest_frame_slice.py) |

### 13.3 为什么仍不能关闭 D-053

`acceptance_claimed=false`。本轮只修了误投影休止符这一处归属，不解决完整节奏与记谱语义：

- `p000-s03` m1/m2仍有 **8条**缺 raw 行（`type/duration/onset=null`）、29条 null onset及未投影三连音；同页原图可见 m1 是4组、m2是5组三连音（另4个32分音符），但当前仍未把三连音/符梁证据投影进 LineResult；不靠肉眼真值硬填。
- `p000-s02` m3 继承2/4与完整5/2合计的冲突仅显式留证，未裁决/解决；`p000-s04` m1/m2节奏仍不合继承2/4；调号全部 fallback；跨页上下文、tie/slur/tuplet producer、固定独立真值逐字段评分、最终模拟器/iPad 真实入口未做；G-A严格>99%与G-B≤10.0秒仍无同包实测。

**下一轮仍只继续 D-053**：先按真实 raw/原图证据处理 `p000-s03` 的三连音组与缺行节奏（不得修改 raw 检测器、不得以肉眼值硬填），再做 s04、key/跨页/tie/slur/真值与真实入口；不越队开始 #06。

## 14. 第九段：完整三连音组的时值、连音与声部投影（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 的 `p000-s03` m1/m2 三连音与8条缺行节奏，没有开始 #06，也没有改 raw 检测器。**

### 14.1 为什么这8行和节奏不能再留空

- 同页原图（[归一化全系统](artifacts/after-slice9/raw-evidence/page-01-sys3.png)）m1 有4个完整组、每组3个音，均为两层符梁的16分音符、组上印3；m2 有5个这样的组，另有1组4个32分音符。m1 继承2/4，m2 本系统印3/4。
- raw-adaptive 没有这8个中间音的 `note_*` 行（m1 g1/4/7/10、m2 g1/4/7/10 的中间音），而把同位置报成 `tuplet_3`；同时 m1 部分音被错报为 `note_32nd`。所以不能把 raw 行当唯一真值，也不能凭肉眼把空值改成16分。
- 可独立核对的是：raw 高置信 **12条 beam** 正好框出 m1的4组与 m2的5个三连音组+4个普通32分音符；**9条 tupletNum** 落在这些组的横向范围；**9条 tuplet_3** 与组内成员框有正重叠。`tuplet_3` 不能当组范围（D-058），这里组范围只取 beam 与三列候选；它只作同组“3”的数值佐证。9条组标记和12条 beam 全部配对，无未配对的标记或候选。
- 算术独立闭合：m1 的4组、无其他音，继承2/4=2个四分音符，所以每组 `2/4=1/2`，每音 `1/2/3=1/6`；m2 的4个32分共 `1/2`，余 `3-1/2=5/2` 分给5组，每组仍 `1/2`、每音 `1/6`。`1/6×3/2=1/4` 正好等于16分音符，故 ratio **3:2**、写16分、奏1/6四分音符；**不是只从数字3猜比例**。

### 14.2 实现（窄门、只改投影字段）

- `semantic_producer.py` 新增 `_reconcile_triplet_measures` 与提取出的 `_assign_measure_onsets`。某小节只有在以下证据全部成立时才纳入：拍号状态为 **observed 或 inherited**（不接受 derived/fallback）；每条高置信 beam 恰含3个不同候选列、都是同声部具体音符且无 grace/dots/tie/slur/tuplet；beam 内恰有一条高置信 tupletNum，且恰有一条 tuplet_3 与成员框正重叠；该小节所有打印 tupletNum/tuplet_3/部分高置信beam 一一配对；组外每个事件已有 concrete duration。任一不满足整小节保持原样，不猜、不半填。
- 通过后只用上述 **拍号总量算术** 确定每音 effective duration 与 nominal type；只有 nominal 精确命中唯一标准时值且 `nominal=duration×3/2` 时才写 `type=16th,duration=1/6,tuplet={actual:3,normal:2}`。同一组三个成员都取同一已证明值，缺失 `note_*` 行的成员同时从组内已证据化的声部赋值；已有 raw 错类（如 `note_32nd`）在该组内被纠正为16分。只写 `type/duration/tuplet/voice/onset`（以及 dots/grace 清零；本例原本就0/false），**不改音高、bbox、confidence、staff、tie/slur/notehead**，不改拍号/调号/谱号，不改 raw 行/模型/阈值/契约。
- 新增 warning `triplet_duration_and_voice_reconciled_from_printed_3_beam_groups_and_meter` 只加在m1/m2；8条原有 `sem-missing-*` uncertainty 保留为 missing_evidence，但 reason 改为“raw note row missing; triplet duration and voice derived…”；不再说 rhythm/voice not asserted。总数不变（11）。源码身份由 `91b94536…6cda6c` 同步为 **`c330f0f0fd03a4e080d2b265468b8983f62bfe561c7ede3652694ac725bba405`**，`lock.json` 与 App `LocalRecognitionHost.kt` 同值；权重/params哈希未变。Python 新增2条回归（完整2/4四组、缺标记/低置信/fallback/冲突声部均不改），总 **55/55**。

### 14.3 真实样本结果与无回归

- **`p000-s03`**：事件仍48、ID集合不变；m1 **12/12**、m2 **19/19** 现在 `duration`/`onset` 全有值（旧8条缺duration、29条缺onset均归零）。m1的12个、m2的15个三连音成员全部 `type=16th,duration=1/6,tuplet={actual:3,normal:2},voice=1`；m1 onset `0,1/6,…,11/6`、总时长2；m2 前4组+末组的onset也精确落在五组三连音网格、总时长3。m2 普通4个 `n025–n028` 仍 `32nd/1/8/无连音`，只有onset随后面三连音正确后移。m3所有事件、两小节的音高/bbox/confidence等非允许字段、整体事件ID/数量全部不变；仅 duration/type/tuplet/voice/onset 可变化，共31个事件（m1 12 + m2 15个三连音 + m2 4个普通32分），m3零变化。
- **无回归**：`p000-s01/s02/s04`、D-050 `p002-s01`、`r160-lagrima` 两页 **8/8** 共12份结果与第八段**逐字节相同**；4次真实 `local-detect` 均退出0、stderr空，13份结果SHA与stdout一致、身份绑定通过。

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 本地检测器单测 | **55/55 OK**（新增2条：完整三连音投影；缺标记/低置信/fallback/冲突声部不改） | [python-unittest.log](artifacts/after-slice9/logs/python-unittest.log) |
| App JVM / CLI 单测 | **App 884/884、CLI 28/28**（0失败/错误/跳过）；`:ios:app:compileKotlinIosSimulatorArm64` **BUILD SUCCESSFUL** | [gradle日志](artifacts/after-slice9/logs/gradle-app-cli-ios.log)、[validation-summary.json](artifacts/after-slice9/validation-summary.json) |
| 真实 p000 四系统（新身份） | 4/4退出0；仅s03 m1/m2共31个事件在允许字段内变化，三连音27个成员3:2/16分/1/6、m1总2、m2总3；s01/s02/s04逐字节同 | [p000目录](artifacts/after-slice9/p000/)、[p000 stdout](artifacts/after-slice9/logs/p000.stdout) |
| 真实 D-050 / r160 回归 | D-050完全相同；r160两页8/8逐字节同 | [d050](artifacts/after-slice9/d050/p002-s01.json)、[r160 p000](artifacts/after-slice9/r160-p000/)、[r160 p001](artifacts/after-slice9/r160-p001/) |
| raw 证据 | 高置信 beam12/tupletNum9/tuplet_3 9；仍24条32nd、15条16th、8条组内缺 `note_*` 行（raw未改） | [raw-adaptive](artifacts/after-slice9/raw-evidence/page-01-sys3.json)、[归一化原图](artifacts/after-slice9/raw-evidence/page-01-sys3.png) |
| 严格 LineResult 1.1 schema | **13/13有效** | [audit-triplet-slice.json](artifacts/after-slice9/audit-triplet-slice.json) |
| 独立审计 | `expectations_pass=true`（**27/27**）；身份/权重/params/结果SHA/schema/仅允许字段变化/三连音算术闭合全部通过；`acceptance_claimed=false` | [audit-triplet-slice.json](artifacts/after-slice9/audit-triplet-slice.json)、[审计脚本](audit_d053_triplet_slice.py) |

### 14.4 为什么仍不能关闭 D-053

`acceptance_claimed=false`。本轮只让真实 `p000-s03` 的完整三连音小节有了可核对的时值/连音/声部/onset，不等于完整记谱字段全部通过：

- `p000-s03` 调号仍为透明 fallback；`p000-s02` m3 继承2/4与完整5/2合计的冲突只留证未裁决；`p000-s04` 的节奏/低置信三连音仍未处理（其raw tuplet置信低于本段门槛，本轮没有改它）；跨页属性、tie/slur/tuplet在其它小节/符号的producer、固定独立真值逐字段评分、最终模拟器/iPad真实入口仍未做。
- 同页 m3 已有两声部时钟仍通过；全局 G-A严格>99% / G-B≤10.0秒仍需同一最终包、真实入口、独立固定真值，当前仍没有达标证据。累计仍关闭23、公开队列50；D-053仍唯一running，不能开始 #06。

**下一轮仍只继续 D-053**：先核 `p000-s04` 仍不合继承2/4的节奏/低置信三连音，按可证raw/原图证据处理；s02 m3冲突继续保持透明未决，不凑拍号；之后 key/跨页/tie/slur、固定独立真值与真实入口。不得把本段三连音结构通过外推为整谱准确率或验收通过。

## 15. 第十段：并行声部的八分三连音投影（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 的 `p000-s04` m1/m2 并行声部节奏与低置信三连音，没有开始 #06，也没有改 raw 检测器。**

### 15.1 证据与为什么不沿用上一段的门槛

- 真实 [归一化系统图](artifacts/after-slice10/raw-evidence/page-01-sys4.png) 与 [raw-adaptive](artifacts/after-slice10/raw-evidence/page-01-sys4.json)：`p000-s04` m1/m2 各有两条独立声部，上声部为两组 **8个32分音符** 的连续 beam（每组三梁），下声部为两组 **3个八分音符三连音**（单梁、每组印3）。m3是16个32分加一个二分，不变。
- raw 共 **10条 beam**，全部 conf≥.5：6条上声部 beam 各几何连接8个音，4条低声部 beam 各连接3个音；**4条 tupletNum** conf `.798/.922/.985/.997`（均≥.5，是独立印出的“3”字形）；**4条 tuplet_3** conf 仅 `.093/.250/.251/.296`（全<.5，几何还混杂，见 D-058）。上一段的 `_reconcile_triplet_measures` 要求每条高置信 tuplet_3，且只接受三成员 beam，因此对本小节完全不触发；本段不把这些低置信框偷换成高置信，也不改阈值，而是使用高置信 `tupletNum`、完整 beam、声部与逐声部拍号总量四项独立证据。
- raw 的声部候选本身也有矛盾：m1 上声部第一条8音 beam 中 **6票voice1、2票voice2**（其中两票置信.993/.986仍为voice2），下声部三连音组有把低音报成 `note_32nd`、voice1 的错误行。m1低音6个中3个被错类为32分（`n005/n009/n016`）；m2六个低声部音都已是 `note_eighth`，但 `n038` 的 voice_slot 错为1。故不能直接采信单行类别/声部，也不能用统一时值总和掩盖并行声部。

### 15.2 实现（窄门、只改投影字段）

- `semantic_producer.py` 新增 `_reconcile_concurrent_voice_triplets`。只有同时满足以下条件才整小节处理，否则整小节保持原样：拍号是 **observed/inherited**；小节内每条高置信 beam 可把每个音按 **符干方向同侧+最近几何距离** 唯一归到一条 beam（不随意放宽 x 容差）；每个音都恰属一条 beam；至少一条无标签 beam 长≥4，且每条三成员 beam 恰配一条高置信 `tupletNum`（标签在 x 内，纵向最近 beam 唯一）；三成员成员是不同候选列、无grace/dots/tie/slur/tuplet；每条 beam 的声部由成员原 voice 标签按 **event.confidence** 加权的多数决定，且胜出权重至少是第二名的 **2倍**（无第二名则接受）；全体事件都通过成员、声部、时值资格检查。
- beam 内所有音统一到该加权多数声部：本例上声部两条8音 beam 均为 voice1（第一条 5.822 对1.979，权重比2.94），下声部四条3音 beam 均为 voice2（最低一组 1.335 对.516，比值2.59）。这一步纠正了5个 raw 声部标签（`n010/n011` 2→1，`n005/n016/n038` 1→2）；不是靠阈值把 raw 改绿，raw 原件不变。
- 逐声部用该声部的拍号总量：无三连音组的声部必须自身合计恰为2个四分音符（上声部16×1/8=2，通过）；有三连音组的声部按 `(2 − 已知非三连音时值) ÷ 组数 ÷ 3` 得每音时值，乘 `3/2` 必须精确命中唯一标准音符值。m1/m2 下声部均只有2组，`(2−0)÷2÷3=1/3`，`1/3×3/2=1/2` 唯一命中 **eighth**，所以每组总1个四分音符、组内3:2。只有整小节全部校验通过后才写 `type/duration/tuplet/voice/onset`（及原就0/false的dots/graces）；不改音高、bbox、confidence、staff、tie/slur/notehead、拍号/调号/谱号、raw行/权重/阈值/契约。
- 源码身份由 `c330f0f0…bba405` 同步为 **`fa57cb7184b94bb2fd554ba7d735c30bdf0bc2975e5eb40d7f18d6be23cfc189`**，`lock.json` 与 App `VERIFIED_LOCAL_DETECTOR_IDENTITY` 同值；权重/params哈希未变。Python 新增2条回归（并行声部正例；fallback拍号/低置信标签/无2:1声部多数/无标签三成员beam/缺符干方向均不改），总 **57/57**。

### 15.3 真实样本结果与无回归

- **`p000-s04`** 事件仍 **61**、ID集合与三小节数量 `[22,22,17]` 不变；m1/m2 **25个事件**在允许字段内变化（onset 23、duration 12、tuplet 12、voice 5、type 3），m3逐字段和顺序不变。m1/m2 现在各有：上声部 **16/16 为 `32nd / 1/8 / voice1 / 无连音`**，onset `0,1/8,…,15/8`，收于2；下声部 **6/6 为 `eighth / 1/3 / tuplet={3,2} / voice2`**，onset `0,1/3,2/3,1,4/3,5/3`，收于2；两声部都严格等于继承2/4总量。3条低音把 `32nd/1/8` 改为 `eighth/1/3`，另9条只改duration（原本eighth仍eighth）+tuplet，5条改声部，均不靠凑拍号。m1/m2新增同一条 triplet warning；uncertainties仍2条、内容不变（无缺行，不造不确定性）。
- **无回归**：`p000-s01/s02/s03`、D-050 `p002-s01`、`r160-lagrima` 两页 **8/8** 共12份真实输出与第九段**逐字节相同**（s03 的上一段三连音和 s01/s02 属性均不受影响）。4次真实 `local-detect`（新身份）均退出0、stderr空，13份结果SHA与stdout一致、身份/权重/params绑定通过。

| 验证 | 结果 | 证据 |
|---|---|---|
| Python本地检测器单测 | **57/57 OK**（新增2条并行声部三连音回归：正例+5类反例） | [python-unittest.log](artifacts/after-slice10/logs/python-unittest.log) |
| App JVM / CLI 单测 | **App 884/884、CLI 28/28**（0失败/错误/跳过）；`:ios:app:compileKotlinIosSimulatorArm64` **BUILD SUCCESSFUL** | [gradle日志](artifacts/after-slice10/logs/gradle-app-cli-ios.log)、[validation-summary.json](artifacts/after-slice10/validation-summary.json) |
| 真实 p000 四系统（新身份） | 4/4退出0；仅 s04 25事件在允许字段内变化，m1/m2每声部总2；s01/s02/s03逐字节同 | [p000目录](artifacts/after-slice10/p000/)、[p000 stdout](artifacts/after-slice10/logs/p000.stdout) |
| 真实 D-050 / r160 回归 | D-050逐字节同；r160两页8/8逐字节同 | [d050](artifacts/after-slice10/d050/p002-s01.json)、[r160 p000](artifacts/after-slice10/r160-p000/)、[r160 p001](artifacts/after-slice10/r160-p001/) |
| raw证据 | 10 beam/4 tupletNum(≥.798)/4 tuplet_3(≤.296均低于.5)，raw与第四段快照逐字节同；51×32nd、9×eighth、1×half | [raw-adaptive](artifacts/after-slice10/raw-evidence/page-01-sys4.json)、[归一化原图](artifacts/after-slice10/raw-evidence/page-01-sys4.png)、[SHA256SUMS](artifacts/after-slice10/raw-evidence/SHA256SUMS) |
| 严格 LineResult 1.1 schema | **13/13有效** | [audit-concurrent-triplet-slice.json](artifacts/after-slice10/audit-concurrent-triplet-slice.json) |
| 独立审计 | `expectations_pass=true`（**30/30**）；身份/权重/params/结果SHA/schema/其余12输出逐字节相同/仅允许字段变化/逐声部检查全过；`acceptance_claimed=false` | [audit-concurrent-triplet-slice.json](artifacts/after-slice10/audit-concurrent-triplet-slice.json)、[审计脚本](audit_d053_concurrent_triplet_slice.py) |

### 15.4 为什么仍不能关闭 D-053

`acceptance_claimed=false`。本段只补全了 `p000-s04` m1/m2 的并行声部三连音与onset，不等于完整记谱字段全部通过：

- `p000-s04` 调号仍为透明 fallback；同页 m3 的弧线（raw `curve`）及跨小节/跨页 tie/slur/tuplet 语义尚未投影；`p000-s03` 调号也仍fallback；`p000-s02` m3 的继承2/4与完整5/2冲突只留证未裁决；跨页属性、tie/slur/tuplet 其它 producer、固定独立真值逐字段评分、最终模拟器/iPad真实入口仍未做。
- 全局 G-A严格>99% / G-B≤10.0秒仍需同一最终包、真实入口、独立固定真值；当前仍没有达标证据。累计仍关闭23、公开队列50；D-053仍唯一running，不能开始 #06。

**下一轮仍只继续 D-053**：按真实raw/原图继续处理调号/跨页属性与 tie/slur/tuplet 可证符号，随后固定独立真值逐字段评分与真实模拟器/iPad入口；s02 m3冲突保持透明未决，不凑拍号。不得把本段并行声部三连音通过外推为整谱准确率或验收通过。

## 16. 第十一段：孤立双音曲线投影为圆滑线（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 的 tie/slur producer，先处理真实 raw `curve` 中几何可证的圆滑线；没有开始 #06，也没有改 raw 检测器。**

### 16.1 证据与保守边界

- 真实 `p000-s01`、`p000-s02`、`p000-s04` 与 D-050 `p002-s01` 的 raw-adaptive 都有 `curve` 候选。它们是通用的“弧线”类，不区分 tie/slur；`p000-s01/s02` 的 conf 仅 `.055–.292`，D-050 唯一弧为 `.999`，`p000-s04` 长弧为 `.389`。本轮不把低分改高、也不改既有任何置信度门槛；弧是否存在仅由同一 raw 候选给出，语义类型与端点由下列独立几何与记谱证据限定。
- `p000-s01` 有 6 条互不重叠的短弧；每条横向只与 2 个相邻音头框相接，6 对均为 D6→C6（不同音高），因此是圆滑线而非延音线。`p000-s02` 有 8 条曲线：6 条孤立且分别接 2 个相邻的不同音高音头；另外 2 条原始框在 m3 相互重叠，不能确定各自归属，**整簇不投影**。D-050 唯一弧 `.999` 接相邻的 C5→D5。`p000-s04` 的长弧横跨 17 个事件，不是本段允许的两音弧，保持未投影。
- 原图/归一化图已核对：`s01` 的弧位于相邻第3、4个32分上方，`s02` 的6条清楚弧位于相同组内相邻音头；m3 重叠的两条 raw 框只对应一条可见弧，不能靠挑一条猜两个端点。证据见 [s01原始归一化图](artifacts/after-slice11/raw-evidence/p000-s01.normalized.png)、[s01第4条局部标注](artifacts/after-slice11/raw-evidence/p000-s01-group4-annotated.png)、[s02原始归一化图](artifacts/after-slice11/raw-evidence/p000-s02.normalized.png)、[s02两处放大](artifacts/after-slice11/raw-evidence/p000-s02-group1-enlarged.png) 与 [原始raw](artifacts/after-slice11/raw-evidence/)。

### 16.2 实现（窄门、只写 slur 与透明留证）

- `semantic_producer.py` 新增 `_project_slurs`，并**放在三连音/拍号冲突检查之后**，避免新增的 `slur` 字段让已有的继承拍号冲突检查被跳过。先按矩形是否相交把 raw `curve` 聚类：相互重叠的候选整簇只写一条 `sem-curve-ambiguous-*`（`kind=ambiguous`），不挑某一候选。
- 孤立弧按 `x` 与事件音头框（含 12 px 端点容差）相交；只有在**恰好两个**事件、二者属同一小节和同一具体声部、均为非装饰有音高音符、该弧区间内没有第三列、二者音高不同、左右 onset 有序、两端原无 tie/slur 时，才写：起点 `{"start":true,"stop":false,"kind":"legato"}`，终点 `{"start":false,"stop":true,"kind":"legato"}`，并在受影响小节加 `slur_endpoints_projected_from_isolated_raw_curve_geometry`。
- 同音高的弧属于待处理的延音线情形，保持不写；跨小节/跨系统、多于两音、跨声部、无音高/无onset等任何不满足者，整条保持不写并加 `sem-curve-unresolved-*`（`kind=missing_evidence`）；已有 tie/slur 的端点不覆盖。未改音高、节奏、声部、onset、属性、raw 行、权重、阈值、契约。源码身份由 `fa57cb71…cfc189` 同步为 **`b9ab36876f13a45a9834a00a8acf84a2b7c262df1dfb990facb8112487a008f9`**，`lock.json` 与 App `VERIFIED_LOCAL_DETECTOR_IDENTITY` 同值，权重/params 未变。Python 新增2条（正例；同音高/单端点/重叠/跨声部反例），总 **59/59**。

### 16.3 真实结果与无回归

- **`p000-s01`**：事件仍30，6条圆滑线共12个端点（`n003→n004、n008→n009、n013→n014、n018→n019、n023→n024、n028→n029`）；每个事件只新增/改 `slur` 字段，其余字段逐项不变；三小节各新增一条 warning，uncertainties仍1条。
- **`p000-s02`**：事件仍34，6条圆滑线共12个端点（`n003→n004、n008→n009、n013→n014、n018→n019、n028→n029、n033→n034`），仅 `slur` 变化，三小节新增 warning；另两条重叠 raw 曲线不猜，uncertainties `3→4`，新增 `sem-curve-ambiguous-001`（m3），原有继承拍号/5/2冲突 warning 与 uncertainty 逐项保留。**m3的冲突未解决**。
- **D-050 `p002-s01`**：事件仍42，仅 `n034→n035`（C5→D5）两个事件新增 `slur`，只有第5小节新增 warning；uncertainties仍3。
- **`p000-s04`**：事件/警告/原有不确定性逐项不变，只新增 `sem-curve-unresolved-001`（m3，长弧跨17个事件，不猜为两音圆滑线或延音线），uncertainties `2→3`。
- **无回归**：`p000-s03` 与 `r160-lagrima` 两页8份共9份真实输出与第十段**逐字节相同**；4次真实 `local-detect` 均退出0、stderr空，13份结果SHA与stdout一致、身份/权重/params绑定通过。App JVM 新增真实 `p000-s01` LineResult→MusicXML→Score 测试，6条 `LEGATO` slur/12个 `slur_ids` 端点在真实 Score 中存在。

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 本地检测器单测 | **59/59 OK**（新增2条：孤立双音不同音高正例；同音高/单端点/重叠/跨声部反例） | [python-unittest.log](artifacts/after-slice11/logs/python-unittest.log) |
| App JVM / CLI 单测 | **App 885/885、CLI 28/28**（0失败/错误/跳过）；含真实slur进Score回归；`:ios:app:compileKotlinIosSimulatorArm64` **BUILD SUCCESSFUL** | [gradle日志](artifacts/after-slice11/logs/gradle-app-cli.log)、[iOS编译日志](artifacts/after-slice11/logs/ios-simulator-compile.log)、[validation-summary.json](artifacts/after-slice11/validation-summary.json) |
| 真实p000四系统 | 4/4退出0；s01/s02仅12事件slur、D050仅2事件slur；s03逐字节同；s04只多1条curve unresolved uncertainty | [p000目录](artifacts/after-slice11/p000/)、[p000 stdout](artifacts/after-slice11/logs/p000.stdout) |
| 真实D-050 / r160回归 | D-050仅n034/n035 slur；r160两页8/8逐字节同 | [d050](artifacts/after-slice11/d050/p002-s01.json)、[r160 p000](artifacts/after-slice11/r160-p000/)、[r160 p001](artifacts/after-slice11/r160-p001/) |
| 原始弧证据 | s01 6条孤立弧均低置信；s02 8条中1对重叠；D-050 1条.999；s04长弧覆盖17事件；raw未改 | [raw-evidence](artifacts/after-slice11/raw-evidence/)、[SHA256SUMS](artifacts/after-slice11/raw-evidence/SHA256SUMS) |
| 严格 LineResult 1.1 schema | **13/13有效** | [audit-slur-slice.json](artifacts/after-slice11/audit-slur-slice.json) |
| 独立审计 | `expectations_pass=true`（**23/23**）；身份/权重/params/结果SHA/schema/精确端点对/仅slur变化/重叠与长弧留证全过；`acceptance_claimed=false` | [audit-slur-slice.json](artifacts/after-slice11/audit-slur-slice.json)、[审计脚本](audit_d053_slur_slice.py) |

### 16.4 为什么仍不能关闭 D-053

`acceptance_claimed=false`。本轮只补齐部分可证的短弧圆滑线，不是完整连音/延音语义：

- 同音高的延音线、跨小节/跨系统的圆滑线/延音线、多音圆滑线、`p000-s04` m3 的长弧、以及仍未知的 tie/slur/tuplet 组合未完成；`p000-s02` m3 重叠候选没有猜端点，原 5/2 与继承2/4 的冲突仍未裁决。
- 调号在 `p000`/r160/多份真实输出仍为透明 fallback，跨页属性继承未做；固定独立真值逐字段评分、最终模拟器/iPad真实入口仍未做。累计仍关闭23、公开队列50；D-053仍唯一running，不能开始 #06。

**下一轮仍只继续 D-053**：先处理同音高/跨小节可证延音线或跨系统属性/调号证据；所有不确定弧继续显式留证，不用猜端点、不改真值/期望/阈值。不得把本段圆滑线投影外推为整谱准确率或验收通过。

## 17. 第十二段：首页面空调号像素证据与同页继承（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 的“首页面调号只靠默认值”缺口，没有开始 #06，也没有改 raw 检测器、模型或阈值。**

### 17.1 证据与保守边界

- 真实首页 `p000` 第1系统与 `r160-lagrima` 第1页第1系统的 raw-adaptive 均没有 `keySig_*` 行；归一化系统图是 2380px 宽的 8 位灰度五线谱。谱号后、首个后续记谱符号/小节线前存在一段印刷区：`p000-s01` 为 x=80–101（首个后续符号是 x=103.4 的 `meterSig_2_4`），`r160-p000-s01` 为 x=77–102（首个后续符号是 x=104.0 的 `barLine_single`）。
- 用独立像素审计逐一解码这两张真实归一化图：恰有5条贯穿≥80%宽度的长谱线；在两条谱线之间的 y 映射带内排除谱线及其±3px抗锯齿带后，上述键区内的非谱线暗像素均为 **0**。证据见 [p000-s01归一化图](artifacts/after-slice12/raw-evidence/p000-s01.normalized.png)、[p000原始raw](artifacts/after-slice12/raw-evidence/p000-s01.raw-adaptive.json)、[r160第1页原始raw](artifacts/after-slice12/raw-evidence/r160-p000-s01.raw-adaptive.json) 与 [独立审计](artifacts/after-slice12/audit-empty-key-slice.json) 中的 `opening_key_gap_probes`。
- 只有同时满足：①整个作品第一页（`page_index=0`）的第一系统；②raw 无任何 `keySig_*` 候选；③有且仅有一个可定位谱号和一个可界定的后续记谱符号；④上述真实像素检验键区为空，才把“谱号后没有印刷升降号”作为**显式的空调号观测**，写 `fifths=0, mode=None`（0个升降号，**不猜大调/小调**），而不是默认占位。任一条件缺失都维持原 fallback，不宣称识别。
- `p000-s02..s04` 与 `r160-p000-s02..s04` 没有另印调号；上一系统现已解析为0，所以由既有 carry 机制同页继承。`D-050 p002` 是第3页、`r160-p001` 是第2页；单看本页没有调号并不能区分“全曲空调号”与“继承前页非空调号”，因此它们保持显式 fallback，不以本节证据猜0。

### 17.2 实现（窄门、只改调号来源标记与同页继承）

- `semantic_producer.py` 新增 `KEY_EXPLICIT_ABSENCE_WARNING = key_signature_explicitly_absent_between_clef_and_first_music_symbol`、`explicit_empty_key_signature(image_path, raw_rows)` 和 `project_semantics(..., opening_key_absence_verified=False)`。像素检测只读取归一化图与raw几何；印刷的 `keySig_*` 仍永远优先于该标志；只有首页面第1系统且无印刷键候选时才可能置真。
- 验证为真且没有印刷调号时，写 `{"fifths":0,"mode":None}`，受影响小节带显式缺席 warning，**不新增“未决”**，旧 `sem-key-fallback-001` 删除；`resolved_attribute_carry` 因此把0带到同页后续系统（后续系统改为 `key_signature_inherited_from_previous_detected_system` 和 `sem-key-inherited-001`）。
- `worker.py` 把 `page_index=int(page_id[1:])` 传给语义 producer；首页第一系统的像素检查失败、图像缺失/尺寸异常、谱线几何不恰为5条或像素不空时全部回退旧 fallback。未改音高、时值、小节、声部、onset、tie/slur、raw行或权重。源码身份 `b9ab3687…a008f9` → **`d9ca4a800ffbd54469295b09269e9cd1da3b31419105612805b370214841082d`**，`lock.json` 与 App 常量同值；权重/params未变。Python新增3条（空键区验证后carry、印刷key覆盖标志、PNG像素探针正反例），总 **62/62**。

### 17.3 真实结果与无回归

- **`p000`**：`s01` 的 key 值仍是 `fifths=0`，但 warning 从 fallback 改为显式空键观测，`uncertainties` 由1→0；`s02..s04` 的 key 来源从 fallback 改为同页继承0（uncertainties各保持4/11/3，只是把 `sem-key-fallback-001` 换成 `sem-key-inherited-001`）。4份事件、小节数、attributes 值、时值、音高、slur等全部与第十一段逐项相同。
- **`r160-p000`**：4份全部改为显式空键/同页继承0；`s01` 的 uncertainties 2→1，仅保留 `sem-time-fallback-001`；`s02..s04` 的 uncertainties 保持2，key 换成继承记录，time fallback 原样保留。`r160-p001` 4份与 `d050` 1份共5份真实输出逐字节不变，仍为 `sem-key-fallback-001`。
- **无回归**：13/13真实输出的事件列表、音符/休止、时值、onset、声部、音高、bbox、confidence、tie/slur、小节 attributes 全与第十一段相同；只有上述8份的 key warning 与对应 uncertainty 来源字段变化。4次真实 `local-detect`（新身份）均退出0、stderr空，13份结果 SHA 与 stdout 一致、身份/权重/params绑定通过。

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 本地检测器单测 | **62/62 OK**（新增3条：验证后显式空键并carry、印刷key优先、真实PNG像素探针正反例） | [python-unittest.log](artifacts/after-slice12/logs/python-unittest.log) |
| App JVM / CLI 单测 | **App 885/885、CLI 28/28**（0失败/错误/跳过）；`:ios:app:compileKotlinIosSimulatorArm64` **BUILD SUCCESSFUL** | [gradle日志](artifacts/after-slice12/logs/gradle-app-cli.log)、[iOS编译日志](artifacts/after-slice12/logs/ios-simulator-compile.log)、[validation-summary.json](artifacts/after-slice12/validation-summary.json) |
| 真实 p000 / D-050 / r160 | p000 4/4、D-050 1/1、r160 8/8系统；8份首页面及同页系统仅key provenance变化，5份逐字节同 | [p000目录](artifacts/after-slice12/p000/)、[D-050](artifacts/after-slice12/d050/p002-s01.json)、[r160-p000](artifacts/after-slice12/r160-p000/)、[r160-p001](artifacts/after-slice12/r160-p001/)、[日志目录](artifacts/after-slice12/logs/) |
| 原始像素证据 | 两个首页开头的键区均0个非谱线暗像素；原始raw/归一化图哈希锁定；p000-s01两份与第十一段快照字节相同 | [raw证据](artifacts/after-slice12/raw-evidence/)、[独立审计](artifacts/after-slice12/audit-empty-key-slice.json) |
| 严格 LineResult 1.1 schema | **13/13有效** | 同上审计 |
| 独立审计 | `expectations_pass=true`（**16/16**），`acceptance_claimed=false`；独立PNG解码、像素键区、精确变更集、同页继承、未变5份、身份/权重/结果SHA全过 | [审计脚本](audit_d053_empty_key_slice.py)、[审计JSON](artifacts/after-slice12/audit-empty-key-slice.json) |

### 17.4 为什么仍不能关闭 D-053

`acceptance_claimed=false`。本轮只把**首页两套真实输入的空调号**由默认值改成有像素证据的观测，并验证同页继承；并非完整属性上下文：

- 跨页调号/拍号/谱号继承未做：`r160-p001` 的4系统与 `D-050 p002`（第3页）仍为 fallback；真实“有印刷调号”的跨页变化/延续也没有本轮新证。`p000-s02` m3的 5/2 对继承2/4 冲突仍未裁决；同音高tie、跨小节/跨系统弧、多音弧、`p000-s04`长弧、其余tie/slur/tuplet组合仍未投影。
- 固定独立真值逐字段评分、最终模拟器/iPad 真实入口未做；累计仍关闭23、公开队列50；D-053 仍唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B ≤10.0秒仍无同一最终包实测。

**下一轮仍只继续 D-053**：先补跨页属性（至少让已解析的前页状态按真实页序进入下一页首系统；缺前页或乱序时仍保持 fallback），再处理剩余弧和固定真值/真实入口。不得把本轮空键像素证据外推为整谱准确率或验收通过。

## 18. 第十三段：持久本机宿主的跨页属性上下文（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 的“跨页属性继承”缺口，没有开始 #06，也没有改 raw 检测器、模型或阈值。**

### 18.1 根因与保守边界

- 旧 `worker.py` 的 `_attribute_carry` 只按 `(page_id, order)` 查**同页** `order-1`；每页首系统 `order=1` 永远拿不到上下文，所以即使前页的调号/拍号/谱号已经解析，下一页首系统仍落回 fallback。`LocalDetectorSystemRecognizer` 的缓存又只覆盖当前系统自己的输入，前页重识别后不会清掉后页旧结果。
- 现按 `(page_index, order)` 保存语义 producer 的 `resolved_attribute_carry`（fallback 和由统一时值派生的 time 仍为 `None`，不写入已解析值）：`order>1` 只取同页**恰好前一条**；`order=1` 且 `page_index>0` 只取紧邻前页已记录的最后一个系统。只有同一个 worker 已按真实物理顺序处理过前一条/前一页才命中；无前页、跳页或乱序请求都无上下文，继续原显式 fallback。
- 任一系统重识别后，worker 删除同页该 `order` 及以后、和后续所有页的 carry，必须由后续真实请求按物理顺序重建。JVM 宿主缓存只在**实际调用 worker 成功**后，同样失效“当前系统/同页后续/后续页”的缓存项；纯缓存命中不改变上下文，保留既有缓存行为（输入变化仍 miss）。

### 18.2 实现（窄门、只接通上下文与失效）

- `worker.py` 的 carry 键由字符串 page_id 改为 `(page_index, order)`；新增 `_inherited_attributes(page_index, order)` 与 `_remember_attribute_carry(...)`，`recognize()` 统一走这两个入口。没有改变 `semantic_producer.project_semantics` 的继承/覆盖规则：本页印刷属性仍优先，fallback/derived 仍不继承。
- `LocalDetectorSystemRecognizer.kt` 缓存值增加 `systemId`；仅新 worker 结果进入缓存时，按 `pNNN-sNN` 物理序清除同页该行以后及后续页条目，防止旧前页上下文通过下游缓存命中绕过 worker；缓存容量/LRU/失败不缓存不变。
- 身份同步：源码 `d9ca4a80…1082d` → **`86d335947c1a41023007ba667d701f78dba0dc3c4a287ebba345a12f40fa98eb`**，`lock.json` 与 App `VERIFIED_LOCAL_DETECTOR_IDENTITY` 同值；权重/params 未变。Python 新增3条（仅紧邻前页、同/后页失效、`recognize` 实际传递并重建下游），CLI 新增1条（缓存命中不失效、新结果失效下游）；Python **65/65**、App JVM **885/885**、CLI **29/29**。

### 18.3 真实结果与无回归

- **同一持久 worker 的真实页序**：重建 `recognition-cli local-host` 后，一个持续运行的宿主进程按真实页序接收 `r160-lagrima` 的 `p000-s01…s04`，随后 `p001-s01…s04`（8次本机 HTTP 请求、未改 S1 manifest/裁图）。8/8 结果严格解析、结果 SHA 与响应/crop/manifest 绑定一致、stderr 为空；新源码身份与锁/响应相同。证据见 [有序宿主汇总](artifacts/after-slice13/ordered-host/summary.json)、[宿主 stderr](artifacts/after-slice13/logs/host-sequence.stderr) 与 [有序宿主日志](artifacts/after-slice13/logs/host-sequence.stdout)。
- **单页入口无回归**：同一新身份仍各用独立 `local-detect` 跑 p000 4、D-050 p002 1、r160 两页单页各4，共13/13 输出与第十二段**逐字节相同**；有序宿主的前页 p000 4/4 也与第十二段逐字节相同。没有前页的单跑 `r160-p001` 仍全部是 `key_signature_not_observed...` fallback，证明不会凭空的“翻页”猜继承。
- **跨页实际变化只在 p001 调号来源**：有序宿主 p001 4/4 都由 fallback 改 `key_signature_inherited_from_previous_detected_system`；`p001-s01` 继承 p000-s04 的 `{fifths:0,mode:null}`，`p001-s02…s04` 在同页继续继承。每个 p001 小节恰换一条 key warning；对应 `sem-key-fallback-001` 的 id/reason 改为 `sem-key-inherited-001`；事件、音高、时值、onset、声部、小节 attributes、tie/slur、bbox/confidence 全部逐项不变。真实样本调号数值恰为0，所以数值不变的是**来源**由默认变成已解析前页继承；没有把 fallback 当识别，也没有改任何音高/属性数值。拍号仍是 `p001-s01` derived 5/4、其余 fallback（前页 time 未解析为 None，不继承）；谱号都是本页 observed，因此本组真实样本没有额外的跨页拍号/谱号数值变化；机制用全 clef/key/time 的单测覆盖，不宣称这组样本已证明它们。
- **D-050 p002** 仍是单独第3页请求、该 worker 内无 p001/p000 上下文，继续显式 fallback；没有为了让它“通过”而伪造前页或猜全曲空调号。

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 本地检测器单测 | **65/65 OK**（新增3条：仅紧邻前页、同页/后页 carry 失效、实际 `recognize` 传递并重建） | [python-unittest.log](artifacts/after-slice13/logs/python-unittest.log) |
| App JVM / CLI 单测 | **App 885/885、CLI 29/29**（CLI 新增缓存上下文失效回归）；`:ios:app:compileKotlinIosSimulatorArm64` **BUILD SUCCESSFUL** | [gradle-app-cli.log](artifacts/after-slice13/logs/gradle-app-cli.log)、[iOS编译](artifacts/after-slice13/logs/ios-simulator-compile.log)、[validation-summary.json](artifacts/after-slice13/validation-summary.json) |
| 单页真实 p000 / D-050 / r160 | p000 4/4、D-050 1/1、r160 8/8；13/13 与第十二段逐字节相同 | [p000](artifacts/after-slice13/p000/)、[D-050](artifacts/after-slice13/d050/p002-s01.json)、[r160单页](artifacts/after-slice13/r160-p000/)、[r160单页p001](artifacts/after-slice13/r160-p001/) |
| 有序真实 local-host | 8/8系统、顺序 `p000-s01..s04→p001-s01..s04`、stderr空；p000 4/4逐字节同，p001 4/4仅key provenance变 | [有序宿主](artifacts/after-slice13/ordered-host/summary.json)、[有序p001](artifacts/after-slice13/ordered-host/r160-p001/)、[运行器](run_d053_cross_page_host.py) |
| 严格 LineResult 1.1 schema | **21/21 有效**（单页13 + 有序宿主8） | 独立审计 |
| 独立审计 | `expectations_pass=true`（**17/17**），`acceptance_claimed=false`；复核单页无回归、有序8份哈希、只改 p001 key provenance、无前页仍 fallback、锁身份/权重/params | [审计脚本](audit_d053_cross_page_slice.py)、[审计JSON](artifacts/after-slice13/audit-cross-page-slice.json) |

### 18.4 为什么仍不能关闭 D-053

`acceptance_claimed=false`。本轮只补齐**持久本机宿主、真实物理页序**下的跨页属性上下文与缓存失效；不再把跨页继承列为未做，但不等于 D-053 整条已修完：

- 其余记谱语义仍未完成：`p000-s02` m3 的 5/2 对继承2/4冲突仍未裁决；同音高 tie、跨小节/跨系统弧、多音弧、`p000-s04` 长弧、其余 tie/slur/tuplet 组合仍未投影；D-050 p002 在该单页运行中没有真实前页上下文，仍 fallback，未以伪造上下文补值。
- 固定独立真值逐字段评分、最终模拟器/iPad 真实入口未做；累计仍关闭23、公开队列50；D-053 仍唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B ≤10.0秒仍无同一最终包完整实测；本轮宿主8系统的墙钟耗时只是验收台记录，不是单页端到端 G-B 测量。

**下一轮仍只继续 D-053**：继续剩余弧线/连音语义与固定真值、最终入口；不能把有序宿主8/8或任意子集计数当成整谱准确率或验收通过。

## 19. 第十四段：孤立同音高双音曲线的 tie 窄门投影（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 的“孤立同音高双音曲线”缺口，没有开始 #06，也没有改 raw 检测器、模型、权重或阈值。**

### 19.1 根因与保守边界

- 第十一段的 `_project_slurs` 只把两音**音高不同**的孤立双音弧投影为 `slur(kind=legato)`；两音音高相同时显式留作未投影的 tie case。同音高弧不能沿用圆滑线语义，必须另证 tie 的时间连续性。
- 现在仍只接受**不相交的单条 raw `curve`**：含既有 12px 端点容差横向恰接两个相邻事件；同小节、同具体声部、非休止/非装饰、有写谱音高、两端之间无第三列、左右 onset 有序、两端无既有 tie/slur；两端 `(step, alter, octave)` 相同；两端 `type` 与 `duration` 都已知、时值为正有理数，且 `first.onset + first.duration == second.onset`。只有全部成立才写前音 `tie={start:true,stop:false}`、后音 `tie={start:false,stop:true}`，并在受影响小节加 `tie_endpoints_projected_from_isolated_raw_curve_geometry`。
- 不同音高仍走原 slur 分支，原 `slur_endpoints_projected_from_isolated_raw_curve_geometry` 不变；缺失时值/非连续时钟、重叠候选、第三列、跨声部或已有关系均保持不投影并留下可见 uncertainty，不猜 tie，也不改任何时值、音高、onset、raw 行或置信度。

### 19.2 实现（只扩窄门与透明标记）

- `semantic_producer.py` 将 `_project_slurs` 改为 `_project_curves`，一次扫描返回 slur 与 tie 各自受影响的小节；新增 `TIE_PROJECTED_WARNING`。同一段仍放在三连音/继承拍号冲突检查之后，不改变它们先前产生的 warning；未改契约、模型、权重、阈值或既有 slur 分支。
- 源码身份 `86d33594…f40fa98eb` → **`70cce251b7728612d71a6e4b662aba75f60fc1e6da5ed2bb8b4ad610f1a3c563`**，`lock.json` 与 App `VERIFIED_LOCAL_DETECTOR_IDENTITY` 同值；权重/params 哈希未变。Python **67/67**（新增孤立同音高两音→tie 正例；缺具体时值/非连续同一声部时钟反例），App JVM **885/885**、CLI **29/29**、iOS 模拟器目标编译通过。

### 19.3 真实结果与无回归

- 重建 `recognition-cli` 后，同一新身份重跑 13 个真实单页系统（`p000` 4、D-050 `p002-s01` 1、`r160` 两页各4）及一个持久 `local-host` 的真实有序 `r160` p0004→p0014 共8系统：4 次 `local-detect` 与有序宿主均退出/成功、stderr 为空；21/21 结果 JSON 与第十三段**逐字节相同**，结果 SHA 与 stdout/汇总一致，权重/params 未变。见 [after-slice14](artifacts/after-slice14/)、[有序宿主汇总](artifacts/after-slice14/ordered-host/summary.json)。
- 严格 LineResult 1.1 schema **21/21**；[独立审计](artifacts/after-slice14/audit-tie-slice.json) **19/19**、`acceptance_claimed=false`；Python 67/67、App JVM 885/885、CLI 29/29、iOS 模拟器目标编译通过，见 [validation-summary.json](artifacts/after-slice14/validation-summary.json)。
- **真实正例仍为 0**：当前 21 份真实输出中所有事件的 `tie` 仍为 `null`，这批真实裁图没有“孤立且同音高恰接两列”的 raw 弧证据；同音高 tie 正例只由合成单测覆盖，不冒充真实识别结果。`p000-s02` m3 的两条相互重叠 raw 候选仍整体不投影并保留 `sem-curve-ambiguous-001`，没有为了凑 tie 而挑其中一个。

### 19.4 为什么仍不能关闭 D-053

`acceptance_claimed=false`。本轮只补上**可证的孤立同音高双音弧**代码分支并证无真实回归；它不是整条 D-053 验收：

- 仍缺：`p000-s02` m3 的 5/2 对继承 2/4 冲突未裁决；跨小节/跨系统弧、多音弧、`p000-s04` 长弧、其余 tie/slur/tuplet 组合未投影；固定独立真值逐字段评分、最终模拟器/iPad 真实入口未做。
- 累计仍关闭 23、公开队列 50；D-053 仍是唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B ≤10.0 秒仍无同一最终包完整实测，未宣称达标。下一轮仍只继续 D-053，不把单测计数或 21 份字节相同当作准确率/验收通过。

## 20. 第十五段：双符尾16分音符与 p000-s02 第三小节冲突消解（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 的 `p000-s02` m3 时值/拍号冲突，没有开始 #06；不改 raw、模型、权重、阈值、拍号或契约。**

### 20.1 独立原谱复核：不是不规则小节，是上一段把双符尾误当单符尾

- 从原 PDF 第1页以 PDFKit 重渲染 4× 全页（2380×3368），再与 S1 真实原裁图 `p000-s02`（4885×474，SHA-256 `19574e28…0d473`）及 raw 原件互证：m3 的两个独立符干音 `n025`（A5，normalized x≈1766）与 `n030`（A5，x≈2052）**各有两条符尾**，是 **16th（1/4 个四分音符）**，不是第八音符。m1/m2 的四个同类独立音才是一条符尾的 eighth。高分原图像素见 [m1单符尾](artifacts/after-slice15/raw-evidence/m1-single-flag-highres-crop.png)、[m2单符尾](artifacts/after-slice15/raw-evidence/m2-single-flag-highres-crop.png)、[m3第一枚双符尾](artifacts/after-slice15/raw-evidence/m3-first-double-flag-highres-crop.png)、[m3第二枚双符尾](artifacts/after-slice15/raw-evidence/m3-second-double-flag-highres-crop.png)；原始 raw 与归一化图在 [after-slice15/raw-evidence](artifacts/after-slice15/raw-evidence/)。
- 第五段的 `_flag_only_eighth_note_ids` 只看“恰好一条 raw `flag` 框”，把 raw 已经合并框住的两条符尾当成一条，所以把 m3 的 `n025/n030` 从 raw 的 `note_32nd` 误改为 `eighth/1/2`，才留下“5/2 对继承 2/4 不合”的假冲突。这是**本条上一段投影的过宽修正**，不是新增独立缺陷；本轮纠正的是同一 D-053 的根因，没有改动 raw 检测结果或期望值。
- raw 几何现在也能区分：同份 `p000-s02.raw-adaptive.json` 共 6 条高置信 `flag`，前四条附着 `note_eighth`，其 `flag框高/note头框高` 为 **1.9573、2.0881、2.1000、2.1656**；m3 两条附着 `note_32nd` 的是 **2.8854、2.9684**。新规则只接受单条挂接、无 beam 的 raw `note_32nd/64th`，在窄带 `1.5–2.3` 才投影为 `eighth`，在 `2.7–3.3` 才投影为 `16th`；落在两带之间或形状不在带内时不猜、保持 raw，原置信门槛/唯一挂接/grace 排除等守卫不变。
- 独立公开资料交叉核对：用户上传的 [吉他社《彝族舞曲》Guitar Pro 谱页](https://www.jitashe.org/tab/5904/) 的公开渲染 JSON 第6小节（对应本系统 m3）拍号字段为2（默认4，沿用前小节），小节从 tick 9600 到 11520、四分音符960 tick；14 个音共 **1920 display tick = 2 个四分音符**，其中两个孤立带符尾音分别从 tick480、1200 开始、各240 tick = **1/4 个四分音符的16分音符**。摘要与来源哈希见 [independent-tab-evidence.json](artifacts/after-slice15/independent-tab-evidence.json)。**它只是第三方公开用户上传谱，不是官方权威版；本轮结论依据是原 PDF 的高分双符尾像素和 raw 几何，第三方谱仅作独立互证，绝不拿来充当验收真值。**

### 20.2 实现与验证

- `semantic_producer.py`：`_flag_only_eighth_note_ids` 改为 `_flag_only_note_types`，`_single_flag_attaches` 改为 `_flag_attaches`；对唯一挂接且无 beam 的 raw 短音，按 `flag_box` 与同份 raw 音符头盒的高比值判定一钩/两钩。新增 `DURATION_FLAG_SIXTEENTH_WARNING = short_note_duration_reconciled_from_isolated_double_flag_raw_evidence`；`eighth` 的旧 warning 仅保留给真正单符尾的短音。仅 `type/duration/onset/warnings/uncertainties` 可变化；未改音高、bbox、confidence、voice、tie/slur、拍号/调号/谱号、raw、模型、权重、阈值或契约。
- 源码身份 `70cce251b7728612d71a6e4b662aba75f60fc1e6da5ed2bb8b4ad610f1a3c563` → **`2352125ecd8f0c95232dcf1f34fdb4bf4f8de4987045864f678bc88df2411a05`**；`lock.json` 与 App `VERIFIED_LOCAL_DETECTOR_IDENTITY` 同值，权重/params 哈希未变。Python **68/68**（新增 `test_isolated_double_flag_reconciles_short_note_to_sixteenth`，旧单符尾用例改为真实比值并保留；并补未决带不改），App JVM **886/886**（新增真实 `p000-s02` LineResult→Score 双符尾16分/三小节全合2/4回归）、CLI **29/29**、iOS 模拟器目标编译 **BUILD SUCCESSFUL**；`acceptance_claimed=false`。

### 20.3 真实结果与无回归

- `p000-s02` 事件仍 **34**，ID 集合与顺序不变；**仅 m3 的 11 个事件**变化，共13个字段：`n025`、`n030` 由 `eighth/1/2` 改 `16th/1/4`，另有9个事件的 onset 按真实16分网格前移（n026–n034，其中 n030 同时改 type/duration）。`n025` onset仍 `1/2`，`n030` `3/2→5/4`；例如 `n026 1→3/4`、`n034 19/8→15/8`，修正后 m3 事件 onset 依次为 `0,1/8,1/4,3/8,1/2,3/4,7/8,1,9/8,5/4,3/2,13/8,7/4,15/8`，逐项连续收于 **2**。音高、bbox、confidence、voice、tie/slur、m1/m2 的所有字段不变。
- `p000-s02` 三小节时值合计 **`[2, 2, 5/2]` → `[2, 2, 2]`**，在继承 2/4 下三小节全部合拍；m3 不再有 `inherited_meter_conflicts_with_complete_detected_measure_duration` warning，也不再生成 `sem-measure-duration-conflict-003` uncertainty（总不确定性 4→3，只剩 time/key 继承及 `sem-curve-ambiguous-001`）；m3 的旧单符尾警告也移除，换为双符尾16分警告。**5/2 对 2/4 的假冲突现已消解**，但弧线重叠、调号/拍号仍如实保留其各自来源，不冒充整条验收。
- **无回归**：同一最终身份 4 次真实 `local-detect` 共13/13系统与一个持久 `local-host` 有序 r160 p0004→p0014 共8/8系统均退出0/成功、stderr空，结果 SHA 与 stdout/汇总一致、身份/权重/params绑定通过。21份真实输出中 **20/21 与第十四段逐字节相同**（单页其余12 + 有序宿主8；有序宿主 summary 仅因身份/耗时正常更新），唯一变化是 `p000-s02`；严格 LineResult 1.1 schema **21/21**，[独立审计](artifacts/after-slice15/audit-double-flag-slice.json) **27/27**、`acceptance_claimed=false`。详见 [after-slice15](artifacts/after-slice15/)、[验证汇总](artifacts/after-slice15/validation-summary.json)、[Python 日志](artifacts/after-slice15/logs/python-unittest.log)。

### 20.4 为什么仍不能关闭 D-053

`acceptance_claimed=false`。本轮只消解真实样本中的一个时值/拍号假冲突并纠正双符尾投影；D-053 仍是“完整记谱字段、可核对真值与最终入口”的整条 P0，不能因 m3 合拍或21份无意外回归而关闭：

- 尚未完成：同音高/跨小节/跨系统弧（tie/slur）、多音弧、`p000-s04` 的长弧、其余 tie/slur/tuplet 组合；`p000-s02` m3 的两条重叠 raw curve 仍整体留 `sem-curve-ambiguous-001`，没有为了凑关系而挑一个；单页没有真实前页时的调号/拍号仍透明 fallback，不冒充已识别。
- 仍未用固定独立真值对时值/小节归属/声部/连音等逐字段评分；最终模拟器/iPad 真实入口验收未做。累计仍关闭 **23**、公开队列 **50**；D-053 是唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。

**下一轮仍只继续 D-053**：先核对 `p000-s02` m3 两条重叠 raw curve（对应可见弧 n023→n024）的重复/归属，保持不擅挑；随后跨小节/跨系统弧、多音弧、s04长弧与其余 tie/slur/tuplet、固定独立真值逐字段评分和最终入口。不开始 #06。

## 21. 第十六段：以唯一可见连通弧解决 p000-s02 m3 重叠 raw curve（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 中 `p000-s02` m3 的两条重叠 raw curve；没有开始 #06，也没有改 raw 检测器、模型、权重、阈值或契约。**

### 21.1 原谱与像素互证：只有一条印刷全弧，另一条只是左侧片段

- 从真实原裁图 `p000-s02`（4885×474，SHA-256 `19574e28…0d473`）取原分辨率区域 `[3078,10,3694,229]`（616×219）：[无标注高分图](artifacts/after-slice16/raw-evidence/p000-s02-m3-overlap-source-fullres.png) 与 [raw 框标注](artifacts/after-slice16/raw-evidence/p000-s02-m3-overlap-source-annotated.png) 中，m3 可见的印刷弧只有一条，位于第3音 `n023`（D6）上方至第4音 `n024`（C6）上方；`n022→n023` 上方没有第二条弧。原裁图、归一化图、raw 与全部像素统计见 [curve-overlap-pixel-evidence.json](artifacts/after-slice16/raw-evidence/curve-overlap-pixel-evidence.json)。
- 同份 raw 在 m3 区域只有两条 `curve`：索引 **57**，conf `.292`，xyxy `[1650.3,49.7,1708.4,67.2]`，横向（含12px端点容差）恰接 `n023→n024`；索引 **59**，conf `.130`，xyxy `[1607.6,45.2,1670.2,60.5]`，横向会接 `n022→n023`。**raw59 若被当作独立弧，会把同音高且时值连续的 `n022/n023` 误写成 tie；但原谱在该处没有印刷弧，它只是与 raw57 重叠的左侧片段/重复框。**
- 独立按归一化图复核（2380×231，灰度 `<180`，在两条 raw 框并集 ROI `[1607,45,1709,68]` 内先屏蔽所有非 curve raw 框）：剩余墨迹恰有 **1 个8连通分量**，为 **122 px**、包围盒 `[1658,50,1694,57]`（37×8）的紧凑横向弧。只有 **raw57 完整包含**该连通弧；raw59 只覆盖它左侧的一小段且远未覆盖全弧。因此本轮不是按置信度选一条，也不是猜端点，而是由原图可见墨迹的唯一完整归属确定 raw57。

### 21.2 实现（只在重叠簇中增加唯一的像素归属证据）

- `semantic_producer.py` 新增 `_unique_curve_owner_from_pixels`：仅当同一重叠簇有多条 raw curve、归一化图可读且宽度为 2380、高度与本次检测一致时，才使用像素证据；只对簇并集 ROI 内、屏蔽所有非 curve raw 框之后的剩余墨迹做8连通分量分析。只有**恰好一个**满足 `像素数≥24、宽≥12、高≥2、宽≥2×高` 的连通弧，且簇内**恰好一条** raw curve 框完整包含它的包围盒时才选中该框；多弧、无弧、零/多个完整包含者、无图或尺寸不符全部返回 `None`，继续原“整簇不猜”与 `sem-curve-ambiguous-*` 留证。
- `_project_curves` 增加可选 `image_path` 与第三个返回集合（记录像素解决了重叠簇的小节）；被选中的 raw57 仍走原有的端点、同小节/声部、相邻列与音高关系校验，不同音高只写 slur、同音高才在连续时值校验后写 tie。新 warning 为 `overlapping_raw_curve_candidates_resolved_from_unique_connected_arc_pixels`，只加在发生像素归属的小节。`project_semantics` 接收 `image_path`，`enrich_from_detector_files` 传入本次正常的归一化系统图。没有改 raw 行、置信度、阈值、音高、时值、拍号/调号、模型或契约。
- 源码身份 `2352125e…411a05` → **`28d1cc914c721f6314c329c893f0f18335ee5754f2b35144623c578c40faac50`**；`lock.json` 与 App `VERIFIED_LOCAL_DETECTOR_IDENTITY` 同值，权重/params 哈希未变。Python **68/68 → 69/69**（新增一个像素归属测试：唯一完整弧正例、两个框都完整包含/两条残余弧/缺图三类反例）；App JVM **886/886 → 887/887**（新增真实 `p000-s02` 的7条LEGATO/14端点进入 Score 的回归）；CLI **29/29**；iOS 模拟器目标编译 **BUILD SUCCESSFUL**。

### 21.3 真实结果与无回归

- `p000-s02` 仍 **34** 事件、ID 与顺序不变；相对第十五段**仅有4条路径变化**：`m3` 的 `n023.slur` 写为 `{start:true,stop:false,kind:"legato"}`、`n024.slur` 写为 `{start:false,stop:true,kind:"legato"}`，m3 warnings 追加上述像素归属 warning，uncertainties 移除 `sem-curve-ambiguous-001`。原有6条圆滑线及其12端点不变，现有 **7条LEGATO/14端点**；`n023/n024` 的 tie 仍 `null`，其它事件/小节/音高/时值/onset/声部/属性/bbox/confidence 全不变。
- `p000-s02` 的 uncertainties **3→2**，只剩 `sem-time-inherited-001` 与 `sem-key-inherited-001`；继承2/4与空调号0的来源保持同样，没有为了合拍改拍号，也没有把未投影的真实tie强写出来。raw 原件与归一化图逐字节未改；高分裁图绑定原 crop SHA 与像素证据。
- 同一最终身份重跑4次真实 `local-detect`（p000 4、D-050 1、r160 p000 4、r160 p001 4）共 **13/13** 系统，以及一个持久 `local-host` 按真实页序 r160 p0004→p0014 共 **8/8** 系统：全部退出/成功、stderr空，结果 SHA 与 stdout/汇总一致，身份/权重/params 绑定通过。21份真实输出中 **20/21 与第十五段逐字节相同**，唯一变化是 `p000-s02`。
- 严格 LineResult 1.1 schema **21/21**；[独立审计](artifacts/after-slice16/audit-overlap-curve-slice.json) **28/28**、含独立 stdlib PNG 解码重算的 8连通弧与唯一 owner、精确 diff、其余20份未变、测试/锁定/构建证据，`acceptance_claimed=false`。见 [after-slice16](artifacts/after-slice16/)、[验证汇总](artifacts/after-slice16/validation-summary.json)。

### 21.4 为什么仍不能关闭 D-053

`acceptance_claimed=false`。本轮只解决了 `p000-s02` m3 这一簇重叠 raw curve 的可见归属并补上真实 `n023→n024` 圆滑线，不等于完整记谱语义或整条 D-053 验收：

- 仍未完成：跨小节/跨系统弧（tie/slur）、多音弧、`p000-s04` 的长弧、其余 tie/slur/tuplet 组合；真实21份输出仍没有同音高 tie 的孤立正例（tie 规则仅合成单测覆盖）；单页没有真实前页时的部分调号/拍号仍透明 fallback；`s02` 之外的横向重叠情形只有本次这一类规则，不能外推为所有弧都解决。
- 仍未用固定独立真值对时值/小节归属/声部/连音等逐字段评分；最终模拟器/iPad 真实入口验收未做。累计仍关闭 **23**、公开队列 **50**；D-053 仍是唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。

**下一轮仍只继续 D-053**：沿真实样本的跨小节/跨系统弧、多音弧、`s04` 长弧与其余 tie/slur/tuplet 逐项取得独立证据并保守投影；继续保留无证据时的显式未决，随后做固定独立真值逐字段评分与最终模拟器/iPad入口。不开始 #06。

## 22. 第十七段：曲线端点须同谱带，跨页开口弧只留证不硬投影（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 中曲线端点的几何判定与 `p000-s04` 长弧的未决证据；没有开始 #06，也没有改 raw 检测器、模型、权重、阈值、拍号或契约。**

### 22.1 根因与独立原图/双页复核

- 旧 `_project_curves` 只在**横向**用 12px 容差找交点，不看曲线与音符是否在同一谱带。`p000-s04` m3 的唯一 raw curve（索引91，conf `.389`，xyxy `[1695.4,134.8,2428.3,157.4]`）是低音区 A3 的弧，却从 17 个高音 A5 的音头下方穿过；旧输出因此说“horizontally admits 17 events”。归一化图 2380×216 上，这 17 个事件的 y 区间分为低音 `n046` 的 124.6–141.8 和高音 A5 的约 21.5–38.1，高音离弧顶有约 96.7px，绝不可能都是端点。
- 独立复算：横向容差内确有 **17** 个事件；再要求与曲线共享印刷纵向带（±8px；真实 D-050 端点距曲线最近 5.6px）后，**只剩 `n046`**。它是 `A3 half`、`voice=2`、onset `0`、duration `2`，在完整 m3 的逐声部时钟中恰收于该小节末尾 `2`；曲线右端 `2428.3` 已越过小节右边框 `2400.3` 和裁图宽度 `2380`，是**离开本系统的右边界开口弧**。几何与节奏事实见 [独立审计](artifacts/after-slice17/audit-vertical-curve-slice.json) 与 [raw-adaptive](artifacts/after-slice17/raw-evidence/p000-s04.raw-adaptive.json)、[归一化图](artifacts/after-slice17/raw-evidence/p000-s04.normalized.png)。
- 同一首曲的下一页真实 `p001-s01`（同源 manifest file_hash，真实裁图 4885×551）在左端有另一条 raw curve（`[103.2,128.7,170.6,138.8]`）；对当前真实结果独立复算，横向/纵向都只接一个事件 `n001`（`A3 half`，onset `0`）。它与上一页 `n046` 同音名/八度/时值，构成可见的跨页 A3 延音候选；但本段只据此把**开口弧端点**说清，不把单页里缺另一端的弧硬写成 tie/slur，避免产生无终点的 `TIE_UNTERMINATED` 或猜测型连音。
- 真实 `p001-s01` 单独输入（没有前页）仍没有前页上下文，调号/拍号照旧走显式 fallback；本段不伪造跨页关系。若以后把两端放在同一完整 Score 中，仍须逐项校验同音高、声部、边界时值和真实入口的整本装配。

### 22.2 实现（只收窄端点证据，不写关系字段）

- `semantic_producer.py` 新增 `_CURVE_ENDPOINT_Y_TOLERANCE = 8.0`、`_curve_vertically_admits_event` 与 `_complete_measure_end`。`_project_curves` 先从横向候选中再筛纵向同谱带候选：高音区音头不再被低音区长弧误计为端点；只有纵向命中仍恰好 2 个时才进入原 slur/tie 校验，原规则、置信度、音高、时值、voice、onset、bbox 全不变。
- 当纵向只剩 **1 个** 合法音符端点且满足边界条件时，不改写任何 `tie/slur` 字段，只把原 `sem-curve-unresolved-*` 的 `event_id` 指向该端点、`measure` 指向所在小节并把 reason 写清：
  - **右边界开口**（最后小节、完整小节时钟收于该音、曲线右端越过最后小节右框）：`p000-s04` 的 `sem-curve-unresolved-001` 现在 `measure=3,event_id=n046`，说明它垂直接 `n046`、音收小节末、离开右边界、续音在裁图外，**仍不写成 tie/slur**；
  - **左边界开口**（首小节、onset 0、曲线从左进入且只接该音）：`p001-s01` 单独跑时 `sem-curve-unresolved-001` 指向 `n001`，说明前音/关系在裁图外，**仍不写成 tie/slur**。
- 其余多命中/零命中的 reason 也改为“vertically proximate events”，避免继续用错误的横向 17 事件说法。源码身份 `28d1cc91…faac50` → **`6a0852c29bcf2c58d4336a3f25ee87542d54fee1becb2ef87419b7d0abf817b8`**；`lock.json` 与 App `VERIFIED_LOCAL_DETECTOR_IDENTITY` 同值，权重/params 未变。Python **69/69 → 70/70**（新增：低音弧横穿高音区时只保留纵向端点；左右开口弧留证且不写关系；原一命中反例仍过）；App JVM **887/887**、CLI **29/29**、iOS 模拟器目标编译 **BUILD SUCCESSFUL**。

### 22.3 真实结果与无回归

- 同一新身份重跑4次真实 `local-detect`（p000 4、D-050 1、r160 p000 4、r160 p001 4）共 **13/13** 系统，以及一个持久 `local-host` 按真实页序 r160 p0004→p0014 共 **8/8** 系统：均退出/成功、stderr 空，结果 SHA 与 stdout/汇总一致，身份/权重/params 绑定通过。
- **21份真实输出中 20/21 与第十六段逐字节相同**，唯一变化是 `p000/p000-s04.json`，且只有2条路径：`uncertainties[0].event_id`（`null→"n046"`）和 `uncertainties[0].reason`；其余小节、61个事件（含所有音高/时值/onset/voice/bbox/confidence）、`tie=null/slur=null`、原 `measure=3/bbox/kind` 及另两条继承 uncertainty **逐项不变**。`p000-s04` 的 raw 原件与归一化图均与第十一段快照逐字节相同。
- 另取同一真实 `p001-s01` 单页输入在改码前后各跑一次：只有 `uncertainties[9].event_id(null→n001)` 与 reason 变化，全部事件/小节/属性不变，`tie/slur` 仍全 `null`。它是补充真实探针，不冒充固定真值，也不把 21 份回归数改成22。
- 严格 LineResult 1.1 schema **21/21**；[独立审计](artifacts/after-slice17/audit-vertical-curve-slice.json) **27/27**，独立复算横向17→纵向1、低音 A3 小节末、p001 入左曲线、精确 diff、20份未变、身份/锁定/构建全过，`acceptance_claimed=false`。见 [after-slice17](artifacts/after-slice17/)、[验证汇总](artifacts/after-slice17/validation-summary.json)、[Python 日志](artifacts/after-slice17/logs/python-unittest.log)。

### 22.4 为什么仍不能关闭 D-053

`acceptance_claimed=false`。本段纠正了一个会误导端点的横向误计并把跨页 A3 的两端证据独立锁定，但**没有新增真实 tie/slur**：

- `p000-s04` 的右边界 A3 开口弧与 `p001-s01` 左边界 A3 入弧仍各是单页内证据；同一最终 Score 内如何把跨系统/跨页 start/stop 成对装配、既不产生悬挂校验错也不猜类型，尚未完成。跨小节/跨系统弧、多音弧、其余 tie/slur/tuplet 组合仍未投影；真实21份输出 tie 仍全 null，真实同音高 tie 正例仍0（仅合成单测）。
- 固定独立真值逐字段评分、最终模拟器/iPad 真实入口未做；单页没有前页时调号/拍号仍透明 fallback。累计仍关闭 **23**、公开队列 **50**；D-053 仍是唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。

**下一轮仍只继续 D-053**：先为跨系统/跨页弧设计成对、可回滚的装配路径（或先取另一个真实可证弧字段，不再把单侧弧硬写成关系）；随后其它 tie/slur/tuplet、固定独立真值逐字段评分与最终模拟器/iPad入口。不开始 #06。

## 23. 第十八段：跨页开口弧成对装配（应用层）与真实页面缺口（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 中应用层的跨页开口弧成对装配，并复核真实输入是否真能走通；没有开始 #06，也没有改 Python 语义生产者、raw、模型、权重、阈值或冻结契约。**

### 23.1 实现：只在相邻页唯一反向证据、同音高同声部且时钟闭合时补成对 tie

- 新增 `ios/app/src/commonMain/kotlin/com/guitarscore/app/OmrCrossPageTies.kt`。`OmrCrossPageTieResolver.collectCandidates` 只从既有 `sem-curve-unresolved-*` 中**明确写明 open-ended** 的 uncertainty 提取方向与端点，并要求 `missing_evidence`、`measure` 与该系统首/末小节号一致、端点事件是该小节中的有音高、非休止、非装饰音且有具体 voice。`BoundaryCurveHint` 使用适配后 Score 的页内 `note_id`；原 LineResult 的 `n001` 在各系统会重名，**不直接作为跨系统身份**，也保留检测器原始 voice token 供跨页比较。
- `OmrCrossPageTieResolver.resolve(pages, hintsByPage)` 仅在**物理相邻两页**各有**唯一** outgoing / incoming 开口提示时考虑配对；两端必须同 `step/alter/octave/pitch_midi`、同检测器 voice、无既有 tie/slur；左端须 `onset+duration == 该末小节 duration_ticks` 且 `duration>0`，右端须 `onset==0,duration>0`。全部通过才在左事件写 `tie.start=true`、右事件写 `tie.stop=true`，同一组号 `xpage-tie-{左页+1}-{右页+1}`；任何一项不满足都原样返回，不单边写关系、不修改音高、时值、onset、声部、bbox、score_id 或其它关系。
- `NewRecognitionAdapter` 在构造校对页时把候选映射到真实解析后的 Score note_id，并挂在 `RecognitionProofreadingPage.boundaryCurveHints`；它只是 App 内部证据，不改冻结 `OmrPageResult/LineResult`。`App.finalizeBookIfComplete` 在同一队列完成的页结果里收集这些提示（含当前页）；`rebuildRecognitionBookInLibrary` 通过 resolver 后**先把已成对的页缓存写回**再合并整本，之后冷启动重建即使没有内存提示也保留同一对关系。`OmrBookMerger` 只对 `xpage-tie-` 组号不加页前缀，普通同页 tie 组仍按原逻辑加页前缀。

### 23.2 验证：合成端到端闭环通过，真实右页被上游既有缺口阻断

- 新增 `OmrCrossPageTiesTest`（2 条）：①相邻两页唯一反向提示、同 A3/同 voice、左音收满小节、右音 onset 0 → 恰好一条 tie start/stop，组号一致，`ScoreSemantics.validate` 无 tie error；写回页缓存后不带 hints 再重建、再经 MusicXML 写读，tie 仍在。②不同音高、不同 voice、多个 outgoing/incoming、左端不是小节末，均保持原 Score 不写关系。
- 新增真实探针 `NewRecognitionRealInputTest.realAdjacentBoundaryCurvesExposeExactlyOneA3HintInEachDirection`：真实 `p000-s04` 经适配层接受，得到**唯一 outgoing 提示**（源 n046、voice 2）；真实同源下一页 `p001-s01` 的语义输出能由候选提取器得到**唯一 incoming 提示**（源 n001、voice 2）。两者音高/时值一致，说明 §22 的证据已接到应用层入口。
- **真实整本仍没有取得跨页 tie 正例**：真实 `p001-s01` 整页经 `NewRecognitionAdapter` 仍按原 fail-closed 拒绝；独立清点 **45/64 个事件缺必要字段**（44 个缺 onset，其中 1 个还同时缺 duration/type/对应 voice；n019 完全是 voice unassigned/onset null/duration null/type null）。阻断发生在跨页配对之前，本轮**没有绕过适配器、没有给右页补造字段、没有把合成两页测试当真实整本验收**。这是 D-053 已登记的“完整记谱字段缺失”上游缺口，不是新增独立缺陷。
- 因未改 Python/CLI/模型/权重/阈值，上一段同一最终身份的 21 份真实 LineResult 逐字节不变（因此也不声称重新跑了 21 份识别）；本轮只改 App 层。App JVM **890/890**（新增 3 条，0 失败/错误/跳过）、Python **70/70 OK**、`:ios:app:compileKotlinIosSimulatorArm64` **BUILD SUCCESSFUL**；[独立审计](artifacts/after-slice18/audit-cross-page-tie-slice.json) **11/11**、`acceptance_claimed=false`。源码文件哈希、日志、测试 XML 见 [after-slice18](artifacts/after-slice18/) 与 [验证汇总](artifacts/after-slice18/validation-summary.json)。

### 23.3 为什么仍不能关闭 D-053

`acceptance_claimed=false`。本轮补的是“跨页证据成对写入整本 tie”的可测试路径，不是完整记谱语义或真实跨页 tie 已验收：

- 真实 `p001-s01` 仍有 45/64 事件缺字段被适配层拒绝，因此真实 p000→p001 尚未产出同一最终 Score；真实 tie 正例仍为 0（现有 start/stop 只来自合成两页测试）。
- 仍未完成：跨小节/跨系统弧、多音弧、其余 tie/slur/tuplet 组合、固定独立真值逐字段评分、最终模拟器/iPad 真实入口。单页没有前页时调号/拍号仍透明 fallback；`p000-s01..s04` 之外的密度、多声部与弧线情况没有全量验证。
- 累计仍关闭 **23**、公开队列 **50**；D-053 仍是唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。

**下一轮仍只继续 D-053**：先查清并补齐真实 `p001-s01` m3 大量 onset 缺失及 n019 等未分类事件的上游原因（保持不合成、不绕适配器），让真实同源相邻页能产出 Score 后再走同一跨页配对与整本重建；随后其余 tie/slur/tuplet、固定独立真值逐字段评分与最终入口。不开始 #06。

## 24. 第十九段：真实 p001-s01 补齐记谱字段并通过应用层 Score 与跨页 A3 配对（2026-12-23，仍 running，未验收）

**本轮只推进 D-053 中真实 `p001-s01` 的缺字段阻断及由此暴露的装饰音写谱问题；没有开始 #06，没有改 raw、模型、权重、阈值或冻结契约。**

### 24.1 根因：末小节框缺失被并进 m3；m3 开头又把升号误收成音高

- 旧 `p001-s01` 是 3 小节 / 64 事件，但原图实际有 4 个印刷小节。raw 只有 3 个 `measure` 框：`[27.5,58.9,359.3,120.8]`、`[361.9,59.2,954.7,118.9]`、`[961.8,59.8,1663.7,118.1]`；在最后一个 raw 框右缘之后还恰有两条独立 raw 小节线中心 **1672.85**（单线 `[1669.4,60.3,1676.3,118.7]`）和 **2365.1**（单线 `[2361.2,59.8,2369.0,117.7]`），两线之间就是被漏框的末小节。旧投影只按最近框把末小节 24 个事件并入 m3，因此旧 m3 实际混合两个小节，成了 45 事件且大量 onset 为 null。
- 旧事件的 `n019`（D4、confidence 0.0）是预测候选索引 **18**：`source=morph`、`det_conf=null`、`flags=["low_conf","morph_only"]`、bbox `[1008.0,115.0,1024.0,134.0]`。同份 raw **没有**任何覆盖它的 note 行（与其 bbox 的最大 raw-note IoU 为 0），而 raw 恰有一条高置信 `accid_sharp` `[1008.9,107.8,1023.5,140.0]`（conf **0.984**）完整包住它：IoU **0.558464**、覆盖候选框 **91.25%**。高分辨率标注图 [p001-s01-m3-annotated.png](artifacts/after-slice19/raw-evidence/p001-s01-m3-annotated.png) 显示该框落在印刷升号上，不是音符。它是上一段已知的未分类事件 n019 的上游原因；旧逻辑因它没有 raw 行/声部/时值而把整个 m3 的声部时钟一并阻断。

### 24.2 实现：只凭两条小节线补末框，只删被唯一 accidental 解释的 morph 影子

- `semantic_producer.py::_recover_trailing_measure_box`：只有已有 raw `measure` 框时才尝试，且必须同时满足：末框右缘之后、距其 `≤20 px` 处是全部剩余 raw 小节线中的第一条；后面**恰有两条**小节线；两线间距 `≥24 px`；右线不越过图宽 +4 px。通过才补一个几何框 `[左线中心, 末框上缘, 右线中心, 末框下缘]`，本轮真实值为 `[1672.85,59.8,2365.1,118.1]`；只给补出的最后小节加 warning `missing_trailing_measure_frame_recovered_from_two_raw_barlines`。单线、三条、相距过远或没有 raw 框全部保持旧行为；没有改 raw 行。
- `semantic_producer.py::_unmatched_morph_accidental_glyph`：只处理既没有 raw note 行匹配、又显式 `source=morph` 且 `flags` 含 `morph_only` 的最终音高候选；要求其为有限正面积框、不与任何 raw note 行 IoU `≥0.25`，且**恰有一条** confidence `≥0.50` 的 raw `accid*` 与它 IoU `≥0.5`、覆盖其面积 `≥80%`。满足才不把该影子写为音符，删去与之绑定的旧 review uncertainty `u019`，改记透明 `sem-dropped-morph-accidental-001`（event_id=n019、measure=3、保留 bbox、kind=ambiguous）。真实 raw accidental 仍保留、仍由 observation producer 写为 sharp 观测；普通缺 raw 行的音高候选继续走原有 fail-closed，绝不借本条补时值或声部。
- 新的真实字段让应用层第一次走到带装饰音的 `p001-s01`。`NewRecognitionAdapter` 原先把 `<grace/>` 当成普通时值音符参与 chord 桶/声部时钟，导致 `n020` 的装饰音把游标推进后，正常和弦 `n023` 被判为同声部重叠并抛异常。现按 `onset → 装饰音优先 → id` 排列；装饰音在 `<forward>` 之后先写 `<grace/>`，不开启 chord 桶、不推进声部游标；`<forward>` 仍先推进到其印刷 onset，使解析器把 0 tick 的 grace 与随后的主音放在同一 onset。正常和弦逻辑不变。
- 源码身份 `6a0852c2…f817b8` → **`e85723ba933c34399eba7d517fd5da9c27a6bf870fdefde67ce52e9a38140b9b`**，`lock.json` 与 App `VERIFIED_LOCAL_DETECTOR_IDENTITY` 同值；权重/params 哈希未变。Python **70→72**（新增末小节框恢复正反例、morph 升号影子正反例）、App JVM **890→891**（新增真实 p001-s01 适配/Score/A3 跨页配对回归）、CLI **29/29**、iOS 模拟器目标编译 **BUILD SUCCESSFUL**。证据见 [after-slice19](artifacts/after-slice19/) 与 [raw evidence](artifacts/after-slice19/raw-evidence/)。

### 24.3 真实结果、应用层 Score 与无回归

- `p001-s01` 由旧 **3 小节 / 64 事件 / 12 uncertainties** 变为 **4 小节 / 63 事件（62 音符 + 1 休止）/ 11 uncertainties**。旧 64 个 ID 中仅移除误报影子 `n019`，无新增 ID；m1/m2 的小节归属与事件逐字段完全不变；其余 **44 个**存活旧 m3 事件**只有 `onset` 一个字段变化**（全部由 null 变为具体有理数）。m3 现 **20** 事件，m4 现 **24** 事件，合并恰为旧 m3 去掉 n019 的 44 个 ID。
- 全部 **63/63** 事件现有非空 `type/duration/onset` 和具体 voice（无 unspecified/unassigned）；62 个音符都有 step/octave。5 个装饰音（m2 的 n002；m3 的 n020、n025、n030、n035）保留原时值类型且不占时钟；非装饰音墙钟在 m3 收于 **2 个四分音符**、m4 收于 **3 个四分音符**。m1/m2/m3/m4 实际时值总量为 `[2, 2, 2, 3]`，并非旧混合 m3 的 5；线默认 4/4 仍未作为已识别拍号，保留 time/key fallback。
- 真实 `p001-s01` 经 `NewRecognitionAdapter` **首次接受**：得到 **4 个 Score 小节、62 个 recognized notes**（含 5 个 grace，解析后 duration_tick=0）、1 个 rest；m3 `duration_tick=960`、m4 `duration_tick=1440`。`p000-s04` 的既有唯一 outgoing A3 提示与本次真实 p001 的唯一 incoming A3 提示在 `OmrCrossPageTieResolver` 中成对，写入同一 `xpage-tie-1-2` 组（左 start/右 stop）。**这只是在真实两页各自适配出的 Score 上调用 resolver 的正例，不等于最终模拟器/iPad 整本入口已验收；单页 LineResult 的 tie/slur 仍全 null，未在语义输出里伪造跨页关系。**
- 真实 `local-detect` 5 次共 **14/14 系统**（p000 4、D-050 1、r160 两页各4、p001-s01 1）与一个持久 `local-host` 按页序 r160 p0004→p0014 共 **8/8 系统**：退出/成功、stderr 空、结果 SHA 与 stdout/汇总一致、身份/权重/params 绑定通过。此前跟踪的 **21/21** 真实输出与第十八段**逐字节相同**，唯一变化是新增真实样本 `p001-s01`。严格 LineResult 1.1 schema **22/22**；[独立审计 33/33](artifacts/after-slice19/audit-p001-fields-slice.json)、`acceptance_claimed=false`。完整日志、产物与 [验证汇总](artifacts/after-slice19/validation-summary.json) 见 after-slice19。

### 24.4 为什么仍不能关闭 D-053

`acceptance_claimed=false`。本轮解开了一个真实 p001 页的完整字段阻断并接到应用层 Score/跨页 A3 配对，但 D-053 仍是“完整记谱字段、逐字段核对真值与最终入口”的 P0：

- 尚未用固定独立真值对时值、小节归属、声部、连音等逐字段评分；以上只是与旧结果/raw/原图的差分和结构证据，不是准确率。
- 跨小节/跨系统弧、多音弧、其余 tie/slur/tuplet 组合仍未完成；真实 p000→p001 尚未经最终 App 持久化整本入口端到端验收，当前真实配对证明停在两页独立适配后调用 resolver。
- 最终模拟器/iPad 真实入口未做；单页缺前页时调号/拍号仍透明 fallback。累计仍关闭 **23**、公开队列 **50**；D-053 仍是唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。

**下一轮仍只继续 D-053**：先把已能各自产出 Score 的真实 p000-s04→p001-s01 走完 App 整本成对/缓存写回/冷重建与重开路径，再继续多音/跨小节弧、其余 tie/slur/tuplet、固定独立真值逐字段评分与最终模拟器/iPad入口。不开始 #06。

## 25. 第二十段：真实相邻页跨页 tie 经曲库整本写回、冷重建与重开仍保留（2026-12-23，仍 running，未验收）

**本轮只继续 D-053 的整本持久化复核，产品源码未改，只新增 App JVM 的真实输入回归测试；没有开始 #06，也没有改 raw、模型、权重、阈值或冻结契约。**

### 25.1 新增真实回归：不是只调用 resolver，而是经曲库整本写回再冷启动重开

- 在 `NewRecognitionRealInputTest` 新增 `realP001CrossPageTieSurvivesWholeBookCacheWritebackColdRebuildAndReopen`：读取第十九段两份真实边界系统 `p000-s04`、`p001-s01`，分别经 `NewRecognitionAdapter.toProofreadingPage` 得到第 0/1 页 Score 和各自唯一开口候选（左出右 A3、右入左 A3）；先经 `UserLibrary.writeRecognitionPage` 写两页缓存，确认初始两份缓存均没有任何 tie。
- 随后调用 App 最终合成所调用的同一持久化入口 `rebuildRecognitionBookInLibrary(... boundaryCurveHints = 两页真实候选)`。它返回 `mx-book-d053realp000p001`；整本为原左 3 小节＋右 4 小节后的 **7 小节**，恰有 **1 条 tie start / 1 条 tie stop**，两端同为 A3（高音位置 3，`pitch_midi` 相等），分别位于整本 `measure_index=2` 和 `3`，共享同一组号；`ScoreSemantics.validate` 无 TIE ERROR。两份已写回页缓存各自只剩自己的那个互补端点（左 start、右 stop），不是只在内存 hints 中存在。
- 再做冷重建：把曲库存储中的实际字节复制到一个全新的 `UserLibrary`/store，完全不传内存 hints，调用同一整本重建入口；得到同名整本，`entries()` 只有这一本、不会暴露任何 `rqp-` 页缓存。再把落盘整本经既有 MusicXML writer→parser 重开：仍有且仅有一对 tie，两端共享同一组号。这补上了从“真实两页各自适配后调用 resolver”到“真实输入经曲库整本写回、无提示冷重建、重开仍保留关系”的验证空档。

### 25.2 测试口径纠正：单页 group id 会被 MusicXML 解析器局部重编号

- 初版测试曾要求两份单独读回的页缓存具有同一 `tie_group_id`，发现左页读回为页内名 `tn1-2-17`、右页为 `tn1-0-2`。核对既有 MusicXML 读写逻辑后确认：每个页缓存是独立 `Score`，导入时解析器按本 Score 的音符 ID 重编组名；跨页关系真正持久化的是两端互补的 `is_tie_start/is_tie_stop` 标记。合入同一整本并重新导入后，解析器按相同音高链恢复同一组号，功能不丢。
- 因此去掉不正确的“单页 group 字符串必须相同”断言，保留互补端点、合本恰一对、同 A3、正确小节位置、整本无 TIE ERROR、整本两端同组、冷重建同 id 与重开同组等真实语义断言。这是测试口径纠正，不是新增产品或契约缺陷，未登记新编号。

### 25.3 验证、未重跑识别与仍未关闭的原因

- 产品源码/语义生产者/模型权重/阈值均未改，源码身份保持 `e85723ba933c34399eba7d517fd5da9c27a6bf870fdefde67ce52e9a38140b9b`，改动仅测试源码，所以没有重新跑真实 `local-detect`；真实输入字节仍与第十九段相同（左 `05f3d5e1…a0ff7`、右 `7477206c…e8708`），未新增或改任何 `LineResult`，严格 schema 22/22 仍是上一段对同一最终输出集合的验证，不冒称本轮重测。
- Python **72/72 OK**、App JVM **891→892/892**（112 个测试类，0 失败/错误/跳过；新增 1 条真实持久化回归）、CLI **29/29**、iOS 模拟器目标编译 **BUILD SUCCESSFUL**；[独立审计 **16/16**](artifacts/after-slice20/audit-persistence-slice.json)、`acceptance_claimed=false`。见 [after-slice20](artifacts/after-slice20/) 与 [验证汇总](artifacts/after-slice20/validation-summary.json)。
- `acceptance_claimed=false`。本轮是 JVM 曲库/整本持久化核心路径上、两张真实相邻页边界系统级输入的闭环，**不是**完整两页全部系统、最终模拟器/iPad 真实界面入口，也不是固定独立真值逐字段评分；跨小节/跨系统/多音弧、其余 tie/slur/tuplet 与最终整本界面入口仍缺。累计仍关闭 **23**、公开队列 **50**；D-053 仍唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒无同一最终包实测，未宣称达标。

**下一轮仍只继续 D-053**：先核对真实 raw/原图中的剩余跨小节与多音弧证据，并建立固定独立真值逐字段评分，再继续其余 tie/slur/tuplet 与最终模拟器/iPad 整本入口。不开始 #06。

## 26. 第二十一段：真实 p002-s01 高位符梁上方曲线的双端点投影（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：在真实 `r5-s1-all` 彝族舞曲 `p002-s01` 上核对剩余弧证据并修复一种被纵向带误拒绝的高音圆滑线；没有开始 #06，没有改 raw、模型权重、后处理阈值或冻结契约。**

### 26.1 真实证据：两条弧在符梁上方，纵向带 0 命中但横向各恰接两个同声部音

- 新取真实 S1 `p002-s01`（同一 `r5-s1-all` 15 页，manifest crop SHA-256 `5fe336e4…d1a3f18`、裁图 4885×589、归一化 2380×287），通过 `run_s1_local_adapter.py --pages 3` 把真实 raw 留在持久探测目录，独立核对两条孤立 raw `curve`：
  - raw55 `.825 [939.4,31.3,996.7,49.1]`：横向恰 `n018`(G5,onset=1,16th,v1) 与 `n019`(A5,onset=5/4,32nd,v1)，中间无第三列，最近纵向间距 61.0px；
  - raw61 `.738 [2075.4,4.2,2143.3,19.2]`：横向恰 `n041`(D6,onset=1,32nd,v1) 与 `n042`(E6,onset=9/8,16th,v1)，中间无第三列，最近纵向间距 61.0px。
- 这与 §22 的 `p000-s04` 不同：后者的低音长弧在低音谱带，横向经过 17 个高音符，所以必须用纵向带排除；本页两条高音弧则因符干/符梁自身较高，弧在音符头上方约 61px，先前主纵向带命中 0，旧输出把它们记成 `sem-curve-unresolved-001/002`。归一化原图与局部 2× 放大图见 [原始证据目录](artifacts/after-slice21/raw-evidence/)。

### 26.2 窄门修复

- 只改 `tools/local-pitch-detector/semantic_producer.py::_project_curves`：保留原纵向带为主规则；**仅当主规则命中 0 且横向候选恰好 2 个**时，改用这两个横向候选，再走原有全部门槛——同小节、同具体声部、两端均为有写谱音高的普通音、onset 左小于右、中间无其它印刷列、不与已有 tie/slur 冲突。横向候选 ≥3、主纵向带有命中、重叠簇/归属不明、左或右单侧开口的路径保持不变，仍不猜多音或跨小节关系。
- 新增 `test_high_curve_above_beamed_pair_projects_only_when_exactly_two_columns_remain`：同一离头 40px 的高位弧，恰两列时投 `n001→n002` LEGATO；同弧下出现第三列时保持不投影、留 `admits 0 vertically proximate events`。既有纵向带、重叠像素归属、D-050、长弧开口等反例全部保持。

### 26.3 真实 before / after

- 同一 `p002-s01` 在改前/改后各走真实 `recognition-cli local-detect`（新身份，exit 0、stderr 空）：仍 **4 小节 / 45 事件**，ID、顺序、音高、时值、onset、声部、bbox、confidence 与所有小节 attributes 不变。
- 恰 4 个事件新增/改 `slur`：`n018 → n019`、`n041 → n042` 形成两对 `kind=legato` 的互补 start/stop；全页 tie 仍全 null。新增的 warning 只在受影响 m2/m4；`uncertainties` 4→2，恰好移除两条 `sem-curve-unresolved-*`，`sem-time-fallback-001` 和 `sem-key-fallback-001` 原样保留（此页无前页时拍号/调号仍是明示 fallback，不是已识别）。
- `p000` 四系统、D-050 `p002-s01`、`r5-s1-all p001-s01` 共 6 份输出在同一新身份重跑后与第十九段**逐字节相同**。新 `p002-s01` 经严格 LineResult 1.1 schema；本轮新身份真实输出 7 份严格 schema **7/7**（不把未重跑的旧 21/22 份计入本轮）。

### 26.4 验证与未关闭原因

- 修复/测试/身份：Python **72→73/73 OK**（新增 1 条高位弧正例+第三列反例）；App JVM **892→893/893**（新增 `realHighBeamedPairSlursEnterProofreadingScore`，真实 p002-s01 经适配器得到 2 条 LEGATO、4 个带 slur_ids 的 Score 事件、45 个 recognized_notes）；CLI **29/29**、iOS 模拟器目标编译 **BUILD SUCCESSFUL**。源码身份 `e85723ba933c34399eba7d517fd5da9c27a6bf870fdefde67ce52e9a38140b9b` → **`ac8cfdc43f51a5070406861eff7a57177bb37d5e7277eebfb3de5336d70a5099`**；`lock.json` 与 App `LocalRecognitionHost.kt` 同值，权重/params 哈希未变。见 [验证汇总](artifacts/after-slice21/validation-summary.json)、[独立审计 **22/22**](artifacts/after-slice21/audit-high-curve-slice.json)、`acceptance_claimed=false`。
- **仍未关闭 D-053**：raw 检测器在这张真实 p002-s01 上只给出 2 条 curve，而原图仍可见更多弧（例如相邻三音组上方短弧等未被 raw 检出），本轮没有改检测器，不冒充全部圆滑线已识别；多音/和弦弧、其它跨小节/跨系统关系、其余 tie/slur/tuplet、固定独立真值逐字段评分、最终模拟器/iPad 真实整本入口仍未做。累计关闭仍 **23**、公开队列 **50**；D-053 继续唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。

**下一轮仍只继续 D-053**：先处理未识别的真多音/和弦弧（保持 raw 为唯一弧证据来源，不凭肉眼补造；缺失则登记）并建立固定独立真值逐字段评分，再继续其余 tie/slur/tuplet 与最终模拟器/iPad 整本入口。不开始 #06。

## 27. 第二十二段：raw 漏框的六条高位短圆滑线经归一化墨迹弧窄门恢复（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：针对上一段确认的“原图有可见弧但 raw 完全不报”缺口，恢复六条满足严格形状、位置与端点证据的高位短弧；不开始 #06，不改 raw 行、模型权重、后处理阈值或冻结契约。**

### 27.1 真实漏检证据

- `p002-s01` 的 `raw-adaptive` 仍只有两条 `curve`（raw55 `.825 [939.4,31.3,996.7,49.1]`、raw61 `.738 [2075.4,4.2,2143.3,19.2]`）；同页 `raw-hi` 只重复报出大弧（conf `.038`），没有短弧。三张真实页 `p003-s01`、`p004-s04`、`p005-s01` 的 raw `curve` 分别为 3/4/3 条，也都没有下面 4 条短弧。原图放大见 [六条墨迹弧证据图](artifacts/after-slice22/raw-evidence/arc-recovery-evidence.png)，原始归一化图、raw 行与 manifest 在 [raw-evidence](artifacts/after-slice22/raw-evidence/)。
- 对 `r5-s1-all` 15 页 63 个持久归一化系统做只读形状筛查：`88` 个满足候选形状（24–300 个暗像素、宽12–90、高2–12、宽≥3×高、上轮廓上拱、在最高音符头之上且与 raw 符梁有交叠）；`37` 个中心落在既有 raw `curve` 框内，`45` 个被其他 raw 字形框或 tuplet/span 邻接守卫排除，**余下恰 6 个**且全部来自下面四个系统。与 `p002-s01` 新跑的归一化图 SHA 相同的持久归一化图用于本筛查，筛查结果见 [63系统筛查](artifacts/after-slice22/raw-evidence/unboxed-arc-screening-63.json)。

| 系统/小节 | 孤立墨迹弧 bbox（含端点） | 像素/宽×高/上拱 sag/下方净空 | 新投影的互补 LEGATO 端点 |
|---|---|---|---|
| p002-s01 m1 | `[462,38,477,41]` | 56 / 16×4 / 1.50px / 9px | `n008`(B5,32nd)→`n009`(A5,32nd) |
| p002-s01 m2 | `[1061,46,1082,51]` | 86 / 22×6 / 1.50px / 7px | `n020`(A5,32nd)→`n021`(G5,32nd) |
| p002-s01 m4 | `[2222,13,2246,17]` | 80 / 25×5 / 2.33px / 11px | `n043`(E6,32nd)→`n044`(D6,32nd) |
| p003-s01 m1 | `[635,13,660,18]` | 88 / 26×6 / 1.83px / 8px | `n010`(E6,32nd)→`n011`(D6,32nd) |
| p004-s04 m2 | `[1199,38,1224,41]` | 73 / 26×4 / 2.67px / 9px | `n021`(B5,32nd)→`n022`(A5,32nd) |
| p005-s01 m2 | `[1248,38,1273,42]` | 78 / 26×5 / 2.67px / 8px | `n021`(B5,32nd)→`n022`(A5,32nd) |

- 六条均为同小节、同具体声部、onset 从左到右递增、两端音高不同、相邻音列之间无第三列的普通有音高音符；两端均有具体 `type=32nd`/`duration=1/8`/`voice=1`，没有既有 slur/tie。六条的上缘都在整系统最高音符头之上至少 29.2px，且与下方最近墨迹留 7–11px 空白；不是符梁上缘或 tuplet 括号碎片。

### 27.2 窄门实现

- `semantic_producer.py` 新增 `_project_unboxed_high_pair_slurs`，在既有 raw curve 投影之后运行。它只读归一化系统图（2380×页高、8bit 灰度）；对**完整图**做 8 连通 `<180` 墨迹分量，要求暗像素 24–300、宽12–90、高2–12、宽≥3×高；再计算上轮廓相对直线弦的上拱 sag ≥1.0px、与下方最近墨迹净空 ≥4px、分量末端在整系统全部事件框上缘之上 ≥4px、与 raw `beam` 横向交叠且在其上方。
- 候选必须**不与任何既非 `beam` 也非 `note_*` 的 raw 字形框相交**（含 `curve`，另单独守卫），并且与任何 raw `tuplet`/`spanEnd`/`grpSym` 框在 x±120/y±40 内不邻接；因此 tuplet 数字/括号残片被排除。整图连通后再用高度过滤，避免把斜符梁的上缘切成“假弧”（试跑中 p002 m3 的该假候选已归零）。不是造 raw 行：`raw-adaptive.json` 不变，新投影只追加明确警告 `unboxed_high_normalized_ink_arc_projected_as_pair_slur`。
- 候选仍过原端点语义窄门：水平扩张 12px 后恰接两个事件框、同小节、同具体声部、两端普通有音高音符、具体 `type/duration`、onset 有序、两端无既有 tie/slur、无中间列、两端音高不同（同音高不凭像素弧写 tie）。达到端点校验仍失败的候选另记 `sem-pixel-arc-unresolved-*`；其余不合形状/位置的墨迹不参与判断。未改 raw 行、模型权重、检测阈值或冻结契约。

### 27.3 真实 before / after

- 在同一最终身份下跑 7 次真实 `recognition-cli local-detect`（p000 4 系统、p002 4、p003 4、p004 4、p005 4、r5 p001 4、D-050 p002 1；共 **25 系统**），全部 exit 0、stderr 空且输出绑定新身份；**25/25** 严格 LineResult 1.1 schema 通过。
- 四个真实系统发生变化，且只新增上述 6 对互补 LEGATO slur 及对应的新 warning：`p002-s01` 45事件/4小节，从 2 对增至 5 对（uncertainties 仍 2）；`p003-s01` 47事件/4小节，从 2 对增至 3 对（uncertainties 仍 3）；`p004-s04` 46事件/4小节，从 3 对增至 4 对（uncertainties 仍 3）；`p005-s01` 46事件/4小节，从 2 对增至 3 对（uncertainties 仍 3）。四系统的 ID、顺序、音高、时值、onset、声部、bbox、confidence、tie 与所有其他字段逐项不变。
- 与改前同版本真实输出逐项比较：p002-s01 加 p003/p004/p005 共 12 系统、p000 四系统、r5 p001-s01、D-050 p002-s01 共 **19 份可比旧输出中 15 份逐字节相同**；其余 4 份严格等于“仅增加 6 对 slur 和新 warning”的允许差异（不是拿新期望改旧结果）。独立审计 [15/15](artifacts/after-slice22/audit-unboxed-high-arc-slice.json)、`acceptance_claimed=false`。

### 27.4 验证与未关闭原因

- Python **73→74/74 OK**（新增 `test_unboxed_high_ink_arc_recovers_only_an_isolated_curved_two_column_pair`：高位墨迹弧正例、直线零 sag 反例、第三列反例、邻接 tuplet 反例）；App JVM **893/893**（更新真实 p002-s01 回归为 5 LEGATO/10 端点/45 recognized_notes，0失败/错误/跳过）、CLI **29/29**、iOS 模拟器目标编译 **BUILD SUCCESSFUL**。源码身份 `ac8cfdc43f51a5070406861eff7a57177bb37d5e7277eebfb3de5336d70a5099` → **`b3aadd62b60219e726234fc085067d9252d981da6ebec4e04489209c46bde5ed`**；`lock.json` 与 App `LocalRecognitionHost.kt` 同值，权重/params 哈希未变。见 [验证汇总](artifacts/after-slice22/validation-summary.json)、[独立审计](artifacts/after-slice22/audit-unboxed-high-arc-slice.json)。
- **仍未关闭 D-053**：本轮只恢复“高位、孤立、符梁上方、恰好两个异音高音列”的一类短弧，不代表所有圆滑线已识别；多音/和弦弧、低音区/长弧/跨小节或跨系统开口弧、其余 tie/slur/tuplet 组合、固定独立真值逐字段评分与最终模拟器/iPad 真实整本入口仍未做。累计关闭仍 **23**、公开队列 **50**；D-053 继续唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。

**下一轮仍只继续 D-053**：优先建立固定独立真值的逐字段评分口径并落第一份真实评分，同时继续列出未被此窄门覆盖的多音/和弦弧与长/低/开口弧；不开始 #06。

## 28. 第二十三段：固定独立真值的首份真实逐字段评分（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：把固定、独立于识别输出的 r218 人工终稿整理成只声明已裁定字段的真值，并对当前真实 p000 四系统落第一份逐字段评分。没有开始 #06，没有修改识别源码、模型权重、阈值、冻结契约或期望。**

### 28.1 真值从哪里来、能证明什么

- 新增 [build_d053_p000_field_truth.py](build_d053_p000_field_truth.py) 和固定产物 [truth-p000-fields.json](truth-p000-fields.json)（SHA-256 `e370187316a30fb23455017b4ee357b10a04f41f56181abc97e84926a329830d`）。构建时只读 r218 人工终稿 [transcription.tsv](</Users/kevin/Documents/彝族舞曲逐音终稿-r218/transcription.tsv>)（SHA-256 `f106c86e…7049c`）、[final-notes.json](</Users/kevin/Documents/彝族舞曲逐音终稿-r218/final-notes.json>)（`8c137bb1…b069`）和既有冻结的页一系统划分 `v21-202/truth-p001.json`（`4c9ab54a…fc49`）；校验三份字节哈希、页一 173 音与冻结音稿逐一相同、系统长度 30/34/48/61，并只从同一 173 行原样带出小节号。**构建和评分脚本都不读预测结果。**
- r218 口径只对**印刷有音高音符的逐音顺序、音名/变音/八度、印刷小节归属**做过独立盲读、像素/TAB 复核；它没有人工裁定时值、类型、附点、onset、声部、装饰音、休止、三连音、tie/slur 或其他字段。因此真值只声明四项：系统顺序、音序、pitch（step/alter/octave）、printed_measure_assignment；`duration/type/dots/onset/voice/grace/tuplet/rest/tie/slur/bbox/confidence/clef/key/time/barline_end` 全部明确列为 `not_adjudicated_fields`。**没有把预测值当这些字段的真值，也没有把它们算作正确或通过。**

### 28.2 评分器与口径

- 新增 [score_d053_field_truth.py](score_d053_field_truth.py)。它只评固定真值声明的字段：先在同一系统内对真值音高序列与实际有音高事件做稳定编辑距离对齐（音高错、漏、多分别计，非等音异名替换不算正确），再分别比较 pitch 以及事件所在的系统内小节顺序（真值印刷小节 1/4/7/10… 对实际第几个实际小节；本轮四个系统每个三小节），同时记录整系统音序是否完全一致。**不同字段不互相掩盖**：音高对但小节错、或小节对但音高错都只给该字段正确，不计“全字段正确”；漏音不出现在分母之外，额外音也单独报告。
- 只评“印刷有音高的音符”；休止因真值未裁定而排除并在 `not_adjudicated_fields` 明示，不能把此评分说成整谱准确率。候选事件自带的 `uncertainties` 只统计、**不排除**（符合 G-A 的“不把低置信或错误排除在分母外”）：本轮 16 条 uncertainty 全部保留在 173 音的评分中。报告顶层、summary 均有 `acceptance_claimed=false`、`full_field_accuracy_claim=false`，scope 为 `human_adjudicated_fields_only_not_full_score_not_G-A`。
- 新增 [test_score_d053_field_truth.py](test_score_d053_field_truth.py) 六个纯评分器单测：只计已声明字段、错音高不能被正确小节掩盖、错小节不能被正确音高掩盖、漏/多音保留、带 uncertainty 的正确值不被排除、升/降异名不混同。**6/6 OK**，见 [单测日志](artifacts/after-slice23/scorer-unit-tests.log)。

### 28.3 第一份真实评分：只证明已裁定字段，不证明整谱

评分输入是上一段同一当前身份（`b3aadd62b60219e726234fc085067d9252d981da6ebec4e04489209c46bde5ed`）的 [真实 p000 四份输出](artifacts/after-slice22/results/p000)（结果文件 SHA-256 已逐个写入报告并由独立审计重算），不是合成样例。固定真值 4 系统/173 音；实际 173 个有音高事件：

| 系统 | 真值音 | 候选音 | pitch 正确 | 错/漏/多 | 小节归属正确 | 音序完全一致 | 两类已裁定字段均正确 | 候选 uncertainty（仍计入） |
|---|---:|---:|---:|---|---:|---|---:|---:|
| p000-s01 | 30 | 30 | 30 | 0/0/0 | 30 | 是 | 30 | 0 |
| p000-s02 | 34 | 34 | 34 | 0/0/0 | 34 | 是 | 34 | 2 |
| p000-s03 | 48 | 48 | 48 | 0/0/0 | 48 | 是 | 48 | 11 |
| p000-s04 | 61 | 61 | 61 | 0/0/0 | 61 | 是 | 61 | 3 |
| **合计** | **173** | **173** | **173** | **0/0/0** | **173** | **4/4 系统** | **173/173** | **16** |

- 对**已声明的三类可逐音比较字段**（pitch、音序、印刷小节归属）及系统顺序，结果 `pitch_exact=173/173`、`pitch_wrong=0`、`pitch_missing=0`、`pitch_extra=0`、`measure_exact=173/173`、`all_adjudicated_note_fields_exact=173/173`、`pitched_note_order_exact_systems=4/4`。这三个 1.0 只对应真值实际裁定的字段，**不能写成整谱准确率或 G-A 通过**；时值/onset/声部/tie/slur/tuplet 等仍未评分，整本/最终模拟器/iPad 入口仍未过。
- 机器评分见 [field-score-p000.json](artifacts/after-slice23/field-score-p000.json)，独立审计见 [audit-field-score-slice.json](artifacts/after-slice23/audit-field-score-slice.json)、[验证汇总](artifacts/after-slice23/validation-summary.json)。独立审计脚本 [audit_d053_field_score_slice.py](audit_d053_field_score_slice.py) 不导入构建器或评分器，重读人工 TSV、冻结音稿、固定真值、四份真实输出和报告后 **21/21** 通过，并明确核对未裁定字段没有混入计分、16 条 uncertainty 仍在分母、输出仍绑定当前源身份、未声称 G-A/G-B。

### 28.4 本轮改动边界与仍未关闭

- **产品源码/模型权重/阈值/契约/期望零改动**；只新增离线构建器、评分器、其单测、固定真值、真实评分与独立审计。源码身份保持 `b3aadd62…bde5ed`，权重/params 哈希与上一段相同。因无产品源码/产物变化，本轮**没有重跑**真实 `local-detect`、Python 语义套件、App JVM、CLI 或 iOS 编译；仅实跑 6 个评分器单测和 21 项独立审计。这是离线工具验证，不冒充产品全回归。
- **仍未关闭 D-053**：本轮只补上“已裁定字段有固定真值且能逐字段记分”的空档，没有新增已人工裁定的节奏、声部、休止或连音真值；多音/和弦弧、低/长/开口弧、其余 tie/slur/tuplet，以及真实 p000 的时值/声部/连音准确性、最终模拟器/iPad 整本入口都仍缺。累计关闭仍 **23**、公开队列 **50**；D-053 仍唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒无同一最终包实测，未宣称达标。未新增独立缺陷编号；这项测试覆盖限制留在 D-053 当前条。

**下一轮仍只继续 D-053**：在固定真值中补一项仍未裁定的记谱字段（优先时值/符尾与声部，须用独立原图/谱面校读，不能用模型输出当期望），再对同一真实 p000 运行并记录真实误差；同时继续查找未被当前窄门覆盖的多音/和弦弧与长/低/开口弧。不开始 #06。

## 29. 第二十四段：p000-s01 节奏/声部的图像盲读固定真值与真实逐字段评分（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：为 `p000-s01` 建立独立于识别输出的节奏/声部固定真值，并对当前同一真实身份输出逐字段评分。没有开始 #06，没有改产品源码、模型权重、阈值、冻结契约或期望。**

### 29.1 真值来源与盲读隔离

- 唯一谱面来源是既有真实归一化系统图 [p000-s01.normalized.png](artifacts/after-slice11/raw-evidence/p000-s01.normalized.png)，2380×243，SHA-256 `2eb7d34bfbe55fc160f3cfa0abb470b1e5a6bd1d246dd24460b69909fff804ba`。一名单独盲读者只拿到这张印刷五线谱图，不拿识别输出、旧真值、代码、README 或任何其他系统；先只看图逐小节记录节奏/声部，再写固定标注 [blind-rhythm-p000-s01.json](artifacts/after-slice24/blind-rhythm-p000-s01.json)（SHA-256 `2be1525ec62056c1ff82c447cfd45fba3fa7ef09a4c84f46d9a39630f5ae716e`）。这是一次**独立于识别输出的模型盲读**，不是外部署名的人类听写，真值文档明确 `human_signature_claimed=false`。
- 图中清楚印有 **3 小节、2/4 拍**。每小节是同一节奏型两遍：**4 个 32nd（每组三道符梁）＋1 个 eighth（单条符尾）**。全系统 **30 个有音高符头**，每小节 10 个；没有附点、倚音、连音数字/括号、休止符，只有一条声部。逐音时值为 `1/8 × 4, 1/2` 重复两次；每小节 `onset` 为 `0, 1/8, 1/4, 3/8, 1/2, 1, 9/8, 5/4, 11/8, 3/2`，每小节总量恰为 2 个四分音符、与印刷 2/4 相符。
- 新增 [build_d053_s01_rhythm_truth.py](build_d053_s01_rhythm_truth.py) 与固定真值 [truth-p000-s01-rhythm.json](truth-p000-s01-rhythm.json)（SHA-256 `a15576e5f494c058b9caae9d8c6fc41ce50461adfa8c2f7f79fbac9dc2842f30`）。构建器只读上段已固定且哈希为 `e3701873…830d` 的 [truth-p000-fields.json](truth-p000-fields.json)（只取其 30 个音高/印刷小节/系统划分）和本轮图像盲读；严格校验源图、盲读、旧真值三者哈希，逐小节核对时值算术、总量与序号，未读任何识别结果。
- 本轮裁定字段限于：系统顺序、音序、音高、印刷小节、`type`、`duration`、`dots`、`onset`、`voice`、`grace`、`tuplet`、该系统印刷 2/4 的 `beats/beat_type` 与无印刷休止。`tie/slur/bbox/confidence/notehead/finger/tech/clef/key/time 其它子字段/barline_end` 仍不裁定；**只覆盖 `p000-s01` 的 30 音，`p000-s02` 34 音、`p000-s03` 48 音、`p000-s04` 61 音（余 143 音）的节奏/声部真值仍未裁定**。

### 29.2 评分与真实结果

- 新增 [score_d053_s01_rhythm_truth.py](score_d053_s01_rhythm_truth.py)：只评该系统明示字段；以稳定音高编辑距离对齐后，音高/小节任一错、漏、多都留在 30 音分母并让该音全部节奏字段不计正确；`duration`/`onset` 按有理数等价比较（如 `2/16==1/8`），不同字段不互相掩盖；候选 `uncertainties` 仅统计、绝不排除。报告明确 `scope=…p000_s01_only…`、`full_field_accuracy_claim=false`、`acceptance_claimed=false`、`GA_G_B_claimed=false`，并列出未裁定的其余三个系统。
- 当前真实结果用第十五/十九/二十二段同源 `b3aadd62…bde5ed` 的 [p000-s01.json](artifacts/after-slice22/results/p000/p000-s01.json)（SHA-256 `9748e6c7…9779`）：**30 个候选音符、3 小节、0 休止、0 uncertainty**。真值 30 音全部命中：`pitch_exact=30/30`、`measure_exact=30/30`、`type/duration/dots/onset/voice/grace/tuplet` 全是 **30/30**，七项同时逐音精确 **30/30**，印刷 `time.beats=2/beat_type=4` 与无休止也一致。机器评分见 [field-score-p000-s01-rhythm.json](artifacts/after-slice24/field-score-p000-s01-rhythm.json)（SHA-256 `85ab4e35…2e0c`）。这只证明本系统本轮已裁定字段正确，**不是 173 音整页节奏准确率，更不是整本准确率或 G-A 通过**。
- 新增 12 个纯评分器单测 [test_score_d053_s01_rhythm_truth.py](test_score_d053_s01_rhythm_truth.py) 全通过：30 音正例；错 `type`、`duration`、`onset`、`voice`、`grace`、`dots`、`tuplet` 分别计数；有理数等价；uncertainty 保留分母；错音高不能靠正确节奏掩盖；漏音仍留 30 分母；多休止/错拍号单列。见 [scorer-unit-tests.log](artifacts/after-slice24/scorer-unit-tests.log)。
- [audit_d053_s01_rhythm_truth_slice.py](audit_d053_s01_rhythm_truth_slice.py) 不导入构建器/评分器，直接重读源图、盲读标注、旧固定真值、新真值、真实输出和报告并独立复算：**20/20** 通过，确认 30×7 真值逐项来自盲读、时值算术自洽、源图上/盲读/旧真值/新真值哈希绑定、候选仍绑定当前身份锁与 worker、报告计数等于独立复算、范围与未裁定字段没有夸大。见 [audit-rhythm-truth-slice.json](artifacts/after-slice24/audit-rhythm-truth-slice.json) 与 [validation-summary.json](artifacts/after-slice24/validation-summary.json)。

### 29.3 本轮边界与仍未关闭

- **产品源码、权重、阈值、契约、期望零改动**，因此未重跑真实识别、Python 产品套件、App JVM、CLI 或 iOS 编译；只实跑本段新增的 12 个评分器单测和 20 项独立审计。源码身份仍 `b3aadd62…bde5ed`，权重/params 哈希不变。复用的是同一最终身份的真实输出并重新独立评分，不冒充本轮重跑产品。
- **D-053 仍不能关闭**：节奏/声部固定真值目前只覆盖 `p000-s01` 的 30 音；另外 143 音的时值/onset/声部等未裁定，不能给整页节奏准确率。多音/和弦弧、低/长/开口弧、其余 tie/slur/tuplet、真实同音高 tie 正例，以及最终模拟器/iPad 整本入口仍未完成。累计仍关闭 **23**、公开队列 **50**；D-053 仍唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。未新增独立缺陷编号；本项覆盖限制继续记在 D-053 当前条。

**下一轮仍只继续 D-053**：用同一“仅给印刷图、先冻结盲读、再对真实输出逐字段评分”的方法覆盖 `p000-s02` 的 34 音（重点独立核对双符尾/单符尾、16 分与 32 分、拍号继承和声部），若出现真实误差仍先记录证据、不把识别值当期望；随后再到 `p000-s03/s04`。不开始 #06。

## 30. 第二十五段：p000-s02 节奏/声部图像盲读固定真值与真实逐字段评分（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：为 `p000-s02` 建立独立于识别输出的节奏/声部固定真值，并对同一真实身份输出逐字段评分。没有开始 #06，没有改产品源码、模型权重、阈值、冻结契约或期望。**

### 30.1 真值来源、盲读隔离与拍号边界

- 唯一谱面来源是真实归一化系统图 [p000-s02.normalized.png](artifacts/after-slice25/raw-evidence/p000-s02.normalized.png)，2380×231，SHA-256 `e826d7654de43139366f7049a773cc1dd571f5d105a113ca79f7e5463589f205`（与此前引用的同一归一化系统图逐字节相同）。一名单独盲读者只拿到这张印刷五线谱图，不拿识别输出、旧真值、代码、README 或任何其他系统；先只看图逐小节读符梁/符尾并冻结标注 [blind-rhythm-p000-s02.json](artifacts/after-slice25/blind-rhythm-p000-s02.json)（SHA-256 `10c9cf38e3b16c8f6c5407097e17cbe073b31b8a4d250409b0f7ecdc3b5c1fb5`）。这是**独立于识别输出的模型盲读**，不是外部署名的人类听写，真值明确 `human_signature_claimed=false`。
- 该裁图**没有可见拍号**。盲读者据实记录 `meter.visible_in_crop=false`、分子分母为 null，不把常见拍号当图中证据。评分所用的 2/4 仅来自已独立盲读并冻结的 `p000-s01` 印刷拍号（[上一段真值](truth-p000-s01-rhythm.json)），在真值中明确标成 `page_meter_context` / `page_meter_context_source`，并保留 `meter_visible_in_crop=false`；不声称在本裁图看到了拍号。
- 盲读结果为 **3 小节、34 个有音高符头、全为单声部 "1"、无休止符/附点/倚音/连音、无不确定**：m1/m2 各 10 音，均为两组“4 个 32nd（三道符梁）＋1 个 eighth（单符尾）”；m3 为 14 音，依次是“4 个 32nd＋1 个 16th（双符尾）＋4 个 32nd＋1 个 16th（双符尾）＋4 个 32nd”。三小节各自 onset 归零，逐声部连续累加，总量各为 2 个四分音符；34 音合计 28 个 32nd、4 个 eighth、2 个 16th。
- 新增 [build_d053_s02_rhythm_truth.py](build_d053_s02_rhythm_truth.py) 与固定真值 [truth-p000-s02-rhythm.json](truth-p000-s02-rhythm.json)（SHA-256 `8a10e18a0b3ce4df25b86cffd8a2713efea794c808771065e99a234da7a6cfd1`，schema 1.2）。构建器只读既有固定 `truth-p000-fields.json`（`e3701873…830d`）的 34 音 pitch/印刷小节/系统划分、上一段 `truth-p000-s01-rhythm.json`（`a15576e5…2f30`）的 2/4 页面上下文，以及本轮盲读；严格绑定三份源哈希并逐小节核对时值算术、声部时钟、印刷小节边界和序号，不读任何识别结果。
- 本段裁定字段仍只限音序、音高、印刷小节以及 `type/duration/dots/onset/voice/grace/tuplet`、可见无休止、继承自 s01 的 2/4 页面上下文；`time_signature_visible_in_this_crop`、`tie/slur/notehead/finger/tech/bbox/confidence/clef/key/time/barline_end` 均未裁定。至本段，p000 四系统中只有 s01（30 音）与 s02（34 音）共 **64/173 音**有节奏/声部盲读固定真值；**s03（48 音）与 s04（61 音）共 109 音仍未裁定**。

### 30.2 评分与真实结果

- 新增 [score_d053_s02_rhythm_truth.py](score_d053_s02_rhythm_truth.py)：只评该系统明示字段；沿用稳定音高编辑距离对齐，音高/小节任一错、漏、多都留在 34 音分母；`duration/onset` 按有理数等价，字段独立；候选 `uncertainties` 仅统计、绝不排除。报告明确 `scope=…p000_s02_only…`、`full_field_accuracy_claim=false`、`acceptance_claimed=false`、`GA_G_B_claimed=false`，并列出已单独固定的 s01 与仍未裁定的 s03/s04。
- 当前真实结果仍用同一源码身份 `b3aadd62…bde5ed` 的 [p000-s02.json](artifacts/after-slice22/results/p000/p000-s02.json)（SHA-256 `28d7ede7…1ae4`）：**34 个候选音符、3 小节、0 休止、2 uncertainty**。真值 34 音全部命中：`pitch_exact=34/34`、`measure_exact=34/34`、`type/duration/dots/onset/voice/grace/tuplet` 全是 **34/34**，七项节奏字段联合 **34/34**；候选 `time=2/4` 与继承自 s01 的页面拍号上下文一致，可见无休止也一致。机器评分见 [field-score-p000-s02-rhythm.json](artifacts/after-slice25/field-score-p000-s02-rhythm.json)（SHA-256 `cb8e6862…7194`）。这**只证明 `p000-s02` 本段已裁定字段正确，不是 173 音整页节奏准确率，更不是整本准确率或 G-A 通过**；那 2 条 time/key 继承 uncertainty 仍计入，不因字段全中而排除。
- 新增 12 个纯评分器单测 [test_score_d053_s02_rhythm_truth.py](test_score_d053_s02_rhythm_truth.py) 全通过：34 音正例；错 `type`、`duration`、`onset`、`voice`、`grace`、`dots`、`tuplet` 分别计数；有理数等价；uncertainty 保留分母；错音高不能靠正确节奏掩盖；漏音仍留 34 分母；多休止/错拍号单列；明确只覆盖 s02、沿用 s01 而不把 s03/s04 纳入裁定。见 [scorer-unit-tests.log](artifacts/after-slice25/scorer-unit-tests.log)。
- [audit_d053_s02_rhythm_truth_slice.py](audit_d053_s02_rhythm_truth_slice.py) 不导入构建器/评分器，直接重读源图、盲读标注、旧固定真值、上一段 s01 真值、新真值、真实输出和报告并独立复算：**22/22** 通过。核验包括盲读文件无候选 id/音高泄漏、拍号明确不声称在本裁图可见、34×7 真值逐项来自盲读、时值/声部时钟算术自洽、源图/盲读/旧真值/上一段真值/新真值哈希绑定、候选仍绑定当前身份锁与 worker、报告计数等于独立复算、范围与 109 音未裁定没有夸大。见 [audit-rhythm-truth-slice.json](artifacts/after-slice25/audit-rhythm-truth-slice.json) 与 [validation-summary.json](artifacts/after-slice25/validation-summary.json)。

### 30.3 本轮边界与仍未关闭

- **产品源码、权重、阈值、契约、期望零改动**，因此未重跑真实识别、Python 产品套件、App JVM、CLI 或 iOS 编译；只实跑本段新增的 12 个评分器单测和 22 项独立审计。源码身份仍 `b3aadd62…bde5ed`，权重/params 哈希不变。复用的是同一最终身份的真实输出并重新独立评分，不冒充本轮重跑产品。
- **D-053 仍不能关闭**：节奏/声部固定真值目前只覆盖 `p000-s01` 与 `p000-s02` 的 64 音；另 109 音（s03/s04）的时值/onset/声部等未裁定，不能给整页节奏准确率。多音/和弦弧、低/长/开口弧、其余 tie/slur/tuplet、真实同音高 tie 正例，以及最终模拟器/iPad 整本入口仍未完成。累计仍关闭 **23**、公开队列 **50**；D-053 仍唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。未新增独立缺陷编号；本项覆盖限制继续记在 D-053 当前条。

**下一轮仍只继续 D-053**：用同一“仅给印刷图、先冻结盲读、再对真实输出逐字段评分”的方法覆盖 `p000-s03` 的 48 音（独立核对三连音数字/括号、各组时值和声部、拍号继承），若出现真实误差仍先记录证据、不把识别值当期望；随后再到 `p000-s04`。不开始 #06。

## 31. 第二十六段：p000-s03 节奏/声部/换拍盲读固定真值与真实逐字段评分（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：为 `p000-s03` 建立独立于识别输出的节奏/声部/有效拍号固定真值，并对同一真实身份输出逐字段评分。没有开始 #06，没有改产品源码、模型权重、阈值、冻结契约或期望。**

### 31.1 真值来源、盲读隔离与有效拍号边界

- 唯一谱面来源是真实归一化系统图 [p000-s03.normalized.png](artifacts/after-slice26/raw-evidence/p000-s03.normalized.png)，2380×284，SHA-256 `40530e170c18143fd5da9e0e5380fcaa99395bb4365a8b5a4ea4656bb8f3b1dc`；与此前保存的 [page-01-sys3.png](artifacts/after-slice9/raw-evidence/page-01-sys3.png) 逐字节相同。一名单独盲读者只拿到复制到隔离输入目录的唯一图 [p000-s03.png](artifacts/after-slice26/blind-input/p000-s03.png)，不拿识别输出、旧真值、代码、README 或任何其他系统；先只看图逐小节记符头/符干/符尾/符梁/连音括号/休止/声部/拍号，并冻结标注 [blind-rhythm-p000-s03.json](artifacts/after-slice26/blind-input/blind-rhythm-p000-s03.json)（SHA-256 `73c1a0fb5adc786820dd319e326e291b96638cad824ecce8053fcd64b6455d8c`）。这是**独立于识别输出的模型盲读**，不是外部署名的人类听写，真值明确 `human_signature_claimed=false`。
- 盲读结果为 **3 小节、48 个有音高符头、无休止/附点/倚音/不确定**：
  - m1（印小节号 7）：12 音、声部 1；**4 组十六分三连音**（每组三个 16th，印“3”并有括号，两道符梁），每音 `duration=1/6`，四个 onset 组分别从 `0,1/2,1,3/2` 开始，合计 2 个四分音符。
  - m2（印小节号 8）：19 音、声部 1；**5 组十六分三连音（15 音）＋1 组 4 个三十二分音符（无连音）**，连音组 15 音各 `duration=1/6`、间插 4 个 32nd 各 `duration=1/8`，合计 3 个四分音符。
  - m3（印小节号 9）：17 音、**双声部**；声部 1 为 16 个连续 32nd（onset `0,1/8,…,15/8`、各 `duration=1/8`），声部 2 为同在小节开头进入的 **1 个二分音符**（`onset=0,duration=2`）；两声部分别独立计时，合计各为 2 个四分音符，不把同时发声的两个声部时值相加。盲读编号按“小节内从左到右、同列从上到下”，因此 `global_index=31` 是声部 1 开头、`32` 是声部 2 二分音符、`33` 起继续声部 1，不是按声部整段重排。
- 拍号证据按小节写明：**m1 在本裁图没有可见拍号；m2 小节线后清楚印 3/4；m3 小节线后清楚印 2/4**。盲读顶层 `meter` 据实记录首个可见拍号为 3/4（`visible_in_crop=true`），但系统起始有效拍号不是把首个可见拍号回套给 m1：m1 的 2/4 仅继承自已独立盲读并冻结的 `p000-s01` 印刷 2/4 与 `p000-s02` 页面上下文（`a15576e5…2f30`、`8a10e18a…6cfd1`），真值明确标成 `effective_meter_inherited_from_previously_fixed_page_context`；只有 m2/m3 标成 `visible_printed_time_signature_in_this_crop`，不声称 m1 的拍号在图中出现。
- 新增 [build_d053_s03_rhythm_truth.py](build_d053_s03_rhythm_truth.py) 与固定真值 [truth-p000-s03-rhythm.json](truth-p000-s03-rhythm.json)（SHA-256 `69f5a65cfdccebf9a7a2f0c11f087e62168691e684347fd0ba04ecad7667c000`，schema 1.3）。构建器严格绑定源图、盲读、旧固定 `truth-p000-fields.json`（`e3701873…830d`）与 s01/s02 真值哈希，只并入旧真值的 48 音 pitch/印刷小节/系统划分；盲读的 `tuplet={num:3,den:2}` 映射成产品字段 `{"actual":3,"normal":2}`。builder 只用 `fractions.Fraction` 核对每个 type/dots/tuplet 推导 duration、每声部独立 onset 时钟、每小节总时值与有效拍号相符，不读任何识别结果。
- 本段裁定字段限于音序、音高、印刷小节、`type/duration/dots/onset/voice/grace/tuplet`、可见无休止、以及逐小节有效拍号和系统初始拍号；`tie/slur/notehead/finger/tech/bbox/confidence/clef/key/barline_end` 仍未裁定。至本段，p000 四系统中 s01（30 音）、s02（34 音）、s03（48 音）共 **112/173 音**有节奏/声部固定真值；**仅 s04（61 音）仍未裁定**。

### 31.2 评分与真实结果

- 新增 [score_d053_s03_rhythm_truth.py](score_d053_s03_rhythm_truth.py)（report schema 1.2）。只评该系统明示字段；沿用稳定音高编辑距离对齐，音高/小节任一错、漏、多都留在 48 音分母；`duration/onset` 按有理数等价，字段独立；候选 `uncertainties` 仅统计、绝不排除。有效拍号分开记录系统初始顶值、三个小节的 `attributes.time` 与联合标志，任何一个错都不会被其它拍号正确掩盖；m1 的继承来源与 m2/m3 的可见来源在报告逐条保留。报告明确 `scope=blind_image_adjudicated_rhythm_voice_and_effective_meter_fields_for_p000_s03_only_not_full_score_not_G-A`、`full_field_accuracy_claim=false`、`acceptance_claimed=false`、`GA_G_B_claimed=false`。
- 首次本地运行暴露新增离线评分器自身的一个缺陷：`tuplet` 字段把 `None` 与 `None` 误判为不匹配，导致 21 个本应无连音的音被少算、初跑 `tuplet_exact=27/48`。核对真值与候选均为空后只修评分器为“双方均 None 才等价”，重新实跑得 48/48；并新增 `test_null_tuplets_and_triplet_tuplets_are_both_exact_on_same_run` 锁定此回归。该问题在新增评分工具内、未改任何产品代码或真值，也未作为产品缺陷编号登记。
- 当前真实结果仍用同一源码身份 `b3aadd62…bde5ed` 的 [p000-s03.json](artifacts/after-slice22/results/p000/p000-s03.json)（SHA-256 `298af2666e87639ac335d2ae0e5d0fd41f69686743cfa4e01866f46bc4cd633e`）：**48 个候选音符、3 小节、0 休止、11 条 uncertainty**。真值 48 音全部命中：`pitch_exact=48/48`、`measure_exact=48/48`、`type/duration/dots/onset/voice/grace/tuplet` 各 **48/48**，七项节奏字段联合 **48/48**；48 个候选中 27 个十六分三连音、4 个无连音 32nd、16 个声部 1 的 32nd 和 1 个声部 2 的 half，声部 1 共 47 音、声部 2 共 1 音。三小节有效拍号依次 **2/4、3/4、2/4**、顶层初始拍号 **2/4** 均与真值一致；无休止也一致。11 条候选 uncertainty 全部仍计入 48 音分母，不因已裁定字段全中而排除。机器评分见 [field-score-p000-s03-rhythm.json](artifacts/after-slice26/field-score-p000-s03-rhythm.json)（SHA-256 `d3abe058…8bab`）。这只证明 `p000-s03` 本段已裁定字段正确，**不是 173 音整页节奏准确率，更不是整本准确率或 G-A 通过**。
- 新增 15 个纯评分器单测 [test_score_d053_s03_rhythm_truth.py](test_score_d053_s03_rhythm_truth.py) 全通过：48 音正例与全部七个节奏字段；错 `type`、`duration`、`onset`、`voice`、`grace`、`dots`、`tuplet` 分别计数；空 tuplet 与三连音 tuplet 同跑均精确；有理数等价；uncertainty 保留分母；错音高不能靠正确节奏掩盖；漏音仍留 48 分母；额外休止单列；单小节错拍号与顶层初始错拍号分开计数；只覆盖 s03、保留 s04 未裁定并否认 G-A/验收。见 [scorer-unit-tests.log](artifacts/after-slice26/scorer-unit-tests.log)（15/15；SHA-256 `621ae340…ae9c`）。
- [audit_d053_s03_rhythm_truth_slice.py](audit_d053_s03_rhythm_truth_slice.py) 不导入构建器/评分器，直接重读唯一源图、盲读标注、旧固定真值、s01/s02 真值、新真值、真实输出和报告并独立复算：**26/26** 通过。核验盲读文件只有印刷图节奏/声部/拍号证据（无音高/box/候选 id/置信度泄漏）、m1 无可见拍号且只作明示继承、m2/m3 3/4 与 2/4 可见、48×7 真值与三连音映射逐项来自盲读、每声部独立时钟与各小节总时长自洽、候选身份锁及 worker、11 条 uncertainty 与 0 休止仍计入、48/48 字段数字由审计独立重算、三小节拍号与初始拍号、报告哈希绑定和范围声明未夸大。见 [audit-rhythm-truth-slice.json](artifacts/after-slice26/audit-rhythm-truth-slice.json)（SHA-256 `94329b32…8f68`）和 [validation-summary.json](artifacts/after-slice26/validation-summary.json)；本目录校验桶 [SHA256SUMS](artifacts/after-slice26/SHA256SUMS) 全部通过。

### 31.3 本轮边界与仍未关闭

- **产品源码、权重、阈值、契约、期望零改动**，因此未重跑真实识别、Python 产品套件、App JVM、CLI 或 iOS 编译；只实跑本段新增的 15 个评分器单测和 26 项独立审计。源码身份仍 `b3aadd62…bde5ed`，权重/params 哈希不变。复用的是同一最终身份的真实输出并重新独立评分，不冒充本轮重跑产品。
- **D-053 仍不能关闭**：节奏/声部固定真值目前只覆盖 `p000-s01/s02/s03` 的 112 音；s04 的 61 音时值/onset/声部/换拍等未裁定，不能给整页节奏准确率。多音/和弦弧、低/长/开口弧、其余 tie/slur/tuplet（此次仅产品已产出的三连音已裁定字段核对，非全部连音/弧线正确性）、真实同音高 tie 正例，以及最终模拟器/iPad 整本入口仍未完成。累计仍关闭 **23**、公开队列 **50**；D-053 仍唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。未新增独立缺陷编号；本项覆盖限制继续记在 D-053 当前条。

**下一轮仍只继续 D-053**：用同一“仅给印刷图、先冻结盲读、再对真实输出逐字段评分”的方法覆盖 `p000-s04` 的 61 音，重点独立核对双声部/多声部时钟、三连音与短音组、附点或休止（如有）及拍号继承；若出现真实误差仍先记录证据、不把识别值当期望。不开始 #06。

## 32. 第二十七段：p000-s04 双声部/三连音图像盲读固定真值与真实逐字段评分（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：为 `p000-s04` 建立独立于识别输出的节奏/声部/继承有效拍号固定真值，并对同一真实身份输出逐字段评分。没有开始 #06，没有改产品源码、模型权重、阈值、冻结契约或期望。**

### 32.1 真值来源、盲读隔离与拍号边界

- 唯一谱面来源是真实归一化系统图 [p000-s04.normalized.png](artifacts/after-slice27/raw-evidence/p000-s04.normalized.png)，2380×216，SHA-256 `46e2521aa38b62ff75098e12a5292f51025fdb5d34f5f363a29e2cbe06ade9ce`；与既有 [p000-s04.normalized.png](artifacts/after-slice11/raw-evidence/p000-s04.normalized.png) 逐字节相同。一名单独盲读者只拿到复制到隔离输入目录的唯一图 [p000-s04.png](artifacts/after-slice27/blind-input/p000-s04.png)，不拿识别输出、旧真值、代码、README 或任何其他系统；先只看图逐小节记符头/符干/符尾/符梁/连音括号/休止/声部/拍号，并冻结标注 [blind-rhythm-p000-s04.json](artifacts/after-slice27/blind-input/blind-rhythm-p000-s04.json)（SHA-256 `6094a40058a14c75e2f8e6754fd97230be9796e557920ba4a51139860e96d064`）。这是**独立于识别输出的模型盲读**，不是外部署名的人类听写，真值明确 `human_signature_claimed=false`。
- 盲读结果为 **3 小节、61 个有音高符头、全图没有印刷拍号、无休止/附点/倚音**：
  - m1（印小节号 10）与 m2：各 **22 音**、两个独立声部，各声部从 onset 0 进入并各自合计 2 个四分音符。声部 1 为 16 个 32nd（三道符梁，两组各 8 个，每音 `duration=1/8`）；声部 2 为 6 个八分音符三连音（单符梁，两组可见“3”及连音括号，每音 `duration=1/3`、`tuplet=3:2`，onset `0,1/3,2/3,1,4/3,5/3`）。
  - m3：**17 音**、两个独立声部，各合计 2。声部 1 为 16 个 32nd；声部 2 为同在小节开头进入的 1 个二分音符（`onset=0,duration=2`）。两声部独立计时，不把同时发声的时值相加。全系统 `32nd=48`、三连音 `eighth=12`、`half=1`，声部 1 共 48 音、声部 2 共 13 音。
  - 盲读把三小节拍号均为 null 并写明整张裁图没有任何可见拍号；每小节 uncertainty 还明确记“有效拍号继承未知，不由时值反推”。m3 第 2 条 uncertainty 记录下声部二分音符右侧弧线延伸出裁图，无法仅凭本图确认是否为延音线。标注合计 uncertainty 数 `[1,1,2]`；这些限制原样保存在固定真值与报告中。
- 新增 [build_d053_s04_rhythm_truth.py](build_d053_s04_rhythm_truth.py) 与固定真值 [truth-p000-s04-rhythm.json](truth-p000-s04-rhythm.json)（SHA-256 `56a407107a09f7facd569ca65e90031e3e87b67b5256a1dec567b0160c886b29`，schema 1.4）。构建器只读旧固定 [truth-p000-fields.json](truth-p000-fields.json)（`e3701873…830d`）的 61 音 pitch/印刷小节/系统划分、已固定的 s01/s02/s03 节奏真值（`a15576e5…2f30`、`8a10e18a…6cfd1`、`69f5a65c…7c000`）和本轮盲读；严格核对源图、盲读、四份旧真值哈希、每声部独立时钟、每组时值算术与序号，不读任何识别结果。有效 2/4 仅由已固定 `p000-s03` 的最终有效拍号（2/4）继承：m1 标为 `effective_meter_inherited_from_previously_fixed_page_context_no_visible_signature_in_this_crop`，m2/m3 标为 `effective_meter_continued_without_visible_signature_in_this_crop`；`meter_visible_in_crop=false`、`visible_printed_meters=[]`，不伪称拍号可见。
- 本段裁定字段限于音序、音高、印刷小节、`type/duration/dots/onset/voice/grace/tuplet`、可见无休止、以及逐小节有效拍号（明示继承来源）和系统初始拍号；`tie/slur/notehead/finger/tech/bbox/confidence/clef/key/barline_end` 仍未裁定，`blind_open_curve_not_adjudicated` 明示 m3 二分音符只裁定时值，不对弧线作 tie/slur 主张。至本段，p000 四系统节奏/声部固定真值覆盖 **30+34+48+61=173/173 音**，`rhythm_not_adjudicated_system_ids=[]`；这仍只覆盖该系统的一个真实样本。

### 32.2 评分、首次评分器缺陷与真实结果

- 新增 [score_d053_s04_rhythm_truth.py](score_d053_s04_rhythm_truth.py)（report schema 1.3）。只评本系统明示字段；沿用稳定音高编辑距离对齐，音高/小节任一错、漏、多都留在 61 音分母；`duration/onset` 按有理数等价，字段独立；候选 `uncertainties` 仅统计、绝不排除。报告明确 `scope=blind_image_adjudicated_rhythm_voice_and_inherited_effective_meter_fields_for_p000_s04_only_not_full_score_not_G-A`、`full_field_accuracy_claim=false`、`acceptance_claimed=false`、`GA_G_B_claimed=false`。
- 首次实跑暴露**本轮新增离线评分器自身**的一个口径缺陷：候选真实输出的 m2/m3 `attributes.time` 为 null（没有重复印拍号），初版把 null 当成“拍号错”，得到 `measure_meter_exact_total=1/3`；实际 LineResult 的有效拍号应从顶层/m1 明示 2/4 向后继承。核对 m2/m3 无显式改拍号后，只在新增评分器内改为“从初始/最后一条显式 time 向前继承有效拍号”，同时保留 `actual_explicit_time_in_measure_attributes` 与解析来源；新增单测用 m2/m3 `attributes=null` 的真实形状锁定继承，并把显式错拍号单列。修复后 m1/m2/m3 有效拍号 2/4 全对。未改产品代码、候选结果或真值，未作为产品缺陷编号；这是新增离线工具的本地口径问题。
- 当前真实结果仍用同一源码身份 `b3aadd62…bde5ed` 的 [p000-s04.json](artifacts/after-slice22/results/p000/p000-s04.json)（SHA-256 `05f3d5e1…a0ff7`）：**61 个候选音符、3 小节、0 休止、3 条 uncertainty**。真值 61 音全部命中：`pitch_exact=61/61`、`measure_exact=61/61`、`type/duration/dots/onset/voice/grace/tuplet` 各 **61/61**，七项节奏字段联合 **61/61**；48 个无连音 32nd、12 个八分三连音、1 个二分音符，声部 1 共 48 音、声部 2 共 13 音。三小节有效拍号均为 2/4（`meter_visible_in_crop=false`，仅继承/延续），顶层初始 2/4 也正确；无休止一致。3 条候选 uncertainty（`sem-curve-unresolved-001` 在 `n046`、`sem-time-inherited-001`、`sem-key-inherited-001`）全部仍计入 61 音分母，`n046` 的 tie/slur 仍为 null。机器评分见 [field-score-p000-s04-rhythm.json](artifacts/after-slice27/field-score-p000-s04-rhythm.json)（SHA-256 `b309df1f…a3e`）。这只证明 `p000-s04` 本段已裁定字段正确，**不是全字段准确率、整本准确率或 G-A 通过**。
- 新增 15 个纯评分器单测 [test_score_d053_s04_rhythm_truth.py](test_score_d053_s04_rhythm_truth.py) 全通过：61 音正例与全部七个节奏字段；错 `type`、`duration`、`onset`、`voice`、`grace`、`dots`、`tuplet` 分别计数；空 tuplet 与三连音 tuplet 同跑均精确；有理数等价；uncertainty 保留分母；错音高不能靠正确节奏掩盖；漏音仍留 61 分母；额外休止单列；m2/m3 `attributes=null` 继承有效拍号、显式错拍号与顶层初始错拍号分开计数；只覆盖 s04 并否认 G-A/验收。见 [scorer-unit-tests.log](artifacts/after-slice27/scorer-unit-tests.log)（15/15；SHA-256 `4f63b768…f280`）。
- [audit_d053_s04_rhythm_truth_slice.py](audit_d053_s04_rhythm_truth_slice.py) 不导入构建器/评分器，直接重读源图、盲读标注、旧固定真值、s01/s02/s03 真值、新真值、真实输出和报告并独立复算：**29/29** 通过。核验盲读只有节奏/声部/拍号证据、三小节无可见拍号、无休止、uncertainty `[1,1,2]` 与 m3 开口弧记载、61×7 真值逐项来自盲读、独立声部时钟与各小节 2 总量自洽、有效 2/4 只作明示继承/延续、候选身份锁与 worker、3 条 uncertainty 与 `sem-curve-unresolved-001` 保持、61/61 字段独立重算及 m2/m3 继承解析。见 [audit-rhythm-truth-slice.json](artifacts/after-slice27/audit-rhythm-truth-slice.json)（SHA-256 `ffed39b2…bbe2`）和 [validation-summary.json](artifacts/after-slice27/validation-summary.json)；本目录校验桶 [SHA256SUMS](artifacts/after-slice27/SHA256SUMS) 全部通过。

### 32.3 本轮边界与仍未关闭

- **产品源码、权重、阈值、契约、期望零改动**，因此未重跑真实识别、Python 产品套件、App JVM、CLI 或 iOS 编译；只实跑本段新增的 15 个评分器单测和 29 项独立审计。源码身份仍 `b3aadd62…bde5ed`，权重/params 哈希不变。复用的是同一最终身份的真实输出并重新独立评分，不冒充本轮重跑产品。
- **D-053 仍不能关闭**：本轮补齐了 p000 四系统 173/173 音的节奏/声部固定真值并逐字段对上，但这是单页四系统的部分字段评分；m3 开口弧仍明示 unresolved，tie/slur 未裁定，多音/和弦弧、低/长/开口弧、其余 tie/slur/tuplet 组合、真实同音高 tie 正例、以及最终模拟器/iPad 整本入口仍未完成。累计仍关闭 **23**、公开队列 **50**；D-053 仍唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。未新增独立产品缺陷编号；新增的仅是离线评分器的本地口径修复，覆盖限制继续记在 D-053 当前条。

**下一轮仍只继续 D-053**：核对 `p000-s04` m3 真实开口弧在后续真实页是否有可证续接端点，并把剩余多音/和弦弧、长/低/开口弧的真实证据补成可验证的窄门或明确保留未决；不开始 #06。

## 33. 第二十八段：真实和弦成员延音线由“曲线正下方唯一符头”窄门投影（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：在真实 `r5-s1-all` 彝族舞曲 `p004-s03` 的两列和弦中，解决下弧同时命中四个和弦成员而无法投影的问题；没有开始 #06，没有改模型权重、检测阈值、冻结契约或真值。**

### 33.1 真实 raw 证据：两条独立弧，四个和弦成员

- 真实系统图 [p004-s03.normalized.png](artifacts/after-slice28/raw-evidence/p004-s03.normalized.png)，2380×253，SHA-256 `14ca2517e75187198b91e7d87bbb6581c6767b1e759411d3fef699c38030f8a7`；源裁剪哈希由 [p004.manifest.json](artifacts/after-slice28/raw-evidence/p004.manifest.json) 与结果 `crop_sha256` 绑定。原始 detector 行归档于 [p004-s03.raw-adaptive.json](artifacts/after-slice28/raw-evidence/p004-s03.raw-adaptive.json)（`8ac2539e…b3ec`），原始归一化图局部见 [和弦双弧细节 6×](artifacts/after-slice28/raw-evidence/p004-s03-two-chord-ties-detail-6x.png) 与 [上下文 4×](artifacts/after-slice28/raw-evidence/p004-s03-two-chord-ties-context-4x.png)。
- raw 共 3 条 `curve`，其中两条紧邻和弦：上弧 conf `.994` `[2096.8,53.0,2125.4,62.0]`，下弧 conf `.997` `[2096.6,75.0,2126.1,85.2]`。m2 最后两列各为 A5＋E5：左列 `n052`(A5)/`n053`(E5)、右列 `n054`(A5)/`n055`(E5)；四者都为 `voice=1`、普通有音高音符、具体 `type/duration/onset`。
- 上弧按既有纵向带 ±8px 只命中 `n052/n054`；其符头顶 `y` 分别 `65.6/65.9`，距上弧下缘 `62.0` 为 `3.6/3.9px`，所以旧逻辑本就投影了 A5 tie `n052→n054`。下弧旧纵向带同时命中四事件（`n052/ n053 / n054 / n055`），旧逻辑因 `admits 4 vertically proximate events, not exactly two adjacent printed note columns` 整体不猜，留下 `sem-curve-unresolved-001`。
- 下弧实际位于两个 E5 符头正上方：`n053` 顶 `88.3` − 弧底 `85.2` = **3.1px**，`n055` 顶 `88.2` − 弧底 `85.2` = **3.0px**；同列上方的 A5 符头顶在弧底之上（`n052` −19.6px、`n054` −19.3px），不满足“曲线正下方 0–8px 的紧邻符头”。下弧的严格纵向命中恰好落在两个横向重叠的印刷列，每列恰 2 个成员。

### 33.2 窄门实现与边界

- `tools/local-pitch-detector/semantic_producer.py` 新增 `_curve_immediately_above_notehead` 与 `_narrow_chord_tie_pair_from_immediately_below_noteheads`，只在 `_project_curves` 纵向带命中 **>2** 时尝试收窄。必须同时满足：① 命中事件按 x 区间重叠恰分成 **2** 个印刷列且每列至少 2 个成员；② 每列**恰 1 个**普通有音高事件的符头顶位于曲线下缘 `0..8px`；③ 选中的两个事件写谱音高相同且都有具体 `voice/type/duration/onset`、无既有 tie/slur、同具体声部。随后所有既有校验原样继续：同小节、同声部、左右 onset 有序、无中间印刷列、同音高且前音 `onset+duration ==` 后音 `onset`。
- 只在这个显式收窄分支中，“中间印刷列”检查不再把 `start`/`stop` 同一印刷列的另一个和弦成员误算成第三列（不改任何正常双音边界下的旧检查）。不满足任一条时保持原来的未决/不投影原因，不把诊断文本变化扩散到其它系统。raw `curve` 仍是弧的唯一来源；不修改 raw 行、音高、时值、onset、声部、bbox、warning、模型权重或检测阈值。

### 33.3 真实 before / after、应用层与回归

- 同一最终身份 `1ba37dedea6660cf58f52b7d3185491d67597581c2e9429dba4a5875bd7388e7` 重跑 7 次真实 `recognition-cli local-detect`，共 **25** 个系统：全部 exit 0、stderr 空、结果绑定新身份；**25/25** 严格 LineResult 1.1 schema 通过。25 份旧真实输出对比 **24 份逐字节相同**，仅 `p004-s03` 变化。
- `p004-s03` 仍 2 小节/55 事件，ID 与顺序不变；唯一语义变化是 `n053.tie=None→{start:true,stop:false}`、`n055.tie=None→{start:false,stop:true}`，既有 `n052→n054` A5 tie 原样。第 2 小节 warning 不变（旧 A5 tie 已有该 warning），其余事件全部字段不变。uncertainties 3→2，只移除 `sem-curve-unresolved-001`，保留 `sem-time-derived-001` 与 `sem-key-fallback-001`。结果 [p004-s03.json](artifacts/after-slice28/results/p004/p004-s03.json)（SHA-256 `be80d428…f87f`）与旧 [before](artifacts/after-slice28/before/p004-s03.json)（`b3089fe9…171b`）。
- 新增真实输入 App JVM 回归 `realChordMemberTiesEnterProofreadingScoreAsTwoDistinctPairs`：真实 `p004-s03` 经 `NewRecognitionAdapter` 得到 55 个 recognized_notes、2 小节、55 个 Score 事件；恰 2 个 tie start/stop，分为两组不同 `tie_group_id`，音高 A5 与 E5 一一成对；校验无 TIE 错误。它验证的是真实 LineResult→MusicXML→Score 的应用层链路，不等于最终模拟器/iPad 整本入口。
- 测试：Python **75/75 OK**（新增 1 条：真实和弦形状双弧正例；第三列反例；异写谱音高反例；仍守同音高/声部/连续时钟等旧门）、App JVM **894/894**（112 files，新增 1）、CLI **29/29**、`:ios:app:compileKotlinIosSimulatorArm64` 成功；日志、测试结果与 [验证汇总](artifacts/after-slice28/validation-summary.json) 见 [after-slice28](artifacts/after-slice28/)。独立审计 [audit-chord-tie-slice.json](artifacts/after-slice28/audit-chord-tie-slice.json) 不导入生产者，重读旧/新输出、raw、归一化墨迹和测试报告，独立复算两列/四事件/0–8px 间隙/精确 delta：**17/17**；`acceptance_claimed=false`。
- 源码身份 `b3aadd62…bde5ed` → `1ba37ded…7388e7`，`lock.json` 与 App `LocalRecognitionHost.kt` 同值，权重/params 哈希未变。

### 33.4 仍未关闭

- **D-053 仍不能关闭**：本轮只补一种“曲线位于两列和弦同一成员符头正上方、0–8px 紧邻且同写谱音高”的 tie 窄门，不代表所有多音/和弦弧或全部 tie/slur 已识别。低/长/开口弧、跨小节/跨系统其他关系、其余 tie/slur/tuplet 组合、真实同音高 tie 独立盲读真值，以及最终模拟器/iPad 整本入口仍未完成。累计仍关闭 **23**、公开队列 **50**；D-053 仍唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。未新增独立产品缺陷编号。

**下一轮仍只继续 D-053**：继续核对 `r5-s1-all` 真实剩余未决曲线（例如 `p004-s03` 同类多音/和弦弧、低/长/开口及跨小节/跨系统候选），仅对可独立像素/原图复核且能保持 fail-closed 的一类补窄门；不开始 #06。

## 34. 第二十九段：真实 p005-s02/s03/s04 四条相邻小节同音高持续音跨小节延音线（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：对真实 `p005-s02/s03/s04` 中“符头下方弧线跨小节、纵向带恰接两个同音高持续音”的一类跨小节 tie 补窄门；没有开始 #06，没有改模型权重、检测阈值、冻结契约或期望。**

### 34.1 真实 raw 与图像证据：四条弧、八个端点在相邻小节

- 真实 S1 p005 四系统的原始 detector `raw-adaptive` 由真实适配器重跑并归档在 [raw-evidence](artifacts/after-slice29/raw-evidence/)；源 manifest 为同一 `r5-s1-all`，归一化图宽度均为 2380，`p005-s02/03/04` 高度分别为 251/267/293。三份 `raw-adaptive` 各含 3/2/4 条 `curve`，其中四条跨小节弧的 raw 框与置信度为：

| 系统 | 原始 `curve xyxy` | conf | 旧纵向带恰中的两端（同小节序） | 声部/写谱音高/两端时值 | 小节 |
|---|---:|---:|---|---|---|
| p005-s02 | `[553.5,192.5,1060.3,207.5]` | .924 | `n009`(m2)→`n015`(m3) | voice2 / A3 / half `2`，onset 0 | m2→m3 |
| p005-s02 | `[1413.4,191.7,1920.5,207.9]` | .940 | `n022`(m4)→`n028`(m5) | voice2 / A3 / half `2`，onset 0 | m4→m5 |
| p005-s03 | `[1026.2,207.0,1482.9,224.7]` | .959 | `n017`(m3)→`n023`(m4) | voice2 / A3 / half `2`，onset 0 | m3→m4 |
| p005-s04 | `[574.6,235.9,1136.0,249.5]` | .849 | `n008`(m2)→`n016`(m3) | voice2 / E3 / half `2`，onset 0 | m2→m3 |

- 四条弧都是符头下方、跨小节线的持续音连接：两端写谱音高相同、同一具体声部，起点为二分音符且 `onset+duration=0+2` 恰等于其完整小节时钟末尾 2；终点为下一相邻小节 onset 0 的二分音符。图像上弧从起始符头下缘延续到下一小节同高符头下缘，无附着第三符头。归一化图局部 3× 证据：[s02 m2→m3](artifacts/after-slice29/raw-evidence/p005-s02-m2-m3-tie-3x.png)、[s02 m4→m5](artifacts/after-slice29/raw-evidence/p005-s02-m4-m5-tie-3x.png)、[s03 m3→m4](artifacts/after-slice29/raw-evidence/p005-s03-m3-m4-tie-3x.png)、[s04 m2→m3](artifacts/after-slice29/raw-evidence/p005-s04-m2-m3-tie-3x.png)。
- 旧 `_project_curves` 的纵向带仍恰中这 2 个事件，但在 `start[0] != stop[0]` 时一律记 `raw curve spans more than one measure` 并拒绝。三份旧输出中共有 **4 条**这条跨度原因（p005-s02 两条、p005-s03 一条、p005-s04 一条）；其余“左侧开口、右侧开口、0/1/多纵向命中、重叠候选、端点无 onset”等旧未决仍保持。

### 34.2 窄门实现与边界

- `tools/local-pitch-detector/semantic_producer.py` 新增 `_adjacent_measure_tie_pair_is_complete(start, stop, measure_events)`，只在既有纵向带恰中两个事件时调用。通过必须同时满足：① `stop` 的 0-based 小节索引恰为 `start+1`，两者都处于有效小节；② 两端都是普通、非休止、非装饰、有写谱 `step/octave` 的有音高音符，同具体 `voice`，同写谱音高（含 `alter`），且两端均无既有 `tie/slur`；③ 两端都有具体 `onset/duration/type` 字符串并可解析有理数，两个 duration 都为正；④ 前音 `onset≥0`，后音 `onset=0`；⑤ 前音 `onset+duration` 严格等于该小节的 `_complete_measure_end`（全部非 grace 事件的完整时钟末端）。不满足任一条就保持旧的跨小节未决原因。
- 只有该 helper 全部通过时，才跳过原“跨小节一律拒绝”的原因，并跳过只适用于同一小节内从前音连续到后音的 `onset+duration==next onset` 判断；后续仍走同音高 tie 分支（前音 `tie start`、后音 `tie stop`，不写 slur）。既有同小节、多音/和弦、高弧、重叠 owner 等路径不变。本 helper 不凭空造 raw curve，不改 raw 行、音高、时值、onset、声部、bbox、confidence、slur、拍号/调号、模型权重、检测阈值或契约。
- `affected_ties` 对一条 tie 同时记起始/终止小节，因此 `tie_endpoints_projected_from_isolated_raw_curve_geometry` warning 在两端所在的两个小节都出现；旧同小节 tie 结果不受影响（同一索引集合）。

### 34.3 真实 before / after、应用层与回归

- 新源码身份 `64bea6e1310a870792a9fbf1f95e62ba85e3e44513abd731726b10919d54b09a` 下重跑 7 次真实 `recognition-cli local-detect`，共 **25** 系统：全部 exit 0、stderr 空、结果绑定新身份，**25/25** 严格 LineResult 1.1 schema 通过。25 份旧真实输出 **22 份逐字节相同**；仅 `p005-s02`、`p005-s03`、`p005-s04` 三份改变。
- `p005-s02` 仍 5 小节/32 事件，新增两对互补 tie：`n009→n015`（A3, m2→m3）与 `n022→n028`（A3, m4→m5）。`p005-s03` 仍 5 小节/35 事件，新增 `n017→n023`（A3, m3→m4）。`p005-s04` 仍 4 小节/29 事件，新增 `n008→n016`（E3, m2→m3）。三份事件 ID/顺序、音高、时值、onset、声部、bbox、confidence、slur 与其它小节属性全不变。
- warning 仅在受影响的 `p005-s02` m2–m5、`p005-s03` m3–m4、`p005-s04` m2–m3 各追加 `tie_endpoints_projected_from_isolated_raw_curve_geometry`；没有 warning 被删除。uncertainties 从 `5→3`（s02，移除两条跨度原因）、`5→4`（s03，移除一条跨度原因；剩余的曲线未决诊断因顺序编号从 `002→001`）、`6→5`（s04，移除一条跨度原因；后续未决诊断顺序编号 `003→002`、`004→003`）；除编号顺序外，其余 uncertainty 内容保持，未把任何其他未决吞掉。
- 新真实结果：[p005-s02.json](artifacts/after-slice29/results/p005/p005-s02.json)（SHA-256 `94a66cc7…47a9`，旧 `46d15d64…71bd`）、[p005-s03.json](artifacts/after-slice29/results/p005/p005-s03.json)（`816ee031…f70c`，旧 `39167e1c…1521`）、[p005-s04.json](artifacts/after-slice29/results/p005/p005-s04.json)（`2f76cb17…29a6`，旧 `fbfad13f…93f1`）。
- 新增真实输入 App JVM 回归 `realCrossBarlineTiesEnterProofreadingScoreAsAdjacentMeasurePairs`：真实 `p005-s02` 经 `NewRecognitionAdapter` 得 32 个 `recognized_notes`、5 小节、32 个 Score 事件；恰两对 tie start/stop，`tie_group_id` 两组不同，起音记在 `measure_index` 1、3，止音在 2、4，均为 A3、同组 MIDI 相同，无 TIE ERROR。它验证真实 LineResult→MusicXML→Score 的应用层链路，不等于最终模拟器/iPad 整本入口。
- 测试：Python **76/76 OK**（5 个文件，新增 1 条相邻小节 tie 正例及不同音高/前音未到小节末/后音非零 onset/跨声部/既有 tie/非相邻反例）、App JVM **895/895**（112 个文件，新增 1 条真实输入回归）、CLI **29/29**、`:ios:app:compileKotlinIosSimulatorArm64` 成功；见 [after-slice29](artifacts/after-slice29/)、[验证汇总](artifacts/after-slice29/validation-summary.json)、[Python 日志](artifacts/after-slice29/logs/python-unittest.log)、[Gradle 日志](artifacts/after-slice29/logs/gradle-app-cli-ios.log)。
- 独立审计 [audit-cross-bar-tie-slice.json](artifacts/after-slice29/audit-cross-bar-tie-slice.json) 不导入生产者，重读旧/新真实输出、三份 raw、归一化灰度图与测试报告，独立复算四条曲线的纵向命中/相邻小节/同音高同声部/完整小节时钟/仅 tie 字段 delta/warning 两端/uncertainty 多重集与 SHA：**15/15**；`acceptance_claimed=false`。源码身份 `1ba37ded…7388e7`→`64bea6e1…b09a`，`lock.json` 与 App `LocalRecognitionHost.kt` 同值，权重/params 哈希未变。

### 34.4 仍未关闭

- **D-053 仍不能关闭**：本轮只覆盖“符头下方、纵向带恰中两个事件、同小节两侧均为相邻小节、同写谱音高、前音恰到小节末、后音 onset0 的持续音 tie”窄类。其余多音/和弦弧、低/长/跨多小节/跨系统弧、其余 tie/slur/tuplet 组合、真实同音高 tie 的独立盲读真值，以及最终模拟器/iPad 整本入口仍未完成；`p005-s04` 右侧仍有一条开口弧，`p005-s02/s03` 的 0/1 命中与多列候选等旧未决也在。余下的公开曲线未决原因与数量见独立审计。累计仍关闭 **23**、公开队列 **50**；D-053 仍唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。未新增独立产品缺陷编号。

**下一轮仍只继续 D-053**：优先核对剩余“0 纵向命中但横向候选恰两列”和“1 纵向命中”的真实弧（如 p002-s04/p003-s01/p004-s04/p005-s01/p005-s03 等），只有原图/像素与端点证据能独立复核且不放松 fail-closed 时才补窄门；不开始 #06。

## 35. 第三十段：真实 p005-s04 高位三连梁三音组圆滑线投影（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：对真实 `r5-s1-all` 彝族舞曲 `p005-s04` 第3小节“符梁上方、整条 raw curve 覆盖三个连续音头”的一类多音圆滑线补窄门；没有开始 #06，没有改 raw、模型权重、检测阈值、冻结契约或期望。**

### 35.1 真实 raw 与图像证据：一条弧覆盖 A5–B5–A5 三个音头

- 真实归一化系统图 [p005-s04.normalized.png](artifacts/after-slice30/raw-evidence/p005-s04.normalized.png)，2380×293，SHA-256 `94c1d11a…fe4f4`；源裁剪哈希 `c5256cf9…df89` 同时绑定 [p005.manifest.json](artifacts/after-slice30/raw-evidence/p005.manifest.json) 与新旧两份结果。原始 detector 行 [p005-s04.raw-adaptive.json](artifacts/after-slice30/raw-evidence/p005-s04.raw-adaptive.json)，SHA-256 `8d3c94f3…539c82`。整图放大 [三音组上下文 4×](artifacts/after-slice30/raw-evidence/p005-s04-three-note-slur-wide-4x.png)，红框弧证据 [局部 3×](artifacts/after-slice30/raw-evidence/p005-s04-three-note-slur-raw-box-3x.png)。
- raw 共有 4 条 `curve`；目标整弧 conf `.756`、`xyxy=[1305.3,15.2,1386.4,26.1]`。旧纵向带（±8px）命中 **0**；按既有横向端点容差（±12px）恰命中 m3 的同一声部三列，没有第四列：

| 列 | 写谱音高/声部 | 时值类型 / duration / onset | 归一化像素 x0–x1；符头顶 y；中心 x | 旧状态 |
|---|---|---|---|---|
| n017 | A5 / voice 1 | 32nd / `1/8` / `1/2` | 1281.80–1302.80；95.40；1292.30 | slur/tie 均 null |
| n018 | B5 / voice 1 | 32nd / `1/8` / `5/8` | 1323.80–1345.70；88.50；1334.75 | slur/tie 均 null |
| n019 | A5 / voice 1 | 16th / `1/4` / `3/4` | 1368.00–1390.20；95.50；1379.10 | slur/tie 均 null |

- 弧底距三个符头顶最小净空 **62.400px**；弧宽 **81.1px** 对首尾音头中心距 **86.801px** 的覆盖率为 **93.432%**。raw 有一条 `beam` `[1131.2,30.3,1393.2,75.6]` 在整弧下方，同时覆盖整条弧和三个音头中心。三音写谱音高为 **A5–B5–A5**，中间的 B5 与两端均不同，证明该弧不能是一条同音高 tie；它是覆盖三个连续音头的 legato slur，应只由外层 n017 起、n019 止表示，中间 n018 不另写端点。
- 同一轮只读核对的另外两条“0 命中但有三个横向容差邻居”的 raw 弧（`p003-s01` m3 `[1693.1,22.5,1725.8,30.9]`、`p004-s04` m3 `[1839.7,42.8,1868.1,51.1]`）弧宽只覆盖外端中心距的 **51.3% / 45.9%**，实际只跨两音，第三个只是 12px 容差邻列，均不进入本窄门并保持原未决。`p005-s01/s03` 的 0/1 命中长弧和其余开口弧也保持不变。

### 35.2 窄门实现与边界

- `tools/local-pitch-detector/semantic_producer.py` 新增 `_high_three_column_legato_slur_is_complete`，只在既有纵向带命中 **0** 且横向容差恰接 **3** 个事件时尝试：三事件同小节、三个不同且从左到右的印刷列、同具体声部、普通非休止非装饰有谱音高、具体且可解析的 onset/duration/type、时值为正且 onset 严格递增、均无既有 tie/slur；整弧须在三音头之上至少既有 8px 垂直净空；弧宽至少覆盖首尾音头中心距的 **80%**；必须有一条 raw `beam` 位于弧下并横向覆盖整条弧及三个音头中心；中间音写谱音高须同时不同于两端音高。任何一条不满足都保持原来的 `admits 0 vertically proximate events` 未决。
- 只有该 helper 全部通过，才把三个横向候选的首/尾事件作为 `start/stop`，并仅在本分支允许中间列；因为中间异音高已排除 tie，本分支走既有 `legato` slur 输出（首 `start=true`、尾 `stop=true`），不改其它同音高 tie 分支。核验时还保留既有的“两列高弧”规则和旧三列反例：没有 raw beam 覆盖的三列弧形仍拒绝，因此不是把任意多列弧一概联想成圆滑线。
- 未改 raw 行、音高、时值、onset、声部、bbox、confidence、已有 tie、拍号/调号、模型权重或检测阈值。新增一条语义单测：真实形状 A5–B5–A5 三列高位弧正例只投影首尾 `legato`、中间保持 null；短弧覆盖不足、中音同音高、异声部、已有 slur 四种反例均保留未决。源码身份 `64bea6e1310a870792a9fbf1f95e62ba85e3e44513abd731726b10919d54b09a` → **`22d9db5b346e19235824afa0f50ea918c0c0dd02d852695c7ef6af958629d9cc`**，`lock.json` 与 App `LocalRecognitionHost.kt` 同值，权重/params 哈希未变。

### 35.3 真实 before / after、应用层与回归

- 新源码身份下重跑 7 次真实 `recognition-cli local-detect`，共 **25** 个系统：全部 exit 0、stderr 空、结果 SHA 与 stdout 记录一致并绑定最终身份；**25/25** 严格 LineResult 1.1 schema 通过（原始日志/结果见 [after-slice30](artifacts/after-slice30/)）。
- 25 份旧真实输出对比 **24 份逐字节相同**，仅 `p005-s04` 改变。该结果仍 **4 小节 / 29 事件**，ID/顺序、音高、时值、onset、声部、bbox、confidence、tie 与既有其它小节/事件逐项不变；唯一语义 delta 为 `n017.slur=None→{start:true,stop:false,kind:"legato"}` 与 `n019.slur=None→{start:false,stop:true,kind:"legato"}`，`n018.slur` 仍 null；没有任何 tie 被改。
- 仅第3小节 warnings 追加 `slur_endpoints_projected_from_isolated_raw_curve_geometry`，其余 warning/属性保持；`uncertainties` **5→4**，只移除 m3 的 `sem-curve-unresolved-002`（原因 `admits 0 vertically proximate events`），剩余开口弧、m1 派生拍号、key fallback 均保留，后续曲线未决编号 `003→002` 重新顺序化；没有吞掉另外两条曲线未决。
- 新结果 [p005-s04.json](artifacts/after-slice30/results/p005/p005-s04.json)（SHA-256 `112328f2…c0a8`），旧结果 [before/p005-s04.json](artifacts/after-slice30/before/p005/p005-s04.json)；全套真实 before/after 与运行日志在 [after-slice30](artifacts/after-slice30/)。新增真实输入 App JVM 回归 `realHighRawCurveOverThreeBeamedNotesEntersProofreadingAsOneOuterLegatoSlur`：真实 `p005-s04` 经 `NewRecognitionAdapter` 得 29 个 `recognized_notes`、4 小节、29 个 Score 事件；`proof.score.slurs.size=1`、kind `LEGATO`，只有 2 个端点事件带 `slur_ids`；这验证真实 LineResult→MusicXML→Score 的应用层链路，不等于最终模拟器/iPad 整本入口。

### 35.4 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品检测器单测 | **77/77 OK**（新增 1 条三列高位弧单测含 4 类反例） | [python-unittest.log](artifacts/after-slice30/logs/python-unittest.log) |
| 真实 `local-detect` | 7 次 / **25 系统**全部 exit 0、stderr 空、身份与 stdout/文件哈希绑定；严格 schema **25/25** | [logs](artifacts/after-slice30/logs/)、[results](artifacts/after-slice30/results/) |
| 真实回归 | **24/25 份旧输出逐字节同**，仅 `p005-s04` 变；只增一条三音组 legato，其它字段保持 | [验证汇总](artifacts/after-slice30/validation-summary.json) |
| App JVM / CLI | **896/896**（112 个测试类，0 失败/错误/跳过；含新增真实输入回归）、**29/29**（8 类）；iOS 模拟器目标编译 **BUILD SUCCESSFUL** | [Gradle 日志](artifacts/after-slice30/logs/gradle-app-cli-ios.log)、[验证汇总](artifacts/after-slice30/validation-summary.json) |
| 独立审计 | **20/20**；不导入生产者，重读 raw/归一化图头、新旧输出与日志，独立复算纵向 0 命中、横向三列、三音中心/覆盖 93.432%/净空 62.400px/beam 与仅外端 slur delta；`acceptance_claimed=false` | [审计报告](artifacts/after-slice30/audit-three-note-slur-slice.json) |

- **D-053 仍不能关闭**：本轮只覆盖“高位、整条 raw arc、恰跨三列、同小节同声部、raw beam 覆盖、中间写谱音高不同于两端”的一条多音圆滑线；它不是通用的三音弧规则，更不代表所有多音/和弦弧、低/长/开口弧、跨小节/跨系统关系、其它 tie/slur/tuplet 已识别。真实同音高 tie 的独立盲读真值、最终模拟器/iPad 整本入口仍未完成；累计仍关闭 **23**、公开队列 **50**，D-053 仍唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒没有同一最终包实测，未宣称达标。未新增独立缺陷编号。

**下一轮仍只继续 D-053**：继续核对真实剩余未决曲线，优先处理 `p005-s01→s02`、`p005-s03→s04`、`p000-s04→p001-s01` 这类左右开口弧的跨系统配对证据，以及 `p003-s01/p004-s04` 两个容差邻列导致的 0 命中短弧；只有原图/像素、端点和节奏证据能独立复核且不放松 fail-closed 时才补窄门，否则保留明确未决；不开始 #06。

## 36. 第三十一段：真实 p003-s01 / p004-s04 高位短弧只附着三列中的前两框（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：对两条真实高位短弧补同一窄门——旧纵向带 0 命中、横向 ±12px 因第三列仅落在容差内而有 3 个候选，但 raw 弧框实际只附着前两个印刷框。没有开始 #06，没有改 raw、模型权重、检测阈值、冻结契约或期望。**

### 36.1 真实 raw 与图像证据：容差第三列不是弧的附着列

- `p003-s01`：归一化图 [2380×340](artifacts/after-slice31/raw-evidence/p003-s01.normalized.png)（SHA-256 `4df665f0…80985`），raw-adaptive 3 条 curve；目标 raw curve conf `.596`、`[1693.1,22.5,1725.8,30.9]`。[弧框与前两框/第三框标注 4×](artifacts/after-slice31/raw-evidence/p003-s01-two-of-three-arc-4x.png)。
- `p004-s04`：归一化图 [2380×286](artifacts/after-slice31/raw-evidence/p004-s04.normalized.png)（SHA-256 `09603a39…199308`），raw-adaptive 4 条 curve；目标 raw curve conf `.167`、`[1839.7,42.8,1868.1,51.1]`。[弧框与前两框/第三框标注 4×](artifacts/after-slice31/raw-evidence/p004-s04-two-of-three-arc-4x.png)。

| 真实系统 | 前两列（本轮投影 D6–B5 / A5–G5） | 第三列（只进入 ±12px 宽容差） | raw 弧与附着证据 |
|---|---|---|---|
| `p003-s01` m3 | `n031` D6 32nd/`1/8`/onset`1`，`n032` B5 32nd/`1/8`/`9/8`；同 voice1、无既有 tie/slur | `n033` A5 16th/`1/4`/`5/4`；框 x=1737.000，离 raw 弧右缘 11.2px，超出 2px 附着边距 | raw 弧框按 2px 只交 `n031`/`n032` 两框，不交 `n033`；弧宽 32.7 ≤ 前两框宽之和 44.599；弧底距三音头最小净空 55.800px；raw beam `.423 [1694.4,36.2,1890.3,77.9]` 横跨两框并延伸至弧底以下 |
| `p004-s04` m3 | `n033` A5 32nd/`1/8`/onset`11/8`，`n034` G5 32nd/`1/8`/`3/2`；同 voice1、无既有 tie/slur | `n035` D5 16th/`1/4`/`13/8`；框 x=1878.701，离 raw 弧右缘 10.6px，超出 2px 附着边距 | raw 弧框按 2px 只交 `n033`/`n034` 两框，不交 `n035`；弧宽 28.4 ≤ 前两框宽之和 43.502；弧底距三音头最小净空 59.400px；raw beam `.877 [1700.4,43.6,1910.8,96.7]` 横跨两框并延伸至弧底以下 |

- 两条 raw 弧的纵向带命中均为 **0**，±12px 横向候选均为同小节、同 voice1 的 3 个有序印刷列；两侧前两音写谱音高不同（D6–B5、A5–G5），故不是同音高 tie。第三列只在 12px 宽容差内，raw 框按 2px 附着边距不与其相交。
- 原始 detector 行归档：[p003-s01.raw-adaptive.json](artifacts/after-slice31/raw-evidence/p003-s01.raw-adaptive.json)（SHA-256 `53060cf3…d42e7`）、[p004-s04.raw-adaptive.json](artifacts/after-slice31/raw-evidence/p004-s04.raw-adaptive.json)（SHA-256 `beb3ca17…1d004`）；[p003 manifest](artifacts/after-slice31/raw-evidence/p003.manifest.json)、[p004 manifest](artifacts/after-slice31/raw-evidence/p004.manifest.json) 与新旧输出绑定的 crop SHA-256 分别一致。两个归一化图逐字节等于此前归档版本。

### 36.2 窄门实现与边界

- `tools/local-pitch-detector/semantic_producer.py` 新增 `_high_first_pair_of_three_tolerance_columns_is_complete`，只在既有纵向带命中 **0** 且宽横向候选恰 **3** 时尝试。要求三列同小节、全部为普通非休止非装饰有谱音高、同具体声部、节奏字段具体且为正有理、三列 onset 严格递增、均无既有 tie/slur；raw 弧框按 `2px` 附着边距必须恰交前两框且不交第三框，前两框写谱音高不同；弧底高于三音头至少 `8px`，弧宽不超过前两框宽度之和；必须有一条 raw beam 横跨前两框并延伸至弧底以下。
- 仅该 helper 全部通过时，才把前两框交给既有两端校验并走不同音高的 `legato` 输出；第三框不写 slur 端点。若第三框也附着、弧宽超过前两框宽度之和、缺 beam、前两音同音高、异声部或已有 tie/slur，均保持旧“0 纵向命中”未决，不把它猜成三音弧或 tie。既有 `p005-s04` 三音组宽弧仍由旧 `_high_three_column_legato_slur_is_complete` 处理，未改两列高位弧规则或其它反例；原合成 `short_arc` 负例保持未投影。
- 未改 raw 行、音高、时值、onset、声部、bbox、confidence、拍号/调号、已有 tie/slur、模型权重或检测阈值。新增语义单测覆盖正例和“第三框也附着 / 前两音同高 / 异声部 / 缺 beam / 已有 slur / 弧宽超过两框宽之和”六类反例。源码身份 `22d9db5b346e19235824afa0f50ea918c0c0dd02d852695c7ef6af958629d9cc` → **`d56f4029449da3ad2950c230ca13a2b2488cffa2c583bf6e6a50939d6bc2a1ad`**，`lock.json` 与 App `LocalRecognitionHost.kt` 同值，权重/params 哈希未变。

### 36.3 真实 before / after、应用层与回归

- 新身份下重跑 7 次真实 `recognition-cli local-detect`，共 **25** 系统：全部 exit 0、stderr 空、结果 SHA 与 stdout 记录一致并绑定最终身份；**25/25** 严格 LineResult 1.1 schema 通过。原始日志/结果见 [after-slice31](artifacts/after-slice31/)。
- 25 份旧真实输出对比 **23 份逐字节相同**，仅 `p003-s01`、`p004-s04` 改变。`p003-s01` 仍 **4 小节 / 47 事件**，只新增 `n031` start / `n032` stop 的互补 LEGATO slur，`n033.slur` 仍 null；仅 m3 追加 `slur_endpoints_projected_from_isolated_raw_curve_geometry`，`uncertainties` **3→2**，只移除 m3 的 `sem-curve-unresolved-001`（原因 `admits 0 vertically proximate events`），其余拍号/调号未决保持。
- `p004-s04` 仍 **4 小节 / 46 事件**，只新增 `n033` start / `n034` stop 的互补 LEGATO slur，`n035.slur` 仍 null；m3 原本已有一条别的 slur 投影 warning，因此 warning 集合保持，`uncertainties` **3→2**，也只移除 m3 的零纵向命中弧。两系统其余事件 ID/顺序、音高、时值、onset、声部、bbox、confidence、tie 与其它小节逐项不变。结果 [p003-s01.json](artifacts/after-slice31/results/p003/p003-s01.json)（SHA-256 `c006f020…dfa97`）、[p004-s04.json](artifacts/after-slice31/results/p004/p004-s04.json)（SHA-256 `e1759095…23798b`），旧结果在 [before](artifacts/after-slice31/before/)。
- 新增真实输入 App JVM 回归 `realShortHighPairSlursEnterProofreadingScore`：两份真实 LineResult 经 `NewRecognitionAdapter` 分别得到 p003-s01 **47 音/4 小节/4 条 LEGATO/8 个端点事件带 slur_ids**，p004-s04 **46 音/4 小节/5 条 LEGATO/10 个端点事件带 slur_ids**；这是真实 LineResult→MusicXML→Score 的应用层链路，不等于最终模拟器/iPad 整本入口。

### 36.4 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品检测器单测 | **78/78 OK**（新增 1 条两框高位短弧单测含 6 类反例） | [python-unittest.log](artifacts/after-slice31/logs/python-unittest.log) |
| 真实 `local-detect` | 7 次 / **25 系统**全部 exit 0、stderr 空、身份与 stdout/文件哈希绑定；严格 schema **25/25** | [logs](artifacts/after-slice31/logs/)、[results](artifacts/after-slice31/results/) |
| 真实回归 | **23/25 份旧输出逐字节同**，仅 `p003-s01`/`p004-s04` 变；各只增一对前两列 legato slur，其它字段保持 | [验证汇总](artifacts/after-slice31/validation-summary.json) |
| App JVM / CLI | **897/897**（112 个测试类，0 失败/错误/跳过；含新增真实输入回归）、**29/29**（8 类）；iOS 模拟器目标编译 **BUILD SUCCESSFUL** | [Gradle 日志](artifacts/after-slice31/logs/gradle-app-cli-ios.log)、[验证汇总](artifacts/after-slice31/validation-summary.json) |
| 独立审计 | **32/32**；不导入生产者，重读 raw/归一化图头、新旧输出与日志，独立复算 0 纵向、3 横向、2px 附着、弧宽/净空/beam 与两个系统的精确 slur delta；`acceptance_claimed=false` | [审计报告](artifacts/after-slice31/audit-two-of-three-slur-slice.json) |

- **D-053 仍不能关闭**：本轮只覆盖“高位、raw 弧框按 2px 只附着三列中的前两框、同小节同声部、具体节奏、raw beam 横跨、前两音异音高”的两条短弧；不是通用多音弧规则，也不代表所有多音/和弦、低/长/开口、跨小节/跨系统关系或其余 tie/slur/tuplet 已识别。真实同音高 tie 独立盲读真值、最终模拟器/iPad 整本入口仍未完成；累计仍关闭 **23**、公开队列 **50**，D-053 仍唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒没有同一最终包实测，未宣称达标。未新增独立缺陷编号。

**下一轮仍只继续 D-053**：继续核对真实剩余未决曲线，优先处理 `p005-s01→s02`、`p005-s03→s04`、`p000-s04→p001-s01` 这类左右开口长弧的跨系统配对证据，以及 `p005-s01/s03` 的 0/1 纵向命中候选；只有原图/像素、端点和节奏证据能独立复核且不放松 fail-closed 时才补窄门，否则保留明确未决；不开始 #06。

## 37. 第三十二段：真实 p005 同页相邻系统两条低音 A3 延音跨界配对（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：把 `p005-s01→p005-s02`、`p005-s03→p005-s04` 两组同页相邻系统低音 A3 延音线接起来；没有开始 #06，也没有改 raw、模型权重、检测阈值、冻结契约或真值。**

### 37.1 真实 raw 与原图证据：左右两半是同一低音持续音，不是单侧猜配

- 四系统是真实 `r5-s1-all` 彝族舞曲 `p005` 同一物理页的四个系统（manifest `page_index=5`、`source.file_hash=36f29a89…0b1`；四系统 `crop_sha256` 均绑定同一源页）。真实归一化图与 detector 行归档在 [after-slice32/raw-evidence](artifacts/after-slice32/raw-evidence/)，整页边界弧对照见 [p005 同页跨系统弧 3×](artifacts/after-slice32/raw-evidence/p005-cross-system-boundary-arcs-3x.png)。
- `p005-s01`（2380×340，SHA-256 `56213edc…61ba`）：最后小节 m4 raw 框 `[1918.2,133.4,2364.5,190.4]`；目标 raw curve conf `.98` `[2010.1,228.7,2362.7,245.2]` 完全在小节框下方，右端距小节框右缘 1.8px。旧纵向带按 ±8px 只有 `n042` 一个命中，但旧右开口条件要求 `curve[0] < note.x1` 且 `curve[2] >= measure.right`，该弧起点在 `n042` 检测框右缘右侧 0.2px，所以旧输出只报泛化“1 个纵向命中”，不命名端点。
- `p005-s03`（2380×267，SHA-256 `95308fed…2c`）：最后小节 m5 raw 框 `[1901.2,112.7,2356.6,171.4]`；目标 raw curve conf `.974` `[1977.6,205.3,2359.6,226.8]` 完全在小节框下方，右端越出小节框 3.0px；其左端在 `n031` 检测框右缘右侧 12.4px，只比既有 ±12px 水平容差多 0.4px，旧纵向带因而报 0 命中。
- 两条弧在各自最后小节的全部事件中，纵向带命中的都**恰是**低音声部 `voice=2` 的 `A3` 二分音符：`p005-s01/n042`（onset `0`、duration `2`、type `half`）和 `p005-s03/n031`（同）；两系统该小节由上下声部共同补出的完整时值末尾均为 `2`，两个低音都在 `0+2=2` 恰好收满该小节，且没有既有 tie/slur。弧起点均在对应音符检测框右缘后 0–14px（实测 0.2px / 12.4px），既非长弧穿过多个低音，也非异声部或休止/装饰音。
- 右侧对端本来就有真实入左开口证据：`p005-s02`（2380×251，SHA-256 `2ede98cd…a1d`）m1 raw curve conf `.99` `[100.9,163.2,170.1,174.3]`，纵向带恰中断在 `voice=2` 的 `A3` 二分音符 `n002`（onset `0`、duration `2`、type `half`）；`p005-s04`（2380×293，SHA-256 `94c1d11a…f4f4`）m1 raw curve conf `.989` `[100.6,186.2,171.0,196.2]` 同理恰中断在 `voice=2` 的 `A3` 二分音符 `n002`。两条入左弧都从音符列左侧进入、终点在 `n002` 检测框右缘以内；两端写谱音高 A3、同检测器声部 `2`、同写谱时钟，才允许配对。raw 行与 normalized 图逐字节等于 `after-slice29` 真捕获；raw hash 分别为 `2b7f7bb0…526c`、`8f16ce11…8db7`、`22353713…8bb9`、`8d3c94f3…9c82`。

**因此本轮补的是上述两条低音长弧的“单侧右开口端点命名 + 同页相邻系统成对”，不是开放所有低/长/开口弧，也不是把单侧曲线直接写成 tie。**

### 37.2 窄门实现与边界

- Python `tools/local-pitch-detector/semantic_producer.py` 新增 `_below_staff_outgoing_single_note_candidate`：只在原纵向命中 0/1、目标弧位于最后小节且整条在小节框下方、弧右端距小节右框不超过 4px、最后小节全部事件中纵向带恰一个命中时尝试。该事件必须是有谱普通音符、具体声部与 onset/duration/type、无既有 tie/slur、onset+duration 恰等于完整小节末尾、弧左端在音符框右缘 `[-2, +14]px`；仅返回一个右开口 hint，不改事件，也不直接写 tie。它不会把 `p005-s04` 高位 A5 末弧误当此低音窄类（该弧不符下方单音条件，仍保留原“1 个纵向命中”未决）。
- App 侧新增 `SystemBoundaryCurveHint` 与 `OmrCrossPageTieResolver.resolveWithinPage`：按原系统行序及合并后小节计数，仅在相邻系统的系统界上要求恰好一个 outgoing 与一个 incoming、两端同书写音高+MIDI、同检测器声部、左音 `onset+duration == measure.duration_ticks`、右音 `onset_tick==0` 且都有正时值、两端均无既有 tie/slur；通过才写互补 tie（`xsys-tie-1-2`、`xsys-tie-3-4`），不改音高、时值、onset、bbox、Score 小节编号或既有关系。任一条件不满足原样返回。
- `NewRecognitionAdapter.toProofreadingPage` 在把整页所有系统合成一个 Score 后调用页内 resolver，并把页内中间系统 hint 消费掉；仅首行 incoming / 末行 outgoing 留给既有跨页 `resolve`，避免把同页中间系统误当物理页边界。未改冻结 `LineResult` schema、MusicXML 契约、模型/权重/阈值、既有 tie/slur 投影规则；源码身份 `d56f4029…2a1ad` → **`e7c9eb6047d399cd7b025eb08b2ecfed5dd9d935194fe720f56d6253c69759da`**，`lock.json` 与 App `LocalRecognitionHost.kt` 同值，权重/params 哈希不变。

### 37.3 真实 before / after、应用层与回归

- 新身份下重跑 7 次真实 `recognition-cli local-detect`，共 **25 系统**：全部 exit 0、stderr 空、结果 SHA 与 stdout 一致并绑定最终身份；**25/25** 严格 LineResult 1.1 schema 通过。日志、结果见 [after-slice32](artifacts/after-slice32/)。
- **23/25 份旧输出逐字节相同**；仅 `p005-s01`、`p005-s03` 变化。两系统均 **0 个事件/小节字段变化**（`measures` 数组逐项相同），唯一变化是原 `sem-curve-unresolved-001`：`event_id` 由 `null` 变为 `n042` / `n031`，reason 由“1 个/0 个纵向命中”变为已命名的“在最后小节收满并离开右边界、仍需外部续接、未断言为 tie/slur”。uncertainties 数量保持 `p005-s01: 3→3`、`p005-s03: 4→4`，非曲线未决（低置信休止/拍号/调号 fallback）全部保留；`p005-s01` 结果 [json](artifacts/after-slice32/results/p005/p005-s01.json)，`p005-s03` [json](artifacts/after-slice32/results/p005/p005-s03.json)。`p005-s02`、`p005-s04` 及全部其它 21 份旧结果逐字节不变；`p005-s04` 高位末弧仍是一个纵向命中的未决缺失证据，没有被本轮窄门吞掉。
- 新增 Python 单测覆盖两类正例（弧左端重叠音符右缘 0.2px 与超出既有容差 0.4px）及“右端未到边界 / 弧不在小节框下方 / 低音未收满完整小节 / 第二个纵向命中 / 已有 tie”五类反例，输出均为右开口 hint 而不写单侧 tie/slur。共 **79/79** Python OK。
- 新增 `OmrCrossPageTiesTest.adjacentSystemsOnOnePagePairOnceOnlyWithUniqueReversedBoundaryEvidence`：合成两系统同页 Score 唯一反向 hint→恰一条互补 tie，并拒绝错音高、错声部、重复 hint、错误小节计数。
- 新增真实输入 App JVM 回归 `realP005FourSystemsPairTwoSamePageBoundaryTiesWithoutLeakingInnerHints`：把 `after-slice32` 四份真实 LineResult 经 `NewRecognitionAdapter` 合为同一页 Score，得到 **142 音 / 18 小节**；四个既有同系统 tie 对与两条新同页跨系统 A3 tie 对共 **6 个 tie_start / 6 个 tie_stop**，`xsys-tie-1-2` 落在 m4→m5（分数小节索引 3→4，源 `s01/n042→s02/n002`）、`xsys-tie-3-4` 落在 m14→m15（索引 13→14，源 `s03/n031→s04/n002`），既有 **4 条 LEGATO slur** 不变，无 TIE 结构错误；页内中间系统 hint 未泄漏给跨页 resolver（该页 `boundaryCurveHints` 为空）。此为真实 LineResult→Score 的应用层 JVM 回归，不等于最终模拟器/iPad 整本入口。

### 37.4 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品检测器单测 | **79/79 OK**（新增 1 条右开口窄门单测，含 2 正例/5 反例） | [python-unittest.log](artifacts/after-slice32/logs/python-unittest.log) |
| 真实 `local-detect` | 7 次 / **25 系统**全部 exit 0、stderr 空、身份与 stdout/文件哈希绑定；严格 schema **25/25** | [logs](artifacts/after-slice32/logs/)、[results](artifacts/after-slice32/results/) |
| 真实回归 | **23/25 份旧输出逐字节同**，仅 `p005-s01`/`p005-s03` 变；各只把一条旧未决曲线命名为右开口端点，事件/小节逐项不变 | [验证汇总](artifacts/after-slice32/validation-summary.json)、[raw-evidence](artifacts/after-slice32/raw-evidence/) |
| App JVM / CLI | **899/899**（112 个测试类，0 失败/错误/跳过；含两条新增回归）、**29/29**（8 类）；iOS 模拟器目标编译 **BUILD SUCCESSFUL** | [Gradle 日志](artifacts/after-slice32/logs/gradle-app-cli-ios.log)、[验证汇总](artifacts/after-slice32/validation-summary.json) |
| 独立审计 | **40/40**；不导入生产者，独立重读 raw/归一化图头、四系统新旧输出、日志、JUnit、身份锁；复算两条右开口的“小节框下方、右缘≤4px、最后小节唯一纵向命中、完整小节时钟、音符框后0–14px”、两条入左、音高/声部配对及精确输出 delta；`acceptance_claimed=false` | [审计报告](artifacts/after-slice32/audit-system-boundary-tie-slice.json) |

- **D-053 仍不能关闭**：本轮只覆盖“同页相邻系统、符头下方、整条低音弧位于小节框下方、右缘≤4px、最后小节恰一个完整收满的同音高音符、且下一系统已有唯一反向开口端点”的两条 A3 tie；不是通用跨系统/跨页弧规则，也不代表多音/和弦弧、高位开口、其它低/长/跨小节弧或其余 tie/slur/tuplet 已识别。`p005-s04` 高位末弧、`p002-s04` 多纵命中/缺 onset、`p001-s03/s04` onset 顺序未决等仍在；固定独立真值逐字段评分、最终模拟器/iPad 整本入口仍未做。累计仍关闭 **23**、公开队列 **50**；D-053 仍唯一 running，不能开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。未新增独立缺陷编号。

**下一轮仍只继续 D-053**：先核对 `p005-s04` 高位 A5 右开口弧与真实下一篇 `p006` 的入左证据，以及 `p002-s04` 的 4 个纵向命中/缺 onset 真曲线；只有原图/像素、端点和节奏证据能独立复核且不放松 fail-closed 时才补窄门，否则保留明确未决；随后继续其余 tie/slur/tuplet、固定独立真值逐字段评分与最终模拟器/iPad 整本入口。不开始 #06。

## 38. 第三十三段：p005→p006 跨页高位 A5 延音配对与双梁像素节奏校正（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：核对并接通真实 `p005-s04 → p006-s01` 的 A5 右开口/左入弧；没有开始 #06，没有改 raw、模型权重、检测置信度、冻结契约或独立真值。**

### 38.1 真实证据、根因与窄门

- 真实 `r5-s1-all` 的下一页 `p006` 四个系统由不传 truth 的真实 v13 适配器得到 raw，均归一化 2380px、存于 [raw-evidence](artifacts/after-slice33/raw-evidence/)；`p006-s01` 为 2380×291，SHA-256 `5ad4f0ae…425`、raw `7b7fe694…339`。同源 `p005-s04` 为 293px 高，raw `8d3c94f3…539c82`。
- `p005-s04` m4 最后高音 A5 `n029` 的 raw curve `[2246.0,114.2,2362.6,128.5]` `.998` **在符头下方 3.0px**，从符头盒右缘后 2.2px 起笔并向右离系统。真正的下一页 `p006-s01` m1 首个 A5 `n001`（quarter，voice2，onset0）的 raw curve `[104.8,95.4,168.7,104.8]` `.992` **在符头正上方 2.8px**，从左进入并止于该单列。两端书写音高均为 A5/MIDI81，均无既有 tie/slur。原图/放大及 raw/归一化图均在上述 raw-evidence。
- **先发现并修正的节奏根因（同一 D-053）**：`p005-s04` m4 原把 `n026` 报 `32nd/1/8`，使该声部合计 15/8 少于 2/4。核真实归一化灰度图，在 n026 stem 侧列恰有 **两条**分离的水平符梁（不是三条）；所以它是 `16th/1/4`，随后 `n027/n028/n029` onset 依次为 `3/4,1,3/2`，末 A5 真正收于时钟 2。新增 `_beam_layer_note_types` 仅对可验证的 raw `note_32nd`（无点/倚音、恰一高置信 beam 全在符头之上、stem 侧 5 列中≥3 暗像素恰有 2 个连续段）投影 `16th`，不改 raw、阈值或置信度。同一像素证据还纠正 `p002-s01` `n019/n041`（原 raw .543/.539）及 `p004-s04` `n008`（原 raw .671）；`p004-s04` 不再声称由有误时值推导的 15/32，明示退回 `4/4` fallback 与 `sem-time-fallback-001`，不声称真实拍号。`p000-s03` 的同类短音最终由既有三连音算术拥有，故不重复加梁修正 warning。
- Python 新增 `_immediately_below_notehead_outgoing_single_note_candidate`：仅最后小节、横纵恰一命中、普通有音高且具体 voice/type/onset/duration、无既有 tie/slur、曲线全在符头下方 0–8px、符头后 0–4px 起笔、距最后小节右缘≤12px、`onset+duration==完整小节末端` 时，把 `n029` 写为**右开口边界 hint**（`sem-curve-unresolved-002` event_id null→n029），仍不写 tie/slur。高音入左单端点 reason 明示 `immediately above this notehead`，App 据此记录 `BoundaryCurveNoteheadSide.ABOVE/BELOW`。
- App 新增该内部侧别枚举并通过 `SystemBoundaryCurveHint/BoundaryCurveHint` 传播；`OmrCrossPageTieResolver.resolve` 原同检测器 voice 门保留，**只在**左 hint= BELOW、右 hint= ABOVE、相邻页各恰一反向开口、同书写音高/MIDI、左端收于小节时钟且右端 onset0、无既有 tie/slur 时，允许跨页检测器局部 voice token 翻转（真实 p005 `n029` voice1 stem-up → p006 `n001` voice2 stem-down 的同一 A5），写一条互补 `xpage-tie-1-2`，不改任何音符/时值/onset/voice/bbox/confidence。页内同系统 resolver 仍严格同 voice，未放宽。

### 38.2 实测、回归与仍未关闭

- 最终源码身份 `e7c9eb60…59da`→**`dafa3953f99921523a33fec3182a95eb5c5edab6806784f8748119e7b562d02a`**，`lock.json` 与 App 常量同值；权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。8 次真实 `local-detect`（r5 p000–p006 七页 + D-050 scan72 p003）**29/29 系统** exit0、stderr 空、stdout 身份/每系统结果 SHA 与文件核对全绑定；严格 `line-result/1.1` schema **29/29**。
- 与上一段 25 份旧输出比：**22 份逐字节相同**，仅 `p002-s01`、`p004-s04`、`p005-s04` 变。`p005-s04` 仍 29 事件/4 小节/4 uncertainty；仅 `n026` type/duration 与 `n027–n029` onset 变化，全部音高/声部/bbox/confidence/tie/slur 与旧相同；`n029` 只成为未决出左 hint。`p002-s01` 仍45事件/4小节，仅 n019/n041 及其后 onset；`p004-s04` 仍46事件/4小节，仅 n008 及后 onset、拍号显式退回 fallback；其余输出（含新增 p006 的另三系统）未改。新增 p006 的四个真实 LineResult：40/42/44/40 事件、16 小节、152 音符。
- App JVM 新增公共单测 `oppositeNoteheadSidesAllowCrossPageTieAcrossLocalVoiceTokenFlip`（反例含缺/同侧）与真实两页回归 `realP005S04HighA5OutgoingPairsWithP006S01IncomingAcrossPageBoundary`：p005 页 1 个 outgoing hint、p006 页 1 个 incoming hint；合本前 `n029→n001` 仅写一对 A5 tie、组 `xpage-tie-1-2`，p005 的 7 个 tie_start 与全部其它关系保留，合本后无 TIE ERROR。旧同页两条 A3 边界回归仍通过。Python **81/81**、App JVM **901/901**（112 文件，0失败/错误/跳过）、CLI **29/29**（8 文件）、`:ios:app:compileKotlinIosSimulatorArm64` **BUILD SUCCESSFUL**；[独立审计 **117/117**](artifacts/after-slice33/audit-high-cross-page-tie-slice.json) 不导入生产者，重读新旧结果/raw/灰度图逐列复算四条双梁、精确 delta、身份与测试日志，第二次异路径输出逐字节相同，`acceptance_claimed=false`。见 [验证汇总](artifacts/after-slice33/validation-summary.json)、[独立审计脚本](audit_d053_high_cross_page_tie_slice.py)、[原图局部](artifacts/after-slice33/raw-evidence/p005-s04-m4-original-hd.png)。
- **D-053 仍不能关闭**：本轮只接通这一条跨页 A5、只纠正同一像素模式的四个32分音符；仍缺独立固定真值的完整逐字段评分、p002-s04 多命中/缺 onset、其余多音/和弦/低/长/开口/跨小节/跨页曲线与其余 tie/slur/tuplet/附点/节奏/声部组合、最终模拟器/iPad 整本入口。累计仍关闭 **23**、公开队列 **50**，D-053 仍唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。未新增独立缺陷编号。

**下一轮仍只继续 D-053**：取 `p002-s04` 的真实 raw/归一化图核对两个未决（`sem-curve-unresolved-001` 端点缺 onset、`-002` 4 个纵向命中）；同时复核 `p004-s04` 拍号退回 fallback 后的真实拍号证据是否可独立恢复；只有原始像素、端点和节奏证据能独立复核且不放松 fail-closed 时才补窄门，否则保留明确未决。不开始 #06。

## 39. 第三十四段：真实和弦符梁三连音恢复与 p002-s04 两条 E6/G5 延音线（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：先补 `p002-s04` 的一个真实小节框缺口及其右小节整组和弦三连音，再让两条 U 形下弯弧各按像素与几何唯一选中 E6、G5；同一完整和弦符梁模式也纠正 `p001-s01` m4 的 24 个三连音成员。没有开始 #06，没有改模型权重、检测阈值、冻结契约或真值。**

### 39.1 真实 raw 与图像证据：单框越界、四个三列和弦梁、两条 U 形下弯弧

- `p002-s04` 真实归一化图 [2380×267](artifacts/after-slice34/raw-evidence/p002-s04.normalized.png)（SHA-256 `db2f55dc…7657`；源 manifest [p002](artifacts/after-slice34/raw-evidence/p002.manifest.json) 绑定 crop `5ec7124e…55fa`）。真实 raw [p002-s04.raw-adaptive.json](artifacts/after-slice34/raw-evidence/p002-s04.raw-adaptive.json)（`b0f9caea…9f92`）只报 **1 个** measure 框 `[-49.3,132.2,1313.1,197.0]`，却有 **3 条**小节线，中心 `30.3 / 1234.6 / 2364.8`。旧框左边覆盖开线，右边越过中线 **79.5px**，又在终点前 **1051.7px**，因此旧辅助只会在“框右缘距中线≤20px、恰余两线”时补尾框，完全匹配不到，75 个事件全落在一个小节。
- 右小节真实有 **4 条高置信 raw beam**（conf `.983/.984/.986/.996`，x 分别 `1291.7–1381.9`、`1419.9–1506.8`、`1549.8–1641.2`、`1682.4–1771.1`），每条按既有 ±16px 横差不松不紧恰跨 **3 个不同候选同-onset列**；每列是两个音头（E6＋G5 的重复二音和弦，前两列有时为其他上声部音），故一条梁有 **6 个 notehead、3 个时间成员**，旧三连音辅助按成员数==3计数会把它误当两个组而放弃。右小节高置信 `tupletNum` 恰 **4 个**（x中心约1338/1464/1597/1727，y≈49–71），每个印面3字都在唯一一条梁的横向范围内、梁上方约80px。原始4条梁都完全在图内，且均有一一对应的印刷3。详见 [右端弧/和弦细节5×](artifacts/after-slice34/raw-evidence/curves-detail.png) 与 [上下文3×](artifacts/after-slice34/raw-evidence/curves-context.png)。
- `p002-s04` 右小节两条真实 raw `curve`：上弧 `.998 [1788.0,106.8,1819.6,117.1]`、下弧 `.991 [1787.1,141.5,1820.5,153.5]`。旧纵向带 ±8px 各命中 **4** 个事件（末组最后一列的 E6/G5 与终止和弦的 E6/G5），旧窄门只接受“音头顶在弧底下方0..8px”的下成员，几何上会把上弧归给 G5；两条真实弧在归一化灰度下均为**中间更低、两端更高**的 U 形（曲线上每个x取暗像素 `<128` 的 y均值，按三等份列求均值）：上弧 33列、中心均值减两端均值 **+5.35px**，下弧35列、**+1.57px**；作为形状对照，已评审的 `p004-s03` 两弧为 **−0.65 / −2.93px**（上拱）。所以必须以像素弓向区分“位于上成员下方的下弯”与“位于下成员上方的上拱”，不能只凭垂直距离。
- 以弧顶 y 减各音头框底 y：上弧对两列 E6 均为 **7.1px**，对两列 G5 均为负（音头延伸到弧顶下）；下弧对终止列 G5 为 **3.2px**，对前一列 G5 为 **3.7px**，对两 E6 为 **41.8px**。每列恰一个候选在 `0..8px`，且弓向向下，因此两弧分别唯一属于 E6、G5。两列所选写谱音高各自相同（E6/E6、G5/G5），与两弧下弯的排版一致；不是同音高 G5 的双重 tie，也没有借用邻列或其他声部。
- `p001-s01` 的旧归档 raw 与归一化图（2380×268，SHA-256 `95038999…5c9`、raw `a506ad7b…fc44`）显示同完整模式：m4 有4条高置信梁各跨3个二音和弦列，各有一个印刷3（conf .943–.994），全小节24音、单声部1；旧输出写16th/`1/4`且 total 3 quarters、无 tuplet，是错的。像素 [p001 m4 2×](artifacts/after-slice34/raw-evidence/p001-s01-m4-2x.png) 实看就是四组三连弓法的重复和弦列，每组3列占1/2 quarter，四组合2 quarters。

### 39.2 窄门实现与边界

- Python `tools/local-pitch-detector/semantic_producer.py` 新增 `_recover_trailing_measure_box_after_overshoot`：只在已有恰 **1** 个 raw measure框、raw小节线恰 **3** 条、`opening<middle<closing`、框起点不超过开线+2且距开线≤120px、框右缘越过中线至少4px且未到终线前24px、越线量小于中线至终线宽度的1/4时，补一个 `[middle, frame.y0, closing, frame.y1]` 尾框。原框保留，重叠区事件由既有“包含框取较窄者”规则归到新框；不改 raw/阈值。该 warning为 `missing_trailing_measure_frame_recovered_after_raw_frame_overshoot`。
- 新增 `_reconcile_beamed_chord_triplets`：只在完整 measure 具备至少3组、每候选列至少2音、全部事件 kind=note且无休止/grace/dots/既有tie-slur-tuplet、同一具体声部；对measure内每条 conf≥.5 的 raw beam 按 ±16px恰取3个不同候选同-onset列（`candidate.group`），每个6-member梁所有成员都有唯一 raw note row、raw dots/grace无、同一受支持名义时值；measure内所有 conf≥.5 的 `tupletNum` 都必须横向属于唯一一条梁、与梁垂直距离≤120px，且每条梁恰一label；所有梁名义时值类别一致；不在任何梁内的列也必须已各自有具体同声部时值，且按“一列推进一次声部时钟”算的完整总时值为正且各声部一致。所有校验完成后才把梁成员投影为该名义type、duration=名义×2/3、`tuplet={actual:3,normal:2}`、dots0/gracefalse/同voice；不推导拍号、不改其他列或raw。调用点放在统一时值派生之前，并在受影响measure重算onset；warning是 `beamed_chord_triplet_durations_reconciled_from_printed_3_and_unique_three_column_beams`。`p002-s04` m1目前不满足（只有部分梁≥.5且5个缺行），保持未变。
- 新增 `_curve_immediately_below_notehead`（`0 ≤ 弧top − 音头bottom ≤ 8px`）、`_curve_bow_direction_from_pixels`（标准化8-bit灰度，弧raw框内每列暗像素<128取y均值，需≥12有墨列，三等份均值：中心−两端≥+0.5为downward、≤−0.5为upward，否则None；尺寸不符/缺图/库不可用即None）与 `_narrow_chord_pair_immediately_below_from_downward_bow`。仅当旧纵带命中>2、像素弓向确为downward、命中按x恰归两印刷列且每列≥2成员、每列恰一成员符合下缘0..8px、两端同写谱音高/具体声部/具体节奏/无既有tie或slur时，收窄为两端。`_project_curves` 先试新下弯规则，失败才回旧上拱规则；因此 p004-s03 两个上拱短弧仍由旧路径选下成员，行为不变；p002-s04两U形弧走新路径选上/下各自成员。后续同音高、同声部、同小节、连续onset仍需全过。
- 未改 raw 行、模型/权重/检测阈值/置信度/bbox/音高/voice/冻结契约/期望；源码身份 `dafa3953…d02a`→**`f6a8e7926eb09c3161e5dd6468814cd0b882ae2728753fab876e1eb27250cbdf`**，`lock.json` 与 App `LocalRecognitionHost.kt` 同值，权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。

### 39.3 真实 before / after、应用层与回归

- 新身份下跑8次真实 `recognition-cli local-detect`（r5 p000–p006 + D-050），共 **29/29系统** exit0、stderr空、stdout身份/权重/params与每系统结果SHA/事件数/小节数/uncertainty数全绑定；严格 `line-result/1.1` schema **29/29**。原始8份stdout/stderr/exit与全部结果在 [after-slice34](artifacts/after-slice34/)，before为[上一段29份真实输出的逐字节副本](artifacts/after-slice34/before/)（仅对比时把旧目录 r5-p001 对应到新 p001，未改旧证据）。
- 与上一段比 **27/29份逐字节相同**，仅 `p002/p002-s04.json`、`p001/p001-s01.json` 变。`p002-s04`：小节 **1→2**，事件仍75、ID集合相同，按新框为 **[49,26]**；只改变右半26事件的 `onset`、其中24个三连梁成员 `duration 1/8→1/12` 并新增 `tuplet3:2`、4端点 `tie`；音高/alter/octave/bbox/confidence/voice/type及左半49事件全部字段不变。右小节24个符梁成员全部 `32nd / 1/12 / tuplet3:2 / voice1`，按12个时间列 onsets `0,1/12,1/6,1/4,1/3,5/12,1/2,7/12,2/3,3/4,5/6,11/12` 每列2个同时发声音；末 `n074 E6`、`n075 G5` 为 `quarter/1`、onset1，收于2。两延长音为唯一的4个tie字段：`n072→n074`（E6）、`n073→n075`（G5）各一对互补 start/stop，各起于11/12+1/12恰好接1；无slur。右小节warning新增和弦三连音、补尾框、延音线三项并保留派生拍号/调号未盲认；uncertainties **11→9**，恰移除两条 `sem-curve-unresolved-*`，5条缺raw行、越框休止、时间/调号未决与原u035全保留。新结果 [p002-s04.json](artifacts/after-slice34/results/p002/p002-s04.json)（SHA-256 `fc2f7cdd…cf09`）。
- `p002-s04` **左小节仍不能用于App**：45/49事件的onset仍为null，5个缺raw行（G5 `n005/n011/n029/n035/n041`）的duration/voice仍为null；`NewRecognitionAdapter.toProofreadingPage` 仍按真入口拒绝（`新识别事件 p002-s04/n022 缺少可解析 onset，拒绝合成占位谱`），测试显式锁定该 fail-closed，不宣称整系统可用。右小节2条tie的语义正确只由真实LineResult与独立审计验证，待左小节证据补齐后再做整线App回归。
- `p001-s01`：仍4小节63事件、ID/其它小节全字段不变；仅m4的24个 `duration 1/4→1/6`、新增24个 `tuplet3:2`、22个 `onset` 校正（每三连音首列0/1/2/3的6音本来就在0,1/2,1,3/2，未变）；type保持16th，tie/slur全null，旧5个review/1条dropped-accidental/1条rest-low-confidence/1条rest-outside/1条incoming-curve未决全保留。因四小节各声部均完整收于2，top `time` 由 `4/4 fallback` 改为 **派生2/4**；`sem-time-fallback-001` 改 `sem-time-derived-001`，依旧不是印面拍号读取。新增真实LineResult→MusicXML→Score JVM回归：m4全24音进Score，24个 `duration_tick=80`、总63事件中62 recognized notes、4小节、末小节无tie/slur；iOS模拟器目标编译通过。证据 [p001-s01.json](artifacts/after-slice34/results/p001/p001-s01.json)（`2fc3b7b3…62e0`）。

### 39.4 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品检测器单测 | **84/84 OK**（新增3条：单框越界补尾框正反；真实形状三列×二音和弦梁三连音及缺label反例；U形选上成员/arch选下成员的像素弓向正反） | [python-unittest.log](artifacts/after-slice34/logs/python-unittest.log) |
| 真实 `local-detect` | 8次 / **29系统**全部exit0、stderr空、身份/权重/params与结果SHA绑定；严格schema **29/29** | [logs](artifacts/after-slice34/logs/)、[results](artifacts/after-slice34/results/)、[schema报告](artifacts/after-slice34/schema-validation.json) |
| 真实回归 | **27/29份逐字节同**，仅p002-s04、p001-s01变（上面精确delta）；原始输入/归一化/raw/图像证据归档 | [验证汇总](artifacts/after-slice34/validation-summary.json)、[raw-evidence](artifacts/after-slice34/raw-evidence/) |
| App JVM / CLI | **902/902**（112测试类，0失败/错误/跳过；新增真实输入回归1条）、**29/29**（8类）；iOS模拟器目标编译 **BUILD SUCCESSFUL** | [Gradle日志](artifacts/after-slice34/logs/gradle-app-cli-ios.log)、[验证汇总](artifacts/after-slice34/validation-summary.json) |
| 独立审计 | **25/25**；不导入生产者；用标准库独立解码8-bit灰度PNG，重读raw/旧新输出/日志/JUnit/身份锁，复算1框3线回补、4梁×3列×6符头×1印刷3、24三连音时长/onset/2条tie、U形弧中心偏置+5.35/+1.57px、下缘间隙0..8px唯一选成员、p001精确delta与未决保留；`acceptance_claimed=false` | [审计脚本](audit_d053_chord_triplet_slice.py)、[审计报告](artifacts/after-slice34/audit-chord-triplet-slice.json) |

- **D-053 仍不能关闭**：本轮只补全 `p002-s04` 右小节的真实和弦三连音与两条tie，并修正 `p001-s01` m4 同模式；`p002-s04` 左小节5缺raw行/45 null onset仍在，App整线仍拒绝合成。其余多音/和弦/低/长/开口/跨小节/跨页弧、其余 tie/slur/tuplet/附点/节奏/声部组合、独立固定真值完整逐字段评分、最终模拟器/iPad整本入口仍未完成。累计仍关闭 **23**、公开队列 **50**，D-053仍唯一running，不开始#06；G-A严格>99%与G-B单页≤10.0秒仍无同一最终包实测，未宣称达标。未新增独立缺陷编号。

**下一轮仍只继续 D-053**：优先补 `p002-s04` 左小节未决——真实5个缺raw行的G5与已检出上成员组成可见二音和弦列（同一onset候选组、水平框重叠、共享高/低置信raw beam），先以同列唯一确定上成员复制名义时值/voice并保留原缺行uncertainty；再以完整八组和弦梁的逐组印刷3/梁像素独立证据恢复48个三连音成员及低音half的时钟（不能降置信门槛或猜拍号）。成功前App继续fail-closed；随后核对 `p004-s04` 真实拍号证据与其余关系。不开始 #06。

## 40. 第三十五段：真实 p002-s04 左小节五个缺行和弦成员由同列上成员与八组像素三梁恢复（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：恢复 `p002-s04` 左小节 5 个缺 raw 行的 G5 和弦成员及全小节 48 个三连音成员，使该真实整线首次通过 App 的逐谱校对适配。没有开始 #06，没有改 raw、模型权重、全局检测阈值、冻结契约或真值。**

### 40.1 真实 raw、同列兄弟与像素三梁证据

- 真实 `r5-s1-all` `p002-s04` 归一化和 raw 与上一段同源逐字节相同，归档并绑定 crop `5ec7124e…55fa`：[归一化图](artifacts/after-slice35/raw-evidence/p002-s04.normalized.png)（2380×267，SHA-256 `db2f55dc…7657`）、[raw-adaptive](artifacts/after-slice35/raw-evidence/p002-s04.raw-adaptive.json)（`b0f9caea…9f92`）、[manifest](artifacts/after-slice35/raw-evidence/p002.manifest.json)。本轮保存的前语义候选切片：[p002-s04.candidates-sys4.json](artifacts/after-slice35/raw-evidence/p002-s04.candidates-sys4.json)（75 个候选，`a36e3e16…742a`；只用于核验 `group` 同 onset 列关系，不作 LineResult 或真值）。
- 左小节 49 个事件对应 24 个候选同 onset 列：第 0 列有 D6/G5 两个上声部音和独立 D4 half 低音，第 1–23 列各两个和弦音（共 48 个高音区成员）；右小节另有 26 事件，未变。左小节 raw 只有 44 个 note 行，**恰好** 5 个 G5 候选没有 raw note 行：`n005`、`n011`、`n029`、`n035`、`n041`。每个缺行与其同列唯一 raw 上成员成对：`n004(D6)`、`n010(D6)`、`n028(C6)`、`n034(D6)`、`n040(C6)`；五对水平重叠均为 **1.000**、写谱音高不同、符头纵向净空 **14.5/14.2/6.5/13.3/6.4px**。五个上成员 raw 均为 `note_32nd`、带具体 `voice_slot=1`、无点/倚音；其余 43 个和弦成员也各有唯一同条件 raw 行。独立低音 `n003` 是 raw `note_half`、voice `2`、onset `0`、duration `2`。
- 左小节 raw 有 12 个 `beam` 行，其中 8 个完整框各自在归一化灰度中显示 **恰 3 条**连续水平梁条（单条高 5–9px，梁间 5–9px，长暗段覆盖框宽≥85%），而另 4 个是一梁碎片（各只含 1 条）。8 个完整框的 x 范围、raw conf 和像素实测三梁区间（归一化 y）如下；其中 7 个 raw conf<0.50，但本轮**没有改置信门槛**，只在下面的完整八组和弦窄门内以像素作为独立证据：

| 组 | raw beam x 范围 | raw conf | 三条水平梁的 y 区间 |
|---|---|---:|---|
| 1 | 181.0–274.3 | 0.324 | 40–47 / 55–61 / 71–75 |
| 2 | 312.3–400.6 | 0.164 | 40–47 / 55–61 / 71–75 |
| 3 | 444.6–532.0 | 0.435 | 40–47 / 54–61 / 71–75 |
| 4 | 576.4–662.7 | 0.186 | 34–39 / 48–53 / 62–70 |
| 5 | 704.7–788.1 | 0.529 | 48–53 / 62–69 / 76–84 |
| 6 | 834.8–919.7 | 0.297 | 40–47 / 54–61 / 71–75 |
| 7 | 963.3–1047.8 | 0.499 | 48–53 / 62–70 / 76–84 |
| 8 | 1092.0–1179.6 | 0.124 | 40–47 / 55–61 / 71–75 |

- 按既有 `±16px` 梁横向容差，8 个完整框各自恰覆盖 3 个连续二音和弦列，8 组无重叠地覆盖全部 24 列。左小节 8 个高置信 `tupletNum`（conf .737–.998，x中心 231.7/356.9/490.6/622.4/747.2/878.3/1009.2/1137.9）每个都恰落在唯一梁框内且在纵向 120px 内，一一对应。原图局部 [左小节八组三梁 2×](artifacts/after-slice35/raw-evidence/p002-s04-left-eight-groups-2x.png)。

### 40.2 窄门实现与边界

- Python `tools/local-pitch-detector/semantic_producer.py` 新增 `_pixel_verified_three_bar_beam_boxes`：对框内灰度逐行取最长连续暗段（阈值 <128），只接受恰 3 条近满宽（≥85%）水平暗条、各高 3–12px 且间隔≥3px 的 raw beam 框；缺图/尺寸不符/一或二梁/四条以上/形状过矮或过高全部拒绝。新增 `_reconcile_chord_triplets_with_missing_sibling_and_beam_ink`，仅在完整措配时更新：
  - 该小节必须恰有 48 个和弦成员、24 个同候选 `group` 的两音列，全部非缺行和弦成员为同一具体声部、同一 raw 名义 `32nd`、无点/倚音；另外恰有一个独立具体时值 `half`/2 的异声部低音，且低音和不能由本窄门改写；
  - 至少一个和弦成员缺 raw 行；每个缺行必须在其两音列里有且仅有一个 raw 上成员、同列候选 group、与上成员水平重叠≥80%、写谱音高不同且符头分离；只有这时才由这一唯一同列兄弟复制名义 `32nd` 与具体声部；
  - 必须恰有 8 个像素验证的三梁框、8 个高置信印刷 `3` 各属于唯一框、8 框各跨 3 个连续列并覆盖全部 24 列一次；
  - 24 列各一个三连音时值 `1/12` 合 `2`，必须恰等于独立低音 `half` 的 `duration=2`；不猜、不改顶层拍号；
  - 全部成立后才把 48 个和弦成员写为 `type=32nd`、`duration=1/12`、`tuplet={actual:3,normal:2}`、统一原高音声部 `1`、无点/无倚音，调用方重排 onset。5 条 `sem-missing-*` 保留为 `missing_evidence`，只把原因改为“缺原始行；同列 raw 上成员与八组像素三梁/每梁印刷3确立时长、声部与 3:2；原行仍缺”；其它未决原样保留。任一条件不成立则整个小节不更新，绝不全量降门槛。
- 该实现不改 raw 行、音高、bbox、confidence、已有 tie/slur、模型权重、params、全局阈值或冻结契约。新增 `BEAMED_CHORD_TRIPLET_SIBLING_AND_BEAM_INK_WARNING`，并在原 `BEAMED_CHORD_TRIPLET_WARNING` 之上追加到该小节；源码身份 `f6a8e792…cbdf` → **`4765005a5a0f9508fa0041056e426248714196331b9ba66b002c785241023561`**，`lock.json` 与 App `LocalRecognitionHost.kt` 同值，权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。

### 40.3 真实 before / after 与 App 逐谱校对

- 新身份下跑 8 次真实 `recognition-cli local-detect`（r5 p000–p006 + D-050 scan72 p003），共 **29/29 系统** exit0、stderr 空；stdout 的 source/weights/params、每系统结果 SHA/事件数/小节数/uncertainty 数与文件全部一致；严格 `line-result/1.1` schema **29/29**。日志/结果见 [logs](artifacts/after-slice35/logs/)、[results](artifacts/after-slice35/results/)、[schema 报告](artifacts/after-slice35/schema-validation.json)。
- 与上一段 29 份真实输出比 **28/29 逐字节相同**，仅 `p002/p002-s04.json` 变（SHA-256 `87ea3f0e…46f7`）：仍 2 小节 75 事件、ID 集相同，**[49,26]** 不变，右小节整数组逐项完全相同。左小节 49 事件现全部有具体 type/duration/voice/onset；48 个和弦音全为 `32nd / 1/12 / tuplet 3:2 / voice 1`，按 24 列 onsets 为 `0,1/12,1/6,…,23/12` 每列两音同时起；D4 低音 `half/2/voice2/onset0` 未变；每声部独立合计均收于 2。仅允许字段变化：`duration 48`、`tuplet 48`、`onset 46`、`type 5`、`voice 5`；全部 75 事件的音高/bbox/confidence/声部（原有者）/tie/slur 等其它字段不变。左小节仅新增两条上述 warning；uncertainties **9→9**，5 条缺行证据保留只改原因，另 4 条未决逐项不变。结果 [p002-s04.json](artifacts/after-slice35/results/p002/p002-s04.json)。
- 新增真实输入 App JVM 回归 `realP002S04MissingChordMembersRecoverAndWholeLineEntersProofreadingScore`：同一真实整线经 `NewRecognitionAdapter.toProofreadingPage` 不再拒绝，得到 **75 recognized notes / 2 小节**；m1 49 事件含 48 个 `duration_tick=40` 三连音和弦音与 1 个 `duration_tick=960` 的低音 half；整页含 72 个 tick40、2 个 tick480、1 个 tick960，m2 两条 tie 各有 2 个互补端点，`ScoreSemantics.validate` 无 TIE ERROR。此为真实 LineResult→MusicXML→Score 的应用层 JVM 验证，**不等于最终模拟器/iPad 整本入口**。

### 40.4 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品检测器单测 | **85/85 OK**（新增 1 条：8 组三梁/8 个印刷3/缺 5 行正例，及缺 label、缺一梁、同列两个都缺行三类反例） | [python-unittest.log](artifacts/after-slice35/logs/python-unittest.log) |
| 真实 `local-detect` | 8 次 / **29 系统**全部 exit0、stderr 空、新身份/weights/params 与每系统结果 SHA 绑定；严格 schema **29/29** | [logs](artifacts/after-slice35/logs/)、[results](artifacts/after-slice35/results/)、[schema 报告](artifacts/after-slice35/schema-validation.json) |
| 真实回归 | **28/29 份旧输出逐字节同**，仅 p002-s04 变；精确字段 delta 与未决保留见上 | [验证汇总](artifacts/after-slice35/validation-summary.json) |
| App JVM / CLI | **903/903**（112 测试类，0 失败/错误/跳过；新增真实整线回归 1 条）、**29/29**（8 类）；iOS 模拟器目标编译 **BUILD SUCCESSFUL** | [Gradle 日志](artifacts/after-slice35/logs/gradle-app-cli-ios.log)、[验证汇总](artifacts/after-slice35/validation-summary.json) |
| 独立审计 | **22/22**；不导入生产者，用标准库独立解码 PNG，重读 raw/候选切片/旧新输出/日志/JUnit/身份锁，复算 24 列与五对同列兄弟、12 个 raw beam 框的 8 个三梁/4 个一梁碎片、8 个印刷3 一一归属、24 列覆盖、精确 delta 与 App 测试；`acceptance_claimed=false` | [审计脚本](audit_d053_chord_missing_sibling_slice.py)、[审计报告](artifacts/after-slice35/audit-chord-missing-sibling-slice.json) |

- **D-053 仍不能关闭**：本轮只覆盖 `p002-s04` 左小节这一完整八组二音和弦梁三连音及同列缺行恢复，右小节与其它系统未增新能力；其它多音/和弦/低/长/开口/跨小节/跨页弧，其余 tie/slur/tuplet/附点/节奏/声部组合，`p004-s04` 等真实拍号/调号 fallback、固定独立真值完整逐字段评分、最终模拟器/iPad 整本入口仍未完成。累计仍关闭 **23**、公开队列 **50**；D-053 仍唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。未新增独立缺陷编号。

**下一轮仍只继续 D-053**：先核对 `p004-s04` 在双梁像素修正后退回 4/4 fallback 的真实拍号证据，并逐项核对剩余系统的真实未决曲线与关系；只有原图/像素、端点和节奏证据可独立复核且不放松 fail-closed 才补窄门，否则保留明确未决。A-P、D-053 验收与 G-A/G-B 均未完成，不开始 #06。

## 41. 第三十六段：真实 p004-s04 三个低位 stem=both 伪32分音符按双梁像素纠正，四小节统一收于2并显式派生2/4（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：先核对 `p004-s04` 退回 4/4 fallback 的真实证据，再把低位 `stem_dir=both` 的 raw `note_32nd` 接入既有“恰一高置信符梁、恰两条像素梁”窄门。没有开始 #06，没有改 raw、模型权重、全局检测阈值、冻结契约或真值。**

### 41.1 真实 raw 与像素证据

- 真实 `r5-s1-all` 彝族舞曲 `p004-s04` 的原裁图和归一化图与此前同源逐字节相同：[归一化图](artifacts/after-slice36/raw-evidence/p004-s04.normalized.png)（2380×286，SHA-256 `09603a39…9308`）、[raw-adaptive](artifacts/after-slice36/raw-evidence/p004-s04.raw-adaptive.json)（`beb3ca17…d004`）、[manifest](artifacts/after-slice36/raw-evidence/p004.manifest.json)（`bb0157be…dcf1`，`crop_sha256=b2e30070…12a7`）。源 PDF 为 `彝族舞曲（杨雪霏版）.pdf`，SHA-256 `36f29a89…0b1`，`p004` 是第5页；[该页四个系统左缘实看](artifacts/after-slice36/raw-evidence/p004-page5-four-system-openings.png)只见谱号/小节号，未见印刷拍号，raw 中也没有拍号行。因此本轮**不声称读到印刷拍号**，最终状态仍是带 warning 的派生候选。
- 真实 p004-s04 在 raw 中有 **3 个**低位 `note_32nd` 的 `stem_dir` 为 `both`：`n013`（conf .914，bbox `[865.6,214.4,887.5,230.6]`）、`n024`（.780，`[1442.8,214.6,1466.2,230.5]`）、`n036`（.774，`[2020.2,214.5,2042.8,230.5]`）。三者各自在右缘列 `x=888/1466/2043` 上，恰有一个位于符头上方的高置信 raw beam 覆盖：`[885.4,56.5,1073.2,91.3]`（.998）、`[1463.1,56.2,1651.3,91.4]`（.978）、`[2041.1,77.1,2161.4,114.7]`（.995）。
- 在上述列各取 x±2 共5列、灰度 `<128` 记暗，沿梁框纵向实测均**恰有两条**连续暗梁（不是三条）：`n013` 为行69–76高8px、83–91高9px；`n024` 为69–75高7px、83–90高8px；`n036` 为91–98高8px、105–112高8px。真实图局部见 [三个低位双梁 3×](artifacts/after-slice36/raw-evidence/p004-s04-stem-both-two-bar-context-3x.png)，独立复算记录见 [像素证据](artifacts/after-slice36/raw-evidence/p004-s04-stem-both-pixel-evidence.json)。
- 修正前 p004-s04 仍是 46 个事件/4 小节（`[12,11,12,11]`），但各小节最晚声部末端为 `[2, 15/8, 15/8, 15/8]`，不满足统一小节总量，故顶层为 `4/4` fallback 与 `sem-time-fallback-001`。把这三个有直接像素反证的音符改为 `16th/1/4` 后，四小节末端均为 **2 个四分音符**；由既有“无印刷拍号且所有完整小节总量相等”规则才得到 **2/4 派生候选**，仍保留 `time_signature_derived_from_uniform_detected_durations_not_printed` 与 `sem-time-derived-001`，没有把它冒充印刷拍号。

### 41.2 窄门实现与边界

- 既有 `_beam_layer_note_types` 只处理 `stem_dir=up/down`；本轮为真实观察到的低位 `both` 分支增加 `x = int(round(box[2]))`（右缘stem列）。其它前置/后置门完全不变：仍须高置信 raw `note_32nd`、无附点/倚音、恰一个高置信 raw beam 完全在符头上方并覆盖该列，像素列在梁框高度内**恰两段**且每段高≥2px，才投影为 `16th`；1梁、3梁、无覆盖、非32nd、无图等全部保持原值。`up` 的右缘-2、`down` 的左缘+2、`both` 的右缘均显式限定，候选来源没有只针对某个 system_id 或文件名的特判。
- Python 既有单测 `test_two_visible_beam_bars_reconcile_raw_32nd_to_16th_only` 补入 `stem_dir=both` 正例及 one-bar/three-bar 反例。生产代码未改 raw、音高、bbox、confidence、已有关系或顶层默认值；仅将确认的双梁音符投影为16分后，由原有完整小节算术与统一总量派生规则自然得到后续 onset 与拍号状态。源码身份 `4765005a…3561` → **`6fdbcfd43ede9349800e908129407adad43a324a33cc3cae2621a7242cb0809c`**，`lock.json` 与 App `LocalRecognitionHost.kt` 同值，权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。

### 41.3 真实 before / after、其他同模式系统与 App 回归

- 新身份下 8 次真实 `recognition-cli local-detect`（r5 p000–p006 + D-050 scan72 p003）共 **29/29 系统** exit0、stderr 空，stdout 的 source/weights/params、每系统结果 SHA/事件数/小节数/uncertainty 数全部与文件一致；严格 `line-result/1.1` schema **29/29**（[日志](artifacts/after-slice36/logs/)、[结果](artifacts/after-slice36/results/)、[schema 报告](artifacts/after-slice36/schema-validation.json)）。
- 与第三十五段 29 份真实输出比 **24/29 逐字节相同**，恰 5 个系统变化。`p004/p004-s04.json` 仍 **4 小节 / 46 事件**、ID 集相同，仍为 `[12,11,12,11]`；仅 `n013/n024/n036` 的 `type 32nd→16th`、`duration 1/8→1/4`，以及其后 **31** 个 onset 各向后平移 `1/8`；其余事件字段、slur/tie、bbox、confidence、音高、声部与音序全不变。4 小节末端 `[2,15/8,15/8,15/8] → [2,2,2,2]`；顶层 time `4/4 fallback → 2/4 派生`，每小节 warning 由 fallback 改为 derived，受影响的 m2–m4 追加 `short_note_duration_reconciled_from_two_pixel_beam_layers_not_raw_32nd`。uncertainties `2→2`：仅 `sem-time-fallback-001` 变为 `sem-time-derived-001`，`sem-key-fallback-001` 与曲线/关系未决均保留。结果 [p004-s04.json](artifacts/after-slice36/results/p004/p004-s04.json)。
- 同一窄门在旧29份受跟踪结果中还纠正 4 个系统，共新增纠正 5 个 raw 音符、72 个后续 onset（全库共 8 音/82 onset）：

| 系统 | 被纠正 raw 音符（32nd/1/8→16th/1/4） | 后续 onset 平移 `+1/8` 数 | 顶层拍号 before→after |
|---|---|---:|---|
| p002-s01 | n023 | 10 | 4/4 fallback→2/4 派生 |
| p002-s02 | n001、n024 | 21 | 4/4 fallback→2/4 派生 |
| p003-s01 | n013 | 10 | 4/4 fallback→4/4 fallback（m1末端仍15/8，不满足统一总量，不派生） |
| p004-s04 | n013、n024、n036 | 31 | 4/4 fallback→2/4 派生 |
| p005-s01 | n013 | 10 | 4/4 fallback→2/4 派生 |

- 新增真实输入 App JVM 回归 `realP004S04StemBothTwoBarLowNotesDeriveTwoFourForAllMeasures`：整条新 LineResult 经 `NewRecognitionAdapter.toProofreadingPage` 得 **46 recognized notes / 4 小节**，四小节 `duration_ticks` 均 **960**；35个 `16th` 各 tick120、6个 `32nd` 各 tick60、5个 `eighth` 各 tick240，且时间/派生警告与 uncertainty 均仍在。此前那条高位短弧回归继续读旧 after-slice31 文件并保持通过；这只证明该批真实输出的应用层适配，**不是模拟器或 iPad 真机整本入口验收**。

### 41.4 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品检测器单测 | **85/85 OK**（既有双梁像素单测扩展 `both` 正例及 one/three bar 反例，未放宽其它门槛） | [python-unittest.log](artifacts/after-slice36/logs/python-unittest.log) |
| 真实 `local-detect` | 8 次 / **29 系统**全部 exit0、stderr 空、新身份/weights/params 与每系统结果 SHA 绑定；严格 schema **29/29** | [logs](artifacts/after-slice36/logs/)、[results](artifacts/after-slice36/results/)、[schema 报告](artifacts/after-slice36/schema-validation.json) |
| 真实回归 | **24/29 份旧输出逐字节同**，恰5系统按像素证据改：8个音符 `32nd/1/8→16th/1/4`、82个后续 onset `+1/8`；其它事件字段不变；其中4系统顶层拍号变派生2/4、p003-s01保持fallback | [验证汇总](artifacts/after-slice36/validation-summary.json)、[独立审计](artifacts/after-slice36/audit-stem-both-meter-slice.json) |
| App JVM / CLI / 编译 | **904/904**（112测试类，0失败/错误/跳过；新增真实 p004-s04 回归1条）、**29/29**（8类）；iOS模拟器目标编译 **BUILD SUCCESSFUL** | [Gradle 日志](artifacts/after-slice36/logs/gradle-app-cli-ios.log)、[验证汇总](artifacts/after-slice36/validation-summary.json) |
| 独立审计 | **21/21**；不导入生产者，独立解码PNG并重读raw/manifest/旧新输出/日志/JUnit，复算3个beams与6条像素暗段、精确字段delta、4小节总量、拍号警告与不确定性、8次真实输出哈希及锁；`acceptance_claimed=false` | [审计脚本](audit_d053_stem_both_meter_slice.py)、[审计报告](artifacts/after-slice36/audit-stem-both-meter-slice.json) |

- **D-053 仍不能关闭**：本轮只把有双梁像素独立证据的一类低位 `stem=both` 伪32分纠正，并让 p004-s04 的四小节完整时值均匀地产生显式派生2/4；p004-s04 仍没有印刷拍号证据，p003-s01 等仍有完整拍号/节奏未决，其它多音/和弦/低/长/开口/跨小节/跨页弧、其余 tie/slur/tuplet/附点/节奏/声部组合、固定独立真值完整逐字段评分、最终模拟器/iPad整本入口都未完成。累计仍关闭 **23**、公开队列 **50**；D-053 仍唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。未新增独立缺陷编号。

**下一轮仍只继续 D-053**：继续逐项核对剩余真实系统的记谱字段与关系未决（含 p004-s03 等仍有明显记谱疑点的系统）；只有原图/像素、端点和节奏证据可独立复核、且不放松 fail-closed 才补窄门，否则保留明确未决。A-P、D-053 验收与 G-A/G-B 均未完成，不开始 #06。

## 42. 第三十七段：真实 p001-s04 夹在两个已证和弦音之间的 highres-only 空白间隙幽灵被具证剔除，整线 59 音全字段入 App 并显式派生 2/4（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：核对真实 `p001-s04` 中唯一阻碍整线字段完整的未匹配候选，把同时满足 highres-only 来源、两个 raw 已证同组兄弟、以及归一化像素逐点解释的空白间隙幽灵剔除并留重分类未决。没有开始 #06，没有改 raw、模型权重、全局检测阈值、冻结契约或真值。**

### 42.1 真实 raw / 候选 / 像素证据与根因

- 真实 `r5-s1-all` `p001-s04` 的 S1 manifest 绑定 crop SHA-256 `15789f1d…faa7`、原裁图 4885×589；由真实无 truth 适配器取得归一化 2380×287 图（SHA-256 `274e4bfd…08b9`）和 `raw-adaptive`（`d732d450…4256`），并存于 [after-slice37/raw-evidence](artifacts/after-slice37/raw-evidence/)。前一段输出 `p001-s04` 为 **60 事件 / 4 小节**，唯一字段黑洞是 `n006`（B3，conf .603）：`type/duration/voice` 均 null、`onset` null，旧 `sem-missing-001` 把它当缺 raw 行的普通待确认音；因为它未归属声部，`_assign_measure_onsets` 在全小节记录 ownership_unknown，导致 m1 后续 **10** 个实际仍有完整 raw 时值的音也全为 null onset，整线无法进 App。
- 真实候选索引 `211` 的 `source="hi"`、`flags=["highres_only"]`、`in_staff=null`、`det_conf=.603`、`votes={"S":"B3","G":null,"A":null,"R":null,"T":null,"C":null}`、`group=2/group_size=3`。同组另两候选是索引 `210` D4 与 `212` A3，均 `source=base`、conf .993、与 raw `note_16th` 行逐框 IoU **1.0**，且各唯一匹配 raw 行；`n006` 与任何 raw note 行的 IoU 均 <0.5、中心距离也 >3px，确无独立 raw note 行。
- **不把所有 highres-only 缺行都删除**：真实 `p002-s04` 的五个缺失 G5 和弦成员中也有 `source=hi/highres_only/highres_uncertain`，同组只有一个 raw 上兄弟，是合法缺行恢复对象；旧输出本轮逐字节不变，仍保留透明未决。只有 `p001-s04` 这种“两个 raw 已证兄弟一上一下包夹、且像素无第三音头”的特定形状才允许剔除。
- 归一化灰度 `<128` 逐点复核：幽灵候选框 `[283.5,205.9,299.4,218.6]` 覆到整数像素 `x=283..299, y=205..218` 共 **86** 个暗像素；其中上 31 个仅落在上方 D4 raw 框 `[281.4,191.7,303.4,208.6]`，下 55 个仅落在下方 A3 raw 框 `[281.9,214.2,303.0,230.9]`，**不属于这两框的暗像素为 0**。两段墨迹之间 **y=207..214 共 8 行整行纯白**。见 [上下文 6×](artifacts/after-slice37/raw-evidence/p001-s04-n006-context-6x.png)、[间隙 12×](artifacts/after-slice37/raw-evidence/p001-s04-n006-gap-12x.png)与[候选切片](artifacts/after-slice37/raw-evidence/p001-s04.candidates-sys4.json)。

### 42.2 窄门实现与边界

- Python `tools/local-pitch-detector/semantic_producer.py` 新增 `_unmatched_highres_blank_gap_ghost`：仅在**无 raw note 行**时尝试，且须同时满足：
  1. 候选 `source=="hi"`、`flags` 含 `highres_only`、`in_staff` 为 null、六路投票仅 `S` 非空；
  2. 候选 `group` 含**恰两个**其他同组候选；二者各唯一匹配一条 conf≥.5 的 raw note 行，且一条中心在候选上方、一条在下方；
  3. 两 raw 兄弟与候选框的**横向重叠各≥候选宽的 80%**；
  4. 读取真实归一化灰度图（尺寸须与检测宽度/高度精确一致），候选整数框内暗像素≥8；候选框内每个暗像素的像素中心都必须落在两个 raw 兄弟框之一；上半与下半各有墨、且最小/最大暗行之间存在至少一整行纯白；任何缺失图/尺寸不符/第三方墨迹/一个兄弟/额外同组候选/不同来源都返回 None，保持原事件、`sem-missing-*` 与时钟阻断。
- 该判定只剔除幽灵候选并新增明确 `sem-dropped-highres-blank-gap-001`（measure1、event_id n006、kind ambiguous）和 measures[0] 的 `highres_only_blank_gap_candidate_not_asserted_as_note` warning；旧 `sem-missing-001` 及可能指向该事件的旧 review uncertainty 不重复保留。随后 m1 由**已有** raw 时值按声部重新推进 onset、旧统一总量派生规则重算顶层拍号；没有另造拍号、时值或音高。未改 raw/模型权重/检测阈值/置信度/bbox/冻结契约。
- 源码身份 `6fdbcfd4…809c` → **`2004a5a8344e51205b2cc68737e1a1878a32d2f3a492bfbd0f0ee2d0f043fd83`**，`lock.json` 与 App `LocalRecognitionHost.kt` 同值，权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。

### 42.3 真实 before / after 与 App 回归

- 8 次真实 `recognition-cli local-detect`（r5 p000–p006 七页 + D-050 scan72 p003）共 **29/29 系统** exit0、stderr 空；stdout 的新身份/weights/params、每系统结果 SHA/事件数/小节数/uncertainty 数全部与实际文件一致；严格 `line-result/1.1` schema **29/29**。日志/结果见 [logs](artifacts/after-slice37/logs/)、[results](artifacts/after-slice37/results/)、[schema 报告](artifacts/after-slice37/schema-validation.json)。
- 与上一段比 **28/29 份逐字节相同**，仅 `p001/p001-s04.json` 变（59 事件 / 4 小节，ID 集为旧集减 `n006`）。逐 ID 对比：仅 `n008..n017` 这 **10** 个原 null onset 获得具体值 `3/4,3/4,1,1,5/4,5/4,3/2,3/2,7/4,7/4`；其余事件和属性、音高、bbox、confidence、voice、时值、tie/slur/tuplet 均不变。m1 现 16 个音、8 个同 onset 双音列，全部 `16th/1/4/voice1`，自 0 连续到 2；整线 **59/59** 事件均有具体 type/duration/voice/onset，类型计数 `56×16th(1/4)+2×eighth(1/2)+1×half(2)`，其中低音 half 为 voice2，其余 voice1，四小节各声部均收于 **2**。结果 [p001-s04.json](artifacts/after-slice37/results/p001/p001-s04.json)。
- 因四小节总量已一律为2且裁图未印拍号，既有规则把顶层 time 由 **4/4 fallback** 改为 **2/4 派生候选**；四小节均带 `time_signature_derived_from_uniform_detected_durations_not_printed`，不再带 fallback warning，`sem-time-fallback-001` 变 `sem-time-derived-001`，**仍不宣称印刷拍号**。uncertainties 仍5条：新增 ghost-drop 记录，原有 `sem-curve-unresolved-001`（m1）、`sem-curve-ambiguous-001`（m4）、`sem-key-fallback-001`三条逐字段原样保留；`sem-missing-*` 数量 **1→0**。
- 新增真实输入 App JVM 回归 `realP001S04BlankGapGhostDroppedAndWholeLineDerivesTwoFour`：真实新 LineResult 经 `NewRecognitionAdapter.toProofreadingPage` 得 **59 recognized notes / 4 小节**，四小节 `duration_ticks` 均 **960**；Score 事件 59 个，`56×tick120 + 2×tick240 + 1×tick960`；ghost-drop uncertainty 仍出现在 `unparsed_symbols` 与页面 warnings，证明是透明剔除而非静默丢音。此为真实 LineResult→MusicXML→Score 的应用层 JVM 验证，**不等于最终模拟器/iPad 整本入口验收**。

### 42.4 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品检测器单测 | **86/86 OK**（新增1条：两 raw 兄弟+空白像素正例；中行有第三墨迹、缺图、base 来源、只有一个 raw 兄弟四类反例） | [python-unittest.log](artifacts/after-slice37/logs/python-unittest.log) |
| 真实 `local-detect` | 8次 / **29系统**全部 exit0、stderr 空、新身份/weights/params 与每系统结果 SHA 绑定；严格 schema **29/29** | [logs](artifacts/after-slice37/logs/)、[results](artifacts/after-slice37/results/)、[schema 报告](artifacts/after-slice37/schema-validation.json) |
| 真实回归 | **28/29 份旧输出逐字节同**，仅 p001-s04 变：60→59事件/去掉n006，10个原null onset获值，全部字段具体；四小节收于2，4/4 fallback→2/4派生；3条曲线/调号未决保留 | [验证汇总](artifacts/after-slice37/validation-summary.json) |
| App JVM / CLI / 编译 | **905/905**（112测试类，0失败/错误/跳过；新增真实整线回归1条）、**29/29**（8类）；iOS 模拟器目标编译 **BUILD SUCCESSFUL** | [Gradle 日志](artifacts/after-slice37/logs/gradle-app-cli-ios.log)、[验证汇总](artifacts/after-slice37/validation-summary.json) |
| 独立审计 | **103/103**；不导入生产者，用标准库独立解码8-bit灰度PNG，重读候选/raw/manifest/旧新输出/日志/JUnit/身份锁，复算86像素及0未解释、8行纯白、raw匹配与精确字段delta、四小节总量/派生警告/不确定性保留、App与CLI测试；`acceptance_claimed=false` | [审计脚本](audit_d053_highres_blank_gap_slice.py)、[审计报告](artifacts/after-slice37/audit-highres-blank-gap-slice.json) |

- **D-053 仍不能关闭**：本轮只覆盖“highres-only 空档幽灵 + 两个 raw 已证同组和弦兄弟 + 像素全部可由兄弟解释”这一窄类；只使真实 `p001-s04` 一条系统所有事件字段齐全并进 App，其它系统仍有缺行/null onset（如 p003-s02 仍有3缺 raw 行/17 null onset、p002-s03、p004-s02），其余多音/和弦/低/长/开口/跨小节/跨页曲线、剩余 tie/slur/tuplet/附点/节奏/声部组合、固定独立真值完整逐字段评分、最终模拟器/iPad 整本入口仍未完成；p001-s04 自身的 m1/m4 未决曲线与调号 fallback 也未猜定。累计仍关闭 **23**、公开队列 **50**；D-053 仍唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。未新增独立缺陷编号。

**下一轮仍只继续 D-053**：优先核对 `p003-s02` 的 3 个缺 raw 行候选与 17 个 null onset 的真实 raw/像素关系（同列和弦兄弟、符干/符梁或另一来源幽灵），只有原图/像素、端点和节奏证据可独立复核且不放松 fail-closed 时才补窄门；否则保留明确未决。A-P、D-053 验收与 G-A/G-B 均未完成，不开始 #06。

## 43. 第三十八段：7个真实系统的交叉越界 raw 小节框按三条印出小节线裁正，20个事件归回正确小节并减少34个 null onset（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：先从真实 `p003-s02` 的 3 个缺 raw 行/17 个 null onset 追查其所在小节，发现更前面的基础错误是 raw 的两个 `measure` 框互相重叠且同时跨过印出的中间小节线，导致小节线后的音被装进上一小节。没有开始 #06，没有改 raw、权重、全局阈值、冻结契约或真值。**

### 43.1 真实几何与根因

- 真实 `r5-s1-all` `p003-s02` 的 manifest 绑定 crop SHA-256 `009d59e3…f673`；独立由真实无 truth 适配器取得归一化 2380×346 图与 raw-adaptive，存于 [after-slice38/raw-evidence](artifacts/after-slice38/raw-evidence/)。该线 raw 只有两条 `measure` 框：`[-142.2,127.2,1336.7,188.7]` 与 `[1000.7,127.0,2505.5,187.4]`，横向相交 **336.0px**，且两者都跨过中间实际 `barLine_single` 中心 **1236.75**；三条单小节线中心是 `29.9 / 1236.75 / 2364.65`。旧 `_assign_measure` 对两个包含框按“更窄者优先”，于是 `n033`（x=1290.3）与 `n034`（x=1323.4）虽在中间小节线右侧，却被装入 m1。
- 同一“两框交叉越界 + 恰三条 raw 单小节线”几何不只见于这一条。8次真实回归的全部29系统中，本窄门命中 **7** 个系统：`p002-s03`、`p003-s02`、`p003-s03`、`p003-s04`、`p004-s01`、`p004-s02`、`p004-s03`。逐系统的真实 raw 框、三条线中心、旧新事件归属都由独立审计复算；`p003-s02` 的修复后输出仍保留3个缺 raw 行（`n048/n055/n064`）和17个 null onset，本轮没有为这些字段猜值。

### 43.2 窄门实现与边界

- `semantic_producer.py` 新增 `_reclip_overlapping_measure_boxes_to_barlines`，只在以下条件同时成立时裁正：恰有 **2** 个 raw measure 框、恰有 **3** 条 raw `barLine_single` 且排序为 opening<middle<closing；按 x 排序后第一框 `left≤opening` 且 `right>middle`，第二框 `left<middle` 且 `right≥closing`；并且第一框右缘不超过 closing、第二框左缘不小于 opening。返回的新横向范围分别取 `opening..middle`、`middle..closing`，纵向上下边仍取各自 raw 框的 y；不修改任何 raw 行。
- 仅在这种裁正发生时，两个小节均加显式 warning `overlapping_raw_measure_frames_reclipped_to_printed_barlines`；各小节 `barline_end` 由 `unknown` 如实变为与真实单小节线相接的 `single`。其事件列表、音高、bbox、confidence、type、duration、voice、dots、grace、staff、tie/slur/tuplet与全部 uncertainty 均不改；只有归属小节与随后由现有逐声部时钟重新计算的 `onset` 可变化。既有“单框漏尾/单框越界”的恢复分支保持原样，不重叠或条数/交叉条件不符时仍走旧逻辑。
- 新源码身份为 **`94b397c47b38ac39a3444f9f943a52397cb96ca7f99690b586c4d966c0bd276a`**，`lock.json`、App `LocalRecognitionHost.kt` 与真实worker输出同值；权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。未声称本裁图印有拍号：`p003-s02` 顶层仍为4/4 fallback（带 `sem-time-fallback-001`）与调号 fallback，不把旧行默认或数字形状冒充已读拍号。

### 43.3 真实 before / after：7系统影响面

8次真实 `recognition-cli local-detect`（r5 p000–p006 + D-050 scan72 p003）均exit0、stderr空，29/29系统输出绑定新身份及各自SHA；严格 `line-result/1.1` schema **29/29**。与第三十七段29份真实输出比：**22/29逐字节相同**，恰7个系统因同一几何变为不同；全体仍 **1533事件**、ID集不增不减，**20**个事件从错误小节归回正确小节，逐ID只有 **89** 个 `onset` 值改变，其它事件字段/顶层属性/全部uncertainty不变。

| 系统 | m1,m2事件数 before→after | 归回正确小节的事件 | onset变化数 | null onset before→after |
|---|---:|---|---:|---:|
| p002-s03 | 45,53→49,49 | n046–n049：m2→m1 | 29 | 87→60 |
| p003-s02 | 34,30→32,32 | n033,n034：m1→m2 | 15 | 17→17 |
| p003-s03 | 32,32→32,32 | 无 | 0 | 0→0 |
| p003-s04 | 32,32→32,32 | 无 | 0 | 0→0 |
| p004-s01 | 24,30→22,32 | n022,n023：m1→m2 | 32 | 0→0 |
| p004-s02 | 37,61→49,49 | n038–n049：m2→m1 | 13 | 85→78 |
| p004-s03 | 29,26→29,26 | 无 | 0 | 0→0 |

- 29份合计 null onset **189→155（净减少34）**。部分事件移回正确小节后，目标小节仍有未解决的缺行/时钟阻断，因此其onset在正确位置保持或变为null而不猜值；这是 fail-closed 的正确代价，没有把移错位置的旧值继续冒充。`p003-s03/s04`、`p004-s03` 虽无事件换小节，但 `barline_end` 与显式裁正warning已如实修正，故也计入变化。
- `p003-s02` 现在m1 **32/32**事件都有具体onset、无缺行；m2是32事件，前14个（`n033..n047`）得到具体onset，`n033=0`、`n034=1/8`，但 `n048` 等3个候选缺raw行仍各带 `sem-missing-001..003`，并继续阻断本小节后续 **17** 个事件的onset；共有64事件/2小节/7条uncertainty，事件数只在小节间重排。m1时长与声部的真实节奏仍未审定，不能因字段非空就宣称整线记谱正确或进模拟器验收。结果见 [p003-s02.json](artifacts/after-slice38/results/p003/p003-s02.json)。

### 43.4 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品检测器单测 | **87/87 OK**（新增1条：交叉两框/三线正例；缺线、框不跨中线、多线、单框反例） | [python-unittest.log](artifacts/after-slice38/logs/python-unittest.log) |
| 真实 `local-detect` | 8次 / **29系统** exit0、stderr空；新身份/weights/params绑定、逐系统结果SHA/计数一致；严格schema **29/29** | [logs](artifacts/after-slice38/logs/)、[results](artifacts/after-slice38/results/)、[schema报告](artifacts/after-slice38/schema-validation.json) |
| 真实前后回归 | **22/29 份逐字节同**，7系统变；不增删事件，20事件跨小节归位，89个onset变化，null onset189→155；其它事件字段与uncertainty全部不变 | [验证汇总](artifacts/after-slice38/validation-summary.json) |
| App JVM / CLI / 编译 | **906/906**（112类，0失败/错误/跳过；新增真实 `p003-s02` 解析回归1条）、**29/29**（8类）；iOS模拟器目标编译 **BUILD SUCCESSFUL** | [Gradle日志](artifacts/after-slice38/logs/gradle-app-cli-ios.log)、[验证汇总](artifacts/after-slice38/validation-summary.json) |
| 独立审计 | **309/309**；不导入生产者，独立读取29份输出与旧版、7系统真实raw/manifest/归一化PNG、日志/JUnit/身份，逐系统复算最少框邻接/三条线/交叉越界条件、每个事件中心所在小节、ID归属、全部字段delta与null计数；`acceptance_claimed=false` | [审计脚本](audit_d053_barline_clip_slice.py)、[审计报告](artifacts/after-slice38/audit-measure-barline-clip-slice.json) |

- **D-053 仍不能关闭**：本轮只修了“raw 两个小节框交叉越界、三条小节线可唯一裁正”的一类几何错误，使4系统的事件归属/时钟或3系统的边界标记按实见证据纠正；并没有补出 p003-s02 的3条缺行/17个null onset，也没有解决 p002-s03 的8条缺type/60个null onset、p004-s02 的5条缺type/78个null onset、其余多音/和弦、低/长/开口/跨小节/跨页曲线、tie/slur/tuplet/附点/节奏/声部、固定独立真值完整逐字段评分与最终模拟器/iPad整本入口。累计仍关闭 **23**、公开队列 **50**；D-053仍唯一running，不开始 #06；G-A严格>99%与G-B单页≤10.0秒仍无同一最终包实测，未宣称达标。未新增独立缺陷编号。

**下一轮仍只继续 D-053**：回到正确归属后的 `p003-s02` m2，核对 `n048/n055/n064` 三个 highres-only 候选的真实 raw/像素、符干与符梁连接及候选节奏；只有独立证据足以确定时值/声部并保持其余未决透明时才补窄门，否则继续留空。其它系统及双硬指标、D-053验收均未完成，不开始下一条。

## 44. 第三十九段：真实 p003-s02 m2 三个 highres-only 缺行音符按四层像素符梁恢复为 64 分并清空 17 个 null onset（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：回到第43段裁正后的 `p003-s02` m2，核对 `n048/n055/n064` 三个缺 raw 行候选的真实 raw／候选／归一化像素关系。没有开始 #06，没有改 raw、模型权重、全局检测阈值、冻结契约或真值。**

### 44.1 真实候选、像素和已证声部邻居

- 真实 `p003-s02` 的归一化灰度图与上一段逐字节相同（2380×346，文件 SHA-256 `3185eec6…a5b89f`；raw-adaptive `8e46c2b2…fff60` 与上一段同），本轮以真实 `run_s1_local_adapter.py --pages 4` 重新取得同一页的原始候选并归档切片：[p003-s02.candidates-sys2.json](artifacts/after-slice39/raw-evidence/p003-s02.candidates-sys2.json)（64 个系统2候选，SHA-256 `463fdbe2…8429ab9`；crop SHA-256 `009d59e3…5f673`）。该文件只是原适配器候选切片，不是真值或 LineResult。
- 三个无 raw note 行的最终事件 `n048/n055/n064` 分别对应候选 `index=94/101/110`（均 E5）。三者的 `source="hi"`、`flags=["highres_only"]`、`in_staff=null`、`group_size=1`，六路投票仅 `S` 非空；`group=47/54/63`，每个 group 都只有该候选自己。真实 raw note 行对三候选均无 IoU≥0.5 或中心≤3px 的匹配，因此不是普通 raw-backed 音符。
- 三者归一化框内 `<128` 暗像素分别 **273/283/282**；各自右缘的上符干列在灰度 `<210` 下连续向上连接到四层独立实梁，梁在避开符干的相邻列用 `<128` 数得，每层高≥3px、层间净空≥2px：`n048` 符干列 x=1800（参考 x=1798），四层 y=`[48–55,62–70,76–84,91–100]`；`n055` x=2029（参考2027），`[48–56,64–70,79–86,93–100]`；`n064` x=2324（参考2322），`[40–47,55–62,69–76,85–92]`。独立审计另发现每候选有多个相邻列一致得到同样四层结果，报告保留第一解。
- 同时，三候选周围各有 **2–3 个 raw-backed、高置信、`stem_dir=up`、具体声部同为 voice1 的同高度 `note_64th` 邻居**；邻居自身也经同一像素检查为四层实梁且其首／末梁 y 与候选对齐在 ±12px 内：`n048` 有 `n046/n047/n050`（raw x=1715/1747/1846），`n055` 有 `n054/n056`（x=1977/2044），`n064` 有 `n062/n063`（x=2239/2271）。三候选的最近同声部邻居横向距离为 31.8/32.3/34.5px（均 ≤45px）。这是时值和声部的独立像素＋已证邻居证据，不是按候选间距猜时值。

### 44.2 窄门实现与边界

- 新增 `_four_bar_up_stem_evidence`：只在归一化图尺寸与灰度高度宽度精确相符、候选框内 `<128` 暗像素≥8、右缘附近列在 `<210` 连续向上符干长度≥4×符头高、避开符干的邻列 `<128` 恰有4段厚梁（每段≥3px、段间净空≥2px）且首梁起点与连续符干顶端相差≤3px 时返回符干/四层梁；缺图、尺寸不符、三／五层、无连续符干、无墨均拒绝。`<210` 只用于细的抗锯齿符干连通，梁层仍用既有 `<128` 实墨阈值。
- 新增 `_recover_highres_only_four_beam_stream_notes`：只在**无 raw note 行**的候选本身满足 `hi`＋`highres_only`＋六路仅 S 非空＋`in_staff=null`＋非负整数单列 group 且 `group_size=1`、同 group 无第二候选；并且自身通过上述四梁检查、周围至少2个 raw-backed 同高度 `note_64th`（有具体且一致的声部、高置信、上符干、无附点／倚音、自身也通过四梁检查、首／末梁 y 对齐且最近距离≤45px）时，才投影为 **64th / 1/16 / 该唯一具体声部**（本轮三例都为 voice1），点／倚音仍为零/false，tuplet/tie/slur 仍 null。仅 highres_only 但非该形状、无足够已证邻居、邻居声部不一致、缺图、非四梁或 class 不符均保持原 null／fail-closed。
- 新源码身份为 **`0096a6509bc09f26137fb14ca9e9cb0a779c7a8a86f379e72a6085ff58d70ef0`**，`lock.json`、App `LocalRecognitionHost.kt` 与真实 worker 输出同值；权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。`n048/n055/n064` 的原始 raw note 行仍缺，3 条 `sem-missing-001..003` **保留为 missing_evidence 只更新原因**；m2 只新增 `highres_only_missing_note_recovered_from_four_pixel_beam_bars_and_raw_backed_same_height_64th_voice` warning。未改 raw、其它事件字段、拍号或真值。

### 44.3 真实 before / after

- 8次真实 `recognition-cli local-detect`（r5 p000–p006 七页 + D-050 scan72 p003）共 **29/29 系统** exit0、stderr空、stdout 身份/weights/params 与新锁一致，逐系统结果 SHA-256、事件数、小节数和 uncertainty 数均与落盘一致；严格 `line-result/1.1` schema **29/29**。日志、结果见 [after-slice39](artifacts/after-slice39/)。
- 与第38段29份真实输出比：**28/29 份逐字节相同，恰1系统 `p003/p003-s02.json` 变化**。它仍为 **2 小节 / [32,32] / 64 事件**，ID集不变（因具体onset重新排序，m2事件列表顺序随 onset 排列变化）；逐ID字段变化只有：`type/duration/voice` 各3个（`n048/n055/n064`：`None/None/unassigned`→`64th/1/16/1`），以及 `n048–n064` 共 **17个 onset 从 null 变为具体值**。其中三音 onset 为 `n048=17/16`、`n055=13/8`、`n064=9/4`。其它所有事件字段不变；全部29份合计仍 **1533事件**，无增删，null type **16→13（-3）**、null onset **155→138（-17）**。
- m1/m2 现在全64事件均有具体 type/duration/voice/onset，但仍**不宣称完整记谱通过**：全系统类型为51×64th（1/16）+12×32nd（1/8）+1×16th（1/4），m1总时值 `21/8`、m2总时值 `37/16`，两者不等，顶层拍号仍是未识别 fallback 且保留 `sem-time-fallback-001`；没有把非空字段冒充拍号或整小节正确。结果 [p003-s02.json](artifacts/after-slice39/results/p003/p003-s02.json)（SHA-256 `4334b5a9…c240`）。

### 44.4 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品检测器单测 | **88/88 OK**（新增1条：四层梁＋至少2个对齐已证邻居正例；三梁/五梁、仅1邻居、邻居声部不一致、邻居非64th、非highres、group_size2、缺图8类反例） | [python-unittest.log](artifacts/after-slice39/logs/python-unittest.log) |
| 真实 `local-detect` | 8次 / **29系统** exit0、stderr空、身份/weights/params绑定、逐系统结果SHA/计数一致；严格schema **29/29** | [logs](artifacts/after-slice39/logs/)、[results](artifacts/after-slice39/results/)、[schema报告](artifacts/after-slice39/schema-validation.json) |
| 真实前后回归 | **28/29份逐字节同**，仅p003-s02变；3个缺行音符补为64th/1/16/voice1，17个null onset清除；其他事件字段保持，3条sem-missing保留仅更新原因，uncertainty 7条ID/顺序保持 | [验证汇总](artifacts/after-slice39/validation-summary.json) |
| App JVM / CLI / 编译 | **907/907**（112文件，0失败/错误/跳过；新增真实 `p003-s02` 适配回归：64 recognized notes、2小节、51×tick30+12×tick60+1×tick120）、**29/29**（8文件）；iOS模拟器目标编译 **BUILD SUCCESSFUL** | [Gradle日志](artifacts/after-slice39/logs/gradle-app-cli-ios.log)、[验证汇总](artifacts/after-slice39/validation-summary.json) |
| 独立审计 | **85/85**；不导入生产者，独立定义PNG解码器重读归一化灰度/raw/候选/新旧29份/日志/JUnit，独立复算3候选框暗像素、四层梁、每候选2–3个raw-backed同声部四梁邻居、精确字段delta、实际m1/m2总时值、警告/不确定性与身份；`acceptance_claimed=false` | [审计脚本](audit_d053_highres_four_beam_slice.py)、[审计报告](artifacts/after-slice39/audit-highres-four-beam-slice.json) |

- **D-053 仍不能关闭**：本段只给一类 highres-only 单候选补回有独立像素＋已证邻居证据的64分时值与声部，使 `p003-s02` 的17个null onset清除；原始raw行仍缺且m1/m2总时值不等、拍号未识别，不能称整线节奏正确或验收通过。p002-s03仍有8缺type/60 null onset，p004-s02仍有5缺type/78 null onset，其余曲线／关系／节奏／声部组合、固定独立真值完整逐字段评分、最终模拟器/iPad整本入口未完成。累计仍关闭 **23**、公开队列 **50**；D-053仍唯一running，不开始 #06；G-A严格>99%与G-B单页≤10.0秒仍无同一最终包实测，未宣称达标。未新增独立缺陷编号。

**下一轮仍只继续 D-053**：核对 `p003-s02` 中原始被标为32nd/16th但也在四层像素梁上的音符（如当前总量21/8与37/16不相等的来源），只在原始样本、像素层数、声部与已证节奏足以独立复核且不放松 fail-closed 时补窄门；不能证明时继续留空。D-053验收、其余系统与双硬指标均未完成，不开始下一条。

## 45. 第四十段：四个真实系统52个伪32分/16分音符按上符干四层厚实梁投影64分，三系统显式派生2/4（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：核对 raws 报为 `note_32nd/note_16th`、但自身向上符干实际连到四层实梁的音符。没有开始 #06，没有改 raw、模型权重、全局检测阈值、冻结契约或真值。**

### 45.1 真实 raw／像素证据

- 用上一轮已归档的真实归一化灰度与 raw-adaptive，对四个仍含伪短音符的真实系统逐行读取：`p003-s02`、`p003-s03`、`p003-s04`、`p004-s01`。四者图宽均2380，高依次346/314/299/287；归一化图与 raw 与此前保留的真实字节逐字节相同，本轮另存于 [after-slice40/raw-evidence](artifacts/after-slice40/raw-evidence/)。每张图均有对应的真实 S1 manifest、输出 `crop_sha256` 一致。
- 判据不是“候选间距”或 total 反推，而是同一行自身的印刷墨迹：在音符框右缘（`x1−4 .. x1+1`）以灰度 `<210` 找到连续向上符干，长度至少 `4×符头高`；紧邻的 `−2/+2/−3/+3` 列以 `<128` 扫描从符干顶端到符头上缘，必须以 **≥5px** 高计入水平暗段，恰有 **4** 段、相邻间隔至少 **2px**、首段顶端与连续符干顶端相差≤3px。5px 下限用于排除低音符穿过的3–4px 谱线/加线；缺图、尺寸不符、三梁/五梁、无连续上符干都不投影。
- 该严格像素门在四个系统命中的目标数分别为 **13 / 15 / 18 / 6**，合计 **52**。所有目标 `stem_dir` 均为 `up` 或 `both`，无附点/倚音，可见四段每段高 **6–11px**、层间净空 **4–8px**、至少有4个邻列解；框内 `<128` 暗像素241–339。每行与真实 LineResult 事件按归一化 bbox 一一对应（四系统共57条 raw 短音符行，57条均有唯一事件映射；其中52条通过四梁门，另5条在 `p004-s01` 保持原16th/32nd）。
- `p003-s02` 的13个目标在 m1 为 `n001/n005/n013/n017/n021/n025/n029/n030`，m2 为 `n033/n045/n049/n053/n061` 以及上一轮由 highres 恢复的 `n048/n055/n064`；原始 `note_16th` 为 `n017`，其余12为 `note_32nd`。三系统的原始类型组合解释了不均匀总量：`p003-s03` 有15个伪32nd、`p003-s04` 有18个（含4个原始 `note_16th`），`p004-s01` 只有6个（含2个原始 `note_16th`），其余5条短音符确实没有四层上符干梁，原样保留。
- **复调边界**：这些目标多数 `stem_dir=both`，同一印刷符头还带向下的两梁符干，属于上下声部共用符头。本轮只把同一候选事件按其自身向上四梁四层投影为64分；不新增第二个声部事件，也不声称单事件的 LineResult 已完整表达共用符头的第二声部。这个限制在 D-053 未决中保留，不冒充完整复调或整书正确。

### 45.2 窄门实现与边界

- `_four_bar_up_stem_evidence` 增加仅由新分支使用的 `minimum_bar_height=5` 参数（默认仍为既有3px，前段 highres-only 四梁恢复行为不变）；`_beam_layer_note_types` 对 `note_32nd`/`note_16th` 先走四梁上符干检查，只有 raw conf 为0..1有限值、无附点/倚音、`stem_dir` 为 `up`/`both`、连续上符干且四层实梁成立时才投影为 **64th**；否则原有的32nd双梁→16th路径完全保留。这里低置信但已存在的 raw 行（如 `p003-s02` 的 n001 .428、n017 .447、n030 .415）可由像素独立决定时值，但仍不把低置信冒充高置信，也不改变其 confidence。
- 新 warning 为 `short_note_duration_reconciled_from_four_pixel_beam_layers_on_up_stem`；它只加在有实际四梁投影的受影响小节。仅 type/duration 改变，随后沿用既有逐声部时钟重算 onset 与“无印刷拍号且全部完整小节总量统一→派生候选”规则；没有新写拍号、未改 raw/模型/权重/阈值/契约/真值。
- 新源码身份 **`1c4beb8edee4417d1cca7a235286f8972c1fd1d0f2617d9e119a273a58905fc3`**，`lock.json`、App `LocalRecognitionHost.kt` 与真实 worker 输出同值；权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。

### 45.3 真实 before / after

- 8次真实 `recognition-cli local-detect`（r5 p000–p006 + D-050 原 `p002-s01` 输入）共 **29/29 系统** exit0、stderr 空；stdout 身份/weights/params、每系统结果 SHA-256/事件数/小节数/uncertainty 数均与实际文件一致；严格 `line-result/1.1` schema **29/29**。日志、结果见 [after-slice40](artifacts/after-slice40/)。
- 与第39段29份真实输出比：**25/29 份逐字节相同，恰4系统变化**。全体仍 **1533事件**，ID不增不删，事件顺序不变；精确字段变化只有 **52个 type、52个 duration、217个 onset**，其它事件字段、音高、bbox、confidence、dots/grace/rest/tie/slur/tuplet 全部保持。29份合计 null type 仍 **13**、null onset 仍 **138**。

| 系统 | 四梁目标数 | type/duration变化 | 后续 onset 变化 | 小节总时值（四分单位）before→after | 顶层拍号 before→after |
|---|---:|---:|---:|---|---|
| p003-s02 | 13 | 13 音 `32nd/1/8`或`16th/1/4`→`64th/1/16` | 62 | `[21/8, 37/16]`→`[2, 2]` | 4/4 fallback→2/4 派生 |
| p003-s03 | 15 | 15 音 `32nd/1/8`→`64th/1/16` | 58 | `[5/2, 39/16]`→`[2, 2]` | 4/4 fallback→2/4 派生 |
| p003-s04 | 18 | 18 音 `32nd/1/8`或`16th/1/4`→`64th/1/16` | 62 | `[21/8, 5/2]`→`[2, 2]` | 4/4 fallback→2/4 派生 |
| p004-s01 | 6 | 6 音 `32nd/1/8`或`16th/1/4`→`64th/1/16` | 35 | `[51/16, 35/16]`→`[47/16, 33/16]` | 4/4 fallback→4/4 fallback |

- 前三系统改后64/64事件均 `64th/1/16/voice1`，各32音/小节共 **2** 个四分音符；因裁图无印刷拍号，既有规则仅给出带 `time_signature_derived_from_uniform_detected_durations_not_printed` 的 **2/4 派生候选**，`sem-time-fallback-001` 如实换为 `sem-time-derived-001`，不宣称读到印刷2/4。`p003-s02` 的三条 `sem-missing-001..003`（n048/n055/n064）与 `u038/u051` 低置信复核、`sem-key-fallback-001` 全保留；四系统所有 measures 的 warning 仅新增上述四梁 warning（前三系统再按派生规则替换 time warning）。
- `p004-s01` 仍有3个实际 `16th/1/4`、1个 `32nd/1/8`、1个 `quarter` 及休止等，改后各小节仍不相等，故保持原4/4 fallback；没有为了凑总量改动那5条未通过四梁门的短音符。`p003-s02` 结果 [p003-s02.json](artifacts/after-slice40/results/p003/p003-s02.json)（SHA-256 `d8abac4c…88fe3`）。

### 45.4 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品检测器单测 | **89/89 OK**（新增四梁正例：raw32/16 × stem up/both、夹3–4px谱线；反例：三/五梁、down stem、附点、倚音、raw64、缺图） | [python-unittest.log](artifacts/after-slice40/logs/python-unittest.log) |
| 真实 `local-detect` | 8次 / **29系统** exit0、stderr空、新身份/权重/params与逐系统结果SHA及计数一致；严格schema **29/29** | [logs](artifacts/after-slice40/logs/)、[results](artifacts/after-slice40/results/)、[schema报告](artifacts/after-slice40/schema-validation.json) |
| 真实前后回归 | **25/29份逐字节同**，4系统变；52音type/duration→64th/1/16，217个onset变化；1533事件不增删，null类型/onset不变，前三系统各2小节总量2且显式派生2/4，p004-s01仍fallback | [验证汇总](artifacts/after-slice40/validation-summary.json)、[独立审计](artifacts/after-slice40/audit-four-upward-beam-slice.json) |
| App JVM / CLI / 编译 | **908/908**（112文件；新增 `realP003S02FourUpwardPixelBeamsReconcileAllSixtyFourNotesToTwoFour`：64音/2小节/两小节960 tick/64×tick30）、**29/29**（8文件）；iOS模拟器目标编译 **BUILD SUCCESSFUL** | [Gradle日志](artifacts/after-slice40/logs/gradle-app-cli-ios.log)、[验证汇总](artifacts/after-slice40/validation-summary.json) |
| 独立审计 | **286/286**；不导入生产者，独立解码4张真实归一化灰度PNG，重读 raw/manifest/新旧29份/日志/JUnit，逐行复算52个目标的连续上符干与四层5px+梁/层间净空、未通过5条保持原值、精确字段delta、小节总量/拍号/警告/不确定性与身份；`acceptance_claimed=false` | [审计脚本](audit_d053_four_upward_beam_slice.py)、[审计报告](artifacts/after-slice40/audit-four-upward-beam-slice.json) |

- **D-053 仍不能关闭**：本轮只纠正有直接像素证据的52个伪短音符，并使三个真实系统的两小节总量统一、显式派生2/4；原始 raw 行未改，`p003-s02` 三条缺 raw 行仍在；共用符头的下符干第二声部未另造事件；`p004-s01` 及 `p003-s01` 等仍有节奏/拍号未决，`p002-s03` 仍有8缺type/60 null onset、`p004-s02` 仍有5缺type/78 null onset。其余曲线／关系／节奏／声部组合、固定独立真值完整逐字段评分、最终模拟器/iPad整本入口未完成。累计仍关闭 **23**、公开队列 **50**；D-053仍唯一running，不开始 #06；G-A严格>99%与G-B单页≤10.0秒仍未同包实测，未宣称达标。未新增独立缺陷编号。

**下一轮仍只继续 D-053**：先审查 `p003-s01`（仍fallback）与 `p004-s01` 剩余未决节奏，特别是已证四梁后仍不等的真实原因（实际短音符、休止、漏行或共用声部），以及三套派生2/4系统的共用符头第二声部是否/如何在既有契约下透明处理；无独立证据时保留未决，不开始下一条。

## 46. 第四十一段：p004-s01 三层梁64分降32分、灰度210边界四层梁32分升64分，整线显式派生2/4并进入App校对（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：从上一轮余下仍用4/4 fallback的 `p004-s01` 追到两条 raw 类与实见相连梁层冲突。没有开始 #06，没有改 raw、模型权重、全局检测阈值、冻结契约或真值。**

### 46.1 真实候选、像素和边界

- 真实 `r5-s1-all` `p004-s01` 归一化灰度图2380×287与此前保留字节相同，raw-adaptive与manifest同源逐字节相同，已归档至 [after-slice41/raw-evidence](artifacts/after-slice41/raw-evidence/)。manifest的crop SHA-256为`f0db354b…86b03`，与真实LineResult的`crop_sha256`一致；53条真实raw note行与53个note事件一一几何对应，另有1条独立高置信quarter休止。
- `n018`（B4，raw `note_64th`，conf `.420`，`stem_dir=up`，无点/倚音）的真实上符干列x=834/835从符头连接至三层独立的厚实梁。参考列x=836实测梁段`[46–54,60–68,74–82]`各高9px，层间净空5px；符干从y44连续到y100，长57px，至少覆盖3个符头高（阈值48px）。不存在第四层；同分支对真实该图所有raw64做全扫描只命中n018。因此投影为 **32nd／1/8**，不是由小节总量反推。
- `n037`（A4，raw `note_32nd`，conf `.583`，`stem_dir=up`，无点/倚音）的上符干列x=1800/1801连续向上时，在y55的灰度恰为210。旧严格`<210`在y55断成“只到56”的两梁；按实见墨迹把该边界像素计入连续符干后，可连续到y28（长81px，至少覆盖4个符头高，阈值65px），邻列实测四层厚梁 `[29–35,43–51,58–66,73–80]`，各高7–9px、净空≥4px。只修正这种raw32上符干与四层梁衔接的窄类为 **64th／1/16**。对真实该图所有上符干raw32扫描只命中n037，没有把raw32改成16分。
- 新增warning `short_note_duration_reconciled_from_three_pixel_beam_layers_not_raw_64th` 只写有真实三层梁投影影响的m1；既有四层梁warning仍在两小节。新源码身份 **`03c1cefba7f5b863480bd9a7ceec39b84dc53156f3b88809ed6d87b542ee37ec`**，`lock.json`、App `LocalRecognitionHost.kt` 与真实worker输出同值；权重`0d62838e…22cd`、params`20a813f4…9b55`未变。没有把派生拍号写成印刷拍号，调号仍为未识别fallback。

### 46.2 真实 before / after

- 8次真实 `recognition-cli local-detect`（r5 p000–p006七页 + D-050原p002输入）共 **29/29系统** exit0、stderr空；stdout的新身份/weights/params、逐系统result SHA/事件数/小节数/uncertainty数全部与实际文件一致；严格`line-result/1.1` schema **29/29**。日志、结果见 [after-slice41](artifacts/after-slice41/)。
- 与第40段29份真实输出比：**28/29份逐字节相同，恰1系统 `p004/p004-s01.json` 变化**。全体仍 **1533事件**，ID集/顺序不增不删；全局精确变化只有 **2个type、2个duration、19个onset**，其它事件字段、音高、bbox、confidence、dots/grace/rest/tie/slur/tuplet均保持；全体null type仍13、null onset仍138。
- `p004-s01`：`n018` raw64→32nd（duration `1/16→1/8`，onset仍`5/4`）；`n037` raw32→64th（`1/8→1/16`，onset仍`15/16`）。后续19个onset随逐声部时钟更新：`n019/n020/n021`为`11/8、3/2、7/4`，`n038..n053`从 `1` 连续到 `31/16`。全54事件（53音+1休止）type/duration/onset/voice均具体。
- 顶层拍号由4/4 fallback变为带`time_signature_derived_from_uniform_detected_durations_not_printed`的 **2/4派生候选**；`sem-time-fallback-001`移除，`sem-time-derived-001`如实为ambiguous，`sem-key-fallback-001`保留为missing_evidence。同一新身份真实LineResult经 `NewRecognitionAdapter.toProofreadingPage` 得 **53 recognized notes / 2小节**、两小节`duration_ticks=960`，Score事件48×tick30+2×tick60+3×tick120+1×tick480（共54含休止）。这是真实LineResult→App JVM校对层验证，不等于最终模拟器/iPad整本入口验收。
- **口径订正与未决**：第40段对`p004-s01`写的“总时值47/16、33/16”是全事件duration求和（含同时的另一声部休止），不是小节时钟。独立按每条具体`onset+duration`取末端：第41段改前实际为`31/16、33/16`，改后两小节均为`2`。当前voice1的末端为2，但voice2只有一条从0开始、时值1的四分休止，末端仅1；派生2/4不代表每个声部都已完整写全，也未补造第二个声部的其余休止或重音，D-053仍未验收。

### 46.3 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品检测器单测 | **90/90 OK**（新增：raw64三厚梁→32、raw32四梁且符干跨灰度210边界→64；四/五梁、二/三梁、down/both、点/倚音、细谱线、符干过短、缺图等反例保持） | [python-unittest.log](artifacts/after-slice41/logs/python-unittest.log) |
| 真实 `local-detect` | 8次 / **29系统** exit0、stderr空、新身份/权重/params与逐系统结果SHA及计数一致；严格schema **29/29** | [logs](artifacts/after-slice41/logs/)、[results](artifacts/after-slice41/results/)、[schema报告](artifacts/after-slice41/schema-validation.json) |
| 真实前后回归 | **28/29份逐字节同**，仅p004-s01变；2 type+2 duration+19 onset；1533事件与null数不变，p004-s01两小节时钟均2并显式派生2/4，key fallback保留 | [验证汇总](artifacts/after-slice41/validation-summary.json)、[独立审计](artifacts/after-slice41/audit-adjacent-beam-layers-slice.json) |
| App JVM / CLI / 编译 | **909/909**（112文件；新增 `realP004S01ThreeBar64thAndGrayBoundaryFourBar32ndReconcileWholeLineToTwoFour`：53音+1休止/2小节/各960 tick）、CLI **29/29**（8文件，`--rerun-tasks`重跑）、iOS模拟器目标编译 **BUILD SUCCESSFUL** | [Gradle日志](artifacts/after-slice41/logs/gradle-app-cli-ios.log)、[CLI fresh log](artifacts/after-slice41/logs/cli-fresh-rerun.log)、[验证汇总](artifacts/after-slice41/validation-summary.json) |
| 独立审计 | **90/90**；不导入生产者，独立解码真实灰度PNG，重读raw/manifest/新旧29份/日志/JUnit，逐条复算n018三梁、n037灰度210连接四梁、全扫描唯一命中、精确字段delta、时钟/派生拍号/警告/不确定性与身份；`acceptance_claimed=false` | [审计脚本](audit_d053_adjacent_beam_layers_slice.py)、[审计报告](artifacts/after-slice41/audit-adjacent-beam-layers-slice.json) |

- **D-053 仍不能关闭**：本轮只用印刷像素纠正p004-s01两条相邻短音符类，使整线字段具体并进入App JVM校对层；共用符头第二声部、其余休止/节奏/声部组合仍未完整，voice2末端仍只1。`p003-s01`仍不匀，`p002-s03`仍有8缺type/60 null onset、`p004-s02`仍有5缺type/78 null onset；其余曲线／关系／节奏／声部组合、固定独立真值完整逐字段评分、最终模拟器/iPad整本入口未完成。累计仍关闭 **23**、公开队列 **50**；D-053仍唯一running，不开始 #06；G-A严格>99%与G-B单页≤10.0秒仍未同包实测，未宣称达标。未新增独立缺陷编号。
- **下一轮仍只继续 D-053**：回到仍fallback的 `p003-s01`，核查其第一小节真实末端15/8与其余三小节2的原因，优先检查raw `<na>`符干/共干符头、多声部独立时钟与真实休止/漏行；只有原图/像素与已证节奏能唯一确定时才补窄门，否则继续留证。不开始 #06。

## 47. 第四十二段：p003-s01 第1小节的轻灰度上符干接恰两层厚实梁，raw32 校正为16分并清除最后一处不均匀小节时钟（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：核对 p003-s01 第一小节末端15/8、其余三小节为2的原因。没有开始 #06，没有改 raw、模型权重、检测阈值、冻结契约或真值。**

### 47.1 真实 raw／像素证据与窄门边界

- 真实 `r5-s1-all` `p003-s01` 归一化灰度图 **2380×340**，SHA-256 `4df665f0…0985`；raw-adaptive 73行，SHA-256 `53060cf3…42e7`，manifest SHA-256 `631a7d20…1c44`，均从既有真实适配器归档到 [after-slice42/raw-evidence](artifacts/after-slice42/raw-evidence/)。raw含47条note行（38×`note_16th`、8×`note_32nd`、1×`note_eighth`）、8条beam、4个measure框与5条单小节线；47条note与47个最终事件一一几何对应。LineResult 的 `crop_sha256` 与真实 manifest 的 p003-s01 crop 绑定一致。
- 第一小节旧时钟实际为 **15/8**（全事件时值之和是21/8，不能当时钟）。差异集中在最后五音梁组：`n008` 为 raw `note_32nd`（conf `.487`，`stem_dir=up`，无点/倚音，bbox `[458.7,87.4,480.9,104.0]`），`n009` 为16th，`n010/n011` 为32nd，`n012` 为16th。按逐声部 `onset+duration` 的最末端计：改前前三拍为三组16分和弦，之后五音组为16th+16th+32nd+32nd+16th，首个 `n008` 被误报32nd，五音组仅合计7/8，整小节到15/8；后三小节均已经是2。
- 独立灰度复算：`n008` 的右缘符干列 **x478/479** 在灰度≤209下从 y20 连到符头（到 y89，检查头前至 y86 长67px，至少3个符头高阈值50px）；避开符干的参考列 **x481** 从 y20 到梁底86以<128得到恰两段厚实水平梁 `[21–29](9px)`、`[36–43](8px)`，净空6px，首梁顶与连续符干顶相差1px。符头raw框内<128暗像素261。两段梁与一条连续轻灰度符干是实际印刷墨迹，不是按小节总量或音符间距猜时值。
- **拒错边界**：同页8条raw32中，扫描所有raw32上符干及±2/±3邻近参考列（实际实现为−2/+2/−3/+3）：只有 `n008` 的全部合格参考列均为恰两梁，且右缘上方恰有一条高置信raw beam覆盖（`.935 [478.8,17.8,705.1,65.4]`）。`n010/n011` 的某些参考列分别能看到第3层梁（`n010`计数集合{2,3}、`n011`计数集合{1,2,3}），所以保持32nd；其余raw32、低音 `stem_dir=both`、raw16/64、附点/倚音均不走本门。即使原始raw32在别处只有局部参考列能数到两梁，只要有任一合格参考列见第三梁即拒绝投影；不以 `system_id` 特判。
- `semantic_producer.py` 的 `_beam_layer_note_types` 增加该窄门：raw类型必须为`32nd`、去点且非倚音、`stem_dir == "up"`、恰一条高置信raw beam横向覆盖右缘且梁整体在符头之上，并调用既有 `_stacked_bar_up_stem_evidence(expected_bars=2, minimum_bar_height=5, minimum_stem_height_factor=3.0, reject_more_than_expected=True)` 成功；才投影为 **16th**。辅助函数仍先检查真实图尺寸与raw头框墨迹；旧 raw32 五列暗度路径、raw64三梁路径、raw32四梁路径原样保留。仅该影响触发既有warning `short_note_duration_reconciled_from_two_pixel_beam_layers_not_raw_32nd`（m1新增；m2此前已有）。
- 新源码身份 **`32cb4dac811dc846cda3bc3da460620340411308e9c3dc727a65b4a474d2ce4d`**（worker 对七个产品/检测源+真实 Copisteria 源计算的复合身份；握手实际、`lock.json`、App宿主常量三处同值），旧为`03c1cefb…37ec`；权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。没有把显示出的2/4写成印刷拍号：裁图拍号仍未被读到，2/4仍由“所有完整小节检测时值总量统一为2且无印刷拍号”的既有规则显式派生，调号仍为fallback。

### 47.2 真实 before / after：29系统只有1份改变

- 同新身份重跑8次真实 `recognition-cli local-detect`（r5 p000–p006七页 + D-050原p002输入）共 **29/29系统** exit0、stderr空；每份stdout的source/weights/params、逐系统result SHA-256、事件数、小节数、uncertainty数与落盘文件一致；严格 `line-result/1.1` schema **29/29**。日志、结果见 [after-slice42](artifacts/after-slice42/)。
- 与第41段29份真实输出比：**28/29份逐字节相同，恰 `p003/p003-s01.json` 改变**。全体仍 **1533事件**，每系统ID集/顺序不增不删；全体仅 **1个type、1个duration、4个onset** 事件字段变化，null type13、null duration13、null onset138均不变；其余事件字段（音高、bbox、confidence、声部、tie/slur/tuplet、休止等）和全部其它系统逐字段不变。精确delta：`n008` type `32nd→16th`、duration `1/8→1/4`、onset仍`1`；后续 `n009→5/4`、`n010→3/2`、`n011→13/8`、`n012→7/4`。`n010/n011` 仍是32nd/1/8，`n012`仍是16th/1/4。
- `p003-s01` 仍 **4小节、事件数[12,11,12,12]、47事件**，47/47事件都有具体 `type/duration/voice/onset`；四小节按 `onset+duration` 的voice1末端由 `[15/8,2,2,2] → [2,2,2,2]`。顶层time `4/4 fallback→2/4派生`；四小节warning均由`time_signature_not_observed_in_this_crop_retained_line_default`改为显式`time_signature_derived_from_uniform_detected_durations_not_printed`；m1新增两层梁warning、m2原已有；m1–m3的slur/curve warning不变。uncertainties仍2条，顺序与ID变为`sem-time-derived-001`（ambiguous，无印刷拍号时由均匀时值总量派生）与`sem-key-fallback-001`（missing_evidence，调号fallback仍在）。结果 [p003-s01.json](artifacts/after-slice42/results/p003/p003-s01.json)。
- 真实新LineResult经 `NewRecognitionAdapter.toProofreadingPage` 进App JVM校对：**47 recognized notes／4小节**，每小节 `duration_ticks=960`，Score共47事件，40×tick120＋6×tick60＋1×tick240（合计5400 tick，包含同拍和弦时值，不是小节时钟）。这是真实LineResult→App层验证，不等于最终模拟器/iPad整本入口验收；本切片没有补造共干第二声部、休止或其它声部，也没有把这些单声部投影冒充整谱节奏/声部全对。

### 47.3 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品检测器单测 | **91/91 OK**（新增1条：轻灰度符干+两厚梁+恰一覆盖梁正例；一/三梁、缺覆盖梁、梁在符头下、stem_dir=both、raw16、符干过短、仅4px细线反例；四梁仍需走既有64分路径） | [python-unittest.log](artifacts/after-slice42/logs/python-unittest.log) |
| 真实 `local-detect` | 8次 / **29系统** exit0、stderr空；新身份/权重/params、逐系统结果SHA/计数一致；严格schema **29/29** | [logs](artifacts/after-slice42/logs/)、[results](artifacts/after-slice42/results/)、[schema报告](artifacts/after-slice42/schema-validation.json) |
| 真实前后回归 | **28/29份逐字节同**，仅p003-s01变；全体1 type+1 duration+4 onset变化，1533事件、null计数不变；p003-s01四小节末端[2,2,2,2]且top显式派生2/4、key fallback保留 | [验证汇总](artifacts/after-slice42/validation-summary.json)、[独立审计](artifacts/after-slice42/audit-light-stem-two-bar-slice.json) |
| App JVM / CLI / 编译 | **910/910**（112文件，0失败/错误/跳过；新增`realP003S01LightStemTwoBarRaw32ReconcilesWholeLineToTwoFour`：47 recognized notes/4小节/四小节960 tick/40×120+6×60+1×240）、CLI **29/29**（8文件，`--rerun-tasks` fresh）；iOS模拟器目标编译 **BUILD SUCCESSFUL** | [Gradle日志](artifacts/after-slice42/logs/gradle-app-ios.log)、[CLI fresh log](artifacts/after-slice42/logs/cli-fresh-rerun.log)、[验证汇总](artifacts/after-slice42/validation-summary.json) |
| 独立审计 | **120/120**；不导入生产者，标准库解码真实灰度PNG，重读raw/manifest/新旧29份/日志/JUnit，独立复算light stem连续列、所有合格参考列的2/3梁、全raw32上符干扫描、唯一覆盖梁、精确delta、时钟/派生拍号/不确定性/身份；`acceptance_claimed=false` | [审计脚本](audit_d053_light_stem_two_bar_slice.py)、[审计报告](artifacts/after-slice42/audit-light-stem-two-bar-slice.json) |

- **D-053 仍不能关闭**：本段只纠正p003-s01一个有直接像素证据的raw32→16th，使该线四小节时钟统一且显式派生2/4、可进App JVM校对。`p002-s03`仍有8条缺type与60个null onset，`p004-s02`仍有5条缺type与78个null onset；p003-s01本身仍未独立盲读审定其声部/印刷拍号/全字段语义，共干符头第二声部、其余休止/节奏/声部组合、其余曲线/关系、固定独立真值完整逐字段评分与最终模拟器/iPad整本入口仍未完成。累计仍关闭 **23**、公开队列 **50**；D-053仍唯一running，不开始 #06；G-A严格>99%与G-B单页≤10.0秒仍无同一最终包实测，未宣称达标。未新增独立缺陷编号。

**下一轮仍只继续 D-053**：先为已全部有具体字段的 `p003-s01` 建立/核对独立图像盲读节奏与声部真值，重点检查低音与上方符组是同时发声还是共用符干声部、四小节2/4派生是否与真实谱面一致；不把字段齐全或总量相等当整线语义通过，也不借拍号总量反推时值。随后继续 `p002-s03`/`p004-s02` 缺type、null onset与剩余曲线关系；只有独立证据足以唯一确定且不放松fail-closed时才补窄门，否则继续留空。不开始 #06。

## 48. 第四十三段：两名独立图像读者、四小节共干低音真值与当前真实输出评分（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：先完成上一段指定的 `p003-s01` 独立节奏/声部图像盲读、固定真值和评分。没有改产品源码、raw、模型权重、检测阈值、冻结契约、App 期望或真值来迁就输出；没有开始 #06。**

### 48.1 盲读方法与冻结真值

- 用两名全新子读者（`blind-rhythm-ab` 读小节1–2、`blind-rhythm-cd` 读小节3–4）各自只拿两张中性的 2 倍归一化印刷图切片；没有给它们任何 candidate ID、预测音高、raw 行或既有 LineResult。四张切片 SHA-256 依次为 `c7834511…06ec`、`99936219…8921`、`61ed4b3b…3d9`、`8804d0bc…32f2`；全图仍为 `4df665f0…0985`（2380×340）。原始答案先转写并哈希冻结为 [blind-rhythm-p003-s01.json](artifacts/after-slice43/blind-rhythm-p003-s01.json)（`9e8daf9c…ea2d`），后由 [构建器](build_d053_p003s01_rhythm_voice_truth.py) 只做一致性/哈希验证和扁平化，生成 [truth-p003-s01-rhythm-voice.json](truth-p003-s01-rhythm-voice.json)（`fc3d70d5…4703`）。**这是两名 AI 图像读者的独立视觉记录，不冒充人类签名，也不冒充音高/印刷拍号真值。**
- 图上首小节左侧可见印刷小节号「10」，裁图内没有印刷拍号；所以真值只裁定**相对小节1–4的可见节奏、同时发声列、声部层次和计数**，明确不裁定 pitch、printed meter、tie/slur、key、clef、bbox、confidence、barline_end 等。图内无附点、倚音、连音数字、休止符。
- 上声部（voice1）盲读四小节：m1 **10×16th + 2×32nd**（12个符头、9个发声列），m2 **8×16th + 2×32nd + 1×eighth**（11个符头、8列），m3 **10×16th + 2×32nd**（12个符头、9列），m4 **12×16th**（12个符头、8列）。每小节上声部可见符头时值沿列累计 **2 个四分音符**；之和 **47 个音符事件**。
- 下声部（voice2）四小节各恰有 **1 个四分音符**，在每小节第一列、onset `0`、duration `1`、voice `2`：它与上声部的第一个 **16th** 共用同一黑色低音 A3 符头，但有两条印刷符干。一名读者描述为“右侧向上符干接入左端两层符梁；左侧向下符干单伸到谱表下方，末端无符尾无符梁”，另一名独立读者对四小节给出相同节奏/层次。它不是上声部之后的下一拍，也不是八分/二分；**每声部的可见时值分别累计 2 与 1，不能相加为 3**，下声部并未印出剩余休止，本轮没有为凑拍号补造休止或补时值。
- 因此盲读真值共 **51 个应发声音符事件 = 47（voice1）+ 4（voice2）**；`truth_note_events_total=51`。这是本轮关键订正：上一段的“47/47 事件字段具体”只描述**当前输出已有的47个上声部音符**；加上图上有直接双符干证据的4个下声部四分音符后，覆盖率分母是 **51**，不能再用47/47称整线声部完整。

### 48.2 只离线评分当前真实输出（不反灌期望）

- 新增 [离线评分器](score_d053_p003s01_rhythm_voice_truth.py)：只在真实结果每小节按归一化 bbox 的 x 聚类可见列（不读预测 onset/type 来分列），再按实际 voice 配对；缺列/少符头/多音符都留在分母和 extras 中。真值字段完全来自已冻结盲读，不由候选 id 或预测填充。
- 对同一段第42轮真实 `recognition-cli local-detect` 输出 [p003-s01.json](artifacts/after-slice42/results/p003/p003-s01.json)（SHA-256 `865a59a4…281f`，仍与当前 lock/真实 worker 身份 `32cb4dac…ce4d`、weights `0d62838e…22cd`、params `20a813f4…9b55` 对齐）评分，见 [评分报告](artifacts/after-slice43/field-score-p003-s01-rhythm-voice.json)：**实际47音符（全部 voice1）、0休止，匹配真值47、缺4、extra 0**。这47个已发上声部事件在 `type/duration/dots/onset/voice/grace/tuplet` **七项各47/47、联合47/47**，所以不是上声部节奏错；但加上下声部后七项各 **47/51 = 0.921569**、联合精确 **47/51**，**缺的恰是四小节第一列的 voice2 四分音符（truth index 12/24/37/50）**。`acceptance_claimed=false`，不宣称 pitch/印刷拍号/全字段/整页/整本或 G-A/G-B。
- 独立[审计](audit_d053_p003s01_rhythm_voice_blind_slice.py)不导入构建器/评分器，重读源灰度 PNG、盲读、真值、真实候选、锁/worker身份和评分报告，并从真实像素独立复算：四次低音 A3 黑符头框内 `<128` 暗像素 **272/267/274/272**，向下连续 `<210` 符干分别在 x=**160/840/1419/2012**，run **225–272/225–272/225–271/225–274**（长48/48/47/50px），符干主体宽 **2/5/4/3px**，末端以下18行局部暗像素均为 **0**——即四小节各有明确**无符尾/无符梁的向下四分符干**；实际对应事件却都只有 `voice=1/16th/1/4/onset=0`。审计 **18/18** 通过，并保存每小节证据与独立 47+4 recount。

### 48.3 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| 新评分器单测 | **10/10 OK**：51事件双声部全对、删4下声部即47/51、同bbox不同voice不混淆、下声部错时值/错voice、少一个和弦符头、多余同列音、等值分数、uncertainty不排分母、不宣称pitch/meter/G-A | [scorer-unit-tests.log](artifacts/after-slice43/logs/scorer-unit-tests.log) |
| 真值构建与哈希绑定 | 2名读者/4张切片/全图/盲读/真值/候选全部绑定；51=47+4；无编造休止 | [truth-build.log](artifacts/after-slice43/logs/truth-build.log)、[validation-summary.json](artifacts/after-slice43/validation-summary.json) |
| 真实输出评分 | 47匹配、4缺失、0 extra；七字段联合47/51=0.921569；缺的均为 voice2 quarter onset0 duration1 | [评分报告](artifacts/after-slice43/field-score-p003-s01-rhythm-voice.json)、[scorer.stdout](artifacts/after-slice43/logs/scorer.stdout) |
| 独立像素/计数审计 | **18/18**；四低音黑符头与无尾向下符干像素实测、真实计数与报告逐项相等 | [审计报告](artifacts/after-slice43/audit-p003-s01-rhythm-voice-slice.json)、[审计stdout](artifacts/after-slice43/logs/audit.stdout) |

- **D-053 仍不能关闭**：本段只把先前“共干第二声部未另造事件”的疑点固定成独立图像真值与可复现评分——确认当前四小节各漏掉一个共用符头、向下无尾四分音符的 voice2 事件，故该线可见节奏/声部覆盖仅47/51；没有改产品去补它，也没有为下声部补造图上没有的休止。`p002-s03`仍有8条缺type/60 null onset，`p004-s02`仍有5条缺type/78 null onset；其余曲线/关系/节奏声部组合、固定独立真值完整逐字段评分与最终模拟器/iPad整本入口未完成。累计仍关闭 **23**、公开队列 **50**；D-053仍唯一 running，不开始 #06；G-A严格>99%与G-B单页≤10.0秒仍无同一最终包实测。**未新增独立缺陷编号**（这是 D-053 内既有“共干第二声部”缺口的明确真值实证）。

**下一轮仍只继续 D-053**：针对已由四小节真实像素和双读者固定的“同一低音A3符头：上声部16th、下声部无尾四分”最小实现，先核对冻结 LineResult/App 的 voice 与同时事件语义，在不破坏现有47个上声部事件、音高、bbox、confidence和全部不确定性的前提下，只在有直接双符干且无尾证据时补齐下声部事件（或如须改冻结契约则停下登记待决）；不得把下符干改写成上声部时值、按拍号猜休止或把47/51冒充通过。随后再回到 `p002-s03`/`p004-s02` 缺字段与其余曲线关系。D-053验收、双硬指标、iPad真机均未完成。

## 49. 第四十四段：真实共干符头无尾下符干窄门补齐10个下声部四分音符；p003-s01 冻结真值51/51（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：把上一段已由双读者和真实像素固定的“同一符头、上声部16th、下声部无尾四分”接到真实 LineResult，并严格验证没有再改坏任何旧事件。没有开始 #06，没有改 raw、模型权重、阈值、冻结契约、真值或既定验收标准。**

### 49.1 冻结契约与窄门实现

- 先核对冻结语义：[LineResult 1.1 schema](../../../../contracts/recognition/schema/line-result-1.1.schema.json) 允许同拍多事件通过具体 `voice` 区分；[新识别适配器](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/NewRecognitionAdapter.kt) 按真实 `voice` 分组、每个声部独立走自己的 onset 时钟并以 MusicXML `<backup>` 写出。因此共用同一印刷符头时，可以在不改字段、不新增契约的前提下写两条事件：原 voice1 的 16th 和一条独立 voice2 的 quarter。**没有改冻结 schema/解析器来迁就输出。**
- `semantic_producer.py` 新增 `_unflagged_downward_stem_evidence`：只从真实归一化灰度像素证明黑符头（`<128` 暗像素≥200）、下符干连续（`<210` 连续段≥40px）、符干主体窄（全程最大宽≤6px，即没有向侧方分叉的符尾/符梁）、尖端下方完整18行局部无墨（`<210` 像素=0）。阈值是审阅过的实测形状，不按 `system_id` 特判，也不把 raw 类型或拍号当像素证据。
- 新增 `_project_shared_notehead_lower_voice_events`，仅在**全部**条件成立时补一条下声部事件：该小节只有具体 voice1 音符、无休止/未定声部/附点/倚音/连音数，且完整 voice1 时钟末端恰为2个四分音符；唯一 onset0 事件是 raw-backed `note_16th/note_32nd`、raw `stem_dir=both`/`voice_slot=1`、dots/grace无，经既有上符梁/轻灰度证据投影后为 **16th/1/4/voice1**，无既有 tie/slur/fingering；恰有1条高置信 raw beam 在符头上方邻接其右缘，并且真实像素通过上述无尾下符干检查。
- 只有全部证据成立后，才追加一条 `quarter/1/onset0/voice2`，复用同一印刷符头的音高、bbox、confidence；原47个上声部事件不重写，原事件ID/顺序/字段不变，原有所有 warnings 和 uncertainties 不删不改。该小节新增显式 warning `shared_notehead_unflagged_downward_stem_projected_as_second_voice_quarter`。图上没有下声部休止，**没有补造任何休止**；共干处两声部时值不合并相加。raw、模型权重 `0d62838e…22cd`、params `20a813f4…9b55` 均未改。
- 新复合源码身份为 **`f5482e83dd10b197e9ef9bde1650ad6245afa10bfa77a4bc4ede69c722fbdf3b`**（旧 `32cb4dac…ce4d`）；worker 实测握手、`lock.json`、App 宿主常量三处同值。新回归更新了上一段只预期47音的断言：现应得 **51 recognized notes/4小节**、四小节均960 tick，Score有40×tick120、6×tick60、1×tick240、4×tick480；新增4个voice2四分音符均与各自小节首音共用bbox/confidence。不是改期望凑绿，而是补上原有真实缺陷后同步更严格的下声部断言。

### 49.2 新身份真实 before / after：29系统中26份逐字节不变，3系统各增下声部事件

- 用重建后的真实 `recognition-cli local-detect` 重跑8页（r5 p000–p006七页 + D-050输入）共 **29/29系统** exit0、stderr空；stdout 的 source/weights/params 与锁一致，逐系统 result SHA-256/事件数/小节数/uncertainty 数与落盘一致；严格 `line-result/1.1` schema **29/29**。完整结果/日志见 [after-slice44](artifacts/after-slice44/)。
- 与第42段旧29份真实输出比较：**26/29份逐字节相同**；变化仅 `p002-s02`、`p003-s01`、`p005-s01`。全局旧事件 **1533** 个全部保留（逐系统旧事件是新事件的精确前缀，ID、顺序、所有字段不变），总计新增 **10** 个下声部事件，总数 **1543**；所有旧事件字段和全部 uncertainty 逐项不变，仅新增事件及对应小节warning。

| 系统 | 小节事件数 before → after | 新增 voice2 四分（lower ← 同符头上声部） | 真实像素实测 |
|---|---|---|---|
| p002-s02 | [11,12,12] → [12,13,13]（+3） | m1 n036←n001、m2 n037←n012、m3 n038←n024 | 三处下符干 x=161/896/1640，run y=218–264（长47px），主体宽2/4/3px，头暗像素275/272/277，末端后18行暗像素均0；各有1条高置信上方raw beam |
| p003-s01 | [12,11,12,12] → [13,12,13,13]（+4） | m1 n048←n001、m2 n049←n013、m3 n050←n024、m4 n051←n036 | 下符干 x=160/840/1419/2012，run y=225–272/225–272/225–271/225–274（长48/48/47/50px），主体宽2/5/4/3px，头暗像素272/267/274/272，末端后18行暗像素均0；各有1条高置信上方raw beam |
| p005-s01 | [12,11,15,8] → [13,12,16,8]（+3；m4原有独立voice2 half未动） | m1 n047←n001、m2 n048←n013、m3 n049←n024 | 下符干 x=160/891/1506，run y=226–273（长48px），主体宽2/4/4px，头暗像素264/276/284，末端后18行暗像素均0；各有1条高置信上方raw beam |

- 10个新增事件均为原小节首列同一A3黑符头的 `quarter/duration=1/onset=0/voice2`，dots=0、无附点/倚音/连音数/既有关系。它们不改上声部任何 onset：原47个p003上声部仍逐项正确；其他两线是同一“无尾下符干+上高音16分接梁”形状在全29系统真实像素检查中命中的另外6个符头，**并非按系统名选择**。对 p002-s02、p005-s01 只登记像素与前缀回归证据，不冒充已建立整线独立盲读真值或全字段通过。
- p003-s01 对冻结盲读真值重新评分：**实际51音/0休止，匹配51、缺0、多0**；上47+下4在 `type/duration/dots/onset/voice/grace/tuplet` 七项各 **51/51**，联合精确 **51/51=1.0**，其中voice1 47/47、voice2 4/4。该成绩**仅限p003-s01可见节奏/声部**，不裁定pitch、印刷拍号（仍无印）、tie/slur等，不是全字段准确率、整页/整本、D-053验收或G-A/G-B。报告 [field-score-p003-s01-rhythm-voice.json](artifacts/after-slice44/field-score-p003-s01-rhythm-voice.json)；冻结真值未改：`truth-p003-s01-rhythm-voice.json` 仍 `fc3d70d5…4703`。

### 49.3 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品单测 | **93/93 OK**（新增1条完整投影正例及8类反例、1条像素helper正反例：无图/短干/断干/有符尾/尖端下墨/空心符头/raw非both/raw32无上梁/上声部小节约不满2/已有voice2等均拒绝） | [python-unittest.log](artifacts/after-slice44/logs/python-unittest.log) |
| 冻结真值评分器单测 | **10/10 OK**，期望/分母/真值未改 | [scorer-unit-tests.log](artifacts/after-slice44/logs/scorer-unit-tests.log) |
| 真实 `local-detect` | 8次/**29系统** exit0、stderr空、身份/权重/params/逐系统SHA与计数绑定；严格schema **29/29** | [after-slice44/logs](artifacts/after-slice44/logs/)、[results](artifacts/after-slice44/results/)、[schema-validation.json](artifacts/after-slice44/schema-validation.json) |
| 真实前后回归 | **26/29逐字节同**，仅3系统变；+10个voice2 quarter（1533→1543），旧事件/字段/不确定性全保留，仅新增对应warning | [validation-summary.json](artifacts/after-slice44/validation-summary.json)、[独立审计](artifacts/after-slice44/audit-shared-notehead-lower-voice-slice.json) |
| App JVM / CLI / 编译 | App JVM **910/910**（112文件，0失败/错误/跳过；真实`realP003S01SharedHeadUnflaggedDownStemAddsLowerVoiceQuarters`断言51音、4小节各960 tick、4下声部与原bbox/confidence一致）；CLI **29/29**（8文件，`--rerun-tasks` fresh）；`:tools:recognition-cli:installDist`与iOS模拟器目标编译 **BUILD SUCCESSFUL**；重装CLI后再次8次真实识别全绑定 | [gradle-app-cli-ios.log](artifacts/after-slice44/logs/gradle-app-cli-ios.log)、[cli-fresh-rerun.log](artifacts/after-slice44/logs/cli-fresh-rerun.log)、[验证汇总](artifacts/after-slice44/validation-summary.json) |
| 独立审计 | **61/61**；不导入生产者，标准库独立解码真实PNG、复算10处符头暗像素/连续下干/主体宽/尖端下18行、raw行与一条高置信上方梁，逐项核对旧事件为前缀、警告/不确定性、51/51评分、schema与JUnit；`acceptance_claimed=false` | [审计脚本](audit_d053_shared_head_lower_voice_slice.py)、[审计报告](artifacts/after-slice44/audit-shared-notehead-lower-voice-slice.json) |

- **D-053 仍不能关闭**：本轮只补了由直接像素证据唯一确认的“共干符头无尾下符干→voice2四分”一类，且只对p003-s01建立了该线可见节奏/声部冻结盲读并达到51/51；不把它外推到印刷拍号、pitch、tie/slur或整本。`p002-s03`仍有8条缺type/60个null onset，`p004-s02`仍有5条缺type/78个null onset；其余曲线/关系/节奏/声部组合、固定独立真值完整逐字段评分与最终模拟器/iPad整本入口仍未完成。累计仍关闭 **23**、公开队列 **50**；D-053仍唯一running，不开始 #06；G-A严格>99%与G-B单页≤10.0秒仍无同一最终包实测。**未新增独立缺陷编号**（补齐的是D-053既有“共干第二声部”缺口的这一已证实子类）。

**下一轮仍只继续 D-053**：回到仍有字段黑洞的 `p002-s03`（8条无type/duration、60个null onset）与 `p004-s02`（5条无type/duration、78个null onset），先核对对应小节的真实 raw/归一化像素和各声部时钟，分辨缺type是缺raw行还是真实休止/附点/符梁例，只有图像+raw+完整时钟能唯一确定时再补窄门；不拿本轮10个下声部事件去填补p003-s01上声部以外的未知，不猜拍号或补图上没有的休止。D-053验收、双硬指标、iPad真机均未完成。


## 50. 第四十五段：p002-s03 高分辨率缺行和弦成员与整行八组三连音恢复（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：在上一段已固定的“同符头下声部”之后，核对 `p002-s03` 的 8 条无 type/duration 与 60 个 null onset，并把同一谱面已有八组三连音窄门扩到 p002-s03 的真实形状。没有开始 #06，没有改 raw、模型权重、检测阈值、冻结契约、期望或既有真值。**

### 50.1 真实像素、候选列与八组三连音

- 真实 `p002-s03` 归一化灰度图 **2380×292**，与上一段同源归档于 [after-slice45/raw-evidence](artifacts/after-slice45/raw-evidence/)：`p002-s03.normalized.png`、`p002-s03.raw-adaptive.json`（183 行）、`p002-s03.candidates-sys3.json`（98 候选）、`p002.manifest.json`。manifest 的 `crop_sha256=23faa13c…cde2a57` 与真实 LineResult 相同。
- raw 含 **91 条 note 行（90×`note_32nd` + 1×`note_64th`）**、24 条 beam、16 条 `tupletNum`、3 条单小节线和 2 个原始 measure 框；reclip 后实际小节边界为 **30.15 / 1248.95 / 2364.8**。98 个 pitch 候选全部一一对应 98 个输出事件：**90 个 base + 8 个 `source=hi`/`highres_only`**。这 8 个候选都不是空墨幽灵：`source=hi`、仅 S 票、`in_staff=null`、`group_size=2`、在 raw note 行中心 3px 内没有同中心 raw 行，且同一候选列恰有一个 raw-backed 兄弟（同列 x 重叠 ≥80%、音符框纵向分离、写谱音高不同）；候选框内灰度 <128 暗像素分别为 **281/236/235/235/242/242/240/290**（8 个真实黑符头）。它们对应的输出事件恰为 `n011/n029/n035/n041/n047/n078/n084/n096`。
- 48 个候选列分属 2 个小节，**每小节 24 列：仅首列 3 个符头（含低音 A3），其余 23 列各 2 个符头**；每小节 49 个音事件 = 48 个和弦成员 + 1 个首列低音 A3。所有和弦成员 raw 的 `voice_slot=1`、无 dots/grace；其中 `n076` 的 raw 行虽写 `note_64th`（conf .372），实际三梁像素把它证明为普通 32 分三连音成员，而不是 64 分。
- 独立像素复算：每小节恰有 **8 条 raw beam 框**，每条框的归一化像素都含 **恰 3 条连续实梁**（条高 3–12px、梁间空隙 ≥3px，至少 85% 框宽）；8 条框各覆盖 3 个连续候选列、恰好不重不漏覆盖全部 24 列。每小节另有 **8 条高置信 `tupletNum` 印3**（共 16 条，conf .721–.997），每条恰落在某一束的 x 范围内、位于其上方 ≤120px，一束一标签。所有列均由 8 组三连音覆盖；这是实际印刷梁层与印3，不是按 x 间距或小节总量猜测。

### 50.2 只扩展已存在的完整八组和弦三连音窄门

- 既有 `_reconcile_chord_triplets_with_missing_sibling_and_beam_ink` 原只接受“48 个两音和弦成员 + 1 个独立 half 低音”，且 raw 和弦成员只能 32nd。本轮把它收窄扩展为两类真实观测形状：**(a) 48 个和弦成员 + 独立 half 低音；(b) 49 个和弦成员、仅最左一列为三音、其余 23 列为两音**。两类都要求 24 列、至少 1 个无 raw 行的和弦成员、每个缺行成员位于唯一 raw-backed 兄弟所在列、恰 8 条像素证实三梁的 beam 恰好覆盖 24 列且各有一高置信印3；若存在独立低音，其 half/2/另一具体声部仍须原样通过，并以其独立 duration 2 交叉核对 24 列三连音总量。只有以上全部通过，才把该小节全部和弦成员（包括原缺行成员）投影为 **`32nd / duration=1/12 / tuplet=3:2 / voice=1`**；`raw 32nd/64th` 的短音类别冲突由三梁像素决定，不把 raw64 原样当真。
- 实际真实结果：`p002-s03` **98/98 事件均为 `32nd / 1/12 / voice1 / tuplet{3,2}`**，每小节 49 事件、24 个不同 onset（`0, 1/12, …, 23/12`）、每列成员同 onset、voice1 末端恰为 **2** 个四分音符；顶值/每小节有效拍号由原来的 `4/4 fallback` 变为 **2/4 显式派生候选**（不是声称读到印刷拍号，`time_signature_derived_from_uniform_detected_durations_not_printed` 保留）。本段没有另造低音 voice2，也没有补图上没有的休止。
- 8 条原 `sem-missing-001…008` 全部保留 `event_id` 与 `missing_evidence`，只把 reason 更新为同列 raw-backed 兄弟 + 像素三梁/印3证据；`sem-key-fallback-001` 原样保留；旧的 `sem-time-fallback-001` 由 `sem-time-derived-001` 取代（仍 10 条 uncertainty）。
- 新复合源码身份 **`26464a0913ddff8accbb1e23003a4b381844e59c293b256133dd052141150343`**（旧 `f5482e83…df3b`），真实 worker `--print-identity`、lock.json、App 常量一致；权重 `0d62838e…22cd` 与 params `20a813f4…9b55` 未变。

### 50.3 真实 before / after：29 份中只有 p002-s03 改变

- 重建 CLI 后重跑 8 次真实 `recognition-cli local-detect`（r5 p000–p006 七页 + D-050 原 scan72 p3 裁图）共 **29/29 系统** exit0、stderr空；stdout 的新身份、权重/params、逐系统 result SHA/事件数/小节数/uncertainty 数均与落盘一致；严格 `line-result/1.1` schema **29/29**（见 [after-slice45](artifacts/after-slice45/)）。
- 与第44段 29 份真实输出相比：**28/29 份逐字节相同，仅 `p002/p002-s03.json` 改变**。全局事件仍 **1543**；全局空 `type/duration/onset` 由 **13/13/138 → 5/5/78**，恰好减少 **8/8/60**，全部来自 p002-s03；当前只剩 `p004-s02` 还有空字段（5 个缺 type、5 个缺 duration、78 个 null onset）。
- `p002-s03` 仍 98 事件、2 小节 `[49,49]`，事件 ID 集合不变但按新 onset 重新排序；仅 `type/duration/onset/voice/tuplet` 五个节奏字段变化：`type`9 处（8 条 null→32nd 加 `n076` 64th→32nd）、`duration`98、`onset`92、`voice`8、`tuplet`98；音高、bbox、confidence、dots/grace/rest、tie/slur 与原有其它字段逐项不变。旧 8 条 null type/duration、60 条 null onset 全变为具体值。
- `p002-s03` 的 8 条 `sem-missing` uncertainty保留、原因更新；`sem-key-fallback` 保留；旧时间 fallback 未决改为显式派生 2/4 未决。`p003-s01` 等其余系统的输出与本轮前逐字节相同；`p003-s01` 对未改冻结盲读真值重评仍 **51/51**（仅可见节奏/声部，pitch/印刷拍号未裁定）。

### 50.4 验证汇总与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品单测 | **94/94 OK**（新增 `test_shared_bass_three_note_first_column_chord_triplets_recover`：49 音/首列3音/8三梁/8印3正例；缺标签、缺梁、缺首列低音、错误和弦时值四类拒绝） | [python-unittest.log](artifacts/after-slice45/logs/python-unittest.log) |
| 固定盲读真值评分器单测 | 10/10 OK（真值/期望未改） | [scorer-unit-tests.log](artifacts/after-slice45/logs/scorer-unit-tests.log) |
| 真实 `local-detect` | 8次/29系统 exit0、stderr空、身份/权重/params/结果SHA与计数全绑定；严格schema 29/29 | [logs](artifacts/after-slice45/logs/)、[results](artifacts/after-slice45/results/)、[schema-validation.json](artifacts/after-slice45/schema-validation.json) |
| 真实前后回归 | **28/29 逐字节同**，仅 p002-s03 变；全局空字段 13/13/138→5/5/78；p002-s03 全 98 音字段具体、每小节24 onset/收于2/派生2/4；无其它事件/不确定性意外变化 | [validation-summary.json](artifacts/after-slice45/validation-summary.json)、[独立审计](artifacts/after-slice45/audit-highres-chord-triplet-slice.json) |
| App JVM / CLI / 编译 | App JVM **911/911**（112文件，0失败/错误/跳过；新增真实 `realP002S03HighresChordMembersAndEightTripletsEnterWholeLineProofreading`：98 recognized notes、2小节各960 tick、98事件 duration_tick40）；CLI **29/29**（8文件）；iOS模拟器目标编译 **BUILD SUCCESSFUL** | [gradle-app-cli-ios.log](artifacts/after-slice45/logs/gradle-app-cli-ios.log)、[验证汇总](artifacts/after-slice45/validation-summary.json) |
| 独立审计 | **69/69**；不导入生产者，重读真实灰度 PNG/raw/候选切片/新旧29份/真实运行日志/JUnit/锁；逐项复算 8 个 highres 候选暗像素与同列 raw-backed 兄弟、16 条像素三梁、16 个高置信印3、24×2 列覆盖、98 事件空字段归零与逐字段delta；`acceptance_claimed=false` | [audit_d053_highres_chord_triplet_slice.py](audit_d053_highres_chord_triplet_slice.py)、[审计报告](artifacts/after-slice45/audit-highres-chord-triplet-slice.json) |

- **D-053 仍不能关闭**：本段只覆盖 p002-s03 这一真实“八组三连音 + 同列高分辨率缺 raw 行和弦成员”窄类；它只是字段具体、三梁与印3证据真实、可进 App 校对，不是独立盲读的节奏/声部准确率，也不裁定 pitch/印刷拍号/全字段。`p004-s02` 仍有 5 条缺 type/duration、78 条 null onset（其 m1/m2 高置信 raw `tupletNum` 仅 6/5 个，8 组标签并未全部满足当前门），其余 p002-s03 的低音独立声部、曲线/关系、固定独立真值完整评分与最终模拟器/iPad 整本入口仍未完成。累计仍关闭 **23**、公开队列 **50**；D-053 仍唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。**未新增独立缺陷编号**（属于 D-053 既有的三连音/缺 raw 和弦成员缺口）。

**下一轮仍只继续 D-053**：只核对 `p004-s02` 的 5 个 highres-only 缺行和弦成员、8 组三连音和它每小节现有 6/5 个高置信 `tupletNum` / 其余低置信印3候选；先在真实归一化像素上确认每个印3与三梁是否足以形成完整 8 组一束一标签证据，只有整小节每项都能独立证实才复用当前窄门，否则保持 fail-closed，不放宽标签门、不把 p004-s02 的缺行/空 onset伪报修复。D-053 验收、双硬指标、iPad 真机均未完成。


## 51. 第四十六段：p004-s02 真实印3证据不完整，三连音门保持 fail-closed（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：只核对 `p004-s02` 的 5 个 highres-only 缺行和弦成员、8 组三连音和它每小节现有 6/5 个高置信 `tupletNum` / 其余低置信印3候选。没有开始 #06；没有改产品源码、raw、模型权重、检测阈值、冻结契约、期望或既有真值。**

### 51.1 真实 raw、候选列与缺失成员

- 用真实 S1 适配器在原始《彝族舞曲》PDF 第 5 页重跑（`--pages 5`，落盘 `p004-s01..s04`），把真实 `p004-s02` 的归一化灰度图、raw-adaptive 与单页候选切片归档到 [after-slice46/raw-evidence](artifacts/after-slice46/raw-evidence/)。真实 manifest 的 `crop_sha256=652747c0…c16b` 与 `after-slice45` 的当前真实 LineResult 相同；原始 4885×585 裁图的归一化图是 **2380×285**（SHA `fcb7c007…9211`），raw-adaptive 181 行 SHA `74b8b2fe…2446`，候选切片 SHA `deaf50e3…7903`。
- raw 181 行 = **91×`note_32nd` + 1×`note_64th` + 1×`note_half` + 29×`beam` + 15×`tupletNum` + 7×`tuplet_3` + 15×`spanEnd_tl` + 15×`spanEnd_tr` + 3×`barLine_single` + 2×`measure` + 1×`clef_G2` + 1×`grpSym_bracket`**。3 条小节线中心恰为 **29.85 / 1247.10 / 2364.90**；两个 raw `measure` 框都跨过中线，既有 `_reclip_overlapping_measure_boxes_to_barlines` 的横向裁正后为 `[29.85,132.5,1247.1,193.9]` 与 `[1247.1,133.8,2364.9,191.7]`（框的 y 范围保留不变）。
- 候选共 **98 = 93 base + 5 hi**，其中 `hi/highres_only` 恰为 index **63/93/99/112/130**（E5/G5/G5/A5/A5）。5 个候选都仅 S 票、`in_staff=null`、`group_size=2`，框内按 floor/ceil 包含边界计 `<128` 暗像素为 **295/300/301/227/234**，不是空墨幽灵。它们按归一化 bbox 与当前真实输出一一对应到 `n011/n041/n047/n060/n078`；每个候选在其候选列都恰有一个 raw-backed `base` 兄弟（index 62/92/98/111/129，A5/C6/E6/D6/D6），x 重叠率为 **1.0/0.995/1.0/1.0/1.0**，纵向净空 5.5/5.9/20.3/6.9/6.7px，写谱音高不同。
- 48 个候选列分成每小节 **24 列**；每小节第 1 列为 3 音、其余 23 列各 2 音，故候选事件为 m1 **49**（49 个和弦成员）、m2 **49**（48 个和弦成员 + 1 个独立 `half` 低音 D4）。这与 `p002-s03/p002-s04` 已实现的两种完整八组三连音形状一致，但还必须取得完整印3证据。

### 51.2 三梁像素成立，但印3不成立

- 独立像素扫描（不导入生产者）从原始 `beam` 行和归一化灰度 `128` 阈值重算：**m1、m2 各恰 8 条框证明含 3 条连续水平实梁**（每条梁高 3–12px、间隔 ≥3px、连续暗段 ≥85% 框宽）。16 条框按 ±16px 分别只命中 3 个连续候选列，且每小节 8 条框恰不重不漏覆盖全部 24 列。三梁条件确实成立，问题只在印3。
- raw 只有 **15 条 `tupletNum`**，不是八组×2 小节所需的 16 条。按当前产品门 `FLAG_EVIDENCE_CONFIDENCE_MIN=0.5`：
  - **m1**：共 8 条 `tupletNum`，但恰有 **6 条** ≥0.5（.968/.832/.986/.991/.965/.997），另 **2 条** 极低置信（.127/.117）且标签框在归一化图顶边被截断（框 y 起点分别为 −0.3、−0.0，实际可见暗行仅 7 行/7 行，不能证明完整印3）。高置信行只覆盖 8 束中的 **6 束**（0/1/2/3/4/6），第 5、7 束只由被截断的低置信行“对应”。
  - **m2**：共 7 条 `tupletNum`，只有 **5 条** ≥0.5（.939/.908/.975/.974/.966），另 2 条低置信（.285/.104）同样顶边截断（可见暗行 14/8 行）；高置信行只覆盖 **5 束**（0/1/2/4/7）。更关键的是 **第 6 束** `[1970.7,15.0,2052.3,55.4]` 同时没有任何 `tupletNum` 行中心落入其横向范围，且真实灰度在该框上方 `x=1970..2052, y=0..14` 的 `<128` 暗像素数为 **0**——这一束在输入裁图里完全看不到印3，无法独立证实为三连音。
- 因此两小节都过不了既有“每小节恰 8 条高置信印3、每束恰一标签”的完整窄门：m1 为 6/8，m2 为 5/8（即使把低置信行计入也只有 m1 8 行且 2 行截断、m2 7 行）。本轮**没有**把低置信 `tupletNum` 直接当真，**没有**按组数/拍号猜三连音，**没有**放宽 0.5 阈值或改成按 system_id 特判；因此没有可安全复用的新窄门。该现象是既有 **D-058**（raw `tupletNum` 会漏/误/低置信）的真实样本实证，不另立新编号；字段缺口仍归 D-053。

### 51.3 本轮是证据确认，不改产品也不冒充验收

- `p004-s02` 真实 LineResult 未改变（`after-slice45/results/p004/p004-s02.json`，SHA `7e1bef83…b4bd`）：仍 **98 事件 / 2 小节 [49,49]**，每小节 49 事件；`type/duration/onset` 仍为空 **5/5/78**（5 个 highres-only 事件恰为 `n011/n041/n047/n060/n078`，均为 `unassigned`/无时值/无 onset），7 条 uncertainty 原样（5 条 `sem-missing`、key/time fallback 各 1），顶层 4/4 fallback。未完成的 78 个 null onset 是 m1/m2 各 39，不得把无事件缺失当已解决。
- 产品源码/锁/权重/params 未变；venv 下 `worker.py --print-identity` 仍为源码身份 **`26464a0913ddff8accbb1e23003a4b381844e59c293b256133dd052141150343`**、权重 `0d62838e…22cd`、params `20a813f4…9b55`，与 `after-slice45/lock-identity.json` 逐字节相同。因无产品字节变化，本轮没有重跑整本 App/CLI/schema/29 系统 local-detect（旧的 29/29 schema 仍属同一未变产品身份，不是本轮新跑），只重跑 **Python 产品单测 94/94 OK** 与本轮独立证据审计 **42/42 pass**，不冒充产品全量回归或 G-A/G-B。
- [独立审计报告](artifacts/after-slice46/audit-p004-s02-triplet-failclosed-slice.json) `expectations_pass=true`、**`acceptance_claimed=false`**、`product_changed=false`。审计不导入生产者，独立解码 2380×285 灰度 PNG，重算 16 条三梁、24×2 列覆盖、15 条 `tupletNum`、四个顶边截断低置信框、第 6 束上方 0 暗像素、5 个 highres_only 候选/事件映射/暗墨/同列兄弟，以及既有 5/5/78 空字段；脚本：[audit_d053_p004s02_triplet_failclosed_slice.py](audit_d053_p004s02_triplet_failclosed_slice.py)。逐束标签对照图见 [p004-s02.triplet-label-contact-sheet-v2.png](artifacts/after-slice46/raw-evidence/p004-s02.triplet-label-contact-sheet-v2.png)。

### 51.4 验证汇总、仍不能关闭与下一轮

| 验证 | 结果 | 证据 |
|---|---|---|
| 真实 raw/候选/归一化图归档 | 181 行、98=93+5 hi、2380×285、manifest/结果 crop SHA 相同 | [raw-evidence](artifacts/after-slice46/raw-evidence/)、[验证汇总](artifacts/after-slice46/validation-summary.json) |
| 独立三梁/列/印3/高分辨率成员复算 | **42/42 pass**；m1 6/8 高置信、m2 5/8；m2 第 6 束无任何印3证据；5 个 highres 成员均真实有墨且同列有兄弟但不满足完整标签门 | [审计报告](artifacts/after-slice46/audit-p004-s02-triplet-failclosed-slice.json) |
| Python 产品单测 | **94/94 OK**（同一未变源码，fresh rerun） | [python-unittest.log](artifacts/after-slice46/logs/python-unittest.log) |
| 产品变更 | **无**；源码身份/权重/params 与 slice45 逐字节同；无新结果、无新身份、无 schema/App/CLI 本轮新跑 | [lock-identity.json](artifacts/after-slice46/lock-identity.json)、[validation-summary.json](artifacts/after-slice46/validation-summary.json) |

- **D-053 仍不能关闭**：本轮只确认了 p004-s02 的完整八组三梁 + 5 个真实缺行成员 + 15/16 印3（且其中 2 行/小节被截断）这一证据缺口；没有修复 bbox 外（或裁图顶边被切）的印3缺失，也没有把低置信三连音标记当真。p004-s02 仍 5 个缺 `type/duration`、78 个 null onset；p002-s03 还没有独立节奏/声部盲读真值、低音 voice2 未另造；其余曲线/关系、固定独立真值完整逐字段评分、最终模拟器/iPad 整本入口未完成。累计仍关闭 **23**、公开队列 **50**，D-053 仍唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。**未新增独立缺陷编号**（该印3漏检/低置信属于既有 D-058，字段缺口仍属于 D-053）。

**下一轮仍只继续 D-053**：不硬猜 p004-s02 的缺失印3，转去核对另一个仍透明未决的真实曲线簇 `p001-s04` 的 3 条重叠 raw curve（`sem-curve-ambiguous-001`）的实际墨迹归属与端点；只在归一化真实像素、弧墨迹和端点/声部/节奏都能独立证实且保持 fail-closed 时才补窄门，否则继续留证。p004-s02 保留为“三梁与缺行成员证据在、印3证据不足”的未决；不开始 #06、不宣称 D-053 验收或双硬指标达标。


## 52. 第四十七段：p001-s04 三重叠 raw curve 的两弧像素归属与两对圆滑线（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：核对 `p001-s04` m4 的 3 条重叠 raw curve（`sem-curve-ambiguous-001`）的实际墨迹、raw 框归属与端点，只在真实像素唯一确定时补窄门。没有开始 #06；没有改 raw、模型权重、检测阈值、冻结契约、真值或期望。**

### 52.1 真实像素与 2px 量化归属

- 真实 `p001-s04` 归一化灰度图 **2380×287**（SHA-256 `274e4bfd…43ae`）、raw-adaptive 83 行（`d732d450…83e8`）与 manifest 与此前同源；本轮复制到 [raw-evidence](artifacts/after-slice47/raw-evidence/)。raw 有 4 条 `curve`：raw74/.910 `[2242.8,25.6,2300.4,38.1]`、raw75/.896 `[2133.4,26.4,2186.9,41.3]`、raw81/.167（m1 入界弧，不在簇内）、raw82/.076 `[2122.7,20.3,2305.9,40.3]`。raw82 是横跨两条弧的低置信宽重复框，与 raw74、raw75 互相重叠，构成唯一 m4 重叠簇。
- 独立像素复算（不导入生产者）：在 m4 簇 `[2122,20,2306,42]` 中屏蔽所有非 curve raw 框，阈值 `<180` 的 8 连通残余墨迹**恰有两个**合格连通弧：
  - 左弧 `[2141,26,2179,31]`，**125 px / 39×6**；
  - 右弧 `[2247,24,2292,31]`，**122 px / 46×8**；两弧水平分离。
  屏蔽露出的唯一非曲线接触是底部 beam 的 y42 行 170 格，未被弧占用。宽框 raw82 完整包含两弧；raw75 只完整包含左弧、raw74 只完整包含右弧，但 top 分别比可见弧顶少 **0.4 px / 1.6 px**，是 detector 框的像素量化差而非另一条弧。2px 容差下，左弧的“不包含另一弧”框只有 raw75，右弧只有 raw74；raw82 因同时包含两弧被排除。没有按 system 名、音高或预测字段特判。
- 两弧各自的原点几何与旧端点规则独立核对：raw75 横向 ±12px 恰接 **n057 C6/onset 1/16th → n058 D6/onset 5/4/16th**，raw74 恰接 **n059 D6/onset 3/2/16th → n060 C6/onset 7/4/16th**；均在 m4、voice1、同为普通有谱音高且两端写谱音高不同，纵向带命中 0（弧高于音头），无第三列、无既有 tie/slur。因此只得到两条 LEGATO slur，不写 tie；m1 的 raw81 入界弧仍未决。

### 52.2 最小实现与真实 before / after

- 在 `semantic_producer.py` 先把既有残余弧计算抽为 `_qualifying_curve_arcs_from_pixels`，原单弧/单完整 owner 逻辑不变；新增 `_partial_span_curve_owners_from_pixels`，仅当残余**恰 2 条水平分离合格弧**、每弧恰有 1 个 2px 内含该弧且不含另一弧的 raw 框时返回两个 owner，并排除横跨两弧的重复框。`_project_curves` 将第二个 owner 放回待处理队列；端点/声部/音高/第三列/已有关系全部沿用原校验，仅对 resolve 的 owner 加既有 `overlapping_raw_curve_candidates_resolved_from_unique_connected_arc_pixels` warning。没有改 raw、权重、全局阈值、契约或真值。
- 新复合源码身份 **`0cc2d174cde618913122bc27d204b948caea257757a948c0cc513896b3b2ec4f`**（旧 `26464a09…0343`）；worker identity、`lock.json`、App 宿主常量同值；权重 `0d62838e…22cd` 与 params `20a813f4…9b55` 未变。
- 用最终 `installDist` 重建后的真实 `recognition-cli local-detect` 重跑 8 页（r5 p000–p006 + D-050 原 scan72 输入）共 **29/29 系统** exit0、stderr 空，逐系统 stdout 身份/结果 SHA/事件数/小节数/uncertainty 数与落盘一致，严格 `line-result/1.1` schema **29/29**。日志与结果见 [after-slice47](artifacts/after-slice47/)。
- 与 slice45 的 29 份真实输出比较：**28/29 份逐字节相同，仅 `p001/p001-s04.json` 改变**。p001-s04 仍 **59 事件 / 4 小节 [16,16,16,11]**，ID/顺序不变；恰为 `n057→n058` 与 `n059→n060` 写入互补 `slur={start/stop, kind:"legato"}`；m4 warnings 追加 `slur_endpoints_projected_from_isolated_raw_curve_geometry` 与 `overlapping_raw_curve_candidates_resolved_from_unique_connected_arc_pixels` 各一条；uncertainties **5→4**，只移除 `sem-curve-ambiguous-001`，保留 m1 `sem-curve-unresolved-001`、空白幽灵、time derived、key fallback。其他事件字段、音高、bbox、confidence、时值、onset、时值和全部 tie 不变。
- 全局仍 **1543 事件**；null `type/duration/onset` 仍 **5/5/78**；tie 端点仍 **16**，slur 端点 **72→76**，uncertainties **124→123**，全部变化只来自该线的两对 slur。D-053 仍未关闭：p002-s03 尚无独立盲读节奏/声部真值、p004-s02 仍 5 缺 type/5 缺 duration/78 null onset、p001-s04 m1 入界弧等其余曲线/关系、固定独立真值完整评分与最终模拟器/iPad 整本入口仍未完成。

### 52.3 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品单测 | **95/95 OK**（新增 `test_two_separated_curves_with_one_spanning_duplicate_resolve_from_pixel_owners`：双分离弧+单宽重复框正例；2px 外、缺部分 owner 反例） | [python-unittest.log](artifacts/after-slice47/logs/python-unittest.log) |
| 评分器单测 / 固定真值 | 10/10 OK；p003-s01 对未改 `truth-p003-s01-rhythm-voice.json` 仍 **51/51 七字段精确、缺 0 多 0**（仍只限可见节奏/声部，不裁定 pitch/印刷拍号/全字段） | [scorer 日志](artifacts/after-slice47/logs/scorer-unit-tests.log)、[评分报告](artifacts/after-slice47/field-score-p003-s01-rhythm-voice.json) |
| 真实 `local-detect` | 8 次 / **29/29 系统** exit0、stderr 空；身份/权重/params、逐系统结果 SHA 与 stdout 绑定；严格 schema **29/29** | [logs](artifacts/after-slice47/logs/)、[results](artifacts/after-slice47/results/)、[schema-validation.json](artifacts/after-slice47/schema-validation.json) |
| 真实前后回归 | **28/29 份逐字节同**，仅 p001-s04 变：59 事件不变，仅 4 个 slur 端点+1 条 warning+移除 1 条 uncertainty；全局 1543 事件/null 5/5/78/tie16 不变 | [validation-summary.json](artifacts/after-slice47/validation-summary.json)、[独立审计](artifacts/after-slice47/audit-two-high-curve-owners-slice.json) |
| App JVM / CLI / iOS | App JVM **912/912**（112 文件，0 失败/错误/跳过；新增 `realP001S04TwoHighCurvesResolveFromSeparatePartialRawOwners`，真实 p001-s04 进校对为 59 recognized notes、4 小节各 960 tick、2 条 LEGATO slur/4 端点、tie=0）；CLI **29/29**（8 文件，`--rerun-tasks`）；iOS 模拟器目标编译 **BUILD SUCCESSFUL** | [gradle 日志](artifacts/after-slice47/logs/gradle-app-cli-ios.log)、[验证汇总](artifacts/after-slice47/validation-summary.json) |
| 独立审计 | **78/78**；不导入生产者，独立解码真实灰度 PNG，复算两弧像素/bbox/2px 归属、宽重复框排除、端点对、精确 delta、全 29 系统 schema/哈希与真实 JUnit；`acceptance_claimed=false` | [审计脚本](audit_d053_two_high_curve_owners_slice.py)、[审计报告](artifacts/after-slice47/audit-two-high-curve-owners-slice.json) |

- **D-053 仍不能关闭**：本轮只解决 p001-s04 m4 这两条分离高弧的 raw owner 重叠子类，保留 m1 raw81 入界弧；p002-s03 仍无独立盲读节奏/声部真值，p004-s02 仍缺 5 type/5 duration/78 null onset；其余多音/低/长/开口/跨小节/跨页曲线、其余 tie/slur/tuplet、独立固定真值完整逐字段评分与最终模拟器/iPad 整本入口未完。累计仍关闭 **23**、公开队列 **50**，D-053 仍唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。**未新增独立缺陷编号**（该重叠重复候选属 D-053 既有曲线归属缺口；raw curve 置信/重复问题归 D-059 既有范围）。

**下一轮仍只继续 D-053**：核对 `p001-s04` m1 仍未决的 raw81 入界弧（`sem-curve-unresolved-001`）与前一页/前系统的可能续接和可见端点；没有跨页/前系统证据时仍保持不猜，不把本轮两条已证 slur 外推到 m1。随后再处理 p002-s03/p004-s02 其余缺口；D-053 验收、双硬指标与 iPad 真机均未完成。


## 53. 第四十八段：p001-s04 开场 raw81 是第 25 小节编号连笔，前系统 raw75 无法唯一续接（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：只核对 `p001-s04` m1 未决的 raw81 入界弧与前一系统 `p001-s03` 的可能续接和可见端点。没有开始 #06；没有改产品源码、raw、模型权重、阈值、冻结契约、真值或期望。**

### 53.1 真实 S1 重跑与像素/编号证据

- 用真实 `run_s1_local_adapter.py --pages 2` 重跑同一 `r5-s1-all` p001（exit 0、stderr 空、写出 4 系统 / 266 事件 / 16 条检测审阅不确定）。本轮 `p001-s04` 的归一化图（2380×287，SHA-256 `274e4bfd…43ae`）与 raw-adaptive（83 行，`d732d450…83e8`）同 slice47 逐字节相同；同时新归档同一物理页的 `p001-s03`（2380×238）和对照 `p001-s01`（2380×268）的真实 raw/归一化图，见 [after-slice48/raw-evidence](artifacts/after-slice48/raw-evidence/)、[adapter 日志](artifacts/after-slice48/logs/adapter.stdout)。
- `p001-s04` raw 共 4 条 `curve`，其中 m1 只有 raw81 `.167 [94.7,118.1,181.1,133.2]`。真实 600dpi 原裁图 3× 图直接可见印刷小节编号 **“25”**及其向右下延伸、并入顶谱线的连笔： [原始 600dpi 局部](artifacts/after-slice48/raw-evidence/p001-s04-opening-original-600dpi-3x.png)、[归一化 6×](artifacts/after-slice48/raw-evidence/p001-s04-opening-6x.png)、[raw81 红框 / 第一和弦蓝框 / 开梁绿框](artifacts/after-slice48/raw-evidence/p001-s04-opening-raw81-overlay-4x.png)。
- 真实像素独立复算：第一小节 `measure` 框从 y=131.8 起，顶谱线暗行恰为 y=131/132/133（各 2240 个 `<180` 像素），raw81 y 底 133.2 与顶谱线重叠 **1.4 px**。在 y110–130（排除谱线）阈值 `<180` 的开场连通墨迹为一个整体 `[101,111,173,130]`（**443 px**；“25”与连笔相连，不是分离的弧）；阈值 `<128` 的主连通块也已覆盖 `[103,111,164,127]`（258 px）。x=78–94、y=90–130 在三档阈值下均 **0 暗像素**，raw81 前没有从系统左缘独立进入的曲线墨迹；它从谱号右侧/编号所在处起笔，整体贴在顶谱线上方。
- raw81 的横向 12px 容差只命中 m1 首列的两个和弦音：`n001 D4`（bbox_px `[160.70,191.30,182.30,208.20]`）和 `n002 A3`（`[160.60,214.40,182.00,231.00]`），两者同为 `onset 0 / voice1`。它在 8px 纵向容差下**一个也不命中**：弧底到两个音头最高边分别差 **58.1 px / 81.2 px**；到该列开梁 `[177.3,145.6,366.1,170.5]` 也还有 **12.4 px**，缺口 x=170–182、y=134–144 在阈值 `<180` 下 **0 暗像素**。所以它不附着任何音头/符干/符梁，不是可命名的音乐弧；现有 `sem-curve-unresolved-001` 的“端点不是从左至右 onset 顺序”是两位同 onset 和弦横向兜底后的诊断，并不是把该连笔当成了已证曲线。
- 对照：同页真实 `p001-s01` 的入界 raw curve `.98 [103.2,128.7,170.6,138.8]` 位于谱表下方，距它唯一纵向命中的 `n001 A3 half` 音头顶边 **2.6 px**（≤8px），现行输出已单独命名 `event_id=n001` 并保留“open-ended incoming”未决。两者几何完全不同；后者是真实未闭合入界弧，raw81 是 25 编号尾部，不能混为同类：[p001-s01 对照 6×](artifacts/after-slice48/raw-evidence/p001-s01-opening-6x-control.png)。

### 53.2 前一系统 raw75 也不能补出唯一配对

- 同页前系统 `p001-s03` 的末小节右侧只有 raw75 `.959 [2294.4,38.6,2370.3,74.6]`，确实到达并略越过终止小节线 `[2361.1,54.6,2369.1,112.5]`，可视为右开口候选。但它横向只容差命中末列 `n071 B3`（bbox_px y=129.30–146.80）和 `n072 A3`（y=137.80–154.80），同为 `onset 7/4 / voice1`；8px 纵向容差同样 0 命中，弧底到两音头顶边分别差 **54.7/63.2 px**，并不附着某个音头。现行输出同样只有同 onset 兜底诊断 `sem-curve-unresolved-001`，没有命名端点。
- 两端各自是两个和弦成员（B3/A3 与 D4/A3），几何上无可选唯一成员；唯一相同写谱音高 A3 不足以证明跨系统延音线，且这两段弧印在谱表上方、明显不在 A3 音头上下 0–8px。两个系统是独立裁图，没有跨裁图的墨迹连续性；紧接着的 `p001-s04` 左端也没有除 raw81 编号连笔之外的第二个入界弧。因此既不能写成 A3 tie，也不能任选一个成员写成 slur：保持 `p001-s03` 与 `p001-s04` 两条未决，不向 App 注入任何 boundary hint，不加 tie/slur，不改事件字段。该 raw curve 误报归类既有 **D-059**（raw 弧漏/误与无 tie/slur 语义），未新增独立编号。

### 53.3 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| 真实 S1 适配器重跑 | exit 0、stderr 空；4 系统 / 266 事件；sys4 normalized/raw 与 slice47 逐字节同；sys3/sys1 新归档 | [adapter 日志](artifacts/after-slice48/logs/adapter.stdout)、[raw-evidence](artifacts/after-slice48/raw-evidence/) |
| 独立像素/几何审计 | **28/28**；不导入生产者，stdlib 解码真实 PNG，复算顶谱线、编号/连笔连通块、缺口墨迹、raw81 到两音头/梁的距离、前系统 raw75 命中与不可配对条件、对照 p001-s01 的真实 2.6px 附着、输出字节与身份锁；`acceptance_claimed=false`、`product_changed=false` | [审计脚本](audit_d053_p001s04_opening_curve_slice.py)、[审计报告](artifacts/after-slice48/audit-p001-s04-opening-curve-evidence.json) |
| Python 产品检测器单测 | **95/95 OK**（同一未变源码 fresh rerun，未新增/修改测试或期望） | [python-unittest.log](artifacts/after-slice48/logs/python-unittest.log)、[验证汇总](artifacts/after-slice48/validation-summary.json) |
| 产品变化 | **无**；worker 身份仍 `0cc2d174…ec4f`，权重/params 未变；未改动即未重跑 29 系统 local-detect/App/CLI，当前真实结果与 slice47 归档逐字节相同（`p001-s03` `19235ccf…ba1a`、`p001-s04` `b46f47d3…d900`） | [lock-identity.json](artifacts/after-slice48/lock-identity.json)、[slice47 outputs](artifacts/after-slice47/results/p001/) |

- **D-053 仍不能关闭**：本轮只证实 p001-s04 raw81 是编号连笔、前一系统 raw75 无法唯一配对；没有新增音乐关系，也没有清除现有 uncertainty（p001-s04 仍 59 事件 / 4 小节 / 4 条 uncertainty，p001-s03 仍 72 事件 / 4 小节 / 7 条 uncertainty）。`p002-s03` 仍无独立盲读节奏/声部真值，`p004-s02` 仍 5 缺 type/5 缺 duration/78 null onset，其余曲线/关系、固定独立真值完整逐字段评分、最终模拟器/iPad 整本入口仍未完成。累计仍关闭 **23**、公开队列 **50**，D-053 仍唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。**未新增独立缺陷编号**（编号连笔/假 raw curve 属既有 D-059，未决字段仍属 D-053）。

**下一轮仍只继续 D-053**：转回 `p002-s03` 的独立节奏/声部盲读真值与低音声部缺口（或 `p004-s02` 已确认不能补印3之外仍透明的字段），先只取一个真实系统/小节，以真实归一化图和固定盲读真值核对现有 98 音是否缺漏/多出，不把“字段有具体值”或“内置规则一致”冒充独立准确率；仍不开始 #06、不宣称 D-053、G-A、G-B 或 iPad 验收。

## 54. 第四十九段：p002-s03 独立盲读冻结 100 事件真值，现有 98 条上声部全中但缺两条下符干 voice2 四分音符（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：只建立 `p002-s03` 的独立图像盲读节奏/声部真值，并用它逐字段核对当前真实输出。没有开始 #06；没有改产品源码、raw、模型权重、检测阈值、冻结契约、App 期望或既有真值。**

### 54.1 独立盲读、冻结顺序与 100 个可见应发声事件

- 先只给四名全新、互不相通的子读者（每小节两名）中性灰度裁图：每小节两幅 3×原图切片（有少量重叠供拼接）和梁/低音局部近照；不给 candidate ID、预测音高、raw 行、先前 LineResult 或真值。源图为真实 `p002-s03` 归一化图 **2380×292**（SHA-256 `2b84b92c469bf5481da87e3492addf152f34776d2915760881f5f99425a6e67f`）；8 张中性图的哈希全部绑定在[盲读记录](artifacts/after-slice49/blind-rhythm-p002-s03.json)（`c79fd747…ba789e`）中，记录在读取真实输出前已冻结为 `blind_to_recognizer_output=true`。这是四名 AI 图像读者的独立视觉记录，**不冒充人类签名，也不裁定音高或印刷拍号**。
- 四名读者均读到：行首仅印有测量编号 **“36”**、高音谱号；两小节均无印刷拍号。每小节有 **8 组**带印刷 **3** 的符梁组，每组 **3 列**、共 **24 列**；所有符头均为实心，无附点/倚音/休止符号。首列向上符干串起 **3 个**符头（两个高于/在谱表，一个低音符头在谱表下方，向上符干连续印入该低符头右缘），其余 23 列各为 **2 个**向上符干符头；所以每小节向上符干共 `3+23×2=49` 个音符事件，两小节共 **98** 个上声部事件。
- 每小节这一个低音实心符头**同时**带着清晰的一根**无符尾、无符梁、无连音括号的向下普通符干**（与上符干左右分立并都接触同一椭圆符头），按可见记谱是下声部 **quarter / duration=1 / onset=0**；每小节 **1** 个，两小节共 **2** 个 voice2 事件。它和该小节首列向上符干组的第 3 个符头共享同一个印刷符头；不是第二个印刷音头。图上没有休止符，**下声部可见总时值只有 1 个四分音符，没有补造休止，也没有把它凑成上声部的 2 个四分音符**。
- 梁带数上，放大后的视觉读者出现 3/4/5 的分歧（四人的初读及近照重读都被原样保留在盲读记录 `beam_count_reader_reports`，**没有悄悄抹掉异议**）。因此改由**冻结归一化灰度源图本身**独立裁定：对 16 个组分别数“组内宽 ≥80% 的暗行且同排组外不是通栏谱线”的连续梁带；**16 组全部恰 3 道连续实梁**（逐组起止行见[审计报告](artifacts/after-slice49/audit-p002-s03-rhythm-voice-slice.json)）。再加上每组印刷 3（原始 `tupletNum` 16 行高置信，逐组恰 1 行，只作旁证），每组每音为 **32nd、三连音 3:2、实际 duration=1/12**；每小节 24 列 onset 为 `0,1/12,…,23/12`，上声部可见总时值 **2 个四分音符**。梁数裁定使用源像素与印 3，**没有使用识别器输出**。
- 由冻结盲读按从左至右、同列声部内从上到下扁平化，固定真值 [truth-p002-s03-rhythm-voice.json](truth-p002-s03-rhythm-voice.json)（SHA-256 `12b3923c123b93bb27ffaea5b4d6fb0c22048b97a541f9322e854c446606c102`，`truth_note_events_total=100`）：
  - voice1：**98** 个实心、32nd、`duration=1/12`、`tuplet={actual:3,normal:2}`，每小节 49；
  - voice2：**2** 个实心、quarter、`duration=1`、`onset=0`、无附点/倚音/连音，每小节首列 1 个；每小节一个低印刷符头由 voice1 的该列第 3 个 32nd 三连音成员和此 voice2 四分音符共享。
  - `pitch_truth_adjudicated=false`、`printed_meter_adjudicated=false`、`human_signature_claimed=false`；pitch、印刷拍号、tie/slur 等明确不裁定。

### 54.2 源像素独立复算：两条低音椭圆各有上、下两根符干

- 对真实 2380×292 灰度 PNG 直接复算（不导入构建器/评分器）：`m1 n003` 框 `[158.9,219.3,181.3,235.6]`、`m2 n052` 框 `[1302.6,218.9,1324.9,236.0]`，两框内 `<128` 暗像素均 **270**。
- 向下普通符干：m1 在 `x=160` 的 `<210` 连续 run 为 **y232–279（48px）**、主体最大宽 **2px**，末端以下再 18 行暗像素 **0**；m2 在 `x=1303` 为 **y232–280（49px）**、宽 **3px**，末端以下 18 行亦 **0**——实心低符头带清楚的普通下符干，无符尾/符梁。
- 向上符干：m1 在 `x=181` 从 **y46 连续到 y221（176px）**，上端接到该小节首组梁顶 `y=46.9`，下端印入该低符头（bbox 顶 y219.3）；m2 在 `x=1324` 从 **y45 到 y220（176px）**，上端接首组梁顶 `y=46.0`，下端印入低符头（顶 y218.9）。两处都是**同一低椭圆符头带上下两根符干**。因此它不是“一个恰好经过附近的无关竖线”，而是既参加向上符梁组、又单独带下符干的下声部事件；当前真实输出把该符头只算作 voice1 32nd，漏掉了同一符头的 voice2 四分音符。[逐项像素证据](artifacts/after-slice49/audit-p002-s03-rhythm-voice-slice.json) 保存在审计报告的 `low_shared_note_pixel_evidence`。

### 54.3 当前真实输出评分：98/100=0.98，漏 2 个下符干四分事件

- 评分用未改产品身份 `0cc2d174…ec4f` 的当前真实 `p002-s03` 输出（从 [slice47 结果](artifacts/after-slice47/results/p002/p002-s03.json) 复制到 [slice49 结果](artifacts/after-slice49/results/p002/p002-s03.json)，SHA-256 `6cf6df38…403e2`；与 slice45 的 p002-s03 逐字节相同）。仍是 **98 事件 / 2 小节 / 10 条 uncertainty / 0 休止**；98 条全部为 `32nd / duration=1/12 / onset按列推进 / tuplet3:2 / voice1`，两小节各 24 个 x 聚类列（首列 3、其余 23 列各 2），与盲读的 98 个上声部事件逐项对齐。
- 用新独立离线评分器 [score_d053_p002s03_rhythm_voice_truth.py](score_d053_p002s03_rhythm_voice_truth.py) 以固定 100 事件真值为分母（不由候选 ID/预测值填充期望，不排除任何 uncertainty）：
  - 实际 **98** 事件（0 休止），匹配期望 **98**、**缺 2**、**多 0**；
  - 按声部：voice1 真值 98、匹配 98、缺 0；**voice2 真值 2、匹配 0、缺 2**；
  - 七项可见节奏/声部字段 `type/duration/dots/onset/voice/grace/tuplet` 各 **98/100=0.98**；七项联合精确 **98/100=0.98**；已匹配的 98 条字段全对（98/98），但完整度只有 98/100，**不能再用“98/98 匹配”冒充整线完成**；
  - 两条缺失都是每小节第 1 列、truth index **49** 和 **99**，期望 `quarter / duration=1 / onset=0 / voice=2 / dots=0 / grace=false / tuplet=null`，缺事件、未作为休止或 uncertainty 排除；报告在 [field-score-p002-s03-rhythm-voice.json](artifacts/after-slice49/field-score-p002-s03-rhythm-voice.json)（SHA-256 `3f4618e0…b582c`）。
- **本轮只确认缺口，不冒充已修**：当前仍是 98/100 的可见节奏/声部覆盖；没有改变产品、raw、权重、params（权重 `0d62838e…22cd`、params `20a813f4…9b55`），没有改历史真值/期望。不给 full-field/整页/整本准确率或 G-A/G-B 结论。

### 54.4 验证、仍未关闭与下一轮

| 验证 | 结果 | 证据 |
|---|---|---|
| 独立盲读与真值构建 | 4 名只读图像读者、8 张中性图、2 小节；100=98 voice1+2 voice2；梁数读者分歧保留，源像素复算 16/16 组均 3 梁；冻结真值哈希 `12b3923c…c102` | [盲读记录](artifacts/after-slice49/blind-rhythm-p002-s03.json)、[构建器](build_d053_p002s03_rhythm_voice_truth.py)、[构建日志](artifacts/after-slice49/logs/truth-build.log) |
| 独立像素/评分审计 | **26/26 pass**；不导入构建器/评分器，独立复算 16 组梁带、24×2 列、98 个匹配上声部、2 个缺失下声部、两条低音椭圆上下符干、哈希与报告一致；`acceptance_claimed=false`、`product_changed=false` | [审计脚本](audit_d053_p002s03_rhythm_voice_blind_slice.py)、[审计报告](artifacts/after-slice49/audit-p002-s03-rhythm-voice-slice.json) |
| 新真值评分器单测 | **11/11 OK**（全 100 正例；98 上声部缺两下声部实际形态；同 bbox voice2；错 duration/voice/tuplet、多/缺、等价分数、uncertainty 不排除、无全量声明等） | [scorer-unit-tests.log](artifacts/after-slice49/logs/scorer-unit-tests.log) |
| 既有 p003-s01 评分器回归 | **10/10 OK**（真值/期望未改，仍 51/51 可见节奏/声部） | 同上日志 |
| 产品 Python 单测 | **95/95 OK**（未变产品源码 fresh rerun；没有新增或修改产品测试/期望） | [python-unittest.log](artifacts/after-slice49/logs/python-unittest.log) |
| 真实输出/产品变化 | **无产品变化**；源码身份仍 `0cc2d174…ec4f`，权重/params 未变；本轮未重跑真实 local-detect/App JVM/CLI/iOS 编译（沿用同身份 slice47 的当前真实输出，p002-s03 与 slice45 逐字节同） | [validation-summary.json](artifacts/after-slice49/validation-summary.json)、[SHA256SUMS](artifacts/after-slice49/SHA256SUMS)、[lock-identity.json](artifacts/after-slice49/lock-identity.json) |

- **D-053 仍不能关闭**：本轮为 `p002-s03` 建立了第一份独立图像节奏/声部真值，明确当前真实输出 **98/100**：98 条上声部 32nd 三连音全对，但每小节漏掉 1 个共享低印刷符头的独立下符干 voice2 四分音符（共 2）。`p004-s02` 仍 5 缺 type/5 缺 duration/78 null onset；其余曲线/关系、固定独立真值完整逐字段评分、最终模拟器/iPad 整本入口仍未完成。累计仍关闭 **23**、公开队列 **50**，D-053 仍唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。**未新增独立缺陷编号**（共享低符头的下声部四分漏写是 D-053 既有节奏/声部缺口，已在 p003-s01 证明过同类；本轮只是 p002-s03 独立盲读确认第二个实例，p004-s02 印3证据不足仍属既有 D-053/D-058）。

**下一轮仍只继续 D-053**：只实现已由独立盲读与双符干像素唯一证实的这一窄类——向上符梁组已包含的那个低印刷符头若同时有独立无符尾/无符梁的向下符干，则在该小节首列补一条共享同一 bbox/confidence 的 `quarter/1/onset0/voice2`，不改已有 98 条上声部事件、不补图上没有的休止、不猜其他系统；仅在证据全满足时启用并加正反例单测，再重建 CLI 重跑全 29 系统、App/CLI/编译/独立审计，复评 `p002-s03` 100/100 的可见节奏/声部结果。仍不开始 #06，不把该线成绩外推为整页/整本全字段准确率或 D-053、G-A、G-B、iPad 验收。

## 55. 第五十段：p002-s03 三连音共干低符头补 2 个独立下符干 voice2 四分，冻结真值 100/100（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：实现上一段独立盲读与像素唯一证实的窄类——整小节三连音符梁组已含的低印刷符头若同时有独立无符尾/无符梁下符干，则补一条共享同一印刷符头的 voice2 四分音符。没有开始 #06；没有改 raw、模型权重、检测阈值、冻结契约、盲读真值或既有期望。**

### 55.1 最小实现、证据门与边界

- [semantic_producer.py](../../../../tools/local-pitch-detector/semantic_producer.py) 保留既有 `_unflagged_downward_stem_evidence` 的默认 18 行完整尾部门槛和既有 `_project_shared_notehead_lower_voice_events`（p003-s01 等原结果不改），仅给前者增加可选 `min_visible_rows_below` 与可见行数记录。新增 `_shared_notehead_upward_stem_to_raw_beam_evidence`：在同一符头右缘列，要求暗像素从一条置信 raw `beam` 上方框内连续延伸到符头内（≥40px），以证明确实是“向上符梁组已包含的符头”，不把普通谱线或无关竖线当上符干。
- 新增 `_project_shared_notehead_beamed_triplet_lower_voice_events`，仅在整个小节已达到全部下列条件时启用：所有事件均为具体 voice1、实心、无附点、无倚音、`32nd/1/12/tuplet 3:2`，上下声部无既有 tie/slur/指法/技巧，完整时钟恰收于 2 个四分音符，且 onset 0 恰为 **3 个**不同高度的和声音。仅最低的 onset 0 事件可为共干低音；它的 raw 行必须是 `note_32nd`、有效 conf、`voice_slot=1`、`stem_dir` 为 `both` 或 `<na>`、无附点/倚音；真实灰度还必须同时通过普通下符干证据（≥200 个 `<128` 暗像素、连续窄下干 ≥40px、全程主体宽 ≤6px、**至少 10 行可见尾部**全空），以及上述上符干接 raw beam 证据。
- 只有证据全部满足才追加一条 `quarter / duration=1 / voice=2 / onset=0 / dots=0 / grace=false / tuplet=null`，原样共享该印刷符头的 step/alter/octave/staff/bbox/confidence；不改已有 98 条上声部事件、不补图中没有的休止、不按 system_id 特判、不碰数值/权重/阈值/契约。新增显式 warning：`shared_notehead_with_pixel_verified_upward_beam_stem_and_plain_downward_stem_projected_as_second_voice_quarter`。
- **边界更正（自查）**：上一段文字/审计写“下干后 18 行墨 0”，但该真实归一化图仅 **292px** 高，下干末端在 y279/y280，实际只可见图底 **11/10 行**。上一段 sum 的数组切片自动截断到图底，文字却写了 18 行。本段审计明确只记录 **11/10 行可见、这些行 0 墨**；窄门显式要求 ≥10 行可见且全空。旧 helper 的默认 18 行完整尾部要求不变。下干窄、连续、无侧向旗/梁分支以及共享符头上下双符干的结论不变，但不再声称检查过不存在的行。

### 55.2 最终身份、真实 29 系统重跑与精确前后

- 复合源码身份 `0cc2d174…ec4f` → **`bf60687217d6df43a6674e60059a93ac1acfe561aac9d557c4a58f57cb454953`**；[lock.json](../../../../tools/local-pitch-detector/lock.json) 与 [LocalRecognitionHost.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt) 同值，权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。保存到 [lock-identity.json](artifacts/after-slice50/lock-identity.json)。
- 用原 PDF `彝族舞曲（杨雪霏版）.pdf`（SHA-256 `36f29a89…0b1`）重建 15 页 S1 输入；对照已有真实 manifest，p002 四系统 `crop_sha256`、crop 尺寸与 `line_spacing_px` 全部相同。重建后的真实 `recognition-cli`（`:tools:recognition-cli:installDist`）对 r5 p000–p006 七页 + D-050 原 scan72 p003 输入共 **8 次 / 29 系统** exit 0、stderr 空；stdout 新身份/权重/params 与逐系统结果 SHA、事件/小节/不确定度数量全绑定，严格 `line-result/1.1` schema **29/29**。见 [logs](artifacts/after-slice50/logs/)、[results](artifacts/after-slice50/results/)、[schema 报告](artifacts/after-slice50/schema-validation.json)。
- 与上一已归档真实输出（slice47，29 份）比较：**28/29 逐字节不变，仅 `p002-s03` 改变**。p002-s03 两小节 `[49,49]` → **`[50,50]`**，98 → **100** 事件；每小节原 49 条事件按 ID、字段、顺序完全保留，末尾分别追加 `n099`（共享 `n003` 低 A3 的 bbox `[0.066765, 0.751027, 0.076176, 0.806849]`、conf 0.724）和 `n100`（共享 `n052` 的 bbox `[0.547311, 0.749658, 0.556681, 0.808219]`、conf 0.79）。两小节各追加恰一条上述 warning；非 measures 根字段与 10 条 uncertainties 全部不变。
- 真实灰度独立复算（不导入生产者）：m1 低符头 `<128` 暗像素 270、普通下干 x160 y232–279（48px、主体宽 2px、尾部可见 11 行 0 墨）、上干 x180 y46–227（182px）连续接入 raw beam `.623 [180.4,46.9,268.5,86.1]`；m2 低符头 270、下干 x1303 y232–280（49px、宽 3px、尾部可见 10 行 0 墨）、上干 x1323 y46–226（181px）接入 raw beam `.568 [1322.7,46.0,1409.0,86.5]`。两处是同一印刷符头同时带上下两根符干；raw 行 `stem_dir=<na>` 不能单独当“无第二声部”的否定证据，必须由像素双符干证明。
- 全局：旧 1543 事件/1527 音符/16 休止 → **1545 事件/1529 音符/16 休止**；null `type/duration/onset` 仍 **5/5/78**，uncertainty **123**，tie 端点 **16**、slur 端点 **76** 全不变。**p004-s02 也有一条真实下干像素候选，但其小节仍有 5 缺 type、5 缺 duration、39/39 个 null onset，不满足本窄门，逐字节不变且仍 fail-closed；不硬猜、不外推。**

### 55.3 固定真值复评、验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| 固定盲读真值评分 | 对未改 [truth-p002-s03-rhythm-voice.json](truth-p002-s03-rhythm-voice.json) 复评 **100/100**：98 个上声部 32nd 三连音 + 2 个 voice2 四分，voice1 98/98、voice2 2/2，缺 0 多 0；七字段各 100/100、联合 100/100；仍只限该线可见节奏/声部，不裁定 pitch/印刷拍号/全字段 | [评分报告](artifacts/after-slice50/field-score-p002-s03-rhythm-voice.json) |
| 旧 p003-s01 真值回归 | 未变真值仍 **51/51** 七字段精确、缺 0 多 0（47 上声部 + 4 下声部） | [评分报告](artifacts/after-slice50/field-score-p003-s01-rhythm-voice.json) |
| Python 产品单测 | **96/96 OK**（新增 `test_shared_notehead_beamed_triplet_plain_down_stem_adds_only_lower_quarter`：1 正例 + 14 类反例，覆盖 raw 属性/短尾/旗/下方墨/缺上干/低置信梁/非最低/时钟未满 2/既有 tie/只有两 onset0 等） | [python-unittest.log](artifacts/after-slice50/logs/python-unittest.log) |
| 评分器单测 | **21/21 OK**（p002-s03 11 + 旧 p003-s01 10，真值/期望未改） | [scorer-unit-tests.log](artifacts/after-slice50/logs/scorer-unit-tests.log) |
| 真实 local-detect | 重建最终 CLI 后 **8 次 / 29 系统** exit 0、stderr 空、身份/结果 SHA/计数绑定，严格 schema **29/29**；仅 p002-s03 变 | [logs](artifacts/after-slice50/logs/)、[schema-validation.json](artifacts/after-slice50/schema-validation.json) |
| App JVM / CLI / iOS | App JVM **912/912**（112 文件，0 失败/错误/跳过；真实 `realP002S03HighresChordTripletsAndSharedHeadLowerVoicesEnterWholeLineProofreading` 断言 100 音、每小节 2 声部、98×tick40+2×tick480、两小节各 960 tick、n099↔n003 / n100↔n052 共享 bbox/pitch/confidence）；CLI **29/29**（8 文件）；iOS 模拟器目标编译 **BUILD SUCCESSFUL** | [Gradle 日志](artifacts/after-slice50/logs/gradle-app-cli-ios.log)、[验证汇总](artifacts/after-slice50/validation-summary.json) |
| 独立审计 | **36/36 pass**；不导入生产者，stdlib 解码真实 PNG，独立复算两处下干/上干、至少 10 行可见尾、两端双符干、两处 raw 低行映射、29 系统差异/全局计数、schema、JUnit 与身份；`acceptance_claimed=false` | [审计脚本](audit_d053_p002s03_triplet_shared_head_slice.py)、[审计报告](artifacts/after-slice50/audit-p002-s03-triplet-shared-head-slice.json) |

- **D-053 仍不能关闭**：本轮只补完 p002-s03 已由独立盲读与双符干像素证明的 2 个共享低符头下声部四分；`p004-s02` 仍 5 缺 type/5 缺 duration/78 null onset，其余曲线/关系、固定独立真值完整逐字段评分、最终模拟器/iPad 整本入口仍未完成。累计仍关闭 **23**、公开队列 **50**，D-053 仍唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。**未新增独立缺陷编号**（p004-s02 缺字段和未证印3仍属既有 D-053/D-058）。

**下一轮仍只继续 D-053**：转去真实 `p004-s02` 的 5 个缺行/39+39 个 null onset 所在小节，以原始 600dpi 原页、归一化像素、raw 与已有 fail-closed 证据核对是否仍有不靠猜测即可证实的单小节形状（例如完整拍号/印3/三连音成员与声部时钟）；若缺证仍保留，不把本轮 p002-s03 的 100/100 可见节奏/声部成绩外推为整页、整本、全字段或 D-053/G-A/G-B 验收。

## 56. 第五十一段：p004-s02 顶边截断印3由整小节三梁/兄弟/时钟证据恢复，29 个真实输出字段空值归零（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：先核对 p004-s02 的 15 条低置信/截断印3与原始 600dpi 页，查明旧 S1 裁图顶边把印3切掉；确认简单扩裁会让局部检测器退化后撤回扩裁，只在语义投影用完整小节证据恢复 5 个缺行成员、1 个被误报为 64 分的和弦成员与 1 个像素双符干下声部四分。没有开始 #06；没有改 raw、模型权重、全局检测阈值、冻结契约、真值或盲读期望。**

### 56.1 根因证据：原页有第 8 个印3，旧裁图没有；简单扩裁不采用

- 旧 `p004-s02` 归一化图 **2380×285**（SHA-256 `fcb7c007…9211`）与 raw-adaptive 与第四十六段逐字节同。旧 S1 裁图 bbox 顶 `y=1681`（600dpi 页坐标）；本轮用 PDFBox 对同一原 PDF 第 5 页按 600dpi 重渲整页 **4958×7016**（[整页渲染](artifacts/after-slice51/raw-evidence/p004-page5.pdfbox-600dpi.png)，SHA-256 `61afb7b2…6806`；该渲染只作原始页证据，不进入产品）。原来 m2 第 6 束（0 基第 5 束）x 归一化约 1970–2052 的印3在整页 `x≈4180–4215、y≈1625–1670` 有 **586 个 `<180` 暗像素**，位于裁图顶边之上；旧归一化裁图同一束顶 13 行 `<128` 暗像素为 **0**。这把“检测器没检出印3”细分为两个原因：部分印3被裁图顶边截断（raw 低置信），第 6 束印3整字落在裁图外（raw 无行）。侧栏/文档已把该 S1 裁边缺陷登记为新的独立 **D-107**；与既有 D-058（raw 检测器印3漏/低置信）区分。
- 先尝试最小 S1 参数改动：向上空白容差 `spacing*0.75 → spacing*1.6`、向上最大步数 `spacing*8 → spacing*12`（向下不变）。重建后的 `prepare --all-pages` 确认 **63 个系统裁图有 36 个尺寸变化**，p004-s02 从 585px 高变 669px、所有 16 个印3完整可见；但同一未变 v12 检测器在这张更高的图上变差：p004-s02 由旧 98 事件/空 type 5 变为 **97 事件/空 type 7**（81×32nd+8×64th+7 unassigned+half），p004-s03 由 55 事件全具体变为 **5 个空 type**、49 个 null onset。这是扩裁引起的回归，不能为一条线牺牲已有线，故**该扩裁未采用并已撤回，最终产品文件不包含该 S1 改动**。负结果原样保留在 [after-slice51/negative-expanded-s1](artifacts/after-slice51/negative-expanded-s1/)（该对照只对 p004 一页、用扩裁的临时构建与前语义身份 `bf6068…` 跑出；随后撤掉扩裁再改语义，最终身份见 §56.2）。

### 56.2 最终窄门：完整八组三梁 + 顶边截断的 ink-backed 印3 + 独立半音符低音时钟

- 不碰 S1、不改 raw。只在 `semantic_producer.py` 的既有整小节和弦三连音 helper `_reconcile_chord_triplets_with_missing_sibling_and_beam_ink` 内扩展“印3证据”的读法：
  - 原本只信 `conf≥0.5` 的 `tupletNum` 行；现在对**低于 0.5 但框跨过裁图上缘**的行，只有在真实归一化灰度框的可见交集里仍有 **≥8 个 `<128` 暗像素**时才接受（实测 m1 两条低置信框 .127/.117 各有 24/34 暗像素，m2 两条 .285/.104 各有 41/34）。这不是全局放宽阈值：raw 行、`_valid_detector_confidence`、`conf` 字段、权重与所有全局门均未改；这是完整小节门内部的裁切字形证据。
  - 接受后 m1 为 **8/8** 组各恰一印3（6 高置信 + 2 顶边截断）；m2 为 **7/8** 组各一印3（5 高置信 + 2 顶边截断），剩下一组没有印3行。只有当：8 个像素证实三梁框各跨恰三列并覆盖全部 24 列；被接受的 7 个印3框**全部位于顶边/跨出顶边**且 ink-backed；至少 5 条高置信 + ≥1 条截断低置信；缺印组是 0 基**内部第 5 组**（不是边界）；本小节另有独立 `half/2/voice2` 低音，而 24 列×1/12 恰等于该低音的 2 个四分音符时，才把缺印组按整小节的三连音 3:2 处理。没有用系统名或音高特判，也不据此猜拍号；拍号仍由既有“统一派生”逻辑随后给出 `2/4`（显式派生，非印刷拍号）。
  - 为透明起见新增两条 warning：`beamed_chord_triplet_labels_recovered_from_top_clipped_ink_backed_printed_3`（两小节均有）和 `beamed_chord_triplet_measure_all_seven_visible_printed_3_labels_top_clipped_one_identical_unlabelled_three_bar_group_matched_to_independent_half_bass_clock`（仅 m2）。既有 `sem-missing-*` 五条不删，只按所在小节改 reason（m1 三条“one printed 3 each”，m2 两条“seven top-clipped … half-bass clock”）；其余未决理由保留。
  - helper 返回 `(reconciled_measures, label_modes)`；调用方把新 warning 写入相应小节，并在同一既有循环里重算 onset。之前 `_reconcile_beamed_chord_triplets` 报出的既有 warning 仍保留（该 helper 同样并入 `chord_triplet_reconciled_measures`）。
- 新复合源码身份 `bf606872…4953` → **`7ed43071bfd3f24638de920af02eec04831257241789253a26798d2a2c9687e6`**；[lock.json](../../../../tools/local-pitch-detector/lock.json) 与 [LocalRecognitionHost.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt) 同值；权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。证据见 [lock-identity.json](artifacts/after-slice51/lock-identity.json)。

### 56.3 真实 29 系统结果：仅 p004-s02 改变；全局字段空值 5/5/78 → 0/0/0

- 用最终重建 CLI 对 r5 p000–p006 七页 + D-050 scan72 p003 共 **8 次 / 29 系统** `local-detect`：全部 exit 0、stderr 空；每个 stdout 的身份/权重/params、结果 SHA、事件/小节/不确定度数与落盘完全一致；严格 `line-result/1.1` schema **29/29**。日志/结果/审计见 [logs](artifacts/after-slice51/logs/)、[results](artifacts/after-slice51/results/)、[schema](artifacts/after-slice51/schema-validation.json)、[独立审计](artifacts/after-slice51/audit-p004-s02-top-clipped-triplet-slice.json)。
- 与 slice50 的真实 29 份输出比：**28/29 逐字节不变，仅 `r5/p004-s02.json` 改变**（`7e1bef83…b4bd` → `a7a76311…99a4`）。`p004-s02` 旧 **98 事件 / 2 小节 [49,49] / 空 type5、duration5、onset78** → 新 **99 事件 / 2 小节 [50,49] / 空 0、0、0**：
  - 旧 98 条事件 ID、顺序、音高、bbox、confidence、tie/slur、rest 全保留；**新增 `n099`**：共享 `n003` A3 的 bbox `[0.066807,0.751579,0.076092,0.810877]`、conf 0.763，`quarter / duration=1 / voice2 / onset0 / dots0 / grace=false / tuplet=null`。像素复核：该音头 bbox `<128` 暗像素 **295**；下符干在 x=160、`<210` 连续 y约227–272（46px），尖下至图底可见空白 ≥10 行；上符干 x=180/181 `<210` 连续自 confident raw beam 上端约 y56 到音头 y224（169px）。这是与 `p002-s03` 同类的上下双符干、共享低印刷符头的第二声部四分；m2 的 `n052` 仍是原 `half/2/voice2/onset0` 不变。故 `p004-s02` 最终是 **97 个 voice1 32nd/1/12/3:2 + 1 个 voice2 quarter（m1）+ 1 个 voice2 half（m2）**，两小节 voice1 各 24 列收于 2 个四分音符，m2 低音 half 也收于 2。
  - 旧 5 个无 raw note 行的事件 `n011/n041/n047/n060/n078` 由同列 raw-backed 兄弟与三梁/兄弟/拍钟证据恢复为 `32nd/1/12/tuplet3:2/voice1/具体onset`；旧被报 `64th` 的 `n094` 也在整小节三连音上下文中按三梁证据改为 `32nd`。旧 ID 的精确字段差异：`type` 6、`duration` 97、`onset` 92、`voice` 5、`tuplet` 97；`step/alter/octave/dots/grace/rest/bbox/confidence/tie/slur` 均 0 变化。旧 98 条中没有被删除；`n099` 是唯一新增。总事件 1545→1546、音符 1529→1530、休止 16、uncertainty 123、tie 端点 16、slur 端点 76 全不变。
  - 顶层 `time` 由旧 `4/4` fallback 改为 `2/4`，来源为显式派生 `time_signature_derived_from_uniform_detected_durations_not_printed`；**没有声称读到印刷拍号**。两小节 warning 数 5→9；`sem-time-fallback-001` → `sem-time-derived-001`；`sem-key-fallback-001` 保留。其余 28 份真实输出的字节、事件、未决完全不变，说明本窄门没有外溢到已修正的 p002-s03/p002-s04/p003-s01 等。

### 56.4 验证、仍未关闭与下一轮

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品单测 | **97/97 OK**（新增 `test_top_clipped_triplet_labels_require_ink_and_whole_measure_context`：8 条顶边印3正例、缺内部第5组且 7 条全顶边截断 + 半音符低音正例；全可见缺标签、一条不完全截断、边界第0组缺、低置信框无墨四类反例均不恢复） | [python-unittest.log](artifacts/after-slice51/logs/python-unittest.log) |
| App JVM / CLI / iOS | App JVM **913/913**（112 文件，0 失败/错误/跳过；新增真实 `realP004S02TopClippedTripletsAndSharedHeadQuarterEnterWholeLineProofreading`：99 音/2 小节 [50,49]/97×tick40+1×480+1×960；`n099` 共享 `n003` bbox/pitch/conf；两小节各 960 tick、各 2 声部）CLI **29/29**（8 文件）；iOS 模拟器目标编译 **BUILD SUCCESSFUL** | [Gradle 日志](artifacts/after-slice51/logs/gradle-app-cli-ios.log)、[validation-summary](artifacts/after-slice51/validation-summary.json) |
| 独立审计 | **62/62 pass**；不导入生产者，stdlib 解码真实 PNG，独立复算 16 条三梁、24×2 列、印3接受规则/暗像素、缺印组 index5、m1 全8/m2 7条、两小节时值、共享音头上下符干、原页裁图上方印3、29 份差异与全局合计、schema、身份与 JUnit；`acceptance_claimed=false`、`D053_closed=false` | [审计脚本](audit_d053_p004s02_top_clipped_triplet_slice.py)、[审计报告](artifacts/after-slice51/audit-p004-s02-top-clipped-triplet-slice.json) |
| 真实回归 | 29/29 exit0/stderr 空、身份/结果绑定、schema29/29；28/29 字节同，仅 p004-s02 变；全局 null 5/5/78→0/0/0 | [logs](artifacts/after-slice51/logs/)、[validation-summary](artifacts/after-slice51/validation-summary.json) |

- **D-053 仍不能关闭**：本轮只补上 p004-s02 的缺字段/第二声部，并清掉了 29 份跟踪输出里最后 5/5/78 个 null；`p004-s02` 尚无独立节奏/声部盲读真值（四项真实线只有 p000 四系统 173 音、p002-s03 100、p003-s01 51 有固定节奏/声部真值），其余未决曲线/关系（如 p004-s02 的 key fallback、p001-s01/p001-s04/p005 边界等）、全字段独立真值和最终模拟器/iPad 整本真实入口仍未完成。累计仍关闭 **23**、公开队列 **50**，D-053 仍唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。**新登记 D-107**（S1 裁图顶边截断 `tupletNum`/印3，原页有印3但裁图外；简单扩裁会引起检测回归，未在本轮修 S1）。

**下一轮仍只继续 D-053**：先为 `p004-s02` 按 p002-s03 的方法建立独立图像节奏/声部盲读真值并逐字段评分（重点核对 97×32nd 三连音与 n099 下声部 quarter、n052 half，不冒充人类签名/不裁定音高或印刷拍号）；若有缺口只登记/按证据修，不外推成整页或整本准确率；仍不开始 #06，不宣称 D-053、G-A、G-B 或 iPad 验收。

## 57. 第五十二段：p004-s02 独立图像节奏/声部盲读真值 99 事件，真实输出逐字段 99/99（2026-12-23，仍 running，未验收）

**本轮仍只继续 D-053：先为 p004-s02 建立独立图像节奏/声部盲读真值并逐字段评分。没有开始 #06；没有改产品源码、模型权重、检测阈值、冻结契约、旧真值或 App 期望。**

### 57.1 四名全新图像读者只看中性裁图；原始报告与异议原样保留

- 唯一归一化来源为真实 `p004-s02` 图（2380×285，SHA-256 `fcb7c007…9211`，[源图](artifacts/after-slice46/raw-evidence/p004-s02.normalized.png)）。先把 9 张中性图（整线 2×、每小节左右重叠 3×、每小节上部符梁 3×、每小节低位 4×）复制到[隔离开关输入](artifacts/after-slice52/blind-input/)；[manifest](artifacts/after-slice52/blind-input/manifest.json) 绑定每一张图的尺寸与 SHA-256，图中没有识别器输出、候选 ID、音高答案、真值或代码。四名全新子读者互不相通、每小节两名，分别只读指定小节的四张图。
- 四名读者独立得到完全相同的结构：**每小节 8 组 × 3 个符梁列 = 24 列，每组上、下初读与近照复核都是 3 道梁**；m1 每列符头数 `[3,2,2,…,2]` 共 **49** 个带向上符梁的实心符头，m2 每列 2 个共 **48** 个。无附点、倚音、休止符号。m1 两名读者都看到第一列低印刷符头与上方符梁组共用，并另有一条无尾下符干：独立 voice2 四分音符；m2 两名读者都看到第一列下方有一个**独立空心**低符头、自带无尾下符干：voice2 二分音符。与真实像素一致：m1 低音头中心 99/99 像素 `<128`（实心），m2 中心 0/64 暗、36/64 极亮（空心）；m1 的上干 x180/181 从 y56 连续到 y224，下干 x160/161 连续到 y272，m2 独自下干 x1305/1306 连续到 y252。
- **原图裁切可见性的异议没有抹掉**：m1 两名读者都把第 5、6、8 组的印3 记为 `partial/clipped`，第 1–4、7 组记为完整 `3`；m2 读者 A 把 7 个可见印字残片都记 `partial/clipped`，读者 B 把第 1–5、8 组读成 `3`，两人都把第 7 组记 `partial/clipped`、第 6 组记 `absent`。所有原始报告逐项保存在[盲读记录](blind-rhythm-p004-s02.json)（`50acaee2…c5b8`），没有把异议改成一致。
- 梁数由冻结归一化源图独立复算：灰度 `<128`、符梁以上 y<125，长 60–130px 的短粗横段按相邻行 70% 横向重叠聚类，再按 95% x 跨度合并得到 **16 组、每组恰 3 条连续梁带**（[独立审计](artifacts/after-slice52/audit-p004-s02-rhythm-voice-slice.json) 给出全部 x 跨度与 y 带）。印3 的完整字形不由裁图残缺处猜：回溯原 PDF 第 5 页 600dpi 原始页带（[页带](artifacts/after-slice51/raw-evidence/p004-s02.orig600-page-band-y1500-2100.png)，`89e89114…fd74`），为 16 组各找到桥高 30–41px、`<128` 暗像素 402–622 的原始印字并生成中性标注 [16 组“3”接触表](artifacts/after-slice52/raw-evidence/p004-s02.orig600-printed-3-contact-sheet-3x.png)（`674c5f3c…bbd8`），肉眼逐格确认 **16/16 组都是完整印刷 3**。归一化裁图顶边截断印3是既有 **D-107**，本轮未修；本真值只把原页 600dpi 已可见的印字和归一化图的梁/符头/符干像素共同作为独立于识别器的证据。

### 57.2 冻结真值与当前真实输出逐字段评分

- 新增独立真值 [truth-p004-s02-rhythm-voice.json](truth-p004-s02-rhythm-voice.json)（`1d5e616b…dd65`，由 [builder](build_d053_p004s02_rhythm_voice_truth.py) 从冻结盲读记录生成，**不读预测、不读 raw 行、不读 App**）。真值 **99 个可见应发声事件 = 97 个 voice1 32nd 三连音 + 2 个 voice2 音符**：m1 共 **50** 个（49 个 voice1 `32nd/1/12/tuplet3:2`，列 1 有 3 个符头、其余 23 列各 2；时刻 0…23/12 推进，voice1 收于 2；另加 1 个共享第一列低印刷符头、普通下符干的 `quarter/1/onset0/voice2`），m2 共 **49** 个（48 个上述三连音 voice1，另加 1 个独立空心低符头的 `half/2/onset0/voice2`）。不补图上没有的休止；不裁定音高、印刷拍号、调号、连线或全字段。
- 用冻结真值对当前同身份 `7ed43071…87e6` 的真实 [p004-s02.json](artifacts/after-slice51/results/r5/p004-s02.json)（`a7a76311…99a4`；本轮未改产品，复用同身份原件）评分：[报告](artifacts/after-slice52/field-score-p004-s02-rhythm-voice.json)（`55f2c213…b704`）。**匹配 99/99、voice1 97/97、voice2 2/2、缺 0、多 0、休止 0**；`type/duration/dots/onset/voice/grace/tuplet` **各 99/99**，七字段联合 **99/99**。7 条 uncertainty 全部保留并留在分母内；报告明确 `full_field_accuracy_claim=false`、`pitch_truth_adjudicated=false`、`printed_meter_adjudicated=false`、`acceptance_claimed=false`。这只说明 p004-s02 的**可见节奏/声部**与独立盲读真值一致，不是整页、整本、全字段、G-A 或 G-B 验收。

### 57.3 验证与仍不能关闭 D-053

| 验证 | 结果 | 证据 |
|---|---|---|
| 独立盲读/真值 | 4 名只读图像读者、9 张中性图；4 份原始报告哈希逐一保存；2 小节各 8 组×3 列、三梁；m1 49+1、m2 48+1；真值 99 事件；盲读可见性异议原样保留，16/16 完整印3由原页 600dpi 接触表裁定 | [盲读记录](blind-rhythm-p004-s02.json)、[真值](truth-p004-s02-rhythm-voice.json) |
| 新评分器单测 | **12/12 OK**：99 全对、仅缺 2 个 voice2 的实际形态 97/99、同 bbox 共干 voice2 仍独立、m2 分离半音符对齐列 1、错时值/错声部/错连音/缺一符头/多余音/等价分数/uncertainty 不进分母/无全量声明 | [测试](test_score_d053_p004s02_rhythm_voice_truth.py)、[日志](artifacts/after-slice52/logs/scorer-unit-tests.log) |
| 真实输出评分 | **99/99**，七字段各 99/99，缺0多0，真实输出 7 uncertainties 保留 | [评分报告](artifacts/after-slice52/field-score-p004-s02-rhythm-voice.json) |
| 独立审计 | **116/116 pass**：stdlib 解码真实归一化 PNG 与原页 600dpi 页带，独立复算 16×3 梁、16 个印字 ROI 墨量、m1 实心/双符干、m2 空心/独立半音符、99 事件真值、真实输出七字段、哈希和产品锁；不导入 builder/scorer/生产者 | [审计脚本](audit_d053_p004s02_rhythm_voice_blind_slice.py)、[审计报告](artifacts/after-slice52/audit-p004-s02-rhythm-voice-slice.json) |
| 产品变更/回归 | **无产品变更**：`source_sha256` 仍 `7ed43071…87e6`，权重/params/锁不变；本轮只跑评分器单测 12/12 与独立审计 116/116，**未重跑产品回归**；同身份 slice51 既有 Python 97/97、App JVM 913/913、CLI 29/29、iOS 模拟器编译通过、schema 29/29 原样保留 | [验证汇总](artifacts/after-slice52/validation-summary.json) |

- **D-053 仍不能关闭**：本轮补上 p004-s02 的独立节奏/声部盲读真值与真实评分，并确认其 99 个可见节奏/声部事件全部对上；但 p004-s02 仍有 **7 条透明 uncertainty**（5 条无 raw note 行的 `sem-missing-*`、1 条派生时间 `sem-time-derived-001`、1 条无可见调号的 `sem-key-fallback-001`），其音高/印刷拍号/调号/连线及全字段真值未裁定；其余真实系统（p001-s01/p001-s03/p001-s04/p005 边界与 p006-s01 等）尚有未决曲线/关系，固定独立真值完整逐字段评分和最终模拟器/iPad 整本真实入口仍未完成。累计仍关闭 **23**、公开队列 **50**，D-053 仍唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。**未新增独立缺陷编号**（裁边为既有 D-107，缺 raw 行/曲线属既有 D-053/D-058/D-059 范围）。

**下一轮仍只继续 D-053**：核对剩余真实系统里仍透明未决的曲线/关系（优先 p001-s03 m4、p001-s04 m1、p006-s01 m1 的反向/中间列未决），只在原页像素、可见端点、声部/节奏/端点身份全部独立证实且保持 fail-closed 时才补窄门；同时不再改写既有盲读和真值。仍不开始 #06、不把本轮单线的 99/99 外推成整页/整本/全字段准确率，也不宣称 D-053、G-A、G-B 或 iPad 验收。

## 58. 第五十三段：p006-s01 同声部延音线跨过另一声部印刷列窄门（2026-12-23，仍 running，未验收）

**本轮只继续 D-053：恢复 `p006-s01` m1 两条 voice2 A3 quarter 之间、跨过 upper-voice 印刷列的 raw tie；不改 raw、模型权重、检测阈值、冻结契约或任何既有真值/期望。没有开始 #06。**

### 58.1 独立原图/raw 证据：低位弧只接同声部 2 的两个 A3

- 真实 `p006-s01` 归一化图 **2380×291**（[源图](artifacts/after-slice53/raw-evidence/p006-s01.normalized.png)，SHA-256 `c570acfa…d8b4`）与 raw-adaptive（[原件](artifacts/after-slice53/raw-evidence/p006-s01.raw-adaptive.json)）与 slice33 归档逐字节相同；低音局部见 [4×原图](artifacts/after-slice53/raw-evidence/p006-s01-m1-low-voice-tie-4x.png) 与 [蓝框端点/红框弧标注](artifacts/after-slice53/raw-evidence/p006-s01-m1-voice-tie-overlay-4x.png)。
- raw 第 **12** 行是低位 `curve`，conf **0.997**，`xyxy=[189.2,230.6,323.6,243.2]`，框内 `<180` 暗像素 **456**；真实像素中它是谱表下方、两端分别朝向两个低音 A3 的弧，不是通栏线或编号。它原先把 old output `p006-s01` m1 留成 `sem-curve-unresolved-002`（“another printed event column lies between the two raw curve endpoints”）。同 m1 另一条 raw curve 第32行 `[104.8,95.4,168.7,104.8]` 是既有高位入界弧（`sem-curve-unresolved-001`），本轮保持未决。
- 曲线两端的当前真实事件：`n002` 为 **A3 / quarter / duration=1 / onset=0 / voice=2**，bbox px `[169.9,211.4,190.0,227.2]`；`n006` 为 **A3 / quarter / duration=1 / onset=1 / voice=2**，bbox px `[324.8,211.5,345.9,227.3]`。曲线到两音头下缘的纵向间隙为 **3.4 / 3.3 px**（均 ≤8px）；水平中心为 179.95 / 335.35，曲线框位于两端之间并经既有 12px 端点容差连接。两处音头框内 `<128` 暗像素分别 **232 / 249**（实心）。
- 按既有严格列顺序，两个端点之间真正落在两中心之间的只有 **`n005`：D5 / quarter / voice=1**（中心 318.95；其 bbox y=137.5–153.1，距曲线顶 230.6 有 >8px，不在弧的纵向带）。它是另一具体声部的普通有音高音符，不是第二个 voice2 事件；voice2 的这两个 A3 同写谱音高、同具体声部且 `0+1=1` 连续，几何和时值都闭合。

### 58.2 最小实现：只放开“其他具体声部的印刷列严格夹在中间”的同声部同音 tie

- [semantic_producer.py](../../../../tools/local-pitch-detector/semantic_producer.py) 的 `_project_curves` 在既有“端点已有 tie/slur”之后、原“任何中间印刷列”拒绝之前，增加一个窄分支：只有 **两端同写谱音高 `(step, alter, octave)`**、**同具体声部且为普通有音高音符**、**严格 x 中间出现的每一个印刷事件都是另一具体声部的普通有音高音符（非休止、非 grace、voice 非空/未定/同声部）** 时，才允许绕过中间列拒绝；之后仍走原全部门槛（端点、时值、连续时钟、无既有关系、写回成对 tie）。任何未知声部、休止、grace、同声部中间列或其他非普通音都不满足这个例外，保持原 fail-closed。
- 新增 [语义单测](../../../../tools/local-pitch-detector/test_semantic_producer.py) `test_same_pitch_tie_in_one_voice_may_cross_only_other_voice_columns`：1 个同音高同声部 tie 跨 voice1 列的正例，以及同声部中间音、未知声部、休止、端点时钟不连续的 4 类反例。它证明放开的只是已独立 evidenced 的声部隔离 tie 形态，不是把任意长曲线当 slur/tie。
- 没有改 raw 行、音高、时值、onset、声部、bbox、confidence、已有 tie/slur、拍号/调号、模型权重、全局阈值或冻结契约。新复合源码身份 `7ed43071…87e6` → **`8d80eac96350b0169805cb116a5cec556df2d177cd7c93c3c610033822d936ba`**；[lock.json](../../../../tools/local-pitch-detector/lock.json) 与 App [LocalRecognitionHost.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt) 同值，权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。

### 58.3 真实 29 系统前后：仅 p006-s01 改变，保留原有不确定性

- 重建最终 CLI 后，对 r5 p000–p006 七页 + D-050 原 scan72 p003 输入共 **8 次 / 29 系统** `local-detect`：全部 exit 0、stderr 空；stdout 新身份/权重/params、逐系统 result SHA/事件数/小节数/uncertainty 数与落盘一致，严格 `line-result/1.1` schema **29/29**。见 [日志](artifacts/after-slice53/logs/)、[结果](artifacts/after-slice53/results/)、[schema 报告](artifacts/after-slice53/schema-validation.json)。
- 与 slice51 的 29 份真实输出比较：**28/29 逐字节不变，仅 `r5/p006-s01.json` 改变**（`efa1742d…a6b9` → `37f2c998…1918`）。`p006-s01` 保持 **4 小节 / 40 事件 [6,13,10,11]**、音高/时值/onset/voice/bbox/confidence 与所有其他字段不变；只有 `n002.tie={start:true,stop:false}`、`n006.tie={start:false,stop:true}` 与 m1 的既有 `tie_endpoints_projected_from_isolated_raw_curve_geometry` warning 变化。旧 `sem-curve-unresolved-002` 被移除，m1 的 `sem-curve-unresolved-001`、`sem-time-derived-001`、`sem-key-fallback-001` 原样保留（4→3 条 uncertainty）。
- 全局：`events=1546`、`notes=1530`、`rests=16`、null `type/duration/onset` 仍全为 **0/0/0**，slur 端点 **76** 不变；tie 端点 **16→18**、uncertainty **123→122**。新增的 App 真实输入回归 [NewRecognitionRealInputTest.kt](../../../../ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt) `realP006S01VoiceTwoTieAcrossInterveningUpperVoiceEntersProofreadingScore` 断言 38 recognized notes、4 小节、40 Score 事件、恰 1 个 tie start/stop 同组 A3、无 TIE 错误。

### 58.4 验证与仍不能关闭 D-053

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品单测 | **98/98 OK**（新增 1 个正例+4 个反例） | [python-unittest.log](artifacts/after-slice53/logs/python-unittest.log) |
| App JVM / CLI / iOS | App JVM **914/914**（112 文件，0 失败/错误/跳过；含新真实输入回归）；CLI **29/29**；`:ios:app:compileKotlinIosSimulatorArm64` **BUILD SUCCESSFUL** | [Gradle 日志](artifacts/after-slice53/logs/gradle-app-cli-ios.log)、[junit-summary.json](artifacts/after-slice53/junit-summary.json) |
| 真实 `local-detect` | 8 次 / **29/29** 系统 exit0、stderr 空；身份/result SHA 全绑定；严格 schema **29/29**；仅 p006-s01 变 | [results](artifacts/after-slice53/results/)、[schema](artifacts/after-slice53/schema-validation.json) |
| 独立审计 | **27/27 pass**；不导入生产者，stdlib/Pillow 独立重读真实 PNG/raw/29 份前/后输出/日志/schema/锁/App 常量并复算像素 456、端点间隙 3.4/3.3、严格中间列仅 n005 voice1；`acceptance_claimed=false`、`D053_closed=false` | [审计脚本](audit_d053_p006s01_voice_tie_slice.py)、[审计报告](artifacts/after-slice53/audit-p006-s01-voice-tie-slice.json)、[验证汇总](artifacts/after-slice53/validation-summary.json) |

- **D-053 仍不能关闭**：本轮只增加一个已由真实归一化像素/raw/独立输出证实的同声部同音高 tie 窄类；`p001-s03` m4 的高位 raw75、`p001-s04` m1 的 raw81（已证为小节编号连笔）仍没有可投影证据；`xpage/xsys` 边界类继续保持 hint 由 App 配对；固定独立真值的全字段、其余真实关系与最终模拟器/iPad 整本真实入口仍未完成。累计仍关闭 **23**、公开队列 **50**，D-053 仍唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，未宣称达标。**未新增独立缺陷编号**（残余曲线属既有 D-053/D-059，边界配对属既有实现）。

**下一轮仍只继续 D-053**：优先用真实模拟器/最终 App 整本入口复核当前包（含本段新 tie 与既有边界配对），记录剩余阻断；仍不开始 #06、不宣称整页/整本准确率、G-A、G-B 或 iPad 验收。

## 59. 第五十四段：最终 App 15 页整本入口在第 1 页即被 S1 分行错配阻断；登记 D-108（2026-12-23，仍 running，未验收）

**本轮只继续 D-053 的最终入口验收：从当前源码重编最终 App，在独立克隆的同款 iPad 模拟器上走真实界面导入原 15 页 PDF、预检、开始识别，不写死任何识别结果、不让 App 改走旁路。第 1 页即失败，未保存任何新校对稿或整本；没有改产品源码、raw、权重、阈值、契约或既有真值。发现的新阻断登记为 D-108，本轮不修。**

### 59.1 真实界面操作：原 15 页 PDF 导入成功，第 1 页预检清楚，7 行检测后拒绝合成

- 原 PDF `彝族舞曲（杨雪霏版）.pdf`（SHA-256 `36f29a89…70b1`，15 页）只复制到克隆模拟器的原谱导入夹具目录，由系统文件选择器真实选择。克隆为 `D053-FinalEntry-R145`（UDID `2097422D-47D1-453F-8588-36F6EDE36FC0`），源模拟器保持不动。当前 App 由 [build_app.sh](../../../../ios/build_app.sh) 重建，候选与克隆内已安装 `GuitarScore` 均为 **`c3cdba68…e952`**；真实宿主为同轮当前 identity **`8d80eac9…36ba`**（权重/params 未变）。
- 真实 UI 日志记录导入卡片 **「彝族舞曲（杨雪霏版）, 15 页」**、第 1 页原图、预检 **「这张谱面看起来很清楚」**、点击「开始识别」后显示 **「新识别：本地检测器读取第 1/7 行」**。随后界面到 **「识别失败」**，错误原文为 **「新识别事件 p000-s05/n005 缺少可解析时值，拒绝合成占位谱」**。XCUITest 在首个页面超时断言处失败：**104.262 秒、退出 65**；从未到第 2 页，也未到任何校对可保存/整本打开步骤。克隆 `Documents/Library` 仍是原有两个校对稿和旧整本，没有新增 `rqp-36f29…` 或新 `mx-book-*`。
- 截图见 [原 PDF 第 1 页](artifacts/after-slice54/screens/r145-page1-01-original.png)、[预检](artifacts/after-slice54/screens/r145-page1-02-preflight.png)、[真实失败界面](artifacts/after-slice54/screens/r145-page1-03-failed.png)、[导入后的 15 页卡片](artifacts/after-slice54/screens/r145-00-imported.png)、[操作前曲库](artifacts/after-slice54/screens/r145-00-library-before.png)；完整 [XCUITest 日志](artifacts/after-slice54/logs/xcodebuild-whole-book.log)、[验收驱动源码](artifacts/after-slice54/test/D053R145WholeBookTests.swift)、[候选/宿主/克隆身份](artifacts/after-slice54/simulator-identities.json)、[失败后文档清单](artifacts/after-slice54/post-failure-documents.tsv)。

### 59.2 同页可复现根因：2380px 的 App 渲染路径被 S1 分成 7 组，600dpi 为 4 组

- App 的 PDF 页解码宽度固定为 `NEW_RECOGNITION_PDF_PAGE_WIDTH_PX = 2380`。对同一原 PDF 第 1 页用当前 `recognition-cli prepare --page 1 --dpi 288` 复现，得到 **2380×3368、dpi=288、file_hash 为原 PDF**，S1 质量 `pass` 但给出 **7 个系统** `p000-s01..s07`，线距依次约 **14.5 / 21.75 / 14.5 / 22.0 / 14.50 / 22.0 / 15.0px**，与真实 App 显示的 **1/7 行**一致。同一原 PDF 第 1 页用 `--dpi 600` 则是 **4958×7016、4 个系统** `p000-s01..s04`，线距约 **30.25 / 30.125 / 30.124 / 31.375px**，与第 53 段归档的 4 系统直接输出一致。
- 用当前同身份真实 `local-detect` 对 288dpi 的 7 个系统全部检测：退出 **0**、stderr 空、7/7 结果身份与 SHA 绑定；事件数为 **30 / 0 / 34 / 0 / 48 / 0 / 61**，合计仍 **173**。`p000-s05` 有 48 事件，其中 **6 条 type=null、6 条 duration=null、24 条 onset=null**；其 `n005` 为 **D6 / confidence 0.618 / type=null / duration=null / onset=null / voice=unassigned / bbox=[0.128992,0.329582,0.137311,0.374598]**。App 适配器正是因此拒绝合成占位谱；不是本地检测器崩溃、不是宿主身份错、不是保存失败。600dpi 归档的 4 系统为 30 / 34 / 48 / 61，无这类分行错配。
- 因此当前最终入口的直接阻断是 **PDF→2380px 渲染→S1 分行错配**：原本 4 个「五线谱+TAB」系统在 288dpi 路径被拆成 7 组，并产生含缺时值事件的 `p000-s05`。本轮按规则只登记 **D-108**，不在本轮改 S1 阈值、渲染宽度或检测器。D-108 是 D-053 最终整本入口验收的直接阻断，未另排到 #06，不改变当前唯一 running 的 D-053 与关闭 23 / 公开队列 50 的计数。

### 59.3 验证与仍未关闭

| 验证 | 结果 | 证据 |
|---|---|---|
| 当前最终 App 重建 | `ios/build_app.sh` **BUILD SUCCESSFUL**；候选/克隆内可执行文件同 SHA-256；当前 `recognition-cli :tools:recognition-cli:installDist` **BUILD SUCCESSFUL** | [构建日志](artifacts/after-slice54/logs/build_app.log)、[Gradle 日志](artifacts/after-slice54/logs/gradle-installDist.log)、[身份](artifacts/after-slice54/simulator-identities.json) |
| 当前宿主身份 | `GET /v1/identity` 与 lock 逐字段相同：`source_sha256=8d80eac9…36ba`、权重/params 未变 | [host identity](artifacts/after-slice54/host-identity.json) |
| 真实 15 页整本 UI 尝试 | **失败，0 页保存、0 本生成**；第 1 页预检清楚，检测 1/7 行，App 明确报 `p000-s05/n005` 缺可解析时值；104.262 秒，Xcode exit 65 | [UI 日志](artifacts/after-slice54/logs/xcodebuild-whole-book.log)、[失败截图](artifacts/after-slice54/screens/r145-page1-03-failed.png)、[驱动源码](artifacts/after-slice54/test/D053R145WholeBookTests.swift) |
| 同页 2380/600 两种渲染复现 | 2380×3368 dpi288 → S1 `pass`、**7 系统**；4958×7016 dpi600 → **4 系统**；同一 PDF 哈希 | [288dpi manifest](artifacts/after-slice54/s1-probe-dpi288/manifests/v21-s1-0.2/p000.manifest.json)、[600dpi manifest](artifacts/after-slice54/s1-probe-dpi600/manifests/v21-s1-0.2/p000.manifest.json)、[prepare 288](artifacts/after-slice54/logs/s1-probe-dpi288.log)、[prepare 600](artifacts/after-slice54/logs/s1-probe-dpi600.log) |
| 7 系统真实 local-detect | exit 0、stderr 空、7/7 identity/SHA 绑定；事件 30/0/34/0/48/0/61；s05 六条缺 type/duration、24 条缺 onset，n005 为 D6 .618 未定 | [local-detect stdout](artifacts/after-slice54/logs/local-detect-dpi288.stdout)、[stderr](artifacts/after-slice54/logs/local-detect-dpi288.stderr)、[exit](artifacts/after-slice54/logs/local-detect-dpi288.exit)、[p000-s05](artifacts/after-slice54/s1-probe-dpi288-results/p000-s05.json) |
| 独立审计 | **26/26 pass**：不导入生产者/App，核对候选与安装二进制、宿主身份、原 PDF 哈希、克隆导入字节、UI 日志/截图、288与600 manifests、7份真实输出、失败后无新校对稿/整本；`acceptance_claimed=false`、`D053_closed=false`、`D108_registered=true` | [审计脚本](audit_d053_r145_final_entry_blocker.py)、[审计报告](artifacts/after-slice54/audit-r145-final-entry-blocker.json)、[验证汇总](artifacts/after-slice54/validation-summary.json) |
| 产品回归 | **无产品源码变更**，仍为 `8d80eac9…36ba`；不重跑第53段既有的 Python98/98、App JVM914/914、CLI29/29、schema29/29，它们仍是同一身份的历史证据；本轮只新增重建/真实入口失败/同页复现/审计 | [验证汇总](artifacts/after-slice54/validation-summary.json) |

- **D-053 仍不能关闭**：本轮首次真正把当前最终 App 放到原 15 页整本入口，立即发现第 1 页就无法进入校对，0 页/0 本成功；因此「最终模拟器/最终 App 整本入口」不是待补材料而是**实际阻断**。剩余曲线/关系、固定独立真值全字段及整本准确率/耗时也仍未完成。累计仍关闭 **23**、公开队列 **50**，D-053 仍唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包实测，不宣称达标。**新登记 D-108**（最终 App 2380px S1 分行错配导致页1 `p000-s05/n005` 缺时值、整本入口阻断；未修）。

**下一轮仍只继续 D-053**：优先处理其当前验收的直接阻断 **D-108**——只修“最终 App 的 PDF 2380px 渲染路径与 600dpi 基线 S1 分行不一致”的根因，不靠降低识别/验收标准、改真值或绕开真实入口；修后重跑真实 15 页整本入口并保留成功/失败原证，同时不开始 #06、不宣称整本准确率、G-A、G-B 或 iPad 验收。

## 60. 第五十五段：修复 D-108 的 2380px 紧凑 TAB 护栏；真实 App 从 1/7 前进到 1/4，但第 1 页仍被既有 D-053 缺行阻断（2026-12-23，仍 running，未验收）

**计划出处**：精修 #05 D-053，第五十五段；只处理上一段登记的直接阻断 D-108。**完成项**：给 S1 补 2380px 路径的 TAB 隔离，不降低任何现有阈值；重建最终 App 并在全新隔离克隆模拟器上重跑真实 15 页整本入口。App 已不再把 4 个五线谱+TAB 系统误分成 7 组，真实界面显示 **“本地检测器读取第 1/4 行”**；但第 1 页随后因既有 D-053 的 `p000-s03/n005` 缺 raw 行/缺时值而拒绝合成。**D-108 已修复并在真实 App 验收；D-053 仍未关闭，不开始 #06。**

### 60.1 最小实现：2380px 紧凑 TAB 六线只用于排除“被误当五线谱的 TAB 五行”

- 现有 600dpi TAB 护栏线距 `38–60px`、最少 4 条线；真实 2380px 路径的 TAB 线距约为其 0.48 倍（本页 20–22px），旧护栏完全找不到，而 `classifyRuns` 在部分系统只看到五条连续长横线（TAB 顶线被品位数字打断），把 TAB 当做五线谱。600dpi 原有的 4 条/38–60px 规则保持不变。
- [PreprocessConfig](../../../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/preprocess/PageImage.kt) 新增紧凑护栏参数：线距 **18.2–28.8px**、原始行墨迹中至少 **6** 条等距线、五线谱候选至少 **4** 条线在 **5.0px** 容差内与这些线对齐。参数全部进入 S1 参数哈希，新 `s1-page-geometry` 哈希 `9e3f43a9…99b3`（旧 `71bf7717…6219b`）；版本仍 `v21-s1-0.2`，权重/检测器 runtime params/冻结契约不变。
- [S1PagePreprocessor](../../../../core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/preprocess/S1PagePreprocessor.kt) 把原 TAB 行带扫描抽成可传入线距范围的 `tabLineRuns`；默认路径仍用原参数。新增紧凑扫描只用于识别并丢弃五条线的伪系统，**不扩裁图、不改旧 `tabTops` 裁剪、不改检测器输入或任何音高/节奏阈值**；真实页警告明确写“已按紧凑 TAB 六线证据跳过 N 组”。早期 staff_count/无谱判定也使用同一过滤，避免报告 7 个系统后实际只送 4 个的自相矛盾。
- [S1PreprocessTest](../../../../core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/preprocess/S1PreprocessTest.kt) 新增 2 条：2380px 下“顶线被数字打断成短段的 6 线 TAB + 1 个真五线谱”必须只输出 1 个真系统并写紧凑隔离警告；单独五线谱即使线距恰落在紧凑范围（20px）也绝不因只有五条线被误删。全部 **20/20** S1 单测通过。

### 60.2 全部 15 页的 S1 前后：2380px 78→63，与 600dpi 的 63 系统逐页相同

- 先保留修复前的同 PDF 2380px/600dpi 全页 manifest，再用修复后的同一 CLI 重建并跑同样两套输入。修复前 2380px 每页系统数为 `[7,4,4,6,4,7,5,5,4,5,7,6,4,6,4]`，合计 **78**；修复后为 `[4,4,4,4,4,4,4,4,4,4,5,5,4,5,4]`，合计 **63**，与 600dpi 的 **63** 逐页相同。受影响的 9 页正是修复前把 TAB 误当 staff 的页。
- 第 1 页实测 2380×3368、dpi=288、质量 `pass`：修复前 7 个系统、线距 `[14.5,21.7,14.5,22.0,14.5,22.0,15.0]`；修复后 **4 个系统**、线距 `[14.5,14.5,14.499565,15.0]`。每个保留系统的 `crop_sha256`/bbox/transform 与修复前同内容真五线谱逐一相同；600dpi 的 15 页 manifest 除 S1 参数哈希外逐字段不变。
- 全页前后 manifest 见 [修复前 2380px](artifacts/after-slice55/s1-prefix-dpi288/manifests/v21-s1-0.2)、[修复后 2380px](artifacts/after-slice55/s1-fixed-dpi288/manifests/v21-s1-0.2)、[修复前 600dpi](artifacts/after-slice55/s1-prefix-dpi600/manifests/v21-s1-0.2)、[修复后 600dpi](artifacts/after-slice55/s1-fixed-dpi600/manifests/v21-s1-0.2)。

### 60.3 真实最终 App 复核：D-108 的 1/7 分行错配已消除，但未进入校对，0 页保存

- 用当前源码重新执行 `ios/build_app.sh` 与 `:tools:recognition-cli:installDist`；新 App 可执行 SHA-256 **`5199d534275b9e156570a6fec59375a9861757635036b459a648bbfbf4f330e8`**（旧 `c3cdba68…e952`），候选与全新隔离克隆 `D053-FinalEntry-R146`（`7529E495-FB82-4B01-9AC5-616EAFE225E5`）内安装二进制同值。检测宿主/Python 源/权重/params 仍 `8d80eac9…36ba` / `0d62838e…22cd` / `20a813f4…9b55`。
- 全新克隆由上一测试克隆关闭后克隆并用 `simctl erase` 清零；原始 15 页 PDF（`36f29a89…70b1`）字节不变，由系统文件选择器真实导入为 **“彝族舞曲（杨雪霏版）, 15 页”**。接口预检仍通过，实际点识别后日志记录 **`D053R146 DETECTOR page=1 saw=true progress=新识别：本地检测器读取第 1/4 行`**；不再出现修复前的 **1/7** 或 `p000-s05/n005` 错误。
- 随后第 1 页仍无法进入校对，界面原文：**`新识别事件 p000-s03/n005 缺少可解析时值，拒绝合成占位谱`**。XCUITest 在 **86.507 秒、exit 65** 失败，日志无任何 `READY / SAVED / WHOLE_BOOK_OPENED / COMPLETED` 里程碑；**页 1 未保存，整本未生成**。这不是新的独立缺陷编号，而是 D-053 一直登记在案的缺 raw 行/缺时值残余，在 D-108 修复后第一次由真实最终 App 暴露；不能将 D-053 关闭。
- 截图：[第 1 页原图](artifacts/after-slice55/screens/r146-page1-01-original.png)、[预检](artifacts/after-slice55/screens/r146-page1-02-preflight.png)、[新失败界面](artifacts/after-slice55/screens/r146-page1-03-failed.png)、[15 页导入卡片](artifacts/after-slice55/screens/r146-00-imported.png)；[真实 UI 日志](artifacts/after-slice55/logs/xcodebuild-whole-book.log)、[新 App/克隆身份](artifacts/after-slice55/simulator-identities.json)、[宿主身份](artifacts/after-slice55/host-identity.json)、[UI 驱动](artifacts/after-slice55/test/D053R146WholeBookTests.swift)。

### 60.4 同页确定性复现与验证：4 系统真实 local-detect 输出与 App 报错对象逐字段相同

- 对修复后的 2380px S1 `p000.manifest.json` 以同身份真实 `local-detect`，exit **0**、stderr **空**、4/4 系统身份与结果 SHA 绑定。事件数 **30 / 34 / 48 / 61**；`p000-s03` 48 事件 / 3 小节（实际分布 `[12,17,19]`），其中 **6 条缺 type、6 条缺 duration、24 条缺 onset**，缺 duration 的 ID 是 `n005,n008,n014,n017,n020,n023`。首个 `n005`：D6、confidence **0.618**、type/duration/onset 均 null、voice=`unassigned`，与真实 App 错误完全一致。输出见 [local-detect stdout](artifacts/after-slice55/logs/local-detect-fixed288.stdout)、[stderr](artifacts/after-slice55/logs/local-detect-fixed288.stderr)、[p000-s03 结果](artifacts/after-slice55/after-fix-detect/p000-s03.json)。
- 回归：核心识别 JVM **380/380**（31 文件，含 S1 20/20）、App JVM **914/914**（112 文件）、CLI **29/29**（8 文件）、本地检测 Python **98/98**；`ios/build_app.sh` 成功重建真实候选。完整 [Gradle 回归日志](artifacts/after-slice55/logs/gradle-regression.log)、[Python 日志](artifacts/after-slice55/logs/python-unittest.log)、[JUnit 归档](artifacts/after-slice55/junit)。
- 独立审计不导入生产者/App，重读新旧全页 manifests、候选/安装二进制、PDF/克隆夹具、真实 UI 日志/截图、检测 stdout/结果、JUnit：**36/36 pass**，`D108_fixed_verified=true`、`acceptance_claimed=false`、`D053_closed=false`。见 [审计脚本](audit_d053_r146_compact_tab_fix.py)、[审计报告](artifacts/after-slice55/audit-r146-compact-tab-fix.json)、[验证汇总](artifacts/after-slice55/validation-summary.json)。

- **并未验收**：D-108 的“最终 App 2380px 把 TAB 误分五线谱”已消除并在真实 App 验证，但 D-053 仍因 `p000-s03` 的 6 条缺 raw 行/缺时值在页 1 拒收；剩余曲线/关系、固定独立真值完整字段、整本准确率与耗时均未完。累计仍关闭 **23**、公开队列 **50**、归档 **33**，D-053 唯一 running；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒都没有同包实测，未宣称达标。**未新增独立缺陷编号**：下一阻断是既有 D-053 残余，不是 D-108 复发。

**下一轮只继续 D-053**：处理当前页 1 第一个阻断 `p000-s03` 的 6 条缺 raw 行/缺时值（不得降置信度门、不编造占位符），再重跑真实入口；不开始 #06。
