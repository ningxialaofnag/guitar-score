# V21-202 当前里程碑：印刷音高符头 + 顺序

> 2026-12-22。范围只有“五线谱上印刷的有音高椭圆符头、音名拼写/八度、印刷顺序”。
> **不是 K1**，不含时值、休止符、声部、小节线、反复、表情、指法、文字、TAB 等内容。

## 状态

- **代码、提示词、固定真值、评分器与测试已完成。**
- **真实模型首行探针已跑，结果不合格**：2026-12-22 用临时宿主探针经 DeepSeek Flash 官方 Anthropic 兼容端点实际读取第 1 页第 1 行 `p000-s01`（见下文“真实模型首行探针”）。9.368 秒返回，严格结果可评分，但 30 个真值音只对了 6 个，漏 9、错 15；另外 3 行未跑。不能宣布 S2 出口、P2 或 K1 通过，也不能把任何夹具自检数字当成模型成绩。
- 临时探针尚未接成产品内可复现的 `RecognitionModelTransport` 请求，且其 meta 未记录实际发送的 reasoning effort；因此这份证据只足以否定“当前读法已可用”，不足以充当正式分档性能/准确率验收账。

## 交付

### 1. 正式行提示词

`core/recognition/.../identify/PitchLinePromptFactory.kt`

- 版本：`v21-s2-pitch-1.0.0`；`IdentifyPrompt.digest()` 仍由程序按实际 system/user 文本计算，调用 trace 会保存真实哈希与推理强度。
- 提示词逐项固定：
  - 计入所有实心/空心椭圆符头、多声部/和弦、倚音、加线符头、延音线/连音线两端的印刷符头；同一竖列从上到下、全行从左到右，不按拍数补音、不按声部重排、不按 TAB 反推。
  - 排除 TAB、休止符、变音号/谱号/小节线本身、方/菱/叉/三角等非椭圆符号、力度/指法/文字/反复等标记。
  - 输出五线谱记谱音高（中央 C=C4，不换算吉他实音低八度）；保留 `D#`/`Bb` 的谱面拼写，不改写成等音。
  - 看不清的个别符头必须 `confidence<0.6` 并在 `uncertainties` 关联 `event_id`、bbox、原因；不能用高置信度猜。
- 输出仍是**冻结** `recognition.line_result/1.0`，未改 `contracts/`：
  - 当前不识别小节线，所以固定 `measures` 只有一个合成桶：`number=0`、`barline_end="unknown"`、`attributes=null`，`warnings` 必须含 `milestone_pitch_only`。
  - 当前只要求消费 `kind=note` 的 `step/alter/octave/bbox/confidence/id` 与事件顺序；其余字段用明确占位值（`duration/type/onset/tie/slur/tuplet/notehead/finger_*/tech=null`、`dots=0`、`rest=false`、`grace=false`、`voice="unspecified"`、`staff=1`），**这些占位值不代表已识别节拍、声部、连线或指法**。

### 2. 音高真值评估器

`core/recognition/.../pitch/PitchLineEvaluator.kt`

- 输入：固定逐行音高真值 `List<PrintedPitch>` 与严格解析后的 `LineResult`；先核对 `systemId`，错行拒绝评分。
- 只取 `kind=note` 且 `step/alter/octave` 完整的事件；缺字段或非法音高记 `invalid_pitched_events`，不静默当作自然音，也不算进有效候选。
- 对齐：编辑距离（相同 0，错音/漏音/多音各 1），回溯优先相同、其次错音、再漏音、最后多音。相邻两音互换会报两个 `wrong`，不会伪装成正确或变成一漏一多。
- 四类互斥计数（均为单个事件计一次）：
  - `matched`：确定候选按顺序对齐且音名/变音/八度全同；
  - `missing`：真值有、候选序列没有（漏）；
  - `extra`：候选多出的确定音（多）；
  - `wrong`：与真值某位置对齐但音高/拼写不同（错）；
  - `uncertain` **另列**：`confidence<0.6` **或**被 `uncertainties[].event_id` 指向的候选事件；即使碰巧与真值相同也不算“确定正确”。
  - 另留 `high/medium/low_confidence_events`、行级不确定 ID、引用不存在 event_id 的不确定 ID、逐项 `diffs`（参考/候选下标、event_id、期望/实际音、置信度、关联不确定 ID）。
- `exactDefiniteSequence` 只有在漏、多、错、不确定、无效全为 0 时才为 true；不能用 `matched` 除以不同口径的分母冒充 K1。

### 3. 固定清晰页逐行真值

`docs/recognition-v2.1/evidence/v21-202/truth-p001.json`（SHA-256 `4c9ab54adb1d78dc6170ff5bdc54d8945e4373faeaed59a75f4eb51bfa08fc49`）

- 来源：`~/Documents/彝族舞曲逐音终稿-r218/transcription.tsv`（SHA-256 `f106c86ed48bf1bc1ded39d8e27a9b48aad2cdef4cb69d9d0b3181868eb7049c`）第 1 页，与全页盲读 `readers/p01.json` 的逐系统拆分逐音一致。
- 固定第 1 页 4 个系统：`p000-s01=30`、`p000-s02=34`、`p000-s03=48`、`p000-s04=61`，共 **173 音**。
- 只提交这一页的逐行真值用于回归，不把全谱逐音清单复制进仓库。全 15 页真值仍是 r218 外部终稿；本次没有宣称重新复核过全谱。

### 4. 可复算 CLI 评分入口

```bash
JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home \
  ./gradlew --console=plain :tools:recognition-cli:installDist

tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli score-pitch \
  --truth docs/recognition-v2.1/evidence/v21-202/truth-p001.json \
  --results-dir <每个系统一个 system_id.json 的目录> \
  --output <report.json>
```

- 结果目录每行一个严格 `LineResult` 文件，文件名为 `<system_id>.json`；先过 `LineResultParser` 严格解析、再评估。
- 没有结果文件只记 `systems_not_run`，**不算模型漏音**；解析失败/错行只记 `invalid_results`，不混进音高错音。
- 报告固定 `k1_claim=false`，带真值文件哈希、r218 转录哈希、模型/版本/提示词版本、每行全部计数与逐项差异。

## 验证（2026-12-22）

- `:core:recognition:jvmTest`：**61/61，0 失败**（原 48 + 新增 `PitchLineEvaluatorTest` 10 + `PitchLinePromptFactoryTest` 3）。
- `:tools:recognition-cli:test`：**4/4，0 失败**（原 `ManifestJsonTest` 1 + 新增 `PitchScoreTest` 3）。
- 夹具自检报告 `evidence/v21-202/truth-selfcheck-report.json`：
  - 候选由真值原样回填，模型字段为 `fixture-harness-selfcheck`，只验证真值/解析/评分器链路；
  - 4/4 系统、173 音全部 `matched`，`missing=extra=wrong=uncertain=invalid=0`；报告同时标 `k1_claim=false`。
  - **这不是任何模型的识别结果。**
- 评分器单测覆盖：漏/多/错分别计数、相邻换序=两个错、低置信度/自报不确定单列、缺 alter 不冒充还原、行级不确定/悬空 event_id 保留、错行拒绝；CLI 测试覆盖固定真值、正确夹具 173/173、未运行≠漏音。
- 跨平台编译与依赖检查见本轮收尾记录。

## 真实模型首行探针（2026-12-22，非验收）

证据目录：`evidence/v21-202/model-probe-2026-12-22/`。

- S1 对《彝族舞曲》15 页重新准备：15 页全部 `pass`、共 63 个五线谱系统（`s1-prepare-summary.json`）。
- 正式提示词 `v21-s2-pitch-1.0.0`、固定真值 `truth-p001.json` 与 `score-pitch` 评分器原样用于 `p000-s01`。真实请求经临时宿主脚本发送到官方端点；调用返回后保存原始严格结果，再由 CLI 评分。
- `p000-s01.meta.json`：实际响应 `model=deepseek-flash`，1 次模型调用、0 工具轮、0 解析重试、墙钟 **9.368 s**，input tokens 2262、output tokens 2574。
- `score-p000-s01.json`：已评 1/4 系统（173 个固定真值音中本行 30 个）；候选 21 个，`matched=6`、`missing=9`、`extra=0`、`wrong=15`、`uncertain=0`、`invalid_pitched_events=0`；21 个候选全为高置信度，`exact_definite_sequence=false`。未运行另 3 行只记 `systems_not_run`，没有算模型漏音。
- 结果里的 `model_id=claude-opus-4-6` 是模型自报值（临时探针没有像 `AgentSystemRecognizer` 那样由程序覆盖）；实际请求/响应模型以 meta 的 `deepseek-flash` 为准。这是临时脚本尚未接正式调用器的缺口，不写入产品结果。
- **判定**：9 秒级速度可用，但 6/30 且把 15 个错音全部标成高置信度，准确率完全不可用；这条真实模型直读结果不是可交付识别。更慢的高推理/窄段诊断也不改变“当前模型+当前读法不达双硬指标”的结论，本次不把未完整计时的诊断写成正式数字。

## 尚未完成 / 待决

1. 真实模型质量/速度是当前硬阻塞：临时探针已证实 DeepSeek Flash 按当前整行直读不能达到里程碑；要换模型、改读法或改流水线属于路线/计划变更，待用户决定，不擅自实施。
2. 把临时宿主探针的请求/响应哈希、实际 reasoning effort、计时和严格校验接进正式 `RecognitionModelTransport` 仍是后续工程项；在接入前，报告里不能写新准确率、速度或“达成过程目标”，r218 99.62% 仍是旧评测口径。
3. 规则校验 V21-301 只依赖 V21-201，不依赖真实模型，按计划可先推进；V21-203 时值/声部/文字/指法/符号接入仍待 V21-202+301 后继续。
