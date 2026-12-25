# 精修 #05 · D-053 实施记录（首段至第一百四十七段；尚未验收，running）

> 计划出处：[识别精修计划](../../REFINEMENT-PLAN.md) §1 第 4 步 + [公开队列](../../REFINEMENT-REGISTRY.md) §2 第 5 条。
> 范围：只推进当前条 **D-053**，未开始 #06 D-026。本记录是**进行中证据**，不是关闭回执；D-053 仍为 `running`。§1–§6 为首段历史记录；**2026-12-23 休止符第二段见 §7，跨系统属性继承第三段见 §8，小节内换拍第四段见 §9，孤立单符尾时值证据第五段见 §10，继承拍号与完整小节时值冲突留证第六段见 §11，小节内按声部独立 onset 时钟第七段见 §12，休止符小节框纵向归属第八段见 §13，完整三连音时值/连音/声部投影第九段见 §14，并行声部八分三连音投影第十段见 §15，孤立双音曲线到圆滑线投影第十一段见 §16，首页面空调号像素证据与同页继承第十二段见 §17，持久宿主跨页属性第十三段见 §18，孤立同音高双音弧 tie 第十四段见 §19，双符尾16分消解 m3 冲突第十五段见 §20，唯一可见连通弧解决重叠 raw curve 第十六段见 §21，曲线端点同谱带与开口弧留证第十七段见 §22，跨页开口弧成对装配与真实页面缺口第十八段见 §23，真实 p001-s01 补齐记谱字段并通过应用层 Score/跨页 A3 配对第十九段见 §24，跨页持久化第二十段见 §25，高位符梁上方曲线双端点第二十一段见 §26，raw 漏框六条高位短弧的归一化墨迹恢复第二十二段见 §27，固定独立真值的首份真实逐字段评分第二十三段见 §28**。
>
> 后续第二十四至二十七段见 §29–§32：`p000-s01`、`s02`、`s03`、`s04` 的独立图像盲读节奏/声部真值、真实逐字段评分与审计。截至 §32，p000 四系统 173 个有音高音符都有节奏/声部固定真值，**仍只是已裁定字段的部分评分，不是全字段准确率或验收**。第六十五段见 §70：真实第12页印刷九连音 `p011-s04` 恢复、精确时值导出，以及最终 App 保存第1–12页后在第13页停到既有 `p012-s01/n036`。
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

## 61. 第五十六段：2380px 紧凑路径三框重裁、三梁纠正与三连音恢复；真实最终 App 第一次完成第 1 页校对并保存（2026-12-23，仍 running，未验收）

**计划出处**：精修 #05 D-053，第五十六段；只处理真实 App 第 1 页的第一个既有阻断 `p000-s03` 的 6 条缺 raw 行/缺时值。**完成项**：仅在紧凑路径的既有像素证据上恢复三框小节边界与三梁时值，并用同一窄门恢复 `p000-s03`、`p000-s04` 的休止符/节奏；真实最终 App 已第一次走完第 1 页“识别→校对→保存”。**D-053 仍未关闭**：只完成了第 1 页的可见节奏/声部字段，整本、其余曲线/关系、独立全字段真值与双硬指标均未完；不开始 #06。

### 61.1 最小实现：只改有像素依据的三框重裁和三连音组恢复

- 紧凑 2380px 路径可能为相邻小节各输出一个越界框，共三个框同时与印刷小节线交叉；旧逻辑按最窄框分配，把一个符梁组切到两小节，丢失整组节奏。新增 `_reclip_three_overlapping_measure_boxes_to_barlines` 仅在恰好 **3 框/4 条印刷小节线**、各框中点落在自己的连续小节区间、相邻框交叠且每框越过其右边界时，把各框裁到对应印刷边界；其它几何继续走原路径。真实 `p000-s03` 的小节事件数恢复为 **`[12,19,17]`**，`p000-s04` 恢复为 **`[22,22,17]`**。
- 真实 `p000-s03` 的 8 个紧凑下行 `note_16th` 在归一化灰度中各自邻列有恰好 **3 条实梁**（每梁高≥5px、梁间净空≥2px），其下符干连续且末端与末梁相接，并由原始唯一高置信 beam 覆盖。新增 `_stacked_bar_down_stem_evidence` 的向下分支只把这些有实证的 raw16th 投影为 32nd；原始符干方向、置信度、无附点、无倚音、唯一梁和严格三层数量门均保留，未改权重或检测阈值。
- 对恢复小节后的三连音，仅在原有印刷 `3`、同小节具名和弦组/三列符梁、完整同组兄弟和独立逐声部时钟同时闭合时，将组内音符从普通时值恢复为三连音；真实 `p000-s03` 得到 **27 个十六分三连音、20 个普通32分、1 个二分音符**。原先缺时值的 `n005,n008,n014,n017,n020,n023` 全部获得具体 `type/duration/voice/onset`；三个小节的独立时钟分别收于 **2 / 3 / 2 拍**，各声部均闭合。新增两条透明恢复警告，不声称印刷调号或拍号。

### 61.2 真实四系统输出与第一页固定可见真值

- 以当前源码重新构建最终 App、安装依赖并运行同一真实 `local-detect`：4/4 系统退出 0、stderr 空，模型/权重/运行参数身份与 App 锁绑定一致。事件数 **`[30,34,48,61]`**；四份结果严格通过 LineResult 1.1 schema，**时值/拍点等 rhythm 字段空值为 0**。源码身份由 `8d80eac9…36ba` → **`fc1fd64f…d9dc`**，检测权重 `0d62838e…22cd`、参数 `20a813f4…9b55` 未变；重建候选 App 可执行 **`ea5b169a…0583`**（旧 `5199d534…f330e8`）。
- 对第一页之前冻结的独立可见节奏/声部真值：四系统分别 **30/30、34/34、48/48、61/61**，合计 **173/173 精确，缺0、多0**。这只覆盖第一页可见节奏/声部，不是 Pitch/全部记谱字段，也不是整本准确率，不能据此宣称 G-A >99%。
- 真实最终 App 在全新隔离克隆 `D053-FinalEntry-R147` 中导入原始 15 页 PDF（哈希 `36f29a89…70b1`）。预检通过，界面实际显示 **“本地检测器读取第 1/4 行”**；第 1 页进入校对、待确认 **0 处**，点“保存到乐谱”后 0.439 秒出现 **“本页已保存”**。实测从点“开始识别”到校对首屏 **27.955 秒**，其中点开始到本地检测器准备好为 **23.307 秒**；离 ≤10.0 秒仍差很远。
- 同一真实 UI 脚本随后退出 **65**：页面 1 保存后脚本点“返回乐谱”回到曲库，下一轮却直接寻找原谱查看器的第 2 页页码，截图实际仍在曲库，因此是**测试驱动漏了“重新打开原谱”步骤**，不是产品识别或保存失败，也不新增缺陷编号。第一页未完成整本后续页、整本未生成，不能据此关闭 D-053。
- 截图：[原图](artifacts/after-slice56/screens/r147-page1-01-original.png)、[预检](artifacts/after-slice56/screens/r147-page1-02-preflight.png)、[进入校对](artifacts/after-slice56/screens/r147-page1-03-ready.png)、[已保存](artifacts/after-slice56/screens/r147-page1-04-saved.png)；[真实 UI 日志](artifacts/after-slice56/logs/xcodebuild-whole-book.log)、[新 App/克隆身份](artifacts/after-slice56/simulator-identities.json)、[宿主身份](artifacts/after-slice56/host-identity.json)、[验证汇总](artifacts/after-slice56/validation-summary.json)、[独立审计](artifacts/after-slice56/audit-r147-compact-raw-reconcile.json)。

### 61.3 回归与独立审计

- 核心识别 JVM **380/380**（31 文件）、App JVM **915/915**（112 文件，含新增真实 `p000-s03` 整行 48 音回归）、CLI **29/29**（8 文件）、本地检测 Python **101/101**；完整 [Gradle 回归日志](artifacts/after-slice56/logs/gradle-regression.log)、[Python 日志](artifacts/after-slice56/logs/python-unittest.log)、[JUnit 汇总](artifacts/after-slice56/junit-summary.json)、[严格 schema](artifacts/after-slice56/schema-validation.json)。
- 独立审计不导入生产者/App，重读原始 raw/灰度像素、真实输出、身份、日志和截图：**34/34 pass**，`D053_closed=false`、`acceptance_claimed=false`、`GA_G_B_claimed=false`。D-108 的 TAB 误分和既有 `p000-s03/p000-s04` 字段缺口在该窄门已修复，但其余曲线/关系、全字段独立真值、其余 14 页、整本入口和双硬指标仍未验收。
- 累计仍关闭 **23 / 公开队列 50 / 归档 33**，D-053 为唯一 running；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒没有同一最终包实测，均未达标。**未新增独立缺陷编号**。

**下一轮只继续 D-053**：修正测试驱动在每页保存返回曲库后重新打开原谱，保持产品代码不变，再用同一最终 App 逐页继续第 2–15 页并记录第一个真实产品阻断；不开始 #06。


## 62. 第五十七段：真实第2页 n060 同组高分辨缺失成员恢复；App 前进到 r001/n001 同声部重叠阻断（2026-12-23，仍 running，未验收）

**计划出处**：精修 #05 D-053，第五十七段；只处理真实最终 App 第 2 页实测的第一个阻断 `p001-s01/n060`。**完成项**：在既有完整和弦三连音窄门内，只接受“高分辨独有候选与实际 raw-backed 同组兄弟”这一种缺 raw 行情形；真实 App 第2页4系统输出恢复为267事件、rhythm空值0；重建同一最终 App 重跑真实入口，已不再报 n060，新的首个产品阻断是同一小节 `r001` 与 `n001` 在同声部同 onset 重叠。D-053 仍未关闭，不开始 #06。

### 62.1 最小实现：同组高分辨缺失成员只由完整和弦三连音既有门恢复

- [semantic_producer.py](../../../../tools/local-pitch-detector/semantic_producer.py) 的 `_reconcile_beamed_chord_triplets` 增补一条窄分支：所有 raw 组仍须有两名成员；恰有一组缺 **一名** raw note 行；该成员必须是 `source=hi` 且 `flags` 含 `highres_only`、无 type/duration、voice=unassigned、无 dots/grace/tie/slur/tuplet 的 note；同组兄弟必须有真实 raw note 行。随后仍须通过原有完整小节门：高置信 beam 恰为 3 个具体声部组、印刷 `3`/beam 一一对应、其余列全有具体时值、全部组的逐声部总量相等。通过后才把整组 24 个成员写为 `16th / 1/6 / 三连音 3:2 / voice 1`；raw 行仍保持缺失并保留 `sem-missing-001`，只更新原因说明。未改 raw、模型权重、置信度阈值、音高、bbox、输出契约或真值。
- [test_semantic_producer.py](../../../../tools/local-pitch-detector/test_semantic_producer.py) 新增真实同组布局的单测（正例 + 缺 highres_only、source 错、兄弟也缺 raw、缺同组 raw-backed 兄弟、voice 非 unassigned 五个反例）。Python **103/103**；原有失败关闭分支仍保留。
- 源码身份从 `aff45717…da14` → **`ff4cf2baf5d1a88a6de657f6cb02ce52a9f19b31c1dd11c08ee0813d88a70a56`**；[lock](../../../../tools/local-pitch-detector/lock.json) 与 [LocalRecognitionHost.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt) 已同值。权重 `0d62838e…22cd`、检测器参数 `20a813f4…9b55` 未变。

### 62.2 真实 App 第2页捕获：n060 恢复，仅第4小节24事件按完整三连音门重投影

- 全新隔离克隆 `D053-FinalEntry-R152` 通过 18946 证据代理把真实最终 App 的请求转给重新构建的本地宿主；`app-request-capture-r152/005..008` 为第2页4系统，分别 **64 / 71 / 72 / 60 事件，合计267**，全部有具体 type/duration/onset/voice，rhythm空值 **0**。`p001-s01` 的 `line_result_json` SHA-256 / 结果文件 SHA-256 均为 **`086075ec3884c581975776c07a9e36eeed788a7ce0f54af8ea53584c9cf46fd0`**，与[独立归档结果](artifacts/after-slice57/results-p001s01-recovered/p001-s01.json)逐字节同。
- `p001-s01/n060` 从前版 `type=null,duration=null,onset=null,voice=unassigned` 变为 **A3 / 16th / duration 1/6 / onset 5/3 / voice 1 / tuplet 3:2**。第4小节 24 事件（`n040..n063`）统一获得该三连音投影并重算 onset；前3小节、其他事件字段、observations 与其余13条 uncertainties 均保持不变。原 `sem-missing-001` 仍透明保留为“raw note row missing”，仅更新证据说明。第4小节新增 `beamed_chord_triplet_durations_reconciled_from_printed_3_and_unique_three_column_beams` 警告；这是按完整小节和弦三连音门恢复，不是只给 n060 编一个值。

### 62.3 真实最终 App 再次跑原15页第1→2页：n060 阻断消失，第2页停在 r001/n001 同声部重叠

- 重新执行 [ios/build_app.sh](../../../../ios/build_app.sh) 与 CLI 安装：最终 App 可执行 SHA-256 **`ba14ab468a8e75cd7ceee980303007a6fbd9dd82d3fa9f223cb33eb903185cf0`**，与全新隔离克隆 R152 内安装二进制同值；[克隆/夹具身份](artifacts/after-slice57/simulator-identities-r152.json)记录原 PDF 15 页仍为 `36f29a89…70b1`。宿主 `/v1/identity` 源码为新的 `ff4cf2ba…0a56`，权重/params未变。
- 真实最终 App 在 R152 导入原15页 PDF、预检通过，仍显示“本地检测器读取第1/4行”；第1页进入校对、待确认0处、保存成功，实测点“开始识别”到校对首屏 **24.538秒**、保存反馈 **0.432秒**。第2页真实发送完成4系统并得到上述恢复输出，但随后 App 适配报错：**`新识别同声部事件 r001 的 onset 与前一事件重叠，无法无失真写入单声部 MusicXML`**。XCUITest **138.715秒、退出65**，第2页未进入校对/保存、整本未生成；[真实失败截图](artifacts/after-slice57/screens-r152/r152-page2-03-failed.png)、[真实 UI 日志](artifacts/after-slice57/logs/xcodebuild-r152-whole-book.log)、[第2页原图](artifacts/after-slice57/screens-r152/r147-page2-01-original.png)及[第1页保存截图](artifacts/after-slice57/screens-r152/r147-page1-04-saved.png)齐全。
- 新阻断仍是 **既有 D-053 的缺字段/声部投影残余**，不新增独立缺陷编号：真实 `p001-s01` 第1小节输出 `r001` 为 `rest / 32nd / 1/8 / voice2 / onset0 / confidence0.585`，同时 `n001` 为 `A3 / half / 2 / voice2 / onset0 / confidence0.973`，同声部两者在 onset0 重叠；App 适配器按既有约束如实拒绝。整段最左可见符号还包括时值/声部本身尚待逐项核验（raw `rest_eighth` 因竖直不交集被拒，首个 `rest_32nd` 的 `voice_slot=2` 低置信），本轮不猜、不降门、不跳过事件，也不以删掉 r001 让测试变绿。该真实下一阻断已登记在本段及 validation-summary 的 `next_blocker`，留待下一轮只继续 D-053。

### 62.4 回归与审计

- 核心识别 JVM **380/380**、App JVM **916/916**（新增真实 `p001-s01` 输出解析/24个三连音及 n060 字段回归）、CLI **29/29**、本地检测 Python **103/103**；[Gradle日志](artifacts/after-slice57/logs/gradle-regression-r152.log)、[Python日志](artifacts/after-slice57/logs/python-unittest-r152.log)、[验证汇总](artifacts/after-slice57/validation-summary.json)。
- 独立审计脚本不导入生产者/App，重读新旧真实捕获、结果哈希、raw基线、UI日志/截图、宿主/候选身份、JUnit：**34/34 pass**，`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`。见[审计脚本](audit_d053_r152_page2_unison_recovery.py)、[审计报告](artifacts/after-slice57/audit-r152-page2-unison-recovery.json)。
- 累计仍关闭 **23 / 公开队列 50 / 归档 33**，D-053 唯一 running；G-A 严格 >99% 与 G-B 单页 ≤10.0 秒仍无同一最终包整本实测，不宣称达标，不开始 #06。

**下一轮只继续 D-053**：处理 `p001-s01` 第1小节 `r001`(rest) 与 `n001`(half) 的 voice/onset 重叠阻断，先从真实印刷像素/raw与完整声部时钟取得依据，不能降低适配器重叠门、删事件或造字段；修后重跑同一最终 App 真实入口并记录下一阻断。

## 63. 第五十八段：p001-s01 开头三枚休止符恢复为上声部并补上附点；真实 App 第2页完成校对保存，前进到第3页 p002-s03/n095 缺 onset（2026-12-23，仍 running，未验收）

**计划出处**：精修 #05 D-053，第五十八段；只处理上一段真实 App 第2页的第一个阻断：`p001-s01` 第1小节 `r001`(rest) 与 `n001`(half) 被同写为 voice2 且同在 onset 0。**完成项**：只凭真实 raw 概率、同列声部冲突、归一化像素与相邻独立符尾，纠正三枚可见休止符的投影；重建同 identity 的最终 App 在全新隔离克隆上真实重跑，第2页已从“同声部重叠拒收”变为**校对成功并保存到乐谱**；第3页 4/4 系统返回后由 App 报 `p002-s03/n095` 缺可解析 onset。D-053 仍未关闭，不开始 #06。

### 63.1 独立证据：三枚印面休止符都在上声部，附点是独立印字

- 归一化图 [p001-s01.normalized.png](artifacts/after-slice58/raw-evidence/p001-s01.normalized.png) **2380×242**（`76c23f62…ccdc`，与 slice57 的真实系统裁图逐字节相同）；raw-adaptive [原件](artifacts/after-slice58/raw-evidence/p001-s01.raw-adaptive.json)（`659fac05…77fd`）在同一小节框 `[44.2,72.8,369.0,134.5]` 内给出：

| raw 行 | conf | `voice_slot` / 该槽 `voice_slot` 概率 | 几何/证据 | 当前恢复 |
|---|---:|---|---|---|
| `rest_32nd` `[186.1,27.9,212.9,85.8]` | 0.550 | raw=`2`，但仅 **0.4766**；voice1=0.43、voice3=0.0869、voice4=0.0063 | 中心 y=56.85，高于小节框顶 72.8；同一 x 列已有高置信 `note_half` `[181.8,155.7,203.0,172.0]`，其 conf=0.968、raw voice2 概率=0.9823；x 重叠宽 16.9 / 窄框 21.2 = **79.7%** | 同一具体声部不能同一列既休止又发二分音符；取该休止 raw 分布中最强另一个具体声部 **voice1**，仍为 32nd、无附点 |
| `rest_eighth` `[281.5,41.5,298.1,71.8]` | 0.979 | raw=1，概率0.6866 | 顶边高于小节框顶、底边 71.8 距框顶 72.8 仅 **1.0px**；此前被“必须与检测框相交”的严格条件误拒为 `sem-rest-outside-measure-frame-003` | 接受为 **eighth / 1/2 / voice1**，不再被漏掉 |
| `rest_16th` `[319.0,42.2,340.1,83.6]` | 0.995 | raw=1，概率0.9728 | 22.2px 高；右侧独立 `dots_1` `[340.7,46.3,352.6,57.9]` conf=0.987，距其右边 **0.6px** 且 y 完全落在休止框内 | 接受为 **16th / 3/8 / dots=1 / voice1**，不再丢附点 |

- 三枚目标各自框内 `灰度<128` 暗像素为 **842 / 241 / 439**；独立附点框 52（144 像素中）。它们不是空框或纯猜测，见 [4×整小节](artifacts/after-slice58/raw-evidence/p001-s01-m0-whole-4x.png)、[5×三枚符号与附点](artifacts/after-slice58/raw-evidence/p001-s01-m0-allglyphs-5x.png)、[600dpi 原页开头复核](artifacts/after-slice58/raw-evidence/p001-s01-600-opening-2x.png)。同一处低置信 `rest_quarter`(0.061) 仍只作为透明 `sem-rest-low-confidence-002` 保留，不投影音高或时值。
- 因此该列的三枚可见休止符全部属于上声部 voice1：**32nd(1/8) → eighth(1/2) → dotted 16th(3/8)**，按 image x 顺序 onset 分别为 **0、1/8、5/8**；下方高置信空心 A3 半分音符 `n001` 属于 voice2，onset 0。voice1 三个可见时值合计 1，**本轮不据此宣称 2/4 小节已完整、不改顶层拍号、不补图上没有的休止**；这属于 D-053 后续节奏/声部完整度仍需独立核对的范围。

### 63.2 最小实现：低置信休止声部的同列冲突消解、顶边 1.5px 容差、紧邻独立附点

- [semantic_producer.py](../../../../tools/local-pitch-detector/semantic_producer.py) 新增 `_resolved_rest_voice`：仅在 raw 休止自身 `attr_p.voice_slot < 0.5`、休止中心高于小节框顶，且**同一 x 列**另有高置信（detector conf≥0.9 且其 voice 概率≥0.9）其它声部的 raw note 时，才从该休止自己的 `attr_dist.voice_slot` 选最高的另一具体候选声部；没有同列冲突、raw voice 概率≥0.5、`attr_p` 缺失或没有合格候选时全部保持原值。它不改 raw 行，不处理音符的声部，不放宽任何识别 conf 门。
- 新增 `REST_FRAME_TOP_TOLERANCE_PX = 1.5`：仅把休止符与检测小节框的“必须相交”改为允许休止底边在框顶上方 **≤1.5px**。之前 4px 间距的“印刷小节号不应算休止”反例仍拒绝；真实中间休止为 1.0px。
- 新增 `_attached_rest_dot_count`：仅当休止无自带 dots、右侧有唯一高置信（≥0.9）raw `dots_1`、左间隙在 `[-0.5,6.0]`px 且 y 完全位于该休止框内时，补 **1 个附点**并按既有 `_duration_for` 重算时值；多个/远处/低置信附点不生效，已有 `attrs.dots` 优先。三枚休止的 ID 按 x 顺序为 `r001/r002/r003`。
- [test_semantic_producer.py](../../../../tools/local-pitch-detector/test_semantic_producer.py) 新增 3 条测试：真实布局正例断言 `[r001,n001,r002,r003]`、三枚 voice1 休止与 voice2 half 的 voice/type/duration/dots/onset、无 outside-frame 剩余；反例断言高置信 raw voice2 不被改、低置信附点/过远附点/错 y 附点均不附着。Python **106/106**。源码身份 `ff4cf2ba…0a56` → **`ac8ece9bc57785ca73d3e5584c8446121e477a7a7e9abc70f9ff460b57255ab0`**；[lock](../../../../tools/local-pitch-detector/lock.json)、[LocalRecognitionHost.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt) 与 [host-identity.json](artifacts/after-slice58/host-identity.json) 同值；权重 `0d62838e…22cd`、参数 `20a813f4…9b55` 未变。

### 63.3 真实输出：仅第1小节三枚休止符与一个附点改变；真实最终 App 第2页已保存

- 当前源码重建后，对当前 S1 的 `p001.manifest` 单系统 `local-detect` exit0、stderr 空；[结果](artifacts/after-slice58/results-p001-s01/p001-s01.json)（`83bd3786…c6b9`）为 **65 事件 / 4 小节 [4,17,20,24]**、rhythm 空值0、uncertainty **15→14**（只移除 `sem-rest-outside-measure-frame-003`）。与同输入旧真实结果比较：**仅第1小节变化**；第2–4小节事件逐个相同，旧 `sem-rest-low-confidence-002`、既有 curve/time/key 不确定性原样。新第1小节为：`r001` rest/32nd/1/8/dots0/voice1/onset0；`n001` A3/half/2/voice2/onset0；`r002` rest/eighth/1/2/dots0/voice1/onset1/8；`r003` rest/16th/3/8/dots1/voice1/onset5/8。
- 真实最终 App 的捕获结果（带上一页上下文）[host 结果](artifacts/after-slice58/results-p001-s01-host/p001-s01.json)（`5a091d91…fbdc`）同样 **65 事件 [4,17,20,24]**；与 slice57 同 App 的旧 host 捕获 `086075ec…6fd0`（64事件、[3,17,20,24]）逐项比：**只在第1小节新增 r003、r001/r002 的声部/节奏改变**；第2–4小节事件、observations、crop SHA（`6d168808…2f4b`）全部相同；uncertainty 14→13，唯一删除 `sem-rest-outside-measure-frame-003`。两份新结果严格 `line-result/1.1` schema **2/2**，见 [schema-validation.json](artifacts/after-slice58/schema-validation.json)。
- 用当前源码重建最终 App `/ios/build/GuitarScore-debug.app`，可执行 SHA-256 **`a5bf74dd29961e121c7c3d67fbbb12fda062f9975933dd98e400778db6b13152`**；全新隔离克隆 `D053-FinalEntry-R153`（UDID `BF5561AB-4A1D-4081-AACD-6CE97E6E48F1`）内安装二进制与之相同。克隆只放原 15 页 PDF（`36f29a89…70b1`），真实文件选择器导入「彝族舞曲（杨雪霏版）, 15 页」；[身份/夹具](artifacts/after-slice58/simulator-identities-r153.json)。
- 真实 App 日志：第1页检测器读取 **1/4**、校对0处待确认并保存；第2页同样 **1/4**、点开始后状态为“本地检测器读取第 1/4 行”，4 个系统请求全部成功（65/71/72/60 事件、rhythm空0），进入校对时 **5处需要确认**（与原真实 result 的透明 uncertainties 对应，不冒充0处），确认后成功保存，反馈 **0.394秒**；第1/2页分别耗时 tap→校对 **25.498 / 24.379秒**、检测器→可用 **20.913 / 19.752秒**，仍远超10秒，不宣称 G-B。真实截图：[第2页原图](artifacts/after-slice58/screens-r153/r147-page2-01-original.png)、[进入校对](artifacts/after-slice58/screens-r153/r147-page2-03-ready.png)、[已保存](artifacts/after-slice58/screens-r153/r147-page2-04-saved.png)，[真实 UI 日志](artifacts/after-slice58/logs/xcodebuild-r153-whole-book.log)。
- 第2页保存后驱动按真实入口重开原谱到第3页。第3页 4/4 系统返回后，App 原文报 **`新识别事件 p002-s03/n095 缺少可解析 onset，拒绝合成占位谱`**；XCUITest **203.007秒、exit65**，第3页未校对/未保存、整本未生成。[失败界面](artifacts/after-slice58/screens-r153/r153-page3-03-failed.png)、[preflight](artifacts/after-slice58/screens-r153/r147-page3-02-preflight.png)、[退出码](artifacts/after-slice58/logs/xcodebuild-r153-whole-book.exit)。这是既有 D-053 的下一真实阻断，**不新增独立编号**：`p002-s03` 仅1小节98事件，88个 onset 为 null、7个 type+7个 duration 为 null；`n095` 为 C6/32nd/1/8/voice1/conf0.688但 onset=null。本轮不改该页、不补占位字段。

### 63.4 回归与审计

| 验证 | 结果 | 证据 |
|---|---|---|
| Python 产品单测 | **106/106**（新增3条正/反例） | [日志](artifacts/after-slice58/logs/python-unittest.log) |
| 核心识别 JVM / App JVM / CLI | **380/380**（31文件）、**917/917**（112文件；新增真实 host 65事件回归，解析并进入校对 Score，65事件/4小节）、**29/29**（8文件），0失败/错误/跳过 | [JUnit汇总](artifacts/after-slice58/junit-summary.json)、[Gradle回归](artifacts/after-slice58/logs/gradle-regression.log)、[App最终回归](artifacts/after-slice58/logs/gradle-app-final.log) |
| 最终 App / 宿主 | `ios/build_app.sh` 成功；候选与 R153 安装二进制 `a5bf74dd…3152` 相同；宿主身份 `ac8ece9b…5ab0`、weights/params 未变 | [build_app](artifacts/after-slice58/logs/build_app.log)、[身份](artifacts/after-slice58/host-identity.json) |
| 全部15页63系统复核 | 用 slice57 归档的当前 S1 `s1-all15` 输入逐页真实 `local-detect`：**15/15页 exit0、stderr全空、63/63系统退出0且输出SHA与stdout逐个绑定、严格schema63/63**；结果 **3213事件**（未给跨系统继承上下文，故p002计数与真实整本入口可有差异；本项只作同输入无回归/格式绑定，不冒充App结果或准确率） | [all63-regression.json](artifacts/after-slice58/all63-regression.json)、[原始stdout/stderr/exit](artifacts/after-slice58/logs/all15/) |
| 严格 schema | 2份 p001-s01 新结果（standalone/host）2/2 | [schema-validation.json](artifacts/after-slice58/schema-validation.json) |
| 独立审计 | **70/70 pass**：不导入 producer/App，独立重读 raw 行/概率、几何 x 重叠79.7%、像素暗量842/241/439/52/144、旧/新真实 App 捕获、UI日志/截图、二进制/宿主/JUnit、all63回归绑定；`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false` | [脚本](audit_d053_r153_page2_rest_voice.py)、[报告](artifacts/after-slice58/audit-r153-page2-rest-voice.json) |

- 累计仍关闭 **23 / 公开队列 50 / 归档 33**，D-053 唯一 running，不开始 #06；G-A 严格 >99% 与 G-B 单页 ≤10.0秒均无同最终包实测，未宣称达标。**未新增独立缺陷编号**：本轮下一阻断 `p002-s03/n095` 缺 onset 属既有 D-053 范围。

**下一轮只继续 D-053**：从真实 `p002-s03` 的印刷像素/raw 行与独立声部/节奏时钟处理 `n095` 等缺 onset 和七个缺 type/duration 的事件；不得用占位符、默认时值、降门限或删事件，修后重跑同一最终 App 真实15页入口，并保持第1/2页已保存结果不退步。

## 64. 第五十九段：p002-s03 越界单框按中节线裁正并补回右小节，真实 App 第3页完成校对保存（2026-12-23，仍 running，未验收）

**计划出处**：精修 #05 D-053，第五十九段；只处理上一段真实 App 第3页首个阻断 `p002-s03/n095` 缺 onset。**完成项**：用 App 实际发送的 `p002-s03` 裁图和 manifest 重取 raw-adaptive，证实根因是 App 渲染路径下检测器只输出**一个越过中节线的 measure 框**；现有恢复允许左越界≤120px，而真实为125.45px，且原框右边未按中节线裁回，导致首小节混入第二小节梁/印3而无法完成既有三连音门。最小修正后，同一真实 App 结果从98事件/1小节、88缺onset、7缺type/duration，变为 **100事件/2小节[50,50]、全部rhythm字段具体**；对冻结独立盲读真值 **100/100**。真实最终 App 在全新隔离克隆 R154 上已校对并保存第1、2、3页；第4页前进到 `p003-s03/n063` 缺时值。D-053 仍未关闭，不开始#06。

### 64.1 根因与最小实现

- App 实际 `p002-s03` 裁图 `a0999dcf…1f40`（2380×319，[原件](artifacts/after-slice59/p002-s03.app.crop.png)）经 raw-adapter 重跑，exit0；[raw-adaptive](artifacts/after-slice59/raw-p002/work/detector-raw/raw-adaptive/page-01-sys3.json) 184行，其中 `note_32nd`91、beam28、tupletNum16。检测器仅给一个 measure `[-80.0,149.6,1376.3,211.2]`；三条印刷单节线中心为 **45.45 / 1253.75 / 2360.1**。框从左越出开节线125.45px、向右越过中节线122.55px；旧恢复上限120px拒绝，且恢复路径仅追加右小节框、不裁原框右界。原输出因混入第二小节梁/标签，`_reconcile_beamed_chord_triplets` 失败，98事件全堆在1小节，首个后续缺字段在 n095。
- [semantic_producer.py](../../../../tools/local-pitch-detector/semantic_producer.py) 只把单框越界恢复的左边上限 **120→160px**；新增 `_recover_bounded_measures_after_overshoot`，在既有全部右边/节线数/第二小节宽度门槛通过后，把原框右边裁到中节线中心，再追加既有恢复的右框。语义还是原有的“完整印刷3 + 高置信梁 + 同组raw兄弟 + 逐声部时钟”门，没有改 raw、权重、阈值、契约、既有真值或提示词；没有新增占位字段。
- 单测在既有 overshoot 测试中增加真实几何：125.45px 左越界必须恢复出 `[1253.75,… ,2360.1]`，并断言两框在1253.75相接；>160px 仍拒绝。Python **106/106**。源码身份 `ac8ece9b…5ab0` → **`34b6c38acc45295fd961e98962fc625f38dc77e644956e47627ed42cd210fe2d`**；[lock](../../../../tools/local-pitch-detector/lock.json)、[LocalRecognitionHost.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt) 与 [host identity](artifacts/after-slice59/host-identity.json) 同值；权重/params不变。

### 64.2 真实输出与冻结盲读评分

- 同一 App 裁图/同页四系统真实 `local-detect` exit0、stderr空、4/4身份与SHA绑定；`p002-s03` 为 **100事件/2小节[50,50]**，uncertainties9、rhythm空值0；[真实结果](artifacts/after-slice59/results-p002/p002-s03.json)（`7d9ac5a7…717b`）。真实 App 带前系统上下文捕获的 [host结果](artifacts/after-slice59/results-p002-s03-host/p002-s03.json)（`ad13754c…80a1`）同为100事件、[50,50]、空值0；与 slice58 旧真实 host 的98事件/[98]相比，**两小节各49个上声部32nd三连音 + 各1个voice2四分**。旧7个缺行ID（n011/n029/n035/n041/n047/n060/n096）均获得具体 `32nd/1/12/voice1/tuplet3:2`；n095 onset=`11/6`；新补的独立下声部 `n099`/`n100` 为 quarter/1/onset0/voice2。原9条透明度uncertainty保留。
- 用未改的 [p002-s03独立盲读真值](truth-p002-s03-rhythm-voice.json)（100事件=98上声部三连音+2下声部四分）评真实 host结果：**匹配100/100、缺0、多0，type/duration/dots/onset/voice/grace/tuplet七字段各100/100，联合100/100**；[评分报告](artifacts/after-slice59/field-score-p002-s03-host.json)。这只证明该线可见节奏/声部，不裁定pitch/印刷拍号/全字段，不是整页或整本准确率。
- 五份新结果严格schema **5/5**；[schema-validation](artifacts/after-slice59/schema-validation.json)。Python106/106、核心识别JVM380/380、App JVM **918/918**（新增真实p002-s03解析并入Score回归：100事件/2小节/98三连音+2 quarter）、CLI29/29；[JUnit](artifacts/after-slice59/junit-summary.json)、[Gradle](artifacts/after-slice59/logs/gradle-regression.log)。

### 64.3 真实最终 App：第1–3页均已保存，第4页新阻断

- 重建最终App可执行 **`23a91e29aee02a252a5f99716bfeec9c7eb8c661a0930ed9ecac536197f35b1b`**，装到全新隔离克隆 `D053-FinalEntry-R154`（UDID `6C6508AD-5A8F-4828-B014-DCE81266DB0C`），安装二进制同值，只放原15页PDF（`36f29a89…70b1`）；[身份](artifacts/after-slice59/simulator-identities-r154.json)。
- 真实UI逐页：第1页校对0处确认保存（tap→校对24.237秒、保存0.444秒）；第2页5处确认保存（25.068秒、保存0.390秒）；第3页 `p002-s03` 4系统返回100事件/2小节、rhythm空0，校对 **2处需要确认** 后保存（tap→校对 **27.625秒**、保存0.385秒）。截图：[第3页已保存](artifacts/after-slice59/screens-r154/r147-page3-04-saved.png)、[第3页校对](artifacts/after-slice59/screens-r154/r147-page3-03-ready.png)，[完整UI日志](artifacts/after-slice59/logs/xcodebuild-r154-whole-book.log)。速度仍远未达G-B≤10秒。
- 第4页4系统返回后，App 报 **`新识别事件 p003-s03/n063 缺少可解析时值，拒绝合成占位谱`**；XCUITest exit65，第4页未校对/未保存、整本未生成。[失败界面](artifacts/after-slice59/screens-r154/r154-page4-03-failed.png)。`p003-s03` 结果64事件[32,32]、仅1个缺type/duration（n063 E5/conf0.876）、2个null onset。属既有D-053下一残余，**不新增编号**。

### 64.4 独立审计与收口

- 独立审计不导入生产者/App，重读App实际raw、三节线/单框几何、旧新真实host结果、冻结真值评分、五份schema、UI日志/截图、复制夹具/二进制、JUnit：**30/30 pass**，`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`。见[脚本](audit_d053_r154_p002s03_overshoot.py)、[报告](artifacts/after-slice59/audit-r154-p002s03-overshoot.json)。
- 累计仍关闭23/公开队列50/归档33，D-053唯一running，不开始#06；G-A>99%与G-B≤10秒无同最终包整本实测、未宣称达标。

**下一轮只继续 D-053**：处理真实第4页 `p003-s03/n063` 缺 type/duration 与2个缺onset，从App实际裁图/raw与声部时钟取据，不降门、不造字段、不删事件，修后同最终App重跑真实15页入口并保证第1–3页保存不退步。

## 65. 第六十段：p003-s03 流尾四梁成员用另一侧弱 raw 四梁兄弟补证，真实 App 第4页完成校对保存（2026-12-23，仍 running，未验收）

**计划出处**：精修 #05 D-053，第六十段；只处理上一段真实 App 第4页首个阻断 `p003-s03/n063` 缺时值。**完成项**：用 App 实际发送的 `p003-s03` 裁图和 manifest 重取 raw，证实 `n063` 是流尾的无 raw 行高清成员，自身有完整四梁、上符干和具体同声部同高度 raw 四梁兄弟；旧恢复门只数高置信 raw 兄弟，漏掉一个高置信邻居加另一侧紧邻低置信 raw 四梁兄弟的证据。最小扩窄门后同一真实 App 入口的 `p003-s03` 仍为 **64 事件、2小节[32,32]**，rhythm 空值由 `type/duration/onset=1/1/2` 归零；`n063` 恢复为 E5、`64th / 1/16 / voice1 / onset 15/8`，`n064` 起点续为 `31/16`。真实最终 App 在全新隔离克隆 R156 上已校对并保存第1、2、3、4页；第5页报 `p004-s02/n081` 缺少可解析 onset。D-053 仍未关闭，不开始#06。

### 65.1 根因、原始像素与最小实现

- 对 App 实际 `p003-s03` 裁图（2364×291，[原请求](artifacts/after-slice60/app-request-capture-r156/015-p003-s03.crop.png)）以同一 manifest、同一检测器重取 raw-adaptive，exit0、stderr空；归一化图为 2380×293，[raw-adaptive](artifacts/after-slice60/raw-p003/work/detector-raw/raw-adaptive/page-01-sys3.json) **79行**：`note_64th`47、`note_32nd`15、`beam`8、`barLine_single`3、`measure`2及其它5行；最终候选 **64** 个，其中 raw note 行只有 **62** 条。`n063`候选（index173）是 `source=hi`、`flags=[highres_only]`、`group=62/group_size=1`、`in_staff=null`、`det_conf=0.876`，六票中只有 `S=E5`；在相邻 raw note 行之间没有可配对行。
- `n063` 自身归一化灰度：上符干列 **x=2287**，符干上方恰四段厚实横梁 `[(30,37,8),(45,52,8),(59,66,8),(73,81,9)]`（起点、终点、厚度），四段互不接触；它的音高、bbox、confidence 均由高清候选保留，未改 raw 行、权重、全局检测/置信阈值或模型参数。
- 左侧紧邻的 raw-backed 兄弟 `n062`：`note_64th / conf 0.820 / stem_dir=up / voice_slot=1`，bbox `[2236.3,109.8,2256.7,125.8]`，自身在 x=2255 有齐整四梁 `[(31,38,8),(45,52,8),(60,68,9),(75,82,8)]`；其中心到 `n063` 中心 **31.8px**。右侧紧邻的 raw-backed 兄弟 `n064`：原始行确为 `note_64th / conf 0.489 / stem_dir=up / voice_slot=1`，bbox `[2302.6,109.9,2323.5,126.0]`，自身在 x=2320 也有四梁 `[(29,36,8),(44,51,8),(59,65,7),(73,80,8)]`，中心距 **34.8px**；两兄弟中心 y=117.8/118.0 与 `n063` 的117.6同高度，首末梁端点与 `n063` 相差均 ≤2px。右侧 raw 行的0.489低于旧 helper 的0.6高置信门，但原始类别、上下符干/声部属性、自身四梁像素和位置均与左侧强兄弟一致。
- [semantic_producer.py](../../../../tools/local-pitch-detector/semantic_producer.py) 的 `_recover_highres_only_four_beam_stream_notes` 仍只接收无 raw 行的 `hi/highres_only`、S票单独、singleton、无谱内归属候选，并先验它自己的四梁；既有“两侧至少两个高置信 raw-backed 四梁兄弟”路径不变。新增仅当**恰一个**高置信 raw-backed 四梁邻居存在时，还必须有**另一侧紧邻**的 raw-backed `note_64th`：同高度、同具体声部、符干向上、无点/倚音、自身四梁且首末梁对齐，距离≤45px；中心必须严格位于候选两侧。只有1个强邻居、弱邻居在同侧、弱邻居声部不同、邻居不足四梁或自身证据不满足时仍拒绝。没有按系统号/样本特判，不补占位符、默认时值或删事件。
- 新命中保留原 `sem-missing-002` 透明度，reason 明确写“一个高置信 raw-backed 邻居 + 另一侧紧邻 raw-backed 四梁邻居”，原 `n054` 的既有恢复说明与全部其它事件逐项不变。源码身份 `34b6c38acc45295fd961e98962fc625f38dc77e644956e47627ed42cd210fe2d` → **`cb09e91f525d5da225ac0e2ab0e1ba40861f6a3d8e176ce9e5ad8edc77f9835c`**；[lock](../../../../tools/local-pitch-detector/lock.json)、[LocalRecognitionHost.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt) 与 [host identity](artifacts/after-slice60/host-identity.json) 同值；weights/params未变。

### 65.2 真实输出、回归与边界

- 同一 App 裁图/同页四系统重跑最终 `recognition-cli local-detect`：exit0、stderr空、4/4身份与结果 SHA 绑定。`p003-s03` 为 **64事件/2小节[32,32]**、rhythm空0；[独立CLI结果](artifacts/after-slice60/results-p003-final/p003-s03.json)（`81f592b4…415d`）。真实最终 App 宿主捕获的 [p003-s03结果](artifacts/after-slice60/app-request-capture-r156/015-p003-s03.response.raw.json)（`line_result_json` SHA **`8c5ca555…f3c96`**；解出后 [结果文件](artifacts/after-slice60/results-p003-s03-host-r156/p003-s03.json) 同 SHA）同样64事件/[32,32]/rhythm空0、4条 uncertainty 全保留，第二小节新增 `highres_only_missing_note_recovered_from_four_pixel_beam_bars_and_raw_backed_same_height_64th_voice`；第一小节无此 warning。与第五十九段同 App 请求的旧 host 捕获比：`p003-s01/s02/s04` 三系统逐字节相同；仅 `p003-s03` 的 **n063 的 type/duration/voice/onset 与 n064 的 onset** 改变，其余63事件的音高、bbox、confidence、时值/声部/起点及其它字段全同，旧4条透明度全部保留（仅目标 reason 更新）。
- 所有64事件均为 voice1 的具体 `64th/1/16/dots0/gracefalse/tuplet null`，两小节各32个×1/16=2拍，逐声部时钟闭环。`n063` 的 `step/octave/type/duration/dots/voice/onset/confidence/bbox` 为 `E/5/64th/1/16/0/1/15-8/0.876/[0.953025,0.376109,0.961555,0.42628]`；`n064` onset=`31/16`，confidence 0.489 原样。本轮只验证该线可见节奏/声部的完整性与像素证据，不宣称音高、印刷拍号、全字段或整本准确率。
- Python **106/106**；核心识别JVM **380/380**、App JVM **919/919**（新增真实 `p003-s03` 最终输入回归 `realP003S03TerminalHighres64thRecoversIntoProofreading`，解析64音/2小节并进入校对 Score）、CLI **29/29**；[JUnit](artifacts/after-slice60/junit-summary.json)、[Gradle](artifacts/after-slice60/logs/gradle-regression.log)、[Python](artifacts/after-slice60/logs/python-unittest.log)。严格 schema **68/68**（4份p003独立CLI + 1份真实App host + 63份全15页）通过，[报告](artifacts/after-slice60/schema-validation.json)。
- 全15页同输入回归：15页 exit0、stderr全空、63/63系统结果 SHA/计数与 stdout 绑定、63/63严格schema，共 **3214事件**；见[汇总](artifacts/after-slice60/all63-regression.json)及[原始15页级日志](artifacts/after-slice60/logs/all15-final/)。与改码前同逻辑中途快照相比只有 `p004-s01` 的已有说明文字恢复为旧原文，所有事件字段未变；本段命中只在真实 App `p003-s03` 的弱 raw 邻证分支，未改其它系统语义。

### 65.3 真实最终 App：第1–4页均已保存，第5页新阻断

- 重建最终 App 可执行 **`02afdcfc61ad43950749c0020f082acb72569b4ea9f66c3841b4f1326b235469`**，装到全新隔离克隆 `D053-FinalEntry-R156`（UDID `37071C71-9C6F-47D1-A1DC-5A2EB8005F45`），安装二进制同值，只放原15页PDF（`36f29a89…70b1`）；[身份](artifacts/after-slice60/simulator-identities-r156.json)、[构建日志](artifacts/after-slice60/logs/build_app.log)。
- 真实UI逐页：第1–4页分别校对 **0 / 5 / 2 / 0** 处确认并保存；tap→校对 **27.888 / 24.512 / 29.046 / 24.607** 秒（其中检测器→校对 23.250/19.911/24.442/19.973 秒），保存反馈 **0.427 / 0.391 / 0.375 / 0.380** 秒。第4页 `p003-s03` 4系统返回64事件/2小节、rhythm空0，**0处需要确认即保存成功** [已保存画面](artifacts/after-slice60/screens-r156/r147-page4-04-saved.png)；模拟器 Documents 持久化4份 `rqp-…-0..3.musicxml` 均可XML解析，尚无整本。速度仍远未达G-B≤10秒。
- 第5页4系统返回后，App 报 **`新识别事件 p004-s02/n081 缺少可解析 onset，拒绝合成占位谱`**；XCUITest exit **65**，第5页未校对/未保存、整本未生成。[失败画面](artifacts/after-slice60/screens-r156/r156-page5-03-failed.png)、[完整UI日志](artifacts/after-slice60/logs/xcodebuild-r156-whole-book.log)。真实捕获的 `p004-s02` 为98事件、两小节分布[0,98]、`type/duration/onset` 空值 **9/9/88**；`n081` 是 G6、`32nd/1/8/voice1/conf0.704/tuplet null/onset null`。属既有 D-053 下一残余，**不新增编号**。

### 65.4 独立审计与收口

- 独立审计不导入生产者/App/测试代码，重读 App 原始请求裁图、fresh raw、候选与两张相邻 raw 行、独立测量三根上符干各四段梁、几何/声部/方向、旧新真实 App 捕获与逐事件差异、CLI/App结果、schema、JUnit/Python、all63绑定、R156截图/日志/落盘4份XML：**46/46 pass**，`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`。见[脚本](audit_d053_r156_terminal_highres_sibling.py)、[报告](artifacts/after-slice60/audit-r156-terminal-highres-sibling.json)、[验证汇总](artifacts/after-slice60/validation-summary.json)。
- 累计仍关闭 **23 / 公开队列 50 / 归档 33**，D-053 唯一 running，不开始#06；G-A 严格>99%与G-B单页≤10.0秒无同最终包整本实测，未宣称达标。

**下一轮只继续 D-053**：处理真实第5页 `p004-s02` 的 `n081` 等98事件中 `type/duration/onset` 9/9/88 个空值及异常的[0,98]小节分布，从最终 App 实际裁图、fresh raw、原页像素与声部时钟取据；不降门、不造字段、不删事件，修后同最终 App 重跑真实15页入口并保证第1–4页保存不退步。

## 66. 第六十一段：p004-s02 截断的双首小节框按印刷线裁正、补回拆开的第三梁并接受像素验证低置信梁，真实 App 该线 99 事件全字段具体（2026-12-23，仍 running，未验收）

**计划出处**：精修 #05 D-053，第六十一段；只处理上一段真实最终 App 第5页首个阻断 `p004-s02/n081` 缺 onset、98事件 `[0,98]` 与 `type/duration/onset` 9/9/88 空值。**完成项**：对真实 App 裁图重取 raw，查明是两个都为“首小节假设”的 raw 小节框均越过中线但未到终止线，旧裁正门拒绝后全部事件被装入较宽的第二框；只在三个印刷小节线约束内裁正，并把同一小节内拆开的第三梁与像素证实的低置信指定梁接入既有完整小节/共享符头门，`p004-s02` 变为 **99 事件 / 两小节 [50,49] / 节奏字段 0 空值**，真实 App 宿主同一结果为 **99/99**（独立盲读节奏/声部真值，七项裁定字段），但第5页仍有既有 `p004-s03` 残余，D-053 未关闭，不开始 #06。

### 66.1 根因、raw 几何与像素证据

- 上一段真实 App 第5页的 `p004-s02` 请求裁图 `5f69857c…948b` 为 2364×308，[App实际裁图](artifacts/after-slice60/app-request-capture-r156/018-p004-s02.crop.png)；同 manifest/裁图重新执行 raw 适配器的归一化图为 **2380×310**。真实 raw 178 行：87×`note_32nd`、1×`note_64th`、1×`note_half`、25×`beam`、16×`tupletNum`、10×`tuplet_3`、16×`spanEnd_tl`、15×`spanEnd_tr`、3×`barLine_single`、2×`measure`、1×`clef_G2`、1×`grpSym_bracket`；候选 **98** = 88 base + 8 `hi/highres_only` + 1 base/hollow（D4半音符）+ 1 `morph_only`。见 [raw-adaptive](artifacts/after-slice61/raw-p004-from-r156/work/detector-raw/raw-adaptive/page-01-sys2.json)、[候选](artifacts/after-slice61/raw-p004-from-r156/out/candidates.json)、[raw适配报告](artifacts/after-slice61/raw-p004-from-r156/out/adapter-report.json)。
- 三个印刷单节线中心为 `[44.7,1251.65,2360.25]`。两个 raw `measure` 框为 `[-190.7,139.7,1264.9,207.4]` 与 `[117.1,139.8,1454.6,207.4]`：两者中点都在首小节范围内，都在起始线之后（首框左越界 235.4px≤首小节宽25%），都越过中线超过4px，又都在终止线前结束且越中不足第二小节宽25%。第二条**没有**到达终止线，旧 `_reclip_overlapping_measure_boxes_to_barlines` 因而失败；旧“最窄包含框”分配把全部98事件放入第二框，首小节 0，异常分布 `[0,98]` 由此产生。
- 裁正后第二小节仍需补齐两处像素证据。其 8 个三列符梁组中，7 个原始 `beam` 框各自在归一化灰度中已有恰好三段完整、分离的水平暗梁（段高3–12px、间隙≥3px、每段连续宽≥框宽85%）；第 8 组只有主框 `[1970.6,33.4,2048.6,68.0]` conf=.305 内下两梁，正上方另有同水平跨度、直接相接的原始框 `[1974.7,27.1,2049.1,33.9]` conf=.119。两框单独均不满足三梁，按左右边界各≤6px、垂直接触/重叠≤1px合并其并集 `[1970.6,27.1,2049.1,68.0]` 后由同一灰度门证实**恰三梁**，才计入完整八组；已由单独验证框包含的重复碎片不会另计。
- 首小节第一个 A3 共享符头的原始 `note_32nd` 行 `[172.7,225.2,195.0,242.1]` conf=.744、`voice_slot=1`、`stem_dir=<na>`。其所在组原始 beam `[194.3,71.0,280.8,109.2]` conf=**0.403** 低于全局有效置信门，但归一化灰度在该框内也恰有三段连续、分离的水平梁。另测得 A3 右缘 x=193–195 的连续上行符干从 y≈68 接至 y≈234，以及 x=173–175 的无尾下行符干至 y≈283 且尖端以下空白，故允许把该已有像素三梁证明作为“共享符头同时属于上符梁组”的证据；严格仍要求整小节均为具体 voice1 三连音、时钟收于2、恰三个 onset 0 且最低者为目标。共享符头由此新增独立 voice2 的四分音符 `n099`，与 `n003` 的音高、bbox、confidence 相同。
- [semantic_producer.py](../../../../tools/local-pitch-detector/semantic_producer.py) 新增 `_reclip_truncated_overlapping_measure_boxes_to_barlines`，并把已有 `_pixel_verified_three_bar_beam_boxes`、`_shared_notehead_upward_stem_to_raw_beam_evidence` / `_project_shared_notehead_beamed_triplet_lower_voice_events` 扩展到上述窄条件。**未改 raw 行、模型权重、全局检测/置信阈值、裁图参数、拍号/调号口径、输出契约或独立盲读真值**；所有恢复仍保留原有透明 uncertainty（5个缺 raw 行音符的 `sem-missing-*` 与 1 条候选复核均保留并更新为证据说明），不补占位符、不删事件。
- [test_semantic_producer.py](../../../../tools/local-pitch-detector/test_semantic_producer.py) 新增 2 条测试与邻接反例：真实几何裁正及 9 类越界/中点/线数拒绝；两梁+一梁对齐合并、错位/四梁拒绝；低置信 beam 在无像素三梁证据时仍拒绝，有像素三梁并传入整小节几何时仅新增独立 voice2 四分。Python **108/108**。

### 66.2 真实裁图输出、固定真值与无回归

- 源码身份由 `cb09e91f…835c` → **`aa38c4020ce95bcfe857bdf1d3da7f9de312d28df573a26689457c00adef942a`**；[lock.json](../../../../tools/local-pitch-detector/lock.json)、[LocalRecognitionHost.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt)、[host identity](artifacts/after-slice61/host-identity.json) 与真实宿主输出同值；权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。
- 对 App 真实裁图/同页四系统重建 CLI `local-detect`：exit0、stderr空、4/4身份与结果 SHA 绑定；`p004-s02` 为 **99事件 / 两小节 [50,49]**、`type/duration/onset/voice` 均0空值，结果 SHA **`49e50df2…c1a1`**，[真实输出](artifacts/after-slice61/results-p004-new/p004-s02.json)。其中 **97个 voice1 `32nd/1/12/tuplet3:2` + 1个 voice2 quarter（m1 `n099`）+ 1个 voice2 half（m2 `n052` 原样）**；`n099` 为 `A3 / quarter / 1 / voice2 / onset0 / dots0 / grace=false / tuplet=null / confidence .744`，bbox与 `n003` 相同；两小节各 voice1 24三连音列收于2，m1与m2的独立低音声部也各自收于2。
- 用未改的[独立盲读节奏/声部真值](truth-p004-s02-rhythm-voice.json)评分该真实输出：**匹配99/99、缺0、多0**，`type/duration/dots/onset/voice/grace/tuplet` 各99/99、联合99/99，[评分报告](artifacts/after-slice61/field-score-p004s02-standalone-r157.json)。这只覆盖 p004-s02 可见节奏/声部，不裁定音高、印刷拍号、调号、曲线或整本准确率，不是 G-A。
- 新最终 App 真实宿主（带前系统上下文）的捕获同一线为 **99事件/[50,49]/空值0**，结果 SHA **`819ec44eb98eb86923c484bbab77c4083d1b5dccb5e45185e302a86c613a6ee5`**，事件逐项等于独立CLI结果；上下文透明地写 `sem-time-inherited-001`/`sem-key-inherited-001` 与原有5+1条，共12 uncertainty。冻结真值复评仍 **99/99七字段全对**，见[宿主结果](artifacts/after-slice61/results-p004-s02-host-r157/p004-s02.json)、[宿主评分](artifacts/after-slice61/field-score-p004s02-host-r157.json)、[真实代理原响应](artifacts/after-slice61/app-request-capture-r157/018-p004-s02.response.raw.json)。
- 回归：核心识别 JVM **380/380**、App JVM **919/919**（112文件）、CLI **29/29**（8文件），[JUnit汇总](artifacts/after-slice61/junit-summary.json)、[Gradle](artifacts/after-slice61/logs/gradle-regression.log)；严格 `LineResult 1.1` schema **68/68**，[schema报告](artifacts/after-slice61/schema-validation.json)。同归档15页输入再跑真实 `local-detect`：**15页exit0、stderr全空、63/63系统身份与结果哈希绑定、63/63 schema通过、3214事件**；而且 **63/63结果与第六十段所跑归档输入逐字节相同**（新几何只在最终App实际 `p004-s02` 裁图上命中），见[all63回归](artifacts/after-slice61/all63-regression.json)、[结果索引](artifacts/after-slice61/all63-results-index.json)。

### 66.3 真实最终 App 再次整本运行：p004-s02 阻断消除，第5页停到既有 p004-s03/n025

- 当前源码重新执行 `ios/build_app.sh`，候选可执行 SHA-256 **`7131780fe3dea6c6ac14eb1706a9fc39d0895f00728e9cda9b1bc328b3d97514`**；全新隔离克隆 `D053-FinalEntry-R157`（UDID `BA3ED68B-920A-4E95-B43D-76BBA5EA36A6`）安装后二进制同值、夹具只有原15页《彝族舞曲（杨雪霏版）.pdf》哈希 `36f29a89…70b1`，启动宿主/捕获代理分别监听18958/18956，源码身份 `aa38c402…ef942a`。见[构建日志](artifacts/after-slice61/logs/build_app.log)、[模拟器身份](artifacts/after-slice61/simulator-identities-r157.json)、[宿主身份](artifacts/after-slice61/host-identity.json)。
- 真实界面再次导入原15页PDF并逐页识别/校对：第1–4页分别校对 **0/5/2/0** 处确认后保存，`tap→校对` **25.341 / 23.340 / 27.344 / 28.858秒**，其中检测器→校对 **20.762 / 18.755 / 22.696 / 24.196秒**，保存反馈 **0.490 / 0.373 / 0.404 / 0.404秒**；R157内持久化四个 `rqp-…-0..3.musicxml` 均格式良好可解析（[保存文件证据](artifacts/after-slice61/saved-musicxml-r157.json)）。速度仍远未达单页≤10.0秒，不宣称 G-B。
- 第5页实际4系统全部返回，其中 `p004-s02` 首次由真实App宿主得到上面的 **99事件/全字段具体**；随后App拒绝的是同一页另一系统的既有残余：**`新识别事件 p004-s03/n025 缺少可解析 onset，拒绝合成占位谱`**。XCUITest **331.730秒、exit65**，第5页未校对/未保存、整本未生成；R157只保存了第1–4页，[失败画面](artifacts/after-slice61/screens-r157/r157-page5-03-failed.png)、[完整UI日志](artifacts/after-slice61/logs/xcodebuild-r157-whole-book.log)、[代理逐系统日志](artifacts/after-slice61/logs/proxy-r157.log)。
- 该下一阻断属既有 D-053 残余，**不新增独立编号**：真实宿主 `p004-s03` 仍 **55事件 / 两小节 [29,26]**，`type/duration/onset` 空 **3/3/37**；首个报错 `n025` 为 D6 / conf .984 / `32nd / 1/8 / voice1` 但 `onset=null`，缺 type 的ID为 `n004,n016,n045`。第5页整本尚未通过，故 D-053 仍未关闭，不开始 #06。

### 66.4 独立审计与收口

- 独立审计脚本不导入生产者/App/测试，重读真实 App 裁图、178行 raw、候选与来源计数、三印刷线位置、归一化PNG各梁的三段连续实梁（7个单独三梁+1个对齐合并）、共享A3上下符干像素、冻结真值评分、新旧真实宿主响应与事件、真实UI日志/截图和R157落盘4份XML、all63逐字节回归、schema、JUnit/Python：**42/42 pass**，`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`。见[审计脚本](audit_d053_r157_p004s02_truncated_frames.py)、[审计报告](artifacts/after-slice61/audit-r157-p004s02-truncated-frames.json)、[验证汇总](artifacts/after-slice61/validation-summary.json)。
- 累计仍关闭 **23 / 公开队列 50 / 归档 33**，D-053 唯一 running，G-A严格>99%与G-B单页≤10.0秒无同一最终包整本实测、未宣称达标；本轮新登记独立缺陷 **0**（下一阻断是既有 D-053 的声部/节奏投影残余）。

**下一轮只继续 D-053**：处理真实第5页 `p004-s03` 的 `n025` 等 `type/duration/onset` 3/3/37 个空值及 `[29,26]` 输出，从最终App实际裁图、fresh raw、原页像素、连音/印3和声部时钟取据；不降门、不造字段、不删事件，修后同最终 App 重跑真实15页入口并保证第1–4页保存不退步。

## 67. 第六十二段：p004-s03 四组三列双音三梁与整小节余量时钟补证；独立盲读真值55/55、独立审计61/61；真实最终App保存第1–5页，第6页停到既有p005-s03/n007（2026-12-23，D-053仍running，未验收）

**计划出处**：精修 #05 D-053，第六十二段；只处理真实最终 App 第5页 `p004-s03/n025` 缺 onset 与 `type/duration/onset=3/3/37`。**完成项**：查清两个小节各有四个三列双音三梁组（每组3列、每列2音），m1另有2枚普通32分+3枚16分单音共1拍，m2另收一组四分双音共1拍；旧整小节24列/8组门不适用。新增最窄混合小节门，仅当两小节各四个三梁均像素证实、恰12列双音同声部、缺 raw 行成员有同列 raw 兄弟、其余音符已有具体 raw 节奏且余量时钟恰1/4时才补证；m1四个高置信印3齐全，m2三枚顶边截断印3有真实墨迹，唯一无标签内组只能取3:2。三梁像素门同时排除横贯整幅的谱线，不把它误计为第四梁。真实 App 裁图同源 CLI 与真实 App 宿主均得到 **55事件/两小节[29,26]、type/duration/onset空0/0/0、voice unassigned 0**；独立盲读节奏/声部真值 **55/55七字段全对、缺0多0**。未改 raw/权重/全局阈值/契约/盲读真值；**未新增独立缺陷编号**，D-053 仍 running，不开始 #06。

### 67.1 根因、原始像素与最小实现

- 对真实 App 第5页 `p004-s03` 请求裁图（2364×214，[App实际裁图](artifacts/after-slice61/app-request-capture-r157/019-p004-s03.crop.png)，SHA-256 `448dbadd91c85a0c94d68f8e9b120e480576bb5077ea54212a8ea4dfd5ab067a`）重取原始证据：归一化图 **2380×215**（SHA `45f925ee…3e05`），raw-adaptive **97行**：47×`note_32nd`、3×`note_16th`、2×`note_quarter`、9×`beam`、7×`tupletNum`、3×`tuplet_3`、4×`spanEnd_*`各4、3×`curve`、3×`barLine_single`、2×`measure`、1×`clef_G2`、1×`grpSym_bracket`。候选 **55** = 52 base + 2 `hi/highres_only` + 1 `hi/highres_only/highres_uncertain/low_conf`。见[raw-adaptive](artifacts/after-slice61/raw-p004-from-r156/work/detector-raw/raw-adaptive/page-01-sys3.json)、[候选](artifacts/after-slice61/raw-p004-from-r156/out/candidates.json)、[归一化图](artifacts/after-slice61/raw-p004-from-r156/work/normalized-systems/page-01-sys3.png)。
- 三个印刷单小节线中心 `[45.7,1420.65,2360.3]`；两 raw `measure` 框 `[-201.5,95.6,1667.4,165.8]`、`[1362.4,101.1,2381.4,161.2]` 都越中线；既有裁正将它们分回两小节，本段未改这一步。
- 每小节恰有 **4 个真正和弦符梁框**：m1 x=`[153.0–275.2, 339.6–467.3, 531.5–654.0, 717.6–844.9]`，m2 x=`[1472.9–1586.6, 1639.3–1756.7, 1806.5–1926.8, 1979.6–2088.0]`。它们按框内灰度 `<128` 的连续横段均恰为 **3 梁**（每段高7–10px、间隔4–8px、连续宽≥框宽85%）；第9条 raw beam `[912.0,123.0,1271.1,164.6]` 只有1段，不是和弦三梁组。新增排除逻辑只在某暗行越出框左右各至少2px（横贯全幅、是谱线）时不计为梁；真正符梁在框端终止。见[实现](../../../../tools/local-pitch-detector/semantic_producer.py)的 `_pixel_verified_three_bar_beam_boxes` 与 `_reconcile_partial_chord_triplets_with_remaining_clock`。
- 12个双音列由四个梁逐框恰跨3列且互不重叠、合满12列；每列两音共用同一x、同声部。48个真正和弦成员中 **45 有 raw note 行**，缺 raw 行的恰为 `n004`（G5/cand154/conf.918）、`n016`（G5/cand166/conf.366，low_conf）、`n045`（E5/cand195/conf.930）：均 `source=hi`、`highres_only`、六票仅S、`in_staff=null`，各有同列、异音高、上下符头净空的 raw-backed 兄弟（`n003/n015/n044`）。三条原始 `sem-missing-*` 不确定性只更新原因，不删除，不造 raw 行。
- m1四个 `tupletNum` 完整且高置信 `.965/.989/.972/.904`，按中心x与纵向间距各唯一落一个梁，四组各一枚。m2三个 `tupletNum` 顶边截断 `y0≤0.4px`、低置信 `.167/.090/.184`，对应梁0/1/3；其三处框内可见暗墨像素实测 **25/24/26**（门限≥8），是真实墨迹而非空框。梁2（第3组，组号在四组中为内部）无 raw `tupletNum` 行。独立盲读员看到m2四个括号的顶边裁切与下部钩形墨迹，仍读为四个3:2括号；算法只借助三个可见低置信标签、四组完全相同的三梁结构、纯单声部及余量时钟补证唯一内组，不声称四个完整数字都可见。
- m1十二列三连音占1拍，剩余具体 raw 节奏为 `32nd/1/8, 32nd/1/8, 16th/1/4, 16th/1/4, 16th/1/4` 共1拍；m2十二列占1拍，剩余是已经具体的同 onset 四分双音共1拍；每小节所有 onset+duration ≤2且声部时钟恰收2，12×1/12+1=2唯一成立。`_reconcile_partial_chord_triplets_with_remaining_clock` 仅在上述证据全部具备时把48个和弦成员投影为 `32nd / 1/12 / tuplet3:2 / voice1` 并按列重排onset，未放宽阈值、未改 raw 行/权重/模型/契约/真值。
- 源码身份 `aa38c4020ce95bcfe857bdf1d3da7f9de312d28df573a26689457c00adef942a` → **`b414e9b5d9ff9d3370cdaa2375b21a6ed40a0a149daf97d8816c47eb65744f40`**；[lock](../../../../tools/local-pitch-detector/lock.json)、[LocalRecognitionHost.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt)、[host identity](artifacts/after-slice62/host-identity.json) 与真实宿主输出同值。权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。

### 67.2 真实输出、固定盲读真值与回归

- 同一真实 App 裁图/manifest 用最终 CLI `local-detect`：exit0、stderr空、身份与结果SHA绑定；`p004-s03` [真实结果](artifacts/after-slice62/results-p004-s03-new/p004-s03.json) SHA **`55f1531baaf428f3c648dabc91e3910056ea24117b1b9b23cc3e86e052b3ba18`**，**55事件/2小节[29,26]**，`type/duration/onset/voice unassigned` 全0。m1：24个三连音和弦音（12列onsets 0…11/12）+ D6/B5 两枚32分（onsets 1,9/8）+ A5/G5/E5 三枚16分（5/4,3/2,7/4）；m2：24个三连音和弦音（12列onsets 0…11/12）+ A5/E5 四分双音（onset1）。A5/E5末和弦为前12/12列的延音到达端，n025→n026 为一条legato slur，原3条未决弧随具体节奏消除；其余6条不确定性（u016、3条缺raw行、time派生、key fallback）保留。
- 两个全新无识别器上下文盲读者仅看中性2倍灰度图 [m1](artifacts/after-slice62/p004-s03-m1-2x.png) / [m2](artifacts/after-slice62/p004-s03-m2-2x.png) / [m2顶边](artifacts/after-slice62/p004-s03-m2top-2x.png)，分别读 **29/26 个可见音符、单一声部、时值合计各2拍**；冻结[独立盲读真值](truth-p004-s03-rhythm-voice.json)（SHA `bd7d8bc8…478d`；原始盲注[解1](blind-rhythm-p004-s03-m1.json)/[解2](blind-rhythm-p004-s03-m2.json)）。真值**只裁定可见节奏/声部7字段**，不裁定音高、印刷拍号、调号或曲线含义，不称人类签名。
- 用未改的 [p004-s03评分器](score_d053_p004s03_rhythm_voice_truth.py)对真实结果评分：[报告](artifacts/after-slice62/field-score-p004s03-standalone-r158.json) **匹配55/55、缺0、多0；type/duration/dots/onset/voice/grace/tuplet 各55/55**，联合55/55；评分器单测6/6。仍非全字段/整书/G-A准确率。
- 回归：Python **109/109**、核心识别 JVM **380/380**、App JVM **919/919**（112文件，新增/覆盖真实输入回归）、CLI **29/29**（8文件）；[JUnit](artifacts/after-slice62/junit-summary.json)、[Python日志](artifacts/after-slice62/python-unittest.log)、[Gradle日志](artifacts/after-slice62/gradle-regression.log)。新结果通过冻结 `LineResult 1.1`严格schema 1/1（[报告](artifacts/after-slice62/schema-validation.json)）。
- 同归档真实输入再跑15页 `local-detect`：**15页exit0、stderr全空、63/63系统身份与结果SHA绑定、schema 63/63、共3214事件**；且 **63/63 结果与第六十一段逐字节相同**（新门只在真实App实际 `p004-s03` 裁图命中，归档输入的该线仍是不同裁图/未增加新变化；无回归）。见[15页回归](artifacts/after-slice62/all63-regression.json)、[结果索引](artifacts/after-slice62/all63-results-index.json)、[构建脚本](build_slice62_regression_summary.py)。

### 67.3 重建最终 App 真跑：第1–5页已保存，第6页停到既有 p005-s03/n007

- 重新执行 `ios/build_app.sh`，最终可执行SHA-256 **`5d0a4f308b9e4578dacd53c76c6a4f6b4caba96e244fe8e1e04e056f655e191b`**；全新隔离克隆 `D053-FinalEntry-R158`（UDID `7BA897E6-7073-4443-B824-440ABACDCBB2`）安装二进制同值、夹具只有原15页PDF（SHA `36f29a89…70b1`）；宿主/捕获代理分别监听18958/18956，源码身份 `b414e9b5…4f40`。见[构建日志](artifacts/after-slice62/logs/build_app.log)、[模拟器身份](artifacts/after-slice62/simulator-identities-r158.json)。
- 真实界面逐页识别/校对/保存：第1–5页确认 **0 / 5 / 2 / 0 / 0** 处，全部 **保存成功**；`tap→校对` **25.950 / 26.037 / 32.874 / 29.958 / 27.727秒**，其中检测器→校对 **21.443 / 21.419 / 28.255 / 25.300 / 23.128秒**，保存反馈 **0.390 / 0.389 / 0.383 / 0.454 / 0.410秒**。第5页 p004-s03 是首个 **0处确认即可保存** 的复杂混合三连音线；[已保存画面](artifacts/after-slice62/screens-r158/r147-page5-04-saved.png)显示“未发现谱面问题 · 116个音无指法”“本页已保存”，页面含完整双谱表及三连音3。速度仍远未达 G-B≤10.0秒。
- R158 模拟器 Documents 持久化 **5份** `rqp-36f29a89b7d1cbfb-0..4.musicxml`，全部XML解析通过，见[保存文件证据](artifacts/after-slice62/saved-musicxml-r158.json)。其中前4份 SHA与R157逐字节相同（第1–4页保存不退步），第5份为本次新增。
- 随后第6页4系统全部返回，App在 `p005-s03` 后拒绝：**`新识别事件 p005-s03/n007 缺少可解析 onset，拒绝合成占位谱`**；XCUITest **381.292秒、exit65**，第6页未保存/整本未生成，[完整UI日志](artifacts/after-slice62/logs/xcodebuild-r158-whole-book.log)、[失败入口日志](artifacts/after-slice62/logs/xcodebuild-r158-whole-book.exit)。本次真实 App 共发出 **24个系统请求（6页×4系统）**，全部status200/最终源码身份/1349事件；`p004-s03` 真实宿主结果为 **55事件/[29,26]/rhythm空0**，结果SHA `d69086bd…df4`，事件逐项等于独立CLI结果（宿主仅有 time/key inherited 代替 standalone derived/fallback）。
- 下一阻断是既有 D-053 的 **未完成 p005-s03 节奏**，不是本段回归：真实宿主结果 **36事件/5小节[8,6,8,6,8]、`type/duration/onset=1/1/8` 共10个空字段、5条不确定性**；首小节 n007=E5/eighth/1/2/voice2/conf.993/onset null，n004=D4/conf0/unassigned/三字段 null。它属于下一轮工作，**不新增独立缺陷编号**。

### 67.4 独立审计与收口

- 独立审计不导入生产者/App/测试/评分器，重读真实App裁图、归一化PNG/97 raw行/55候选、三印刷小节线/重叠小节框、逐梁灰度三梁段（7–10px/间隙≥4px）、m1四高置信印3、m2三个顶边截断标签的25/24/26暗像素与内部无标签梁、48个和弦成员坐标/缺raw行3个hi候选/同列raw兄弟、声部时钟、真实CLI和真实App宿主response与旧输出、冻结盲读真值评分、schema/日志/JUnit/15页逐字节回归/R158保存的5份XML与UI日志：**61/61 pass**，`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`。见[审计脚本](audit_d053_slice62_p004s03_chord_triplets.py)、[审计报告](artifacts/after-slice62/audit-r158-p004s03-chord-triplets.json)、[验证汇总](artifacts/after-slice62/validation-summary.json)。
- 累计仍关闭 **23 / 公开队列 50 / 归档 33**，D-053唯一running，不开始#06；G-A严格>99%与G-B单页≤10.0秒无同一最终包整本实测、未达标；本段新登记独立缺陷 **0**。

**下一轮只继续 D-053**：处理真实第6页 `p005-s03` 的 `n007` 等 36事件/5小节[8,6,8,6,8]、`type/duration/onset=1/1/8` 与 n004 的 missing raw 行，从最终App实际裁图/ fresh raw/原页像素/声部时钟取据；不降门、不造字段、不删事件，修后同最终App重跑真实15页入口并保证第1–5页保存不退步。
## 68. 第六十三段：p005-s03 共干四音和弦/跨两小节共享符头下声部补证；独立盲读真值37/37、独立审计55/55；真实最终App已保存第1–10页，第11页停到既有 p010-s03/n012（2026-12-23，D-053仍running，未验收）

**计划出处**：精修 #05 D-053，第六十三段；只处理上一段真实最终 App 第6页 `p005-s03/n007` 缺 onset、`type/duration/onset=1/1/8` 与 n004 缺 raw 行。**完成项**：对真实 App 第6页 `p005-s03` 裁图（R158/R160 同一 SHA `37c77a7d…9bef`，2364×292）重取 fresh raw-adaptive：归一化2380×294（SHA `a4e21369…bbe2`）、61行raw、36候选（35 base + 1 morph-only）。查明 m1 的 `D4-A4-D5-E5` 四个符头共用同一根向下符干 x=211–214：前三个 raw 行只弱预测 voice1/16th，低音 D4 无 raw 行（morph-only, conf0）；实见直尺（谱线）不是 stem。符梁像素实测：弦/首音至 n006 的梁框内有1条外层横梁，n005–n006之间2条（外层+内层），n007–n008之间1条；故 m1 实际是 **四音和弦八个音头/一个声部**：和弦四音 `eighth/1/2/onset0`，n005/n006 各 `16th/1/4`（onset 1/2、3/4），n007/n008 各 `eighth/1/2`（onset1、3/2）；全程共2拍。两名独立盲读员只读中性图，均看到 **8个可见音头、1个可见声部、2拍**；按 D-053 单声部规范化把混入的原始“向下符干=voice2”标签统一到 voice1，不把原缺陷的误标当真值。

对 m2 首个共享符头，raw 为 `note_eighth conf0.990 stem_dir=both voice_slot=1 voice_prob.998`，下行独立符干穿过5行印刷谱线但：实见窄干 x695 y176–222、忽略5行整宽谱线后主体最大宽5px、尖端下方18行0墨；同时上符干属于单层符梁的 voice1 八分序列。这是 **同一 G4 符头的第二声部无尾四分音符**，独立盲读两份均确认 m2 有6个可见符头、7条声部事件（voice1 6个八分，voice2 1个quarter），总时值2拍；原 helper 因只接受16th/32nd且把穿谱线的全宽横线误当成符干加宽而漏检。最小改动：`_unflagged_downward_stem_evidence` 只在整行≥90%宽度为浅墨横线时忽略该行（宽斑块仍拒绝）；`_project_shared_notehead_lower_voice_events` 仅新增 raw `note_eighth` 与已投影 `eighth/1/2` 的对应分支，随后追加 `n037`：`G4/quarter/1/voice2/onset0/bbox与n009同/confidence0.99`。没有造休止、改音高/权重/全局阈值或契约；两条盲读真值也不裁定音高、印刷拍号、tie/slur含义。源码身份 `b414e9b5…4f40` → **`f3f9d46d0675c9baf96aeef84ac5764f0d3e89d4d4e8abc79fad1d693d3e69cc`**；[lock](../../../../tools/local-pitch-detector/lock.json)、[LocalRecognitionHost.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt)、[host identity](artifacts/after-slice63/host-identity.json) 与现实宿主响应同值；权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。

### 68.1 真实输出、盲读真值与回归

- 对同一真实 App 裁图/同 manifest，最终 CLI `local-detect`：**4/4系统 exit0、stderr空、身份/结果SHA绑定**；`p005-s03` 结果 [JSON](artifacts/after-slice63/results-p005-new/p005-s03.json)（SHA **`d8b072df…bb9`**）为 **37事件 / 5小节[8,7,8,6,8]、时间派生2/4、type/duration/onset/voice unassigned 空0**。m1见上；m2 `n009..n014` 六个voice1八分+n037 voice2 quarter；m3/m5各7个voice1音（三音和弦+余下音型）+1个voice2 A3 half；m4为5个voice1音+1个voice2 A3 half。旧 `results-p005-before/p005-s03.json` 是36事件[8,6,8,6,8]、`type/duration/onset`空1/1/8、voice unassigned1；其余 `p005-s01/s02/s04` 新结果与改码前逐字节相同。
- 两个独立盲读员分两轮只读中性3×/原灰图，不看识别器输出：[m1-A](blind-rhythm-p005-s03-a.json)、[m1-B](blind-rhythm-p005-s03-b.json)、[m2–5-A](blind-rhythm-p005-s03-m2m5-a.json)、[m2–5-B](blind-rhythm-p005-s03-m2m5-b.json) 一致冻结[全行节奏/声部真值](truth-p005-s03-rhythm-voice.json)（SHA **`0e7293b1…4db`**，37事件=voice1 33 + voice2 4，分小节8/7/8/6/8）。真值只裁定可见7字段：m2 voice2只见一个四分（1拍）不补休止；pitch、印刷拍号、tie/slur、其他系统不在真值内。用[最终评分器](score_d053_p005s03_rhythm_voice_truth.py)分别评独立CLI与真实宿主：[standalone](artifacts/after-slice63/field-score-p005s03-standalone.json)、[host](artifacts/after-slice63/field-score-p005s03-host-r160.json)，均 **37/37全七字段精确、缺0多0、voice1 33/33、voice2 4/4**；评分器单测7/7（含m2缺共享声部即37/37→36/37的反例）。
- 真实宿主捕获 [p005-s03原响应](artifacts/after-slice63/app-request-capture-r160/023-p005-s03.response.raw.json)，解出[宿主结果](artifacts/after-slice63/results-p005-s03-host-r160/p005-s03.json)（SHA **`e21650a8…898a`**）同样37/[8,7,8,6,8]、五个uncertainty（u004、sem-missing-001原因更新、原曲线、inkey继承/time继承）；与独立CLI事件逐项相同，仅time/key以inherited透明出现（独立CLI为derived2/4与key fallback）。两份新结果严格 LineResult1.1 schema **2/2**，见[schema-validation](artifacts/after-slice63/schema-validation.json)。
- 回归：Python **111/111**（新增谱线穿透正反例、eighth共享符头下声部正反例；老下符干测试保持）、核心识别JVM **380/380**、App JVM **920/920**（112文件；新增 `realP005S03SharedDownStemChordAndBeamsEnterWholeLineProofreading` 断言37事件/[8,7,8,6,8]、n037同bbox/conf、入Score）、CLI **29/29**；[JUnit](artifacts/after-slice63/junit-summary.json)、[Python](artifacts/after-slice63/logs/python-unittest.log)、[Gradle](artifacts/after-slice63/logs/gradle-regression.log)。同归档15页输入重跑真实CLI：**15页exit0/stderr空/63系统身份与结果SHA绑定/严格schema63/63/共3214事件**；相对上一段仅 `p005-s03` 发生变化，且归档裁图没有新增m2的n037（仍36事件，只纠正m1八字段），其余62系统逐字节同，见[all63-regression](artifacts/after-slice63/all63-regression.json)、[结果索引](artifacts/after-slice63/all63-results-index.json)。

### 68.2 重建最终 App 真跑：第1–10页已保存，第11页停到既有 p010-s03/n012

- 重新执行 `ios/build_app.sh` 成功；最终候选App可执行 **`be19881a140557154715c40bc26e92b2e38fa0f2c3764571424d03c35566268e`**；全新隔离克隆 `D053-FinalEntry-R160`（UDID `5536FE88-77E8-44D4-B044-D8E63D6E5AF5`）安装二进制同值、夹具只有原15页PDF（`36f29a89…70b1`）；宿主捕获监听18958/18956，[身份](artifacts/after-slice63/simulator-identities-r160.json)、[构建日志](artifacts/after-slice63/logs/build_app.log)、[host identity](artifacts/after-slice63/host-identity.json)同源 `f3f9…69cc`。
- 真实界面逐页导入、识别、校对、保存：**第1–10页全部进入校对并保存成功**。确认数依次为 `0/5/2/0/0/1/0/0/12/7`，其中第6页 `p005-s03` 的 1 处是真实校对器提示（已确认保留后保存），不是占位/未决阻止：日志原文 `READY page=6 … issues=1`、`ACK initial=1 taps=1 remaining=0`、`SAVED page=6 elapsed=0.387`；[第6页已保存截图](artifacts/after-slice63/screens-r160/r147-page6-04-saved.png)可见“第6/15页”和“本页已保存”。`tap→校对` 依次 **32.187 / 25.128 / 35.169 / 28.292 / 27.215 / 24.816 / 26.634 / 25.371 / 34.499 / 28.243 秒**（检测器→校对20.205–30.563秒），全部仍远未达 G-B≤10秒，未宣称速度达标。
- R160 模拟器 `Documents/Library` 落盘 **10份** `rqp-36f29a89b7d1cbfb-0..9.musicxml`，全部XML可解析，见[saved-musicxml-r160.json](artifacts/after-slice63/saved-musicxml-r160.json)。第6页已实际保存，故原先第6页阻断已消除并继续前进到第10页。
- 随后第11页4系统返回后，App原文报 **`新识别事件 p010-s03/n012 缺少可解析 onset，拒绝合成占位谱`**；XCUITest **692.056秒、exit65**，第11页未保存/整本未生成，[失败画面](artifacts/after-slice63/screens-r160/r160-current-after-failure.png)、[完整UI日志](artifacts/after-slice63/logs/xcodebuild-r160-whole-book.log)。真实宿主捕获 `p010-s03` 为 **27事件/6小节[3,4,2,7,4,7]、type/duration/onset空3/3/15、voice未定/unassigned3、10 uncertainty、结果SHA `9428d3ab…7058`**，n012=E5/eighth/1/2/voice1/conf0.999但onset=null；属既有D-053残余，**新增独立缺陷0**。
- 捕获代理实际完成前11页45个状态200响应（最后页4系统均返回后App拒绝），源码握手/host结果均绑定 `f3f9…69cc`；已保存前10页请求[捕获目录](artifacts/after-slice63/app-request-capture-r160/)。

### 68.3 独立审计与收口

- 独立审计不导入生产者/App/评分器，重读真实App裁图、fresh raw61行/36候选/归一化PNG、三小节共享/独立符干列与像素暗量、m1三处梁间隙实际层数、G4下行干 x695长47px穿5行全宽谱线仍最大宽5px且尖端下18行0墨、两份盲注/真值/手工37/37配对、old/new/host结果、15页逐字节回归、schema/JUnit/Python、R160实际日志/截图/10份XML：**55/55通过**，`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`、新独立缺陷0。见[审计脚本](audit_d053_slice63_p005s03_shared_stems.py)、[审计报告](artifacts/after-slice63/audit-r160-p005s03-shared-stems.json)、[验证汇总](artifacts/after-slice63/validation-summary.json)。
- 累计仍关闭 **23 / 公开队列50 / 归档33**，D-053唯一running，不开始#06；G-A严格>99%与G-B单页≤10.0秒仍无同一最终包整本实测、未达标。

**下一轮只继续 D-053**：处理真实第11页 `p010-s03/n012` 的 `onset=null` 等27事件/6小节[3,4,2,7,4,7]、`type/duration/onset=3/3/15` 与3个未定声部，从最终App实际裁图/raw/像素/声部时钟取据；不降门、不造字段、不删事件，修后同最终App重跑真实15页入口并保证第1–10页保存不退步。

## 69. 第六十四段：p010-s03 低位二分休止符保留/零置信度 C4 形态幽灵剔除；独立盲读 27/27、独立审计 52/52；真实最终 App 已保存第1–11页，第12页停到 p011-s04/n057（2026-12-23，D-053仍running，未验收）

**计划出处**：精修 #05 D-053，第六十四段；只处理上一段真实最终 App 第11页 `p010-s03/n012` 缺 onset、27事件/6小节[3,4,2,7,4,7]、`type/duration/onset=3/3/15` 与3个未定声部。**完成项**：对真实 App 第11页 `p010-s03` 裁图（2364×224，SHA `db4954cb…eca8`）重取 fresh raw-adaptive：归一化2380×226（SHA `8a3f5074…201f`）、55行raw、27候选（24 base + 3 morph-only）。m4/m5/m6 下方各有一个**实心矩形**、下方带两条短横线；三枚 raw 行均独立高置信命名 `rest_half`/voice_slot=2（conf 0.993/0.994/0.984，voice_prob≥0.997），而形态候选同时把同一块墨迹报成零置信度 `C4`（`low_conf`,`morph_only`,det_conf=null），与休止符框 IoU≥0.7、与任何 raw note 行 IoU=0。像素实测三块核心填充率≥0.80、内部行宽变化≤4px、上方10行无连续墨迹，不是符干或椭圆符头。两名独立盲读员只读中性图，各自确认全行 **24个有音高音符＋3个低位二分休止符**，每小节2拍；均对这三个低位半休止符的非常规排版位置保留不确定标记（B记 medium confidence，A称最接近二分休止符但不能绝对排除特殊用法），真值明确 `pitch_truth_adjudicated=false`、`printed_meter_adjudicated=false`。

最小改动只在语义生产者：新增 `_unmatched_morph_rest_glyph`，要求候选明确 `morph_only+low_conf`、det_conf为空、不与任何 raw note 框 IoU≥0.25、且恰好只与一个完整、置信度≥既有 `REST_CONFIDENCE_MIN` 且时值可解析的 raw `rest_*`/`mRest_*` 行 IoU≥0.5；只有该冲突才丢弃形态声部的零置信度假 `C4`，保留真实 raw 休止符。既有 `dropped_morph_rest_events` 路径接入后，从该 raw 行补出 `r001`/`r002`/`r003`（m4/m5/m6，各 `rest/half/duration=2/onset=0/voice=2`，无 `step`），原 `n011/n018/n022` 三个幽灵不入结果；仅对这三个已配对 raw 休止行放宽“必须落在小节框纵向内”到已水平归属的框，因为低音声部二分休止符位于五线谱下方；其他 raw 休止仍按原纵向门。额外透明保留三条 `sem-dropped-morph-rest-001..003`（含原候选event_id/bbox/reason）并更新 `sem-missing`，不改 raw/权重/全局阈值/契约/真值、不补造休止、不把无印刷拍号说成印刷拍号。源码身份 `f3f9d46d…69cc` → **`7aaba1775e6ad20a46d6017979aaf952b39c02f234aeb5dbfcedfdcfc0d23f22`**；[lock](../../../../tools/local-pitch-detector/lock.json)、[LocalRecognitionHost.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt)、[host identity](artifacts/after-slice64/host-identity.json) 同值；权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。

### 69.1 真实输出、独立真值与回归

- 对真实 App 裁图/同 manifest，最终 CLI `local-detect` **5/5系统 exit0、stderr空、身份/结果SHA绑定**；`p010-s03` 结果 [JSON](artifacts/after-slice64/results-p010-new/p010-s03.json)（SHA **`6b42ee57…2a6c`**）为 **27事件/6小节[3,4,2,7,4,7]、24音符+3休止、type/duration/onset/voice unassigned空0、uncertainties 10→5**，顶层由4/4 fallback改为带 `time_signature_derived_from_uniform_detected_durations_not_printed` 的派生2/4（非印刷拍号）。旧 `results-before-p010/p010-s03.json`（SHA `a89a0d6f…9714`）27事件中3个零置信度C4幽灵、15个null onset、10 uncertainty。新结果原15个音高事件ID/音高/bbox/confidence逐项不改，只n012–n016/n019/n020/n023–n027的onset随之校正及m4/m6两对孤立弧投影为互补legato slur（n013→n014、n024→n025；无tie）。同根因还清掉 `p010-s04` 的22事件缺字段，p010-s01/s02/s05逐字节不变。
- 两个独立盲读员只读中性3×/原灰图，不看识别器输出：[A](blind-rhythm-p010-s03-a.json)、[B](blind-rhythm-p010-s03-b.json)，一致冻结[全行节奏/休止/声部真值](truth-p010-s03-rhythm-voice.json)（SHA **`2c972a32…e2d2`**，27事件=voice1 24 + voice2 3，分小节3/4/2/7/4/7；低音半休止符位置的不确定性原样保留）。用[最终评分器](score_d053_p010s03_rhythm_voice_truth.py)分别评独立CLI与真实宿主：[standalone](artifacts/after-slice64/field-score-p010s03-standalone.json)、[host](artifacts/after-slice64/field-score-p010s03-host-r161.json)，均 **27/27七字段精确、缺0多0、voice1 24/24、voice2 3/3**；旧输出24 matched +3 missing +3 extra、only 12/27 fields exact。评分器单测8/8。
- 真实宿主捕获 [p010-s03原响应](artifacts/after-slice64/app-request-capture-r161/043-p010-s03.response.raw.json)，解出[宿主结果](artifacts/after-slice64/results-p010-s03-host-r161/p010-s03.json)（SHA **`f2506a9b…9f24`**）同样27事件/[3,4,2,7,4,7]/24音+3休止/空字段0；与独立CLI事件逐项相同，仅time/key以真实继承上下文出现。两份新结果严格 LineResult1.1 schema **2/2**，见[schema-validation](artifacts/after-slice64/schema-validation.json)。
- 回归：Python **82/82**（5个unittest命令全OK；新增低位休止保留与形态幽灵反例及低置信/多候选/有raw note重叠等守卫）、核心识别JVM **380/380**、App JVM **921/921**（112文件；新增 `realP010S03LowHalfRests...` 真输入回归，断言27事件/[3,4,2,7,4,7]/24音+3休止进Score）、CLI **29/29**；[JUnit](artifacts/after-slice64/junit-summary.json)、[Python](artifacts/after-slice64/logs/python-unittest.log)、[Gradle](artifacts/after-slice64/logs/gradle-regression.log)。同归档15页输入重跑真实CLI：**15页exit0/stderr空/63系统身份与结果SHA绑定/严格schema63/63/共3214事件**；相对上一段仅 `p010-s03`、`p010-s04` 变化，其余61份逐字节同，见[all63-regression](artifacts/after-slice64/all63-regression.json)、[结果索引](artifacts/after-slice64/all63-results-index.json)。

### 69.2 重建最终 App 真跑：第1–11页已保存，第12页停到 p011-s04/n057

- 重新执行 `ios/build_app.sh` 成功；最终候选App可执行 **`c6b6f2745ad1643090b6ab4eab82961cb502d1673ff468cc7f77ed54359866d0`**；全新隔离克隆 `D053-FinalEntry-R161`（UDID `C8290925-E5F1-4BF7-B72C-912F1307053B`）安装二进制同值、夹具只有原15页PDF（`36f29a89…70b1`）；宿主捕获监听18958/18956，[身份](artifacts/after-slice64/simulator-identities-r161.json)、[构建日志](artifacts/after-slice64/logs/build_app.log)、[host identity](artifacts/after-slice64/host-identity.json)同源 `7aab…3f22`。
- 真实界面逐页导入、识别、校对、保存：**第1–11页全部进入校对并保存成功**。确认数依次为 `0/5/2/0/0/1/0/0/12/7/2`；[完整UI日志](artifacts/after-slice64/logs/xcodebuild-r161-whole-book.log)记 `D053R147 READY page=11 ... issues=2`、`ACK initial=2 taps=2 remaining=0`、`SAVED page=11 ... elapsed=0.378`，且落盘第11份XML。`tap→校对` 依次 **24.698 / 24.777 / 29.359 / 28.257 / 25.865 / 24.988 / 24.319 / 24.564 / 30.074 / 25.787 / 25.785 秒**（检测器→校对19.695–25.447秒），全部仍远未达 G-B≤10秒，未宣称速度达标。
- R161 模拟器 `Documents/Library` 落盘 **11份** `rqp-36f29a89b7d1cbfb-0..10.musicxml`，全部XML可解析，见[saved-musicxml-r161.json](artifacts/after-slice64/saved-musicxml-r161.json)。第11页已实际保存，故原先第11页阻断已消除并继续前进到第12页（原为第10页后阻断）。
- 随后第12页5系统全部返回后，App原文报 **`新识别事件 p011-s04/n057 缺少可解析 onset，拒绝合成占位谱`**；XCUITest **728.95秒、exit65**，第12页`READY`/保存均未发生，整本未生成，[完整UI日志](artifacts/after-slice64/logs/xcodebuild-r161-whole-book.log)。真实宿主捕获 `p011-s04` 为 **57事件/4小节[3,18,18,18]、type/duration/onset空1/1/5、voice unassigned 1、uncertainties 11、结果SHA `71633501…fd9e`**，为既有D-053残余，**新增独立缺陷0**。捕获代理实际完成前12页50个状态200响应（最后页返回后App拒绝），源码握手/host结果均绑定 `7aab…3f22`；[捕获目录](artifacts/after-slice64/app-request-capture-r161/)。

### 69.3 独立审计与收口

- 独立审计不导入生产者/App/测试/评分器，重读真实App裁图、fresh raw 55行/27候选/归一化PNG、三枚高位raw rest与三形态幽灵框IoU/像素矩形填充、两份盲注/真值/手工27/27、old/new/host结果、15页逐字节回归、schema/JUnit/Python、R161实际日志/11份XML：**52/52通过**，`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`、新独立缺陷0。见[审计脚本](audit_d053_slice64_p010s03_low_rests.py)、[审计报告](artifacts/after-slice64/audit-r161-p010s03-low-rests.json)、[验证汇总](artifacts/after-slice64/validation-summary.json)。
- 累计仍关闭 **23 / 公开队列 50 / 归档 33**，D-053唯一running，不开始#06；G-A严格>99%与G-B单页≤10.0秒无同一最终包整本实测、未达标。

**下一轮只继续 D-053**：处理真实第12页 `p011-s04/n057` 等57事件/4小节、缺 `onset` 及缺 `type/duration`，从最终App实际裁图/raw/像素/声部时钟取据；不降门、不造字段、不删事件，修后同最终App重跑真实15页入口并保证第1–11页保存不退步。

## 70. 第六十五段：真实第12页印刷九连音恢复、精确时值导出与最终 App 保存第1–12页（2026-12-23，D-053仍running、未验收）

**计划出处**：精修 #05 D-053，第六十五段；只处理上一段真实最终 App 第12页 `p011-s04/n057` 缺 `onset` 及 `type/duration`，57事件/4小节[3,18,18,18]。**完成项**：从真实 App R162 捕获的第12页第4系统归一化裁图（2380×254，SHA `faf006ba…99c50`）重取 fresh raw-adaptive：99行raw（53 `note_32nd`、3 `note_half`、7 `beam`、6 `tupletNum`、1低置信`tuplet_3`），189个形态候选；前3个同时发声音组成 m1 的 A6/E6/C6 二分和弦，m2–m4各18个音、三组三连梁、每组9个音头与一个印刷数字“9”。两名独立盲读员只读中性3×/原灰图，冻结 **57事件=3个同时二分音头+54个九连音成员** 的可见七字段真值，逐字段 **57/57、399/399、缺0多0**（只限这七字段，不裁定音高、印刷拍号、tie/slur意义或整本准确率）。

### 70.1 根因与最小实现

- **印刷九连音语义**：旧 raw 将54个成员各自报成普通 `note_32nd`/八分时值、并把最后八组中的 `n053`（C6，真实 `hi/highres_only`，无 raw note 行）留在缺 `type/duration/onset`，其余上层成员虽被列成 `32nd`，但整行缺少三连音语义和后续 onset 时钟。`[semantic_producer.py](../../../../tools/local-pitch-detector/semantic_producer.py)` 新增：
  - `_printed_nine_tuplet_label_evidence`：按真实墨迹独立确认印刷数字“9”的窄形态（上部闭环空腔+下部钩形等），拒绝把普通 `tupletNum`、印刷“3”或任意数字当成9；本页六个数字逐像素通过，归档历史真实 `tupletNum` 行扫描无误报。
  - `_reconcile_printed_nine_tuplet_measures`：仅当整个小节能由**互不重叠的完整九音梁组**解释；每组恰一个高置信印刷9、恰九个已接受音头，至少8个有同声部、同无附点标准短时值（16th/32nd/64th之一）raw行，至多1个高级形态缺行成员可继承节奏；同一小节所有组的原写时值/声部必须一致。仅用同一 crop 内**完全定时且不受影响的小节**给出独立小节时钟（本页 T=2四分），解出每组 N=8、写成32分、实值 1/9 四分（9:8）。证据不全/多组不一致/另有第三类音或休止时整小节 fail-closed，不猜时值、不删音、不补造音高。`n053` 保留真实 `sem-missing-001` 原行缺失 uncertainty并更新原因；未改 raw/权重/检测阈值/置信度/契约/真值。
  - 源码身份 `7aaba177…3f22` → **`236a0d7d2b3f21ccd65a5339c16776abf271e9616860a4f7a2d626159ea5809e`**；[lock](../../../../tools/local-pitch-detector/lock.json)、[LocalRecognitionHost.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt)、[host identity](artifacts/after-slice65/host-identity-r164.json)同值；权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。
- **App 精确 ticks，禁止量化失真**：旧适配器固定480 TPQ，`1/9` 无法整除。`[NewRecognitionAdapter.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/NewRecognitionAdapter.kt)` 改为取至少480、是480倍数并整除所有事件时值/onset分母的最小 `divisions`，本页真实输出选 **1440 TPQ**；超出冻结 Score 契约上限3840或不能精确表示时直接拒绝，不四舍五入。既有480 TPQ输入保持原值。`[MusicXmlExporter.kt](../../../../core/musicxml/src/commonMain/kotlin/com/guitarscore/core/musicxml/MusicXmlExporter.kt)` 在历史候选之后追加 `9:8`，使保存的1440 TPQ九连音写回 `<type>32nd</type>` 与 `<time-modification>9/8</time-modification>`，不回退成无类型音符；新增精确TPQ/九连音导出与超限拒绝单测。旧480 TPQ中间包 R162 正确拒绝了不可表示的第12页（`n004`缺可解析时值），说明不能以量化近似交付；R163 起始工具调用被中断，只保留为历史，不作为最终验收结果。

### 70.2 真实输出、独立真值与回归

- 真实 App 裁图/同 manifest 的 CLI `local-detect`：5/5系统 exit0/stderr空/身份与结果SHA绑定；`p011-s04` [新结果](artifacts/after-slice65/results-p011-new/p011-s04.json)（SHA **`40582141…fa9f20`**）为 **57事件 / 4小节[3,18,18,18] / 54个9:8成员**；`type/duration/onset/voice unassigned` 空值 **1/1/5/1→0/0/0/0**。`n053`恢复为 m4内按空间顺序的 `C6/32nd/1/9/onset=13/9/voice1/9:8`；m2–m4各按i/9顺序连续，54成员各`duration=1/9`、`tuplet={actual:9,normal:8}`；前三音仍同时 onset0的half。顶层由4/4 fallback转为**派生2/4（非印刷拍号）**，保留 `sem-time-derived-001`、key fallback和六条曲线未决，uncertainties仍9，不把未决冒充已解。
- 两个独立盲读员只读中性3×/原灰图，不看识别器输出：[A](blind-rhythm-p011-s04-a.json)、[B](blind-rhythm-p011-s04-b.json) 一致冻结[全行节奏/声部真值](truth-p011-s04-rhythm-voice.json)（SHA **`6bafa097…a1304`**，57事件，按小节3/18/18/18）；明确印刷数字6个“9”、normal=8是惯例推断而非印出，开场3音的入弧含义不裁定。最终评分器对独立CLI与真实宿主分别评：[standalone](artifacts/after-slice65/field-score-p011s04-standalone.json)、[host-r164](artifacts/after-slice65/field-score-p011s04-host-r162.json) 均 **57/57七字段精确、缺0多0**；旧结果仅 **3/57**全字段精确、matched 241/399。评分器单测3/3。
- 真实宿主 R164 捕获的 `p011-s04` [原响应](artifacts/after-slice65/app-request-capture-r164/049-p011-s04.response.raw.json) 解出[宿主结果](artifacts/after-slice65/results-p011-s04-host-r164/p011-s04.json)（SHA **`10dd2e04…a18c56`**），与独立CLI事件逐项相同，仅继承语境不同；57/[3,18,18,18]/54个9:8/空字段0，严格 LineResult 1.1 schema 2/2（全63/63）。
- 回归：Python 5条命令共 **115/115 OK**（85+6+10+6+8；新增印刷9形态与正反例、九连音完整/缺梁/缺字/冲突声部/额外成员等 fail-closed）、四套 JVM **1437/1437、0失败/0错误**（核心识别380、MusicXML 104、App 924、CLI 29，含新九连音导出、1440 TPQ测试）；见 [JUnit](artifacts/after-slice65/junit-summary.json)、[Python](artifacts/after-slice65/logs/python-unittest.log)、[Gradle](artifacts/after-slice65/logs/gradle-regression-final.log)、[验证汇总](artifacts/after-slice65/validation-summary.json)。归档15页真实输入重跑 **63/63系统exit0/stderr空/身份与结果SHA绑定/schema63/63/3214事件，逐字节与上一段相同**（归档裁图没有本页真实App的印刷9组，变化只在最终App实际裁图路径），见[all63回归](artifacts/after-slice65/all63-regression.json)。
- 独立审计不导入生产者/App/测试/评分器，重读真实App裁图/raw/像素/印刷9形态/盲读真值/旧新评分/导出测试/R164 UI日志与12份落盘XML：[审计报告](artifacts/after-slice65/audit-r164-p011s04-printed-nine.json) **32/32通过**，`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`，新独立缺陷0。

### 70.3 重建最终 App 真跑：第1–12页已保存，第13页停到既有 p012-s01/n036

- 重新执行 `ios/build_app.sh` 成功（含动态TPQ与9:8导出）；最终候选App可执行 **`fe9bf3d47e90903ea82a8859035816c15470b3691c73aaa184d5905efcdef4a1`**；全新隔离克隆 `D053-FinalEntry-R164`（UDID `3D78C782-2EB6-439C-A829-6A8096AB5C47`）安装二进制同值，夹具只有原15页PDF（`36f29a89…70b1`）；宿主/捕获代理监听18958/18956，[身份](artifacts/after-slice65/simulator-identities-r164.json)、[构建日志](artifacts/after-slice65/logs/build_app-after-exporter.log)、[宿主身份](artifacts/after-slice65/host-identity-r164.json)同源 `236a…5809e`。
- 真实界面逐页导入、识别、校对、保存：**第1–12页全部进入校对并保存成功**。待确认数依次 `0/5/2/0/0/1/0/0/12/7/2/3`，第12页日志原文为 `D053R147 READY page=12 ... issues=3`、`ACK initial=3 taps=3 remaining=0`、`SAVED page=12 ... elapsed=0.390`；[第12页已保存截图](artifacts/after-slice65/screens-r164-selected/r164-page12-04-saved.png)可见“第12 / 15 页”和“本页已保存”。`tap→校对` 依次 **27.551 / 25.526 / 28.386 / 29.600 / 26.586 / 27.572 / 26.373 / 25.690 / 27.597 / 26.446 / 30.624 / 28.923秒**（检测器→校对20.915–26.030秒），保存反馈0.375–0.447秒；**仍远未达 G-B≤10秒，不宣布达标**。
- R164 模拟器 `Documents/Library` 落盘 **12份** `rqp-36f29a89b7d1cbfb-0..11.musicxml`，全部XML可解析，见[saved-musicxml-r164.json](artifacts/after-slice65/saved-musicxml-r164.json)；无整本。第12页已实际保存，之前 `p011-s04/n004/n057` 阻断消除。
- 第13页4系统均返回后，App原文报 **`新识别事件 p012-s01/n036 缺少可解析 onset，拒绝合成占位谱`**；XCUITest **802.885秒、exit65**，第13页未校对/未保存/整本未生成，[完整UI日志](artifacts/after-slice65/logs/xcodebuild-r164-whole-book.log)。实际宿主捕获 `p012-s01` 为 **41事件/4小节[9,1,6,25]、type/duration/onset空8/8/23、voice未定/unassigned8、uncertainties15**，另`p012-s02/s03/s04`各102事件且均仍有缺字段（原始响应在[捕获目录](artifacts/after-slice65/app-request-capture-r164/)）；属既有 D-053 残余，**新登记独立缺陷0**。捕获代理共完成54个状态200响应，身份/结果SHA均绑定 `236a…5809e`。
- 累计仍关闭 **23 / 公开队列50 / 归档33**，D-053唯一running，不开始#06；G-A严格>99%与G-B单页≤10.0秒仍无同一最终包整本实测、未达标。

**下一轮只继续 D-053**：处理真实第13页 `p012-s01/n036` 缺 onset 及8/8/23缺字段、8个声部未定的高密短音群（随后同页 `p012-s02..s04` 各102事件也有未决），从最终App实际裁图/raw/像素/声部时钟取据；不降门、不造字段、不删事件，修后同最终App重跑真实15页入口并保证第1–12页保存不退步。

### 71. D-053 第六十六段：p012-s01 三枚小音符是零时值装饰音、三枚裸3主音为3:2，m4八组32分三连音补全；真实 App R165 保存第1–13页

- **真实输入与旧结果**：只继续 D-053。第13页第1系统 `p012-s01` 的最终 App R164 归一化裁图 **2380×317**（SHA `5d646e9d…f68ba`，等同盲读中性原灰图）；fresh `raw-adaptive` **114行**（13 `note_eighth`、11 `note_32nd`、5 `note_64th`、2 `note_half`、6 `flag`、18 `beam`、13 `tupletNum`、12 `tuplet_3`、1 `accid_sharp`，无 rest 行）。旧 R164 真实宿主响应为41事件/[9,1,6,25]、`type/duration/onset` 空 **8/8/23**、voice 未定8、`grace` 0、uncertainties 15；旧结果对独立真值仅 **8/41** 事件八字段全对、215/328字段。
- **小音符与裸3的独立仲裁**：三名仅看中性图的初读员 A/B/C 不一致：A/B 把带下干的小字形读成休止或漏掉铅印变音号，C 把复合休止字形拆成多个休止并未把主音纳入裸3；这些错误是目读错误而非可保留的“多个真值”。另一名独立目检仲裁 `arbiter-p012-s01` 对放大中性像素给出可核查的字形判定：三连音后紧贴首个C5小音符左侧的是致密变音类符号，不是休止；随后三组是[小实心斜椭圆符头、符干自左缘下伸、底端单条上翘旗尾]的**八分小装饰音（grace，不占拍）**，不是带顶圆点的八分休止；它们后面三个正常D5带旗八分才是主音，各自上方有裸印3。裸3与括线3同字体同字高，按与括线3同形的3:2连音标记读，m1主声部为1拍首组三连音+1拍三枚主音=2拍，三枚 grace 时长0。裸3缺横括线属非规范写法，保留 `sem-bare-three-grace-triplet-interpretation-001` 中置信推断，不伪称印出拍号或括号。初读三份与仲裁均保留原名/哈希；[仲裁文件](arbiter-p012-s01.json) `a7f63a58…35ac`，[冻结真值](truth-p012-s01-rhythm-voice.json) `28426ca4…0ec8`：**41事件=38个计时音符+3个零时值 grace，0休止**，小节[9,1,6,25]；[真值构建器](build_d053_p012s01_rhythm_voice_truth.py)只归一 type 别名和 tuplet 编码，不导入识别器。
- **窄门实现**：[`semantic_producer.py`](../../../../tools/local-pitch-detector/semantic_producer.py) 的 `_reconcile_bare_three_grace_eighth_triplets` 只在整小节9个具体事件、开头恰一条高置信单梁覆盖3枚上干八分且梁内有恰一高置信印刷3、三枚小音符盒宽/高小于各自后随主音且各有独立下/上单旗、首小音符左侧恰有变音类 raw 行、三个主音各自上方独立纯墨组件被实测为同大小同重量的印刷3、无附点/关系冲突时投影。它把开头3枚设 `eighth/1/3/tuplet3:2`，三枚小音符设 `eighth/0/grace=true/tuplet=null`，三枚主音设 `eighth/1/3/tuplet3:2`，不造音高、不改raw/权重/阈值/契约/拍号。m4原有带三杠梁/印刷3/下声部时钟的重复单音窄门将24枚上声部短音归为 `32nd/1/12/3:2`，并让原10个缺raw成员按空间列补回；同时下声部仍仅一枚 `A3/half/2/voice2/onset0`。新增 Python 正例与缺梁/多标签/不再较小/缺旗/缺墨/低置信变音六个 fail-closed 子例。源码身份 `236a0d7d…5809e` → **`e5e1a38a23fec3957b4b3f5b5fa837f6f32b76bc97116df3d6cbec1c85296f87`**；锁、实际 worker、`LocalRecognitionHost` 常量、R165宿主同源；权重 `0d62838e…22cd` / params `20a813f4…9b55` 不变。
- **结果与独立的可复现边界**：按真实 App 前序继承态（R164 `p011-s05` 实际响应解析出的2/4、G谱号、零升降号）驱动普通 `DetectorWorker.recognize`，[复现器](reproduce_d053_slice66_p012_worker.py)输出 [p012-s01新结果](artifacts/after-slice66/results-p012-new/p012-s01.json) SHA **`6700217ed631a2979d5e9c29c2a9b06e2893cd6184bed73eec2109eb17503545`**：**41事件/[9,1,6,25]、type/duration/onset/voice 未定空均0、grace=3、休止0、3:2成员36、uncertainties 15**。m1为 n001–n003 `F5/E5/D5 eighth,1/3,onset 0/1/3/2/3`，n004/n006/n008 `C5 eighth,0,grace,onset 1,4/3,5/3` 并对齐 n005/n007/n009 三个 `D5 eighth,1/3,3:2`；n009 tie start→m2 n010 half tie stop；m3 n011–n016 全 `1/3,3:2`；m4 voice1 24枚按 i/12 连续、voice2 n018 half。顶层2/4是**继承**（四条小节均带 inherited warning、保留 `sem-time-inherited-001`），非印刷/派生。独立[八字段含grace评分器](score_d053_p012s01_rhythm_voice_truth.py)旧→新：**8/41→41/41全字段、215/328→328/328、缺0多0**，新结果实捕与复现逐字段相同。诚实保留的限制：对同一真实裁图启动无任何前序上下文的独立 `local-detect` 会以4/4 fallback，m1/m4已修但m3仍缺（**35/41全字段、307/328**，见 [standalone评分](artifacts/after-slice66/scores/p012-after-standalone.json)），因此本轮不声称独立单页CLI已全过；真实 App 的生产路径有前序继承并实际通过，不用改期望/强塞拍号绕过。
- **回归与独立审计**：Python 五命令 **116/116 OK**（86+6+10+6+8，新增上述1方法含6个负例）、新p012评分器 **4/4**、四套JVM **1437/1437、0失败/0错误**（识别380、MusicXML104、App924、CLI29）；[Python日志](artifacts/after-slice66/logs/python-unittest.log)、[评分器日志](artifacts/after-slice66/logs/scorer-unittest.log)、[JUnit汇总](artifacts/after-slice66/junit-summary.json)、[验证汇总](artifacts/after-slice66/validation-summary.json)。独立[审计脚本](audit_d053_slice66_p012s01_grace_triplets.py)不导入生产者/worker/评分器/测试，重读身份锁与实际worker、重建包二进制、真实裁图/raw、旧真宿主响应、新复现结果、仲裁/三盲读与真值、两套评分、Python/JVM日志、R165捕获/UI/13份落盘XML：[审计结果](artifacts/after-slice66/audit-r165-p012s01-grace-triplets.json) **34/34通过**，`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`。
- **重建最终 App 真跑**：`ios/build_app.sh` 成功，候选可执行 **`cd09551e5ae82b87a36eb5f1ce03d90c6c59bf8210bae67c4de91ccd26adaae4`**；全新隔离 `D053-FinalEntry-R165`（UDID `18AFE5D0-84C5-4157-92C1-B49FEFA4159E`）安装二进制同值，只有原15页PDF（SHA `36f29a89…70b1`）；[身份](artifacts/after-slice66/simulator-identities-r165.json)、[构建日志](artifacts/after-slice66/logs/build_app.log)、[宿主身份](artifacts/after-slice66/host-identity-r165.json)新身份。实际界面逐页识别→校对→保存成功 **第1–13页**（确认数 `0/5/2/0/0/1/0/0/12/7/2/3/0`）；**第13页这次进入校对、0处待确认、保存成功0.634秒，原 p012-s01/n036 阻断消除**。`tap→校对` **22.936–28.408秒**（检测器→校对18.315–23.792秒），保存反馈0.378–0.634秒；**仍远未达 G-B≤10.0秒**。真实捕获代理59个状态200响应全绑定 `e5e1…6f87`；[p012-s01实捕](artifacts/after-slice66/app-request-capture-r165/051-p012-s01.response.raw.json) `6700217e…03545` 与复现相等，p012-s02..s04实际均102事件、`null_rhythm=[]`，此前缺onset的10等多字段已消除。
- **模拟器落盘与下一阻断**：R165 `Documents/Library` 落盘 **13份**可解析XML（`rqp-36f29a89b7d1cbfb-0..12.musicxml`），见[saved-musicxml-r165.json](artifacts/after-slice66/saved-musicxml-r165.json)；第13页XML 117709字节/347 note元素、**3个 `<grace>`、324个 `<time-modification>`**、SHA `1aa90158…3dcc`。第14页 `p013-s01`（捕获事件97，仍有缺onset）使 App 原文报 **`新识别事件 p013-s01/n008 缺少可解析 onset，拒绝合成占位谱`**，XCUITest **830.593秒、exit65**，第14页未保存、整本未生成；[完整UI日志](artifacts/after-slice66/logs/xcodebuild-r165-whole-book.log)。这是既有 D-053 下一残余，新登记独立缺陷0。累计仍关闭 **23/公开队列50/归档33**，D-053唯一running，不开始#06；G-A严格>99%与G-B单页≤10.0秒均未同包达标。

**下一轮只继续 D-053**：处理真实第14页 `p013-s01/n008` 缺 onset 及其余缺字段/声部（同页 `p013-s02` 也有类型/时值缺失），从 R165 实际捕获裁图/raw/像素/声部时钟取据；不降门、不造字段、不删事件，修后同一最终 App 新包重跑真实15页入口，保证第1–13页保存及已修复系统不退步。
**第六十六段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053（审计后公开修复队列一次只修一条）；完成项=真实 p012-s01 的零时值 grace/裸3主音三分与 m4 32分三连音补全、独立仲裁真值、独立评分/审计、Python与JVM回归、重建App R165真实保存第1–13页；新登记独立问题=0（第14页 p013-s01/n008 缺 onset 属既有 D-053 残余）；下一轮=只继续 D-053 的 R165 第14页 p013-s01/n008，仍不开始下一条、不宣称 D-053/G-A/G-B 通过。
## 72. 第六十七段：真实第14页 p013-s01 顶部裁切三连音与低位二分休止补全；R166仍保存第1–13页，停到同页 p013-s02/n024（2026-12-23，D-053仍running、未验收）

- **真实输入、旧结果与范围**：只继续 D-053。真实 R165 第14页第1系统 `p013-s01` 中性归一化图 **2380×314**、SHA `ff20b6c9…3c6d`；fresh `raw-adaptive` **177行**（84 `note_32nd`、2 `note_64th`、1 `note_half`、1 `rest_half`、16 `tupletNum`、10 `tuplet_3`、24 `beam`、3 `barLine_single` 等）。R165 真实响应旧为 **97事件/[49,48]**，`type/duration/onset` 空 **10/10/84**、voice 未定10、`grace`0、休止0、uncertainties16；独立评分旧结果仅 **1/98** 事件八字段全对、**471/784** 字段（少1事件）。本段只修节奏、声部与其必需休止；不改音高、检测器 raw、权重、阈值、契约、拍号或期望，不把单系统得分称为整页/整本准确率。
- **两名独立盲读冻结真值**：A、B 两名仅看指定中性灰度图与独立放大切片的读者逐事件登记，均读出每小节 **24个双音列、8组三连梁三连音**；m2 还有低位二分休止。两份标注文件哈希分别为 `8330c328…f6566`、`9f83b893…ec5c`，分歧0；[冻结真值](truth-p013-s01-rhythm-voice.json) canonical SHA **`375560d429cf4307b417f699ca598142c22a30d6bf821ec1c70d79a64e6a9a2e`**：**98事件=97音符+1休止、[49,49]、96个上声部32分三连音成员、2个下声部half（一枚A3音、一枚休止）**，声部1/2各收于2个四分音符；`grace=0`。真值明确 `human_signature_claimed=false`、`printed_meter_visible=false`、`printed_meter_adjudicated=false`，不是人工签名、不冒称本裁图印出拍号；有效2/4来自真实 App 前序继承态。
- **最小窄门**：[`semantic_producer.py`](../../../../tools/local-pitch-detector/semantic_producer.py) 在既有整小节和弦三连音门内，仅为顶部被裁的 `tupletNum` 低置信候选增加 `_top_clipped_tuplet_num_has_ink`：须 `0<conf<0.5`、框贴顶且原始框在真实归一化灰度可见区至少8个暗像素；仍要求整小节三杠梁、印刷3几何归属、全部列与独立下声部时钟互证，空白/非贴顶/部分高置信/边界缺失均不通过。另增 `_solid_low_half_rest_below_frame`：只有高置信 raw `rest_half`、下声部高置信、尺寸比例合规、位于小节框下缘0–8px且真实灰度内为≥80%实心宽条、逐行覆盖≥75%时，才投影低位二分休止，不改变其他休止的框交叠门。新增合成正例及空白/部分可见/边界/非实心等 fail-closed 子例；Python **117/117 OK**（87+10+6+6+8）、p013八字段评分器 **4/4**、四套 JVM **1438/1438、0失败/0错误**（识别380、MusicXML104、App925、CLI29）；[JUnit汇总](artifacts/after-slice67/junit-summary.json)。
- **真实生产上下文结果与评分**：源码身份 `e5e1a38a…6f87` → **`4d86c216484b1de14bf997dfe9feb9c7f56294e34be8028e6d2e96828a824a21`**，锁、实际 worker、`LocalRecognitionHost`、R166宿主同源；权重 `0d62838e…22cd` 与 params `20a813f4…9b55` 未变。按真实前序继承态驱动普通 `DetectorWorker.recognize` 的 [复现器](reproduce_d053_slice67_p013_worker.py) 输出 [p013-s01新结果](artifacts/after-slice67/results-p013-new/p013-s01.json)，SHA **`dda3b669d8a8f08937866fad38f9e1d05f350e34efc338175641b7742eb1d77b`**：**98事件/[49,49]、type/duration/onset未定均0、voice未定0、96枚 `32nd/1/12/voice1/3:2`、2枚 `half/2/voice2`（1音A3、1休止）、uncertainties15**；[八字段评分](artifacts/after-slice67/scores/p013-after.json) 由旧真实宿主 **1/98、471/784** 到 **98/98、784/784**，缺0多0、两小节各49/49全对。边界：同一裁图不带前序的 fresh 独立 `local-detect` 仍因无继承拍号只给受限的96事件，未被拿来冒充真实 App 生产路径；本轮不声称独立单页CLI全对或整本准确率。
- **重建最终 App 真跑 R166**：`ios/build_app.sh` 成功，候选及全新隔离克隆 `D053-FinalEntry-R166` 实际安装二进制同为 **`1221f5fabbb29718118869c635f4cc5e875b621c2aa0387e9326afe4b6c52372`**（UDID `799DBF15-17FF-46CE-AA50-9081ACDFA0C5`），见[身份](artifacts/after-slice67/simulator-identities-r166.json)、[构建日志](artifacts/after-slice67/logs/build_app.log)。实际界面逐页识别、处理待确认、校对保存成功 **第1–13页**（各页确认数 `0/5/2/0/0/1/0/0/12/7/2/3/0`），落盘13份可解析XML、无整本；第13页仍117709字节/347 note/3 grace/324 time-modification，XML SHA `1aa90158…3dcc`，见[落盘清单](artifacts/after-slice67/saved-musicxml-r166.json)。`tap→校对` **23.701–31.119秒**（检测器→校对19.058–26.503秒），保存反馈0.377–0.630秒；仍远未达 G-B≤10.0秒。
- **p013-s01实测通过、下一阻断仍在同页**：真实捕获代理59个状态200响应全部绑定源码 `4d86…4a21`；[R166实际p013-s01响应](artifacts/after-slice67/app-request-capture-r166/055-p013-s01.response.raw.json) 与复现逐字段相等、`line_result_sha256=dda3b669…1d77b`，原R165的 `p013-s01/n008` 缺onset阻断消除。但第14页第2系统 [p013-s02实际响应](artifacts/after-slice67/app-request-capture-r166/056-p013-s02.response.raw.json) 仍为 **81事件/[25,28,28]、type/duration/onset空11/11/75、voice未定0、uncertainties17**；App原文报 **`新识别事件 p013-s02/n024 缺少可解析时值，拒绝合成占位谱`**，XCUITest **850.070秒、exit65**，第14页未进入校对/未保存、整本未生成；[完整UI日志](artifacts/after-slice67/logs/xcodebuild-r166-whole-book.log)。同一页 `p013-s03/s04/s05` 各自无空字段（82/71/68事件）但第14页因 s02 不完整整体未保存。这是既有 D-053 残余，新登记独立缺陷0。
- **独立复算审计与验收边界**：[审计脚本](audit_d053_slice67_p013s01.py) 不导入生产者/worker/评分器，重读锁与实际worker身份、两盲读哈希、真值、新旧结果、两阶段评分、日志、真实响应、重建二进制、UI与落盘XML，[审计结果](artifacts/after-slice67/audit-r166-p013s01.json) **26/26通过**，`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`；[验证汇总](artifacts/after-slice67/validation-summary.json)。累计仍关闭 **23 / 公开队列50 / 归档33**，D-053唯一running，不开始#06；G-A严格>99%与G-B单页≤10.0秒仍未同包达标。

**下一轮只继续 D-053**：处理 R166 第14页 `p013-s02/n024` 及同系统11个缺类型/时值、75个缺onset的重复高音A5三连音列和低声部时钟，从真实捕获裁图/raw/像素/声部上下文取据；不降门、不造字段、不删事件，修后同一最终App重跑真实15页入口并保持第1–13页保存及p013-s01不退步。
**第六十七段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053（审计后公开修复队列一次只修一条）；完成项=真实 p013-s01 两名独立盲读冻结、顶部裁切三连音/低位二分休止窄门、独立评分/复算审计、Python与JVM回归、重建App R166实跑；新登记独立问题=0（p013-s02/n024等仍属既有D-053残余）；下一轮=只继续 D-053 的 p013-s02，仍不开始下一条、不宣称 D-053/G-A/G-B 通过。
## 73. 第六十八段：真实第14页 p013-s02 重复单音三连音与显式短倚音补全；R167到达第15页但整本合并被新登记 D-109 的 TPQ 不一致阻断（2026-12-23，D-053仍running、未验收）

- **真实输入、旧结果与范围**：只继续 D-053。真实 R165 第14页第2系统 `p013-s02` 的中性归一化图 **2380×268**，SHA `7f2006d13dca98eee997bce739ee5bd70c04f223044847ffaff75ae54d10f555`；fresh `raw-adaptive` **174行**，SHA `a7c86e6684c8b8666b7b03bc0a6beba82527ec057b78c2a1dba42499b53653e3`。R166 真实宿主旧结果为 **81事件/[25,28,28]**、`type/duration/onset`空 **11/11/75**、voice未定11、grace1、uncertainties17；对独立冻结真值仅 **3/81** 事件八字段全对、**405/648** 字段。本段只修节奏、声部、休止/倚音和其必需时值，不改音高、检测器raw、权重、阈值、契约或期望，不把单系统得分称为整页/整本准确率。
- **两名独立盲读冻结**：A、B 两名仅看指定中性灰度图与独立放大切片的读者逐事件登记，均读每小节 **24列上声部、8组三连梁单音三连音（每小节24个成员）**，没有休止，读出一枚显式短倚音；两份标注哈希分别为 `c4965370…439`、`6d8b095c…31a`，分歧0；[冻结真值](truth-p013-s02-rhythm-voice.json) SHA **`7f8febc7f81ba6d774c55358b14a1baf91792cbbe9448bb5d0adea6d4c615d5a`**：**81事件=81音符/[25,28,28]/0休止/1个零时值grace**，72个上声部 `32nd/1/12/3:2/voice1`；下声部9事件为m1一个half，m2四个eighth，m3三个eighth（其中一个 `grace=acc/eighth/duration0/onset1/2`）加一个quarter。真值明确 `human_signature_claimed=false`、`printed_meter_visible=false`、`printed_meter_adjudicated=false`，只裁定可见七字段，不裁定音高或本图未印出的拍号。
- **最小窄门**：[`semantic_producer.py`](../../../../tools/local-pitch-detector/semantic_producer.py) 新增 `_reconcile_repeated_single_note_triplet_groups`：仅在整小节24个上声部列均为raw-backed兄弟或带透明 `sem-missing-*` 的 `hi/highres_only` 候选、下声部为不同具体声部的raw-backed事件且非grace总时值合2、八个像素验证三杠梁一束恰覆3个连续不重叠列且全覆盖24列时，绑定三连音；印刷标签接受整小节八个高置信 `tupletNum` 一一归属，或一个低置信顶裁 `tupletNum` 真实墨迹种子加每束顶边重复3的独立墨迹实测，缺一/空白/非贴顶不猜。另一窄门 `_explicit_grace_has_one_attached_flag` 只对显式 `grace=acc`、无beam横交、恰一高置信相接 `flag`、flag/note头高比在既有孤立单flag带内的那一音投影 `eighth/duration0`，普通音符不触碰。新增正例及空白标签/无低置信种子/缺一梁/下声部时钟只合1等 fail-closed 子例，以及显式短倚音的一正六反例。源码身份 `4d86c216…4a21` → **`c517f98d2e84e4bf724b83353dcb435a852eec8aa1ff833392a28b9b28501111`**，锁、实际worker、R167宿主及代理同值；权重 `0d62838e…22cd` / params `20a813f4…9b55` 未变。
- **真实生产上下文结果与评分**：同真实前序上下文的生产复现输出 [p013-s02新结果](artifacts/after-slice68/results-p013-new/p013-s02.json) SHA **`b21ce1bf3160a23a2ffba2aa58a9d88cb1ad827de080244d0a3e3eb95bf1ce14`**：81事件/[25,28,28]、type/duration/onset空均0、voice未定0、grace1、0休止、**72个上声部32分三连音成员**、uncertainties17→16；下声部保持具体时段与零时值grace，未补造音高或删事件。独立八字段评分器 [旧](artifacts/after-slice68/scores/p013s02-before-host-r166.json) → [新](artifacts/after-slice68/scores/p013s02-after-r167-repro.json)：**3/81、405/648 → 81/81、648/648**，缺0多0，逐小节25/28/28全对；其余同页4个复现系统输出逐字节不变。Python **119/119**、评分器 **8/8**（新增该s02评分测试）、四套JVM **1438/1438、0失败/0错误**；[独立审计27/27](artifacts/after-slice68/audit-r167-p013s02.json)、`acceptance_claimed=false`、`D053_closed=false`、`GA_G_B_claimed=false`，见[验证汇总](artifacts/after-slice68/validation-summary.json)。
- **重建最终 App 真跑 R167**：`ios/build_app.sh` 成功，候选与全新隔离克隆 `D053-FinalEntry-R167` 安装二进制同为 **`c8e07775b5c7820ad10bdaa2e8e03f5e78c81772fbca99960768b5332db5c6dc`**（UDID `CB3B01C3-CF4C-44B9-963F-F746EA264394`），见[身份](artifacts/after-slice68/simulator-identities-r167.json)、[构建日志](artifacts/after-slice68/logs/build_app.log)。真实界面逐页导入、识别、校对、处理待确认：**第1–15页全部到达校对页**，待确认数依次 `0/5/2/0/0/1/0/0/12/7/2/3/0/6/3`；**前1–14页保存成功**，第14页保存反馈0.654秒，R166的 `p013-s02/n024` 缺时值阻断消除。`tap→校对` **22.504–26.581秒**（检测器→校对17.893–22.017秒），保存反馈0.372–0.654秒；**仍远未达 G-B≤10.0秒**。实际响应见[捕获目录](artifacts/after-slice68/app-request-capture-r167/)。
- **p013-s02真实响应一致；第15页整本保存失败暴露新 D-109**：捕获代理63个200响应全部绑定新源码 `c517…01111`，真实 [p013-s02响应](artifacts/after-slice68/app-request-capture-r167/056-p013-s02.response.raw.json) `line_result_sha256=b21ce1bf…1ce14` 与复现逐字段相等。第15页3处确认处理后点保存，实际UI原文报 **`保存失败 / 各页识别谱的 ticks_per_quarter 不一致 / 你的修改还在，请重试保存。`**（[截图](artifacts/after-slice68/logs/r167-after-save-failure.png)）；XCUITest **889.126秒、exit65**，第15页没有进入 `SAVED`、整本 `mx-book` 未生成。该页已写 `rqp-…-14.musicxml`，当前落盘 **15份XML**（[清单](artifacts/after-slice68/saved-musicxml-r167.json)）：第12页（索引11，含九连音）`divisions=1440`，其余14页均480。只读定位 `OmrBookMerger.kt:37` 要求全页 `ticks_per_quarter` 相同，而第65段为9:8精确表示引入了逐页TPQ，前几段只保存到第12页尚未触发整本合并。此为新独立产品缺陷 **D-109**（已登记未修，见[缺陷台账](../../../DEFECTS.md)）；不是本轮 p013-s02 的81事件节奏问题，不把到达第15页冒称整本保存或D-053通过。

**下一轮只继续 D-053**：先处理 R167 暴露的 D-109 整本合并 TPQ 不一致，从15份真实落盘XML/9:8精度/解码与整本测试取据，保持逐页已有保存和第1–14页内容不倒退；修后同一最终App真实重跑15页并验证整本生成、打开、重开与对应音乐语义。仍不开始#06，不宣称 D-053/G-A/G-B 通过。
**第六十八段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053；完成项=真实 p013-s02 独立两盲读、重复单音三连音与显式短倚音窄门、81/81八字段与独立审计27/27、Python119/119和JVM1438/1438、最终App R167逐页至第15页并保存第1–14页；新登记独立问题=D-109（整本合并逐页TPQ不一致，未修）；下一轮=继续 D-053 先处理 D-109，仍不开始下一条。

## 74. 第六十九段：D-109 整本混合 TPQ 精确合并修复；真实最终 App R168 保存、打开并重开完整15页整本（2026-12-23，D-053仍running、未验收）

**计划出处**：精修 #05 D-053，第六十九段；只处理上一段真实最终 App 第15页保存暴露的已登记整本阻断 D-109。**完成项**：`OmrBookMerger` 不再要求各页 `ticks_per_quarter` 相同，而是取各页 TPQ 最小公倍数、按页做精确整数倍放大后合并；重建最终 App 并在全新隔离模拟器 R168 真实跑完原 15 页，整本成功落盘、实际打开并在杀进程重开后仍可打开。**D-109 已修复并在真实最终 App 验收；D-053 仍未关闭、不开始 #06。**

### 74.1 根因与最小实现

- **真实根因**：R167 最终 App 原15页PDF逐页识别的落盘缓存是 **第12页（索引11，含印刷9:8九连音）`divisions=1440`，其余14页均480**，而旧 `OmrBookMerger.merge` 以 `require(pages.all { it.ticks_per_quarter == tpq })` 拒绝混用，保存时界面报「各页识别谱的 ticks_per_quarter 不一致」。逐页识别/保存行为未改；本轮只改整本纯数据合并边界。
- **[`OmrBookMerger.kt`](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/OmrBookMerger.kt) 修复**：新增 `commonTicksPerQuarter` 取全页TPQ的整最小公倍数；如果结果超过冻结 Score 契约上限3840，直接以白话「无法在3840上限内精确统一，拒绝量化失真」拒绝合并，绝不取整或降低九连音精度。新增 `Score.rescaleTicks(factor = targetTpq / pageTpq)`，对低TPQ页以整数倍精确放大全部 Score tick字段：小节 `start_tick/duration_ticks`、事件 `onset_tick/duration_tick`、`tempo_map.tick_in_measure`、`harmonies.tick_in_measure`；合并结果显式写 `ticks_per_quarter = tpq`。目标1440时普通480页×3，1440页×1，R167原有页缓存/逐页保存均不重置；模型、权重、阈值、契约、Python、识别结果和真值零改动。源码身份 `ac625932eccef5941fb472edf5905a06995042c70a5781d297aae743b7e62f99` → **`4217f7e7453b0901c5a2f278a84feacaf465d2dd4abeefe4303f49cd3c93613d`**（仅指本文件，不是检测器 source 身份；检测器仍 `c517f98d…01111`、权重 `0d62838e…22cd`、params `20a813f4…9b55`）。
- **测试**：[`OmrBookMergerTest.kt`](../../../../ios/app/src/commonTest/kotlin/com/guitarscore/app/OmrBookMergerTest.kt) 新增2条：480+1440两页合并为1440，普通页全tick×3、1440页不变，写盘再解析语义不变；3840+3360因LCM=26880>3840被拒绝而非取整。[`NewRecognitionRealInputTest.kt`](../../../../ios/app/src/jvmTest/kotlin/com/guitarscore/app/omr/NewRecognitionRealInputTest.kt) 新增真实回归 `realR167MixedTpqSavedPagesMergeAt1440WithoutRoundingTicks`，读取归档的R167实际15份`rqp-` XML（原字节保留在[raw-r167-cache](artifacts/after-slice69/raw-r167-cache/)）：原页TPQ逐项断言、15页小节/事件总数、每页小节起点与每个事件onset/时值/倚音精确×倍数、写作后重解析事件多重集一致，全部通过。

### 74.2 回归、独立审计与真实最终 App R168

- **回归**：四套JVM **1441/1441、0失败/0错误/0跳过**（核心识别380、MusicXML104、App928含新3条、CLI29），见[JUnit汇总](artifacts/after-slice69/junit-summary.json)、[Gradle全量日志](artifacts/after-slice69/logs/gradle-regression.log)、[聚焦日志](artifacts/after-slice69/logs/focused-tests.log)。本轮未改Python生产者、权重、全局阈值或契约；Python证据沿用上一段119/119，不声称本轮重跑。
- **重建与身份**：`ios/build_app.sh` exit0，[构建日志](artifacts/after-slice69/logs/build_app.log)；候选可执行 **`d70c949c0b528bda126b06d29d3d6ac34c523b35a5f86ee6ebf1d36691d569fb`**。全新创建（非克隆旧数据）的隔离iPad模拟器 `D053-FinalEntry-R168`（UDID `F47F2002-F386-44CE-9C5C-3266904F92E8`）安装同一二进制；唯一夹具是原15页《彝族舞曲（杨雪霏版）.pdf》，SHA-256 `36f29a89…70b1`，见[模拟器/宿主身份](artifacts/after-slice69/simulator-identities-r168.json)、[宿主身份](artifacts/after-slice69/host-identity-r168.json)。新宿主/捕获代理监听18958/18956，63个捕获响应全部HTTP200且身份为未变检测器 `c517…01111`。
- **真实15页与整本闭环**：真实最终App在R168通过原PDF导入、逐页识别→校对→处理待确认→保存：**第1–15页全部进入校对并保存成功**，每页待确认数依次 **`0/5/2/0/0/1/0/0/12/7/2/3/0/6/3`**。`tap→校对` 依次 **29.188 / 25.958 / 26.268 / 27.054 / 24.381 / 24.439 / 25.662 / 24.327 / 27.189 / 25.495 / 26.242 / 27.584 / 27.082 / 26.411 / 25.272秒**（范围24.327–29.188秒）；保存反馈0.376–1.492秒，仍远超G-B≤10秒，未宣称达标。第15页保存后真实出现「打开曲谱」，点入真实读谱显示 **`第 1 / 28 页`**；返回曲库出现生成卡 **`彝族舞曲（杨雪霏版）, 未知作曲家`**；杀进程普通重开再搜→点同一生成卡，仍进入真实读谱 **`第 1 / 28 页`**，见[XCUITest完整日志](artifacts/after-slice69/logs/xcodebuild-r168-whole-book.log)、[XCUITest结果摘要](artifacts/after-slice69/xcresult-summary-r168.json)（1 passed / 0 failed / 0 skipped，`result=Passed`，进程exit0）、[重开后实际截图](artifacts/after-slice69/r168-reopened-book.png)。截图实际可读；其中「1244个音暂时排不出指法…」仍是既有D-096范围，不冒充指法已完整，也不是本轮新缺陷。
- **实际落盘证据**：[保存页/整本摘要](artifacts/after-slice69/saved-musicxml-r168.json)与实际字节归档[generated-r168](artifacts/after-slice69/generated-r168/)。15份`rqp-36f29a89b7d1cbfb-0..14.musicxml`全部保留，独立重解析TPQ为 **`[480×11, 1440, 480×3]`**（即第12页1440、其余14页480）；生成唯一整本 **`mx-book-36f29a89b7d1cbfb.musicxml`**，**819,324 B，SHA-256 `20176483374d2974d4de6c2fa5970cdd2ce7ad2c8e5f14de76729d5c485362cd`**，`divisions=1440`，**224小节、3227个`note`元素（含48休止、31个grace）、903个`time-modification`、14个分页标记**。独立重解析的整本小节/音符/休止/grace总数逐项等于15页分项之和；与上一段相比真正的整本从0→1，整本不再因TPQ被拒。
- **独立复算审计**：[`audit_d053_slice69_d109.py`](audit_d053_slice69_d109.py)不导入生产者、App、测试或本段汇总构建器，仅标准库重读源码前后哈希/测试XML/实播日志/捕获响应/模拟器落盘与归档字节，重新解析真实XML并与旧R167页/manifest对照；[审计报告](artifacts/after-slice69/audit-r168-d109-tpq-merge.json) **25/25通过**，`D109_fixed=true`、`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_G_B_claimed=false`；[验证汇总](artifacts/after-slice69/validation-summary.json)。本轮新登记独立缺陷0；累计仍关闭23 / 公开队列50 / 归档33，D-053仍唯一running，不开始#06；G-A严格>99%与G-B≤10秒仍无同包实测、未达标。

**下一轮只继续 D-053**：整本保存/打开/重开阻断已消除；继续在D-053内处理整本识别质量与速度硬缺口（当前真实整本首次可重开，但单页tap→校对仍24.327–29.188秒，严格准确率尚无同一最终15页整本逐音真值报告），不得把整本可生成/打开说成整本准确率或速度通过，不开始#06。
**第六十九段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053（处理其暴露并登记的 D-109）；完成项=D-109混合TPQ精确合并、3条新回归、四套JVM1441/1441、独立审计25/25、真实最终App R168保存第1–15页并生成/打开/重开28显示页整本；新登记独立问题=0（截图所示指法提示属既有D-096）；下一轮=继续D-053的整本严格准确率与≤10秒硬缺口，仍不开始下一条、不宣称D-053/G-A/G-B通过。

## 75. 第七十段：R168 最终整本的独立真值基线与全15页 r218 音高/顺序评分（2026-12-23，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（当前唯一 running；[精修计划](../../REFINEMENT-PLAN.md) §1 第4步 + [公开队列](../../REFINEMENT-REGISTRY.md) §2 第5条）。**完成项**：不改产品源码、不改权重/检测阈值/契约/真值，只对 R168 最终保存的整本及其 15 份页缓存建立可复核的严格真值基线：逐层确认保存内容一致，评价全部现有冻结独立真值，并单独报告 r218 全15页固定逐音音高/顺序子集。**本轮不是 D-053 验收；G-A（全字段）与 G-B（单页≤10.0秒）均未通过。**

### 75.1 同一 R168 保存链的逐层核对

- 输入均为已归档的真实 R168 产物：[最终整本](artifacts/after-slice69/generated-r168/mx-book-36f29a89b7d1cbfb.musicxml)（819,324 B，SHA-256 `20176483374d2974d4de6c2fa5970cdd2ce7ad2c8e5f14de76729d5c485362cd`）、15 份逐页保存的 `rqp-36f29a89b7d1cbfb-0..14.musicxml`、63 份 App 捕获的 `local-host` 真实响应（`c517…01111` 未变）。
- **63/63系统、224/224小节、3227/3227事件逐字段核对**：把 R168 每个捕获响应的每个事件与最终逐页保存的 MusicXML 逐小节比对，语义/音高两路全部对上，`semantic_event_mismatches=[]`。两种且仅两种已知规范化被明确计数：27 个原始 `grace` 的非零 `duration` 按 MusicXML 装饰音语义落为 0（音高/onset/类型等保留，[早先 §19 已记录](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/NewRecognitionAdapter.kt)）；按小节把任意 voice 标签规范成声部序，唯一标签变化是 `p001-s04` m1 `n001` 原始 voice `3`→保存 XML voice `2`，每小节声部数仍为 2，不是丢声部。
- **15页缓存→最终整本**：15 页事件多重集逐小节相等，**3227/3227**；整本只是按既有 D-109 规则把普通页 TPQ 480 精确放大到 1440，音高、时值比例、onset比例、声部、装饰音、tuplet 语义未变。15 页的逐页事件总数（1→15）为 `173/268/261/243/258/147/166/141/128/141/136/236/347/400/182`，逐页求和等于整本 3227。
- 从而，下文的保存 XML 真值评分不是只评研究宿主的另一条输出，而是同一最终 App R168 实际保存并已打开/杀进程重开的那本内容；独立脚本不导入生产者、适配器或测试助手。

### 75.2 现有冻结独立真值覆盖结果（是同包、但只是一部分）

- **覆盖边界**：独立冻结、要求逐字段评分的真值目前覆盖 **14/63 系统、819/3227事件=25.3796%**；其余 49 系统 / 2408 事件仍没有已冻结的独立节奏/声部真值，故不能给出全本全字段严格准确率，更不能宣称 G-A 通过。
- 对覆盖的 14 个系统，最终整本保存 XML 的 **kind/type/duration/dots/onset/voice/grace/tuplet 八字段联合精确 819/819**，逐字段检查 **6552/6552**，漏0、多0、错0；14/14 系统全部相等。p000 四系统独立固定音高真值另核 **173/173**（顺序与音名/八度/小节归属全同）。系统清单和逐系统计数见[基线报告](artifacts/after-slice70/strict-truth-baseline.json)。
- **不得口径混用**：这是“现有独立真值覆盖的 819 个事件”的表，不是把 819/3227 的分母藏掉后宣称完整准确率；未裁定字段（tie/slur、印刷拍号、调号、部分音高/时值与声部）不记对、不记错，也不计入 G-A 通过。

### 75.3 全15页固定 r218 音高/顺序子集（只可报告为音高子集）

- 对照仓库外只读的固定 r218 全谱终稿 `~/Documents/彝族舞曲逐音终稿-r218/final-notes.json`（SHA-256 `8c137bb118313982e0f5cd3cc4bb8c93768edc145ccbf24bd9b77d572e32b069`，**不复制进仓库**）。该真值的口径是五线谱有音高符头、从左至右、同列从上到下；它**没有**逐事件裁定本轮的时值/声部/连音/tie/slur/印刷拍号，不能冒充全字段真值。
- **口径**：为避免把同一印刷符头因多声部拆成两个逻辑事件而多算，先仅在音高子集评测中按**完全相同 raw bbox**折叠共享符头（共27个逻辑重复事件，对应 `A3` 26个 + `G4` 1个；它们在产品逻辑事件中保留，并未删除），得到3152个物理印刷符头；每小节按“印刷横坐标列、同列上→下”重建阅读顺序，仅当 raw 音头横向叠交且 onset 相同时合并为同列（以区分和弦二度与相邻节奏列）。评分用 `difflib.SequenceMatcher(autojunk=False)` 最长顺序匹配，口径同历史 v12/v13 页级 pitch 表。
- **结果**：真值3151音，最终 R168 物理符头预测3152；顺序匹配 **3143**。召回 **3143/3151=99.746%**，精确 **3143/3152=99.714%**。**只是音高/顺序子集，不是 G-A；严格全字段准确率仍未测完。**
- **音高集合（不看顺序）**：共同3147；真值缺4 `{E4×2,F6×1,D6×1}`，预测多5 `{D#4×2,A5×1,E6×1,B5×1}`。13/15页的物理音高多重集与 r218 一致；残余只在 **第2页**（p001-s01 的 n003/n021 两个 D♯4 vs 真值 E4；p001-s04 的 n001 低置信 A5 confidence 0.191，真值无此音）与 **第13页**（p012-s01 的 F6/D6→预测E6/B5的2处不一致）。这些是本轮新量化出的真实残余，不降低门限、不改真值掩盖；下一轮先回原图像素/raw 查根因。
- **耗时仍是硬缺口**：R168 同包真实 tap→校对 **24.327–29.188秒/页**，G-B ≤10.0秒未通过；本轮只测量，不改性能。

**独立脚本/证据**：[`audit_d053_slice70_saved_truth_baseline.py`](audit_d053_slice70_saved_truth_baseline.py) 仅用标准库，重读真实整本、15页缓存、63份保留响应、15份仓库内冻结真值与外部固定 r218 终稿（逐字节核哈希）；[`strict-truth-baseline.json`](artifacts/after-slice70/strict-truth-baseline.json)（完整逐系统/逐页结果）、[`validation-summary.json`](artifacts/after-slice70/validation-summary.json)。`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_G_B_claimed=false`；新登记独立缺陷0（第2/13页残余属于既有D-053准确率缺口，未另起编号）；产品源码/权重/阈值/契约零改动，故未重跑产品回归；本轮脚本已实跑 exit0 并做断言。

**下一轮只继续 D-053**：优先用原图谱面与真实 raw 查清第2页 D♯4/E4、A5及第13页 F6/D6→E6/B5 的根因并做不越界的窄修；继续补足剩余49系统的独立冻结字段真值以测全字段准确率，同时保留≤10秒速度硬缺口，不开始#06。
**第七十段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053；完成项=R168 最终整本/15页缓存/63响应的逐层一致性核对（3227/3227）、冻结独立真值覆盖819事件八字段819/819与6552/6552、p000音高173/173、全15页r218音高/顺序子集3143/3151=99.746%召回与3143/3152=99.714%精确；新登记独立问题=0；下一轮=继续D-053的残余音高根因、全字段真值覆盖与≤10秒速度缺口，不开始下一条、不宣称D-053/G-A/G-B通过。

## 76. 第七十一段：按 raw 证据修 5 个音高错误与 1 个“小节号当音符”幽灵；真实最终 App R169 保存/打开/重开第1–15页（2026-12-23，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running）及第70段量出的全15页 r218 音高残余。**完成项**：只修第70段揭出的 **5 个真实音高判定错误 + 1 个低置信印刷小节号误当 A5**；保持权重、全局阈值、契约、真值不变。**新登记独立缺陷0**（均属既有 D-053 的音高/误检残余，不另起编号）。**D-053 仍未验收，G-A 全字段和 G-B≤10秒均未通过，不开始 #06。**

### 76.1 根因与原图谱面确认

- 复跑同一 R168 实测裁图走**当前未改 raw 链**，恢复到 `work/detector-out/pages` 保存的六路投票/flag；与 R168 捕获的最终 63 系统对照，确认 5 个错误在 raw 已出现，不是 App 导出或真值错。
- **p001-s01 两个主音（n003、n021）**：印面是 `♯` 小装饰音 D♯4 后接 **E4 本位主音**。raw 该主音六路票为 `S=E4, G=D4, A=E4, R=D4, T=E4, C=D4`；旧规则只按 `(G,R,T,C)` 的 3:1 选了 D4，随后又因同小节早先 D♯ 的临时记号作用到它，误成 D♯4。改为：**恰为 `S=A=T` 对 `G=R=C` 两个一致阵营对立时，采用直接属性/谱位家族 `S,A,T`**。这不是阈值改动，也不把所有 `vote_split` 一改了之。
- **p012-s01 三个高音**：印面为 F6、E6、D6、C6、B5、G5（相邻六连音成员）。旧 outside-staff 规则只信 S，三处原票为：`E6/F6` 的 `A,T,C=F6` 对 `S,G,R=E6`；`C6/D6` 的 `A,R,T,C=D6`；`B5/C6` 的 `A,R,T,C=C6`（后两处 flags 本就是 `outside_vote_conflict`）。新增窄门：**谱外候选若 `A,T,C` 全一致且不同于 S，采用 A/T/C，不改变其他投票分歧处理**。
- **p001-s04 开头虚假 A5 whole**：原图谱面在谱表上方印的是小节号“**25**”，不是音符；R168 raw 只有这一个 `note_whole`，`conf=0.191`、`flags=["hollow","low_conf"]`。新增极窄门：**仅 `note_whole`、conf<0.25、候选中心在谱表外时拒收**；真正的 `note_half` 低置信和其它音符不受影响。15页所有 raw hi/base 中 `note_whole` 只此1条，`note_half` 无 <0.25 的样本。
- 修改仅落在实际被 worker 加载的 [`run_v12.py`](../../route-detector-2026-12-22-v12/run_v12.py) 的 `is_low_conf_outside_whole`、`resolve_outside_staff_pitch`、`resolve_inside_staff_pitch` 及调用点。**权重 `0d62838e…22cd`、参数 `20a813f4…9b55`、契约、真值均未变**；源身份 `c517f98d…01111`→**`6aec35ae96b4b9177050eda806af5da53ad28f8a2b0d4540e2f4ffc413589f64`**，锁与 App 常量同值（真实 worker `--print-identity` 验证）；新增6条 raw 投票/幽灵过滤单测 [`test_v12_pitch_vote_rules.py`](../../../../tools/local-pitch-detector/test_v12_pitch_vote_rules.py)。

### 76.2 只改应有改动：raw 与最终输出 before/after

- **raw 候选**（同 R168 裁图/同顺序）：15页全量 **3161→3160**，只有 page2/page13 改变：5个候选仅 pitch 改变，另删1个 A5 幽灵；其余候选逐项相同。按历史 v12/v13 页级口径，r218 固定3151音：matched **3147→3151**（召回 **99.873%→100.000%**），raw候选3161→3160，精确 **99.557%→99.715%**（多出的9个 raw 幽灵后续仍由既有语义层剔除，不冒充最终正确）。
- **最终真实宿主（新源身份）vs R168 最终 LineResult**：63系统仅3个系统有语义差，恰为：p001-s01 两个事件 D♯4→E4（step/alter）；p001-s04 删掉唯一 A5 whole/4/voice3/conf0.191，60→59事件（其它59事件语义相同）；p012-s01 同41事件、仅 n011/n013/n014 三处 E6→F6、C6→D6、B5→C6，节奏/时值/声部/tie/slur等均不变。全体事件 **3227→3226**（休止仍48、grace仍31），其余60系统同。
- **最终物理解释**：全15页有27个独立声部共享同一印刷符头的逻辑重复事件（仍保留在产品逻辑事件中），按完全同 bbox 折叠后物理音符数 **3151**；对 r218 固定真值的音高多重集 **3151/3151 全匹配（缺0、多0、错0）**。按第70段同一“印刷横坐标列/同列上下”重建口径的 SequenceMatcher 仍为 **3147/3151=99.873%召回、3147/3151=99.873%精确**（比段前3143多4）；余4个差额在7/8/10页，都是同一音高集合内的列内/相邻排序重建分歧，本轮不改排序算法也不单独宣称“顺序通过”；**音高子集仍不得冒充全字段G-A**。
- **回归**：Python **125/125**（原119+新6）；四套 JVM **1441/1441、0失败/0错误/0跳过**（核心识别380、MusicXML104、App928、CLI29）；[JUnit汇总](artifacts/after-slice71/junit-summary.json)、[Python日志](artifacts/after-slice71/logs/python-unittest.log)、[Gradle日志](artifacts/after-slice71/logs/gradle-regression.log)；[独立 raw 变更审计](audit_d053_slice71_pitch_vote_fix.py) 断言通过（`audit-raw-pitch-vote-fix.json`）。

### 76.3 重建最终 App R169：真实15页全部保存，整本仍打开/重开；速度仍未过

- 重建 App 可执行 SHA-256 **`2b7ab4aca31e8c6a67ac3b8f3997604ab5b597848f19175e56c65466b198dfb1`**；全新隔离 iPad 模拟器 **D053-FinalEntry-R169**（UDID `62B7BAFE-B9E3-4ED0-8DCA-CA6BF5CB6F84`）安装同哈希；唯一夹具为原15页 PDF（SHA-256 `36f29a89…70b1`）。本机宿主和捕获代理经18958/18956真实通信，**63个系统响应均 HTTP200，source_sha256=`6aec35ae…9f64`**。
- 真实最终 App 逐页点识别→校对→确认→保存，**第1–15页全部 READY 并 SAVED**（待确认数 `0/4/2/0/0/1/0/0/12/7/2/3/0/6/3`）；第15页保存出现「打开曲谱」，点开真实读谱 **`第 1 / 28 页`**，杀进程普通重开仍 **`第 1 / 28 页`**。XCUITest **1 passed / 0 failed / 0 skipped**、单测试977.754秒、进程exit0；[实际日志](artifacts/after-slice71/logs/xcodebuild-r169-whole-book.log)、[xcresult摘要](artifacts/after-slice71/xcresult-summary-r169.json)。
- **R169 最终落盘**：15份页稿和唯一整本 `mx-book-36f29a89b7d1cbfb.musicxml` **818,973 B、SHA-256 `fae53a6aaa9fd84c56f680723e8f8bc9df6513c615e7a517ff3d670274893e8b`**；TPQ `[480×11,1440,480×3]`、224小节、**3226 note（含48休止/31 grace）**、903 time-modification、14分页标记。相对R168恰少被删的1个幽灵note，其余计数/TPQ不变；[保存摘要](artifacts/after-slice71/saved-musicxml-r169.json)、[归档XML](artifacts/after-slice71/generated-r169/)。
- **同包独立复核（78/78）**：R169最终App的63份实际响应→15页保存XML→整本逐字段/音高全一致（3226/3226）；819个已有独立冻结真值事件八字段仍 **819/819、6552/6552**；p000音高173/173；r218全15页音高多重集3151/3151、缺0多0；见[独立审计](artifacts/after-slice71/audit-r169-pitch-vote-saved.json)与[验证汇总](artifacts/after-slice71/validation-summary.json)。
- **速度仍未过**：同包真实 tap→校对 **23.949–32.733秒/页**，仍远超 G-B≤10.0秒；本轮未做性能优化，不把功能通过误报速度通过。

**下一轮只继续 D-053**：优先处理 G-B——在同一最终包真实入口超过3倍于目标的单页耗时，找出可保持上述音高/字段回归与 R169 保存链的耗时主因并优化；或在不越界前提下继续补齐全字段真值覆盖。任一步都保留同一最终包复测，不开始#06。
**第七十一段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053；完成项=按真实 raw 六路投票与图谱面修5个音高错误+1个低置信小节号幽灵、6条新Python回归、Python125/125与四套JVM1441/1441、独立raw/保存审计通过、重建最终App R169真实走完15页并打开/重开整本、最终物理音高对r218 3151/3151；新登记独立问题=0；下一轮=继续D-053的≤10秒速度缺口与全字段覆盖，仍不开始下一条、不宣称D-053/G-A/G-B通过。

## 77. 第七十二段：常驻检测模型、取消重复暖机与合成shim；63份结果逐字节不变，真实最终 App R170 的 tap→校对降至12.569–16.227秒（2026-12-23，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running）及第71段实测的 G-B 速度缺口。**完成项**：只优化本地识别宿主的重复冷启动开销，不碰模型权重、全局阈值、图谱规则、契约或真值；63份R169真实响应全部逐字节复现，重建最终包R170真实15页保存/整本打开/杀进程重开仍通过。**新登记独立缺陷0；G-B仍未过，不宣称D-053/G-A/G-B通过，不开始#06。**

### 77.1 根因与最小实现

- **旧链路的确定性浪费**：实际常驻 `worker.py` 虽只启动一次，但每个系统请求都新开一个 Python 适配子进程，分别重新导入 torch/cv2、重载检测器与 evidence 模型、重新执行 `run_v12` 的启动暖机；且 order>1 时为适配旧暖机“固定读 page-01-sys1”的限制，还注入一份与目标相同的 s01 合成 shim。实测量级：同一 Mac/CPU、同批R169真实请求，旧宿主63次HTTP合计 **252.265794秒**，每页实际检测仅约5–6秒，大量时间耗在重复进程/模型/暖机。
- **[worker.py](../../../../tools/local-pitch-detector/worker.py)**：新增 `_ResidentDetectorRuntime`，只在 worker 进程内导入一次适配器与v12，按只读模型对象缓存 `Detector` 与 evidence `load_model` 的结果；适配器原 `run_detector` 子进程注入点改为同进程调用v12入口，所有图片/raw/结果仍隔离在每次请求自己的临时目录，语义继承仍沿用原 `_attribute_carry`，绝不跨请求复用图片或识别结果。移除 order>1 的合成 s01 shim，请求只发送真实目标系统。
- **[run_v12.py](../../../../tools/recognition-v2.1/evidence/route-detector-2026-12-22-v12/run_v12.py)**：原暖机固定读 `page-01-sys1.png` 且烧掉一次无效推理；现以本次真实 manifest 的第一个系统作为启动输入，用其真实 `imgsz_for(...)` 和 `conf=0.05` 执行一次自适应检测并保存结果，循环首系统直接复用，后续系统及4K高分辨检测路径不变。未改任何阈值、模型、裁剪/像素、融合/过滤、输出格式或真值。
- **身份与口径**：`worker.py`、`run_v12.py`实际源码身份 `6aec35ae…9f64`→**`20c2d3b1687b7fcce9034654a6843e8d1abee349cdde99819dfa7615ab063054`**；[lock](../../../../tools/local-pitch-detector/lock.json)与[LocalRecognitionHost.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt)同值。权重 `0d62838e…22cd`、params `20a813f4…9b55`、device=cpu均未变。`ProcessLocalDetectorTransport`给常驻Python worker显式传 `PYTHONHASHSEED=0`，保持旧子进程的确定性哈希顺序。新增/更新回归：`test_worker` 的 order>1 用例断言适配器只收到唯一目标系统，不再有暖机shim；Python单测仍125条。

### 77.2 同输入前后：63份逐字节不变，宿主总耗时2.624倍加速

- 最终R169真App捕获的63份请求（实际manifest/裁图字节、真实页序）重放进新宿主：[宿主重放记录](artifacts/after-slice72/resident-host-replay.json)、[逐条stdout](artifacts/after-slice72/logs/resident-host-replay.stdout)、[脚本](measure_d053_slice72_resident_host.py)。新宿主握手身份逐项等于锁文件；**63/63响应HTTP200、结果哈希及整份JSON原文与R169逐字节相同**，事件/小节/不确定度无任何变化。63次HTTP合计 **96.147秒**（旧[R169 63次有序宿主](artifacts/after-slice71/ordered-host-results/fixed/summary.json) **252.265794秒**），**2.6238×**；新宿主冷启动页p000合计8.211秒，后续p001–p014逐页合计4.820–7.886秒。
- 直接用同一常驻worker单进程重放63系统，[worker-replay-63](artifacts/after-slice72/worker-replay-63.json)合计 **95.201秒**、单请求0.969–3.029秒，63/63 `line_result_sha256`与R169逐一相同。此处是宿主/协议层计时，**不含App解码、S1、UI或保存，不得当作G-B通过**。
- 回归：Python **125/125 OK**（[日志](artifacts/after-slice72/logs/python-unittest.log)）；四套JVM **1441/1441、0失败/0错误/0跳过**（核心识别380、MusicXML104、App928、CLI29，[JUnit汇总](artifacts/after-slice72/junit-summary.json)、[Gradle日志](artifacts/after-slice72/logs/gradle-regression.log)）；`:tools:recognition-cli:installDist`成功（[构建日志](artifacts/after-slice72/logs/installDist.log)）。

### 77.3 最终App R170真实15页：保存链、整本与全部XML仍与R169一致；速度显著下降但仍未达≤10秒

- `ios/build_app.sh`重建最终调试包，可执行SHA-256 **`f3e29cd063aefe940d47c62efa988d3b57842eee1e07cfcb2bf32de93994a7f0`**；全新隔离iPad模拟器 **D053-FinalEntry-R170**（UDID `24CBAC93-9033-4A37-A709-7F98E355ED7B`）安装同哈希，夹具仅原15页PDF `36f29a89…70b1`，见[身份/夹具](artifacts/after-slice72/simulator-identities-r170.json)、[构建日志](artifacts/after-slice72/logs/build_app.log)。真实宿主18958/捕获代理18956，[R170捕获的63份真实响应](artifacts/after-slice72/app-request-capture-r170)全部身份=`20c2…3054`。
- 真实最终App导入原PDF并逐页识别→校对→确认→保存：**第1–15页全部进入校对并保存成功**；待确认数依次 `0/4/2/0/0/1/0/0/12/7/2/3/0/6/3`。最后出现「打开曲谱」，点开真实读谱 **`第 1 / 28 页`**，杀进程普通重开后仍 **`第 1 / 28 页`**。XCUITest **1 passed / 0 failed / 0 skipped**、测试进程exit0、耗时784.634秒（R169为983.883秒）；[完整UI日志](artifacts/after-slice72/logs/xcodebuild-r170-whole-book.log)、[xcresult摘要](artifacts/after-slice72/xcresult-summary-r170.json)。
- R170真实落盘15页XML+唯一整本与R169归档的**16份文件逐字节全同**（所以整本仍 **818,973 B / SHA-256 `fae53a6aaa9fd84c56f680723e8f8bc9df6513c615e7a517ff3d670274893e8b` / 1440 TPQ / 224小节 / 3226 note（48休止、31 grace）/ 903 time-modification / 14分页标记**）；[保存摘要](artifacts/after-slice72/saved-musicxml-r170.json)、[归档XML](artifacts/after-slice72/generated-r170/)、[摘要脚本](summarize_d053_slice72_saved.py)。
- **速度前后同App入口比较**：R169 `tap→校对` **23.949–32.733秒/页** → R170 **12.569–16.227秒/页**（同页配对下降10.983–16.506秒）；其中日志 `start→校对` **7.977–11.581秒/页**（均值9.536；仅11/15页≤10秒，第1/3/4/13页为11.581/11.078/10.557/10.857秒仍超限）。注：`tap`测点在XCUITest调度开始按键前，`tap→start`含固定约4.54–4.67秒的测试驱动派发/截图等待，不是检测器耗时；但按既有严格 `tap→校对` 口径，15/15仍全部>10秒，**G-B≤10.0秒明确未通过**，且以上仍是模拟器开发测量，真机未测。
- **独立复算审计32/32**：[审计脚本](audit_d053_slice72_resident_optimization.py)不导入生产者/App/测试，只重读锁/新旧身份、R169有序宿主摘要、R170宿主重放、worker重放、Python/JUnit日志、R170真实UI日志/xcresult、安装二进制及归档XML：[审计报告](artifacts/after-slice72/audit-r170-resident-host.json)、[验证汇总](artifacts/after-slice72/validation-summary.json)。`D053_running_not_accepted=true`、`GB_le_10s_claimed=false`、`new_independent_defect=null`。

**下一轮只继续 D-053**：继续压缩同一最终包的 G-B 缺口，优先找 R170 `start→校对` 仍超时的4页（尤其第1页11.581秒/第3页11.078秒）在剩余进程/模型内开销、单请求v12入口、KMP S1与响应装配中的可测成本；保持63份payload与15页保存链逐字节不退步，再次同包真实重跑，不降标准、不换包、不宣称已≤10秒，不开始#06。
**第七十二段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053；完成项=本地宿主常驻检测模型/复用真实首个系统暖机/去合成shim，63份R169真实请求与结果逐字节不变、宿主63请求252.266→96.147秒（2.6238×）、Python125/125与四套JVM1441/1441、重建最终App R170真实15页全保存并打开/重开整本且16份XML与R169逐字节同、tap→校对23.949–32.733→12.569–16.227秒、独立审计32/32；新登记独立问题=0；下一轮=只继续D-053压缩剩余≤10秒缺口（当前start→校对7.977–11.581秒，严格tap→校对12.569–16.227秒，G-B仍未过），不开始#06、不宣称通过。

## 78. 第七十三段：CPU卷积内存布局/线程配置与App复用URLSession；最终App R171仍15页全保存、16份XML逐字节不变；confirm→校对中位8.809秒但最慢11.791秒，G-B仍未达标（2026-12-23，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running；[精修计划](../../REFINEMENT-PLAN.md) §2 G-B 规定计时点为用户确认「开始识别」→「校对乐谱」首屏可操作）。**本轮只继续压缩同一最终包的速度缺口，不改权重、阈值、契约、真值，不靠后台预热，不开始 #06。**

### 78.1 最小实现与输出边界

- **检测器内存布局**：[`worker.py`](../../../../tools/local-pitch-detector/worker.py)在常驻只读模型第一次构造时调用 `instance.model.to(memory_format=instance.torch.channels_last)`；卷积权重按 CPU channels-last 布局存放，仍调用原来未改的 `Detector.run_array` 与全部 v12 后处理/语义规则，权重量化值、类别、输入裁图和设备 `cpu` 均未改。另把常驻 CPU 线程数设为 `min(12, os.cpu_count())`（本机12，8性能核+4能效核），给同时运行的模拟器/UI保留调度余地。
- **App传输**：[`LlmRuntime.ios.kt`](../../../../ios/app/src/iosMain/kotlin/com/guitarscore/app/llm/LlmRuntime.ios.kt)把每次新建并销毁的 `NSURLSession` 改为进程内复用一个 session，仍按请求的同一超时信号量截止、同一 JSON 协议和同一响应校验；不改本机宿主协议/端口/请求字段。
- **身份**：只改 `worker.py` 后源身份 `20c2d3b1687b7fcce9034654a6843e8d1abee349cdde99819dfa7615ab063054`→**`efe82427a6303cdb60a42adb6decfce01b06fd957c40e0b7171331d4aafcc2db`**，[lock](../../../../tools/local-pitch-detector/lock.json)、App [`LocalRecognitionHost.kt`](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt)常量与重放/实捕宿主一致；权重 `0d62838e…22cd`、params `20a813f4…9b55`、device `cpu` 不变。
- **不是逐字节全同**：R170最终App的63份真实请求按原序重放新宿主，**60/63份LineResult整份JSON逐字节同**；余3系统只出现 **6个标量差**：`p002-s03` 1个confidence（0.647→0.648）；`p002-s04` 2个confidence（0.776→0.777、0.696→0.697）与1个音符/对应不确定性的同一bbox y0（0.457966→0.458305px）；`p012-s04` 1个confidence（0.816→0.815）。没有事件/小节/节奏/声部/音高/tie/slur/tuplet变化，全部confidence差≤0.001、bbox差<0.001px；这是浮点舍入，不靠改期望掩盖，完整差异与哈希见[宿主重放](artifacts/after-slice73/layout-host-replay.json)。最终App保存的15页XML+整本仍与R170 **16/16逐字节相同**。

### 78.2 重放、回归与最终App R171实测

- **宿主63请求重放**：同一R170真App的63份真实manifest/裁图字节，宿主重放总墙钟 **96.147→86.885秒（1.1066×）**；这是同进程宿主IPC时间，不同测量时点机器负载波动很大（较早探索重放77.593/73.425秒不拿作正式对比），不含PDF解码、S1、响应装配或UI，**不能当作G-B**。证据：[重放脚本](measure_d053_slice73_layout_host.py)、[官方重放](artifacts/after-slice73/layout-host-replay.json)、[宿主日志](artifacts/after-slice73/logs/local-host-r171.layout.log)。
- **回归**：Python **125/125 OK**（[日志](artifacts/after-slice73/logs/python-unittest.log)）；四套JVM **1441/1441、0失败/0错误/0跳过**（核心识别380、MusicXML104、App928、CLI29；[JUnit汇总](artifacts/after-slice73/junit-summary.json)、[Gradle日志](artifacts/after-slice73/logs/gradle-regression.log)）。本轮不改S1/MusicXML/App JVM逻辑，仅iOS `actual` 与新worker的保存链由下述真实App入口整套复核。
- **最终App重建与真实流程**：`ios/build_app.sh`成功，可执行SHA-256 **`74dc02a274b20f23d0aebbfda515a46c9b2d27843020a81370882362756f557c`**；全新隔离iPad模拟器 **D053-FinalEntry-R171**（UDID `35EE110A-F3BB-4594-B331-DE72192C2195`）安装同哈希，唯一PDF夹具SHA `36f29a89…70b1`，见[身份](artifacts/after-slice73/simulator-identities-r171.json)、[构建日志](artifacts/after-slice73/logs/build_app.log)。真实UI导入原15页PDF、逐页识别→校对→确认→保存，**第1–15页全部READY/SAVED**，待确认数仍 `0/4/2/0/0/1/0/0/12/7/2/3/0/6/3`；点「打开曲谱」读到 **第 1 / 28 页**，杀进程普通重开仍读到 **第 1 / 28 页**。XCUITest **1 passed / 0 failed / 0 skipped、进程exit0**（[完整日志](artifacts/after-slice73/logs/xcodebuild-r171-whole-book.log)、[xcresult摘要](artifacts/after-slice73/xcresult-summary-r171.json)）。
- **落盘与捕获**：R171落盘15页XML+唯一整本与R170 **16/16逐字节相同**（整本818,973 B、SHA `fae53a6a…93e8b`、1440 TPQ、224小节、3226 note、48休止、31 grace、903 time-modification、14分页标记）；[保存摘要](artifacts/after-slice73/saved-musicxml-r171.json)、[归档XML](artifacts/after-slice73/generated-r171/)。63份真实App响应均`HTTP200`绑定新源身份；捕获结果与有序宿主重放哈希63/63一致，变化恰仍那3系统6标量。[捕获目录](artifacts/after-slice73/app-request-capture-r171/)、[代理日志](artifacts/after-slice73/logs/proxy-r171.log)。
- **G-B仍不过**：按计划口径 **确认「开始识别」→「校对乐谱」**，R171逐页 **8.044–11.791秒、中位8.809秒、均值9.282秒**；**第1/3/9/10/14页仍超10秒**（10.699/10.399/10.985/10.245/11.791秒）。R170同口径为7.977–11.581秒、中位9.304秒、均值9.536秒；本轮中位降0.495秒但最慢反增0.210秒，说明这项改动尚不足以稳定过门。更严格的诊断 `tap→校对` 为12.633–16.385秒（15/15>10，含识别前检查/测试驱动等待，不是G-B口径）。**仍仅iPad模拟器debug，真机未测；G-A全字段真值覆盖仍未补齐。**

### 78.3 独立复算与下一步

- **独立审计40/40**：[`audit_d053_slice73_layout_speed.py`](audit_d053_slice73_layout_speed.py)只读锁/新旧身份、R170旧宿主摘要、R171重放、真实UI日志/xcresult、最终二进制、63份真实响应、16份归档XML与回归日志，核对只有6个允许标量差异、全部保存链与重开通过；[审计报告](artifacts/after-slice73/audit-r171-layout-speed.json)、[验证汇总](artifacts/after-slice73/validation-summary.json)。`all_checks_passed=true`、`D053_running_not_accepted=true`、`GB_le_10s_claimed=false`、`new_independent_defect=null`。
- **下一轮只继续 D-053 的速度缺口，仍不开始 #06**：对同页多系统仍逐系统串行推理（以及剩余固定装配成本）做可复现分段计时，寻找不改变输入/权重的整页墙钟压缩；保留R171真实15页保存/整本与16份XML不倒退，继续使用同一最终包、同一G-B口径复测，不能靠预热或改口径宣称达标。

**第七十三段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053；完成项=检测器CPU channels-last布局+12线程上限、iOS复用URLSession、63系统重放60份逐字节/3系统6标量且无语义变化、Python125/125与JVM1441/1441、独立审计40/40、重建最终App R171真实15页全保存并打开重开整本、16份XML仍逐字节同；新登记独立问题=0；下一轮=只继续D-053压缩同页逐系统推理/固定装配的剩余墙钟缺口（R171 confirm→校对8.044–11.791秒、5/15>10秒），不开始#06、不宣称G-A/G-B或D-053通过。

## 79. 第七十四段：同一产品源码的 iPad 模拟器 release 包真实15页全保存；confirm→校对 6.189–9.971秒，15/15首达≤10秒；63响应与16份XML逐字节同R171（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running）；上一段留下的 G-B 速度缺口。**完成项**：不修改产品源码、模型权重、输入、阈值、契约、期望或真值，只把同一源码按已有的 `MODE=release bash ios/build_app.sh` 构建为模拟器 release 最终候选（`efbde72a8812feb8343d1cd8f78bec59a2b470587756cdb53ef456b776092c90`），在新创建的空 iPad Pro 13-inch (M5) 模拟器 `D053-FinalEntry-R172`（UDID `82209957-7879-40A6-8D9A-78509F910E62`，`simctl create`，不是从带旧曲库的基设备克隆）装同一个候选包，真实 UI 导入原15页PDF并走完识别→校对→保存→打开→杀进程重开。**新登记独立缺陷0；D-053 仍未验收，不开始 #06。**

- **与上一段同输出**：真实 App 的 **63/63** 个识别响应 HTTP200、身份均为未变锁 `efe82427a6303cdb60a42adb6decfce01b06fd957c40e0b7171331d4aafcc2db`；结果 SHA 与整份 `line_result_json` 均与 R171 **63/63逐字节相同**（不是仅语义相同）。落盘15页XML+唯一整本与 R171 **16/16逐字节相同**；整本仍 **818,973 B / SHA-256 `fae53a6aaa9fd84c56f680723e8f8bc9df6513c615e7a517ff3d670274893e8b` / 1440 TPQ / 224小节 / 3226 note（48休止、31 grace）**，见[实捕目录](artifacts/after-slice74/app-request-capture-r172/)、[保存摘要](artifacts/after-slice74/saved-musicxml-r172.json)、[归档XML](artifacts/after-slice74/generated-r172/)、[摘要脚本](summarize_d053_slice74_saved.py)。
- **真实最终流程**：全新空模拟器、唯一夹具仍是原15页《彝族舞曲（杨雪霏版）.pdf》`36f29a89…70b1`；真实UI逐页识别→校对→确认→保存，**第1–15页全部READY并SAVED**，待确认数仍 `0/4/2/0/0/1/0/0/12/7/2/3/0/6/3`；点“打开曲谱”读第1/28页，杀进程普通重开仍读 **第1/28页**。XCUITest **1 passed / 0 failed / 0 skipped**，单测726.726秒、进程exit0；见[UI日志](artifacts/after-slice74/logs/xcodebuild-r172-whole-book.log)、[xcresult摘要](artifacts/after-slice74/xcresult-summary-r172.json)、[身份/构建模式](artifacts/after-slice74/simulator-identities-r172.json)、[release构建日志](artifacts/after-slice74/logs/build_app_release.log)。
- **模拟器 G-B 口径首次15/15≤10秒**：按计划“用户确认「开始识别」→「校对乐谱」首屏可操作”的真实UI墙钟，R172逐页 **6.189–9.971秒，中位8.437秒、均值8.115秒；0页超过10.0秒**（R171 debug为8.044–11.791秒、5/15超10秒）。最慢为第9页9.971秒，余量仅0.029秒；更严格的辅助诊断 `tap→校对` 为8.776–12.574秒（含XCUITest派发等待，单列，不改称G-B）。15页原始行见[计时摘要](artifacts/after-slice74/r172-app-timings.json)。**这只是iPad模拟器开发定位，不是真机G-B通过；同样本尚未上iPad真机。**
- **构建模式差异**：只改构建为既有release配置，源代码身份不变，未重跑Python/JVM；沿用同源上一段Python125/125、四套JVM1441/1441。独立复算审计 [37/37](artifacts/after-slice74/audit-r172-release-speed.json)只读锁、63份真实响应、16份XML、UI日志、xcresult、安装二进制和构建日志；`D053_running_not_accepted=true`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。第一次误用带旧曲库的基设备克隆，导入卡片断言失败；已删除该脏模拟器、改用 `simctl create` 空设备重跑成功，该次不计产品结论。

**用户新优先级（2026-12-24）**：先确保15页全字段准确性>99%（甚至100%），再处理速度。**下一轮只继续D-053的准确性主缺口**：现有独立冻结全字段真值仅14/63系统、819/3226事件（819/819全对不等于全本）；先完成剩余49系统/2408事件的独立图像盲读、冻结、全字段评分，并处理查出的真实错误；不把音高子集99.7%或已覆盖25.4%的819/819冒充G-A。速度暂停继续磨，保留release同包模拟器15/15≤10秒成果；全字段达标后再同包上iPad真机复测。仍不开始#06、不宣称D-053/G-A/G-B通过。

**第七十四段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053；完成项=未改源码的release模拟器最终候选真实走完15页并保存、打开/杀进程重开，63/63响应与16/16XML逐字节同R171，confirm→校对6.189–9.971秒（15/15≤10，仅模拟器），独立审计37/37；新登记独立问题=0；下一轮=按用户指示转准确性，优先补齐剩余49系统/2408事件独立全字段真值并评分/修真实残余，速度暂不再磨。

## 80. 第七十五段：准确性优先，独立盲读冻结首个未覆盖系统 p010-s02，R172真实输出暴露“漏小节线/跨小节并拍”错误（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running），按用户 2026-12-24 新优先级只攻准确性；本轮不磨速度、不改产品源码、权重、阈值、真值期望或测试。**完成项**：先把“8个语义字段真值”与“独立音高真值”分开核算，再对第一个未覆盖系统做两名互相独立的像素盲读、冻结与同包评分。**新登记独立缺陷0；本轮查出的漏小节线/小节归属错属于 D-053 既有残余，是待修真实错误；D-053 仍未验收，不开始 #06。**

### 80.1 先纠正覆盖率口径：819/819 只覆盖8个语义字段，不是联合全字段

- [`audit_d053_slice75_truth_ledger.py`](audit_d053_slice75_truth_ledger.py) 独立重读 R172 最终 App 的63份真实响应、落盘整本XML、全部冻结真值与外部固定 r218，9/9自检真；结果见 [coverage-ledger.json](artifacts/after-slice75/coverage-ledger.json)。R172候选仍63系统、3226事件、15页224小节；63份响应/整本哈希见台账。
- **旧14份冻结真值**：819事件在 `kind/type/duration/dots/onset/voice/grace/tuplet` 八字段全部匹配（819/819；独立计分器计6552/6552通过，0 missing/0 extra）。但旧真值文件里只有 p000 四系统173事件同时独立裁定书写音高；其余10系统819−173=646事件的旧真值明确未裁定音高。所以旧的“819/819”是**8个语义字段的819/819**，不是819个事件全部记谱字段都已有独立真值，更不是整本G-A。
- **独立 r218 固定音高源**覆盖全15页印刷符头的音高/顺序子集：音高多重集 **3151/3151**；按印刷阅读顺序重建 **3147/3151=99.873%**（3151个印刷符头，另有27个同符头双声部逻辑重复；逻辑音符事件3178）。它不含时值/声部/休止/小节归属，只可单列为音高子集，不能充当全字段 G-A。此前“819/3226为全字段真值、只剩2408事件”的口径过宽，本段纠正为：旧真值只余 **48系统2389事件缺节奏/声部独立真值**；同一真值文件内独立音高+节奏/声部仅先有 p000 4系统173事件。

### 80.2 新增 p010-s02 独立盲读与冻结（18事件、5小节、全字段）

- **中性输入**：从R172真实App第11页第2系统的原裁图 `042-p010-s02.crop.png`（2364×215，SHA-256 `e49b62a05fc8c111b796249f091ff9cb8ed8895cc43a3a911db7368966573122`）仅复制/2×Lanczos放大/切为有重叠的三块，不做标注、锐化或模型输出叠加；[中性目录与元数据](artifacts/after-slice75/neutral/p010-s02/neutral-metadata.json)。
- **两名独立盲读员**（`reader-a75`、`reader-b75`）只见中性PNG；禁止读取任何真值、识别结果、XML、脚本、历史或网页。A和B各自输出 [盲读A](artifacts/after-slice75/blind/blind-a-p010-s02.json) 与 [盲读B](artifacts/after-slice75/blind/blind-b-p010-s02.json)，对18/18事件的音高（step/alter/octave）、类型、附点、时值、onset、声部、倚音、连音比、印刷小节/列/符头顺序**逐字段完全一致、无不确定项**；均判为单声部18音、0休止、五小节，事件数 `[4,3,4,3,4]`，每小节恰2个四分音符时值，音名序列：
  - m1 `A3–C4–D4–C4`，四个无附点八分；
  - m2 `A3`附点八分、`E4`十六分、`D4`四分；
  - m3 `A3–C4–D4–C4`，四个八分；
  - m4 `A3`附点八分、`C4`十六分、`A3`四分；
  - m5 `A3–E4–A3–E4`，四个八分。
- **独立音高旁证**：外部固定 r218 第11页印刷音高序列的0基索引 **39..56** 恰为上述18个音名，完全连续匹配（唯一匹配起点39）；仅用作音高旁证，不参与节奏/声部真值。
- **冻结**：[`truth-p010-s02-visible-full.json`](truth-p010-s02-visible-full.json)（SHA-256 `01407955252c73aae1234c65e92b357a8a88edd01803e498d97092c975443b6f`），由 [`build_d053_p010_s02_full_truth.py`](build_d053_p010_s02_full_truth.py) 对A/B逐字段断言一致、核对5张中性图哈希及r218唯一匹配后写出。真值裁定的是**书写音高+可见节奏/声部+印刷小节归属**；未裁定印刷拍号、连线/延音线含义、指法、bbox、置信度或其它系统。它不是人工签名，不冒称真人。

### 80.3 对未改R172真实响应评分：18个音高/音符形态全对，但只剩4小节、11/18事件全字段全对

- [`score_d053_p010_s02_full_truth.py`](score_d053_p010_s02_full_truth.py) 直接读冻结真值与R172真实响应 `042-p010-s02.response.raw.json`（响应结果哈希绑定通过）；结果见 [score-p010-s02-R172.json](artifacts/after-slice75/score-p010-s02-R172.json)。
- **真值**：5小节 `[4,3,4,3,4]`，每小节总时值2个四分音符。**R172真实输出**：只有 **4小节 `[4,3,6,5]`**；第3、4小节时值各为 **3个四分音符**（把5个音的小节边界漏掉/并错）。18个音高/八度/变音、类型、时值、附点、声部、倚音、连音比逐个全对（书写音高18/18；不计小节相对onset的7个音符形态字段18/18），但 **6个事件小节序号错、7个事件小节内onset错**；按“小节归属+八语义字段+三音高字段”全等只 **11/18**。错误事件为末尾7个 `n012–n018`：真值m4前两音被并入R172 m3（onset从0、3/4错成2、11/4），真值m4第三音落到R172 m4但onset从1错成0，真值m5四音全并入R172 m4且onset整体错位。
- **覆盖更新**：加冻结新真值后，独立冻结语义真值共 **15/63系统、837/3226事件**，全等 **830/837**（原14系统819仍全对；新增系统11/18）；同份冻结真值中独立“书写音高+节奏/声部”共 **5系统191事件**。尚未覆盖 **48系统2389事件**；整本全字段准确率仍不足99%、不能报G-A通过。R172同包的速度成果保留（模拟器release 15/15≤10秒），本轮未改速度口径、未再磨速度。

**下一轮计划项（只继续 D-053 的唯一当前条）**：先按真实根因修通用的小节线/小节边界解析，让 p010-s02的5个印刷小节正确分组并保留18个已正确音高/时值，统一回归和真实包复验；不能按系统名特判、不能改新真值或放宽计分。修后重评该新真值（目标18/18）并继续独立盲读其余48系统/2389事件，找全真实错漏，直至整本全字段严格>99%再同包上iPad真机复测。

**第七十五段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053；完成项=纠正旧真值覆盖口径、两名独立盲读冻结 p010-s02全字段18事件/5小节、对未改R172真实响应评分发现漏小节线并量化11/18全字段全对、独立音高子集3151/3151与顺序3147/3151；新登记独立问题=0（该真实小节边界错并入当前D-053）；下一轮=根因修通用小节线/边界解析并回归复验，随后继续盲读剩余系统；不宣称D-053/G-A/G-B通过，不开始#06。

## 81. 第七十六段：p010-s02 漏内部小节框的通用恢复；63份重放62份逐字节不变、该真值18/18全对；真实最终App R173 15页全保存且仅第11页与整本变化（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running），按用户 2026-12-24 新优先级只攻准确性；上一段 §80 留下的真实错误 = p010-s02 漏小节线/跨小节并拍。**完成项**：根因定位（raw 检测器漏了印刷第4小节的 measure 框）、通用最小修复、对未改冻结真值重评 18/18、统一回归、同包真实流程复验。**新登记独立缺陷0；D-053 仍未验收，不开始 #06。**

### 81.1 根因：raw 检测器漏掉两个相邻框之间的内部小节框（6条印刷小节线只有4个框）

- [`collect_d053_slice76_raw_rows.py`](collect_d053_slice76_raw_rows.py) 用与 worker 相同的常驻检测运行时跑完 R172 的 **63 份真实请求**、保留每请求私有 work 目录；R173 之前的 `p010-s02` raw 行见 [`artifacts/after-slice76/raw-collect/042-p010-s02/`](artifacts/after-slice76/raw-collect/042-p010-s02/)。
- `p010-s02` raw 只有 **4 个 `measure` 框**：`[51.5,90.0,625.0,149.4]`、`[629.9,90.2,1051.8,149.1]`、`[1052.6,90.3,1491.0,148.9]`、`[1911.8,91.6,2367.2,149.1]`；却有 **6 条 `barLine_single` 中心**：`44.85 / 627.25 / 1052.85 / 1489.05 / 1916.6 / 2360.55`。也就是印刷第4小节的两条边线 `1489.05..1916.6` 之间**完全没有 raw 框**（宽 427.5 px）。
- 原 `_assign_measure` 对不在任何框内的音符按最近框归档：缺口里的真 m4 三音（音头中心 x≈1524.2/1650.7/1723.8）被分别归到 m3/m4，导致 R172 输出只剩 4 小节 `[4,3,6,5]`、第3/4小节各 3 拍。这是**小节框漏检**，不是时值/音高错误。
- 按同一几何规则扫描全部63系统：只有 p010-s02 在相邻 raw 框之间出现“两条印刷小节线封口、中间无第三条线”的空隙；其余系统的框间空隙仅 10.1–63.9 px 且只有一方边线，均不满足，不会被这次恢复触及。

### 81.2 最小通用实现

- [`semantic_producer.py`](../../../../tools/local-pitch-detector/semantic_producer.py) 新增常量 `INTERIOR_MEASURE_FRAME_RECOVERED_WARNING = "missing_interior_measure_frame_recovered_from_two_raw_barlines"` 与 `_recover_missing_interior_measure_boxes(raw_rows, measure_boxes, width)`：仅当相邻两个 raw 框之间有空隙，且**恰好一对** raw 小节线分别落在左框右缘、右框左缘 8 px 内，两线之间无其它 raw 小节线，两线间距 ≥24 px（一个检测器五线间距）时，插入横向取两线、纵向取两框并集的框；返回新框表与插入下标。只在既有的重叠重裁/尾框恢复/过冲恢复全部不适用时调用；新框带上述 warning。**不按系统名特判，不改 raw 行、权重、阈值、契约、期望或真值。**
- 身份：只改了 `semantic_producer.py` 后源身份 `efe82427…c2db` → **`aca7a7a5967f6140db15d18945abbdb41485fcae2c0cfd91a73fdfee4070b4ed`**；[lock](../../../../tools/local-pitch-detector/lock.json) 与 [LocalRecognitionHost.kt](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt) 同值，权重 `0d62838e…22cd`、params `20a813f4…9b55`、device `cpu` 不变。
- 单测：[`test_semantic_producer.py`](../../../../tools/local-pitch-detector/test_semantic_producer.py) 新增 `test_missing_interior_measure_frame_is_recovered_from_two_raw_barlines`：16个事件的合成行恢复出5小节 `[4,3,4,3,4]`（缺口4个事件的桶为 `[]`、缺口中3个事件归入新m4且onset从0重新起算），warning只在插入小节；缺左线或缺口内多一条线时不插入。

### 81.3 同一63请求重放与冻结真值评分

- [`replay_d053_slice76_worker.py`](replay_d053_slice76_worker.py) 按 R172 实际顺序经真实 `worker.py` JSON-RPC 重放 R172 的63份真实 manifest/裁图：**62/63份 `line_result_json` 逐字节相同**，只有 `p010-s02` 变化（结果 SHA `d7c8999a…1602` → **`4a0b5980…b10c0`**）。[重放汇总](artifacts/after-slice76/replay-r173/replay-summary.json)。
- [`score_d053_p010_s02_slice76.py`](score_d053_p010_s02_slice76.py) 对未改的 §80 冻结真值（SHA `01407955…b6f`）直接评分：[评分报告](artifacts/after-slice76/score-p010-s02-replay.json)。修复前 R172 **11/18**、4小节 `[4,3,6,5]`、小节时值 `2/2/3/3` 拍；修复后 **18/18** 全12字段（小节序号+8语义字段+step/alter/octave）、**5小节 `[4,3,4,3,4]`**、每小节恰2个四分音符、字段错配 **0**。仅 `n012–n018` 七个事件的小节归属/小节内onset改变；18个音高、类型、时值、附点、声部、倚音、连音比全部保持。`sem-measure-duration-conflict-003/004` 两条不确定性随错误分组一并消失（R172该行4条→2条继承提示）。
- 回归：Python **126/126 OK**（[日志](artifacts/after-slice76/logs/python-unittest.log)）；四套JVM **1441/1441、0失败/0错误/0跳过**（核心识别380、MusicXML104、App928、CLI29；[JUnit汇总](artifacts/after-slice76/junit-summary.json)、[Gradle日志](artifacts/after-slice76/logs/gradle-regression.log)）。

### 81.4 真实最终App R173：15页全部 READY/SAVED，只有第11页XML与整本改变

- `MODE=release bash ios/build_app.sh` 重建同一源码的模拟器 release 包，可执行 SHA-256 **`c558ee739213c8d82bace496a477dacd2d66da4c81888faabef79a3258072a6c`**；全新 `simctl create` 空 iPad 模拟器 **D053-FinalEntry-R173**（UDID `51FEDFA9-2401-4887-87A1-CF419B43AB81`）安装同哈希，夹具仍唯一原15页PDF `36f29a89…70b1`；真实宿主18958/捕获代理18956，[身份](artifacts/after-slice76/simulator-identities-r173.json)、[宿主身份](artifacts/after-slice76/host-identity.json)、[release构建日志](artifacts/after-slice76/logs/build_app_release.log)。
- 真实UI导入原PDF、逐页识别→校对→确认→保存：**第1–15页全部 READY 并 SAVED**，待确认数 **`0/4/2/0/0/1/0/0/12/7/0/3/0/6/3`**（第11页由 R172 的2处降为0处，正是 p010-s02 两条冲突不确定性消失）；点「打开曲谱」真实读谱 **`第 1 / 28 页`**，杀进程普通重开后仍 **`第 1 / 28 页`**。XCUITest **1 passed / 0 failed / 0 skipped**，`result=Passed`，进程 exit 0；[UI日志](artifacts/after-slice76/logs/xcodebuild-r173-whole-book.log)、[xcresult摘要](artifacts/after-slice76/xcresult-summary-r173.json)。
- 真实App本次共捕获 **63份**响应，全部HTTP200且身份=`aca7a7a5…b4ed`，**63/63与真实worker重放逐字节相同**；与R172相比**只有 p010-s02 变化**（其余62份逐字节同）。[实捕目录](artifacts/after-slice76/app-request-capture-r173/)、[代理日志](artifacts/after-slice76/logs/proxy-r173.log)。
- 落盘归档 **15页XML+唯一整本**：[保存摘要](artifacts/after-slice76/saved-musicxml-r173.json)、[归档XML](artifacts/after-slice76/generated-r173/)。**14页XML与R172逐字节相同**；只有 **第11页 `rqp-36f29a89b7d1cbfb-10.musicxml`** 和**整本 `mx-book-36f29a89b7d1cbfb.musicxml`** 改变。整本 **819,015 B / SHA-256 `550eb0502beaa68161dfe78a9aaf97433ddfe9ebfe8d42076453dd76dd11c47e` / 1440 TPQ / 225小节（R172 224）/ 3226 note / 48休止 / 31 grace / 903 time-modification / 14分页标记**——多出的正是被恢复的那一个印刷小节。
- 速度如实记录（本轮不以速度为验收）：按既有 confirm→ready 口径 **5.806–10.596秒、中位7.382、均值7.702**；13/15页≤10.0秒，第1页10.596秒、第6页10.017秒略超，故**本次运行不宣称15/15≤10秒**；仍仅模拟器、真机未测。
- 独立审计 **48/48**：[`audit_d053_slice76_interior_measure.py`](audit_d053_slice76_interior_measure.py) 不导入生产者/App，只读锁、raw行、重放、R172/R173实捕、落盘XML与日志/结果包，核对上述每项；[审计报告](artifacts/after-slice76/audit-r173-interior-measure.json)、[验证汇总](artifacts/after-slice76/validation-summary.json)。`D053_running_not_accepted=true`、`D053_closed=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。

### 81.5 覆盖账与下一轮

- 冻结独立语义真值现覆盖 **15/63系统、837/3226事件**，全等 **837/837**（旧14系统819仍全对，新增 p010-s02 **18/18**）；同份真值里独立“书写音高+节奏/声部”共 **6系统209事件**。仍有 **48系统2389事件**没有独立节奏/声部真值；整本全字段准确率仍不足99%，不能报G-A通过。速度暂停继续磨（R172模拟器release成果保留，本轮未宣称速度达标）。

**下一轮计划项（只继续 D-053 的唯一当前条）**：按同一方法对下一个未覆盖系统做两名互相独立的中性图盲读、逐字段断言一致后冻结真值，再对同一最终包（或同一 worker 输出）评分；查出真实错误仍先按通用根因修复、一修一验收，不改真值期望、不按系统名特判；逐系统补齐剩余 48系统/2389事件 的独立真值并处理真实错误，直至整本全字段严格>99%再同包上 iPad 真机复测。不开始 #06、不宣称 D-053/G-A/G-B 通过。

**第七十六段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053；完成项=根因（p010-s02 缺内部小节框）定位与通用恢复、63重放62份逐字节同仅该行变、冻结真值由11/18→18/18且5小节[4,3,4,3,4]、Python126/126与JVM1441/1441、重建release App R173真实15页全READY/SAVED且仅第11页与整本XML改变、独立审计48/48；新登记独立缺陷0；下一轮=继续独立盲读剩余48系统/2389事件并冻结评分、修真实错误；不宣称 D-053/G-A/G-B 通过、不开始#06。

## 82. 第七十七段：p010-s04 独立盲读冻结；低音半休止漏检与三连音被并发休止误伤的通用修复；真实worker重放25/25全字段全对（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running），按用户 2026-12-24 新优先级只攻准确性；本轮不磨速度、不改权重/阈值/真值期望、不按系统名特判。**完成项**：对下一个未覆盖系统做两名互相独立的中性图盲读、逐字段断言一致后冻结真值，对未改 R173 真实响应评分暴露漏低音半休止；按通用根因修休止像素证据和并发声部三连音残差，真实 worker 协议重放 63 请求验收。**新登记独立缺陷 0；查出的休止/三连音错误并入 D-053 既有残余，D-053 仍不验收、不开始 #06。**

### 82.1 独立盲读冻结 p010-s04：25 事件＝20音＋5个低声部半休止，全字段一致

- **中性输入**：从 R173 真实 App 第11页第4系统裁图 `044-p010-s04.crop.png`（2364×244，SHA-256 `45f994cf…b26cb`）只复制/RGB/2×Lanczos/三块重叠放大，无标注或模型文本；[中性元数据](artifacts/after-slice77/neutral/p010-s04/neutral-metadata.json)。
- **两名独立盲读员** `reader-a77`、`reader-b77` 只见中性 PNG，互不见对方或任何识别结果/真值，各自写出 [盲读A](artifacts/after-slice77/blind/blind-a-p010-s04.json)（SHA `10db0e4e…ec87`）、[盲读B](artifacts/after-slice77/blind/blind-b-p010-s04.json)（SHA `a982c3bd…3b2b`）。逐事件比较 **25/25 事件 × 15字段零分歧**：`[4,5,5,8,3]`、5小节、声部1与2；每小节声部1共2拍、声部2半休止2拍。20个书写音高的顺序亦与外部固定 r218 第11页印刷音高序列0基索引 **81..100** 唯一连续完全一致（仅音高旁证，不参与节奏裁定）。
- **内容**：声部1 M1 `A4`附点八分-`G4`十六分-`A4`四分；M2 `A4-E5-A4-E5`四个八分；M3 `G5`八分-`G5`十六分-`E5`十六分-`D5`四分；M4 `E5-G5`两个八分、`E5-G5-E5`三个十六分三连音[3,2]（各1/6拍）、`D5-B4`两个十六分；M5 `A4-A4`两个四分。**每一小节同时有一个声部2半休止**（符头实心矩形**坐在**谱表下方加线上，时值2拍、onset0），不是空小节，也不是全小节休止横杠。
- **冻结裁定**：[`truth-p010-s04-visible-full.json`](truth-p010-s04-visible-full.json)（SHA-256 `7926c90af16106a04e18cb2d9c37441a1a508a127b47db4c1b4d7d678242f331`），由 [`build_d053_p010_s04_full_truth.py`](build_d053_p010_s04_full_truth.py) 对A/B逐字段断言一致、核对5张中性图哈希和r218唯一匹配后写出；裁定范围为**书写音高+可见类型/时值/附点/onset/声部/倚音/三连音比+印刷小节归属**，不冒称真人签名，不裁定印刷拍号、连线含义、指法或bBox。

### 82.2 对未改 R173 真实响应评分：25事件只剩22事件，恰好漏掉 M2/M4/M5 三个声部2半休止

- [`score_d053_p010_s04_slice77.py`](score_d053_p010_s04_slice77.py) 直接读冻结真值与 R173 真实响应 `044-p010-s04.response.raw.json`（line_result_sha256 `caa32ee7…72dc`，结果哈希绑定），见 [修复前评分](artifacts/after-slice77/score-p010-s04-R173-before.json)。
- R173 输出 **22事件/5小节 `[4,4,5,7,2]`**；缺的正是 `(小节2,声部2,onset0)`、`(4,2,0)`、`(5,2,0)` 三个半休止。已有22个事件的音高/类型/时值/附点/onset/声部/倚音/三连音比/小节序号全部正确。三条 uncertainty 原文 `sem-rest-outside-measure-frame-002/004/005` 已明说检测器给了 raw `rest_half` 却因纵向框守卫未投影——不是无依据猜测，而是 raw 有证据却被误拒。其余两小节半休止因刚好有同墨迹的零置信度形态学音符鬼影、走既有鬼影配对旁路才被保留。

### 82.3 根因一：低音半休止实心墨迹证明的两处过紧栅格假设

- 输入是 R173 同一真实请求，worker 走 `raw-adaptive` 行；`p010-s04` 五条 `rest_half` 原始行均高置信（0.739–0.978）、`voice_slot=2`（属性概率 0.9888–0.9985）、`staff_position=-6`，是真实下面的第二声部半休止。`_solid_low_half_rest_below_frame` 负责在休止位于五线框下方时要求真实实心矩形墨迹；它在真实2380px行上误拒四条：
  1. `bottom=int(floor(rest_box[3]))` 把恰好越过整数边界的亚像素最后一行也算入；真实字形盒底 204.3/204.1/203.9，最后一行已无墨，`all(row>=0.75*core)` 必败。改为**只采样像素中心落在检测连续框内**的行（`ceil(y0-0.5)..floor(y1-0.5)`），不放松实心墨迹要求。
  2. 真实字形盒宽16.5px/高12.0px＝**1.375**，旧宽高比下限1.40仅差1.8%就拒绝；仅在原有更宽于高的守卫内把下限调为**1.25**，宽/高范围14–20/8–14px、置信度、voice属性概率、墨迹实心度、框间距等全部保留。
- 单测新增 `test_low_solid_half_rest_accepts_fractional_bottom_row_and_short_aspect`：合成一个16.5×12.0、底边210.3的实心半休止应接受为 half/duration2/voice2；同一形状删掉中间一行墨迹仍必须拒收。未改任何 raw 行、权重、全局阈值、模型或真值。

### 82.4 根因二（修好休止后暴露）：通用三连音残差把并发声部2半休止也减了，导致 M4 三连音丢拍

- 只修休止后，`p010-s04` M4 半休止被接受，但通用 `_reconcile_triplet_measures` 把全小节所有非三连音事件（含声部2的2拍半休止）都加进 `non_triplet_total`，`2拍 - (声部1非三连音1.5拍 + 声部2休止2拍) <0`，整组三连音对账被拒；M4 三个十六分三连音被输出成普通十六分（各1/4拍），且末尾D/B onset 错位。此中间态对真值仅20/25全字段全对（音高25/25、休止已全对，仅三连音/onset三音与M4溢出）。
- 通用修复：在 `_reconcile_triplet_measures` 内按**具体声部**分别累计该声部非三连音事件时值并求该声部残差/组数；其它声部不参与本声部残差，但所有非三连音事件仍须有已支持时值。这样同时保留原单声部行为与并发不同声部（各按自己的小节时钟），不按系统/小节特判。单测新增 `test_triplet_residual_ignores_concurrent_lower_voice_half_rest`：满小节十二个十六分三连音＋同小节声部2半休止，必须仍得12个1/6拍三连音[3,2]＋1个half/2/voice2，13事件。
- 身份：`semantic_producer.py` 最终源身份 **`5fee086d219624c6c5a56815c552c5035d5b6f3f84f765ec9f90df1d30101f0c`**（中间仅修休止时 `45e81c75…f0c`），lock 与 `LocalRecognitionHost.kt` 同值；权重 `0d62838e…22cd`、params `20a813f4…9b55`、device cpu 不变。只改 `semantic_producer.py`、其单测、lock、App身份常量。

### 82.5 同一63真实请求重放与冻结真值评分：p010-s04 25/25全12字段全对

- [`replay_d053_slice77_worker.py`](replay_d053_slice77_worker.py) 按 R173 实际顺序经真实 `worker.py` JSON-RPC 重放 R173 的63份真实裁图/manifest。**63/63返回绑定最终源身份**；**61/63份 `line_result_json` 与 R173 逐字节相同**，仅 `p010-s04`、`p010-s05` 变化。[重放汇总](artifacts/after-slice77/replay-r174/replay-summary.json)、[日志](artifacts/after-slice77/logs/replay.stdout.txt)。
- `p010-s04`：结果SHA `1d042523580c…f8e75`，**25事件/5小节 `[4,5,5,8,3]`**；对未改冻结真值 **25/25 全12字段全对**、0缺失/0多出/0字段错配（音高25/25、节奏语义25/25）；每小节两声部总时值4拍、声部1为2拍且声部2半休止2拍；三连音3个十六分恢复为各1/6拍＋[3,2]、M4末尾D/B回到3/2与7/4。修复前22事件全对、缺3休止；修复后25/25。[修复后评分](artifacts/after-slice77/score-p010-s04-replay.json)。
- `p010-s05`（**尚未盲读、未冻结真值，不计准确率**）：同一低音半休止通用修复使它由28事件→31事件，M2/M4/M5新增3个 half/2/voice2/onset0；26个原有音高/节奏语义全部不变，仍剩 `sem-rest-outside-measure-frame-006`（该条 voice属性概率0.8744低于既有0.90门槛）未投影。它进入下一轮盲读核对，不因“看起来对”就计为正确。
- 回归：Python **128/128 OK**（[日志](artifacts/after-slice77/logs/python-unittest.log)）；四套JVM **1441/1441、0失败/0错误/0跳过**（核心识别380、MusicXML104、App928、CLI29；[JUnit汇总](artifacts/after-slice77/junit-summary.json)、[Gradle日志](artifacts/after-slice77/logs/gradle-regression.log)）。独立审计 [`audit_d053_slice77_rest_triplet.py`](audit_d053_slice77_rest_triplet.py) **42/42**（[审计报告](artifacts/after-slice77/audit-r174-rest-triplet.json)）只读锁/盲读/真值/评分/重放/日志/二进制，不导入生产者。`D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`real_app_whole_book_run_for_final_binary=false`、`new_independent_defect=null`。
- 同一源码 `MODE=release bash ios/build_app.sh` 重建 release 模拟器包成功（exit0；[构建日志](artifacts/after-slice77/logs/build_app_release.log)），可执行 SHA-256 **`2b251202f17fc14c65b3374ff1f8f47533c48a92325d2db1414aff9b622dbae1`**。**该最终二进制尚未重新安装进全新模拟器跑真实15页导入→识别→校对→确认→保存整本流程，也尚未上iPad真机；本轮不宣称最终真实App复验完成。**

### 82.6 覆盖账与下一轮

- 冻结独立语义真值新增 p010-s04 的25事件后共 **16/63系统、862/3226事件**，对同一最终worker输出 **862/862全等**（旧15系统837仍全对，新系统25/25）；其中独立“书写音高+节奏/声部”共7系统234事件。仍余 **47系统2364事件** 没有独立节奏/声部真值；整本全字段准确率仍不足99%，不能报G-A；速度本轮未改未测，不报G-B，真机未测。
- **下一轮计划项（只继续 D-053 当前条）**：先把已重建的同一最终 release 二进制 `2b251202…dbae1` 装进全新空模拟器，真实走完15页并落盘，实捕63响应与真实worker重放逐字节对齐、确认只有第11页相关XML/整本变化；再用同一方法对下一个未覆盖系统（优先 p010-s05，其半休止仍待独立盲读核对）两名独立盲读冻结评分，修真实错误。不开始 #06，不宣称 D-053/G-A/G-B 通过。

**第七十七段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053；完成项=p010-s04双盲读冻结25事件、R173评分发现漏3半休止、低音半休止栅格边界+宽高比通用修复、并发声部三连音残差按声部通用修复、真实worker63重放61同2变且p010-s04 25/25全字段全对、Python128/128/JVM1441/1441/独立审计42/42、release二进制重建未跑整本；新登记独立缺陷0；下一轮=最终release真实App15页整本复验＋继续盲读剩余47系统、优先p010-s05；不宣称达标、不开始#06。

## 83. 第七十八段：p010-s05 独立盲读冻结；低位半休止边界 voice 概率用完整归一化后验证明的通用修复；R174/R175 真实 release App 15页整本全保存、32/32全字段全对（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running）；上一段留下的下一项是最终 release App 整本复验与下一未覆盖系统盲读。本轮按用户 2026-12-24 新优先级继续只攻准确性，不改权重、模型、输入、契约或真值期望。**完成项**：两名独立盲读员冻结 p010-s05，查出并通用修复最后一个低音半休止的后验边界漏检，旧源码 R174 与新源码 R175 均在全新空模拟器真实跑完15页全保存、打开并杀进程重开；新登记独立缺陷0，D-053 仍未验收，不开始 #06。

### 83.1 独立盲读冻结 p010-s05：32 事件＝26 音＋6 个低声部半休止，全字段一致

- **中性输入**：从 R173 真实 App 第11页第5系统裁图 `045-p010-s05.crop.png`（2364×262，SHA-256 `28b8f83c…dbbfc`）只做 RGB 转换、2×Lanczos 及三块重叠放大；无标注、无识别文本。[中性元数据](artifacts/after-slice78/neutral/p010-s05/neutral-metadata.json)；R174 实捕同裁图 SHA 仍为 `28b8f83c…dbbfc`。
- **两名独立盲读员** `reader-a78`、`reader-b78` 只见 `neutral/p010-s05/` 的元数据与五张 PNG，互不见对方或任何识别输出、真值、历史。各写 [盲读A](artifacts/after-slice78/blind/blind-a-p010-s05.json)（SHA `61bd9061…4df3a8`）与 [盲读B](artifacts/after-slice78/blind/blind-b-p010-s05.json)（SHA `0f0904a0…ac9356`）。逐事件比较 **32/32 事件 × 15字段零分歧**：6小节、事件数 `[7,4,7,4,5,5]`，声部1与2；每小节声部1共2拍，声部2为一个 onset0/时值2的半休止。
- **内容**：高音声部为 M1 `A5`八分–`C6`八分–`D6/C6/D6/C6`四个十六分；M2 `A5`八分–`E6`八分–`D6`四分；M3 与M1同型；M4 `A5`八分–`C6`八分–`A5`四分；M5 `A5-E6-A5-E6`四个八分；M6 `G6`八分–`G6/E6`两个十六分–`D6`四分。每一小节同时有一个坐在谱表下方加线上的实心矩形低声部半休止（type half、duration 2、onset 0、voice 2）。26个书写音高顺序与外部固定 r218 第11页印刷音高序列0基索引 **101..126** 唯一连续完全一致（仅音高旁证，不参与节奏/声部裁定）。
- **冻结**：[`truth-p010-s05-visible-full.json`](truth-p010-s05-visible-full.json)（SHA-256 `d3ef3cf35d44c3d0cc1779e5d53b0400d394bebf11e65b4f786eba376623bfd2`），由 [`build_d053_p010_s05_full_truth.py`](build_d053_p010_s05_full_truth.py) 对A/B逐字段断言一致、核对五张中性图哈希及r218唯一匹配后写出。读者A把休止的“整小节休止被移到谱表下方”称名与按可见二分符形称 `half` 的差异写入 uncertainty；两名读者仍独立选择同一可见符形 half/2/onset0/voice2，且所有实质事件字段一致，冻结为 half 并在审计中保留该说明。裁定范围为**书写音高+可见类型/时值/附点/onset/声部/倚音/三连音比+印刷小节归属**；不冒称真人签名，不裁定印刷拍号、连线含义或指法。

### 83.2 未改 R174 真实输出评分：31/32，唯一漏掉 M6 声部2半休止

- [`score_d053_p010_s05_slice78.py`](score_d053_p010_s05_slice78.py) 对旧源 `5fee086d…1f0c` 的 R174 真实响应（line_result_sha256 `96a6db8f…7843`）评分：[修复前](artifacts/after-slice78/score-p010-s05-R174-before.json) 仅 **31事件/6小节 `[7,4,7,4,5,4]`**；M6总时值只有2拍（应4拍），缺失恰为 `(m6, voice2, onset0)` 的一个 `half/2` 休止。已有31事件在音高/类型/时值/附点/onset/声部/倚音/三连音比/小节序号全部正确。两条继承性 uncertainty 不变，仍剩的原证据提示是 `sem-rest-outside-measure-frame-006`。

### 83.3 通用根因：`_solid_low_half_rest_below_frame` 只看单一 `attr_p>=0.90`，真实第6个后半休止为 0.8744 但完整后验仍压倒性

- p010-s05 同次真实请求 raw-adaptive 的第50条为：`rest_half`、conf=0.962、xyxy `[1973.4,209.8,1989.6,220.8]`、bbox宽16.16/高11.03、`staff_position=-6`（0.8465）、`voice_slot=2` **attr_p=0.8744**；完整 `attr_dist.voice_slot` 为 `{1:0.052, 2:0.8744, 3:0.0688}`（四项舍入和0.9952）。同列上方还有高置信 voice1 的 `G6` 八分 raw（conf .912、voice attr_p .9951），支持声部2。真实图是6个同形低位半休止中的最后一个；前5个后验0.9265–0.9711已通过，第6个只因 **0.8744<0.90** 在实心墨迹证明之前被旧单值门拒掉。
- **最小通用修改**：[`semantic_producer.py`](../../../../tools/local-pitch-detector/semantic_producer.py) 保留 >=0.90 的原路径及其余全部证据门（raw conf≥0.5、class rest_half、half/duration2/dots0、voice 1/2/3、尺寸14–20×8–14、宽高比1.25–2.1、位于节框下方0–8px、真实灰度实心宽条覆盖等）。仅在 **[0.85, 0.90)** 边界带新增 `_borderline_low_half_rest_voice_is_corroborated`：raw 行必须带完整的有限三槽 `attr_dist.voice_slot`，其和归一化到1（±0.01），指定声部与 `attr_p` 相符（±0.005）且≥0.85，**所有竞争声部≤0.10**。此处真实0.8744对最高竞争0.0688，比值12.7，明显占优。裸0.89没有完整分布仍拒，<0.85仍拒；不按系统名、小节号或正样本特判。
- 单测新增 `test_borderline_low_half_rest_requires_complete_dominant_voice_distribution`：真实形态/0.8744/完整分布正例得到一个 `half/2/voice2/onset0`；裸scalar、0.849、竞争0.12、attr_p与分布不符、缺槽、不归一化等6个反例均拒。既有0.90正例、裸0.89反例、无墨行/空白反例全部保留。Python全量 **129/129 OK**。
- 身份：源身份 `5fee086d…1f0c` → **`8e87e038e2480c5139e0c8277fe45e8593a6fef8ed6893e052e0498719c75f76`**；lock 与 LocalRecognitionHost 同值，新 worker `--print-identity` 同值；权重 `0d62838e…22cd`、params `20a813f4…9b55`、device cpu 未变。

### 83.4 R174：旧源 release 二进制 `2b251202…dbae1` 完成真实整本复验

- 全新 `simctl create` 空 iPad 模拟器 **D053-FinalEntry-R174**（UDID `BE364669-E498-47C2-AA53-1B1BCF085617`）安装同哈希旧源 release，唯一夹具仍原15页PDF `36f29a89…70b1`；真实UI导入→逐页识别→校对→确认→保存→打开→杀进程重开。**第1–15页 READY 且 SAVED**，待确认数 `0/4/2/0/0/1/0/0/12/7/0/3/0/6/3`，点“打开曲谱”读 `第 1 / 28 页`，杀进程普通重开仍 `第 1 / 28 页`。XCUITest **1 passed / 0 failed / 0 skipped、exit0**；[身份](artifacts/after-slice78/simulator-identities-r174.json)、[计时（仅诊断，不作速度验收）](artifacts/after-slice78/r174-app-timings.json)、[日志](artifacts/after-slice78/logs/xcodebuild-r174-whole-book.log)、[xcresult摘要](artifacts/after-slice78/xcresult-summary-r174.json)。
- 实捕 **63份 HTTP200** 均绑定旧源 `5fee086d…1f0c`，与 R173 的旧源 worker 重放 **63/63逐字节相同**；对 R173真实App实捕只有 **p010-s04（22→25事件）与 p010-s05（28→31）** 改变，正是上一段已定位的两处低音半休止修复。[实捕](artifacts/after-slice78/app-request-capture-r174/)、[代理日志](artifacts/after-slice78/logs/proxy-r174.log)。
- 落盘 **15页XML+唯一整本**：[摘要](artifacts/after-slice78/saved-musicxml-r174.json)、[归档](artifacts/after-slice78/generated-r174/)。对R173仅第11页 `rqp-…-10.musicxml` 与整本改变，其余14页逐字节相同；整本 **820,366 B / SHA-256 `e0056d72…bb04c` / 225小节 / 3232 note元素 / 54休止 / 31 grace / 903 time-modification / 14分页标记**。R174实跑confirm→校对 **6.374–16.390秒**（2页>10秒）仅记录为诊断，本轮不磨速度、不宣称G-B；那2页超时可能受并行回归影响，未作任何速度结论。

### 83.5 新源固定重放与 R175 最终 release 真实整本：p010-s05 32/32全12字段全对

- [`replay_d053_slice78_worker.py`](replay_d053_slice78_worker.py) 用最终源 `8e87e038…f76` 对 R174 实捕63请求经真实 `worker.py` JSON-RPC 重放：[汇总](artifacts/after-slice78/replay-r175/replay-summary.json)。**63/63绑定最终源；62/63份 `line_result_json` 与R174逐字节相同，只有 p010-s05 变化**（line_result_sha `96a6db8f…7843` → **`97de6eee3136de25c6767869edd3f3db9704287dd1485da21b3df034b30ce8b8`**）。p010-s05 **31→32事件**，新增仅为M6 `r006 half/duration2/dots0/onset0/voice2`；删去 `r006` 后其余31个事件逐字段与R174原输出完全相同，只移除 `sem-rest-outside-measure-frame-006` 不确定性并在M6加入既有 `rest_projected_from_high_confidence_raw_rows` 与 `lower_voice_half_rest_below_measure_frame_projected_from_solid_raw_glyph_pixels` 两条warning；所有其它小节/顶层字段/谱号调号拍号状态不变。
- [`score_d053_p010_s05_slice78.py`](score_d053_p010_s05_slice78.py) 对未改冻结真值评分：[修复后重放](artifacts/after-slice78/score-p010-s05-replay.json) **32/32全12字段全对**，0缺/0多/0错配；6小节 `[7,4,7,4,5,5]`，每小节两声部合计各4拍，声部1各2拍、声部2半休止各2拍；书写音高32/32（含休止的pitch三类等值）与8语义字段32/32。
- 同一新源码 `MODE=release bash ios/build_app.sh` 重建release模拟器包exit0，可执行SHA-256 **`aacbbb74654d2acaef377d8c4b2434e7947498738681fb66043b8bf70a392270`**；[构建记录](artifacts/after-slice78/logs/build_app_release.exit)。全新空模拟器 **D053-FinalEntry-R175**（UDID `FC8460B6-5111-43E0-A5E6-54E27CACE460`）安装同哈希，[身份](artifacts/after-slice78/simulator-identities-r175.json)、[宿主身份](artifacts/after-slice78/logs/host-identity-r175.json)、[release构建日志](artifacts/after-slice78/logs/build_app_release.log)。真实UI导入同一15页PDF并走完识别→校对→确认→保存→打开→杀进程重开：**第1–15页 READY/SAVED**，待确认数仍 `0/4/2/0/0/1/0/0/12/7/0/3/0/6/3`，打开及普通重开均 **`第 1 / 28 页`**，XCUITest **1 passed/0 failed/0 skipped、exit0**；[UI日志](artifacts/after-slice78/logs/xcodebuild-r175-whole-book.log)、[xcresult摘要](artifacts/after-slice78/xcresult-summary-r175.json)、[计时诊断](artifacts/after-slice78/r175-app-timings.json)。
- R175实捕 **63/63 HTTP200** 均绑定最终源，且与上述固定源worker重放 **63/63逐字节相同**；对R174真实App实捕 **只有 p010-s05** 改变。p010-s05真实响应 `response_sha256=1294397e…30c`、line_result_sha256=`97de6eee…e8b8`，直接评分亦32/32全字段。[实捕](artifacts/after-slice78/app-request-capture-r175/)、[代理日志](artifacts/after-slice78/logs/proxy-r175.log)。
- 落盘归档 [15页XML+整本](artifacts/after-slice78/saved-musicxml-r175.json)、[XML](artifacts/after-slice78/generated-r175/)。对R174只有第11页XML与整本改变、其余14页逐字节相同；整本 **820,591 B / SHA-256 `3374a6d79061b79620bf95eef2a2d38be30e0c00c1c110b25ea5c2529aa43706` / 1440 TPQ / 225小节 / 3233 note元素 / 55休止 / 31 grace / 903 time-modification / 14分页标记**；第11页XML 32,227 B / `36b96468…e4f883` / 26小节 /143元素/16休止。新增的恰是1个休止，其余整本结构计数不变。
- 回归：Python **129/129 OK**（[日志](artifacts/after-slice78/logs/python-unittest.log)）；四套JVM **1441/1441、0失败/0错误/0跳过**（核心识别380、MusicXML104、App928、CLI29；[JUnit汇总](artifacts/after-slice78/junit-summary.json)、[Gradle日志](artifacts/after-slice78/logs/gradle-regression.log)）；release构建exit0。R175模拟器诊断confirm→ready **5.880–9.201秒、中位6.609秒、均值6.899秒、15/15≤10秒**，仅为同次运行记录，**不是G-B验收，未上iPad真机，本轮不以速度为验收**。

### 83.6 独立审计、覆盖账与下一轮

- 独立审计 [`audit_d053_slice78_borderline_rest.py`](audit_d053_slice78_borderline_rest.py) **93/93**：[报告](artifacts/after-slice78/audit-r175-borderline-rest.json)、[验证汇总](artifacts/after-slice78/validation-summary.json)。不导入生产者/App，只读锁/源码/盲读/真值/评分/R174重放/R174与R175实捕/落盘XML/日志/xcresult/安装二进制，复算全部；`D053_running_not_accepted=true`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`real_app_whole_book_run_for_final_binary=true`、`new_independent_defect=null`。
- **覆盖账**：冻结独立语义真值新增 p010-s05的32事件后共 **17/63系统、894/3226事件**，对最终源输出 **894/894全等**；其中同时有独立书写音高+节奏/声部的是 **8系统266事件**。仍余 **46系统2332事件** 没有独立节奏/声部真值；整本全字段准确率仍不足99%，不能报G-A；G-B仅在模拟器记录15/15≤10秒，不改称iPad真机通过。
- **下一轮计划项（只继续 D-053 当前条）**：按同一方法对下一个未覆盖系统做两名互相独立的中性图盲读，逐字段断言一致后冻结真值，对同一最终源/真实响应评分；查出真实错误按通用根因一次只修一处、回归后重放与真实验收，不改真值期望、不按系统名特判；逐系统补齐剩余 **46系统2332事件** 并处理真实错误，直至整本全字段严格>99%再同最终包上iPad真机复测。不开始 #06、不宣称 D-053/G-A/G-B 通过。

**第七十八段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053；完成项=p010-s05双盲读冻结32事件（26音+6低声部半休止）、R174评分发现仅缺M6一个半休止、低位半休止边界voice后验的完整分布通用证明修复、Python129/129/JVM1441/1441、R174旧源与R175最终release均真实15页全保存/打开/重开、63实捕对齐且修复仅p010-s05 31→32字段全对、R175整本仅第11页/整本变化且多1休止、独立审计93/93；新登记独立缺陷0；下一轮=继续盲读剩余46系统2332事件并修真实错误；不宣称达标、不开始#06。
## 84. 第七十九段：p011-s01 双盲读冻结34/34全字段；未改R175最终源真实响应零缺漏零错配（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running），按用户 2026-12-24 新优先级只攻准确性；上一段收尾留下的下一项是继续独立盲读下一个未覆盖系统并评分。**完成项**：第12页第1系统 `p011-s01` 从R175真实App最终源裁图生成中性放大图，两名互相独立的读谱员仅看中性像素逐字段读谱并零分歧；冻结独立真值后用未改的R175真实响应评分34/34；未改任何产品源码、权重、阈值、契约、测试或旧真值。**新登记独立缺陷0；D-053仍未验收，不开始#06。**

### 84.1 中性输入与双盲读 p011-s01：34事件＝32音＋2个低声部半休止、5小节

- **中性输入**：从R175最终源真实App捕获 `artifacts/after-slice78/app-request-capture-r175/046-p011-s01.crop.png`（2364×276，SHA-256 `50ef2096…0e12`）只复制为RGB、2×Lanczos放大及三块重叠切图；无标注、无识别器文本。生成脚本 [`prepare_d053_slice79_neutral.py`](prepare_d053_slice79_neutral.py)，[中性元数据](artifacts/after-slice79/neutral/p011-s01/neutral-metadata.json)（SHA `0f45322f…9c95`）及五张PNG哈希均已复算。
- **两名独立盲读员** `reader-a79`、`reader-b79` 只见中性PNG，互不见对方、历史、真值或任何识别结果。各自写 [盲读A](artifacts/after-slice79/blind/blind-a-p011-s01.json)（SHA `bec68e21…3903`）与 [盲读B](artifacts/after-slice79/blind/blind-b-p011-s01.json)（SHA `b910aaeb…4364`）。逐事件比较 **34/34事件×15字段零分歧**：5小节、事件数 `[7,3,8,8,8]`；v1每小节总时值恰2拍，v2仅在m1、m2各有一个 `half/2/dots0/onset0` 半休止。
- **内容**：m1 `E6`八分–`G6`八分–`D6/E6/D6/C6`四个十六分＋低声部半休止；m2 `A5/A5`两个四分＋低声部半休止；m3 `A3-E5-C4-E5-D4-E5-E4-E5`；m4 `C4-E5-D4-E5-E4-E5-G4-E5`；m5 `D4-E5-E4-E5-G4-E5-A4-E5`，m3–m5各8个十六分、均一个连续voice1。两名读者各自独立判为单声部连续符梁行；A还在uncertainty中明确考虑过按音区拆声部，但因每个时点仅一个符头、同一组双符梁连接交替音且无独立第二符干/休止而保持voice1，B独立结论相同。32个书写音高与外部固定r218第12页印刷音高序列0基索引 **0..31** 唯一连续完全一致（仅音高旁证）。
- **冻结**：[`truth-p011-s01-visible-full.json`](truth-p011-s01-visible-full.json)（SHA-256 `ad105d7cb9ada0e8a925bd6a28bbc5a9579e203388331c86e7909da1c301a049`），由 [`build_d053_p011_s01_full_truth.py`](build_d053_p011_s01_full_truth.py) 对A/B逐字段断言一致、核对五张PNG哈希及r218唯一连续匹配后写出。裁定范围为**书写音高＋可见kind/type/duration/dots/onset/voice/grace/tuplet＋印刷小节归属**；不裁定印刷拍号、速度文字、弧线含义、指法或bbox，不冒称真人签名。

### 84.2 未改R175最终源真实响应评分：34/34全12字段全对，0缺/0多/0错配

- [`score_d053_p011_s01_slice79.py`](score_d053_p011_s01_slice79.py) 直接读冻结真值与R175真实App响应 `046-p011-s01.response.raw.json`（response SHA `94e12d2a…c8fd`、line_result SHA `546cafb1…0240`、源身份 `8e87e038…5f76`），哈希绑定通过；结果见 [评分报告](artifacts/after-slice79/score-p011-s01-R175.json)。
- **真值34事件、5小节[7,3,8,8,8]**；R175真实输出亦34事件、5小节同分布。全12评分字段（小节号＋8语义字段＋step/alter/octave） **34/34全等**；书写音高32/32、8语义字段34/34；缺0、多0、字段错配0。m1/m2含各声部合计4拍（v1两拍＋v2两个二分休止）、m3–m5各2拍，实际观察总时值与真值逐小节完全一致。R175原有两条仅继承拍号/调号提示仍在，不属于评分字段错配。
- **未改产品**：本轮仅新增中性图/盲读/冻结真值/评分脚本/审计证据；`semantic_producer.py`、`lock.json`、`LocalRecognitionHost.kt`、模型权重、检测参数、契约、回归测试、旧真值均未改。因此不重跑会声称检测同一源码的完整回归，沿用上一段同源 `8e87e038…5f76` 的Python129/129、四套JVM1441/1441、release构建exit0、R175最终二进制 `aacbbb74…270` 真实模拟器15页全保存/打开/重开与63/63固定重放一致；这些是上一段同源证据，不冒充本轮新跑。
- **独立审计**：[`audit_d053_slice79_p011s01.py`](audit_d053_slice79_p011s01.py) **42/42**，只读中性图、两份盲读、冻结真值、R175实捕/评分、锁/宿主身份和r218，复算全部哈希、34×15零分歧、小节时钟、r218唯一匹配、34×12评分、覆盖账与身份；[审计报告](artifacts/after-slice79/audit-p011s01.json)、[验证汇总](artifacts/after-slice79/validation-summary.json)。`D053_running_not_accepted=true`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。

### 84.3 覆盖账与下一轮

- 加p011-s01的34事件后，独立冻结语义真值共 **18/63系统、928/3226事件**，本轮新增34/34全等。仍有 **45系统、2298事件** 未覆盖；整本全字段准确率仍不足99%，不能报G-A；G-B仅上一段模拟器诊断，未改称iPad真机通过。
- **计数校正**：按当前全部 `truth-*.json` 实际字段逐个复算，本轮之前同时含独立书写音高字段与节奏/声部字段的是 **7系统248事件**（p000四系统173＋p010-s02 18＋p010-s04 25＋p010-s05 32），上一段文字“8系统266”有误；它们不影响语义真值主账17/63、894/3226。本轮新增p011-s01 34后为 **8系统282事件**。
- **下一轮计划项（只继续 D-053 当前条）**：对下一个未覆盖系统（`p011-s02`）按同一方法用两名互相独立的读谱员只见中性放大像素逐字段读谱，断言一致后冻结；对未改R175最终源真实响应评分；若有真实错误则通用根因一次只修一处并回归、重放与真实验收，否则继续下一未覆盖系统。直至补齐剩余45系统/2298事件并处理真实错误，整本全字段严格>99%后再同最终包上iPad真机复测。不开始#06、不宣称D-053/G-A/G-B通过。

**第七十九段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053；完成项=p011-s01中性裁图、双盲读34事件×15字段零分歧并冻结真值、未改R175真实输出34/34全12字段全对、独立审计42/42、覆盖升至18系统928事件；新登记独立缺陷0；下一轮=继续p011-s02双盲读冻结评分并按通用根因处理真实错误；不宣称达标、不开始#06。
## 85. 第八十段：p011-s02 双盲读冻结40/40全字段；R175最终源真实三音和弦输出零错漏（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running），按用户 2026-12-24 准确性优先。**完成项**：对第12页第2系统 `p011-s02` 只给中性放大图做两名独立盲读；冻结真值后对未改R175最终源真实App响应评分40/40。未改任何产品源码、权重、阈值、契约、测试或旧真值。**新登记独立缺陷0；D-053仍未验收，不开始#06。**

### 85.1 中性输入与双盲读：40音、0休止、5小节，含同干三音和弦

- 中性输入来自R175真实App捕获 `artifacts/after-slice78/app-request-capture-r175/047-p011-s02.crop.png`（2364×214，SHA `b05110e9…10c0`）只做RGB、2×Lanczos及三块重叠切图；[元数据](artifacts/after-slice80/neutral/p011-s02/neutral-metadata.json)（SHA `9d67d623…b7b78`）、五张PNG哈希均已复算，生成脚本 [`prepare_d053_slice80_neutral.py`](prepare_d053_slice80_neutral.py)。
- 两名独立盲读员 `reader-a80`、`reader-b80` 只见中性PNG。[盲读A](artifacts/after-slice80/blind/blind-a-p011-s02.json)（SHA `e5a2f5f7…256d`）、[盲读B](artifacts/after-slice80/blind/blind-b-p011-s02.json)（SHA `0a545667…329b`）比较 **40/40事件×15字段零分歧**。印刷起始小节号为151，冻结内部 `measure_ordinal` 为1..5映射151..155；事件数 `[8,8,6,6,12]`、voices=1、无休止/装饰音/连音组/临时变音。
- m1为 `D4-E5-E4-E5-D4-E5-E4-E5` 八十六分；m2为 `D4-E5-E4-E5-G4-E5-A4-E5` 八十六分；m3/m4各两个四分音符三音同干和弦（onset0、1，自上而下 `A5+E5+D5`）；m5四个八分音符三音同干和弦（onset0、1/2、1、3/2，前两列 `A5+E5+D5`、后两列 `C6+E5+D5`）。D5与E5二度使D5符头物理左移，但同一符干/同一列/同onset/同声部；A的8条uncertainty只记该列心x约定，B无不确定项，15字段及声部归属完全一致。40个音高顺序与外部固定r218第12页0基索引 **32..71** 唯一连续匹配。
- [`truth-p011-s02-visible-full.json`](truth-p011-s02-visible-full.json)（SHA `d899fc4fde061edb09ba6297190b8f315c4a46085b515a5ab163d892cbfb55af`）由 [`build_d053_p011_s02_full_truth.py`](build_d053_p011_s02_full_truth.py) 验证A/B、中性哈希、40音r218、和弦分组及单声部时钟（每小节均2个四分音符时长）后写出；不裁定印刷拍号、和弦名称、弧度或精确非列心x偏移，不冒称真人。

### 85.2 未改R175真实输出评分：40/40全12字段全对

- [`score_d053_p011_s02_slice80.py`](score_d053_p011_s02_slice80.py) 读冻结真值与R175真实App捕获 `047-p011-s02.response.raw.json`（response SHA `5b5f97e0…04ae`，line_result SHA `f88a84d0…8019`，源身份 `8e87e038…5f76`）；[评分报告](artifacts/after-slice80/score-p011-s02-R175.json) **40/40全12字段全对**，0缺失/0多出/0字段错配；语义8字段40/40、书写音高40/40。每小节时钟跨度为2拍；m3–m5评分报告逐事件duration之和为6是因为每个和弦有3个同刻同值音符，不是三个独立声部，真值与实测相同，不能误读为小节总跨度6拍。
- 未改产品或测试，沿用同源上一段Python129/129、四套JVM1441/1441、release构建exit0、R175真实最终包15页全保存/打开/重开和63/63固定重放一致证据；本轮不重跑也不冒充新一轮回归。
- 独立审计 [`audit_d053_slice80_p011s02.py`](audit_d053_slice80_p011s02.py) **44/44**，只读中性图/盲读/真值/实捕/评分/锁和r218，校验哈希、40×15零分歧、三道和弦分组、同声部时钟、40×12评分与覆盖账；[报告](artifacts/after-slice80/audit-p011s02.json)、[验证汇总](artifacts/after-slice80/validation-summary.json)。`D053_running_not_accepted=true`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。

### 85.3 覆盖账与下一轮

- 加p011-s02 40音后，独立冻结语义真值 **19/63系统、968/3226事件**，本轮新增40/40全等；同时含独立书写音高字段的共 **9系统322事件**。仍余 **44系统2258事件**，整本全字段准确率不足99%，不能报G-A；G-B仅模拟器诊断，真机未测。
- **下一轮计划项（只继续 D-053）**：对下一未覆盖系统 `p011-s03` 同法双盲读、冻结、用未改R175最终源真实响应评分；真实错误按通用根因一次只修一处并回归、重放、真实入口验收，否则继续下一系统；逐系统补齐剩余44系统2258事件，整本全字段严格>99%后再同最终包上iPad真机复测。不开始#06、不宣称D-053/G-A/G-B通过。

**第八十段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053；完成项=p011-s02中性图、双盲读40音×15字段零分歧、冻结含和弦真值、未改R175真实输出40/40全字段全对、独立审计44/44、覆盖升至19系统968事件；新登记独立缺陷0；下一轮=继续p011-s03双盲读冻结评分；不宣称达标、不开始#06。
## 86. 第八十一段：p011-s03 双盲读冻结60/60全字段；R175最终源真实二十列三音和弦输出零错漏（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running），2026-12-24准确性优先。**完成项**：第12页第3系统 `p011-s03` 中性图双盲读冻结，未改R175真实输出评分60/60；未改产品源码、权重、阈值、契约、测试或旧真值。**新登记独立缺陷0；D-053仍未验收，不开始#06。**

### 86.1 盲读与冻结：60音、0休止、5小节、20列三音和弦

- R175真实App裁图 `048-p011-s03.crop.png`（2364×220，SHA `b0c77afa…1821`）只经RGB、2×Lanczos、三块重叠切图；[元数据](artifacts/after-slice81/neutral/p011-s03/neutral-metadata.json)（SHA `3b831a7b…fefd`）及五PNG哈希由 [`prepare_d053_slice81_neutral.py`](prepare_d053_slice81_neutral.py)生成。
- 独立盲读 `reader-a81`、`reader-b81` 只见中性图像：[A](artifacts/after-slice81/blind/blind-a-p011-s03.json)（最终SHA `5e62520c…e6e9`）、[B](artifacts/after-slice81/blind/blind-b-p011-s03.json)（最终SHA `bb9da2cd…5bd0`）。最终 **60事件×15字段零分歧**，5小节各12事件；印刷起始号15，内部 `measure_ordinal` 1..5映射15..19。全系统一高声部voice1，20列同干三音八分和弦，每小节4列、onset0/1/2/1/3/2、每音duration1/2；无休止/装饰音/附点/连音组。和弦自上而下：m1 `D6+A5+F5`×2、`E6+A5+F5`×2；m2 `C6+A5+F5`×2、`D6+A5+F5`×2；m3 `E6+A5+F5`×2、`G6+B5+G5`×2；m4/m5均 `A6+E6+C6`×4。末列三音各有向右出裁边的弧，两名读者主判前向tie/slur但一致将其列为裁外续接、不属本真值裁定的tie/slur字段。
- **验证中元数据更正**：冻结前发现B的 `source_png_hashes["whole-2x.png"]` 多抄一字符；让B只重读中性元数据/实际PNG并自查，自身纠正了结果JSON的哈希映射，events未改动；最终五PNG实际哈希、metadata、A/B映射全部一致，B最终SHA `bb9da2cd…5bd0`。此为盲读员文件抄写错误，不是产品缺陷，不影响60×15零分歧。
- [`truth-p011-s03-visible-full.json`](truth-p011-s03-visible-full.json)（SHA `495dc7a14e8deef323c9fb33321732f51ee80876e5a032cf56bcd73440186279`）由 [`build_d053_p011_s03_full_truth.py`](build_d053_p011_s03_full_truth.py) 校验双读、中性哈希、20列和弦、单声部时钟与r218后写出；60书写音高顺序与外部固定r218第12页0基索引 **72..131** 唯一连续完全匹配。不裁定拍号、和弦名称、末列弧含义、指法或bbox，不冒称真人。

### 86.2 R175真实输出评分、独立审计与覆盖

- [`score_d053_p011_s03_slice81.py`](score_d053_p011_s03_slice81.py) 对未改R175真实捕获 `048-p011-s03.response.raw.json`（response SHA `f9723490…18be`、line_result SHA `8f7b7bc8…b7dd`、源身份 `8e87e038…5f76`）按未改真值评分：[报告](artifacts/after-slice81/score-p011-s03-R175.json) **60/60全12字段全对**，缺0、多0、字段错配0；语义/书写音高均60/60，每小节12事件；每小节实际跨度2拍。报告逐事件duration和6拍是每列3个同刻音各计1/2，不是六个声部或6拍跨度。
- 未改产品或测试，沿用上一段同源Python129/129、四套JVM1441/1441、release构建exit0、R175真实最终包15页全保存/重开和63重放一致；不冒充本轮新跑。独立审计 [`audit_d053_slice81_p011s03.py`](audit_d053_slice81_p011s03.py) **45/45**：[报告](artifacts/after-slice81/audit-p011s03.json)、[验证汇总](artifacts/after-slice81/validation-summary.json)；不导入实现，只复算哈希、双读、和弦分组/时钟、r218、评分和覆盖。`D053_running_not_accepted=true`、`new_independent_defect=null`。
- 加p011-s03 60音后，独立冻结语义真值 **20/63系统、1028/3226事件**且新增60/60全等，其中独立书写音高+节奏/声部 **10系统382事件**；仍余 **43系统2198事件**。整本全字段准确率<99%，G-A未达；G-B仅模拟器诊断、真机未测。

**下一轮计划项（只继续 D-053）**：`p011-s04`已有独立冻结节奏/声部真值，按捕获顺序下一未覆盖为 `p011-s05`；对其中性图双盲读、冻结并评分，真实错误按通用根因一修一验，否则继续下一系统直至补齐余43系统2198事件；整本严格>99%后再同最终包上iPad真机复测。不开始#06、不宣称D-053/G-A/G-B通过。

**第八十一段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running 的 D-053；完成项=p011-s03中性图、双盲读60音×15字段零分歧（B仅元数据哈希抄写错已自纠、事件不变）、冻结真值、未改R175真实输出60/60全字段全对、独立审计45/45、覆盖20系统1028事件；新登记独立缺陷0；下一轮=p011-s05双盲读冻结评分；不宣称达标、不开始#06。
## 87. 第八十二段：p011-s05 独立真值冻结；旧R175仅18/45全字段；三类通用连音/装饰音投影使63重放仅此系统变且45/45全对（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running）；上一段下一项为 `p011-s05`。**完成项**：中性图双盲读、第三中性像素仲裁、冻结45音真值；对R175最终源真实响应发现真实连音/装饰音错误；新增三类通用语义调和；真实worker 63请求重放只p011-s05变，重评45/45全字段全对。**新登记独立缺陷0（均并入既有D-053残余）；尚待补单测、JVM/最终release与真实15页复验，不宣称D-053/G-A/G-B通过，不开始#06。**

### 87.1 盲读、第三仲裁与真值

- R175实捕 `050-p011-s05.crop.png`（2364×254，SHA `6611e0dc…345b`）仅RGB/2×Lanczos/重叠切图；[元数据](artifacts/after-slice82/neutral/p011-s05/neutral-metadata.json)及五PNG哈希由 [`prepare_d053_slice82_neutral.py`](prepare_d053_slice82_neutral.py)生成。`reader-a82`、`reader-b82`各自只读中性图：[A](artifacts/after-slice82/blind/blind-a-p011-s05.json)、[B](artifacts/after-slice82/blind/blind-b-p011-s05.json)，均45音、0休止、4小节 `[17,16,5,7]`，m1九连音9:8（前9个三十二分）、m2十六个三十二分、m3前两八分加3:2八分三连音、m4三个带小旗小装饰音＋三个带独立印刷3的单旗主音D6＋末尾四分D6。
- **读法差异未冒充零分歧**：A用印刷169–172并把装饰音与主音同逻辑列（主音rank1、装饰音rank2）；B用16–19并把小装饰音各作较早x列、先列装饰音。两者音乐事件多重集（小节归属＋12音乐字段）在像素仲裁后完全相等；用 [`reconcile_p011_s05_blind_and_freeze_truth.py`](reconcile_p011_s05_blind_and_freeze_truth.py)归一内部小节1–4、按“装饰音紧接所属主音之前”的时间顺序和A的逻辑列/垂直rank，列/rank/x明确非评分字段。印刷实际小节数字不属真值裁定。
- **第三中性像素仲裁**：A/B都把后两枚装饰音旁斜划读成还原号。另请 `arbiter-p011-s05` 仅看中性图及无标注4×放大图：[仲裁](artifacts/after-slice82/arbitration-p011-s05.json)（SHA `276ad14a…d24e`）确认三小符头都在C6加线；首枚前有两竖两横的清晰升号，后两枚旁是单条细灰、约45°并贴向符干的人工斜划，没有还原号双竖双横；升号按同小节同音名八度延续，因此三枚均 **C#6**，同时确认三个带独立3的单旗D6八分三连音加末尾四分。仲裁校正了A/B共同的2处音高错误，不更改其盲读文件；45音顺序与r218第12页0基索引 **189..233** 完全连续匹配。
- 冻结 [`truth-p011-s05-visible-full.json`](truth-p011-s05-visible-full.json)（SHA `103a76266cf09c24be0b2162c21749e7d30a11aef06819eca65da538f9505663`），内部小节事件 `[17,16,5,7]`、45音含3装饰音，每小节声部实际跨度均2拍。不裁定拍号、连线/弧含义、印刷号、指法或bbox。

### 87.2 未改R175真实输出：仅18/45全字段全对，实际错误

- [`score_d053_p011_s05_slice82.py`](score_d053_p011_s05_slice82.py)对未改R175响应评分：[修复前](artifacts/after-slice82/score-p011-s05-R175-before.json) **18/45**全12字段全对，45事件数虽齐但三处真实语义错：①m1前9个印9:8三十二分仍按普通三十二分（9/8拍），后半8个不变，m1总17/8而非2拍；②m3最后三个印3音仍按普通八分，m3总5/2拍；③m4三个小装饰音未设零时值且第三个原始短类被旗形校为16分，三个主音未设3:2，m4总15/4拍，导致18个duration、15个tuplet、24个onset、3个grace、1个type及相应配对音高字段不符。原R175 pitch multiset仍全45音，失败来自节奏/装饰音与评分配对，不改音高或权重。

### 87.3 三类通用投影与固定63请求重放

- [`semantic_producer.py`](../../../../tools/local-pitch-detector/semantic_producer.py)新增：`_reconcile_flagged_graces_before_bare_three`（每枚小符头严格小于所属主音、恰好一附旗、无符梁、前置升号；三个主音各有一枚经实际像素连通域验证的裸“3”，后随普通四分；投影为grace/eighth/dur0和三组3:2，原raw不变）；`_reconcile_confident_three_beamed_eighth_groups`（只在无高置信`tuplet_3`时，以高置信`tupletNum`＋完整单音三符梁＋失败低置信宽比行仅作旁证，独立均匀小节T解出3:2）；`_reconcile_mixed_printed_nine_tuplet_groups`（完整九音梁+像素验证抗锯齿窄9环，混合小节其余原音已定，独立非连音小节T=普通时值+九音总时值解N=8，不改全局阈值）。
- 源码身份 `8e87e038…5f76`→**`505b65f737d2ee75ab59b0df62205501814ddf16b4d3d6a20597f0b04cca42aa`**，lock/LocalRecognitionHost同值；权重/params/device未变。[63请求固定重放](artifacts/after-slice82/replay-r176/replay-summary.json) **62/63逐字节同，仅p011-s05变**；新源[评分](artifacts/after-slice82/score-p011-s05-replay.json) **45/45全12字段全对**、缺0多0错配0，四小节均2拍，9:8九音、两个3:2组与三零时值C#6装饰音全部正确。Python全量 **129/129 OK**。
- **未完成项**：本轮未新增针对新helper的合成单测；四套JVM回归随后补跑通过 **1441/1441**（[日志](artifacts/after-slice82/logs-gradle-regression.log)），但未重建release App/未跑全新模拟器真实15页整本、未做最终独立审计及iPad真机。**不宣称D-053关闭或双硬指标通过**；当前真实结论仅同源Python、JVM总和worker重放已验。
- **覆盖**：冻结独立语义真值新增45项后 **21/63系统、1073/3226事件**；独立书写音高+节奏/声部 **11系统427事件**；仍余 **42系统2153事件**。G-A>99%与G-B≤10s未同最终包达标。

**下一轮计划项**：只继续D-053：补三类新调和的聚焦单测→运行JVM回归→重建release装全新模拟器真实15页并核15页XML/整本/重开→独立审计；不扩范围、不开始#06。随后继续剩余42系统2153事件独立核对。

**第八十二段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running D-053；完成项=p011-s05双盲读/第三像素仲裁/冻结45项、旧源18/45实测、三类通用修复、63重放仅1变、新源45/45全字段、Python129/129；新登记独立缺陷0；下一轮=补单测/JVM/最终release真实整本/独立审计后再继续未覆盖系统；未宣称达标、不开始#06。
## 88. 第八十三段：补三类新调和聚焦单测；最终 release R176 真实15页全保存/打开/重开，R176 捕获 p011-s05 45/45、独立审计77/77（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running）；上一段下一项为补三类新调和聚焦单测→JVM回归→重建release并真实15页→独立审计。**完成项**：Python新增3个聚焦测试（29个反例变异）、全量132/132；四套JVM重新运行1441/1441；同源`505b65f7…42aa`重建release且可执行变`2ad2d771…bfb03`，在全新`simctl create`空模拟器D053-FinalEntry-R176真实走完15页识别→校对→确认→保存→打开→杀进程重开；实捕63/63与固定重放逐字节相等、仅p011-s05与R175不同且45/45全12字段；独立审计77/77。**未改产品源码/权重/阈值/契约/真值**；新登记独立缺陷0；D-053仍未验收，不开始#06。

### 88.1 三类新调和聚焦单测：3方法、29个反例变异全部按门拒绝

- [`test_semantic_producer.py`](../../../../tools/local-pitch-detector/test_semantic_producer.py)新增3方法，直接调用三个新helper的原始入口（仅合成raw/事件/PNG，不依赖真实样本、不导入App）：
  - `test_three_flagged_graces_before_bare_three_eighths_reconcile_only_with_complete_evidence`：3对小符头+主音，逐项positive断言零时值grace、3:2三连音、onset(0,1/3,2/3)+尾四分补到2拍、`ambiguous`说明；9个反例（缺印刷3、3字形不一致、小音符不够小、缺小旗、升号低置信/缺失、符梁压小音符、尾部非raw四分、多事件）全部不改。
  - `test_confident_three_beamed_eighths_need_printed_three_weak_ratio_and_clock`：确认高置信印3、低置信宽ratio、3音完整梁、统一无连音小节课时T；positive断言1/3与3:2及onset；9个反例（高置信ratio、无ratio、梁覆2/4音、标签在梁外、成员raw为16分、前音已有tuplet、两套冲突T、尾数非3:2）全部不改。
  - `test_mixed_printed_nine_tuplet_group_solves_normal_count_only_from_uniform_clock`：合成抗锯齿窄9环、9音梁与8个普通32分；positive断言1/9与9:8、9个onset、8个普通onset；11个反例（无9墨迹、梁覆8音/多于9、梁低置信、标签出梁、成员16分/已有tuplet/声部冲突、两套T、N=9、N非整数）全部不改。
- 全量Python **132/132 OK**（129+3；[日志](artifacts/after-slice83/logs/python-unittest.log)）。四套JVM用`--rerun-tasks`重新实际执行 **1441/1441，0失败/0错误/0跳过**（核心识别380、MusicXML104、App928、CLI29；[Gradle日志](artifacts/after-slice83/logs/gradle-regression.log)、[JUnit汇总](artifacts/after-slice83/junit-summary.json)）。本轮只改测试文件，不改产品源码；权重`0d62838e…22cd`、params`20a813f4…9b55`、device cpu未变。

### 88.2 最终 release R176：全新空模拟器真实15页全保存、打开及杀进程重开

- `MODE=release bash ios/build_app.sh` exit0（[日志](artifacts/after-slice83/logs/build_app_release.log)），可执行 **`2ad2d7710ee655f8094aec6a6133fa444fee03c55546caf3cb4990a8983bfb03`**（旧R175 `aacbbb74…2270`）；全新 `simctl create` 空iPad模拟器 **D053-FinalEntry-R176**（UDID `35FEBF00-3F17-4046-B57E-8226FCDE287D`）安装同哈希，原15页PDF文件夹具`36f29a89…70b1`，[身份](artifacts/after-slice83/simulator-identities-r176.json)、[宿主身份](artifacts/after-slice83/logs/host-identity-r176.json)、[worker身份](artifacts/after-slice83/logs/worker-identity-final.json)同源`505b65f7…42aa`。实跑宿主18958/捕获代理18956，[代理日志](artifacts/after-slice83/logs/proxy-r176.log)。
- 真实UI导入原15页PDF并逐页识别→校对→确认→保存：**第1–15页 READY 且 SAVED**，待确认数 `0/4/2/0/0/1/0/0/12/7/0/0/0/6/3`，较R175仅第12页由**3处降到0处**；打开曲谱读到`第 1 / 28 页`，杀进程普通重开仍`第 1 / 28 页`。XCUITest **1 passed/0 failed/0 skipped、exit0**；[UI日志](artifacts/after-slice83/logs/xcodebuild-r176-whole-book.log)、[xcresult摘要](artifacts/after-slice83/xcresult-summary-r176.json)。[计时诊断](artifacts/after-slice83/r176-app-timings.json) confirm→ready 6.009–9.126秒、中位6.982、均值7.110，**仅同次模拟器记录、非G-B验收、未上iPad真机**。
- 落盘归档`generated-r176`：[保存摘要](artifacts/after-slice83/saved-musicxml-r176.json)。15页+整本16份中，相对R175**只有第12页（0基index11）和整本变化，其余14页逐字节相同**。整本 `8f2ba5f8…4bb4`：1440 TPQ、225小节、3233 note元素、55休止、**34 grace**（R175 31→+3）、**918 time-modification**（R175 903→+15）、14新页断。第12页`0539fe84…0077`：grace **0→3**、time-modification **54→69**、小节23/note 236/休止2不变。增加量正好来自p011-s05三个零时值装饰音、九音9:8与两组3:2；不改其他系统。

### 88.3 R176真实App响应对照：63/63同固定重放，唯一变化p011-s05 45/45全12字段

- [R176实捕](artifacts/after-slice83/app-request-capture-r176)：**63/63 HTTP200**，全部绑定最终源`505b65f7…42aa`，与[固定源重放R176](artifacts/after-slice82/replay-r176) **63/63逐字节相同**；与R175真实App实捕相比**只有`p011-s05`变化、其余62份相同**。p011-s05真实响应SHA `5cf27f82…2ff3`、line_result SHA `2c51c75b…1220`；[R176评分](artifacts/after-slice83/score-p011-s05-R176.json) **45/45全12字段全对**，缺0/多0/错配0，语义8字段45/45、书写音高45/45；4小节`[17,16,5,7]`各2拍。数据实际包含3个`grace:true`、9个9:8、6个3:2。
- p011-s05不确定性由R175的12项降为10项：去掉了3条`sem-measure-duration-conflict-{001,003,004}`，新增1条`sem-flagged-graces-bare-three-eighth-triplet-004`（`ambiguous`，记录解释性判断），`sem-time-inherited-001`/`sem-key-inherited-001`保留。旧R175真实评分18/45、固定重放45/45与本段R176实捕45/45三者均有[前段 §87](README.md)/本段证据；旧源问题归入既有D-053，不新登记。

### 88.4 独立审计与覆盖

- [`audit_d053_slice83_r176_final.py`](audit_d053_slice83_r176_final.py) **77/77**（[报告](artifacts/after-slice83/audit-r176-final.json)）：不导入生产者/评分器/App，只读锁、身份、日志、构建二进制、模拟器身份、归档XML、R175/R176实捕/重放/评分/真值；校验132 Python与1441 JVM、release二进制与安装身份、R176 15 READY/SAVED与打开/重开、16份XML仅第12页与整本变、63/63同源实捕与重放一致、p011-s05 45/45及不确定性变更、覆盖账。`D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`real_app_whole_book_run_for_final_binary=true`、`new_independent_defect=null`。
- 覆盖不变：独立冻结语义真值 **21/63系统、1073/3226事件**（本轮45/45属既有p011-s05重复确认，不新增覆盖）；其中独立书写音高+节奏/声部 **11系统/427事件**；仍余 **42系统/2153事件**无独立语义真值。整本全字段准确率未达>99%，不能报G-A；G-B仅模拟器诊断，未上真机。
- **下一轮计划项（只继续 D-053）**：按捕获顺序下一未覆盖为 `p012-s02`（p012-s01已有真值）。同法：只给中性放大图两名独立读谱→必要时第三中性像素仲裁→冻结真值→对当前最终源R176真实响应评分；有真实错误按通用根因一次只修一处并回归、固定重放、最终release实跑、独立审计；否则继续下一未覆盖系统。直至补齐余42系统/2153事件，整本全字段严格>99%后再同最终包上iPad真机复测。不开始#06、不宣称D-053/G-A/G-B通过。

**第八十三段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running D-053；完成项=三类新helper的3个聚焦单测+29反例、Python132/132、JVM1441/1441重跑、release R176二进制`2ad2d771…`、全新模拟器真实15页全保存/打开/重开、落盘仅第12页与整本变（grace31→34、time-modification903→918）、实捕63/63同固定重放、仅p011-s05与R175不同且45/45全12字段、独立审计77/77；新登记独立缺陷0；下一轮=p012-s02双盲读/仲裁/冻结/评分；不宣称达标、不开始#06。
## 89. 第八十四段：p012-s02 双盲读冻结102事件；未改R176最终源真实输出102/102全12字段；独立审计54/54（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running）；上一段下一项为按捕获顺序下一未覆盖 `p012-s02`。**完成项**：只给中性放大图的独立盲读两人逐事件读谱，印刷小节号/列编号等非评分约定不影响音乐字段一致；冻结真值后用未改R176最终源真实响应评分**102/102全12字段全对**；独立审计54/54。**未改任何产品源码/权重/阈值/契约/旧真值**，新登记独立缺陷0；D-053仍未验收，不开始#06。

### 89.1 中性输入与双盲读：102事件、2小节各51、两小节各两拍、两声部

- R176实捕 `artifacts/after-slice83/app-request-capture-r176/052-p012-s02.crop.png`（2364×317，SHA-256 `00e12b88…dcf`）只作RGB、2×Lanczos及三块重叠切图；[中性元数据](artifacts/after-slice84/neutral/p012-s02/neutral-metadata.json)及五PNG哈希均已复算，脚本 [`prepare_d053_slice84_neutral.py`](prepare_d053_slice84_neutral.py)。`reader-a84`、`reader-b84` 各自只读中性PNG；输出[盲读A](artifacts/after-slice84/blind/blind-a-p012-s02.json)（SHA `ac18c42c…c25d`）、[盲读B](artifacts/after-slice84/blind/blind-b-p012-s02.json)（SHA `e98d21d6…dec9`）。
- 两人均报 **102音、0休止、0装饰音、2小节 `[51,51]`、voices=[1,2]**。高音声部voice1每小节48个双音事件＝24个同符干两音列（每组三列，共8组3:2三十二分连音；每音1/12四分，每列两音共24音列→48事件）：m1前两组`D6+G5`×2、次两组`G6+G5`×2，后四组各一为`E6+G5`、`D6+G5`、`E6+G5`、`C6+G5`；m2前六组`D6+A5`、后两组`E6+C6`。下声部voice2每小节 `A3 四分(onset 0)+D4 八分(onset 1)+D4 八分(onset 3/2)`，同干两八分共一梁。两个声部每小节均从0连续到2个四分音符时长。
- **读法差异未冒充零分歧**：原始15字段比较时，51个事件的`column`编号不同（A每小节从1重排1..24，B整系统连续1..48）；这是非评分列号约定，不是音乐事件差异。按小节各将出现列从左到右归一为1..N后，**102事件×15字段零分歧**；除column外其余14字段原始即完全相同。无声部/音高/时值/onset/连音/共同符头差异，无需第三中性像素仲裁；不声称像素级x一致（`x_pixel`不是评分字段）。
- 两人均注意到谱首印刷“173”，按约定`measure`只用内部1、2；不把它冒称已裁定印刷小节编号映射（`printed_measure_numbers=null`、`printed_measure_start_observed=173`）。裁图未见印刷拍号/调号；两拍由两个声部各自时值闭合反推，真值不裁定拍号/调号。102个书写音高与外部固定r218第13页0基印刷音索引 **41..142（102个）** 完全连续且在全15页唯一匹配。
- 冻结 [`truth-p012-s02-visible-full.json`](truth-p012-s02-visible-full.json)（SHA `d5830042da377c778444cf8166a13776a5936b69892ace8f13dd67e3045747a6`），由 [`build_d053_p012_s02_full_truth.py`](build_d053_p012_s02_full_truth.py)校验双读、哈希、逐声部时钟、16组三连音/48个双音列、voice2 6列及r218后写出。两名AI盲读，不是人工签名。

### 89.2 未改R176最终源真实输出评分：102/102全12字段全对

- [`score_d053_p012_s02_slice84.py`](score_d053_p012_s02_slice84.py) 读冻结真值及未改R176真实App响应 `052-p012-s02.response.raw.json`；[评分报告](artifacts/after-slice84/score-p012-s02-R176.json) **102/102全12字段全对**，缺0、多0、字段错配0；语义8字段102/102、书写音高102/102；每小节51事件。逐事件`duration`直接相加每小节为`6`，因voice1每小节24列×2个同时音各计1/12（48事件→4拍）且voice2为1+1/2+1/2=2拍；实际按onset时钟每个声部各2拍、同小节并行不是6拍。真值`visible_duration_total_per_measure_quarters`和`voice_spans_quarters`也明确记录2拍。
- 本轮不改产品、测试、契约、权重或阈值，故不重跑Python/JVM/最终App；沿用同源`505b65f7…42aa`上一段Python132/132、JVM1441/1441、R176二进制`2ad2d771…bfb03`真实15页全保存/打开/重开与63/63固定重放证据，不冒充本段新跑。`score_d053_p012_s02_slice84.py`的相对前一个scorer仅替换系统/真值/哈希，比较规则未变。
- 独立审计 [`audit_d053_slice84_p012s02.py`](audit_d053_slice84_p012s02.py) **54/54**（[报告](artifacts/after-slice84/audit-p012s02.json)）：不导入生产者/评分器，只读中性图/双盲/真值/实捕/评分/锁/宿主源码/r218；复算哈希、原始51个column差异及归一后15×102零分歧、逐声部时钟、16组三连音与voice1/voice2列、r218唯一匹配、自算102×12评分、覆盖账。`D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。
- 覆盖升至 **22/63系统、1175/3226事件**；其中独立书写音高+节奏/声部 **12系统529事件**；仍余 **41系统2051事件**。整本全字段准确率未达>99%，不能报G-A；G-B仅上一段模拟器诊断，未上真机。

**下一轮计划项（只继续 D-053）**：按捕获顺序下一个未覆盖为 `p012-s03`。对其中性图两名独立盲读（如有真实分歧再第三中性像素仲裁）→冻结真值→对当前最终源R176真实响应评分；若有真实错误按通用根因一次只修一处并回归、固定重放、最终release真实整本复验与独立审计，否则继续下一未覆盖系统。直至补齐余41系统2051事件、整本全字段>99%，同最终包上iPad真机复测；不开始#06、不宣称D-053/G-A/G-B通过。

**第八十四段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running D-053；完成项=p012-s02中性图双盲读102事件（原始仅51个非评分column约定差，归一后15×102零分歧）、冻结真值`d5830042…47a6`及r218页13索引41..142、未改R176真实响应102/102全12字段全对、独立审计54/54、覆盖22系统1175事件；新登记独立缺陷0；下一轮=p012-s03双盲读/冻结/评分；不宣称达标、不开始#06。
## 90. 第八十五段：p012-s03 双盲读冻结102事件；未改R176最终源真实输出102/102全12字段；独立审计54/54（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running）；上一段下一项为按捕获顺序下一未覆盖 `p012-s03`。**完成项**：只给中性放大图的两人独立盲读逐事件读谱，原始15字段直接零分歧（无需归一或第三仲裁），冻结真值；未改R176最终源真实响应评分**102/102全12字段全对**；独立审计54/54。**未改产品源码/权重/阈值/契约/旧真值**，新登记独立缺陷0；D-053仍未验收，不开始#06。

### 90.1 中性输入与双盲读：102事件、2小节各51、两声部各两拍

- R176实捕 `artifacts/after-slice83/app-request-capture-r176/053-p012-s03.crop.png`（2364×316，SHA `37c425c4…3389`）只作RGB/2×Lanczos/重叠切图；[中性元数据](artifacts/after-slice85/neutral/p012-s03/neutral-metadata.json)及五PNG哈希均复算，脚本 [`prepare_d053_slice85_neutral.py`](prepare_d053_slice85_neutral.py)。[盲读A](artifacts/after-slice85/blind/blind-a-p012-s03.json)（SHA `82c115d9…8618`）、[盲读B](artifacts/after-slice85/blind/blind-b-p012-s03.json)（SHA `7dc56eba…cab6`）各只读中性PNG。
- 两人均报 **102音、0休止、0装饰音、2小节[51,51]、voices=[1,2]**。voice1每小节24个同干双音列（8组3:2三十二分三连音，每音1/12四分→48事件/小节）：m1列1–18 `G6+B5`（自上而下）、列19–21 `E6+B5`、列22–24 `D6+B5`；m2列1–15 `C6+A5`、列16–18 `D6+A5`、列19–21 `E6+A5`、列22–24 `G6+A5`。voice2每小节 `A3四分(onset0)+D4八分(onset1)+D4八分(onset3/2)`（两个D4同干单梁）；两个声部每小节时钟均0→2。部分相邻和弦符头相触，A列6条、B列4条说明性uncertainty，均给出像素分界依据，无音高/时值候选冲突。
- **原始零分歧**：两位读者按每小节column重排1..24，**102事件×15字段原始即零分歧**，无需归一，也无需第三像素仲裁；`x_pixel`非评分字段不计。两人均见谱首印刷“175”但按约定measure只用内部1、2，真值`printed_measure_numbers=null`、`printed_measure_start_observed=175`。未见印刷拍号/调号；两拍由两个声部时值闭合反推，不裁定拍号/调号。102个书写音高与外部固定r218第13页0基索引 **143..244（102个）** 完全连续且全15页唯一匹配。
- 冻结 [`truth-p012-s03-visible-full.json`](truth-p012-s03-visible-full.json)（SHA `354b02bec4b5e7c64ce74cc4adec9c0db10128556a094c3eee15da3b7f0a6c16`），由 [`build_d053_p012_s03_full_truth.py`](build_d053_p012_s03_full_truth.py) 校验双读、哈希、逐声部时钟、16组三连音、voice1 48双音列与voice2 6列并写入r218匹配后写出。两名AI盲读不是人工签名。

### 90.2 R176真实输出评分与独立审计

- [`score_d053_p012_s03_slice85.py`](score_d053_p012_s03_slice85.py) 对未改R176真实API响应 `053-p012-s03.response.raw.json` 按冻结真值评分：[报告](artifacts/after-slice85/score-p012-s03-R176.json) **102/102全12字段全对**，缺0/多0/字段错配0；语义8字段102/102、书写音高102/102；2小节各51事件。score报告逐事件duration和每小节6是双音并行各计1/12的简单和；真实按onset每声部各2拍（见真值`voice_spans_quarters`）。本轮不改产品/测试，沿用同源`505b65f7…42aa`上一段Python132/132、JVM1441/1441、release `2ad2d771…bfb03`真实15页/63固定重放，不冒充新跑。
- 独立审计 [`audit_d053_slice85_p012s03.py`](audit_d053_slice85_p012s03.py) **54/54**（[报告](artifacts/after-slice85/audit-p012s03.json)）：不导入生产者/评分器，只读中性图、双读、真值、实捕、评分、锁/宿主源码、r218；复算哈希、原始15×102零分歧、逐声部时钟、16组三连音与两小节具体和弦列、voice2列、r218唯一匹配、自算102×12评分与覆盖。`D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。
- 覆盖升至 **23/63系统、1277/3226事件**；独立书写音高+节奏/声部 **13系统631事件**；仍余 **40系统1949事件**。整本全字段未达>99%，不能报G-A；G-B仅上一段模拟器诊断，未上真机。

**下一轮计划项（只继续 D-053）**：按捕获顺序下一未覆盖为 `p012-s04`。同法从R176实捕中性图双盲读→有真实分歧才第三中性像素仲裁→冻结真值→未改当前最终源真实响应评分；真实错误按通用根因一次只修一处并回归/固定重放/最终release真实整本/独立审计；否则继续下一系统直至补齐余40系统1949事件、整本全字段>99%后再同最终包上iPad真机。不开始#06、不宣称D-053/G-A/G-B通过。

**第八十五段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running D-053；完成项=p012-s03中性图双盲读102事件×15字段原始零分歧、冻结真值`354b02be…6c16`及r218页13索引143..244、未改R176真实响应102/102全12字段全对、独立审计54/54、覆盖23系统1277事件；新登记独立缺陷0；下一轮=p012-s04双盲读/冻结/评分；不宣称达标、不开始#06。
## 91. 第八十六段：p012-s04 双盲读冻结102事件；未改R176最终源真实输出102/102全12字段；独立审计54/54（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running）；上一段下一项为按捕获顺序下一未覆盖 `p012-s04`。**完成项**：只给中性放大图的两人独立盲读逐事件读谱，原始15字段直接零分歧（无需归一或第三仲裁），冻结真值；未改R176最终源真实响应评分**102/102全12字段全对**；独立审计54/54。**未改产品源码/权重/阈值/契约/旧真值**，新登记独立缺陷0；D-053仍未验收，不开始#06。

### 91.1 中性输入与双盲读：102事件、2小节各51、两声部各两拍

- R176实捕 `artifacts/after-slice83/app-request-capture-r176/054-p012-s04.crop.png`（2364×315，SHA `9e99c2a9…8936`）只作RGB/2×Lanczos/重叠切图；[中性元数据](artifacts/after-slice86/neutral/p012-s04/neutral-metadata.json)及五PNG哈希均复算，脚本 [`prepare_d053_slice86_neutral.py`](prepare_d053_slice86_neutral.py)。[盲读A](artifacts/after-slice86/blind/blind-a-p012-s04.json)（SHA `badb3b9e…bf6f`）、[盲读B](artifacts/after-slice86/blind/blind-b-p012-s04.json)（SHA `f1763c5e…44cc`）各只读中性PNG。
- 两人均报 **102音、0休止、0装饰音、2小节[51,51]、voices=[1,2]**。voice1每小节24个同干双音列（8组3:2三十二分三连音，每音1/12四分→48事件/小节）：m1列1–18 `D6+G5`（自上而下）、列19–21 `B5+D5`、列22–24 `G5+D5`；m2列1–18 `A5+E5`、列19–24 `C6+E5`。voice2每小节 `A3四分(onset0)+D4八分(onset1)+D4八分(onset3/2)`（两个D4同干单梁）；两个声部每小节时钟均0→2。B另记一条“上声部双音作为同一voice和弦而非两个声部”的约定说明，两人实际`voice`字段全部一致（1为高声部、2为低声部）。
- **原始零分歧**：两位读者均按每小节column 1..24编号，**102事件×15字段原始即零分歧**，无需归一，也无需第三像素仲裁；`x_pixel`非评分字段不计。两人均见谱首印刷“177”但按约定measure只用内部1、2；真值`printed_measure_numbers=null`、`printed_measure_start_observed=177`。未见印刷拍号/调号；两拍由两个声部时值闭合反推，不裁定拍号/调号。102个书写音高与外部固定r218第13页0基索引 **245..346（102个）** 完全连续且全15页唯一匹配。
- 冻结 [`truth-p012-s04-visible-full.json`](truth-p012-s04-visible-full.json)（SHA `45ef88541522424d7bedb9d9b7edca6cad4507363092ec290b1cf43ed31fbfac`），由 [`build_d053_p012_s04_full_truth.py`](build_d053_p012_s04_full_truth.py) 校验双读、哈希、逐声部时钟、16组三连音、voice1 48双音列与voice2 6列并写入r218匹配后写出。两名AI盲读不是人工签名。

### 91.2 R176真实输出评分与独立审计

- [`score_d053_p012_s04_slice86.py`](score_d053_p012_s04_slice86.py) 对未改R176真实响应 `054-p012-s04.response.raw.json` 按冻结真值评分：[报告](artifacts/after-slice86/score-p012-s04-R176.json) **102/102全12字段全对**，缺0/多0/字段错配0；语义8字段102/102、书写音高102/102；2小节各51事件。逐事件duration小计6是同时双音重复计数，实际每声部2拍（真值`voice_spans_quarters`）。本轮不改产品/测试，沿用同源`505b65f7…42aa`上一段Python132/132、JVM1441/1441、release `2ad2d771…bfb03`真实15页/63固定重放，不冒充新跑。
- 独立审计 [`audit_d053_slice86_p012s04.py`](audit_d053_slice86_p012s04.py) **54/54**（[报告](artifacts/after-slice86/audit-p012s04.json)）：不导入生产者/评分器，只读中性图、双读、真值、实捕、评分、锁/宿主源码、r218；复算哈希、原始15×102零分歧、逐声部时钟、16组三连音与两小节具体和弦列、voice2列、r218唯一匹配、自算102×12评分与覆盖。`D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。
- 覆盖升至 **24/63系统、1379/3226事件**；独立书写音高+节奏/声部 **14系统733事件**；仍余 **39系统1847事件**。整本全字段未达>99%，不能报G-A；G-B仅上一段模拟器诊断，未上真机。

**下一轮计划项（只继续 D-053）**：按捕获顺序下一未覆盖为 `p013-s03`（p013-s01与p013-s02已有节奏/声部真值）。同法从R176实捕中性图双盲读→有真实分歧才第三中性像素仲裁→冻结真值→未改当前最终源真实响应评分；真实错误按通用根因一次只修一处并回归/固定重放/最终release真实整本/独立审计；否则继续下一系统直至补齐余39系统1847事件、整本全字段>99%后再同最终包上iPad真机。不开始#06、不宣称D-053/G-A/G-B通过。

**第八十六段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running D-053；完成项=p012-s04中性图双盲读102事件×15字段原始零分歧、冻结真值`45ef8854…bfac`及r218页13索引245..346、未改R176真实响应102/102全12字段全对、独立审计54/54、覆盖24系统1379事件；新登记独立缺陷0；下一轮=p013-s03双盲读/冻结/评分；不宣称达标、不开始#06。
## 92. 第八十七段：p013-s03 双盲读经第三像素仲裁冻结81事件；未改R176真实源仅20/81全12字段（实测错误：少小节/多休止/装饰音时值等）（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running）；上一段下一项为按捕获顺序下一未覆盖 `p013-s03`。**完成项**：中性图两人独立盲读、第三中性像素仲裁三处小方块；冻结81事件真值；未改R176最终源真实响应评分**仅20/81全12字段**，暴露下一批真实错误。**未改任何产品源码/权重/阈值/契约/旧真值**；新登记独立缺陷0（归并既有D-053残余）；D-053仍未验收，不开始#06。

### 92.1 中性输入、两份盲读与第三像素仲裁

- R176实捕 `artifacts/after-slice83/app-request-capture-r176/057-p013-s03.crop.png`（2364×220，SHA `7c30910b…14ce`）只作RGB/2×Lanczos/重叠切图；[中性元数据](artifacts/after-slice87/neutral/p013-s03/neutral-metadata.json)及五PNG哈希均复算，脚本 [`prepare_d053_slice87_neutral.py`](prepare_d053_slice87_neutral.py)。`reader-a87`（[盲读A](artifacts/after-slice87/blind/blind-a-p013-s03.json)，SHA `112a8c7e…996d`，84事件）与 `reader-b87`（[盲读B](artifacts/after-slice87/blind/blind-b-p013-s03.json)，SHA `218678e0…e575`，82事件）各只读中性PNG。
- 两人对**4小节边界、9个带斜旗零时值grace、单声部voice1、无休止、无调号/拍号**以及m1/m2/m4的十六分双音骨架一致；分歧只在m1列1、m2列1、m3列1的三个16×10实心方形小块：A三处都按低置信D#4/D#4/D4十六分和弦音计入（84），B只把m3处计成D4六连音和弦音（82）。两种行数互相矛盾。
- 第三位 `arbiter-p013-s03` 仅读同五张PNG（[仲裁JSON](artifacts/after-slice87/arbitration-p013-s03.json)，SHA `70be5933…66d9`）：三处是**同一16×10px实心方块**（m1 x226–241、m2 x717–732、m3 x1234–1249，y150–159；无自身符干/符尾，与同列E4/F4共符干）；与同小节正常D4椭圆头21×12/area≈230相比宽约76%、顶平、轮廓不同，只在m1/m2/m3首和弦出现，其余35列没有。仲裁裁决三处 **false：非可确认的有音高符头**（更像方形/奏法类记号），置信0.62/0.62/0.58。若采用“方形符头也算有音高音符”的约定，则三处必须都算（→84：m1/m2 D#4、m3 D4），B的“只算m3”82不自洽。
- **真值采一致排除**：按仲裁三处都不算有音高事件，冻结**81事件**，分小节 `[17,20,24,20]`，9个grace、0休止、voices=[1]。两人原始文件**不改**；从A删index `[1,19,40]`、从B删index `[38]`后按列重编rank，两边**81事件×15字段字面零分歧**；`82`的混用被拒绝。真值将三处记为`excluded_square_glyphs`，`square_glyph_notehead_or_technique_semantics`列入`not_adjudicated_fields`；若以后符号政策变，需三处一致补入，不能只补一处。
- 共同读出的音乐：m1 `D#4八分装饰音` + 8列`E4+A3`十六分；m2列1/3/5/7前各`D#4八分装饰音` + 8列`E4+A3`十六分；m3两组各6列、印“6”+双符梁十六分、每音`1/6`（6:4推导自两组共12个十六分写值=其余小节2/4的8个十六分容量）：组1 `[F4,A3]×2,[E4,A3]×2,[D4,A3]×2`，组2 `[C4,A3]×2,[B3,A3]×2,[A3+A3]×2`；m4列1/3/5/7前各`C#4八分装饰音` + 8列`D4+A3`十六分。每小节voice1时钟闭合2拍。m3第11–12列各为两枚并列A3、同干、`shared_notehead=false`；B与仲裁都提示可能是共干双声部—两份盲读仍实际记录voice1，`voice`按共同记录冻结，仲裁的“仅凭像素不能排除双声部”写入`not_adjudicated`，不冒称已证明两声部。
- 两人均见谱首印刷“184”但按约定measure只用内部1–4；真值`printed_measure_numbers=null`、`printed_measure_start_observed=184`。无可见印刷拍号/调号，两拍由时钟闭合推得；每小节首和弦下短横线是无声奏法性横线（仲裁确认，非符头/加线/附点）。**r218说明修正**：按印刷顺序（同列grace先于主和弦）81音与r218第14页0基索引 **178..258** 完全一致，但同一段也原样出现在r218第2页索引1..81；故只作音高序列旁证，**不声称全局唯一**（与之前102音系统的唯一匹配不同）。不裁定的方块的符头语义不得借r218强行当音符。
- 冻结 [`truth-p013-s03-visible-full.json`](truth-p013-s03-visible-full.json)（SHA `294b91cf5a755132d782a85f7f121f22a6f0088cacae6bf87126c54ab4aeb3ef`），由 [`build_d053_p013_s03_full_truth.py`](build_d053_p013_s03_full_truth.py) 写出；两名AI盲读+一名AI仲裁，不是人工签名。

### 92.2 未改R176真实输出评分：仅20/81全12字段，实测错误

- [`score_d053_p013_s03_slice87.py`](score_d053_p013_s03_slice87.py) 对未改R176真实响应 `057-p013-s03.response.raw.json` 按81事件真值评分：[报告](artifacts/after-slice87/score-p013-s03-R176.json) **all-12-fields exact 20/81**（语义8字段20/81、书写音高61/81）；observed 82事件、**只3小节[17,20,45]**，missing20（整个真值m4）、extra21（m3多20个音符事件+1个休止）。字段错配：duration49、onset56、type21、grace21、tuplet44、measure_ordinal20、kind20、dots20、voice20、step/alter/octave各20；observed逐事件duration和m1=4,m2=17/4,m3=12。
- **具体实测错误**（只是把观测写清，尚未修）：① m3/m4之间缺一条小节边界，把真值m3 24事件和m4 20事件并成m3 45事件，真值m4整块missing；② observed多出1个rest、1个事件记成voice2（真值全voice1、无rest）；③ observed的grace `duration`写成`1/2`而非`0`；m2 onset1/2处的D#4写成`grace=false`的16分（真值应是零时值D#4装饰音），m2的grace位置/数目因此错，m2内onset整体错位、后续tuplet/type也错。这些均归既有D-053残余，新编号0。
- 本轮未改产品/测试，沿用同源上一段Python132/132、JVM1441/1441、release `2ad2d771…bfb03`真实15页/63重放，不冒充新跑。
- 独立审计 [`audit_d053_slice87_p013s03.py`](audit_d053_slice87_p013s03.py) **58/58**（[报告](artifacts/after-slice87/audit-p013s03.json)）：不导入生产者/评分器；复算双读哈希、三处方块仲裁字段与“82不自洽”、删除/重编后81×15零分歧、9个grace具体行、24个6:4事件、4小节时钟与具体和弦列、r218两个页面匹配并核对“不唯一”记录、独立重算20/81与missing20/extra21/mismatch计数、覆盖账。`D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。
- 覆盖升至 **25/63系统、1460/3226事件**；独立书写音高+节奏/声部 **15系统814事件**；仍余 **38系统1766事件**未覆盖。整本全字段未达>99%，G-A未达；G-B仅上一段模拟器诊断，未上真机。

**下一轮计划项（只继续 D-053）**：用已冻结p013-s03真值定位真实错误根因，按通用规则一次只修一处（先处理缺小节边界/多出的休止与voice2、再处理grace的零时值与m2缺grace/时长等；每处需聚焦单测、回归、固定63重放、最终release真实整本与独立审计），不按系统名特判、不改权重/阈值/真值。全部错误修复并复验后再继续下一未覆盖系统 p013-s04。不开始#06、不宣称D-053/G-A/G-B通过。

**第八十七段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running D-053；完成项=p013-s03中性图双盲读+第三方块像素仲裁、冻结81事件真值`294b91cf…b3ef`、r218第14页178..258与第2页1..81双匹配如实记录、未改R176真实输出实测20/81全字段并列出缺小节/多休止/voice2/grace时值等真实错误、独立审计58/58、覆盖25系统1460事件；新登记独立缺陷0；下一轮=按通用根因修p013-s03实测错误并一验一；不宣称达标、不开始#06。
## 93. 第八十八段：p013-s03 实测五类通用修复；R177最终release真实15页整本，p013-s03 81/81全12字段、独立审计70/70（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running）；上一段下一项为按冻结真值修 p013-s03 实测错误。**完成项**：五类通用修复（尾小节框间隙、显式grace零时值/单旗类型、未标记小单旗grace恢复、带符干方块休止拒绝、印6连音和弦组），Python新增4个聚焦单测并扩展尾框测试；Python136/136、JVM1441/1441；重建release并在全新R177真实15页整本保存/打开/重开；实捕63/63同重放，p013-s03 81/81全12字段；独立审计70/70。**未改权重/参数/契约/真值**，新登记独立缺陷0；D-053仍未验收，不开始#06。

### 93.1 五类通用修复（均由p013-s03实测根因，按通用规则，不按系统名特判）

- [`semantic_producer.py`](../../../../tools/local-pitch-detector/semantic_producer.py)：
  1. **尾小节框间隙** `_recover_trailing_measure_box`：`left - right` 上限20.0→**24.0px**。真实R176 raw右most框右缘1764.8，下一小节线中心1786.0，间隙21.2（旧值刚超过20）故漏掉m4。新仍要求右侧恰2条小节线/线自身宽≥24/无过度越界；23px合成例接受、27px仍拒。
  2. **显式raw grace零时值与单旗类型** `_grace_has_one_attached_single_flag`/`_reconcile_explicit_grace_rows`：raw `grace=acc` 的event一律`duration="0"`；raw 16/32/64分但恰一枚高置信附着旗、无符梁、旗/符头高在既有单旗带(1.5–2.3)的grace，名义type校为`eighth`。其调用刻意放在既有专用helper之后（那些helper仍检查raw名义时长）。
  3. **未标记小单旗grace** `_reconcile_unmarked_small_single_flag_graces`：p013-s03 m2第3列前D#4被detector标成普通16分（raw无grace属性），现要求同一measure恰一候选：raw 16/32/64分、无grace/dots、唯一高置信附着单旗在带内、无符梁、符头宽≤该小节常规raw符头中位宽0.8倍、声部明确、无tuplet证据；将其改零时eighth后若**所有声部**都闭合到至少2个未受影响小节共同唯一总时长T才接受，否则原值/onset完全恢复。p013-s03恢复该D#4；并添加`sem-unmarked-small-single-flag-grace-001`（ambiguous）。
  4. **带符干方块不是休止** `_rest_glyph_shares_vertical_stem`：当raw rest与morph-only音高鬼影重叠时，检查rest盒内是否有灰色<200、长度≥max(24px,2.2×rest高)的竖向深色run；有则说明是附在符干上的实心方形符头，不判rest。去掉p013-s03的假`rest_half r001`；同一通用规则也去掉p014-s04的假rest r001（其余59系统rest不变；见§93.2）。
  5. **印6和弦连音** `_reconcile_printed_six_tuplet_chord_groups`：恰好2条高置信raw beam，各覆盖12个成员条目/6个不同候选列、同一声部、无grace/dots/tie/slur/tuplet；恰2个高置信tupletNum各在一条beam内（各仅1个）；至少1个高置信raw `tuplet_6`与≥2成员候选框有IoU；无tuplet标签的未受影响小节必须全部时钟闭合且共同唯一总时长T（至少2小节支持）；残余T解出每小节两组各6个16分名义的6:4（每音1/6四分）。p013-s03 m3 24个note变`type=16th/duration=1/6/tuplet 6:4`。
- 源码身份 `505b65f7…42aa`→**`62090ee444461da5405917e1c1579c409c17f4edfb990bdbd3fdb6834ef4617c`**，`lock.json`/`LocalRecognitionHost.kt`同值；权重`0d62838e…22cd`、params`20a813f4…9b55`、device cpu同前。新helper全部为像素/几何/时钟通用条件，无系统名硬编码。
- **单测**：[`test_semantic_producer.py`](../../../../tools/local-pitch-detector/test_semantic_producer.py)新增4个聚焦单测（显式grace零时值与16分单旗校eighth/缺旗不改type；未标记小grace要求小头+单旗+时钟闭合且缺旗反例拒绝；带干方块rest helper正反例；印6两梁/两标签/一ratio/统一T正例与缺标签/缺ratio反例）；既有尾框测试新增`gap_23`接受/`gap_27`拒绝。全量Python **136/136 OK**（[日志](artifacts/after-slice88/logs/python-unittest.log)）；四套JVM `--rerun-tasks`重跑 **1441/1441，0失败/0错误/0跳过**（核心380/MusicXML104/App928/CLI29，[Gradle](artifacts/after-slice88/logs/gradle-regression.log)、[JUnit](artifacts/after-slice88/junit-summary.json)）；`:tools:recognition-cli:installDist` exit0。

### 93.2 固定63请求重放：56同、7变；p013-s03 81/81；p013-s02不变仍81/81

- [R177固定worker重放](artifacts/after-slice88/replay-r177/replay-summary.json)：以R176真实63请求为输入，新源 `62090ee4…`；**56/63逐字节相同**，7系统变化：`p013-s03`（目标修复）与`p001-s01`、`p001-s02`、`p001-s03`、`p013-s04`、`p013-s05`、`p014-s04`（新通用grace/rest规则外溢，均为预期修复方向，**尚未逐系统独立全字段真值覆盖**）。
  - `p001-s01`/`p001-s02`：各5个事件仅`grace:true`的`duration`变为0；`p001-s03`：4个grace duration→0，另3个grace type 16th→eighth；`p013-s04`：1个grace duration→0；`p013-s05`：4个grace duration→0，另3个grace type 16th→eighth；`p014-s04`：仅删假rest r001；其他字段全部不变。
  - `p013-s02` 保持逐字节不变，旧冻结节奏/声部真值复评仍 **81/81**（[R177评分](artifacts/after-slice88/score-p013s02-R177.json)）。此前中间试验曾把显式grace helper放在既有专用helper之前，导致p013-s02 54/81；已移到之后，最终全63重放p013-s02为56同之一且81/81。
- p013-s03：R176旧源真值评分 [20/81](artifacts/after-slice87/score-p013-s03-R176.json)，修复后新源真值评分 [81/81全12字段](artifacts/after-slice88/score-p013-s03-R177.json)（语义81/81、书写音高81/81，缺0/多0/错配0）；measures `[17,20,24,20]`，9 grace全部零时值eighth、24个6:4事件、0 rest。`truth-p013-s03-visible-full.json`未改（SHA `294b91cf…b3ef`）。
- **R177真实App实捕**：[63/63 HTTP200](artifacts/after-slice88/app-request-capture-r177)，全部绑定新源`62090ee4…`，与固定源重放63/63逐字节相同；与R176真实实捕比较同为上述7变/56同。无产品外系统被隐式修改（均经重放逐字节确定）。

### 93.3 最终 release R177 真实15页整本与落盘

- `MODE=release bash ios/build_app.sh` exit0（[日志](artifacts/after-slice88/logs/build_app_release.log)），可执行 **`634474efa2e1202358487eb1ec86295572028a6110e2109591836e9433a13ada`**（旧R176 `2ad2d771…`）；全新`simctl create`空iPad模拟器 **D053-FinalEntry-R177**（UDID `1F4122D9-9292-4427-B414-29205D8476AB`）安装同哈希，原15页PDF夹具`36f29a89…70b1`，[身份](artifacts/after-slice88/simulator-identities-r177.json)、[宿主身份](artifacts/after-slice88/logs/host-identity-r177.json)、[worker身份](artifacts/after-slice88/worker-identity-final.json)同源`62090ee4…`。真实UI走完导入→15页识别→校对→确认→保存→打开→杀进程重开：**15/15 READY/SAVED**，待确认`0/4/2/0/0/1/0/0/12/7/0/0/0/4/3`（R176为…6/3，第14页6→4），打开与重开均`第 1 / 28 页`；XCUITest **1 passed/0 failed/0 skipped、exit0**（[UI日志](artifacts/after-slice88/logs/xcodebuild-r177-whole-book.log)、[xcresult摘要](artifacts/after-slice88/xcresult-summary-r177.json)）。[计时诊断](artifacts/after-slice88/r177-app-timings.json) confirm→ready 5.810–9.051秒、中位7.489、均值7.417；**仅同次模拟器诊断，非G-B、未上iPad真机**。
- [R177落盘](artifacts/after-slice88/generated-r177)：相对R176**只第2页(index1)、第14页(index13)、第15页(index14)三页XML及整本变化，其余12页逐字节相同**。第2页60570→60576字节（16小节/267 note/3 rest/14 grace/24 tm不变，仅grace时值/类型写入变化）。第14页：15→**16小节**、400→399 note、2→1 rest、14→15 grace、168→192 time-modifications。第15页：182→181 note、1→0 rest（其余不变）。整本`7b866f9b…1077`：1440 TPQ、**226小节**、3231 note、53 rest、35 grace、942 time-modifications、14新页断（R176 225/3233/55/34/918）。增1小节来自p013-s03补回m4；总减2 note/2 rest来自p013-s03与p014-s04的两个假方块休止；+1 grace来自p013-s03补回的未标记grace，+24 time-mod来自p013-s03的24个6:4事件正确导入。**此三页/整本变化均与§93.2的7个变化系统一一对应；不把它冒充已全字段核完剩余系统。**
- **独立审计** [`audit_d053_slice88_p013s03_fix.py`](audit_d053_slice88_p013s03_fix.py) **70/70**（[报告](artifacts/after-slice88/audit-r177-p013s03-fix.json)）：不导入生产者/worker/评分器；复算lock/宿主/worker身份、源码含5个helper、136 Python与1441 JVM、release二进制与安装身份、R177 15READY/SAVED/打开/重开、12页同+3页与整本差量与指标、63/63实捕同固定重放、7个变化系统逐事件差异范围、p013-s02不变81/81、p013-s03 81/81及9grace/24六连音/0rest、覆盖账。`D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`real_app_whole_book_run_for_final_binary=true`、`new_independent_defect=null`。
- 覆盖仍 **25/63系统、1460/3226事件**（p013-s03本段由20/81修到81/81，不增加覆盖）；独立书写音高+节奏/声部 **15系统814事件**；仍余 **38系统1766事件**。整本全字段未达>99%，G-A未达；G-B仅模拟器诊断，未上真机。

**下一轮计划项（只继续 D-053）**：继续独立核对下一个未覆盖系统 `p013-s04`（p013-s01/s02已有节奏/声部真值；`p013-s03`刚补全；p013-s04在R177的本次通用规则下仅1个grace duration→0，尚未冻结全字段真值）。对其中性图双盲读→必要第三像素仲裁→冻结真值→对当前最终源R177真实响应评分；发现真实错误继续按通用根因一次只修一处并回归/重放/最终release整本/独立审计；否则下一系统。不开始#06、不宣称D-053/G-A/G-B通过。

**第八十八段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 唯一 running D-053；完成项=五类通用修复（尾框24px/显式grace0与单旗eighth/未标记小grace/带干方块rest/印6连音和弦组）、4新单测+扩展尾框测试、Python136/136、JVM1441/1441、63重放56同7变（p013-s03 target、其余仅预期grace/rest规则外溢）、R177 release真实15页全保存/打开/重开、p013-s03 81/81全12字段、独立审计70/70；新登记独立缺陷0；下一轮=p013-s04双盲读/仲裁/冻结/评分；不宣称达标、不开始#06。
## 94. 第八十九段：p013-s04 中性图双盲读+第三像素声部仲裁、冻真值71事件；当前最终源R177真实响应41/71全12字段（音高71/71），发现节奏类真实错误待修（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一running；上一段下一项=p013-s04中性图双盲读→必要仲裁→冻结→对当前最终源R177评分。**完成项**：两人独立盲读71事件、15字段仅voice 35处分歧→第三中性像素仲裁（全35列全部向上共干/9个向上双梁组、无独立向下符干/第二声部梁/休止、m3每对A3共用一根居中向上符干）→采用B全71事件voice=1；冻结真值；对R177最终源真实响应评分 **41/71全12字段（音高71/71，语义41/71）**；独立审计40/40。**本段不改产品源/权重/参数/旧真值**；未开始修此段新发现错误（下一轮），D-053仍running未验收。

### 94.1 真值与仲裁（不冒充人工签名）

- 盲读员A/B：仅读[中性目录](artifacts/after-slice89/neutral/p013-s04)的metadata+5 PNG；[A](artifacts/after-slice89/blind/blind-a-p013-s04.json)与[B](artifacts/after-slice89/blind/blind-b-p013-s04.json)各71事件、4小节[16,18,17,20]、1 grace、0 rest、18个连音事件；两人原始15字段仅`voice`在35个低位A3行不同（A按音区猜A3=voice2；B全部voice1）；其余音高/时值/onset/连音/装饰音等14字段全71事件一致。两份文件SHA `0092cde2…7f55` / `bfa9941b…0e82`；neutral metadata SHA `be99976c…679c`；原crop R177 `058-p013-s04.crop.png` SHA `230c8aaa…1035`、尺寸2364×202。
- 第三仲裁 [`arbitration-p013-s04.json`](artifacts/after-slice89/arbitration-p013-s04.json)（SHA `df1dff2c…183c`）：m1/m2/m4低位A3与上符头全共一根向上符干并同属朝上双梁（35列/35根符干/9个向上双梁组）；无任何独立向下符干、第二声部符梁或休止；m3每列两枚A3两独立符头共用中间一根向上符干；故按标准共干分组 **全71事件voice=1**（B成立；A voice2与共干事实矛盾）。`shared_notehead=false`（m3两枚独立符头）。m3第5列前grace：小符头约12×10、单旗向上、升号质心y≈158.1对齐小符头y≈158.4（G3间）→**G#3 single-flag eighth**、voice1；主音A3自然。四小节首列各一约15×10实心方块特殊字形：三人均不按普通音符计（truth不含）；若未来政策算作D4方形符头须四小节一致全加（71→75，onset0），truth写明未采用。印刷“188”仅记录为可见印刷号、不作小节键；无印刷拍号/调号，二分小节（2 quarters）由时钟推得，未称印拍号。
- [冻结真值](truth-p013-s04-visible-full.json)（SHA `faeb85c4…0589`）：71 note、4小节[16,18,17,20]、**voice=1全71**、**1 grace G#3 eighth duration0 onset1 m3col5**、0 rest、dots0、shared_notehead false、m3为8列各两枚A3独立符头；**m2最后3列6事件=3:2三连音、m4最后6列12事件=6:4六连音，全部16th duration1/6**；每小节时钟闭合2 quarters、onset连续。列栈：m1 `[E4,A3]×4+[C4,A3]×2+[E4,A3]×2`；m2 `C4+A3,C4+A3,E4+A3,E4+A3,C4+A3,E4+A3,C4+A3,E4+A3,C4+A3`；m3 `[A3,A3]×8`；m4 `C4+A3×2,D4+A3×2,F4+A3×2,E4+A3×2,D4+A3×2`（按前四列及后六列顺序）。
- r218书写音高71序列按印刷顺序（同列grace先于主音）正好匹配 **第14页0起259..329**；同样序列也匹配 **第2页82..152**→只作佐证，**不声称全局唯一**。`r218` SHA `8c137bb1…b069`。印刷号188仅存档。
- 回退说明：B盲读原始事件列表把主A3双音排在grace之后；按既有约定“同列零时grace在印刷顺序先于主音”重排并重编index（只改顺序，不改任何评分字段）；重排后恰好匹配r218。两份原盲读文件保持原样未改。

### 94.2 R177 最终源真实响应评分：41/71，音高71/71，真实节奏错误

- 对未修改的R177 release真实捕获 `058-p013-s04`（source `62090ee4…`，binary `634474ef…`）评分（[报告](artifacts/after-slice89/score-p013-s04-R177.json)，label 说明 prior to any p013-s04 fix）：truth 71/observed 71，缺0/多0，**全12字段41/71**、语义8字段41/71、**书写音高71/71**（含grace G#3，所有音高正确、voice全1正确）；observed小节[16,18,17,20]与truth同。
- 真实错误字段计数：duration20、tuplet18、onset25、type3。具体：①**m2后3列（6事件）** observed仍16th duration1/4、tuplet null；truth 16th 1/6 +3:2；后两列onset随之由7/4,2偏到5/3,11/6（首列同3/2）。②**m4后6列（12事件）** observed仍16th 1/4、tuplet null；truth 16th 1/6 +6:4；后5列onset整体偏后。③**m3前两列（4事件）** observed前两音成32nd 1/8、onset0/1/8，truth应为两列各两A3 16th 1/4、onset0/0与1/4/1/4；后续onset连锁偏后（如1/2偏移到1等处）；**grace** observed type16th onset5/4，truth eighth onset1。④全71音高、voice1正确（说明pitch检测与单声部判定好；错在节奏分组/连音投影和双符头开头的分组）。
- 独立审计 [`audit_d053_slice89_p013s04.py`](audit_d053_slice89_p013s04.py) **40/40**（[报告](artifacts/after-slice89/audit-p013s04.json)）：复核真值SHA/盲读门/hash、raw仅voice35差、接受后15字段71全等、仲裁事实、时钟/连音/列栈/square/188/非唯一r218、独立重评41/71及错配计数、m2/m4缺连音及m3 32nd/grace偏、音高序列与voice全对；覆盖26/63系统、1531/3226事件、余37/1695、独立书写音高+节奏/声部16系统885事件。`D053_running_not_accepted=true`、G-A/G-B/验收均false、新独立缺陷null。

**下一轮计划项（只继续D-053）**：修p013-s04实测节奏错误（按通用根因一次一类）：m2 3列3:2三连音投影；m4 6列6:4六连音投影（现helper要求2组，需泛化到单组）；m3开头的成对A3 16th（现detector误分32nd/1/8）与grace type eighth/onset1。然后聚焦单测、全Python/JVM回归、固定63重放、最终release重建、全新模拟器真实15页整本、独立审计；若其他系统受影响同样按通用规则审查，验证后才更新覆盖到26系统1531事件（本段truth已冻但未算“通过”覆盖）。不开始#06、不宣称G-A/G-B、未上iPad真机。

**第八十九段收尾**：计划出处=REFINEMENT-PLAN #05 D-053唯一running；完成项=p013-s04双盲+voice仲裁+真值71事件+当前最终源R177真实响应评分41/71全12（音高71/71）+审计40/40；新登记独立缺陷0；下一轮=修p013-s04实测节奏错误（m2 3:2、m4 6:4、m3双A3 16th与grace）；不宣称达标、不开始#06。
## 95. 第九十段：p013-s04 节奏真实错误三类通用修复；R178最终release真实15页整本，p013-s04 71/71全12字段、独立审计64/64（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053唯一running；上一轮下一项=修p013-s04实测节奏错误（m2 3:2、m4 6:4、m3双A3 16th与grace）。**完成项**：三处通用修复（并排同音双符头列合并；单梁3:2或6:4和弦连音组投影；显式grace在raw stem_dir=<na>时用旗矩形几何确证单旗并校eighth）→聚焦单测2个；Python **138/138**、JVM **1441/1441**；新源63重放59同4变（p013-s04目标 + p001-s02/p001-s04/p014-s01通用规则外溢，音高/事件数/声部不变）；最终release **R178**真实15页整本；p013-s04 **71/71全12字段**；独立审计 **64/64**。本段未改权重/参数/契约/真值；新登记独立缺陷0；D-053仍running未验收。

### 95.1 三类通用修复（由p013-s04真实错误，按通用几何/像素/时钟条件，不按系统名特判）

- [`semantic_producer.py`](../../../../tools/local-pitch-detector/semantic_producer.py)：
  1. **并排同音双符头列** `_reconcile_unison_double_head_columns`：对“整小节仅由相邻同音（同step/alter/octave）并排双符头对组成（可含零时grace）”的measure，逐对条件：同声部/同y差≤2px、两raw符头盒间隙[-4,1.5]px、中心距15–24px、两端都是普通raw16th/32nd（无grace/dots/tie/slur/tuplet）。以左组id/anchor合并为一列；时长由至少1个未受影响完整闭合小节共同唯一T除以列数，仅当恰为16th(1/4)接受；所有声部闭合T才接受，否则原值/onset完全恢复。p013-s04 m3八列各两枚A3→16th at0,1/4,…,7/4（原前两枚32nd1/8修正）；同规则外溢p001-s04 m3、p014-s01 m2的同类并排对（见§95.2）。
  2. **单梁3:2/6:4和弦连音组** `_reconcile_single_beamed_tuplet_groups`：每小节恰1个高置信raw tupletNum（在measure内、恰在1条高置信raw beam内）；beam x±24px内成员恰覆盖3或6个不同候选组且每组2个普通同声部成员；其余发声条目必须完整并可闭合到ordinary_end；无tupletNum的未受影响完整小节必须共同唯一T（≥2小节支持）；per_note=(T−ordinary_end)/k，仅当per_note×actual/normal=1/4（名义16th）接受；成员设16th/duration per_note/tuplet{actual,normal}后重算onset，所有声部仍闭合T才保留，否则原值全恢复。p013-s04 m2后3列6事件→3:2 1/6；m4后6列12事件→6:4 1/6；外溢p001-s02 m3后3列6事件→3:2（见§95.2）。
  3. **raw stem_dir缺失的显式grace单旗几何** `_grace_has_one_attached_single_flag`增强：raw attr `stem_dir="<na>"`时仍可用旗矩形位于上符干右上/下符干左下的同样几何+无梁+恰1高置信flag+单旗高/符头高带(1.5–2.3)证明；该raw16th grace类型校eighth、duration0。p013-s04单个G#3 grace由16th onset5/4变成eighth duration0 onset1；既有带stem_dir的grace及p013-s03不变。
- 源码 `62090ee4…`→**`ff1b581a40c60577d54aa767dcdcedcc3d8eb593af22869a9b72bfbe20aea3c0`**；`lock.json`/`LocalRecognitionHost.kt`同值；权重`0d62838e…`、params`20a813f4…`、device cpu同前；无系统名硬编码；临时debug日志已全部清除（审计检查）。
- **单测/回归**：[`test_semantic_producer.py`](../../../../tools/local-pitch-detector/test_semantic_producer.py)新增`test_unison_double_head_columns_merge_adjacent_same_pitch_pairs_only_with_clock`（4对同音并排双头、两对不同组+两对同组；正例合并、错音反例拒绝）与`test_single_beamed_tuplet_groups_project_three_colon_two_chords_from_clock`（6普通列+3连音列共18事件；正例、缺tupletNum反例拒绝）。全量Python **138/138 OK**（[日志](artifacts/after-slice89/logs/python-unittest.log)）；四套JVM `--rerun-tasks` **1441/1441，0失败/0错误/0跳过**（[Gradle](artifacts/after-slice89/logs/gradle-regression.log)、[JUnit](artifacts/after-slice89/junit-summary.json)）；installDist exit0。

### 95.2 固定63请求重放：59同、4变；p013-s04 41→71/71

- 以R177真实63请求为新基线，用新源重放（[静默重放汇总](artifacts/after-slice89/replay-r178/replay-summary.json)）：**59/63逐字节相同，4变**：`p013-s04`目标修复；`p001-s02`、`p001-s04`、`p014-s01`为刚新增两条通用规则的预期外溢（**这3个系统尚无独立全字段真值，仅登记为规则外溢，不称已核**）。
  - `p013-s04`：**71/71全12字段**（语义71、书写音高71，缺0/多0/错配0；[R178评分](artifacts/after-slice89/score-p013-s04-R178.json)）；修复前R177为[41/71](artifacts/after-slice89/score-p013-s04-R177.json)（音高71/71）。m2/m4连音、m3双A3开头、grace type/onset全部正确；1 grace G#3 eighth duration0 onset1；18连音行；0 rest；4小节[16,18,17,20]。
  - `p001-s02`：m3后3列6事件→3:2 1/6；m4开头并排A3两32nd→16th/onset修复（[两处变化]；字段域onset/duration/type/tuplet）；重放59同之一后该系统的连续变化仅这些。`p001-s04`：m3并排A3列合并，仅9个onset移动（16事件 measure3中pairs；音高/时值/声部不变）。`p014-s01`：m2开头并排A3两32nd→16th/onset（32nd计数4→2，其余2个合法32nd不动；16个事件节奏字段变化）。三者measures/事件ID/事件数全不变，变化字段仅限onset/duration/type/tuplet，无kind/step/alter/octave/dots/voice/grace改变。
  - 覆盖真值内其他系统（含p013-s02、p013-s03等）全部59同，未受影响。

### 95.3 R178 最终 release 真实15页整本、落盘与审计

- `MODE=release bash ios/build_app.sh` exit0，可执行 **`38f244e1d924496cc7a489887e109890d85253bf2c605f08de0ab6bed3c526c3`**（R177旧`634474ef…`）；全新`simctl create`空模拟器 **D053-FinalEntry-R178**（`F44A146F-B640-40E4-B02F-3348DE8883A1`）安装同哈希，原15页PDF夹具`36f29a89…70b1`；[身份](artifacts/after-slice89/simulator-identities-r178.json)、[宿主](artifacts/after-slice89/logs/host-identity-r178.json)、[worker](artifacts/after-slice89/worker-identity-final.json)同源`ff1b581a…`。真实UI走完导入→15页识别→确认→保存→打开→杀进程重开：**15/15 READY/SAVED**，待确认 `[0,1,2,0,0,1,0,0,12,7,0,0,0,1,2]`（R177 `[0,4,2,0,0,1,0,0,12,7,0,0,0,4,3]`；第2页4→1、第14页4→1、第15页3→2，其余同）；打开与重开均 `第 1 / 28 页`；XCUITest **1 passed/0 failed/0 skipped、exit0**；[xcresult](artifacts/after-slice89/xcresult-summary-r178.json)。[计时诊断](artifacts/after-slice89/r178-app-timings.json) confirm→ready 5.049–8.236s、中位6.421、均值6.441，**仅同次模拟器记录，非G-B、未上iPad真机**。
- R178真实实捕：63/63 HTTP200、全部绑定新源`ff1b581a…`、与固定源重放63/63逐字节相同；同R177真实实捕比较为上述4变/59同。无其他系统隐式变化。
- [R178落盘](artifacts/after-slice89/generated-r178) vs R177：**只第2、14、15页与整本变，其余12页逐字节相同**。第2页 time-mod 24→30、bytes 60576→61457（measures/note/rest/grace同）；第14页 time-mod 192→210、bytes 110447→112986（其余计数同）；第15页 bytes40963→40965（其余同）。整本`4d381b1c…9ed59`：1440 TPQ、**226小节、3231 note、53 rest、35 grace、966 time-mod、14新页断**（R177 226/3231/53/35/942；仅time-mod +24，对应p013-s04 +18连音与p001-s02 +6连音）。无新增/删除事件行，音高/声部/休止计数不变。
- **独立审计** [`audit_d053_slice89_p013s04_fix.py`](audit_d053_slice89_p013s04_fix.py) **64/64**（[报告](artifacts/after-slice89/audit-r178-p013s04-fix.json)）：验证lock/宿主/worker身份、helper+debug清除、Python138+新测试名、JVM1441/exit0、R178二进制与安装/设备/fixture、15READY/SAVED/打开重开/issue计数/xcresult/计时、12页同+3页差量、整本指标与hash、63/63实捕同重放、4个变化系统字段域/计数/关键模式、p013-s02不变、p013-s04 71/71全12与1grace+18连音+0rest、truth hash未改、覆盖26系统1531事件。`D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。同目录保留先行真值阶段[独立审计40/40](audit_d053_slice89_p013s04.py)与[修复前评分41/71](artifacts/after-slice89/score-p013-s04-R177.json)、[真值阶段汇总](artifacts/after-slice89/validation-summary-before-fix.json)。
- 覆盖仍 **26/63系统、1531/3226事件**（p013-s04由41/71修到71/71，不增覆盖）；独立书写音高+节奏/声部 **16系统885事件**；余 **37系统1695事件**。整本全字段未达>99%，G-A未达；G-B仅模拟器诊断，未上真机。

**下一轮计划项（只继续D-053）**：下一未覆盖 `p013-s05` 中性图双盲读→必要第三像素仲裁→冻结真值→对当前最终源R178真实响应评分；p013-s05在R177/R178仅有slice88通用grace修正（4个grace duration→0，另3个grace type16th→eighth），尚无独立全字段真值，不把其当已核。之后逐系统推进；发现错误继续按通用根因一修一验；不开始#06、不宣称D-053/G-A/G-B通过。

**第九十段收尾**：计划出处=REFINEMENT-PLAN #05 D-053唯一running；完成项=三类通用修复（并排同音双符头列合并/单梁3:2·6:4连音组/缺stem_dir显式grace单旗几何）+2新单测、Python138/138、JVM1441/1441、63重放59同4变（p013-s04目标+p001-s02/p001-s04/p014-s01规则外溢）、R178最终release真实15页READY/SAVED/打开重开、p013-s04 71/71全12字段、落盘仅第2/14/15页与整本变、独立审计64/64；新登记独立缺陷0；下一轮=p013-s05中性图真值；不宣称达标、不开始#06。
## 96. 第九十一段（进行中）：p013-s05 双盲读+第三像素仲裁完成；真值待冻结、当前源R178评分待做（2026-12-24 05:00，D-053仍running）

**计划出处**：精修 #05 D-053唯一running；上一段下一项=p013-s05中性图双盲读→必要仲裁→冻结→对最终源R178评分。**完成项**：两位独立盲读+第三中性像素仲裁均完成，证据已落盘；**truth尚未冻结、未对本源评分**；未改产品源。下一轮从冻结truth继续。

- 中性图：`artifacts/after-slice90/neutral/p013-s05`来自R178真实实捕`059-p013-s05.crop.png`（SHA `65494bc5…b708`，2364×190），metadata SHA `a7deb629…10dd`；两盲读A/B：[A](artifacts/after-slice90/blind/blind-a-p013-s05.json) SHA `5e364a2b…e9cc`、[B](artifacts/after-slice90/blind/blind-b-p013-s05.json) SHA `6ffe8023…9576`；[第三仲裁](artifacts/after-slice90/arbitration-p013-s05.json) SHA `911d39ee…af04`。
- 两盲读一致：**69事件、4小节[20,16,17,16]、4 grace、0 rest、无tuplet、全voice1**；列数每小节8。除m1第3/5/7列装饰音的alter外，15字段逐事件全同。
  - m1：8列`D4+A3` 16th双音（onset0,1/4,…,7/4）；第1/3/5/7列前各1个带斜线单旗小号**八分**grace，书面位置均在C4下加线，4个同音高同八度同形；第一个grace前有♯（仲裁bbox≈[174,118–187,142]，中心≈180.6,128.6，与首grace头y≈128.4对齐；4个grace头中心≈200.0/341.3/480.0/621.0,y≈128.3–128.4）。
  - m2：8列`D4+A3×2, E4+A3×2, D4+A3×2, C4+A3×2`全部16th；m4：8列`D4+A3`全部16th。
  - m3：首列**三音`D4+B3+A3`**（D4为上、B3中、A3左下错位），其余7列`A3+B3`二度错位双音，全部16th、onsets0..7/4。首列D4是一枚约15×9实心方块/矩形字形（仲裁bbox≈[1384,120–1398,129]，中心≈1390.7,125.1），与上行符干x≈1386–1387连续相接并通到双梁。**两位盲读均计入该D4**（A低置信方形符头、B medium三音叠置）；第三仲裁独立确认应计为D4音符，不计为休止。每小节首和弦下方tenuto短横线、m3末→m4的圆滑/滑音线均不计事件；印刷“192”只记录，不用作小节键；无印刷拍号/调号，2 quarters由时钟推得。
- **唯一盲读分歧与仲裁**：A把第1个grace记C#4、后3个记C4（认为升号只作用首音）；B把4个grace全记C#4（同小节同音名同八度临时记号持续）。第三中性像素事实：m1**仅首grace前印一个♯，后三个grace前/周围均无♯或♮**（间隙像素无墨迹）；四者同为C4位置的小实心符头、单旗+斜线。按标准现代记谱同小节同音名同八度临时记号持续规则，仲裁裁定 **4个grace全部C#4**（high），并保留“只印了一个♯在首grace前”事实。故truth应取B的4个C#4（A仅3处alter不同）。
- **r218佐证存在一处待解释**：含m3首列D4的69音序列**不匹配**r218任何页；**去掉该D4后的68音序列**恰好匹配r218第14页0起**330..397**，也匹配第2页**153..220**（不称全局唯一）。即r218终稿未含这个方块D4；而两位独立盲读+第三像素仲裁都判定它是连在符干上的D4音符应计入。truth尚未冻结，下一轮须在记录中明确此冲突：不得静默改blind/arbiter决定；若要采用69事件真值，须写清r218仅对除该D4外68音佐证；若要改按r218排除，须再仲裁并重做评分。当前不冻结、不评分。
- 下一步（只D-053）：解决上述D4冲突并冻结`truth-p013-s05-visible-full.json`（暂按盲读+仲裁69事件、4个C#4 grace、m3首列D4+B3+A3）→对当前最终源R178真实响应`059-p013-s05`评分→若发现真实错误按通用根因一修一验；否则下一系统。不开始#06、不宣称G-A/G-B、D-053仍running。

### 96.1 补记（05:02）：p013-s05 truth 已冻结并按盲读+仲裁69事件；对R178真实响应评分29/69，发现缺小节框与缺方块D4

前述“truth待冻结、未评分”已完成：
- 冻结[truth-p013-s05-visible-full.json](truth-p013-s05-visible-full.json)（SHA `c9a9085ce9ab9c5e51f0c0e385afccf75d3d175ed1a8ed81690c8e5915839a6a`）：**69事件、4小节[20,16,17,16]、4 grace全部C#4 eighth dur0、0 rest、无tuplet、voice1**；m3首列`D4+B3+A3`（D4为实心方块，两盲读+仲裁均计）、其余7列`B3+A3`；其余列栈见验证汇总。r218冲突明确记录：含D4的69音不匹配；去该D4后的68音匹配第14页0起330..397及第2页153..220，不称唯一；truth保留独立盲读+仲裁的69事件，不静默改读法。构建脚本 [`build_d053_p013_s05_full_truth.py`](build_d053_p013_s05_full_truth.py)。
- 对当前最终源R178真实实捕`059-p013-s05`（source `ff1b581a…`，binary `38f244e1…`）评分（[报告](artifacts/after-slice90/score-p013-s05-R178.json)，[score脚本](score_d053_p013_s05_slice90.py)）：observed **68事件、仅3小节[36,16,16]** vs truth 69/[20,16,17,16]；缺17/多16；**全12字段29/69**、语义45/69、书写音高29/69（这些比例受小节错位破坏，不能当真实准确率）。真实错误：①raw仅有3个measure框（[834..1334],[1347..1838],[1836..2373]），开头缺m1框——首小节被并进truth m2成为observed m1（36事件，x192..1264）；truth m1前20事件全对20/20可作为局部事实，但整体小节索引错位；raw小节线其实有x≈41.4/823.8/1334.2/1841.8/2356.3。②truth m3首列方块D4在raw中**无任何candidate/raw note行**（只有B3 x1396.5..1416.5、A3 x1377.3..1398.1），故R178缺该D4（observed m2 16 vs truth m3 17）；第三仲裁将其计为D4音符；r218反而省略它。下一步只继续D-053：先修开头小节框缺失，再处理/裁定方块D4（两盲读+仲裁计音符，但r218省略；若产品要计入需从像素/符干恢复，否则必须重仲裁并记录，不静默改truth）→单测/回归/63重放/最终release/审计。D-053仍running未验收。

## 97. 第九十二段：p013-s05 开头小节框缺失通用修复；R179最终release真实15页整本，leading框恢复，52/69位置对齐分但去争议D4后68/68；独立审计54/54（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053（唯一 running）；上一段§96.1下一项=继续 p013-s05，先修开头小节框缺失，再处理方块D4。**本段完成项**：只修一处——新增通用 `_recover_missing_leading_measure_box` 恢复开头缺失的 raw measure 框；补1个聚焦单测；Python **139/139**、JVM **1441/1441**；新源63重放 **62同1变**（只有p013-s05）；重建release R179并在全新空模拟器真实走完15页导入→逐页识别→逐页确认保存→打开→杀进程重开；独立审计 **54/54**。**未改 truth/权重/参数/阈值/契约**，新登记独立缺陷0；D-053仍running未验收，未开始#06，未宣称G-A/G-B或iPad真机。

### 97.1 通用根因修复：仅从两条小节线+首框左缘恢复开头缺失框

- 真实R178实捕的raw detector有五条合并小节线x≈[45.5,827.8,1338.2,1846.1,2360.2]（2380归一化坐标）却只有3条measure框，首条框从834.2开始；45.5/827.8两条线围成的truth m1完全无框，导致raw第一条框覆盖truth m1末尾+m2，初始输出把m1 20事件与m2 16事件并入一个36事件measure，m2的16个onset被写成从2开始。
- [`semantic_producer.py`](../../../../tools/local-pitch-detector/semantic_producer.py)新增 `_recover_missing_leading_measure_box` 并只在既有reclip/trailing/overshoot/interior恢复都未命中时尝试：`len(measure_boxes)>=2`；原始合并小节线总数**恰为框数+2**；首框左边之前**恰有两**条raw小节线、无其他线；两条线跨度≥24px；首框起点在这两条线闭边界之后0–24px；所有raw框起点不得早于闭边界−4px。满足时只插入 `[opening, first[1], closing, first[3]]`，仅measure 1加`missing_leading_measure_frame_recovered_from_two_raw_barlines`。全部63份已存raw几何中此精确条件只命中p013-s05；无系统名/小节编号特判，不拉伸邻框，不改变任何事件或事件字段。
- 聚焦单测[`test_missing_leading_measure_frame_is_recovered_only_from_two_raw_barlines`](../../../../tools/local-pitch-detector/test_semantic_producer.py)覆盖正例（4个小节事件正确归桶、仅首小节warning）与反例（缺开线/内部多一条线/首框起点距闭边界>24px均拒绝）。源码身份`ff1b581a…`→**`7688f249a486e92885168efe3d7b1715699e853b20a2cfc1c6466709a2a2db93`**；`lock.json`与`LocalRecognitionHost.kt`同值；权重`0d62838e…22cd`、params`20a813f4…9b55`、device cpu不变；未改raw detector权重/阈值。
- **回归**：Python全量 **139/139 OK**（[日志](artifacts/after-slice91/logs/python-unittest.log)）；四套JVM `--rerun-tasks` **1441/1441，0失败/0错误/0跳过**（核心识别380/MusicXML104/App928/CLI29，[Gradle](artifacts/after-slice91/logs/gradle-regression.log)、[JUnit](artifacts/after-slice91/junit-summary.json)）；`:tools:recognition-cli:installDist` exit0。

### 97.2 固定63重放与真值评分：只有p013-s05变；位置对齐分52/69，去掉争议D4后68/68

- [R179固定worker重放](artifacts/after-slice91/replay-r179/replay-summary.json)以R178真实63请求为输入：**62/63逐字节相同，只有p013-s05变化**。p013-s05 measures **3→4**、每小节事件 **`[36,16,16]`→`[20,16,16,16]`**；68个event ID及顺序全不变；仅n021..n036的16个`onset`恢复为m2内`0..7/4`（原`2..15/4`），其他事件字段不变；仅新m1加leading恢复warning。R178/R179各63真实捕获与重放逐字节相同（[捕获-重放核对](artifacts/after-slice91/capture-vs-replay-r179.json)），代理63条均HTTP200且绑定新源。
- 对未改的冻结69事件truth做位置对齐评分（[R179报告](artifacts/after-slice91/score-p013-s05-after-leading.json)）：R178 29/69→R179 **52/69全12字段**，observed 68/4小节`[20,16,16,16]`；因缺失的truth m3首事件D4导致该小节位置配对从第1项起整体错位，该位置分数不能当作真实准确率。按事件内容独立核对：**把冻结truth中唯一争议方块D4去掉后的68事件，与R179的68个observed事件逐项（小节/音高/类型/时值/附点/onset/voice/grace/tuplet/kind）完全一致68/68**；即本轮已恢复除D4外的全部真值事件和四小节边界。仍需解决D4。
- **D4仍缺，冲突没有静默处理**：D4在frozen truth 69事件中；R179 raw候选与输出仍无该D4（68事件）。D4有两位盲读+第三像素仲裁判为音符，但r218删去它后68音才匹配、且p013-s03三处同形方块此前被第三仲裁排除；因此下一轮必须先做政策一致的独立复核/再仲裁，再决定是否计入以及如何从像素恢复。**本段未改truth**（SHA `c9a9085c…9a6a`）。归并既有D-053残余，新独立缺陷0。

### 97.3 R179最终release真实15页整本、落盘与独立审计54/54

- `MODE=release bash ios/build_app.sh` exit0（[日志](artifacts/after-slice91/logs/build_app_release.log)），可执行 **`e8ab0b97515c10ab9f9ce89cdfc903d433298cb738585460b637f146853e47f3`**（R178旧`38f244e1…`）；全新`simctl create`空iPad模拟器 **D053-FinalEntry-R179**（UDID `206E74F5-BFF9-4D02-847F-840BD348093E`）安装同哈希，原15页PDF夹具`36f29a89…70b1`；[身份](artifacts/after-slice91/simulator-identities-r179.json)、[worker](artifacts/after-slice91/worker-identity-final.json)同源`7688f249…`。真实UI走完导入→15页识别→逐页确认/保存→打开→杀进程重开：**15/15 READY/SAVED**，待确认 `[0,1,2,0,0,1,0,0,12,7,0,0,0,0,2]`（R178第14页1→0，其余同）；打开与重开均为`第 1 / 28 页`；XCUITest **1 passed/0 failed/0 skipped、exit0**、681.607秒（[xcresult摘要](artifacts/after-slice91/xcresult-summary-r179.json)）。[计时诊断](artifacts/after-slice91/r179-app-timings.json) confirm→ready 5.337–8.483秒、中位6.350、均值6.459，**仅本次模拟器诊断，非G-B、未上iPad真机**。
- 真实实捕 **63/63 HTTP200全绑定新源**、与固定源重放 **63/63逐字节相同**；对R178真实实捕为上述62同1变。R179落盘相对R178**仅第14页(index13)与整本变化，其余14页逐字节相同**。第14页保持399 note/其余计数，measures **16→17**：旧合并36-note小节拆成20+16，末四小节`[20,16,16,16]`，bytes仍112986，sha `cef595b3…→83d87aab…`。整本`77387295…f3ea`：1440 TPQ、**227小节、3231 note、53 rest、35 grace、966 time-modifications、14新页断**（R178 226小节/同一其余计数，bytes 829092→829093）。变化与§97.2的唯一变更系统一致。
- **独立审计** [`audit_d053_slice91_leading_fix.py`](audit_d053_slice91_leading_fix.py) **54/54**（[报告](artifacts/after-slice91/audit-r179-leading-frame-fix.json)）：不导入生产者/worker/评分器/App；独立核对lock/宿主/worker身份、新helper条件与无debug、Python139及新测试、JVM1441及四套细分、installDist、release二进制/安装/新空模拟器/夹具、15 READY/SAVED/issue/打开重开/xcresult/计时、14页同+第14页measures及16→17、整本227/3231/53/35/966/14及hash、63/63实捕=重放、仅p013-s05变、事件ID顺序/16个onset域/leading warning、truth未改、去掉D4后68/68、位置分52/69、覆盖账。`D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。
- 覆盖仍 **26/63系统、1531/3226事件**；独立书写音高+节奏/声部 **16系统885事件**；余 **37系统1695事件**。p013-s05真值已冻结但尚不能算验收通过（缺D4）。整本全字段未达>99%，G-A未达；G-B仅模拟器诊断，未上真机。

**下一轮计划项（只继续 D-053）**：先对p013-s05方块D4与p013-s03三处同形方块的记谱政策做一致、独立的再复核/像素仲裁（不把r218当唯一真值，不静默改truth）：若确认D4应计，则设计只针对“与向上符干/符梁连续相接、处相应音高的实心方块”且不误收p013-s03已排除方块的通用恢复并单测/重放/真拍/整本/审计；若复核改判不计，则须按证据修订truth并重做评分。之后继续下一未覆盖系统；不开始#06、不宣称D-053/G-A/G-B通过。

**第九十二段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 D-053 唯一 running；完成项=leading小节框通用修复+1新单测、Python139/139、JVM1441/1441、63重放62同1变（仅p013-s05，3→4小节且16 onset修正）、R179最终release真实15页整本与开机重开、p013-s05去掉争议D4后68/68全12字段（位置分52/69）、独立审计54/54；新登记独立缺陷0（D4归并既有D-053）；下一轮=先独立复核D4记谱政策并仅继续当前步；不宣称达标、不开始#06。

## 98. 第九十三段：p013-s05 方块 D4 记谱政策独立复核；truth 69→68 修订并保留旧版；R179 当前最终源 **68/68 全12字段**、独立审计 **46/46**（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；上一段 §97 下一项=先对 p013-s05 方块 D4 与 p013-s03/s04 同形方块做一致、独立的政策复核，不静默改真值。**完成项**：独立子审仅读三系统中性像素（只把 r218 作旁证）并输出高置信一致结论——**三系统共8个同形实心方块均不计入有音高真值**；按此把 p013-s05 truth 从69事件修订为**68事件**并保留旧69版文件与哈希；对未变 R179 当前最终源真实响应重评 **68/68全12字段**；独立审计 **46/46**。**本段未改产品源码/权重/参数/阈值/契约，也未重建/重跑 App**，新登记独立缺陷0（归并既有 D-053 的记谱语义项）；p013-s05 的可见书写音高+节奏/声部可记为本条通过，D-053 整体仍 running 未验收。

### 98.1 两遍一致复核：8个同形方块统一排除；r218仅作佐证

- 全新独立子审 [`square-policy-reviewer`](artifacts/after-slice92/independent-square-review.json)（SHA `0d880f9c…d9c7`，独立子代理，声明未读识别器输出、历史仲裁或真值）仅从三张原始中性图 `p013-s03/s04/s05 whole-original.png` 取像素，给出 `verdict=exclude_all_eight_from_pitched_truth`、`p013_s05_event_total=68`、`p013_s05_m3_col1_square_counted_as_pitched_D4=false`、`confidence=high`；精确奏法名称未声称。
- 8处方块：p013-s03 m1/m2/m3（3），p013-s04 m1–m4（4），p013-s05 m3（1）。本段独立复测全部三张中性图的原始像素（grayscale<140）：**8处逐行暗宽均近似恒定，宽13–16px、10–12行，范围跨度≤3px**（例如 p013-s05 m3 `[14,14,14,15,15,15,15,15,15,15]`；p013-s03 m1 `[16,16,16,15,15,15,16,16,16,16]`）；同页普通 D4 椭圆头参照为 `17,17,19,19,20,20,20,20,20,20,20,21`，有中间扩张、底端收束的椭圆轮廓。该事实与子审的高置信结论一致：方块是平边实心特殊字形，不是普通椭圆符头；仅凭 D4 谱位不能确认其为一个发声的 D4。
- 政策一致性：p013-s03 的3处与 p013-s04 的4处此前已由各自独立读谱/像素仲裁排除于有音高真值；若仅把 p013-s05 唯一同形方块算成 D4 便自相矛盾。故本段将 p013-s05 m3 col1 同等地排除于“可见书写音高/节奏声部”真值；这不否认方块“与符干/符梁相接”的像素事实，也不把它改称休止或断言具体是哪种演奏技法（语义未裁定）。
- r218 只作旁证，不作权威：修订后 p013-s05 的68音序列匹配 r218 第14页0起**330..397**、第2页0起**153..220**（不称全局唯一）；旧69音（含方块D4）在 r218 全页无匹配。更直接地，**p013-s03 truth 81音 + p013-s04 truth 71音 + 修订后 p013-s05 truth 68音 = 220音，逐音等于 r218 第14页0起178..397**，三段彼此连续；p013-s03/s04 真值文件未改。r218 的转录准确性与唯一性未声称，政策结论不依赖它单独成立。
- 两遍像素复核与政策编译证据：[`square-policy-review.json`](artifacts/after-slice92/square-policy-review.json)（SHA `57801d71…e9a9`）由 [`rereview_d053_slice92_p013s05_square_policy.py`](rereview_d053_slice92_p013s05_square_policy.py)生成；独立子审结果和全部8处方块的原始行宽均已写入。

### 98.2 truth 修订（69→68）与 R179 当前最终源重评

- 旧69事件 truth 原样备份为 [`truth-p013-s05-v69-superseded.json`](artifacts/after-slice92/truth-p013-s05-v69-superseded.json)（SHA `c9a9085c…9a6a`，即 slice90/96.1 的原始冻结版）；[`truth-p013-s05-visible-full.json`](truth-p013-s05-visible-full.json) 现为 **revision 2、68事件**（SHA `b45e8992a982d0bc8a95a8d0a98ceeb65b7cb871e27b1a955cbcbe8f8c255df7`）。只删除旧 m3 首列那个暂计的 D4（旧 index36、bbox≈[1384,120,1398,129]），其余67事件的音高/类型/时值/附点/onset/voice/grace/tuplet 字段不变；索引重排0..67，m3首列剩余 B3/A3 的 rank 由2/3→1/2。新分小节 **`[20,16,16,16]`**（68事件）、4个 C#4 八分零时值 grace、0休止、无连音、voice全1；m3为**8列均为 B3+A3**。原两份盲读文件与原始第三仲裁文件字节未改；truth 记录 `revision_history` 两版、旧版状态 superseded 及修订理由，未把原盲读/仲裁结果伪造成不存在。
- 修订脚本 [`rereview_d053_slice92_p013s05_square_policy.py`](rereview_d053_slice92_p013s05_square_policy.py) 先断言独立子审也排除全部8块，再写出按 SHA 绑定的新 truth；旧69版保存后未被覆盖。旧版下位置分52/69是旧期望的产物，**不再作为 p013-s05 的当前准确率**；当前按修订后 truth 重新评分。
- 对未变 R179 当前最终源真实响应 `artifacts/after-slice91/one-r179/059-p013-s05.response.raw.json`（同源 `7688f249…a2db93`）按修订后 truth 评分（[`score_d053_p013_s05_slice92.py`](score_d053_p013_s05_slice92.py) → [`score-p013-s05-R179-revised-truth.json`](artifacts/after-slice92/score-p013-s05-R179-revised-truth.json)，SHA `fca1625d…1f1a`）：**truth68/observed68、缺0/多0、全12字段68/68、语义8字段68/68、书写音高68/68、field_mismatch_counts={}**；observed小节 `[20,16,16,16]`。**p013-s05 的可见书写音高+节奏/声部本轮记为本条通过**；整页/整本的识别准确率>99%仍远未达到，D-053 未关闭。

### 98.3 当前最终包不变、独立审计46/46与覆盖账

- 本段未改产品源码/权重/参数/阈值/契约，当前最终包仍 **R179**：release 与 R179 全新空模拟器已安装可执行的实际 SHA 均为 **`e8ab0b97515c10ab9f9ce89cdfc903d433298cb738585460b637f146853e47f3`**；lock/`LocalRecognitionHost.kt` 同源 `7688f249…a2db93`。上段 §97.3 的 R179 真实 release App 15页 `READY/SAVED`、打开/杀进程重开第1/28页、XCUITest 1 passed/exit0 的整本证据仍对应当前最终包；本段因无产品改动未重建也未重复整本实跑，不能把模拟器计时诊断当G-B。
- **独立审计** [`audit_d053_slice92_p013s05_square_policy.py`](audit_d053_slice92_p013s05_square_policy.py) **46/46**（[报告](artifacts/after-slice92/audit-p013s05-square-policy.json)，SHA `ac357533…5d87`）：不导入生产者/worker/评分器/App；复算三张中性图8块的原始暗宽、普通D4椭圆参照、独立子审结论与哈希、旧69版备份与字节/哈希未改、原盲读/仲裁及p013-s03/s04真值未改、新旧事件结构恰只删D4、修订truth 68事件/四小节/4个C#4 grace/m3 8列B3+A3、r218 68音匹配/旧69无匹配/三系统178..397连续、R179响应哈希与独立重算68/68、评分报告一致性、release与模拟器实际可执行哈希/当前锁源、R179既有XCUITest通过、实际truth文件动态覆盖 **27/63系统、1599/3226事件** 与联合音高+节奏声部 **17系统953事件**。审计标记 `D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`p013_s05_visible_fields_accepted=true`、`new_independent_defect=null`。
- 覆盖：**27/63系统、1599/3226事件**；独立书写音高+节奏/声部 **17系统953事件**；未覆盖 **36系统1627事件**。整本全字段未达>99%，G-A未达；G-B仅模拟器诊断，未上iPad真机。
- 计划下一项（只继续 D-053）：按捕获顺序下一未覆盖 `p014-s01`（prefix `060-p014-s01`）做中性图双盲读→必要第三像素仲裁→冻结 truth→对 R179 当前真实响应评分；不把之前通用规则对 p014-s01 的变化当已核，不开始 #06、不宣称 D-053/G-A/G-B 通过。

**第九十三段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 D-053 唯一 running；完成项=独立子审+lead像素复测一致排除8块→p013-s05 truth保留旧版并修订69→68、R179当前源重评68/68全12字段、独立审计46/46、覆盖27/1599；新登记独立缺陷0（语义归并既有D-053）；下一轮=p014-s01 中性图双盲读/仲裁/冻结/评分；不宣称达标、不开始#06。

## 99. 第九十四段：p014-s01 双盲读+第三像素仲裁、既定方块政策排除两枚特殊字形、truth 54事件；R179当前源53/54（53个已观测事件全12字段正确，缺M4首列共干符头voice2 A3 half）；独立审计68/68（2026-12-24，D-053仍running未验收）

**计划出处**：精修 #05 D-053 唯一 running；上一段 §98 下一项=按捕获顺序对下一未覆盖 `p014-s01`（prefix `060`）中性图双盲读→必要第三像素仲裁→冻结truth→对R179当前真实响应评分。**完成项**：两名独立盲读+第三独立像素仲裁完成；按既定slice92政策排除两枚实心方块，冻结truth **54事件/4小节[16,16,11,11]**；对未变R179当前最终源真实响应评分为 **53/54全12字段**（53个实际输出事件全部全12字段正确，唯一缺M4首列voice2 A3 half）；独立审计 **68/68**。**未改产品源码/权重/参数/阈值/契约，未重建/重跑App**；新登记独立缺陷0（真实漏共干第二声部归并既有D-053）；D-053仍running未验收。

- **中性图与盲读**：`artifacts/after-slice93/neutral/p014-s01`来自R179真实实捕`060-p014-s01.crop.png`（2364×279，SHA `cb6ae3f7…eea`），5张PNG+metadata哈希绑定。两位独立盲读（只读该neutral目录、未读识别输出/历史/真值）均得 **55暂计事件、4小节[16,17,11,11]、0grace/0rest/0dot/0tuplet**，A/B对全部计分字段一致，**唯一原始差异**是M4第1列两行的`shared_notehead`（A保守false，B true）。A SHA `b142d0f6…3c08`、B SHA `e91e501c…4134`，原文件未改。
- **第三像素仲裁与方块政策**：独立arbiter只读5PNG+metadata，测出两枚与同页普通椭圆不同的 **16×8平边全暗实心方块**：①M1第1列上音是普通C4椭圆叠一枚D4方块帽 `[174,207,189,214]`（128/128全暗；普通C4仍计1个，方块帽不另计；两盲读也只记了1个C4）；②M2第1列是独立D4方块 `[690,207,705,214]`（T128 127/128暗、与符干x≈694和双层梁相接，非椭圆；两盲读暂计为D4，A低中置信/B低置信）。按已冻结的slice92跨系统政策（平边实心方块特殊字形不算可确认有音高符头，不判断具体奏法）**两枚均排除**：只删B的M2暂计D4（原index16），M1普通C4保留，events **55→54**；应用记录[`square-policy-application-p014-s01.json`](artifacts/after-slice93/square-policy-application-p014-s01.json) SHA `7dea2b4a…6e1d`。仲裁SHA `2984fba5…c2a9`（[arbitration-p014-s01.json](artifacts/after-slice93/arbitration-p014-s01.json)）。
- **truth结构**：[`truth-p014-s01-visible-full.json`](truth-p014-s01-visible-full.json) SHA **`55b62ca8cc064de479564f0e2999adb420736e27f061f2236d828e6c029ff645`**，**54事件/[16,16,11,11]**，voice1 **52** + voice2 **2**，唯一可见普通符头 **53**（M4首列一个实心A3被两voice共用→两个事件行）。M1：`[C4,A3]×4+[D4,A3]×2+[C4,A3]×2`全16分；M2：8列各两个独立并排A3椭圆、共干/共双梁、voice1、`shared_notehead=false`，共16事件；M3 voice1为三列`A5+E5`（eighth/16th/16th）+四个16分`C6,D6,D6,C6`，voice2首列A3 half（空心符头，下符干裁底）；M4 voice1为`A3,(A5+E5),(A5+E5),B5`四个16分，再接`A5`16分、`B5`32分、`A5`32分、`G5`八分；M4首列只有 **一个实心A3符头**，右上符干接双梁、左下符干到裁切底边，`shared_notehead=true`；voice2 **A3 half/duration2/onset0/voice2** 由两盲读共同实读+voice2逐小节时钟闭合采纳，arbiter明确其像素不能独立证明half（实心头且下干底端被切）。每小节各现存voice闭合2 quarters；无印刷拍号/调号/升降号/附点/装饰音/休止/连音组；短弧线未按事件或tie/slur裁定。r218仅旁证：折叠唯一共用A3后**53个唯一普通符头音高序列**在两份盲读仲裁/政策下恰匹配第15页0起 **0..52**（全页仅[15:[0]]，不称全局唯一）；含M2暂计方块的55序列在任何页都不匹配。
- **R179真实评分**：[`score-p014-s01-R179.json`](artifacts/after-slice93/score-p014-s01-R179.json) SHA `b1c06c9a…442b`（[评分脚本](score_d053_p014s01_slice93.py)）对未变R179源真实响应`artifacts/after-slice91/app-request-capture-r179/060-p014-s01.response.raw.json`（source `7688f249…a2db93`、weights `0d62838e…22cd`、params `20a813f4…9b55`、cpu）按严格 `(measure,voice,kind)`内印刷顺序对齐：truth54 vs observed **53**、observed小节 **`[16,16,11,10]`**；**missing恰1条**=truth index44：M4第1列/voice2/A3/**half**/duration2/onset0/`shared_notehead=true`；extra0；**all12字段精确53、语义8字段53、音高53**；53条已输出事件对truth去除该missing后逐项全12字段相同；`field_mismatch_counts`每个12字段恰1（只来自该missing），没有其它字段错误。实际真错：**R179漏掉了M4首列共享实心A3符头上的voice2 A3 half持续声部**；不能把53/54写成全字段准确率或D-053通过。真值未按产品输出调整。
- **当前最终包不变、独立审计与覆盖**：本段未改产品；R179 release与R179空模拟器安装实际可执行SHA仍均 **`e8ab0b97…47f3`**，上段真实15页整本READY/SAVED、打开/重开、XCUITest 1 passed证据对应当前同一包，本段未重建/重跑。自写独立审计[`audit_d053_slice93_p014s01.py`](audit_d053_slice93_p014s01.py) **68/68**（[报告](artifacts/after-slice93/audit-p014s01-truth-score.json)）：复算neutral/blind/arbiter/policy/truth字节、两方块原始像素、B减唯一D4后逐字段等于truth、voice时钟、53序列r218匹配/55不匹配、当前源锁与R179实装哈希、R179响应SHA与独立评分53/54/唯一missing；`D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`p014_s01_visible_fields_accepted=false`、`new_independent_defect=null`。覆盖 **28/63系统、1653/3226事件**；联合书写音高+节奏/声部 **18系统1007事件**；余 **35系统1573事件**。整本全字段>99%未达，G-B仅既有模拟器诊断，iPad真机未上。
**第九十四段收尾**：计划出处=`REFINEMENT-PLAN.md` 精修 #05 D-053唯一running；完成项=p014-s01中性图两独立盲读+第三像素仲裁+按既定政策排除两枚方块→truth54事件、R179当前源53/54（53个已观测事件全12字段正确，唯一缺M4首列共干voice2 A3 half）、独立审计68/68、覆盖28/1653；新登记独立缺陷0（归并既有D-053）；下一轮只继续D-053：针对“单一实心共享符头带上下相反符干、voice1为短音而voice2时值由像素/时钟证明”的通用漏项一修一验，修后单测/回归/63重放/最终release与独立审计，不开始#06、不宣称达标。

## 100. 第九十五段：p014-s01 共干符头下符干裁到图底，补回 voice2 A3 half；源码新身份 + R180 最终 release 真实 15 页整本，54/54 全12字段、独立审计 21/21（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；上一段 §99 下一项 = 通用修复 p014-s01 M4 第1列单一实心共享 A3 符头上的 voice2 A3 half 漏项并一修一验。**完成项**：只新增一条窄通用规则（下符干到裁切底、上符干接高置信 raw 梁、完整 2 拍上声部时钟 → 补齐第二声部 half），1 个聚焦单测；Python **140/140**、四模块 JVM **1441/1441**；新源重放 **62/63 同、仅 p014-s01 变**；重建 release **R180** 在全新空模拟器真实走完 15 页整本，15/15 READY/SAVED、打开/重开第1/28页、XCUITest 1 passed；真实响应 p014-s01 **54/54 全12字段**；独立审计 **21/21**。**未改权重/参数/阈值/契约/旧真值**，新登记独立缺陷 0；D-053 仍 running、未验收，未开始 #06，未宣称 G-A/G-B 或 iPad 真机。

### 100.1 通用根因与窄门

- 实际 R179 p014-s01 m4 第1列：归一化 2380×281 的 `note_32nd` raw（conf 0.674，`stem_dir=both`，`voice_slot=1`，框 `[1680.5,225.7,1704.2,242.1]`）被节奏规则校为 voice1 16th；同一实心 A3 符头的右/上符干连通高置信 raw beam `[1701.0,70.7,1948.4,102.7]`，左/下符干 x≈1682–1684 连续到图像最后一行 y=280，被裁切而没有可见尖端。既有 `_unflagged_downward_stem_evidence` 要求顶端下方有 ≥18 行空白，因此不能把它当普通无旗四分。
- 新增 `_cropped_shared_notehead_downward_stem_evidence`：只证明实心暗符头（框内 <128 暗像素 ≥200）、下符干从符头下缘连续窄身（≤6px，允许全宽谱线穿越）到达图像最后一行；单独不裁定时值。新增 `_project_shared_notehead_cropped_down_stem_lower_voice_events` 还要求：全小节仅具体、无点、无 grace、无 tuplet、无既有关系字段的 voice1 音符；唯一 onset0 音为 raw-backed 16th（raw 16/32，`stem_dir=both`，`voice_slot=1`）；该小节完整 voice1 时钟恰收于 2 个四分音符（half 的时值由缺失的下声部与完整时钟互补，不声称裁掉的符干尖端被像素证明）；并同时通过上符干→高置信 raw beam 像素证据。满足才追加一个独立 voice2 half（duration 2、onset 0，同音高/框/置信度），原事件与所有已有字段不改；任何一项缺失均拒绝。新增 warning `shared_notehead_with_upward_beamed_stem_and_bottom_cropped_downward_stem_projected_as_second_voice_half_from_complete_two_quarter_clock`。源码无 `system_id` 特判。
- 新聚焦单测 `test_shared_notehead_cropped_down_stem_adds_lower_half_from_complete_clock` 覆盖正例（9事件，n009 half/2/voice2/onset0、bbox/confidence 沿用）与14反例（raw stem/voice/type/confidence、上声部时钟不闭合、下符干缺失或未到裁切边、下符干宽墨、空心符头、上符干缺失、无高置信梁、已有 voice2、目标 slur、目标非16th）。源码身份 `7688f249…a2db93` → **`71cba5ce33d4b87efbc1b11c714febfa31fd0f4ea978a32ce7f8fdfc50286fe8`**；`lock.json` 与 `LocalRecognitionHost.kt` 同值；权重 `0d62838e…22cd`、params `20a813f4…9b55`、cpu 不变。

### 100.2 回归、63重放与 R180 真实 App 整本

- Python 全量 **140/140 OK**（[日志](artifacts/after-slice94/logs/python-unittest.log)）；四套 JVM `--rerun-tasks` **1441/1441，0失败/0错误/0跳过**（[Gradle](artifacts/after-slice94/logs/gradle-regression.log)、[JUnit](artifacts/after-slice94/junit-summary.json)）；`:tools:recognition-cli:installDist`、`MODE=release ios/build_app.sh` 均 exit0。
- 新源 R179 固定63请求重放：[重放汇总](artifacts/after-slice94/replay-r180/replay-summary.json) **62/63逐字节同、仅 p014-s01 变**：measures 保持4，每小节事件 `[16,16,11,10]→[16,16,11,11]`；前53条逐字段/顺序不变，只为 m4 追加 `n054` voice2 A3 half/duration2/onset0、同 n044 bbox/conf，并追加新 warning；其它小节/顶层/其它62系统不变。
- R180 release 实际可执行 **`fe042fca5c940353489f7dd0d559e2b675b94c3b12844500fcb6ec0845505032`**；全新 `simctl create` 空iPad模拟器 **D053-FinalEntry-R180**（`3C4E406B-FD20-4B02-AC90-166BF85EB13E`）安装同哈希，原15页 PDF夹具 SHA `36f29a89…70b1`；[身份](artifacts/after-slice94/simulator-identities-r180.json)、[worker](artifacts/after-slice94/worker-identity-final.json) 同源 `71cba5ce…86fe8`。真实 UI 走完导入→15页识别→逐页确认保存→打开→杀进程重开：**15/15 READY/SAVED**、打开与重开均 `第 1 / 28 页`、XCUITest **1 passed/0 failed/0 skipped、exit0、680.833秒**（[xcresult摘要](artifacts/after-slice94/xcresult-summary-r180.json)）。计时确认→READY 5.054–8.196秒、中位6.338、均值6.367，全部 ≤10秒，**仅本次模拟器诊断，不是 G-B，未上 iPad 真机**。
- 真实实捕 **63/63 HTTP200**，全部绑定新源，且与固定源重放 **63/63 的 `line_result_json` 逐字节相同**；相对 R179 实捕 **62同、仅 p014-s01 变**（[核对报告](artifacts/after-slice94/capture-vs-replay-r180.json)）。保存的 16 份 MusicXML 相对 R179 **仅第15页与整本变化**：第15页 note_elements 181→182，整本 3231→3232 notes（字节829093→829389，SHA `77387295…f3ea`→`c2e42307…6b0a`），227小节/53休止/35grace/966时间改动/14新页断均不变（[保存汇总](artifacts/after-slice94/saved-musicxml-r180.json)）。

### 100.3 真值未改、R180 54/54 与独立审计 21/21

- `truth-p014-s01-visible-full.json` 未改，SHA `55b62ca8…ff645`，54事件/[16,16,11,11]；对 R180 真实实捕 `060-p014-s01` 评分（[脚本](score_d053_p014s01_slice94.py)、[报告](artifacts/after-slice94/score-p014-s01-R180.json)）：observed **54**、缺0/多0、**全12字段54/54**、语义54/54、音高54/54、`field_mismatch_counts={}`；R180 前53条与 R179 不变，新增 `n054` 与 truth 的 M4首列 voice2 A3 half 全字段一致。p014-s01 的可见书写音高+节奏/声部按真值记为本条通过；D-053 整体仍 running。
- 自写独立审计 [`audit_d053_slice94_shared_crop.py`](audit_d053_slice94_shared_crop.py) **21/21**（[报告](artifacts/after-slice94/audit-r180-shared-crop-voice2-half.json)）：不导入生产者/worker/评分器/App；核对通用源码符号与无 system_id 分支、Python140/JVM1441、install/release exit0、release与模拟器安装实际二进制哈希、全新设备与夹具、63实捕=重放、R179→R180仅追加n054与新warning、truth未改且54/54独立重算、15 READY/SAVED/开重开/XCUITest pass、保存仅第15页和整本且 note +1、覆盖账。标记 `D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`p014_s01_visible_fields_accepted=true`、`new_independent_defect=null`。
- 覆盖仍 **28/63系统、1653/3226事件**；独立书写音高+节奏/声部 **18系统1007事件**；余35系统1573事件（本段是修复已冻结真值的漏项，未新增真值系统）。整本全字段>99%未达，G-A未达；G-B仅模拟器诊断，iPad真机未上。

**第九十五段收尾**：计划出处=`REFINEMENT-PLAN.md` 精修 #05 D-053唯一running；完成项=下符干裁底共干符头voice2 half窄通用修复+1新单测、Python140/140、JVM1441/1441、63重放62同1变、R180 release真实15页整本15/15 READY/SAVED、实捕63/63同重放、p014-s01 **54/54全12字段**、落盘仅第15页与整本、独立审计21/21；新登记独立缺陷0（真实漏项归并既有D-053）；下一轮只继续D-053：按捕获顺序下一未覆盖 `p014-s02`（prefix061）中性图双盲读→必要第三像素仲裁→冻结truth→对未改R180当前真实响应评分；不开始#06、不宣称D-053/G-A/G-B通过。

## 101. 第九十六段：p014-s02 中性图双盲读+第三像素仲裁；4个共干A3下声部按推荐字面读法冻结quarter、保留half替代；truth 50事件；R180当前源37/50全12字段、49音高全对，暴露M3首音降为32分及漏低声部；独立审计45/45（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；上一段 §100 下一项=按捕获顺序对下一未覆盖 `p014-s02`（prefix061）中性图双盲读→必要第三像素仲裁→冻结truth→对未改R180当前真实响应评分。**本段完成项**：从R180真实App裁图生成中性5 PNG；两名全新独立盲读A/B只看中性像素，各得50事件；仲裁发现两读唯一计分分歧是四小节首列共干实心A3下声部时值：A按共享符头取短符形+两声部时值闭合推half/2，B按实心普通椭圆+无符旗下符干读quarter/1且不补造休止符。第三全新像素仲裁测四枚均为普通实心椭圆，下符干无旗无梁且均在图像内y≈280–286结束（底行y310纯白，未被裁切），推荐按像素字面冻结为 **quarter/duration 1/onsets 0/shared_notehead true**（置信0.60），half/2只是闭合推断的替代读法（置信0.32）；truth明确保留该歧义，不声称像素唯一决定出版意图。**未改产品源码/权重/参数/阈值/契约/旧truth**，未重建或重跑App；新登记独立缺陷0（已暴露的D-053字段错漏归并既有D-053）。D-053仍running未验收，未开始#06，未宣称G-A/G-B或iPad真机。

### 101.1 中性输入、两独立盲读和第三像素仲裁

- 输入仅为R180真实App实捕`artifacts/after-slice94/app-request-capture-r180/061-p014-s02.crop.png`（原图2364×311，SHA `9ec7a19b71a967cbd5047b59f23d970f8ed0383f4229293a92ffa438fca888cc`）；[`prepare_d053_slice95_neutral.py`](prepare_d053_slice95_neutral.py)只做RGB、2倍Lanczos及重叠裁片，得[`neutral-metadata.json`](artifacts/after-slice95/neutral/p014-s02/neutral-metadata.json)（SHA `ac9dc81e…a0f7`）与5张PNG（哈希全复验）。
- 读者A/B各新起独立子代理，只读该中性目录，禁止识别器/truth/历史；按左到右、同列从上到下逐音登记，第一遍不核对，疑点另列再复核。A [`blind-a-p014-s02.json`](artifacts/after-slice95/blind/blind-a-p014-s02.json) SHA `8dd161d9…5414`；B [`blind-b-p014-s02.json`](artifacts/after-slice95/blind/blind-b-p014-s02.json) SHA `6b3ab4f1…b2a`。两读独立各得 **50音高事件、无休止/装饰音/附点/连音组/临时变音；4小节[13,12,13,12]；46个不同印刷符头；voice1=46、voice2=4；4个共干A3（每小节首列）各有两条声部行 shared_notehead=true**。
- [`compare_d053_slice95_blind.py`](compare_d053_slice95_blind.py)先归一A/B类型拼写（A:16th/32nd/half；B:sixteenth/thirty_second/quarter），再逐条对齐：**只有4条计分分歧**，即零起index `[1,14,26,39]` 的voice2 A3：A=half/duration2，B=quarter/duration1；其余46个事件全音高/类型/时值/附点/onset/voice/grace/tuplet/shared_notehead一致。另B在M2第2–5列双符头写medium置信、A写high，但两读对E5+C5及节奏值一致，不构成计分分歧。[盲读比较](artifacts/after-slice95/blind-comparison-p014-s02.json) SHA `7215ca99…e427`。
- 全新第三仲裁 [`arbitration-p014-s02.json`](artifacts/after-slice95/arbitration-p014-s02.json) SHA `07d1595e…d0ef`，只读同5 PNG，未读A/B或识别输出。独立测M1/M2/M3/M4首列A3符头中心5×5最大灰度分别13/20/23/14（均实心），本体约24×17 px的普通椭圆；右/上符干连续接入本小节第一组双符梁（voice1=16分）；左/下符干是普通直杆，按阈值L<200/225/235测得末行分别为M1 282/284/286、M2 280/284/284、M3 284/285/286、M4 280/284/286；四列底行y310最小均255、y≥287背景均≥240，**均在图中结束、未触裁切底、无符旗/符梁**（下干抽样最大暗宽3–5 px）。四小节均无低声部休止符、无第二个低声部音符；上声部各自可见时值合计2.0四分拍。另确认M2第2–5列系两个普通实心椭圆E5+C5（M2列2–4为16分，列5为8分，列6 G5+C5为8分）；M1/M3各2个32分，M4末组16分+两个32分+8分；无印刷拍号/调号/临时变音/附点/装饰/连音组/休止。打印的斜体“200”仅记作数字/文字，未用作拍号或连音。
- **冻结取舍**：第三仲裁的推荐truth为字面像素读法 **quarter/duration 1/onset 0**（0.60），替代half/duration2（0.32）来自共享符头取短符形+上声部2拍闭合的推断，不能由像素直接证明；A/B两读及0.60/0.32两个选项与理由均保留在truth。采用的不是“为了产品输出”的读数，而是先冻结独立推荐后才评分；truth明确 `all_voices_each_close_at_quarters=null`、upper每小节2、lower可见合计每小节1，**没有把低声部改成half凑闭合、没有补印刷休止符或拍号**。

### 101.2 truth冻结50事件与R180当前真实响应评分

- [`freeze_d053_slice95_p014s02_truth.py`](freeze_d053_slice95_p014s02_truth.py) → [`truth-p014-s02-visible-full.json`](truth-p014-s02-visible-full.json) SHA **`56aef592a64897af4c5a3f36e7573e6a59bdddd62044c830e089f0c238cf283d`**：**50事件/4小节[13,12,13,12]**，voice1 46 + voice2 4，46个实际印刷符头，类型计数 **16th 35 / 32nd 6 / eighth 5 / quarter 4 / half 0**，0休止/0grace/0tuplet/0dot/0alter；四小节voice1逐条从onset0闭合到2，voice2各只有首拍A3 quarter（可见总量1）；4条shared事件记录同一实心普通椭圆、上下符干及未决替代。A/B/仲裁/元数据哈希均绑定且原文件未改。
- 对未变R180当前最终源真实App响应`artifacts/after-slice94/app-request-capture-r180/061-p014-s02.response.raw.json`（源`71cba5ce…86fe8`、权重`0d62838e…22cd`、params`20a813f4…9b55`、cpu；response SHA `0370a2cb…06ae`）按[`score_d053_p014s02_slice95.py`](score_d053_p014s02_slice95.py)严格按`(measure,voice,kind)`内印刷顺序对齐（[报告](artifacts/after-slice95/score-p014-s02-R180.json) SHA `5b78f4e1…2a5a`）：
  - truth **50** vs R180 observed **49**；observed小节 **`[13,12,12,12]`**，truth `[13,12,13,12]`；**缺1、多0**。
  - **全12字段精确37/50**；语义8字段37；音高step/alter/octave **49/49已输出事件全对**。37条配对事件逐字段全对（含M1/M2/M4实际已输出的voice2 A3 quarter）；12条已输出事件有错，另有1条漏项，故不能写49/50或“接近全对”。
  - **唯一漏项**：truth index26 = **M3第1列voice2 A3 quarter/duration1/onset0/shared_notehead=true**，R180 M3只有12条voice1事件、无该低声部事件。M1/M2/M4实际输出与truth均已有相同quarter且12字段一致，并带 `shared_notehead_unflagged_downward_stem_projected_as_second_voice_quarter`；M3缺该warning和该事件。
  - **M3首音真实错读**：R180 `n024` = A3/**32nd/duration1/8**/onset0（truth A3/**16th/duration1/4**/onset0），只错type/duration；其后续M3 voice1 `n025..n035` 共11条音高、类型、时值均对，但onset全部比truth**早1/8**（例n025 1/8 vs truth1/4；末n035 13/8 vs truth7/4）。所以M3 observed voice1可见时值仅15/8而truth为2，且voice2还缺quarter。全部observed坏项ID=`n024..n035`，其余37条全12字段精确。R180为上一轮已建当前最终包，本段未改一行产品源码/权重/阈值/契约，也未重建重跑；下一轮须修复这两项真实错漏，不按输出改truth。

### 101.3 独立审计45/45、当前包身份与覆盖账

- 自写独立审计[`audit_d053_slice95_p014s02.py`](audit_d053_slice95_p014s02.py) **45/45通过**（[报告](artifacts/after-slice95/audit-p014-s02-truth-score.json)，SHA `37121ffb…1fb`）：不导入生产者/worker/评分器/App；复验R180裁图/中性5 PNG/元数据/盲读A/B/仲裁/truth哈希，独立NumPy+Pillow复测四个A3实心符头与上下符干、无旗且末端均早于y287、底行纯白；复算A/B仅4条half2/quarter1分歧、truth50/[13,12,13,12]/46+4/类型计数及upper闭合2/lower1；复验R180当前源码锁与release二进制未变；独立重算评分37全12、49音高、37语义、仅truth26缺失、无多出、n024错32nd且n025..n035 onset均早1/8；从全部实际truth文件动态计覆盖。审计标记 `D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`p014_s02_visible_fields_accepted=false`、`GA_strictly_over_99_claimed=false`、`GB_final_same_package_claimed=false`、`iPad_real_device_claimed=false`、`new_independent_defect=null`。[验证汇总](artifacts/after-slice95/validation-summary.json) SHA `68b0f870…2829`。
- 当前最终包仍 **R180**：release可执行 SHA `fe042fca…5032`、源`71cba5ce…86fe8`，与上一段真实15页整本15/15 READY/SAVED、打开/重开第1/28页、XCUITest 1 passed证据对应；本段无产品改动故不重建/重跑App，不把上段模拟器诊断当G-B或iPad真机。覆盖新增一个冻结truth系统：**29/63系统、1703/3226事件**；独立可见书写音高+节奏/声部 **19系统1057事件**；余 **34系统1523事件**。整本全字段>99%未达，G-A未达；G-B仅既有模拟器诊断、未上iPad真机。

**第九十六段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 D-053唯一running；完成项=p014-s02中性5PNG、两名独立盲读各50事件、第三独立像素仲裁（4共干A3按推荐字面读法quarter/1，half/2替代保留）、truth冻结50事件、R180真实响应37/50全12字段且49音高全对（M3漏voice2 quarter，n024错32nd/1/8并致后续11个onset早1/8）、独立审计45/45、覆盖29系统1703事件；新登记独立缺陷0（归并既有D-053）；下一轮只继续D-053：从R180真实raw/像素与冻结truth定位并仅修M3共干A3的初音时值及第二声部quarter通用漏项，若确为两类独立根因仍按一次一修一验，修后聚焦单测/全量回归/63重放/重建release/真实15页整本/独立审计；不开始#06、不宣称D-053/G-A/G-B或iPad通过。

## 102. 第九十七段：p014-s02 厚共干双梁证据通用修复；R181 最终 release 真实15页整本，p014-s02 50/50 全12字段、独立审计25/25（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；上一段 §101 下一项=只修 p014-s02 M3 首音 `32nd/1/8` 与漏 voice2 quarter，一次一修一验。**完成项**：新增窄通用规则并补 1 个聚焦单测；Python **141/141**、四套 JVM **1441/1441**；固定 63 重放 **61 同 2 变**（目标 p014-s02 与同规则外溢 p002-s01）；重建 release **R181** 在全新空模拟器真实走完 15 页整本；p014-s02 真值未改而评分 **37/50→50/50 全12字段**；独立审计 **25/25**。新登记独立缺陷 0；未改权重、参数、阈值、契约或旧真值；D-053 仍 running，未开始 #06，未宣称 G-A/G-B 或 iPad 真机。

### 102.1 根因与窄通用修复（不是按系统名特判）

- 真实 R180 捕获 p014-s02 M3 首音 `n024` 为 raw `note_32nd`（conf .695、`stem_dir=both`、raw voice1），但像素上它与上符干/两条印梁相接，实际是 **16th/1/4**。旧 `_beam_layer_note_types` 的 both 分支在 raw 右缘固定宽 5 列采样；这根向上共干抗锯齿后约 **4px 宽**，带内每行都暗，两印梁之间原本可见的亮间隙被粗干吞掉，于是保留 raw 32nd。该错值令上声部 M3 只收到 **15/8**；既有 `_project_shared_notehead_lower_voice_events` 又要求完整上声部时钟恰为 2，所以同时拒绝补 M3 的低声部，而 M1/M2/M4 的低 voice2 A3 quarter 在 R180 已正确输出。
- [`semantic_producer.py`](../../../../tools/local-pitch-detector/semantic_producer.py) 新增 `_shared_both_stem_two_bar_upward_evidence`，在 `_beam_layer_note_types` 仅对「raw 32nd、`stem_dir=both`、高置信、无点/grace」分支使用：先要求该符头与 raw 梁连通的上符干和既有无旗下符干证明同时成立；只在**同一高置信 raw 梁的纵向跨度内**，避开粗干，检查 `stem_x-2/+2/-3/+3` 的**无符干邻列**，必须有且恰有 **两条**厚 `≥5px`、分离 `≥2px` 的实墨横梁，首梁起点与向上符干起点相差 `≤3px`。满足才把 raw 32nd 纠正为 16th；不改 raw 行、模型权重、全局阈值、拍号或契约。随后既有共干下声部窄门在真实像素与上声部时钟闭合均满足时追加独立 voice2 quarter（沿用同符头 bbox/confidence），不凭拍号补造休止、不把低声部强行改 half。
- 新增聚焦单测 `test_shared_both_stem_two_bar_proof_reads_beside_thick_stem`：正例验证粗干旁邻列确证两梁；无上行梁、非 raw32nd、无下符干、梁层数冲突、无完整闭合等反例保持原值。旧 140 条不变，Python 增至 **141/141 OK**（[日志](artifacts/after-slice96/logs/python-unittest.log)、exit0）；四套 JVM `--rerun-tasks` **1441/1441，0失败/0错误/0跳过**（[日志](artifacts/after-slice96/logs/gradle-regression.log)、[JUnit](artifacts/after-slice96/junit-summary.json)）；`:tools:recognition-cli:installDist` 与 `MODE=release ios/build_app.sh` 均 exit0。源码 `71cba5ce…86fe8`→**`315dee7c70a0213acdb9586e1fc7446605ca2d400460b4836b6a99648405fc1d`**，`lock.json`/`LocalRecognitionHost.kt` 同值；权重 `0d62838e…22cd`、params `20a813f4…9b55`、device cpu 未变。无 debug 日志、无 `system_id` 分支。

### 102.2 固定 63 重放：61 同 2 变；目标与未核外溢分开记账

- [R181 固定 worker 重放](artifacts/after-slice96/replay-r181/replay-summary.json)：以未改 R180 真实 63 请求为输入；**61/63 逐字节相同，仅 p002-s01、p014-s02 变**，两者全部同源 `315dee7c…`。非目标 p002-s01（page3，prefix009）是同一粗共干两梁规则的**规则外溢**：M2 `n011` 32nd/1/8→16th/1/4、其后 11 个 onset 各 +1/8，并追加 voice2 A3 quarter；其事件数 `[11,12,12,13]→[11,13,12,13]`、M3/M4 低位 id 顺延；**没有独立真值，只登记外溢，不算已核/通过，也不计入覆盖率**。
- p014-s02：[R181评分](artifacts/after-slice96/score-p014-s02-R181.json) 对 **未改** 的 `truth-p014-s02-visible-full.json`（SHA `56aef592…83d`）为 **50 truth / 50 observed、缺0/多0、全12字段50/50、语义8字段50/50、书写音高50/50、`field_mismatch_counts={}`**，每小节 `[13,12,13,12]`。相对 R180：M1/M2逐项不变；M3 `n024` type/duration 修为 `16th/1/4`，`n025..n035` 原各早 1/8 的 onset 全部恢复正确；M3 新增 `n049` voice2 A3 quarter/duration1/onset0，同 n024 bbox/conf；原 M4 `n049` 因全局编号顺延为 `n050`，字段不变。M3 新加 `short_note_duration_reconciled_from_two_pixel_beam_layers_not_raw_32nd` 与 `shared_notehead_unflagged_downward_stem_projected_as_second_voice_quarter`，并在完整上声部时钟闭合后移除旧 `inherited_meter_conflicts_with_complete_detected_measure_duration` 及对应 uncertainty（顶层 uncertainties 3→2）；四小节 voice1 时钟各 2 quarters、可见低声部各 1 quarter（不宣称低声部闭合2且不补休止）。p014-s02 的可见书写音高+节奏/声部按冻结真值记为本条通过；D-053 整体仍未通过。

### 102.3 R181 最终 release、真实 15 页整本、落盘、诊断计时与审计

- 可执行 **`3cf5496bdd75c61547cb9a65990a806e1f0abb5d55f180e2593e745b4388384e`**（R180 `fe042fca…5032`）；全新 `simctl create` 空 iPad 模拟器 **D053-FinalEntry-R181**（UDID `185F299D-9011-4AF0-B94F-DFDF856AB0CE`）安装的实际二进制同哈希；原 15 页 PDF 夹具 SHA `36f29a89…70b1`，宿主/worker/锁同源 `315dee7c…`（[身份](artifacts/after-slice96/simulator-identities-r181.json)、[宿主](artifacts/after-slice96/logs/host-identity-r181.json)、[worker](artifacts/after-slice96/worker-identity-final.json)）。真实 UI 导入→15页识别→逐页确认保存→打开→杀进程重开：**15/15 READY/SAVED**，issues `[0,1,1,0,0,1,0,0,12,7,0,0,0,0,1]`，打开与重开均 `第 1 / 28 页`；XCUITest **1 passed/0 failed/0 skipped、exit0**（[结果](artifacts/after-slice96/xcresult-summary-r181.json)、[UI日志](artifacts/after-slice96/logs/xcodebuild-r181-whole-book.log)）。真实实捕 **63/63 HTTP200**、全部绑定新源且与固定重放 **63/63 逐字节相同**；相对 R180 也确为 61 同、仅 p002-s01/p014-s02 变。
- [计时诊断](artifacts/after-slice96/r181-app-timings.json)（**仅同次模拟器观察，不是 G-B、不是速度验收**）：confirm→READY 最短 **5.375s**、最长 **13.179s**、中位 **6.766s**、均值 **7.262s**；**第1页10.321s、第13页13.179s超过10s**，其余13页≤10s。本轮如实保留这两页超时，不删页、不改计时口径，也不宣称速度达标；最终须在真实 iPad 上对最终包逐页复测。
- [R181落盘](artifacts/after-slice96/generated-r181) vs R180：**只第3页文件 `rqp-…-2.musicxml`、第15页文件 `rqp-…-14.musicxml` 与整本变，其余13页逐字节相同**。第3页 note_elements 261→262（+1，对应未核外溢 p002-s01），第15页182→183（+1，对应 p014-s02 补回 voice2 quarter）；整本 SHA `c2e42307…6b0a`→**`07ce09637f733eee535987daf32c628a156f40e732115d3a3dbb296b776dcd0d`**，bytes 829389→829987，note_elements **3232→3234**，仍 1440 TPQ / **227小节 / 53休止 / 35 grace / 966 time-modifications / 14新页断**。增两音恰与两条变化系统一一对应；未把 p002-s01 说成已验证。
- **独立审计** [`audit_d053_slice96_thick_shared_stem.py`](audit_d053_slice96_thick_shared_stem.py) **25/25**（[报告](artifacts/after-slice96/audit-r181-thick-shared-stem.json)、[验证汇总](artifacts/after-slice96/validation-summary.json)）：不导入生产者/worker/评分器/App；复算源码/测试/模型身份、聚焦测试与141/1441、install/release exit0、63重放及p002未核外溢、R180→R181精确差异、冻结truth与50/50独立重排、R181二进制/新空设备/夹具、真实实捕63/63=重放、15 READY/SAVED/打开重开/XCUITest pass、诊断计时含第1/13页超10s如实记录、保存仅第3/15页与整本及差量、truth动态覆盖。标记 `D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`p014_s02_visible_fields_accepted=true`、`p002_s01_spillover_truth_verified=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。
- 覆盖仍 **29/63系统、1703/3226事件**（本段修已冻真值，不新增覆盖）；独立书写音高+节奏/声部 **19系统1057事件**；余 **34系统1523事件**。整本全字段>99%未达；G-B未达且仅模拟器诊断，iPad真机未上；D-053唯一running，关闭23/公开队列50/归档33。

**下一轮计划项（只继续 D-053）**：按捕获顺序对下一未覆盖 `p014-s03`（prefix062）做中性图双盲读→必要第三像素仲裁→冻结 truth→对 R181 当前完整实捕评分；若发现真实错漏仍按通用根因一次一修一验；不开始 #06、不宣称 D-053/G-A/G-B 或 iPad 通过。

**第九十七段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 D-053 唯一 running；完成项=粗共干邻列双梁证据窄通用修复+1聚焦测试、Python141/141、JVM1441/1441、63重放61同2变（p014-s02目标+p002-s01未核外溢）、R181 release真实15页整本与落盘、p014-s02 **50/50全12字段**、独立审计25/25；新登记独立缺陷0；下一轮=p014-s03中性图真值；不宣称达标、不开始#06。


## 103. 第九十八段：p014-s03 双盲读冻结50事件；R181 真实 App 49/50（唯一缺 M2 首列共干 A3 低声部 quarter）；向下符干“无旗”判定忽略已分离 dynam_* 下方字样（含 2px 抗锯齿边）；R182 最终 release 真实 15 页整本，p014-s03 50/50 全 12 字段、独立审计 24/24（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；上一段 §102 下一项=按捕获顺序对下一未覆盖 `p014-s03`（prefix062）做中性图双盲读→必要第三像素仲裁→冻结 truth→对 R181 当前完整实捕评分。**本段完成项**：从 R181 真实 App 实捕裁图生成中性 5 PNG；两名全新独立盲读 A/B 只看中性像素各得 50 事件且全部计分字段零分歧（无需第三仲裁）；truth 冻结 50 事件；对未改 R181 当前真实响应评分 49/50（49 个已输出事件全 12 字段正确，唯一缺 M2 首列共干 A3 的低声部 quarter）；按通用根因为向下符干无旗证明增加“忽略与干列分离且起于干尖下方的 dynam_* 字样框（含 2px 抗锯齿边）”窄修并新增 1 个聚焦单测；Python **142/142**、四套 JVM **1441/1441**；固定 63 重放相对 R181 仅 p014-s03 变化；重建 release R182 并在全新空模拟器真实走完 15 页整本；p014-s03 真值未改而评分 **50/50 全 12 字段**；独立审计 **24/24**。未改权重、参数、阈值、契约或 truth；新登记独立缺陷 0；D-053 仍 running 未验收，未开始 #06，未宣称 G-A/G-B 或 iPad 真机。

### 103.1 中性输入、两独立盲读和冻结 truth

- 输入仅为 R181 真实 App 实捕 `artifacts/after-slice96/app-request-capture-r181/062-p014-s03.crop.png`（原图 2364×315，SHA `f5ed9e2d…6cd5`）；[`prepare_d053_slice97_neutral.py`](prepare_d053_slice97_neutral.py) 只做 RGB、2 倍 Lanczos 及重叠裁片，得 [`neutral-metadata.json`](artifacts/after-slice97/neutral/p014-s03/neutral-metadata.json)（SHA `603cd864…2fda7`）与 5 张 PNG（哈希与 metadata 全复验，metadata 绑定全部 PNG 哈希）。
- 读者 A/B 各新起独立子代理，只读该中性目录，禁止识别器/truth/历史；按左到右、同列从上到下逐音登记，第一遍不核对，疑点另列再复核。A [`blind-a-p014-s03.json`](artifacts/after-slice97/blind/blind-a-p014-s03.json) SHA `7398efb0…8bd3`；B [`blind-b-p014-s03.json`](artifacts/after-slice97/blind/blind-b-p014-s03.json) SHA `421a42bc…3114`。两读独立各得 **50 音高事件、无休止/装饰音/附点/连音组/临时变音；4 小节 [13,12,13,12]；46 个不同印刷符头；voice1=46、voice2=4；时值 16th 35 / 32nd 6 / eighth 5 / quarter 4**；每小节首列一个带上下符干的实心 A3 共享符头（voice1 16th + voice2 quarter），按约定各登记两条事件（shared_notehead=true）。
- [`compare_d053_slice97_blind.py`](compare_d053_slice97_blind.py) 归一类型拼写后逐条对齐：**全部计分字段零差异、`events_with_scored_differences=0`、`all_scored_fields_equal=true`**，无需第三仲裁。[盲读比较](artifacts/after-slice97/blind-comparison-p014-s03.json) SHA `6b06281a…6c1b`。两读对于无拍号/调号、可见上声部每小节 2 拍而低声部只印 1 个 quarter、不补休止的结论一致；数字“204”、底部 `mf`/`f` 字样与弧线/斜线均未计事件。
- [`freeze_d053_slice97_p014s03_truth.py`](freeze_d053_slice97_p014s03_truth.py) → [`truth-p014-s03-visible-full.json`](truth-p014-s03-visible-full.json) SHA **`16d6de219723f252ed898fcf48383679057154a43113373fe6cdd720229c1429`**：**50 事件/4 小节 [13,12,13,12]**，voice1 46 + voice2 4，类型计数同上，0 休止/0 grace/0 dot/0 tuplet/0 alter；四小节 voice1 各闭合到 2 quarters、voice2 可见合计各 1 quarter，明确 `all_voices_each_close_at_quarters=null`（不宣称低声部闭合、不补休止）；truth 记录 `adjudication_kind` 为两独立 AI 盲读零分歧、无人工签名，并原样保留 A/B 原文件哈希与盲读比较文件哈希。冻结后未因评分改 truth。

### 103.2 R181 当前真实响应 49/50 与 raw 像素根因

- 对未改 R181 最终源真实 App 响应 `artifacts/after-slice96/app-request-capture-r181/062-p014-s03.response.raw.json`（源 `315dee7c…`、权重 `0d62838e…22cd`、params `20a813f4…9b55`、cpu；response SHA `bab9da50…6a6d`）按 [`score_d053_p014s03_slice97.py`](score_d053_p014s03_slice97.py) 严格按 `(measure,voice,kind)` 内印刷顺序对齐（[报告](artifacts/after-slice97/score-p014-s03-R181.json) SHA `bc2d82be…d06d`）：truth **50** vs R181 observed **49**，observed 小节 **`[13,11,13,12]`**（truth `[13,12,13,12]`），**缺 1、多 0**；**全 12 字段精确 49/50**，语义 8 字段 49，音高 step/alter/octave **49/49**（49 个已输出事件音高全对）。唯一漏项 = truth index14 **M2 第 1 列 voice2 A3 quarter/duration1/onset0/shared_notehead=true**；`field_mismatch_counts` 是 12 个字段各 1，全部来自这一条缺失。M1/M3/M4 的共用符头下声部 quarter 已在 R181 正确输出；M2 只有 11 条 voice1 事件、无该低声部事件。
- [`inspect_d053_slice97_raw.py`](inspect_d053_slice97_raw.py) 保留 worker 临时证据并转储 raw-adaptive（72 行，SHA `70742fbd…c2ec`）与 pre-enrich 结果，[meta](artifacts/after-slice97/raw-probe/meta.json) 记录原始保留路径/哈希。M2 首音 `n013` 对应 raw `note_32nd`（conf **0.627**、`stem_dir=both`、`voice_slot=1`）；M1/M3/M4 同列首音 raw 分别是 note_16th .908、note_32nd .715、note_32nd .585，均已被既有双梁证据规则纠正为 voice1 16th/1/4（四小节 warning 均有 `short_note_duration_reconciled_from_two_pixel_beam_layers_not_raw_32nd`）。唯一差别：M2 的向下符干末端在归一图 y≈287，而干尖下方 18 行可见窗口（y 289..306，x 干列 ±12）内，正印有被独立检测为 `dynam_f` 的 `f` 字样（检测框 x 755.2..771.8、y 302.4..319.1，实际有墨像素顶行 y=302）；M2 的下符干证据 `_unflagged_downward_stem_evidence` 把该字样墨点当成符尾/侧向分支（该字样框位于 x_down+2 之外、y 在干尖下方，但见下修复）→ 返回 None → `_project_shared_notehead_lower_voice_events` 整体门拒绝补 M2 voice2。M1/M3/M4 的干尖下方无此类 ink，故正常。
- 同次 raw-probe 在归一图（2380×317）上对四个候选均补测到普通下符干：M1 stem_x=174/47px；M2 stem_x=752/45px，`ignored_detached_dynamic_dark_pixels=16`；M3 1141/47；M4 1837/44；M2 与其它三者的区别正是干尖下方窗口中的 `dynam_f` 字样墨点。该 16 个墨点位于单独 `dynam_*` raw 框内且与该框外缘相邻，属于排字字样而非音符符尾。

### 103.3 窄通用根因修复与聚焦单测

- [`semantic_producer.py`](../../../../tools/local-pitch-detector/semantic_producer.py) 的 `_unflagged_downward_stem_evidence` 增加可选关键字参数 `detached_dynamic_boxes`（默认 None，调用者可传），并新增 `_detached_dynamic_glyph_boxes(raw_rows)`：仅收集 `cls` 以 `"dynam"` 开头的独立文字 raw 框的 `xyxy`（代码无 `system_id` 分支或硬编码小节）。在干尖下方 18 行窗口统计任何 `<210` 墨点前，仅当检测框满足 **(a) `by0 >= run_end + 2`**（字样起于干尖下方至少 2 行、不触干）且 **(b) `bx0 >= x_down + 2 or bx1 <= x_down - 2`**（水平离干列至少 2 列）才纳入忽略；忽略范围含框外 2px 抗锯齿边（`bx0-2 <= x < bx1+2`、`by0-2 <= y < by1+2`）。框类不是 dynam、框起于干尖上/同高度、框触及干列、框外任何墨点或其它任何宽/旗状墨迹仍会使证据返回 None — 不放松无旗/窄干本体的既有宽度与长度门。既有函数 `_project_shared_notehead_lower_voice_events` 改为传 `detached_dynamic_boxes=_detached_dynamic_glyph_boxes(raw_rows)`；其所有原门（全为具体无点 voice1 音符、单一 onset-zero 为 raw-backed 16th/eighth 且 `stem_dir=both`/`voice_slot=1`、上声部时钟恰闭合 2、下干像素证据）原样保留。该修复只改“干尖下方窗口是否把排字字样当符尾”的像素证据；未改 raw 检测、模型权重、params、全局阈值、拍号或契约；其它两处 `_unflagged_downward_stem_evidence` 调用点（双梁向上证据、共干三连音）保持上一段原参数不改。
- 新增聚焦单测 `test_shared_notehead_plain_down_stem_ignores_detached_dynamic_glyph_below_tip`：正例（干尖下方远处的 `dynam_f` 字样被忽略 → 仍补 voice2 quarter）及 6 个反例（无 dynam 框、框触及干列、框起于干尖/之上、框类不是 dynam、框类 beam、框外 stray ink）全部按预期。Python **142/142 OK**（[日志](artifacts/after-slice97/logs/python-unittest.log)、exit0）；四套 JVM `--rerun-tasks` **1441/1441，0 失败/0 错误/0 跳过**（[日志](artifacts/after-slice97/logs/gradle-regression.log)、[JUnit](artifacts/after-slice97/junit-summary.json)）；`MODE=release bash ios/build_app.sh` exit0（[日志](artifacts/after-slice97/logs/build_app_release.log)）。源码 `315dee7c…86fe8`→**`b0c25f740519366ef6ba0c704c4489a9fc4c52cc20028d83ff2bcd51b5abbdb9`**；`semantic_producer.py` SHA `a0fc6e10…649a`，`test_semantic_producer.py` SHA `673a7273…d65`；`lock.json` 与 `LocalRecognitionHost.kt` 同源新值；权重 `0d62838e…22cd`、params `20a813f4…9b55`、device cpu 未变。

### 103.4 R182 固定 63 重放、p014-s03 50/50 与精确差异

- [R182 固定 worker 重放](artifacts/after-slice97/replay-r182/replay-summary.json)（SHA `092c034c…7b9a`）以未改 R181 真实 63 请求为输入，全部行 source `b0c25f74…`；相对 R180 基线 **60 同、3 变**（`p002-s01` 是 R181 已登记的未核外溢、`p014-s02` 为 R181 已验收、`p014-s03` 为本段目标），相对 R181 重放**仅 `062-p014-s03` 这一份 line_result 不同**（其余 62 份逐字节相同，逐个复算 `line_result_sha256` 一致）。
- 对未改 truth 的 [R182 评分](artifacts/after-slice97/score-p014-s03-R182.json)（SHA `b6a47255…83ec`）：**50 truth / 50 observed、缺 0 / 多 0、全 12 字段 50/50、语义 8 字段 50/50、书写音高 50/50、`field_mismatch_counts={}`**，observed 小节 `[13,12,13,12]`。独立重排 `(measure,voice,kind)` 内全部 50 行 12 字段与 truth 完全一致（审计复算）。
- R181→R182 精确差异（独立复制构造比对，全部事件逐字段相同才通过）：M1 不变；M2 前 11 条 voice1 事件逐字段不变，末尾新增 **`n048` = voice2 A3 quarter/duration1/onset0**，bbox/confidence 与 `n013` 相同（conf 0.627），`tie/slur/tuplet=null`，M2 warning 末尾追加 `shared_notehead_unflagged_downward_stem_projected_as_second_voice_quarter`；M3/M4 的既存共享低声部事件 id 因全局编号顺延各 +1（`n048→n049`、`n049→n050`），其余字段不变；顶层 uncertainties 不变（仍 2 条）。修复后四小节 voice1 各闭合 2，voice2 可见合计各 1（不宣称低声部闭合到 2、不补休止）。

### 103.5 R182 最终 release、真实 15 页整本、落盘、计时与独立审计

- release 实际可执行 **`5907acf66deebffe905c9f43be3935365882ea9c2e626ea3302cf2ed7176887d`**（R181 `3cf5496b…384e`）；全新 `simctl create` 空 iPad 模拟器 **D053-FinalEntry-R182**（UDID `BB9C3388-2B9E-4A39-83DE-7D788BAE7E09`）安装同哈希，原 15 页 PDF 夹具 SHA `36f29a89…70b1`；宿主/捕获代理 18958/18956，宿主身份 `logs/host-identity-r182.json` 与 `lock.json` 同源 `b0c25f74…`、权重/params 未变；[身份](artifacts/after-slice97/simulator-identities-r182.json)、[宿主身份](artifacts/after-slice97/logs/host-identity-r182.json)。真实 UI 导入原 15 页 PDF→逐页识别→校对→确认→保存→打开→杀进程重开：**15/15 READY/SAVED**，打开与重开均 `第 1 / 28 页`，issues `[0,1,1,0,0,1,0,0,12,7,0,0,0,0,1]`；XCUITest **1 passed / 0 failed / 0 skipped、exit0**（[结果](artifacts/after-slice97/xcresult-summary-r182.json)、[UI 日志](artifacts/after-slice97/logs/xcodebuild-r182-whole-book.log)）。
- 真实 App 实捕 **63/63 HTTP200**、全部绑定新源 `b0c25f74…`，**63/63 line_result 与 R182 固定重放逐字节相同**；相对 R181 真实实捕 **62 同、仅 `p014-s03` 变化**；相对 R180 真实实捕仍为 60 同、3 变（p002-s01 未核外溢、p014-s02 已验收）。[捕获目录](artifacts/after-slice97/app-request-capture-r182/)、[代理日志](artifacts/after-slice97/logs/proxy-r182-requests.jsonl)。
- [R182 落盘](artifacts/after-slice97/saved-musicxml-r182.json) vs R181：**只第 15 页文件 `rqp-36f29a89b7d1cbfb-14.musicxml` 与整本变，其余 14 页逐字节相同**。第 15 页 note_elements **183→184（+1）**，对应 p014-s03 新补的 voice2 quarter；整本 note_elements **3234→3235**，SHA **`6d00fc22798e534c4056b86113497e6746f9e86e1eb7e67a0d221a6000c0d6f3`**、bytes 830286，227 小节 / 53 rest / 35 grace / 966 time-mod / 14 新页断 / 1440 TPQ 全部不变；归档 [generated-r182](artifacts/after-slice97/generated-r182/)。
- [R182 计时诊断](artifacts/after-slice97/r182-app-timings.json)（**仅本次模拟器观察，不是 G-B、不是速度验收**）：confirm→READY 最短 **5.688s**、最长 **9.215s**、中位 **6.468s**、均值 **6.638s**，本次模拟器 15 页无一页 >10s（逐页值在 JSON）。**不据此宣称速度达标**；仍须在真实 iPad 上用最终包逐页实测复判，且本次诊断口径与上一段一致、未改计时起点。
- **独立审计** [`audit_d053_slice98_p014s03_dynamic_fringe.py`](audit_d053_slice98_p014s03_dynamic_fringe.py) **24/24**（[报告](artifacts/after-slice97/audit-r182-p014s03-dynamic-fringe.json) SHA `900c575b…5645`、[验证汇总](artifacts/after-slice97/validation-summary.json)）：不导入生产者/worker/评分器/App；复算源码/测试身份与通用规则、两份盲读/A-B比较/truth 哈希与计数、R181 49/50 唯一缺失、R182 50/50 独立重排、R181→R182 精确差异、63 重放相对两代基线、发布二进制/全新设备/夹具、63 实捕=重放、15 READY/SAVED/打开重开/XCUITest pass、计时诊断（含重算与不宣称速度）、保存仅第 15 页与整本及差量、truth 动态覆盖。标记 `D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`p014_s03_visible_fields_accepted=true`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。
- 覆盖新增一个冻结 truth 系统：**30/63 系统、1753/3226 事件**；独立可见书写音高+节奏/声部 **20 系统 1107 事件**；余 **33 系统 1473 事件**。整本全字段 >99% 未达，G-A 未达；G-B 仍仅模拟器诊断、未上 iPad 真机；D-053 唯一 running，公开队列 50 不动，不开始 #06。

**下一轮计划项（只继续 D-053）**：按捕获顺序对下一未覆盖 `p014-s04`（prefix063）做中性图双盲读→必要第三像素仲裁→冻结 truth→对 R182 当前完整实捕评分；若发现真实错漏仍按通用根因一次一修一验；不开始 #06、不宣称 D-053/G-A/G-B 或 iPad 通过。

**第九十八段收尾**：计划出处=`docs/recognition-v2.1/REFINEMENT-PLAN.md` 精修 #05 D-053 唯一 running；完成项=p014-s03 中性5PNG双盲读零分歧+truth 50事件、R181当前真实49/50定位、通用排除已分离dynam_*字样框(2px抗锯齿边)窄修+1聚焦单测、Python142/142/JVM1441/1441、R182固定63重放(仅目标相对R181变)、release真实15页整本与落盘、p014-s03 **50/50全12字段**、独立审计**24/24**；新登记独立缺陷0；下一轮=p014-s04 中性图真值→R182实捕评分；不宣称达标、不开始#06。

## 104. 第九十九段：p014-s04 双盲加像素政策仲裁、truth 31 事件；R182 实际 15/31 全12字段；低置信 raw eighth 共干双梁窄通用修复；R183 最终 release 真实 15 页整本，p014-s04 31/31 全12字段、独立审计 32/32（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；上一段 §103 下一项=按捕获顺序对下一未覆盖 `p014-s04`（prefix063）中性图双盲读→必要第三像素仲裁→冻结 truth→对 R182 当前完整实捕评分；若发现真实错漏按通用根因一次一修一验。**本段完成项**：两名独立盲读各 33 条（31 条普通音符 + 2 个方块暂读 medium half rest），31 音全部计分字段逐项一致；脚本化第三像素测量按已冻结跨系统政策排除两个平边实心方块，truth 冻结 31 音/3 小节 `[16,10,5]`、voice1 30 + voice2 1、类型 16th 15 / quarter 11 / half 5、可见休止 0；R182 实际实捕对 truth **15/31 全12字段**（30 个已输出音高全对，唯一缺 M1 首列 voice2 A3 quarter；M1 n001 误读 eighth/1/2，n002..n015 onset 各晚 1/4）。对低置信 raw eighth 的共干双梁证据做窄通用修复并新增 1 个聚焦单测；Python **143/143**、四套 JVM **1441/1441**、installDist 与 release 构建 exit0；固定 63 重放 **62 同 R182、仅 p014-s04 变**；重建 R183 release 在全新空模拟器真实走完 15 页整本；p014-s04 真值未改而 replay 与真实实捕均 **31/31 全12字段**；独立审计 **32/32**。未改权重/参数/阈值/契约/旧 truth；新登记独立缺陷 0；D-053仍 running未验收，未开始#06，未宣称G-A/G-B或iPad真机。

### 104.1 中性输入、两名盲读和脚本化像素政策仲裁

- 输入来自 R182 真实实捕 `artifacts/after-slice97/app-request-capture-r182/063-p014-s04.crop.png`（SHA `ff8d7c360a7c943424d1f8bb3a0e22a68e2cdafe9d7265dab20ed00396e39ab9`），上段已生成中性 5 PNG 与[`neutral-metadata.json`](artifacts/after-slice98/neutral/p014-s04/neutral-metadata.json)。读者 A/B 各新起独立子代理，只看该中性目录，不看识别器/truth/历史；各得 **33 条候选**。两者对全部 **31 条普通音符** 的 measure/column/rank/kind/step/alter/octave/type/dots/duration/onset/voice/grace/tuplet/shared_notehead **逐字段相同**；另各把 M2/M3 首列两个实心矩形 tentative 记作 `half` rest，confidence 均 medium，仅那两条 rest 的 onset 有记账差异（A 全曲绝对、B voice2 独立累加）。A [`blind-a-p014-s04.json`](artifacts/after-slice98/blind/blind-a-p014-s04.json)，B [`blind-b-p014-s04.json`](artifacts/after-slice98/blind/blind-b-p014-s04.json)；[盲读比较](artifacts/after-slice98/blind-comparison-p014-s04.json) 记录 33 vs 33、2 个差异均只是 rest onset，普通 note 记录同时映射到 truth 的按小节 quarter 单位后仍全同。
- **没有用两票多数改政策**：脚本 [`arbitrate_d053_slice99_p014s04.py`](arbitrate_d053_slice99_p014s04.py) 独立测量 R182 中性原图（threshold<128）：M2 实体核心 bbox inclusive `[1332,207,1347,214]`，**16×8**，8 行暗宽每行恰 16；M3 核心 `[1924,207,1937,212]`，**14×6**，6 行暗宽每行恰 14，另有淡抗锯齿下沿。两者都是平边、等宽、实心矩形，位于 D4 高度，右侧隔 2px 有高 45 行的和弦符干（M2 x1350–1351、M3 x1940–1941；threshold<230连续）。它们与 slice92 已排除的 p013 八个方块（宽13–16px）及 slice94 p014-s01 两个方块属同一平边实心族：不是椭圆符头，歌词/符号意义未裁定，**既不计有音高符头也不计休止**。因此删除两条 tentative rest（blind index20/31），保留全部31音；不补休止、不补拍号，不声称低声部闭合。报告[`arbitration-p014-s04.json`](artifacts/after-slice98/arbitration-p014-s04.json) SHA `eb6bc28c…de16`，明确 `arbitration_kind` 是脚本化独立像素测量+既有政策，并非第三 AI 或人工签名。政策与 truth 均未因产品输出调整。

### 104.2 冻结 truth 31 事件与 R182 真实响应 15/31

- [`freeze_d053_slice99_p014s04_truth.py`](freeze_d053_slice99_p014s04_truth.py) → [`truth-p014-s04-visible-full.json`](truth-p014-s04-visible-full.json) SHA **`7d1b74f9d58e0ae3f66c6531edc429c046e9a89950b701e42cb1f67c3d6f9146`**：**31 事件，M1/M2/M3 = `[16,10,5]`**；voice1 30 + voice2 1；类型 **16th 15 / quarter 11 / half 5**，0休止/0grace/0tuplet/0dot/0alter；30 个不同普通符头，M1首列一个实心A3椭圆由两voice共用（index0 voice1 16th/duration1/4/onset0，index1 voice2 quarter/duration1/onset0，shared_notehead true）。onset按小节 quarter 拍局部：M1 voice1 在8个十六分位（首列单音、其余7列为双音16分和弦）闭合2拍；M2两列5音和弦各quarter闭合2拍；M3五音half和弦闭合2拍；M1 voice2可见仅那一个quarter（span0→1），M2/M3无低声部事件。[真值冻结后未因评分改truth]。
- 对未改 R182 当前真实响应 `artifacts/after-slice97/app-request-capture-r182/063-p014-s04.response.raw.json` 用[`score_d053_p014s04_slice99.py`](score_d053_p014s04_slice99.py)评（脚本本段初始版本 EXPECTED_SOURCE=R182 源；产出[基线评分](artifacts/after-slice98/score-p014-s04-R182.json)后只为R183更新了期望源）：truth31 vs observed **30**，observed小节 `[15,10,5]`，**缺1、多0**；**全12字段精确15/31**，语义8字段15，已输出30音的音高 **30/30全对**。
- 唯一漏项为 truth index1 **M1首列voice2 A3 quarter/dur1/onset0**。另外M1 voice1的15条均不全对：首条R182 `n001`=A3 **eighth/dur1/2**/onset0（truth 16th/1/4/0）；其后的 `n002..n015` 的 pitch/type/duration正确但onset全部比truth晚 **1/4**（例n002 observed1/2 vs truth1/4，末n015 observed2 vs truth7/4）；M1 voice1 detected总时值 **9/4**，M2/M3分别为10/10和5/5全部12字段精确。R182 的两条方块 raw rest 均未被 asserted，输出仍保留 `sem-rest-outside-measure-frame-001` / `sem-ambiguous-stemmed-square-rest-002` uncertainty，与truth排除政策一致。

### 104.3 根因与低置信共干raw eighth窄通用修复

- p014-s04 M1首列A3真实 raw [`p014-s04.raw-adaptive.json`](artifacts/after-slice98/raw-probe/p014-s04.raw-adaptive.json) 为 `note_eighth`，**conf 0.482**（低于既有FLAG_EVIDENCE_CONFIDENCE_MIN=0.5，却仍被产品作为具体音输出），box `[172.2,226.1,195.0,242.8]`，`stem_dir=both`、`voice_slot=1`。像素和既有helper证明它实际是**双符梁16分**：向上符干x193连续进入唯一高置信raw梁 `[190.5,47.1,586.8,81.2]`；向下无旗无梁窄干x174从y239到y284（长46px、最大暗宽3px、实心暗符头267px），尖下18行干净；无符干邻列x195在raw梁纵向内有且恰有两条厚≥5、间隔≥2的实梁，实测 `[(60,67),(74,81)]`，首梁起点60与向上干起点59差1行。既有[`_shared_both_stem_two_bar_upward_evidence`](../../../../tools/local-pitch-detector/semantic_producer.py) 已能返回此证据；旧[`_beam_layer_note_types`](../../../../tools/local-pitch-detector/semantic_producer.py) 只对 raw32nd且有效检测器置信调用它，旧共干低声部投影也要求 raw eighth 仅对应 projected eighth，所以两条真实音均未修正。
- [`semantic_producer.py`](../../../../tools/local-pitch-detector/semantic_producer.py) 的窄改：`_beam_layer_note_types` 允许原始类含eighth，但**新分支仅对 raw `note_eighth`、`stem_dir=="both"`、raw `voice_slot=="1"` 且完整 `_shared_both_stem_two_bar_upward_evidence` 非None**者投影为16th；不要求raw conf≥0.5（真实.482）但要求上述两干/两梁的全部门。它只更改语义层投影，不改raw row/模型权重/params/全局阈值/拍号/契约，无 `system_id` 特判。`project_semantics` 对这个由eighth纠正出的16th使用新且诚实的warning `short_note_duration_reconciled_from_two_pixel_beam_layers_not_raw_eighth`，不误写成旧raw32 warning；该warning纳入与现有梁纠错相同的移除列表。
- 共干低声部投影 `_project_shared_notehead_lower_voice_events` 的核心既有门保持：整小节仅具体voice1音、无rest/未知voice/grace/dot/tuplet、完整voice1时钟闭合2、唯一onset0为raw-backed16th或eighth、现有无tie/slur/fingering且下符干通过 `_unflagged_downward_stem_evidence`。新增 `raw_eighth_two_bar_proof`：仅当 raw eighth、projected target16th、stem both、raw voice1 且**再次**通过完整两干/两梁helper时才允许 raw eighth 匹配 corrected16，并在同一处取代普通raw conf要求和旧raw-type匹配；否则仍按旧规则。追加低声部quarter仅限整小节上述全部门满足，沿用同符头bbox/confidence，不改原事件id/字段，不补休止不声称低声部闭合。
- 新增聚焦单测 `test_shared_notehead_low_confidence_eighth_two_bar_proof_corrects_16th_and_adds_lower_quarter`：真实形状合成图确认 raw eighth conf.482→16th且追加voice2 quarter，且核验1梁/缺下干/缺上干/raw beam低置信/非both/普通raw16不启用该eighth纠错。源码 `b0c25f74…dbb9`→**`faddc353915334f0e2dd5c30187d850bdb0b9e7d77179d3cf432de2f8f8d9ffd`**；`semantic_producer.py` SHA `a0fc6e10…649a`→**`6c53c03adb8fed5cb816c2ee83b6e28eec17e54e51900b6cbf1f2e3c887a5593`**；`test_semantic_producer.py` SHA `673a7273…5d65`→**`9194994ab31615fa79bf76c167b4fff0d7bdc98bb3671db8d98837b464ced84b`**；`lock.json`与`LocalRecognitionHost.kt`均同源faddc353；权重`0d62838e…22cd`、params`20a813f4…9b55`、device cpu未变。

### 104.4 回归、63重放、R183真实整本与精确差量

- Python全量 **143/143 OK**（[日志](artifacts/after-slice99/logs/python-unittest.log)、exit0，新增聚焦单测通过）；四套 JVM `--rerun-tasks` **1441/1441，0失败/0错误/0跳过**（[Gradle](artifacts/after-slice99/logs/gradle-regression.log)、[JUnit汇总](artifacts/after-slice99/junit-summary.json)）；`:tools:recognition-cli:installDist`与`MODE=release bash ios/build_app.sh`均exit0（[release日志](artifacts/after-slice99/logs/build_app_release.log)）。release实际可执行 SHA **`e56b8149168c1a2a80791a8efe2a87bda47a57524d1362affdad978264cd9daa`**（R182 `5907acf6…887d`）。
- [R183固定worker重放](artifacts/after-slice99/replay-r183/replay-summary.json)：输入为未改的R182真实63请求，全部响应绑定新源 faddc353；相对R182重放**62/63逐字节同、仅`p014-s04`变**，0外溢。R183目标 [replay评分](artifacts/after-slice99/score-p014-s04-R183-replay.json)：truth31/observed31、缺0/多0、**全12字段31/31、语义8字段31/31、书写音高31/31**、`field_mismatch_counts={}`，小节 `[16,10,5]`。M1 n001修为 **16th/1/4/onset0**、n002..n015 onset全部恢复truth（0,1/4,…,7/4）；追加 **n032 voice2 A3 quarter/duration1/onset0**，bbox同n001、confidence0.482；M2/M3逐项不变。M1 warnings新增新eighth双梁warning与既有`shared_notehead_unflagged_downward_stem_projected_as_second_voice_quarter`，移除过时的 `inherited_meter_conflicts_with_complete_detected_measure_duration` 及对应 `sem-measure-duration-conflict-001` uncertainty；top uncertainties由5→4。M1 voice1闭合2、voice2可见总时值仅1；不补休止/拍号，不声称双声部均闭合。
- 全新 `simctl create` 空模拟器 **D053-FinalEntry-R183**（UDID `A17A0226-C0B8-4A68-9DFA-30E70F2DCCFF`）安装同哈希；原15页PDF夹具SHA `36f29a89…70b1`；[身份](artifacts/after-slice99/simulator-identities-r183.json)、[宿主身份](artifacts/after-slice99/logs/host-identity-r183.json)，宿主/代理端口18958/18956。真实UI导入原15页→逐页识别→校对→确认→保存→打开→杀进程重开：**15/15 READY/SAVED**，打开与重开均 `第 1 / 28 页`，issues `[0,1,1,0,0,1,0,0,12,7,0,0,0,0,0]`；XCUITest **1 passed/0 failed/0 skipped、exit0**（[结果](artifacts/after-slice99/logs/xcresult-summary-r183.json)、[日志](artifacts/after-slice99/logs/xcodebuild-r183-whole-book.log)）。真实App实捕 **63/63 HTTP200**、全部新源且**63/63 line_result与R183固定重放逐字节相同**，相对R182真实实捕 **62同、仅p014-s04变**；对实际R183实捕独立评分[score](artifacts/after-slice99/score-p014-s04-R183-actual.json)亦31/31全12字段。
- [R183计时诊断](artifacts/after-slice99/r183-app-timings.json)（**仅本次模拟器观察，不是G-B、不是速度验收**）：confirm→READY 最短 **5.210s**、最长 **11.866s**、中位 **5.989s**、均值 **6.610s**；**第1页11.866s超过10s**，其余14页≤10s（tap→READY最短7.741最长14.475）。如实保留第1页超时，不改计时口径，不宣称速度达标；仍须在真实iPad用最终包逐页复测。
- [R183落盘](artifacts/after-slice99/saved-musicxml-r183.json) vs R182：**只第15页文件 `rqp-36f29a89b7d1cbfb-14.musicxml` 与整本变，其余14页逐字节相同**。第15页 note_elements **184→185（+1，对应追加voice2 quarter）**、bytes41710→41957、SHA `781bd699…ef5c`；整本 note_elements **3235→3236**、bytes830286→830583、SHA `6d00fc22…0d6f3`→**`1e07bc83c4e2b1d52e7d8194ff5a1dc9ec544a631dcb93b6fedb5f0efa2b5b88`**；227小节/53休止/35grace/966时间改动/14新页断/1440 TPQ均不变；归档[generated-r183](artifacts/after-slice99/generated-r183/)。

### 104.5 独立审计32/32、覆盖账与收尾

- 自写独立审计 [`audit_d053_slice99_p014s04_low_conf_shared_eighth.py`](audit_d053_slice99_p014s04_low_conf_shared_eighth.py) **32/32通过**（[报告](artifacts/after-slice99/audit-r183-p014s04-low-conf-shared-eighth.json)、[验证汇总](artifacts/after-slice99/validation-summary.json)）：不导入生产者/worker/评分器/App；AST核对新增eighth分支、两处像素证明与诚实warning；独立重算worker source摘要为faddc353及权重/params不变；读日志/汇总核验Python143、JVM1441、installDist/release exit0及新二进制；复验中性5PNG哈希、两位盲读33→31音全同、仅两rest onset差；从原图重新量M2 16×8/M3 14×6等宽平边及相邻45行干；复验truth31/[16,10,5]/voice30+1/类型/本地时钟与哈希；独立按`(measure,voice,kind)`印刷顺序重算 R182=15/31全12且30音高、唯一missing voice2 quarter、n001 eighth；独立重算R183 replay=31/31、n032 quarter warning、meter冲突移除；核对raw.482与normalized两实梁；核对replay/R182真实捕获diff、R183实际实捕63=重放63、新源/旧源改变仅目标；核对全新模拟器/二进制/夹具、15 READY/SAVED/开放重开/XCUITest pass、计时仅诊断与第1页超时保留、落盘仅目标页与整本+1、truth动态覆盖。flags: `D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`p014_s04_visible_fields_accepted=true`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。
- 覆盖新增一个冻结truth系统：**31/63系统、1784/3226事件**；独立书写音高+节奏/声部 **21系统1138事件**；余 **32系统1442事件**。整本全字段>99%未达，G-A未达；G-B仅模拟器诊断且第1页超时，未上iPad真机；D-053唯一running，不开始#06。

**下一轮计划项（只继续 D-053）**：prefix063 `p014-s04` 是捕获顺序最后一个系统；按捕获顺序回绕到最早尚无冻结truth的 **`p001-s01`（prefix005）**，做中性图双盲读→必要第三像素/政策仲裁→冻结truth→对R183当前完整实捕评分；若发现真实错漏仍按通用根因一次一修一验；不开始#06、不宣称D-053/G-A/G-B或iPad通过。

**第九十九段收尾**：计划出处=`REFINEMENT-PLAN.md` 精修#05 D-053唯一running；完成项=p014-s04双盲各33条→像素政策排除两tentative rests→truth31事件、R182当前真实15/31全12字段、低置信raw eighth共干双梁窄通用修复+1聚焦单测、Python143/143/JVM1441/1441/installDist+release、R183固定63重放仅目标变、release真实15页整本15/15 READY/SAVED与63实捕=重放、p014-s04 replay/实捕均31/31全12字段、独立审计32/32；新登记独立缺陷0；下一轮=p001-s01中性图真值→R183实捕评分；不宣称达标、不开始#06。

## 105. 第一百段：回绕到 p001-s01 完成中性双盲读、第三像素/政策仲裁并冻结 65 事件 truth；R183 当前真实实捕基线暴露四类真实错漏；独立审计 31/31（2026-12-24，D-053 仍 running、未验收）

> **已被 §106 更正，不得把本节 v1 truth/评分/“四类真实错漏”当作最终结论。** 两名盲读共享了系统记谱误读：开头三钩字形实为 **32nd rest**（不是 quarter），m2–m4 每列仅一根向上符干、无第二声部独立记号，所有音均 **voice1**（不是低 A3=voice2），且 m3 首 grace 的印刷升号按标准同小节同音名同八度规则继续作用到后三个 **D#4**。原始盲读/初版 truth 仅保留作历史；以 [§106](#106-第一百零一段独立记谱字形复审撤回-v1-假错漏v2-truth-纠正为-65-事件r183-实际-6065全12字段仅五个-grace-type-待修独立审计-2222) 的 v2 truth/评分/审计为准。**任何产品源码都没有按这个错误 v1 改过。**

**计划出处**：精修 #05 D-053 唯一 running；上一段 §104 下一项 = 按捕获顺序回绕到最早尚无冻结 truth 的 `p001-s01`（prefix005）做中性图双盲读 → 必要第三像素/政策仲裁 → 冻结 truth → 对当前 R183 完整实捕评分；若发现真实错漏仍按通用根因一修一验。**本段完成项**：中性 5 PNG + SHA；两名独立盲读 A/B 各 65/68 条；第三方独立像素/政策仲裁排除 B 暂计的三个平边实心 D4 方块；冻结 **65 事件 truth**（4 小节 `[4,17,20,24]`、voice1 36 + voice2 29、3 休止、5 个零时值 eighth grace、57 个计时音符、24 个 3:2 三连音事件）；对未改 R183 当前真实实捕评分并另做内容对齐诊断；独立审计 **31/31**。**未改产品源码/权重/参数/阈值/契约/旧 truth，未重建或重跑 App，未重跑 Python/JVM**；新登记独立缺陷 0（实测错漏均归并既有 D-053）；D-053 仍 running，不开始 #06，不宣称 G-A/G-B 或 iPad 真机。

### 105.1 中性输入、两名盲读、第三方块仲裁

- 中性输入来自 R183 真实 App 实捕 [`005-p001-s01.crop.png`](artifacts/after-slice99/app-request-capture-r183/005-p001-s01.crop.png)，SHA **`6d168808e6f5fe643ae2e2ed87899b88d215eff3d49957e00ed91c64e5d02f4b`**，尺寸 **2364×240**；[`prepare_d053_slice100_neutral.py`](prepare_d053_slice100_neutral.py) 只做 RGB/2x Lanczos/重叠裁图，生成 [中性目录](artifacts/after-slice100/neutral/p001-s01) 的 whole-original、whole-2x 与 3 个重叠放大 tile；[`neutral-metadata.json`](artifacts/after-slice100/neutral/p001-s01/neutral-metadata.json) SHA `a679a179…8044`。
- 两名全新独立子代理只读该中性目录：
  - A（[blind-a-p001-s01.json](artifacts/after-slice100/blind/blind-a-p001-s01.json)，SHA `df0f2ff6…9bd8`）**65 事件 = 62 音（含 5 grace）+ 3 休止**；使用印面/system 标签 13–16；voice1 36、voice2 29；把三个 20×10 实心块排除为 tenuto-like 奏法块。
  - B（[blind-b-p001-s01.json](artifacts/after-slice100/blind/blind-b-p001-s01.json)，SHA `89307c6d…a329`）**68 事件 = 65 音（含 5 grace）+ 3 休止**；使用局部小节 1–4；除 A 同样 65 条外，把第 2/3/4 小节首和弦处三个重复平边实心块暂计为额外的 voice1 D4 十六分音符（均为 medium）。B 同时把 y174–175 的短横记作 tenuto-like，和 y136–145 的块区分开。
- 第三独立 `arbiter-p001-s01` 只读同一中性目录与派生裁图（不看识别器/真值/其他盲读），输出[仲裁 JSON](artifacts/after-slice100/arbitration-p001-s01.json)（SHA **`ebded4dbe3ce4e6ba1ad6281ae85866d409fef94dfebed97ce3d0c11b6c5aa64`**）：三处均为约 **20×10px** 平边实心块，在灰度 <160 或 <200 下呈近等宽台状，三处同族，无专属符干/符尾，位于第 2/3/4 小节首和弦 D4 谱位。按已冻结跨系统平边方块政策**三处全部排除**：`counted_as_pitched_note=false`、`counted_as_rest=false`，置信 high；不判断具体奏法，不给真值增补休止。三处名义 bbox：M2 `[480,136,499,145]`、M3 `[1068,136,1089,145]`、M4 `[1716,136,1735,145]`。**不用 A/B 票数改政策；第三方形状/政策裁决与既有 slice92/94/98 一致。**
- 政策后 [盲读比较](artifacts/after-slice100/blind-comparison-p001-s01.json)（[脚本](compare_d053_slice100_blind.py)，SHA `6e5d518b…90de`）确认：B 独有恰为事件 index 7、25、45 三条 tentative D4；移除这三条后，A（局部小节映射）与 B 的 **65 条在 14 个计分字段上 canonical 多重集完全相等**；原始顺序差只在 m4 最后两列等高的左右 A3 符头互换，非声部或音高差。A 的印刷标签 13–16 转局部 1–4 只在比较/冻结映射中使用，原盲读文件不改；truth 记录可见印面起始号 **13**，但不把它当拍号。
- 第三方独立确认最后两列各有两个**独立并排**的 A3 符头（同高、各 y156–169），共享一根向上符干，**不是一枚共享符头**；两份盲读都按右侧符头 voice1、左侧 voice2，truth 保留该记谱位置约定并明说左右→voice 不是像素独立证明。`shared_notehead=false` 全 65 条。

### 105.2 冻结 truth 65 事件

- [`freeze_d053_slice100_p001s01_truth.py`](freeze_d053_slice100_p001s01_truth.py) 写出 [`truth-p001-s01-visible-full.json`](truth-p001-s01-visible-full.json)，SHA **`9eb6f7dbfcacb444e56f16024c7c01b4b9c078ed2b0f83e9eeeb91839e404a0a`**。
- 结构：**65 事件**，小节 `[4,17,20,24]`；voice1 **36**、voice2 **29**；类型（含休止）16th 57 / eighth 6 / half 1 / quarter 1；音符类型（含 grace）16th 56 / eighth 5 / half 1；**3 个可见休止**（m1 的 quarter、eighth、dotted-16th），**5 个 eighth grace 全部 duration 0**，**57 个计时音**，**24 个 3:2 三连音事件**（m4 四组，每组三列二音和弦，每音 16th / duration 1/6 quarter），0 shared-notehead。
- 各声部计时（quarter 拍本地）：voice1 = m1 `15/8`（异常，见下）、m2 2、m3 2、m4 2；voice2 = m1 2、m2 2、m3 2、m4 2。onset 全部本地 quarter。
- **开头字形/时值异常如实保留**：无印刷拍号或常规拍号数字；m1 上方 voice1 三个休止按两人共同字面读为 quarter(1) + eighth(1/2) + dotted-16th(3/8) = **15/8 quarter**，下方 voice2 A3 half = **2 quarter**，差 **1/8 quarter**。两读者均未发现可补的第 4 个休止/拍号，truth 不补造；`printed_meter_visible=false`、`all_voices_each_close_at_quarters=false`。m2–m4 各声部字面总量均收于 2。
- **5 个 grace**（皆 voice1/eighth/duration 0）：m2 col1 `D#4` onset0；m3 col1 `D#4` onset0、col4 `D4` onset1/2、col7 `D4` onset1、col10 `D4` onset3/2。只有 m2 首 grace 与 m3 首 grace 前有印刷升号；m3 后三个 grace 无印刷临时号，truth 按字面 `alter=0` 冻结 D4，**升号是否跨装饰音沿用未裁定**（A/B 均标记）。onset 按“附着随后主音”约定（两人同），若看作 after-grace 会移动，列 `not_adjudicated_fields`。
- **m4 末两列双 A3**：第 11/12 列各两个独立 A3，右侧 voice1、左侧 voice2；四小节音高序列、24 个 m4 三连音 duration/onset 比例及所有音高/八度/时值都由双读核验。开头从左侧进入 A3 的细弧不登记为事件，tie/slur 未裁定；各小节首和弦下方 y174–175 的短横也不登记为事件。三个平边特殊块不计音高也不计休止，奏法语义未裁定。
- 两名 AI 盲读 + 一名 AI 像素仲裁，**不是人工签名**；仅裁定可见书写音高/节奏/声部等字段，不等同印刷拍号、调号、连线、指法或整本验收。

### 105.3 R183 当前真实实捕基线评分与内容诊断

- 对未改 R183 真实 App 实捕 `005-p001-s01.response.raw.json`（[响应](artifacts/after-slice99/app-request-capture-r183/005-p001-s01.response.raw.json)，SHA `c59206f5…4d53`；`line_result_sha256=67be7402…15ea`）用 [`score_d053_p001s01_slice100.py`](score_d053_p001s01_slice100.py)评：truth 65 / observed 65，小节计数 `[4,17,20,24]` 全同；严格按 `(measure, voice, kind)` 印刷顺序配对的**全12字段精确 4/65**（恰 truth indices 1/5/22/41 = n001/n003/n021/n040），缺 28、多 28。`missing/extra` 与多数错配主要是产品把低声部 A3 错误标 voice1、严格声部组配对随之整体错位的级联，**不是实际差异的全部，也不作为整体准确率**；这一步只为诚实保留评分口径与定位根因。
- 另写 [`diagnose_d053_p001s01_r183_slice100.py`](diagnose_d053_p001s01_r183_slice100.py)，不替换严格评分，只按“同小节 + 物理印刷顺序”对齐全部 65 条供逐事件根因定位，产出 [内容对齐诊断](artifacts/after-slice100/content-diagnosis-p001-s01-R183.json)：**29/65 事件全 12 字段相等、36 条有差异**。实际错漏域（事件数）：`voice=28`、`type=6`、`alter=3`、`onset=2`、`duration=1`；`kind/dots/grace/tuplet/step/octave/measure` 无根本内容差（m4 24 个三连音 duration/onset/tuple 比例全对、step/octave 全对）。
  1. **开头高字形休止时值**：m1 `r001` 实际为 quarter 休止/duration1，R183 输出 **32nd/duration1/8**；其短时值使 `r002`（eighth）onset 1/8 而 truth 1、`r003`（dotted16th）onset 5/8 而 truth 3/2，三条事件受连环影响。m1 `n001` A3 half/voice2 全对。不是改 truth 依据。
  2. **grace 类型**：五个印刷 grace 的 R183 均为 `type=16th/duration0`，truth 为 `type=eighth/duration0`；`n002,n020,n025,n030,n035` 六类差异中包括 grace type（其中 n002/n020/n025/n030/n035 五个 type；另一条 `r001` 是上面休止）。duration/grace flag 0 差（grace 本身0正确），但印刷单旗 eighth 需显式校形。
  3. **grace 临时号作用范围**：m3 后三个 grace `n025/n030/n035` R183 输出 `D#4 (alter=1)`，truth 字面 `D4 (alter=0)`，只有 m2/m3 首 grace 前有印刷升号；这 3 条同时带 type 差，合计 `type=6` / `alter=3`。升号是否沿用为未裁定音乐语义，真值采用可见字面，产品不应凭前一个 grace 的临时号猜测后一个的升音。
  4. **声部标签**：R183 把 m2–m4 常规和弦内所有低 A3 都标 voice1（只剩 m1 n001 half 为 voice2）；truth voice1=36（m1 3 休止、m2 8 主音+1 grace、m3 8 主音+4 grace、m4 12），voice2=29 全为低 A3/低音，其中 m1 1 已对、**28 条 voice 字段错**。`shared_notehead` 均为 false，最后两列不是共享符头；错的只是把第二声部的 A3 并入上声部，不能用“同音高/同一符干”覆盖。
- **不宣称达标**：本段只建立并审计 truth/基线，未改产品，所以 R183 仍是当前最终源 faddc353 / 二进制 e56b8149…；之前 R183 真实整本 15/15 READY/SAVED 等证据保持原样，不能把其旧 p014-s04 通过外推到 p001-s01。严格4/65与内容29/65都**不是**整本全字段>99%证据；G-B 第1页11.866s超10s仍只诊断；未上 iPad 真机。

### 105.4 独立审计31/31、覆盖账与同步

- 自写 [`audit_d053_slice100_p001s01_truth_score.py`](audit_d053_slice100_p001s01_truth_score.py) **31/31 通过**（[报告](artifacts/after-slice100/audit-p001-s01-truth-score.json) SHA `121da654…9d9d`；[验证汇总](artifacts/after-slice100/validation-summary.json) SHA `1ace2b30…47f9`）：不导入生产者/worker/冻结器/评分器/App；独立复算中性5PNG与metadata/source哈希、A/B哈希和计数、盲读比较、第三方块裁决与三处原始灰度行宽（<200 宽20–23、CV<0.05）、政策后 canonical 相等、truth哈希/65事件/声部/时值/grace/24三连音、B原文→本地quarter转换、R183身份=lock=当前计算源faddc353及 semantic文件未改、严格评分4/65与 missing28/extra28、内容对齐29/65与字段计数、m1/grace/voice具体错项、动态 truth 文件覆盖。
- 覆盖新增一个冻结 truth 系统：**32/63 系统、1849/3226 事件**；独立书写音高+节奏/声部 **22 系统 1203 事件**；余 **31 系统 1377 事件**。仍 **整本全字段>99%未达、G-A 未达、G-B 仅既有模拟器诊断且第1页超10s、iPad 真机未上**；D-053 唯一 running，公开队列50不动，不开始 #06。**新登记独立缺陷0**；四类真实错漏都归并 D-053 既有残余。
- 同步权威进度：`REFINEMENT-PLAN.md` 顶部本轮摘要、`REFINEMENT-REGISTRY.md` #05 行、看板 D-053 running 卡、`docs/sidebar-progress.json`；本轮只写证据和进度，未改产品。

**下一轮计划项（只继续 D-053）**：按“一次一修一验”从 R183/p001-s01 冻结真值的四个真实根因逐项修：先处理开头的 quarter rest 误32nd及其 m1 onset 级联（用原图/A-B 真值与通用休止字形证据，不按系统特判）；之后单旗 grace 的 eighth 类型、grace 临时号作用范围、低 A3/voice2 声部划分；每改一类补聚焦测试、全量 Python/JVM 回归、固定63重放、release 重建/真实15页模拟器实捕、用本 truth 独立复评和独立审计，前一类通过才下一类。不得改 truth/期望/阈值来迎合产品，不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

**第一百段收尾**：计划出处=`REFINEMENT-PLAN.md` 精修#05 D-053唯一running；完成项=p001-s01中性5PNG→独立盲读A65/B68→第三方块政策仲裁排除三块→truth65事件（含开头15/8异常、5 grace、24三连音）→R183严格4/65（缺28多28，级联口径）与内容对齐29/65（type6/duration1/onset2/voice28/alter3）→独立审计31/31→覆盖32/63系统1849/3226事件；新登记独立缺陷0；下一轮=按通用根因从开头 quarter rest 误32nd 起逐项修一验一；不宣称达标、不开始#06。

## 106. 第一百零一段：独立记谱/字形复审撤回 v1 假错漏，v2 truth 纠正为 65 事件；R183 实际 **60/65 全12字段**（仅五个 grace `type` 待修），独立审计 **22/22**（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§105 后本应在改产品前复核“实测错漏”的记谱真值。**本段完成项**：在**未改任何产品源码/权重/阈值/契约/未改旧盲读文件**的前提下，用 Bravura 四分/八分/十六分/三十二分休止符参考字形和全新独立记谱字形仲裁，确认 v1 双盲共享系统性误读；保留 v1 truth 原字节并写 v2 修订版 truth；对未改 R183 重评得 **60/65 全12字段**，仅 5 个指定 grace 的 `type`（truth eighth，observed 16th）错，其他字段已全对；独立审计 **22/22**。**新登记独立缺陷0**；未开始 #06，未宣称 D-053/G-A/G-B/iPad 通过。

### 106.1 为何必须撤回 v1：不是把期望改成产品输出，而是纠正共享盲读错

- **独立触发**：§105 冻结后、准备写产品补丁前，Lead 对照原图与 Bravura 字形，发现开头高字形三枚圆钩更像 **32nd rest**，而两盲读把它叫 quarter；若据此改产品会把原本正确的 32nd 改坏。立即停止按 v1 修改，重新独立仲裁，未写一行产品代码。v1 truth 备份为 [`truth-p001-s01-visible-full-v1-superseded.json`](artifacts/after-slice100/truth-p001-s01-visible-full-v1-superseded.json)，SHA **`9eb6f7dbfcacb444e56f16024c7c01b4b9c078ed2b0f83e9eeeb91839e404a0a`** 原样保留；[after-slice100 SUPERSEDED-v1 标记](artifacts/after-slice100/SUPERSEDED-v1.md) 明确旧 summary/score/audit 只能历史查看，不能当真值或当前基线。
- **独立记谱字形仲裁**：全新子代理只读中性 p001-s01 5PNG/metadata、由中性图派生的放大裁图和 Bravura 参考图，**未读识别器输出、v1 盲读、v1 truth/仲裁/评分或作品名记忆**；结论写 [`notation-arbiter-p001-s01.json`](artifacts/after-slice101/notation-arbiter-p001-s01.json)，SHA **`d6a1b6b7e0cbb2249b2038a187544452eac7a00ab8422324bdbc6e63e90a2297`**。Bravura 参考由仓内 `Bravura.otf` 的实际 glyph 渲染：quarter 是单一角状折线无圆钩；eighth=1圆钩、16th=2、32nd=3，见 [rest-reference comparison](artifacts/after-slice101/rest-glyph-diagnostics/bravura-rest-reference-vs-p001.png)。
- **四项复审**：
  - **A 开头高字形 = 32nd rest**：bbox≈[183,28,211,85]（29×58px），三个叠置圆钩头 y≈28–40/42–54/56–68 接一条下斜脊；本行后两个休止分别明确是 1钩 eighth（[278,41,296,70]）和 2钩+点 dotted16（[316,41,337,84]、点[340,47,347,55]）。三钩拓扑匹配 Bravura 32nd，不是 quarter 的 S 折线；置信0.98。**从属证据**：同当前源独立 raw probe [`inspect_d053_slice101_raw.py`](inspect_d053_slice101_raw.py) 看到的 `rest_32nd conf .585` 字形/位置与它一致，但**不作为真值来源**；v1 的 quarter 读数才是错的。标准 duration=1/8 quarter。
  - **B 五个 grace = 1旗+独立斜线=slashed eighth acciaccaturas**：m2 g1（bbox full[439,105,461,142]，head[439,133,453,142]）和 m3 g1–g4（full x1027–1051 /1170–1194 /1309–1333 /1450–1474，y≈105–142）每个仅 **1 条弯曲旗尾**，另有一独立左下→右上斜线穿过符干；斜线是 acciaccatura 记号，不算第二旗。五个对齐 glyph 的 binary IoU 0.821–0.901；每个 type=eighth、grace=true、duration0、flags=1/slash=true（置信.95）。v1 盲读说 m2 g1 无斜线是误判，但 type=eighth 结果一致；这是可见字形事实，不用产品输出裁定。
  - **C 声部**：m1 上方休止组 voice1，下方带下符干 A3 half voice2。m2 有8个常规和弦列、每列 **1根向上符干**（总8），m3 8列×1根（总8），m4 12列×1根（总12）；全部 m2–m4 上/下音（含低 A3）共用同一根向上符干，**无任何向下符干、独立第二声部符干/旗/休止/梁**。按标准共干和弦记谱全部归 **voice1**，不是低 A3=voice2。v2 **voice1 64、voice2 1**（唯一 voice2 是 m1 A3 half）。m4 最后两列各两口 A3 符头亦都在该列唯一上符干，`shared_notehead=false`，不是 v1 猜的两声部。
  - **D 临时号作用范围**：m3 仅首 grace 前印♯（bbox≈[1008,122,1021,151]），但四个 m3 grace 都在同小节、同一 D4 谱位 y133–142。标准惯例：临时号对本小节同音名同八度持续有效，除非有♮/♭/新变音取消；grace 属本小节并取得有效变音。因此四个 m3 grace **有效音高全 D#4（alter=+1）**，置信.99；“字面无重复♯”不等于 D natural。m2 首 grace 的印刷♯也是 D#4。v1 把后三 grace 冻结为字面 D4 是错误，R183 的 D#4 本来正确。
- **D4 平边方块政策不变**：§105 第三方排除三枚小块（M2/M3/M4 首和弦处约20×10平边实心块）仍不变；v2 不改这项，也不补休止/技法。它们不在本轮误读复审四项内。
**v1→v2 精确变更**：保持65事件、事件 kind/measure/column/rank/step/octave/x、dots/grace/tuplet/shared 全部不变；仅改 r001 `type quarter→32nd` 与 `duration 1→1/8`；r002 onset `1→1/8`、r003 onset `3/2→5/8`；28条 m2–m4 低 A3 `voice 2→1`；n025/n030/n035 后三 m3 grace `alter0→1`（type 仍已第八）——字段变更计数 **type1/duration1/onset2/voice28/alter3**；未增删事件，未改任何音高名/八度。v2 truth按标准记为 **65 events、`[4,17,20,24]`、voice1=64/voice2=1、32nd休止1/eighth1/16th1、5个零时值 eighth grace、24个3:2、0 shared**；[`truth-p001-s01-visible-full.json`](truth-p001-s01-visible-full.json) SHA **`47c626983935d120f0db427cbb1c269a7e51e0c6c7da145214290c0029149850`**，由[`revise_d053_slice101_p001s01_truth_v2.py`](revise_d053_slice101_p001s01_truth_v2.py)生成。m1 voice1 三个休止字面 total **1 quarter**（1/8+1/2+3/8），voice2 A3 half=2 quarter；差如实保留，不添休止/不假造印面拍号，`all_voices_each_close_at_quarters=false`。m2–m4 voice1 每小节闭合2 quarter。

### 106.2 更正后的 R183 真实实捕评分与独立审计

- 对同一未改 R183实际响应（SHA `c59206f5…4d53`，source faddc353）用 [`score_d053_p001s01_slice101_v2.py`](score_d053_p001s01_slice101_v2.py)重评，[v2 strict评分](artifacts/after-slice101/score-p001-s01-R183-actual-v2.json)：truth65/observed65、counts `[4,17,20,24]`，**全12字段精确 60/65**、语义60/65、**音高 step/alter/octave 65/65**、缺失0/多余0，`field_mismatch_counts={"type":5}`。五个真实错项仅为 **n002、n020、n025、n030、n035** 的 `type`: truth **eighth** vs observed **16th**；其 duration0、grace、onset、voice1、D#4、tuplet等所有其它字段均正确。[v2内容对齐诊断](artifacts/after-slice101/content-diagnosis-p001-s01-R183-v2.json)与strict一致。**不再存在 v1 所称的开头 rest/onset、voice、alter 错**：那些均已确认是 v1 真值错误；r001 产品输出 32nd/1/8、r002 onset1/8、r003 onset5/8 本来正确；m2–m4 全voice1本来正确；m3 全 D#4本来正确。**未改产品/truth v2后仅保留五个 grace type 真实待修；60/65 不是整本准确率或验收，G-A >99%仍未达。**
独立审计 [`audit_d053_slice101_p001s01_v2.py`](audit_d053_slice101_p001s01_v2.py) **22/22通过**（[报告](artifacts/after-slice101/audit-p001-s01-truth-v2-score.json) SHA `df1a4083…fa6e`；[v2验证汇总](artifacts/after-slice101/validation-summary.json) SHA `fd51dc24…ed02`）：不导入 producer/worker/freezer/scorer/App；验证 v1备份原哈希/未被当前truth替换、arbiter哈希、A/B/C/D结论字段、v2事件/voice/类型/grace/总时值、v1→v2精确delta、独立按 measure+voice+kind 重算R183=60/65且仅5条type；检查当前产品源码未改、锁/哈希仍R183 faddc；覆盖仍 **32/63系统1849/3226事件**、联合独立书写音高+节奏/声部 **22/1203**、余 **31/1377**。flags: D-053 running/未验收、p001-s01 visible fields not accepted、v1 superseded、G-A/G-B/真机未宣称、new independent defect null。
- **状态同步**：v2 truth/基线、v1撤回原因、独立仲裁、R183实际60/65及仅5个grace type待修已同步到 `REFINEMENT-PLAN.md`/`REFINEMENT-REGISTRY.md`/`sidebar-progress.json`/任务看板D-053卡；证据文件/旧盲读不改，v1仅保留历史。新登记独立缺陷0。

**下一轮计划项（只继续 D-053）**：只修真实剩余的 **五个 slashed single-flag grace 被投影为 type16th** 一类通用根因：已有显式 raw grace 时，独立像素/旗形证据证明只有一条弯曲旗尾且另有单独斜线，不应把斜线数成第二旗，应投影 type=eighth/duration0并保留 warning/来源；加正例（一个上旗+斜线/无第二旗）与反例（真双旗16th/斜线缺失/单旗几何不清仍fail-closed）聚焦单测；全量Python/JVM回归、固定63重放、release重建+真实15页模拟器实捕、对v2 truth重评、独立审计。不得改开头rest/声部/D#4/方块政策，不改truth/期望/权重/阈值来迎合产品；D-053仍running，不开始#06，不宣称G-A/G-B/iPad。

**第一百零一段收尾**：计划出处=`REFINEMENT-PLAN.md`精修#05 D-053唯一running；完成项=独立Bravura/中性像素记谱复审撤回v1共享盲读错（32nd rest、voice1全m2–m4、带斜线eighth grace、m3有效D#4），备份v1保留，v2 truth65 SHA47c626…；未改产品重评R183实际60/65全12字段（仅n002/n020/n025/n030/n035 type16th vs eighth，其它皆对），独立审计22/22；新登记独立缺陷0；覆盖32/63系统1849/3226事件；下一轮=只修单旗带斜线grace type通用投影并全部回归/真App复验；不宣称达标、不开始#06。

## 107. 第一百零二段：真实根因=**远梁仅 y 相交被误当覆盖 grace**；两 helper 补 x∩y 双轴重叠门；R184 最终 release 真实15页整本，p001-s01 **65/65 全12字段**、独立审计 **24/24**（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§106 下一项=只修五个 slashed single-flag grace 被投影为 type16th 的通用根因。**本段完成项**：找到根因并窄修两个 grace 单旗 helper 的 beam 拒绝条件（原来只看纵向重叠，远处梁的 y 边碰巧与 grace 框相交 0.1–0.8px 就否决，忽略 x 完全不重叠）；新增覆盖五组真实 grace/flag 几何与“真覆盖梁仍拒绝”的聚焦单测；Python **144/144**、四套 JVM **1441/1441**；installDist、release 重建 exit0；固定63重放 **61同2变**（p001-s01目标5条type + p001-s02未核外溢1条type）；全新空模拟器R184真实15页整本15/15 READY/SAVED、开/杀进程重开、XCUITest通过；63/63真实实捕=重放；对未改v2 truth，R184 replay与actual均 **65/65全12字段**；独立审计 **24/24**。**未改 truth/权重/参数/阈值/契约**，新登记独立缺陷0；D-053仍running，不开始#06，不宣称G-A/G-B或iPad真机。

### 107.1 根因与通用修复

- **证据/根因**：真实 p001-s01 raw probe（[当前源 raw-adaptive](artifacts/after-slice101/raw-probe/p001-s01.raw-adaptive.json)，112行，来源R183实捕同crop）五个 grace 都是 `note_16th conf .521–.895, attrs.grace="acc", stem_dir=up, voice_slot=1`，每个恰有一个有效 `flag` 框（高22.1–23.1px，约为11.3–11.9px grace头高的1.90–2.06倍，落入既有单旗带`[1.5,2.3]`）。但 [semantic_producer.py](../../../../tools/local-pitch-detector/semantic_producer.py) 的 `_explicit_grace_has_one_attached_flag` 与 `_grace_has_one_attached_single_flag` 对 `beam` 只检查 `box[1] < note_box[3] and box[3] > note_box[1]`（纵向有0.1px相交就return False），没有检查 x。p001-s01 m4最后一组梁 `[2186.9,102.6,2292.9,133.9]` 距所有 grace（x≤1490）很远，却其下缘与 grace框顶133.1–133.8略交，故5个都错误被当成“被梁覆盖”而跳过转 eighth，raw16th原样保留；`_reconcile_explicit_grace_rows`把duration设0却没改type。**阴影斜线不是第二旗**，它只是acc标记；raw16th的来源是把斜线/短类合并计入，单旗几何才是正确eighth证据。
- **修复**：两 helper 的 beam 否决改为同时要求横、纵两个轴与 grace note_box 有重叠：`box[0] <= note_box[2] and box[2] >= note_box[0] and box[1] < note_box[3] and box[3] > note_box[1]` 才return False。没有按 system_id/坐标特判，没有改raw/阈值/权重；仍然要求显式raw grace、恰一个有效附着flag、单旗高度比带、dots0、无真正覆盖梁。随后既有 `_reconcile_explicit_grace_rows` 只将该门通过者校type=eighth/duration0，其它保持原nominal。非grace普通音符不受此门影响。
- **聚焦单测**：[`test_semantic_producer.py`](../../../../tools/local-pitch-detector/test_semantic_producer.py)新增 `test_explicit_slashed_eighth_graces_ignore_only_vertically_and_horizontally_disjoint_beam`：嵌入p001-s01五个真实raw grace/flag几何，均加真实远处梁 residue 后仍返回单旗证据并把 `note_16th` grace改 **eighth/duration0**；反例给一个真正横跨grace x/y 的 `beam[1160,131,1220,146]`，helper返回False且 reconcile 保留 **type16th/duration0**。原有“真梁相交/双旗/缺旗/低置信旗”反例继续通过。
- **源码身份/回归**：semantic_producer SHA `6c53c03a…`→**`8c473229b75c48a0febd3c7948266104111c0f2be4f7d0f0687bc84b9ac82710`**，test SHA→`485489fc…c153`；source summary **faddc353…→`7f6212689bed724489885edf5662db43f995269765555906a619b051525c1f7e`**，lock与LocalRecognitionHost同值；权重 `0d62838e…`、params `20a813f4…`、device cpu不变。[Python全量](artifacts/after-slice101/logs/python-unittest.log) **144/144 OK**（exit0）；四套JVM `--rerun-tasks` **1441/1441**（核心识别380/MusicXML104/App928/CLI29，0失败/0错误/0跳过，[JUnit汇总](artifacts/after-slice101/junit-summary.json)、[Gradle日志](artifacts/after-slice101/logs/gradle-regression.log)）；[installDist](artifacts/after-slice101/logs/install-dist.exit)与[release build](artifacts/after-slice101/logs/build_app_release.exit) exit0。

### 107.2 固定63重放、最终R184真实15页整本与落盘

- [R183固定63请求重放](artifacts/after-slice101/replay-r184/replay-summary.json)全63 source新7f621268；相对未改**R183重放/实捕：61同2变**：①`p001-s01`目标：仅 `n002,n020,n025,n030,n035` 五个字段`type:16th→eighth`，其余事件字段/ID/warnings(空)/uncertainty count11等全不变；②`p001-s02`未核外溢：仅 `n017` 一个`grace=true`事件 `type:16th→eighth`，其它字段不变；该`p001-s02`没有v2独立真值，**不据此计覆盖/宣布通过**。[重评R184 replay](artifacts/after-slice101/score-p001-s01-R184-replay.json)：truth65/observed65，**全12字段65/65**、8语义65/65、音高65/65、缺0多0、`field_mismatch_counts={}`。
- **最终release R184** 可执行SHA **`69135747da8667260f5461be4b3615f49a1caf4a00de6a80028995b940e00e6f`**（R183 `e56b8149…`），候选app/实装模拟器二进制同值；全新空 `simctl create` iPad模拟器 **D053-FinalEntry-R184**（UDID `C68B6BC3-42CF-42C3-96E1-CBFA5BF3D7FA`，同deviceType/runtime、与旧设备独立）安装同哈希；原15页PDF夹具SHA `36f29a89…70b1`；宿主端口18958、代理18956，[宿主identity](artifacts/after-slice101/logs/host-identity-r184.json) source=新7f621268；[身份](artifacts/after-slice101/simulator-identities-r184.json)。
- **真实UI整本**：启动→导入原15页→逐页识别/校对/确认保存→打开→杀进程重开。**15/15 READY、15/15 SAVED**；整本打开与重开 `第 1 / 28 页`；每页issues `[0,1,1,0,0,1,0,0,12,7,0,0,0,0,0]`（与R183相同）；XCUITest **1 passed/0 failed/0 skipped、exit0**（[结果](artifacts/after-slice101/logs/xcresult-summary-r184.json)、[日志](artifacts/after-slice101/logs/xcodebuild-r184-whole-book.log)）。真实App实捕 **63/63 HTTP200**、全source新7f621268、**63/63 line_result与R184固定重放逐字节相同**；相对R183真实实捕 **61同2变**（仅005 p001-s01目标与006 p001-s02外溢）；[捕获重放核对](artifacts/after-slice101/capture-vs-replay-r184.json)。[实际R184实捕评分](artifacts/after-slice101/score-p001-s01-R184-actual.json) **65/65全12字段**。
- **R184计时仅诊断**：[计时](artifacts/after-slice101/r184-app-timings.json) confirm→READY 最短4.609s/最长**8.270s**/中位5.679s/均值6.126s，本次15页无>10s（tap→READY偶有10.836s仍不作G-B口径）；**仅本次模拟器诊断，不是G-B不作速度验收，未上iPad真机**，之前R183第1页11.866s记录不改。
- **真实落盘**：[saved-musicxml-r184.json](artifacts/after-slice101/saved-musicxml-r184.json)（[归档generated-r184](artifacts/after-slice101/generated-r184/)）vs R183：**仅第2页文件 `rqp-36f29a89b7d1cbfb-1.musicxml` 与整本变，其余14页逐字节同**。第2页 bytes61457→**61469（+12）**、SHA `1dc8ae6b…`→**`13538ec7…52ad`**；精确diff **恰6个`<type>16th</type>→<type>eighth</type>`**（对应p001-s01五个与p001-s02一个grace），无其它XML变化。整本 bytes830583→830595（+12）、SHA `1e07bc83…`→**`079de0f4ae29c296ba8ef1396caef219c59def60a32b343fcadcac3daf5c6880`**；**227小节/3236 note/53 rest/35 grace/966 time-modification/14新页断/1440 TPQ全部不变**。

### 107.3 独立审计24/24、覆盖与收尾

- 自写 [`audit_d053_slice101_r184_grace_fix.py`](audit_d053_slice101_r184_grace_fix.py) **24/24通过**（[报告](artifacts/after-slice101/audit-r184-p001s01-grace-type-fix.json) SHA `bdb0b080…412e`；[R184最终验证汇总](artifacts/after-slice101/validation-summary-r184-fix.json) SHA `5123a0c8…cdd5`）：不导入producer/worker/测试/评分器/App；AST核对两helper都要求x∩y beam重叠且无system_id分支、新测试名/真实坐标/反例；复算semantic/test/lock/host哈希、source summary新7f621268与权重params不变；核Python144、JVM1441、installDist/release exit0、新二进制69135747；固定63重放新源全63、61同仅目标+外溢，并逐事件diff恰5+n017 type；核R184全新设备/夹具/安装哈希、15 READY/SAVED/打开重开/XCUITest pass、计时仅诊断且本次无>10s、63实捕HTTP200=重放=仅2变；核落盘仅第2页与整本、diff恰6个type、字节/结构/hash；核v2 truth下R183=60/65与R184 replay/actual=65/65、R183旧分数保留；覆盖账。flags: `D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`p001_s01_visible_fields_accepted=true`、`p001_s02_spillover_truth_verified=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。
- 覆盖：p001-s01 v2 truth为既有新增第32个冻结系统（无新系统变化；v1/v2均65事件），仍 **32/63系统、1849/3226事件**；独立书写音高+节奏/声部 **22系统1203事件**；余 **31系统1377事件**。整本全字段>99%未达、G-A未达；G-B仅模拟器诊断，未上iPad真机；D-053唯一running，公开队列50不动，不开始#06。新登记独立缺陷0。已同步计划/登记册/看板/侧栏/PROGRESS/DEFECTS/feature-closure到R184最终包。

**下一轮计划项（只继续 D-053）**：按捕获顺序转入下一个最早未冻结系统的 **`p001-s02`（prefix006）**：中性5PNG→两名独立盲读→必要独立记谱/字形复审→冻结truth→对当前R184真实实捕/回放评分；其n017同因外溢仅作为未核变化保留，不能凭它宣布通过。此后逐系统补齐，发现真实错漏按通用根因一修一验；继续直至整本全字段>99%且同最终包上iPad真机复测；不开始#06、不宣称D-053/G-A/G-B通过。

**第一百零二段收尾**：计划出处=`REFINEMENT-PLAN.md`精修#05 D-053唯一running；完成项=真实根因远梁只y碰触grace被误当覆盖→两helper补x∩y beam门+1聚焦单测（五真实几何/反例）；Python144/144、JVM1441/1441、installDist/release exit0；源码faddc353→7f621268、权重/params/truth未改；63重放61同2变（p001-s01五type目标+p001-s02 n017未核外溢）；R184最终release二进制69135747在全新空模拟器真实15页整本15/15 READY/SAVED/重开/XCUITest pass；63实捕=重放且仅2变；R184 replay/actual对v2 truth均65/65全12字段；落盘仅第2页与整本、bytes+12、恰6个type改，结构计数/227小节/3236notes/35grace/966time-mod不变；计时诊断max8.270s本次无>10s仅诊断非G-B；独立审计24/24；新登记独立缺陷0；覆盖32/63系统1849/3226事件；下一轮=p001-s02中性盲读/独立记谱复审/truth/评分；不宣称达标、不开始#06。


## 108. 第一百零三段：p001-s02 双盲读按平边方块政策统一为 71 事件 truth；R184 当前实际实捕 **71/71 全12字段**，独立审计 17/17（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§107 下一项=p001-s02（prefix006）中性图双盲读→独立记谱/政策复审→冻结truth→对R184评分。**完成项**：R184实捕006-p001-s02裁图(2364×199,SHA c3a22110…)中性5PNG；两独立盲读，A给41个和弦/事件行共71个嵌套音头+3个暂读half rest，B给73个音头事件；A的3个暂读休止实为既有跨系统政策排除的平边实心方块，B把M2/M4其中两枚暂计D4，排除后 B减事件index22(M2 D4)与56(M4 D4)的71音头 与 A展开71音头 **完全同多重集**。冻结truth **71事件**/[20,16,18,17]/全voice1/0休止/5个单旗带斜线eighth grace（m1四个C#4，含首grace印刷♯同小节沿用后三；m4一个G#3）/66计时音/6个三连音事件（m3最后三列双音，3:2，duration1/6 quarter local），每小节可见时值闭合2 quarter；三枚方块均不计音高、不计休止，奏法未裁定。truth SHA **e1a99c229a040cc9faccb76f211da444e22cc1a7e52c618be8990adeb42dabf6**。对当前R184最终release实际响应评分（score_d053_p001s02_slice102.py）**71/71全12字段**、语义71/8语义全、音高71/71、缺失0/多余0、fields mismatch={}。独立审计 [`audit_d053_slice102_p001s02_truth_score.py`](audit_d053_slice102_p001s02_truth_score.py) **17/17**（[报告](artifacts/after-slice102/audit-p001-s02-truth-score.json) SHA `ddc4f8a3…c5a7`）：核哈希、A/B原始盲读、A展开71=B减2方块71、truth符合、各小节clock、m3 tuplets、m4双A3、R184 source7f621268/实际71/71、当前产品未改。**本段未改产品/权重/阈值/契约/旧truth，未重建/未重跑App**；新登记独立缺陷0。覆盖新增p001-s02：**33/63系统、1920/3226事件**；联合独立书写音高+节奏/声部 **23系统1274事件**；余 **30系统1306事件**。整本>99%未达、G-A未达；G-B仅R184模拟器诊断max8.270s本次无>10s，不宣称G-B/速度/真机；D-053仍running，不开始#06。
**下一轮计划项（只继续D-053）**：按捕获顺序下一未冻结系统 p001-s03（prefix007）中性双盲→独立记谱/政策复审→truth→对R184实际实捕评分；仍需最终整本>99%与同包iPad真机；不改路线、不开始#06。

## 109. 第一百零四段：p001-s03 中性双盲72 vs 73 + 独立像素仲裁 → 73事件 truth；低置信显式 acc grace 窄通用修复；R185真实15页整本，M2 20/20全字段、实际仅 n021 type变、独立审计18/18（2026-12-24，D-053仍running未验收）

**计划出处**：精修#05 D-053唯一running；§108下一项=p001-s03(prefix007)中性双盲→独立像素/政策仲裁→truth→对R184实捕评分。**本段完成项**：R184实捕007-p001-s03裁图(2364×200,SHA `70ca02c6…7d3d`)生成中性5PNG；两名全新独立盲读A=72事件、B=73事件，唯一内容差为B多读m1第1列上黑块内的D4；第三独立像素仲裁只读中性图及由其派生的3张裁图，量得上块20px高/324px面积、C4+D4并集IoU .9220、C4单模板IoU .7212，独立判定上块为两枚相邻二度重叠普通符头D4+C4、下方单A3；采用该D4后A+1与B的73条 canonical序列完全相等。m4第1列一枚平边实心块由两盲读各自排除，按已冻结跨系统方块政策+中性原图实测不计音高/休止，truth 73事件。R184实际初评严格**50/73全12字段**、obs72/truth73；实际内容定位=漏m1第1列融合D4共1音、m1 cols5–10两组三连音未投影12音（duration/onset/tuplet差）、m4 n058低置信raw32→实际双梁16th差1音；m2首个grace n021被输出type16th(.499)。先只修真实错漏中**低置信显式acc grace被投影为16th**一类：通用判据允许已在detector raw中显式`grace=acc`且`attr_p.grace≥0.9`的低置信行继续走既有唯一高置信附着旗几何检查，全局0.5门限/权重/参数/阈值/契约均未改；其余非显式低置信行仍拒绝。新增1聚焦单测（真实p001-s03几何+9反例）。Python **146/146**、四套JVM **1441/1441**、installDist/release exit0；固定63请求重放**62同、仅p001-s03变**；新release二进制`c08c4b2c…bfb6`在全新空模拟器R185真实UI走完15页，15/15 READY/SAVED、整本开与杀进程重开第1/28页、XCUITest1 passed exit0；实际63/63 HTTP200同新源`66feac…08a`且与重放逐字节一致；对冻结truth实际仍72事件、严格51/73（仅n021修复后），M2 **20/20全字段全对**；实际相对R184只n021 `type:16th→eighth`，其余62系统逐字节同。落盘仅第2页文件与整本变、恰1个`<type>16th→eighth>`，结构计数不变。独立审计**18/18通过**。新登记独立缺陷0；未宣称p001-s03整系统通过/整本>99%/G-A/G-B/iPad。

### 109.1 中性图、双盲和第三像素仲裁

- 中性输入来自R184实捕[`007-p001-s03.crop.png`](artifacts/after-slice101/app-request-capture-r184/007-p001-s03.crop.png) SHA `70ca02c6e479f0bced73eb35b964284aa22f480fc06af6c3617f4e9506227d3d`、2364×200；[`prepare_d053_slice103_neutral.py`](prepare_d053_slice103_neutral.py)仅RGB+2x Lanczos+重叠tile，写出[中性metadata](artifacts/after-slice103/neutral/p001-s03/neutral-metadata.json) SHA `430e2194…ca47`与whole-original/whole-2x/left/middle/right；5 PNG SHA全核对。A/B只读该中性目录（各自新起子代理，不看识别器/truth/历史/其它文件），实际看原图和放大tile并用像素测量辅助。
- [A盲读](artifacts/after-slice103/blind/blind-a-p001-s03.json) SHA `6cd6b7cd…6730`：72事件（68普通头+4 grace、0休止），m1第1列上块读成一枚C4；[B盲读](artifacts/after-slice103/blind/blind-b-p001-s03.json) SHA `6448d330…54e4`：73事件（69普通+4 grace），同一上块读成相邻二度 D4+C4两枚。二者对m2/m3/m4及其余所有头逐字段一致；canonical比较见[blind-comparison](artifacts/after-slice103/blind-comparison-p001-s03.json) SHA `c8835da6…0973`：A独有0、B独有恰1条m1c1 D4（16th,dur1/4,onset0,voice1），policy方块不在任一方events。
- [独立像素仲裁](artifacts/after-slice103/arbitration-p001-s03-m1c1.json) SHA `818bb4e0…58cb`（新起arbiter，只读中性5PNG与派生3裁图；未读A/B/识别输出/truth）：m1第1列上块为**2枚相邻二度纵向重叠普通符头D4(上)+C4(下)**、下方单A3；第1列有3枚，第2–4列各2枚，cols1–4顺序`D4-C4-A3 / C4-A3 / D4-A3 / D4-A3`。关键实测量（原图0基）：上块t128高20px(y132–151)、面积324px、墨量305.27、sd_y5.23；col2单C4高16、面积244、墨量228.19、sd_y4.06；col3/4单D4高15、面积255/249、墨量231.59/229.24；上块相对单C4高1.25×面积1.328×，相对单D4高1.333×面积1.271–1.301×。对齐减去col2单C4掩膜后仍有82px帽状残差(x174–190,y132–140,质心180.54,134.40)，下体y144–151逐行等墨匹配C4(MAE.1825px)；C4+D4并集IoU .9220，单C4最佳.7212/单D4.6265–.6242。置信高；不裁连线/奏法/时值/声部。A/B源文件未改；**不是人工签名，也未用票数改政策**。
- m4第1列平边实心块（原图x1930–1945,y132–141，行宽14/15/15/16…，与既有p013/p014方块同族）由两盲读各自列为excluded；按跨系统政策**不计有音高符头也不计休止**，不擅自给奏法名。右端弧线与斜线不计事件；不裁tie/slur或演奏时值。

### 109.2 冻结truth 73事件

- [`freeze_d053_slice103_p001s03_truth.py`](freeze_d053_slice103_p001s03_truth.py) → [`truth-p001-s03-visible-full.json`](truth-p001-s03-visible-full.json) SHA **`b039d77aaca49508140d5e6619d0ce4fecefba0a03c51819039f90198e4faa2d`**。盲读/仲裁里所有字段与冻结器可复算；`human_signature_claimed=false`。
- **73事件 = 69计时普通音 + 4 grace，0休止**；小节 `[21,20,16,16]`；全voice1；类型 `{16th:69,eighth:4}`；无附点；12个tuplet事件（m1 cols5–10两组三连音，每组3列各2音，`3:2,duration1/6`，onset `1,7/6,4/3` 与 `3/2,5/3,11/6`）。四小节每声部时钟均精确闭合2 quarter。
- m1 cols1–4普通16分双/三音：`[D4,C4,A3],[C4,A3],[D4,A3],[D4,A3]`（onset0,1/4,1/2,3/4）；m1 cols5–10两组`F4/A3 ×2 + E4/A3`与`E4/A3 ×2 + D4/A3`，各头16th tuplet3:2；m2四组`[单旗eighth grace C#4 + D4/A3 + D4/A3]`，首grace前印♯且按标准同小节同音名同八度沿用后3个，均grace=true,duration0,voice1；m3八列`D4/A3 ×2,E4/A3 ×2,D4/A3 ×2,C4/A3 ×2`普通16th；m4八列相邻二度`B3/A3`左右错开的双符头普通16th，单一上符干；共享符头全false。
- `printed_meter_visible=false`（印有小节号“21”，不是拍号）；无调号/拍号补造；未裁定tie/slur、精确grace演奏时值、方块奏法及其它系统页。

### 109.3 R184当前实际基线、根因和窄通用grace修复

- 对未改R184实际响应[`007-p001-s03.response.raw.json`](artifacts/after-slice101/app-request-capture-r184/007-p001-s03.response.raw.json)（source旧7f621268）用[`score_d053_p001s03_slice103.py`](score_d053_p001s03_slice103.py)按严格`(measure,voice,kind)`印刷序评分：[初评](artifacts/after-slice103/score-p001-s03-R184-actual.json)truth73/obs72、**全12字段50/73**、语义8字段55、音高52/73、缺1/多0，错项级联主要来自m1漏融合D4导致严格顺序整体移1。按物理位置对齐的真实内容差异（独立人工诊断，不替换严格分）：m1漏顶部融合D4共1音；m1 cols5–10两组三连音共12音仍按普通16th1/4与错误onset(到9/4)输出；m4 n058 raw `note_32nd` conf.498被输出type32nd/1/8而真值16th1/4；m2 n021 grace type16th而真值eighth（其余20个m2字段全对）。**不把真值改成产品输出**。
- 真实[n001 raw `p001-s03.raw-adaptive.json`](artifacts/after-slice103/raw-probe/p001-s03.raw-adaptive.json)共113行；m2首个grace是raw row104：`note_16th conf .499, attrs.grace="acc", stem_dir=up, voice_slot1, attr_p.grace=.9557`，唯一附着旗 row87 `flag conf .943 [880.6,104.5,891.9,128.2]`，与note bbox `[867.7,135.9,882.0,147.2]`几何满足既有附着及单旗高度带（旗高23.7、头高11.3，比约2.10落在1.5–2.3）。旧[`_grace_has_one_attached_single_flag`](../../../../tools/local-pitch-detector/semantic_producer.py)用全局`_valid_detector_confidence`(.5)将其挡掉，raw16th被原样保留；同一行若整行低于.5，仍能由独立attached flag确认。其余3个grace conf .779/.971/.957已正确eighth。
- **修复**：仅在该helper的note置信门槛加一个窄的低置信显式acc分支：raw类仍限eighth/16th/32nd/64th、dots0、note_box有效；若常规confidence不足，仅当raw `attrs.grace=="acc"`且`attr_p.grace>=0.9`且conf有限、并仍通过同一个唯一高置信附着flag/无真覆盖beam/单旗高度带的完整几何检查才准进入；非显式/attr_p不足/低置信flag/覆盖beam/第二旗等全部仍拒绝。全局0.5常量、raw行、权重、参数、阈值、契约未改；无system_id特判。新增聚焦单测[`test_semantic_producer.py`](../../../../tools/local-pitch-detector/test_semantic_producer.py) `test_low_confidence_explicit_acc_grace_needs_high_attribute_and_confident_flag`：真实p001-s03几何低置信.499→eighth/duration0；attr_p .89、非acc、缺attr_p、flag .4、第二旗、覆盖beam、高度带外均拒绝仍16th/0；普通0.5门限不降低。
- 身份：`semantic_producer.py` SHA→**`b8d8feb7af234b06d10968c1688307c706869b6f34ee7e7d42407715f79a5326`**，test SHA→`a6a7132a…2fa47`；worker source -> **`66feacacdd87d7f35fe9a8446abdfc2d4b3b69b60b851e712097b7707fedb08a`**，lock与LocalRecognitionHost同值；权重`0d62838e…22cd`、params`20a813f4…9b55`、device cpu未变。[Python全量](artifacts/after-slice103/python-unittest.log) **146/146 OK**；四套JVM **1441/1441**（[junit](artifacts/after-slice103/junit-summary.json)、[gradle](artifacts/after-slice103/gradle-regression.log)），installDist/release [exit0](artifacts/after-slice103/build_app_release.exit)。

### 109.4 63重放、R185真实整本与精确差量

- [重放](artifacts/after-slice103/replay/replay-summary.json)：用R184真实63请求、新worker source66feacac，**62/63逐字节同、仅p001-s03变**、0外溢。相对R184仅m2 `n021` type `16th→eighth`，其余事件/字段/warnings/uncertainties全不变。重放[评分](artifacts/after-slice103/score-p001-s03-replay-grace.json)严格51/73（obs72），仍诚实未过。
- release R185可执行SHA **`c08c4b2c54484224926e92e3dff0d9d80c60ef70fddb074c836394073ebcbfb6`**（R184 `69135747…`），候选app与安装副本同值；全新空`simctl create` iPad模拟器 **D053-FinalEntry-R185** UDID `688E4970-A6B6-4F40-9E03-583374641E96`，[身份](artifacts/after-slice103/simulator-identities-r185.json)；原15页PDF夹具SHA `36f29a89…70b1`。
- 真实UI从空库导入原15页→逐页识别校对确认保存→整本打开→杀进程重开：**15/15 READY、15/15 SAVED**，整本打开与重开`第 1 / 28 页`；issues `[0,1,1,0,0,1,0,0,12,7,0,0,0,0,0]`；XCUITest **1 passed/0 failed/0 skipped、exit0**（[xcresult](artifacts/after-slice103/logs/xcresult-summary-r185.json)、[日志](artifacts/after-slice103/logs/xcodebuild-r185-whole-book.log)）。真实App实捕 **63/63 HTTP200、全source66feacac、63/63 line_result与重放逐字节一致**；相对R184真实实捕 **62同仅p001-s03变**（[精确差量](artifacts/after-slice103/actual-diff-r185-vs-r184.json) SHA `158780b1…7669`），仅n021 type16→eighth。[实际R185评分](artifacts/after-slice103/score-p001-s03-R185-actual.json) **m2 20/20全12字段**，全系统仍obs72、严格51/73（缺融合D4、两组三连音、n058型别尚待后续），不宣称p001-s03整系统通过。
- 真实落盘[generated-r185](artifacts/after-slice103/generated-r185/)与[summary](artifacts/after-slice103/saved-musicxml-r185.json) SHA `5d277ca…f852ed`：相对R184只第2页文件`rqp-…-1.musicxml`与整本变，其余14页逐字节同；第2页bytes61469→61471、SHA `13538ec7…52ad`→**`fe5f7560b158c88480cde7b172bf869081b7ec2f0be5facaae8e7d9149486504`**，精确diff恰**1个`<type>16th</type>→<type>eighth</type>`**；整本bytes830595→830597、SHA `079de0f4…6880`→**`bf33248918fbd097f4025e382409c19b767a06bad80b7c08d3ebb779deb85cd0`**；227小节/3236notes/53rest/35grace/966time-mod/1440TPQ均不变。
- [R185计时仅诊断](artifacts/after-slice103/r185-app-timings.json)：confirm→READY min5.205/max**10.011**/median6.406/mean6.766；**第1页10.011s略超10s**，tap→READY的page1/3/7/13超10s；这是模拟器诊断，不是G-B/速度验收，也不能抛掉这次超时。未上真实iPad。

### 109.5 独立审计18/18、覆盖与收尾

- 自写[`audit_d053_slice103_r185_grace_fix.py`](audit_d053_slice103_r185_grace_fix.py) **18/18通过**（[报告](artifacts/after-slice103/audit-r185-p001s03-grace-fix.json) SHA `fd054e1f…1ac3`）：不导入producer/test/App；核对truth/blind/arbiter/policies/hash、m4行宽、B唯一D4、A+arbiter等B；核对R185 source/63实际=重放/相对R184唯一n021变、M2全20事件全字段；核对source/lock/host/weights/params未改；读Python146/JVM1441日志及exit、新二进制；核R185全新模拟器/同二进制/夹具、15READY/15SAVED/重开/XCUITest pass；核落盘只2文件变且XML恰1个type改、结构计数不变；如实记第1页超10s为诊断非G-B；flags `D053_running_not_accepted=true`, `acceptance_claimed_for_D053=false`, `GA_full_field_claimed=false`, `GB_final_iPad_real_device_claimed=false`, `new_independent_defect=null`。
- 覆盖新增p001-s03冻结truth第34个系统：**34/63系统、1993/3226事件**；独立书写音高+节奏/声部 **24系统1347事件**；余 **29系统1233事件**。整本全字段>99%未达、G-A未达；G-B仅模拟器诊断且R185第1页10.011s超10s，未上iPad真机；D-053唯一running，公开队列50不动，不开始#06；新登记独立缺陷0。同步计划/登记册/看板/侧栏/PROGRESS/DEFECTS/feature-closure。

**下一轮计划项（只继续D-053）**：按“一次一修一验”继续p001-s03已定位的真实根因，先处理m4 n058低置信raw32(`stem_dir=<na>`, .498) 的真实双梁16th像素证明；再处理m1两组带印3的3:2和弦三连音未投影（必须在修掉m4未闭合计时后让无标签基线一致）；再处理m1 col1相邻二度纵向重叠D4+C4被raw合并为一枚C4的像素拆分；每类独立新起实现/单测/全量回归/63重放/release重建+全新模拟器真实15页实捕/truth重评/独立审计，前一类真实通过才下一类。不开始#06、不宣称D-053/G-A/G-B/iPad通过。

**第一百零四段收尾**：计划出处=`REFINEMENT-PLAN.md`精修#05 D-053唯一running；完成项=p001-s03中性5PNG→双盲A72/B73唯一差D4→独立像素仲裁上块D4+C4+A3、排除1平边方块→冻结truth73事件 SHA b039d77…；R184实际初评严格50/73（obs72）并定位真实内容m1缺D4/12三连音/1低置信A3及n021 grace .499；窄通用低置信显式acc grace修复+1聚焦单测（146/146），JVM1441/1441/installDist+release；重放62同仅目标变，R185新二进制c08c4b2c在全新空模拟器真实15页整本15/15 READY/SAVED/重开/XCUITest pass，实捕63=重放仅n021 type变，落盘恰1个type改，M2 20/20全字段，独立审计18/18；覆盖34/63系统1993/3226事件、联合24/1347、余29/1233；新登记独立缺陷0；下一轮=m4低置信raw32双梁像素窄修→三连音→融合D4；不宣称达标、不开始#06。

## 110. 第一百零五段：低置信 raw32 A3（`stem_dir=<na>`）补双梁证据投影 16th；R186真实整本，M4 16/16、独立审计17/17（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§109 下一轮第一项=处理 m4 n058 低置信 raw32（`stem_dir=<na>`，conf .498）的真实双梁 16th 像素证明。**本段完成项**：只窄修该漏项并完成单测、全回归、63 重放、最终 release 重建、全新空模拟器真实 15 页整本和独立审计；不改权重、raw、全局阈值、契约或 truth。

### 110.1 根因、窄门与身份

- **根因/证据**：`p001-s03` m4 `n058` 是 raw `note_32nd`，conf `.498`、`stem_dir=<na>`，既有低置信分支未走完整双梁像素证明，于是保留 32nd/1/8；真实归一化像素可见其右缘向上符干连续到唯一近旁梁，梁自身纵向带内恰两层厚实梁（满足层数/厚度/净空/邻列一致），应投影 16th/1/4。
- **修复**：在既有低置信 raw32 分支补入上述窄门——必须同时有右缘连续上符干、唯一近旁 raw beam 和梁自身带内恰两条厚实梁的像素证明；缺任一条件仍保留 raw 并如实标不确定性。没有 system_id 特判，没有改动 0.5 常量、权重/params 或其它投影。
- **身份/回归**：新增 1 个聚焦单测（真实 conf/几何及反例）；Python **146/146**、四套 JVM **1441/1441** 零失败/错误/跳过，`installDist` 与 release 均 exit0。`semantic_producer.py`/test 新哈希见审计；worker `source_sha256` → **`b9d4196ff7453f2378ab3a47b51beb9a557ff8566dee9f4ab7c954492ce0cb3d`**，lock 与 `LocalRecognitionHost.kt` 同值，权重 `0d62838e…22cd`/params `20a813f4…9b55`/device cpu 未改；release 可执行 **`86b914cb5f015bf8d7f4309062bba2afd2e9d81895cace86692ccdccb35771f2`**。

### 110.2 重放、R186 真实整本与落盘

- **固定 63 重放**（[summary](artifacts/after-slice104/replay/replay-summary.json)）：对未改 R184 实捕 63 请求，**62 同、仅 `p001-s03` 变**，全体 source 为 `b9d4196f…cb3d`；目标 `n058` 由 `type=32nd,duration=1/8` 改 `16th,1/4`，其余事件字段/旧 truth 不变，M4 四小节声部时钟闭合。
- **R186 真实 15 页整本**：以[全新空模拟器身份](artifacts/after-slice104/simulator-identities-r186.json)安装同哈希 release（夹具原 15 页 PDF `36f29a89…70b1`），宿主 `source=b9d4196f…`（[identity](artifacts/after-slice104/logs/host-identity-r186.json)）与捕获代理 18958/18956；真实 UI 完成导入→15 页识别→校对确认保存→整本打开→杀进程重开：**15/15 READY、15/15 SAVED**，打开/重开均 `第 1 / 28 页`，XCUITest **1 passed / 0 failed / 0 skipped、exit0**（[日志](artifacts/after-slice104/logs/xcodebuild-r186-whole-book.log)、[xcresult摘要](artifacts/after-slice104/logs/xcresult-summary-r186.json)）。实际实捕 **63/63 HTTP200、全部 source `b9d4196f…`，63/63 `line_result_sha256` 与重放逐字节一致**；相对 R185 实际仅 `007-p001-s03` 的 `n058` type/duration 及其后 `onset` 链变化（[精确差量](artifacts/after-slice104/actual-diff-r186-vs-r185.json)）。
- **评分/落盘**：[R186 独立评分](artifacts/after-slice104/score-p001-s03-R186-actual.json) 对冻结 truth 73 为观测 72；M4 **16/16 全12字段**、M2 仍 20/20；严格对齐 52/73 的已知缺口仅剩 m1 两组合唱三连音未投影与 m1 col1 融合 D4，未改 truth、不把部分对照写作通过。真实落盘[MusicXML summary](artifacts/after-slice104/saved-musicxml-r186.json)相对 R185 **只第 2 页文件与整本变，其余14页逐字节同**：page 1 bytes 61471→61472、整本 830595→830597；各只改 1 个 `<type>32nd→16th` 与 `<duration>`（page 60→120、book 180→360），227 小节/3236 note/53 rest/35 grace/966 time-mod 不变。
- **计时/审计**：[R186 计时仅诊断](artifacts/after-slice104/r186-app-timings.json) confirm→READY min5.229/max**9.101**/median6.28/mean6.533，本次15页无>10s（tap→READY page3/13>10s）；仅模拟器诊断，非 G-B/速度验收、未上 iPad 真机。自写[独立审计](artifacts/after-slice104/audit-r186-p001s03-lowconf-beam-fix.json) **17/17通过**，不导入 producer/test/worker/App，覆盖源码/锁身份、窄门与反例、146/146、1441/1441、重放/实捕同源、实际差量、评分、XML 落盘、XCUITest、计时声明。新登记独立缺陷 0；D-053 仍 running/未验收，不开始 #06。

**下一轮计划项（只继续 D-053）**：在 M4 已闭合的前提下处理 `p001-s03` m1 两组带印 3 的 3:2 和弦三连音（既有单梁和弦三连音投影只覆盖一组/一个标签），独立一修一验；随后再处理 m1 col1 相邻二度纵向重叠 D4+C4 被 raw 合并成单 C4 的真实像素拆分。不开始 #06，不宣称整本>99%/G-A/G-B/iPad 通过。

## 111. 第一百零六段：多组有标签梁三连音投影；R187真实整本，M1 两组12事件全改、独立审计20/20（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§110 下一轮第一项=处理 `p001-s03` m1 两组带印 3 的 3:2 和弦三连音未投影。**本段完成项**：把既有“单梁和弦三连音”投影扩为“一个 measure 内多个高置信 `tupletNum`，各自位于唯一不同高置信 beam”，所有标梁的组（3/6、每组×2 音、raw-backed、plain 同声部、完整门）共享该 measure 残差并按全部组数均分；完成聚焦/反例单测、Python/JVM 全回归、63 重放、release R187 真实整本与独立审计；不改 truth、权重、阈值或契约。

### 111.1 通用修复与身份

- **规则**：`for label_x in labels:` 对每个标签要求唯一 `containing` beam，且 `id(beam)` 不可复用；所有组成员、distinct/voice 门原样保留；“单组”原有路径/单测保留，新增多组共享 `measure_voices` 残差除以 `len(measure_pairs)` 的聚焦测试及 `only_first_label_second_group_unlabelled`、`one_beam_cannot_own_two_labels`、`member_voice_bad`、`ordinary_duration_none` 等反例。没有全局阈值放水、没有按 system_id 特判。
- **身份/回归**：Python **147/147**、四套 JVM **1441/1441** 零失败/错误/跳过，`installDist`/release exit0；worker `source_sha256` → **`48c12cd22c5b6312f29b9cb03d1057b5258210d133a8be210887f7e3bd91f528`**，lock 与 `LocalRecognitionHost.kt` 同值，权重/params/device 未变；release 可执行 **`17fac0fa5472cbaff92d740657dd76030637c4c1b465702f94d05ee968024e83`**。详细源码/单测哈希见[独立审计](artifacts/after-slice105/audit-r187-p001s03-multigroup-tuplet-fix.json)。

### 111.2 重放、R187 真实整本、评分与落盘

- **63 重放**（[summary](artifacts/after-slice105/replay/replay-summary.json)）：对未改 R184 实捕 63 请求，**62 同、仅 `p001-s03` 变**，全 source `48c12cd2…b528`；相对 R186 实捕仅目标 12 个事件（`n009..n020`）的 `onset`/`duration`/`tuplet` 改变——duration `1/4→1/6`、tuplet→`{3:2}`、两组 onset 精确为 `0` 及 `1,7/6,4/3` 与 `3/2,5/3,11/6`；m1 旧的 meter 冲突 warning 及对应 uncertainty 按完整时钟移除（属预期）。
- **R187 真实 15 页整本**：全新空模拟器 **D053-FinalEntry-R187**（[身份](artifacts/after-slice105/simulator-identities-r187.json)，release 同哈希、夹具 PDF `36f29a89…70b1`）；宿主 `48c12cd2…`（[host identity](artifacts/after-slice105/host-identity-r187.json)）/捕获代理 18958/18956；真实 UI 15/15 READY、15/15 SAVED、开/重开 `第 1 / 28 页`，XCUITest **1 passed / 0 failed / 0 skipped、exit0**（[日志](artifacts/after-slice105/logs/xcodebuild-r187-whole-book.log)、[xcresult摘要](artifacts/after-slice105/logs/xcresult-summary-r187.json)）。实际实捕 **63/63 HTTP200、63/63 `line_result_sha256` 与 R187 重放逐字节一致**；相对 R186 实际 **62同仅目标变**（[精确差量](artifacts/after-slice105/actual-diff-r187-vs-r186.json)）。
- **评分/落盘**：[R187 诚实评分](artifacts/after-slice105/score-p001-s03-R187-actual.json) 观测 72、严格对齐 52/73（缺 D4 级联）、8语义字段 63；**除已证缺失 D4 外其余 72 个观测事件全12字段精确**，M1 现在 20 个事件（相对 truth 去缺失 D4 后逐字段一致），M2/M4 全对。真实落盘[summary](artifacts/after-slice105/saved-musicxml-r187.json)相对 R186 **仅第 2 页文件与整本变、其余14页逐字节同**：12 个 `<duration>` page `120→80`、book `360→240`，新增 12 组 `<time-modification>`（actual 3/normal 2），音符/休止/grace 结构不变；整本 830597→830599 bytes、symbolic notes 3236、time-mod 966→978、SHA 见 summary。
- **计时/审计**：[R187 诊断计时](artifacts/after-slice105/r187-app-timings.json) confirm→READY min5.729/max**11.215**/median7.266/mean7.526，**page4 >10s**（tap→READY 的 page1/4/8/9/12/13/14 >10s），如实保留；模拟器诊断，非 G-B/速度验收、未上 iPad 真机。独立审计[`audit_d053_slice105_r187_multigroup_tuplets.py`](audit_d053_slice105_r187_multigroup_tuplets.py) **20/20通过**（[报告](artifacts/after-slice105/audit-r187-p001s03-multigroup-tuplet-fix.json)），不导入 producer/test/worker/App，核对新源码/锁/单测/全回归/重放/实捕/实际差量/评分/落盘/计时声明。新登记独立缺陷 0；覆盖仍 **34/63 系统、1993/3226 事件**（p001-s03 已在 R185 计入），联合独立书写音高+节奏/声部 **24系统1347事件**；D-053 仍 running 未验收，不开始 #06。

**下一轮计划项（只继续 D-053）**：对 `p001-s03` m1 col1 相邻二度纵向重叠 D4+C4 的 raw 合并单 C4 做中性像素仲裁已完成的窄像素拆分（只拆确实含上下两枚普通符头的几何；排除假帽/假阳），独立实现/单测/全回归/63重放/release R188 真实15页整本/truth重评/独立审计；完成前不宣称 p001-s03 全字段通过、整本>99%、G-A/G-B/iPad。

## 112. 第一百零七段：有门相邻二度重叠符头 D4+C4 拆分；R188 真实整本，p001-s03 73/73 全12字段、独立审计21/21（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§111 下一轮=对 p001-s03 m1 col1 上下重叠 D4+C4 做窄像素拆分。**本段完成项**：按既有独立中性像素/裁决证据实现通用窄拆→聚焦反例单测→全回归→63重放→最终 release R188 在新空模拟器真实15页整本→真实响应评分/落盘→独立审计。未改 frozen truth、权重、params、全局置信门限或契约；不开始 #06。

### 112.1 通用修复、假阳性门与身份

- `semantic_producer.py` 新增 `_vertically_overlapping_adjacent_second_head_evidence` 与 `_reconcile_vertically_overlapping_adjacent_second_heads`，在显式 grace 校正后、unison/tuplet 投影前，仅将一条 raw-backed、低风险普通 natural C（具体 raw16th/1/4、voice1、无 dots/grace/tuplet/tie/slur）拆为上方相邻 D 新事件+原 C 事件。新事件继承同 voice/节奏/onset，原 id 保留；原事件与新事件 bbox 上下拆分，新 id 接现有最大 n 号，并追加 measure warning `adjacent_second_upper_notehead_split_from_one_raw_note_by_pixel_volume_and_top_extension`。
- 独立仲裁已判四处 tall box 只是单 C4+短平顶帽，不是两符头：p001-s02 m3、p001-s04 m2、p013-s04 m2/m4。紧门按实测顶延伸至少3行、solid pixels≥40（并保留 target高/面积/顶移、同高度基准等约束）拒绝四个假阳；真 p001-s03 m1 col1 为3行53px通过。无 system_id/pitch 特判。
- **身份/回归**：Python **148/148**、四套 JVM **1441/1441** 零失败/错误/跳过；installDist/release exit0。最终源码 SHA `95d4da1ae9d844138f985e8138d283b3bf115da71287e215425d8e7b0a893391`、test SHA `e80327e24b4e2bba25ab31d1a42b29e1473aae9cbec68449ab155f7c1bde1f23`；worker/source identity **`5a51eb3abc37d6477408fdf3c582539959b11a1838ce2d1e2889c28d1387db5b`**，锁与 `LocalRecognitionHost.kt` 同值；权重 `0d62838e…22cd`、params `20a813f4…9b55`、cpu 未变。release 可执行 **`2316b8446e1610636bbb7b9c7e8b3fbb6063a8a30a9e7cb4ccbddc5f12bba8b2`**。

### 112.2 R188 实际整本、评分、精确落盘差量

- **全新空模拟器 R188**：`D053-FinalEntry-R188` UDID `7110877D-777E-4CA1-BA98-9B88661AC462`（暂停期间两次中断尝试的模拟器已删除，重新 `simctl create` 空设备，不是复用数据）；实装/release 二进制与候选同哈希 `2316b844…8b2`，唯一原15页 PDF 夹具 SHA `36f29a89…70b1`；[身份](artifacts/after-slice106/simulator-identities-r188.json)、[宿主最终身份](artifacts/after-slice106/logs/host-identity-r188-final.json) source `5a51…`/权重/params/cpu 未变、宿主18958→捕获代理18956。
- **真实 UI**：导入原15页→逐页识别/校对/保存→整本打开→杀进程重开，**15/15 READY、15/15 SAVED**、15页存入并可打开整本、重开 `第 1 / 28 页`；XCUITest **1 passed / 0 failed / 0 skipped、exit0**（[日志](artifacts/after-slice106/logs/xcodebuild-r188-full.log)、[摘要](artifacts/after-slice106/logs/xcresult-summary-r188.json)）。本次没有中断残留参与结论。
- **63 实际请求核对**：真实捕获 63 份响应均 HTTP200、全部 source `5a51…`，63/63 `line_result_json` 与最终固定重放逐字节一致（[捕获](artifacts/after-slice106/app-request-capture-r188)、[代理日志](artifacts/after-slice106/logs/proxy-r188-requests.jsonl)、[重放](artifacts/after-slice106/replay)）。对 R187 实际：**62同、仅 p001-s03变**（[精确差量](artifacts/after-slice106/actual-diff-r188-vs-r187.json)）：m1 新增 `n073`（plain D4、alter0、16th/1/4、voice1、onset0、bbox `[0.072983,0.6577114428,0.082185,0.7353233831]`）；原 `n001` C4 仅 bbox 顶 `0.657711→0.6766169154`、其余字段不变；仅 measure1 新增上述 warning，top/observations/uncertainties/其他事件不变。四个既有假阳系统 p001-s02/p001-s04/p013-s04 与 R187 实际逐字节相同。
- **评分**：[R188 actual 评分](artifacts/after-slice106/score-p001-s03-R188-actual.json) 对未改冻结 truth73 为 observed73、**all_12_fields_exact 73/73、all_8_semantic 73/73、pitch73/73、missing0、extra0、field_mismatch_counts {}**，小节 `[21,20,16,16]`。仅称本可见全字段真值通过，不称整本或 D-053 通过。
- **真实落盘**：[saved XML summary](artifacts/after-slice106/saved-musicxml-r188.json)：16份XML只整本与第2页文件变化、其余14页逐字节同；两文件均只各新增1枚 `<chord/>` D4/16th chord note（page duration120、整本 duration360，各+215bytes），旧C4仍在且无旧内容删除；整本 notes 3236→3237、pitch3183→3184、chord929→930；227小节/53rests/35grace/978time-mod不变。
- **计时仅诊断**：[R188 timings](artifacts/after-slice106/r188-app-timings.json) confirm→READY 5.554–8.226s、本次无>10s（tap→READY page1/3/4/5/9/13>10s），issue counts按实测保留；仅模拟器，不是 G-B、不是速度验收、未上 iPad 真机。
- **独立审计**：[`audit_d053_slice106_r188_guarded_split.py`](audit_d053_slice106_r188_guarded_split.py) **21/21**（[报告](artifacts/after-slice106/audit-r188-p001s03-guarded-second-head-split.json)），不导入 producer/scorer，重新核源码、锁、门限、单测、全量结果、实际=重放、R187→R188 差量、truth评分、XML元素差、身份、UI与计时声明。新登记独立缺陷0；覆盖仍 **34/63系统1993/3226事件**、联合独立书写音高+节奏/声部 **24系统1347事件**、余29/1233；整本>99%/G-A未达，D-053 仍 running/未验收，不开始 #06。

**下一轮计划项（只继续 D-053）**：按捕获顺序下一未冻结系统 **`p001-s04`（prefix008）** 中性5PNG→两名独立盲读→必要独立像素/政策仲裁→冻结 truth→对 R188 当前实际实捕评分；其 m2 若出现新拆分须仅按仲裁证据确认，不凭产品输出倒改 truth；逐系统补齐，发现真实错漏仍按通用根因一修一验，直到整本全字段>99%且同包上真机；不开始 #06、不宣称 D-053/G-A/G-B/iPad 通过。

## 113. 第一百零八段：p001-s04 中性双盲→独立像素仲裁→冻结 truth 59→R188 实际 59/59 全12字段、独立审计 17/17（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§112 下一轮=按捕获顺序处理 `p001-s04`（prefix008）。**本段完成项**：R188 实捕裁图生成中性5PNG→两名独立子代理只读中性图盲读（A=60、B=59；唯一差为 A 把 m3 c1 平边实心方块计作额外 D4）→第三独立中性像素仲裁（m2 c1 是普通 C4 头带短平帽，不是两枚头；m3 c1 平边实心方块按既有政策不计音符/休止；m3 八列每列两枚普通 A3，共 16 枚）→扣除该 D4 后 A 与 B 规范序列逐字段完全相同→用 B 的 59 个普通符头冻结 truth→对 R188 最终包真实 15 页实捕的 p001-s04 响应独立评分 **59/59 全12字段、缺0多0、字段错配 {}**→独立审计 17/17。本段无需产品源码改动、无需重建/重放；未改权重/params/阈值/契约/冻结 truth，未按产品输出倒改真值。

### 113.1 中性图、双盲与第三像素仲裁

- **中性输入**：R188 实捕 `artifacts/after-slice106/app-request-capture-r188/008-p001-s04.crop.png` SHA **`c33316570c869ce05f3da649edf4384f7599fc1a86acb1647ff4197c4af80619`**；[`prepare_d053_slice107_neutral.py`](prepare_d053_slice107_neutral.py) 只做 RGB+2x Lanczos/交叠裁切生成[neutral p001-s04](artifacts/after-slice107/neutral/p001-s04/) 5 PNG，原图2364×281，metadata SHA `ee28176c18a934938733c23af360039909d1faebd6883ed1811a50ea0b63e961`，whole-original SHA `62cd4f2ad543d331225a2cfae4f53d9ec00cca912701ffc9015e372a6e615d0d`。没有标注或识别器文本。
- **双盲独立读**：A[blind-a](artifacts/after-slice107/blind/blind-a-p001-s04.json)（SHA `7c8b541c…74fe`，60事件）与 B[blind-b](artifacts/after-slice107/blind/blind-b-p001-s04.json)（SHA `0a35b27e…970e`，59事件）均只读上述5PNG+metadata，源文件未改。两者对全部事件及字段一致，唯一差为 **A 多计 m3 col1 平边实心矩形为 D4**（A 该列3事件、B该列2个A3）。m2 col1 两者均为 C4+A3（B把上方扁块列为排除项；A未把其当额外音，C4头仍在）。A也可视作对矮扁块有疑，但两读均确认 m1=16、m2=16、m4=11。
- **第三独立像素仲裁**：[`arbitration-p001-s04-squares.json`](artifacts/after-slice107/arbitration-p001-s04-squares.json) SHA **`9f2d1149af8e57cb18cd4f2c202267895c934d7976d578a9ab002987059025c3`**。只读 p001-s04 中性图，不读任何盲读/识别输出/历史。逐行测量：
  - m2 c1 上方扁块 T128 bbox [744,176,761,183] 18×8、area116，行宽 [5,12,15,16,16,16,18,18]，平顶/平台、无凸圆顶；其下是普通圆润 C4 主体（y184–195）。结论 **只有1个普通 C4 头 + 融合平帽，不是 D4+C4；和弦 C4+A3，2枚普通头**。之前 §112 对同 m2 c1 的跨系统仲裁也判1个C4头+平帽，与本次独立一致。
  - m3 c1 平边矩形 T128 bbox [1278,176,1293,185] 16×10、area142，行宽 [6,13,15,15,15,15,15,16,16,16]，轴对齐平顶/直侧、无圆凸轮廓，无自身符干/符尾；既非普通 D4 符头也非标准休止符。按既有 flat-solid square 政策 **从 pitched events 与 rests 均排除**，不猜演奏技法。
  - m3 八列每列有 **2个普通圆润 A3 头**并排，同加线高度、共一根向上符干；配对列组双梁 x1281–1479 与 x1544–1737。m3 共 **16个普通头**；查询列普通头合计18（m2c1 2 + m3 16）。两 A3 均按同声部 chord members 记 voice1；不记 shared_notehead。
- **比较/冻结**：[`compare_d053_slice107_blind.py`](compare_d053_slice107_blind.py) 输出[blind-comparison](artifacts/after-slice107/blind-comparison-p001-s04.json) SHA `5ffb9db9af9039503dd46c9fa33ef5c5f3e66a40aad78adcf9dccc7496d8c330`：A-only=1（m3c1 D4），B-only=0；**A减去该1个D4后与B规范序列59逐字段相同**（measure,column,kind,step,alter,octave,type,dots,duration,onset,voice,grace,tuplet,shared_notehead）。固定未改truth[`truth-p001-s04-visible-full.json`](truth-p001-s04-visible-full.json) SHA **`7843524d93fd64b1c1cf72173b2bf62f9500d4c6c8011a9379ed1ce83dbfc31e`**（由[`freeze_d053_slice107_p001s04_truth.py`](freeze_d053_slice107_p001s04_truth.py)构建，不改盲读源）：
  - **59 事件**，小节 [16,16,16,11]，全note、0 visible_rests、0 grace、0 dots、0 tuplet、0 alter；type {16th:56,eighth:2,half:1}；voice {1:58,2:1}；2 excluded flat blocks（m2c1帽、m3c1矩形）。
  - m1：8列各 D4+A3 两个16th，onset 0,1/4,1/2,3/4,1,5/4,3/2,7/4，均 voice1、duration1/4；m2：8列 top C4,C4,C4,C4,D4,D4,C4,C4 + 底A3，同节奏/voice1；m3：8列每列两个A3同onset/duration1/4/voice1；m4：voice1为 A5+E5 eighth at0、A5+E5 16th at1/2与3/4、C6,D6,D6,C6 16th at1,5/4,3/2,7/4；voice2为 A3 half at0 duration2（独立向下符干）。每小节每声部总时值=2 quarters。
  - 不判定的：印刷拍号/调号（图中无，2/4仅由时值推导）、tie/slur、方块技法含义、滑音/击勾弦标记含义、其它系统/页。无人工签名。

### 113.2 R188 实际评分与边界

- **真实源**：使用 R188 最终 release 在全新空模拟器真实15页整本中实际捕获的 [`008-p001-s04.response.raw.json`](artifacts/after-slice106/app-request-capture-r188/008-p001-s04.response.raw.json) SHA `0880dd27…5f05`；line_result SHA **`6855ecbac639d6b48a5af9065395b2760d4c18bff9d05229946a9c00c34ddd08`**。identity source **`5a51eb3abc37d6477408fdf3c582539959b11a1838ce2d1e2889c28d1387db5b`**、weights `0d62838e…22cd`、params `20a813f4…9b55`、device cpu 均和 R188 最终包一致；本段没有改产品或重建。
- **评分**：[`score_d053_p001s04_slice107.py`](score_d053_p001s04_slice107.py) 输出[score-p001-s04-R188-actual.json](artifacts/after-slice107/score-p001-s04-R188-actual.json) SHA `c647f17b…0205`；严格按 `(measure, voice, kind)` 印刷序对齐，truth59/observed59、**all_12_fields_exact 59/59**、all_8_semantic 59/59、pitch 59/59、缺0多0、`field_mismatch_counts={}`；observed小节[16,16,16,11]，voice1四小节均2 quarters、voice2仅m4=2 quarters。字段包括 measure/kind/type/duration/dots/onset/voice/grace/tuplet/step/alter/octave；不把测试只比部分字段算作全对。
- **独立审计**：[`audit_d053_slice107_p001s04_truth.py`](audit_d053_slice107_p001s04_truth.py) **17/17通过**（[报告](artifacts/after-slice107/audit-r188-p001s04-blind-truth-and-score.json) SHA **`8b5947acdb12f1085d3e52ca9683f2c75eda9a7aaf70bd85f50219b5b9567835`**）。不导入 prepare/compare/freeze/score 模块；重读hash、中性像素重测m2/m3行宽、核对A/B唯一差与扣除后规范序列、仲裁结论、truth59结构与时值、R188响应身份/line hash、并独立重排12字段59/59；确认本段无产品源码改动、无重建。标记 `D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。
- **覆盖**：冻结truth **35/63系统、2052/3226事件**（新增 p001-s04 1系统59事件）；独立书写音高+节奏/声部 **25系统1406事件**（新增59）；余 **28系统1174事件**。整本全字段严格>99%仍未达，G-A未达；G-B无本次新实测，仍只用既有R188模拟器诊断且不作验收；未上真实iPad。D-053唯一running、未验收，公开队列50不动，不开始#06；本段新登记独立缺陷0。

**下一轮计划项（只继续 D-053）**：按捕获顺序下一未冻结系统 **`p002-s01`（prefix009）** 中性5PNG→两名独立盲读→必要第三独立像素/记谱仲裁→冻结truth→对R188当前实际实捕评分；其既有未核外溢或任何新差异只按独立真值和通用根因处理，不凭产品输出倒改truth；不开始#06、不宣称D-053/G-A/G-B/iPad通过。

## 114. 第一百零九段：p002-s01 中性双盲→独立像素/记谱仲裁→冻结truth 49→R188实际49/49全12字段、独立审计19/19（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§113 下一轮=按捕获顺序处理 `p002-s01`（prefix009）。**本段完成项**：R188真实实捕裁图生成中性5PNG→两名独立子代理仅读中性图盲读（A=49、B=49；45事件逐字段一致，仅4个共享低音A3的voice2时值有差：A记half/2以凑小节闭合，B按实心符头+无尾下符干记quarter/1）→第三独立中性像素/记谱仲裁（四小节低音头核心55/55像素<128、内部白孔0，无旗无附点，四小节beat-2下声部区域0墨，全图无休止符；可见书写时值为quarter/1，不能为了闭合改half/2，所缺1个四分音符保持未决）→采用仲裁后的B规范序列冻结truth 49事件→对R188真实15页整本实际实捕p002-s01响应独立评分 **49/49全12字段**→独立审计19/19。本段无需产品源码改动、无需重建/重放；未改权重/params/阈值/契约/冻结truth，未按产品输出倒改真值。

### 114.1 中性输入、双盲与第三独立仲裁

- **中性输入**：R188实际实捕 `artifacts/after-slice106/app-request-capture-r188/009-p002-s01.crop.png` SHA **`9173ca100dd700c97b0b4b0ca477d740907a31d9db5a42ff3b24f14e13afd9d1`**；[`prepare_d053_slice108_neutral.py`](prepare_d053_slice108_neutral.py) 只做RGB+2x Lanczos/交叠裁切生成[neutral p002-s01](artifacts/after-slice108/neutral/p002-s01/) 5 PNG，原图2364×312，metadata SHA **`e06e6517bfffee3fb6f59f3a86de33278c33abdf461698edf2f17a71e79d9d1d`**，whole-original SHA **`8a097b4321e4d3c34a936ebdef2e0eb76b22e098658bd4b588a8773c4f779f62`**；5 PNG SHA全部与metadata一致，无标注或识别器文本。
- **双盲独立读**：A[blind-a](artifacts/after-slice108/blind/blind-a-p002-s01.json) SHA **`c8c460b4237fbd2f1620b967c374e86f742cd41a9e11512ae80989ecced15481`**（49事件）；B[blind-b](artifacts/after-slice108/blind/blind-b-p002-s01.json) SHA **`ccb15fac659a597f0d3394f491051ab8bc16216b77affef0dbfe3f4d5d951a31`**（49事件）。两读均只读中性5PNG+metadata；全部音高、小节/列序、onset、voice、voice1节奏和shared位置字段逐项一致，**唯一差异为第2/13/26/38事件（各小节首列共享A3的voice2）**：A写`half/2`并明确承认符头为实心，是用小节闭合倒推；B写`quarter/1`，并保留voice2每小节少1个四分音符的未决。
- **第三独立像素/记谱仲裁**：[`arbitration-p002-s01-voice2.json`](artifacts/after-slice108/arbitration-p002-s01-voice2.json) SHA **`a35ed532cb68f68f81ddd5fd5423aa7b80bd93fd8779789feedb99352bdfb03e`**。只读同一中性5PNG+metadata，不读任何盲读/识别输出/历史。逐小节测得低音A3共享符头内部核心（y233–237、每小节11列）**55/55像素灰度<128**，核心最大灰度依次43/61/42/51，内部白孔0；向下符干均普通直干，无旗区像素<220、无附点，末端y≈283–285；四小节beat-2下声部窗（y≥205）<220像素均0，全图经连通域清点无休止符、无第二下声部符头、无空心二分头。结论：**实心符头+无尾下符干=quarter/1（可见书写时值），half必须空心故像素排除**；voice1独立按符梁合计2.0四分长，但voice2仅写1.0，不能以小节算术把它改half；缺失1.0个四分长度保留未决，不补休止。无人工签名。
- **比较/冻结**：[`compare_d053_slice108_blind.py`](compare_d053_slice108_blind.py) 输出[blind-comparison](artifacts/after-slice108/blind-comparison-p002-s01.json) SHA **`97d7e652c4d010f90b4c92d95e5474c98968434b030f12e362b974516508718b`**：两读49事件，恰4处voice2 type/duration差；采用仲裁后49事件规范序列一致。固定未改truth [`truth-p002-s01-visible-full.json`](truth-p002-s01-visible-full.json) SHA **`336c5e5eb828fe6e097e432bc7269934e5382d75db71d7f34e7208beaeb9f86e`**（由[`freeze_d053_slice108_p002s01_truth.py`](freeze_d053_slice108_p002s01_truth.py)构建，不改盲读源）：
  - **49事件**，小节 `[11,13,12,13]`，32列；全note、0休止、0 grace、0 dots、0 tuplet、0 alter、0排除字形；type `{16th:34,32nd:6,eighth:5,quarter:4}`；voice `{1:45,2:4}`；`shared_notehead`事件8个=4对（各小节首列voice1 A3 16th/1/4与voice2 A3 quarter/1共用一个实心符头，x同）。
  - m1 voice1（onset0起）：A3 16th；A5+E5 16ths at1/4、1/2；B5 16th at3/4；A5 16th at1；B5 32nd at5/4；A5 32nd at11/8；G5 eighth at3/2。m2：A3；A5+E5 16ths at1/4、1/2、3/4；G5 16th at1；A5 16th at5/4；A5 32nd at3/2；G5 32nd at13/8；D5 16th at7/4。m3：A3；E5+C5 16ths at1/4、1/2、3/4；E5+C5 eighth at1；G5+C5 eighth at3/2。m4：A3；A5+E5 16ths at1/4、1/2；C6+E5 16th at3/4；D6 16th at1；E6 16th at5/4；E6 32nd at3/2；D6 32nd at13/8；C6 16th at7/4。voice2四小节均只有首列A3 quarter/1/onset0/shared，**可见时值总量1，缺少1，保持未决**；不补half或rest。
  - 印刷拍号/调号不可见、不认定；印刷小节号读作“29”。不裁定tie/slur（可见5条候选弧线）、两条浅灰直斜线的技法含义、voice2缺失原因、其他页/系统。

### 114.2 R188实际评分、审计与边界

- **真实源**：使用R188最终release在全新空模拟器真实15页整本中实际捕获的 [`009-p002-s01.response.raw.json`](artifacts/after-slice106/app-request-capture-r188/009-p002-s01.response.raw.json) SHA **`a8e16578cbb2429034b7c5340cf5c92944bf0793ce3db3044f4dac089c7e437a`**；line_result SHA **`478fcd8e48099e0b44c1e45cc880a4fbb0319cd3ce31da186ec1334b55b309cc`**；identity source `5a51eb3abc37d6477408fdf3c582539959b11a1838ce2d1e2889c28d1387db5b`、weights `0d62838e…22cd`、params `20a813f4…9b55`、device cpu，与R188最终包一致；本段没有改产品、未重建或重放。
- **评分**：[`score_d053_p002s01_slice108.py`](score_d053_p002s01_slice108.py) 输出[score-p002-s01-R188-actual.json](artifacts/after-slice108/score-p002-s01-R188-actual.json) SHA **`251d047cb559c1d991c51193077a243f2e77374af2001111c111865745166a0b`**。严格按 `(measure,voice,kind)` 印刷序对齐：truth49/observed49、**all_12_fields_exact 49/49**、all_8_semantic 49/49、pitch 49/49、缺0多0、`field_mismatch_counts={}`；observed小节[11,13,12,13]；voice1各小节可见总时值2、voice2均1（与truth一致，不把未闭合说成闭合）。不把只比部分字段或只冻结visible note当整本通过。
- **独立审计**：[`audit_d053_slice108_p002s01_truth.py`](audit_d053_slice108_p002s01_truth.py) **19/19通过**（[报告](artifacts/after-slice108/audit-r188-p002s01-blind-truth-and-score.json) SHA **`144666b26594125c4a2974c799a1dafb8ed371514b5ca67ecd418ffe28b974a8`**）。不导入prepare/compare/freeze/score模块；重读全部hash、独立识别四小节低音核心55/55暗像素与最大灰度、下符干/无旗/四beat-2窗0墨，核对A/B唯一4处差、仲裁quarter/1、truth49结构/8共享事件/voice2缺1、响应身份/line hash，并独立重排49×12字段。未改源码、未重建成品，标记 `D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。
- **覆盖**：冻结truth **36/63系统、2101/3226事件**（新增p002-s01 1系统49事件）；独立书写音高+节奏/声部 **26系统1455事件**；余 **27系统1125事件**。整本全字段严格>99%未达、G-A未达；G-B本次无新实测，仅沿用既有R188模拟器诊断且不作验收；未上真实iPad。D-053唯一running、未验收，公开队列50不动，不开始#06；本段新登记独立缺陷0。

**下一轮计划项（只继续 D-053）**：按捕获顺序下一未冻结系统 **`p002-s02`（prefix010）** 中性5PNG→两名独立盲读→必要第三独立像素/记谱仲裁→冻结truth→对R188当前实际实捕评分；其既有未核外溢或任何新差异只按独立真值和通用根因处理，不凭产品输出倒改truth；不开始#06、不宣称D-053/G-A/G-B/iPad通过。

## 115. 第一百一十段：p002-s02 中性双盲→全字段一致→冻结truth38→R188实捕38/38全12字段、独立审计20/20（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§114 下一轮=按捕获顺序处理 `p002-s02`（prefix010）。**本段完成项**：R188真实实捕裁图生成中性5PNG→两名独立子代理只读中性图盲读（A=38、B=38；把全音符分数的时值/onset 换算为四分音符拍，并归一标准音符类型同义词后，14个盲读字段38/38完全一致、零实质差异）→无需第三仲裁→冻结truth 38→对R188真实15页整本实际实捕 p002-s02 响应独立评分 **38/38全12字段**→独立审计20/20。本段没有改产品源码、权重、params、阈值、契约或truth，没有重建/重放；新登记独立缺陷0。

### 115.1 中性输入、双盲与规范化比较

- **中性输入**：R188 实捕 [`010-p002-s02.crop.png`](artifacts/after-slice106/app-request-capture-r188/010-p002-s02.crop.png) SHA **`6f5ae3b8e59145395c2c04880d87ac6ffd34a07ba922dee8f9babe5fb7219e11`**；[`prepare_d053_slice109_neutral.py`](prepare_d053_slice109_neutral.py) 只做 RGB 转换与2x Lanczos/交叠裁切，生成 [neutral p002-s02](artifacts/after-slice109/neutral/p002-s02/) 5 PNG；原图2364×303，metadata SHA **`3b6c8bdc4eb2deccc6510c0a22bb9aa58fca92d57f01433904fff9d5dea38c29`**，whole-original SHA **`0dfcb3f058d150456e1bdf3513ee1a411eca45426ed9c894f71b7d76af01f46b`**；5 PNG 全部与 metadata 一致，无标注或识别器文本。
- **双盲独立读**：A[`blind-a-p002-s02.json`](artifacts/after-slice109/blind/blind-a-p002-s02.json) SHA **`c3c6deb09695ce245c05d9a8c9f3c2c74bd34c3f12c0c74b5a4cf938694f804f`**（38事件）；B[`blind-b-p002-s02.json`](artifacts/after-slice109/blind/blind-b-p002-s02.json) SHA **`7323d3e9478b2c67cafa2737280e1809e1476152546c5d55adc908f782fa62a9`**（38事件）。两人均只读指定5PNG+metadata，未读出任何识别器输出。两者均读到3小节，[12,13,13]；voice1=35、voice2=3；每小节首列共享实心A3：voice1 16th/1/4、voice2 quarter/1，共6个shared事件=3对。voice1每小节可见时值总量2个四分音符；voice2每小节仅有一个可见四分音符，缺1个四分音符保持未决，不补half或rest。
- **规范化比较**：[`compare_d053_slice109_blind.py`](compare_d053_slice109_blind.py) 输出[blind-comparison-p002-s02.json](artifacts/after-slice109/blind-comparison-p002-s02.json) SHA **`cff7adea516b012cdcfa768bbf9602f7c3d4675341b20418d01dfba4c049180a`**。两名读者都用全音符分数记录duration/onset，但A写`16th/32nd`、B写`sixteenth/thirty-second`（34个纯词汇差异）；将时值/onset统一乘以4成四分音符拍、把标准类型名归一后，**14个字段38/38完全一致，实质差异0**；最大x_pixel差2.0px。未用第三仲裁（无需），未修改任何盲读源。另共同识别2条slur：m1 B5→A5、m2 D6→B5；共同排除 m2 D6 旁1条不明浅斜笔画（无独立符头/符干/符尾，不计音符/休止/grace，也不裁定技法含义）。这些非计分标记不改变38个计分事件。
- **冻结 truth**：[`truth-p002-s02-visible-full.json`](truth-p002-s02-visible-full.json) SHA **`f7a2a1d5e9ee5250fc9a3dce7bf3b5430af550e97f8e44d2afe9ce8221d2a50f`**。38事件；小节[12,13,13]；25列；voice1 35/voice2 3；type 16th30/32nd4/eighth1/quarter3；0休止、0 grace、0 dots、0 tuplet、0 alter；6个shared事件=3对；voice1每小节合计2，voice2每小节可见1、缺1保持未决；printed meter/key 图内不可见、不认定；不裁定tie/slur、斜笔画技法、voice2缺1原因或其他系统/页。无人工签名。
- 本段具体读法（四分音符拍）：m1为共享A3 16th；A5+E5 16ths at1/4,1/2；B5+E5 16th at3/4；A5 16th at1；B5 32nd at5/4；A5 32nd at11/8；G5 eighth at3/2。m2为共享A3 16th；D6+G5 16ths at1/4,1/2,3/4；D6 32nd at1；B5 32nd at9/8；A5,G5,E5 16ths at5/4,3/2,7/4。m3为共享A3 16th；A5+E5 16ths at1/4,1/2,3/4,1；D5,E5,G5 16ths at5/4,3/2,7/4。每小节首列另有共享A3 quarter voice2 at0。

### 115.2 R188实际评分、审计与边界

- **真实源**：R188最终release在全新空模拟器真实15页整本中实际捕获的 [`010-p002-s02.response.raw.json`](artifacts/after-slice106/app-request-capture-r188/010-p002-s02.response.raw.json) SHA **`d89d89731f5bc53aee4743e275908a647f762ad886aab96fe1ccd2219c721bb0`**；line_result SHA **`5e020e7db2bbe6f1d60c3e3761f7f01b3c7cf031d5d205c438dfff120c04de1c`**；identity source `5a51eb3a…db5b`、weights `0d62838e…22cd`、params `20a813f4…9b55`、device cpu，与R188一致；本段没有改产品、未重建或重放。
- **评分**：[`score_d053_p002s02_slice109.py`](score_d053_p002s02_slice109.py) 输出[score-p002-s02-R188-actual.json](artifacts/after-slice109/score-p002-s02-R188-actual.json) SHA **`aa799247609fcd0dc973a4fdefeabaa7053f573f033515fec68e5809a9cfd457`**。严格按 `(measure,voice,kind)` 印刷序对齐：truth38/observed38、**all_12_fields_exact 38/38**、all_8_semantic 38/38、pitch 38/38、缺0多0、`field_mismatch_counts={}`；observed小节[12,13,13]，voice1三小节各闭2、voice2各1（与truth一致，不把未闭合说成闭合）。
- **独立审计**：[`audit_d053_slice109_p002s02_truth.py`](audit_d053_slice109_p002s02_truth.py) **20/20通过**（[报告](artifacts/after-slice109/audit-r188-p002s02-blind-truth-and-score.json) SHA **`5cc517ffe95a11a63370cf17c608234e81d7f4bab3a509df2b609ec8058e821d`**）。不导入 prepare/compare/freeze/score 模块；重读全部哈希、独立把两盲读规范后比较为0实质差异、重算truth每个字段、重测三枚共享低音A3核心40/40像素<128（最大灰度<128）、三条向下无旗连续符干及右侧低音区0墨、重排38×12字段并核对响应身份/line hash。报告标记 `D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。
- **覆盖**：冻结truth **37/63系统、2139/3226事件**（新增p002-s02 1系统38事件）；联合独立书写音高+节奏/声部 **27系统1493事件**；余 **26系统1087事件**。整本全字段严格>99%仍未达、G-A未达；G-B本次无新实测，仅沿用既有R188模拟器诊断且不作验收；未上真实iPad。D-053唯一running、未验收，公开队列50不动，不开始#06；本段新登记独立缺陷0。

**下一轮计划项（只继续 D-053）**：按捕获顺序下一未冻结系统 **`p002-s03`（prefix011）** 中性5PNG→两名独立盲读→必要第三独立像素/记谱仲裁→冻结truth→对R188当前实际实捕评分；其既有未核外溢或任何新差异只按独立真值和通用根因处理，不凭产品输出倒改truth；不开始#06、不宣称D-053/G-A/G-B/iPad通过。


## 116. 第一百一十一段：p002-s03 中性双盲→98实体符头一致、A3共享符头独立像素仲裁→冻结truth100→R188实捕100/100全12字段、独立审计19/19（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§115 下一轮=按捕获顺序处理 `p002-s03`（prefix011）。**本段完成项**：R188真实15页整本实捕裁图生成中性5PNG→两名独立子代理只读中性图盲读（A=100记谱声部事件、B=98；两者对98个独立实体符头的音高、时值/onset、列、类型全部一致；唯一实质分歧是每小节首列低A3是否同时属于上声部三连音）→第三独立子代理只读同一中性像素与两份盲读做像素仲裁，确证A3右侧上向符干从实心符头连续接入三梁三连音组、左侧另有独立下向无尾四分符干，采用A的**100记谱声部事件/98物理符头**→冻结truth100→对R188真实15页整本实际实捕p002-s03响应独立评分**100/100全12字段**→独立审计**19/19**。本段没有改产品源码、权重、params、阈值、契约或truth，没有重建/重放；新登记独立缺陷0。

### 116.1 中性输入、双盲、像素仲裁与冻结truth

- **中性输入**：R188实捕[`011-p002-s03.crop.png`](artifacts/after-slice106/app-request-capture-r188/011-p002-s03.crop.png) SHA **`a0999dcf0f47e36241e97123ec95d1c6ca31f62f4b9ca82cc5aa155cf65b1f40`**；[`prepare_d053_slice110_neutral.py`](prepare_d053_slice110_neutral.py) 只做RGB转换与2x Lanczos/交叠裁切，生成 [neutral p002-s03](artifacts/after-slice110/neutral/p002-s03/) 5 PNG；原图2364×317，metadata SHA **`e3902f44cd5e169db89a4bc6a713784bf948131d8d7e6a5d3f3e29a74dc6deae`**，whole-original SHA **`fe03ff1298c20f6e6ed71dce24347b67e9446ebdd213588f28d004cdbf952d3b`**；5 PNG全部与metadata一致，无标注或识别器文本。
- **双盲独立读**：A[`blind-a-p002-s03.json`](artifacts/after-slice110/blind/blind-a-p002-s03.json) SHA **`4d395e4dcac297fdb96b4951de2c96297d2555989ccd6853d380fe92f4dd61c5`**（100条记谱声部事件；每小节50，upper49/lower1；98物理符头，其中2个A3实体各计upper/lower两条，共4条shared事件）；B[`blind-b-p002-s03.json`](artifacts/after-slice110/blind/blind-b-p002-s03.json) SHA **`cbf867ac2691796e9d59a83766e6765a1ba8c6f59196ba2815128ed390b4c85c`**（98条；每小节49，voice1 48/voice2 1；也数到98物理符头，但把首列A3只当voice2 quarter、shared=false）。两人均读到2小节、24列/小节、8组三连音/小节、每组3列3梁32nd/3:2、每列上声部2个实体头；音高顺序一致：m1列1–9 C6+E5、10–12 B5+D5、13–18 A5+D5、19–24 G5+D5；m2列1–9 C6+E5、10–12 B5+D5、13–18 A5+D5、19–24 C6+G5。都未见拍号/调号，未裁定其不存在，未见rest/grace/dot/tie/slur/alter，两个浅灰底缘斑块不当事件。
- **规范化比较**：[`compare_d053_slice110_blind.py`](compare_d053_slice110_blind.py) 输出[blind-comparison-p002-s03.json](artifacts/after-slice110/blind-comparison-p002-s03.json) SHA **`fac8778571d82ee4726095ffabcfee2e69c0fccbcc40968169d772c403f792b1`**。A独有2条upper A3事件（各小节第1列rank3、32nd/全音符时值1/48→四分拍1/12、onset0、3:2、shared=true）；除去这两条后与B按98实体符头逐项对齐：除shared标志的2处差（A true/B false）外，所有pitch/type/duration/onset/column/voice等非shared字段**98/98一致**，最大x_pixel差2.5px。A/B盲读源均未改。
- **第三独立像素仲裁**：[`arbiter-p002-s03.json`](artifacts/after-slice110/arbiter-p002-s03.json) SHA **`c5d5649237eaf9fbf0cdf7e7afb322aea634098866b17254d29d45d58fe4bad5`**，只读同一中性5PNG+metadata及两份盲读，未读识别器/历史真值。两小节首列A3均测得：实心符头右缘x≈192–195（m1）/1317–1319（m2）的**上向符干从三梁连续到符头**（y≈59–242/58–242），左侧x≈172–175/1297–1299另有**下向无旗符干到y≈289–291**；2x图复核。结论：A3同一实体同时是voice1三连音首个三音组（C6/E5/A3）的第三音与voice2四分音符，`shared_notehead=true`；B的98是物理符头数、非记谱声部事件总数，漏计每小节一条voice1共享A3且shared标志错误。A的100记谱事件/98物理符头口径被采纳；物理头数与事件数不矛盾。
- **冻结truth**：[`truth-p002-s03-visible-full.json`](truth-p002-s03-visible-full.json) SHA **`639fc453a8758d1274b163b370d509850fce3d0feb83bdcec6a36f10f20db0d5`**，由[`freeze_d053_slice110_p002s03_truth.py`](freeze_d053_slice110_p002s03_truth.py)从A经仲裁的字段构建。**100条记谱声部事件**，小节[50,50]，48列；voice1 98/voice2 2；type 32nd98/quarter2；98个3:2 tuplet；4条shared事件=2个共享实体A3；0休止/0 grace/0 dots/0 alter。每小节voice1为24个三连音列（每列C/E双音，除首列另含A3），24个不同onset各1/12四分拍合计**2个四分长**；voice2仅首列A3 quarter/1合计1个四分长，未闭合原因和是否缺音未裁；不把声部时长和当拍号或补rest。印刷小节号读作“36”；印刷拍号/调号图内不可见、不认定；不裁定tie/slur、其他系统/页；无人工签名。
- **读法明细**：m1为8组三连音×3列，音高对依次 C6+E5×9、B5+D5×3、A5+D5×6、G5+D5×6，首列A3为voice1共享32nd且voice2 quarter；m2同节奏，音高对依次 C6+E5×9、B5+D5×3、A5+D5×6、C6+G5×6，首列A3同样共享。上声部所有列onset=0,1/12,2/12,…,23/12四分拍（各列3:2 duration 1/12）；A3 voice2 onset0 quarter/1。

### 116.2 R188实际评分、审计与边界

- **真实源**：R188最终release在全新空模拟器真实15页整本中实际捕获的 [`011-p002-s03.response.raw.json`](artifacts/after-slice106/app-request-capture-r188/011-p002-s03.response.raw.json) SHA **`d5be438668d3524e4e524cd7237d92b7df54f964125d3b338ffb5414fe17b024`**；line_result SHA **`60ccba93069478cc77def2b4210e386d54c529476d6271a63b9874fb1a604877`**；identity source `5a51eb3abc37d6477408fdf3c582539959b11a1838ce2d1e2889c28d1387db5b`、weights `0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd`、params `20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55`、device cpu，与R188最终包一致；本段没有改产品、未重建或重放。
- **评分**：[`score_d053_p002s03_slice110.py`](score_d053_p002s03_slice110.py) 输出[score-p002-s03-R188-actual.json](artifacts/after-slice110/score-p002-s03-R188-actual.json) SHA **`9d93a1957781f346a5d94576497e0fb2cd2503c46277fced267852329f77b21d`**。严格按 `(measure,voice,kind)` 印刷序对齐：truth100/observed100、**all_12_fields_exact 100/100**、all_8_semantic 100/100、pitch 100/100、缺0多0、`field_mismatch_counts={}`；observed小节[50,50]，voice1两小节各49事件/时钟2、voice2各1事件/时钟1（与truth一致，不把未闭合说成闭合）。
- **独立审计**：[`audit_d053_slice110_p002s03_truth.py`](audit_d053_slice110_p002s03_truth.py) **19/19通过**（[报告](artifacts/after-slice110/audit-r188-p002s03-blind-arbiter-truth-and-score.json) SHA **`43cdf0e78a9dacef12489c3109056a66039ae67dd65ae88194150b8aff91ae98`**）。不导入prepare/compare/freeze/score模块；重读全部hash、独立重测两小节A3右向上符干连续到三梁及左向下符干、核对A/B在98实体头上的唯一2处shared差与A的2条额外voice1事件，重算truth每个字段、100×12字段及观察时值时钟，核对响应身份/line hash。报告标记 `D053_running_not_accepted=true`、`acceptance_claimed_for_D053=false`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`。
- **覆盖**：冻结truth **38/63系统、2239/3226事件**（新增p002-s03 1系统100事件）；联合独立书写音高+节奏/声部 **28系统1593事件**；余 **25系统987事件**。整本全字段严格>99%仍未达、G-A未达；G-B本次无新实测，仅沿用既有R188模拟器诊断且不作验收；未上真实iPad。D-053唯一running、未验收，公开队列50不动，不开始#06；本段新登记独立缺陷0。

**下一轮计划项（只继续 D-053）**：按捕获顺序下一未冻结系统 **`p002-s04`（prefix012）** 中性5PNG→两名独立盲读→必要第三独立像素/记谱仲裁→冻结truth→对R188当前实际实捕评分；其既有未核外溢或任何新差异只按独立真值和通用根因处理，不凭产品输出倒改truth；不开始#06、不宣称D-053/G-A/G-B/iPad通过。

## 117. 第一百一十二段：p002-s04 中性双盲 76/76 全字段一致→冻结 truth76→R188 实捕仅 49/76（m1 全对、m2 缺休止且三连音/声部错）→独立审计 18/18（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§116 下一轮=按捕获顺序处理 `p002-s04`（prefix012）。**本段完成项**：R188 真实 15 页整本实捕裁图生成中性 5PNG→两名独立子代理只读中性图盲读（A=76、B=76；13 个比较字段 76/76 完全一致，零差异）→无需第三仲裁→冻结 truth76→对 R188 真实 15 页整本实际实捕 `p002-s04` 响应独立评分，暴露真实缺口：**49/76 全 12 字段**（m1 49/49 全对；m2 的 26 条观测无一全 12 字段匹配，truth 为 27）→独立审计 **18/18**。本段没有改产品源码、权重、params、阈值、契约或 truth，没有重建/重放；新登记独立缺陷 0。

### 117.1 中性输入、双盲、无仲裁与冻结 truth

- **中性输入**：R188 实捕 [`012-p002-s04.crop.png`](artifacts/after-slice106/app-request-capture-r188/012-p002-s04.crop.png) SHA **`aaa7d4082ac41c32df0fddcbd62e3c33f6be02a81698c488a0b6120a2579cb2d`**；[`prepare_d053_slice111_neutral.py`](prepare_d053_slice111_neutral.py) 只做 RGB 转换与 2x Lanczos/交叠裁切，生成 [neutral p002-s04](artifacts/after-slice111/neutral/p002-s04/) 5 PNG；原图 2364×293，metadata SHA **`388c28ab0230d072514042205cb13bde3f276e658738724616e73ac79f14a4ad`**，whole-original SHA **`64dbed8265485e38e803128b1d11b19ce6a981f33f408869f306c31324d64ad5`**；5 PNG 全部与 metadata 一致，无标注或识别器文本。
- **双盲独立读**：A[`blind-a-p002-s04.json`](artifacts/after-slice111/blind/blind-a-p002-s04.json) SHA **`dbd8694ea9e9c6ef2205b649b9c8f8597c79d1b5684519b28420fc2f3f161b9f`**；B[`blind-b-p002-s04.json`](artifacts/after-slice111/blind/blind-b-p002-s04.json) SHA **`0429b590201e39bfd5073c4e8a0ea7271eafa9c28317b9295898ea53d8f1d584`**。两人均只读指定 5PNG+metadata，各得 **76 个记谱声部事件 = 75 个音头 + 1 个休止**；小节 **[49,27]**；voice1 74 / voice2 2；type `{32nd:72, half:2, quarter:2}`；0 shared，0 grace，0 dot，0 alter。两人均读到 2 小节、12 组三连音（m1 8 组、m2 4 组；每组 3 列、每列 2 个共干音头、三梁 32nd/3:2）、m1 低声部 D4 二分音符、m2 低声部低置二分休止符，以及 m2 末尾 E6→E6、G5→G5 两条 tie；0 slur。两人均明示未印拍号/调号，不认定拍号、调号、tie/slur 的额外语义或裁切外的内容。
- **规范化比较**：[`compare_d053_slice111_blind.py`](compare_d053_slice111_blind.py) 输出 [blind-comparison-p002-s04.json](artifacts/after-slice111/blind-comparison-p002-s04.json) SHA **`ca1bff0e9b8d8cd952f4ce54a665bf6f521a8c8a59082d3bb587046f84635c54`**。两读均用全音符分数记 duration/onset；统一换算为四分音符拍并归一同义 type 后，**13 个字段 76/76 完全一致、字段差 0**，最大 x_pixel 差 1.5px。无第三仲裁（无分歧）；未修改任何盲读源。
- **冻结 truth**：[`truth-p002-s04-visible-full.json`](truth-p002-s04-visible-full.json) SHA **`e621d791672c76347f91a123316547bbb6707c1bcd94b949cce2f77255d831c7`**，由 [`freeze_d053_slice111_p002s04_truth.py`](freeze_d053_slice111_p002s04_truth.py) 仅从 A/B 与比较记录构建。**76 事件**；小节 [49,27]；37 列；voice1 74 / voice2 2；type 32nd72 / half2 / quarter2；visible_rests=1（m2 低声部 half rest / duration2 / onset0）；72 个 3:2 tuplet；0 shared；0 grace；0 dots；0 alter。打印系统号“38”仅作可见标签。每小节每声部可见时值均合计 2 个四分音符（m1 上/下与 m2 上/下各为 2）；不把该和当作印刷拍号；未补图上没有的音/休止。
  - m1：24 列、8 组三连音；每列上声部双音（高音 D6×9，随后 E6×3、C6×3、D6×3、C6×3、D6×3；低音均 G5）为 32nd/1/12/3:2，onset 0,1/12,…,23/12；m1 列 1 另有 lower D4 half duration2 onset0。m2：12 列、4 组三连音（每列 E6+G5，32nd/1/12/3:2，onset 0,1/12,…,11/12），随后列 13 为 E6+G5 quarter duration1 onset1；m2 列 1 另有 lower half rest duration2 onset0。两条 tie 记入 `observed_ties_not_scored`（E6 和 G5，各由 m2 列12→列13）；tie/slur 非本段 12 字段计分项；不补图上没有的 voice2 内容。

### 117.2 R188 实际评分、审计与边界

- **真实源**：R188 最终 release 在全新空模拟器真实 15 页整本中实际捕获的 [`012-p002-s04.response.raw.json`](artifacts/after-slice106/app-request-capture-r188/012-p002-s04.response.raw.json) SHA **`43ec4ffdbed3d2801e0201233d698a6f48d15389ad2b0274f0b6b8430669e773`**；line_result SHA **`deaca894e4f97d0a8aa43ab1cd82d62daa87404be902b7bba215ffd62493ee97`**；identity source `5a51eb3abc37d6477408fdf3c582539959b11a1838ce2d1e2889c28d1387db5b`、weights `0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd`、params `20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55`、device cpu，与 R188 一致；本段没有改产品、未重建或重放。
- **评分**：[`score_d053_p002s04_slice111.py`](score_d053_p002s04_slice111.py) 输出 [score-p002-s04-R188-actual.json](artifacts/after-slice111/score-p002-s04-R188-actual.json) SHA **`7957a19009e91f907d5af4154127cfbfe2eaa4b17dfc209ccafebef74aeea454`**。严格按 `(measure,voice,kind)` 印刷序对齐：truth 76 / observed 75；**all_12_fields_exact 49/76**、all_8_semantic 49、pitch（step/alter/octave）73/76；observed 小节 [49,26]（truth [49,27]）；m1 **49/49** 全 12 字段，m2 的 26 条观测**无一**全 12 字段匹配（truth 27）。missing=3（truth index 51=m2 voice2 half rest；index 74/75=m2 voice1 最后两枚 quarter）、extra=2（m2 voice2 n050/n051）。`field_mismatch_counts`: duration 27、tuplet 27、onset 25、type 5、measure_ordinal/kind/dots/voice/grace/step/alter/octave 各 3。observed 非 grace 时值时钟：voice1 m1 2、m2 19/8；voice2 m1 2、m2 1/8（truth 各声部各小节均 2），不能把 m2 的 26 条输出当作正确或已闭合。
- **缺口事实**：m2 实际输出的 24 个 32nd 音头被写成 `duration=1/8`、`tuplet=null`（truth 为 1/12、3:2），其中首列 E6/G5 两条 n050/n051 被归入 voice2；末列两条 quarter 的 onset 为 11/8（truth 为 1）；m2 没有任何 lower half rest 输出。此为被测 R188 当前真实输出的 D-053 缺口，不是 truth 改期望，也不把 49/76 当整页/整本准确率；下轮应只以独立 truth 和通用根因修这个 m2 问题，本段没有实施修复。
- **独立审计**：[`audit_d053_slice111_p002s04_truth.py`](audit_d053_slice111_p002s04_truth.py) **18/18 通过**（[报告](artifacts/after-slice111/audit-p002s04-blind-truth-and-R188-score.json) SHA **`3e61b60c9b7870cb1bc7dfaacfe393a5568223fb08dc2550c2f78de5ab6441e6`**）。不导入 prepare/compare/freeze/score 模块；重读全部 hash、5 PNG/metadata、两盲读 76/76 一致、truth 的事件/小节/声部/三连音列组/时值/两条 tie、独立对源像素重测 m2 休止矩形与三道加线（暗块 bbox 1291–1307×210–219，阈值 128，145 个暗点；加线行确认 220/221、234/235、250/251）、重测两条 tie 区域墨迹，核对 R188 身份/line hash，并独立重算 m1 49/49 exact。标记 `acceptance_claimed_for_D053=false`、`product_changed=false`、`new_independent_defect` 未新增。
- **覆盖**：冻结 truth **39/63 系统、2315/3226 事件**（新增 p002-s04 1 系统 76 事件）；联合独立书写音高+节奏/声部 **29 系统 1669 事件**；余 **24 系统 911 事件**。整本全字段严格 >99% 仍未达、G-A 未达；G-B 本次无新实测，仅沿用既有 R188 模拟器诊断且不作验收；未上真实 iPad。D-053 唯一 running、未验收，公开队列 50 不动，不开始 #06；本段新登记独立缺陷 0。

**下一轮计划项（只继续 D-053）**：只处理本轮 R188 真实 p002-s04 的 m2 缺口——首列 32nd 被分到 voice2、整行 32nd 丢失 3:2/1/12、末列 quarter onset 11/8 而非 1、缺 lower half rest；用已冻结 truth 与真实归一化像素/raw 行先查根因，若现有证据唯一确定则按通用窄门单修并单测/全回归/固定 63 重放/重建最终包真实 15 页整本，独立评分复验；不靠改期望、补默认值或猜休止，不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 118. 第一百一十三段：p002-s04 全 raw 双音三连音与独立低位二分休止根因窄修；R189 真实 15 页整本 76/76 全 12 字段、独立审计 20/20（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§117 下一轮 = 只以冻结 truth 与真实像素/raw 查 p002-s04 m2 根因，证据唯一后通用窄门单修并一修一验。**本段完成项**：获取最终源 `da247f20…` 的真实 p002-s04 raw 行并定位 m2 根因 → 通用窄修 + 1 个正/反例聚焦单测 → Python **149/149**、四套 JVM **1441/1441** → 固定 63 重放（62 同、仅 p002-s04 变）→ release 重建并在全新空模拟器 R189 真实走完 15 页整本 → p002-s04 实捕与重放逐字节同、独立评分 **76/76 全 12 字段** → 独立审计 **20/20**。未改 truth、权重、params、全局阈值、契约或期望；新登记独立缺陷 0；D-053 仍 running 未验收。

### 118.1 根因与最小通用修改

- **真实根因证据**：[raw 探针](artifacts/after-slice112/raw-probe/p002-s04.raw-adaptive.json) SHA **`8ae2f7fec8f64163e39c9e2f275bf7a8c958e80f74c614170bfe14247ca980bb`**（142 行，最终源 `da247f20…`）。raw 有两个重叠 `measure` 框、三条印刷小节线；reclip 后 m2 有 **4 条高置信 beam、4 条高置信 `tupletNum`**。R188 输出 m2 的 26 条音符为 24 条 voice1 + 首列 n050/n051 两条低置信 voice2（后验 0.7261 / 0.6244），而低位 `rest_half` raw 置信 0.935、归 voice2、后验 0.8393，完整后验 `{1:0.1235,2:0.8393,3:0.0366}`，位于 m2 框下缘下 3.4px；归一化 2380×295 灰度图内其 14×10 核心像素全为 <128（140/140）。旧 `_reconcile_beamed_chord_triplets` 的“所有音符同一具体 voice”门因首列两条低置信 voice2 而拒绝整个 m2；普通低位半休止门又要求 voice ≥0.85，故三连音/onset/voice/休止均未投影。详见[根因诊断](artifacts/after-slice112/diagnosis-p002s04-m2.json) SHA `00e9bd59…317a`。
- **最小修改**：[`semantic_producer.py`](../../../../tools/local-pitch-detector/semantic_producer.py) 增加 `_opening_chord_voice_from_corroborated_low_half_rest` 与 `_borderline_dominant_low_half_rest_voice_is_structural`，并给 `_solid_low_half_rest_below_frame` 增加仅由调用点显式传入的 `corroborated_voice=False` 参数。只有完整双音和弦三连音的 beam/印刷3/时长等原有门已全部通过，且左侧首个双音列的两条 raw 音符均为低置信 voice2、后验仍含 voice1≥0.20，同时同列下方有恰一条像素证明的 raw 低位 `rest_half`（voice2、0.80≤置信<0.85、完整三槽后验归一、竞争≤0.15 且劣于 4:1）时，才把和弦主声部定为多数 voice1；该休止只在整小节上声部三连音已经成立后，才按“独立声部、时值均为 2、同一左列”窄门补入并移除旧的 outside-frame uncertainty。普通休止门、无关路径、权重、全局阈值、truth 均不变，无 system_id 特判。
- **聚焦单测**：[`test_semantic_producer.py`](../../../../tools/local-pitch-detector/test_semantic_producer.py) 新增 `test_fully_raw_chord_triplets_resolve_opening_voice_and_lower_half_rest`：真实形态正例得到 27 事件、voice1 全和弦、27/27 全字段闭合；另验证低置信首列后验不足、无实心休止像素两种反例不投影三连音也不添加休止。
- **身份/回归**：semantic SHA **`6b88a968…283f0b`**；test SHA **`9b1099e8…901462`**；worker/source **`da247f2060c69d720dcc24144c84046d0e4e1135a431a1376d76836e3fc5cd5f`**，lock 与 `LocalRecognitionHost.kt` 同值，权重 `0d62838e…22cd`、params `20a813f4…9b55`、cpu 不变。Python **149/149 OK**（[日志](artifacts/after-slice112/python-unittest.log)）；四套 JVM `--rerun-tasks` 后 **1441/1441，0 失败/0 错误/0 跳过**（[日志](artifacts/after-slice112/gradle-regression.log)、[JUnit 汇总](artifacts/after-slice112/junit-summary.json)）；`installDist`/release 构建 exit0。release 可执行 **`88527f5c7fd415f05b3f22603d7cb55f7f3a1875af236ba28c4f91de16b43a2d`**。

### 118.2 R189 真实 15 页整本、评分与落盘

- **固定 63 重放**：最终源 `da247f20…` 对 R188 的 63 个真实请求重放，[汇总](artifacts/after-slice112/replay/replay-summary.json) SHA `251662e3…a1752`：**63/63 新源、62 与 R188 逐字节相同、仅 p002-s04 变**；目标 line_result SHA **`433cd3fdfabd9e296699e382d68966a38d3d8b7a3d04e761d56639a877eb6c61`**（旧 `deaca894…ee97`），75→76 事件，[重放评分](artifacts/after-slice112/score-p002-s04-replay.json) 76/76 全 12 字段。
- **全新空模拟器 R189**：`D053-FinalEntry-R189` UDID **`D07548D7-5F55-42C7-8C6E-9FDA88D81831`**（`simctl create` 空设备，不复用旧数据）；实装与候选同二进制 `88527f5c…`，唯一原 15 页 PDF 夹具 SHA `36f29a89…70b1`；宿主 18958、捕获代理 18956，[身份](artifacts/after-slice112/simulator-identities-r189.json)与[宿主身份](artifacts/after-slice112/logs/host-identity-r189.json)同源新 `da247f20…`。真实 UI 导入→15 页识别/校对确认保存→整本打开→杀进程重开：**15/15 READY、15/15 SAVED**，打开/重开均 `第 1 / 28 页`，XCUITest **1 passed / 0 failed / 0 skipped、exit0**（[结果摘要](artifacts/after-slice112/logs/xcresult-summary-r189.json)、[日志](artifacts/after-slice112/logs/xcodebuild-r189-full.log)）。
- **真实实捕/评分**：捕获代理记录 **63/63 HTTP 200**、全部 source `da247f20…`，63/63 `line_result_sha256` 与当前固定重放逐字节相同（[实际 p002-s04](artifacts/after-slice112/app-request-capture-r189/012-p002-s04.response.raw.json) SHA `64c6712f…1a980`）。对未改冻结 truth76，[实际评分](artifacts/after-slice112/score-p002-s04-R189-actual.json) **76/76 全 12 字段**、语义 76、音高 76、缺 0 多 0、`field_mismatch_counts={}`，observed 小节 [49,27]、每声部每小节总时值 2；真实相对 R188 **仅目标变**（[精确差量](artifacts/after-slice112/actual-diff-r189-vs-r188.json)）：24 个 32nd 得到 duration=1/12/tuplet 3:2，22 个 onset 校正（含末列 quarter 回到 1），n050/n051 voice 2→1，并新增 `r001 half/2/onset0/voice2`；只新增 3 条既有 warning，移除旧 `sem-rest-outside-measure-frame-001`。
- **整本落盘**：[saved-musicxml-r189.json](artifacts/after-slice112/saved-musicxml-r189.json) 显示相对 R188 **仅第 2 页文件和整本变化，其余 14 页逐字节同**；整本 `note_elements 3237→3238`、`rests 53→54`、`time_modifications 978→1002`，小节 227、grace 35、divisions 1440 不变。没有用假期望或默认值补全。
- **诊断计时（非 G-B）**：[R189 计时](artifacts/after-slice112/r189-app-timings.json)为模拟器 release 的诊断，confirm→READY min 5.354 / max **8.528** / median 6.920s、15 页本次无 >10s；仍不是 iPad 真机，不能据此宣称 G-B 或单页≤10.0 最终包达标。

### 118.3 独立审计、边界与下一轮

- **独立审计**：[`audit_d053_slice112_p002s04_chord_rest.py`](audit_d053_slice112_p002s04_chord_rest.py) **20/20 通过**（[报告](artifacts/after-slice112/audit-r189-p002s04-chord-rest.json) SHA **`84c12db9c7c0c8d7defebbc0690d8bf142d0d276f8d44f7a7e03294d0c1dff6d`**）。不导入 semantic/score 模块，重读源码/测试/truth/raw/63 重放/R189 实际捕获/落盘/日志，独立重算 raw 几何、像素核心 140/140、R188 49/76 基线、R189 76/76、63 实捕=重放、15 READY/SAVED/重开和落盘差异。标记 `acceptance_claimed_for_D053=false`、`new_independent_defect=null`。
- **覆盖/边界**：冻真值仍 **39/63 系统、2315/3226 事件**，联合独立书写音高+节奏/声部仍 **29 系统 1669 事件**，余 **24 系统 911 事件**。D-053 仍唯一 running、未验收；公开队列 50 不动；整本全字段严格 >99%、G-B 同一最终包与 iPad 真机均未达标；不开始 #06。

**下一轮计划项（只继续 D-053）**：按捕获顺序跳过已有独立 truth 的 p003-s01，处理下一未冻结系统 **p003-s02**（prefix014）的中性 5PNG→两名独立盲读→必要独立像素/记谱仲裁→冻结 truth→对 R189 当前最终包真实实捕评分；既有未核外溢或新差异只按真值与通用根因处理，不凭输出倒改 truth；不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 119. 第一百一十四段：p003-s02 中性双盲实质分歧→第三独立像素/记谱仲裁→冻结truth64→R189实捕仅0/64全12字段→独立审计21/21（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§118 下一轮 = 按捕获顺序处理 `p003-s02`（prefix014）。**本段完成项**：R189 真实 15 页整本实捕裁图生成中性 5PNG → 两名独立子代理只读中性图盲读（各 64 记谱事件，结构相同，但在上声部音高、下声部若干音、符杠类型/连音、符头坐标和第 2 小节印刷号上有实质分歧）→ 第三独立子代理只读同一中性像素与两份盲读取证仲裁（实测 4 条上声部粗符杠、64 个实心符头、5 条谱线；采用 A 的 64 音高/坐标与 B 的 64th/3:4 类型，m2 无印刷号）→ 冻结 truth64 → 对 R189 当前最终 release 实捕响应独立评分，**全 12 字段 0/64**（16 缺 voice2、16 多出并入 voice1；音高多重集 64/64 但全部写成单声部 64th/1/16、无 3:4/声部拆分）→ 独立审计 **21/21**。本段没有改产品源码、权重、params、阈值、契约或 truth；新登记独立缺陷 0。

### 119.1 中性输入、双盲实质分歧与第三独立仲裁

- **中性输入**：R189 实捕 [`014-p003-s02.crop.png`](artifacts/after-slice112/app-request-capture-r189/014-p003-s02.crop.png) SHA **`b8af807234967538bea1499fa55d36092f8a023fda4deeb63c1f329c991a7b14`**；[`prepare_d053_slice113_neutral.py`](prepare_d053_slice113_neutral.py) 只做 RGB 转换与 2x Lanczos/交叠裁切，生成 [neutral p003-s02](artifacts/after-slice113/neutral/p003-s02/) 5 PNG；原图 2364×322，metadata SHA **`eae2f884537be9bb2483b7830ee496c8d1889e00661eda1ae5a27b53381f17c4`**，whole-original SHA **`4ceb09a1cb2f800c18c908d7a3e26acea38a6853e90e5441a2b83f96dd7101f0`**；5 PNG 全部与 metadata 一致，无标注或识别器文本。
- **双盲独立读**：A[`blind-a-p003-s02.json`](artifacts/after-slice113/blind/blind-a-p003-s02.json) SHA **`fa2bf595b63735204981079daf5f06af244b9a5df99e24aa171c128dbbe57e4d`**，B[`blind-b-p003-s02.json`](artifacts/after-slice113/blind/blind-b-p003-s02.json) SHA **`f66c9773dc9d11350c8b4242a2756063ae5387a1af65b0185e302bcaaba111da`**。两人都读到 **64 事件、2 小节各 32、upper 48 / lower 16、全 note、无 shared/rest/tie/slur/dot/grace**，effective duration 都写 upper 1/48 whole、lower 1/16 whole。但 A 把上声部记为 32nd/3:2，上声部读 A5/C6/G5/E5，下声部 m1 `A3 C5 E5 C5 A3 C5 A3 B4`；B 记上声部 64th/3:4，上声部读 C6/D6，下声部仅 A3/C5，上声部 y 落在符杠带。A 给 m2 推断印刷号 45，B 记 null。
- **规范化比较**：[`compare_d053_slice113_blind.py`](compare_d053_slice113_blind.py) 输出 [blind-comparison-p003-s02.json](artifacts/after-slice113/blind-comparison-p003-s02.json) SHA **`1351f655df039a0e3da7ba788c93f43f402817c509c535d7df9d2a4bafb0f0da`**。64 个事件 key 完全对齐；13 字段比较中 **198 个字段差**：step 54、octave 48、type 48、tuplet 48；x 最大差 19px、y 最大差 64px；duration/onset/voice 无差。双方都没有 tie/slur、都没有 rest。因此必须第三独立像素/记谱仲裁，不能照任一读直接冻结。
- **第三独立仲裁**：[`arbiter-p003-s02.json`](artifacts/after-slice113/arbiter-p003-s02.json) SHA **`d7bd0d84a7a93a58dc010c69e6c0ee52a4b6e7efd1d241d93e3c19c04d58e7a3`**，仅读同一中性5PNG、metadata 与两份盲读 JSON。独立测得 5 条谱线中心 `[138.5,154.5,168.5,182.5,198.5]`；阈值128 + 5×5形态学开运算得 **64 个实心符头**，64 个最终事件中心与之一一对应（最大偏差 <0.1px）。上声部每梁组 **4 条独立粗符杠**（下声部2条），全图无完整可辨连音数字（底边 y=320–321 仅约2px高字形顶端被裁，不能读“3”）；据可见4梁与每组三音恰占一个下声部十六分位置，裁定 upper `type=64th`、`tuplet={actual:3,normal:4}`、每音 `1/48 whole`；lower `16th/1/16`，无 tuplet。**音高/坐标采 A**（A 64/64 正确、x/y ≤1.3px；B 音高仅10/64正确、上声部无一对）；**类型/连音采 B**（B 64/64 type/tuplet 正确，A 的 32nd/3:2 与其自述四梁矛盾）；**m2 印刷号采 B/null**，m2 区域 x1200–1300,y100–137 零暗像素，无“45”字样。最终音序：upper m1 `A5 A5 A5 | A5 A5 A5 | A5 A5 A5 | C6 C6 C6 | A5 A5 A5 | A5 C6 C6 | A5 A5 A5 | G5 G5 G5`，m2 `E5 E5 E5 | E5 E5 E5 | E5 E5 E5 | E5 E5 E5 | E5 E5 E5 | E5 E5 E5 | G5 G5 G5 | E5 E5 E5`；lower m1 `A3 C5 E5 C5 A3 C5 A3 B4`，m2 `A3 A4 C5 A4 A3 A4 C5 A4`。无漏/多音、无休止/tie/slur/dot/grace/临时升降/共享符头。
- **冻结 truth**：[`truth-p003-s02-visible-full.json`](truth-p003-s02-visible-full.json) SHA **`6f148491a9ecd3423cb8ec4c0efd9ed01be32575de5129a39362821d3c8fbf96`**，由 [`freeze_d053_slice113_p003s02_truth.py`](freeze_d053_slice113_p003s02_truth.py) 从仲裁 64 事件构建。**64 音符/2 小节 [32,32]/voice1 48 + voice2 16**；type 64th48 / 16th16；48 条 3:4 tuplet；0休止/grace/dot/共享符头/临时变音；printed number m1=44、m2=null。每小节每声部书面时值合计2个四分音符：upper 24个onset 0,1/12,…,23/12、每个1/12；lower 8个onset 0,1/4,…,7/4、每个1/4。**未印拍号/调号**，不认定2/4为印刷；tuplet数字不可读，3:4 是仲裁按四梁与对齐所作的唯一记谱解释，已在 truth/arbiter 明确标注该残余不确定性。

### 119.2 R189 实际评分、审计与边界

- **真实源**：R189 最终 release 在全新空模拟器真实15页整本中实际捕获的 [`014-p003-s02.response.raw.json`](artifacts/after-slice112/app-request-capture-r189/014-p003-s02.response.raw.json) SHA **`301157ca488237037219351b453171dcdc9de62bb1c583c2f65a55b193ce99ac`**；line_result SHA **`ead51ec789925a1d3742dd56dac5bd5e19cf63ecd5db27889e94f3b5332a3478`**；identity source `da247f20…`、weights `0d62838e…22cd`、params `20a813f4…9b55`、device cpu，与 R189 一致；本段没有改产品、未重建/重放。
- **评分**：[`score_d053_p003s02_slice113.py`](score_d053_p003s02_slice113.py) 输出 [score-p003-s02-R189-actual.json](artifacts/after-slice113/score-p003-s02-R189-actual.json) SHA **`458c1395ac16e7e6d84f52c20a041804e074cc49660ccb8c4c34a91fdbbd2d8e`**。严格按 `(measure,voice,kind)` 印刷序对齐：truth64/observed64；**all_12_fields_exact 0/64**、all_8_semantic 0、pitch 24/64（对齐后字段）；missing 16（truth 中所有 voice2 十六分：每小节8条）、extra 16（观测全部 voice1，多出每小节8条）；field_mismatch_counts 中 duration 64、tuplet 64、onset 62、octave32、step39，其余字段含 measure16/type16/voice16 等为16条缺事件按全字段错计。观察事件 **全部 voice1、全部 type64th、每条 duration1/16、tuplet全null、整行仅一个声部总时值2**，没有 voice2、没有3:4、没有 lower 16th。真实响应的64个写谱音高多重集与 truth 64/64一致，但这是**只是音高集合相同**，不是整行记谱通过；全12字段严格 0/64。
- **独立审计**：[`audit_d053_slice113_p003s02_truth.py`](audit_d053_slice113_p003s02_truth.py) **21/21 通过**（[报告](artifacts/after-slice113/audit-r189-p003s02-blind-arbiter-truth-and-score.json) SHA **`c30c6a155c67c1b198eda2e9444d2afc12c3090d08052210ee70cd7a5e57e791`**）。不导入 prepare/compare/freeze/score 模块；重读全部 SHA、两盲读64事件与198字段差、仲裁的谱线/四梁/64符头、独立重算 truth64 的全部计数与逐声部 onset/duration、核对 m2 区域零暗像素、R189 身份/line hash，并独立重算严格对齐 missing16/extra16/exact0 与音高多重集64/64。报告标记 `acceptance_claimed_for_D053=false`、`D053_running_not_accepted=true`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`new_independent_defect=null`、`product_changed=false`。
- **覆盖/边界**：冻结 truth **40/63系统、2379/3226事件**（新增 p003-s02 1系统64事件）；联合独立书写音高+节奏/声部 **30系统1733事件**；余 **23系统847事件**。整本全字段严格 >99% 未达、G-A未达；G-B本次无新实测，仅既有R189模拟器诊断且不作验收；未上真实 iPad。D-053唯一running、未验收，公开队列50不动，不开始#06；本段新登记独立缺陷0。

**下一轮计划项（只继续 D-053）**：只处理本轮 R189 真实 `p003-s02` 的根因缺口——64个音高全齐但被压成单 voice1、全写64th/1/16、无3:4 tuplet、每小节缺8个独立 lower 16th；用冻结 truth 与 R189 当前真实 raw/像素/五线谱几何先查证，若证据唯一确定则按通用窄门单修并单测/全回归/固定63重放/重建最终包真实15页整本，独立评分复验；不靠改期望/补默认值/猜休止，不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 120. 第一百一十五段：p003-s02 双声部3:4根因：每小节24上声部四梁64分+8下声部双干2梁16分；窄修后R190实捕64/64全12字段、独立审计16/16（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§119 下一轮=以 p003-s02 冻结 truth 和真实 raw/像素查根因，证据唯一才做通用窄修并重放、整本复验。**本段完成项**：真实归一化 raw 79行/64音符，两个小节各自精确为24个上声部四梁 `stem_dir=up` 64分音符和8个 `stem_dir=both` 的下声部音符；每个 both 音符在归一化灰度图上同时有向上4条实梁和向下2条实梁，每个 up 音符只有向上4梁。每小节从左到右严格重复 `L-U-U-U` 八次，即每个下声部16分跨度内恰好3个上声部64分；raw `voice_slot` 全部为1，旧的逐音四梁分支把 both 音符也读成64分，于是整行压成一个 voice1、全64th/1/16、tuplet全null。新增 `_reconcile_two_voice_64th_tuplets_over_lower_16ths`，只在整小节32个本小节的上述双干/四梁/两梁与`LUUU`×8顺序全部成立时，把24个上声部定为 voice1/64th/1/12/3:4，把8个下声部定为 voice2/16th/1/4，并重建两个独立声部时钟；其他逐音规则、raw、权重、参数、阈值与 truth 未改，无 `system_id` 特判。新增 Python 聚焦正例/4类反例单测与 App JVM 真实48/16声部回归。**Python 150/150**、四套 JVM `--rerun-tasks` **1442/1442**（App 929）；`installDist`与 `MODE=release bash ios/build_app.sh` exit0。源码身份 `2a40711046c7660526b764b58075fea7ce54ebd2c993e2db80222b2cd95fa92e`，锁/App同值，权重 `0d62838e…22cd`、params `20a813f4…9b55`未变，release二进制 `f4917e09cdb26b267284639622a981c09941d974f34dd4d0606982c136ea42f1`。**固定63重放**相对R189：61份逐字节相同，仅 `p003-s02` 和同形状的 `p003-s04` 变；p003-s02精确变化为type16/duration64/voice16/onset48/tuplet48，旧警告换成新的三对四专用警告。`p003-s04` 同门结构也已改，但尚未独立冻结truth和评分，本段不把它算验收。**R190真实15页整本**：全新`simctl create` iPad模拟器`D053-FinalEntry-R190`（UDID `F545CF7E-2B02-4E4F-BE54-F142D30E8194`）安装同哈希release；真实UI导入唯一原15页PDF `36f29a89…70b1`，逐页识别→校对→确认→保存→打开→杀进程重开：**15/15 READY、15/15 SAVED**，XCUITest **1 passed/0 failed/0 skipped、exit0、684.777秒**；打开与重开均为 **第 1 / 29 页**（R189为1/28；新增独立下声部造成排版多1页，测试只要求进入真实读谱，未把28写死）。保存的15页中仅第4页 `rqp-…-3.musicxml` 与整本 `mx-book-…musicxml` 相对R189变化，其余14页逐字节同；整本3238 note、54 rest、1098 time-modification。**实际实捕**63/63 HTTP200、全部 source `2a407110…fa92e`、63/63 `line_result_sha256` 与固定重放逐字节相同。对新源实际R190 p003-s02评分 **64/64全12字段**、语义64、音高64、缺0多0、字段错配`{}`；相对R189的0/64即为目标修复。模拟器诊断 confirm→READY **6.180–9.334秒、中位7.369秒、无>10秒**，仅本次模拟器诊断，**不是 G-B、未上 iPad 真机**。独立审计 [`audit_d053_slice114_two_voice_fix.py`](audit_d053_slice114_two_voice_fix.py) **16/16通过**（[报告](artifacts/after-slice114/audit-r190-p003s02-two-voice-reconciliation.json)）；不导入生产语义代码，重读raw/归一化图并独立测量每音符上下符干与梁、核对63重放/实捕、R190 15页/整本落盘、XA结果和64条全字段重算。**边界**：冻结truth覆盖仍 **40/63系统、2379/3226事件**；联合独立书写音高+节奏/声部仍 **30系统/1733事件**、余 **23系统/847事件**；D-053仍唯一running、未验收，公开队列50不动，新登记独立缺陷0；整本全字段>99%（G-A）未达、G-B需同包iPad真机复测；不开始 #06。证据见[根因诊断](artifacts/after-slice114/diagnosis-p003-s02-two-voice-root-cause.json)、[63重放对照](artifacts/after-slice114/replay-comparison.json)、[R190实际评分](artifacts/after-slice114/score-p003-s02-R190-actual.json)、[R190保存与计时](artifacts/after-slice114/saved-musicxml-r190.json)、[R190身份](artifacts/after-slice114/simulator-identities-r190.json)、[JUnit汇总](artifacts/after-slice114/junit-summary.json)、[验证汇总](artifacts/after-slice114/validation-summary.json)。

**下一轮计划项（只继续 D-053）**：按捕获顺序下一未冻结系统 **`p003-s03`（prefix015）** 中性5PNG→两名独立盲读→必要第三独立仲裁→冻结truth→对当前最终源/实捕评分；随后 `p003-s04`（同门已改）也必须以独立truth复核，不能靠本段结构门或产品输出倒当真值。仍不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 121. 第一百一十六段：p003-s03 双声部四梁根因：每小节32上声部四梁64分+8下声部双干2梁16分；R190实捕上声部64/64、缺16个下声部共享事件；冻结truth80、独立审计22/22（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§120 下一轮=按捕获顺序处理 `p003-s03`（prefix015）中性5PNG→两名独立盲读→必要第三独立仲裁→冻结truth→对当前最终包实际实捕评分。**本段完成项**：R190真实实捕裁图生成中性5PNG→两名独立子代理只读中性图盲读（A/B各80记谱事件、64个物理符头、16个共享符头；均读到 m1印刷号46、m2为null、无休止/grace/tie/slur）→发现实质分歧：A把上声部记作32nd/1/32并拉长onset，B记作64th/1/64；比较206个字段差（type64/duration64/onset78）→第三独立子代理只读同一中性像素与两盲读做像素/记谱仲裁（独立测得每组上声部4条分离粗符杠、下声部2条；采B的上声部64th/1/64及onset，下声部16th/1/16；独立重测x/y/bbox）→冻结truth80→对R190当前最终release真实15页整本实际实捕响应独立评分，**全12字段64/80**（上声部64/64全对，缺16个下声部共享符头事件，多0，无任何上声部字段错）→独立审计 **22/22**。本段没有改产品源码、权重、params、阈值、契约或truth，没有重建/重放；新登记独立缺陷0。

### 121.1 中性输入、双盲实质分歧、第三仲裁与冻结truth

- **中性输入**：R190 实捕 [`015-p003-s03.crop.png`](artifacts/after-slice114/app-request-capture-r190/015-p003-s03.crop.png) SHA **`2b001226201a0cd8c0e02724821a79cb2c66b187e96a1b0e43ad5c0d2ce9680f`**；[`prepare_d053_slice115_neutral.py`](prepare_d053_slice115_neutral.py) 只做 RGB 转换与 2x Lanczos/交叠裁切，生成 [neutral p003-s03](artifacts/after-slice115/neutral/p003-s03/) 5 PNG；原图 2364×291，metadata SHA **`9418e35cb9192356435bfaed5eea9970595adc657dbeadf28f854bab4134c035`**，whole-original SHA **`fffe1bff57b9ddeece322c860a06f82b70942f25c108f21c407c70d19a435432`**；5 PNG 全部与 metadata 一致，无标注或识别器文本。
- **双盲独立读**：A[`blind-a-p003-s03.json`](artifacts/after-slice115/blind/blind-a-p003-s03.json) SHA **`1e2655bba053a876e008b23eb3380630596d0fe3f8a1ed1030357bd6bb6306bb`**；B[`blind-b-p003-s03.json`](artifacts/after-slice115/blind/blind-b-p003-s03.json) SHA **`ccc2e33817af20056aa083fae8a3e0f5f53394548d430577494bd200bd5cf436`**。两人均只读指定5PNG+metadata，各得 **80条记谱事件 = 64个实体符头 + 16个共享符头的下声部事件**；小节 [40,40]，upper 64 / lower 16，0休止，0 grace，0 dots，0 tuplet，0 alter，无tie/slur；m1印刷号46，m2为null。两人都读到每小节32个上声部列、8个下声部列，下声部与上声部共享列1,5,9,13,17,21,25,29的符头。A记上声部 **32nd/1/32**、每小节上声部总时值1全音符、下声部16th/1/16（下声部未闭合且无休止）；B记上声部 **64th/1/64**、每小节上声部1/2全音符、下声部16th/1/16，两个声部每小节各1/2。A/B的x/y最大差约0.8/1.1px，音高、列序、声部/共享关系、印刷号等全部一致。
- **规范化比较**：[`compare_d053_slice115_blind.py`](compare_d053_slice115_blind.py) 输出[blind-comparison-p003-s03.json](artifacts/after-slice115/blind-comparison-p003-s03.json) SHA **`c6b874555e1dac4f0658ddf8eff197eeaff6d1c4e9bc7ce715b514999d3364c6`**。80个事件key集合完全一致，13个比较字段中 **206个字段差**：type 64、duration 64、onset 78；其余字段无差。因此必须第三独立像素/记谱仲裁，不能照任一盲读直接冻结。
- **第三独立仲裁**：[`arbiter-p003-s03.json`](artifacts/after-slice115/arbiter-p003-s03.json) SHA **`a62e1d27fbd45b2e5f234e1abb9e8a91e5282adabf314d3d6bbfac6f66a4f50a`**，只读同一中性5PNG、metadata及两份盲读JSON。独立测得五条谱线中心（像素）`[106.78,122.64,136.63,150.70,166.65]`；每个上声部梁组 **4条分离粗符杠**（4组，每组16个64分；每小节两组），每个下声部梁组 **2条粗符杠**（4组，每组4个16分；每小节两组）；共64个物理符头、16个上下声部共享头。裁定采B：upper 64th、whole-note duration 1/64、onset按1/64上声部网格且m2绝对起点1/2；lower 16th、1/16；A的32nd与4梁矛盾且令上声部总时值1全、下声部仅1/2，无休止可解释。两人一致的全部音高/列序/声部/shared/印刷号均保留；第三仲裁独立用Pillow距离变换重测64个符头的x/y/bbox。残余不确定：无印刷拍号/调号（alter=0仅可见记谱）、右缘裁断及下缘谱外数字未当作音符/休止、x/y/bbox约±1–2px扫描模糊。
- **冻结truth**：[`truth-p003-s03-visible-full.json`](truth-p003-s03-visible-full.json) SHA **`3797143b6dab738b635b820cb100b45bea4522ba3b0d08b39b5145bf8a2bb04f`**，由[`freeze_d053_slice115_p003s03_truth.py`](freeze_d053_slice115_p003s03_truth.py)从仲裁80事件构建。**80条记谱事件 / 64个物理符头**；小节[40,40]；voice1 64 / voice2 16；type 64th 64 / 16th 16；0休止/0 grace/0 dots/0 tuplet/0 alter；32条shared事件=**16个共享符头**（每小节8对，位于列1,5,9,13,17,21,25,29，上下声部同音高、同x、同onset）。上声部每小节32个onset `0,1/16,…,31/16` 四分拍、每音 `1/16` 四分时值；下声部每小节8个onset `0,1/4,…,7/4`、每音 `1/4` 四分时值；两小节每声部书面总时值均2个四分拍。未印拍号/调号，不认定；tie/slur不裁定；无人工签名。

### 121.2 R190实际评分、审计与边界

- **真实源**：R190最终release在全新空模拟器真实15页整本中实际捕获的 [`015-p003-s03.response.raw.json`](artifacts/after-slice114/app-request-capture-r190/015-p003-s03.response.raw.json) SHA **`f3673a929b2aa5e208eb89ce03081ba8e084823205151311ac562ba9fab201ae`**；line_result SHA **`8c5ca555fa4d14b758de76b4371272de78dbe4c81d4a6acdadc1cf0e3dff3c96`**；identity source `2a407110…fa92e`、weights `0d62838e…22cd`、params `20a813f4…9b55`、device cpu，与R190最终包一致；本段未改产品、未重建或重放。
- **评分**：[`score_d053_p003s03_slice115.py`](score_d053_p003s03_slice115.py) 输出[score-p003-s03-R190-actual.json](artifacts/after-slice115/score-p003-s03-R190-actual.json) SHA **`f5d004d8ad94666a640afbe07feeae6374c201e2f7f40f0708e7edd06d159f87`**。严格按 `(measure,voice,kind)` 印刷序对齐：truth 80 / observed 64；**all_12_fields_exact 64/80**、all_8_semantic 64、pitch 64；missing **16**、extra **0**、`field_mismatch_counts` 的 measure_ordinal 及11个语义/音高字段各16（全部来自缺掉的16条下声部事件，已存在的64条上声部事件无一字段错）。观测64条全 voice1、全64th、duration `1/16` quarter、onset按1/16网格；这正是truth上声部的字段。缺的16条为truth全部voice2 16th（每小节8条、全为shared共享符头）。不能把64/80写成整行通过或整本准确率。
- **独立审计**：[`audit_d053_slice115_p003s03_truth.py`](audit_d053_slice115_p003s03_truth.py) **22/22通过**（[报告](artifacts/after-slice115/audit-r190-p003s03-blind-arbiter-truth-and-score.json) SHA **`1377d96442593eed564852e1bde14c3d53456cfd665d2d79c923b16109d09cc3`**）。不导入prepare/compare/freeze/score模块，重读全部hash、5PNG/metadata、A/B 80事件与206字段差、仲裁事件与8个梁组、独立像素重测五谱线/每组5点上下4或2条粗梁/64个符头blob一一对应、truth计数与16对共享头/各声部时值和印刷号空区零墨、R190身份及line hash，并独立重算missing16（全voice2）/extra0/exact12 64。报告标记 `acceptance_claimed_for_D053=false`、`D053_running_not_accepted=true`、`GA_full_field_claimed=false`、`GB_final_iPad_real_device_claimed=false`、`product_changed=false`、`new_independent_defect=null`。
- **覆盖**：冻结truth **41/63系统、2459/3226事件**（新增p003-s03 1系统80事件）；联合独立书写音高+节奏/声部 **31系统1813事件**；余 **22系统767事件**。整本全字段严格>99%仍未达、G-A未达；G-B本段无新实测，仅沿用既有R190模拟器诊断且不作验收；未上真实iPad。D-053唯一running、未验收，公开队列50不动，不开始#06；本段新登记独立缺陷0。

**下一轮计划项（只继续 D-053）**：只处理本轮R190真实 `p003-s03` 的16个缺失下声部共享符头事件——用冻结truth与R190真实raw/归一化像素/五线谱几何查根因，若证据唯一确定则按通用窄门单修并单测/全回归/固定63重放/重建最终包真实15页整本，独立评分复验；不靠改期望、补默认值或猜事件，不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过；随后仍须对 `p003-s04` 做独立truth复核。

## 122. 第一百一十七段：p003-s03 八个共享符头下声部16分根因：每小节32个上声部四梁64分 + 8个共享双干2梁16分；窄门补齐16条后R191实捕80/80全12字段、独立审计17/17（2026-12-24，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§121 下一轮=对 R190 真实 `p003-s03` 的 16 条缺失下声部共享事件查根因，证据唯一才按通用窄门单修，并做单测/全回归/固定 63 重放/重建最终包真实 15 页整本复验。**本段完成项**：真实归一化 raw 79 行/62 个 raw 音符（m1 32、m2 30，另 m2 有已由既有四梁门恢复的 2 个 raw-less highres 上声部），其中 16 个 `stem_dir=both`（每小节 8 个，恰在第 0,4,…,28 列）；独立像素测量全部 16 个 both 头均有向上 4 条分离实梁和向下 2 条分离实梁，x 顺序严格 `LUUU`×8；既有逐音四梁门和旧共享头门只覆盖单 onset-zero/三连音，整行输出 64 个 voice1 64th 事件且 voice2 为 0。新增 `_project_shared_notehead_beamed_16th_lower_voice_events`：仅整小节 32 个具体 voice1 64th/1/16 且 onset 严格为 0,1/16,…,31/16、无可变关系/休止/倚音/附点/连音、8 个 raw both 共享头各自四梁上+两梁下且其余 raw 行 `stem_dir=up` 且无两梁下、raw-less highres 上声部自身仍过四梁门、顺序严格 `LUUU`×8 时，追加 8 条 voice2 16th/1/4 于共享符头的 onset 0,1/4,…,7/4，复制其音高/bbox/置信度；无 `system_id` 特判，无 raw/权重/params/契约/truth 改动。既有检测阈值未改；新门内对真实 notehead 高 16.3–16.6px、连续符干 48–49 行的两个边界样本使用 **2.8** 像素舍入系数（旧 3.0 恰差 1 行），仍以完整 32 音/8 双干/4上+2下梁/`LUUU`×8 全部成立为前提，独立审计不导入生产代码、用连续到梁端的像素条复核 16/16。Python **151/151**、四套 JVM `--rerun-tasks` **1443/1443**（App 930），`installDist` 与 `MODE=release bash ios/build_app.sh` exit 0；源码身份 `9110423db56c34cced22c4df682975a31a263de51f10e43543e54ed7a5f9162e`，锁/App同值，权重 `0d62838e…22cd`、params `20a813f4…9b55`未变，release 二进制 `fc058235c993ec2640d6a1d9e8ce6c3cf8790cdb29d0bd92e1a1adcc322dc193`。**固定63重放** 相对R190 **62份逐字节同，仅 p003-s03 变**（相对R189为60同、3变 p003-s02/s03/s04）；p003-s03 由64→80事件、每小节32→40，字段变化恰为新增16条 voice2 16th 的事件全字段，warning 每小节新增共享头2梁下声部专用项。**R191真实15页整本**：全新空 `simctl create` 模拟器 `D053-FinalEntry-R191`（UDID `66E95D3F-0880-4AEC-8A3E-D5E271C22E7E`）安装同哈希 release；真实 UI 导入唯一原15页PDF `36f29a89…70b1`，逐页识别→校对→确认→保存→打开→杀进程重开：**15/15 READY、15/15 SAVED**，XCUITest **1 passed/0 failed/0 skipped、exit0、682.590秒**；打开与重开均 **第 1 / 29 页**。保存的15页中仅第4页 `rqp-36f29a89b7d1cbfb-3.musicxml` 与整本 `mx-book-36f29a89b7d1cbfb.musicxml` 相对R190变化，其余14页逐字节同；整本 **3254 note（R190 3238+16）、54 rest、35 grace、1098 time-modification、227小节**，文件857225字节 SHA `69aa6c37…c18427`。**实际实捕**63/63 HTTP200、全部 source 新值且63/63 `line_result_sha256` 与固定重放逐字节同；对冻结truth实际 p003-s03 评分 **80/80全12字段**（语义80、音高80、缺0多0、字段错配`{}`；R190为64/80缺16条全voice2）；模拟器诊断 confirm→READY **5.353–9.537秒、中位7.242、无>10秒**，仅本次模拟器诊断，**不是G-B、未上iPad真机**。独立审计 [`audit_d053_slice116_p003s03_shared16.py`](audit_d053_slice116_p003s03_shared16.py) **17/17通过**（[报告](artifacts/after-slice116/audit-r191-p003s03-shared-16ths.json) SHA `c4c1adc2…45bd54`；不导入生产producer，重读 raw/归一化图/truth/重放/R191实捕/保存结果并独立复算80条）。**边界**：冻结truth覆盖仍 **41/63系统、2459/3226事件**，联合独立书写音高+节奏/声部 **31系统/1813事件**、余 **22系统/767事件**；D-053仍唯一running、未验收，公开队列50不动、新登记独立缺陷0。整本全字段>99%（G-A）未达、G-B需同包iPad真机复测；不开始 #06。证据见[根因诊断](artifacts/after-slice116/diagnosis-p003-s03-shared-16ths-root-cause.json)、[63重放对照](artifacts/after-slice116/replay-comparison.json)、[R191实际评分](artifacts/after-slice116/score-p003-s03-R191-actual.json)、[R191保存与计时](artifacts/after-slice116/saved-musicxml-r191.json)、[R191身份](artifacts/after-slice116/simulator-identities-r191.json)、[JUnit汇总](artifacts/after-slice116/junit-summary.json)、[验证汇总](artifacts/after-slice116/validation-summary.json)。

**下一轮计划项（只继续 D-053）**：按捕获顺序下一未独立冻结系统 **`p003-s04`**（prefix016；前段同门已改但尚未独立truth），生成中性5PNG→两名独立盲读→必要第三仲裁→冻结truth→对 R191 最终源/实捕评分。仍不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。


## 123. 第一百一十八段：p003-s04 中性双盲 80/80 十三字段一致→冻结 truth80→R191 实捕仅 16/80 全 12 字段（64 事件；下声部 16 全对、上声部 48 全非全对且缺 16）→独立审计 14/14（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§122 下一轮=按捕获顺序处理 `p003-s04`（prefix016）中性 5PNG→两名独立盲读→必要第三仲裁→冻结 truth→对 R191 当前最终包实际实捕评分。**本段完成项**：R191 真实 15 页整本实捕裁图生成中性 5PNG→两名全新独立子代理只读中性图盲读（A/B 各 80 事件；13 个比较字段全一致、0 差异）→无需第三仲裁→冻结 truth80→对 R191 真实 15 页整本实际实捕 `p003-s04` 响应独立评分，暴露 D-053 当前真实缺口：R191 每小节输出 24 个上声部 64th/1/12/3:4 tuplet + 8 个下声部 16th/1/4，共 64 事件；冻结 truth 为每小节 32 个上声部四梁 64th/1/16 + 8 个下声部双梁 16th/1/4，共 80 事件。下声部 16 事件全部 12 字段精确；上声部 48 事件全非全对，且按声部顺序对齐缺 16 条（两小节各 8 条）。独立审计 14/14。

### 123.1 中性输入、双盲零差异与冻结 truth

- **中性输入**：R191 实捕 [`016-p003-s04.crop.png`](artifacts/after-slice116/app-request-capture-r191/016-p003-s04.crop.png) SHA **`ab93d3f6b5103859eaac504e6305c050bd7307ff0e8b44e6f53df4a36ba1f624`**；[`prepare_d053_slice117_neutral.py`](prepare_d053_slice117_neutral.py) 仅 RGB 转换与 2 倍 Lanczos/重叠裁切，生成 [`neutral/p003-s04/`](artifacts/after-slice117/neutral/p003-s04) 五 PNG（whole-original 2364×278；whole-2x 4728×556；left/middle/right tile）及 metadata；未读识别器输出。whole-original SHA **`3428962b9fd8491899feb99cd8bed6010ba714df14c45d3234f008630400d0ca`**。
- **双盲独立读**：A[`blind-a-p003-s04.json`](artifacts/after-slice117/blind/blind-a-p003-s04.json) SHA **`352b4d520a0b15a0879405d50dd8dcb618df689be455e5bc344093e6a64d8034`**；B[`blind-b-p003-s04.json`](artifacts/after-slice117/blind/blind-b-p003-s04.json) SHA **`83c20a1f97d7db854c082eff8866dcc7fd3991b8f0874b5fac7c6974cea0cd44`**。两位均声明只读五张中性图；各 80 事件/64 物理符头；每小节 40（upper32+lower8）；类型 64×64th + 16×16th；16 个共享物理符头/32 个 shared_notehead 事件；每小节上下声部各自可见书写总量均 1/2 全音符（2 四分拍）；无休止/附点/连音/装饰音/tie/slur；印刷小节号 m1=48、m2=null；无可见拍号/调号/升降号。
- **规范化比较**：[`compare_d053_slice117_blind.py`](compare_d053_slice117_blind.py) 输出[blind-comparison-p003-s04.json](artifacts/after-slice117/blind-comparison-p003-s04.json) SHA **`ca22396167a19b61cebd3e234d71814d2499f74012cf8c37b0d7729270317078`**：同事件键集、80/80 事件在 13 个字段全部一致、字段差 0；坐标最大差 x 0.9px、y 0.9px；tie/slur 均空且一致；`third_arbiter_needed=false`。
- **冻结 truth**：[`truth-p003-s04-visible-full.json`](truth-p003-s04-visible-full.json) SHA **`d00ca60e9e31132dd12920d84833bc6be3748527c50235d06fe05be8a210520c`**，由 [`freeze_d053_slice117_p003s04_truth.py`](freeze_d053_slice117_p003s04_truth.py) 只用两份盲读、比较与中性 metadata 冻结；A 作冻结来源、不改任一盲读。真值 80 事件=[40,40]；voice1 64/voice2 16；64th 64/16th 16；64 物理符头，16 个共享头（每小节列 1,5,9,13,17,21,25,29，同列上下事件同音高同 onset）共 32 shared 事件；无休止/grace/dot/tuplet/alter。上声部每小节 32 个 onset 0,1/64,…,31/64 全音符（转换为四分拍后 0,1/16,…,31/16），每音 1/64 全音符；下声部每小节 8 个 onset 0,1/16,…,7/16 全音符，每音 1/16 全音符；每声部每小节均收于 2 四分拍。四梁 64th 按字面读，不作三连音缩放；未印拍号/调号不裁定。
- **读法明细**：每小节 8 组 × 4 列，列型 L-U-U-U（L 为上下共享符头：下声部双梁 16th，同时上声部四梁 64th；后三列为普通上声部四梁 64th），共 32 上声部事件/8 下声部事件。B 盲读提及共享头处上声部四梁、下声部双梁，均按可见符梁计；无图中三连音数字/括线。

### 123.2 R191 实际评分、缺口事实与独立审计

- **真实源**：R191 最终 release（source **`9110423db56c34cced22c4df682975a31a263de51f10e43543e54ed7a5f9162e`**）在全新空模拟器真实 15 页整本中实际捕获的 [`016-p003-s04.response.raw.json`](artifacts/after-slice116/app-request-capture-r191/016-p003-s04.response.raw.json)（line_result SHA **`32565de9d0d2020eb7a6f9872a3fae660a9eb782ef1e4e5200857a7a2f77b25e`**）。
- **评分**：[`score_d053_p003s04_slice117.py`](score_d053_p003s04_slice117.py) 输出[score-p003-s04-R191-actual.json](artifacts/after-slice117/score-p003-s04-R191-actual.json) SHA **`6819464f8b833523a0fc9e1ba0a22aaf8e4762fc6f78e822963967e72a6a5136`**。真值 80；实际观测 **64** 事件（每小节 32，音高/类型呈现 48 个上声部写为 64th/1/12/3:4 tuplet、16 个下声部 16th/1/4）。**全 12 字段精确仅 16/80**；8 语义字段精确 16/80；音高三元组精确 42/80；缺 16 条/多 0 条；字段差计数 `{duration:64,tuplet:64,octave:28,onset:62,step:35,measure_ordinal:16,kind:16,type:16,dots:16,voice:16,grace:16,alter:16}`。精确的 16 条恰为全部下声部 16 事件；上声部 48 条均非全 12 字段精确。缺失 16 条按“小节→声部→类别”稳定顺序落于两小节上声部第 25–32 顺序（每小节 8 条），但因声部内对齐，不能把此顺序误当作图上实际缺列；图上缺口是什么以及为何实际把共享低符头的上声部漏掉/写为 3:4 三连音，须下一轮用冻结 truth 与真实 raw/像素/几何查根因，不能由本轮措辞猜定。实际每声部每小节可见时长仍收于 2 四分拍（下声部 16 条全精确；上声部 48 条时长 1/12 tuplet 导致总量也 2）。
- **独立审计**：[`audit_d053_slice117_p003s04_truth.py`](audit_d053_slice117_p003s04_truth.py) **14/14 通过**（[报告](artifacts/after-slice117/audit-r191-p003s04-blind-truth-and-score.json) SHA **`d7acfde25964f133f02f7db07a776955f0f7b927dafb9c9c85b3e5e1a666b9e1`**）：核源图/五中性 PNG/双盲 SHA 与只读声明、80/13 字段零差异、冻结 truth 逐字段来自 A、80 事件结构、16 共享头、每声部时钟闭合、R191 line_result 摘要与 source、实际 64 事件计数、16/80 精确/16 缺/0 多、独立重算字段差计数一致、权重/params/源码未变、产品未改。
- **覆盖**：冻结独立可见真值增至 **42/63 系统、2539/3226 事件**（新增 p003-s04 1 系统 80 事件）；联合独立书写音高+节奏/声部 **32 系统 1893 事件**；余 **21 系统 687 事件**。整本全字段严格 >99% 仍未达、G-A 未达；G-B 本段无新实测，仅沿用既有 R191 模拟器诊断且不作验收；未上真实 iPad。D-053 唯一 running、未验收，公开队列 50 不动，不开始 #06；本段新登记独立缺陷 0。

**下一轮计划项（只继续 D-053）**：只处理 R191 真实 `p003-s04` 的缺口——用冻结 truth 与当前真实 raw/归一化像素/五线谱几何查证：为何每小节 24 个上声部事件被写成 64th/1/12/3:4 三连音、16 条上声部共享低符头事件缺失、以及下声部 16 条虽精确但全曲其他差异；证据唯一确定后才按通用窄门单修并做聚焦单测/全回归/固定 63 重放/重建最终包真实 15 页整本，独立评分复验；不靠改期望、补默认值、猜三连音或删实际可见事件，不开始 #06、不宣称 D-053/G-A/G-B/iPad 通过。


## 124. 第一百一十九段：p003-s04 raw 根因定位为既有双声部 3:4 门；发现 p003-s02 冻结 truth 与其自身像素证据冲突，先独立复读再改产品（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§123 下一轮=以冻结 truth 与真实 raw/像素/几何查 p003-s04 缺口根因，证据唯一才通用窄修。**本段完成项**：R191 当前源真实 p003-s04 raw 探针 79 行/64 raw 音符，按小节 32 行（24 `stem_dir=up` + 8 `stem_dir=both`，左到右严格 `LUUU`×8），64 物理符头全部已检测到；实际输出 64 事件（每小节 24×64th/1/12/3:4 + 8×16th/1/4）来自既有 `_reconcile_two_voice_64th_tuplets_over_lower_16ths`。对照冻结 truth80，该既有门把 16 个 both 共享头只算成下声部 16th，漏掉它们同时也是上声部四梁 64th 的 16 条事件，并把余下 24 条上声部硬写成 3:4 三连音以补满 2 四分拍。**更关键的新发现**：此前 p003-s02 冻结 truth64 声明 shared 事件=0、上声部 48；但它自己的 raw 也是每小节 24 up+8 both、`LUUU`×8，且既有独立像素审计明确测得全部 16 个 both 头均有上 4 梁+下 2 梁（`all_L_up4_and_down2=true`）。这与 p003-s04 的 80 事件结构相同，提示 p003-s02 旧 truth 很可能漏计了这 16 条共享头在上声部的 64th（应为 80 而非 64）。本段未改产品源码/测试/权重/params/契约/truth，亦未重建或重放；新增独立缺陷编号 0；D-053 仍 running、未验收。

### 124.1 真实 raw 与既有门的根因证据

- **raw 探针**：[`inspect_d053_slice118_raw.py`](inspect_d053_slice118_raw.py) 从 R191 实捕 [crop](artifacts/after-slice116/app-request-capture-r191/016-p003-s04.crop.png) 复跑当前源 `9110423d…` 的本地检测，得到 [p003-s04.raw-adaptive.json](artifacts/after-slice118/raw-probe/p003-s04.raw-adaptive.json) SHA **`9824723bd282b99da847bd31550362696416b59fe90c63ae90e3f2fc055105bc`**，79 行=64 note（47 note_64th +17 note_32nd，其中 16 `stem_dir=both`、48 up）+8 beam+3 barLine+clef+span+grp+measure；归一化图 [p003-s04.normalized.png](artifacts/after-slice118/raw-probe/p003-s04.normalized.png) SHA **`5b11ca051c3dbfc68d188fcf99385b1efc0e3bacc4ed6d037b17115081f7703f`**。raw 探针 line_result 与 R191 实捕事件逐项相同（仅继承/派生 meter uncertainty id 文案不同），探针 line SHA `e57e88b3…d682b`。
- **结构**：m1/m2 各有 32 个物理头：24 个仅 up 的四梁 64th +8 个 both 共享头；both 头位置都是 x≈183,310,440,568,698,826,958,1087（m1）和相应 m2，x 序 `LUUU`×8。冻结 truth 要求：每个 both 头生成 2 个事件（voice1 64th + voice2 16th），24 个 up 头各生成 1 个 voice1 64th，合计每小节 32 个 voice1 64th +8 个 voice2 16th=40，80 总。
- **实际输出**：R191 实捕/当前源 probe 为 64 事件：每小节 24 个 voice1 64th（duration 1/12、tuplet 3:4）+8 个 voice2 16th（1/4）；下声部 16 条与 truth 全 12 字段精确，16 个共享头的上声部 64th 缺失，而且余下 24 条上声部本应是 1/16 的直写 64th 却被写成 1/12 三连音。根因定位为既有通用门 `_reconcile_two_voice_64th_tuplets_over_lower_16ths` 的判别条件（详见 [诊断 JSON](artifacts/after-slice118/diagnosis-p003-s04-root-cause-and-p003s02-truth-conflict.json) SHA **`e0d0801aa329687adfc983d64cae94c5fa2b7f2911a716b1622ce9b0d420fc19`**）。

### 124.2 p003-s02 truth 冲突与处理决定

- **既有 p003-s02 truth**：[truth-p003-s02-visible-full.json](truth-p003-s02-visible-full.json) SHA `6f148491…8fbf96`，64 事件=[32,32]、voice1 48/voice2 16、64th 48/16th 16、shared 事件 0、physical heads 64。该 truth 由 slice113 双盲+第三仲裁在“24 上声部 64th +8 下声部 16th、每个下声部 16th 为前一组三音之后/左偏移”解释下冻结。
- **冲突事实**：同一 p003-s02 的 raw probe 仍有 64 物理头，每小节 24 up+8 both、`LUUU`×8；slice114 独立像素审计在 `all_L_up4_and_down2=true` 对两小节全部 16 个 both 头记录了“上 4 条粗梁 + 下 2 条粗梁”，`all_U_up4_only=true`。按 s04 已由两名新盲读独立确认的“同一物理符头双声部=两条事件”口径，p003-s02 这些 both 头也应各产生上声部 64th + 下声部 16th，于是 truth 应为 80 而非 64。
- **处理**：本段**不改** p003-s02 旧 truth，也**不改**产品中的 `_reconcile_two_voice_64th_tuplets_over_lower_16ths` 门来“迁就”某一个分数；先独立复读 p003-s02 的中性 5PNG、必要第三像素/记谱仲裁，确认共享头是否属上声部。若确认 80，则将其作为显式更正的 truth（保留旧文件/旧审计与更正原因），再统一处理 p003-s02/s04 的共享头规则和全部回归；若确认 64，则找出两种图式在像素/结构上的真实区分条件再窄修。当前不声称 p003-s04 已修、不声称 D-053 验收。覆盖口径暂维持 42/63 系统 2539/3226 事件、联合 32/1893（p003-s02 truth 未改）；整本 >99%/G-A/G-B/iPad 未达或未测，公开队列 50 不动，不开始 #06。

**下一轮计划项（只继续 D-053）**：对 p003-s02 中性 5PNG 做全新独立复读/必要仲裁，专门裁定 16 个 both 头的上声部共享事件和 3:4 vs 直写 64th；据此更正或维持旧 truth 并留完整审计。只有 truth 争议解决后，才修改 `_reconcile_two_voice_64th_tuplets_over_lower_16ths` 的统一通用规则，做聚焦单测/全套回归/固定 63 重放/重建最终包真实 15 页复验；不降门、不按产品输出倒改 truth、不开始 #06。

## 125. 第一百二十段：p003-s02 中性复读 80/80 零差→校正 truth 为 80→删除旧共享头 3:4 门；p003-s02/s04 均 80/80，R192 真实 15 页整本，独立审计 12/12（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§124 下一轮=对 p003-s02 中性 5PNG 全新独立复读/必要仲裁，据证据更正或维持旧 truth，再统一修正双声部共享头通用规则并全套复验。**本段完成项**：两名全新独立子代理只读未改的 slice113 中性 5PNG 与 metadata，各自登记 80 事件；13 个计分字段 80/80 零差异，无需第三仲裁；据新双盲把 p003-s02 truth 校正为 revision 2（80 事件、64 物理头、32 个 shared 事件实例），旧 truth v1 与旧审计逐字节保留。产品删除误把共享头只当 voice2、并把其余上声部写成 3:4 三连音的旧门；既有通用共享 16 分下声部投影保留。Python **150/150**、四套 JVM **1443/1443**、`installDist`/release exit0；固定 63 重放 **63/63 新源、61 同 R191、仅 p003-s02/s04 变**，两者 replay 与 R192 实际实捕均 **80/80 全 12 字段**。R192 全新空模拟器真实 15 页整本 **15/15 READY、15/15 SAVED、XCTest 1 passed/exit0**；实际 **63/63 HTTP200 新源、63/63 与重放逐字节同**；保存仅第 3 页与整本变。独立审计 **12/12**。D-053 仍 running 未验收，整本严格 >99%、同一最终包单页 ≤10.0 秒与真实 iPad 均未宣称达标。

### 125.1 中性复读、零差与 revision-2 truth

- **中性输入不变**：沿用 slice113 的 p003-s02 五张中性 PNG + metadata；它们来源是 R189 实捕 [`014-p003-s02.crop.png`](artifacts/after-slice112/app-request-capture-r189/014-p003-s02.crop.png) SHA `b8af8072…a7b14`（完整 SHA 见 §119/JSON），metadata SHA **`eae2f884…f17c4`**，整图 SHA **`4ceb09a1…101f0`**；本段未重做预处理，也未改这些输入。
- **两名全新独立复读**：A[`blind-a-p003-s02.json`](artifacts/after-slice119/blind/blind-a-p003-s02.json) SHA **`f6fbb24c…a807`**、B[`blind-b-p003-s02.json`](artifacts/after-slice119/blind/blind-b-p003-s02.json) SHA **`7119d1d3…47ee`**；均只读同样的中性五图（声明并哈希绑定），各 **80** 事件、**64** 物理符头、**2** 小节、每小节 **40** 事件、每小节 **32** 上声部四梁 64th + **8** 下声部两梁 16th、**16** 个共享物理符头（每小节 8 个，位于第 1,5,9,…,29 列）。每个共享头均有独立上/下符干，向上 4 条粗梁、向下 2 条粗梁；两读者都明确每个共享头必须产生 voice1 与 voice2 两个事件。无印刷三连音数字/括线/休止/附点/tie/slur，m1 印刷号 44、m2 未印。
- **独立复核比较**：新脚本 [`compare_d053_slice119_blind.py`](compare_d053_slice119_blind.py) 输出 [blind-comparison-p003-s02.json](artifacts/after-slice119/blind-comparison-p003-s02.json) SHA **`3dc447c5…41a4`**：同事件键集（以 measure+onset+voice 配对）80/80，13 个比较字段 **0 差异**；x 最大差 **0.8px**、y 最大差 **1.0px**；共享物理/事件数、印刷号、无 tuplet/休止/附点/连音/临时变音均一致；`third_arbiter_needed=false`。因此不需要第三仲裁，也不再沿用旧仲裁 C 的 3:4 解释。
- **更正 truth（保留 v1）**：旧 `truth-p003-s02-visible-full.json`（SHA **`6f148491…f96`**，revision 1，64 事件、shared=0）先逐字节保存为[`prior/truth-p003-s02-visible-full.v1.json`](artifacts/after-slice119/prior/truth-p003-s02-visible-full.v1.json)；[`freeze_d053_slice119_p003s02_truth_r2.py`](freeze_d053_slice119_p003s02_truth_r2.py) 仅从新双盲、比较与中性 metadata 生成 revision 2，写回 canonical truth：[`truth-p003-s02-visible-full.json`](truth-p003-s02-visible-full.json) SHA **`12b1112c…51b5`**。**80 事件 [40,40]；voice1 64/voice2 16；64 个 64th（1/16 四分拍）+16 个 16th（1/4 四分拍）；32 个 shared 事件实例=16 对；无休止/grace/dot/tuplet/alter；上声部 onset 0,1/16,…,31/16、下声部 0,1/4,…,7/4；每声部每小节均 2 个四分拍；印刷号 44/null。**
- **旧真值错误与新真值证据**：旧 v1 只把每个共享头向下的两梁 16th 算作下声部事件、漏掉同头向上四梁的上声部 64th，并把剩余 24 个上声部解释为 3:4；新两读独立测得每小节 32 个直写四梁 64th（其中 8 个与下声部共享头），无任何 tuplet 数字/括线，故 revision 2 替换 v1 的 shared/type/duration/tuplet 等字段。旧 v1 与旧 slice113 audit 不删除，作为历史保留；当前 truth 只用 r2。
- **独立审计（r2）**：[`audit_d053_slice119_p003s02_truth_r2.py`](audit_d053_slice119_p003s02_truth_r2.py) **15/15 通过**（[报告](artifacts/after-slice119/audit-r191-p003s02-revised-truth-r2-and-before-fix-score.json) SHA **`a6882fe8…b6f2`**）：不导入 compare/freeze/score；核对所有输入/旧 truth/新 truth 哈希、A/B 13 字段零差、80 事件结构/声部时钟/16 个共享对、两读者对 16 个共享头分别报告 4 上梁/2 下梁/独立双干、独立像素仍测 5 条谱线（`[138.5,154.5,168.5,182.5,198.5]`）与 64 个符头团块并一一对应；并记录 R191 当前源在该旧门下对新 truth 仅 **16/80** 全字段（64 观测、16 缺、0 多）作为修复前诊断。

### 125.2 删除错误通用门与全套回归

- **仅一个通用修正**：[`semantic_producer.py`](../../../../tools/local-pitch-detector/semantic_producer.py) 删除 `_reconcile_two_voice_64th_tuplets_over_lower_16ths` 及其专用 `THREE_AGAINST_FOUR_64TH_TUPLET_WARNING` 和调用/警告接入；该旧门正是把 8 个共享头只保留为 voice2、把余下 24 个 voice1 改成 64th/1/12/3:4、从而在每小节丢掉 8 条共享上声部 64th 的唯一来源。既有通用 `_project_shared_notehead_beamed_16th_lower_voice_events` 保留：先按逐音四梁读到每小节 32 条 voice1 64th/1/16，再在其上追加 8 条共享下声部 voice2 16th/1/4。**没有新增或调整检测阈值、raw 行、权重、params、契约或期望；没有 system_id 特判；p003-s02 与 p003-s04 走同一通用路径。**
- **测试**：删除只验证错误 3:4 语义的旧单测 `test_concurrent_three_against_four_64ths_require_both_stem_sides_and_full_order`；继续保留并运行 `test_shared_16ths_under_four_bar_64th_stream_require_complete_measure_proof`（正例 32 upper+8 lower=40、反例不投影）。Python 全量 **150/150 OK**（[日志](artifacts/after-slice120/logs/python-unittest.log)、exit0）；四套 JVM `--rerun-tasks` **1443/1443**（核心识别380 / MusicXML104 / App930 / CLI29，0 失败/0 错误/0 跳过，[日志](artifacts/after-slice120/logs/gradle-regression.log)）；`:tools:recognition-cli:installDist` 和 `MODE=release bash ios/build_app.sh` 均 exit0。
- **源码/包身份**：semantic SHA **`39569a62…268f`**，test SHA **`fac95b54…83ec`**；worker source **`d50be5469b491f7fd722a328ca533ad32bd1483dfcbdaca1317bc1509e5fd6dd`**，`lock.json` 与 `LocalRecognitionHost.kt` 同值；权重 `0d62838e…22cd`、params `20a813f4…9b55`、cpu 未变；release 可执行 **`de4c075e3e2c66706fe0870295b1d568443935c0f50984240b3a4874c7cb44d3`**。
- **固定 63 重放**：使用 R189 的 63 份真实请求，以新源重放并对 R191 实际包基线比较（[重放汇总](artifacts/after-slice120/replay/replay-summary.json)、[精确差量](artifacts/after-slice120/replay-comparison.json)）：**63/63 新源，61 份 line_result 与 R191 逐字节相同，恰 p003-s02、p003-s04 两份改变**；两个目标 replay 对各自冻结 truth 均 **80/80 全12字段**（[s02](artifacts/after-slice120/replay-score-p003-s02.json)、[s04](artifacts/after-slice120/replay-score-p003-s04.json)）。
- **修复后输出形态**：p003-s02 与 s04 每小节均为 32 条 voice1 直写 64th/1/16、8 条 voice2 16th/1/4；id 重新连续，旧错误 3:4 warning 被移除，新增四梁 64th 与共享头两梁下声部 warning；实际与 replay 全部一致（见下）。没有改真实输入或给缺失事件补默认值。

### 125.3 R192 全新空模拟器真实 15 页整本与评分

- **最终包与隔离身份**：新源重建 release 后，`simctl create` 全新空 iPad Pro 13-inch (M5) 模拟器 **D053-FinalEntry-R192** UDID **`DC13E523-1B14-4EAE-87E9-496057080379`**（不是从旧设备克隆；[身份](artifacts/after-slice120/simulator-identities-r192.json)）；候选 app 可执行与实装副本同 SHA `de4c075e…44d3`；唯一原 15 页 PDF 夹具 SHA **`36f29a89…70b1`**；宿主端口 18958、捕获代理 18956；[宿主身份](artifacts/after-slice120/logs/host-identity-r192.json) source=`d50be546…6dd`、权重/params 同前。
- **真实 UI**：启动→导入原 15 页→逐页识别/校对确认保存→整本打开→杀进程重开；**15/15 READY、15/15 SAVED**，整本打开与重开均 **`第 1 / 28 页`**，XCUITest **1 passed / 0 failed / 0 skipped、exit0、684.061 秒**（[日志](artifacts/after-slice120/logs/xcodebuild-r192-full.log)、[xcresult摘要](artifacts/after-slice120/logs/xcresult-summary-r192.json)）。
- **实际实捕**：捕获代理 **[63/63 HTTP 200](artifacts/after-slice120/logs/proxy-r192-requests.jsonl)**，全部 source 新值 `d50be546…6dd`；**63/63 line_result 与当前固定重放逐字节相同**；相对 R191 实际实捕 **61 份同、恰 p003-s02 与 p003-s04 变**（[实际捕获汇总](artifacts/after-slice120/actual-capture-r192-summary.json)），没有未登记的第三系统外溢。
- **实际评分（两目标均 80/80）**：R192 实际 p003-s02 对 revision-2 truth **80/80 全12字段**、语义80、音高80、缺0多0、字段错配 `{}`（[s02评分](artifacts/after-slice120/score-p003-s02-R192-actual.json)）；R192 实际 p003-s04 对既有 truth80 **80/80 全12字段**、语义80、音高80、缺0多0、字段错配 `{}`（[s04评分](artifacts/after-slice120/score-p003-s04-R192-actual.json)）。与修复前 R191 实际在新 truth 下仅 16/80（p003-s02）和旧真值下仅 16/80（p003-s04）相比，两个共享头上/下声部事件和生产字段都按真值恢复；未以改 truth 掩盖别的系统。
- **保存落盘**：相对 R191 的 15 页与整本文件，**仅 `rqp-36f29a89b7d1cbfb-3.musicxml` 与整本 `mx-book-36f29a89b7d1cbfb.musicxml` 改变，其余14页逐字节同**；整本 **3286 note（R191 3254 +32）、54 rest、1002 time-modification、227 小节、850057 字节**，整本 SHA **`b6bd76a8…8191`**（[保存明细](artifacts/after-slice120/saved-musicxml-r192.json)）。
- **诊断计时（非 G-B）**：R192 模拟器 confirm→READY **min 5.628 / max 11.918 / median 7.519 秒**；**第 1 页 11.918 秒 >10 秒**；tap→READY min 8.14 / max 14.47 秒；本次仅模拟器 release 诊断，不是 iPad 真机，也不是同一最终包 G-B 达标声明（[诊断计时](artifacts/after-slice120/r192-app-timings.json)）。本次实测显示单页 ≤10.0 秒仍**未**达到，不能宣称 G-B。

### 125.4 独立审计、覆盖与下一轮

- **独立审计**：[`audit_d053_slice120_p003s02_r2_release.py`](audit_d053_slice120_p003s02_r2_release.py) **12/12 通过**（[报告](artifacts/after-slice120/audit-r192-p003s02-r2-shared-release.json) SHA **`cade2758…eaea`**）：不导入生产/测试/评分模块；核哈希、旧门删除与新共享投影存在、Python150/150、JVM1443/1443、installDist/release exit0、锁/宿主身份、R192 全新模拟器同二进制/夹具、63 重放与 R192 实捕同源、两目标 80/80、保存仅两文件变、UI/计时边界。
- **覆盖**：冻结独立可见真值 **42/63 系统、2555/3226 事件**（p003-s02 由旧64更正为80，新增16）；联合独立书写音高+节奏/声部 **32 系统、1909 事件**；余 **21 系统、687 事件**。整本全字段严格 **>99%（G-A）未达**；同一最终包单页 **≤10.0秒（G-B）未达**（R192 模拟器诊断第1页超10秒）；**未上真实 iPad**。D-053 仍唯一 running、未验收，公开队列 50 不动，不开始 #06；本段新登记独立缺陷 0（旧 truth 冲突已在 D-053 内显式更正并保留审计链）。
- **验证汇总**：[validation-summary.json](artifacts/after-slice120/validation-summary.json) SHA **`ef05fe8a…4bbb`**。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理下一未冻结完整可见真值系统 **`p004-s01`（prefix017）**——用 R192 真实 15 页整本实捕裁图中的 p004-s01 生成中性 5PNG→两名独立盲读→必要第三独立像素/记谱仲裁→冻结 truth→对 R192 当前最终包实际实捕评分；只在证据唯一时按通用根因单修并单测/全回归/固定63重放/重建最终包真实15页复验，不凭产品输出倒改真值；不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 126. 第一百二十一段：p004-s01 双盲 61/61 零差→冻结 truth→R192 实际仅 48/61→共享混合低声部与 beam 边沿两处通用窄修→R193 真整本实捕 61/61 全 12 字段、独立审计 24/24（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§125 下一轮指定按捕获顺序处理下一未冻结系统 `p004-s01`（prefix017）。**本段完成项**：从 R192 实捕原图生成中性 5PNG；两名全新独立读者各得 **61 事件**，13 个计分字段零差、无第三仲裁；冻结 `truth-p004-s01-visible-full.json`（61 事件、53 物理头、7 个共享头/14 共享事件、1 个四分休止；`[26,35]`、voice1 53/voice2 8）。R192 最终包实际仅 **48/61**：7 个共享低声部事件全缺，D5 被误判 32 分、其 rest/onset 错位。新增两条无 `system_id` 特判的通用证明并复验：**R193 全新空模拟器真实 15 页整本** 15/15 READY/SAVED、XCTest 1 passed exit0；**63/63 实际响应=新源重放、相对 R192 仅 p004-s01 变**；R193 实际 p004-s01 **61/61 全 12 字段**、缺0多0错配 `{}`。D-053 仍 running 未验收；整本 >99%、同包单页 ≤10.0 秒与真实 iPad 均未宣称达标，公开队列 50 不动，不开始 #06。

### 126.1 中性 5PNG、双盲零差和 p004-s01 truth

- **中性输入**：沿用 R192 实捕 `017-p004-s01.crop.png`（SHA `ebec2ae8…2a`，2364×264）只做 RGB 保存、2× Lanczos 与三块重叠裁图；[metadata](artifacts/after-slice121/neutral/p004-s01/neutral-metadata.json) SHA **`6e02ee78…6f9b`**、whole-original SHA **`13b78f78…2305`**。制作脚本 `prepare_d053_slice121_neutral.py` 未读取产品输出或旧 truth。
- **两名全新独立读者**：只读五个中性 PNG 与 metadata；[A](artifacts/after-slice121/blind/blind-a-p004-s01.json) SHA **`8c079ffc…c48bb`**、[B](artifacts/after-slice121/blind/blind-b-p004-s01.json) SHA **`e4462265…35d0`**。两者各 61 事件（60 note + 1 quarter rest）、53 物理头、7 个共享头（m1 4/m2 3）、14 个共享事件实例；m1 26/m2 35，voice1 53/voice2 8，type 64th48/16th7/32nd2/eighth2/quarter2（含1休止）。[比较](artifacts/after-slice121/blind-comparison-p004-s01.json) SHA **`56de8afe…5641`**：同键集、13 字段零差，x/y 最大差 **0.5/0.4 px**；都读印刷号 50、无调号/临时变音/附点/连音数字、只有上方 B4→A4 圆滑线、无 tie。A 的顶层 `counts_shared_notehead_events=7` 实际写的是共享物理头数，其 61 个事件 flags 自身为14；B 将物理7/事件14分开写；原始文件不改，比较报告记录该命名差异，事件级完全不差，因此**无需第三仲裁**。
- **冻结 truth revision 1**：[truth-p004-s01-visible-full.json](truth-p004-s01-visible-full.json) SHA **`b5f989d339ff2abeadc93dcefb1aafc7fcd03fd30b76f0e63dfc122858091371`**。61 事件，`[26,35]`，voice1 53/voice2 8，53 物理头=53 列；7 个共享头各登记两个声部事件（14 事件）。m1: voice1 16×64th、D5 16th、B4/A4 32nd、G4/E4 16th；voice2 4×共享16th（A3,E4,A4,A4）+ 1 quarter rest（onset 1）；m2: voice1 32×64th，voice2 共享 A3 quarter + E4 两个 eighth（onset 1、3/2）。每声部每小节合计2个四分拍。上方 B4→A4 弧线另记 `observed_slurs_not_scored`，两读共同的未决浅色斜划不入事件。

### 126.2 R192 实际基线与两条通用窄修

- **R192 实际基线**：[score-p004-s01-R192-actual.json](artifacts/after-slice121/score-p004-s01-R192-actual.json)：旧最终包 source `d50be546…` 实际仅 **48/61 全12字段**（54 个观测=53 上声部音+1休止，缺7、多0）。7 个缺失全是共享低声部事件；m1 当前 `rest` 在 onset0 而非 truth 的 onset1；D5 被写 32nd/1/8，使其后 voice1 共5个事件的 type/duration/onset 错位（type 错8、onset错12）。
- **通用窄修一**：`_project_shared_notehead_mixed_rhythm_lower_voice_events` 只在以下同时成立时补全低声部：上声部完整具体 clock=2；本测量所有 raw both 头都映射到具体 voice1 64th；每个共享头的实际灰度只证明一种向下形状（无旗普通 stem=quarter、一条厚下梁=eighth、两条厚下梁=16th）；把新低声部与已有 rest 按印刷 x 排序后刚好填满 0..2；无系统名特判，不发明 rest。m1 加4个共享16th并把原 rest 移到 onset1；m2 加 A3 quarter、E4 两个 eighth；现有上声部首事件、音高、bbox、confidence、关系均保持。
- **通用窄修二**：`_leading_beam_up_stem_two_bar_evidence` 只处理原本没有 covering beam 的 raw `note_32nd` + `stem_dir=up`：唯一高置信 beam 在 note box 右缘 0–8px 内且在其上方，归一化像素证明 stem 长≥2.8 个头高、恰好两条厚梁、第三梁即拒绝、bar 与 beam 垂直范围重叠、分数有限在 0..1。D5 由 32nd/1/8→16th/1/4；其余既有 gate/阈值/raw/模型不变。
- **身份、测试与构建**：`semantic_producer.py` SHA **`cc690779…ada9`**、`test_semantic_producer.py` **`5523eabe…5595`**；lock `7998de54…fb82` 与 `LocalRecognitionHost.kt` `d87c3b49…cf17` 都为新源 **`717073ab8865088445ac5de7fce1d41c55919604e3a5af23b7e8272f0ee7dbe7`**；权重/params/cpu未变。Python **153/153**（新增3条：正例+5/1反例、quarter+eighths、leading beam 正例+6反例）、四套 JVM **1443/1443**、installDist/release exit0。release 可执行 **`5c5e88d8f1c5f42c8a34c48e7aaca915c91ffc9f24c034c1a8b2a5f9aa4d3cd4`**。
- **固定 63 重放**：[replay-comparison.json](artifacts/after-slice121/replay-comparison.json)：63 份全为新源；**62 与 R192 实际逐字节同，仅 p004-s01 改**；目标 replay 对冻结 truth **61/61 全12字段**，语义61/音高61，缺0多0、字段错配 `{}`（[replay 评分](artifacts/after-slice121/replay-score-p004-s01.json)）。

### 126.3 R193 全新空模拟器真实 15 页整本

- **隔离身份**：`simctl create` 全新空 iPad Pro 13-inch (M5) 模拟器 **D053-FinalEntry-R193** UDID **`086D216D-0E72-478A-97C1-851CACDC5871`**；实装与候选 app 可执行同 SHA **`5c5e88d8…3cd4`**；唯一原15页PDF夹具 SHA **`36f29a89…70b1`**；宿主/捕获代理端口18958/18956，[simulator 身份](artifacts/after-slice121/simulator-identities-r193.json)、[host 身份](artifacts/after-slice121/logs/host-identity-r193.json) source 均为 `717073ab…`。
- **真实 UI 整本**：启动→导入原15页→逐页识别/校对确认/保存→整本打开→杀进程重开；**15/15 READY、15/15 SAVED**，整本打开与重开均 **`第 1 / 28 页`**，XCUITest **1 passed / 0 failed / 0 skipped、exit0、696.491 秒**（[日志](artifacts/after-slice121/logs/xcodebuild-r193-full.log)），issues `[0,0,0,0,0,1,0,0,12,7,0,0,0,0,0]`。
- **实际实捕与评分**：捕获代理 [63/63 HTTP200](artifacts/after-slice121/logs/proxy-r193-requests.jsonl)、全部新源；**63/63 与当前固定重放逐字节同**，相对 R192 实际 **62同、仅 p004-s01 变**（[汇总](artifacts/after-slice121/actual-capture-r193-summary.json) SHA `65a79c98…53c0`）。R193 实际 p004-s01 对 truth **61/61 全12字段**、语义61/音高61、缺0多0、字段错配 `{}`（[R193 实际评分](artifacts/after-slice121/score-p004-s01-R193-actual.json)）。
- **落盘**：相对 R192 的15页与整本，**仅 `rqp-36f29a89b7d1cbfb-4.musicxml` 与整本 `mx-book-36f29a89b7d1cbfb.musicxml` 变，其余14页逐字节同**；整本 852118 字节、SHA **`d8a56ae1…52ce9`**、3293 个 note 元素（含54 rest）、35 grace、1002 time-modification、227小节（[保存明细](artifacts/after-slice121/saved-musicxml-r193.json) SHA `fb4cb589…d9f4`）。
- **诊断计时（非 G-B）**：R193 模拟器 confirm→READY **min 6.724 / max 10.811 / median 8.021 秒**，tap→READY max 13.449；**第1页 10.811 秒 >10 秒**。仅模拟器 release 诊断，不是同一最终包 G-B 达标声明，也不是 iPad 真机。

### 126.4 独立审计、覆盖与下一轮

- **独立审计**：[audit-d053-slice121-p004s01-release.json](artifacts/after-slice121/audit-d053-slice121-p004s01-release.json) SHA **`263ee210…20df`**：不导入 producer/tests/scorer，**24/24 通过**，复核中性/盲读/truth/基线/源码身份/153 Python/1443 JVM/构建/63固定重放/R193实际/落盘/UI/计时边界；`acceptance_claimed_for_D053=false`。
- **覆盖**：冻结独立真值增至 **43/63 系统、2616/3226 事件**（新增 p004-s01 的61事件）；联合独立书写音高+节奏/声部 **33 系统、1970 事件**；余 **20 系统、610 事件**。整本全字段严格 **>99%（G-A）未达**；同一最终包单页 **≤10.0秒（G-B）未达**（R193 模拟器诊断第1页超10秒）；**未上真实 iPad**。D-053 仍唯一 running、未验收；公开队列50，新独立缺陷0，不开始 #06。验证汇总：[validation-summary.json](artifacts/after-slice121/validation-summary.json) SHA **`c0c83b18…c718`**。

**下一轮计划项（只继续 D-053）**：按捕获顺序跳过已有独立节奏/声部真值的 p004-s02、p004-s03，处理下一未冻结系统 **`p004-s04`（prefix020）**：以 R193 实捕原图生成中性5PNG→两名独立盲读→必要第三独立像素/记谱仲裁→冻结truth→对 R193 当前最终包实际实捕评分；真实错漏只在证据唯一时按通用根因窄修并单测/全回归/固定63重放/最终包真实15页复验；不凭产品输出倒改 truth，不开始#06，不宣称 D-053/G-A/G-B/iPad 通过。

## 127. 第一百二十二段：p004-s04 双盲 50/50 零差→冻结 truth→R193 实际 50/50 全 12 字段（未改产品），独立审计 14/14；纠正累计覆盖口径（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§126 下一轮指定按捕获顺序处理下一未冻结完整可见真值系统 `p004-s04`（prefix020）。**本段完成项**：用 R193 实捕 `020-p004-s04.crop.png` 只做 RGB/2× Lanczos/三块重叠裁图得到中性 5PNG；两名全新独立读者各得 **50 事件**，13 个计分字段零差、无需第三仲裁；冻结 `truth-p004-s04-visible-full.json` revision 1（50 事件、46 物理头、4 个共享双干头/8 个共享事件实例、0 个可见休止）。R193 当前最终包实际 p004-s04 **50/50 全 12 字段**（语义 50/50、音高 50/50、缺 0、多 0、字段错配 `{}`）。**本段未改任何产品源码、模型、权重、参数、契约或旧 truth，没有重建、重放或重跑整本 UI**；独立审计 **14/14** 通过。整本 >99%（G-A）、同一最终包单页 ≤10.0 秒（G-B）和真实 iPad 仍未达/未测；D-053 仍唯一 running、未验收，公开队列 50 不动，不开始 #06，新独立缺陷 0。

### 127.1 中性 5PNG、双盲零差与 truth r1

- **中性输入**：源为 R193 实捕 [`020-p004-s04.crop.png`](artifacts/after-slice121/app-request-capture-r193/020-p004-s04.crop.png)，SHA **`eef452574bdfce64ffba0b0b35885ef9a040fcfe93c7e78596fe8aa7670c002b`**，2364×309；[`prepare_d053_slice122_neutral.py`](prepare_d053_slice122_neutral.py) 只做 RGB 转换、2× Lanczos、三块重叠裁图，不读取产品/旧 truth；[neutral-metadata.json](artifacts/after-slice122/neutral/p004-s04/neutral-metadata.json) SHA **`99431448…1bb0`**，whole-original SHA **`8eea1a…7839`**。
- **两名全新独立读者**：只读这五张中性 PNG 与 metadata；A [`blind-a-p004-s04.json`](artifacts/after-slice122/blind/blind-a-p004-s04.json) SHA **`2d269c50…16ce`**、B [`blind-b-p004-s04.json`](artifacts/after-slice122/blind/blind-b-p004-s04.json) SHA **`eba1328e…c7c`**。两者各 **50 事件**、**46 物理符头**、**4 个共享双干符头** → **8 个共享事件实例**；小节 `[13,12,13,12]`、voice1 46/voice2 4、类型 `16th×35 / 32nd×6 / eighth×5 / quarter×4`；均读印刷小节号 **56**（仅首小节印号），无休止符、附点、连音组、临时变音、装饰音或 tie；共同记录 5 条梁上弧线（m1 D6→E6、E6→D6；m2 B5→A5；m3 G5→A5、A5→G5）为 slurs，另有 4 条符头间斜向连接记号作为 unresolved（不计事件/不裁技法）。
- **独立比较**：[`compare_d053_slice122_blind.py`](compare_d053_slice122_blind.py) 输出 [blind-comparison-p004-s04.json](artifacts/after-slice122/blind-comparison-p004-s04.json) SHA **`db5fc3c170023c4c7d547cf95688d9418ce5ef425ba20b182dd3afa72ac54dbd`**：两侧事件流 50/50 同键同序，13 个比较字段 **0 差异**，x 最大差 **0.5px**、y 最大差 **0.8px**；印刷号、tie、slur、共享头均一致，`third_arbiter_needed=false`，不需第三仲裁。
- **冻结 truth revision 1**：[truth-p004-s04-visible-full.json](truth-p004-s04-visible-full.json) SHA **`c02dfad3eb55f55bbad2cf90fb71aa118bc8224274591af4726ab8354e0b47d7`**：50 事件，46 物理头；每小节 1 个共享 A3 物理头同时产生 voice1 的 up-stem `16th/1/4 四分拍` 与 voice2 的 down-stem `quarter/1 四分拍`（m1–m4 onset 均 0）；voice1 每小节可见时间线合计 **2 个四分拍**，voice2 每小节只可见 **1 个四分拍**，其余区间**无任何休止符字形**，两读者一致保持未决，不补 rest/half。共享事件 8 个=4 对，`visible_rests=0`、`grace_total=0`、全无 dots/tuplet/alter；打印拍号/调号和技法曲线均未裁定。

### 127.2 R193 实际评分、未改产品与独立审计

- **R193 实际**：读 [`020-p004-s04.response.raw.json`](artifacts/after-slice121/app-request-capture-r193/020-p004-s04.response.raw.json)（R193 最终包 source **`717073ab…dbe7`**、release **`5c5e88d8…cd4`**），独立评分 [score-p004-s04-R193-actual.json](artifacts/after-slice122/score-p004-s04-R193-actual.json) SHA **`ae380c5c…34c6`**：观测 **50 事件**（[13,12,13,12]，voice1 46/voice2 4，同类型分布），**全 12 字段 50/50**、8 语义字段 50/50、音高 50/50，missing 0、extra 0、`field_mismatch_counts={}`；实际 voice2 每小节只有 1 个四分的可见限制被如实保留，未因 truth 而补造事件。
- **不改产品**：当前 `semantic_producer.py` SHA **`cc690779…ada9`**、测试文件 **`5523eabe…5595`**、`lock.json` **`7998de54…fb82`**、`LocalRecognitionHost.kt` **`d87c3b49…cf17`** 与 R193 审计包逐字节同；lock/host source 均 **`717073ab…dbe7`**、权重 **`0d62838e…22cd`**、params **`20a813f4…9b55`**、device `cpu`、release 可执行 **`5c5e88d8…cd4`**；本段不改码/权重/阈值/契约/旧 truth，所以未重跑 Python/JVM/固定 63 重放/新整本；不把沿用旧包说成新验收。
- **独立审计**：[`audit_d053_slice122_p004s04_truth.py`](audit_d053_slice122_p004s04_truth.py) 输出 [audit-d053-slice122-p004s04-truth.json](artifacts/after-slice122/audit-d053-slice122-p004s04-truth.json) SHA **`88ddc4c3…b778`**，不导入 compare/freezer/scorer：重核中性五图/metadata/源裁图哈希、A/B 只读声明与逐事件 13 字段、truth 绑定与 50/46/4 共享对/类型/voice1=2 且 voice2=1 的时间线、R193 响应哈希与 source、对 actual 独立重评分 50/50、当前产品身份未变；**14/14 通过**。它明确记录 `acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_claimed=false`、`GB_claimed=false`、`real_ipad_claimed=false`。

### 127.3 累计口径纠正、边界与下一轮

- **覆盖口径纠账（不是产品缺陷）**：前段累计写的“43/63 系统、2616/3226 事件，余 20/610”是沿用旧 R168 的 3226 分母并多计了 50 条的错误合计。本段直接逐系统去重全部冻结 truth 文件，并重新读 R193 实际 63 份响应：当前 **43/63 系统、2566 条真值事件 / R193 实际 3293 条事件**；联合独立书写音高+节奏/声部 **34 系统、2020 事件**；余 **20 系统、727 事件**。此前 3226 是历史 R168 的旧总量，不是 R193 当前分母；本段按实际证据纠正，未改任何真值期望或硬指标；旧段落原样保留作历史。若后续仍引旧 2616/3226 口径，均以本段独立重算为准。
- **覆盖与硬指标**：43 系统/2566 条独立真值事件，剩余 20 系统/727 事件；整本全字段严格 **>99%（G-A）未达**；同一最终包单页 **≤10.0 秒（G-B）未达**（R193 模拟器诊断第 1 页 10.811 秒 >10，不是真机）；**未上真实 iPad**。D-053 仍唯一 running、未验收；公开队列 50 不动、新独立缺陷 0、不开始 #06。
- **验证汇总**：[validation-summary.json](artifacts/after-slice122/validation-summary.json) SHA **`0e99e669…a726`**。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理下一未冻结系统 **`p005-s01`（prefix021）**——以 R193 实捕原图生成中性 5PNG→两名独立盲读→必要第三独立像素/记谱仲裁→冻结 truth→对 R193 当前最终包实际实捕评分；只有证据唯一时按通用根因窄修并全套回归/63 重放/最终包真实 15 页复验；不凭产品输出倒改 truth，不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。


## 128. 第一百二十三段：p005-s01 双盲 49/49 零差；非计分 m4 开放曲线经第三像素仲裁保持未决→冻结 truth→R193 实际 49/49 全 12 字段（未改产品），独立审计 16/16（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§127 下一轮指定按捕获顺序处理下一未冻结完整可见真值系统 `p005-s01`（prefix021）。**本段完成项**：用 R193 实捕 `021-p005-s01.crop.png` 只做 RGB/2× Lanczos/三块重叠裁图得到中性 5PNG；两名全新独立读者各得 **49 事件**、46 个物理符头、3 个共享双干头（6 个共享事件实例），13 个计分字段零差；比较只对 m4 一条不计分的低位开放曲线的归类提出第三读需求，独立第三像素仲裁确认它没有第二符头、保持未决、不是确定 tie。冻结 `truth-p005-s01-visible-full.json` revision 1（49 事件、46 物理头、3 共享头/6 共享事件、0 可见休止）。R193 当前最终包实际 p005-s01 **49/49 全 12 字段**（语义 49/49、音高 49/49，缺 0、多 0、字段错配 `{}`）。**本段未改任何产品源码、模型、权重、参数、契约或旧 truth，没有重建、重放或重跑整本 UI**；独立审计 **16/16** 通过。整本 >99%（G-A）、同一最终包单页 ≤10.0 秒（G-B）和真实 iPad 仍未达/未测；D-053 仍唯一 running、未验收，公开队列 50 不动，不开始 #06，新独立缺陷 0。

### 128.1 中性 5PNG、双盲零差、第三仲裁与 truth r1

- **中性输入**：源为 R193 实捕 [`021-p005-s01.crop.png`](artifacts/after-slice121/app-request-capture-r193/021-p005-s01.crop.png)，SHA **`7e75eaf5cecfc54accaf27b8ff14bbaeb99650e295b0c72fb26086b1100eb4df`**，2364×312；[`prepare_d053_slice123_neutral.py`](prepare_d053_slice123_neutral.py) 只做 RGB 转换、2× Lanczos、三块重叠裁图，不读取产品/旧 truth；[neutral-metadata.json](artifacts/after-slice123/neutral/p005-s01/neutral-metadata.json) SHA **`2faef28c1345c5b091eb06f9d24c9cbae3671fb75c3626397c6714937294d5e8`**，whole-original SHA **`bcbe19f2302c5f3fb28034ef1a529a47b63489b5e0a972249024799d2759adcd`**。
- **两名全新独立读者**：只读这五张中性 PNG 与 metadata；A [`blind-a-p005-s01.json`](artifacts/after-slice123/blind/blind-a-p005-s01.json) SHA **`18911a38fa4361f8d7fb21fc98b83d51c99d998abc4f9b97892cc1ecaf30ced8`**、B [`blind-b-p005-s01.json`](artifacts/after-slice123/blind/blind-b-p005-s01.json) SHA **`79886bc341f2213fbfc7f80c5bb6f9ee14bd44596298db52e4b7c69f02b56c08`**。两者各 **49 事件**、**46 物理符头**、**3 个共享双干符头** → **6 个共享事件实例**；小节 `[13,12,16,8]`、voice1 45/voice2 4、类型 `16th×35 / 32nd×4 / eighth×6 / quarter×3 / half×1`；无休止符、附点、连音组、临时变音或装饰音。首小节谱表上方可见小号斜体数字 **60**（两读者均只作可见印刷文字候选；非拍号）；无可见拍号/调号；无确定 tie。共同记录 3 条梁上弧线（m1 D6→E6、m1 E6→D6、m2 B5→A5）为 slurs，另有 2 条 m1 斜向连接符为 unresolved（不计事件/时长）。
- **共享符头**：m1–m3 开头各一个实心低音 A3，同一符头同时有向上接符梁的符干（voice1、16th、onset 0、时值 1/4 四分拍）和独立向下无尾符干（voice2、quarter、onset 0、时值 1 四分拍）；m4 低音 A3 是空心二分音符（voice2、half、onset 0、时值 2 四分拍），只有下符干，不是共享头。m1–m3 的 voice2 只可见 1 个四分拍、余下区间无休止字形，未补造；m4 的 voice2 可见合计 2 个四分拍。voice1 每小节均合计 2 个四分拍。
- **独立比较**：[`compare_d053_slice123_blind.py`](compare_d053_slice123_blind.py) 输出 [blind-comparison-p005-s01.json](artifacts/after-slice123/blind-comparison-p005-s01.json) SHA **`9a1a837ae16117812553a9bcb92d7f4aa1c12ba5d1a3789064354dc24df7e4fa`**：事件流 49/49 同键同序，13 个比较字段 **0 差异**，x 最大差 **2.5px**、y 最大差 **2.0px**；共享头与 slur 端点一致。`tie_endpoints_agree=false` 只因 A 把 m4 长低位开放曲线保存在 unresolved，B 把它放进 ties 的候选字段且 `certain_tie=false`；两者都报告没有可见第二符头、都没有确认 tie。这不是事件字段差异。
- **第三独立像素/记谱仲裁**：[`arbiter-p005-s01.json`](artifacts/after-slice123/arbiter-p005-s01.json) SHA **`9c51aa59a7673cadb9efb6fc1481ee10b9418d274dd79442f51a717bb266a7f7`**；只读同样五张中性 PNG/metadata 与自产裁图。实测 m4 低位弧线无第二符头终点、右端在系统边界淡出，结论 `unresolved_open_curve`，不得记确定 tie、不得补造第二音符；“60” 是谱表上方小号斜体印刷文字、不是拍号（语义系统起始号是排版惯例推断）；无拍号或调号字形；m1–m3 三个低 A3 为共享双干头，m4 低 A3 为空心、仅下符干、非共享。`third_arbiter_needed=true` 但仅针这条非计分曲线/文字语义；`remaining_event_field_arbitration_needed=false`。
- **冻结 truth revision 1**：[truth-p005-s01-visible-full.json](truth-p005-s01-visible-full.json) SHA **`1e283d23ba7c42996778cbf03de81d73814c555dc1392c4908bb960878bf288e`**：49 事件，46 物理头；`[13,12,16,8]`、voice1 45/voice2 4、`16th×35/32nd×4/eighth×6/quarter×3/half×1`；共享事件 6=3 对，`visible_rests=0`、`grace_total=0`、`dots/duration` 直接读取、`tuplet` 全 null。voice1 每小节可见 2 四分拍；voice2 为 m1–m3 各 1 四分拍、m4 2 四分拍，m1–m3 其余时段无休止字形，保持未决；`observed_ties_not_scored=[]`，m4 开放曲线单列 `unresolved_open_curve`；`60` 记录为可见系统号候选，不裁定印刷拍号/调号与技法曲线含义。

### 128.2 R193 实际评分、未改产品与独立审计

- **R193 实际**：读 [`021-p005-s01.response.raw.json`](artifacts/after-slice121/app-request-capture-r193/021-p005-s01.response.raw.json)（R193 最终包 source **`717073ab…dbe7`**、release **`5c5e88d8…cd4`**），独立评分 [score-p005-s01-R193-actual.json](artifacts/after-slice123/score-p005-s01-R193-actual.json) SHA **`f1b9b6cc651fa2c713b5c7feaa52bec5360dbf9df20ab673ee2450f967320e77`**：观测 **49 事件**（[13,12,16,8]，voice1 45/voice2 4，同类型分布），**全 12 字段 49/49**、8 语义字段 49/49、音高 49/49，missing 0、extra 0、`field_mismatch_counts={}`；voice2 m1–m3 只有 1 个四分的可见限制和 m4 二分音符被如实保留，未因 truth 补造事件。
- **不改产品**：当前 `semantic_producer.py` SHA **`cc690779…ada9`**、测试文件 **`5523eabe…5595`**、`lock.json` **`7998de54…fb82`**、`LocalRecognitionHost.kt` **`d87c3b49…cf17`** 与 R193 审计包逐字节同；lock/host source 均 **`717073ab…dbe7`**、权重 **`0d62838e…22cd`**、params **`20a813f4…9b55`**、device `cpu`、release 可执行 **`5c5e88d8…cd4`**；本段不改码/权重/阈值/契约/旧 truth，所以未重跑 Python/JVM/固定 63 重放/新整本；不把沿用旧包说成新验收。
- **独立审计**：[`audit_d053_slice123_p005s01_truth.py`](audit_d053_slice123_p005s01_truth.py) 输出 [audit-d053-slice123-p005s01-truth.json](artifacts/after-slice123/audit-d053-slice123-p005s01-truth.json) SHA **`3d236f8ffcb1eba995b08c1c44ac5fd1dd67923c631a276aee05e2b675edb670`**，不导入 compare/freezer/scorer：重核中性五图/metadata/源裁图哈希、A/B 只读声明与逐事件 13 字段、第三仲裁绑定与结论、truth 绑定与 49/46/3 共享头/类型/voice1 各 2 且 voice2 m1–m4 为 1/1/1/2 的时间线、R193 响应哈希与 source、对 actual 独立重评分 49/49、当前产品身份未变；**16/16 通过**。它明确记录 `acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_claimed=false`、`GB_claimed=false`、`real_ipad_claimed=false`。

### 128.3 覆盖、边界与下一轮

- **覆盖**：逐系统去重全部冻结 truth 文件并重读同一批 63 份 R193 实际响应：当前 **44/63 系统、2615 条独立真值事件 / R193 实际 3293 条事件**；联合独立书写音高+节奏/声部 **35 系统、2069 事件**；余 **19 系统、678 事件**。未改任何旧真值期望或硬指标；旧段落保留作历史。
- **硬指标边界**：整本全字段严格 **>99%（G-A）未达**；同一最终包单页 **≤10.0 秒（G-B）未达**（R193 模拟器诊断第 1 页 10.811 秒 >10，不是真机）；**未上真实 iPad**。D-053 仍唯一 running、未验收；公开队列 50 不动、新独立缺陷 0、不开始 #06。
- **验证汇总**：[validation-summary.json](artifacts/after-slice123/validation-summary.json) SHA **`0b1efe458d6974acd8953f507d3cb07a480b164f54c2df1fcfd1a0f8289efe78`**。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理下一未冻结系统 **`p005-s02`（prefix022）**——以 R193 实捕原图生成中性 5PNG→两名独立盲读→必要第三独立像素/记谱仲裁→冻结 truth→对 R193 当前最终包实际实捕评分；只有证据唯一时按通用根因窄修并全套回归/63 重放/最终包真实 15 页复验；不凭产品输出倒改 truth，不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 129. 第一百二十四段：p005-s02 双盲 32/32 零差 → 冻结 truth → R193 实际 29/32（m5 上声部被拆声部）→ 下行符干单声部窄修 → R194 实际 32/32、独立审计 27/27（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§128 下一轮指定按捕获顺序处理 `p005-s02`（prefix022）。**本段完成项**：只用 R193 实捕 `022-p005-s02.crop.png`（2364×277，SHA **`e3cb56d6d692007efa13e66a322d3be00ed414a3a1ac09e04becfdc37ca34f63`**）做 RGB、2× Lanczos 与三块重叠裁图，得到中性 5PNG。两名全新独立读者各得 **32 事件、32 物理符头、0 共享头**，小节 `[5,8,5,8,6]`、voice1 27/voice2 5、eighth 21/16th 6/half 5；13 个计分字段零差，x/y 最大差 1.31/1.0px。两人均见印刷数字“64”、无拍号/调号、无休止/附点/连音组/装饰音；两条同音高完整 tie（m2→m3、m4→m5 低 A3）、两条 m5 slur、以及 m1 左侧无源头的 incoming tie-like open curve 一致，后者保持未决、不记确定 tie；无需第三仲裁。冻结 `truth-p005-s02-visible-full.json` revision 1（SHA **`6a7ae993eab5482de24945c5747c99667353ab471616b57daf6b4930c75c6399`**）：32 事件，两 voice 每小节各 2 四分拍，23 列，0 休止、0 共享。

- **R193 实际初评与根因**：R193 实际 p005-s02 独立评分 **29/32 全 12 字段**，观测 32 事件但 voice1 25/voice2 7。m5 缺 voice1 的 G5 16th（onset 5/4）与 D5 eighth（onset 3/2），多出被分到 voice2 的 n030/n031；实测 m5 voice1 时值 3/2、voice2 5/2 四分拍。当前源码 raw 探针 59 行：n030/n031 是低置信 raw `voice_slot=2`（0.5575/0.6033），却与 raw `voice_slot=1` 的 D5 n032 共处第二条高置信 beam（[2117.9,143.6,2224.3,180.9]）；低位 A3 half n028 是 raw voice2、概率 0.9719，完整填满 2 拍。根因是 raw 低置信 voice 标签被直接写入事件，缺少“完整上声部单声部 + 完整低声部半音符时钟”的通用校正。见[根因诊断](artifacts/after-slice124/diagnosis-p005s02-m5-voice.json) SHA **`a3431ad7a492cae53cf6cae4c027dae7538817b5412246c061d8f04c27cf1a95`**。
- **通用窄修**：新增 `_reconcile_down_stem_upper_voice_over_complete_lower_half`。只有在整小节全是 raw-backed 普通音、无休止/倚音/附点/tuplet/关系；恰一低 A3 half voice2 高置信且 probability≥0.9、duration=2 并占首个 onset 组；其余上声部全在其上、全部 downward stem、所分配 raw voice probability<0.9、raw 1 与 raw 2 同时出现；每个上声部恰被一条高置信 raw beam 覆盖且每个 used beam 至少含两上声部；每个 raw voice2 上声部与 raw voice1 上声部共梁；上声部 candidate groups 严格递增不重复、与低 half 起始同组、时值和为 2 时，才把这些上声部的内存 voice 改回 1。无 `system_id` 分支，未改 raw/音高/时值/置信度/beam/权重/参数/契约/旧 truth。新增聚焦单测（正例 + 9 类反例）。`semantic_producer.py` SHA **`542be701edcb9a1b984d1ccfca8e851bae5a6aa22d32e42ea672dd6f0bdf3347`**、`test_semantic_producer.py` SHA **`5e02b4098e6bb924cf5a8ad39b13e51d180c7e6ff7717426e82e4a9043c94e95`**；source **`105c4f333d01c72b726c83b13d73e10c2701509561d64523ba7162cebea75e7a`**，lock/Kotlin host/live host 同值；release 可执行 **`4fca2b3ea8e7a34e3d53956bf47088c95ca7286e1074670db41a673d48a1d721`**，weights/params 未变。
- **回归**：Python **154/154**、四套 JVM **1443/1443**（380/104/930/29，零失败/错误/跳过），installDist/release exit0。固定 63 重放 **63/63 新源、62 份与 R193 逐字节相同，仅 p005-s02 变**：3 个 onset + 2 个 voice 字段（n030/n031 voice2→1，n030 onset 2→1、n031 9/4→5/4、n032 1→3/2），新增该通用窄修 warning。重放 p005-s02 **32/32 全 12 字段**。
- **R194 真实 15 页整本**：全新空模拟器 `D053-FinalEntry-R194`（`6722696C-E2E3-4144-95F2-B89F1D35D10E`）安装同哈希 release；真实 UI 导入唯一原 15 页 PDF，逐页识别→校对→确认→保存→打开→杀进程重开：**15/15 READY、15/15 SAVED**，XCTest **1 passed/exit0、696.733 秒**，整本打开与重开均 **第 1 / 28 页**。实际 63/63 HTTP200、全部新 source、**63/63 与重放逐字节同**、62 份同 R193、仅 p005-s02 变；实际 p005-s02 **32/32 全 12 字段**（语义 32/音高 32、缺 0 多 0、错配 `{}`）。保存仅第 5 页 `rqp-36f29a89b7d1cbfb-5.musicxml` 与整本 `mx-book-36f29a89b7d1cbfb.musicxml` 相对 R193 变，其余 14 页逐字节同；整本 **852068 字节 / SHA `561ad27684e84650ade7298e7af35bd2495c7ccf8498a6bbf5c71c96246413a8` / 3293 note / 54 rest / 35 grace / 1002 time-mod / 227 小节**。第 5 页 XML 中两条短音由 voice2 移回 voice1，`backup` 由 720 改 960。
- **计时边界**：R194 模拟器诊断 confirm→READY **6.056–11.672 秒、中位 7.942 秒**；第 5 页 11.672 秒 >10.0，其他均 ≤10.0。仅为模拟器诊断，**不是 G-B、不是同包≤10.0秒验收、未上真实 iPad**。
- **测试/审计与覆盖**：独立审计 **27/27** 通过（[报告](artifacts/after-slice124/audit-d053-slice124-p005s02-release.json) SHA **`4a7826008c229fad973d5c1a6db774fde3a870fd3e20be89a9ddf34ea1fc213c`**），不导入生产者/测试/评分代码；独立重读盲读/truth/raw/日志/重放/R194 实捕/保存 XML并重算。覆盖 **45/63 系统、2647/3293 条 R194 实际事件**；联合独立书写音高+节奏/声部 **36 系统、2101 事件**；余 **18 系统、646 事件**。D-053 仍唯一 running、未验收；公开队列 50 不动；新独立缺陷 0；不开始 #06。
- **验证汇总**：[validation-summary.json](artifacts/after-slice124/validation-summary.json) SHA **`c2929df65f116f09f2a7f78fd8edbfb101b0079adcfa28fde2ce9ebc52068b70`**。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理下一未冻结系统 **`p005-s03`（prefix023）**——以 R194 实捕原图生成中性 5PNG→两名独立盲读→必要第三独立像素/记谱仲裁→冻结 truth→对 R194 当前最终包实际实捕评分；只有证据唯一时按通用根因窄修并全套回归/63 重放/最终包真实 15 页复验；不凭产品输出倒改 truth，不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 130. 第一百二十五段：p005-s03 中性双盲 36/38 分歧→第三像素仲裁→冻结 truth 37→R194 实捕 37/37 全 12 字段，独立审计 15/15（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§129 下一轮指定按捕获顺序处理 `p005-s03`（prefix023）。**本段完成项**：只用 R194 实捕 `023-p005-s03.crop.png`（2364×292，SHA **`37c77a7da7da7f23827bf6a93dfc9514b76ee8badf20a5b4a4b170b522099bef`**）做 RGB、2× Lanczos 与三块重叠裁图，得到中性 5PNG（metadata SHA `96a42887…c3ca`、whole-original SHA `36eea364…f053`）。本段是 truth-only：不改产品源码、权重、参数、契约或任何旧真值，不重建/不重放/不重跑产品套件。冻结 `truth-p005-s03-visible-full.json` revision 1（SHA **`6418dd990194f252dcd981ce8a605d6d39f0584652f0adbf83dc6e779d507275`**）；对 R194 当前最终包实际响应评分 **37/37 全 12 字段**，独立审计 **15/15**。

### 130.1 中性 5PNG、双盲分歧与定向第三仲裁

- **中性输入**：[`prepare_d053_slice125_neutral.py`](prepare_d053_slice125_neutral.py) 只做 RGB/2× Lanczos/三块重叠裁图，输出 `artifacts/after-slice125/neutral/p005-s03/`；五张 PNG 的哈希由 [neutral-metadata.json](artifacts/after-slice125/neutral/p005-s03/neutral-metadata.json) 绑定（[neutral 目录](artifacts/after-slice125/neutral/p005-s03/)）。
- **两名全新独立读者**：只读五张中性 PNG 与 metadata。A [blind-a-p005-s03.json](artifacts/after-slice125/blind/blind-a-p005-s03.json) SHA **`3d405ae1e2ee53d8348bbb3a8302c44e7272b404a1cf9fb0ef9f5e3faac12fba`** 读 **36 事件、36 物理头、voice1 33/voice2 3、25 eighth + 8 sixteenth + 3 half**，漏掉 m2 开头 G4 共享头的向下符干 voice2 quarter；B [blind-b-p005-s03.json](artifacts/after-slice125/blind/blind-b-p005-s03.json) SHA **`733ec50baeb83edcf7e682109b010034e26207fbf97dad791b96af355dfdb88f`** 读 **38 事件、37 物理头（1 共享头）、voice1 34/voice2 4、25 eighth + 8 sixteenth + 1 quarter + 3 half**，正确找到共享 G4 voice2，却在 m2 onset1/8 的 E5/C5 重叠处多拆出一个 D5 头。双方其余事件 13 字段一致，可见小号“69”，无拍号/调号、无休止/grace/dot/tuplet/alter；一条完整 m3→m4 A3 tie、一条 m5 outgoing open curve、两条 m4 slur 一致（tie/slur/开放弧不计分）。
- **比较**：[compare_d053_slice125_blind.py](compare_d053_slice125_blind.py) 输出 [blind-comparison-p005-s03.json](artifacts/after-slice125/blind-comparison-p005-s03.json) SHA **`2a1e6cbc997f494706f93743ca5a77ae8d632db0d99eefce0691ff261ba371fc`**：A 36/B 38，恰好两个对齐块（m2 共享 G4 的 replace 块与 B 的额外 D5 insert 块）；tie/slur endpoints 归一比较一致；`third_arbiter_needed=true`。
- **第三独立像素仲裁**：[arbiter-p005-s03.json](artifacts/after-slice125/arbiter-p005-s03.json) SHA **`fda93d40312826a37c0879654d013a93d91b663832d8ec939518f06c28f1fda9`**，只读同样六份中性文件，只裁中性 PNG。它测得 m2 首个 G4 同一印刷头向上有接梁的符干、向下另有 x=690–691 的连续无旗无梁符干（灰<180 核心 y=166–219，54px；含抗锯齿 57px，tip y=221）；并测得 m2 onset1/8 仅有两个头 E5（y≈133.7）与 C5（y≈148.1），两叶最大宽均 18px、中间 y=142–143 腰宽仅 11px，在 D5 线 y≈139.7 处没有第三叶。故 truth 采用“共享 G4 两条 voice 事件、E5+C5 两头、无 D5”。
- **仲裁报告中总数 C4 明确驳回**：该第三仲裁员在额外计数的 `other_findings/C4` 中误把 m1 低 D4 方块称为 rest-like、其 `distinct_printed_noteheads_total=35` 又未计三枚空心低音，内部不一致且与两名完整盲读的 m1 各 8 事件冲突。两名盲读者均独立转录出 m1 开头的低 D4 实心音符头，其方块状只是低加线/符干重叠；truth 明确保留这个真实 D4，`visible_rests=0`、`excluded_glyph_count=0`，只采纳仲裁对 A/B 两个争议点的定向结论。

### 130.2 冻结 truth 与 R194 实际评分

- **冻结 truth revision 1**：37 事件、36 个物理印刷头（其中 m2 首个 G4 共享头产生 2 事件）、24 列；小节 `[8,7,8,6,8]`，voice1 33/voice2 4，类型 `eighth 25 + 16th 8 + quarter 1 + half 3`，**0 休止、0 grace、0 附点、0 tuplet、0 alter**；共享物理头 1、共享事件 2。voice1 五小节各收 2 四分拍；voice2 m2=1、m3/m4/m5=2，m1 无 voice2 也不补休止。类型同义词按契约写回 `16th`，不改变任何裁定值。非计分关系：完整 `m3 A3 half → m4 A3 half` tie；m5 低 A3 half 的 outgoing open curve 无可见目标，保持 `unresolved_open_curve`；m4 `D6→E6`、`E6→D6` 两条 slur 只记录不计分。可见小号“69”只作可见标识，不裁定拍号/调号。
- **R194 当前最终包实际响应**：[`023-p005-s03.response.raw.json`](artifacts/after-slice124/app-request-capture-r194/023-p005-s03.response.raw.json)，source **`105c4f333d01c72b726c83b13d73e10c2701509561d64523ba7162cebea75e7a`**、weights `0d62838e…22cd`、params `20a813f4…9b55`、cpu；line_result SHA 由其外包文件绑定。用 [score_d053_slice125_p005s03.py](score_d053_slice125_p005s03.py) 评：**37/37 全 12 字段、语义 37/37、书写音高 37/37、缺 0/多 0、字段错配 `{}`**；观测小节 `[8,7,8,6,8]`、voice1 33/voice2 4（[score-p005-s03-R194-actual.json](artifacts/after-slice125/score-p005-s03-R194-actual.json)）。
- **产品不变（truth-only）**：当前 `semantic_producer.py` SHA `542be701…3347`、`test_semantic_producer.py` SHA `5e02b409…4e95`、`lock.json` SHA `02e5a987…1f`、`LocalRecognitionHost.kt` SHA `51190f0f…eaf`、release 可执行 `4fca2b3e…a721` 与 R194/slice124 逐字节同；因此不重建、不用新源重放、不重跑同一身份已有 154 Python / 1443 JVM / 真实整本证据，也不把它们冒充本段新跑。

### 130.3 独立审计、覆盖与下一轮

- **独立审计 15/15**：[`audit_d053_slice125_p005s03_truth.py`](audit_d053_slice125_p005s03_truth.py) 不导入 builder/scorer/producer/tests，重读中性五图、两份盲读、比较、仲裁、truth、R194 实际响应与哈希，复核“只修共享 G4 + 去额外 D5 后其余 36 事件逐字段一致”、独立算每声部时长、确认 C4 未采信、核对产品不变与覆盖；结果 [audit-d053-slice125-p005s03-truth.json](artifacts/after-slice125/audit-d053-slice125-p005s03-truth.json) SHA **`a3b9b1c4d478520c30a1893068cf749c50d866079f02dfe6ca7b48ee0fb26618`**，`acceptance_claimed_for_D053=false`、`D053_closed=false`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice125/validation-summary.json) SHA **`96dd53c07b0e6b124cf40ea1d6719ab32d672554bbeaf8a225602db9612181a9`**。
- **覆盖**：冻结独立真值仍覆盖 **45/63 系统、2647/3293 条 R194 实际事件**；因新增 p005-s03 完整全字段 truth，联合独立书写音高+节奏/声部由 36/2101 升至 **37 系统、2138 事件**；余 **18 系统、646 事件**。系统数不变是因为 p005-s03 此前已有旧节奏/声部-only truth 37 事件，本段把它升级为完整全字段 truth。
- **边界**：D-053 仍唯一 running、未验收；公开队列 50 不动、新独立缺陷 0、不开始 #06；整本严格 **>99%（G-A）未达**、同一最终包单页 ≤10.0 秒（G-B）未达（沿用 R194 模拟器诊断第 5 页 11.672 秒超阈，非真机）；真实 iPad 未测，不宣称 D-053/G-A/G-B/iPad 通过。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理下一未冻结系统 **`p005-s04`（prefix024）**——以 R194 实捕原图生成中性 5PNG→两名独立盲读→必要第三独立像素/记谱仲裁→冻结 truth→对 R194 当前最终包实际实捕评分；只有证据唯一时按通用根因窄修并全套回归/63 重放/最终包真实 15 页复验；不凭产品输出倒改 truth，不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 131. 第一百二十六段：p005-s04 中性双盲 29/29 零差→冻结 truth 29→R194 实捕 29/29 全 12 字段，独立审计 15/15（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§130 下一轮指定按捕获顺序处理 `p005-s04`（prefix024）。**本段完成项**：只用 R194 实捕 `024-p005-s04.crop.png`（2364×318，SHA **`34f0c29c8b9eac002293868913c41d0f98a210c2f1b7b9ad9f1e373111bbef30`**）做 RGB、2× Lanczos 与三块重叠裁图，得到中性 5PNG（metadata SHA `51e39bc7…66f6`、whole-original SHA `a9eac1b6…113e`）。本段是 truth-only：不改产品源码、权重、参数、契约或任何旧真值，不重建/不重放/不重跑产品套件。冻结 `truth-p005-s04-visible-full.json` revision 1（SHA **`a45792310ebdba012196e4b5c885e714631fbadfa16cb69447a88fa3aa200bfb`**）；对 R194 当前最终包实际响应评分 **29/29 全 12 字段**，独立审计 **15/15**。

### 131.1 中性 5PNG、双盲零差与 truth r1

- **中性输入**：[`prepare_d053_slice126_neutral.py`](prepare_d053_slice126_neutral.py) 只做 RGB/2× Lanczos/三块重叠裁图，输出 `artifacts/after-slice126/neutral/p005-s04/`；五张 PNG 的哈希由 [neutral-metadata.json](artifacts/after-slice126/neutral/p005-s04/neutral-metadata.json) 绑定。
- **两名全新独立读者**：只读五张中性 PNG 与 metadata。A [blind-a-p005-s04.json](artifacts/after-slice126/blind/blind-a-p005-s04.json) SHA **`407ea0cba5363c8929a2d8a88a82c4d39ee30b0c4c39283e624cff2074275930`**、B [blind-b-p005-s04.json](artifacts/after-slice126/blind/blind-b-p005-s04.json) SHA **`bfafbe7b416731fc39986ac2f7e97725c4738913012cb60778e2b8204b58d7b9`**，各读 **29 事件、29 物理头、0 共享头、0 休止、0 grace、0 附点、0 tuplet、0 alter**；小节 `[5,9,7,8]`、voice1 25/voice2 4、类型 `eighth 16 + 16th 7 + 32nd 2 + half 4`。A 用本行内的 1–4 小节序数，B 用图上的印刷小节号 74–77；两者均记录可见小号 **74**、无可见拍号/调号/临时变音。
- **共同关系**：1 条完整 `m2 E3 → m3 E3` tie（双端 voice2 half）；1 条 m3 `A5(32nd)–B5(32nd)–A5(16th)` slur；1 条 m1 左入、无源头音符头的 A3 open curve（incoming），以及 1 条 m4 末 A5 向右离系统的 open curve（outgoing）；后者均保持未决，不写确定 tie，均不参与计分。m4 末 A5 取 onset 3/2。
- **比较**：[`compare_d053_slice126_blind.py`](compare_d053_slice126_blind.py) 输出 [blind-comparison-p005-s04.json](artifacts/after-slice126/blind-comparison-p005-s04.json) SHA **`375e396aa1f68829754b8f025078145d6d780b98b4f151c741ebabc8d3b4556d`**。只把 B 的印刷小节标签按常量偏移 73 对齐到 A 的 1–4，两个盲读文件均未改；对齐后事件流 29/29 同键同序，13 个比较字段 **0 差异**，x/y 最大差均为 **0.0px**；tie/slur/open curve 端点与共享头结论一致，`third_arbiter_needed=false`。这不是靠仲裁消除事件分歧，而是两个独立读取在所有计分字段与关系上相同。
- **冻结 truth revision 1**：29 事件、29 个物理印刷头、20 列；小节 `[5,9,7,8]`、voice1 25/voice2 4、`eighth 16 + 16th 7 + 32nd 2 + half 4`；两声部四小节各合计 2 个四分拍；0 休止、0 grace、0 附点、0 tuplet、0 共享头。A/B 两个盲读、比较与 neutral metadata/whole-original 的哈希均绑定；没有第三仲裁文件或结论。

### 131.2 R194 实际评分、未改产品与独立审计

- **R194 当前最终包实际响应**：[`024-p005-s04.response.raw.json`](artifacts/after-slice124/app-request-capture-r194/024-p005-s04.response.raw.json) SHA **`c54a66423410304271e7308eb1df41b8c6a8d2658d46f215fed04e1a4cd1e0f7`**，source **`105c4f333d01c72b726c83b13d73e10c2701509561d64523ba7162cebea75e7a`**、weights `0d62838e…22cd`、params `20a813f4…9b55`、cpu。用 [score_d053_slice126_p005s04.py](score_d053_slice126_p005s04.py) 对冻结 truth 评分：**29/29 全 12 字段、语义 29/29、书写音高 29/29，缺 0、多 0、字段错配 `{}`**；观测小节 `[5,9,7,8]`、voice1 25/voice2 4、类型 `eighth16/16th7/32nd2/half4`（[score-p005-s04-R194-actual.json](artifacts/after-slice126/score-p005-s04-R194-actual.json) SHA **`bd204a19e44b2caff6e77840d7e40d28a6262967044b670a733d6b3499687031`**）。
- **产品不变（truth-only）**：当前 `semantic_producer.py` SHA `542be701…3347`、`test_semantic_producer.py` SHA `5e02b409…4e95`、`lock.json` SHA `02e5a987…1f`、`LocalRecognitionHost.kt` SHA `51190f0f…eaf`、release 可执行 `4fca2b3e…a721` 与 R194/slice124 逐字节同；因此不重建、不用新源重放、不重跑同一身份已有 154 Python / 1443 JVM / 真实整本证据，也不把它们冒充本段新跑。
- **独立审计 15/15**：[`audit_d053_slice126_p005s04_truth.py`](audit_d053_slice126_p005s04_truth.py) 不导入 builder/scorer/producer/tests，重读中性五图、两份盲读、比较、truth、R194 实际响应与哈希，独立复核常量标签偏移、29 事件/13 字段一致、两 voice 时间线闭合、关系端点、29/29 全 12 字段、产品不变与覆盖；结果 [audit-d053-slice126-p005s04-truth.json](artifacts/after-slice126/audit-d053-slice126-p005s04-truth.json) SHA **`18b1bc55b737f9431b4d2a69ad413cad26c247defba83e084dcb73f0472d8651`**，`acceptance_claimed_for_D053=false`、`D053_closed=false`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice126/validation-summary.json) SHA **`8e8cd69f569dfce66ed608c93020e67c4f5bc538c18ef5dc0289eeb7e8ab1ad2`**。
- **覆盖**：冻结独立真值升至 **46/63 系统、2676/3293 条 R194 实际事件**；联合完整独立书写音高+节奏/声部 **38 系统、2167 事件**；余 **17 系统、617 事件**。旧真值期望未改。
- **边界**：D-053 仍唯一 running、未验收；公开队列 50 不动、新独立缺陷 0、不开始 #06；整本严格 **>99%（G-A）未达**、同一最终包单页 ≤10.0 秒（G-B）未达（沿用 R194 模拟器诊断第 5 页 11.672 秒超阈，非真机）；真实 iPad 未测，不宣称 D-053/G-A/G-B/iPad 通过。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理下一未冻结系统 **`p006-s01`（prefix025）**——以 R194 实捕原图生成中性 5PNG→两名独立盲读→必要第三独立像素/记谱仲裁→冻结 truth→对 R194 当前最终包实际实捕评分；只有证据唯一时按通用根因窄修并全套回归/63 重放/最终包真实 15 页复验；不凭产品输出倒改 truth，不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 132. 第一百二十七段：p006-s01 中性双盲 40/40 零差→冻结 truth 40；混合低置信上声部四分和弦窄修；R196 真实 15 页整本实际 40/40 全 12 字段，独立审计 30/30（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§131 下一轮指定按捕获顺序处理 `p006-s01`（prefix025）。**本段完成项**：只用 R194 实捕 `025-p006-s01.crop.png`（2364×316，SHA **`7285e41b7e968373d30343ee371ec4cddf769661e1a13ede19236bf8811c2f91`**）做 RGB、2× Lanczos 与三块重叠裁图，得到中性 5PNG；两名全新独立读者各读 **40 事件、38 物理符头**，小节 `[6,13,10,11]`、voice1 31/voice2 9、26 eighth + 8 quarter + 4 sixteenth + 2 休止（m3 voice2 的 eighth 于 onset 0、quarter 于 onset 1），2 个附点四分（m2 voice2 A3、m4 voice2 D4），0 grace / tuplet / 共享头 / 临时变音；可见印刷号 **78**，无可见拍号/调号。A/B 都用本行小节序数 1–4；补上 `sixteenth/16th`、`eighth_rest/eighth`、`quarter_rest/quarter` 同义词归一后，40 事件×13 比较字段零差（x/y 最大差 1.5/2.0px），无第三仲裁。两人一致记录 1 条完整 m1 A3→A3 voice2 tie 与 1 条 m1 左上 A5 incoming 未决开放曲线（不裁定、不补源音、不计分）；无 slur。

### 132.1 冻结 truth 与双声部时间线

- **冻结 truth revision 1**：[`truth-p006-s01-visible-full.json`](truth-p006-s01-visible-full.json) SHA **`546c7f19c21cfbb568b7ab30913844a02c8b0aa31ecb21aa9d15a5c41b61dd9b`**，40 事件（38 音+2 休止）/38 物理头/16 列；小节 `[6,13,10,11]`、voice1 31/voice2 9、全部类型合计 `eighth 27 + quarter 9 + 16th 4`，`visible_rests=2`、`grace_total=0`、`dot_total=2`、共享头 0、`tuplet` 全 null。两 voice 各小节均闭合为 **2 个四分拍**，未见拍号/调号，不据此补造印刷拍号或调号。
- **中性输入与盲读**：[`prepare_d053_slice127_neutral.py`](prepare_d053_slice127_neutral.py)、[neutral metadata](artifacts/after-slice127/neutral/p006-s01/neutral-metadata.json)；[`blind-a-p006-s01.json`](artifacts/after-slice127/blind/blind-a-p006-s01.json)、[`blind-b-p006-s01.json`](artifacts/after-slice127/blind/blind-b-p006-s01.json)、[`blind-comparison-p006-s01.json`](artifacts/after-slice127/blind-comparison-p006-s01.json)。两个盲读只消费中性五图与 metadata，A/B 文件与来源哈希均在 metadata/truth 中绑定。关系的端点与开放曲线分类一致，无需另像素仲裁。

### 132.2 R194 初评、根因与通用窄修

- **修复前 R194 实际**：[`025-p006-s01.response.raw.json`](artifacts/after-slice124/app-request-capture-r194/025-p006-s01.response.raw.json)，source **`105c4f333d01c72b726c83b13d73e10c2701509561d64523ba7162cebea75e7a`**、release **`4fca2b3e…a721`**。独立评分 **35/40 全 12 字段**、语义 35/40、音高 40/40、缺 0 多 0；observed 40 事件、voice1 29/voice2 11、小节 `[6,13,10,11]`。错误集中在 m1：n001/n004 的 voice 错成 2（应 1），n003/n005 的 onset 错成 0（应 1）；field_mismatch `{voice:2, onset:2}`。见 [score-p006-s01-R194-actual.json](artifacts/after-slice127/score-p006-s01-R194-actual.json)。
- **根因**：m1 的 6 个普通四分音符由 raw 候选分成两个组（2 音与 4 音）；低位 A3 两个音均是 raw voice2、后验 ≥0.9、向下符干并占满低音 2 拍；上方 n001/n003/n004/n005 是 raw 低置信混合声部（voice 2/1，概率 <0.9），若按 raw 标签直接写，上声部只前进一拍、下声部两拍，无法形成双声部闭合的可见两拍时间线；误标同时让上声部剩余音按错误列位取 onset。已核 raw 探针 65 行（6 个 m1 普通四分、2 个高置信低位 A3 voice2、4 个低置信上声部），候选 6 个为两组 `[2,4]`，见 [raw probe](artifacts/after-slice127/raw-probe/p006-s01.raw-adaptive.json) 与 [候选](artifacts/after-slice127/raw-probe/tmp/)。所有触发证据只来自通用结构，不以系统名/图像指纹作分支。
- **通用窄门**：新增 `_reconcile_down_stem_upper_quarter_chord_over_lower_quarters`。仅当整小节 6 个 raw-backed 普通四分满足：两个 raw 候选组大小恰为 2、4，每组各有一个高置信低位 A3 voice2 向下符干普通四分；4 个上声部均低置信（每音 raw voice 概率 <0.9）、无向上符干、raw 标签同时出现 voice1/voice2；无休止/附点/grace/tuplet/现有关系且双声部时钟均补到 2 拍时，才把 4 个上声部 voice 置 1并重建两 voice onset。无 `system_id`/样本特判，不改 raw、音高、时值、置信度、权重、params、阈值、契约或旧 truth。新增 1 条正例与多类反例单测。
- **源码/构建/回归**：`semantic_producer.py` → source **`7ef386b225e4770698b577452c4ddf7a0d23e25142e0a447d7a247b614488d3a`**，release 可执行 **`eba5f2b6ef8c8b26b616ac5d6ab9f7c1d0624c669d1432a650eb997d84f686c0`**；Python **155/155 OK**，四套 JVM **1443/1443**（380/104/930/29，0 失败/0 错误/0 跳过），`installDist`/release 构建 exit0；权重与 params 未变。见 [junit-summary.json](artifacts/after-slice127/junit-summary.json)、[Python 日志](artifacts/after-slice127/logs/python-unittest.log)、[gradle 回归](artifacts/after-slice127/logs/gradle-regression.log)。
- **固定 63 重放**：相对 R194 **62 份逐字节不变，仅 p006-s01 变**；事件数仍 40，只改 2 个 voice 字段（n001/n004 voice2→1）和 2 个 onset 字段（n003/n005 onset0→1），并新增 m1 通用门 warning；重放评分 **40/40 全 12 字段**。见 [replay-comparison.json](artifacts/after-slice127/replay-comparison.json)、[score-p006-s01-replay-after-fix.json](artifacts/after-slice127/score-p006-s01-replay-after-fix.json)。

### 132.3 R196 真实 15 页整本与 R195 触点掉事件留挡

- **R195 首跑留证**：全新 `D053-FinalEntry-R195`（`AAF658F4-5956-41E2-A675-CED8F047EBC9`）真实 15 页连续跑到第 14 页；第 14 页 67 个音无指法、可保存状态，模拟点击的保存按钮有按下高亮但页面“尚未保存”且无产物、180 秒超时，日志见 [xcodebuild-r195-whole-book.log](artifacts/after-slice127/logs/xcodebuild-r195-whole-book.log)，测试源码 line 197 报页缓存保存标记缺失。**这是测试驱动/模拟器的输入掉事件，不是产品保存失败**：同一状态不重识别的第二次保存点击在 **1.467 秒**内变为“本页已保存”，随后第 15 页识别→保存→打开整本，并在独立重启后重开 `第 1 / 28 页`（[retry log](artifacts/after-slice127/logs/xcodebuild-r195-retry.log)、[reopen log](artifacts/after-slice127/logs/xcodebuild-r195-reopen.log)，重开 XCTest exit0）。该次首跑 exit65 不冒充整本通过；R196 是重新用全新空模拟器的干净正式整本证据。
- **R196 全新空模拟器**：`D053-FinalEntry-R196`（`DC6BD4EA-2401-434D-907A-7336E9941487`）安装 byte-identical release **`eba5f2b6…86c0`**，真实 UI 导入唯一原 15 页《彝族舞曲（杨雪霏版）.pdf》，逐页识别→校对→确认→保存→打开→杀进程重开：**15/15 READY、15/15 SAVED、XCTest 1 passed/exit0、整本打开与重开均 `第 1 / 28 页`**。见 [xcodebuild-r196-whole-book.log](artifacts/after-slice127/logs/xcodebuild-r196-whole-book.log)、[simulator-identities-r196.json](artifacts/after-slice127/simulator-identities-r196.json)。
- **实捕与落盘**：R196 实际捕获 **63/63 HTTP200、63/63 与固定重放逐字节相同、62/63 与 R194 相同、仅 p006-s01 变化**；实际 p006-s01 **40/40 全 12 字段**（语义 40、音高 40、缺 0 多 0、错配 `{}`；voice1 31/voice2 9、小节 [6,13,10,11]；见 [score-p006-s01-R196-actual.json](artifacts/after-slice127/score-p006-s01-R196-actual.json)）。保存仅第 7 页 `rqp-36f29a89b7d1cbfb-6.musicxml` 与整本变，其余 14 页 XML 逐字节同 R194；整本 **852100 字节 / SHA `171a803ced1bd718158544721174da6263a8b7f29ec5badc12e3c35a21e44a5e` / 3293 note / 54 rest / 35 grace / 1002 time-mod / 227 小节**。见 [actual-capture-r196-summary.json](artifacts/after-slice127/actual-capture-r196-summary.json)、[saved-musicxml-r196.json](artifacts/after-slice127/saved-musicxml-r196.json)。
- **计时仅诊断**：R196 confirm→READY **6.465–11.784 秒，中位 8.052 秒**；仅第 3 页 11.784 秒 >10，其他均 ≤10。是 iOS 模拟器诊断值，**不是 G-B 真机验收，也不能外推最终单页门槛通过**。见 [r196-app-timings.json](artifacts/after-slice127/r196-app-timings.json)。

### 132.4 独立审计、覆盖与边界

- **独立审计 30/30**：[`audit_d053_slice127_p006s01_r196_release.py`](audit_d053_slice127_p006s01_r196_release.py) 不导入 producer/tests/scorer；重核中性五图与 metadata、双盲/比较/truth 哈希与字段、raw 65 行/两个候选、通用门源码、Python/JVM 回归、63 重放、R196 实捕/保存 XML/计时及覆盖。结果 [audit-d053-slice127-p006s01-release.json](artifacts/after-slice127/audit-d053-slice127-p006s01-release.json) SHA **`1b2643337084c5dff4907c906429ce384659d67d276f0af3d86a8db7002e8bc4`**，`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_claimed=false`、`GB_claimed=false`、`real_ipad_tested=false`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice127/validation-summary.json) SHA **`7c4becae650f360f5a892ce4dc87b183f5ef0e86c2160b8490bebd7312e8a365`**。
- **覆盖**：冻结独立真值升至 **47/63 系统、2716/3293 条 R196 实际事件**；联合完整独立书写音高+节奏/声部 **39 系统、2207 事件**；余 **16 系统、577 事件**（下一捕获顺序 `p006-s02`，prefix026）。旧真值期望未改。
- **边界**：D-053 仍唯一 running、未验收；公开队列 50 不动、新独立缺陷 0、不开始 #06；整本严格 **>99%（G-A）未达**、同一最终包单页 **≤10.0 秒（G-B）未达**。真实 iPad 另按用户本轮解锁授权完成候选包安装/启动，详见 §132.5；没有在真机执行识别，不能拿模拟器读数或启动截图替代真机验收。

### 132.5 用户解锁 iPad 后：当前候选 Release 真机安装并启动（仅部署证据）

- **前置卡点与恢复**：`ios/sign_and_install.sh` 首次执行时 Xcode 无账号，报 `No Accounts` / 无 provisioning profile；旧缓存 profile 已在 2026-12-22 过期。随后用户确认已重新登录 Xcode → Settings → Accounts，账号列表恢复，Xcode 自动生成新 profile（UUID `87790a03-eb32-40bb-95dd-6ccf77433e43`，Team `H2W6D9SVD3`，到期 2026-12-31 12:53 UTC）。
- **真机包身份**：当前源码 `7ef386b2…88d3a`、权重 `0d62838e…22cd`、params `20a813f4…9b55` 建 Release iphoneos arm64。真机可执行 SHA **`77a4c814dc7225d575a2892f0ba15fbe947a9bee33f099526a2f553a0c694116`**（与模拟器 Release 的 `eba5f2b6…86c0` 是不同平台产物，不混同一哈希口径）；签名 Authority `Apple Development: pcmsc@qq.com (HV72AWSHHK)`、CDHash `386d7d63…82c0`。`ios/build/sign-and-install.log` 含 `** BUILD SUCCEEDED **` 与 `App installed`，克隆运行证据见 [sign-and-install.log](artifacts/real-ipad-r1/sign-and-install.log)、[install-summary.json](artifacts/real-ipad-r1/install-summary.json)（SHA **`53432414821ae9b1c7874de3f47cfddf15dec26cb55f51c8ef52695657c1cad3`**）。
- **设备/状态**：`看谱PAD`，UDID `00008103-001C38AA2223001E`，iPad Pro 12.9″ 第 5 代（iPad13,8），iPadOS 27.2.1（24B156），用户已解锁；`devicectl` 确认 booted、Developer Mode Enabled、passcodeRequired=false。安装后第一次脚本自动 launch 被系统报 profile 未明确信任（错误 3）；随后进程列表实测 `GuitarScore` 已运行，再次 `devicectl device process launch` 返回 `Launched application`。截图 [running-after-relaunch.png](artifacts/real-ipad-r1/running-after-relaunch.png) 显示真实 iPad 已进入正常首次引导“上手速览”；安装后瞬间另存 [after-install-launch.png](artifacts/real-ipad-r1/after-install-launch.png)。
- **用户看到启动 logo 后的直接反馈**：“看不出是一把吉他，中间应画圆形音孔”。已按要求改 `ios/brand/build_brand_assets.py` 的唯一生成源：金色主体中部镂空 **圆形音孔**（设计坐标 cx392/cy602/r82，约 82/1024），加浅金细圈，保留六条谱线从孔中穿过和原符干/符尾；同步重生成 iOS `AppIcon`/`LaunchLogo` 浅深各倍图与 Android 图标。`python3 ios/brand/check_brand_assets.py` 源资产 **PASS**；重新构建后的真机 App 通过同一脚本对 `Assets.car`/图标/启动切的 **PASS**。第二次 `sign_and_install.sh` 编译成功并安装启动，真机新可执行 SHA **`f7b4a7c056fc3390a871dff205abb9ec3619529e4746257dd4b107fc554cdd0b`**、CDHash `fa70565f…698fc`、签名时间 2026-12-24 21:00:50；原 `77a4…` 是改图标前的上一装包。重装后真实 iPad 进程 `GuitarScore` 运行（PID 1698），截图 [running-new-logo.png](artifacts/real-ipad-r1/running-new-logo.png)；证据 [real-ipad-r2/install-summary.json](artifacts/real-ipad-r2/install-summary.json)（SHA **`06498698b35453ec4361393c727f52499334f4cc2ac5fd0445a291a0bb475d38`**）与 [sign-and-install.log](artifacts/real-ipad-r2/sign-and-install.log)。这是用户直接要求的图标修改，不是新增业务功能；R196 的识别代码/权重/参数身份未变，但该模拟器整本证据是图标修改前的 Release 产物，下一最终候选包仍需按计划重跑/复验，不把它当作改图后的整本证据。
- **结论边界**：这一步只证明当前候选 Release 包已真实签装到用户 iPad 并启动；**没有在真机上执行识别/计时，未验证真机识别宿主连接，也未完成真实触控、文件选择、校对保存、重开等全套实测**，因此 `real_ipad_tested=false`（不把部署当测试通过）、G-A/G-B 仍未达。下一阶段仍先完成 D-053 其余系统与硬指标；需要时继续用同一真机包进行完整验收。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理下一未冻结系统 **`p006-s02`（prefix026）**——以 R196 实捕原图生成中性 5PNG→两名独立盲读→必要第三独立像素/记谱仲裁→冻结 truth→对 R196 当前最终包实际实捕评分；只有证据唯一时按通用根因窄修并全套回归/63 重放/最终包真实 15 页复验；不凭产品输出倒改 truth，不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 133. 第一百二十八段：p006-s02 中性双盲 42/42（仅 m4 E5 两处分歧）→第三像素仲裁支持 A→冻结 truth42→R196 实际 42/42 全 12 字段，独立审计 16/16（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§132 下一轮指定按捕获顺序处理 `p006-s02`（prefix026）。**本段完成项**：只用 R196 实捕 `026-p006-s02.crop.png`（2364×313，SHA **`ee1fa05495df8a43598d4d5801d90b84c83b446036d441c56c044a794f53dec5`**）做 RGB、2× Lanczos 与三块重叠裁图，得到中性 5PNG。两名全新独立读者各读 **42 事件、38 物理符头**；R196 实际最终包对冻结 truth 评分 **42/42 全 12 字段**。本段是 truth-only：不改产品源码/权重/参数/契约/旧 truth，不重建、不重放、不重跑产品套件。

### 133.1 中性输入、双盲分歧与第三像素仲裁

- **共同结果**：两名读者均读 **42 事件（38 音符 + 4 休止）**、38 物理符头、小节 `[9,11,9,13]`、可见印刷小节号 **82**、无可见拍号/调号、0 grace/tuplet/shared head/tie/slur/open curve。四休止均在 m1/m3 voice2（onset 0 的 eighth、onset 1 的 quarter）；两声部每小节可见时值均闭合为 2 个四分拍。
- **初始分歧仅 m4 E5 两条记录**：A 读 m4 首末列 voice1 和弦均为 `A5,E5,D5,D4` 八分；voice2 仅 A3（首列附点四分、末列八分）。B 将首列 E5 读成 voice2 附点四分（并与 A3 组成所谓共干和弦），末列 E5 读成 voice2 八分，因而 B 为 voice1 30/voice2 12、33 eighth+5 quarter+16th4、3 个附点事件；A 为 voice1 32/voice2 10、34 eighth+4 quarter+16th4、2 个附点事件。两读其余 40/42 事件和全部其它字段一致。
- **第三名全新像素/记谱仲裁**：[`arbitration-p006-s02.json`](artifacts/after-slice128/arbitration-p006-s02.json) SHA **`a416831f1956ca8052277ff6f533ff9999b9b290931d67982df51baf636f183b`**，只读同五张中性图/metadata，未读产品输出、raw 行、truth 或旧记录。裁决支持 **A**：m4 首列唯一上符干 x1762–1764 从符梁连续到 D4 后终止，D4 与 A3 之间 y214–219 为纸白（min 230–246，背景≈250）；末列同处也断（min 233–250），因此不存在 E5 到 A3 的连续下符干，B 的“E5+A3 共干”被像素排除。E5 是 D5–E5 二度上移、位于上符干右侧的 voice1 和弦音；首列唯一附点 x1788–1794、y215–222（centroid 1790.7/218.6）在 A3 高度，只属 A3；末列 A3 单独下符干带尾、为 voice2 八分。
- **冻结 truth revision 1**：[`truth-p006-s02-visible-full.json`](truth-p006-s02-visible-full.json) SHA **`aeeb99891edafb125a9e915d865cd3521cc2451d655756107e2d028a263dc2d4`**，42 事件/38 物理头/18 列；小节 `[9,11,9,13]`、voice1 32/voice2 10；全部类型合计 `eighth34 + quarter4 + 16th4`，其中音符 `eighth32 + quarter2 + 16th4`、休止 `eighth2 + quarter2`；`dot_total=2`（m2 voice2 D4、m4 voice2 A3 两个附点四分音符），`visible_rests=4`、`grace_total=0`、共享头 0、无 tuplet。A/B 文件、比较、neutral metadata、whole-original 与仲裁均以哈希绑定，B 原文件不改。

### 133.2 R196 实际评分、覆盖与边界

- **R196 实际响应**：[`026-p006-s02.response.raw.json`](artifacts/after-slice127/app-request-capture-r196/026-p006-s02.response.raw.json)，source **`7ef386b225e4770698b577452c4ddf7a0d23e25142e0a447d7a247b614488d3a`**，weights `0d62838e…22cd`、params `20a813f4…9b55`、cpu。用 [score_d053_slice128_p006s02.py](score_d053_slice128_p006s02.py) 对冻结 truth 评分：**42/42 全 12 字段、语义 42/42、书写音高 42/42，缺 0、多 0、字段错配 `{}`**；观测事件、小节、声部与类型均与 truth 相同（[score-p006-s02-R196-actual.json](artifacts/after-slice128/score-p006-s02-R196-actual.json)）。
- **产品不变（truth-only）**：本段未改产品源码/测试/权重/params/契约/旧 truth，未重建、未重放、未重跑产品套件；当前 lock source `7ef386b2…88d3a`、weights `0d62838e…22cd`、params `20a813f4…9b55` 与 R196 一致。R196 实捕与固定重放对此系统逐字节相同；后续最终同包复验仍需在最终候选上另跑，不能把改图标前 R196 的整本证据当成最终同包通过。
- **独立审计 16/16**：[`audit_d053_slice128_p006s02_truth.py`](audit_d053_slice128_p006s02_truth.py) 不导入 producer/tests/scorer，重核中性五图与 metadata、双盲 42 事件及两处分歧、第三仲裁输入/哈希/裁决、truth 字段/声部闭合/附点、R196 响应与 42/42 评分、lock 身份与覆盖；结果 [audit-d053-slice128-p006s02-truth.json](artifacts/after-slice128/audit-d053-slice128-p006s02-truth.json) SHA **`4bf2489f25b1e1a06db63b0d327819a18b3ca6262579430d0a5ce5675d454e3c`**，`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`、`new_independent_defect=0`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice128/validation-summary.json) SHA **`3e398be1dd3b56b01c3bccc723d815763f35929e1afdcedd2202fa59a6b81acd`**。
- **覆盖**：冻结独立真值升至 **48/63 系统、2758/3293 条 R196 实际事件**；联合完整独立书写音高+节奏/声部 **40 系统、2249 事件**；余 **15 系统、535 事件**（下一捕获顺序 `p006-s03`，prefix027）。D-053 仍唯一 running、未验收；公开队列 50 不动、不开始 #06；整本严格 **>99%（G-A）未达**、同一最终包单页 **≤10.0 秒（G-B）未达**、真实 iPad 识别/计时未测。用户已发来图标参考照片（仅作构图参考，不直接使用），但本段不修改图标，等待后续指示。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理下一未冻结系统 **`p006-s03`（prefix027）**——以 R196 实捕原图生成中性 5PNG→两名独立盲读→必要第三独立像素/记谱仲裁→冻结 truth→对 R196 当前最终包实际实捕评分；只有证据唯一时按通用根因窄修并全套回归/63 重放/最终包真实 15 页复验；不凭产品输出倒改 truth，不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 134. 第一百二十九段：p006-s03 双盲 44/50 与六处共享头/印刷号冲突→第三像素仲裁六处均 voice1 单音、印刷 86→truth 44→R196 实际 44/44 全 12 字段，独立审计 18/18（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§133 下一轮指定按捕获顺序处理 `p006-s03`（prefix027）。**本段完成项**：只用 R196 实捕 `027-p006-s03.crop.png`（2364×289，SHA **`882a77a472e1879fe951d48fc15ec496f80cb8f689f409159f8c1179b79adf75`**）做 RGB、2× Lanczos 与三块重叠裁图，得到中性 5PNG（metadata SHA **`92808fcffdb382325f1245e6518e82dbb3fab733ffb470159b91ca71b86af308`**）。两名全新独立读者分别为 44/50 事件；第三名全新像素/记谱仲裁逐处测量六处候选符头的上下符干与白缝，并裁定印刷号 86；冻结 truth 44 事件；R196 当前识别代码实际响应对 truth **44/44 全 12 字段**。本段为 truth-only：未改产品源码、权重、参数、契约或旧 truth，未重建、未重放、未重跑产品套件。

### 134.1 中性输入、双盲 44/50 冲突与第三仲裁

- **两名全新独立读者**：A [blind-a-p006-s03.json](artifacts/after-slice129/blind/blind-a-p006-s03.json) SHA **`930893c3678e3859491008ced65dc912512623652608c6cdd5451b62a8b25fc5`**，**44 事件（40 音符 + 4 休止）**、40 物理头、小节 `[10,13,10,11]`、voice1 30/voice2 14、事件级附点 3、可见印刷号读作 36；B [blind-b-p006-s03.json](artifacts/after-slice129/blind/blind-b-p006-s03.json) SHA **`f08d1b6958c22741a51ab60ff9eb62f5bbdb3953523ce8ed7e2f113973564230`**，**50 事件（46 音符 + 4 休止）**、小节 `[11,15,11,13]`、voice1 34/voice2 16、事件级附点 4、印刷号读作 86，并把六处候选头各计成上下两声部共享的同一物理头。两者均无 tie/slur/open curve/grace/tuplet。
- **比较**：[blind-comparison-p006-s03.json](artifacts/after-slice129/blind-comparison-p006-s03.json) SHA **`0f90bf84be693c022cc927f97212a209ee062bb985321a27e8b5f76d5618a884`**。A 的 44 个事件与 B 的 50 个事件只在六处候选列（A 记成 voice2，B 记成 voice1/voice2 共享重复）和印刷号/事件附点数上冲突；其余音符、休止、时值、onset 与空白关系一致，`third_arbiter_needed=true`。
- **第三名全新像素/记谱仲裁**：[arbitration-p006-s03.json](artifacts/after-slice129/arbitration-p006-s03.json) SHA **`fec37e137582bbe3ad7b42adfa6efe624fca8c41135b94f3b832e00c114e4d87`**，仅读两份盲读、比较、metadata 与同五张中性图，未读产品/raw/旧 truth。裁决六处全部 **shared_notehead=false、只属于 voice1 八分（duration 1/2、dots 0、voice2=null）**：
  - m1 D4 x248–267,y176–186：上符干 x268–269 从梁 y48 连续到 y183；向下的 x266–267 到 y200 才开始并挂在独立 A3 头上，头底 y190–199 是纸白。
  - m2 首 D4 x652–671,y176–186：上符干 x672–673 y46–181 接向上梁；下符干 y198 起于 A3，y190–197 白缝；印刷附点 core x696–701,y192–197（中心 698.5/194.5）在 A3 附点位置，不属 D4，故 D4 为八分、无附点。
  - m2 末 D4 x1062–1081,y176–186：上符干 x1082–1083 y46–189；y190–198 白缝；下符干 y199–261 属 A3。
  - m3 D4 x1374–1392,y176–186：上符干 x1393–1395 y40–189；y190–197 白缝；下符干 y198–261 属 A3。
  - m4 首 A4 x1736–1755,y146–156：上符干 x1756–1757 y70–159；y161–167 白缝；下符干 y168–225 属独立 E4；附点 core x1780–1787,y162–169（中心 1783.3/165.3）在 E4 位置，故 A4 为八分、无附点。
  - m4 末 A4 x2148–2169,y146–156：上符干 x2170–2171 y70–159；y161–168 白缝；下符干 y169–232 属 E4。
  - 六处符头均实心（stem-free interior fill 0.954–0.967）、11 行核心高；B 的 voice2 重复事件 `E007,E016,E025,E033,E041,E049` 全部驳回，B 的六个 voice1 音（`E006,E015,E024,E032,E040,E048`）是对的；A 的 `e006,e014,e022,e029` 从 voice2 改 voice1，`e014` 并由附点四分改八分；A 的 `e036,e043` 维持 voice1。由此两印刷附点只属 **m2 A3、m4 E4**，事件级 `dot_total=2`，不是 A/B 任一“和弦两音共享附点”的 3/4 口径。
  - **印刷号**：第一字形有闭合上/下环、左竖深笔画与两处中腔（8），第二字形顶部单竖无闭环、仅一个下腔（6）→ **86**；A 的 36 被驳回。
- **冻结 truth revision 1**：[truth-p006-s03-visible-full.json](truth-p006-s03-visible-full.json) SHA **`9ab4ce3169f9d6a9b46b626a5a26b91feba56f326b6cfbba18713cd7366a7879`**。从 A 的 44 事件清单应用上述仲裁修正：44 事件（40 音符 + 4 休止）/40 物理头/18 列；小节 `[10,13,10,11]`、voice1 34/voice2 10；全部类型 `eighth36 + quarter4 + 16th4`（音符 `eighth34 + quarter2 + 16th4`，休止 `eighth2 + quarter2`）；`dot_total=2`、`visible_rests=4`、`grace_total=0`、共享头 0、tuplet 0；两 voice 四小节均闭合为 2 个四分拍。A/B、比较、metadata/whole-original 与仲裁全部以哈希绑定，B 原文件未改。

### 134.2 R196 实际评分、覆盖与边界

- **R196 实际响应**：[027-p006-s03.response.raw.json](artifacts/after-slice127/app-request-capture-r196/027-p006-s03.response.raw.json) SHA **`21b78cbe9a391070dd79d928776c7e3c9e26915be90f55159b5ef1956bdce029`**，source `7ef386b225e4770698b577452c4ddf7a0d23e25142e0a447d7a247b614488d3a`、weights `0d62838e…22cd`、params `20a813f4…9b55`、cpu。用 [score_d053_slice129_p006s03.py](score_d053_slice129_p006s03.py) 对冻结 truth 评分：**44/44 全 12 字段、语义 44/44、书写音高 44/44，缺 0、多 0、字段错配 `{}`**；观测小节、声部、类型与 truth 相同（[score-p006-s03-R196-actual.json](artifacts/after-slice129/score-p006-s03-R196-actual.json) SHA **`986b05f4a3a0ec1ed4fbe35f6832e817559b065f4a36f66d6cd4cfd72ecca2df`**）。
- **产品不变（truth-only）**：本段未改产品源码/测试/权重/params/契约/旧 truth，未重建、未重放、未重跑产品套件；当前 lock source `7ef386b2…88d3a`、weights `0d62838e…22cd`、params `20a813f4…9b55`、semantic_producer SHA `0076549d…4e924` 与 R196 一致。R196 是图标改版前模拟器整本实捕，不能冒充最终同包验收。
- **独立审计 18/18**：[`audit_d053_slice129_p006s03_truth.py`](audit_d053_slice129_p006s03_truth.py) 不导入 producer/tests/scorer，重核中性五图/metadata、双盲 44/50、第三仲裁输入/哈希/裁决、truth 的 44 事件/声部闭合/附点/印刷号、R196 响应与 44/44 评分、lock 身份与覆盖；结果 [audit-d053-s129-p006s03-truth.json](artifacts/after-slice129/audit-d053-s129-p006s03-truth.json) SHA **`e66f6ab286678f2d8d5c56d5a95fe0a70c812d4e64a1d421c98318c8502ab7fc`**，`all_pass=true`、`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`、`new_independent_defect=0`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice129/validation-summary.json) SHA **`1ab18ba5c4b740277c5b7c1034861c602c1bf59072d6398e320b378896fbdebf`**。
- **覆盖**：冻结独立真值升至 **49/63 系统、2802/3293 条 R196 实际事件**；联合完整独立书写音高+节奏/声部 **41 系统、2293 事件**；余 **14 系统、491 事件**（下一捕获顺序 `p006-s04`，prefix028）。D-053 仍唯一 running、未验收；公开队列 50 不动、不开始 #06；整本严格 **>99%（G-A）未达**、同一最终包单页 **≤10.0 秒（G-B）未达**、真实 iPad 识别/计时未测。用户图标照片仅作构图参考，本段不改图标；R196 实捕早于图标改版。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理下一未冻结系统 **`p006-s04`（prefix028）**——以 R196 实捕原图生成中性 5PNG→两名独立盲读→必要第三独立像素/记谱仲裁→冻结 truth→对 R196 当前最终包实际实捕评分；只有证据唯一时按通用根因窄修并全套回归/63 重放/最终包真实 15 页复验；不凭产品输出倒改 truth，不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 135. 第一百三十段：p006-s04 双盲 40/45 与五处 D4 共享头/附点冲突→第三像素仲裁五处均 voice1 单音、印刷 90→truth 40→R196 实际 40/40 全 12 字段，独立审计 18/18（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§134 下一轮指定按捕获顺序处理 `p006-s04`（prefix028）。**本段完成项**：只用 R196 实捕 `028-p006-s04.crop.png`（2364×266，SHA **`4018f6b6c628e8f3dfeffa3f6231f5e5c853ec35dbc951ed41b675b336284159`**）做 RGB、2× Lanczos 与三块重叠裁图，得到中性 5PNG（metadata SHA **`442ffcf0d5def86e732d5431d9a714a92df28ddef696c25dfc0b3bf1ee7fb7a3`**）；产品代码、权重、params、契约、旧 truth 未改；本段只是 truth-only 补独立真值并核对 R196 当前包实际响应。

### 135.1 中性输入、双盲 40/45 冲突与第三仲裁

- **两名全新独立读者**：A [blind-a-p006-s04.json](artifacts/after-slice130/blind/blind-a-p006-s04.json) SHA **`d7e69feaaf552cee8178e1920b590d7eebdb1fdbc527fd76b6258d257f3e4bb0`**，**40 事件（36 音符 + 4 休止）**、36 物理头、小节 `[9,11,9,11]`、voice1 30/voice2 10、事件级附点 2（m2 A3、m4 A3）、印刷号读作 90；B [blind-b-p006-s04.json](artifacts/after-slice130/blind/blind-b-p006-s04.json) SHA **`14fcbbcd67cb8c298cc623d23923e6dd5cfd9cc1f3c6a5d962c8b1dc9cda30ca`**，**45 事件（41 音符 + 4 休止）**、小节 `[9,13,10,13]`、voice1 30/voice2 15、事件级附点 4、印刷号 90，并称五处 D4（m2 onset0、m2 onset3/2、m3 onset1/2、m4 onset0、m4 onset3/2）为 voice1/voice2 共享同一物理头、各多记一个 voice2 事件。两者均无 tie/slur/open curve/grace/tuplet，四处休止、印刷号与其余音高节奏一致。
- **比较**：[blind-comparison-p006-s04.json](artifacts/after-slice130/blind-comparison-p006-s04.json) SHA **`d60f1797a6ff3cdef59729307194c2925c6458243c5484cf426d1b1010403507`**。A 的 40 个事件与 B 的 45 个事件只在五处 D4 候选列（A 仅 voice1 八分单事件；B 标 shared_notehead 并加五个 voice2 重复事件）和事件级附点数上冲突；其余 35 个共同事件音高、时值、onset、声部一致，x/y 最大差 3.0/1.2 px；`third_arbiter_needed=true`。
- **第三名全新像素/记谱仲裁**：[arbitration-p006-s04.json](artifacts/after-slice130/arbitration-p006-s04.json) SHA **`dec3ac33b44d6dfb0570eea186fbce4c95606b7d9aeb24924134bc6399ca4f60`**，仅读两份盲读、比较、metadata 与同五张中性图（whole-original 逐像素测量，其他仅核对哈希），未读产品源码/raw/旧 truth/score。五处裁决全部 **shared_notehead=false、只属于 voice1 八分（duration 1/2、dots 0、voice2=null）**：每处 D4 实心符头只有上符干连续接入；下声部的下符干从 A3 符头 y≈176 才开始，D4 与 A3 之间 y166–173 共 8 行白缝（走廊列无竖向墨迹，逐行最小灰度 191–252）。B 的五个 voice2 重复事件 `E013,E021,E028,E036,E044` 全部驳回并清除其五个 voice1 共享标志；A 的 `e012,e019,e025,e032,e039` 本来就正确，维持 voice1 八分单声部。
  - 五处白缝（下符干列 y166–173 的每行最小灰度）：m2 onset0 `D4` 中心≈(681.34,158.62)，灰值 `[191,216,248,249,244,243,252,251]`，7/8 行 ≥240、8/8 行无 <200 墨迹；m2 onset3/2 中心≈(1092.82,158.10)，`[220,244,250,251,246,246,245,246]`；m3 onset1/2 中心≈(1404.51,157.96)，`[215,239,239,240,243,245,251,250]`；m4 onset0 中心≈(1765.87,158.37)，`[200,223,248,250,237,236,245,247]`；m4 onset3/2 中心≈(2179.38,158.45)，`[211,233,243,243,246,247,247,245]`。
  - **附点**：A 的两处事件附点正确。图中共 2 个印刷附点，均为独立 9–10×8 px 黑斑：m2 中心≈(698.46,171.53)、m4 中心≈(1783.19,171.54)，都在 A3 符头右侧、下加二线谱线上方一间；A3 在这两处 onset0 无符旗（附点四分），B 把附点归给 D4/和弦共享是错的，事件级 `dot_total=2`。
  - **印刷号**：两名读者都读 **90**；仲裁核对两个数字组件 bbox x116–127 与 x128–143、y72–86，仅第一小节有编号，无拍号/调号/速度文字，确认 `printed_measure_number_map={"1":90}`。
- **冻结 truth revision 1**：[truth-p006-s04-visible-full.json](truth-p006-s04-visible-full.json) SHA **`d1b0c0629321ae5ee7d293eee485350ce632cb959ff23d9a1d4f338de1e564eb`**。采用 A 的 40 事件清单（五处候选列本来就正确）：40 事件（36 音符 + 4 休止）/36 物理头/18 列；小节 `[9,11,9,11]`、voice1 30/voice2 10；全部类型 `eighth32 + quarter4 + 16th4`（音符 `eighth30 + quarter2 + 16th4`，休止 `eighth2 + quarter2`）；`dot_total=2`、`visible_rests=4`、`grace_total=0`、共享头 0、tuplet 0；两 voice 四小节均闭合为 2 个四分拍。A/B、比较、metadata/whole-original 与仲裁全部以哈希绑定，B 原文件未改。

### 135.2 R196 实际评分、覆盖与边界

- **R196 实际响应**：[028-p006-s04.response.raw.json](artifacts/after-slice127/app-request-capture-r196/028-p006-s04.response.raw.json) SHA **`2fa2eb47b07e07317d569f0333fd69042a2d46a428a02a7be26faa24c0e04c1a`**，line_result SHA **`d9cb647bea27bc66a8158a15206ab07cdc53f30cf19c2106d2278a9ccd612d76`**，source `7ef386b225e4770698b577452c4ddf7a0d23e25142e0a447d7a247b614488d3a`、weights `0d62838e…22cd`、params `20a813f4…9b55`、cpu。
- **R196 实际评分**：用 [score_d053_slice130_p006s04.py](score_d053_slice130_p006s04.py) 对冻结 truth 评分：**40/40 全 12 字段、语义 40/40、书写音高 40/40，缺 0、多 0、字段错配 `{}`**；观测小节、声部、类型与 truth 相同（[score-p006-s04-R196-actual.json](artifacts/after-slice130/score-p006-s04-R196-actual.json) SHA **`f236bc150fa2c3c9830a56815552d597117bead7cd1218f749fa5dc9d58e1629`**）。
- **产品不变（truth-only）**：本段未改产品源码/测试/权重/params/契约/旧 truth，未重建、未重放、未重跑产品套件；当前 lock source `7ef386b2…88d3a`、weights `0d62838e…22cd`、params `20a813f4…9b55`、semantic_producer SHA `0076549d…4e924` 与 R196 一致。R196 是图标改版前模拟器整本实捕，不能冒充最终同包验收。
- **独立审计 18/18**：[`audit_d053_slice130_p006s04_truth.py`](audit_d053_slice130_p006s04_truth.py) 不导入 producer/tests/scorer，重核中性五图/metadata、双盲 40/45、第三仲裁输入/哈希/五处白缝裁决、truth 的 40 事件/声部闭合/附点/印刷号 90、R196 响应与 40/40 评分、lock 身份与覆盖；结果 [audit-d053-s130-p006s04-truth.json](artifacts/after-slice130/audit-d053-s130-p006s04-truth.json) SHA **`938ed84cacbf1258206eb92bba4f3ba1d8861678db1881adb4a73aa0c24502f9`**，`all_pass=true`、`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`、`new_independent_defect=0`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice130/validation-summary.json) SHA **`f5a2cf74b844d11d1df741ac39abe1668c45c64bed0e85691b730d861a55a999`**。
- **覆盖**：冻结独立真值升至 **50/63 系统、2842/3293 条 R196 实际事件**；联合完整独立书写音高+节奏/声部 **42 系统、2333 事件**；余 **13 系统、451 事件**（下一捕获顺序 `p007-s01`，prefix029）。D-053 仍唯一 running、未验收；公开队列 50 不动、不开始 #06；整本严格 **>99%（G-A）未达**、同一最终包单页 **≤10.0 秒（G-B）未达**、真实 iPad 识别/计时未测。用户图标照片仅作构图参考，本段不改图标；R196 实捕早于图标改版。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理下一未冻结系统 **`p007-s01`（prefix029）**——以 R196 实捕原图生成中性 5PNG→两名独立盲读→必要第三独立像素/记谱仲裁→冻结 truth→对 R196 当前最终包实际实捕评分；只有证据唯一时按通用根因窄修并全套回归/63 重放/最终包真实 15 页复验；不凭产品输出倒改 truth，不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 136. 第一百三十一段：p007-s01 双盲 45/45 全 13 字段零差→冻结 truth 45（5 共享 C4、附点 2）→R196 实际仅 40/45、31/45 全字段；定位共享 C4 低音声部漏投影与附点/休止根因（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§135 下一轮指定按捕获顺序处理 `p007-s01`（prefix029）。**本段完成项**：只用 R196 实捕 `029-p007-s01.crop.png`（2364×244，SHA **`31c98e2863777f645e53eeae58c268e268cfbbcca855a4bf69df5c60c720fcdf`**）做 RGB、2× Lanczos 与三块重叠裁图，得到中性 5PNG（metadata SHA **`9eb9a4f80a4bd5e91cb372ef3e88d837fad7c7ba30a991f762280135de266cba`**）；两名全新独立读者逐字段完全一致；冻结 truth r1 45 事件；对 R196 当前包实际响应用冻结 truth 评分发现 **40/45 事件、31/45 全 12 字段**，并用 raw 探针和像素证据定位根因。本段未改产品源码/测试/权重/params/契约/旧 truth，未重建、未重放、未重跑产品套件。

### 136.1 中性输入、双盲 45/45 零差与 truth

- **两名全新独立读者**：A [blind-a-p007-s01.json](artifacts/after-slice131/blind/blind-a-p007-s01.json) SHA **`f1f6026db7041e249f7bc9ce3518897170351fcf5f5d5d1c41028c9f562dbe37`**，B [blind-b-p007-s01.json](artifacts/after-slice131/blind/blind-b-p007-s01.json) SHA **`64889ed8b62172d0b13a1d87004cf982bd34ad239e23d05003b7907d01d558d7`**；两者都读 **45 事件 = 41 音符 + 4 休止、36 物理符头**，小节 `[9,13,10,13]`，voice1 35/voice2 10，五个共享 C4 物理头（10 个共享 event instances），事件级附点 2（m2、m4 的 voice2 C4 附点四分），印刷号 **94**，tie/slur/open curve/grace/tuplet 全空。
  - 五个共享 C4 位置：m2 onset0（voice1 八分 + voice2 附点四分）、m2 onset3/2（voice1/voice2 各八分）、m3 onset1/2（各八分）、m4 onset0（voice1 八分 + voice2 附点四分）、m4 onset3/2（各八分）。四个可见休止：m1、m3 各八分休止 onset0 + 四分休止 onset1。声部类型：全部 `eighth37 + quarter4 + 16th4`；音符 `eighth35 + quarter2 + 16th4`，休止 `eighth2 + quarter2`；两 voice 四小节均闭合为 2 拍。
- **比较**：[blind-comparison-p007-s01.json](artifacts/after-slice131/blind-comparison-p007-s01.json) SHA **`22fb0355c517ec77996ca345d8c0fd815b52fc6cfba76078ae921cf2831e532e`**。45 事件全部对齐、13 个比较字段 45/45 完全一致，only-A/B 均空、字段差 0；x/y 最大差 2.0/2.0 px；印刷号 94 一致、共享头一致、关系列表均空；`third_arbiter_needed=false`，无需第三仲裁。
- **冻结 truth revision 1**：[truth-p007-s01-visible-full.json](truth-p007-s01-visible-full.json) SHA **`6027da431ca82099add3f523003429fbe8aace74c38bffb926288c4621b2b934`**。45 事件（41 音符 + 4 休止）/36 物理头/18 列；`truth_events_by_measure={"1":9,"2":13,"3":10,"4":13}`、`truth_events_by_voice={"1":35,"2":10}`；`shared_notehead_event_pairs=5`、`shared_notehead_events=10`、`shared_notehead_physical_heads=5`；`dot_total=2`、`visible_rests=4`、`grace_total=0`、tuplet 0、tie/slur/open curve 0；两 voice 每小节 2 拍。A/B 原文件、中性 metadata/whole-original 均以哈希绑定。

### 136.2 R196 实际评分：40/45 事件、31/45 全 12 字段

- **R196 实际响应**：[029-p007-s01.response.raw.json](artifacts/after-slice127/app-request-capture-r196/029-p007-s01.response.raw.json) SHA **`5dd44e0e852583d8a98394f760c86ba856bdc31b7bd5a64175861d1696e9e188`**，line_result SHA **`aa61482e132a8cc810ce45600fe9af7a7206e403db65f1ca7adff2167bd4b8f3`**，source `7ef386b2…88d3a`、weights `0d62838e…22cd`、params `20a813f4…9b55`、cpu。
- **评分失败**：[score-p007-s01-R196-actual.json](artifacts/after-slice131/score-p007-s01-R196-actual.json) SHA **`2df3ee12a780dfdc1294ef69c019ef6d5fbfea4c22eedbdeae8938ec83cd7700`**。R196 实际只出 **40 事件**（voice1 34/voice2 6，小节 `[9,11,9,11]`，类型 eighth33/quarter3/16th4），对 truth 45 事件 **缺 5、多 0**；按小节+声部+类型顺序对齐后 **31/45 全 12 字段**、语义 34/45、书写音高 36/45；`field_mismatch_counts` 非零。本系统未通过。
- **实际错漏**：
  - m2：voice2 两个共享 C4 事件全缺（onset0 附点四分、onset3/2 八分）；voice1 11 个事件全对。
  - m3：voice2 缺 onset1/2 的共享 C4 八分；四分休止错落在 onset1/2（应 onset1）；voice1 全对。
  - m4：onset0 共享 C4 只被发射为 voice2 四分（无附点），缺 voice1 八分这一半；voice2 缺 onset3/2 的共享 C4 八分；voice1 其余 10 事件与 truth 对齐语义均对。
  - 因此 truth 45 相对实际 40：m2 缺2、m3 缺1、m4 缺2；m4 voice2 C4 应附点四分但实际无点四分；m3 四分休止 onset 错 1/2。

### 136.3 根因定位：五处共享 C4 只投影单声部；既有共享门全要求 `stem_dir=both`

- **当前源 raw 探针**：[raw-probe/p007-s01.raw-adaptive.json](artifacts/after-slice131/raw-probe/p007-s01.raw-adaptive.json) SHA **`64eb4ca6575663f80b34e0fbede8614970d106ad9e72108368a94bf92b937e0b`**（66 行，当前 source/lock 相同），raw 探针脚本 [inspect_d053_slice131_raw.py](inspect_d053_slice131_raw.py)。
- **根因诊断**：[diagnosis-p007-s01-R196-fail.json](artifacts/after-slice131/diagnosis-p007-s01-R196-fail.json) SHA **`c0572400be2403f77d6a10e06065b9521f8a595d771fd885dbf443b5b077e398`**，[`diagnose_d053_slice131_p007s01_fail.py`](diagnose_d053_slice131_p007s01_fail.py) 用当前 producer 的纯像素证据函数测量五处 C4；五处均有 **上符干连续接到 raw beam（voice1）**，且下方另有 **一条明确下行形状（voice2）**：
  - m2 onset0：raw `note_eighth` conf 0.843，attrs `stem_dir=down, voice_slot=1`；下符干为普通附点四分（`_unflagged_downward_stem_evidence` 命中，附点 raw `dots_1` x697.7–709.6,y131.6–143.4）。
  - m2 onset3/2：raw `note_eighth` conf 0.996，attrs `stem_dir=<na>, voice_slot=1`；下符干为一条实心横梁八分（`_stacked_bar_down_stem_evidence(expected_bars=1)` 命中）。
  - m3 onset1/2：raw `note_eighth` conf 0.995，attrs `stem_dir=<na>, voice_slot=1`；一条横梁八分。
  - m4 onset0：raw `note_quarter` conf 0.855，attrs `stem_dir=down, voice_slot=2`；下符干为普通附点四分（`dots_1` x1789.6–1801.3,y131.6–143.4）。
  - m4 onset3/2：raw `note_eighth` conf 0.996，attrs `stem_dir=<na>, voice_slot=1`；一条横梁八分。
  - 五处 `_shared_notehead_upward_stem_to_raw_beam_evidence` 全部命中；m1 的 A3 下行八分只有下符干、`up` 证据为 None，可排除；m1 上方音符只有上符干、无下行形状，也可排除。
- **失败机理**：既有共享头投影（`_project_shared_notehead_lower_voice_events`、`_project_shared_notehead_cropped_down_stem_lower_voice_events`、`_project_shared_notehead_beamed_triplet_lower_voice_events`、`_project_shared_notehead_beamed_16th_lower_voice_events`、`_project_shared_notehead_mixed_rhythm_lower_voice_events`）都要求 raw `stem_dir=both`、特定 raw class/完整 clock 形状；本系统五处 raw `stem_dir` 为 `down` 或 `<na>`，所以全部不运行。R196 对每个共享头只保留一个事件（四处 voice1 八分，m4 onset0 误为 voice2 四分），导致 voice2 附点/八分事件缺失、m4 voice1 共享头一半缺失、m3 休止 onset 被错误时钟带偏。
- **下一轮唯一修复目标**：在 `semantic_producer.py` 新增一条**有界、像素证明的共享 C4 低音投影 helper**（不使用 system_id/pitch/坐标硬编码）：measure 的 voice1 clock 必须完整闭合 2 拍；每个候选头必须 raw-backed 且同时有上符干接 raw beam 与唯一明确下行形状（普通四分 / 附点四分 + 邻近 raw `dots_1` / 一梁八分）；把当前只落 voice2 的共享头改回/补为 voice1+voice2 两事件（voice1 八分、voice2 按形状给 quarter/dotted quarter/eighth），并按 x 重排现有 voice2 休止、更新其 onset 至完整 2 拍低音 clock。只追加/校正这些共享 event，不发明休止、不改 raw/阈值/权重/params/契约/旧 truth；配套聚焦单测（正例 + 各类反例）→ Python/JVM 全套回归 → 重放 63 捕获 → 在最终候选包真实 15 页复验，再给出独立审计。未验证前不推进下一条。

**下一轮计划项（只继续 D-053）**：按 §136.3 唯一根因实施上述通用窄修并通过全套回归/63 重放/最终包真实 15 页复验；`p007-s02` 及其余系统暂不启动，不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 137. 第一百三十二段：p007-s01 混合检测方向共享 C4 窄修 → R197 真实 15 页整本 45/45 全 12 字段、独立审计 25/25（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§136 下一轮指定按捕获顺序修复 `p007-s01`（prefix029）。**本段完成项**：实现有界、像素证明的共享头混合检测方向低音投影 helper；修复 R196 初评 40/45（31/45 全 12 字段，缺 5 个共享 C4 低音/上半事件）的根因；Python 156/156、四套 JVM 1443/1443、`installDist`/release 构建 exit0；固定 63 重放仅 `p007-s01` 变、对冻结 truth 45/45 全 12 字段；新源重建最终 release 在全新空模拟器真实 15 页整本 15/15 READY、15/15 SAVED，XCUITest 1 passed/exit0，整本打开与重开均 `第 1 / 28 页`；R197 实际实捕 63/63 HTTP 200、63/63 等于重放、62/63 等于 R196，仅 `p007-s01` 变化，实际 **45/45 全 12 字段**；独立审计 **25/25**。D-053 仍唯一 running、未验收，不开始 #06。

### 137.1 根因、通用窄门与身份

- **修复前 R196 实际**（§136）：`p007-s01` 只出 40/45 事件（voice1 34/voice2 6、小节 `[9,11,9,11]`），全 12 字段 31/45、语义 34/45、音高 36/45，缺 5 多 0（[R196 评分](artifacts/after-slice131/score-p007-s01-R196-actual.json)）。五处共享 C4 头（m2 onset0、m2 onset3/2、m3 onset1/2、m4 onset0、m4 onset3/2）的 raw `stem_dir` 为 `down` 或 `<na>`，而既有共享头门都要求 `both`，所以每个共享头只投影了单声部。
- **新 helper**：`semantic_producer.py` 中的 `_project_shared_notehead_mixed_detected_direction_lower_voice_events`，仅当一整小节满足以下全部条件才执行（无 `system_id`/音高/坐标分支）：voice1 全是具体普通音且 onset 连续、每列时值一致、合计 2 拍；其余 voice2 事件都是具体休止或共享候选；候选必须 raw-backed、raw 类别 eighth/quarter、raw 无附点/倚音、raw 方向不是 `both`、置信度合法；像素必须证明**上符干连续接到 raw beam**，且**恰有一个**下行形状——无旗普通符干（四分）、附点四分（恰一个相邻 raw `dots_1`）或单条实心横梁（八分，无相邻附点）。再按 x 排出连续的低声部两拍时钟（候选 + 既有休止），才添加低音事件、纠正误落 voice2 的共享头，并把既有休止重排到正确 onset；任何条件不满足的小节逐字节保持原样。
- **聚焦单测**：`test_shared_mixed_detected_direction_projects_complete_lower_clock` 覆盖正例与 13 类反例（缺上梁/缺下符干/双梁/缺点/双点/八分带点/无关 voice2 音/`stem_dir=both`/错 raw 类别/上行时钟不闭合/缺匹配上声部/低音总时值错等）。
- **身份/回归**：`semantic_producer.py` SHA **`ebbc4cb6a2da9af0432cfda4906747601de3b0da4e7a001c1033d1fcc7937795`**，test SHA **`5feca14b0f0276aae30a9c34b3ab3d4abf6ec438d298db91562d2da76630fdf4`**，source composite **`c125da31…747bde81b`**，lock SHA **`6781c2…40fe3`**；release 可执行 **`cd3bffb25cc6e6d8d64e55ede289de3375450a5df4d283fe26656a6c6a4a9b76`**；权重 `0d62838e…22cd`、params `20a813f4…9b55` 不变。Python **156/156 OK**（[日志](artifacts/after-slice132/logs/python-unittest.log)）；四套 JVM **1443/1443**（核心识别 380 / MusicXML 104 / App 930 / CLI 29，0 失败/0 错误/0 跳过；[JUnit](artifacts/after-slice132/junit-summary.json)、[Gradle](artifacts/after-slice132/logs/gradle-regression.log)）；[installDist](artifacts/after-slice132/logs/installDist.log) 与 [release 构建](artifacts/after-slice132/logs/build_app_release.log) exit0。

### 137.2 固定 63 重放（相对 R196 实际）

- [重放汇总](artifacts/after-slice132/replay63/replay-summary.json)、[精确差量](artifacts/after-slice132/replay-comparison.json)：**63 个请求全部新源 `c125…`，62 份 line_result 与 R196 实际逐字节相同，仅 `p007-s01` 改变**。
- 变更结果：事件 40→45；m2 新增 voice2 附点四分 C4（`n037`，dotted quarter/1·1/2，onset0）与 voice2 八分 C4（`n038`，onset3/2）；m3 新增 voice2 八分 C4（`n039`，onset1/2）并把既有 voice2 四分休止 onset 从 1/2 移到 **1**；m4 新增 voice1 八分 C4（`n040`，onset0），把原 voice2 四分的 `n029` 改为**附点四分**，新增 voice2 八分 C4（`n041`，onset3/2）。新增 warning 仅出现在 m2/m3/m4，均是本 helper 的窄门 warning。
- 重放后 `p007-s01` 对冻结 truth：**45/45 全 12 字段、语义 45/45、书写音高 45/45、缺 0 多 0、字段错配 `{}`**（[评分](artifacts/after-slice132/score-p007-s01-replay-after-fix.json)）。

### 137.3 R197 全新空模拟器真实 15 页整本

- **隔离身份**：`simctl create` 全新空 iPad Pro 13-inch (M5)，`D053-FinalEntry-R197`，UDID **`1F8415E0-9514-4B4E-80A2-6A63B047BAED`**（[身份](artifacts/after-slice132/simulator-identities-r197.json)）；实装与候选 release 同 SHA **`cd3bffb2…a9b76`**；唯一原 15 页 PDF 夹具 SHA **`36f29a89…70b1`**；`local-host`/捕获代理端口 18958/18956，[host 身份](artifacts/after-slice132/logs/host-identity-r197.json) source `c125…`。
- **真实 UI**：导入唯一原 15 页→逐页识别→校对确认→保存→打开整本→杀进程重开；**15/15 READY、15/15 SAVED、XCTest 1 passed / 0 failed / 0 skipped、exit0**，整本打开与重开均 `第 1 / 28 页`（[xcodebuild 日志](artifacts/after-slice132/logs/xcodebuild-r197-full.log)、[xcresult 摘要](artifacts/after-slice132/logs/xcresult-summary-r197.json)）。
- **实际实捕**：[代理 rows](artifacts/after-slice132/logs/proxy-r197-requests.jsonl) 63/63 HTTP 200、全部 source `c125…`；实际捕获 **63/63 与重放逐字节相同、62/63 与 R196 相同、仅 `p007-s01` 改变**（[actual capture 汇总](artifacts/after-slice132/actual-capture-r197-summary.json)）。R197 实际 `p007-s01` 评分 [score-p007-s01-R197-actual.json](artifacts/after-slice132/score-p007-s01-R197-actual.json)：**45/45 全 12 字段、语义 45/45、书写音高 45/45、缺 0 多 0、错配 `{}`**，观测小节 `[9,13,10,13]`、voice1 35/voice2 10、eighth37/quarter4/16th4。
- **保存落盘**：相对 R196 实际保存，**仅 `rqp-36f29a89b7d1cbfb-7.musicxml` 与整本 `mx-book-36f29a89b7d1cbfb.musicxml` 改变**，其余 14 页逐字节同；page index 7 从 141→**146** notes（+5）、12 rests、0 time-mod；整本 **853391 字节 / SHA `7c7f3c96…bc44e` / 3298 notes / 54 rests / 35 grace / 1002 time-mod / 227 小节**（[saved-musicxml-r197.json](artifacts/after-slice132/saved-musicxml-r197.json)）。
- **诊断计时（非 G-B）**：R197 模拟器 confirm→READY **min 6.737 / median 8.337 / max 14.340 秒**；**第 1、8、9、15 页 >10 秒**；tap→READY min 9.247 / max 16.880 秒。见 [r197-app-timings.json](artifacts/after-slice132/r197-app-timings.json)。这是 iOS 模拟器诊断值，不是真机验收，不能宣称 G-B。

### 137.4 独立审计、覆盖与边界

- **独立审计 25/25**：[`audit_d053_slice132_p007s01_r197.py`](audit_d053_slice132_p007s01_r197.py) 不导入 producer/tests/评分器；重核中性图/metadata、双盲与 truth、raw 66 行、新 helper 源码边界、Python/JVM 回归、63 重放、R197 真实 UI/实捕/保存 XML/计时/隔离身份。结果 [audit-d053-slice132-p007s01-r197.json](artifacts/after-slice132/audit-d053-slice132-p007s01-r197.json) SHA **`896992029881542db2dad887c64e3cfd2d5c26f54a541e0b8bb4ff5edef83063`**，`all_pass=true`、`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice132/validation-summary.json) SHA **`e9bc0c3ec548a6b51f3c0fa94fc6aa56a3425157088fd31a8dccc1c3719bf22f`**。
- **覆盖**：冻结独立真值仍为 **51/63 系统、2887/3298 条 R197 实际事件**；联合完整独立书写音高+节奏/声部 **43 系统、2378 事件**；余 **12 系统、411 事件**（下一捕获顺序 `p007-s02`，prefix030）。旧 truth 期望未改，D-053 仍唯一 running、未验收；公开队列仍 50，不开始 #06；G-A 严格 >99%、G-B 同一最终包单页 ≤10.0 秒、真实 iPad 均未达或未测。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理 `p007-s02`（prefix030）——用 R197 实捕原图生成中性 5PNG→两名全新独立盲读→必要时第三独立像素/记谱仲裁→冻结 truth→对 R197 当前最终包实际实捕评分；只有证据唯一才按通用根因窄修，并跑全套回归/63 重放/最终包真实 15 页复验；不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 138. 第一百三十三段：p007-s02 中性双盲 33/50 实质分歧→第三像素仲裁→冻结 truth 33；连接单旗/下头守卫窄修→R198 真实 15 页整本 33/33 全 12 字段、独立审计 24/24（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§137 下一轮指定按捕获顺序修复 `p007-s02`（prefix030）。**本段完成项**：完成中性双盲/第三仲裁/冻结 truth；查明 R197 实际 31/33 的根因是 m2 两个 voice2 A3 共享头漏投影；仅扩既有混合检测方向 helper 的“下行形状”证据，接受有连续下符干连接、无下方 raw beam、且同列没有更低 raw 音符头的单一高置信下旗；修复上声部误配与 p007-s01 回归后，Python **157/157**、四套 JVM **1443/1443**、`installDist`/release exit0；固定 63 重放 **62 同 R197 实际、仅 `p007-s02` 变**；最终 release 在全新空模拟器真实 15 页整本 **15/15 READY、15/15 SAVED**、XCTest 1 passed/exit0；R198 实际实捕 **63/63 HTTP 200、63/63 等于重放、62/63 等于 R197、仅 `p007-s02` 变化**；R198 实际 `p007-s02` **33/33 全 12 字段**；独立审计 **24/24**。D-053 仍唯一 running、未验收，不开始 #06。

### 138.1 中性盲读、第三像素仲裁与 truth

- **输入**：R197 实捕 `030-p007-s02.crop.png` 2364×270、SHA **`89c477e316d37938ddf120c1b3eb2cc6ca8c3af8594dbaab88664a5c703b3c79`**；仅 RGB、2×Lanczos、三块重叠处理成中性 5PNG（[metadata](artifacts/after-slice133/neutral/p007-s02/neutral-metadata.json) SHA `7d9164cd…c3c1e`、whole-original SHA `7a4850f0…d9617`）；无识别输出/旧 truth/历史材料参与盲读。
- **双盲分歧**：A 33 事件（32 音符+1 休止）、B 50 事件；两者都读到 30 个物理符头、4 小节、印刷号只有“98”。分歧不是音高/节奏，而是 B 把 m2/m3/m4 共 19 个和弦头都当作共享头，A 只把 m2 两处低音 A3 当作共享头并漏掉 m3 A3 的 voice2 归属。
- **第三独立像素/记谱仲裁**（[arbitration-p007-s02.json](artifacts/after-slice133/arbitration-p007-s02.json) SHA `18bddfcf…a8cc`；仅读 5 张中性 PNG/metadata 与两份盲读 JSON）：逐列实测上/下符干与之间白缝。m2 onset0/3/2 只有最低 A3 被向下符干附着，A4/D4 只属 voice1，采 A；m3 onset1 的上符干在 D4 止住，A3 只有独立下符干，A/B 各错一部分，仲裁改为 A4/D4=voice1、A3=voice2（不共享）；m4 onset0/3/2 只有 A3 属 voice2，其他四个上声部符头为 voice1，采 A。B 的其余 voice2 重复事件与附点归上声部均驳回。
- **冻结 truth**（[truth-p007-s02-visible-full.json](truth-p007-s02-visible-full.json) SHA **`356929bd4f4c9306d2ba2ff1ca3d0513dc33a721f0653fc742b7fb8ffb6cd275`**，revision 1）：**33 事件=32 音符+1 休止、30 物理头、16 列**；小节 `[4,11,5,13]`；voice1 27 / voice2 6；eighth22 + quarter7 + 16th4（音符 eighth22 + quarter6 + 16th4；休止 quarter1）；2 个附点（m2/m4 voice2 A3 附点四分）；两个共享 A3 物理头（m2 onset0 与 3/2，共 4 共享事件）；无 grace/tuplet/tie/slur/排除字形。voice1 四小节各满 2 拍；voice2 m2–m4 各满 2 拍，m1 无可见 voice2 事件/休止，不补造。

### 138.2 R197 失败根因、窄修与防回归

- **R197 实际基线**（[score-p007-s02-R197-actual.json](artifacts/after-slice133/score-p007-s02-R197-actual.json)）：31 事件（voice1 27/voice2 4，小节 `[4,9,5,13]`）；全 12 字段 31/33、语义 31/33、音高 31/33；**只缺 m2 两个 voice2 A3**：`n031` 应为 `A3 quarter 3/2 dots1 onset0 voice2`（shared）、`n032` 应为 `A3 eighth 1/2 dots0 onset3/2 voice2`（shared）；缺 2、多 0、已存事件无字段错。
- **原始行**：最终源 raw 探针 53 行（[raw-adaptive](artifacts/after-slice133/raw-probe/p007-s02.raw-adaptive.json)，SHA `a0cd19e4…b2bf`；[meta](artifacts/after-slice133/raw-probe/meta.json) 绑定 source `8e444a22…0506a`）。m2 末尾 A3 为 `note_eighth/conf .967/stem_dir <na>`，raw `flag` `[1102.4,207.3,1118.7,241.0]` conf .998；A3 上符干同时接 raw beam，而旧混合方向 helper 只认无旗下符干（quarter）或一梁（eighth 的 bar 形状），单弯旗不满足，故缺 voice2。
- **窄修**（`semantic_producer.py::_downward_single_flag_evidence`，接入既有 `_project_shared_notehead_mixed_detected_direction_lower_voice_events`）：仅接受**一个高置信 raw flag 位于符头正下方**、符头高度比落单一旗带、**从该符头下缘到旗顶有连续暗符干列**、无下方 raw beam，且**同一横向列没有更低 raw 音符头**；该下旗形状与既有“一梁”互斥归一为同一个 eighth 形状（`unflagged XOR eighth_shape`）。这样既补上 m2 末尾的旗形 voice2 A3，又不会把同一上符干上的 E4/D4 等更高和弦头误当共享头，也不改动 p007-s01 原本由 one-bar 证据成立的共享 C4。未改 raw/权重/params/阈值/契约/truth，无 `system_id`/音高/坐标特判。
- **聚焦单测**：`test_shared_mixed_detected_direction_projects_complete_lower_clock` 新增正例 `flagged_eighth` 与反例 `flag_none`/`flag_unattached`/`flag_twice`/`flag_with_dot`/`flag_beam_below`/`flag_too_tall`；新增 `test_downward_single_flag_rejects_upper_chord_head_in_same_column`，覆盖同列上部和弦头被下头守卫拒绝。
- **身份/回归**：`semantic_producer.py` SHA **`79d57c80bf3a7d00edf24ea5905fdc9c915fb6e6468188f1db991075c794157a`**；`test_semantic_producer.py` SHA **`67bcdf317e623a85d2d0b76343b44e6e008e9a67505c8cecc67c1861aa216917`**；source **`8e444a22ab7b6c9ede8da4ea688fbe08aab10c063f237e8dbea5ab9a1dd0506a`**；release 可执行 **`59cd41ba98b6b3a6358e3f666961088ff7081f77dcd0127d5e5ed50380f75e44`**；权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。Python **157/157 OK**（[日志](artifacts/after-slice133/logs/python-unittest.log)）；四套 JVM **1443/1443**（核心识别 380 / MusicXML 104 / App 930 / CLI 29，0 失败/错误/跳过；[JUnit](artifacts/after-slice133/junit-summary.json)）；[installDist](artifacts/after-slice133/logs/installDist.log) 与 [release](artifacts/after-slice133/logs/build_app_release.log) exit0。

### 138.3 固定 63 重放与 R198 真实 15 页整本

- **重放**：[replay-comparison.json](artifacts/after-slice133/replay-comparison.json) / [replay-summary](artifacts/after-slice133/replay63/replay-summary.json)：63 个请求全部新源 `8e444a22…`；**62 份逐字节同 R197 实际，仅 `p007-s02` 改变**。新增 `n031` A3 quarter 附点 voice2 onset0、`n032` A3 eighth voice2 onset3/2；31→33 事件、voice1 27→27、voice2 4→6、小节 `[4,9,5,13]→[4,11,5,13]`；新增一条通用窄门 warning 于 m2；对冻结 truth **33/33 全 12 字段、语义 33、音高 33、缺 0 多 0、错配 `{}`**（[重放评分](artifacts/after-slice133/score-p007-s02-replay-after-fix.json)）。
- **R198 隔离身份**：`simctl create` 全新空 iPad Pro 13-inch (M5)，**`D053-FinalEntry-R198`**，UDID **`94CF041D-FE4E-4645-9D25-56F477ACA541`**（[身份](artifacts/after-slice133/simulator-identities-r198.json)）；候选/实装可执行同 SHA **`59cd41ba…f75e44`**；唯一原 15 页 PDF 夹具 SHA **`36f29a89…70b1`**；宿主/捕获代理 18958/18956，[宿主身份](artifacts/after-slice133/logs/host-identity-r198.json) source `8e444a22…`。
- **真实 UI**：导入唯一原 15 页→逐页识别→校对确认→保存→打开整本→杀进程重开；**15/15 READY、15/15 SAVED、XCTest 1 passed / 0 failed / 0 skipped、exit0**，整本打开与重开均 `第 1 / 28 页`（[xcodebuild 日志](artifacts/after-slice133/logs/xcodebuild-r198-full.log)、[xcresult 摘要](artifacts/after-slice133/logs/xcresult-summary-r198.json)）。
- **实际实捕**：63/63 HTTP 200、全部 source `8e444a22…`；实际捕获 **63/63 与重放逐字节相同、62/63 与 R197 相同、仅 `p007-s02` 改变**（[actual capture 汇总](artifacts/after-slice133/actual-capture-r198-summary.json)、[proxy rows](artifacts/after-slice133/logs/proxy-r198-requests.jsonl)）。R198 实际 `p007-s02` 评分 [score-p007-s02-R198-actual.json](artifacts/after-slice133/score-p007-s02-R198-actual.json)：**33/33 全 12 字段、语义 33/33、书写音高 33/33、缺 0 多 0、错配 `{}`**，观测小节 `[4,11,5,13]`、voice1 27/voice2 6。
- **保存落盘**：相对 R197 实际保存，**仅 `rqp-36f29a89b7d1cbfb-7.musicxml` 与整本 `mx-book-36f29a89b7d1cbfb.musicxml` 改变**，其余 14 页逐字节同；page index 7 从 146→**148** notes（+2），12 rests、0 time-mod；整本 **853953 字节 / SHA `c63a59e8…1e65fb` / 3300 notes / 54 rests / 35 grace / 1002 time-mod / 227 小节**（[saved-musicxml-r198.json](artifacts/after-slice133/saved-musicxml-r198.json)）。
- **诊断计时（非 G-B）**：R198 模拟器 confirm→READY **min 7.045 / median 7.992 / max 11.377 秒**；**第 1、9、13 页 >10 秒**；tap→READY min 9.569 / max 13.893 秒。见 [r198-app-timings.json](artifacts/after-slice133/r198-app-timings.json)。这是 iOS 模拟器诊断值，不是真机验收，不能宣称 G-B。

### 138.4 独立审计、覆盖与边界

- **独立审计 24/24**：[`audit_d053_slice133_p007s02_r198.py`](audit_d053_slice133_p007s02_r198.py) 不导入 producer/tests/评分器/汇总器；重核中性图与双盲/第三仲裁和 truth、raw 53 行、helper 源码边界/下头守卫/同列上声部拒绝、Python/JVM 回归、63 重放、R198 真实 UI/实捕/落盘 XML/计时/隔离身份。结果 [audit-d053-slice133-p007s02-r198.json](artifacts/after-slice133/audit-d053-slice133-p007s02-r198.json) SHA **`6605a310af9eb348dc2da80c648ef9ff96ed5269f13032f11fcbb107e0b7cfa0`**，`all_pass=true`、`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice133/validation-summary.json) SHA **`4cb6134b912defa074ecb60b0464272edee6d2edb4162eaf7578d8369a50157b`**。
- **覆盖**：冻结独立全字段真值增至 **52/63 系统、2920/3300 条 R198 实际事件**；联合完整独立书写音高+节奏/声部 **44 系统、2411 事件**；全字段余 **11 系统、380 事件**（下一捕获顺序 `p007-s03`，prefix031）；联合余 19 系统、889 事件。旧 truth 期望未改，D-053 仍唯一 running、未验收；公开队列仍 50，不开始 #06；G-A 严格 >99%、G-B 同一最终包单页 ≤10.0 秒、真实 iPad 均未达或未测。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理 `p007-s03`（prefix031）——用 R198 实捕原图生成中性 5PNG→两名全新独立盲读→必要时第三独立像素/记谱仲裁→冻结 truth→对 R198 当前最终包实际实捕评分；只有证据唯一才按通用根因窄修，并跑全套回归/63 重放/最终包真实 15 页复验；不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。


## 139. 第一百三十四段：p007-s03 双盲各 41、仅 E5 声部一处分歧→第三像素仲裁采纳 voice1→冻结 truth 41；R198 当前包实际 41/41 全 12 字段、独立审计 15/15（2026-12-24，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§138 下一轮指定按捕获顺序处理 `p007-s03`（prefix031）。**本段完成项**：只用 R198 实捕 `031-p007-s03.crop.png`（2364×314，SHA **`fe25fe521608e894c5b8daeca070878340cd2bf83e62ab389b41a565f236ebf2`**）做 RGB、2× Lanczos 与三块重叠裁图，得到中性 5PNG（metadata SHA **`a2dba350b89a97e5da10bdc756c7b12d9fb752eba24855bb1caf013f122985c1`**、whole-original SHA **`31cf496f8c5e452d5f6e87883aa13dfcaf677082d6094278c1dec5db7e3973fb`**）；产品源码、测试、权重、params、契约、旧 truth 未改；本段只是 truth-only 补独立真值并核对 R198 当前包实际响应。

### 139.1 中性输入、双盲 41 与唯一 E5 声部分歧

- **两名全新独立读者**（只读中性五 PNG 与 metadata）：A [blind-a-p007-s03.json](artifacts/after-slice134/blind/blind-a-p007-s03.json) SHA **`3723e58b5e5c6fe64ddb6e1aa79714d919557dff7b66b42b7c36fd73ac164c09`**；B [blind-b-p007-s03.json](artifacts/after-slice134/blind/blind-b-p007-s03.json) SHA **`95d9fea9c9f92bc48ac7c2777cef65c1d5843711effdf8d5aceb150857df1522`**。两人都独立得 **41 事件 = 37 音符 + 4 休止、37 个物理符头**，小节 `[10,11,9,11]`，可见印刷号只有 **102**，无拍号/调号、无共享头、无 grace/tuplet/tie/slur。音高/节奏/休止汇总一致：全部 `eighth33 + quarter4 + 16th4`（音符 `eighth31 + quarter2 + 16th4`，休止 `eighth2 + quarter2`），事件级附点 2 个，均在 m2、m4 的 onset 0 低音 D4 附点四分。
- **唯一实质分歧**：m1 第 2 个节奏列（onset=1/2、eighth，x≈247–288）的 E5（约 x276.5,y147.5）声部归属。A 判 voice1 上声部和弦 `{A5,E5,D5,D4}`、voice2 单独 `{A3}`（voice1 31 / voice2 10）；B 把 E5 归 voice2 `{E5,A3}`、voice1 `{A5,D5,D4}`（voice2 11）。除 E5 声部外，其他 40 个事件与所有音高/时值/onset/附点/休止/印刷号一致；坐标最大差约 2.0 px，非计分差异。
- **第三名全新像素/记谱仲裁**：[arbitration-p007-s03.json](artifacts/after-slice134/arbitration-p007-s03.json) SHA **`058f426e9addcd665383c32122c8aa639cc93c4e55d877bccdfef0d0a73db78e`**，仅读五张中性 PNG/metadata 与两份盲读，未读产品源码/raw/旧 truth/评分器。逐像素测量后 **采用 A：E5 属 voice1**。证据：x≈267–268 的连续上符干与 y≈73–82 的上符梁相连并向下连续至 D4（止于 y≈213）；E5 是 D5–E5 二度音程向右错位的上音，直接附着该上符干，无独立符干/符旗，右缘 y=158–208 空白带最小灰度 ≥211；D5 与 E5 独立符头（阈值 80 核心框分别为 `[249,149,268,161]`、`[268,140,285,154]`）；A3 的独立下符干在 x≈266–267、从 y≈224 向下至 y≈282，仅连接 A3，并有单个下旗框 x272–282、y252–277；D4 上符干与 A3 下符干之间有 **10 行白缝 y214–223**（灰度 232–254），推翻 B 的“同一符干上下共用、旗在脚端”前提。其余 40 个事件复核一致，无共享符头。
- **冻结 truth revision 1**：[truth-p007-s03-visible-full.json](truth-p007-s03-visible-full.json) SHA **`96fdc8cbe26722d8d747d19132c875675401b353cbc39a2592054f816dce05d2`**。41 事件（37 音符 + 4 休止）/37 物理头/18 列；小节 `[10,11,9,11]`；voice1 31 / voice2 10；类型总计 `eighth33 + quarter4 + 16th4`；`dot_total=2`、`visible_rests=4`、`grace_total=0`、共享头事件 0、tuplet 0；印刷号 `102`。每小节 voice1 与 voice2 各闭合为 2 个四分拍。A/B/仲裁/metadata 与 R198 crop 全部以哈希绑定，B 原文件未改。

### 139.2 R198 实际评分、产品不变与覆盖

- **R198 实际响应**：[031-p007-s03.response.raw.json](artifacts/after-slice133/app-request-capture-r198/031-p007-s03.response.raw.json) SHA **`40a492f39fd566a26fdd944be83ce8d7f53cbed51a04bfc34db2abfad4f2adcc`**；source `8e444a22…0506a`、weights `0d62838e…22cd`、params `20a813f4…9b55`、cpu。
- **R198 实际评分**：用 [score_d053_slice134_p007s03.py](score_d053_slice134_p007s03.py) 对冻结 truth 评分：**41/41 全 12 字段、语义 41/41、书写音高 41/41，缺 0、多 0、字段错配 `{}`**；观测小节 `[10,11,9,11]`、voice1 31/voice2 10、类型 `eighth33/quarter4/16th4`（[score-p007-s03-R198-actual.json](artifacts/after-slice134/score-p007-s03-R198-actual.json) SHA **`75fd286095a84c26b8cb0b31cf067512b366435401c1e11eced5fafa534a367e`**）。
- **产品不变（truth-only）**：本段未改产品源码/测试/权重/params/契约/旧 truth，未重建、未重放、未重跑产品套件。当前 `semantic_producer.py` SHA **`79d57c80bf3a7d00edf24ea5905fdc9c915fb6e6468188f1db991075c794157a`**、test SHA **`67bcdf317e623a85d2d0b76343b44e6e008e9a67505c8cecc67c1861aa216917`**、lock SHA **`94e889ee53d0c913275f4af6bd07c922f0a8fed68cd2de9aa594bb8f120f87c9`**、lock source `8e444a22…0506a`、release 二进制 SHA **`59cd41ba98b6b3a6358e3f666961088ff7081f77dcd0127d5e5ed50380f75e44`**、weights `0d62838e…22cd`、params `20a813f4…9b55`，与 R198 实捕身份相同。
- **独立审计 15/15**：[`audit_d053_slice134_p007s03.py`](audit_d053_slice134_p007s03.py) 不导入 producer/tests/评分器/汇总器，重核中性图/metadata、双盲 41/41、唯一 E5 声部差、第三仲裁输入/哈希/证据、truth 计数/声部时钟/附点、R198 实际响应逐事件 12 字段、当前产品身份与覆盖；结果 [audit-d053-slice134-p007s03.json](artifacts/after-slice134/audit-d053-slice134-p007s03.json) SHA **`98a2cad4c53a84c2dcfb11384a3fc1ddca741bb381beb07921050790ab225f12`**，`all_pass=true`、`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`、`new_independent_defect=0`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice134/validation-summary.json) SHA **`3e2ed125213c1a7c7a6236fad58f2160440172d853a350fb06d2ff1b81a4d54b`**。
- **覆盖**：冻结独立全字段真值升至 **53/63 系统、2961/3300 条 R198 实际事件**；联合完整独立书写音高+节奏/声部 **45 系统、2452 事件**；全字段余 **10 系统、339 事件**（下一捕获顺序 `p007-s04`，prefix032）；联合余 18 系统、848 事件。旧 truth 期望未改，D-053 仍唯一 running、未验收；公开队列仍 50，不开始 #06；G-A 严格 >99%、G-B 同一最终包单页 ≤10.0 秒、真实 iPad 均未达或未测。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理 `p007-s04`（prefix032）——用 R198 实捕原图生成中性 5PNG→两名全新独立盲读→必要时第三独立像素/记谱仲裁→冻结 truth→对 R198 当前最终包实际实捕评分；只有证据唯一才按通用根因窄修，并跑全套回归/63 重放/最终包真实 15 页复验；不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 140. 第一百三十五段：p007-s04 双盲 29、三处 E5 声部与唯一附点第三仲裁采 B→冻结 truth 29；R198 实际 27/29 漏独立 `dots_1`→唯一归属+像素墨窄修→R199 63/63 实捕=重放、实际 29/29、独立审计 25/25（2026-12-25，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§139 下一轮指定按捕获顺序处理 `p007-s04`（prefix032）。**本段完成项**：只用 R198 实捕 `032-p007-s04.crop.png`（2364×296，SHA **`c12473ac464f685cd3337a6eb741c7c17568ce466d48f798eb1bac6a661c8247`**）做 RGB、2× Lanczos 与三块重叠裁图，得到中性 5PNG（metadata SHA **`200ff7d36fdcc88b10988a41146c8e425bda53c20163a44b908b055bec15b0f1`**、whole-original SHA **`a10dfc49bddbb1965ca9abec1d0116330c5ba1b85661c7eb7596650995f70ad7`**）；产品权重、params、raw 检测行、旧 truth 与契约未改。

### 140.1 中性双盲各 29、三处 E5 声部与唯一附点争议、第三仲裁采 B

- **两名全新独立读者**（只读中性五 PNG 与 metadata）：A [blind-a-p007-s04.json](artifacts/after-slice135/blind/blind-a-p007-s04.json) SHA **`e6b0d8e0ddba17df840813a7df5e364e9e951f21e04bee893c4c1d1793bac475`**；B [blind-b-p007-s04.json](artifacts/after-slice135/blind/blind-b-p007-s04.json) SHA **`c369a189a153bd8f73f876a55f184ea060d3e252583d5e17e827968e98ee8a30`**。两人都独立得 **29 事件 = 26 音符 + 3 休止、26 个物理符头、3 个小节**，小节 `[9,13,7]`，唯一可见印刷号 **106**，无拍号/调号、无共享头、无 grace/tuplet/tie/slur；全部音高、休止与 onset 一致。
- **初始实质分歧**：三处五头和弦（m2 onset0、m2 onset3/2、m3 onset1）的 E5 声部归属。A 把 E5 与 A3 归下声部 voice2（原始 A 为 voice1 19/voice2 10，且 m2 onset0 E5 为 `dotted_quarter` dots1），把唯一 m2 附点同时扩到 E5 与 A3；B 把三处 E5 都归 voice1 和弦 `{A5,E5,D5,D4}`，voice2 仅 A3，唯一附点只属 A3。
- **第三名全新像素/记谱仲裁**：[arbitration-p007-s04.json](artifacts/after-slice135/arbitration-p007-s04.json) SHA **`f0984947801dacdf6e861485b9be7d57a01a0586e2a0042dad5aad487e2fa45b`**，仅读五张中性 PNG/metadata 与两份盲读，未读产品 raw/源码/旧 truth/评分器。逐像素测得 m2a 上干 x≈944–949，y=56–196 止于 D4；A3 独立下干 y=204–263；D4/A3 之间 y=197–203 谷值 `[248,247,247,247,245,237,238]`，无像素 ≤230；m2b 与 m3 同样上干止于 y196、A3 下干始于 y204，白缝 7 行。E5 在干右侧直接接上干，D4 左侧接同干；唯一附点核心框 `(970,198)–(977,206)`、中心约 `(973.4,201.8)`，在 A3 谱位，E5 上方约 72px 无第二附点。裁定 **采 B**：三处 voice1=`{A5,E5,D5,D4}`、voice2=`{A3}`；只有 m2 onset0 A3 附点。对 A 差 3 个 E5 事件（6 个字段：voice3、e5 m2 的 duration/type/dots），对 B 实质字段零差。
- **冻结 truth revision 1**：[truth-p007-s04-visible-full.json](truth-p007-s04-visible-full.json) SHA **`1532029403f8f4ff0a4d0f6d9fe60779c89075e7a8c0ac1589a1f7a1e863ddcc`**。29 事件（26 音符 + 3 休止）/26 物理头/11 列；小节 `[9,13,7]`；voice1 22 / voice2 7；类型总计 `eighth18 + quarter9 + 16th2`（音符 `eighth17 + quarter7 + 16th2`，休止 `eighth1 + quarter2`）；`dot_total=1`、`visible_rests=3`、`grace_total=0`、共享头 0、tuplet 0；印刷号 `106`。每小节 voice1 与 voice2 均闭合为 2 个四分拍。A/B/仲裁/metadata 与 R198 crop 均以哈希绑定，B 原文件未改。

### 140.2 R198 实际 27/29、唯一根因：普通非共享音的独立 `dots_1` 未被消费

- **R198 实际基线**：[032-p007-s04.response.raw.json](artifacts/after-slice133/app-request-capture-r198/032-p007-s04.response.raw.json)；R198 source `8e444a22…0506a`。评分 [score-p007-s04-R198-actual.json](artifacts/after-slice135/score-p007-s04-R198-actual.json) SHA **`c8f5bcd8aee6397bbb27fde555ed55d2bcea7ee94903e685a6a7a572c2e67fb9`**：**27/29 全 12 字段、语义 27、音高 29，缺 0 多 0，字段错配 `{duration:1, dots:1, onset:1}`**。两处错都源自 m2 唯一附点：`n012` A3 应 `quarter/3/2/dots1/onset0/voice2`，实际 `quarter/1/dots0/onset0`；`n020` 后续 A3 eighth 应 onset `3/2`，实际被提前到 `1`，使 voice2 m2 可见总时值仅 `3/2`。
- **raw 证据**：[p007-s04.raw-adaptive.json](artifacts/after-slice135/raw-probe/p007-s04.raw-adaptive.json) SHA **`118b9319d477876f7c71743fbbd5fd443e430626c731e3e2ce4dfcd31d129a21`**（46 行，与既有 raw-collect 同字节）。`note_quarter` 第 35 行 A3：box `[951.7,205.0,972.2,220.2]`，conf .943，`voice_slot=2`、`stem_dir=down`，`attrs.dots="<na>"`；第 41 行单独 `dots_1` conf **0.723**、box `[975.4,197.7,986.6,210.4]`。该 dot 只有 **1 个**相邻 raw 音符 owner（A3），横向 gap 3.2px、中心纵向差 −8.55px（符头高 15.2px，<0.75 高度上限）；归一化图像 dot box 内 **65 个 <160 暗像素**（<128 为 45 个）。旧 `_raw_duration` 仅读 `attrs.dots`，`_attached_rest_dot_count` 只处理休止，共享头 helpers 只在共享场景消费 `dots_1`，因此普通非共享 A3 的 dot 从未进入事件。诊断 [diagnosis-p007s04-separate-dot-root-cause.json](artifacts/after-slice135/diagnosis-p007s04-separate-dot-root-cause.json) SHA **`d11323847b2c25d6c0b2963ee2b2c7b6665f911a779ab99b2abfdb3d21a0f672`**。

### 140.3 通用窄修、回归与 63 重放

- **窄修**：新增通用 `_attached_note_dot_count`：仅当一个 `dots_1` raw 行对全部 raw 音符计算后恰有 **1 个**几何相邻 owner、该 owner 是当前 raw 音符、dot conf≥0.5、垂直中心差 ≤0.75 个符头高、dot box（归一化图）内 <160 暗像素≥24、且该音符恰有 1 个候选 dot 时，把 `dots=1` 并重算 duration；已有数字 `attrs.dots` 优先；两个相邻音符共争一个 dot 时留给既有共享头 helper，不猜 owner；多个 dot 不加时值。新增 warning `separate_raw_dots_1_attached_to_sole_adjacent_note_with_pixel_ink`。无 `system_id`/音高/坐标特判，未改 raw/权重/params/全局阈值/契约/旧 truth。新增聚焦单测 `test_separate_note_dot_requires_unique_owner_confidence_and_ink`（正例与低置信、双 owner、双 dot、无墨、无图像拒绝）和 `test_separate_detected_dot_extends_quarter_and_shifts_following_onset`（完整投影后下一 onset 移动）。
- **身份/回归**：`semantic_producer.py` SHA **`a883369f4b9caccd9c3c2b1d43fe74a9fde4355f6e7674d0104647ba0887e36f`**；`test_semantic_producer.py` SHA **`6218119ef2e2df84a6c0b790bfec772876e3439e832b461802aaa96922400727`**；source **`8277e9159a4c7084ada3f8c85db21415f76e25623c7a300127a311a7e51cff01`**；lock SHA **`a8fd54e3c901a9a3c37d43b81770626b151415a4b53cac06960850df5683f698`**，lock/`LocalRecognitionHost.kt` 同新源；release 可执行 **`769fe840fc6934a3e3edcbebed9a11fa39c6ecb5a8706902b1296de809b7abec`**；权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。Python **159/159 OK**（[日志](artifacts/after-slice135/logs/python-unittest.log)）；四套 JVM **1443/1443**（核心识别 380 / MusicXML 104 / App 930 / CLI 29，0 失败/错误/跳过；[JUnit](artifacts/after-slice135/junit-summary.json)、[Gradle](artifacts/after-slice135/logs/gradle-regression.log)）；[installDist](artifacts/after-slice135/logs/installDist.log) 与 [release 构建](artifacts/after-slice135/logs/build_app_release.log) exit0。
- **固定 63 重放**：[replay-comparison.json](artifacts/after-slice135/replay-comparison.json) SHA **`9f3c2e5b1e238a121c4005f937740f2f83c724c332f4b0ba86378f1b6363b4dd`**。63 请求全部新源；**61 份逐字节同 R198 实际，仅 `p007-s04` 与 `p009-s04` 变**。`p007-s04`：29→29 事件，`n012 dots0→1, duration 1→3/2`，`n020 onset1→3/2`，measure2 新增 1 条上述 warning；重放评分 [score-p007-s04-replay-after-fix.json](artifacts/after-slice135/score-p007-s04-replay-after-fix.json) SHA **`d3a3a8b3ca23dbddde224caba1ee5dd64d7dba1803489f7c970d0a73d7b98ba1`**：**29/29 全 12 字段**、语义 29、音高 29、缺 0 多 0、错配 `{}`。`p009-s04` 同规则改 `n005 dots0→1, duration1→3/2`、`n013 onset1→3/2`（45→45 事件）；其独立 truth 尚未冻结，**不把它计作已验收**。

### 140.4 R199 真实 App 实捕、落盘、UI 边界、独立审计与覆盖

- **R199 隔离身份**：全新空 `simctl create` iPad 模拟器 **D053-FinalEntry-R199**，UDID **`7B1545E3-7B98-4379-9673-D98CA529F5BD`**（[身份](artifacts/after-slice135/simulator-identities-r199.json)）；候选与实装可执行同 SHA **`769fe840…7abec`**；同一原 15 页 PDF 夹具 SHA **`36f29a89…70b1`**；宿主/捕获代理 18958/18956，宿主 identity 新源 **`8277e915…cff01`**。
- **R199 真实 App 实捕**：**63/63 HTTP 200**、全部新 source、**63/63 `line_result` 与重放相同**（JSON 原文逐字节同；外层响应文件因代理包装哈希不同）、**61/63 与 R198 相同，仅 `p007-s04`/`p009-s04` 变**（[actual-capture 汇总](artifacts/after-slice135/actual-capture-r199-summary.json) SHA **`255360c1f033f9c6d99d45666498a8e59f2157573372828fddca6c18fc3a86ea`**）。实际 p007-s04 评分 [score-p007-s04-R199-actual.json](artifacts/after-slice135/score-p007-s04-R199-actual.json) SHA **`910e32af1c58bc8c458ed1769b2b40d1d09caf7a58989ed758a0c769a1687eae`**：**29/29 全 12 字段、语义 29、音高 29、缺 0 多 0、错配 `{}`**。
- **落盘**：[saved-musicxml-r199.json](artifacts/after-slice135/saved-musicxml-r199.json) SHA **`481da052e780a577d05caaf4c86289d07dd24c1b31a9f0d90ebe703c898d3954`**。15 页 + 整本全部可解析；相对 R198 **仅 `page-index 7`（`rqp-…-7.musicxml`）、`page-index 9`（`rqp-…-9.musicxml`）与整本 `mx-book-…` 改变**，其余 13 页逐字节同。整本 **227 小节 / 3300 note / 54 rest / 35 grace / 1002 time-mod / 853985 B / SHA `6fcdcf7c263facbae718571596704528c7c3b93d7486b6e27999d111c8b263bf`**。
- **R199 UI 完整性必须如实记录**：主次全新空模拟器连续运行真实 UI 到 **15/15 READY**；**第1–14页 SAVED**，第15页点击“保存到乐谱”后页面仍显示“尚未保存”，主 XCUITest 以 **exit65 / 1 failed** 结束（`xcodebuild-r199-full.log`、`xcresult-r199-full.xcresult`）。同机同页当前状态执行单独重试 [xcodebuild-r199-retry.log](artifacts/after-slice135/logs/xcodebuild-r199-retry.log)（只改测试 harness，不改产品）：**1.749s 保存第15页、生成并打开整本、杀进程重开后进入读谱**，重试 XCUITest **1 passed / 0 failed / 0 skipped、exit0**；整本打开与重开均 `第 1 / 28 页`。**这不是无重试的完整15页通过**，不冒充；后续仍需全新空模拟器无重试复核，但本轮产品识别仅改 p007/p009 两个系统，63/63 实捕与重放完整绑定。诊断计时 [r199-app-timings.json](artifacts/after-slice135/r199-app-timings.json)：confirm→ready **6.864–14.409s、中位 8.992s**，第1/3/10/13页 >10s；**仅模拟器诊断，不是 G-B、不是 iPad 真机**。
- **独立审计 25/25**：[`audit_d053_slice135_p007s04_r199.py`](audit_d053_slice135_p007s04_r199.py) 不导入 producer/tests/评分器/汇总器，重核中性图、双盲、第三仲裁的 E5/附点/白缝、truth 计数/双声部各小节 2 拍、raw 独立 dot 的置信/唯一 owner/65 暗像素、helper 边界与无 system id、Python/JVM、63 重放、R199 63 实捕、保存 XML 仅两页+整本、主次与重试 UI/隔离身份、覆盖；结果 [audit-d053-slice135-p007s04-r199.json](artifacts/after-slice135/audit-d053-slice135-p007s04-r199.json) SHA **`f91e10fc1851a1ee63b8602acb285dbc407b26189f72bc7d35ef64622218bc3f`**，`all_pass=true`、`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`、`new_independent_defect=0`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice135/validation-summary.json) SHA **`2b15e2c51fb03f1087fb448aaffad7277130c4fba4f2ede45d48d8c13d05d853`**。
- **覆盖**：冻结独立全字段真值升至 **54/63 系统、2990/3300 条 R199 实际事件**；联合完整独立书写音高+节奏/声部 **46 系统、2481 事件**；全字段余 **9 系统、310 事件**（下一捕获顺序 `p008-s01`，prefix033）；联合余 17 系统、819 事件。旧 truth 期望未改。D-053 仍唯一 running、未验收；公开队列仍 50，不开始 #06；G-A 严格 >99%、G-B 同一最终包单页 ≤10.0 秒、真实 iPad 均未达或未测。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理 `p008-s01`（prefix033）——用 R198/R199 实捕原图生成中性 5PNG→两名全新独立盲读→必要时第三独立像素/记谱仲裁→冻结 truth→对当前最终包实际实捕评分；若需修改，仍只按通用根因窄修并跑全套回归/63 重放/最终包真实 15 页无重试复验；不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 141. 第一百三十六段：p008-s01 双盲 32/36、第三仲裁采 B→truth36；内框/四梁/共享下声部三处通用窄修→R200 干净 15/15 整本、实际 36/36、独立审计 35/35（2026-12-25，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§140 下一轮指定按捕获顺序处理 `p008-s01`（prefix033）。**本段完成项**：只用 R199 实捕 `033-p008-s01.crop.png`（2364×332，SHA **`23f8b09b478469ac38090931d603d57b1246623cd50795404f27cc12d832fc98`**）生成中性 5PNG（metadata SHA **`b4e2e5e1b5399a9837b87d9cd829514d83d302ccab2e790f0c0362b118f5f26e`**、whole-original SHA **`7c4b1e0e0c85752ebc0e69c9513b55ee981c67481f246a4d0ae447deb2037e79`**）；完成双盲、第三仲裁、冻结 truth、通用窄修、全套回归、63 重放、R200 真 App 15 页整本实捕/落盘、独立审计。

### 141.1 中性双盲 A32/B36 与第三仲裁

- **两名全新独立读者**（只读中性五 PNG 与 metadata）：A [blind-a-p008-s01.json](artifacts/after-slice136/blind/blind-a-p008-s01.json) SHA **`2eb01f23993e8399f6a1e2f3e42352ed8bfccb041b08f282a4b9cccae49988cf`**；B [blind-b-p008-s01.json](artifacts/after-slice136/blind/blind-b-p008-s01.json) SHA **`d07f0e22231c2a0b982b78b3eb8c88966664375a20f5fc795b75f4da2c08cd79`**。A 报 32 事件、无共享头、把四梁叫 32nd、时值总和不自洽；B 报 36 事件 = 32 音符 + 4 个共享下声部事件、32 个物理符头、1 小节、印刷号 **104**，上声部 32×64th、下声部 4×16th，无休止/附点/连音/连音线/三连音/倚音/变音记号。
- **第三名全新像素/记谱仲裁**：[arbitration-p008-s01.json](artifacts/after-slice136/arbitration-p008-s01.json) SHA **`f8046fa6b6d8731b4e172419090c173556ae5d4c91ff3b6190249ec2dc5e69bf`**，只读五张中性 PNG/metadata 与两份盲读。实测五条谱线；左侧上声部四条实梁、下声部两条实梁；四个低 A3/F4 头都各有一条向上符干进入上四梁和一条向下符干进入下两梁；右侧 16 个下符干进入同一四条梁层（中段模糊融合，x=2140 处四条带分开；119 列 x=2048–2166 稳定为四条）；右侧只有一个语音 1 继续，不补画任何 voice2 休止。**采 B，hybrid=false**，共 36 个事件记录、32 个物理符头。
- **冻结 truth revision 1**：[truth-p008-s01-visible-full.json](truth-p008-s01-visible-full.json) SHA **`2dc886df85baa20f700969d33ec557a98ba2795ed789916224a4da31d0aa081c`**。36 事件 = 36 音符事件、0 休止、32 物理头；1 小节印刷 **104**；voice1 32、voice2 4；全事件类型 `64th×32 + 16th×4`；4 个共享物理头（8 个共享事件）；无 dots/grace/tuplet/tie/slur；voice1 可计时值合计 2 个四分拍、voice2 合计 1 个四分拍，无可见休止、不补；无印刷拍号/调号，未宣称 2/4。

### 141.2 R199 基线 8/36 与三处根因 / 通用窄修

- **R199 实际基线**（[score-p008-s01-R199-actual.json](artifacts/after-slice136/score-p008-s01-R199-actual.json) SHA `be14cf5e…09ef`）：观测 `3` 小节、32 事件、只 voice1、36/36 真值中仅 **8/36** 全 12 字段；实际类型 64th15/32nd11/16th5/quarter1，缺 16、显多余 13（含小节切分错位）。原因有三处，均有真实 raw/像素证据（[诊断](artifacts/after-slice136/diagnosis-p008s01-three-root-causes.json) SHA `c0baa6c2…92e0`）：
  1. 三个 raw `measure` 行 conf .144/.077/.057、框全在两条外小节线 `[44.5,2360.2]` 内侧且相互重叠（无内部小节线），旧代码直接当 3 小节。新增 `_measure_boxes` 守卫：恰两条外线、所有框距两边 >24px 且共享横向交集时，丢弃伪内框，回退到两外线分桶。
  2. 右半 16 个下声部符干四梁在像素中部分融合；逐音 down 助手多读到两梁，把不少音读成 32nd/16th/quarter。新增 `_four_bar_down_beam_group_evidence`：唯一覆盖该音的 raw beam 区域内至少 **30 个 128 灰度列**各有恰好四条 ≥5px 实梁，才把 raw down-stem 16/32/64/eighth/quarter 统一归 64th；上声部四梁对 raw both-stem 第四个头 `h09` 的浅灰连续符干只放宽到灰度 235，不再误改普通 up 声部（p011-s01 真值保持 16th）。
  3. 全小节已是 32 个连续 64th，但四个 `stem_dir=both` 低 A3/F4 的下两梁共享头没有对应 helper（旧门只认单个 onset0、八个整行共享或完整两声部混合拍）。新增 `_project_shared_notehead_half_stream_lower_voice_events`：仅整小节 32 个 concrete voice1 64th、onset 严格 0..31/16、恰四个共享头在索引 0/4/8/12 且各四梁上+两梁下、前半非共享全 up-only、后半全 raw down、全部 raw both 行等于这四个时，补 4 条 voice2 16th（起点 0,1/4,1/2,3/4），不补休止、不改 voice1。无 system_id/音高/坐标特判，未改 raw、权重、params、全局阈值、契约、旧 truth 或分数期望。

### 141.3 回归、63 重放与 R200 真实 15 页整本

- **身份/回归**：`semantic_producer.py` SHA **`77ee4bf66e3069a1189d97ae9e87fabe76e23e54a7842d2d7ac138fd034079c6`**；`test_semantic_producer.py` SHA **`0d89f6233541178dda5cbdc12c91e97612c30ca988dbd115eeadbea85f35f0ae5`**；source **`094af2b9b9388d01b6aa356510f071ffc208ba46baede20427a1ce0215ab4764`**；lock SHA **`bd8b1c8eecb94ad6bc1ef3550e2c939e3ab1c645da439acfa80957582fdbee72`**；release 可执行 **`8caf4fa5a638b26a6dfa9ace4a0630cdae1456c92d40eb68a9540fba4dfa910e`**；权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。Python **162/162 OK**；四套 JVM **1443/1443**（380/104/930/29，0 失败/0 错误/0 跳过）；`installDist` 与 release 构建 exit0。
- **固定 63 重放**（[replay-comparison.json](artifacts/after-slice136/replay-comparison.json) SHA `aee52323…684b`）：63 全部新源；**56 份逐字节同 R199 实际，7 个系统变化**：p008-s01、p008-s02、p008-s03、p008-s04、p009-s01、p009-s02、p009-s03——全是同一 page8/9 内框/四梁/共享头形状，均由三条通用规则修到；其余 56 份不变。p008-s01 重放评分 [score-p008-s01-replay-after-fix.json](artifacts/after-slice136/score-p008-s01-replay-after-fix.json)（SHA `6ad7721c…be0d`）：**36/36 全 12 字段、语义 36、音高 36、缺 0 多 0、字段错配 `{}`**。另 6 个系统尚无独立 truth，**不计验收**。
- **R200 隔离身份**：全新空 `simctl create` iPad 模拟器 **D053-FinalEntry-R200**，UDID **`28334C57-BEF5-460C-8B91-26A6E8F32887`**（[身份](artifacts/after-slice136/simulator-identities-r200.json)）；候选/实装同二进制 **`8caf4fa5…f910e`**；唯一原 15 页 PDF 夹具 SHA **`36f29a89…70b1`**；宿主/捕获代理 18958/18956，宿主 identity source `094af2b9…4764`。
- **真实 UI（干净无重试）**：导入唯一原 15 页→逐页识别→校对确认→保存→打开整本→杀进程重启重开：**15/15 READY、15/15 SAVED、XCUITest 1 passed / 0 failed / 0 skipped、exit0**；整本打开与重启重开均 **`第 1 / 28 页`**（[xcodebuild 日志](artifacts/after-slice136/logs/xcodebuild-r200-full.log)、[xcresult 摘要](artifacts/after-slice136/logs/xcresult-summary-r200.json)）。
- **实际实捕**：63/63 HTTP200、全部 source `094af2b9…`；**63/63 line_result 与重放逐字节相同、56/63 与 R199 相同、仅上述 7 系统改变**（[actual capture 汇总](artifacts/after-slice136/actual-capture-r200-summary.json)）。R200 实际 p008-s01 评分 [score-p008-s01-R200-actual.json](artifacts/after-slice136/score-p008-s01-R200-actual.json) SHA **`a3f20e97cb9ff8c6c245b04d88262c287c7f0c7b984b184fb58f5b484a823cd9`**：**36/36 全 12 字段、语义 36、音高 36、缺 0 多 0、错配 `{}`**。
- **落盘**：15 页 + 整本全部可解析；相对 R199 **仅 page-index8、page-index9 和整本**改变，其余 13 页逐字节同（page8 128→132 note、15→4 小节；page9 141→145 note、13→7 小节）；整本 **855551 字节 / SHA `2ee1be7a…46fff5` / 3308 note / 210 小节 / 54 rest / 35 grace / 1002 time-mod**（[saved](artifacts/after-slice136/saved-musicxml-r200.json)）。
- **诊断计时（非 G-B）**：R200 模拟器 confirm→READY **min 6.160 / median 8.121 / max 13.200 秒**；仅第 1 页 >10 秒；tap→READY min 8.742 / max 15.834 秒（[timings](artifacts/after-slice136/r200-app-timings.json)）。这是 iOS 模拟器诊断值，不是 G-B、不是真机。

### 141.4 独立审计、覆盖与边界

- **独立审计 35/35**：[audit_d053_slice136_p008s01_r200.py](audit_d053_slice136_p008s01_r200.py) SHA **`e9313a33bea51d0faec00fcdabd6db2d45441eab71f5050d9bfeac0173baf39f`**（[报告](artifacts/after-slice136/audit-d053-slice136-p008s01-r200.json)），不导入 producer/tests/scorer/summarizer，重核中性图/双盲/第三仲裁/truth、三处源码门、Python/JVM 回归、63 重放、R200 实际 63 实捕、落盘 XML、UI/隔离身份/覆盖。results `all_pass=true`、`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`、`new_independent_defect=0`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice136/validation-summary.json) SHA **`2cfd02451a5637d7af6d8232838bc96f5e591e62279e7de55830237d1fd8c698`**。
- **覆盖**：冻结独立全字段真值增至 **55/63 系统、3026/3308 条 R200 实际事件**；联合独立书写音高+节奏/声部 **47 系统、2517 事件**；全字段余 **8 系统、282 事件**（下一捕获顺序 `p008-s02`，prefix034）；联合余 16 系统、791 事件。旧 truth 期望未改；公开队列仍 50，不开始 #06；D-053 仍唯一 running、未验收；整本准确率 >99%、G-B 同一最终包单页 ≤10.0 秒、真实 iPad 均未达或未测。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理 `p008-s02`（prefix034）。先用当前 R200 实捕原图→中性5PNG→两名全新独立盲读→必要时第三仲裁→冻结 truth→对 R200 当前包实际实捕评分；若需修改，仍只按通用根因窄修，并跑全套回归/63 重放/全新空模拟器真实 15 页无重试复验；不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 142. 第一百三十七段：p008-s02 双盲40/40一致→truth40；八个共享低音 raw 四分/八分双干有界证据→R201 干净 15/15 整本、实际 40/40、独立审计 37/37（2026-12-25，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§141 下一轮指定按捕获顺序处理 `p008-s02`（prefix034）。**本段完成项**：只用 R200/R201 实捕 `034-p008-s02.crop.png`（2364×327，SHA **`68b5371f5d8d8158f05df12b4f17ac823076beb8fdd4a01c445569b2a5a330d3`**）生成中性 5PNG（metadata SHA **`0325a1af674d6f832357739907d0aff65792c715bd3a69377efbe3196ada6bd4`**、whole-original SHA **`dfa8a5e5f50ed1a5736493e05979121e54e09d518b8b42f91b5fd63c552413b8`**），完成双盲、冻结 truth、根因窄修、全套回归、63 重放、R201 真实 15 页整本实捕/落盘与独立审计；权重、params、raw、全局阈值、契约、旧 truth 未改。

### 142.1 中性双盲各 40、实质零分歧、无需第三仲裁

- **两名全新独立读者**（只读中性五 PNG 与 metadata）：A [blind-a-p008-s02.json](artifacts/after-slice137/blind/blind-a-p008-s02.json) SHA **`bb1c4375e9c2001579cc5273d9a4cc501319be9221a6c3da4b617c4bbd6bdaf1`**；B [blind-b-p008-s02.json](artifacts/after-slice137/blind/blind-b-p008-s02.json) SHA **`d7af08235f7dfd5d5faaf8d051f12114e196a5c2b6e40ce9f86aafc3a81119f7`**。两人独立得 **40 事件 = 40 音符、32 个物理符头、1 个可见小节（印刷号 110）**：voice1 32 个四梁 64 分音符、voice2 8 个双梁 16 分音符；8 个低音物理头（A3×4、D4×4）各有上符干入上四梁、下符干入下两梁，按两个声部各记一个事件，共 8 对共享头（16 事件）。无休止、附点、临时记号、tie、slur、grace、tuplet；无可见拍号/调号。两声部各自从 0 连续到 2 个四分拍。
- **表示法差异，非实质分歧**：A 把时值类别写在 `beam_count=4/2` 与 `duration=1/64 or 1/16 whole` 中，通用的 `type` 字段写为 `note`；B 直接写 `type=64th/16th`，未单列由 step/alter/octave 派生的 pitch 字符串。归一化后 40 事件 **13 个计分字段逐项相等**，最大坐标差 x 1.1px、y 0.32px；[blind-comparison-p008-s02.json](artifacts/after-slice137/blind-comparison-p008-s02.json) SHA **`45df6ca4e563cd3caf6c3e0fa731f06b9e0b5fc09d1e5764e1ad7da35981fa39`** 记录 `substantive_difference_count=0`、`third_arbiter_needed=false`；无仲裁文件，两个原始盲读未改。
- **冻结 truth revision 1**：[truth-p008-s02-visible-full.json](truth-p008-s02-visible-full.json) SHA **`b0445cac99cf8fa81430114d3d9cc88d3d0573fb66956bb8a92fbcf530a2c9ac`**。40 事件（40 音符、0 休止）/32 物理头/32 列；小节 `{"1":40}`；voice1 32 / voice2 8；类型 `64th:32,16th:8`；8 共享头对 = 16 共享事件；`dot_total=0`、`grace_total=0`、`visible_rests=0`；印制号 `110`。voice1 为 32 个 64th，onset `0,1/16,…,31/16`（四分拍单位）、每个 duration `1/16`，音高按每 4 槽一个低音（A3/D4 交替）、其余 24 个为 E6；voice2 为 8 个 16th，onset `0,1/4,…,7/4`、duration `1/4`，A3/D4 交替；每声部每小节可见总时值均为 2 拍。

### 142.2 R200 基线 0/40、根因与通用窄修

- **R200 实际基线**（[score-p008-s02-R200-actual.json](artifacts/after-slice137/score-p008-s02-R200-actual.json) SHA **`f5bab246a9be2de9f505b4aa65302713fb67f832f288fc4d365c6b08a52c9916`**）：同一裁图观测 1 小节 32 事件、全 voice1（64th×24、quarter×4、eighth×4）；**0/40 全 12 字段**、语义 0、书写音高 32、缺 8（全部 voice2 16th）、多 0，字段错配 `{type:16,duration:16,onset:39,voice:8,…}`。voice1 的 8 个共享低音被读成 quarter/eighth，24 个 E6 中部分 onset 被前面错误时值推偏；8 个共有头的下声部 16th 从未生成。
- **raw 探针**（[raw-probe/p008-s02.raw-adaptive.json](artifacts/after-slice137/raw-probe/p008-s02.raw-adaptive.json)，41 行 = 32 音符行 + 3 个低置信 measure 框 + 2 小节线等）：32 个音符行 raw 类型为 `note_64th`×23、`note_16th`×1、`note_quarter`×4、`note_eighth`×4。8 个低音共享头恰为全部 `stem_dir=both`、`voice_slot=1` 的 quarter/eighth行，conf **0.258–0.432**。诊断 [diagnosis-p008s02-eight-shared-heads.json](artifacts/after-slice137/diagnosis-p008s02-eight-shared-heads.json) SHA **`5fdffa84cd735b87e72d6b31dbd94608d9bc366fb6aec6ce59f4d26d3a5fc502`** 逐头记录：八个头都有四层厚≥5px 上梁和两层下梁，但上符干在 raw 右缘左 **2.6–16.3px**、下符干在 raw 左缘左 **0.8–14.7px**；旧边缘窗口只找到 **8 个中的 3 个上行四梁 + 3 个下行两梁**，且旧上符干灰阈值 209 对灰值 230 的连续细干过严。
- **窄修（无 system_id / 音高 / 坐标特判）**：`_beam_layer_note_types` 新增分支，仅当 raw 类型为 `quarter`/`eighth`、`stem_dir=both`、`voice_slot=1`，并在同头实测四层上梁 + 两层下梁（有界左扩展 16px、上干灰阈值 235）时，才把该上行事件改读为 `64th`；`_stacked_bar_up_stem_evidence` / `_stacked_bar_down_stem_evidence` / `_four_bar_up_stem_evidence` 新增默认 0 的 `stem_search_left_extension/right_extension`，仅新分支传 16。既有完整小节共享下声部 helper 放宽 raw 类型识别到 `16th/32nd/64th/eighth/quarter`（仅对应已校正的 32×64th 形状），并对共享头用相同有界左搜索与 235 灰度。最后仍必须满足整小节 32 个具体 voice1 64th、1/16 网格、8 个 raw-backed `both` 共享头且顺序为 `LUUU×8`，才追加 8 条 voice2 16th。未改 raw/阈值/权重/params/契约/旧 truth。新增聚焦单测覆盖上下梁缺一、越界 16px、错 voice、四类 raw 混合与偏移框，并加固既有共享 16th 正反例。

### 142.3 回归、63 重放与 R201 真实 15 页整本

- **身份/回归**：`semantic_producer.py` SHA **`9ce7fa581e76f1bcea3871866b9913bd24dab1b38e5a82570fe0307576e939a0`**；`test_semantic_producer.py` SHA **`a4dea2134410d5542e67b5988db6fa00900789eb103fa6700e59bccc3e8bbc35`**；source **`68cb20ce8f5b88a40caa8b4630b944bd3ac91d0eca29612b5757559c86834dad`**；lock SHA **`e536e1efa915af057c0ec5c89480e4a12115795cc33d3a60ee9d09d30cb58ebc`**；release 可执行 **`f916ebbce24637f7f6e7266325580ae38cb23d9ee43b8398f20ebf0602234a7c`**；锁/`LocalRecognitionHost.kt` 同源，权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。Python **163/163 OK**（[日志](artifacts/after-slice137/logs/python-unittest.log)）；四套 JVM **1443/1443**（核心 380 / MusicXML 104 / App 930 / CLI 29，0 失败/错误/跳过；[JUnit](artifacts/after-slice137/junit-summary.json)、[Gradle](artifacts/after-slice137/logs/gradle-regression.log)）；[installDist](artifacts/after-slice137/logs/installDist.log) 与 [release 构建](artifacts/after-slice137/logs/build_app_release.log) exit0。
- **固定 63 重放**（[replay-comparison.json](artifacts/after-slice137/replay-comparison.json) SHA **`3e9827469dbff8c976e3b7c59a89212a0d5f1bba694d96ff17a4c41256ab0164`**）：63 全部新源；**58 份逐字节同 R200 实际，5 个 page8/9 同形系统改变**：p008-s02（32→40，目标）、p008-s03（32→36，共享四头）、p009-s01（32→40，共享八头）、p008-s04（32→32，仅 7 个 voice1 时值重分类）、p009-s02（32→32，仅 7 个 voice1 时值重分类）。p008-s02 重放评分 [score-p008-s02-replay-after-fix.json](artifacts/after-slice137/score-p008-s02-replay-after-fix.json) SHA **`ae3bb39abcc9e16ec88ceefa99758ffff88fd6f66e878ecc323f1b07a2ece7c8`**：**40/40 全 12 字段、语义 40、音高 40、缺 0 多 0、字段错配 `{}`**。p008-s03/p009-s01 改变后成为内部一致的 32×64th + 4/8×16th；p008-s04/p009-s02 仍各自残存 30×64th + 非 64th 项、总时值不闭合，均尚无独立 truth，**一律不计验收**，也不把它们声称为修好。
- **R201 隔离身份**：全新 `simctl create` 空 iPad Pro 13-inch (M5) 模拟器 **D053-FinalEntry-R201**，UDID **`6E366AF3-4176-44A3-96FD-520DF614C031`**（[身份](artifacts/after-slice137/simulator-identities-r201.json)）；候选与实装 release 同 SHA **`f916ebbc…234a7c`**；唯一原 15 页 PDF 夹具 SHA **`36f29a89…70b1`**；宿主/捕获代理 18958/18956，R201 host identity 新源 **`68cb20ce…834dad`**。
- **真实 UI（干净无重试）**：导入唯一原 15 页→逐页识别→校对确认（p9/p10 各 1 处问题在真实界面确认保留）→保存→打开整本→杀进程重启重开：**15/15 READY、15/15 SAVED、XCUITest 1 passed / 0 failed / 0 skipped、exit0**；整本打开与重启重开均 **`第 1 / 28 页`**（[xcodebuild 日志](artifacts/after-slice137/logs/xcodebuild-r201-full.log)、[xcresult 摘要](artifacts/after-slice137/logs/xcresult-summary-r201.json)）。
- **实际实捕**：63/63 HTTP200、全部 source `68cb20ce…`；**63/63 `line_result` 与重放逐字节同、58/63 与 R200 相同、仅上述 5 系统改变**（[actual-capture-r201-summary.json](artifacts/after-slice137/actual-capture-r201-summary.json) SHA **`91952c10e331124c…fcce1d`**）。R201 实际 p008-s02 评分 [score-p008-s02-R201-actual.json](artifacts/after-slice137/score-p008-s02-R201-actual.json) SHA **`a8fa3ff4763c92a3…9a46dd`**：**40/40 全 12 字段、语义 40、音高 40、缺 0 多 0、字段错配 `{}`**。
- **落盘**：15 页 + 整本全部可解析；相对 R200 **仅 page-index8、page-index9 与整本改变**，其余 13 页逐字节同；page8 note 132→144、page9 note 145→153；整本 **861278 B / SHA `900a2d02f44a65e88767e6d1818fc0f0579acb137bf9876a99d71e71b75dd8ee` / 210 小节 / 3328 note / 54 rest / 35 grace / 1002 time-mod**（[saved-musicxml-r201.json](artifacts/after-slice137/saved-musicxml-r201.json) SHA **`4ae5babea0d6d57e…b67868`**）。
- **诊断计时（非 G-B）**：R201 模拟器 confirm→READY **min 5.974 / median 8.113 / max 10.155 秒**；仅第 1 页 >10 秒（tap→READY min 8.561 / max 12.836 秒；[timings](artifacts/after-slice137/r201-app-timings.json)）。这是 iOS 模拟器诊断值，不是 G-B、不是真机。

### 142.4 独立审计、覆盖与边界

- **独立审计 37/37**：[audit_d053_slice137_p008s02_r201.py](audit_d053_slice137_p008s02_r201.py)，报告 [audit-d053-slice137-p008s02-r201.json](artifacts/after-slice137/audit-d053-slice137-p008s02-r201.json) SHA **`cd6a657a8ec6c1506b761522dc23bba456a98f8dd9ca006db3b11639e02a22a8`**。不导入 producer/tests/scorer/summarizer，重核中性像素/hash、双盲归一化比较、truth 计数/时钟/共享配对、源码门与无特判、Python/JVM/构建、63 重放、R201 实际 63 实捕、落盘 XML、UI/模拟器身份与覆盖；`all_pass=true`、`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`、`new_independent_defect=0`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice137/validation-summary.json) SHA **`d97daf66b2db0ddd81fb5ad6e94f04be27def658555e78a00e053f1ad2a0d4b3`**。
- **覆盖**：冻结独立全字段真值升至 **56/63 系统、3066 个真值事件 / 3328 条 R201 实际事件**；联合独立书写音高+节奏/声部 **48 系统、2557 事件**；全字段余 **7 系统、262 事件**（下一捕获顺序 `p008-s03`，prefix035）；联合余 **15 系统、771 事件**。旧 truth 未改；公开队列仍 50，不开始 #06；D-053 仍唯一 running、未验收；整本准确率 >99%（G-A）、同一最终包单页 ≤10.0 秒（G-B）、真实 iPad 均未达或未测。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理 `p008-s03`（prefix035）。先用当前 R201 实捕原图生成中性 5PNG→两名全新独立盲读→必要时第三仲裁→冻结 truth→对 R201 当前包实际实捕评分；若需修改，仍只按通用根因窄修，并跑全套回归/63 重放/全新空模拟器真实 15 页无重试复验；不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 143. 第一百三十八段：p008-s03 双盲36、记谱语义复核采B→truth36；R201实际36/36，无产品改动、无新模拟器；独立审计24/24（2026-12-25，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§142 下一轮指定按捕获顺序处理 `p008-s03`（prefix035）。**本段完成项**：只用 R201 实捕 `035-p008-s03.crop.png`（2364×352，SHA **`787ebf8db0992e59e568667369c3962bb16816f5dd86840b287fe7863c64de10`**）生成中性5PNG（metadata SHA **`4525ef58db6a896dfb4ff5a0ed8d0921e5b83851ef845368956008e3b8092e51`**、whole-original SHA **`e11dd093f2d5e79bca072ef3882c1fc47c90c62e6ab6e2db863d9c2211566b98`**），完成双盲、两阶段声部复核、冻结truth、对R201当前最终包实际评分和独立审计；产品代码、测试、权重、params、lock、release二进制未改。

### 143.1 中性双盲36、声部实质分歧与两阶段复核

- **两名全新独立读者**（只读中性五PNG与metadata）：A [blind-a-p008-s03.json](artifacts/after-slice138/blind/blind-a-p008-s03.json) SHA **`1ff4fe209c663cab3d9c0129bd8fbc2b263a75f2bde361b2378f812b761ef316`**；B [blind-b-p008-s03.json](artifacts/after-slice138/blind/blind-b-p008-s03.json) SHA **`0b11f49f17dc3dfa1f59e7e48caea31b9284f56d9384ad72cd23e27fd01db0d7`**。两人独立得 **36事件=36音符、32物理头、1个可见小节（印刷号111）**；时值全一致：**64th×32（4梁）+16th×4（2梁）**；4个前半共享低音头（A3/D4，共8事件）；无休止、附点、临时记号、tie、slur、grace、tuplet；无可见拍号/调号。音高序列一致（A3×4、D4×4、C6×6、D6×6、E6×9、F6×3）。
- **唯一实质分歧是后半BG3的16个下行符干四梁64th归哪声部**：A按符干/梁侧判 upper16/lower20（BG3归lower）；B按连续四梁64th主音型判 upper32/lower4（BG3归upper）。非声部字段36事件一致；最大坐标差 x 4.8px、y 0.8px（坐标不计入12计分字段）；[blind-comparison-p008-s03.json](artifacts/after-slice138/blind-comparison-p008-s03.json) SHA **`aa1cac3003659cbaf89736b7ca52ba9760069837a7e4eab35e7f0a9faee4e927`** 记录 `voice_difference_count=16`、非声部实质差0。
- **第一轮像素仲裁**：[arbitration-p008-s03.json](artifacts/after-slice138/arbitration-p008-s03.json) SHA **`8d7fab810282cdd2a641fe43dfc32b67d8dd4f35c6d4447788503d2c071b0e4a`**，按“BG3全下行符干、无上符干/无与BG1连接梁”选A（upper16/lower20）；该机械“符干向下=voice2”规则经复核未采用。
- **最终记谱语义复核**：[arbitration2-p008-s03.json](artifacts/after-slice138/arbitration2-p008-s03.json) SHA **`e368a6c54d059e2aa4c601ce425d845b5fe0c89990831d4bdf2e19f56bab9ce5`**，只读中性图、盲读和原仲裁，指出符干方向是局部排版属性，不是声部身份；前半因同时有低声部，上声部用上符干避让；低声部BG2在1/4拍完整结束后，仍活跃的上声部高音群按通常记谱改为下符干、下方四梁，BG1+BG3是同一连续四梁64分音符线（32×1/64=1/2全音符），BG2是独立低声部4个16分（1/4全音符）。s01/s02/s03为同一构造，s01/s02此前独立读谱亦按upper延续处理。**最终choice=B（非hybrid）**：voice1 32×64th，voice2 4×16th；4个共享低音头同时有voice1 64th和voice2 16th，两个盲读原文及第一轮仲裁均未改。
- **冻结truth revision 1**：[truth-p008-s03-visible-full.json](truth-p008-s03-visible-full.json) SHA **`d3a898e1b0360232504f9bf7e3bfad38b5d45fedc1cfdfcaa80bfb640a140e72`**。36事件（36音符、0休止）/32物理头/32列；小节 `{"1":36}`；印刷号 **111**；voice1 32 / voice2 4；类型 `64th:32,16th:4`；4共享头对=8共享事件；无dots/grace/rest；voice1为全32槽连续64th，voice2为0,1/4,1/2,3/4四拍16th，分别覆盖2拍/1拍；无印刷拍号/调号、不补休止。

### 143.2 R201当前包基线及实际分数（无需修产品）

- **R201实际基线就是最终truth36/36**：[score-p008-s03-R201-actual.json](artifacts/after-slice138/score-p008-s03-R201-actual.json) SHA **`9d8f012cedb3e9a9ebd39a7516fc2a1cb714576ecfcf24483b9d3147d4eb3026`**。观测36事件，voice1 32×64th+voice2 4×16th，1小节36，**36/36全12字段、语义36、音高36、缺0、多0、字段错配 `{}`**；`line_result_sha256=1bb657382305f129ccf3bb1120fea258c53cfcaecd354fc569d667c04e3d730e`，source=`68cb20ce8f5b88a40caa8b4630b944bd3ac91d0eca29612b5757559c86834dad`。
- **未改产品**：`semantic_producer.py` SHA **`9ce7fa581e76f1bcea3871866b9913bd24dab1b38e5a82570fe0307576e939a0`**，`test_semantic_producer.py` SHA **`a4dea2134410d5542e67b5988db6fa00900789eb103fa6700e59bccc3e8bbc35`**，lock **`e536e1efa915af057c0ec5c89480e4a12115795cc33d3a60ee9d09d30cb58ebc`**，release **`f916ebbce24637f7f6e7266325580ae38cb23d9ee43b8398f20ebf0602234a7c`**，权重 `0d62838e…22cd`、params `20a813f4…9b55` 全同R201。因此本段不做代码修复，不新建/不修改测试、不重跑回归/构建/63重放，也不新建R202模拟器；沿用R201同包干净15/15 READY/SAVED、63/63实捕=重放、15页+整本XML与模拟器身份证据，并在独立审计中重新核验。

### 143.3 独立审计、覆盖与边界

- **独立审计24/24**：[audit_d053_slice138_p008s03_r201.py](audit_d053_slice138_p008s03_r201.py)，报告 [audit-d053-slice138-p008s03-r201.json](artifacts/after-slice138/audit-d053-slice138-p008s03-r201.json) SHA **`ad576fe7580289b72a2cb326971433e7ff5218baf921a5cb0238ff136f68240f`**。不导入producer/tests/scorer/summarizer；重核中性像素/hash、双盲非声部一致及16个声部分歧、仲裁两阶段文件与最终B、truth计数/时钟/共享配对、实际36/36、产品哈希不变、63实际响应全源同重放、R201干净UI/落盘证据、覆盖。`all_pass=true`、`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`、`production_changed=false`、`new_independent_defect=0`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice138/validation-summary.json) SHA **`3a603a8b05b8138c99faa6965bc75c64339a2111e3a923adbf64029ba1c6a543`**。
- **覆盖**：冻结独立全字段真值升至 **57/63系统、3102/3328条R201实际事件**；联合独立书写音高+节奏/声部 **49系统、2593事件**；全字段余 **6系统、226事件**（下一捕获顺序`p008-s04`，prefix036）；联合余 **14系统、735事件**。旧truth未改、公开队列仍50，不开始#06；D-053仍唯一running、未验收；整本准确率>99%（G-A）、同一最终包单页≤10.0秒（G-B）、真实iPad均未达或未测。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理 `p008-s04`（prefix036）。先用当前 R201 实捕原图生成中性5PNG→两名全新独立盲读→必要时记谱语义复核→冻结 truth→对 R201 当前包实际实捕评分；若需修改，仍只按通用根因窄修，并跑全套回归/63重放/全新空模拟器真实15页无重试复验；不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 144. 第一百三十九段：p008-s04 双盲40/40一致→truth40；两个高位 D6 的 raw 时值通用窄修→R202 全新空模拟器真实 15 页整本15/15 READY/SAVED，实际40/40全12字段、独立审计37/37（2026-12-25，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§143 下一轮指定按捕获顺序处理 `p008-s04`（prefix036）。**本段完成项**：只用 R201 实捕 `036-p008-s04.crop.png`（2364×325，SHA **`fc2f7c1311d2ab20f2b0cc1501c0a6639dcd4f146bd92c1cd977396e22fe978b`**）生成中性 5PNG（metadata SHA **`06b0a9b766fa762dfe7323ca9a4209b088bec0460294d68d33410856a80c21f8`**、whole-original SHA **`db54c90712a55064ce5326ce88fce67f0c507711a6a20dc6e592c16d13484ec8`**），完成双盲、冻结 truth、根因定位与通用窄修、全套回归、63 重放、R202 全新空模拟器真实 15 页整本、实捕评分、落盘 XML 与独立审计；权重、params、raw、全局阈值、契约、旧 truth 未改。

### 144.1 中性双盲各 40 事件、零实质分歧→truth 40

- **两名全新独立读者**（只读中性五 PNG 与 metadata）：A [blind-a-p008-s04.json](artifacts/after-slice139/blind/blind-a-p008-s04.json) SHA **`805729259247114f02a374b5242a4fa6ba044e205921e0bcbd674b0db0084d14`**；B [blind-b-p008-s04.json](artifacts/after-slice139/blind/blind-b-p008-s04.json) SHA **`26ba5052eccd6367acc59dd25b729e94853d1de47786abd33b1361b205d56b26`**。两人独立得 **40 事件 = 40 音符、32 个物理符头、1 个可见小节（印刷号 112）**：voice1 32 个四梁 64th（C6×3、D6×21、低位 A3/D4×8），voice2 8 个双梁 16th（A3/D4 交替，onset 0,1/4,…,7/4 四分拍）；8 个低音物理头（A3×4、D4×4）各有上四梁、下两梁共用，按两声部各记一次 = 8 共享头对/16 事件。无休止、附点、临时记号、tie、slur、grace、tuplet；无印刷拍号/调号。
- **13 个计分字段逐项相等**：归一化 reader 特有 ID 后 40 事件全部一致；最大坐标差 x 2.0px、y 0.5px；[blind-comparison-p008-s04.json](artifacts/after-slice139/blind-comparison-p008-s04.json) SHA **`14a0b107f86cd0f07f820522c40ea06ff5d1d0977b7028ad4fb333f3dd470da6`** 记录 `substantive_difference_count=0`、`third_arbiter_needed=false`；无仲裁文件，两盲读未改。
- **冻结 truth revision 1**：[truth-p008-s04-visible-full.json](truth-p008-s04-visible-full.json) SHA **`24f93e05553420ff54a1e6beba3ce2b432db0d356a20e24e66122313b29f6011`**：40 事件（40 音符/0 休止）/32 物理头/32 列；小节 `{"1":40}`；voice1 32 / voice2 8；`64th:32,16th:8`；8 共享头对=16 共享事件；dot/grace/rest 全为 0；voice1 与 voice2 各覆盖 2 个四分拍（不补图上没有的休止）。

### 144.2 R201 基线 23/40、两个高位 D6 的 raw 时值根因与通用窄修

- **R201 实际基线**（[score-p008-s04-R201-actual.json](artifacts/after-slice139/score-p008-s04-R201-actual.json) SHA **`d9718e50094376ceff62cee5a91ff4c44814e95429523f85eababd3903f14e09`**）：同一裁图实际观测 32 事件全 voice1（64th×30、quarter×1、32nd×1），**全 12 字段仅 23/40**、语义 23、书写音高 32；缺 8（全部 voice2 16th，及共享头第二声部）、多 0；字段错配 `{type:10,duration:10,onset:16,measure_ordinal:8,kind:8,dots:8,voice:8,grace:8,tuplet:8,step:8,alter:8,octave:8}`（缺行按字段计入）。truth 40 行中 39 行未达全字段精确。
- **raw 探针**（[diagnosis-p008s04-two-high-heads.json](artifacts/after-slice139/diagnosis-p008s04-two-high-heads.json) SHA **`b3e73d516867de71e2665bff6d7524c0d0dd3ea6abf4615b9c9957b8d2bb81f8`**）：42 行 = 32 音符行（`note_64th`×21、`note_quarter`×7、`note_16th`×3、`note_eighth`×1）+ 4 个误导小节框 + 2 小节线 + clef/bracket/hairpin。8 个低音共享头均为 `stem_dir=both`（已有四上梁+两下梁，既有共享下声部 16th helper 可处理）；其余 24 个高位为 up。两个高位 D6 音符是基线错因：① x=1725.2 的 raw `note_quarter`（n024，conf .372）因没有“上符干 raw quarter/eighth 四层实梁”分支而保留为 quarter；② x=2126.9 的 raw `note_64th`（n030，conf .346）因默认灰≤209 的上符干搜索漏掉淡符干，三梁 fallback 只看到四层梁的下三层而误降为 32nd。
- **窄通用修（无 system_id / 音高 / 坐标特判）**：`_beam_layer_note_types` 仅当 raw 类型为 quarter/eighth、`stem_dir=up` 且 `voice_slot=1`，归一化像素证出四层实心向上符梁（最小梁高 5px）时，才把该上行事件改读为 `64th/1/16`；同时，对 raw `note_64th` 若灰≤235 的上符干连续探针证出四层梁，则不再按三梁降级为 32nd。两个高位 D6 改正后，整小节恰为 32 个 voice1 64th 落在连续 1/16 四分拍网格上；既有完整小节共享下声部 helper 于是追加 8 个 voice2 16th（A3/D4 交替，onset 0,1/4,…,7/4，每音 1/4 四分拍）。raw、权重、params、全局阈值、契约与旧 truth 未改。新增/加固聚焦单测覆盖四梁正反例、灰阈值、voice_slot、raw 类型等不成立时保持原判。

### 144.3 回归、63 重放与 R202 真实 15 页整本

- **身份/回归**：`semantic_producer.py` SHA **`ed924dc1baea15cccfb7a4f3d8a890a0f344c5e63914e9fecd5af0f680d94f51`**；`test_semantic_producer.py` SHA **`36bd43a6c68180ee87c326fad80a1aa0b8100bdf4e4b1610226d5f844d47339f`**；source **`5d794c3969e52dacaa6e8c1be54176b5f7d1a42946181202f6ac7cc59eb1c50d`**；lock SHA **`d3cf3de2f425baef1c8a49f121e936fc80840b40aef4ee6e7f42d192e4115548`**；release 可执行 **`bba73447f299dd6c3a4db1f81b2142c66634051dc3c2c70be3f993827ae93573`**；锁/`LocalRecognitionHost.kt` 同源，权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。Python **164/164 OK**；四套 JVM **1443/1443**（核心 380 / MusicXML 104 / App 930 / CLI 29，0 失败/错误/跳过；[junit-summary.json](artifacts/after-slice139/junit-summary.json)）；[installDist](artifacts/after-slice139/logs/installDist.log) 与 [release 构建](artifacts/after-slice139/logs/build_app_release.log) exit0。
- **固定 63 重放**（[replay-comparison.json](artifacts/after-slice139/replay-comparison.json) SHA **`29bb31fe476be9039f2b6ffb542f801345685ba4de45fcba36c5950b844d7678`**）：63 全部新源；**61 份逐字节同 R201 实际，2 份同形系统改变**：p008-s04（32→40，目标）、p009-s02（32→40：两个 raw quarter 经同一四梁证据改 64th，onset 链随之修正，并追加 8 个共享下声部 16th）。p008-s04 重放评分 [score-p008-s04-replay-after-fix.json](artifacts/after-slice139/score-p008-s04-replay-after-fix.json) SHA **`8d8b055802c22d35793f649b4f36dfebf875cc000853b02e6b2a650c3e9c6c22`**：**40/40 全 12 字段、语义 40、音高 40、缺 0 多 0、字段错配 `{}`**。p009-s02 无独立 truth 冻结，**不计验收**。
- **R202 隔离身份与前置插曲**：全新 `simctl create` 空 iPad Pro 13-inch (M5) 模拟器 **D053-FinalEntry-R202-retry1**，UDID **`4EDBAA62-0796-4DF4-A075-28477A448C32`**（[simulator-identities-r202.json](artifacts/after-slice139/simulator-identities-r202.json) SHA **`7f4e94864a53fd0f49bddbce72b72c311d17ad015748a7b011279a59228b459c`**）；候选与实装 release 同 SHA **`bba73447…93573`**；唯一原 15 页 PDF 夹具 SHA **`36f29a89…70b1`**；宿主/捕获代理端口 18958/18956，host identity 新源 `5d794c39…c50d`（[host-identity-r202.json](artifacts/after-slice139/logs/host-identity-r202.json) SHA **`dbb5babd8dd52d7e13aac156fa0d9ed0cb2f9ccfa1bbbd7f5629da91c338b2b3`**）。第一次 R202 尝试在 p008-s01 因捕获代理误用继承 http_proxy 出现 HTTP 502（基础设施问题，非识别失败，现场保存在 `attempt1-infra-502/`）；改为 `ProxyHandler({})` 直连回环上游并换全新空模拟器后，本段跑通的是干净无重试的 R202-retry1。
- **真实 UI（干净无重试）**：导入唯一原 15 页→逐页识别→校对确认→保存→打开整本→杀进程重启重开：**15/15 READY、15/15 SAVED、XCUITest 1 passed / 0 failed / 0 skipped、exit0**；整本打开与重启重开均 **`第 1 / 28 页`**。本轮各页待确认问题数全 0（R201 时 p9/p10 各 1 处——即本轮通用修移除的两条继承拍号冲突 warning 所在页）。（[xcodebuild 日志](artifacts/after-slice139/logs/xcodebuild-r202-full.log)、[xcresult 摘要](artifacts/after-slice139/logs/xcresult-summary-r202.json) SHA **`3fa5d4f9ae1f3d3e91e759868447a326cf861483341001a008b0fe4f2fdd01ce`**）。
- **实际实捕**：63/63 HTTP200、全部 source `5d794c39…`；**63/63 `line_result` 与重放逐字节同、61/63 与 R201 相同、仅上述 2 系统改变**（[actual-capture-r202-summary.json](artifacts/after-slice139/actual-capture-r202-summary.json) SHA **`adce14c2bf44e58d54d28b215deaeb49afac23581c5c51f0a06efed49a895841`**）。R202 实际 p008-s04 评分 [score-p008-s04-R202-actual.json](artifacts/after-slice139/score-p008-s04-R202-actual.json) SHA **`7a5866337bba22c263314e67fa625dd20b20e8aab33c324068caf19abaed8cd3`**：**40/40 全 12 字段、语义 40、音高 40、缺 0 多 0、字段错配 `{}`**。
- **落盘**：15 页 + 整本全部可解析；相对 R201 **仅 page-index8、page-index9 与整本改变**，其余 13 页逐字节同；page8 note 144→152、page9 153→161；整本 **865950 B / SHA `e563e769d5f026e049aa8e42112f92ed569238a5a8c127b8f0dc6831f7ecb93a` / 210 小节 / 3344 note / 54 rest / 35 grace / 1002 time-mod**（[saved-musicxml-r202.json](artifacts/after-slice139/saved-musicxml-r202.json) SHA **`800a8be0fd3ac72456b3a815e3667d99f661d695d52fe9ad46dd497432b9eb71`**；较 R201 增 4,672 B）。
- **诊断计时（非 G-B）**：R202 模拟器 confirm→READY **min 6.250 / median 7.219 / max 10.185 秒**；仅第 15 页 >10 秒（tap→READY min 8.790 / max 12.701 / median 9.732 秒；[r202-app-timings.json](artifacts/after-slice139/r202-app-timings.json) SHA **`cc6c6b32719e43a8fc57766d9c905132763fd3264f04856fb9ed43efdc7b7894`**）。这是 iOS 模拟器诊断值，不是 G-B、不是真机。

### 144.4 独立审计、覆盖与边界

- **独立审计 37/37**：[audit_d053_slice139_p008s04_r202.py](audit_d053_slice139_p008s04_r202.py)，报告 [audit-d053-slice139-p008s04-r202.json](artifacts/after-slice139/audit-d053-slice139-p008s04-r202.json) SHA **`fb809b3e38e24648399576d706f34fdc89d3e0f1ee7ddc0506b1b2906b0b8411`**。不导入 producer/tests/scorer/summarizer，重核中性像素/hash、双盲归一化比较、truth 计数/时钟/共享配对、源码门与无特判、Python/JVM/构建、63 重放、R202 实际 63 实捕、落盘 XML、UI/模拟器身份与覆盖；`all_pass=true`、`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`、`new_independent_defect=0`。独立事件元组比较将 truth 的 `tuplet:false` 与 LineResult 的 `tuplet:null` 归为同一“非连音成员”含义；未改 truth、未改任何事件字段。
- **验证汇总**：[validation-summary.json](artifacts/after-slice139/validation-summary.json) SHA **`eb37476a410e09aced029a0eb95e70c4a9f2cfa946d7a5649fb515cc596f1b4c`**。
- **覆盖**：冻结独立全字段真值升至 **58/63 系统、3142 个真值事件 / 3344 条 R202 实际事件**；联合独立书写音高+节奏/声部 **50 系统、2633 事件**；全字段余 **5 系统、202 事件**（下一捕获顺序 `p009-s01`，prefix037）；联合余 **13 系统、711 事件**。旧 truth 未改；公开队列仍 50，不开始 #06；D-053 仍唯一 running、未验收；整本准确率 >99%（G-A）、同一最终包单页 ≤10.0 秒（G-B）、真实 iPad 均未达或未测。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理 `p009-s01`（prefix037）。先用当前 R202 实捕原图生成中性 5PNG→两名全新独立盲读→必要时记谱语义复核/第三仲裁→冻结 truth→对 R202 当前包实际实捕评分；若需修改，仍只按通用根因窄修，并跑全套回归/63 重放/全新空模拟器真实 15 页无重试复验；不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 145. 第一百四十段：p009-s01 双盲 A32/B40 实质分歧→独立像素仲裁采B→truth40；R202实际40/40，无产品改动；独立审计28/28（2026-12-25，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§144 下一轮指定按捕获顺序处理 `p009-s01`（prefix037）。**本段完成项**：只用 R202 实捕 `037-p009-s01.crop.png`（2364×327，SHA **`e4978d2e600f91daa557fd34a160d7e38e4a6219b2bd50f94b6ede314e9e9423`**）生成中性 5PNG（metadata SHA **`c3dccfc973094d15abe20237f98e05db855542540a7a0f78c9ad92497275a61f`**、whole-original SHA **`f1d51fd8572daecb960dd4764e9df41a5f052d98fd91bfa0e2b947cc1fe236a9`**），完成双盲、独立像素仲裁、冻结 truth、对 R202 当前最终包实际评分和独立审计；产品代码、测试、权重、params、lock、release 二进制未改。

### 145.1 中性双盲 A32/B40、共享符头与 onset 分歧及独立像素仲裁

- **两名全新独立读者**（只读中性五 PNG 与 metadata）：A [blind-a-p009-s01.json](artifacts/after-slice140/blind/blind-a-p009-s01.json) SHA **`ef4dccfd703e20615754dbfe488b8f62eaa5dba37b41b8321e79bb9124933a1c`**；B [blind-b-p009-s01.json](artifacts/after-slice140/blind/blind-b-p009-s01.json) SHA **`8e21da58b1ccd9c28443ea5f9cf823ec4fd42c00409784ab8b5da71d59d7e6c9`**。两人都读出 **1 个可见小节（印刷号 113）、32 个物理符头、无休止/附点/临时记号/tie/slur/grace/tuplet、无可见拍号/调号**；32 个物理头的音高都是 **A3×4、D4×4、E6×3、C6×21**，坐标最大差 x 1.0px、y 0.6px。
- **核心分歧**：A 记 **32 事件**（upper 24×64th + lower 8×16th），认为 8 个低音 A3/D4 头只属 lower，并采用“从左到右单一时间轴”串行累计 onset（上声部总时值 3/8、下声部 1/2）；B 记 **40 事件**（voice1 32×64th + voice2 8×16th），认为 8 个低音头（h001、h005、h009、h013、h017、h021、h025、h029）各同时有上四梁的 voice1 64th 与下两梁的 voice2 16th，是 **8 个共享头对 = 16 个共享事件**，两个声部各自独立计时（voice1 onset 0,1/64,…,31/64；voice2 onset 0,1/16,…,7/16 全音符）。[blind-comparison-p009-s01.json](artifacts/after-slice140/blind-comparison-p009-s01.json) SHA **`f6fde5534b362a3fde67b925fc0bef40f359dccc771b0969ebc9656d2fa6f60e`** 记录 `substantive_difference_count=16`（A 漏 8 个共享头的 voice1 事件 + onset 时钟差异）。
- **全新独立像素仲裁**：[arbitration-p009-s01.json](artifacts/after-slice140/arbitration-p009-s01.json) SHA **`9d1870eac0400f6b06e4a1cb2e1a8b694bb3740cb570a552e71832ce9e8422bd`**。只读中性 5PNG/metadata 与两份盲读，实测 8 个低音头每个都有两条符干：右缘上符干连续接入上方四层符梁组，左缘下符干连续接入下方两层符梁组（例如 h001 上符干 x=192–194,y=26–237、下符干 x=172–174,y=228–300）；32 个物理头都有上符干，仅这 8 个有下符干；其余 24 个只有单上符干，无第 9 个共享头。上方是两组连续 4 梁（各 16 个上声部头），下方是两组连续 2 梁（各 4 个下声部头），全图无连音数字/括号/比例。**采 B，hybrid=false**；未改两份盲读原文。
- **冻结 truth revision 1**：[truth-p009-s01-visible-full.json](truth-p009-s01-visible-full.json) SHA **`1f7abfadd7a725c4668a248d8dd6d7acf41e4f992ffa898f51caedf164e33724`**。40 事件（40 音符、0 休止）/32 物理头/32 列；小节 `{"1":40}`；印刷号 **113**；voice1 32 / voice2 8；类型 `64th:32,16th:8`；8 共享头对 = 16 共享事件；无 dots/grace/rest/tuplet；voice1 为连续 32 槽 64th（全音符 onset 0..31/64，四分拍 onset 0,1/16,…,31/16，每音 1/16 四分拍；音高 A3,E6,E6,E6 然后 A3/D4 交替低音与 C6×3 组），voice2 为 8 个 16th（onset 0,1/4,…,7/4，A3/D4 交替）；两个声部各覆盖 2 个四分拍；无印刷拍号/调号、不补休止。

### 145.2 R202 当前包基线即最终 truth40/40（无需修产品）

- **R202 实际评分**：[score-p009-s01-R202-actual.json](artifacts/after-slice140/score-p009-s01-R202-actual.json) SHA **`51ad72ecb59ca01db06bd5d09d722b5d097521c51931b82df884d5cc4797060b`**。观测 40 事件，voice1 32×64th + voice2 8×16th，1 小节 40，**40/40 全 12 字段、语义 40、音高 40、缺 0、多 0、字段错配 `{}`**。R202 基线已等于最终 truth，故本段不做代码修复，不新建/不修改测试，不重跑回归/构建/63 重放，也不新建 R203 模拟器。
- **未改产品**：`semantic_producer.py` SHA **`ed924dc1baea15cccfb7a4f3d8a890a0f344c5e63914e9fecd5af0f680d94f51`**，`test_semantic_producer.py` SHA **`36bd43a6c68180ee87c326fad80a1aa0b8100bdf4e4b1610226d5f844d47339f`**，source **`5d794c3969e52dacaa6e8c1be54176b5f7d1a42946181202f6ac7cc59eb1c50d`**，lock **`d3cf3de2f425baef1c8a49f121e936fc80840b40aef4ee6e7f42d192e4115548`**，release **`bba73447f299dd6c3a4db1f81b2142c66634051dc3c2c70be3f993827ae93573`**，权重 `0d62838e…22cd`、params `20a813f4…9b55` 全同 R202。沿用 R202 同包干净 15/15 READY/SAVED、63/63 实捕=重放、15 页+整本 XML 与模拟器身份证据，并在独立审计中重新核验。

### 145.3 独立审计、覆盖与边界

- **独立审计 28/28**：[audit_d053_slice140_p009s01_r202.py](audit_d053_slice140_p009s01_r202.py)，报告 [audit-d053-slice140-p009s01-r202.json](artifacts/after-slice140/audit-d053-slice140-p009s01-r202.json) SHA **`e772d61716ed6b2fb62e7651e422d40e27b46876dfc1851f280a41d6c4baba6f`**。不导入 producer/tests/scorer/summarizer；重核中性像素/hash、双盲分歧与独立像素仲裁、final B truth、实际 40/40、R202 实际 63 实捕、产品哈希不变、R202 干净 UI/落盘证据、覆盖。`all_pass=true`、`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`、`production_changed=false`、`new_independent_defect=0`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice140/validation-summary.json) SHA **`5c1e39dc168b8b4b79d5e730a4d536ee3e798bce2c4fcdc098eec8df3431b244`**。
- **覆盖**：冻结独立全字段真值升至 **59/63 系统、3182 个真值事件 / 3344 条 R202 实际事件**；联合独立书写音高+节奏/声部 **51 系统、2673 事件**；全字段余 **4 系统、162 事件**（下一捕获顺序 `p009-s02`，prefix038）；联合余 **12 系统、671 事件**。旧 truth 未改；公开队列仍 50，不开始 #06；D-053 仍唯一 running、未验收；整本准确率 >99%（G-A）、同一最终包单页 ≤10.0 秒（G-B）、真实 iPad 均未达或未测。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理 `p009-s02`（prefix038）。先用当前 R202 实捕原图生成中性 5PNG→两名全新独立盲读→必要时记谱语义复核/第三像素仲裁→冻结 truth→对 R202 当前包实际实捕评分；若需修改，仍只按通用根因窄修，并跑全套回归/63 重放/全新空模拟器真实 15 页无重试复验；不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 146. 第一百四十一段：p009-s02 双盲40/40一致→truth40（仅非计分 stem 词表差16处）；R202实际40/40，无产品改动；独立审计24/24（2026-12-25，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§145 下一轮指定按捕获顺序处理 `p009-s02`（prefix038）。**本段完成项**：只用 R202 实捕 `038-p009-s02.crop.png`（2364×327，SHA **`8efc05e0ecbf73cc899d321921bf503a95d1cb4a4b83b94d04cd740dc74d96d4`**）生成中性 5PNG（metadata SHA **`1675d420e23771606fc68f3d5b42d0c244434e0070524836646dea146da7f5f4`**、whole-original SHA **`69c8ba62f6817a1ec2bb6edaa6b482fc8f800be14407b5ef21f2eeb9b53222c9`**），完成双盲、冻结 truth、对 R202 当前最终包实际评分和独立审计；产品代码、测试、权重、params、lock、release 二进制未改。

### 146.1 中性双盲各 40 事件、13 计分字段一致；仅非计分符干方向词表差 16 处

- **两名全新独立读者**（只读中性五 PNG 与 metadata）：A [blind-a-p009-s02.json](artifacts/after-slice141/blind/blind-a-p009-s02.json) SHA **`75b0602fbe14b5be2fb7ade4cd3a44d35cd547607af0914012be80f46202d848`**；B [blind-b-p009-s02.json](artifacts/after-slice141/blind/blind-b-p009-s02.json) SHA **`6cf99a27d27b878be938b912e6fb8321b1eb3021423e9e4230d47751092c9fc1`**。两人独立得 **40 事件 = 40 音符、32 个物理符头、1 个可见小节（印刷号 114）**：voice1 32 个四梁 64th，voice2 8 个双梁 16th；8 个低音物理头（A3×4、D4×4）各有上符干入上四梁、下符干入下两梁，按两个声部各记一个事件，共 8 对共享头（16 共享事件）；无休止、附点、临时记号、tie、slur、grace、tuplet；无可见拍号/调号。
- **音高与节奏**：32 个物理头音高 **A3×4、D4×4、D6×6、E6×9、C6×9**；voice1 32×64th 的 onset 为 0,1/16,…,31/16 四分拍，每音 1/16 四分拍，音高序列为 A3,D6×3,D4,E6×3,A3,C6×3,D4,E6×3,A3,C6×3,D4,E6×3,A3,D6×3,D4,C6×3；voice2 8×16th 的 onset 为 0,1/4,…,7/4，每音 1/4 四分拍，音高 A3/D4 交替；两个声部各覆盖 2 个四分拍；不补休止。
- **唯一差异是非计分 stem_direction 词表**：A 对共享头按事件分别写 upper=up、lower=down；B 对共享头的两个事件都写 `stem_direction=both`；两者描述同一双干共享符头，13 个计分字段 40/40 一致。[blind-comparison-p009-s02.json](artifacts/after-slice141/blind-comparison-p009-s02.json) SHA **`55d0551c5b0f8e34d2597357ff89e85311378019407bde302bce62f7447f3c01`** 记录 `substantive_difference_count=0`、`substantive_differences=[]`、`stem_direction_vocabulary_difference_count=16`（只在这 16 个共享头事件上，且全是非计分字段），`third_arbiter.used=false`，无需仲裁；两份盲读原文未改。坐标最大差 x 0.9px、y 0.7px。
- **冻结 truth revision 1**：[truth-p009-s02-visible-full.json](truth-p009-s02-visible-full.json) SHA **`e143182b233618e74181993edba60ec27e73cac4f22cf6aff77029c3058290f2`**：40 事件（40 音符、0 休止）/32 物理头/32 列；[40]；印刷号 **114**；voice1 32 / voice2 8；类型 `64th:32,16th:8`；8 共享头对 = 16 共享事件；无 dots/grace/rest/tuplet；无印刷拍号/调号。

### 146.2 R202 当前包基线即最终 truth40/40（无需修产品）

- **R202 实际评分**：[score-p009-s02-R202-actual.json](artifacts/after-slice141/score-p009-s02-R202-actual.json) SHA **`e2092b018bfa92c22c92ffb32c60dbb3b2e8e6d74a263b96919848f9be586589`**。观测 40 事件，voice1 32×64th + voice2 8×16th，1 小节 40，**40/40 全 12 字段、语义 40、音高 40、缺 0、多 0、字段错配 `{}`**。R202 基线已等于最终 truth，故本段不做代码修复，不新建/不修改测试，不重跑回归/构建/63 重放，也不新建 R203 模拟器。
- **未改产品**：`semantic_producer.py` SHA **`ed924dc1baea15cccfb7a4f3d8a890a0f344c5e63914e9fecd5af0f680d94f51`**，`test_semantic_producer.py` SHA **`36bd43a6c68180ee87c326fad80a1aa0b8100bdf4e4b1610226d5f844d47339f`**，source **`5d794c3969e52dacaa6e8c1be54176b5f7d1a42946181202f6ac7cc59eb1c50d`**，lock **`d3cf3de2f425baef1c8a49f121e936fc80840b40aef4ee6e7f42d192e4115548`**，release **`bba73447f299dd6c3a4db1f81b2142c66634051dc3c2c70be3f993827ae93573`**，权重 `0d62838e…22cd`、params `20a813f4…9b55` 全同 R202。沿用 R202 同包干净 15/15 READY/SAVED、63/63 实捕=重放、15 页+整本 XML 与模拟器身份证据，并在独立审计中重新核验。

### 146.3 独立审计、覆盖与边界

- **独立审计 24/24**：[audit_d053_slice141_p009s02_r202.py](audit_d053_slice141_p009s02_r202.py)，报告 [audit-d053-slice141-p009s02-r202.json](artifacts/after-slice141/audit-d053-slice141-p009s02-r202.json) SHA **`aa8f90432596123ad271c7f8fffd27c55a77db8c43dfbc039acdb9bd63f723d5`**。不导入 producer/tests/scorer/summarizer；重核中性像素/hash、双盲归一化一致（含 stem_direction 词表差 16 处非计分）、final truth、实际 40/40、R202 实际 63 实捕、产品哈希不变、R202 干净 UI/落盘证据、覆盖。`all_pass=true`、`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`、`production_changed=false`、`new_independent_defect=0`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice141/validation-summary.json) SHA **`f4a2cd7b4c5030a048fb5a909de0fc979e8a4a310207f4c8588aad85095f2613`**。
- **覆盖**：冻结独立全字段真值升至 **60/63 系统、3222 个真值事件 / 3344 条 R202 实际事件**；联合独立书写音高+节奏/声部 **52 系统、2713 事件**；全字段余 **3 系统、122 事件**（下一捕获顺序 `p009-s03`，prefix039）；联合余 **11 系统、631 事件**。旧 truth 未改；公开队列仍 50，不开始 #06；D-053 仍唯一 running、未验收；整本准确率 >99%（G-A）、同一最终包单页 ≤10.0 秒（G-B）、真实 iPad 均未达或未测。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理 `p009-s03`（prefix039）。先用当前 R202 实捕原图生成中性 5PNG→两名全新独立盲读→必要时记谱语义复核/第三像素仲裁→冻结 truth→对 R202 当前包实际实捕评分；若需修改，仍只按通用根因窄修，并跑全套回归/63 重放/全新空模拟器真实 15 页无重试复验；不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 147. 第一百四十二段：p009-s03 六梁独立仲裁→truth40；复查发现 p008-s01/s03 同形同为六梁→旧 truth 修订2（36→40）；通用像素门补右半下声部16分→Python165、JVM1443、63重放仅三系统变36→40；R203 全新空模拟器真实 15 页 15/15 READY/SAVED、整本第1/27页、实际三系统40/40、独立审计37/37（2026-12-25，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§146 下一轮指定按捕获顺序处理 `p009-s03`（prefix039）。**本段完成项**：p009-s03 中性双盲、三级独立像素/记谱仲裁、冻结 truth；根据同一六梁证据把 p008-s01、p008-s03 的旧 truth（36）校正为 revision 2（40，旧文件保留）；在 `semantic_producer.py` 增加有界像素证明的“右半额外两条下声部梁”门并补回三个系统各 4 个 lower 16th；全套 Python/JVM 回归、installDist/release 构建、固定 63 重放、R203 全新空模拟器真实 15 页整本与 63/63 实捕、落盘、评分、独立审计；权重/params 未改。

### 147.1 p009-s03 中性双盲 A40/B36、三级仲裁采 A（六梁）

- **中性双盲**：只用 R202 实捕 `039-p009-s03.crop.png`（2364×332，SHA **`4f0d991bbfb4705950605f58a3f7290afc0cb0c76523f0256fc8af20188170c8`**）生成 5PNG（metadata SHA **`d1f19e61…3ad7e`**）。读者 A [blind-a-p009-s03.json](artifacts/after-slice142/blind/blind-a-p009-s03.json) SHA **`113ca597…b957a1`**：40 事件 = 32×64th + 8×16th，8 个共享低音头 h001/h005/h009/h013/h017/h021/h025/h029（16 共享事件），两 voice 各 2 拍；读者 B [blind-b-p009-s03.json](artifacts/after-slice142/blind/blind-b-p009-s03.json) SHA **`368b3305…118edc`**：36 事件 = 32×64th + 4×16th，只把 h001/h005/h009/h013 当共享头，lower 仅 1 拍。两人都读出 1 小节（印刷号 115）、32 个物理头（A5×24、A3×4、F4×4）、无休止/附点/临时记号/连音/装饰音/连线，无可见拍号/调号。差异只在右半四个低音头是否各有 lower 16th。
- **三级独立仲裁**：第一轮像素仲裁 [arbitration-p009-s03.json](artifacts/after-slice142/arbitration-p009-s03.json) SHA **`50495e2d…a6bcd4`**：右半 x≈1236–2033 有 4+2 六条物理梁（额外 2 条下声部梁在 h029 处 x≈2034–2036 终止），采 A。记谱语义复核 [arbitration2-p009-s03.json](artifacts/after-slice142/arbitration2-p009-s03.json) SHA **`c66f3f91…d9a3829`**：x=1274–1400 四带宽度 6/10/11/6（或 7/11/12/6），中间两带墨量约单梁 1.7–1.9 倍，上方3+下方1 只解释 4 带而中间带含双倍墨量，采 A（hybrid=false）。另有一份仅数阈值连通 run 的独立复核 [beam-check-p009-s03.json](artifacts/after-slice142/beam-check-p009-s03.json) SHA **`501de738…74563d`** 结论“4 beams”，完整保留；最终终裁 [tiebreak-p009-s03.json](artifacts/after-slice142/tiebreak-p009-s03.json) SHA **`cd3a925f…de3925`** 用自己的 per-band ink/双斜率模型复核（upper4 与 lower2 是两组不同斜率的交错平行梁；中间带超量 ink 1.7–1.9 倍；额外墨量在 h029 符干 x≈2034–2036 退到四梁基线），驳回“4 beams”的物理层数解释并采 **A**，置信 0.94。两盲读、各仲裁/复核文件均未改。
- **冻结 truth r1**：[truth-p009-s03-visible-full.json](truth-p009-s03-visible-full.json) SHA **`66dae49b1a81c978ce821c79439926a1c0caf9c8433a38f3363a292b7e7ed62d`**：40 事件/32 物理头/32 列、[40]、印刷号 115、voice1 32×64th（onset 0,1/16,…,31/16；音高 A3,A5,A5,A5,F4,A5,A5,A5 ×4）、voice2 8×16th（onset 0,1/4,…,7/4；A3,F4 交替）；8 共享头对=16 共享事件；两 voice 各 2 拍；无休止/附点/grace/tuplet，无拍号/调号。

### 147.2 复查：p008-s01 与 p008-s03 同形，旧 truth 从 36 校正为 revision 2

- 新的 per-band ink/双斜率测量 [beam-check-p008-s01-p008-s03.json](artifacts/after-slice142/beam-check-p008-s01-p008-s03.json) SHA **`c9019b0ea859933b1aa4fbf560f97a5f5a8faf25198c80d9dd32e8c26d9cdb06`** 显示两台旧“半程共享头”系统右半也是 **6 条物理梁**：p008-s01 x=1274 的 4 run 宽 6/11/12/7，中间带墨量为外侧单梁 1.71/1.91 倍，x=2033→2034 总墨量从 40.79→27.54（约 2 条单梁消失）；p008-s03 同理 6/12/10/5、2.02/1.76 倍、40.14→26.58。两者与 p009-s03 的右半梁结构相同，因此 h017/h021/h025/h029 也各应有 lower 16th。旧两版 truth（36 事件、4 共享头）都是把融合梁带误数成四梁所得。
- 以原 revision-1 文件为底，只新增 h017/h021/h025/h029 的四个 lower 16th（音高/bbox/head 取自原 upper 事件）并更新列 voice map/共享标志/计数：**p008-s01 revision 2 SHA `6f244873…258252c`、p008-s03 revision 2 SHA `deb4529b…a825ab`**；旧版逐字节保留为 `truth-p008-s01-visible-full.rev1-superseded.json`（`2dc886df…081c`）与 `truth-p008-s03-visible-full.rev1-superseded.json`（`d3a898e1…0e72`），旧审计/旧 README 章节保留不删。两系统现在均为 40 事件=32×64th+8×16th、32 物理头、8 共享头对（16 共享事件）、两 voice 各 2 拍；音高 p008-s01 物理头 A5×24/A3×4/F4×4，p008-s03 物理头 A3×4/D4×4/C6×6/D6×6/E6×9/F6×3。旧审计记录及旧评分记录只作为历史，不再作为当前 truth 的有效验收；覆盖按 revision 2 重算。
- 这一更正是对已冻结真值的实证修订，不是改期望让测试变绿：新 evidence 是梁带每带墨量、两族梁斜率差、终止位置与同形系统一致性；校正后 R202 实际（修复前）对三系统均为 36/40（缺各 4 个 lower 16th）。

### 147.3 通用像素门修复与回归

- **根因**：`_project_shared_notehead_half_stream_lower_voice_events` 的 `shared_indices` 只允许 [0,4,8,12]；右半低音头的 raw `stem_dir` 是 `down`（同一条下符干同时承载 upper 64th 和 lower 16th），旧门把右半一律当 single upper，漏掉四个 lower 16th。修复未改 raw/权重/阈值/契约/旧 truth；新增像素证明 `_second_half_stream_two_extra_lower_beam_bars`：仅当半程 helper 其余所有门已通过、右半 4 个候选低音头（有序索引16/20/24/28）raw `stem_dir=down` 时，在最低右半符头底边以下统计每列 <128 暗像素，比较“第一个到最后一个右半低音头之间”与“最后一个低音头之后”的中位值：45 对 31/32（差 13–14、比值约 1.41–1.45；只四梁的对照为相等）才认定额外两条下声部梁，并追加这四个 lower 16th。无 system_id/音高/坐标特判，阈值均在函数 docstring/评测中记录。
- **身份/回归**：`semantic_producer.py` SHA **`d14f256dd23ca28429e385a164cefaf3b456891114cf9aea339aa20764822b2a`**；`test_semantic_producer.py` SHA **`8e96a7dc9f2e8ce2286c01321224cc1c90da2732a036b281a6e8ea65ce87c6c1`**；source **`8449f1589acdb890c2e0e2380ec52beab4eac253c3579e7cfddda3b805ab5b24`**；lock SHA **`bb1d9f38a612c23fbabfdd6eb20cc990444e3a81cf2cd8c25f26a35a0316a973`**；release 可执行 **`d6a34ae816888d04927f938a014b5bbb6eb3996395ab427b57f3940ce94b6c28`**；锁/`LocalRecognitionHost.kt` 同源，权重 `0d62838e…22cd`、params `20a813f4…9b55` 未变。Python **165/165 OK**（旧 164 + 本次六梁正反例 1 项）；四套 JVM **1443/1443**（核心 380 / MusicXML 104 / App 930 / CLI 29，0 失败/错误/跳过）；installDist 与 release 构建 exit0。
- **固定 63 重放**：[replay-comparison.json](artifacts/after-slice142/replay-comparison.json) SHA **`342b2d65…dca53`**：63 全 current source，**60 份逐字节同 R202 实际，仅 p008-s01、p008-s03、p009-s03 变**，各 36→40（新增 4 个 lower 16th：h017/h021/h025/h029 对应 onset 1、5/4、3/2、7/4，pitch 依各系统低音 A3/D4/F4）。三系统重放评分 [p008-s01](artifacts/after-slice142/score-p008-s01-replay-after-fix.json)、[p008-s03](artifacts/after-slice142/score-p008-s03-replay-after-fix.json)、[p009-s03](artifacts/after-slice142/score-p009-s03-replay-after-fix.json) 均 **40/40 全 12 字段、缺 0 多 0、错配{}**。

### 147.4 R203 全新空模拟器、实际 63/63 与落盘

- **R203 隔离身份**：全新 `simctl create` 空 iPad Pro 13-inch (M5) 模拟器 **D053-FinalEntry-R203**，UDID **`2050569E-1007-4E21-96BF-8451D4C9A4F4`**（[simulator-identities-r203.json](artifacts/after-slice142/simulator-identities-r203.json)）；实装 release 与候选同 SHA **`d6a34ae8…b6c28`**；唯一原 15 页 PDF 夹具 SHA `36f29a89…70b1`；宿主/捕获代理 18958/18956，host source **`8449f158…b5b24`**。
- **真实 UI（干净无重试）**：导入唯一原 15 页→逐页识别→校对确认→保存→打开整本→杀进程重启重开：**15/15 READY、15/15 SAVED、XCUITest 1 passed / 0 failed / 0 skipped、exit0**；整本打开与重启重开均 **`第 1 / 27 页`**（页数从 R202 的 28 变 27 是新增 12 个音符后重新排版；实际页文本以日志/结果为准）；15 页待确认问题数全 0（[xcodebuild 日志](artifacts/after-slice142/logs/xcodebuild-r203-full.log)、[xcresult 摘要](artifacts/after-slice142/logs/xcresult-summary-r203.json)）。本轮没有重试、没有单页补点。
- **实际实捕**：63/63 HTTP200、全部 source `8449f158…`；**63/63 `line_result` 与重放逐字节同、60/63 同 R202 实际、仅上述 3 系统变 36→40**（[actual-capture-r203-summary.json](artifacts/after-slice142/actual-capture-r203-summary.json) SHA **`774d63e0…e4ceb`**）。R203 实际 p008-s01/p008-s03/p009-s03 三份评分均 **40/40 全 12 字段、语义40、音高40、缺0多0、错配{}**（[scores](artifacts/after-slice142/score-p009-s03-R203-actual.json)）。
- **落盘**：15 页 + 整本全部可解析；相对 R202 **仅 page-index8、page-index9、整本改变**（page8 note 152→160、page9 161→165）；整本 **869466 B / SHA `3c1377cae5c5652147eaaadf96277277b8062330dd891b12fb18854257925312` / 210 小节 / 3356 note / 54 rest / 35 grace / 1002 time-mod**（[saved-musicxml-r203.json](artifacts/after-slice142/saved-musicxml-r203.json)）。
- **诊断计时（非 G-B）**：confirm→READY min 7.899 / median 9.515 / max 10.938 秒；3 页 >10 秒 [1,9,13]（tap→READY 10.452–13.550 秒；[r203-app-timings.json](artifacts/after-slice142/r203-app-timings.json)）。仅模拟器诊断，不代表同包 ≤10 秒达标或真 iPad。

### 147.5 独立审计、覆盖与边界

- **独立审计 37/37**：[audit_d053_slice142_corrected_shared_streams_r203.py](audit_d053_slice142_corrected_shared_streams_r203.py)，报告 [audit-d053-slice142-corrected-shared-streams-r203.json](artifacts/after-slice142/audit-d053-slice142-corrected-shared-streams-r203.json) SHA **`91573005…94e10`**。重核三份 truth（含两旧版备份与修订证据）、p009-s03 三级仲裁及 dissent、源码 identity/无特判、Python/JVM/构建、63重放、R203 实捕、评分/落盘/UI/模拟器身份与覆盖。`all_pass=true`、`production_changed=true`、`truth_corrected=[p008-s01,p008-s03]`、新独立缺陷0；`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice142/validation-summary.json) SHA **`9f4493093a692ad55411fa768c0ccf3e9cdb9195c0a4d63985cbd486ca6ecca5`**。
- **覆盖**：冻结独立全字段真值 **61/63 系统、3270 个真值事件 / 3356 条 R203 实际事件**；联合独立书写音高+节奏/声部 **53 系统、2761 事件**；全字段余 **2 系统、86 事件**（下一捕获顺序 `p009-s04`，prefix040）；联合余 **10 系统、595 事件**。公开队列仍 50，不开始 #06；D-053 仍唯一 running、未验收；整本准确率 >99%（G-A）、同一最终包单页 ≤10.0 秒（G-B）、真实 iPad 均未达或未测。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理 `p009-s04`（prefix040）。先用当前 R203 实捕原图生成中性 5PNG→两名全新独立盲读→必要时记谱语义复核/第三像素仲裁→冻结 truth→对 R203 当前包实际实捕评分；若需修改，仍只按通用根因窄修，并跑全套回归/63 重放/全新空模拟器真实 15 页无重试复验；不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 148. 第一百四十三段：p009-s04 双盲45/45一致（41音符+4休止、4小节）→truth45；R203实际45/45全12、无产品改动；独立审计14/14（2026-12-25，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§147 下一轮指定按捕获顺序处理 `p009-s04`（prefix040）。**本段完成项**：只用 R203 实捕 `040-p009-s04.crop.png`（2364×314，SHA **`d7c6f08cd6866646115bc30f2fa6a237f0a002127adca3863e9f58d1f5def004`**）生成中性 5PNG（metadata SHA **`64e9ff51…3c2b7`**），完成双盲、冻结 truth、对 R203 当前最终包实际评分与独立审计；产品代码、测试、权重、params、lock、release 二进制未改。

### 148.1 中性双盲各 45 事件、13 计分字段全一致，无需仲裁

- **两名全新独立读者**：A [blind-a-p009-s04.json](artifacts/after-slice143/blind/blind-a-p009-s04.json) SHA **`c8add84b…e29c2f`**；B [blind-b-p009-s04.json](artifacts/after-slice143/blind/blind-b-p009-s04.json) SHA **`6824ebb4…154f`**。两人独立得 **45 事件 = 41 音符 + 4 休止、41 个物理符头、4 个可见小节**（只有第一个印刷号 116；后三小节无印刷号），每个声部每小节可见总时值 2 个四分拍。无共享符头、无 tie/slur/grace/tuplet/临时记号，无可见拍号/调号。
- **结构**：events by measure `[13,10,11,11]`；voice1 35 音符 / voice2 10（6 音符 + 4 休止）；音符类型 eighth 31 + 16th 8 + quarter 2，休止类型 eighth 2 + quarter 2；dot_total 2（m1/m3 各一个 lower 附点四分）；**4 个 lower 休止**为 m2 onset 0 eighth、m2 onset 1/4 quarter、m4 onset 0 eighth、m4 onset 1/4 quarter；upper 有 6 个和弦（m1 两个四音和弦、m2 一个四音和弦、m3/m4 各两个三音和弦）。无 visible 休止为 upper。最大坐标差 x 1.6px、y 1.9px。
- **比较**：[blind-comparison-p009-s04.json](artifacts/after-slice143/blind-comparison-p009-s04.json) SHA **`ff47dc04…4bbc9`** 记录 `substantive_difference_count=0`、`third_arbiter.used=false`；归一化后 45 事件的所有 13 计分字段逐项一致，无第三仲裁，两盲读原文未改。
- **冻结 truth revision 1**：[truth-p009-s04-visible-full.json](truth-p009-s04-visible-full.json) SHA **`3d1ac3301f7123c3509e9f646d2ad76e2c0d52ce72ef63daa12770d615ce40a2`**。45 事件（41 音符、4 休止）/41 物理头/20 列；measure events `{"1":13,"2":10,"3":11,"4":11}`；voice1 35 / voice2 10；`note_type_totals {"eighth":31,"16th":8,"quarter":2}`、`rest_type_totals {"eighth":2,"quarter":2}`、`type_totals_all {"eighth":33,"16th":8,"quarter":4}`、dot_total 2、visible_rests 4、shared 0；每声部每小节 2 四分拍；无印刷拍号/调号、未补任何看不到的休止。

### 148.2 R203 当前包基线即最终 truth45/45（无需修产品）

- **R203 实际评分**：[score-p009-s04-R203-actual.json](artifacts/after-slice143/score-p009-s04-R203-actual.json)SHA **`070f8754…1312e`**——观测 45 事件 / 41 音+4 休止 / 4 小节 `[13,10,11,11]`、voice1 35 / voice2 10、dot 2、visible rests 4，**45/45 全 12 字段、语义 45、音高 45、缺 0、多 0、字段错配 `{}`**。R203 基线已等于最终 truth，故本段不修产品，不新建测试、不重跑回归/63 重放、不新建 R204 模拟器。
- **未改产品**：`semantic_producer.py` SHA **`d14f256d…b2a`**、`test_semantic_producer.py` **`8e96a7dc…c6c1`**、source **`8449f158…b5b24`**、lock **`bb1d9f38…a973`**、release **`d6a34ae8…b6c28`**，锁/App 同源；权重/params 未变。沿用 R203 同包干净 15/15 READY/SAVED、63/63 实捕=重放、15 页+整本 XML 与模拟器身份证据，并在独立审计中重新核验。

### 148.3 独立审计、覆盖与边界

- **独立审计 14/14**：[audit_d053_slice143_p009s04_r203.py](audit_d053_slice143_p009s04_r203.py)，报告 [audit-d053-slice143-p009s04-r203.json](artifacts/after-slice143/audit-d053-slice143-p009s04-r203.json) SHA **`a09b9b42…72438`**。不导入 producer/tests/scorer/summarizer；重核中性像素/hash、双盲 45/45 归一化一致、truth 计数/时值/休止/和弦结构、R203 实际 45/45、产品哈希不变、R203 63/63 实捕与 UI/落盘、覆盖。`all_pass=true`、`production_changed=false`、`new_independent_defect=0`；`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice143/validation-summary.json) SHA **`bc3cb1ebf533df4e9d3f35e902f8e0c46285bd5cee86efd7a1746e3c358f279b`**。
- **覆盖**：冻结独立全字段真值 **62/63 系统、3315 个真值事件 / 3356 条 R203 实际事件**；联合独立书写音高+节奏/声部 **54 系统、2806 事件**；全字段余 **1 系统、41 事件**（下一捕获顺序 `p010-s01`，prefix041）；联合余 **9 系统、550 事件**。公开队列仍 50，不开始 #06；D-053 仍唯一 running、未验收；整本准确率 >99%（G-A）、同一最终包单页 ≤10.0 秒（G-B）、真实 iPad 均未达或未测。

**下一轮计划项（只继续 D-053）**：按捕获顺序处理 `p010-s01`（prefix041）。先用当前 R203 实捕原图生成中性 5PNG→两名全新独立盲读→必要时记谱语义复核/第三像素仲裁→冻结 truth→对 R203 当前包实际实捕评分；若需修改，仍只按通用根因窄修，并跑全套回归/63 重放/全新空模拟器真实 15 页无重试复验；不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。

## 149. 第一百四十四段：p010-s01 双盲41/41一致+第三仲裁（m4 upper-only、120印刷小节号）→truth41；R203实际41/41；63/63系统3356/3356事件可见字段真值全覆盖；独立审计17/17（2026-12-25，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§148 下一轮指定按捕获顺序处理 `p010-s01`（prefix041）。**本段完成项**：只用 R203 实捕 `041-p010-s01.crop.png`（2364×295，SHA **`68fe4e63fec2aaf5b98fd7299093493257768c0bffc5de0de2457ca1f0df6a36`**）生成中性 5PNG（metadata SHA **`7e55aa12…37422`**），完成双盲、第三仲裁、冻结 truth、对 R203 当前最终包实际评分与独立审计；产品、测试、权重、params、lock、release 二进制未改。

### 149.1 双盲各 41 事件（39音符+2休止）、13字段一致；两处保留疑问交第三仲裁

- **两名全新独立读者**：A [blind-a-p010-s01.json](artifacts/after-slice144/blind/blind-a-p010-s01.json) SHA **`f7d10b96…58d7c`**；B [blind-b-p010-s01.json](artifacts/after-slice144/blind/blind-b-p010-s01.json) SHA **`a7eab394…d8484c`**。两读事件表 41/41 逐事件 13 个计分字段一致（最大坐标差 x 3.6px、y 4.5px；无共享头、无 tie/slur/grace/tuplet/临时变音，无可见拍号/调号）。
- **结构**：41 事件 = 39 音符 + 2 lower 休止；39 物理头；4 小节（只有第一小节印有 120），events by measure `[11,9,13,8]`；voice1 34 / voice2 7（voice1 34 音符，voice2 5 音符 + 2 休止）；note types eighth 25 + 16th 4 + quarter 10（其中两个 lower 附点四分：m1 D4、m3 A3），rest types eighth 1 + quarter 1（m2 onset0 八分休止 + onset1/2 四分休止），dot_total 2、visible_rests 2。6 个 upper 和弦（m1 ×2、m2 ×1、m3 ×2、m4 ×2）。voice1 每小节 2 四分拍；voice2 m1–m3 各 2 拍、m4 无事件（不给 m4 lower 造休止）。
- **保留的两处疑问**：两读者都把 m4 两个带单一向下符干的四音和弦（A5+E5+D5+D4，onset 0 与 1/2，四分）暂归 upper，但都写有声部归属疑点；A 还提出“若共享同一批符头则 m4 有 16 事件、总 49、共享头 8”的反选读。A 把左上“120”当印刷小节号；B 当速度式文本。事件表本身在 13 个计分字段无差异（[blind-comparison-p010-s01.json](artifacts/after-slice144/blind-comparison-p010-s01.json) SHA **`9c7c19a6…b2366b`**）。
- **第三仲裁**：[arbitration-p010-s01.json](artifacts/after-slice144/arbitration-p010-s01.json) SHA **`510586d19df48fed843693d62d0d9c4c06b97500419ce9fc3cc7be66775e1f9d`**。该裁决员独立重测像素后判：**Q1 = upper_only（约0.88）**——m4 每个和弦柱仅有一条直下符干（x2072–2073 y106–238、x2192–2193 y106–239），无第二符干/符梁/符尾/附点/休止；每柱四个实体符头（E5/D5 为横向错位复瓣），两柱音高 A5+E5+D5+D4 与 m3 上声部两和弦一致，无 m3 lower A3 材料。下符干是去梁四分和弦的常规排印，不是换声部；否定 shared_two_voice（不把 8 个共享头再计为 lower 事件）。**Q2 = printed_measure_number（约0.93）**——`120` 是谱号后首音前、顶线上方的小号右斜三位数字，无节拍器音符/等号/BPM/速度词；与前页 115/116 的印刷小节号体例一致。**Q3 无其它实质分歧**。因此最终仍是 41 事件、39 音+2 休止、39 物理头、voice1 34 / voice2 7；无事件改动。
- **冻结 truth revision 1**：[truth-p010-s01-visible-full.json](truth-p010-s01-visible-full.json) SHA **`c413809465520e8f9e6ac608142a6c48dc2f87593644514a0a07993de714ae7b`**：41 事件（39 音符 + 2 休止）/39 物理头/16 列；4 小节 `[11,9,13,8]`；voice1 34、voice2 7；`note_type_totals {"eighth":25,"16th":4,"quarter":10}`、`rest_type_totals {"eighth":1,"quarter":1}`、`type_totals_all {"eighth":26,"16th":4,"quarter":11}`；dot_total 2、visible_rests 2、shared 0；voice1 每小节 2 四分拍，voice2 仅 m1–m3 各 2 拍（m4 无事件、无补造）；printed_visible_text `["120"]`；`pixel_arbiter` 绑定上仲裁文件。

### 149.2 R203 当前包基线即最终 truth41/41（无需修产品）

- **R203 实际评分**：[score-p010-s01-R203-actual.json](artifacts/after-slice144/score-p010-s01-R203-actual.json) SHA **`13f70c41…b04715`**——观测 41 事件/39 音+2 休止/39 物理头/4 小节 `[11,9,13,8]`、voice1 34 / voice2 7、dot 2、visible rests 2；**41/41 全12字段、语义41、音高41、缺0、多0、字段错配 `{}`**。R203 实际等于最终 truth，故本段不修产品、不新增测试、不重跑回归/63 重放、不新建 R204 模拟器；R203 同包干净 15/15 READY/SAVED、63/63 实捕=重放、15 页+整本 XML、模拟器身份证据在独立审计中重核仍有效。
- **未改产品**：`semantic_producer.py` SHA **`d14f256d…b2a`**、`test_semantic_producer.py` **`8e96a7dc…c6c1`**、source **`8449f158…b5b24`**、lock **`bb1d9f38…a973`**、release **`d6a34ae8…b6c28`**，锁/App 同源；权重/params 未变。

### 149.3 独立审计、63/63全可见字段覆盖与边界

- **独立审计 17/17**：[audit_d053_slice144_p010s01_r203.py](audit_d053_slice144_p010s01_r203.py)，报告 [audit-d053-s144-p010s01-r203.json](artifacts/after-slice144/audit-d053-s144-p010s01-r203.json) SHA **`bd8df3ea…f28ae`**。重核中性图、双盲 41/41 归一化一致、两处仲裁（upper_only / printed 120）、truth 结构/时值/休止/附点、m4 只有 8 个 upper 事件、R203 实际 41/41、source/build 未改、R203 63/63 实捕与 UI/落盘；`all_pass=true`、`production_changed=false`、`new_independent_defect=0`；`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GA_strict_over_99_claimed=false`、`GB_same_final_package_claimed=false`、`real_ipad_tested=false`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice144/validation-summary.json) SHA **`5e99258c6fad61ee9761fd878f34c398a3b7f74b46362dcb070404301c4c4046`**。
- **覆盖达到 63/63**：63 个系统的可见书写字段独立真值全部冻结（**63/63 系统、3356/3356 事件**；本段新冻结 41 事件在 4 小节、39 物理头、16 列、voice1 34 / voice2 7 上补上最后一块）。联合独立书写音高+节奏/声部真值为 **55 系统 / 2847 事件**，仍有 **8 系统 / 509 事件**不在该联合集内（仅节奏/声部或仅音高真值，不是新系统缺口）。R203 实际 63/63 响应对全部 63 份可见字段真值均已按系统独立评分（本轮新增 `p010-s01` 41/41；此前 62 系统已各自有报告）。公开队列仍 50，不开始 #06；D-053 仍唯一 running、未验收；整本准确率 >99%（G-A）、同一最终包单页 ≤10.0 秒（G-B）、真实 iPad 均未达或未测。

**下一轮计划项（只继续 D-053）**：63 个系统的可见书写字段独立真值已全覆盖，本阶段下一项是准备 **D-053 最终验收材料**（汇总 63 系统/3356 事件的逐系统、逐字段、逐页成绩与缺口边界，核对 G-A 严格 >99%、G-B 同包 ≤10.0 秒与真实 iPad 证据是否达标），提交用户/阶段门复核；在用户签认前 D-053 仍 running、不开始 #06，不宣称 D-053/G-A/G-B/iPad 通过。不得把本轮可见字段 3356/3356 的覆盖等同于 G-A 或整本验收。

## 150. 第一百四十五段：D-053 最终验收材料——R203 同包 63/63 系统 3356/3356 事件在所裁定可见字段上逐事件全等；55 系统/2847 事件有独立 12 字段真值，8 系统/509 事件仅节奏/声部真值；G-A/G-B/真 iPad 仍未宣称（2026-12-25，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§149 下一项是汇总 D-053 最终验收材料、提交用户/阶段门复核。**本段不修改产品/truth/盲读**，只建立同包聚合报告并核对边界。

### 150.1 同包聚合结果（R203，source `8449f158…b5b24`，release `d6a34ae8…b6c28`）

- 聚合报告：[aggregate-63-systems-visible-fields-r203.json](artifacts/final-acceptance-r203/aggregate-63-systems-visible-fields-r203.json) SHA **`3701f480cc6ff4891ae85397886bc4f1f85dfca8257256d3e21bc1bf90fb2292`**；生成脚本 [build_d053_final_63_system_acceptance_material.py](build_d053_final_63_system_acceptance_material.py)。输入是 R203 实际实捕 63 条 `line_result`（3356 事件，63/63 HTTP200、63/63=重放）和各有独立图像裁定的 truth；按系统做规范化后的精确多重集合比对，无容差。
- **独立 12 字段真值**：51 个 `truth-*-visible-full.json` 系统（2674 事件）+ 4 个 p000 系统（`truth-p000-fields.json` 音高与 `truth-p000-sNN-rhythm.json` 节奏/声部合并；173 事件）= **55 系统 / 2847 事件，12 字段全部逐事件全等（2847/2847；缺0、多0、错配0）**。12 字段为 `measure_ordinal, kind, type, duration, dots, onset, voice, grace, tuplet, step, alter, octave`。
- **仅节奏/声部真值**：8 系统 `p012-s01, p004-s02, p010-s03, p004-s03, p011-s04, p013-s01, p003-s01, p013-s02`，共 **509 事件**，在独立 9 字段（`measure_ordinal, kind, type, duration, dots, onset, voice, grace, tuplet`）上 **509/509 逐事件全等**；这 8 个系统的音高没有独立真值（不并入联合完整真值）。
- **全部已裁定可见字段**：**63/63 系统、3356/3356 事件** 都与各自的独立真值一致（缺0、多0、错配0）；15 页逐页事件数 `[173,268,263,291,265,147,166,148,160,165,143,236,347,399,185]`、逐页已裁定字段均全等。
- **未改证据复用**：R203 全新空模拟器干净 15/15 READY/SAVED、整本打开/重开 第1/27页、15 页 + 整本 XML（3356 note/54 rest/35 grace/1002 time-mod）与 63/63 实捕；产品/测试/lock/release/source 仍 `d14f256d…b2a`/`8e96a7dc…c6c1`/`bb1d9f38…a973`/`d6a34ae8…b6c28`/`8449f158…b5b24`，权重/params 未变。

### 150.2 仍不能说的和下一项

- **G-A 严格 >99%（最终整谱准确率）未宣称**：虽然已裁定可见字段 3356/3356 全等，但还有 **8 系统/509 事件缺独立音高真值**，联合独立书写音高+节奏/声部真值只有 **55 系统/2847 事件**；此外 tie/slur 等非计分记谱语义没有完整独立真值；拍号/调号在本题材多不可见（依赖继承/派生和透明 warning）。按计划口径不得用部分字段冒称整谱准确率，因此 G-A 未达成/未证。
- **G-B 同包 ≤10.0 秒未宣称**：R203 同包模拟器诊断 confirm→READY min 7.899 / median 9.515 / max 10.938 秒，3 页（1、9、13）>10 秒；这是模拟器诊断、不是 G-B；且真实 iPad 在同一最终包尚未实测。
- **D-053 仍唯一 running、未验收**：本段只准备材料，不修改产品、不改 truth、不签认阶段门、不关闭 D-053、不开始 #06；公开队列仍 50。下一步由用户/阶段门复核这份验收材料与未达边界，决定是否继续补 8 系统音高/速度/真 iPad 或其他事项。


## 151. 第一百四十六段：8系统独立音高真值补齐（505/505）→发现并修首个装饰音升号错读；新源 `eeee3227…`；固定63重放仅 p012-s01 n004 alter0→1；R204 真实15页 15/15 READY/SAVED、整本第1/27页、实际63/63=重放、3356/3356全12字段；独立审计142/142（2026-12-25，D-053仍running未验收）

**计划出处**：精修 #05 D-053 唯一 running；§150 已把 8 系统/509 事件的独立音高缺口列为 G-A 未证原因，并把速度/真 iPad 列为 G-B 边界。用户指示继续按既定计划推进、不等确认。本段只继续 D-053，先补齐剩余 8 系统的独立音高真值，发现并修复补 truth 后暴露的唯一真实错读，再用新源、63 重放和全新空模拟器 R204 真实 15 页整本复核。

### 151.1 剩余8系统独立音高真值与63/63全12字段真值

- **中性输入**：[`prepare_d053_slice145_pitch_neutral.py`](prepare_d053_slice145_pitch_neutral.py) 只从 R203 实际实捕 8 张原裁图做 RGB、2× Lanczos 与三块重叠裁图，生成中性的 5 PNG；[manifest](artifacts/after-slice145/pitch-neutral-manifest.json) 绑定每系统原裁图、neutral metadata、骨架与 SHA。事件骨架只来自此前已冻结的独立节奏/声部真值，明确不含识别器输出或音高。8 系统合计 **505 个 note events + 4 个 rest events**，其中 note 事件是本次音高盲读范围。
- **每系统两名全新独立盲读者**：只读对应 neutral 目录的 metadata + 5 PNG 与事件骨架（此前独立确定的 rhythm/voice 定位），禁止读识别结果/旧音高。共 16 份盲读（[blind](artifacts/after-slice145/blind)），每个 note event 都有且仅有一条 pitch 行。502/505 note 的音高（step/alter/octave）两读一致；[比较汇总](artifacts/after-slice145/pitch-comparison/pitch-comparison-summary.json)显示仅 2 系统 3 个 note 有分歧：`p012-s01` 的 index 5、7（A 读 C#5、B 读 C5）和 `p004-s02` 的 index 2（A 读低音 A3，B 因未见独立头低置信占位 E5）。
- **三份独立像素仲裁**：
  - `p012-s01`：[arbitration](artifacts/after-slice145/blind/arbitration-p012-s01.json)：index3 的首个装饰音前确为升号→C#5；index5、7 前无升号/还原号，按“小装饰音的临时记号仅作用于该小音符本身，不延续到后面的 grace”读 **C5**（像素实测两处音前 0 个 <190 暗像素、音符头同一 C5 谱位）。
  - `p004-s02`：[arbitration](artifacts/after-slice145/blind/arbitration-p004-s02.json)：m1 column1 第三音是谱表下方第二加线上的真实低 A3 符头，与 voice2 quarter 共享；index0/1/2 = **A5/E5/A3**，B 的 E5 是低置信占位，否决。
  - `p013-s02`：[arbitration](artifacts/after-slice145/blind/arbitration-p013-s02.json)：A 对 index61 小装饰音符位的残余疑问经独立像素复核，仍为 **G4**（0.90）；不改其它 80 音。
- **音高真值与合并**：冻结 8 份 `artifacts/after-slice145/truth-<sid>-pitch.json`（合计 505 note），逐系统将音高叠加到原独立 rhythm/voice truth（节奏/声部/时值/onset 字段逐项不变）得 8 份 `truth-<sid>-visible-full.json`。合计 509 事件 = 505 notes + 4 rests；[truth 汇总](artifacts/after-slice145/truth-summary.json) 记录每份 SHA。到此 **59 份 visible-full + 4 个 p000 音高/节奏合并 = 63/63 系统、3356/3356 事件都有独立 12 字段真值**。
- **修复前 R203 实际在补 truth 后暴露 1 处错读**：用 63 份 R203 实际实捕与全 truth 重新精确比对，**3355/3356 全12字段、62/63系统全等**；唯一错读是 `p012-s01` 的 index3 首个 grace `n004`：R203 实际 `C5/alter0`，冻结 truth 为 `C#5/alter1`。其余 7 个新增系统（及 p000）全对，不能把该处读错当作 truth 要迁就输出。

### 151.2 根因与通用窄修：已验证的首个 grace 前升号必须落到该 grace 的 alter

- **根因**：`semantic_producer.py` 的两个三连音/flag grace 窄门（`_reconcile_bare_three_grace_eighth_triplets`、`_reconcile_flagged_graces_before_bare_three`）都已在 raw 行中实测“唯一高置信 `accid_sharp` 紧邻首个 downward-stem 小符头”，并用它满足了 grace 结构判定；但只设置 grace 的 type/duration/voice/onset，没有把该已证升号投影到首个 grace 的 `alter`，于是保持 v12 的 C natural，R203 实际错 1 音。随后各后续 grace 无印刷变音、按常规小装饰音临时记号局部规则仍 C natural。
- **最小通用修复**：两 helper 在既有全部 geometry/flag/label 门和 `leading_sharps == 1`、首 grace 的 step/octave/alter 合法之后，只把**首个** grace 的 `alter` 置 1；不改 raw，不改音高 step/octave，不改后续 grace/主音，不改权重/全局阈值/契约/truth；两 helper 的 docstring 明确“grace 临时记号只作用于该小音符，不延续”，无不含 `system_id`/样本/坐标特判。源码 SHA **`aeee401aadb22c53…`**（完整见 validation summary）、test SHA **`e98a41ef…`**；lock source / App 常量 / R204 host source 全部更新为 **`eeee3227df3d4657a234dba3543f7ad65754048a7b59d73f3e79ad5fba263d67`**。
- **测试/构建**：Python **165/165 OK**；加回缺失的测试环境 `jsonschema` 后四套 JVM `--rerun-tasks` **1443/1443**（core recognition 380、musicxml 104、app 930、CLI 29；0 失败/错误/跳过）；`installDist` 与 `MODE=release bash ios/build_app.sh` 均 exit0；release 可执行 **`b0ab015132fb4cc072cb1ad0c4fb0863f5e5968bdd77a62f7d0b2c8c76373dd2`**。权重 `0d62838e…`、params `20a813f4…`、CPU 未变。见 [Python 日志](artifacts/after-slice145/logs/python-unittest.log)、[JVM 日志](artifacts/after-slice145/logs/gradle-regression.log)、[release 日志](artifacts/after-slice145/logs/build_app_release.log)。
- **固定63重放**：新 source 对 R203 的 63 个原请求逐条重放，**62/63 逐字节同 R203，仅 p012-s01 变**；其唯一字段差是 `n004.alter 0→1`，事件数仍 41、warning 集合不变，[replay 比较](artifacts/after-slice145/replay-comparison.json) 固化。修复后 p012-s01 重放评分 **41/41全12字段**（[score](artifacts/after-slice145/score-p012-s01-replay-after-fix.json)）。

### 151.3 R204：全新空模拟器同包真实整本，实际63/63=重放、全12字段3356/3356

- **隔离与身份**：fresh `simctl create` 空 iPad Pro 13-inch (M5) 模拟器 **D053-FinalEntry-R204**，UDID **`160D8730-95EC-4EE8-9C78-C447D6619C24`**；候选/实装 release 二进制同 SHA **`b0ab0151…73dd2`**；唯一原15页 PDF 夹具 SHA **`36f29a89…70b1`**；宿主/捕获代理端口 18958/18956，host source `eeee3227…`。见 [simulator 身份](artifacts/after-slice145/simulator-identities-r204.json)、[host 身份](artifacts/after-slice145/logs/host-identity-r204.json)。
- **真实 UI**：真实导入唯一15页 PDF→逐页识别→校对确认→保存→打开整本→杀进程普通重开：**15/15 READY、15/15 SAVED、XCUITest 1 passed / 0 failed / 0 skipped、exit0**；整本打开与重启重开均 **`第 1 / 27 页`**；15 页待确认问题数全 0（[XCUITest 摘要](artifacts/after-slice145/logs/xcresult-summary-r204.json)、[日志](artifacts/after-slice145/logs/xcodebuild-r204-full.log)）。本轮干净无重试。
- **实际实捕**：**63/63 HTTP200、全部 source `eeee3227…`、63/63 与固定重放逐字节同、62/63 同 R203（仅 p012-s01 变）**（[actual capture summary](artifacts/after-slice145/actual-capture-r204-summary.json)）。
- **评分与聚合**：p012-s01 R204 实际 **41/41全12字段**（[score](artifacts/after-slice145/score-p012-s01-R204-actual.json)）；R204 同包聚合 **63/63系统、3356/3356事件全12字段逐事件全等**（缺0、多0、错配0），15 页逐页 `[173,268,263,291,265,147,166,148,160,165,143,236,347,399,185]` 全对（[aggregate r204](artifacts/after-slice145/acceptance-r204/aggregate-63-systems-visible-fields-r204.json)）。
- **落盘**：15 页 + 唯一整本全部可解析；相对 R203 仅 `page-index12` 的 `rqp-…-12.musicxml` 和整本变化；整本 **869573 B / SHA `d5daaf8b59911c8168e7e311df91c8de0fd716f8569dc32cc54db3424aabe090` / 3356 note / 54 rest / 1002 time-mod**（[saved XML](artifacts/after-slice145/saved-musicxml-r204.json)）。
- **诊断计时（非 G-B）**：R204 模拟器 confirm→READY **min 7.721 / median 9.509 / max 14.066 秒**，4 页（1、9、11、13）>10s（tap→READY 10.242–16.694s；[timings](artifacts/after-slice145/r204-app-timings.json)）。这只是模拟器诊断，不是 G-B、不是真 iPad 结论。
- **独立审计**：[audit_d053_slice145_pitch_truth_and_r204.py](audit_d053_slice145_pitch_truth_and_r204.py) **142/142**，报告 `fa7d60b4…af725c`；不导入 producer/worker/App/test/scorer，重核中性图/16盲读/3仲裁/8 truth/59+4全truth、源码边界、测试/构建身份、63重放、R204实捕、落盘、计时与聚合。`all_pass=true`；`D053_closed=false`、`GB_claimed=false`、`real_ipad_tested=false`。验证汇总 SHA **`2acf400c…f23bb`**。

### 151.4 已补的与仍未证/未达的

- **已补**：此前 8 系统/509 事件缺独立音高真值的缺口已消除；现在全部 63 系统/3356 事件都有独立12字段真值。按固定15页、同一 R204 最终包，**12 个可见计分字段 3356/3356 = 100%，严格 >99% 的数值门已通过**（不把部分字段冒称整谱；字段清单固定为上述12字段）。此前“3355/3356、62/63系统”是补 truth 后、修升号前的 R203 基线，现已由新包修复。
- **仍不能宣称的**：tie/slur 等不入上述12字段的演奏记谱语义没有完整独立覆盖，印刷拍号/调号多不可见（依赖继承/派生 warning）；G-A 正式阶段门口径与 D-053 签认仍需阶段门确认。**G-B 同包 ≤10.0 秒未达/未宣称**：R204 模拟器 4 页 >10s，真实 iPad 同一最终包尚未测；因此 D-053 仍唯一 running、未验收，公开队列仍 50，不开始 #06。
- **下一轮计划项（只继续 D-053）**：在不降低已通过12字段准确率、不改 truth/标准/入口的前提下处理 G-B：定位 R204 的 confirm→READY 4 页 >10s 的耗时环节，并按计划在真实 iPad 复测同一最终包；同时保留 tie/slur 等非12字段未完整覆盖与正式阶段门的透明边界。不要开始 #06，不宣称 D-053 已通过。

### 151.5 G-B 速度诊断与需要用户决定的边界（只读 profile，未改产品）

- 对 R204 同一最终 worker 的 page1 4 个真实系统请求做了 cProfile（仅诊断，不是 G-B 计时）：4 请求 wall **10.959s**，worker elapsed `4702/1850/2434/1972ms`；首请求冷启动含 torch/模型/依赖装载约 2–3s。累计时间热点：`torch.conv2d` **4.598s**、模型 `arch2.forward` **5.965s**、`semantic_producer` **0.975s**（其中 `_project_unboxed_high_pair_slurs` 纯 Python 全图扫描 **0.641s**，4 次调用）。证据：[wall-times](artifacts/after-slice145/speed-profile-r204-page1/wall-times.json)、[cumulative pstats](artifacts/after-slice145/speed-profile-r204-page1/pstats-top-cumulative.txt)、[tottime pstats](artifacts/after-slice145/speed-profile-r204-page1/pstats-top-tottime.txt)。
- **本轮未据此改任何速度代码/阈值/模型/调度**。按当前串行识别链，R204 的 confirm→READY 中位 9.509s、4 页 >10s，距离 G-B 的“同包最慢页 ≤10.0s”仍有差距；要真正达标通常需改变系统调度/并发或模型执行方式，这些会触及既定技术路线与架构，属于需要用户/阶段门决定的变更，不能擅自改路线。下一轮可继续在“不改变路线”的范围内做只读定位/测量；若用户授权改变调度或并发方式，再按新决定实施。

## 152. 第一百四十七段：R204 同源 63 系统宿主只读回放逐页 6.693–9.524s，而 R204 模拟器 App 仍有 4 页 >10s；真 iPad 当前候选已签名安装但设备锁屏不能启动；新登记 D-110 真机宿主回环阻断（2026-12-25，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§151.5 的下一轮是在不越界前提下继续 G-B 只读定位并做同包真 iPad 复测。**本段只做只读耗时/兼容性诊断、真实 iPad 候选签装尝试和问题登记；未改产品源码、truth、阈值、权重或速度实现，也未改验收标准。**

### 152.1 R204 同源 63 系统宿主回放与逐页耗时分解

- 用 [`replay_d053_slice145_worker.py`](replay_d053_slice145_worker.py) 对 R204 实捕的同一 63 个系统裁图按原顺序重放（当前同源 `eeee3227…`，CPU worker）。**63/63 `line_result_sha256` 与 R204 实际实捕逐字节相同**，证明计时重放用的是 R204 同一输出。回放只计 worker `elapsed_ms`，总共 **123.154s**；逐页宿主耗时 `[8.530, 6.693, 8.375, 8.570, 8.103, 7.867, 7.503, 6.986, 9.024, 8.783, 8.258, 8.125, 9.524, 9.057, 7.756]s`，**宿主逐页 6.693–9.524s，无页 >10s**。首请求 3.047s（含首次 import/模型装载）；这仍只是宿主重放，不是 G-B。
- R204 同包模拟器 App 的 confirm→READY 仍是 min 7.721 / median 9.509 / max 14.066s，4 页（1、9、11、13）>10s；逐页 App 与宿主回放差值第 1 页 **5.536s**、其余页 **0.660–1.996s**（对照含 S1、App/UI 装配、模拟器与 Xcode 负载，非受控分段，不能从中直接断言唯一根因）。这说明仅凭宿主回放低于 10s 不能宣称 G-B，且第 1 页的首次启动/模拟器侧开销是下一步定位重点；真实 iPad 上仍须按同一入口重测。
- **CPU 线程只读对照**：第 1 页 8/10/12 线程总计 **8.823 / 8.386 / 8.494s**；另单独 10 线程整本 63 系统 **125.161s** 且输出与 R204 同 63/63，但相对 12 线程的 123.154s 重放无稳定全局收益（两轮非同一进程条件）。因此**未改线程设置**。证据：[summary](artifacts/after-slice146/speed-diagnostics/summary.json)、[63 请求重放](artifacts/after-slice146/speed-diagnostics/r204-same-source-63-request-replay.json)、[CPU 线程单页](artifacts/after-slice146/speed-diagnostics/cpu-threads-page1.jsonl)、[10 线程整本](artifacts/after-slice146/speed-diagnostics/thread-10-all-63.json)。
- **MPS 仅只读对照（不采用）**：全新 `TORCHINDUCTOR_CACHE_DIR` 下用 MPS 顺序跑同 63 请求，总 wall **45.454s**，但 **62/63 输出 SHA 与 CPU 相同，`p002-s03` 不同**。这会改变已有识别输出，不能作为不改准确率的直接替换；未改 worker 的 `device=cpu` / 参数身份，也不据此宣称提速达标。证据：[MPS 63 请求](artifacts/after-slice146/speed-diagnostics/mps-all-63.json)。

### 152.2 真 iPad 当前候选：签名构建与安装成功，但设备锁屏不能启动

- 以当前 R204 同源 `eeee3227…` 执行 `bash ios/sign_and_install.sh 00008103-001C38AA2223001E`：**`** BUILD SUCCEEDED **`**，`App installed`，安装路径 `…/C8126E85-4939-4A1C-9720-B7D105A95A7A/GuitarScore.app/`；Team `H2W6D9SVD3`、`Apple Development: pcmsc@qq.com (HV72AWSHHK)`，真机 arm64 可执行 SHA **`89a43ef2b23410ceffdd1623015cf32c0775d1eb08d32fd7c022f05b10ed4ef3`**（与模拟器 release `b0ab0151…` 是不同平台产物，分别记录）。见 [readiness-summary.json](artifacts/after-slice146/real-ipad/readiness-summary.json)、[完整构建日志](artifacts/after-slice146/real-ipad/sign-and-install.log)、[安装/启动输出](artifacts/after-slice146/real-ipad/sign-and-install.stdout.log)、[设备详情](artifacts/after-slice146/real-ipad/device-details.json), [应用列表](artifacts/after-slice146/real-ipad/apps.json)。
- 安装脚本随后的自动启动被系统拒绝：设备当时 **`passcodeRequired: true`（锁屏）**，报 `Locked ("Unable to launch com.guitarscore.app because the device was not, or could not be, unlocked")`。**没有在真机上执行识别、校对或计时**；`real_ipad_tested=false`、`GB_claimed=false`。这不是识别器失败，也不能把签装当 G-B 验收。见 [锁屏状态](artifacts/after-slice146/real-ipad/lock-state.json)。

### 152.3 新登记 D-110：真实 iPad 当前无法连到 Mac 上的本地识别宿主

- **代码事实**：iOS App 默认宿主地址是 `http://127.0.0.1:18788`（`ios/app/src/iosMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHostConfig.ios.kt:6-8`，可用 `GUITAR_SCORE_RECOGNITION_HOST` 覆盖）；但 `recognition-cli local-host` 的 `LocalRecognitionHostServer` 只用 `InetAddress.getLoopbackAddress()` 绑定**宿主 Mac 的回环**（`tools/recognition-cli/src/main/kotlin/com/guitarscore/tools/recognitioncli/localdetector/LocalRecognitionHostCli.kt:62`，注释 `:280` 写明“仅本机回环的识别宿主验收命令”）。在实体 iPad 上 `127.0.0.1` 指 iPad 自己；Mac 宿主不在 iPad 可达范围，当前没有设备→Mac 的桥。`ios/host/Info.plist` 也没有 `NSLocalNetworkUsageDescription`。
- **影响**：即使设备解锁，按当前候选包的默认宿主配置也无法在实体 iPad 上进入真实识别；G-B 真 iPad 验收因此同时受设备锁屏和该网络/宿主边界阻断。仅解锁不能解决 D-110。
- **处理**：登记为 **D-110**，属 D-053/G-B 真机验收阻断，随 D-053 处理，不改变公开队列 50、不开始 #06。**待决点**：是否允许为验收把现有 CLI 宿主做一个默认关闭、显式开启的非回环绑定（并配置 App 的宿主环境变量/本地网络权限），或采用等价的设备可达桥；这涉及当前“仅回环”的验收链路/安全边界，本段不擅自改。

### 152.4 审计与边界

- 独立一致性审计 [`audit_d053_slice146_gb_diagnostics.py`](audit_d053_slice146_gb_diagnostics.py) **36/36**，报告 [audit-gb-diagnostics.json](artifacts/after-slice146/audit-gb-diagnostics.json) SHA **`51accd46…36c387`**；不导入 producer/worker/App/benchmark，只读证据并重算身份、回放输出相等、逐页求和、线程/MPS 结果、锁屏/签装/安装回执及 D-110 源码事实。诊断汇总 SHA **`7de552d2…a505cfc`**，真机 readiness SHA **`1b617a52…88cb37`**。 验证汇总 [validation-summary.json](artifacts/after-slice146/validation-summary.json) SHA **`450c5d58…e71f3`**。
- **产品/验收状态未变**：源码 `eeee3227…`、锁 `6ee021f7…`、权重 `0d62838e…`、params `20a813f4…`、模拟器 release `b0ab0151…` 与 §151 完全相同；R204 的 12 字段 3356/3356 数值门（100%，>99%）仍是先前结果，不因本轮重放重复计分。**D-053 仍唯一 running、未验收；公开队列 50，不开始 #06；G-A 正式签认、G-B 和真 iPad 未达/未测。**
- **下一轮计划（只继续 D-053）**：① 需要用户把 iPad 解锁并保持可使用后，按 §152.2 的同一已装候选继续做真机入口识别/计时；② 对 D-110 的“真机可达宿主”方案由用户/阶段门拍板；在决定前不擅改回环/网络边界。期间只做不越界的只读定位与证据复核，不把宿主回放、签装或模拟器数字冒充 G-B。

## 153. 第一百四十八段：R204响应写盘时刻重建与隔离新鲜宿主对照——页1 14.066s不是固定宿主冷启动；页2–15 App−重放和0.660–1.997s；真iPad仍锁屏（2026-12-25，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§152.4 的下一轮是在用户解锁 iPad、拍板 D-110 可达宿主方案之前，只做不越界的只读 G-B 定位与证据复核。**本段只做响应时间线重建、两次隔离新鲜宿主/worker 同请求对照、独立审计和一次当前锁屏检查；未改产品源码、truth、阈值、权重、契约、测试、构建产物、调度或网络边界，未改既定路线。**

### 153.1 由 R204 的 63 个响应文件写盘时刻重建 15 页时间线

- 逐页把 R204 的 `app-request-capture-r204/*.response.raw.json` 按 system_id 归页，读取其文件系统 `st_mtime`（纳秒精度），与已冻结的 `r204-app-timings.json` 的 `start`/`ready` 以及同源 63 请求 replay 的 worker `elapsed_ms` 逐项对照。见 [attribute_d053_slice147_response_mtimes.py](attribute_d053_slice147_response_mtimes.py) 与 [request-mtime-attribution.json](artifacts/after-slice147/request-mtime-attribution.json) SHA **`8d16f421…1cba4`**。共 15 页、63 步、无缺行；R204 App 自身计时未改写：min 7.7205 / median 9.5092 / max 14.0661s，>10s 仍为 **[1,9,11,13]**。

| 页 | App 确认→可校对 | 同源 replay worker elapsed 累计 | App − replay 累计 | 开始→首个响应 | 最后响应→可校对 |
|---|---:|---:|---:|---:|---:|
| 1 | 14.066 | 8.530 | **5.536** | 7.292 | 0.417 |
| 9 | 10.432 | 9.024 | 1.408 | 2.936 | 0.288 |
| 11 | 10.210 | 8.258 | 1.953 | 2.776 | 0.241 |
| 13 | 10.698 | 9.524 | 1.174 | 2.772 | 0.072 |

- **页2–15** 的 App−replay 累计差为 **0.660–1.997s**；每页最后响应到 READY 为 0.059–0.292s。也就是除页1外，整页时间的大头就是 4–5 个系统的 worker elapsed，App/传输/装配附加约0.7–2.0s；`>10s` 的三页（9/11/13）中，页9、11 的重放累计本身已 9.024/8.258s，页13 已 9.524s。
- **页1** 的差 5.536s 集中在开始→首个响应（7.292s，而 replay 第一个 worker elapsed 只有 3.047s）；最后响应到可校对只 0.417s。文件 mtime 是 proxy 收到上游完整响应后写盘的时刻，包含少量写盘耗时；replay 是另一轮运行，两者相减只是归因、不是同轮分段计时。证据的 `limitations` 已明记。

### 153.2 同一 R204 前 4 请求的隔离新鲜宿主对照：页1宿主合计9.637/8.670s，输出与R204实捕逐字节同

- [diagnose_d053_slice147_coldstart.py](diagnose_d053_slice147_coldstart.py) 用 R204 实际捕获的 4 个页1裁图/manifest，经与 App 相同的 loopback HTTP 协议分别启动**全新隔离**的 `recognition-cli local-host`（18958 之外的临时端口）与全新直接 worker 进程，各重复两次；结果 [coldstart/summary.json](artifacts/after-slice147/coldstart/summary.json) SHA **`0373b5ca…71788`**。
- 两次全新 local-host 的页1四请求墙钟和分别 **9.637s / 8.670s**（`3986.124+1591.215+2197.839+1862.232`；`2980.080+1704.431+2187.955+1797.547`ms），host 启动到 identity 仅 0.471/0.239s，stderr 均0字节。两次直接 worker 的四请求客户端墙钟和 8.505/8.187s（从进程启动到收尾的总墙钟 8.839/8.505s）。**16/16** 输出（host 8 + direct worker 8）的 `line_result_json` SHA 与 R204 实际响应逐字节相同；未改任何请求、参数或模型设置。
- R204 的模拟器 App 页1却是 14.066s，且第一响应在开始后 7.292s。本轮隔离 host 用同一前 4 个请求、含本机 HTTP 与完整宿主包装，合计都低于 10s（且显著低于 14.066s）。因此**不能把 R204 页1超时归因于固定的宿主冷启动或模型首次加载**；R204 运行时的模拟器、XCUITest 密集轮询与宿主之间的资源竞争/页面侧装配等仍未被分段隔离，不能据此说某单一原因，也不能据此替代真 iPad G-B。
- 该项只测“页1四请求的主机+HTTP”而不含 App 的 S1、界面和跨请求装配；R204 同轮 UI 日志在开始后约0.35s已显示“本地检测器读取第 1/4 行”的进度，这只表示进入逐行循环、不代表首请求已返回，不能当作分段计时。**仍未做产品速度修改**；若未来要改执行方式/并发/调度，仍须先由用户/阶段门决定，不在本轮擅自改路线。

### 153.3 真iPad仍锁屏、D-110仍需决策；审计与边界

- **当前真机状态**：2026-12-25 **10:24:33 +0800** 再次 `xcrun devicectl device info lockState` 得 `passcodeRequired=true`（[lock-state.json](artifacts/after-slice147/real-ipad/lock-state.json)、[lock-check.txt](artifacts/after-slice147/real-ipad/lock-check.txt)）；设备仍是“看谱PAD” `00008103-001C38AA2223001E`。未启动、未做真机识别或计时，`real_ipad_tested=false`。
- **D-110 当前事实**：`LocalRecognitionHostCli.kt` 仍只以 `InetAddress.getLoopbackAddress()` 绑定 Mac 回环；iOS App 默认仍是 `http://127.0.0.1:18788`；`ios/host/Info.plist` 仍无 `NSLocalNetworkUsageDescription`。`xcrun devicectl device process launch --help` 证明工具支持 `--environment-variables`（可覆盖 App 的宿主环境变量），但这不解决 Mac 宿主回环绑定和 iPad 本地网络权限/设备可达问题；是否允许做一个默认关闭、显式开启的宿主非回环绑定、等价 USB/局域网桥或相应权限，仍由用户/阶段门决定。本段未使用该能力、未改任何网络设置。
- **独立审计** [audit_d053_slice147_gb_startup_attribution.py](audit_d053_slice147_gb_startup_attribution.py) **51/51**，报告 [audit-gb-startup-attribution.json](artifacts/after-slice147/audit-gb-startup-attribution.json) SHA **`f044d309…59179`**；不导入 producer/recognizer，重读 mtime、replay、计时段和哈希，重核两次隔离 host 的 8/8 输出与 R204 实捕一致、产品/锁/权重/params/release 哈希仍是 §151 的 `eeee3227…`/`6ee021f7…`/`0d62838e…`/`20a813f4…`/`b0ab0151…`，重核 D-110 源码事实和当前锁屏结果；`all_pass=true`、`product_changed=false`、`new_independent_defect=0`、`acceptance_claimed_for_D053=false`、`D053_closed=false`、`GB_claimed=false`、`real_ipad_tested=false`。
- **验证汇总**：[validation-summary.json](artifacts/after-slice147/validation-summary.json) SHA **`f27f94fe…8d4`**。未改产品，故 165 Python / 1443 JVM 等回归仍引用同身份 §151 结果，本轮未重跑、未重建；新独立缺陷 0。R204 的 12 字段 3356/3356（100%，>99%）仍是 §151 的数值门结果，不因本段重复计分。
- **状态与下一项**：**D-053 仍唯一 running、未验收；公开队列 50，不开始 #06；G-B 与真 iPad 未达/未测，正式 G-A 签认仍待阶段门**。下一步仍只继续 D-053：需要用户把“看谱PAD”解锁并保持可用，并对 D-110 的可达宿主/桥方案拍板；在此之前不擅自改回环、网络边界、模型/调度或既定路线，不把隔离宿主、模拟器数字或签装回执当作 G-B。

## 154. 第一百四十九段：发现 R204 运行时 R203 仍在启动（双模拟器共存）；关掉旧模拟器后 R205 同包复跑 11.684s 最慢页仍>10s；低轮询诊断 R206 仍 11.283s/3页>10s；真 iPad 仍锁屏（2026-12-25，D-053 仍 running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§153 的下一项仍是真 iPad 同包 G-B 复测，但当时设备锁屏且 D-110 未决。本轮只做“不越界、不改产品/路线”的诊断：先核实上次工具状态，再查清 R204 的运行隔离条件，并在不修改产品的前提下对照“单模拟器”和“低轮询测试驱动”两个混淆因素。

### 154.1 纠正 R204 的隔离条件：运行时 R203 仍 Booted 且 App 进程存活

- 10:28:32 快照 [concurrent-simulators-before-r205.txt](artifacts/after-slice148/logs/concurrent-simulators-before-r205.txt)（SHA `d10cc504…64ea0`）显示 **R203 与 R204 同时 Booted**；`ps` 显示 R203 的 GuitarScore 进程 PID 56756 从 **08:40:39** 起一直存活，R204 的进程从 **09:52:34** 起也存活。R204 的运行日志是 09:41:04 启动宿主、09:52:59 完成，即 **R203 的 App 进程跨过了整个 R204 实测窗口**。这不是产品质量证据，而是上一轮“全新隔离模拟器”实际留下的共同运行模拟器混淆：R204 的 `simctl create` 为空设备，但在 R204 运行期间 R203 并未 shutdown。
- 因此 R204 的计时（min/median/max 7.721/9.509/14.066s、超时页 [1,9,11,13]）和实际 63/63、落盘 XML 仍然有效，但**不能把它当严格单模拟器计时**；此前把页1差 5.536s 全部归到 App/XCUITest/首次宿主而没有先排除旧 R203 共用资源，这个归因不完整。本轮未改旧证据，只在 §154 更正条件。

### 154.2 R205：全部旧模拟器 shutdown 后，仅新 R205（原测试、同包）

- 先 `simctl shutdown all`，确认零 Booted，再 `simctl create` 全新空 **D053-FinalEntry-R205**（UDID `8743AFA2-77CE-417A-B6F1-416841E3DB94`），只安装/运行最终 release `b0ab0151…73dd2`、source `eeee3227…3d67`、夹具 `36f29a89…70b1`；运行前快照确认只有 R205 Booted。完整日志 [xcodebuild-r205-full.log](artifacts/after-slice148/logs/xcodebuild-r205-full.log)、身份 [simulator-identities-r205.json](artifacts/after-slice148/simulator-identities-r205.json)、计时 [r205-app-timings.json](artifacts/after-slice148/r205-app-timings.json)（`2ffbbe0d…3322`）。
- 真实 15 页整本：**15/15 READY、15/15 SAVED、XCUITest 1 passed / 0 failed / 0 skipped / exit0、打开与杀进程重开均第1/27页**。63/63 HTTP200，全部 source 正确，**63/63 与 R204 实捕、R204 同源重放逐字节相同**；15 页 + 整本落盘 XML 与 R204 逐字节相同（整本 869573 B / SHA `d5daaf8b…e090` / 3356 note elements / 54 rests / 1002 time-mod）。见 [actual-capture-r205-summary.json](artifacts/after-slice148/actual-capture-r205-summary.json)、[saved-musicxml-r205.json](artifacts/after-slice148/saved-musicxml-r205.json)。
- **R205 计时（仍只是模拟器诊断，不是 G-B）**：confirm→READY **min 7.726 / median 9.257 / max 11.684s**，>10s 页 **[1,10,13,14]**；页1 由 R204 的 14.066 降到 **11.684s（−2.382s）**。所以关掉遗留的 R203 确实能明显降低页1和部分页的噪声，但**最慢页仍 >10s，且超时页集合变了，不能把全部问题都归咎于旧模拟器**。

### 154.3 R206：低轮询测试驱动的单独对照（只改诊断测试副本）

- 只复制测试项目到 [lowpoll-r206/UITest](artifacts/after-slice148/lowpoll-r206/UITest)，在 `recognizePage` 点“开始识别”后插入 `Thread.sleep(forTimeInterval: 7.0)`，其余就绪判据与断言不动；产品源码零改动（源码/测试语义/test/权重/参数/App 二进制 SHA 全同 §151/R204）。这是**诊断副本**，不用于宣称正式验收。R206 同样先 shutdown 全部，再只启动全新空 **D053-FinalEntry-R206**（UDID `4AB31123-25B2-4652-ABE8-9C99531AF0FB`），运行前确认只有 R206 Booted；夹具、release、host/source 同 R205。
- R206 也完成 **15/15 READY、15/15 SAVED、XCUITest 1 passed、打开/重开第1/27页**；63/63 HTTP200、与 R205/R204/重放逐字节同，落盘 XML 与 R205 逐字节同。计时 **[r206-app-timings.json](artifacts/after-slice148/lowpoll-r206/r206-app-timings.json)**（`5c156aa…efa9`）：**min 7.635 / median 9.451 / max 11.283s**，>10s **[1,9,13]**；页1 只比 R205 降 **0.401s**，仍 >10s。因为点开始后先静默7秒才首查，首个可校对观测不可能早于实际；本轮 11.283s 说明减少最初7秒的辅助功能轮询并不能消除最慢页超时。

### 154.4 汇总、边界与下一步

- 三次同包模拟器计时并排（每页值见 [app-timing-comparison-r204-r205-r206.json](artifacts/after-slice148/app-timing-comparison-r204-r205-r206.json)，SHA `20832dd0…dcb8`）：

| 运行 | 运行条件 | min / median / max（s） | >10s 页 |
|---|---|---|---:|
| R204 | R204 Booted 但旧 R203 仍 Booted+存活 | 7.721 / 9.509 / 14.066 | 1,9,11,13 |
| R205 | 全部 shutdown，只有 R205，原测试 | 7.726 / 9.257 / 11.684 | 1,10,13,14 |
| R206 | 全部 shutdown，只有 R206，7s 静默低轮询诊断副本 | 7.635 / 9.451 / 11.283 | 1,9,13 |

- **结论边界**：旧 R203 共存是真实混淆因素（页1约 2.38s 改善）；减少 XCUITest 轮询只有约 0.4s 改善，且 R206 页1仍 11.283s；因此剩余 G-B 差距不能归因于单一测试驱动，**更不能用以上任何一次模拟器数字宣称 G-B**。本轮不改入口、调度、并发、模型、阈值、权重、契约、源码、测试或路线；没有新的独立缺陷。
- **真机仍未做**：10:27:36 `devicectl` 检查真 iPad 仍 `passcodeRequired=true`；D-110 源码事实不变（CLI 宿主只绑 `getLoopbackAddress()`、iOS 默认 `http://127.0.0.1:18788`、host Info.plist 无 `NSLocalNetworkUsageDescription`）。真实 iPad 识别/计时仍 false。**待你决定**：解锁并允许为验收临时提供设备可达的识别连接（例如默认关闭、显式开启的非回环宿主绑定并配置本地网络权限/相应 App 环境变量，或等价设备可达桥）；未获授权不擅改安全/网络边界，也不改路线。
- 独立审计 [audit_d053_slice148_single_sim_gb.py](audit_d053_slice148_single_sim_gb.py) **57/57**（[audit-single-sim-and-lowpoll-r205-r206.json](artifacts/after-slice148/audit-single-sim-and-lowpoll-r205-r206.json)，SHA `c51171c4…8bb0`）：只读证据/重算，核对身份、单 Booted、旧 R203 共存证据、R205/R206 15页/63请求/保存/重开/计时、与 R204/重放逐字节相等、落盘相等、D-110 源码事实和当前锁屏。验证汇总 [validation-summary.json](artifacts/after-slice148/validation-summary.json)（SHA `5efea458…0859`）；产品未改，Python 165/JVM1443/build 仍引用 §151 同身份结果，未重跑。**D-053 仍唯一 running、未验收；公开队列 50，不开始 #06；G-B、真 iPad 未达/未测；正式 G-A 签认仍待阶段门。**

## 155. 第一百五十段：用户解锁并授权，R208首次真iPad实点——真实识别进入校对；第7页20fps录屏9.80–9.85s单页≤10.0，但整本15页G-B未达/未完成；D-110仍未修

**计划出处**：精修 #05 D-053 唯一 running；§154 的下一轮是真 iPad 同包 G-B，等待用户解锁并允许设备可达识别连接。2026-12-25 11:00 用户明确“看谱这个Pad我已经解锁了”“全都同意”，本段立即改用真机；未改产品、truth、阈值、权重、契约或路线。**交付物**：真机首次有效识别证据、逐页计时边界和本记录/状态同步。

### 155.1 隔离、授权和真实 macOS 宿主链路

- 设备 **看谱PAD**：`00008103-001C38AA2223001E`，iPad Pro (12.9-inch) 5th generation (iPad13,8)，物理机。10:59:57 左右 `passcodeRequired=false`，11:00 启动成功。
- 设备上已装 App 二进制 `89a43ef2…`（与此前候选同一源码 `eeee3227…` 的 device 签名构建）；Mac `recognition-cli local-host` 为 `eeee3227…`、weights `0d62838e…22cd`、params `20a813f4…9b55`，host 18958，`/Users/kevin/Downloads/古典吉他谱全集/彝族舞曲（杨雪霏版）.pdf`（`36f29a89…70b1`）作为第26个原谱文件放入 iPad 的 `Documents/Originals/36f29a89b7d1cbfb__彝族舞曲（杨雪霏版）.pdf`，未替改已有25个原谱。
- 用户明确“全都同意”后，为验收临时建立 `192.168.1.11:19000 → 127.0.0.1:18958` LAN 转发，并以 `GUITAR_SCORE_RECOGNITION_HOST=http://192.168.1.11:19000` 启动 App；该环境变量是现有源码已有入口。首次点开始识别，iPadOS 弹“允许‘吉他谱务’查找本地网络中的设备？”，用户点允许后识别自动继续。**该链路是本次验收用的临时桥，不是 D-110 的产品修复**；默认回环与 Info.plist 无本地网络说明仍存在。
- 真机 HID 使用 `pymobiledevice3 developer core-device hid tap`，录屏使用 `core-device screen-capture record`。证据：[真机汇总](artifacts/after-slice150/real-ipad-r208-summary.json)、[权限弹窗截图](artifacts/after-slice150/ipad-04-after2s.png)、[允许后识别中截图](artifacts/after-slice150/ipad-05-after-allow.png)、[第1页首次校对截图](artifacts/after-slice150/ipad-06-ready-check.png)；iPad 增加了一个测试原谱文件，原25个未改。

### 155.2 真实请求与逐页观察

- 临时捕获代理记录到 **28个真实 `/v1/recognize-system` 请求，28/28 HTTP200，source 全 eeee3227…**；请求序列1–4为第1页权限中首次；5–8为第1页重算（同宿主进程已有结果，明显偏快，明确**不计**）；9–12为第2页；13–16为第4页；17–20为第5页；21–24为第6页；25–28为第7页。原图导入/查看、真实点“识别”、预检、点“开始识别”、页面切到“正在识别”、到完整校对页均真实发生。第2/4/5/6/7页真实校对截图见 artifacts/after-slice150。
- 第2页（p001）：命令起止 11:05:36.223–37.328，最后响应 45.128，命令起点到完整校对截图结束 10.052s；8.937s 截图仍识别中。**只作诊断包围**。
- 第4页（p003，截图标签曾误写p3，已按真实界面第4/15页归档为 p4）：命令起止 11:06:40.197–41.312，最后响应 10.786（命令起点起 10.589s）；10.511s 截图仍识别中，11.370s 已完整校对。**ID/页码以截图和p003系统为准**。
- 第5页（p004）：命令起点 11:07:19.067，最后响应 49.550（10.483s），随后首张截图 51.78 已是完整校对页；未以截图前值证明≤10.0。
- 第6页（p005）：精确 HID 触点 T0=1798168164.873838，9.452s 最后响应完成，9.384s 截图仍识别中，10.372s 截图已是完整校对页；**正常（clean）完成，9.452–10.372s 的边界不能签认≤10.0**。
- **第7页（p006）是唯一用20fps设备录屏完整定界的页**：`ipad-p7-run.mp4` 59.22fps、20fps逐帧分析；HID触点 11:10:59.140849；视频1.45s仍“识别前检查”，1.50s首个“正在识别”，11.25s“校对乐谱 正在排版”，**11.30s首个完整谱面可校对帧**；触点到可校对 **9.80–9.85s ≤10.0s**（±0.05s帧间隔）。见[完整帧](artifacts/after-slice150/p7-video-11.30.png)、[排版中帧](artifacts/after-slice150/p7-video-11.25.png)、[20fps接触表](artifacts/after-slice150/ipad-p7-contact-sheet.jpg)、[录屏](artifacts/after-slice150/ipad-p7-run.mp4)。不把“排版中”算可校对，也不把缓存重算计为冷页。
- 第8–15页本轮未测。全15页最慢值≤10.0的G-B仍未达/未完成；**D-053仍唯一running、未验收**。未改产品/truth/阈值/权重/契约/源码/构建/路线，新独立缺陷0；公开队列50，不开始#06。
- **D-110 仍未修**：用户已授权本次临时桥；永久交付仍需把设备可达宿主/显式非回环绑定、App宿主配置及本地网络说明做成正式方案，或给出等价USB/LAN桥。下一步只D-053：真iPad用20fps录屏补测第8–15页与整本；若最慢>10.0则按既定路线只修D-053速度，再同步D-110可达方案。

## 156. 第一百五十一段：真 iPad 续测第8–14页——第8–12页到校对但均>10s，第13页缺时值识别失败，第14页4/4响应已完成但无可校对截图，第15页未测；用户带iPad离开（2026-12-25，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§155.2 下一项为真 iPad 补测第8–15页整本。**交付物**：真机继续测量证据与边界，见[真机第8–14页汇总](artifacts/after-slice151/real-ipad-p8-14-summary.json)（SHA `c4748d37…12ed`）、[独立审计](artifacts/after-slice151/audit-d053-slice151-real-ipad.json)（147/147，SHA `8ff7655b…3ec4`）及[第13页拍号上下文诊断](artifacts/after-slice151/p13-meter-context-diagnostic.json)（11/11，SHA `6eeb2a5a…2640`）。**未改产品、truth、阈值、权重、契约、源码、构建或路线。**

### 156.1 范围、身份和请求

- 仍为同一验收临时链路：真机看谱PAD `00008103-001C38AA2223001E`，App 设备二进制 `89a43ef2…`；Mac `recognition-cli local-host` 18958→`192.168.1.11:19000`→App 环境变量 `GUITAR_SCORE_RECOGNITION_HOST=http://192.168.1.11:19000`，系统本地网络权限已由用户允许。host/source `eeee3227…`、weights `0d62838e…`、params `20a813f4…` 与 R208 相同；D-110 未修。
- `artifacts/after-slice151/app-request-capture-ipad-p8-15/` 有**30 个真实响应、30/30 HTTP200、identity/source 全同、30/30 `line_result_sha256` 重算相符**，对应 UI 第8–14页 `p007–p013`。证据汇总逐项校验了每个请求的 `manifest_sha256`、crop SHA 和 line-result SHA。之前交接中“第14、15页未测”的说法按原始文件纠正：第14页的四个响应确实已完成；第15页仍完全未测。
- 第14页是在第13页识别失败页点顶栏“下一页”后自动开始识别；保留 `p14-preflight.png`（显示“正在识别”）和 `p013-s01..s04` 响应，但没有录屏或校对完成截图，**不能把它说成已看到可校对页**。该页首次请求到末响应已 **11.9917s**；首次请求必在触点之后，故触点→末响应至少 11.9917s，**不可能≤10.0s**，但完整 UI 结果仍未观测。

### 156.2 第8–14页实测

| UI页 | 系统 | 请求/事件 | 触点→完整可校对帧（s） | 首请求→末响应（s） | 实测结果 |
|---:|---|---:|---:|---:|---|
| 8 | p007-s01..04 | 4 / 148 | **11.90–12.00** | 11.5271 | 到校对，>10s |
| 9 | p008-s01..04 | 4 / 160 | **11.55–11.65** | 11.0144 | 到校对，>10s |
| 10 | p009-s01..04 | 4 / 165 | **10.60–10.70** | 10.2247 | 到校对，>10s |
| 11 | p010-s01..05 | 5 / 143 | **10.49–10.51** | 10.0211 | 到校对，>10s |
| 12 | p011-s01..05 | 5 / 236 | **16.85–16.95** | 16.3928 | 到校对，>10s |
| 13 | p012-s01..04 | 4 / 347 | 未到校对；约 10.65–10.75s 见失败页 | 10.1323 | **识别失败** |
| 14 | p013-s01..04 | 4 / 331 | 无可校对帧/截图 | 11.9917 | 仅确认4/4响应完成，已>10s |

- 第8–12页的逐页起止帧保存在 `artifacts/after-slice151/frames-p8…p12/`；触点帧前后与完整校对帧前后按同帧序列相减，显示区间列上表。第11页的抽帧在转换附近细到0.01s，所以是10.49–10.51s（先前口头的“约10.55”以本次归档值为准）。即便不看录屏，第8–12页**首请求→末响应**本身10.0211–16.3928s，全部已超过10.0s；逐页证据的 `within_10s=false`、`above_10s_proven=true`。
- 第13页出现在触屏后约10.65–10.75s，不是“识别成功只是慢”。它不能计作G-B的速度页。
- 至此真 iPad 上唯一有完整20fps取证、到完整校对且≤10.0s的仍只有**第7页9.80–9.85s**；第1–6页只属诊断；第8–12均超时；第13失败；第14仅HTTP且已超时；第15未测。**整本15页G-B与真iPad验收均未达/未完成，D-053不关闭。**

### 156.3 第13页失败的直接事实与已查到的上下文差异

- 真实第13页的 `p012-s01` 响应 HTTP200，但 41 个事件里 **duration/type 各缺2（n012、n015），onset 缺5（n012–n016），voice缺2（n012、n015=unassigned）**。`n012` 的 uncertainty 为 `sem-missing-001: v12 raw note row missing; rhythm/voice not asserted`。App已在第1个系统就把整页 fail-closed：`新识别事件 p012-s01/n012 缺少可解析时值，拒绝合成占位谱`（`NewRecognitionAdapter.kt:145–161`）。其余3个系统虽继续返回HTTP200，整页仍未进校对。证据是 `023-p012-s01.response.raw.json` 和 `p13-ready-check.png`/`p13-run.mp4`。
- 对照**同一页同一系统**的 R204 模拟器实捕 `after-slice145/app-request-capture-r204/051-p012-s01`：双方都是 4 小节、41 个相同ID/相同音高的事件、裁图均2364×315且几何相同；但源页哈希 `be0c3f90…` vs `3bd1894d…`、裁图SHA `e1fd0494…` vs `5df56c98…` 不同。模拟器输出无缺字段，真机缺上述2/5/2/2个。**所以差异不只在总事件或音高；真实渲染裁图/语义补全路径确实产生了差别。**
- 已保存的拍号来源差异（[诊断JSON](artifacts/after-slice151/p13-meter-context-diagnostic.json)）：真机这一轮从 UI 第8页（p007-s01）开始，直到 p011-s05 的响应都只有 `sem-time-derived-001`（从均匀时值推导2/4），从未出现 observed/inherited 2/4。按当前 `worker.py:476-506` 与 `semantic_producer.py:13962-13999`，只传递已解析属性；duration-derived time 会被清空，所以 `p012-s01` 丢失2/4链并回退成4/4（`sem-time-fallback-001`）。模拟器 R204 的 p011-s05 带 `sem-time-inherited-001`，其 p012-s01 继承2/4后41事件全部补齐（含n012/n015）。**这是与本失败强相关的可复现差异（当时还是主假设）；§157 已用同一真机裁图做隔离回放，确认缺失继承2/4足以触发完整失败链。
- 按既定铁律本轮**只登记失败、不擅改语义规则/模型/权重/阈值/契约/truth**；此失败属于 D-053 未验收依据，不新开独立缺陷号、公开队列仍50、不开始#06。D-110仍登记未修。

### 156.4 用户叫停与离场后的边界

- 2026-12-25 约11:26–11:27，用户因登机明确要求停止；随后说明回到家的房子后**没有 iPad，iPad 留在另一处**，但允许继续做所有不依赖 iPad 的工作。Mac 上的识别宿主/临时转发已关闭（随后核对无相关进程），未关/改 iPad、未清数据。之后不会再做真机动作。
- 本段**没有新增产品修复、没有重跑同源 app、没有重新计分**；因此既有 R204/R205 的模拟器结果与12字段3356/3356仍引用原证据，不把它当真机结果。当前无 iPad 可做的下一步是：①对捕获的真实 p012-s01（以及 p011-s05残留上下文）做隔离只读复现，验证“去重起始导致派生拍号不被继承→fallback4/4→n012/n015补全失败”的因果；②在不变更路线的前提下，判断是否能以通用、证据有界的方式修复跨系统上下文或本页拍号候选，修复后也只记“待真机复核”，不能冒充真机；③继续D-053速度收尾，不开启#06。**待决点**：D-110正式设备可达宿主/本地网络说明仍需用户/阶段门决定；现在即使改好也没有iPad实机验收条件。


## 157. 第一百五十二段：隔离回放证实第13页失败由拍号继承上下文缺失触发（2026-12-25，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§156.3 的当前主假设，用同一真机裁图做受控回放。**交付物**：[上下文回放汇总](artifacts/after-slice151/p13-context-replay/summary.json)（SHA `f3f07f53…814a`）、[独立审计](artifacts/after-slice151/audit-p13-context-replay.json)（20/20，SHA `db224467…fa55`）。**未改产品源码、权重、阈值、契约、truth 或路线。**

- **基线 A（隔离）**：启动全新 `recognition-cli local-host`（临时端口19158），只发送真机第13页原捕获 `023-p012-s01`。响应的 `line_result_sha256` 为 `368ff910…5842e`，与真机原始失败响应**逐字节相同**；时间回退4/4，仍缺 n012/n015 的 duration/type/voice 和 n012–n016 的 onset。说明失败不依赖 iPad 现场状态，可由单请求在 Mac 上稳定重现。
- **对照 B（前置上下文）**：启动另一全新 local-host（19159），按 R204 原顺序先送捕获的50个系统（p000-s01…p011-s05），50/50 响应逐字节等于 R204 捕获；最后送**同一份**真机 `023-p012-s01` 请求。该系统的 `time={2/4}` 且来源为 `sem-time-inherited-001`，响应41事件、duration/onset/type/voice **缺0**、实际校验通过（新 line_result SHA `d2571c5d…9e28`，不再与原失败响应相同）。两个 host 的 stderr 都是0字节。
- **结论**：唯一变量是同一 worker 进程里此前的已解析拍号上下文。基线复现了真机失败，补上2/4继承后同一实际裁图被完整识别，因此“上下文缺失（duration-derived拍号不传递）→ p012-s01回退4/4→n012/n015未补全→App fail-closed”这一因果**已确认**（此前§156.3仅为主假设，现由本段取代）。仍有一个边界：对照用模拟器R204的前置系统来建立继承，不是iPad上重新做的历史；但最终请求/裁图是同一个真机文件，足以定位到上下文传递规则，不能把该回放当作真机复测或验收。
- **按用户2026-12-25晚新指示**：当前最重要是**五线谱（含音符时值/声部/停顿/附点/连音线/连音数字等符号）识别正确**；六线谱是自动派生、不用另立一条修复线。先用这15页把准确率与速度闭环，完成后再扩到其它谱子标定。本段只为此目标取证，不开启#06、不新增独立缺陷号。


## 158. 第一百五十三段：用户明确五线谱准确率含全部符号与标记——旧12字段全等不是整谱准确率；首遍全页面标记清点和缺口基线（2026-12-25，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；用户 2026-12-25 晚进一步明确：五线谱准确率不只是音符、时值、拍号，**所有谱面标记**（圈/段落标记、指法、力度、速度、文字、反复/跳转等）都要识别准确。**交付物**：[全页面标记清点](artifacts/after-slice152/source-marking-inventory-15p.json)、[R204现状基线](artifacts/after-slice152/marking-scope-baseline.json)、[只读审计](artifacts/after-slice152/audit-marking-scope.json)及[审计脚本](audit_d053_slice152_marking_scope.py)。**未改产品源码、truth、权重、阈值、契约或路线。**

### 158.1 这一轮确认了什么

- 用 macOS PDFKit 从原 PDF（SHA `36f29a89…70b1`）4× 渲染15页（2380×3368）并逐页目视清点。**首遍**已见：9个段落标记【一】至【九】、与段落相邻的中文表情/速度文字；多页节拍器速度（♩=60/80/98/100/120/168/176/180/196 等）、力度 `f/mf`、渐强渐弱发夹、页面1和11的 `let ring` / `P.M.` 技法文字；右手 `p/i/m/a` 指法（第4/7/8/9/10页）、左手 `1/4` 指法（第7/8/10页）、与 `i>` 相邻的重音记号（第7/8/10页）；另有连音线/延音线、三/六/九连音、装饰音、附点、临时变音、拍号变化等。清单保留逐页证据，但不把它当最终真值。
- 反复点、跳房子、Segno/Coda、D.C./D.S./Fine、延长记号、颤音/波音、八度线等在这15页的**本次首遍未见**；这不代表“已支持”或“永远没有”，仍属于用户要求的总验收范围，其它谱必须能识别，未印时也要证明不是漏读，不能用空数组冒充核过。

### 158.2 当前 R204 输出的硬事实

- `LineResult`：63系统/3356事件；`texts=0`、`unknown_symbols=0`、`observations` 只有 **12 个 accidental**；`finger_left`、`finger_right`、`tech` 全为 null（各 **0/3356**）。已有：11对 tie、56对 slur、25个附点事件、35个装饰音事件，三/六/九连音标出事件数为 903/36/63；`barline_end` 为 single 125、double 13、final 6、unknown 66。
- 保存的16份 MusicXML 中，`direction`、`words`、`sound`、`rehearsal`、`dynamics`、`wedge`、`technical`、`fingering`、`pluck`、`arpeggiate`、`ornaments`、`fermata`、`repeat`、`segno`、`coda` **全部0个**；连音线、延音线、附点、装饰音等已有部分。也就是说，段落标记、速度、力度、指法、技法、反复/跳转等不仅没识别出来，连传给校对/保存/显示的路径都没有。
- 因此此前“3356/3356全12字段相等”只证明12个事件字段，不是用户要的整张五线谱准确率，不能作为 G-A 的通过依据；也不能拿音高/节奏正确来掩盖整类标记缺失。这不是新开一条六线谱修复线，仍是 D-053 的五线谱准确率收口。

### 158.3 验收和下一轮

- **验收口径（依用户明确指示）**：五线谱音符、时值、声部、休止、附点、变音、拍号/谱号/调号、连音线/延音线、连音数字，以及所有印刷的段落/排练标记、文字、速度、力度、发夹、左右手指法、技法、重音/演奏法、反复/跳房子/跳转符号等，均按“对的/漏的/多的/错配的”计入；低置信或未映射不能排除。六线谱仍只作为派生结果做逐音对应验收。
- **下一轮**：先为15页建立**逐实例的完整标记真值**（每条含类型/原文/页-系统-小节-音符或跨度定位，独立双读+仲裁；本段只是首遍清点），再按标记类修通用识别、传输、Score装配、保存和显示的缺口；已有 tie/slur/tuplet 也补独立真值，不再只靠输出自证。每类必须整本回归、证明无漏无多，才计入关闭。
- **边界**：本轮只登记和量化；首遍清点不是双盲真值，未宣称任何标记准确率。审计16/16、`acceptance_claimed=false`。公开修复队列50、不新增独立编号、不开始#06；D-053 仍唯一 running、未验收，真iPad仍需等设备回到手边。

## 159. 第一百五十四段：为全标记逐实例真值准备中性源页；盲读未完成，按用户要求保存后停手（2026-12-25，D-053仍running、未验收）

**计划出处**：精修 #05 D-053 唯一 running；§158.3「先为15页建立逐实例的完整标记真值（独立双读+仲裁）」。**本轮完成项**：仅完成盲读输入准备与可复核封装，**没有完成任何一页的双读，也没有冻结任何新 truth**。**交付物**：[15页4×源图清单](artifacts/after-slice153/source-page-manifest.json)、[源图准备只读审计](artifacts/after-slice153/audit-marking-source-setup.json)（10/10，`audit_d053_slice153_source_setup.py`）、[当前停手状态](artifacts/after-slice153/current-round-state.json)。

- 用 macOS PDFKit 从同一原 PDF（SHA `36f29a89…70b1`）重新渲染15页，全部2380×3368，逐页 SHA 已写入 [源页清单](artifacts/after-slice153/source-page-manifest.json)。保留“源页、全页、系统带、坐标网格、OCR候选”为彼此分开的输入；OCR只是辅助候选，**明确不是真值**（Vision对这本谱的小字漏读很多）。
- 准备了第1–2页无标注中性阅读带、第1–4页100px坐标网格，以及15页 OCR 候选（均在 [after-slice153](artifacts/after-slice153/)）。复核渲染与 OCR 的 Swift 脚本也随证据保存，可在新窗口重现。
- 启动过第1–2页各两名、第3–4页各一名独立盲读员，但宿主在运行期间两次重启；截至保存时 [盲读目录](artifacts/after-slice153/) 中没有 A/B 的完整 JSON，`current-round-state.json` 的 `blind_reads_completed=[]`。这些中断尝试**不得当已读证据或真值使用**。已给仍在运行的第1页A读者发消息要求立即停止；其后落盘的 [p001-A.partial.json](artifacts/after-slice153/blind/p001-A.partial.json)（59条，SHA 及状态见 current-round-state）只是**部分结果，不是完成盲读、不是真值**；未写原定完整 `p001-A.json`，该读者不再继续。
- **未改**产品源码、旧 truth、权重、阈值、契约或路线；未开始按标记类修复。本轮没有新独立产品缺陷编号，公开队列仍50，D-053 仍唯一 running、未验收。真iPad仍不在手边，速度/上下文遗留项未变。

### 159.1 下一轮计划项（新窗口从这一条直接接手）

1. 从第1页开始，按**一页一次**重启独立盲读（A、B各一名；不要同时堆满8个子智能体，宿主刚两次重启）。唯一输入只用 [p001.png](artifacts/after-slice153/source-pages/p001.png)（或同页中性裁图），禁止看 R204、首遍清点、OCR或另一读者结果；要求逐实例写 category、原文、page_bbox_px、system、measure、span/targets。
2. 合读 A/B：一致项直接入候选；文字/位置/线端点分歧用中性源页做第三独立仲裁；不能只按“谁更合理”合并。冻结 `d053.marking-truth/1.0` 单页真值（含独立读者文件SHA、仲裁记录、未决项），再做结构审计。
3. 完成第1页后依次做第2–15页；全部15页冻结后再开评分器/按类修复，不跳步、不开始#06、不把 OCR、首遍清点或输出自证算作真值。
- **停手原因**：用户2026-12-25晚明确要求保存操作记录、先停手，随后开新窗口继续；本段只做到安全落盘与交接，不宣称任何进度超过上述事实。
